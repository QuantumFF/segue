---
name: emulator
description: >-
  Run Segue on the agents' own Android emulator: install a build, reproduce a bug, tap through
  the app, take screenshots, run connected tests or benchmarks. Use before any adb or on-device
  Gradle task.
---

# Agents' emulator

The user runs Segue on their own emulator (`segue_pixel`) or phone while you work, signed in to
their real Navidrome server, and agents in other worktrees run their own emulators. Each checkout
gets its own copy of one shared template emulator, and this session's `ANDROID_SERIAL` already points
at it: `adb` and Gradle's install and connected tasks target it, so leave the device unspecified.
A hook refuses commands that name any other device, except the Symfonium reference below. Subagents
in this session share its emulator.

## Steps

1. **Boot**: `scripts/agent-emulator` prints the serial once the emulator is up, usually within
   seconds. It reuses a running one, and every fresh start is a clean state. Give the command a
   10-minute timeout: after an emulator update it first rebuilds the template, and other agents
   wait for that. If it reports too little memory or the emulator limit, wait for a build or
   another worktree's emulator to finish, or ask the user.
2. **Install**: `./gradlew :app:installDebug`, then
   `adb shell am start -n com.quantumff.segue.debug/com.quantumff.segue.MainActivity`.
3. **Drive**: `scripts/drive` prints the screen, one element per line as `X,Y  label  [state]`. Give it
   commands and it runs them in order, waits for the screen to settle after each, and prints where
   they led. `scripts/drive --help` lists them. Put every step you are sure of in one call, which also
   keeps a subagent's taps from landing in between:

   ```sh
   scripts/drive "launch com.quantumff.segue.debug" "tap Library" "find Fairytale" "tap Fairytale"
   ```

   It exits 1 when a step fails or the app crashes, and says why. A label has to match in full;
   `~part` matches a part. Read its output before taking a screenshot; take one
   (`scripts/drive "shot shot.png"`) only when the question is visual.
4. **Get a library**: start Segue on the sample library, signed in and synced in about 5 seconds:

   ```sh
   scripts/drive "launch com.quantumff.segue.debug/com.quantumff.segue.sample.SampleLibraryActivity" \
     "wait:30 Library"
   ```

   The debug app serves it to itself, so it is the same every time and depends on nobody's server.
   Segue still goes offline when the emulator does. It has 69 invented albums, playlists, favorites, lyrics and playable songs. *Three Discs*, *No Cover*,
   *Various Shores* (a compilation), *Sixty Songs* and the albums with long, Japanese and Arabic
   titles are there to break layouts. What you change stays until the app's data is cleared. To add a
   case, edit `SampleLibrary.kt` in `app/src/debug`.

   Use the demo server only for what a real server decides, such as transcoding or signing in. Sign in
   only to `https://demo.navidrome.org` as `demo`/`demo`, and read the server field on the login
   screen before connecting:

   ```sh
   scripts/drive "set Server address=https://demo.navidrome.org" "set Username=demo" \
     "set Password=demo" "tap Connect" "wait:60 Library"
   ```

5. **Stop**: `scripts/agent-emulator stop` when you are done. Everything on the emulator is gone.

The emulator has a Pixel 8's layout at two thirds of its resolution (720x1600 at 280 dpi), so read
tap coordinates from `scripts/drive`, never from another device's screenshot. Google's own apps,
Play services included, are switched off; `adb shell pm enable <package>` brings one back. An
emulator left alone for half a minute is compressed, so the first command after a pause is slower:
run a journey once before you time it.

Done when every on-device claim you report rests on a dump or screenshot from this emulator.

## Symfonium reference

`emulator-5556` (AVD `symfonium_ref`) runs Symfonium, for studying its UX. The user boots it and
signs it in; if `adb devices` does not list it, ask them to start it.

- Name it in every command: `adb -s emulator-5556 …`, or `ANDROID_SERIAL=emulator-5556
  scripts/drive`. Segue and Gradle stay on this checkout's emulator.
- Only observe the running app: tap, swipe, screenshot, record, dump the UI. Leave its installed
  apps, app data, Google account and Play Store as they are, and leave it running.
- One agent at a time: two would tap over each other.
