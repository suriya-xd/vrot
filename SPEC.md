# Digital wellness app spec

Dec 13, 2026 · Suriya

## Overview

A personal, Android-only digital wellness app that tracks per-app screen time, kicks the user out of short-form video feeds, enforces per-app session timers with a cooldown lockout, and shows a daily short-form view counter on a home-screen widget. UI follows Material Design 3. This document is the build spec for Claude Code: implement it as written, and where it says "decision", treat that as settled unless the owner changes it.

**Working name:** TBD (placeholder package `com.suriya.wellness`). Single user, sideloaded, not published on Play Store in v1.

### Goals

1. Per-app screen time for today, the last 7 days and the last 30 days, accurate to roughly a minute.
2. **Short-form blocker:** the moment a short-form feed (YouTube Shorts, Instagram Reels, etc.) is opened, leave it and return the user to the home screen.
3. **Session timer + cooldown:** for chosen apps, a countdown starts when the app comes to the foreground; at zero the app is closed and stays unopenable for a configured cooldown. Configured per app.
4. **Short-form counter:** count short-form videos viewed today, shown in a tiny home-screen widget.
5. Material Design 3 throughout, including Material You dynamic color and dark theme.

### Non-goals (v1)

- No cloud account, backend, analytics or ads. All data stays on the device, unless the owner turns on the optional GitHub reports (F4), which upload one daily summary to their own private notes repository.
- No iOS, no tablet-specific layouts, no Wear OS.
- No parental-control or multi-user features.
- No website / browser blocking (short-form inside Chrome, e.g. youtube.com/shorts, is a stretch goal, see Open questions).

## Platform and tech stack

Kotlin + Jetpack Compose + Material 3, same base as the owner's other apps (Crax, Cents), so conventions carry over.

| Concern | Choice |
| --- | --- |
| Language | Kotlin (latest stable), coroutines + Flow |
| UI | Jetpack Compose, `androidx.compose.material3` (latest stable BOM), Navigation Compose |
| Theme | Material 3 with dynamic color (API 31+), fallback static M3 palette below 31; light + dark, follows system |
| SDK | minSdk 26, targetSdk / compileSdk = latest stable |
| DI | Hilt |
| Database | Room (sessions, counters, rules, lockouts) |
| Settings | DataStore (Preferences) |
| Background | AccessibilityService (core engine), WorkManager (daily rollups, cleanup), AlarmManager exact alarm for cooldown end |
| Usage data | `UsageStatsManager.queryEvents()` |
| Widget | Jetpack Glance (`androidx.glance:glance-appwidget` + `glance-material3`) |
| Charts | Vico (Compose, M3-friendly) or hand-drawn Canvas; no heavy chart libs |
| Build | Gradle Kotlin DSL, version catalog (`libs.versions.toml`) |
| Tests | JUnit5 / kotlinx-coroutines-test for logic, Robolectric for the detector rules, Compose UI tests for key screens |

### Hard constraints

- **Android cannot force-stop another app** without root. "Close the app" always means: fire `performGlobalAction(GLOBAL_ACTION_HOME)` from the AccessibilityService (optionally `GLOBAL_ACTION_BACK` first) and show the app's own block screen. Never use `killBackgroundProcesses` as the mechanism.
- **Short-form detection depends on other apps' view IDs and content descriptions**, which change with app updates. Detection rules must be data (a bundled JSON rule file, editable in-app), not hard-coded `if` statements.
- **Sideload restriction:** on Android 13+, a sideloaded app cannot enable an AccessibilityService until the user taps App info → ⋮ → *Allow restricted settings*. Onboarding must explain this.
- Battery: the AccessibilityService must do minimal work per event (filter by package first, no tree walks for non-watched packages).

## Permissions and onboarding

The app is useless without two special permissions, so onboarding is a gated, step-by-step flow and the home screen shows a persistent warning card if any required permission is later revoked.

