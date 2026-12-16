# music widget™

Industrial, hardware-styled music widgets for the Android home screen. A small cream (or charcoal) device with screws, a speaker grille, a dot-matrix display, tactile buttons, an orange accent and a rotary volume knob. It controls whatever is playing on the phone.

![All five widgets, light and dark](docs/previews/showcase.png)

| Size | Widget | Contents |
| --- | --- | --- |
| 1×1 | Now Playing | Pixel artwork, equalizer, ◀◀ ▶ ▶▶ |
| 2×1 | Compact Player | Knob, title / artist, progress + time, artwork, transport, ♡ |
| 2×2 | Full Player | Signature layout: grille, knob, "Now playing" display with source badge, transport, ♡ |
| 4×1 | Minimal Bar | Artwork, title / artist, inline progress, transport, ♡ |
| 4×2 | Expanded Player | Large display with equalizer, knob, transport, ♡, shuffle / repeat |

All five sizes can be resized. Layouts re-measure at the size the launcher actually provides (see *Rendering*).

## Build

Requirements: JDK 17+, Android SDK 35.

```bash
./gradlew assembleDebug            # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest        # unit + rendering tests (writes docs/previews/*.png)
python3 tools/update_previews.py   # refresh the widget-picker preview images from those renders
python3 tools/gen_assets.py        # regenerate grille / equalizer drawables
python3 tools/gen_tactile.py       # regenerate the tactile button caps (PNG)
```

- Kotlin 2.0, AGP 8.7, Gradle 8.14.
- minSdk 26 (Android 8.0), targetSdk 35.
- Dependencies: `androidx.core` and `androidx.media` (for the compat shuffle/repeat API). No Glance, no Compose.

After installing, open the app once and tap **Allow media access**, then add a widget from the launcher (or use **+ Add** in the app).

## Architecture

```
app/src/main/java/com/katsu/musicwidget/
├── widget/            AppWidget side
│   ├── WidgetSize           5 form factors: layout, design size, features, font sizes
│   ├── MusicWidgetProvider  one provider subclass per size (separate picker entries)
│   ├── WidgetRenderer       NowPlaying snapshot → RemoteViews
│   ├── WidgetMetrics        measures each layout at the instance's real size
│   ├── WidgetUpdater        debounced full updates, partial progress / knob frames
│   └── WidgetActionReceiver button + knob taps
├── media/
│   ├── MediaListenerService NotificationListenerService: session access + change callbacks
│   ├── MediaSessions        active-session selection, NowPlaying snapshot, capabilities
│   ├── PlayerCommands       transport, like, shuffle, repeat (with fallbacks)
│   └── NowPlaying           immutable snapshot
├── audio/             Volume (local STREAM_MUSIC or remote/cast session), Haptics
├── render/            PixelFont (5×7 bitmap font), DitherArt, KnobRenderer
├── design/            WidgetTheme (light / dark tokens)
├── prefs/             Prefs (SharedPreferences)
└── ui/                MainActivity (setup, live previews, settings), VolumeActivity + KnobView
```

### Rendering approach (and why not Glance)

The design needs exact pixel typography, dithered monochrome artwork and a lit rotary knob. Glance can't produce those faithfully, so the widgets use classic `RemoteViews`:

- **The device body is a 9-patch drawn by `EnclosureRenderer`** at build time; the launcher scales it to the widget's real size. Layer-lists can't blur, so this is what gives the toy-like depth:
  - a warm-tinted soft ambient shadow plus a contact shadow
  - the orange slider tab
  - a thick plastic bevel along the bottom
  - the matte beige face with a soft top light, fine grain and a highlight rim
  - four metal screws
- **Tactile caps are pre-rendered PNGs** (`tools/gen_tactile.py`, xxxhdpi), each with:
  - a blurred drop shadow
  - a visible cylinder side
  - a convex face with a thin outline and sheen.

  The pressed variant travels down, its shadow tightens and the face darkens, and the glyph moves with it.
