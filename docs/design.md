# Design — OrbisLink TV (Sprint 3)

Source: the user's mockup and brief (2026-12-06, made with another tool that did not know this app), adapted by the
lead to what the app and OrbisLink beta really do. Where the brief and the code disagree, this document wins; anything
not here follows the brief.

## Graphite redesign (approved 2026-12-13)

The owner approved a redesign in the visual family of OrbisLink on the PC ("Graphite"). Where it disagrees with the
older sections below, it wins. Phases: 1 base, 2 Consoles screen and side rail (the card is one focus target that opens
the console page), then Remote Play and Payloads buttons on the card, 3 the other screens, 4 the stream HUD,
5 personalisation (themes, colours, backgrounds).

- Colours: `ui/theme/Theme.kt` (`Graphite`). Champagne (brass) marks what is focused or chosen; the cold blue (accent)
  what is active or technical; green, amber and red only a state. One solid button per screen, for its main action.
- Glass without live blur: soft gradient light behind the panes (`ambientBackground`), panes at their opacity.
- Type: Figtree for everything, JetBrains Mono for addresses and other technical values, both bundled (SIL OFL 1.1;
  their licences are in About → Third-party notices). Sizes at 960×540 dp: hero 48, title 36, section 28, card title
  24, body 20, small 16, caption 14 sp.
- Focus: the target grows about 6%, with a 3 dp champagne edge and a soft glow. Every focus target is at least 56 dp tall.
- Interface size (Settings): Small, Medium (default) and Large scale every dp and sp together by 0.86, 0.92 and 1.0
  (`UiSize`), on top of the system's text size, which is applied once. Large is the approved mockup. The overscan
  margins do not scale. In every size no text is under 14 sp on screen and focus targets stay at least 48 dp.
- Motion follows the system's animation scale, so "Remove animations" turns it off.
- Side rail (phase 2): the app's logo at the top (not focusable), the three sections as Lucide icons (ISC,
  `ui/theme/Icons.kt`), with L1·R1 at its foot. While
  it has the focus it opens over the screen, opaque, with the sections' names. Up and Down move between sections and
  open them, as the tabs did; Right enters the screen at its first control, or where it was left; Left from a screen
  lands on the open section, never on another one. Back goes one page up, to the control that opened the page; on a
  section's own screen it goes to the side menu, and from the menu to Consoles, then out of the app.
- Settings > Controllers: one card per controller (name and kind, the USB ids, how it reaches the console, buttons,
  vibration, analog L2/R2, what is unavailable). Screenshot: `docs/screenshots/controllers-medium-1080p.png`.
- Consoles (phase 2): eyebrow, title and a summary ("2 consoles · 1 ready · 1 registered on this TV"), Search again
  (and Receive from PC, only in builds with the experimental transfer) at the right, a grid of console cards ending in
  the dashed "Add by IP address" card, and a key hint at the foot. The grid's columns are at least 200 dp: 3 at Large
  and Medium, 4 at Small, on a 720p, 1080p or 4K TV; more cards scroll. Screenshots: `docs/screenshots/consoles-*`.
- About: the PC app's About page without its links. A hero (the app logo with a halo, eyebrow, name, one line on
  what the app does, version/channel/licence tags (the channel tag switches Stable/Beta like Settings > Updates, reached
  with Up from the buttons), Check for updates as the solid button, Full license and Third-party
  notices, the check's answer under them), an engraved rule, the "Made by" panel (the NosferatuZodd7 wordmark × Claude
  in words: no Anthropic logo), the credit cards (3 a row at Small, 2 otherwise) and the legal text at the foot. The
  cards and the foot take the focus only so the D-pad scrolls to them; nothing opens. Back goes to the side menu. The
  credits are one list (`ui/about/Credits.kt`) for the cards and the notices. The hero shows the app's logo
  (`orbislinktv_logo.png`); the wordmark is OrbisLink's art, cream on Graphite, so a light theme (phase 5) will need it
  tinted or on a dark plate.
- Logo ("aurora", 2026-12-13): a gradient disc with the four controller shapes and a "TV" tab. The launcher icon is the
  whole disc just over the launcher's 72 dp mask, on the navy background (redrawn larger symbols, also 2026-12-13,
  no longer fit a disc filling the canvas), the monochrome layer is the white symbol,
  and the banner is the disc beside "OrbisLink TV" in Figtree Bold, all generated from the 2048 px source. The side
  rail's 40 dp logo (`orbislinktv_rail_logo.png`) is the same source cropped round the symbols and clipped to a circle:
  the whole disc left them too small to read at 720p and at the Small interface size.
  Screenshots: `docs/screenshots/consoles-*`.
  Screenshots: `docs/screenshots/about-*`.
