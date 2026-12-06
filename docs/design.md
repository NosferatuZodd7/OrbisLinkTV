# Design — OrbisLink TV (Sprint 3)

Source: the user's mockup and brief (2026-12-06, made with another tool that did not know this app), adapted by the
lead to what the app and OrbisLink beta really do. Where the brief and the code disagree, this document wins; anything
not here follows the brief.

## Visual identity

- Premium, cinematic, PS5-like feel; reference 1920×1080 (960×540 dp at xhdpi), 16:9, overscan-safe margins.
- Dark theme (default): deep navy gradients, subtle translucent "glass" panels, electric blue for focus and the
  active tab, rounded corners, smooth and quick transitions. Light theme with exactly the same structure and hierarchy.
  Theme chosen in Settings, persisted.
- Typography: the platform's sans-serif (no bundled fonts for now: no extra license work); sizes legible at 3 m.
- Focus: always visible; blue glow/outline plus a subtle scale-up; never lost when the screen changes.
- Avoid: mobile patterns, side menus, recommendation cards, game suggestions, promotional content, touch/mouse paths.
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
| ✕ (Cross, KEYCODE_BUTTON_A) | confirm/select |
| ○ (Circle, KEYCODE_BUTTON_B) | back |
| L1 / R1 | previous / next tab |
| Options (KEYCODE_BUTTON_START) | context menu where it applies (e.g. a registered console: Connect, Wake, Remove) |

The TV remote keeps working everywhere (Center = ✕, Back = ○).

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