| Permission | Why | How granted | Required |
| --- | --- | --- | --- |
| `PACKAGE_USAGE_STATS` | Screen time per app | Settings → Usage access (`ACTION_USAGE_ACCESS_SETTINGS`) | Yes |
| `BIND_ACCESSIBILITY_SERVICE` | Detect foreground app + short-form screens, send HOME | Settings → Accessibility (`ACTION_ACCESSIBILITY_SETTINGS`) | Yes |
| `POST_NOTIFICATIONS` (API 33+) | Timer warnings, foreground notification | Runtime prompt | Yes |
| `SCHEDULE_EXACT_ALARM` / `USE_EXACT_ALARM` | Cooldown end + midnight reset on time | Settings (API 31+) | Yes |
| `QUERY_ALL_PACKAGES` | List installed apps to configure | Manifest (fine for sideload) | Yes |
| `SYSTEM_ALERT_WINDOW` | Optional overlay countdown chip over other apps | Settings → Display over other apps | Optional |
| Ignore battery optimizations | Keep the service alive on aggressive OEM skins | `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Recommended |

### Onboarding steps

1. Welcome: one screen, what the app does.
2. **Allow restricted settings** explainer (Android 13+ only, sideloaded): illustrated instructions + button that opens this app's App info page.
3. Usage access: button → settings; on return, verify with `AppOpsManager` and show a check.
4. Accessibility service: explain exactly what is read (window events, view IDs of watched apps only; no text is stored or sent anywhere) → button → settings; verify on return.
5. Notifications, exact alarms, battery optimization.
6. Quick setup: toggle which short-form surfaces to block (defaults on: YouTube Shorts, Instagram Reels) and optionally add the first timed app.

Each step re-checks state in `onResume`, so the user can grant in any order. A *Permissions* screen in Settings shows the same list with live status.

## Architecture

One AccessibilityService, `GuardService`, is the real-time engine for all three enforcement features; screen time comes from UsageStats; everything is written to Room and read by the UI and widget through repositories.

### Components

- **`GuardService` (AccessibilityService)**: receives `TYPE_WINDOW_STATE_CHANGED`, `TYPE_WINDOW_CONTENT_CHANGED` and `TYPE_VIEW_SCROLLED` events, filtered in the service config to watched packages only (`packageNames` updated at runtime via `setServiceInfo` when rules change). Delegates to three pure-Kotlin handlers:
  - `ForegroundTracker`: current foreground package + since-when.
  - `ShortFormDetector`: matches the active window against JSON rules; emits `ShortFormEntered`, `ShortFormItemAdvanced`, `ShortFormExited`.
  - `SessionTimerEngine`: owns running timers and lockouts for timed apps.
- **`Enforcer`**: single place that executes an exit: `GLOBAL_ACTION_BACK` (optional) → `GLOBAL_ACTION_HOME` → launch `BlockActivity` with a reason. Debounced (ignore repeat triggers for the same package within 1.5 s) to avoid loops.
- **`BlockActivity`**: full-screen M3 screen explaining why the app was closed ("Shorts blocked", "Instagram time's up — opens again at 21:40"). Excluded from recents, `launchMode=singleTask`.
- **`UsageRepository`**: reads `UsageStatsManager.queryEvents()` and computes per-app foreground durations (pair `ACTIVITY_RESUMED`/`ACTIVITY_PAUSED`, clip at day boundaries). Caches daily totals in Room.
- **`CounterRepository`**: today's short-form views and blocked attempts; exposes a `Flow` for the UI and triggers `GlanceAppWidget.updateAll()` on change (throttled to once per 2 s).
- **`RuleRepository`**: loads the bundled `shortform_rules.json` from assets, merges user overrides from Room.
- **WorkManager jobs**: `DailyRollupWorker` (after midnight: finalize yesterday's stats, reset counters), `PruneWorker` (weekly: delete raw events older than 90 days).
- **`BootReceiver`**: on `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED`, re-arm lockout alarms and recompute active lockouts.

### Module / package layout

Single Gradle module is fine for v1; keep packages clean:

```
com.suriya.wellness
  core/       // Clock, DispatcherProvider, Result types
  data/       // Room DB, DAOs, entities, DataStore, repositories
  engine/     // GuardService, ForegroundTracker, ShortFormDetector, SessionTimerEngine, Enforcer
  rules/      // rule JSON model, matcher, bundled rules loader
  ui/         // theme, navigation, screens (home, apps, app detail, blocker, timers, settings, onboarding)
  widget/     // Glance widget + receiver
  work/       // WorkManager workers, BootReceiver, alarms
