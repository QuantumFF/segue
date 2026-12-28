# Segue: design spec

Implementation agents follow this file exactly. If something is not covered here, use the closest pattern in this file and stay consistent with it. Do not invent new visual styles.
Values are in dp/sp unless noted. "Feishin" values come from its v1.17.0 renderer source (theme tokens, CSS modules).

## 1. Principles

- **Content first, chrome last.** Album art and titles carry the color. Neutral gray surfaces, no decorative gradients, no card borders, no shadows on list content.
- **Feishin's look, Symfonium's hands.** Visual language comes from Feishin (dark neutral palette, heavy 800-weight titles, album-art hero headers, blurred-art player, table-like track lists). Mobile ergonomics come from Symfonium (gesture-driven mini player and Now Playing, swipe actions in the queue, a customisable home, dense readable lists).
- **Dense but calm.** 56dp rows, 1-line metadata, muted secondary text. One accent color, used sparingly: the active track, favorites, selected state. The main play buttons are Feishin's: white with a black icon, or black with a white icon in the light theme.
- **Cheap to draw.** No real-time blur, no shadows inside scrolling lists, cover art fetched at display size. Animate with transform and alpha only.
- **Offline is first-class.** Every screen renders from Room. Network problems show up as a small status chip, not as a blocking error (ADR-0001).