- Compact buttons (`OrbisButton(compact = true)`): 48 dp tall (still over 40 dp at Small), 16 sp labels, narrower
  sides; only in dense panels (the stream menu, the keypads, the payload dialog). Everything else keeps the 56 dp button.
- Stream menu (Back during Remote Play): a 440 dp panel at the top right; the numbers one small line each (resolution,
  frame rate, bitrate, packet loss, round trip, controller), then compact buttons in three rows: Resume / Disconnect,
  Mute / Rest mode, Picture position / Reset picture. Focus opens on Resume. Screenshots: `docs/screenshots/stream-menu-*`.
- Payloads: the loader rules in one small line, then glass cards like About's credits (3 a row at Small, 2 otherwise)
  grouped under each folder's path in small brass mono. A card shows the name, two lines of description ("No
  description." when there is none) and a small tag: Run with its loader port, Start at boot / Starts at boot.
  OK opens a dialog with the full name and description, the warnings, exactly that payload's actions (Run, Start or
  stop at boot) and Cancel; the focus stays inside it, Back closes it onto its card. Each action still arms the
  confirmation with Cancel focused. Screenshots: `docs/screenshots/payloads-*`.
- Keypads (console registration's account and PIN, the sign-in passcode while connecting): the app's own 3×4 grid of
  compact 72 dp keys; they never open the system keyboard. Text fields (console address, PSN account, TV name) open
  the system keyboard only on Center, not on focus. Screenshots: `docs/screenshots/register-pin-*`,
  `docs/screenshots/login-pin-*`.

## Visual identity

- Premium, cinematic, PS5-like feel; reference 1920×1080 (960×540 dp at xhdpi), 16:9, overscan-safe margins.
- Dark theme (default): deep navy gradients, subtle translucent "glass" panels, electric blue for focus and the
  active tab, rounded corners, smooth and quick transitions. Light theme with exactly the same structure and hierarchy.
  Theme chosen in Settings, persisted.
- Typography: superseded by the Graphite redesign above (bundled Figtree and JetBrains Mono).
- Focus: always visible; blue glow/outline plus a subtle scale-up; never lost when the screen changes.
- Avoid: mobile patterns, recommendation cards, game suggestions, promotional content, touch/mouse paths.
- **No Sony artwork** (ADR-0002 §4): no PS5/DualSense renders or Sony logos. Use a generic, original console-and-
  controller illustration (vector), and generic button glyphs (cross, circle, square, triangle shapes drawn by us).
  "PS4"/"PS5" as text to name the console type is fine.

## Top bar (always on top)

`[OrbisLink TV wordmark]  L1  [Remote Play] [Trophy Vault]  R1   ……   [network indicator] [profile icon]`

- Two tabs: **Remote Play** and **Trophy Vault**. Active tab: icon + text + blue highlight + glowing underline.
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
on the TV's system (Settings > PlayStation buttons): Cross is BUTTON_A with Android's Sony key layouts, BUTTON_B on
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
Wake when in Standby. "Register another console" re-enters the stepper. Connection states: connecting, connected,
error, offline.

## Trophy Vault tab

Only real data (OrbisLink beta `qt/trophies_controller`, **read only**, user decision): a **PS4 with GoldHEN FTP**,
read from `/user/home/<user>/trophy/db/trophy_local.db`. Shows what that database really has: the console's users
(name), per-game progress and platinum/gold/silver/bronze counts, global totals computed from them, game list with
icons, trophy details. **No PSN profile, avatar or trophy level** unless the database provides them: no private
Sony APIs, no simulated data. PS5: "not supported yet". No FTP: an honest state explaining what is needed.
Until the FTP work lands, the tab shows that honest state and nothing pretending to work.

## States to design

Searching; console found; none found; console selected; entering PIN; pairing; paired; pairing error; console offline;
connecting; connected; connection error; storage warnings (unreadable: forget all with confirmation; unavailable: retry).

## Components

TopNavigation, RemotePlayScreen, TrophyVaultScreen, ConsoleDiscovery, ConsoleList, ConsolePairing, PinInput,
RegisteredConsoles, ControllerNavigation, ThemeManager. Business logic stays in ViewModels/repositories; screens are
stateless. Every UI change regenerates `docs/screenshots/` in the same commit (user rule).