```

All handlers in `engine/` take an injectable `Clock` so timers and day boundaries are unit-testable without a device.

## F0 — Screen time tracking

Per-app foreground time is computed from `UsageStatsManager.queryEvents()`, not `queryUsageStats()`, because the aggregated buckets are coarse and misattribute time across day boundaries.

### Behaviour

- **Today view:** total screen time, number of unlocks (`KEYGUARD_HIDDEN` events), and a ranked list of apps with icon, name, duration and a thin M3 `LinearProgressIndicator` relative to the top app.
- **Week view:** bar chart of daily totals for the last 7 days (Mon–Sun week start), tap a bar to open that day.
- **App detail:** today / 7-day / 30-day totals, hourly distribution for the selected day, number of launches, and — if the app is configured — its timer and short-form stats.
- Exclude this app, the launcher(s) (resolved via `ACTION_MAIN` + `CATEGORY_HOME`), and system UI from the list.

### Algorithm

1. Query events from local midnight (owner's time zone) to now.
2. Walk events per package: on `ACTIVITY_RESUMED` open an interval, on `ACTIVITY_PAUSED`/`ACTIVITY_STOPPED` close it. Also close any open interval on `SCREEN_NON_INTERACTIVE` and `DEVICE_SHUTDOWN`.
3. If an interval is still open at query time and the package is the current foreground app, count up to now.
4. Intervals crossing midnight are split; each part goes to its own day.
5. Persist finished days in `daily_usage`; today is always recomputed live (fast enough: a day is a few thousand events).

### Acceptance

- Today's per-app totals are within ±2 minutes of Android's Digital Wellbeing for the same day on the owner's phone.
- History survives Android trimming its own usage log (Android keeps raw usage events for a limited window only; we persist daily totals).

## F1 — Short-form content blocker

When the active window of a watched app matches a short-form rule, `Enforcer` sends the user HOME and shows the block screen within 500 ms. The rest of the app (YouTube search, Instagram DMs, etc.) stays usable.

### Surfaces and modes

Each surface has a mode: **Block** (exit immediately), **Count only** (allow, but count views for F3) or **Off**.

| Surface | Package | Default mode |
| --- | --- | --- |
| YouTube Shorts | `com.google.android.youtube` | Block |
| Instagram Reels (Reels tab, reels opened from feed / DMs / Explore) | `com.instagram.android` | Block |
| Facebook Reels | `com.facebook.katana` | Block |
| Snapchat Spotlight | `com.snapchat.android` | Off |
| Whole-app short-form (e.g. Moj, Josh, TikTok if installed) | per app | Off |

Whole-app rules match on package alone: opening the app at all counts as entering short-form.

### Detection rules (data, not code)

Rules ship in `assets/shortform_rules.json` and can be overridden in-app. A rule matches when the event's package matches and **any** of its matchers is found in the active window's node tree (search depth-limited to 25, stop at first hit).

```json
{
  "version": 1,
  "rules": [
    {
      "id": "yt_shorts",
      "label": "YouTube Shorts",
      "package": "com.google.android.youtube",
      "matchers": [
        { "type": "viewId", "value": "com.google.android.youtube:id/reel_recycler" },
        { "type": "viewId", "value": "com.google.android.youtube:id/reel_player_page_container" }
      ],
      "advanceSignal": { "type": "scroll", "viewId": "com.google.android.youtube:id/reel_recycler" }
    },
    {
      "id": "ig_reels",
      "label": "Instagram Reels",
      "package": "com.instagram.android",
      "matchers": [
        { "type": "viewId", "value": "com.instagram.android:id/clips_viewer_view_pager" }
      ],
      "advanceSignal": { "type": "scroll", "viewId": "com.instagram.android:id/clips_viewer_view_pager" }
    }
  ]
}
```

Matcher types: `viewId` (exact `viewIdResourceName`), `contentDesc` (case-insensitive contains), `className`, `packageOnly`. The view IDs above are **starting points, not verified**: they change with app updates and must be confirmed on the owner's phone using the Rule Inspector below.

### Rule Inspector (developer screen)

A hidden screen (tap the version number 7 times in Settings) that, while enabled, logs the current foreground package and the `viewIdResourceName` + `className` + `contentDescription` of visible nodes for 10 seconds after a 5-second countdown. The owner opens Shorts/Reels, then copies the IDs into a new or edited rule. This is how rules get fixed after an app update without a new build.

### Enforcement flow

1. `GuardService` receives an event from a watched package.
2. `ShortFormDetector` throttles evaluation to once per 300 ms per package and checks rules.
3. On a match with mode **Block**: increment `blocked_attempts` for that surface, call `Enforcer.exit(reason = ShortFormBlocked(surface))`.
4. On a match with mode **Count only**: emit `ShortFormEntered` (F3 counts it).
5. Optional per-surface “pause for 5 minutes” from the block screen, gated behind a 10-second hold-to-confirm button, max 3 per day (configurable 0–5). Default: 0 (no bypass).

### Acceptance

- Opening Shorts from the YouTube bottom bar, from a Shorts shelf in the home feed, and from a shared link all trigger the exit.
- Normal YouTube videos, search, and subscriptions are never interrupted.
- No exit loop: after the exit the user lands on the home screen and the block screen, once.

## F2 — Per-app session timer with cooldown lockout

Each timed app gets a session budget; when it runs out the app is closed and locked for a cooldown, and any attempt to open it during the lockout is sent straight back home.

### Per-app configuration

| Setting | Range | Default |
| --- | --- | --- |
| Enabled | on / off | on |
| Session length | 1–180 min, 1-min steps | 15 min |
| Cooldown (lockout) | 5 min–24 h | 60 min |
| Session reset gap | 5 min–24 h | equal to cooldown |
| Warning before close | off / 1 / 2 / 5 min | 1 min |
| Active days / hours | any day, optional time window | every day, all day |

### State machine (per app)

- **Idle** → app comes to foreground → **Running** (start or resume the countdown).
- **Running** → app leaves foreground → **Paused** (countdown stops; remaining time kept).
- **Paused** → app returns before the reset gap elapses → **Running** with the remaining time. *Decision: leaving and returning does not refill the timer.*
- **Paused** → reset gap elapses without use → **Idle** (next open gets a full session).
- **Running** → remaining hits 0 → `Enforcer.exit(TimeUp)` → **Locked** until `now + cooldown`.
- **Locked** → app comes to foreground → immediate exit + block screen showing “Opens again at HH:mm” and a live countdown.
- **Locked** → cooldown alarm fires → **Idle**, silently. *Decision (0.5.1): no “available again” notification; it would invite the user back into the app.*

```mermaid
stateDiagram-v2
    [*] --> Idle
    Idle --> Running: app opened
    Running --> Paused: app left
    Paused --> Running: reopened before reset gap
    Paused --> Idle: reset gap passes
    Running --> Locked: timer hits 0
    Locked --> Locked: open attempt, sent home
    Locked --> Idle: cooldown ends
