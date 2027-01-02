# Design — OrbisLink TV (Sprint 3)

Source: the user's mockup and brief (2026-12-06, made with another tool that did not know this app), adapted by the
lead to what the app and OrbisLink beta really do. Where the brief and the code disagree, this document wins; anything
not here follows the brief.

## Scope (owner rule, 2026-12-21; Store and Trophy Vault added the same day) — read this first

The TV app is for **Remote Play, running what is already on the console, installing on the console what the Store
lists, and showing the console's trophies read-only.** It never signs, builds or converts games, holds no keys, and
gets no features outside this list:

- Remote Play (registration, wake, stream, settings, overlay) and the microphone;
- controllers and the remote;
- the Payloads page: run or start at boot what is already on the console, with the QR of an entry's official page;
  start at boot only orders files already there (an empty marker, or the activator's own list/ini naming that file):
  the page never sends or downloads a payload (test `PayloadsEngineTest.setBootOnlyOrdersFilesAlreadyOnTheConsole`),
  and the only one the app ever sends is NOVA, below;
- the **Store**: shows what the PC app's store shows and installs it on the console (owner rule, 2026-12-23; it replaces
  the earlier "homebrew only" one).
  - Same logic, sources and checks as the PC app's store: the prosperostore.net catalogue's signature; PKG-Zone's list by
    its MD5, a package by its MD5 and by being a package. No content filter of its own: like the PC app, it hosts
    nothing and shows what the stores list. A source decision taken for the PC applies here too.
  - The console installs (etaHEN's package installer/DPI or equivalent), from a copy already whole and verified on it;
    the TV keeps no large packages and builds nothing. No fPKG building, no keys, no converters. How: "Store" below.
  - The official tools (the list is in "Store" below) follow the PC's rules: the project's official release only,
    SHA-256 checked, the hash kept per version, confirmation the first time; and, like the PC, only in test builds.
  - Confirmation before installing and before removing, progress shown, errors in plain words, remote focus on
    everything.
- the **Trophy Vault**: the console's trophies, read-only (see "Trophy Vault" below for the owner's decisions: FTP
  only, PS4 first, PS5 in test builds, nothing written, account data only on screen);
- **Where and when the Store and the Trophy Vault appear (owner rule, 2026-12-21):**
  - No general entry: no tab, no main-menu item, no global shortcut for either. The old "Trophy Vault tab" plan is
    replaced by this.
  - They live inside each console's card (or its page): the user picks a console first, then sees "Store" and
    "Trophies" for that console only.
  - They appear only while that console is unlocked (jailbroken, with the service they need running). On a console
    without a jailbreak they are not shown; if no console on the network is unlocked, they appear nowhere.
  - Detection uses the Payloads page's FTP server and, since the owner's review of 2026-12-23, who answers on the
    package installer's port ("Unlocked", below): readings only. A silent installer never hides the Store.
  - The state stays current: if the console restarts and loses its jailbreak, the options disappear; if that happens
    while the Store or Trophies is open, a clear message is shown and the user is taken back to the console's card,
    with no stray errors.
- **How the Store and the Trophy Vault look (owner rule, 2026-12-21):** part of the same app. Only the components,
  colours, typography, spacing, motion and focus patterns the TV already has (console card/page, billboard, Payloads,
  Settings): no new styles and no components of their own. The design critic compares mockups with the current screens
  and approves the coherence before implementation; at the end, captures side by side with the existing screens, EN and
  pt-PT, at 1920×1080.
- receiving a Remote Play registration from the PC (orbislink-transfer);
- **the games** (owner rule, 2026-12-25; none of it is built yet): the PC's library and the console's, seen from the TV,
  where a game with its updates and DLC is one entry; asking for an install; a `.pkg` sent from the phone, only in
  passing; the console's captures, seen as they are and never decrypted; and removing a PS5 game through ShadowMountPlus,
  that one action only. The TV stores no games and converts nothing: only the PC does. What a console has, or has on its
  way, is never offered (`library/InstallRules.kt`), and nobody chooses the console for the person;
- **NOVA** (experimental, test builds only): its status, events, free space, notices and permissions and, since the
  scope change of 2026-12-24, connecting, reconnecting and updating it from the TV with the PC app's rules ("NOVA on
  the console" below). Choosing a file and removing NOVA from the console stay on the PC; "Forget" is on this TV only.

Out of scope for the TV, even read-only: the console environment (etaHEN/ShadowMountPlus settings, firmware advice),
ShadowMountPlus pages, saves, fPKG/keys, converters, file managers. Those live in the PC app only. A request
that would widen this scope goes to the owner first. Sections below that predate this rule are history where they
disagree with it.

## Side sheets, questions and new screens (owner's norm, 2026-12-24)

