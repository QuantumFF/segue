import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.Build;
import android.os.Bundle;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import android.view.accessibility.AccessibilityWindowInfo;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The half of scripts/drive that runs on the device: reads the screen, taps and types for it.
 *
 * <p>scripts/drive starts it with app_process, so it runs as the shell user and needs no installed
 * app. It stays up between commands, because starting a process and its accessibility connection is
 * what makes `uiautomator dump` take seconds. Android gives that connection to one process at a time,
 * so it is held only while a batch runs: connected tests, `uiautomator` and `android layout` work in
 * between.
 *
 * <p>Protocol: the driver sends its version. The client sends the number of commands, then one per
 * line, with backslash and newline escaped. The driver answers with text and a last line holding the
 * exit code, then closes the connection.
 */
public final class Driver {
    private static final String SOCKET = "segue-driver";
    private static final String CLI_HELPER = "com.android.cli.interact.instrumentation";
    private static final long IDLE_EXIT_MS = 10 * 60_000;
    private static final long COMMAND_LIMIT_MS = 45_000;
    private static final long DEFAULT_WAIT_MS = 15_000;
    private static final long FIND_LIMIT_MS = 60_000;
    private static final long QUIET_MS = 200;
    private static final long SETTLE_LIMIT_MS = 3_000;
    /** In pixels. Anything much shorter counts as a tap. */
    private static final int SHORTEST_DRAG = 80;
    private static final int MAX_CAPTIONS = 6;
    private static final Pattern POINT = Pattern.compile("(\\d+),(\\d+)");

    private static final Pattern CRASHED_PROCESS = Pattern.compile("^Process: ([^,]+)|>>> (\\S+) <<<");
    private static final Pattern INDEXED = Pattern.compile("(.+)#(\\d{1,3})");

    private static volatile long lastUse = SystemClock.elapsedRealtime();
    private static volatile long deadline = Long.MAX_VALUE;

    private static UiAutomation ui;

    /** What the caller should know about a command that worked. */
    private static final List<String> notes = new ArrayList<>();

    private static LocalSocket currentClient;

    /** Outlives the driver, so that a crash while none was running is reported too. */
    private static final File CRASH_NOTES = new File("/data/local/tmp/segue-driver.crashes");

    /** Seconds since 1970 up to which crashes were reported, and the apps seen on screen since then. */
    private static double crashesSeen = System.currentTimeMillis() / 1000.0;
    private static final Set<String> shownApps = new LinkedHashSet<>();

    /** A mistake in a command, or a screen that does not match it. The message is for the caller. */
    private static final class Failure extends Exception {
        Failure(String message) {
            super(message);
        }
    }

    private static final class ClientGone extends IOException {}

    /** One element on screen, with the window it is in. */
    private static final class Element {
        final AccessibilityNodeInfo node;
        final AccessibilityWindowInfo window;
        final Rect bounds = new Rect();
        final String text;
        final String description;
        final String hint;

        /** The nearest control this element sits in, such as the row or the text field, or null. */
        final Element control;

        /** For a control: the labels in it. Compose puts a button's text and its state on different nodes. */
        final List<String> captions = new ArrayList<>();

        Element(AccessibilityNodeInfo node, AccessibilityWindowInfo window, Element control) {
            this.node = node;
            this.window = window;
            this.control = control;
            node.getBoundsInScreen(bounds);
            // A field's hint is not its text; reported as text, it would look filled in.
            text = node.isShowingHintText() ? "" : oneLine(node.getText());
            description = oneLine(node.getContentDescription());
            hint = node.isEditable() ? oneLine(node.getHintText()) : "";
            if (control != null && !isControl() && !label().isEmpty()) control.captions.add(label());
        }

        boolean isControl() {
            return Driver.isControl(node);
        }

        /** Whether this element's label is printed as part of its control. A whole page can be one, too. */
        boolean isCaption() {
            return control != null && !isControl() && control.captions.size() <= MAX_CAPTIONS;
        }

        String fullLabel() {
            if (captions.isEmpty() || captions.size() > MAX_CAPTIONS) return label();
            String inside = String.join(" / ", captions);
            return label().isEmpty() || inside.contains(label()) ? inside : label() + " / " + inside;
        }

        boolean isNamed(String label) {
            return text.equals(label) || description.equals(label) || hint.equals(label);
        }

        boolean isNamedIgnoringCase(String label) {
            return text.equalsIgnoreCase(label) || description.equalsIgnoreCase(label) || hint.equalsIgnoreCase(label);
        }

        boolean isPartlyNamed(String label) {
            String part = label.toLowerCase(Locale.ROOT);
            return text.toLowerCase(Locale.ROOT).contains(part)
                    || description.toLowerCase(Locale.ROOT).contains(part)
                    || hint.toLowerCase(Locale.ROOT).contains(part);
        }

        String label() {
            if (text.isEmpty()) return description;
            return description.isEmpty() || description.equals(text) ? text : text + " / " + description;
        }

        String describe() {
            StringBuilder line = new StringBuilder();
            line.append(bounds.centerX()).append(',').append(bounds.centerY()).append("  ");
            if (node.isEditable()) {
                String name = description.isEmpty() ? String.join(" / ", captions) : description;
                line.append(name).append(name.isEmpty() ? "" : " ").append("= \"").append(text).append('"');
            } else {
                String name = fullLabel();
                line.append(name.isEmpty() ? "(no label)" : name);
            }
            List<String> states = new ArrayList<>();
            if (node.isEditable()) {
                states.add(hint.isEmpty() ? "field" : "field, hint: " + hint);
            }
            if (node.isCheckable()) states.add(node.isChecked() ? "on" : "off");
            if (node.isSelected()) states.add("selected");
            if (node.isFocused()) states.add("focused");
            if (!node.isEnabled()) states.add("disabled");
            if (node.isScrollable()) states.add("scrolls");
            if (Build.VERSION.SDK_INT >= 30 && !node.isCheckable()) {
                String state = oneLine(node.getStateDescription());
                if (!state.isEmpty()) states.add(state);
            }
            if (!states.isEmpty()) line.append("  [").append(String.join(", ", states)).append(']');
            return line.toString();
        }