```

Only two paths give the app a fresh session: the reset gap passing while paused, or the cooldown ending after a lock.

### Timing and persistence

- The countdown ticks in `SessionTimerEngine` using `SystemClock.elapsedRealtime()`, not wall-clock time, so changing the phone's clock cannot shorten it.
- Lockout is stored as `lockedUntilElapsed` + `bootCount` + `lockedUntilWall`. After a reboot (bootCount changed) fall back to wall time but keep the lock until `lockedUntilWall`, and if the wall clock now reads earlier than when the lock was set, extend the lock by that difference.
- Every state change is written to Room immediately so a killed service resumes correctly.
- Cooldown end is scheduled with `AlarmManager.setExactAndAllowWhileIdle`.

### Visibility while running

- An ongoing notification (low importance, silent) shows the active app and remaining time, updated every 30 s (every second in the last minute via a Chronometer-style countdown).
- Optional overlay chip (requires `SYSTEM_ALERT_WINDOW`): a small M3 pill in a screen corner showing mm:ss, draggable, hidden in the first 80% of the session if “show only near the end” is on.
- At the warning threshold: heads-up notification + short vibration.

### Anti-cheat (strict mode, default on)

- During an active lockout, the app's config cannot be shortened or disabled; edits are queued and applied after the lockout ends.
- Lowering any limit takes effect next day; raising strictness takes effect immediately.
- If the accessibility service is turned off, show a high-priority notification and log the event (shown on the home screen as “Protection was off for 2 h 14 m today”).

### Acceptance

- With a 1-min session and 5-min cooldown on a test app: the app closes at 60 s ± 2 s of foreground time, cannot be used for 5 minutes, then opens normally.
- Switching away for 30 s mid-session and back does not reset the remaining time.
- Rebooting during a lockout keeps the app locked.

## F3 — Daily short-form counter and widget

The app counts every short-form video shown on a surface in **Count only** mode, plus every blocked attempt on a **Block** surface, and shows today's numbers in a tiny Glance widget that resets at local midnight.

*Decision: since F1 blocks feeds before a video plays, a single “viewed” number would sit near zero on blocked surfaces. The counter therefore tracks two numbers: **Viewed** (videos actually watched) and **Blocked** (attempts stopped). The widget leads with Viewed.*

### What counts as one view

1. `ShortFormEntered` on a Count-only surface = 1 view (the first video).
2. Each `ShortFormItemAdvanced` = +1. An advance is a `TYPE_VIEW_SCROLLED` event on the rule's `advanceSignal.viewId` where either `toIndex` changed, or (if indices are absent) the cumulative `scrollDeltaY` since the last count exceeds 50% of the screen height.
3. Debounce: at most one count per 700 ms per surface, so one swipe never counts twice.
4. Swiping back to a previous video counts again (simple, honest: it's another view).
5. Whole-app rules (no pager signal): count 1 per app open, plus 1 per detected vertical page change if an `advanceSignal` is defined.

### Storage

One row per day per surface in `shortform_daily` (viewed, blocked). Today's totals are a sum over surfaces. Midnight reset happens by date key, not by deleting data, so history stays for the stats screen.

### Widget (Glance)

| Size | Content |
| --- | --- |
| 1×1 (default) | Big number = Viewed today; caption “shorts today”; small blocked count below |
| 2×1 | Viewed · Blocked · total screen time today |

- Uses `GlanceTheme` with dynamic colors (Material You) where available, the app's static M3 scheme otherwise; corners follow the system widget radius.
- Number switches to the `error` / `errorContainer` colours once Viewed passes a user-set daily goal (default 20).
- Updates: on every count change (throttled to one `updateAll` per 2 s) and at midnight via the rollup worker. No periodic polling.
- Tap opens the app on the Short-form stats screen.
- Resizable; minimum 1×1 cell; preview image + `previewLayout` provided for the widget picker.

### In-app stats

Short-form screen: today's Viewed / Blocked per surface, a 7-day bar chart of Viewed, and the daily goal setting.

### Acceptance

- Watching 10 Reels in Count-only mode shows 10 (±1) in the widget within 3 s of the last swipe.
- The widget reads 0 after midnight without opening the app.

## F4 — Optional daily reports to GitHub

Off by default and never part of onboarding: the app works fully without it, and no network request is made until the owner turns it on in Settings → Reports → GitHub reports.

### Setup
- Sign in with GitHub's device flow (Noty's OAuth App, scopes `repo,read:user`): a short code to enter on github.com. Tokens are stored encrypted with an Android Keystore key.
- Choose a workspace (branch) of the owner's private `noetic-notes` repository once, or create one. It is locked afterwards (shown read-only); signing out keeps it. Debug builds use `noetic-notes-dev`.

### Reports
- One Markdown note per finished day at `vrot/DD-Month-YY.md` (e.g. `vrot/16-December-26.md`), uploaded after midnight, written once and never overwritten.
- Contents: total screen time; restricted apps (a session timer, or a feed set to Blocked) with their screen time, opens, reels scrolled and restriction; reels/shorts scrolled and blocked attempts per feed; every app's screen time and opens.
- Restrictions are as set when the report is made (just after midnight).

### Upload
- Shared sync code (`sync-core`, as in Cents and Crax): one commit per sync on top of the branch head, never forced, rebuilt if Noty pushed meanwhile; only writes inside `vrot/`; stops if `.noetic/format.json` is newer than version 1; refuses a public repository.
- Runs after the daily rollup, on launch and on "Sync now", when online; retries with backoff. Catches up on missed days (at most 30). Pauses without usage access rather than uploading an empty day.

## Data model

Room holds history, rules and timer state; DataStore holds small settings. All dates are stored as a local `LocalDate` key (`yyyy-MM-dd`) plus UTC epoch millis where a moment matters.

### Room entities

| Table | Key | Columns |
| --- | --- | --- |
| `daily_usage` | (date, packageName) | foregroundMs, launches, firstUsedAt, lastUsedAt |
| `hourly_usage` | (date, hour, packageName) | foregroundMs |
| `shortform_rule` | ruleId | label, packageName, matchersJson, advanceSignalJson, source (`BUNDLED` / `USER`), enabled |
| `shortform_surface_setting` | ruleId | mode (`BLOCK` / `COUNT` / `OFF`), dailyBypassLimit |
| `shortform_daily` | (date, ruleId) | viewed, blocked, bypassesUsed |
| `timed_app` | packageName | enabled, sessionMin, cooldownMin, resetGapMin, warnMin, activeDaysMask, windowStart, windowEnd, pendingConfigJson |
| `timer_state` | packageName | state (`IDLE` / `RUNNING` / `PAUSED` / `LOCKED`), remainingMs, lastTransitionElapsed, lastTransitionWall, lockedUntilElapsed, lockedUntilWall, bootCount |
| `enforcement_log` | id (auto) | at, packageName, reason (`SHORTFORM` / `TIME_UP` / `LOCKED`), ruleId? |
| `protection_gap` | id (auto) | startedAt, endedAt (service off periods) |

### DataStore keys

`onboardingDone`, `dailyShortformGoal` (20), `strictMode` (true), `overlayChipEnabled` (false), `overlayOnlyNearEnd` (true), `theme` (`SYSTEM` / `LIGHT` / `DARK`), `dynamicColor` (true), `weekStart` (`MONDAY`), `inspectorUnlocked` (false).

### Backup

Export / import of settings and rules (not history) as a JSON file via the Storage Access Framework, from Settings. History export as CSV is a nice-to-have.

## UI — Material Design 3

Standard M3 components only, no custom design system: `NavigationBar` with three destinations, M3 typography scale, dynamic color, edge-to-edge with proper insets, and predictive back.

### Theme rules

- `MaterialTheme` with `dynamicLightColorScheme` / `dynamicDarkColorScheme` on API 31+; a generated M3 baseline scheme (seed colour teal `#006A6A`) below 31.
- Typography: default M3 type scale (Roboto / Google Sans Flex if bundled). Big numbers use `displayMedium`.
- Shapes: M3 defaults; cards are `ElevatedCard` for summary tiles, `OutlinedCard` for list groups.
- Motion: M3 standard easing; number changes animate with `AnimatedContent`.
- `enableEdgeToEdge()`, all screens handle `WindowInsets`.