| Taken from Feishin | Taken from Symfonium |
|---|---|
| Palette (#0C0C0C bg, #141414 surface, #3574FC accent), Inter font | Mini player: swipe to skip, drag up to expand; multi-select with a toolbar in thumb reach |
| Hero header: art + 800-weight title, tinted with the art color or blurred art behind it | Now Playing art gestures; swipe up opens the queue |
| Header bar that fades in on scroll, with title and play button | Queue: swipe right = play next, swipe left = remove, with haptics |
| Feature carousel on Home with blurred art backdrop | Home sections can be reordered and toggled, with a size per section |
| Fullscreen player with Up Next / Lyrics / Related panels | Compact-header option, fast scroller with letter bubble |
| Table-style track list with columns (tablet), pills for genres | Bottom navigation, bottom-sheet context menus |
| Lyrics: active line full opacity, others dimmed and scaled | |

## 2. Tokens (`core:designsystem`)

### 2.1 Color

Neutrals are pure gray in every mode and never tinted by dynamic color. That is the Feishin look.

| Role (M3 `ColorScheme`) | Dark (default) | Black (AMOLED) | Light |
|---|---|---|---|
| `background` / `surface` | `#0C0C0C` | `#000000` | `#F5F5F5` |
| `surfaceContainerLowest` | `#080808` | `#000000` | `#FFFFFF` |
| `surfaceContainerLow` | `#101010` | `#050505` | `#EFEFEF` |
| `surfaceContainer` (nav bar, mini player) | `#141414` | `#0A0A0A` | `#E9E9E9` |
| `surfaceContainerHigh` (sheets, menus, placeholders) | `#1C1C1C` | `#121212` | `#E1E1E1` |
| `surfaceContainerHighest` (banners, inputs, selected chip) | `#242424` | `#1A1A1A` | `#D8D8D8` |
| `onSurface` / `onBackground` | `#E1E1E1` | `#E1E1E1` | `#191919` |
| `onSurfaceVariant` (muted text, icons) | `#969696` | `#8C8C8C` | `#505050` |
| `outline` (text field borders, 3:1 or more) | `#6E6E6E` | `#6B6B6B` | `#858585` |
| `outlineVariant` (dividers, pill borders) | `#FFFFFF` @ 10% | `#FFFFFF` @ 8% | `#000000` @ 14% |
| `primary` (fixed default accent) | `#3574FC` | `#3574FC` | `#0066E0` |
| `onPrimary` | `#FFFFFF` | `#FFFFFF` | `#FFFFFF` |
| `play` / `onPlay` (extended: hero pills, round play buttons) | `#FFFFFF` / `#000000` | same | `#000000` / `#FFFFFF` |
| `primaryContainer` | primary @ 16% over surface | same | primary @ 12% over surface |
| `error` | `#E5484D` | `#E5484D` | `#D93025` |
| `success` (extended: download done) | `#3DCC5C` | `#3DCC5C` | `#1E8E3E` |
| `scrim` | `#000000` @ 60% | @ 70% | `#000000` @ 40% |

- Theme setting: System (default) / Light / Dark / Black. "Black" replaces Dark when the system is in dark mode.
- **Accent source** setting:
  - **Fixed** (default). Presets: Blue `#3574FC`, Teal `#14B8A6`, Violet `#8B5CF6`, Pink `#EC4899`, Orange `#F97316`, Green `#22C55E`. Light theme uses each preset darkened until it reaches 4.5:1 on `#F5F5F5`.
  - **Material You** (API 31+). Take only `primary`, `secondary`, `tertiary` and their `on*`/container roles from `dynamicDark/LightColorScheme`. Keep the neutral table above.
  - **Album art**. `primary` follows the current track's art color (see below), animated over 300ms.
- **Accent text** (links, text buttons, the current song's title): the accent moved in lightness until it is 4.5:1 on `surfaceContainerHigh`, so it reads on cards, sheets and dialogs too. Fills and icons stay `primary`.
- **Art color** (used for hero tint, Now Playing, and the "Album art" accent): run `androidx.palette` on the 32px pre-blur bitmap (§6). Pick vibrant, then dominant, then muted swatches. Clamp HSL as follows:
  - Hero/Now Playing tint: S ≤ 0.55, L in [0.18, 0.30] for dark themes, L in [0.82, 0.90] for light.
  - Accent use: L in [0.55, 0.70] for dark, L in [0.35, 0.45] for light.
  - Fallback: `surfaceContainerHigh`.
  - Cache per `coverArtId` in a memory LRU (200 entries).

### 2.2 Typography

Inter variable font (OFL), bundled at `core/designsystem/src/main/res/font/inter_variable.ttf`. Use `FontVariation.weight`. Fallback is the system sans, which covers CJK.

| M3 style | Size / line | Weight | Use |
|---|---|---|---|
| `displaySmall` | 34/40 | 800 | Hero title on expanded width |
| `headlineMedium` | 28/34 | 800 | Hero title on phone (Feishin: 1.75 to 2.75rem, weight 800) |
| `headlineSmall` | 24/30 | 800 | Top-level screen titles ("Home", "Library") |
| `titleLarge` | 20/26 | 700 | Section headers, Now Playing title (22/28 there) |
| `titleMedium` | 16/22 | 600 | Sheet headers, dialog titles |
| `titleSmall` | 14/20 | 500 | Card title, track row title, mini player title |
| `bodyLarge` | 16/24 | 400 | Body text, Now Playing artist |
| `bodyMedium` | 14/20 | 400 | Settings summaries, biography |
| `bodySmall` | 13/18 | 400 | Secondary line in rows and cards (muted) |
| `labelLarge` | 14/20 | 600 | Buttons, tabs |
| `labelMedium` | 12/16 | 500 | Chips, pills, durations |
| `labelSmall` | 11/14 | 600 | Overlines ("ALBUM"), uppercase, +0.08em letter spacing |

Durations, times, track numbers and counts use `fontFeatureSettings = "tnum"`. Titles truncate to 1 line with an ellipsis. The only marquee (`basicMarquee`) is the Now Playing title.

### 2.3 Spacing, size, radius

| Spacing token | `xxs` | `xs` | `sm` | `md` | `lg` | `xl` | `xxl` | `xxxl` |
|---|---|---|---|---|---|---|---|---|
| dp | 2 | 4 | 8 | 12 | 16 | 24 | 32 | 48 |

- Screen side margin: 16 on compact width, 24 on medium and expanded. Grid gutter: 12. Gap between home sections: 24.
- Minimum touch target: 48. Icons: 24 by default, 20 inside rows, 28 for the Now Playing transport buttons.
- Accessibility: every target is at least 48dp, and every gesture has an accessibility action or a button. `Modifier.minimumTouchTarget()` grows a smaller control to 48 without changing how it is drawn; `Modifier.overflowingTouchTarget()` does the same while the control keeps its slot, its target overlapping its neighbours.
- Icons: **Lucide** (ISC, same set as Feishin), stroke 2. Vendor the ImageVectors that are used, or use `com.composables:icons-lucide`. Use filled variants for active play, pause and favorite.

| Radius token | dp | Use |
|---|---|---|
| `xs` | 2 | Progress tracks, explicit badge |
| `sm` | 4 | Row thumbnails, mini player art |
| `md` | 6 | Album cards, genre tiles, hero art, feature carousel items |
| `lg` | 12 | Now Playing art, banners, cards on Settings/Login |
| `xl` | 16 | Bottom-sheet top corners, dialogs |
| `full` | 50% | Chips, pills, play buttons, artist images |

### 2.4 Elevation and blur

- Use flat tonal surfaces only. M3 `tonalElevation = 0` everywhere. Use the container roles above.
- Only four shadows are allowed, all outside scrolling lists:
  - Hero art: 8dp shadow, black 50%.
  - Now Playing art: 24dp shadow, black 30%, y offset 8dp.
  - Feature carousel art: 20dp shadow, black 50%.
  - The heart over the Now Playing art (§4.7): a radial gradient behind it, black 40% to clear.
- Blur is always a **pre-blurred low-res bitmap** (§6). Never use `Modifier.blur` or `RenderEffect` on live content.
- To stop gradient banding, every art backdrop gets a tiled 64px noise PNG overlay at 4% alpha (Feishin does the same).

### 2.5 Motion

| Token | Duration | Easing | Use |
|---|---|---|---|
| `short` | 100ms | `standard` | Press states, icon toggles |
| `medium` | 200ms | `standard` | Fades, image crossfade, chip select, card press scale 0.97 |
| `long` | 300ms | `emphasizedDecel` in, `emphasizedAccel` out | Screen transitions, panels, sheets, accent change |
| `lyric` | 600ms | `expoOut` | Lyric line opacity and scale |
| `player` | spring | dampingRatio 0.85, stiffness 400 | Mini player to Now Playing, settle after drag |

- Curves:
  - `standard` = `CubicBezier(0.2, 0, 0, 1)`
  - `emphasizedDecel` = `(0.05, 0.7, 0.1, 1)`
  - `emphasizedAccel` = `(0.3, 0, 0.8, 0.15)`
  - `expoOut` = `(0.16, 1, 0.3, 1)`
- Navigation: shared-axis X (fade plus 30dp slide, `long`) for forward and back. The fade goes through rather than across: the leaving screen fades out over the first 100ms (`standard`), then the entering screen fades in over the last 200ms (`emphasizedDecel`), so the two are never both visible. The back gesture is the exception, because it can hold the transition halfway, where a fade through is a black screen. Instead the screen behind is drawn from the start, and the leaving screen slides 30dp toward the finger and fades out in step with the gesture. Every destination fills itself with the app background (`ScreenBackground`), so the screen behind doesn't show through. Bottom-tab switches crossfade (`medium`).
- When `ANIMATOR_DURATION_SCALE == 0` or the reduce-motion setting is on, every transition becomes a `medium` crossfade.

## 3. App shell

| Width class | Navigation | Player |
|---|---|---|
| Compact (< 600) | `NavigationBar`, 64 tall, `surfaceContainer`, no tonal elevation | Mini player docked above the bar |
| Medium (600 to 839) | `NavigationRail`, 80 wide | Mini player across the content area, at the bottom |
| Expanded (≥ 840) | Permanent sidebar, 240 wide, Feishin-style: 48 tall destinations, then a "Playlists" list, each with its art and track count | Player bar, 80 tall, full width (§5.5) |
| Under 480 tall and 600 or wider (a phone held sideways), whatever its width class | `NavigationRail`, 80 wide | Mini player across the content area, at the bottom |

Heights here are minimums: the bars grow with the font size so no label is clipped.

- **Destinations:** Home, Library, Search (three tabs). Settings opens from the settings icon in the Home and Library top bars. Playlists and Downloads are Library tabs; Home's Playlists header opens the first, and Settings > Storage links to the second.
- **Back stacks:** each tab keeps its own back stack, saved and restored on tab switches (Home included). Album, artist and playlist detail, Settings and Downloads push onto the current tab's stack. Re-selecting the current tab returns to its root; re-selecting at the root scrolls to the top, and on Search also focuses the field (§4.6). Back at the root of another tab goes to Home; back at Home's root leaves the app.
- **Secondary screens** (Settings, Downloads, Queue) use an opaque 56 top bar: back arrow, then the title in `titleMedium` (optional muted subtitle such as "Playing from <source>"), then actions.
- Bar icons: Lucide outline when unselected, filled or bold when selected. Labels always shown. Indicator pill uses `primary` @ 16%.
- **Mini player** (compact and medium): 64 tall, full width, `surfaceContainer`. A 2dp progress line sits at its top edge (`primary`, track `outlineVariant`).
  - Hidden when the queue is empty and while the IME is visible (the nav bar hides then too). Open Now Playing covers it; it stays composed underneath.
  - Content scrolls under it: lists add bottom padding equal to the height of mini player + nav bar.
- Foldables: tabletop posture puts Now Playing art in the top half and controls in the bottom half. Book posture gives Now Playing its two panes, whatever the window's width (§4.7).
- Edge-to-edge everywhere. Hero headers and Now Playing draw behind the status bar. Use light status-bar icons over art, regardless of theme. A Tint hero is not art: its icons follow the theme, because the light-theme tint is light (L 0.82 to 0.90).
- A top-level screen whose top bar scrolls away (Home) draws a `background` @ 92% scrim behind the status bar once content scrolls under it, so the clock and icons never sit on art. It fades in (`medium`), or appears at once with reduce motion on. At the top of the list there is no scrim. Its lower edge fades out over the 16 below the bar. Screens with a pinned top bar (Library, Search) need none: nothing scrolls under their status bar. Hero screens never get one.

## 4. Screens

### 4.1 Home
- Top bar (not pinned, scrolls away): "Home" in `headlineSmall`. On the right, a settings icon that opens Settings and shows the server name in a tooltip.
- **Feature carousel** (Feishin): a `HorizontalPager` of 10 random albums. Each item:
  - Card: 160 tall, growing with the font size so no text is clipped; radius `md`, page spacing 12, peek 16. One card fills a phone. A wide window shows two or more side by side, each at least 440 wide, with 168 art, a larger title and the genre. A short window (§5.4) gets a 104 tall strip with 80 art, after the first section, so whole album cards show on arrival.
  - Backdrop: pre-blurred art at 80% opacity, plus a bottom gradient to black 60%.
  - Content: 128dp art on the left, then, level with its top edge, the overline "FEATURED", title `titleLarge` in white (a long title drops a size, then hyphenates), artist, year · song count, and a 48dp play button in the bottom-end corner: white with a black icon in every theme, because the card is always dark. The play button lines up with the art's bottom edge, and the lines beside it stop short of it; a title drops a size when that puts it on one line and the artist would otherwise be cut. At large text the button moves under the text.
  - No auto-advance (battery). Pager dots below, 6dp, where one card shows at a time.
- Default section order: Recently played (`getAlbumList2 type=recent`), Recently added (`newest`), Most played (`frequent`), Explore (`random`, with a refresh icon in the header), Playlists, Genres (tiles as in §4.2, in a row that scrolls sideways; offline only genres with downloaded music, and no section without any). Offline, a section with the same albums as one above it is left out. The Favorites section's covers have no heart badges, because every album in it is a favorite.
- Section = section header (§5.3; the whole header opens the full list) + `LazyRow` with contentPadding 16, spacing 12, snap fling, 20 items, and a trailing "See all" tile when the section has more than it shows. Genres show up to 24 tiles without that tile, as its square is taller than theirs; their header opens the rest.
- Settings > Home lets the user reorder and toggle sections, and set a size per section: S 112 / M 144 (default) / L 176 card width (Symfonium).

```
┌──────────────────────────────────┐
│ Home                         (◉) │
│ ┌──────────────────────────────┐ │
│ │░░blurred art░░░░░░░░░░░░░░░░░│ │
│ │ ┌──────┐ FEATURED            │ │
│ │ │ art  │ In Rainbows         │ │
│ │ │128dp │ Radiohead           │ │
│ │ └──────┘ 2007 · 10 songs  (▶)│ │
│ └──────────────────────────────┘ │
│              • ○ ○               │
│ Recently played               ›  │
│ ┌────┐ ┌────┐ ┌────┐ ┌──         │
│ │    │ │    │ │    │ │           │
│ └────┘ └────┘ └────┘ └──         │
│ Title  Title  Title  Ti          │
│ Artist Artist Artist Ar          │
│ Recently added                ›  │
│ ┌────┐ ┌────┐ ┌────┐ ┌──         │
├──────────────────────────────────┤
│▔▔▔▔▔▔▔▔▔▔▔▔▔▔▔ progress          │
│[▣] Song title          (▶)  ⏭   │
│    Artist                        │
├──────────────────────────────────┤
│    ⌂Home    ▤Library   ⌕Search   │
└──────────────────────────────────┘
```

### 4.2 Library
- Top bar: "Library" in `headlineSmall`, plus actions: view toggle (grid/list; Albums and Artists each keep their own across launches), settings. No sort icon: each tab that sorts has a sort chip in its filter row. On windows under 700 tall there is no title row: the actions are pinned at the end of the tab row, and the tabs scroll and fade out before them.
- **Collapsing header:** scrolling a tab down slides the top bar, the filter row and the count's line away with the finger, until only the tab row is left under the status bar. Scrolling up brings them back at once, wherever the list is. The header is whole again on another tab, on re-select and at the top of the list. It stays where it is while selecting, always shows for a list too short to scroll and while a screen reader is on. A list that comes to fit while the header is away leaves it away until the next scroll up, since bringing it back could push the last row off screen.
- Tabs: `PrimaryScrollableTabRow`, text only, `labelLarge`, 8 at each side of a label so all six fit a 411 wide phone (where they don't, the row fades out over its last visible tab), 2dp `primary` indicator, divider `outlineVariant`. Order: Albums · Artists · Songs · Playlists · Genres · Downloads. Remember the last tab settled on across launches, and show no tab until it is known.
- Swipe horizontally between tabs; gestures inside a tab take priority. The tab content is a pager: a release past halfway or a fling moves to the next or previous tab, and a shorter swipe snaps back.
  - The indicator follows the finger, and the tab row scrolls to keep the tab under it in view. A tap on a tab glides there; with reduce motion it switches at once, crossfading in place from the tab it leaves (`medium`).
  - The filter row, the count, the top-bar actions and Play / Shuffle albums follow the settled tab: mid-swipe they keep the previous tab's, and a swipe that snaps back changes nothing. Each tab keeps its scroll position.
  - TalkBack changes tabs with the tab row; the pager doesn't announce itself.
- Filter row, 48 tall: a sort chip ("Recently added ▾" opens a bottom sheet), filter chips (Favorites, Downloaded; Year and Genre for Albums). The item count is in `labelMedium` muted: on compact width at the start of a line of its own under the chips (40 tall on tabs without play buttons), on wider screens at the end of the filter row.
  - Each tab keeps its own sort (across launches) and filters: changing Albums' sort or filters leaves Artists' as they were, and the other way round. Changing the sort or a filter scrolls the tab back to the top.
  - The row fits any width: the chips scroll sideways within 16 margins, and the count keeps its own slot. While more chips lie past the end, the chip row fades out over its last 48. When everything fits, nothing scrolls or fades.
  - Albums sort by name, artist, recently added or year. Artists sort by name, recently added (the newest added date among the artist's albums) or album count. Songs sort by title, artist, album, recently added (the server's added date), year (newest first) or play count (most played first); the artist, album, recently added and year sorts keep each album's songs together in track order.
  - Favorites and Downloaded cycle on each tap: the first keeps what the chip names, the second inverts it (albums, artists or songs that are not favorites, or have no downloaded song), the third turns it off. Offline, the offline chip (§5.8) comes first and stands in for Downloaded. An artist counts as downloaded with a downloaded song of theirs, or a downloaded song on one of their albums.
- **Albums:** an adaptive grid of album cards, or a list of 64-tall rows with 48 art. Paging 3.
  - Cells are at least 100 wide on compact width, so a phone 360 wide or more shows three columns, and at least 112 on wider screens. At a font size of 150% or more they are at least 144 wide, two columns on a phone.
  - **Play / Shuffle albums** (§5.9) sit at the end of the count's line whenever the tab has albums. They queue exactly the albums shown: current sort, all filters, downloaded only while offline.
  - The genre album grid (Genres → a genre) gets the same line for its albums, sorted by name.
- **Artists:** list rows with a 48 circular image, name, and "N albums". The grid toggle switches to circular cards. Filter row: sort chip, Favorites, Downloaded. Offline it lists only artists of downloaded music.
- **Pinch to resize** the Albums and Artists grids, from one column up to eight (or the usual count, where more fit). The usual count is the adaptive grid's (the cells above, for both), and the kept size is the columns added to it, so it carries across screen widths.
  - The cards follow the fingers' spread continuously, and the row under the fingers stays under them (moving both fingers scrolls). When the card width comes nearer another column count's width (in proportion, with a 4% margin against flicker), the grid reflows with a haptic tick, and the cards glide from their old places to their new ones (`player`). Cards wider than their row overflow both sides alike until then.
  - On release, the cards spring to fill the row (`player`) and the column count is kept. With reduce motion, the cards still follow the fingers but neither glide nor spring.
  - Each tab keeps its own size across launches. Accessibility services get "Larger cards" and "Smaller cards" as custom actions on the grid, each a column, with the same motion.
- **Songs:** track rows (§5.2), paged. Filter row: sort chip, Favorites, Downloaded. Offline it lists only downloaded songs. While the tab has songs, the count's line ends with "Shuffle all" and Play. Shuffle all replaces the queue with every song in the library at once, in a tracks shuffle (downloaded songs only while offline). Play queues the songs shown, in their order, and starts with the first.
- **Playlists:** 64-tall rows with 48 art, name, and "N songs · 1 h 12 min". A "+" in the top bar creates a playlist.
- **Genres:** tiles (Feishin), two columns on a phone, more on wider screens and one when the font is too large for two. At least 56 tall, radius `md`, `surfaceContainer` fill, with an 8 wide strip down the left edge in a color hashed from the genre name. Name in `titleSmall`, counts in `bodySmall` muted. Offline the tab lists only genres with downloaded music and counts only what is downloaded, as Search's tiles do. A genre's page has the play buttons (§5.9); its tile has none.
- Name sorts get a fast scroller: a 4dp thumb on the right and a 56dp letter bubble while dragging, with a light tick at each new letter. Digits, symbols and missing names go under "#". It shows only when the list is longer than about three screens, fades in on scroll and fades out 1.5s after scrolling stops. With reduce motion it appears and disappears without the fades.
- **Multi-select** (Albums, Artists and Songs tabs, grid or list; §5.10):
  - Long-press an item (with a haptic) to start selecting with it. Here long-press selects instead of opening the context sheet; the sheet stays on the rows' ⋮ and on the selection's ⋮.
  - **Drag to select** (Google Photos): after a long-press, keep the finger down and drag. Every item from the long-pressed one to the item under the finger, in list order, takes the long-pressed item's new state: picked, or dropped if the long-press dropped it. Dragging back returns the items left behind to how they were. Each move that changes items gives a light tick (`SegmentFrequentTick`); an item still loading is picked once it loads. Within 64 of the list's top edge, or of the mini player and navigation bar at the bottom, the list scrolls on its own, faster toward the edge (up to 16 per frame). This works in grids and lists, on any of the three tabs.
  - While selecting, a tap picks or drops an item instead of opening or playing it, and long-press does the same. Unavailable songs (offline, not downloaded) can't be picked, as they can't be played. Dropping the last pick, the close button, Back, or settling on another tab, by tap or swipe, ends selecting; a swipe that snaps back keeps the picks. Sort and filter changes keep the picks, even ones the new filter hides: they still count and are still queued.
  - The selection toolbar (§5.10) floats above the mini player. Rows hide their ⋮, and Play / Shuffle albums hide.
  - ⋮ with one pick opens that item's own context sheet, so long-press then ⋮ reaches everything long-press used to. With several it opens a sheet headed "N albums" (their names below, the first pick's art) with: Play · Shuffle · Shuffle albums (albums only) · Play next · Add to queue · Add to playlist (not artists) · Favorite · Download. Favorite and Download become Unfavorite and Remove download once every pick has them (songs keep Download, as on their own menu).
  - Picks are queued in the order they were picked, each album whole and in track order, each artist as their Play queues them. Shuffle shuffles all their tracks together; Shuffle albums queues the picked albums whole in a fresh album order. Favorite and Download skip the picks already starred or pinned.
  - Any action ends selecting.

### 4.3 Album detail (Feishin hero)
- Hero header (§5.4): 200 centered art, the overline "ALBUM", title, artist link, then "2019 · 12 songs · 48 min".
- Actions, in two centered rows (§5.4), as in Feishin: Shuffle · the pills Play, Play next and Add to queue · Download, then the five rating stars · Favorite. The page's ⋮ is only in the top bar, which stays in reach. Play next and Add to queue take the whole album in track order, and confirm like the menu's (§5.7). Shuffle replaces the queue with the tracks in a fresh shuffled order, as does every "Shuffle" action (there is no player shuffle mode, §4.7). Long-pressing Shuffle opens the "Shuffle albums" options, of the album's artist or of its genre. 
- Download on a page that is already pinned opens its download sheet, whose rows follow the pin's status: failed offers Retry download and Remove download, paused Resume download and Remove download, queued or downloading Pause download and Cancel download, and downloaded only Remove download. Cancel and Remove unpin with Undo (§5.7). Artist and playlist pages open the same sheet.
- While the album is the queue source and plays, Play shows Pause and a tap pauses. While it is the paused queue source, Play resumes the queue where it was. On any other page, Play replaces the queue with the page. Compare the kind and the id of the queue source: ids are unique per kind only. Shuffle always replaces the queue.
- Genre pills below the actions (§5.6).
- Track list: rows in album mode (number column, no art). Long-press starts multi-select (§5.10). A row names the artist only where it isn't the album's own, so most rows are one line, 48 tall; screen readers still hear it. On a phone the first track row shows without scrolling. For multi-disc albums, add a sticky "Disc N · subtitle" header (`labelLarge`, 40 tall).
- After the tracks, a "More by <artist>" carousel of all their other albums, whose header opens them as a page. It has no "See all" tile.
- When the hero's Download shows its check and every track is downloaded, the rows leave out their own; queued and progress marks always show. Playlist pages do the same.
- On scroll: the top bar starts transparent with a back arrow and ⋮. Once the hero title scrolls under it, it fades to the art-tint color (`medium`) and shows the title in `titleMedium` plus a 36 play button (Feishin page header), which pauses and resumes like the hero's Play. Its color fades out over the 12 below it, so no row is cut by a hard edge.
- The "Compact headers" setting (Symfonium) switches to 120 art on the left with text on the right, total height about 168.

```
┌──────────────────────────────────┐
│ ←                             ⋮  │ ← transparent bar
│░░░░░░░ art-tint gradient ░░░░░░░░│
│░░░░░░░░┌──────────────┐░░░░░░░░░│
│░░░░░░░░│              │░░░░░░░░░│
│░░░░░░░░│  album art   │░░░░░░░░░│
│░░░░░░░░│    200dp     │░░░░░░░░░│
│░░░░░░░░└──────────────┘░░░░░░░░░│
│              ALBUM               │
│           In Rainbows            │
│            Radiohead             │
│    2007 · 10 songs · 42 min      │
│    ⤨  ( ▶ ) ( ↱ ) ( ⇥ )  ⤓       │
│          ★★★★☆   ♡               │
│      (Alternative) (Rock)        │
│──────────────────────────────────│
│  1  15 Step               3:57 ⋮ │
│  2  Bodysnatchers         4:02 ⋮ │
│ ▮▮  Nude (playing, accent) 4:15 ⋮│
│  4  Weird Fishes          5:18 ⋮ │
└──────────────────────────────────┘
```

### 4.4 Artist detail
- Hero: follows the "Hero style" setting like albums (Tint by default). With Blurred art, the background is the pre-blurred artist image (or the art of the artist's newest album) at 70% opacity under a gradient to `background`. On top: a 160 circular image, the overline "ARTIST", the name, and "N albums · N songs".
- Actions, in two rows as on albums (§4.3): Shuffle · the pills · Instant mix (`getSimilarSongs2`), then **Shuffle albums** · Favorite · Download. Play next and Add to queue take the songs Play would play. Long-press a top song starts multi-select (§5.10). ⋮ sits in the top bar and repeats them. Download pins the artist; once pinned it reads Remove download and opens the download sheet for the pin's status, as the album's Download button does (§4.3). Play and the collapsed top bar's play pause and resume while the artist is the queue source, as on albums (§4.3): the artist's Play, a top song, and their "Play albums" and "Shuffle albums" all make the artist the queue source. While a pill, Shuffle or Instant mix fetches its songs, all of them are disabled and the tapped one shows an inline spinner in place of its icon; a second tap does nothing.
- **Play albums** and **Shuffle albums** are rows of the ⋮ whenever the artist has albums. Play albums opens a sheet with Play, Play next and Add to queue; Shuffle albums plays at once. They queue the artist's albums in the order the page lists them: section by section (Albums, EPs & Singles, Compilations, then "Appears on"), each newest first.
- Sections, in this order:
  1. Top songs: 5 rows. The header opens the artist's songs (Symfonium), a page titled "Songs": the server's top songs first, then the rest of the library's by play count, with the count and the order ("33 songs · popular first", or "most played first" without top songs; the order goes first when space is short), Shuffle and the three queueing buttons on one line above them. Offline it lists downloaded songs only. When the server has no top songs, or none of them can play offline, the section is headed "Songs" and shows the 5 most played from the library.
  2. Album carousels grouped by OpenSubsonic `releaseTypes`: Albums, EPs & Singles, Compilations, Appears on. Without that extension, show one "Albums" carousel sorted by year descending. Each header opens the artist's albums as one page of grids under the same headings, scrolled to that heading, with the count line of §5.9.
  3. Similar artists: a carousel of 96 circles.
  4. About: biography, 3 lines, with "More" only when it runs longer.

### 4.5 Playlist detail
- Same hero as the album, with the overline "PLAYLIST", title, comment (2 lines), and "owner · N songs · 2 h 4 min · Public".
- Actions, in one row: Shuffle · the pills Play, Play next and Add to queue · Download. Shuffle albums is in the ⋮, last in the top bar. Before it, owners also get a pencil (Lucide `pencil`) that starts edit mode; there is no Edit in the ⋮. Play and the collapsed top bar's play pause and resume while the playlist is the queue source, as on albums (§4.3): its Play, Shuffle, a track tap and its "Shuffle albums" all make it the queue source.
- The ⋮ (also in the collapsed top bar) is the same for everyone, so a shared playlist you don't own can be queued, added to another playlist and downloaded too: Play · Shuffle · Shuffle albums · Play next · Add to queue · Add to playlist · Download (Remove download once pinned, which opens the download sheet). The owner also gets Rename and Delete. The Playlists tab's row ⋮ offers the same.
- Track rows show art. Long-press starts multi-select (§5.10), except in edit mode. In edit mode (top-bar pencil), each row is laid out as a queue row (§4.8): a drag handle at the left edge, art, title and artist, the duration, and a remove button (Lucide `circle-minus`, 20, `onSurfaceVariant`). Swipe-left removes too. Save goes in the top bar; the back arrow is the way to leave without saving. The hero folds away while editing, so the list starts under the tinted bar with the playlist's name. Save stays disabled, as an outlined pill with its label at 60%, until the order differs from the saved one. Back with unsaved changes asks "Discard changes?" (Discard / Keep editing); without changes it just leaves edit mode.
- A track's ⋮ "Remove from playlist" (outside edit mode) hides the row at once and shows "Removed <title>" with Undo (§5.7). The server write waits until the snackbar has gone, so Undo sends nothing; a newer removal takes down the snackbar of the one before, as in the queue (§4.8). Starting edit mode takes the Undo away too, so the removal is written before the new order. Delete asks first, then shows "Deleted <name>" once the screen has closed.

### 4.6 Search
- Search field pinned at the top: 48 tall, `surfaceContainerHighest`, radius `full`, leading search icon, trailing clear.
- Keyboard: switching to the tab with an empty query focuses the field, which opens the keyboard. Switching to it with a query in place, or coming back from a screen opened in Search, doesn't. The keyboard's Search action, scrolling the results by hand, opening or playing a result, and choosing anything in its ⋮ menu all close the keyboard. However the keyboard closes, the field loses focus, and the navigation bar and mini player return (§3). Tapping the field brings the keyboard back.
- Re-selecting the tab at its root focuses the field with the query selected, so the user can edit it or type over it, and opens the keyboard. The results, or the recent searches and genres, scroll to the top, which doesn't close the keyboard. A screen reader moves to the field.
- Empty query: recent searches (rows with a history icon (Lucide `rotate-ccw-clock`), swipe to delete), then "Browse genres" tiles (§4.2).
- Results: `search3`, debounced 300ms. While offline, search Room FTS and show an "Offline results" chip.
  - Filter chips: All · Songs · Albums · Artists · Playlists. One is always selected, so it is filled with `primary` (Feishin) and has no check (§5.6).
  - Long-press on a song opens its context sheet: results mix kinds, so Search has no multi-select.
  - "All" shows Artists (a row of 96 circles), Albums (a carousel of 128 cards), Playlists (up to 5 rows, plus "See all"), then Songs (up to 20 track rows, plus "See all"). Each section shows only when it has results; "See all" switches to that section's filter.
  - A playlist row shows its cover art (the playlist icon without one), its name and its song count, and opens the playlist page. Song and playlist rows share 40 art, and both have ⋮; a playlist's opens its context sheet, as long-press does, without Rename and Delete. The server's search has no playlists, so playlists are matched by name in the local library; offline, only pinned playlists match.

### 4.7 Now Playing (full screen)
- Opens from the mini player with a `player` spring. The art morphs from the mini thumbnail to full size (shared bounds). Drag down anywhere, or tap the chevron, to collapse.
- It is an overlay over the whole shell, not a destination (ADR-0007). The screen it collapses to, with its chrome and mini player, stays composed underneath, and is drawn as soon as a drag down or the back gesture reveals it.
- Background, set by the "Now Playing background" setting:
  - **Blurred art** (default): pre-blurred bitmap, scaled to cover, plus a gradient from black 30% at the top to black 85% at the bottom (Feishin `overlay-header`), plus noise.
  - **Art tint**: a solid tint at the top fading into `background`.
  - **Plain**: `background` only. Black theme defaults to Plain.
- Text and icons on this screen are always light (`#FFFFFF` at 100% for primary, 70% for secondary), except with Plain on the Light theme.
- Containers inside the panels (the lyrics Sync chip, the Continue-from-device banner, a dragged queue row) are opaque and dark in every theme, so the light content stays readable and nothing under a floating chip or row shows through: Dark and Black use their own `surfaceContainer*`, and Light uses Dark's. Sheets and dialogs opened from Now Playing use the app's own colors, like every other sheet.
- Layout, top to bottom:
  - Top bar, 56 tall: chevron-down · an overline such as "PLAYING FROM ALBUM" (`labelSmall`) over the source name (`bodySmall`) · the sleep timer chip, while a timer is set · ⋮. Both lines name the queue source (see **Source copy** below). A shade of black @ 55% over the background's own gradient sits behind the status bar and top bar and fades out over the top half of the window, so the 70% overline keeps 4.5:1 over white art and the shade has no visible edge. While a panel is open the whole window darkens by a further 35%.
    The sleep timer chip sits at the end of the source line in every layout, two-pane included: a timer icon and the time left, such as "23 min" or "1 h 30 min" (part of a minute counts as a whole one), updated each minute, or "End of song" or "End of album". It is a 28 tall pill, radius `full`, in the opaque dark art container like the panels' chips, with a 48 target. Screen readers hear "Sleep timer: 23 min" and hear it again as it changes (a polite live region). Tapping it opens the sleep timer sheet.
  - Art: square, width = screen − 48, radius `lg`, shadow.
  - Metadata row: the title in `titleLarge` at 22sp (marquee), then artists in `bodyLarge` at 70%, each one a link. The album name is a link too. A favorite heart (48 target) sits on the right. From 150% text the artists and the album take a line each where the height allows; the art shrinks first.
  - Seekbar (Feishin): an 8 tall track with rounded ends (white @ 24%, active white), and no thumb at rest. While dragging, the track grows to 12 and a 20 thumb appears. The bar takes touches over 48. While dragging, the art dims (black 70%, `medium`) and the target time shows over it in 56sp weight 800 tnum, with the total under it in `titleLarge`, both white; they go on release. With a panel open there is no art, so only the elapsed time follows the finger. Below the bar, times in `labelMedium` tnum: elapsed on the left, total on the right (tap to switch to remaining). Centered between them: a quality pill describing what is actually playing: the stream format the player decoded or requested, so a server transcode reads "OPUS · 128" and a downloaded song describes the downloaded file. Lossless streams show bit depth and sample rate ("FLAC · 16/44.1"), lossy ones the bit rate. Until the stream format is known it describes the library song's file.
  - Transport row: sleep timer (the timer icon, white @ 50% when off, white with a 4dp dot when set; opens its sheet) · previous (28 icon, 56 target) · play/pause (72 white circle, icon in black) · next · repeat (Off, All, One). The sleep timer balances repeat, so play/pause stays centered.
    While the stream buffers, play/pause keeps its icon (Pause, if playback was asked for) and a buffering ring circles it: an 80 ring, 2 clear of the 72 circle, in the light on-art color. See **Buffering ring** in §5.5.
  - Bottom row of 4 icon buttons, each 48 tall with a label, spread evenly: Lyrics · Queue · Related · ⋮ (Sleep timer, Playback speed, Instant mix, Add to playlist, Save queue as playlist, Save queue to server, Load queue from server, Go to album or artist, Info, Clear queue). The Sleep timer and Playback speed rows end in their value ("Off", "23 min", "1×"). ⋮ shows a dot badge, on the bottom row and in the top bar, while the speed isn't 1×. The sleep timer sheet is a picker of radio rows like Playback speed's, with Off first, which cancels a timer. Its active row offers "+15 min" and Cancel timer: +15 min moves a timer that ends at a time 15 minutes later, or turns an end-of-song or end-of-album timer into one ending 15 minutes from now, and confirms the new time left like starting a timer. The custom slider announces its value in minutes ("45 min").
    Playback speed opens a picker sheet of radio rows: 0.5×, 0.75×, 1×, 1.25×, 1.5×, 1.75×, 2×. Choosing one changes the speed at once (up to 8 seconds late if the screen just turned on), with natural pitch; it holds across songs and restarts, and applies through car and notification controls too.
- **Source copy.** The top bar names the queue source: what the last play intent that replaced the queue played. Play next and Add to queue keep it, so it does not change as songs are added.

  | Queue source | Overline | Name | Tapping the name opens |
  |---|---|---|---|
  | Album | PLAYING FROM ALBUM | the album | the album |
  | Playlist | PLAYING FROM PLAYLIST | the playlist | the playlist |
  | Artist (top songs, Play albums, Shuffle albums) | PLAYING FROM ARTIST | the artist | the artist |
  | Genre (Play albums, Shuffle albums) | PLAYING FROM GENRE | the genre | the genre |
  | Library, Shuffle all or shuffled albums | SHUFFLED LIBRARY | none | nothing |
  | Library, Play albums in order | PLAYING FROM LIBRARY | none | nothing |
  | Instant mix | INSTANT MIX | the seed song or artist | nothing |
  | Another device's queue (adoption) | CONTINUED FROM | the device, such as "Feishin" | nothing |
  | Anything else (search results, a single song, Related, Android Auto) | PLAYING FROM QUEUE | none | nothing |

  When the name opens a page, the whole overline-and-name block is the tap target (48 tall), and Now Playing collapses before it navigates. A queue that empties forgets its source.

  The source is saved with the saved queue, so after a restart (or the system's "resume playback") Now Playing names it as before. An adopted queue, whether taken from *Continue from <device>* or adopted automatically, reads "CONTINUED FROM" over the device's name, such as "Feishin". Undo brings back the replaced queue's source. A queue saved by an older version has no source: PLAYING FROM QUEUE.
- **No shuffle button.** Music is shuffled only when it is queued: every "Shuffle" action writes its songs into the queue in shuffled order. A running queue is never reshuffled. The notification, Android Auto and the widgets offer no shuffle control either (ADR-0002).
- **Repeat control:** Lucide `repeat` (or `repeat-1`), white @ 50% when off, white with a 4dp dot under it when on. Screen readers hear "Repeat" with its mode as the state: Off, All or One. The player bar's repeat does the same (§5.5). The mode is remembered like the speed, also after Android ends the app.
- **Panels:** Lyrics, Queue (§4.8) and Related replace the art and metadata area with a `long` slide-up. Lyrics and Related keep a compact header: 48 art, title and artist. The queue's current row already shows them, so the Queue panel has a small handle bar instead (96×48 to touch, "Back to cover art"). Seekbar and transport stay pinned at the bottom.
  - Swiping horizontally inside a panel moves between panels.
  - Tapping the active bottom button, the compact header or the handle bar returns to the art.
  - Dragging down anywhere while a panel is open, or past the top of the panel's list, pulls the panel down (fading to 50% over its height) instead of collapsing Now Playing. Release past 25% of the panel height or 1000dp/s and the panel slides out the bottom (`long` exit) while the art comes in from above. Otherwise it settles back with the `player` spring.
- **Reduce motion** (§2.5): opening or closing a panel is a `medium` crossfade instead of the slide, and choosing a panel from a tab or a bottom button jumps the panel pager instead of gliding it. Lyric lines only change opacity, all at scale 1.0, and the list jumps to the active line instead of scrolling to it. The title doesn't marquee; it ends in an ellipsis.
- **Gestures:**
  - Art swipe left/right: next/previous. Threshold 30% of the width or 1000dp/s. The art slides out and the next one slides in. Haptic tick at the threshold.
  - Tap on art: play or pause, once the platform's double-tap timeout has passed, with a haptic tick. The play/pause button is the accessible equivalent. Lyrics has its own button in the bottom row.
  - Double-tap on art: favorite the song. A favorite stays one; only the heart button unfavorites. A white filled heart (96) with a soft shadow pops over the art: it fades in and grows from 0.6 (`medium`), holds for 400ms, then fades out (`medium`), with a haptic tick. With reduce motion it only fades. Screen readers get it as the art's "Favorite" action. If the favorite can't be saved, the heart beside the title reverts and a short snackbar says "Couldn't update favorites", as for the heart button.
  - Long-press on art: the song's own context sheet (§5.7).
  - Swipe up anywhere outside a panel: open Queue.
  - Long-press play/pause: stop.
- **Lyrics** (synced):
  - Text: 24sp, weight 600, line height 1.25, left-aligned with 24 side padding and a 24 gap between lines (Feishin).
  - Lines fade out over the top and bottom 15% of the panel. Unsynced lyrics start right under the header, and their top fades only once they are scrolled.
  - Pinch to change the text size, in steps: one for each 1.3× of the fingers' spread, each with a haptic tick. Between steps the lines follow the fingers within ±6% and settle on release (`player`); with reduce motion they don't. The active line keeps its place as the size changes, and a pinch doesn't pause auto-follow. The size is kept across songs and launches, for synced and unsynced lyrics alike. Accessibility services get "Larger lyrics" and "Smaller lyrics" as custom actions on the panel, each a step.

    | Size | Multiplier | Text |
    |---|---|---|
    | Small | 0.85× | 20sp |
    | Default | 1× | 24sp |
    | Large | 1.2× | 29sp |
    | Extra large | 1.45× | 35sp |

  - The active line is at 100% opacity and scale 1.0. Other lines are at 35% and scale 0.95 (`lyric` motion). The active line is held at 35% of the panel height.
  - When the user scrolls manually, auto-follow pauses until they tap the "Sync" chip (bottom-right) or 5s pass.
  - Tapping a line seeks to it. Unsynced lyrics: the same text, all at 100% opacity. No lyrics: empty state.
  - Offline with no lyrics kept on the device (§4.9): "Lyrics aren't available offline" empty state, with no Retry.
- **Related:** `getSimilarSongs2` as track rows under a "Similar songs" heading in `titleMedium`, with the hero's three pills (Play, Play next, Add to queue; §5.4) at the end of its line, or under it where they don't fit. Rows follow Available like every track list (§5.2): download badges, and rows that can't play are dimmed and not clickable. Offline, when they can't load: "Related songs need a connection" empty state, with no Retry.
- **Playback errors:** when a song fails to play, a snackbar names it and says why, with its actions on their own line: Skip (plays the next item) and, for network errors only, Retry (prepares the song again and plays it). It shows in the app's one snackbar host (§5.7): above the mini player, or over Now Playing while it is open. It goes away when playback moves to another item or a retry plays. Offline, a song that fails, whatever the reason, shows no snackbar while the queue still has a downloaded song after it (or anywhere, with repeat all): playback moves on to that song by itself, and stays paused if it was paused. It never skips ahead of a failure, so songs in the stream cache still play. A sleep timer that ends with the song or its album stops playback there instead. Skip also goes to the next downloaded song while offline. In Offline mode nothing is streamed or prefetched even with a connection, so a queued song that is neither downloaded nor in the stream cache fails and playback moves on the same way.

  | Kind | Copy | Actions |
  |---|---|---|
  | Network (no connection, timeout, server error) | "Couldn't play <title>. Check your connection." | Skip · Retry |
  | Unsupported (the device can't parse or decode it) | "Couldn't play <title>. This device can't play its format." | Skip |
  | Not found (404 or 410 from the server, or a missing download) | "Couldn't play <title>. Its file is missing." | Skip |
  | Other | "Couldn't play <title>." | Skip |
- **Layout by window.** Now Playing picks its layout from the window's size and the device's posture, taking the first row that matches:

  | Window | Layout |
  |---|---|
  | Tabletop posture (half opened at a fold across the window), whatever its size | Tabletop |
  | Book posture (half opened at a fold down the window), whatever its size | Two panes |
  | Portrait, narrower than 840 | Portrait: the layout above |
  | Landscape, under 480 tall (a phone held sideways), whatever its width | Phone landscape |
  | 840 wide or more, or landscape and 480 tall or more | Two panes |

  - **Phone landscape:** three regions side by side: art | metadata, seekbar, transport and the bottom row, under the top bar | the open panel. The panel's area appears only while a panel is open; it grows out from the controls (`long`). Widths, in this order of priority: the art is a square sized from the window's height minus padding (24 each side, 24 above and below together), not from what is left after the controls. With no panel open it is narrower only so the controls keep 312, the narrowest their transport and bottom rows fit. An open panel is 280 wide, plus any width to spare up to 360; to make room, the art gives up width down to a floor of 160, then the panel narrows, down to 120. A window too narrow even for that shares the rest between art and panel in proportion to those floors, so nothing vanishes or overlaps. At 640 × 360 with a panel open: art 160, controls 312, panel 120. With reduce motion the area appears at its full width and the panel only crossfades. Tapping the active bottom button, or back, closes the panel.
    A short window also gets a 56 play button, and an open panel has no compact track header, since the metadata stays beside it.
  - **Two panes:** art on the left at 45% width, and the active panel on the right as tabs (Lyrics · Queue · Related). Both are visible at the same time, and controls run under the art. The tab shown is the open panel, or Queue when none is open, and choosing a tab opens that panel.
  - The open panel is one choice across the layouts: rotating, folding or unfolding keeps it. Two panes left on Queue without a choice leave no panel open in the other layouts.
  - **Tabletop:** split at the hinge. Above it, the top bar and the art; below it, where the device rests, the metadata, seekbar, transport and bottom row. An open panel takes the art's place above the hinge, as in portrait, without the compact track header since the metadata stays below.

```
┌──────────────────────────────────┐
│ ⌄    PLAYING FROM ALBUM        ⋮ │
│          In Rainbows             │
│ ░░░░░░░░ blurred art ░░░░░░░░░░░ │
│  ┌────────────────────────────┐  │
│  │                            │  │
│  │                            │  │
│  │      album art (sq)        │  │
│  │      swipe ◀ ▶ = skip      │  │
│  │                            │  │
│  └────────────────────────────┘  │
│  Nude                        ♡   │
│  Radiohead · In Rainbows         │
│  ━━━━━━━━━━━──────────────────   │
│  1:52     FLAC 16/44.1     4:15  │
│         ⏮     ( ▶ )     ⏭    ↻   │
│                                  │
│  ♪ Lyrics  ≡ Queue  ✦ Related  ⋮ │
└──────────────────────────────────┘
```

### 4.8 Queue
- The queue is Now Playing's Queue panel (§4.7); there is no separate queue screen. The wide player bar's queue button opens Now Playing on it.
- Header row above the list, two lines on the left (Symfonium): "3 of 11 · 48 min" in `titleSmall`, then "Ends 21:40" in `bodySmall` muted tnum. The first is the current track's place in the queue and the queue's total time. The second is the clock time it ends at the current speed; it follows the device's 12 or 24 hour setting, counts from now while paused, and is left out with repeat on, where the header keeps its height. On the right: jump to current track (Lucide `locate-fixed`, shown only when the current track is off-screen). Everything else for the whole queue is in Now Playing's ⋮ menu, so there is one ⋮: Save queue as playlist, Save queue to server, Load queue from server and Clear queue (with a confirm). The load's dialog uses the app's own colors, not the on-art ones. Saving to and loading from the server happen at once, whatever the queue sync setting; loading over a queue with tracks asks "Replace the queue?" first.
- No shuffle or repeat controls here. A queue is never reshuffled; the queue order is the play order. Repeat lives on the Now Playing transport (§4.7) and the player bar. To add shuffled albums to a queue, use Shuffle to queue (§5.9).
- **Continue from another device** banner, shown when the server queue is newer and `changedBy` is a different client:
  - Card: radius `lg`, `surfaceContainerHighest`, 16 padding, Lucide `monitor-smartphone` icon.
  - Text: "Continue from **Feishin**" in `titleSmall`, then "Nude · Radiohead · 2:31 · 5 min ago" in `bodySmall` muted. The compact version above the mini player keeps only the song and artist.
  - Buttons: "Continue" filled with `primary`, and "Dismiss" as a text button in `onSurfaceVariant`.
  - Placement: at the top of the queue. On app start, a compact version also docks above the mini player. When the local queue is empty it replaces the mini player. It stays until acted on or until local playback starts. One found while the local queue plays, because the server could not be reached before, stays until acted on (ADR-0004). Not shown if auto-adopt is on; show a snackbar "Continued from Feishin · Undo" instead.
- **Continue from another device** notification, for a newer queue found outside the app, by play pressed there while auto-adopt is off or once a server that could not be reached answers again (ADR-0004): title "Continue from Feishin", text "Nude · 2:31" and the save time as the notification's own time. One action, **Continue**, which takes the queue over and plays it. A tap opens the app, where the banner shows the same offer; swiping it away dismisses the offer. It goes whenever the offer does. Playing on does not decline it, unlike the banner, because the local queue was already playing when it was offered. It is not posted while the app is showing; the banner shows the offer there. Its own low-importance channel, so it makes no sound over the music, and the waveform small icon.
- List:
  - Collapsed history row at the top: "N played", tap to expand.
  - Rows have no fill of their own: they sit on Now Playing's background.
  - The current track: title in `primary` (its accent-use lightness, §2.1, so it reads on art), no fill, a 3-bar equalizer over its art that steps twice a second (paused or reduce motion = static bars), and a 2dp progress line along the row's bottom edge, under the title through the duration (`primary` over white @ 10%).
  - Then the upcoming tracks. Every row names only the artist under the title. A narrow panel, or a font size of 150% or more, puts the duration there too. The current track leaves out the favorite heart (§5.2), which would clash with its equalizer.
  - Offline, songs that are not downloaded are dimmed and not clickable (§5.2). Dragging, the swipes and ⋮ still work on them. The current track is never dimmed, because it may play from the stream cache.
- Row actions:
  - Drag handle (Lucide `grip-vertical`) at the start of the row (Symfonium) to reorder. Long-press anywhere on a row also starts a drag.
  - Swipe right: play next (icon `list-start`, `primary`).
  - Swipe left: remove (icon `trash`, `error`), with a "Removed <title>" snackbar and Undo. It stays when Now Playing switches panels or collapses. Undo puts back only the last removal, so a newer removal takes down the snackbar of the one before.
  - Both swipes trigger at 40% of the width with haptic feedback.
  - ⋮ (Lucide `ellipsis-vertical`) after the duration opens the song's context sheet (§5.7) in the app's own colors, with Play (the same as tapping the row; not on the current track or a dimmed one), Play next and Add to playlist as its quick actions, then Favorite (Remove from favorites when starred), Go to album, Go to artist, Info, then Remove from queue. Play next and Remove from queue are the swipes: Play next moves the track (left out for the current track and the one after it, where it would not move), and Remove from queue (`error`) shows the same "Removed <title>" snackbar with Undo. Favorite stars the song on every queue row and Now Playing's heart. Info is Now Playing's details sheet for that song. The ⋮ hides while its row is dragged; the row keeps its space.

### 4.9 Downloads (Library tab)
- Storage bar at the top: an 8-tall `LinearProgressIndicator` labelled "3.2 GB used · limit 10 GB", plus an "Offline mode" switch row.
- Sections:
  - Active: rows with art, title, a 2dp progress bar under the text, and pause/cancel.
  - Pinned ("Downloaded", with Remove all at the end of the header): albums and playlists as 64 rows with a status badge and size.
  - Failed: shows a retry action.
- Download state badge, used everywhere art appears:
  - 16dp circle at the bottom-right of the art (cards) or after the title (rows).
  - Queued: outline `arrow-down`. In progress: ring progress. Done: filled check in `success`.
- Queued songs download whenever the connection allows it:
  - Pinning, resuming or retrying starts at once, even while the work is waiting out a backoff. So do opening the app and joining another network with songs still queued.
  - A song the server cannot deliver is put aside while the others carry on. It is tried again with the next attempt and becomes Failed after ten of its own failures.
  - While the server or network is out, songs stay Queued however long it lasts, with growing pauses between attempts. An outage never makes a song Failed: an HTTP error counts against it only while the server itself answers. A song the server says it doesn't have is Failed at once.
  - No new song starts once the storage limit is reached or less than 500 MB is free on the device. A banner under the storage bar says so while songs wait. They start again when space is freed: at once if a download was removed or the limit raised, otherwise when the app is opened or joins a network.
  - Only a whole audio file counts as downloaded. A Wi-Fi login page is never saved as the song, and a partial file is continued only while the server still has the same file.
- When a pinned playlist, artist or album changes on the server, the songs that left it stay on the device until the ones that joined are downloaded (or have failed), so on mobile data there is still music to play. The page shows what the server has now, so they are found in the Library's other tabs meanwhile. If there is no space for the new songs, the old ones go first. Removing the download itself deletes its songs without waiting.
- Lyrics are kept with downloads. When a song finishes downloading its lyrics are fetched and stored on the device, so Now Playing shows them offline. This is best effort: a lyrics failure never fails the download, and servers without the `songLyrics` extension are skipped. Removing the download (once its Undo has passed) deletes them. Songs played without being downloaded keep their lyrics only in memory.
- Covers are kept with downloads too, so what is downloaded has its art offline on every screen, in the notification, on the lock screen, in the widgets and in Android Auto. Kept, at 1024, are the covers of the downloaded songs' albums, the pictures of their artists and album artists, and those of pinned playlists and artists. A song's own cover falls back to its album's, and is kept only where the album has none.
  - They are fetched as soon as something is pinned, before its songs are finished, and never hold up or fail a song. An answer that is not an image is never kept.
  - Whatever is missing, covers or lyrics, is fetched later without any action: when the app starts or opens, after a run of downloads, and on joining a network. This includes downloads made before covers were kept. It follows the Wi-Fi-only download setting, but does not wait for charging. A cover the server says it doesn't have is asked for again after a month.
  - When a sync brings a new version of a cover, the old one shows until the new one is fetched.
  - Removing a download (once its Undo has passed) deletes the covers nothing else downloaded shows. Signing out deletes them with the songs.
  - They are app storage that the system never clears, and don't count towards the storage limit or the space shown as used.

### 4.10 Settings
- Title: "Settings" in `headlineSmall` at the top of the list, under the back arrow; the bar shows it in `titleMedium` once it scrolls away.
- Each group is a card (Symfonium): radius `lg`, `surfaceContainer`, 16 side margins, 16 between cards, rows divided by `outlineVariant`, at most 640 wide. Its header sits above it in `labelLarge` muted.
- Rows: at least 56 tall for one line, 72 for two, each with a 24 leading Lucide icon in muted color. A row that opens a screen or a picker ends in a chevron; a switch row ends in its switch.
- Groups:
  - **Servers:** list, add, switch, remove. Tapping a server switches to it and says "Switched to <server>" (§5.7); tapping the active one does nothing. Removing asks first, and when the server is the active one the dialog names the server that takes over (the first one left), or says the user will be signed out. Each row also has an **Advanced** button (Lucide `settings`), which screen readers call "Advanced options for <server>".
    - Advanced replaces the list with a screen titled "Advanced": the server's name, "username · address", the editor of §4.11 filled with the account's options, and a full-width **Save**, outlined and disabled until something changes. The settings are card rows with icons and dividers. Back discards the edits and stops a running check. Edits survive rotation.
    - With a pinned certificate, the editor shows it under "Trust self-signed certificate" ("Pinned certificate": subject, issuer, expiry, SHA-256 fingerprint) with **Stop trusting this certificate**. The switch starts on, and turning it off stops trusting the certificate too. Either takes effect on Save.
    - Save first checks the connection with the edited options ("Checking…" with a spinner, the editor disabled). If it works, the options are saved, the capabilities re-read and a sync requested, the screen closes and "Saved the options for <server>" shows. It applies to everything the account requests, and the active server stays the same. If it fails, nothing is saved, and the error shows above Save with the edits kept. The errors read as at login, with **Review certificate** for a refused certificate; a rejected header blocks Save with "Fix the custom headers to save".
    - "Trust this certificate" in the review sheet replaces the pin and saves.
    - When the active server's certificate no longer matches its pin on app start, a snackbar says "The certificate for <server> changed" with **Review**, which opens that server's Advanced screen with the "Certificate changed" sheet up.
  - **Appearance:** Theme, Accent source with preset swatches, Now Playing background, Hero style (Tint / Blurred art), Compact headers, Dense rows (48), Home sections.
  - **Playback:** gapless; ReplayGain mode (Off, Track, Album), ReplayGain normalization (−18 LUFS ReplayGain 2.0, the default, or −23 LUFS EBU; a picker), and "Boost quiet tracks" (a switch, off by default; its summary says it uses more battery). Normalization and boost are disabled while the mode is Off. "Play when Bluetooth connects" (a switch, off by default): a Bluetooth audio device connecting resumes the queue, or this device's saved queue, unless something is already playing; turning it on asks for the Nearby devices permission, and losing that permission turns it off. Audio offload, crossfade (later).
  - **Streaming:** max bitrate and format for Wi-Fi and for mobile data.
  - **Downloads & storage:** download quality, cache size, storage limit.
  - **Queue sync:** "Sync play queue"; "Continue automatically" (auto-continue from other devices); "Ask in a notification" (a switch, on by default, disabled while Continue automatically is on): play pressed outside the app offers a newer queue in the *Continue from another device* notification (§4.8). Turning it on asks for the notification permission. Without that permission it reads off, but the choice is kept, so granting the permission later brings it back. A `bodySmall` note under the section says what play pressed outside the app does.
  - **Lyrics**, **Scrobbling**.
  - **About:** version; "Check for updates" (asks GitHub for the latest release; the summary says "Segue is up to date" or that the check failed). When there is a newer release the row becomes "Update to <version>": a tap downloads its APK, with the percentage in the summary, then Android asks the user to confirm, over whatever screen is open. Tapping the row again brings that confirmation back, or retries a failed download or install. A "What's new" row under it opens the release's GitHub page. A release without an APK, or any release in a local build, opens that page instead of downloading; "Check for updates automatically" (a switch, on by default: once a day on app start, a newer release shows a snackbar with **Update**, never over the sign-in screen, and after the first sync has ended. Update starts the download and opens Settings at About. Without an APK the action is **View**, which opens the GitHub page); licenses.
- Pickers open as bottom sheets with radio rows. Do not use dialogs for pickers.

### 4.11 Login / server setup
- One centered column, max width 400, 24 padding.
- Content, top to bottom:
  - "Segue" wordmark in `displaySmall`, weight 800, with "Connect to your Navidrome server" in `bodyMedium` muted.
  - Fields: M3 `OutlinedTextField`, radius `sm`. Server URL (prefix hint `https://`, URL keyboard), Username, Password (with a visibility toggle).
  - A collapsed "Advanced" section: self-signed certificate, legacy authentication, custom headers. Its header is a 48 tall row, "Advanced" in `labelLarge` accent text (§2.1) with a chevron (right when closed, down when open), and reads as a button that is "Collapsed" or "Expanded". Its content is one editor shared with Settings › Servers.
    - "Trust self-signed certificate": an M3 `Switch` row, off by default, where the whole row toggles. Under the title: "If the server's certificate isn't trusted, Segue shows its fingerprint. Check it, then trust that one certificate." With it on, the certificate review sheet opens by itself on a certificate error; turning it on while such an error shows opens the sheet too. It is a setting of the screen, not of the server account. Once a certificate is pinned, its details and **Stop trusting this certificate** show below the switch (§4.10). Trusting a certificate turns the switch on, and turning it off drops the pinned certificate.
    - "Use legacy authentication": an M3 `Switch` row, off by default, where the whole row toggles. Under the title, always shown: "Your password is sent in a reversible form. HTTPS is strongly recommended." in `bodyMedium` muted. When the server address starts with `http://`, instead: "This address uses http://, so anyone on the network can read your password." in `error`, with an alert icon.
    - "Custom headers": the title with "Sent with every request to this server, for example to get through a reverse proxy." in `bodyMedium` muted, one block per header, then an "Add header" text button. A header is a "Header name" field over a "Value" field, with a remove button (trash) beside them. Values are password fields: dots until the eye button reveals that one, and removing a header hides them all again. Errors show under their field: "Enter a header name", "Use letters, digits and symbols like - or _, with no spaces or colons", "Segue or the network sets this header, so you can't add it" (`Host`, `Content-Length`, `Range` and the like), and "Use plain English letters, digits and symbols on one line" for a value with a line break or a character a header can't carry. A header left completely empty is ignored. While any header is wrong, "Connect" tries nothing: the section opens and shows "Fix the custom headers to connect" in `error` under its header. Custom headers go only to the server's own host and port (an upgrade to HTTPS included), never to where it redirects elsewhere.
  - "Connect" button: full width, 48 tall.
- Steps: the `ping` and `getOpenSubsonicExtensions` checks run inline as the button changes to "Checking…" (with a spinner). Errors show under the relevant field ("Server not reachable", "Wrong username or password"). A server that can't check tokens (Subsonic errors 41 and 42) shows "This server can't check sign-in tokens. Turn on "Use legacy authentication" under Advanced." under Password, visible with the section closed, and without moving focus so the keyboard doesn't cover the switch. With legacy authentication already on, it is the usual "The server could not sign you in".
- **Trust on first use.** A certificate the device doesn't trust (an unknown issuer, an expired certificate or another name) shows "Secure connection failed. The server's certificate is not trusted." under Server URL, with a **Review certificate** text button below it, and doesn't move focus. Other TLS failures show the same message without the button.
  - The review sheet is a `ModalBottomSheet` shared with Settings › Servers: the title "Certificate not trusted", "Trust it only if the fingerprint matches your server's certificate.", then Subject, Issuer, Valid until (a long date in the user's locale) and SHA-256 fingerprint (colon-separated uppercase hex, monospace, as `openssl x509 -fingerprint -sha256` prints it), all selectable. Below them a full-width "Trust this certificate" button and a "Cancel" text button. Back, a swipe down and the scrim cancel too.
  - "Trust this certificate" pins the certificate's public key for this server account and connects again. A pinned certificate is accepted even if its name doesn't match the address. It is dropped if the address changes to another host or port.
  - When a certificate is pinned and the server presents a different one that the device doesn't trust either, the field reads "The certificate changed. It doesn't match the one you trusted." and the sheet is titled "Certificate changed", with "The server now presents a different certificate from the one you trusted. Trust it only if you expected the change, such as a renewal, and the fingerprint matches." in `error`.
- On success, go to Home immediately. The first sync shows a thin `LinearProgressIndicator` under the Home top bar with "Syncing library · 1,240 / 5,600 albums", the total being every album the server listed. The bar is indeterminate, labelled "Syncing library", until the first albums are counted. Until the server has listed them all there is no total, so it shows only the count ("Syncing library · 1,500 albums").

## 5. Components

### 5.1 Album card
- Width W comes from the grid cell or the section size. Art is a W×W square, radius `md`, with a `surfaceContainerHigh` placeholder showing a 24 Lucide `disc-3` icon in muted color.
- Below the art (Feishin "poster" style: no card surface, no padding): 8 gap, title in `titleSmall` (up to 2 lines; every card keeps room for both, so a row of cards is one height), 2 gap, subtitle in `bodySmall` muted (1 line). The subtitle is the artist, or the year on artist pages.
- Artist variant: circular art, centered text.
- Press: scale 0.97 (`medium`). Long-press: context sheet with a haptic (in the Library it starts multi-select, §5.10). Download badge per §4.9. A favorite has a 14 filled heart on a 24 circle of black @ 70%, at the top end of its art (Symfonium). The heart is `primary` lightened to stand out on the dark circle, the same in every theme. Row art and tightly pinched grids use a 9 heart on a 14 circle.

### 5.2 Track row
- 56 tall, 48 in dense mode. Horizontal padding 16. The row is the touch target; tap plays.

| Slot | Phone | Expanded (table, Feishin) |
|---|---|---|
| Leading | 40 art radius `sm`, **or** track # (32 wide, `labelMedium` tnum, muted) in album context | # · 40 art |
| Main | Title in `titleSmall` 1 line; secondary in `bodySmall` muted: "Artist · Album" (in album context just "Artist", and nothing where it is the album's own) | Title/artist column (flex 2) |
| — | — | Album (flex 1.5) · Genre (optional) · Plays (optional) |
| Badges | Explicit "E" (14 square, radius `xs`), heart, download badge | ♡ button before the badge and the duration |
| Duration | `labelMedium` muted tnum | Duration column |
| Trailing | ⋮ 40 icon button | ⋮ |

- Expanded width gets a sticky column header row: 36 tall, `labelSmall` uppercase muted, `outlineVariant` bottom divider. Windows under 480 tall keep the phone rows, whatever their width.
- **Long-press:** starts multi-select (§5.10) in the Library and on album, artist and playlist pages; elsewhere it opens the context sheet. The sheet is always on ⋮.
- **Favorite:** a small heart on the row's art (§5.1), or a 14 `primary` heart before the duration in album context and while selecting.
- At a font size of 150% or more the title takes up to two lines, and the heart, check (both 20) and duration lead the line under it, so only ⋮ stands beside them.
- Playing: title in accent text (§2.1), and the equalizer bars replace the number or overlay the art. Unavailable offline: 38% alpha, not clickable.
- **Swipes** (Symfonium, like the queue's §4.8): swipe right for Play next (Lucide `list-start`), left for Add to queue (`list-end`), both `primary`, revealed on `surfaceContainerHigh`. Both trigger at 40% of the width with a haptic tick, then the row springs back (`player`); there is no snackbar: the haptic tick and the revealed row are the feedback, unlike the menu's Play next (§5.7). They apply to album, artist (top songs), playlist, search and Library Songs rows. They do not apply in the queue (which has its own), in playlist edit mode, to unavailable rows, or while selecting. Accessibility services get both as custom actions.

### 5.3 Section header
- 48 tall, horizontal padding 16. Title in `titleLarge`, followed by a 20 muted chevron when the section has a full list. The whole header is then one button that opens it (Symfonium), read as "<title>, see all". An extra icon (Explore refresh) sits at the end, with its own 48 target.

### 5.4 Hero header
- Height wraps its content. Top padding = status bar + 8 on compact width, where the art sits between the top bar's buttons, and status bar + 56 on wider screens. Bottom padding: 16, or 0 on compact width under the second row, whose buttons bring their own space, and 8 for the phone landscape strip.
- Background, set by the "Hero style" setting:
  - **Tint** (default): a vertical gradient from the art tint at 100% to `background`, spanning hero height + 64.
  - **Blurred art** (Feishin `albumBackground`): pre-blurred bitmap at 70% opacity under `background`-colored gradients (top 5% to bottom 100%).
- Art: 200 on compact width, or 120 in a window under 700 tall, so two track rows show under the actions; 250 on medium and wider, radius `md`, shadow per §2.4.
- Compact width is centered: art, then 12, overline, title (max 3 lines, `headlineMedium`), metadata. Medium and wider follows the Feishin desktop grid: art on the left, text bottom-aligned on the right, title in `displaySmall`, min height 340 (less in a window too short for it).
- **Pills** (Feishin): Play · Play next · Add to queue, 64 wide and 40 tall with a 48 target, radius `full`, gap 8, in the middle of the first row with an icon button on each side, `play` fill with a 20 `onPlay` icon (filled play, `list-start`, `list-end`), no visible label. Screen readers hear "Play", "Play next" and "Add to queue". Pressed: scale 0.95 (`short`). While one fetches its songs, a spinner replaces its icon.
- **Second row**, 4 below: the rating stars in amber (Feishin; `#FCC419`, darker `#A85D00` on light), each 28 wide and 48 tall so they read as one control, and 48 icon buttons in `onSurface`, gap 4. On compact width both rows have a side margin of 8. A starred favorite is a filled heart in `primary`.
- Each action row wraps onto another line, 8 below, when its buttons don't fit, in every layout, so none is squeezed at narrow widths or large font sizes.
- **Short screens** (window height under 480, such as a phone in landscape): the wide grid needs both width 600 or more and height 480 or more. At width 600 or more a short window gets one compact strip, with no min height and 8 of bottom padding: an 88 art thumbnail, then 16, the text (title in `titleLarge`, at most 2 lines), then 16 and the actions at the end, pills and icon buttons in one row. The actions take the width they need, leaving the text at least 160, and wrap past that. Narrower short windows keep the centered layout, with the art at most 40% of the window height. Album details under the hero (genre pills, offline chip) go on one line. So in an 800 × 360 window, under a 24 status bar and above the 64 mini player, a single-disc album shows at least its first whole track without scrolling. The hero still draws art under the status bar.

### 5.5 Player bar (expanded) and mini player
- **Mini player:** see §3.
  - Layout: 16 start padding, 48 art (radius `sm`), 12 gap, title `titleSmall` / artist `bodySmall` muted, play/pause (a 40 `play` circle with a 20 filled `onPlay` icon, Feishin, 48 target), next (48).
  - Tap: expand. Drag up: Now Playing follows the finger up, and opens past 20% of the height or 1000dp/s; before that it falls back (`player`).
  - Horizontal swipe on the text area: next/previous. The text pages like a pager to reveal the adjacent track. Threshold 30% or 1000dp/s, with a haptic.
  - Swipe down: stop and clear the queue, with an Undo snackbar; direction locks at touch slop. It works from anywhere on the mini player, buttons included. The mini player follows the finger and fades. Threshold half its height or 1000dp/s, with a haptic: past it, it slides out (`medium`), or with reduce motion fades out in place; before it, it springs back (`player`).
  - Long-press: track context sheet.
  - Screen readers get a "Stop and clear queue" action: it stops playback and clears the queue, with an Undo snackbar (§5.7).
- **Player bar:** 80 tall, `surfaceContainer`, top border `outlineVariant`. Grid 1fr : 2fr : 1fr (Feishin).
  - Left: 56 art, title, artists.
  - Center: transport (sleep timer, prev, a 40 `play` circle, next, repeat; no shuffle, see §4.7) above a seekbar with times.
  - Seek line: the thin variant of Now Playing's seekbar (§4.7), between the elapsed time and the total. It is as thick as the volume slider and in the same neutral colors (Feishin), with no thumb, and grows a 12 thumb only while dragged. It takes 24 in the layout but takes touches over 48, centered on the line; where that overlaps the transport buttons, the buttons win. Tap or drag to seek; a drag seeks once, where it ends. Screen readers get the seekbar's semantics: "Seek", the elapsed time, and a set-progress action.
  - Repeat is announced as "Repeat" with its mode as the state: Off, All or One.
  - Right: lyrics, queue, volume slider (96 wide), ⋮.
  - Volume slider: sets the device's media volume, snapping to its volume steps, and follows the volume keys. Named "Volume" for screen readers, with its level as a percentage. Drawn as a filled bar in the neutral text color with no thumb (Feishin). Phones have none, in landscape either: the volume keys are enough.
  - Clicking the art or title opens Now Playing as the mini player does. Lyrics opens it on the Lyrics panel, and ⋮ with its ⋮ menu (§4.7) already open; queue opens it as the mini player does. Now Playing stays an overlay (ADR 0007); collapsing it forgets the panel, so the next open from anywhere else starts as before.
- **Buffering ring:** while the stream buffers, an indeterminate `CircularProgressIndicator` (stroke 2) circles play/pause. It shows only once buffering has lasted 300ms, so quick rebuffers don't flash it, and goes the moment buffering ends. The button keeps its icon: Pause while playback was asked for, so a tap pauses. The ring never moves the layout.
  - Mini player: 48, `onSurface`, around the 40 play circle.
  - Player bar: 48, `onSurface`, 2 clear of the 40 play circle.
  - Now Playing: 80 around the 72 circle (§4.7).

### 5.6 Chips and pills
- **Filter chip:** M3 `FilterChip`, 32 tall, radius `full`, `labelMedium`. Unselected: `surfaceContainerHigh` with an `outlineVariant` border. Selected: `primary` fill, `onPrimary` label, no border, leading check. An inverted chip (it hides what it names) looks selected with a leading ✕ instead.
- **Choice chip** (Search's kinds, where exactly one is always on): the same shape. Selected: `primary` fill, `onPrimary` label, no border and no check.
- **Pill** (genres, metadata on the hero), Feishin pill: 28 tall, radius `full`, `background` @ 50% fill, 1dp `outlineVariant` border, `labelMedium`, 12 horizontal padding. Tapping opens the genre.

### 5.7 Context menus and sheets
- Phone: `ModalBottomSheet`, `surfaceContainerHigh`, top radius `xl`, with a drag handle.
- Header: 48 art + title (`titleSmall`) + subtitle (muted), then a divider.
- **Add to playlist** uses the same header for what it adds: the first song's art, then "3 songs", or the song's title when it adds one, over a muted "Add to playlist"; a spinner sits at the end while it saves. Below come New playlist and the user's own playlists. While it saves, those rows are dimmed (38%) and ignore taps, so a second tap adds nothing. The New playlist name dialog (also Create and Rename on the Playlists tab) focuses its field on open, and the keyboard's Done creates it once the name isn't blank.
- **Quick actions** (Symfonium), under the header: Play, Play next and Add to queue as three equal buttons across the sheet, 56 tall, radius `lg`, `surfaceContainerHighest`, a 20 icon over a `labelMedium` label, gap 8, 16 side margins. An action that doesn't apply is left out and the others widen. A song's Play does what a tap on its row does, and the current song's own sheet has none.
- Rows: 48 tall, 20 icon, `bodyLarge` label. Related rows form groups, with an 8 gap and an `outlineVariant` divider between groups: queueing and playing, the library (playlist, favorite, download), going somewhere (album, artist, info), then destructive rows.
- Order for a song: Instant mix · Add to playlist · Favorite · Download · Go to album · Go to artist · Info, under the quick actions.
- **Info** opens a sheet with the same header over two groups, each under a `titleSmall` heading, with an 8 gap between them. **Tags**: album artist, track, disc, year, genre and BPM. **File**: format, bit rate, sample rate, bit depth, channels, size, ReplayGain and path. Sample rate, bit depth, channels and path come from the server when the sheet opens; the rest is in the library, so it shows offline too. A row without a value is left out, and so is a group without rows.
- Albums, artists and playlists add Shuffle and **Shuffle albums** at the top of the rows. Destructive items use `error`.
- Expanded width: `DropdownMenu` anchored at the press point, radius `lg`, same items, with the quick actions as its first rows.
- Snackbars: `inverseSurface`, radius `sm`, placed above the mini player, and over Now Playing while it is open. The app has one host for them, whatever screen raised them: they show one at a time in order, stay up for the long duration when they have an action and the short one otherwise, and screen readers announce each.
- **Feedback:** every action started from a menu or button says what happened, and every destructive one without a confirm dialog offers Undo instead.
  - Confirm: Play next and Add to queue ("Playing next: <title>", "Added 12 songs to the queue"), Add to playlist ("Added 3 songs to Road trip", and how many were already there, with View), Download from a hero or menu ("Downloading <name>", or "Downloading 3 items" for a selection), the sleep timer ("Pausing in 30 min", with Cancel), switching servers ("Switched to <server>"), and deleting a playlist ("Deleted <name>", after its confirm dialog).
  - Undo: removing a song from the queue (§4.8) or from a playlist, an instant mix that replaced a queue, "Stop and clear queue" on the mini player ("Queue cleared"; Undo brings the queue back paused), cancelling or removing a download (one Undo for a selection's, "Removed 3 downloads"), and an automatic adoption (§4.8). The server write or the file deletion waits until the snackbar has gone.
  - Silent: playing now (the music starting is the feedback) and the track-row swipes (§5.2).
  - Now Playing's Clear queue and Remove all downloads keep their confirm dialogs, with no Undo.

### 5.8 Empty, loading, error
- **Empty:** centered, a 32 Lucide icon, muted, in a 72 circle (Symfonium), 16 gap, `titleMedium`, `bodyMedium` muted (max 2 lines), optional `FilledTonalButton`. Example: "No downloads yet / Pin albums or playlists to listen offline".
- **Loading:**
  - Skeleton placeholders using the real layout: `surfaceContainerHigh` blocks with an alpha pulse 0.5 to 1.0 (1000ms, reverse). No shimmer gradient.
  - Show skeletons only when Room has no data and the load takes longer than 150ms.
  - Inline spinners: 20 `CircularProgressIndicator`, stroke 2.
- **Error:**
  - Room has data and the server can't be reached: show it, plus an "Offline · showing cached library" chip under the top bar (`surfaceContainerHighest`, `cloud-off` icon). Tapping the chip retries.
  - Room has data and the server answered with an error (signed out, refused, server error): show it without the chip. It is not offline.
  - Offline, lists narrowed to downloaded music get the same chip with "Offline · downloads only", or "Offline mode · downloads only" while the user's Offline mode is on (the Library shows it under the tab row). Without a network, tapping the chip retries; in Offline mode it opens Settings at Downloads & storage, where the switch is. On Library tabs with a Downloaded filter the chip is the first in the filter row and stands in for that filter, with the state description "On while offline".
  - Offline, an album, artist or playlist page opens with what Room has and does not ask the server; it refreshes once the device is back online.
  - Offline, a pull to refresh does not reach the server; a "You're offline" snackbar says so.
  - No data: the empty state with `error`-tinted icon, message, and a "Retry" button.
  - Offline, Home may have none of the downloads in its lists. It then says that they are in the Library, with a "Show downloads" button that opens the Library's Downloads tab.
  - Lyrics follow the downloads: offline, a downloaded song still shows its lyrics, kept with the download (§4.9).
  - Image load failure: keep the placeholder. Never show a broken-image icon.

### 5.9 Play / Shuffle albums
- 48 buttons at the end of the line that counts an album list's items (Feishin's list header), staying with that line and covering nothing:
  - **Shuffle albums:** a 24 shuffle-albums icon in `onSurface`.
  - **Play albums:** a 36 `play` circle with a 20 filled `onPlay` icon.
  - **Play next** and **Add to queue:** 24 icons in `onSurface`. Where the line has no room for them, such as at 200% text on a phone, they are rows of the ⋮ instead.
  - **⋮** ("Queue options for these albums"): Shuffle next, Shuffle to queue.
- Tap Play or Shuffle: play now. The queue is replaced and playback starts. Play keeps the albums in the order shown; Shuffle queues them in a fresh album order. Either way every album is written into the queue at once, in that order (no player shuffle mode), each whole, in disc and track order.
- Long-press Play or Shuffle (with a haptic): a menu of its two placements, next and to the queue.
- Hidden while the list is empty and while selecting.

```
│ (Recently added ▾)(Favorites)(Do │
│ 412 albums     ⤨  (▶)  ↱  ⇥   ⋮  │
│ ┌──────┐ ┌──────┐ ┌──────┐       │
│ │      │ │      │ │      │       │
```

### 5.10 Multi-select
- Where: the Library's Albums, Artists and Songs tabs (§4.2), and the track rows of album, artist (top songs) and playlist pages. Long-press an item to start with it, and keep the finger down and drag to select a range, as §4.2 describes. The pages' collapsed top bar hides its play button and ⋮ meanwhile, so the toolbar's are the only ones. On the pages, Back, close and dropping the last pick end selecting, and leaving the page for good does too; opening another page from it and coming back keeps the picks.
- **Selection toolbar** (Symfonium): floats at the bottom center, 12 above the mini player, in thumb reach. 56 tall, radius `full`, `surfaceContainerHighest`, no shadow, at most the content width less 16 on each side.
  - Contents: close (Lucide `x`, "Clear selection") · the count in `titleMedium` tnum · Play · Play next · Add to queue · Favorite · ⋮, each a 48 icon button in `onSurface`. Screen readers hear the count as "3 selected", and hear it again as it changes (a polite live region).
  - Favorite reads "Remove from favorites", with a filled heart, once every pick is one.
  - It slides up and fades in (`medium`), or only fades with reduce motion. The list adds its height plus margins to its bottom padding, and snackbars rise above it.
  - ⋮ opens what §4.2 says, for one pick or several. On a playlist its owner also gets Remove from playlist, last and in `error`, with Undo.
- **Selected card** (album, artist): `scrim` over the art in the art's shape, with a 24 `primary` circle holding a 16 `onPrimary` check at the top start of the art.
- **Selected row** (media row, track row): `primary` @ 16% fill across the row, and the same mark over its art. A track row with a number instead of art shows the mark in place of the number.
- **Unselected items** show an empty 24 circle, a 2 wide outline, in the same place while selecting: white over art (on a black @ 60% circle), `onSurfaceVariant` in place of a number. Selected items report the selected state to accessibility services, and long-press is announced as "Select".

## 6. Performance constraints that shape the design

- **No real-time blur** (ADR-0006). Every "blurred art" is built like this:
  1. Fetch `getCoverArt?size=128`. Reuse the row-size cache entry, so there is no extra request.
  2. Downscale to 32×32 and apply a CPU box blur (radius 3, 2 passes) in a Coil `Transformation` off the main thread.
  3. Cache under key `blur:<coverArtId>` in a memory LRU of 24 entries, and in the disk cache.
  4. Draw it scaled to fill with `FilterQuality.Low`. Bilinear upscaling of a 32px image looks blurred enough.
- Palette extraction (§2.1) uses the same 32px bitmap.
- **Cover sizes:** request `size` = the smallest bucket in {128, 256, 512, 1024} that is ≥ 0.9 × (display dp × density). The fixed set keeps Navidrome's resize cache hot and gives Coil only a few keys per image.

| Component | Display dp | `size` @ 2.625x (typical) |
|---|---|---|
| Track row, mini player, queue header, sheet header | 32–48 | 128 |
| Artist list circle, search circles | 48–96 | 128 / 256 |
| Album card (grid 112–190, carousel 112–176) | 112–190 | 256 / 512 |
| Feature carousel art, compact hero | 80–168 | 512 |
| Hero art | 200–250 | 1024 |
| Now Playing art | 312–560 | 1024 |
| Blur / palette source | 32 px | 128 (reused) |

- Coil config: memory cache 20% of the app heap, disk cache 512MB. Use `crossfade(200)` in lists, but no crossfade for Now Playing art (the pager handles that). Prefetch the next track's 1024 art when the track changes.
- **Kept covers** (§4.9) stand in wherever art is loaded (Coil, the notification's and Android Auto's loaders). Online the order is cache, server, then the kept cover if the request fails. While Offline it is cache, kept cover, then server, so no cover waits for a connection to time out. A kept cover is downsampled to the requested size as it is decoded, and is never written to the disk cache.
- Lists:
  - Fixed-height rows, stable `key` and `contentType`.
  - No `Modifier.shadow`, `alpha` layers or `clip` on nested layouts inside items. Clip only the image.
  - Equalizer bars run only for the visible playing row, and step twice a second instead of animating every frame (battery).
- Position ticker (battery): it runs only while a player surface is composed and at least `STARTED`. It samples once per second of the song, as the shown time changes, for every surface: mini player, seekbar and queue row. Lines step with the samples; never glide them between samples, which redraws the screen at the display's full rate for as long as music plays. Synced lyrics: next-line timer. Never poll from the background.
- Under Now Playing at rest, the shell is composed but not placed, so nothing under it draws. A drag down or the back gesture places it again in the same frame.
- Animate with `graphicsLayer` (translation, scale, alpha) only. Never animate layout size in lists. Lyric lines are a `LazyColumn`, and only the 2 lines around the active line animate.
- Marquee: only on the Now Playing title, and only while the screen is resumed.

## 7. App icon and brand

The mark is **Wave on vinyl**: a dark, grooved record with a seven-bar waveform riding across it. The bars shade from white into `primary`, which is the segue: one track handing over to the next.

- **Sources:** `docs/brand/icon.svg` (circle-masked, for docs and the README), `docs/brand/icon-full-bleed.svg` and `docs/brand/icon-512.png` (unmasked 108 canvas, for store listings, which apply their own mask). `docs/brand/generate.py` writes the SVGs and the vector drawables from the geometry below, so change it there and re-run it.
- **Adaptive icon** (`app/src/main/res/mipmap-anydpi/ic_launcher.xml`), on the 108 canvas, centered on (54, 54):

| Layer | Content |
|---|---|
| Background | `#0C0C0C` (Dark `background`) |
| Record | Circle r 31, `#171C29`. Grooves: rings r 26, 21, 16, 1 wide, white @ 6% |
| Waveform | 7 bars, 5.5 wide with fully rounded ends, 8 apart from x 30 to 78. Centers y 54, 44, 42, 54, 66, 64, 54; lengths 14, 22, 28, 30, 28, 22, 14 |
| Bar colors, left to right | `#FFFFFF` `#DDE7FF` `#BBCFFE` `#98B6FE` `#769EFD` `#5487FC` `#3574FC` |
| Monochrome (themed icons) | Same shapes, alpha only: record @ 16%, grooves @ 20%, bars @ 100% |

- Everything stays inside the 66 safe circle, so no launcher mask clips it.
- **Status bar:** the media notification's small icon (`media3_notification_small_icon`, in `app` so it outranks Media3's own alias) is the waveform alone, white, with no record. The record would read as a blob at 24.
- The download notification keeps the system download icon, because it says what the notification is about. The *Continue from another device* notification uses the waveform.