        boolean isWorthShowing() {
            return !isCaption() && (!fullLabel().isEmpty() || isControl());
        }
    }

    public static void main(String[] args) {
        Looper.prepareMainLooper();
        String version = args[0];
        new Thread(() -> {
            try {
                serve(version);
            } catch (Throwable e) {
                e.printStackTrace();
            }
            System.exit(1);
        }, "serve").start();
        Thread watchdog = new Thread(Driver::watch, "watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
        Looper.loop();
    }

    /** Ends the process when nobody has used it for a while, or when a call into Android hangs. */
    private static void watch() {
        while (true) {
            SystemClock.sleep(1_000);
            long now = SystemClock.elapsedRealtime();
            if (now > deadline) {
                System.err.println("a command ran past its limit");
                System.exit(1);
            }
            if (deadline == Long.MAX_VALUE && now - lastUse > IDLE_EXIT_MS) System.exit(0);
        }
    }

    private static void serve(String version) throws Exception {
        LocalServerSocket server = new LocalServerSocket(SOCKET);
        recallCrashNotes();
        System.out.println("ready");
        while (true) {
            try (LocalSocket client = server.accept()) {
                // Any app on the device can reach an abstract socket. Only adb may use this one.
                int uid = client.getPeerCredentials().getUid();
                if (uid != 0 && uid != 2000) continue;
                client.setSoTimeout(5_000);
                currentClient = client;
                PrintStream out = new PrintStream(client.getOutputStream(), false, "UTF-8");
                out.println(version);
                out.flush();
                BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), "UTF-8"));
                String count = in.readLine();
                if (count == null) continue;
                if (count.equals("quit")) System.exit(0);
                List<String> commands = new ArrayList<>();
                for (int i = Integer.parseInt(count); i > 0; i--) commands.add(unescape(in.readLine()));
                int code = runBatch(commands, out);
                out.println(code);
                out.flush();
            } catch (IOException | NumberFormatException e) {
                System.err.println("client: " + e);
            } finally {
                deadline = Long.MAX_VALUE;
                lastUse = SystemClock.elapsedRealtime();
            }
        }
    }

    private static int runBatch(List<String> commands, PrintStream out) throws ClientGone {
        extendDeadline(0);
        int code = 0;
        notes.clear();
        try {
            connect();
            boolean showScreen = true;
            for (String command : commands) {
                checkClient();
                extendDeadline(0);
                try {
                    showScreen = run(command, out);
                } catch (Failure e) {
                    out.println("FAILED " + command + ": " + e.getMessage());
                    showScreen = true;
                    code = 1;
                    break;
                }
            }
            for (String note : notes) out.println("note: " + note);
            if (printCrashes(out)) code = 1;
            shownApps.clear();
            elements(false);
            saveCrashNotes();
            if (showScreen) printScreen(out);
        } catch (Failure e) {
            out.println("FAILED " + e.getMessage());
            code = 1;
        } catch (ClientGone e) {
            throw e;
        } catch (Exception e) {
            e.printStackTrace();
            out.println("FAILED " + e);
            code = 1;
        } finally {
            disconnect();
        }
        return code;
    }

    /** Stops a batch whose caller was killed, so it does not go on tapping under the next one. */
    private static void checkClient() throws IOException {
        currentClient.setSoTimeout(1);
        try {
            // The client sends nothing after its commands, so a read either times out or finds the end.
            if (currentClient.getInputStream().read() == -1) throw new ClientGone();
        } catch (ClientGone e) {
            throw e;
        } catch (IOException stillThere) {
            return;
        }
    }

    private static void extendDeadline(long extra) {
        deadline = SystemClock.elapsedRealtime() + COMMAND_LIMIT_MS + extra;
    }

    // ---- The accessibility connection ----

    private static HandlerThread connectionThread;
    private static Object connection;

    private static void connect() throws Exception {
        long end = SystemClock.uptimeMillis() + 5_000;
        boolean stoppedHelper = false;
        while (true) {
            connectionThread = new HandlerThread("ui-automation");
            connectionThread.start();
            try {
                connection = newConnection();
                ui = newUiAutomation(connectionThread.getLooper());
                UiAutomation.class.getDeclaredMethod("connect").invoke(ui);
                break;
            } catch (InvocationTargetException e) {
                ui = null;
                // A connection that timed out is still registered, and would lock every tool out.
                try {
                    connection.getClass().getDeclaredMethod("disconnect").invoke(connection);
                } catch (InvocationTargetException notRegistered) {
                    // Another tool has the connection, so there is nothing to give up.
                }
                connectionThread.quitSafely();
                // `android layout` leaves a helper that holds the connection until it is stopped.
                if (!stoppedHelper) {
                    exec("am", "force-stop", CLI_HELPER);
                    stoppedHelper = true;
                } else if (SystemClock.uptimeMillis() > end) {
                    throw new Failure("another tool is reading the screen, such as a connected test or"
                            + " uiautomator. Try again when it is done. (" + e.getCause() + ")");
                }
                SystemClock.sleep(200);
            }
        }
        AccessibilityServiceInfo info = ui.getServiceInfo();
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        ui.setServiceInfo(info);
        end = SystemClock.uptimeMillis() + 3_000;
        while (elements(false).isEmpty() && SystemClock.uptimeMillis() < end) SystemClock.sleep(20);
    }

    private static Object newConnection() throws Exception {
        return Class.forName("android.app.UiAutomationConnection").getDeclaredConstructor().newInstance();
    }

    /** The constructor is hidden, and gained a display id in Android 14. */
    private static UiAutomation newUiAutomation(Looper looper) throws Exception {
        Class<?> type = Class.forName("android.app.IUiAutomationConnection");
        if (Build.VERSION.SDK_INT >= 34) {
            return UiAutomation.class.getDeclaredConstructor(int.class, Looper.class, type)
                    .newInstance(0, looper, connection);
        }
        return UiAutomation.class.getDeclaredConstructor(Looper.class, type).newInstance(looper, connection);
    }

    private static void disconnect() {
        if (ui == null) return;
        try {
            UiAutomation.class.getDeclaredMethod("disconnect").invoke(ui);
        } catch (Exception e) {
            // Still holding the connection would lock every other tool out, so give it up by exiting.
            e.printStackTrace();
            System.exit(1);
        }
        ui = null;
        connectionThread.quitSafely();
    }

    // ---- Commands ----

    /** Runs one command. Returns whether the screen is worth printing after it. */
    private static boolean run(String command, PrintStream out) throws Exception {
        int space = command.indexOf(' ');
        String verb = space < 0 ? command : command.substring(0, space);
        String rest = space < 0 ? "" : command.substring(space + 1);
        long option = -1;
        int colon = verb.indexOf(':');
        if (colon > 0) {
            try {
                option = Long.parseLong(verb.substring(colon + 1));
            } catch (NumberFormatException e) {
                throw new Failure("expected a number after the colon");
            }
            verb = verb.substring(0, colon);
        }
        switch (verb) {
            case "tap":
                press(required(rest), 50, 1);
                break;
            case "double":
                press(required(rest), 40, 2);
                break;
            case "long":
                extendDeadline(Math.max(option, 0));
                press(required(rest), option < 0 ? 800 : option, 1);
                break;
            case "set": {
                int equals = rest.indexOf('=');
                if (equals < 1) throw new Failure("write it as: set LABEL=VALUE");
                setText(rest.substring(0, equals), rest.substring(equals + 1));
                break;
            }
            case "type":
                typeKeys(required(rest));
                break;
            case "press":
                pressSoftKey(required(rest));
                break;
            case "enter":
                imeAction();
                break;
            case "key": {
                int code = KeyEvent.keyCodeFromString(required(rest).toUpperCase(Locale.ROOT));
                if (code == KeyEvent.KEYCODE_UNKNOWN) throw new Failure("no such key; see KeyEvent.KEYCODE_*");
                key(code);
                break;
            }
            case "back":
                key(KeyEvent.KEYCODE_BACK);
                break;
            case "home":
                key(KeyEvent.KEYCODE_HOME);
                break;
            case "scroll": {
                String[] parts = required(rest).split(" ", 2);
                if (!scroll(parts[0], scrollable(parts.length > 1 ? parts[1] : null), false)) {
                    out.println("already at the end");
                }
                break;
            }
            case "find":
                scrollTo(required(rest));
                break;
            case "swipe": {
                Matcher points = Pattern.compile("(\\d+),(\\d+) (\\d+),(\\d+)").matcher(rest);
                if (!points.matches()) throw new Failure("write it as: swipe X,Y X,Y");
                extendDeadline(Math.max(option, 0));
                gesture(number(points, 1), number(points, 2), number(points, 3), number(points, 4),
                        option < 0 ? 300 : option);
                break;
            }
            case "wait":
                waitFor(required(rest), true, option < 0 ? DEFAULT_WAIT_MS : option * 1000);
                break;
            case "gone":
                waitFor(required(rest), false, option < 0 ? DEFAULT_WAIT_MS : option * 1000);
                break;
            case "launch":
                launch(required(rest));
                break;
            case "shot":
                screenshot(required(rest), out);
                return false;
            default:
                throw new Failure("unknown command; scripts/drive --help lists them");
        }
        settle();
        return true;
    }

    private static String required(String argument) throws Failure {
        if (argument.isEmpty()) throw new Failure("needs an argument; see scripts/drive --help");
        return argument;
    }

    private static int number(Matcher matcher, int group) {
        return Integer.parseInt(matcher.group(group));
    }

    private static void press(String target, long holdMs, int times) throws Exception {
        int[] point = pointOf(target);
        for (int i = 0; i < times; i++) {
            if (i > 0) SystemClock.sleep(80);
            gesture(point[0], point[1], point[0], point[1], holdMs);
        }
    }

    private static int[] pointOf(String target) throws Exception {
        Matcher point = POINT.matcher(target);
        if (point.matches()) return new int[] {number(point, 1), number(point, 2)};
        Element element = one(target, true);
        AccessibilityNodeInfo control = clickableOf(element.node);
        if (!element.node.isEnabled() || (control != null && !control.isEnabled())) throw new Failure("it is disabled");
        AccessibilityWindowInfo cover = coverOf(element);
        if (cover != null && cover.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
            key(KeyEvent.KEYCODE_BACK);
            settle();
            // Without the keyboard more fits on screen, so an index can mean another element.
            if (INDEXED.matcher(target).matches()) {
                throw new Failure("the keyboard was over it and is closed now; check the index and try again");
            }
            element = one(target, true);
            cover = coverOf(element);
        }
        if (cover != null) throw new Failure("it is behind another window");
        AccessibilityNodeInfo list = listOf(element.node);
        if (list != null && isUnderBar(element, list)) {
            // An index can mean another element once the list has moved, so do not follow one.
            boolean indexed = INDEXED.matcher(target).matches();
            if (!indexed) {
                centre(element);
                element = one(target, true);
                list = listOf(element.node);
            }
            if (indexed || (list != null && isUnderBar(element, list))) {
                throw new Failure("it is under a bar; scroll it clear, or tap a point as X,Y");
            }
        }
        if (list == null && isUnderBar(element, null)) {
            notes.add("\"" + target + "\" overlaps another element; check that the tap reached it");
        }
        return new int[] {element.bounds.centerX(), element.bounds.centerY()};
    }

    private static AccessibilityNodeInfo listOf(AccessibilityNodeInfo node) {
        for (AccessibilityNodeInfo n = node.getParent(); n != null; n = n.getParent()) if (n.isScrollable()) return n;
        return null;
    }

    /**
     * Whether something outside an element's list lies over its centre, such as a bottom bar: a list
     * runs on underneath one, and Android reports what is there as visible. Nothing says which of two
     * overlapping nodes is on top, but between a list's item and a bar it is the bar.
     */
    private static boolean isUnderBar(Element element, AccessibilityNodeInfo list) {
        List<AccessibilityNodeInfo> around = new ArrayList<>();
        AccessibilityNodeInfo inner = list == null ? element.node : list;
        for (AccessibilityNodeInfo n = inner; n != null; n = n.getParent()) around.add(n);
        Rect window = new Rect();
        element.window.getBoundsInScreen(window);
        long largestBar = (long) window.width() * window.height() / 2;
        AccessibilityNodeInfo top = around.get(around.size() - 1);
        return hasBarAt(top, element.bounds.centerX(), element.bounds.centerY(), inner, around, largestBar);
    }

    private static boolean hasBarAt(AccessibilityNodeInfo node, int x, int y, AccessibilityNodeInfo list,
            List<AccessibilityNodeInfo> around, long largestBar) {
        if (node == null || node.equals(list)) return false;
        // What scrolls lies under what does not.
        if (!around.contains(node) && node.isScrollable()) return false;
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        if (!r.contains(x, y)) return false;
        boolean isBar = !around.contains(node) && (long) r.width() * r.height() < largestBar;
        if (isBar && node.isVisibleToUser() && showsSomething(node)) return true;
        for (int i = 0; i < node.getChildCount(); i++) {
            if (hasBarAt(node.getChild(i), x, y, list, around, largestBar)) return true;
        }
        return false;
    }

    private static boolean showsSomething(AccessibilityNodeInfo node) {
        if (node == null) return false;
        if (node.isClickable() || !oneLine(node.getText()).isEmpty()) return true;
        if (!oneLine(node.getContentDescription()).isEmpty()) return true;
        for (int i = 0; i < node.getChildCount(); i++) if (showsSomething(node.getChild(i))) return true;
        return false;
    }

    /** Drags a list so that an element in it comes to the list's middle, as far as the list goes. */
    private static void centre(Element element) throws Exception {
        for (AccessibilityNodeInfo n = element.node.getParent(); n != null; n = n.getParent()) {
            if (!n.isScrollable() || !scrollsVertically(n)) continue;
            Element list = new Element(n, element.window, null);
            int limit = list.bounds.height() / 3;
            int dy = list.bounds.centerY() - element.bounds.centerY();
            drag(list, 0, Math.max(-limit, Math.min(limit, dy)), 300);
            settle();
            return;
        }
    }

    private static boolean scrollsVertically(AccessibilityNodeInfo node) {
        List<AccessibilityAction> actions = node.getActionList();
        if (actions.contains(AccessibilityAction.ACTION_SCROLL_DOWN)) return true;
        if (actions.contains(AccessibilityAction.ACTION_SCROLL_UP)) return true;
        if (actions.contains(AccessibilityAction.ACTION_SCROLL_LEFT)) return false;
        if (actions.contains(AccessibilityAction.ACTION_SCROLL_RIGHT)) return false;
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        return r.height() >= r.width();
    }

    /**
     * Drags a list by up to (dx, dy) along a path whose ends are on the list itself. A drag that starts
     * on a bar over the list would press or swipe the bar.
     */
    private static void drag(Element list, int dx, int dy, long durationMs) throws Failure {
        Rect r = clearOfKeyboard(list.bounds);
        double[] across = {0.5, 0.25, 0.75, 0.1, 0.9};
        for (double length = 1; Math.abs(dx * length) + Math.abs(dy * length) >= SHORTEST_DRAG; length *= 0.7) {
            int x2 = (int) (dx * length / 2);
            int y2 = (int) (dy * length / 2);
            for (double along : across) {
                for (double side : across) {
                    int x = r.left + (int) (r.width() * (dx == 0 ? side : along));
                    int y = r.top + (int) (r.height() * (dx == 0 ? along : side));
                    boolean inside = r.contains(x - x2, y - y2) && r.contains(x + x2, y + y2);
                    if (!inside || isBarAt(list, x - x2, y - y2) || isBarAt(list, x + x2, y + y2)) continue;
                    gesture(x - x2, y - y2, x + x2, y + y2, durationMs);
                    return;
                }
            }
        }
        throw new Failure("a bar covers too much of the list to scroll it");
    }

    /** The window drawn over an element's centre, if there is one. */
    private static AccessibilityWindowInfo coverOf(Element element) {
        for (AccessibilityWindowInfo window : ui.getWindows()) {
            if (window.getLayer() <= element.window.getLayer()) continue;
            if (window.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
            Rect area = new Rect();
            window.getBoundsInScreen(area);
            if (area.contains(element.bounds.centerX(), element.bounds.centerY())) return window;
        }
        return null;
    }

    private static void setText(String label, String value) throws Exception {
        AccessibilityNodeInfo field = fieldNamed(label);
        Bundle arguments = new Bundle();
        arguments.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)) {
            throw new Failure("the field refused the text");
        }
    }

    /**
     * The text field with a label, or at a point. Older layouts put the label next to the field, where
     * nothing ties the two together, so then the label only works if the screen has a single field.
     */
    private static AccessibilityNodeInfo fieldNamed(String label) throws Exception {
        List<AccessibilityNodeInfo> fields = new ArrayList<>();
        Matcher point = POINT.matcher(label);
        boolean isPoint = point.matches();
        for (Element element : elements(false)) {
            if (!element.node.isEditable()) continue;
            if (isPoint && element.bounds.contains(number(point, 1), number(point, 2))) return element.node;
            fields.add(element.node);
        }
        if (isPoint) throw new Failure("there is no text field at that point");
        AccessibilityNodeInfo field = fieldOf(one(label, false).node);
        if (field != null) return field;
        if (fields.size() == 1) {
            notes.add("filled the only field on the screen; \"" + label + "\" is next to it, not its label");
            return fields.get(0);
        }
        throw new Failure("\"" + label + "\" is not a text field; give the field's point: set X,Y=VALUE");
    }

    /** The text field an element is, or is the label of. */
    private static AccessibilityNodeInfo fieldOf(AccessibilityNodeInfo node) {
        for (AccessibilityNodeInfo n = node; n != null; n = n.getParent()) if (n.isEditable()) return n;
        return null;
    }

    private static AccessibilityNodeInfo focusedField() throws Failure {
        AccessibilityNodeInfo field = ui.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (field == null || !field.isEditable()) throw new Failure("no text field has the focus; tap one first");
        return field;
    }

    /** Types like a hardware keyboard: the app sees one change per character. */
    private static void typeKeys(String text) throws Exception {
        focusedField();
        KeyEvent[] events = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray());
        if (events == null) throw new Failure("a keyboard cannot type some of these characters; use set");
        extendDeadline(events.length * 50L);
        for (KeyEvent event : events) inject(KeyEvent.changeTimeRepeat(event, SystemClock.uptimeMillis(), 0));
    }

    /** Taps a key of the on-screen keyboard. */
    private static void pressSoftKey(String label) throws Exception {
        List<Element> keys = new ArrayList<>();
        for (Element element : elements(true)) {
            if (element.window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) keys.add(element);
        }
        if (keys.isEmpty()) throw new Failure("the on-screen keyboard is not showing");
        for (Element key : keys) {
            if (key.text.equalsIgnoreCase(label) || key.description.equalsIgnoreCase(label)) {
                gesture(key.bounds.centerX(), key.bounds.centerY(), key.bounds.centerX(), key.bounds.centerY(), 50);
                return;
            }
        }
        List<String> labels = new ArrayList<>();
        for (Element key : keys) if (!labels.contains(key.label())) labels.add(key.label());
        throw new Failure("no such key. Keys: " + String.join(" ", labels));
    }

    private static void imeAction() throws Exception {
        AccessibilityNodeInfo field = focusedField();
        if (Build.VERSION.SDK_INT < 30 || !field.performAction(AccessibilityAction.ACTION_IME_ENTER.getId())) {
            key(KeyEvent.KEYCODE_ENTER);
        }
    }

    private static Element scrollable(String label) throws Exception {
        if (label != null) {
            Element inside = one(label, false);
            for (AccessibilityNodeInfo n = inside.node; n != null; n = n.getParent()) {
                if (n.isScrollable()) return new Element(n, inside.window, null);
            }
            throw new Failure("\"" + label + "\" is not in a list that scrolls");
        }
        // A list can take a moment to say that it scrolls, such as while its screen opens.
        long end = SystemClock.uptimeMillis() + 2_000;
        while (true) {
            Element largest = null;
            for (Element element : elements(false)) {
                if (!element.node.isScrollable()) continue;
                if (largest == null || area(element) > area(largest)) largest = element;
            }
            if (largest != null) return largest;
            if (SystemClock.uptimeMillis() > end) throw new Failure("nothing on this screen scrolls");
            SystemClock.sleep(50);
        }
    }

    private static long area(Element element) {
        return (long) element.bounds.width() * element.bounds.height();
    }

    /** Drags a list by two thirds of its size. Returns whether anything moved. */
    private static boolean scroll(String direction, Element list, boolean searching) throws Exception {
        Rect r = clearOfKeyboard(list.bounds);
        int dx = 0;
        int dy = 0;
        switch (direction) {
            case "down": dy = -r.height() * 2 / 3; break;
            case "up": dy = r.height() * 2 / 3; break;
            case "right": dx = -r.width() * 2 / 3; break;
            case "left": dx = r.width() * 2 / 3; break;
            default: throw new Failure("scroll down, up, left or right");
        }
        String before = contentOf(list.node);
        List<String> labelsBefore = labelsIn(list.node);
        drag(list, dx, dy, searching ? 150 : 300);
        if (searching) {
            // The drag ends without a fling, so what came into view can be read right away.
            SystemClock.sleep(40);
            clearCache();
            list.node.refresh();
            // At its end a list springs back, which moves its items for a moment but shows no others.
            if (!labelsIn(list.node).equals(labelsBefore)) return true;
        }
        settle();
        list.node.refresh();
        return !contentOf(list.node).equals(before);
    }

    private static boolean isBarAt(Element list, int x, int y) {
        List<AccessibilityNodeInfo> around = new ArrayList<>();
        for (AccessibilityNodeInfo n = list.node; n != null; n = n.getParent()) around.add(n);
        long half = area(new Element(around.get(around.size() - 1), list.window, null)) / 2;
        return hasBarAt(around.get(around.size() - 1), x, y, list.node, around, half);
    }

    private static Rect clearOfKeyboard(Rect area) throws Failure {
        Rect clear = new Rect(area);
        for (AccessibilityWindowInfo window : ui.getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
            Rect keyboard = new Rect();
            window.getBoundsInScreen(keyboard);
            if (Rect.intersects(clear, keyboard)) clear.bottom = keyboard.top;
        }
        if (clear.height() < area.height() / 5) throw new Failure("the keyboard covers the list; close it with: back");
        return clear;
    }

    private static boolean canScroll(AccessibilityNodeInfo list, String direction) {
        List<AccessibilityAction> actions = list.getActionList();
        boolean on = actions.contains(AccessibilityAction.ACTION_SCROLL_FORWARD);
        boolean back = actions.contains(AccessibilityAction.ACTION_SCROLL_BACKWARD);
        if (!on && !back) return true;
        return direction.equals("down") ? on : back;
    }

    private static List<String> labelsIn(AccessibilityNodeInfo node) {
        List<String> labels = new ArrayList<>();
        if (node == null) return labels;
        labels.add(oneLine(node.getText()) + oneLine(node.getContentDescription()));
        for (int i = 0; i < node.getChildCount(); i++) labels.addAll(labelsIn(node.getChild(i)));
        return labels;
    }

    /** What a list shows and where, without the rest of the screen, which can change by itself. */
    private static String contentOf(AccessibilityNodeInfo node) {
        if (node == null) return "";
        StringBuilder all = new StringBuilder(oneLine(node.getText())).append(oneLine(node.getContentDescription()));
        Rect r = new Rect();
        node.getBoundsInScreen(r);
        all.append(r.toShortString());
        for (int i = 0; i < node.getChildCount(); i++) all.append(contentOf(node.getChild(i)));
        return all.toString();
    }

    private static void scrollTo(String label) throws Exception {
        extendDeadline(FIND_LIMIT_MS);
        long end = SystemClock.uptimeMillis() + FIND_LIMIT_MS;
        for (String direction : new String[] {"down", "up"}) {
            Set<String> seen = new HashSet<>();
            int nothingNew = 0;
            while (true) {
                if (comesIntoView(label)) return;
                checkClient();
                if (SystemClock.uptimeMillis() > end) throw new Failure("not found in 60 s of scrolling");
                Element list = scrollable(null);
                // Pulling a list on at its top can refresh it, so stop where it says that it ends.
                if (!canScroll(list.node, direction)) break;
                // For a list that never says so: two scrolls in a row that show nothing new.
                nothingNew = seen.addAll(labelsIn(list.node)) ? 0 : nothingNew + 1;
                if (nothingNew == 2 || !scroll(direction, list, true)) break;
            }
        }
        one(label, false);
    }

    /** Whether a label shows and stays: at a list's edge the next small shift would hide it again. */
    private static boolean comesIntoView(String label) throws Exception {
        if (matches(label, false).isEmpty()) return false;
        // The search does not wait for the screen after each scroll, so look again once it is still.
        settle();
        List<Element> found = matches(label, false);
        if (found.isEmpty()) return false;
        Element element = found.get(0);
        AccessibilityNodeInfo list = listOf(element.node);
        if (list == null) return true;
        Rect r = new Rect();
        list.getBoundsInScreen(r);
        int edge = scrollsVertically(list) ? r.height() / 10 : 0;
        boolean atEdge = element.bounds.top < r.top + edge || element.bounds.bottom > r.bottom - edge;
        if (!atEdge && !isUnderBar(element, list)) return true;
        // At the end of the list it stays at the edge, and that is as good as it gets.
        centre(element);
        return !matches(label, false).isEmpty();
    }

    private static void waitFor(String label, boolean present, long limitMs) throws Exception {
        extendDeadline(limitMs);
        long end = SystemClock.uptimeMillis() + limitMs;
        int absent = 0;
        while (true) {
            boolean shows = !matches(label, false).isEmpty();
            if (shows && present) return;
            // One read can miss an element, so gone needs two in a row that read the whole screen.
            absent = shows || incomplete ? 0 : absent + 1;
            if (!present && absent == 2) return;
            if (SystemClock.uptimeMillis() > end) {
                String problem = present ? "did not appear" : shows ? "is still there" : "the app does not answer";
                throw new Failure(problem + " after " + limitMs / 1000 + " s");
            }
            checkClient();
            SystemClock.sleep(50);
        }
    }

    private static void launch(String target) throws Exception {
        String activity = target;
        if (!target.contains("/")) {
            String[] lines = exec("cmd", "package", "resolve-activity", "--brief", "-c",
                    "android.intent.category.LAUNCHER", target).trim().split("\n");
            activity = lines[lines.length - 1].trim();
            if (!activity.contains("/")) throw new Failure("no app with a launcher icon has that name");
        }
        shownApps.add(activity.substring(0, activity.indexOf('/')));
        String result = exec("cmd", "activity", "start-activity", "-W", "-n", activity);
        if (!result.contains("Status: ok")) throw new Failure(oneLine(result));
        // Android reports the start before the window has the focus. A dialog may keep it, so go on anyway.
        String app = activity.substring(0, activity.indexOf('/'));
        long end = SystemClock.uptimeMillis() + 3_000;
        while (SystemClock.uptimeMillis() < end) {
            AccessibilityNodeInfo root = ui.getRootInActiveWindow();
            if (root != null && app.contentEquals(root.getPackageName())) break;
            SystemClock.sleep(50);
        }
        // A screen that opens fills in piece by piece.
        settle(2 * QUIET_MS);
    }

    private static void screenshot(String hostPath, PrintStream out) throws Exception {
        Bitmap bitmap = ui.takeScreenshot();
        if (bitmap == null) throw new Failure("Android refused; the screen may be off or show protected content");
        File file = File.createTempFile("segue-shot", ".png", new File("/data/local/tmp"));
        try (FileOutputStream stream = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream);
        }
        // scripts/drive fetches the file and prints where it put it.
        out.println("\u0001" + file.getPath() + "\u0001" + hostPath);
    }

    // ---- Finding elements ----

    /**
     * The element a label names. LABEL is a whole text or description, ~LABEL a part of one, and
     * LABEL#2 the second match. Several matches are an error, so a tap never lands on a guess.
     */
    private static Element one(String label, boolean forTap) throws Exception {
        List<Element> found = matches(label, forTap);
        if (found.size() == 1) return found.get(0);
        StringBuilder message = new StringBuilder();
        if (!found.isEmpty()) {
            message.append(found.size()).append(" elements match; add #1, #2, ... or use X,Y:");
            for (int i = 0; i < found.size(); i++) {
                message.append("\n  #").append(i + 1).append("  ").append(found.get(i).describe());
            }
            throw new Failure(message.toString());
        }
        message.append("nothing on screen has that label");
        if (!label.startsWith("~")) {
            List<Element> partial = matches("~" + label, forTap);
            if (!partial.isEmpty()) message.append("; use ~").append(label).append(" for a part of one:");
            for (Element element : partial) message.append("\n  ").append(element.describe());
        }
        throw new Failure(message.toString());
    }

    private static List<Element> matches(String label, boolean forTap) {
        List<Element> all = allMatches(label, forTap);
        Matcher indexed = INDEXED.matcher(label);
        if (!all.isEmpty() || !indexed.matches()) return all;
        all = allMatches(indexed.group(1), forTap);
        int index = number(indexed, 2);
        return index >= 1 && index <= all.size() ? all.subList(index - 1, index) : new ArrayList<>();
    }

    private static List<Element> allMatches(String label, boolean forTap) {
        List<Element> exact = new ArrayList<>();
        List<Element> anyCase = new ArrayList<>();
        List<Element> partial = new ArrayList<>();
        String part = label.length() > 1 && label.startsWith("~") ? label.substring(1) : null;
        for (Element element : elements(false)) {
            if (element.isNamed(label)) exact.add(element);
            else if (element.isNamedIgnoringCase(label)) anyCase.add(element);
            else if (part != null && element.isPartlyNamed(part)) partial.add(element);
        }
        List<Element> found = !exact.isEmpty() ? exact : !anyCase.isEmpty() ? anyCase : partial;
        if (found.size() < 2) return found;
        // A row and the text in it are one thing to tap, so keep one element for each thing.
        List<Element> distinct = new ArrayList<>();
        List<AccessibilityNodeInfo> targets = new ArrayList<>();
        List<Element> tappable = new ArrayList<>();
        for (Element element : found) {
            AccessibilityNodeInfo target = forTap ? controlOf(element.node) : fieldOf(element.node);
            if (target != null && targets.contains(target)) continue;
            if (target != null) {
                targets.add(target);
                tappable.add(element);
            }
            distinct.add(element);
        }
        // A tab and the title of its page often share a label; only one of them does anything.
        return tappable.isEmpty() ? distinct : tappable;
    }

    /** The selected tab counts: it is not clickable, but it is the tab, unlike the page's title. */
    private static boolean isControl(AccessibilityNodeInfo node) {
        return node.isClickable() || node.isCheckable() || node.isEditable() || node.isSelected();
    }

    private static AccessibilityNodeInfo controlOf(AccessibilityNodeInfo node) {
        for (AccessibilityNodeInfo n = node; n != null; n = n.getParent()) if (isControl(n)) return n;
        return null;
    }

    private static AccessibilityNodeInfo clickableOf(AccessibilityNodeInfo node) {
        for (AccessibilityNodeInfo n = node; n != null; n = n.getParent()) if (n.isClickable()) return n;
        return null;
    }

    /** Whether the last read missed part of an app, which happens while the app does not answer. */
    private static boolean incomplete;

    private static List<Element> elements(boolean withKeyboard) {
        clearCache();
        incomplete = false;
        List<Element> found = new ArrayList<>();
        for (AccessibilityWindowInfo window : ui.getWindows()) {
            if (window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD && !withKeyboard) continue;
            if (isStatusOrNavigationBar(window)) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root != null) shownApps.add(String.valueOf(root.getPackageName()));
            collect(root, window, null, found);
        }
        // Between two activities Android can list no window at all.
        if (found.isEmpty()) incomplete = true;
        return found;
    }

    /** System windows hold dialogs and the notification shade too, so only the thin bars are left out. */
    private static boolean isStatusOrNavigationBar(AccessibilityWindowInfo window) {
        if (window.getType() != AccessibilityWindowInfo.TYPE_SYSTEM) return false;
        Rect r = new Rect();
        window.getBoundsInScreen(r);
        return Math.min(r.width(), r.height()) * 4 < Math.max(r.width(), r.height());
    }

    private static void collect(AccessibilityNodeInfo node, AccessibilityWindowInfo window, Element control,
            List<Element> found) {
        if (node == null) {
            if (window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) incomplete = true;
            return;
        }
        Element inner = control;
        // A hidden parent can have children that show: Segue hides its Library pager, not the pages.
        if (node.isVisibleToUser()) {
            Element element = new Element(node, window, control);
            found.add(element);
            if (element.isControl()) inner = element;
        }
        for (int i = 0; i < node.getChildCount(); i++) collect(node.getChild(i), window, inner, found);
    }

    private static void clearCache() {
        if (Build.VERSION.SDK_INT >= 34) ui.clearCache();
        else ui.setServiceInfo(ui.getServiceInfo());
    }

    // ---- Input ----

    private static void gesture(int fromX, int fromY, int toX, int toY, long durationMs) throws Failure {
        long down = SystemClock.uptimeMillis();
        touch(down, MotionEvent.ACTION_DOWN, fromX, fromY);
        // The app has the touch only now, and a long press counts from here.
        long start = SystemClock.uptimeMillis();
        boolean moves = fromX != toX || fromY != toY;
        long elapsed;
        while ((elapsed = SystemClock.uptimeMillis() - start) < durationMs) {
            if (moves) {
                float done = (float) elapsed / durationMs;
                touch(down, MotionEvent.ACTION_MOVE, fromX + (toX - fromX) * done, fromY + (toY - fromY) * done);
            }
            SystemClock.sleep(8);
        }
        if (moves) {
            touch(down, MotionEvent.ACTION_MOVE, toX, toY);
            // Lifting a finger that has stopped scrolls exactly this far, without a fling.
            SystemClock.sleep(60);
            touch(down, MotionEvent.ACTION_MOVE, toX, toY);
        }
        touch(down, MotionEvent.ACTION_UP, toX, toY);
    }

    private static void touch(long down, int action, float x, float y) throws Failure {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        inject(event);
        event.recycle();
    }

    private static void key(int code) throws Failure {
        long down = SystemClock.uptimeMillis();
        inject(new KeyEvent(down, down, KeyEvent.ACTION_DOWN, code, 0));
        inject(new KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0));
    }

    private static void inject(android.view.InputEvent event) throws Failure {
        if (!ui.injectInputEvent(event, true)) throw new Failure("Android refused the input");
    }

    // ---- What the caller sees ----

    /** Waits until the screen has been the same for a moment, so the next step sees where this one led. */
    private static void settle() {
        settle(QUIET_MS);
    }

    private static void settle(long quietMs) {
        long end = SystemClock.uptimeMillis() + SETTLE_LIMIT_MS;
        String last = signature();
        long since = SystemClock.uptimeMillis();
        while (SystemClock.uptimeMillis() - since < quietMs && SystemClock.uptimeMillis() < end) {
            SystemClock.sleep(40);
            String now = signature();
            if (!now.equals(last)) {
                last = now;
                since = SystemClock.uptimeMillis();
            }
        }
    }

    private static String signature() {
        StringBuilder all = new StringBuilder();
        for (Element element : elements(true)) {
            all.append(element.describe()).append(element.bounds.toShortString());
        }
        return all.toString();
    }

    private static void printScreen(PrintStream out) {
        AccessibilityNodeInfo root = ui.getRootInActiveWindow();
        out.println("# " + (root == null ? "no active window" : root.getPackageName())
                + (keyboardShows() ? ", keyboard open" : ""));
        for (Element element : elements(false)) if (element.isWorthShowing()) out.println(element.describe());
        if (incomplete) out.println("note: part of the screen could not be read; the app may be busy or stuck");
    }

    private static boolean keyboardShows() {
        for (AccessibilityWindowInfo window : ui.getWindows()) {
            if (window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) return true;
        }
        return false;
    }

    private static void recallCrashNotes() {
        try {
            List<String> lines = Files.readAllLines(CRASH_NOTES.toPath());
            crashesSeen = Double.parseDouble(lines.get(0));
            shownApps.addAll(lines.subList(1, lines.size()));
        } catch (IOException | RuntimeException noneYet) {
            // The first driver on this device.
        }
    }

    private static void saveCrashNotes() throws IOException {
        List<String> lines = new ArrayList<>(shownApps);
        lines.add(0, String.valueOf(crashesSeen));
        Files.write(CRASH_NOTES.toPath(), lines);
    }

    /** Prints the crashes since the last look. Returns whether an app that was on screen is among them. */
    private static boolean printCrashes(PrintStream out) throws Exception {
        String since = String.format(Locale.ROOT, "%.3f", crashesSeen);
        crashesSeen = System.currentTimeMillis() / 1000.0;
        Process process = start("logcat", "-d", "-v", "raw", "-b", "crash", "-T", since);
        String log = outputOf(process);
        if (process.waitFor() != 0) throw new IOException("logcat: " + log);
        List<String> lines = new ArrayList<>();
        boolean onScreen = false;
        for (String line : log.split("\n")) {
            if (line.startsWith("--------- ") || line.trim().isEmpty()) continue;
            lines.add(line);
            Matcher process1 = CRASHED_PROCESS.matcher(line);
            if (process1.find()) {
                String name = process1.group(1) != null ? process1.group(1) : process1.group(2);
                onScreen |= shownApps.contains(name.split(":")[0]);
            }
        }
        if (lines.isEmpty()) return false;
        out.println(onScreen ? "CRASHED" : "note: an app in the background crashed");
        for (String line : lines.subList(0, Math.min(lines.size(), onScreen ? 15 : 3))) out.println("  " + line);
        return onScreen;
    }

    private static String exec(String... command) throws IOException {
        return outputOf(start(command));
    }

    private static Process start(String... command) throws IOException {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        process.getOutputStream().close();
        return process;
    }

    private static String outputOf(Process process) throws IOException {
        StringBuilder output = new StringBuilder();
        BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), "UTF-8"));
        for (String line; (line = reader.readLine()) != null; ) output.append(line).append('\n');
        return output.toString();
    }

    private static String oneLine(CharSequence text) {
        return text == null ? "" : text.toString().replace('\n', ' ').trim();
    }

    private static String unescape(String line) throws IOException {
        if (line == null) throw new IOException("the client went away");
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\' && i + 1 < line.length()) {
                c = line.charAt(++i);
                if (c == 'n') c = '\n';
                if (c == 'r') c = '\r';
            }
            text.append(c);
        }
        return text.toString();
    }
}