### Navigation

| Tab | Icon (Material Symbols) | Screen |
| --- | --- | --- |
| Today | `hourglass` | Home dashboard |
| Limits | `timer` | Timed apps + short-form surfaces |
| Stats | `bar_chart` | Week / month history |

Settings is reached from a top-app-bar action on every tab.

### Screens

1. **Onboarding** — `HorizontalPager` of steps with a `LinearProgressIndicator`; each permission step is a large icon, headline, two lines of body and a filled `Button`; a green check `AssistChip` once granted.
2. **Today (home)** — `LargeTopAppBar` “Today”; hero `ElevatedCard` with total screen time (`displayMedium`) and unlocks; second card: Shorts Viewed / Blocked with goal progress (`LinearProgressIndicator`); “Active timers” row of `SuggestionChip`s (app icon + mm:ss, or lock icon + “until 21:40”); then the ranked app list (`ListItem` with icon, name, duration, thin progress bar). Warning `Card` in `errorContainer` at the top if any permission is missing or protection was off today.
3. **App detail** — `MediumTopAppBar` with app name; `SegmentedButton` Today / 7 days / 30 days; hourly bar chart; stats rows; “Add a timer” `FilledTonalButton` or the existing timer config inline.
4. **Limits** — two sections. *Timed apps:* list with `Switch` per app and a summary line “15 min session · 1 h cooldown”; `ExtendedFloatingActionButton` “Add app” opens a searchable app picker (`SearchBar` + list). *Short-form:* one row per surface with a three-way `SingleChoiceSegmentedButtonRow` (Block / Count / Off).
5. **Timer config** — `ModalBottomSheet` with sliders (session, cooldown, reset gap) that snap to useful values (1, 5, 10, 15, 20, 30, 45, 60, 90, 120, 180 min), a warning `SegmentedButton`, day-of-week `FilterChip`s and an optional time window via `TimePicker` dialogs. A note shows strict-mode rules when edits are deferred.
6. **Block screen** (`BlockActivity`) — full-screen, `surfaceContainerHigh` background, large icon, headline (“Shorts are blocked” / “Time's up for Instagram”), live countdown when locked, primary `Button` “Go home”, and (if allowed) a hold-to-confirm `OutlinedButton` “Pause for 5 min (2 left today)”.
7. **Stats** — week bar chart of total screen time, week bar chart of Shorts viewed, top apps for the week; `SegmentedButton` Week / Month.
8. **Short-form stats** — per-surface Viewed / Blocked table and 7-day chart; daily goal stepper.
9. **Settings** — theme, dynamic colour, strict mode, overlay chip, notifications, permissions status list, export / import, about; hidden Rule Inspector and Rule editor (list of rules, edit JSON in a monospace `OutlinedTextField` with validation).

### Accessibility of our own UI

All touch targets ≥ 48 dp, content descriptions on icons, TalkBack-readable numbers (“2 hours 14 minutes”, not “2h 14m”), supports font scale up to 200% without clipping.

## Edge cases, tamper resistance, battery

The enforcement must hold up in the situations where the owner is most tempted to get around it, without draining the battery.

### Edge cases to handle

- **Split screen / freeform / picture-in-picture:** a short-form or locked app in PiP or one half of split screen still triggers the exit. Use `getWindows()` (requires `flagRetrieveInteractiveWindows`) and check every visible app window, not only the focused one.
- **Share sheets and in-app browsers** opening a Reel from WhatsApp: the Reel opens inside Instagram, so the Instagram rule catches it. Reels opened inside a browser are out of scope (see Open questions).
- **Notification taps** that deep-link straight into Reels or Shorts: same detection, no special case, but test it.
- **Locale changes:** never match on visible text in the owner's language; prefer `viewId`, use `contentDesc` only as a fallback.
- **App updates breaking rules:** if a watched app updates (`PACKAGE_REPLACED` for that package), show a notification “Instagram updated — check that Reels blocking still works” with a deep link to the Rule Inspector.
- **Midnight while an app is open:** the session timer is not reset by midnight; only the counters and daily usage roll over.
- **Time zone change / travel:** day keys use the current zone at the time of the event; do not rewrite history.
- **The app itself:** never block or time our own package, the launcher, Settings (`com.android.settings`), the phone dialer or emergency apps.

### Tamper resistance (honest limits)

A user can always uninstall the app or turn off the accessibility service; v1 does not try to prevent that (no Device Admin). Instead it adds friction and makes cheating visible:

- Strict mode rules from F2.
- Protection-off periods are logged and shown on the home screen and in stats.
- Optional (default off): when strict mode is on, the app's own Settings for limits require a 30-second “cool-off” countdown before edits can be saved.

### Battery and performance

- `accessibility_service_config.xml`: `accessibilityEventTypes` = window state + window content + view scrolled; `notificationTimeout` = 100 ms; `packageNames` limited to watched packages (updated at runtime); `canRetrieveWindowContent=true`.
- Event handlers run on a single background `Dispatcher` (limitedParallelism(1)); node trees are always `recycle()`d (or use `AccessibilityNodeInfoCompat` and let it go out of scope on newer APIs).
- No wakelocks, no foreground service beyond the AccessibilityService itself; the countdown notification is only posted while a timer is Running.
- Target: < 1% battery per day attributable to the app on the owner's phone.

## Build milestones

Build in this order; each milestone must compile, pass its tests and be installable on the owner's phone before the next starts. Claude Code should stop after each milestone and summarise what to test by hand.

1. **M1 — Skeleton + theme:** project setup (version catalog, Hilt, Room, DataStore, Navigation), M3 theme with dynamic color, three empty tabs + Settings, onboarding flow with live permission checks.
2. **M2 — Screen time (F0):** `UsageRepository` with the interval algorithm + unit tests (fake event streams incl. midnight crossing), Today list, App detail, Stats week chart, `DailyRollupWorker`.
3. **M3 — Accessibility engine:** `GuardService`, `ForegroundTracker`, `Enforcer`, `BlockActivity`, Rule Inspector screen, bundled rules JSON + loader + matcher with Robolectric tests on fake node trees.
4. **M4 — Short-form blocker (F1):** surface modes UI, enforcement flow, bypass option, `enforcement_log`. Verify rules on the real phone with the Inspector and update the bundled JSON.
5. **M5 — Counter + widget (F3):** view counting with debounce, `shortform_daily`, Glance widget 1×1 and 2×1, short-form stats screen, daily goal.
6. **M6 — Session timers (F2):** `SessionTimerEngine` state machine with injectable clock + unit tests for every transition, timer config sheet, notifications, exact alarms, boot re-arm, strict mode, optional overlay chip.
7. **M7 — Hardening:** edge cases list above, protection-gap logging, package-update notification, export / import, battery check, accessibility pass on our own UI.

### Definition of done (whole app)

- [ ] All acceptance criteria in F0–F3 pass on the owner's phone.
- [ ] Unit tests cover usage interval maths, rule matching, view counting and the timer state machine.
- [ ] No crash or ANR in a 3-day dogfood run; the service is still alive after 3 days without opening the app.
- [ ] Lint clean; no hard-coded strings in UI (all in `strings.xml`).
- [ ] README with build steps, how to sideload, and how to allow restricted settings.

## Open questions and default decisions

These were decided by default so the build can start; change any of them here before handing the spec over.

| Topic | Default decision | Alternative |
| --- | --- | --- |
| App name | TBD, package `com.suriya.wellness` | Pick a name before M1 |
| “Close the app” | Send HOME + show block screen | BACK only (stays in the app, leaves the feed) |
| Leaving a timed app mid-session | Timer pauses, no refill until the reset gap passes | Timer keeps running in the background (wall-clock session) |
| Counter vs blocker | Two numbers: Viewed (Count-only surfaces) and Blocked (attempts) | Count blocked attempts as views |
| Bypass from block screen | Off (0 per day) | Up to 3 hold-to-confirm 5-min pauses |
| Strict mode | On | Off: limits editable any time |
| Browser short-form (youtube.com/shorts, instagram.com/reels in Chrome) | Out of scope for v1 | v2: read Chrome's URL bar node via accessibility and match URL patterns |
| Notes sync | None | Daily Markdown report to the noetic-notes repo, like Crax and Cents |
| Distribution | Sideload only | Play Store (needs Accessibility API declaration and policy review) |