- **Pixel-exact content is drawn into bitmaps:**
  - the display text, in a hand-made 5×7 font with descenders and accent folding (é → e); other scripts fall back to the system monospace font
  - Floyd–Steinberg dithered album art
  - procedural placeholders (a vinyl record when there's no artwork, a padlock when setup is needed)
  - the player's monochrome app badge
  - the knob: a knurled beige cylinder with its own shadow and the volume arc.
- **Text scales with the display.** The pixel-font size is computed from the measured display panel. It is the smallest of:
  - a share of the display height, so the reference proportions hold
  - what lets a minimum number of characters fit across
  - what lets the whole text stack (label, title, artist, time) fit vertically.

  The time readout follows the same size.
- **Measure, then render.** `WidgetMetrics` inflates the same RemoteViews locally at the width and height the launcher reports for that instance. It reads the real slot sizes (title width, artwork, knob) and then renders bitmaps 1:1 for those slots, so text is never blurry and ellipsizes correctly. A second pass caps the artwork to a share of the display. On Android 12+ it also shrinks the buttons when the transport row would overflow, for example on a narrow phone 2×2.

### Media integration

Android only lets an app list and control other apps' media sessions (`MediaSessionManager.getActiveSessions`) if it holds an enabled `NotificationListenerService`. `MediaListenerService` exists for that purpose: it doesn't read notifications. It:

- tracks active sessions and prefers one that is playing, so any player works, not just Spotify;
- registers `MediaController.Callback`s and pushes debounced widget updates on metadata or playback changes;
- ticks progress bars only while playing and the screen is on, at an adaptive interval (duration ÷ 200, clamped to 1–5 s), sending one `partiallyUpdateAppWidget` per size;
- follows media volume, so knobs rotate when the hardware volume keys are used.

How each control degrades:

| Control | Order of attempts |
| --- | --- |
| Play / pause, next, previous | `MediaController` transport controls → system media-key event (works even without access) |
| Favourite ♡ | Player's own custom action (like / favourite / library / heart…) → heart or thumb `Rating` → disabled (an app-local favourites list is available as an opt-in setting, off by default) |
| Shuffle / repeat | Compat session modes (`MediaControllerCompat`) → player custom action → shown dimmed if unsupported |
| Artwork | `ALBUM_ART` / `ART` / `DISPLAY_ICON` bitmaps → content URIs → pixel-art placeholder |
| Tap on display / body | Player's `sessionActivity` → its launch intent → this app |

### Volume knob

- **Widget:** the left third of the knob turns volume down and the right third turns it up, by a configurable 1–3 steps. Volume is set through `AudioManager` on `STREAM_MUSIC`, or through the session's remote volume when casting. Each change animates the knob: 6 eased frames as partial updates, rotating the indicator and knurling while the arc fills and lights orange, then a settle frame. A haptic tick fires if enabled.
- **Centre tap:** opens `VolumeActivity`, a small translucent panel with a fully draggable `KnobView`. It uses relative rotation, so grabbing it never makes the value jump, gives a haptic detent per volume step and a stronger tick at the ends, and has −/+ buttons.

### Interaction details

Each effect uses something the launcher can run without the app, so nothing runs per frame in the app:

| Effect | How |
| --- | --- |
| Marquee for long titles / artists | Each line that doesn't fit is pre-rendered as 28 pixel-font frames (dwell, scroll in whole font pixels, dwell) inside a `ViewFlipper` with `autoStart`. The launcher flips them every 130 ms; title and artist scroll independently. Scrolling only runs while playing. When paused, or when the text fits, the flip interval is set to an hour and the line wraps or ellipsizes as before. Frames are `ALPHA_8` bitmaps tinted by a colour filter, to keep the payload small. |
| Artwork change | Instant. Flipper transitions were removed: see below. |
| Play / pause | Neutral ▶ cap and orange ▶II cap swap instantly. Press-in is the cap's pressed state (instant); release fades out over 140 ms. |
| Favourite | Outline heart ↔ filled orange heart, instant. Disabled when the player has no favourite action. |
| Volume | Knob frames animate the indicator and arc, and a "VOLUME nn%" readout with a segmented level bar covers the display, both as partial updates. The readout returns to Now Playing after ~1.6 s. Haptic ticks fire per tap, and in the drag panel per volume step. |
| Playing LED | A small lens beside the slider tab: lit orange with a tight glow while playing, dark otherwise. |
| Output indicator | A tiny pixel glyph (speaker, headphones, Bluetooth, cast) right-aligned on the "Now playing" line of the 2×2 and 4×2. It updates on device connect and disconnect (`AudioDeviceCallback`). |
| Progress | Segmented bright fill (3 on / 1 off) over a dotted track, synced to the session position. |

**Why there are no crossfades or dissolves.** When an app sends a partial update, Android merges it into the widget's stored RemoteViews and sends the launcher the whole thing again. `ViewAnimator.setDisplayedChild` restarts the in-animation even when the child doesn't change, so a crossfade replays on every progress tick and the widget flickers. For the same reason the marquee never resets its own frame. Full updates only happen when something visible changes (the track, artwork, play/like/shuffle/repeat state, output route, a seek, or a theme/setting/size change), and progress ticks every 2–10 s. The time readout is a `Chronometer`, so it stays exact.

**Sizing.** The enclosure is a 9-patch (`enclosure_{light,dark}.9.png`, generated from `EnclosureRenderer` by `ChromeAssetsTest` + `tools/make_chrome.py`). The launcher scales it to the widget's real size, so the body never depends on the size the launcher reports. Screws, LED, tab and grain are small fixed-size views. Reported sizes larger than the screen are treated as pixels (some launchers report px instead of dp).

## Platform limitations

- **No drag gestures on home-screen widgets.** RemoteViews only deliver clicks. This is why the widget knob uses tap zones plus a separate panel for dragging, as described above. Long-press is also unavailable to widgets: the launcher uses it to move or resize them.
- **Notification access is required for metadata and third-party control.** Without it, the widgets show a *Setup needed* state, and play/pause/next/previous still work through media-key events.
- **"Like" is not a standard media-session action.** Players expose it differently, or not at all. If nothing usable is published, ♡ is shown disabled rather than inventing a state. The app has an opt-in local favourites list for those players.
- **No real audio analysis.** A true audio-reactive spectrum would need `android.media.audiofx.Visualizer`, which requires the microphone (`RECORD_AUDIO`) permission. Instead, the equalizer is a restrained, low-frequency frame loop that only runs while playing, and it doesn't claim to measure anything.
- **Output indicator accuracy.** On Android 13+ it shows the device media is actually routed to. On older versions it is inferred from connected outputs: Bluetooth, then wired, then speaker, or cast when the session plays remotely.
- **Shuffle and repeat state** is only readable from sessions built on the compat or Media3 APIs, or through custom actions. Otherwise the buttons still send the command but can't show the current state.
- **Animation budget.** RemoteViews can't run arbitrary animations:
  - the equalizer is an `animation-list` looped by an indeterminate `ProgressBar` inside the launcher
  - elapsed time is a `Chronometer` (shown as `MM:SS`)
  - the knob animates with a few partial updates.

  Nothing wakes the app every frame. Some launchers pause or throttle widget animations, and the equalizer can be turned off in the app.
- **Visual details that vary by version.** Button scaling to the widget size needs Android 12+. On Android 8–11 buttons keep their design size; the enclosure, shadows and grain render the same everywhere.
- **Launcher variance.** Cell sizes differ between launchers. Layouts use weights and re-measure on resize (`onAppWidgetOptionsChanged`); very small custom sizes can still truncate text, which then ellipsizes.

## Testing

`./gradlew testDebugUnitTest` runs Robolectric with native graphics:

- `WidgetRenderTest` inflates each widget's real RemoteViews, applies and measures it, and writes PNGs:
  - every size in light and dark
  - the setup, idle and no-artwork / long-title states
  - phone and tablet cell sizes (`resize_*`).
- `BehaviourTest` covers:
  - widget placement
  - knob taps changing the real media volume by the configured number of steps
  - knob angle mapping and time formatting
  - the app and volume screens rendering.
- `PixelFontTest` checks glyph coverage, word wrap and ellipsizing.

There was no emulator or device available while building this, so behaviour on real launchers (Pixel Launcher, One UI, Nova, …) and with real players still needs checking by hand.