The owner chose this look for the Store's app sheet and made it the norm for the whole app from here on. One set of
parts in `ui/consoles/Billboard.kt` draws it; a new screen uses them and draws no buttons of its own.
- **The foot** (`SheetFoot`): a dark bar (`#111114`) at the bottom of the panel, always on screen, with **at most two
  buttons, side by side, the same size** (56 dp high, 12 dp apart, 48 dp from the panel's edges). One alone takes the
  whole row. What the sheet is for is on the left and Close on the right; in a question the safe answer is on the left,
  with the focus. The two labels share one size, 18 sp or the largest under it (12 at least) at which each fits in two
  lines with no word cut.
- **A button** keeps its box with and without the focus: at rest 24% white; focused a white fill inside a 2 dp white
  ring. One that cannot be undone has an outline and red text at rest.
- **Facts** are a table (`DetailLine`): the label at the left, the value at the right, a hairline over each.
- **What is asked for less often** (another store's Install, Remove, Forget) is a line under the table
  (`SheetButton`), red when it takes something away; never a third button at the foot, and never the first focus.

## NOVA on the console (2026-12-24)

The logic is in `novasetup/` (`NovaReleases`, `NovaSetup`, `NovaPanel`, `NovaChoices`), `NovaConfig` and `LoaderSession`
(`:remoteplay`) and `NovaViewModel`. The rules are the PC app's (its `docs/NOVA_INTEGRATION.md`).
- **What is sent**: only the file of NOVA-HEN's newest official release for that console, over HTTPS, with its manifest,
  size and SHA-256 checked. One check that fails, or a console type nobody read, and nothing is sent. The same
  version with another hash is refused from its first download on.
- **One press sends it**: "Send NOVA-HEN" on the console's page opens NOVA's page and, once that has looked for a NOVA
  and found none, sends the newest, or the kept file without internet. Only that press does: not the page shown again or
  made anew, nor a connection that comes back. When the last file went to the console and no NOVA was seen after it, and
  nobody read that yet, the press says it and sends nothing: that NOVA may run unseen. The first time on each console
  one question is asked (the origin, the licence, the connection that is not encrypted); after its yes the press is
  enough, also for a newer version. The button says "NOVA", and sends nothing, while this TV knows that one runs there:
  NOVA's page or a job had its answer in this run of the app, and the console was not seen asleep or gone, nor to lose
  its jailbreak, since. No console is asked anything for it.
- **Reconnect** sends the last good file kept on the TV, with its hash checked again, and needs no internet. Connect
  falls back on it when GitHub does not answer, and says so.
- **One NOVA for both apps.** Before the download and again right before sending, the TV looks whether a NOVA answers;
  one that does is used, never joined by a second. Only a port that takes no connection counts as no NOVA: whatever else
  is there (full, slow, or not understood) gets nothing sent beside it, and the page's button is "Check again". A file
  that went and finds a NOVA this TV does not see ends by itself (it prints so on the loader's connection): the page
  says at once to restart the console. Pairing with it is by the code on the console's screen. An older NOVA that cannot
  show one says to restart the console. Updating one that runs starts with that restart too.
- **When none runs**, the file goes to the loader (9021) and the code comes back on that same connection. The code goes
  to the pairing and nowhere else; the pairing goes to the store under the Keystore key.
- **`/data/nova/config.json`** is written for three things only: the access from the local network (without it no app can
  reach NOVA), the free space and the notices, each only ever turned **on** (the other app may want it). `features.files`
  is never written. The file is never opened for writing: the new one goes beside it, is read back, the old one is read
  again and must not have changed, and only then it is renamed; 5 seconds later it is read once more, and what another
  app or NOVA put in its place meanwhile is merged with, up to three times ("Confirming…"). One that is not schema 2 is left alone, and so is one with a number or a text that cannot be written back.
  The rules and the names are the PC's: `config.json.orbislink-<installation>-new` and `-old` are each installation's
  own, `config.json.orbislink-backup` is shared. The backup is the last file any app saved; it is used if the file is lost
  or half there, and when a value in the file is no longer the backup's the page asks which stay. It never chooses.
  Two limits. With a server that refuses to rename over a file (none is known on these consoles), a change cut between
  the two renames leaves no file; a NOVA started before the next change then writes its defaults, and the page asks
  about them. And two apps that rename in the same instant can still lose one's change: it is seen 5 seconds later, and
  made again, unless that app is closed by then.
- **Cancel** works until the console is touched: its settings or its loader.
- **Requests**: one login each time a NOVA answers, none after a refused one. Only the free space is on a timer: every
  5 s while the page is shown, 5, 10, 20, 40, 60 s while nobody answers, 60 s after a refusal; no number older than 15 s.
- **The page** reads one state object (`NovaUiState.panel`): five states (Connected, Not connected, No answer, Working,
  Failed), one main action and "or reconnect". One is a question, that of the first time (`confirms`).

Different from the PC: the second look before sending; its own names for the temporary file and the backup (it reads the
PC's backup if it has none); a job goes on when its page is left; no NOVA log and no automatic update.

## Premiere (2026-12-14)

Replaces Night aurora's colours, focus, type, navigation and screens; where it disagrees with any section below, it
wins. Contract: the design plan v2 (not in the repository); deviations are listed at the end of this section.

- Colours (`ui/theme/Theme.kt`): canvas black; resting controls are white glass at 24% (`glass`; 26% `glassRaised`
  for filled PIN slots), cards and panels whose backdrop may be bright are opaque `#1C1C20` (`panel`, raised `#26262B`); text
  white and white at 72%, nothing dimmer; state only: ready `#3DD68C`, standby `#F5B83D`, error `#FF5D6C`, always
  with a word. The accent presets stay (Settings > Appearance) as decoration only: the open tab's underline and small
  detail, never focus, never a large fill, never the only sign of a state.
- One white: the focused control is the only white fill on screen (`#F0F0F0`, black content, 5% larger in 120 ms;
  no scale with the system's animations off). Tiles and cards keep their fill and get a 3 dp white ring 2 dp outside
  them, 6% larger. No glow or shadow anywhere, no 1 dp lines.
- Type: Archivo SemiCondensed ExtraBold (OFL, `res/font/archivo_semicondensed_extrabold.ttf`, licence in
  `app/third-party-notices/`) for page titles (40 sp) and the hero (56 sp); Figtree for the rest: row titles 24,
  buttons 18, body 17, captions 14. Interface sizes Small 0.85, Medium 1.0, Large 1.15.
- Navigation: a top bar (the logo and "OrbisLink", Consoles, Settings, and About as an icon at the right that shows
  its name while focused). A tab opens 250 ms after it takes the focus, so passing over one builds nothing; Down on a
  tab opens it at once and enters it. The bar slides away while the focus is below the screen's top row and comes
  back with it or with Back. Only Up reaches the bar: Left or Right at a screen's edge stays put. Back from a page
  lands on the control that opened it; a screen reached from its tab keeps the focus where the tab put it. L1/R1 still switch sections and are not printed anywhere; there is no key-hint footer.
- Backdrop: Orbit is the default. Its video plays in a SurfaceView (its own hardware layer: the interface is not drawn
  again per video frame), the still above it until the first frame; the scene is composed to the right (zoomed 1.24×
  from its left edge, the cluster at about 62% of the width). Black scrims baked as dithered tiles
  (`scripts/make-scrims.py`): from the left (92% to 40% of the width, nothing at 75%), from the bottom (over 45%), and
  under the top bar (70% over 120 dp), over every backdrop. The veil over the video is 0.40–0.55 on Consoles (Low
  0.55 / Medium 0.45 / High 0.40), where the text stays on the scrims, and on NOVA, which adds its own; elsewhere it stays 0.70–0.78 for now.
  `ContrastTest` checks every text of Consoles' states, its sheet, the registration page and NOVA's (with its glow) over the brightest pixel of
  each backdrop (`scripts/make-contrast-fixtures.py`, fixtures in `app/src/test/resources/contrast/`): 4.5:1, 7:1 up
  to 20 sp. The red of what cannot be undone is checked in every place it is drawn, at rest and focused; it needs an
  opaque panel under it (7.5:1), or the scrim: on 26% white it is 4.5:1 even over black.
- Billboard (Consoles): the hero console bottom-weighted on the left, at most 46% of the width (a meta line, 24 dp
  gaps and no dots: state, "Not registered", the unlock, the kind and the IP address in tabular figures at 72%; on
  overflow the kind goes first, the address always stays; the name in the hero face at 56, 44 or 36 sp in at most two
  lines, its letters made of dots of light (`ui/theme/DotLight.kt`; whole px, 5 at 1080p; ordinary type at 36 sp,
  under 14 rows of dots for a capital, or with a letter Archivo has not) whose strength goes with the state's word
  (Ready 1, Standby 0.88, Unknown 0.74): from one state or console to the next only the dots that differ change, from
  the top, in 0.45 s, and while it connects it is no stronger than in Standby and one light crosses it once (1.9 s);
  with no animations or motion Off, at once and none; the last session as "Last played today, 1 h 12 min, 1080p 60 fps"), one fixed primary slot (Play,
  Wake and play on a console in standby, Register this TV; Add by IP address with no console) that keeps its
  place and size in every state (176–240 dp, one width, centred, wider for Wake and play's words only while the console
  sleeps, as an awake one's row of six has no room for them; it grows from its left edge; Search
again with Add by IP beside it after a failed search, under a 28 dp red alert), Payloads (an open padlock when
unlocked) and, when registered, NOVA or Send NOVA-HEN (the same button: it keeps the focus when its name changes), and ⋯ (More); under it "Your consoles", a row of
  16:9 tiles (atlas art cropped per console and graded by state; name, then a dot, the state and the address; the
  kind in a pill top right and, when unlocked, a padlock pill with the HEN's name top left) and the row's own tiles
  (Add by IP, Search again, Receive from PC when offered), peeking at the screen's bottom until it has the focus. The
  backdrop is graded by the hero's state too (standby darker and a little amber, unknown mostly black). A tile
  becomes the hero 250 ms after it takes the focus; OK makes it the hero at once and focuses the primary slot (also after More); passing over a console tile onto
  one of the row's own tiles makes no hero. When a hero action becomes another button or goes away, the focus goes to
  the primary slot. ⋯, Start/Menu or a
  long OK opens a side sheet: the name in Archivo 32, a table of details (console, address, registration, PSN
  account as its name or "ID ending in 7201", never the full id; unlock), then Stream
  settings (registered; the values in use under its name, "720p · 60 fps · Auto · H.264", 15 sp in tabular figures,
  full white: 72% on a resting row's glass is 5:1), On another device (while the console's FTP server answers) and Forget, a line in red text; at the foot Register or Wake when offered, and Close. The sheet is 432 dp
  wide. The first focus is Register, Wake, Stream settings or Close, never Forget. Stream settings opens a second level
  of the same sheet: Resolution, Frame rate, Bitrate and Codec as full-width rows, the name on the left and the value
  on the right between ‹ › chevrons (20 dp, 72%) in tabular figures ("Bitrate ‹ Auto (10 Mbit/s) ›"). Right and OK
  step a value up, Left down, round at either end, and it is kept at once; TalkBack hears the name as the row's
  description and the value as its state, spoken on each step. The level shows and steps the settings as stored, for
  every console: where a console cannot use HEVC (a PS4, or no hardware HEVC decoder on this TV) Codec keeps the stored value,
  does not change, and says why 4 dp under it ("A PS4 streams in H.264 only."; TalkBack: "HEVC (H.264 on this
  console)" and the reason); the backend resolves the codec per console when a session starts. Then Done, 24 dp
  below. "For every console on this TV" is under the title, and both are the level's pane title. Back or Done returns
  to Stream settings, also after a Forget that was cancelled. Forget asks first ("Forget <name>?") on
  Cancel. TalkBack hears a state change of the same hero only, and a tile's address last. Back leaves one level at a time. The app opens with the focus on the primary
  slot. Until the stored registrations have answered, the hero shows placeholders instead of empty space: the meta
  line's chips (pills), the name as a bar 56 sp tall and 40% of the width and the last-session line; then its real
  text ("Looking for consoles…"), without waiting for discovery. Until the first discovery has answered too, the
  primary slot's shape (176 × 48 dp, 12 dp corners) and three tiles (12 dp corners) stay placeholders. All are white
  at 14%, quieter than a panel: a projector turns the panel tone near white. One slow light band sweeps across them every 1.6 s, none with the system's
  animations or the app's Animated background off; never a spinner. They take no focus (TalkBack reads them as the
  search under way), so the focus stays on the top bar and moves to the primary slot once the consoles answer; they
  cross-fade to the real content in 150 ms. A later Search again keeps the real hero: its tile
  says "Searching…", then what came of it, until the focus moves on; TalkBack hears both.
  Screenshots: `consoles-*-1080p.png` (loading, standby, unregistered, empty, error, row, sheet, stream-settings,
  forget-confirm, long-name-large, en-xa-large, font-scale-115, no-controller, connect-error-long-large) and
  `register-account-medium-1080p.png`.
- Play (the launch): there is no page before the stream. Play becomes "Connecting…" in place (no icon, the label
  3 dp higher over a 3 dp indeterminate bar inside the button: the track at 20%, a 30% segment crossing it every
  1.2 s), one width with Play and "Cancelling…", the labels cross-faded in 150 ms; Payloads and ⋯ fade to 40%
  with it. The button keeps the focus: no direction leaves it, Menu opens nothing, a second OK starts nothing. TalkBack
  hears it as a busy indicator whose state is "Connecting to console <name>…", then "Cancelling the connection…". Back
  cancels, with no message after, but for a console this Play woke (below). After 6 s still connecting, one muted line under the hero says "Still connecting.
  Press Back to cancel."; before that, with no gamepad connected, it says "Turn on or pair a controller to play." (in
  after 80 ms over 200 ms, out in 150 ms; nothing about controllers at rest, where they are only in Settings). Where
  text is larger than Medium's own, that line takes the place of the running game's and the last session's. The
  console's sign-in passcode is asked over the billboard. On success, the console's tile grows into the window (500 ms
  on the standard curve, (0.4, 0, 0.2, 1); corners 12 → 0 dp), darkening to 50% over its second half so its
  upscaled picture reads as a dimmed backdrop; the billboard dims to 60% under it in the first 200 ms, on the house
  curve, before the cover's edge reaches the hero's text. Orbit's video stops only under the full-screen cover, and
  never on a cancel. The stream surface opens after the session connects; the decoder keeps the codec header for that
  (chiaki sends it once, before there is a surface) and starts from it and a keyframe it asks for. The stream opens
  under the cover, which fades out in 250 ms at the first frame, at a key pressed meanwhile (Back would open the
  stream's menu unseen under it), or after 2 s; after 500 ms with no frame, Play's bar
  fades in on it (white, 240 dp wide, 56 dp above the bottom edge) so the progress the user started carries on. This
  is the flow's one orchestrated motion. On a failure, even under the cover, the stream never stays open: the button
  is Play again at once and shakes 120 ms later (280 ms, 8 dp), and why takes the hero's message slot 150 ms after the
  failure (the error's red dot; a live region, read once), the focus still on Play; the next Play clears it. A
  stream that ends comes back to the billboard from black (250 ms) with why under the hero. While a message shows,
  the running game's and the last session's lines give it room (150 ms), so a long name and a long message keep the
  hero under the top bar. A message is said once: it is gone after another tab or Home. With the system's "Remove
  animations" (read at each launch) there is no shake, no bar (the word carries the state), no growth, no hold bar
  and no fades: each step is a cut. Screenshots: `consoles-connecting-medium-1080p.png`,
  `consoles-connecting-large-1080p.png`, `consoles-connect-error-medium-1080p.png`,
  `consoles-connect-error-long-large-1080p.png`, `consoles-no-controller-medium-1080p.png` (connecting with no
  gamepad), `consoles-launch-expand-medium-1080p.png` (half-way, for review).
- Wake and play (the launch of a console in standby): one press asks for the microphone as any Play does, sends the
  wake-up, waits until the console answers as awake and 5 s more, and connects; a wake-up already sent is not sent anew.
  In the button, each step as it is: "Waking…", "Preparing…" (it is on), "Connecting…"; after 6 s the line under the
  hero says the same step and that Back cancels. The console stays on after a Back, and the hero says so: "The console was
  already asked to turn on.", then "The console was turned on and stays on." once it answers; nothing when it was on
  before, or when Back came before the wake-up went out, which then does not go. A microphone question left without an answer
  wakes nothing; a refusal plays without it. A wake-up that fails opens no session: its own error shows. One that never
  woke says so after two minutes. More has Wake alone, for the Store or the captures.
- Tip about OrbisLink for PC (`ui/consoles/PromoCard.kt`): with at least one console, never while loading or in an
  error state, one full-width card sits under the row, below the fold: the PC app's mark (112 dp, the OrbisLink logo
  rendered per density by `branding/logo`) and "OrbisLink for PC" in the display face, one muted line under it, on the
  opaque tile panel with the tiles' 12 dp corners; focused it gets the tiles' white ring (one white). Only Down from a
  tile reaches it; Up and Back return to the tile focused
  last (so does the card going away while focused), Left, Right and Down do nothing, and the hero stays the last console. OK opens a side sheet (640 dp, like a
  console's): the mark and the name, what the app does and how to get it (EN and pt-PT), a screenshot of the PC app
  made with a fake console, the releases page as a QR code of up to 164 dp (1 px per module from
  `scripts/make-promo-assets.py`, drawn unfiltered, a whole number of pixels a module, on a 72% white tile, so it is never the focus white) with
  `github.com/NosferatuZodd7/OrbisLink/releases` under it, always whole (at Large with large system text the QR stands beside the text, without the screenshot), and at the foot Close (focused first) and Don't show again. Back closes
  it onto the card. Don't show again removes the card at once (200 ms collapse), with no confirmation, and turns off
  Settings > Appearance > "Tip about OrbisLink for PC" (`show_sibling_tip`, on by default), the one way back. Local
  content only: no network. Screenshots: `consoles-promo-medium-1080p.png`, `consoles-promo-details-medium-1080p.png`.
- Unlocked: after each discovery (one that nobody asked for skips the consoles already told) the app asks every ready
  console once, off the main thread, for its FTP greeting
  and `LIST /data/` (PS4 port 2121; PS5 1337, 2121, 21, then 2120, all at once, and the first in that order that answers counts; short timeouts; `remoteplay/payloads/Unlock.kt`), and at the
  same time its package installer's port (1.2 s to connect, 2 s for a whole answer, once: a PS4's port that timed out is
  not asked again; a PS5's 12800 is asked first, 9090 only after it and the FTP server, where neither says that another jailbreak runs, and 7070 last, where neither installs). No answer from either is "Remote Play only"; an installer that answers
  without the FTP server still names the jailbreak, keeps the Store, which says that FTP is off, and hides the trophies.
  Nothing shows while it asks; the answer stays until the next one. Payloads asks again before each reading of its list and before a run.
- **Which jailbreak**: who answers decides, never the folders in `/data`, which outlive a restart. One function
  (`UnlockDetect.detect`), the same rule as the PC app, in this order; an answer that is wrong, cut, over 1 MiB or slow is none:
  1. `GET /state` in the form of nexHEN's queue (PS4 12800, PS5 9090): nexHEN, and its package server installs. A PS5's 9090 is not asked
     where etaHEN's DPI v2 answers, where the FTP greeting names another jailbreak, nor where FTP answers on 1337, unless nexHEN's folder is in `/data` or `/data` was not read:
     by its source, etaHEN's DPI v1, which may be there, shows a notification at each connection. An install asks 9090 whenever DPI v2 does not answer then, whatever was found before.
  2. PS5: the page on 12800. etaHEN's DPI v2: etaHEN, and DPI v2 installs. The one titled "OnionHEN Package Installer": OnionHEN,
     and no installer answers: its plugin takes files sent from a browser, not addresses or paths.
  3. PS4: `POST /api/is_exists` (a reading) in Remote Package Installer's form on 12800: it installs. The name is GoldHEN
     with GoldHEN's greeting, or with its folder and no other jailbreak's, else "HEN": other jailbreaks can run that app.
  4. PS5: `GET /api/pkg/status` in Prospero Manager's form on 7070, only where none of the above installs: it installs, and names nobody, as any
     jailbreak can run that payload. The name is the one the other steps give.
  5. The FTP greeting that names GoldHEN or etaHEN, or a PS5's FTP on 1337 with no OnionHEN folder in `/data` (etaHEN's;
     OnionHEN's FTP plugin uses that port too and names nobody): the name; the installer is silent.
  6. The folders: a single known one is the name, and the console's sheet says it is only by its folder. Several or none:
     "HEN", "not known which" in the sheet.

  The version shown is the greeting's, only when it names the same jailbreak. A PS4 is never asked on 9090, where a payload
  loader may listen. The name on the card, the Store's installer, the folder tools go to and Payloads' loader rules (when
  a jailbreak answered with its name; else its folders, nexHEN's strictest rules first and OnionHEN's last; on 1337 or with DPI v2, when no greeting names etaHEN: OnionHEN's when its folder is in `/data` and etaHEN's is not, else etaHEN's) all follow this. OnionHEN counts only on a PS5. The cases are one
  table, the same file in both apps' tests (`app/src/test/resources/jailbreak_cases.tsv`). **Por confirmar** on a console: the
  answers themselves, and whether etaHEN's DPI v1, when it is on, shows a notification on the PS5 each time 9090 is asked.
- Previews (`session/PreviewStore.kt`), with no live connection: when the stream menu opens and when a session ends,
  the stream's last picture is copied (PixelCopy from its SurfaceView, 640 px wide, WebP at quality 70) into the
  app's private storage, one file per console; never once the console said the picture cannot be shown, until 10 s
  after it says it can again (which it does not always) or a new session shows a picture, and nothing when the copy
  fails. Never uploaded or logged. Settings > Appearance > "Save the last
  screen played" (`save_last_screen`, on by default); off deletes every one, Forget deletes that console's. An
  unlocked console that names its running game (discovery's title id) gives its icon once per title id, over the
  same FTP with short timeouts (`/user/appmeta/<TITLEID>/icon0.png`, PNG only, at most 1 MiB; `payloads/GameIcon.kt`);
  a PS5 without it gives nothing. Never from the internet. A tile shows the game's icon, else the last screen, else
  the atlas art, centre-cropped under the same grade and scrim; the hero's last screen is the backdrop under a black
  veil (55%), the grade and the scrims, and under the hero's name a 40 dp icon square with the game's name, muted.
  Screenshot: `consoles-previews-medium-1080p.png` (synthetic gradients, a fake game name).
- Settings: two panes. The categories on the left (360 dp, rows without outlines, a choice's value under its name,
  a chevron for a page), the focused one's description and choices on the right (Right enters on the first choice,
  the chosen one with a check). About: logo, name, version, channel, Check for updates (primary), Licence, Notices,
  Credits; Credits is its own page (the creator panel and the credit cards). The stream menu is a player overlay: a
  bottom scrim, one row of icon buttons (the focused one with its word; Resume first and focused), and the stats in
  a panel of at most 280 dp top right, on and off from the row. Other pages keep the tokens: Archivo 40 titles,
  panels, white focus, the hint under the title rather than as a footer.
- Wording: pt-PT uses tu, as the PC app does: informal European Portuguese, never você or Brazilian forms (Tenta,
  Introduz, Confirma; o teu, a tua; "Carrega em" for a button); en plain. "Remote Play" is the product name in
  both languages; the console's own menu paths are quoted as the console shows them ("Reprodução Remota").
- Deviations: tile pills are black at 80% (not 60%): the art has pure-white pixels, and 14 sp text needs 7:1 there.
  Register this TV may be wider than Play/Wake (its words). The last-played line uses commas. Only ready consoles are
  asked for their unlock. A full-screen container growth (the launch's tile) uses the standard curve, not the house
  curve: the house curve does half of it in five frames.
- Screenshots: `docs/screenshots/` (fictitious data); `ScreenshotTest` checks each shows its screen's title, and
  `ScreenshotFilesTest` fails when two are the same image.

## Themes (2027-01-01)

Settings > Appearance > Theme: the app's own look (the default, everything else in this file) and three that OrbisLink has
on every device: Tactical (old instrument panels), Ember (a bonfire) and Bloom (a rose). Kept as `theme` in the "appearance"
preferences by the names every OrbisLink uses (`tactical`, `ember`, `bloom`); an unknown one is the app's own look. They
change colours, faces, shapes and the backdrop, never a size, a place or a step; where this section is silent, Premiere holds.

- Values: `ui/theme/Themes.kt`, over the tokens of `OrbisColors`, which hold the app's own values where a theme gives none
  (`OrbisColors.own`: the app's own look). The colours are the table every OrbisLink shares: `ThemesTest` compares the
  three palettes with it, and measures every text on the surfaces it stands on, the brightest point of the backdrop
  included: 4.5:1, and 3:1 for what is only a sign.
- With a theme on, Colour, Background, its palette, motion and strength are hidden and do nothing; they come back as they
  were with the app's own look. Transfers, last screens, the tip and the interface size stay as chosen.
  The billboard's grade by the console's state (darker and amber at rest) is the app's own look only; its dot and its word say it.
- One face for each level of title. A page's name is `PageTitle`; a side sheet's, a question's and a window of the
  stream's are `displaySmall` (`asTitle` where the size is another); a part of the settings is `asPlace`, a group
  `asGroup`, in the accent. What a person, a game or a file brought is ink, as written. A title's line is as high as its
  letters (`tight`: 1.11 or 1.14 of their size, 1.08 in the app's own look), not as its taller face, so what is under it hardly
  moves, and under a page's name not at all; any less would cut them, as the TV's `Text` is cut at its edges. A card that names another app has the
  display face of a console's tile (`display`).
- Focus is a ring and nothing else: 3 dp, `FocusRingGap` (2 dp) outside the item, over the usual growth. It never fills,
  so it is never taken for what is chosen. Chips of a line stand further apart (`ChipGap`) to leave it room, and so does what
  follows a page's first button (`PrimaryRoom`), which grows to the right.
- One button of a page or a question is filled, the main one (`OrbisButton(main = true)`, `SheetLook.Main`): also
  "Try again" where it is the only way on, and the yes of a question; deleting and stopping have the delete colour, filled
  where the press does it and as a line where a question follows (`SheetLook.DangerAsked`). What is chosen is filled in Tactical, and tinted with an edge of 2 dp in Ember and Bloom; in a list it
  is tinted, with a bar at the start (`ChosenBar`), and so are the consoles ticked for an app of the Store, beside their box. Every other line is 1 dp (`EdgeWidth`). Off is grey.
- Colours have one job: accent for the main action, what is chosen, groups and progress (also the light of a transfer);
  green, yellow and red for a state; blue or lilac for information, a console at rest included; GoldHEN's padlock is
  neutral. A message's words are ink, its tone is in the mark before them (`ToneText`, `ErrorText`).
- Addresses, paths, file names, ports, versions and sizes are in the fixed-width type (`copied`, `copying`), Share Tech Mono
  in Tactical: an address also inside a sentence or a button, where it tells two consoles of one name apart (`addressed`), but not in a page's title or a tile's or the hero's name, which have one face, and in
  Tactical the percentage of a job in its line (`counting`). In an app's card of the Store and in a question's words, numbers are text.
- What scrolls in a side sheet fades into the theme's own panel (`fadeCutText`).
- The consoles' grey pictures take the theme's own tint (`OrbisColors.cover`, `coverTint`), and so do NOVA's lights that
  say no state; the colours that say one stay. Where a tile has no room for all, it leaves out the address, which the hero
  has too.
- Tactical: nothing round (`PillShape`, `DotShape`, `corner`, `mark`, `OrbisIcons.themed`: dots, pills, switches, the
  "i", the ends and lights of NOVA's line); amber lines, dimmer on frames and small buttons (`outline`, `outlineSmall`,
  `edge`); Barlow Condensed, its page titles, groups and buttons in capitals that are only drawn
  (`scripts/make-caps-fonts.py`: the text, and what a screen reader says, stays as written); rows, tabs, labels of fields
  and names never are, in a button or a question too (`asWritten`, `naming`; checked by `TacticalTest`); a sign beside each
  page's name and in the tabs, which is not read; a caution band only over a warning or a question that changes something
  (`cautioned`, `SheetAction.changes`); a still field of hexagons behind.
- Ember and Bloom: EB Garamond in the names of places, a light at the bottom right corner, and a scene on the Consoles
  page, right of the hero, at least 200 dp tall. A console's name stays in its dots of light in both; in Tactical it is in type.
- The scene (`ui/theme/SceneView.kt`) is OrbisLink's letter engine, copied byte for byte (`remoteplay/src/main/cpp/scenes`,
  checked by `SceneSourcesTest`; correct it there and copy it again), in a library of its own: without it the theme has no
  scene and nothing else changes. At most 96 x 54 letters, 30 pictures a second (Bloom 24), on its own thread, one at a
  time. Above a third of the interval for 40 pictures it goes to 20 a second, then 12, then one still picture
  (`SceneCeiling`), until the app starts again. It is a still picture too with the system's animations off. It stops under a
  sheet, while Remote Play connects or runs, out of view and behind another app, and is not there with a last screen or a
  Store message in its place, beside something that failed, or with "Scene on the Consoles page" off. How long a picture takes on a TV is not known yet.

## Night aurora redesign (2026-12-13)

Replaces the Graphite look (brass, cream and warm lights are gone). The owner's brief: minimalist and modern, smaller
everywhere, no brownish colours, vivid colours over dark-mode darks, Tizen-like rounding (rounded cards, pill tabs, a
slim icon rail), and a way to choose the background and the colours. Where it disagrees with the older sections below,
it wins.

Principles: the one bold thing is the aurora behind everything, in the viewer's colours; every surface on top is quiet,
opaque and flat. Colour means focus or state, never decoration: the accent is where you are and what is chosen; green,
amber and red only say a state. Smaller and calmer: fewer lines per card, secondary text muted, no bordered pills for
static text. The TV floor stays: every focus target at least 40 dp on screen, visible focus on every control, AA
contrast, the D-pad order unchanged.

- Colours (`ui/theme/Theme.kt`, `orbisColors`): night `#0B0D17` (background, blue-black), panel `#151829` (cards),
  panelAlt `#1E2236` (raised, dialogs, focused), line `#2A2F48` (hairlines), text `#ECEEFF`, textMuted `#8E94B8`,
  ok `#3DD68C`, warn `#F5B83D`, error `#FF5D6C`. The accent and its second stop (accent2) come from the chosen preset;
  text on the accent is white on the deep presets and night on the light ones (NOVA, SDK, Mono).
- Accent presets (Settings > Appearance > Colour), named after the ecosystem's logos: Aurora `#E5408F → #7B3FE4`
  (default, the app's logo), Orbis `#5B7CFF → #2FB5F5`, NOVA `#18C6B3 → #2F6BFF`, SDK `#F5A524 → #F0445A`,
  Mono `#DADDF0 → #8E94B8`.
- Background (Settings > Appearance > Background, `ambientBackground`): Aurora (two bright soft radial glows in the
  accent and accent2 at opposite corners, a faint third), Gradient (one diagonal accent wash), Solid (night only); and
  Background intensity Low / Medium / High (0.55×, 1×, 1.45× the glows' alpha; hidden with Solid). Gradients only: no
  image, no live blur (Orbit, below, is the one exception). Kept in the "appearance" SharedPreferences next to the
  interface size (`AppearanceStore`: `theme`, `theme_scene`, `accent`, `background`, `background_intensity`, `orbit_palette`,
  `background_motion`, `transfer_look`; an unknown value is its default) and applied at once, app-wide.
- Orbit (Settings > Appearance > Background > Orbit, `ui/theme/OrbitBackground.kt`): an original looping video behind
  the interface, made from the `orbit.html` prototype by the owner's `make_tv_video.py` (1280×720, 30 fps, 16 s,
  H.264 High 4.0, BT.709, no audio), in two palettes, Graphite and Indigo, each with its first frame as a still
  (`res/raw/orbit_<palette>.mp4`, `res/drawable-nodpi/orbit_<palette>_still.webp`; metadata stripped, SHA-256 in the
  commit that added them). Choices: Orbit palette (chips with the video's own background and rod colours) and Animated
  background Video / Still / Off (Off: night only). A muted `MediaPlayer` loops into a `TextureView` cropped to fill a
  screen that is not 16:9; the still shows until the first frame and instead of the video with Still, with the
  system's "Remove animations", under a last screen played, while a session streams (the player is released once it does
  and nothing is drawn under the stream), and once the video failed, gave no first frame within 2.5 s or fell behind.
  The player is released when the app stops and made again when it comes back. Background intensity is a night veil
  over it, Low 0.78 / Medium 0.74 / High 0.70: at 0.70, over the brightest pixel of either video, text keeps 6:1 and
  the muted tone, `#C5C9E2` with Orbit instead of `#8E94B8`, 4.5:1. Theme colours of its own (buttons, text) come
  later. Screenshots (the still; the JVM has no decoder): `consoles-medium-1080p.png` (Graphite, the default),
  `consoles-orbit-indigo-medium-1080p.png`. Its cost on a Mi Box is not measured yet.
- Type: Figtree only, sentence case everywhere (no tracked ALL-CAPS eyebrows). At Large on the 960×540 dp canvas:
  display 28 SemiBold, headline 22, section 19, title 17, title small 15 SemiBold, body 15, body small 13, label 14/13
  Medium, small 12. JetBrains Mono only where a value is copied or compared: addresses, ports, versions, folder paths,
  controller ids, the transfer's check code. Both fonts are bundled (SIL OFL 1.1; About → Third-party notices).
- Shape: radius follows hierarchy. Buttons and fields 12 dp; cards and list rows 14 dp; panels, dialogs and the rail
  22 dp; chips (choices) and the rail's items are pills.
- Focus: a 2 dp accent ring with a soft accent glow; cards grow 4%, buttons and chips 3%. An accent-filled control
  (the primary button) gets a white ring instead. Unfocused surfaces have a 1 dp line edge or none.
- Components (`ui/theme/OrbisButton.kt`): `OrbisButton` 48 dp tall with 16 dp sides; `primary` is accent-filled, one
  per screen for its main action (Connect, Check for updates, Resume). `compact` is 40 dp on screen at every interface
  size with 12 dp sides, for dense panels (stream menu, keypads, payload dialog). `OrbisChip` is a pill for one of a
  few choices: the chosen one is tinted and edged in the accent, the focused one gets the ring; an accent chip shows its
  preset's gradient swatch. `OrbisCard` is a card or row; `highlight` keeps a fainter accent-gradient edge and glow on
  it when not focused (a payload that starts at boot).
- Interface size (Settings): Small, Medium (default) and Large scale every dp and sp together by 0.85, 0.92 and 1.0
  (`UiSize`), on top of the system's text size, which is applied once; the base scale above is smaller than Graphite's,
  so Medium is visibly smaller than before. The overscan margins (48/27 dp) do not scale. No text under 12 sp on
  screen; focus targets 48 dp, at least 40 dp on screen at Small.
- Layout: content left-aligned, on a 12-column grid with 16 dp gutters; rhythm in 8/12/16/24 dp steps. Console cards
  span 3 columns (4 a row), payload and credit cards 4 (3 a row), Settings rows and controller cards 8.
- Side rail: 56 dp, opaque panel with 22 dp corners; the 32 dp logo at the top (not focusable), the three sections as
  22 dp Lucide icons (ISC, `ui/theme/Icons.kt`) in 48 dp round targets, "L1 R1" at its foot. The open section is
  tinted in the accent; while the rail has the focus it widens over the screen with the names. Up and Down move between
  sections and open them; Right enters the screen at its first control, or where it was left; Left from a screen
  lands on the open section. Back goes one page up, to the control that opened the page; on a section's own screen it
  goes to the side menu, and from the menu to Consoles, then out of the app.
- Consoles: title and a summary ("3 consoles, 1 ready, 1 registered on this TV"), Search again (and Receive from PC,
  only in builds with the experimental transfer) at the right, a grid of console cards (kind and state, name, address,
  registered in the accent or "Not registered") ending in the dashed "Add by IP address" card, and a key hint at the
  foot. Screenshots: `docs/screenshots/consoles-*`, with another accent and backdrop in
  `consoles-nova-gradient-medium-1080p.png` and `consoles-orbis-solid-medium-1080p.png`.
- Settings: the title, rows that open a page (PSN accounts, Updates, TV name), then categories whose choices sit on the
  right: Controllers (the PlayStation buttons as chips, Android by default when never chosen, then a row to the
  connected controllers and one to Test controller), Microphone in Remote Play (On / Off chips, Off by default; a refusal
  of the permission, or a microphone that cannot be opened, leaves it Off with a line saying why; "Unavailable" with no
  chips on a TV with no built-in microphone and no USB or Bluetooth one plugged in, read again each time Settings opens),
  Interface size, and Appearance (Theme, Colour, Background, with Orbit its
  palette and Animated background, Background intensity, and Transfers, with the chosen look at work under its chips). Screenshots:
  `docs/screenshots/settings-controllers-medium-1080p.png`, `docs/screenshots/settings-appearance-medium-1080p.png`.
  Settings > PSN accounts: Add account first, then one opaque panel row per account, its name over "ID ending in
  NNNN" (72%), Edit and a red Delete on the right; Delete asks first, with Cancel focused (Cancel returns to that row's Delete). Screenshot:
  `docs/screenshots/settings-psn-accounts-medium-1080p.png`. Connected controllers: one card per controller
  (name and kind, the USB ids, how it reaches the console, buttons, vibration, analog L2/R2, what is unavailable).
  Screenshot: `docs/screenshots/controllers-medium-1080p.png`.
- About: a hero (the app logo with a soft accent halo, name, one line on what the app does, the version, the channel
  as a tinted pill that switches Stable/Beta like Settings > Updates (Up from the buttons), the licence; Check for
  updates as the primary button, Full license and Third-party notices, the check's answer under them), a hairline,
  the "Made by" panel (the NosferatuZodd7 wordmark, its cream graded to cool white, × Claude in words: no Anthropic
  logo), the credit cards and the legal text at the foot. The cards and the foot take the focus only so the D-pad
  scrolls to them; nothing opens. The credits are one list (`ui/about/Credits.kt`) for the cards and the notices.
  Screenshots: `docs/screenshots/about-*`.
- Logo (the galaxy orb, single source `branding/logo`, see its README): a tilted spiral galaxy falling into a black
  hole inside a round orb, pink `#FF3D9E` with a white "TV" pill; the default Aurora accent (pink to violet) matches it.
  Every size is rendered natively from the vector master by `branding/logo/generator/build.js` and copied byte for byte
  (`LogoAssetsTest`), never resized. The launcher icon is the orb inside the 66/108 safe zone, one PNG per density, on
  `#1A0722`, the orb's deep-space rim, so its edge melts into the tile; the monochrome layer is the white silhouette in
  the same zone; the banner is the orb beside "OrbisLink TV" in Archivo SemiCondensed ExtraBold, white, on the same
  colour. The top bar shows the whole orb at 36 dp (`orbislinktv_logo_36dp`), About at 80 dp (`orbislinktv_logo_80dp`),
  the PC tip the OrbisLink mark at 112 and 56 dp (`orbislink_pc_mark_{112,56}dp`): one native PNG per density for each,
  so nothing is shrunk at run time (only scaled by the interface size: Small 0.85, Large 1.15).
- "The console cannot show this screen" (a streaming app on the console, say): a banner at the top centre over the
  picture (26% raised panel, an info icon at 72%, the text at 100%), shown when the console reports it and hidden
  after 6 s or as soon as it reports the opposite. The console does not always send "can display again" (chiaki's
  ctrl.c sends it only in one message order), hence the timeout: a permanent message would sit over the picture.
- Stream menu (Back during Remote Play): a 360 dp raised panel at the top right; the numbers one small line each
  (resolution, frame rate, bitrate, packet loss, round trip, controller), then compact buttons in three rows: Resume
  (primary) / Disconnect, Mute / Rest mode, Picture position / Reset picture. Focus opens on Resume. Screenshots:
  `docs/screenshots/stream-menu-*`. The overlay row has the two halves of the touchpad after Resume (a 150 ms click, for
  games that want it as Select or Start), and one muted line above the row: on a controller, Create (Share) held then
  Options is a touchpad click, which works with any driver; Options held then Create opens the menu.
  Then the PS button, for a TV that keeps the pad's for itself or a pad without one: OK (Cross) is a short press
  (150 ms), OK held a long one (1.5 s); TalkBack has both. While it has the focus the muted line says so. Either closes
  the menu, to show what opened, and goes with whatever the pads do meanwhile; it ends by itself, or at once when the
  menu opens again or the stream ends. The words name the button, not what it opens: on a PS5 a short press should open
  the control centre and a long one the home screen, on a PS4 a short one the home screen and a long one the quick menu
  (general knowledge, **por confirmar** on a console, as is how long each has to be held). The icon is a pad's home
  button, not Sony's mark.
- Payloads: the loader rules in one small line, then cards grouped under each folder's path (small, muted, mono). A
  card shows the name, two lines of description ("No description." when there is none) and a small tag: Run with its
  loader port, Start at boot / Starts at boot. A payload that starts at boot shows a power icon and "Starts at boot" in
  white; only the focus has a ring. On a PS5 whose jailbreak is known, its own folders come first, and one that another left says so under its
  path, in the tag of what its marks start, and when a start at boot is asked for and done. OK opens a dialog (raised panel, 22 dp) with the full name
  and description, the warnings, exactly that payload's actions (Run, Start or stop at boot) and Cancel; the focus
  stays inside it, Back closes it onto its card. Each action still arms the confirmation with Cancel focused; Cancel
  returns to the card, scrolled as it was. An account activator, known by its whole name alone (OffAct, AIO-Activator, ps5-account-activator,
  np-fake-signin, whatever the version and a copy's number), has no page to open, and the confirmation of its Run or its
  Start at boot (not of turning that off) also says what it changes and that it cannot be undone; its second button is
  "Run anyway" or "Start at boot anyway". Every time, on a PS5 and on a console that never said its kind, not on a PS4.
  Taller than the page, the confirmation's text scrolls with Up and Down over the buttons, which keep the focus, and
  fades where it goes on; TalkBack hears it whole as the pane's title. A confirmed boot change reloads the list: the last one stays on screen with
  the focus on its card, but OK does nothing until the new one is in (it would show the old value).
  A boot list is replaced whole or left as it was (uploaded beside it, read back, renamed over it). On a server that does
  not rename over a file the old one is set aside first: cut between those two renames, there is no list until the next
  change finishes it. What its other lines say keeps every byte; line ends of two kinds come back as one.
  Screenshots: `docs/screenshots/payloads-*` (`payloads-grouped.png` shows a boot-enabled card).
- NOVA (experimental, only in builds with the experimental switch; a registered console's page > NOVA, after Payloads).
  A full-height page like Consoles, on the scene: the top bar shows only while it has the focus, whatever the size (the
  page's text fades from under it); only the code's page leaves it its room. It is laid out from the bottom up, so the
  row, the cable and what is under them stay where they are from one state to the next, and longer text grows upward.
  - A small line ("NOVA · <console>", the version that answers, "Test version" in warn), the state in one word (56 sp), and
    under it what it means, in one or two lines. What went wrong takes the place of the state's sentence, and one short line
    says what the three steps are for; good news goes after the state.
  - One row of buttons, all as wide as the widest label asks (at least 184 dp), 16 dp apart; a fourth is its icon alone,
    named for TalkBack. The first is always there, whatever its label, and has the first focus: what to do (Send NOVA-HEN,
    Reconnect, Pair, Update, Check again), or Details when nothing is to be done. While the page asks the console something
    the row stays as it was and does nothing; while NOVA is being put on the console the first is Cancel, then Back once the
    console was touched, and the text says that it goes on, also when the page is left. Cancelled, it says that it is
    stopping until the step under way ends, and then that nothing on the console was changed. The first button ignores OK
    for half a second after its label changes. A control that goes away leaves the focus to it.
  - The **cable** is a horizon of light: one arc of a very large circle between the console, named at the left margin, and
    this TV at the right one, both ends level. It says the state by its shape too: whole (connected), broken on the
    console's side (no answer), crossed out there (failed), dashed (not connected). The glow has no blur (a gradient by the
    distance to the arc) and, like the line, is a layer drawn once; what moves is small lights in a third one. The motion
    says something (`NovaCable.kt`): a green wave comes from the console with each answer of the free space, and nothing
    moves while there is none; a white one goes there and back while the page asks; a light goes to the console while NOVA
    is being put there; a connection just made is celebrated once; a choice that waits for a restart is an amber bead by
    the console, a newer version a white one by the TV; with no answer or an error one wave reaches the break, once. It is
    still with the page in the background, under a sheet, with the system's animations off or the app's motion off, and the
    shape says the same. TalkBack does not hear it.
  - Below, on the dark: at the left the free space (one disk large, two side by side, three or more a line each, all of
    them at the largest size at which none breaks; without a number a word says why, and a disk that is not there is
    only in Details), or, before the first pairing, what NOVA is and what to know before it. At the right the two
    choices as switches, where the knob's side says which way each is. One this NOVA does not have is text, not a
    switch.
  - A newer version for a NOVA that runs changes neither the state ("Connected") nor what works, so it is one line with an
    arrow and "Update when you like"; the first button is How to update, a side sheet with both versions, the three
    steps (restart, jailbreak, come back and press the button by its name) and why. It is said only with certainty: the
    version that runs is known and an official one is newer.
  - With a choice NOVA did not start with, the same three steps are over the row. With no NOVA answering there is nothing to restart: the choice goes
    along with the one that is sent, and the page says so.
  - Left and Right stay in the row. Down goes to the choices, Up from them to the button that was left, Up from the row to
    the top bar. With more text than fits the word is smaller, then the small line goes, then the page scrolls: as far as
    shows the focused button whole, and to its end on the choices. At Medium and at Small everything fits in both languages;
    at Large all but the longest error with the steps.
  - Over the backdrop's own veil, Consoles' (0.40–0.55), the page puts 0.52 and a shade at the left. Its text is not only on
    the left and the glow is under some of it: with less, white falls under 7:1 over the brightest frames at High.
  - Details (a side sheet): whether this TV is paired, the permissions by name, the Bridge's facts and the latest events,
    what the app can do through NOVA in plain words and, last, Forget on this TV. Close has the focus; Up reaches Forget.
  - Questions are side sheets with the focus on the safe answer: sending NOVA the first time (source, licence, unencrypted
    network; its Cancel ignores OK for half a second, as it may open after the press that sends), Forget (it goes back to
    Details). Closed, they give the focus back to what opened them.
  - The code has a page of its own: the keypad with large keys and boxes, the time and the tries left. Nothing else opens
    a connection while it is there. An unfinished code is kept and not sent; one sent says that it is being checked. Back
    cancels the pairing at once, answered or not, and stays in the page. A connection refused or closed while pairing means
    that no NOVA is there any more: the page then offers Send NOVA-HEN or Reconnect, not Pair.
  Screenshots: `docs/screenshots/nova-status.png`, `docs/screenshots/nova-pair-code.png`.
- Keypads (console registration's account and PIN, the sign-in passcode while connecting): the app's own 3×4 grid of
  compact 60 dp keys; they never open the system keyboard. Text fields (console address, PSN account, TV name) open
  the system keyboard only on OK, not on focus. Screenshots: `docs/screenshots/register-pin-*`,
  `docs/screenshots/login-pin-*`.
- Motion follows the system's animation scale, so "Remove animations" turns it off, Orbit's video included.

## Visual identity

- Premium, cinematic, PS5-like feel; reference 1920×1080 (960×540 dp at xhdpi), 16:9, overscan-safe margins.
- Dark only, in the Night aurora system above (colours, backgrounds and accents chosen in Settings > Appearance,
  persisted); no light theme.
- Typography: superseded by the Night aurora redesign above (bundled Figtree and JetBrains Mono).
- Focus: always visible; accent ring and glow plus a subtle scale-up; never lost when the screen changes.
- Avoid: mobile patterns, recommendation cards, game suggestions, promotional content, touch/mouse paths.
- **No Sony artwork** (ADR-0002 §4): no PS5/DualSense renders or Sony logos. Use a generic, original console-and-
  controller illustration (vector), and generic button glyphs (cross, circle, square, triangle shapes drawn by us).
  "PS4"/"PS5" as text to name the console type is fine.

## Top bar (always on top)

`[OrbisLink TV wordmark]  L1  [Remote Play]  R1   ……   [network indicator] [profile icon]`

- Tabs: **Remote Play** only. The Store and the Trophy Vault have no tab: they live in each unlocked console's card (see "Scope"). Active tab: icon + text + blue highlight + glowing underline.
- L1/R1 switch tabs (already implemented). Name: **OrbisLink TV** (user decision: "ORBIT" in the mockup was a mistake).
- Network indicator: the real state from `ConnectivityManager` (Ethernet, Wi-Fi, none). No fake signal bars.
- Profile icon: there is no PSN login in v1 (LAN only, D9b), so it opens **Settings**: theme, update channel and
  updates (ADR-0003), About/licenses (ADR-0002, must stay reachable). It is not a PlayStation profile.
- Bottom hint bar: `D-pad Navigate · ✕ Select · ○ Back` (+ `Options` where a context menu exists).

## Controller

| Button | Action |
|---|---|
| D-pad / left stick | move focus |
| ✕ (Cross) | confirm/select |
| ○ (Circle) | back |
| L1 / R1 | previous / next tab |
| Options (KEYCODE_BUTTON_START) | context menu where it applies (e.g. a registered console: Connect, Wake, Remove) |

The TV remote keeps working everywhere (Center = ✕, Back = ○). Which key code a PlayStation button arrives as depends
on the TV's system (Settings > Controllers > PlayStation buttons): Cross is BUTTON_A with Android's Sony key layouts, BUTTON_B on
a generic layout (Square = BUTTON_A, Circle = BUTTON_C, L1/R1 = BUTTON_Y/Z). Every other pad button is taken and does
nothing while navigating, so the system's key fallbacks never act on it.

## Remote Play tab

### No registered console: "Register console", three steps

Title "Register console" / "Registar consola"; subtitle "Find your console on the network and pair it with OrbisLink TV."
A stepper with the illustration on the left:

1. **Search the network**: runs `discoverConsoles()` on entry; "Searching…" with a spinner; found consoles listed
   (name, PS4/PS5 from discovery, IP, Ready/Standby, a "found" indicator). D-pad + ✕ selects. No PIN field, form or
   PS4/PS5 selector on this step. States: searching, found, none found (with "Search again").
2. **Select console**: only after a console was selected: its details and "Start pairing". Type is automatic.
3. **Enter PIN**: only after "Start pairing": console name and type, where to find the code (PS5: Settings → System →
   Remote Play → Link Device; PS4: Settings → Remote Play Connection Settings → Add Device), the 8-digit PIN, and
   the **PSN account ID**: the brief omits it, but chiaki registration requires it (PS4 7.0+ and PS5): do not drop
   it; decimal is the easiest to type with a controller. "Pair console" button, progress, then success or a typed
   error. On success the console is saved and shown in the registered list.

"Add by IP address" (always available on step 1): manual address → `addConsole()` → continues at step 2 with that
console. Same pairing flow afterwards.

### Registered consoles

List: name, PS4/PS5, live state (Ready / Standby / not found), IP when known, **last connection** (stored locally,
non-secret metadata next to the registration), select, remove (with confirmation). Selecting offers **Connect**
(Remote Play session: wired when the session lands; until then the button is not shown, per "no fake features"),
Wake and play when in Standby (Wake alone in More). "Register another console" re-enters the stepper. Connection states: connecting, connected,
error, offline.

## Store

Not a tab: inside an unlocked console's card (see "Scope"). The logic is in `app/.../store/`; what follows is verified
in build only, against made-up fixtures. **Por confirmar** marks what nobody has seen on a console yet. Protocol facts
come from OrbisLink's `docs/PROVIDERS.md` and the upstream commits it pins, and from its Store's own code.

- **Lists.** The catalogue is prosperostore.net, by that name everywhere it is read: `https://prosperostore.net/api/v1/`, then `https://homebrew.page/api/v1/` (same keys): Ed25519 signature of
  the manifest, a sequence never lower than one already accepted, the SHA-256 of every file read. PKG-Zone: the list's
  MD5 when its server gives one; when that address does not answer, the list is read without it, as on the PC. The last
  good copy of each is kept and shown, marked as such, when a new one fails;
  one store failing does not hide the other. PKG-Zone's `http://` links are asked for over https; any other plain-http
  address is refused.
  The catalogue's second list (`shared`) is shown too: apps whose title ID has its own prefix (ANDL00000) are listed,
  installed and removed like the others. Its entries that use another app's title ID are left out, as on the PC.
- **Shown** when the last probe found the console unlocked, whatever its folders say and whether its package installer
  answers or not. The probe is the one behind Payloads' padlock ("Unlocked", above): after a search, when the console's
  tile takes the focus, and before the Store opens; never two at once. In standby, not answering as unlocked, or never
  probed: hidden.
- **Installer**: the one that answers when the install starts, asked then and not kept from the page's opening. While none
  does, the page says so above the cards, and how to turn it on: the known jailbreak's way (open Remote Package Installer on
  the PS4 and leave it on the screen; nexHEN's package server and its port; DPI v2 in etaHEN's toolbox, under Services (the key in its `config.ini` is another from 3.0 on); OnionHEN's Toolbox, with the package in `/data/pkg`: its DPI v2 plugin takes a file sent in parts, not an address or a path; when that plugin's page is what answers, the page itself, from a browser; on a PS5, also Prospero Manager, run from Payloads, for who has it: the TV neither downloads nor starts it), or each one's when it is not known which
  runs; at Large or with the largest text, a line that sends to an app's sheet for that, alone above the filters. With text over
  1.0 times the filters are one line that scrolls, so the focused card stays whole under it. "Try again" beside it asks again; an app's sheet says the same for a package. A PS5's app folders need no installer.
- **A package** is streamed by the TV into `/data/orbislink/staging/<installation>/<job>/<ID>.pkg` over FTP, its `\x7FCNT` start and its MD5
  checked on the way; nothing is stored on the TV. Only the complete, verified file is handed over: by its path to DPI
  v2, Prospero Manager and a PS4's nexHEN (**por confirmar**: that each installs from that folder); to Remote Package Installer, which takes
  addresses only, and to a PS5's nexHEN (the PC app saw a PS5 refuse the path, `0x80B2150F`, and take an address), from a server on the TV that reads the staged file back over FTP, answers only the console's address
  and only on a random path, and closes with the install (**por confirmar**: its parallel ranges against the console's
  FTP server, and the speed of a file that crosses the network twice).
- **Said to the others.** Each job of the Store's and of Storage's is in this TV's own file on that console, `/data/orbislink/activity/<installation>.json`, from
  just before its first step to its end, so that the other devices can tell. Nothing is written by looking, and a console without FTP has no such file.
  It gives way to the job: it has an FTP client of its own that gives up in seconds, while a job that finds no room for one more connection asks again for up to 8 s.
- **Asked before the same thing.** Between the yes and the work the others' files are read. When another device has an unfinished job with the same title ID, or with a path
  that is, holds or is inside one of this job's, the sheet says who, what and how far, or that it gave no news, or, of one that is not at work (handed, waiting, paused), its state as the list has it: "Let it finish" focused and "Install anyway" for what installs,
  Cancel focused and the action in red for what removes. What a device at work is using is not deleted from Storage at all; one that only waits, is paused or gave no news is asked about; that its file could not be read is not "no news" here. With the answer kept, the files are read again once this TV's
  own says it is waiting; only what the question did not have takes that back and asks anew. That the others cannot be known, or that one is sending something else
  to the same console, is told in the sheet of the work and stops nothing. A question nobody saw waits for the page to open. The sentences are the PC app's.
- **Replacing** an installed package: after a confirmation that says so, and only once the new one is whole and verified
  on the console. Only Remote Package Installer can uninstall; with the others the user deletes it on the console first.
  Cancel is taken up to that moment, not while the old one is removed. Whatever ends the install after it, a stop too,
  the end says that the old one is gone; when the answer to the removal is lost, `/user/app` is looked at for it.
  Nothing keeps the app alive in the background, so the question asks to stay in it, and the title is kept in the app's storage from
  before the removal until the new version is installed or the user closed what says that the old one is gone: when the app was closed
  before that, the Store's next reading of that console says it.
- **DPI v2** says only that it accepted the package. The TV follows the size of `/user/app/<ID>/app.pkg` (**por
  confirmar**) and, when that tells nothing for three minutes, says to follow it in the console's notifications.
- **Prospero Manager** (`POST /api/pkg/install` with the path) takes one install at a time: while it is busy with another's the TV asks again, for up to two
  minutes, and can be told to stop. Then it is asked until it says that the console queued the package, or refused it; from there on the size is followed as with DPI v2. Once it took the request the file stays, unless it refuses this very package. None of it was seen on a console.
- **The staged file** goes at the end, on failure and on cancel, except when an installer that took it by its path may
  still be reading it: DPI v2 and Prospero Manager cannot be stopped, and nexHEN counts as stopped only once the item has left its list
  (`/cancel` answers before it has stopped; **por confirmar** how long it takes). A cancel nexHEN did not take says the
  console is still installing. The file then stays, and takes its space, until the user deletes it in Settings › Storage.
  A PS5's nexHEN, which fetches the package from this TV, is followed while anything moves; only its own "done" is said to
  be installed, and once it has the whole package the rest is left to the console and the file goes. An item that waits
  its turn or is paused there is waited for.
- **Whose a file is**: `<installation>` is 8 random hex digits made at the app's first use and never backed up, so a copy of
  the app is another installation; `<job>` is new for each install. What this TV was still sending when it stopped is
  deleted by its next install (the folders are kept by name in the app's storage). Nothing else in `staging` is: another
  device may be sending it, or a console installing it.
- **Settings › Storage** lists what is left on the unlocked consoles' drives, with its size, its date and whose it is: this TV's,
  given to the console to install, another installation's, an earlier version's, and what `previous/` and `removed/` keep.
  Each is deleted alone, after a question that says what may be lost, and only if it is still what was listed: one that
  grew is being written to. The folders it is in are asked first whether they are links, as the servers do not say: nothing
  is deleted through one. The names are the PC's, so either app lists and deletes what the other left.
- **A lost answer** during an install is not a lost console: that takes three polls in a row, over 30 s, with neither
  the installer nor the FTP server answering. The installer is told to stop then too. A reply shorter than it says is no
  reply (the PC's client reads it so too), and to the install request only a refusal means that nothing began.
- **A catalogue app** (PS5) is unpacked into `/data/orbislink/staging/<installation>/<job>` as its archive streams by. Its SHA-256 and
  title ID are checked before it moves to `/data/homebrew/<ID>`, where ShadowMountPlus finds it. The version it replaces
  is set aside in `/data/orbislink/previous`, and what that copy has and the new version's archive lacks goes on into the
  new folder. A file both have is the new version's, as on the PC; the old one stays in the copy.
- **Open on the console**, an app may write while it is updated. The question before an update asks to close it, and its
  folder is listed down to the bottom (names, sizes, dates) before the upload and again before the first rename: when
  anything in it changed, or could not be listed, nothing is replaced, and the error says so.
  Last of all, what was sent is listed too and held against the archive's files and sizes: another device may have deleted it in
  Settings › Storage, and the install then stops with the app as it was.
- **What the user added is never deleted or left unsaid** by an update. The names in `previous/` say how far each copy got.
  They and the rules are the PC Store's, so either app goes on with what the other left:

  | Name | State | The next update |
  |---|---|---|
  | `<ID>-moving-<n>` | files still going on, or an update that was cut | goes on with it, the app's folder there or not |
  | `<ID>-<n>` | gone through; what could not go on was told with its path | does not touch it |
  | `<ID>` | an older OrbisLink's | goes through it like a moving one, as the oldest |
  | `<ID>-replaced` | the TV's up to 0.1.2-dev.27 | does not touch it |

  - **No update deletes a copy**: a file that came with the app and that the user changed is only there. The message at
    the end names every one, for the user to delete in Settings › Storage.

  - What the new version ships is read from its archive, never from the live folder, where the app may have made files.
    A name the live folder has and the archive lacks is not replaced: the copy's file stays and is said.
  - The newest copy goes first. A name it had, moved or not, and all of a folder it could not list, is taken: an older
    copy's file never goes to that place. A file where the new version has a folder, or the reverse, stays and is said.
  - The new folder is listed right before each move, and nothing moves onto a name that is there: some servers rename
    over a file without a word.
  - The number is given last, after every copy was gone through, and to none when a newer "moving" copy is there by then:
    another device is updating and takes from the same copies. One still "moving" is said again by the next update.
  - A listing refused before anything moves stops the install. A rename without an answer was done only if the new name
    is there and the old one is seen gone; one answered yes, unless the old name is still listed.
  - An update that fails with the app or the user's files not back in place says which copy they are in (with more than one,
    the folder of all of them), and that the
    next install or update brings them back. So the version installed is offered again while a "moving" copy of its title is
    there, also when the console does not say which version that is, and only then.
  - Known limit: the TV app killed during the last renames can leave a file in `<ID>-<n>` that nobody was told about.
  - Links are moved or deleted as links and never followed. Both PS5 servers (ftpsrv and etaHEN's, by their source) list
    what a link leads to (`stat`): a link to a folder arrives as a folder. So whatever is listed as a folder, the top one
    too, is deleted as the PC does it: DELE first, which takes a link; then RMD, and only when that says "not empty" is it
    gone into. The words count only by the PC's rule: the whole answer in a form servers are known to use, with no path
    in it or with the very one asked for, and never when that path has the words itself. Anything else stops with an
    error that says it was for safety and, once inside, whether anything was already deleted. To move or go through a
    folder that is not to be deleted RMD is asked alone, as DELE would take the user's link, and not about one listed as
    empty, which it would delete: that one has nothing to go on, and an app's own stays in the copy.
    A link where the new version has a folder stays and is said.
  - Known limits of such a listing: a link that leads nowhere (its drive unplugged) is not listed, so an update can
    neither carry it on nor name it, and a link to a file where the new version has a file passes for the old version's.
    Either stays in the copy. A relative link out of the app's folder leads nowhere once that folder is set aside, so
    it is one of the first kind. A name with a backslash (but not as half of a Shift_JIS character) or a control
    character in the app's own folder refuses its whole listing, and the update with it.
  - **Por confirmar**: that nexHEN's own server answers RMD in the same words (with others nothing is lost, but none of
    the user's files go on by themselves, they stay in the copy), and that
    each server takes names with `..` inside.
- **Repairing** a catalogue app (owner's decision, 2026-12-25): "Repair", in the sheet of an app folder whose version is exactly the
  store's, never a package, one that shares its title ID or one with an update to end. Pressed, with no question, it holds the app on the
  console against the archive's list of files and sizes, all that is downloaded until something is known to be missing.
  Nothing missing: it says so and touches nothing. Only permissions: they are set again; also when the server's listing (**por confirmar** on a PS5) does not say
  who may open a file. A file missing or of another size: the same version goes in as an update does, with all its rules:
  a file of the app that the user changed looks like a broken one, so it stays in the copy, and the end says so. No answer
  is never "missing". One that was cut is an update that was cut: Try again, or Install later, ends it. It never puts another version there.
- **Removing** a catalogue app moves it to `/data/orbislink/removed/<ID>` and says so, also when the answer is lost and
  the app is not seen back in place. It is deleted in Settings › Storage. ShadowMountPlus is not told: whether the icon then goes by itself is
  **por confirmar**.
- **Official tools** (TITAN-CORE, kstuff-lite, kstuff-ng, its kstuff-14xx, kstuff-ng-p2k, nexHEN, etaHEN): debug builds, or a `vX.Y.Z-dev.N` pre-release built with `-PofficialToolsInPrerelease=true` (the
  build refuses it with a stable tag; the Release workflow passes it for a `-dev.N` tag only). PS5 only. The project's own latest
  release, SHA-256 from its checksums file or GitHub's digest, one hash per version, asked per version. Each takes its
  own file of the release, never one with "debug" in its name or nexHEN's for the PS4; the kstuffs and nexHEN are put as
  `<name>_<tag>.elf`, because several authors call theirs `kstuff.elf`, and none takes the place of another: an earlier one of the same tool stays, and the sheet says so at the end. TITAN-CORE's and nexHEN's
  pictures come from their own repositories (PNG, 512 KB at most, kept on the TV); the others have a sign. The file goes
  to the payload folder (etaHEN's only when etaHEN answers, asked when the tool is opened, and not when OnionHEN's folder is in `/data`, or `/data` was not read, and no greeting names etaHEN; none, and the sheet says so, when nothing answers and etaHEN's folder is there; else `/data/ps5_autoloader`, which belongs to no jailbreak and Payloads lists under each), where an earlier one is set aside as `<name>.old` (`<name>.old-2` when the user has a file of that name, which stays) until the new one has its name; nothing is run or set to start at boot. The kind of file etaHEN's release carries is **por
  confirmar** (`.elf`, then `.bin`, is taken).

- **On the card.** Play, Payloads, NOVA, Store, Trophies, More; the last is an icon alone while Trophies is there. With all six at
  Large the system's larger text counts up to 1.05, so that More keeps its width. While the button is
  Send NOVA-HEN, a row without room for it (with the Store or Trophies at Large, with both at Medium with larger text) has More as
  an icon alone, 14 dp of side in place of 20 and no padlock on Payloads, and the six at Large keep Large's own text. A row of
  more than three beside Play reaches past the scrim, so its buttons rest on the sheet's panel colour. A console that lost its
  unlock while the Store or the Trophy Vault was open sends the user back to its card, on Play, with one message in the hero.
- **The page** (`ui/store/StoreScreen.kt`) is Payloads' page: "Store · <console>", one quiet line, then cards, three a row:
  both stores' apps together, as on the PC, most downloaded first (the catalogue's list has its counts; an app in both stores
  has the higher one), then by name. An app's sheet says its store; one that could not be read says why above the cards.
  PKG-Zone's counts are asked one every 3 s while the page is open and kept a week, as on the PC, so they order the next reading; the
  PC puts its list in order every 25 of them, and here no card moves under the focus. The filters, one at a time: All, "PS4" or "PS5" (what runs on
  this console), the kinds there are, Installed, Updates, on a second line when one is not enough, or on one that scrolls at the Large interface size and
  wherever interface and text together are over 1.4 times; Up from the first row goes to the chosen one. The PC, with no one console, has both PS4 and PS5, each together with
  a kind, and a text search: not here. As there, the list opens on All, with what this console cannot install. The line gives way to
  "Reading the list of apps…" while it is read again, and to "this is the list kept from <date>" when a list is an old copy. A console that could not be read again after a job
  keeps the list, under a line saying that what it shows as installed may be out of date, with "Try again" beside it, in place of the quiet line. A store that was not read either, or whose list is an old copy, is named in that same line, so
  that the first card is whole at Large. For the same reason, at Large and over 1.4 times, both stores without a good new list share one line, and only "Reading the
  list of apps…" is shown while it is read again.
- **A card** has the name, two lines of description (a catalogue app: its kind, as the catalogue's list has no
  descriptions) and one line: version, size and author; "Installed · 1.2" (an app folder: "Installed", as the
  console only knows its content version, 01.000.000, which is not the store's 1.3; its sheet says the same); "Update to 1.2"; "On its way" or "Maybe installed" (listed without a version); or why it is not for this
  console.
- **OK** opens the console's side sheet (432 dp) for everything else: details, confirmations, progress, errors and the end. The
  first focus is on Install or Update, on Close when there is neither, and on the safe answer in a confirmation. Remove
  is there only for an app folder, a red line under the table, as are another store's Install and, in plain text, Repair and "Install on several consoles". An update the console's installer cannot do has no button: a line says
  to delete the app on the console first. An app that shares its title ID with another one is offered whatever version is there, and asks more before it is
  installed over an installed folder, or when what is there could not be read: the console keeps only one of the two, and both use the same saved data. A long text
  opens at its top; Down goes through it, three quarters of the sheet at a time, and Up returns. Closed, the focus is
  back on the card (or the filter) that had it when the sheet came, wherever the order has it by then (the list is scrolled
  to it), or on the first one when it is gone; a list read again under the focus keeps it on its card too. While a sheet is
  open the page under it takes no focus, so its list stays still from step to step.
- **Progress**: the amounts while bytes move, under the look chosen in Settings > Appearance > Transfers (`ui/theme/TransferMeter.kt`);
  the words, the buttons and what TalkBack reads are the same in the four, and a stage with no known amount never shows a number.
  Original: a filled bar, else the launch's crossing bar (none with the system's "Remove animations"). The others are the dots of
  light of the billboard's names (`ui/theme/DotLight.kt`). Letters (the default): figures 28 dots tall over two rows of dots, one column for each 1%; a line
  of light goes down the figures and pushes the rows' end; no amount: only a light along the rows. Orbit: the figure in a slanted belt with
  a light at its head; no amount: three lights winding round. Cover: a tile that lights up dot by dot, with the figure beside
  it; the app loads no pictures of apps, so the tile is the name's first letter; no amount: the unlit tile, with dots crossing it. Stopping, the light goes down and
  stays still. With the animations or the app's motion off, or the page not in front, all three stand still and only change. Close (focused) and Back only close the sheet: the job goes on. "Stop" is beside Close while
  the job can be stopped, and asks first ("Keep installing" focused, "Stop" red).
- **A job left running** is a line under the page's title, with its name, what it is doing and how far; OK there, or on any card, opens its sheet again, and closing it goes back to where it was opened.
  It goes on when the Store is left. Its end opens the sheet by itself, once: in the open Store, or the next time that console's Store opens
  (or Storage). One that was stopped as asked says nothing more.
- **A job for another console** can be asked for while one runs: its sheet says that it begins when that one ends, and "Cancel" gives it up at once, with no
  question. It may be left waiting too, with the Store closed; jobs begin in the order they were asked for. The TV stays awake while one runs or
  waits, on every page. L1/R1 change no tab under a sheet.
- **On several consoles** (`ui/store/SeveralConsoles.kt`): "Install on several consoles", a line in an app's sheet when the app knows two or more, opens a page of
  the same sheet with all of them, a row each, none ticked: there is no button for all, and no choice is remembered. OK ticks a row; one that cannot be chosen
  says why, and takes the focus to be read. The focus opens on the first that can be chosen, and what arrives never moves it. The button says how many, and one
  confirmation has what each installs and every question, by console.
  - The others are looked at one after another while the page is open, each with the probe that opens a Store and one light reading of that app alone,
    never during Remote Play nor while a job runs there, which holds up no other; nothing is written on one that was not chosen. One the app is not
    for (PS4, PS5) is not asked at all.
  - Each chosen one gets a job of its own in the same queue, in the list's order, with all that a job has alone: who answers at the address, what another
    device is using. One that fails, stops or asks stops no other. Its row says how it goes; OK opens its question or its error in full.
  - With the page closed, a line under the Store's title says it of each, what asks and what failed first, and OK opens the page again. A failure or a question
    stays until it is told, there or in that console's own Store or Storage; one that went well goes with the page that showed it.
  - Stopping one asks "only on" it or "on all" while more than one goes on or waits, also one asked for alone, but never a removal; it says on which of those that can still be stopped the installed version is already gone. What ended stays. The app's file is downloaded again for each console.
- **On another device** (`ui/store/OthersScreen.kt`): what the other devices say they are doing on a console, from the console's More while its FTP
  server answers. A row a job, as Storage's: the title, what and from where, and how far or how it ended; those under way first, then the newest 10 that ended. It is
  only to be seen: OK opens a sheet that says where it can be stopped, with Close. Each job keeps its place from one reading to the next, and a new one never goes
  over the focused row. The console is read every 5 s, light, while the page or the Store is in front and no other page of the app reads it; not during Remote
  Play. A reading without an answer is one without news: on a console that is off, nobody is at work for ever. What is wrong with the reading stays in sight under the list.
  In the Store a device at work is one line beside the title, which moves nothing: what it is doing and how far come first and always have room, a long console name
  being cut in its middle, and the other device's title comes last and is what is cut.
- **After any failure** the console is asked again once: still unlocked, the error with Try again; not, back to the card.
  An error that says where the user's app is, or that the installed version is gone, is shown all the same, and Close goes back to the card.

## Trophy Vault (owner decisions, 2026-12-21)

Not a tab: inside an unlocked console's card, like the Store, with the same look and the same access rule (see "Scope").
Research: the owner's report (not in the repository), option A accepted.

- **How it reads:** over the FTP the TV already uses, no keys, no helper, no new ports.
  - PS4 first, as the PC app does: `trophy_local.db` (SQLite) copied to a temporary file on the TV and opened there,
    read-only; never opened on the console. Deleted when no longer needed.
  - PS5 (PS5 games): `TROPHY.UCP`, `TRPTITLE.DAT`, read with a parser **written from scratch** from the
    format (OpenPSApp is a reference for the format only; no code copied). **Test builds only** (debug and
    vX.Y.Z-dev.N), until the owner has tried it on a PS5 with etaHEN and decides on the stable.
  - PS4 games on a PS5: "not supported", with a clear message. No sealedkey, no code run on the console.
  - Pictures: only the unencrypted PNG entries of `TROPHY.TRP`; any encrypted entry is ignored.
- **Read only, enforced:** the trophy code never writes, deletes or renames anything on the console; its FTP client has
  no write operation, and a test fails if one appears. Nothing is unlocked or edited, no PSN credentials are asked for.
- **No backup or copy to the TV:** it only shows.
- **Privacy:** account IDs and user names appear only on screen: never in logs, reports, test captures or anything sent
  out. Test data and captures use made-up names only.
- **The screens** (`ui/trophies`; verified in build only):
  - One entry, `TrophiesRoute(viewModel, consoleName, onDone)`, in the Payloads page's place under the top bar, opened from
    the console's card after the Store.
  - **Shown** as the Store is, and only when there is something this build reads: after the unlock's own answer, and in the
    same single probe, the console's FTP is asked whether `/user/home` (PS4) or `/user/trophy2/nobackup/conf` (PS5) is
    there. No other port. While the vault is reading, the card does not ask: it keeps the answer it had.
  - A console that stops answering is probed once: still unlocked, the vault says so with Try again; not, it closes and
    the console's card says why, once.
  - Users (skipped when there is one), a user's games by name, a game's trophies in the console's order: the Payloads
    page's cards three a row. A trophy opens the console's side sheet. Back goes up one level, to the card it left.
  - A trophy hidden on the console and not earned shows "Hidden trophy" and its grade; its name, description and picture
    only after "Show it" in its sheet, and hidden again once closed. The picture is not even asked for before that.
  - A trophy's sheet taller than the screen opens at its name, with its buttons always in view under it; the text fades
    where it goes on, and Up and Down scroll it.
  - At the Large interface size with large system text (over 1.4 times together) a game's page keeps its name to one line,
    so a whole trophy card fits under it; the game's own card then gives the name three, and a trophy's sheet has it whole.
  - Grades are our own four cup shapes with the grade in words (the game page's line, each trophy; spoken on game cards).
  - Pictures come one at a time, only for the cards on screen, and are kept in memory only.
  - A user with some games unread has Try again beside the page's title; it asks only for what was not read, of any user.
    The list stays, with a line on what is being read and the focus on the card it came from, also when games come in
    before it; what fails again is said as before, and nothing is asked again by itself. The console lost meanwhile, and
    still unlocked, leaves the list as it was, also when a picture is what loses it, then or later.
  - A list that could not be read is named and marked "Not read"; the console's users not listed (refused, or no
    /user/home) is said too. PS4 games on a PS5 are never counted as unread: their folder is only noticed. The
    console lost, in a read with no games to keep, or for a picture (asked twice) of a list that Try again has not left
    on screen: a message, Try again (which reads everything afresh) and Back.
  - Not on the TV, unlike the PC: comparing two users, sorting and filtering, and how many players have a trophy (the PC
    shows it when the console's list keeps it).
  - To be confirmed on a console: how long a long list and its pictures take over its FTP, and how it looks on a real TV.
- **Tests:** Robolectric's native runtime is allowed in the trophy tests' module only (for `android.database.sqlite`).

## States to design

Searching; console found; none found; console selected; entering PIN; pairing; paired; pairing error; console offline;
connecting; connected; connection error; storage warnings (unreadable: forget all with confirmation; unavailable: retry).

## Components

TopNavigation, RemotePlayScreen, ConsoleDiscovery, ConsoleList, ConsolePairing, PinInput,
RegisteredConsoles, ControllerNavigation, ThemeManager. Business logic stays in ViewModels/repositories; screens are
stateless. Every UI change regenerates `docs/screenshots/` in the same commit (user rule).
