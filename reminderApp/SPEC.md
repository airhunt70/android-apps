# reminderApp — Specification

- **Status:** Draft
- **Date:** 2026-09-13
- **Owner:** TBD

## Purpose

A lightweight, battery-friendly recurring-reminder / checklist Android app. Primary use case:
taking pills on a schedule and actually following through. Secondary use case: a simple "To Do"
backlog of one-shot items.

The app is a **standalone Android project**, unrelated to the Python BTC trading bot at the repo
root. Nothing from that project — its conventions, tooling, or `backend/` package — applies here.

## Scope

**In scope**

- Daily recurring checklist items with repeat-until-acknowledged nagging.
- One-shot To Do backlog items with an optional hard due date or soft target date.
- Local notifications with Taken / Skip / Snooze actions.
- A daily review notification (check-in + overdue sweep).
- Durable scheduling across reboot, app update, clock and timezone changes.
- Local-only persistence. No accounts, no sync, no network.

**Out of scope (for now)**

- Multi-device sync, cloud backup, accounts.
- Collaboration / shared lists.
- Rich recurrence rules (RRULE, arbitrary recurrence intervals, weekdays). `recurrence` is
  modeled as a field so this can grow, but v1 only implements daily and one-shot. (Per-task nag
  cadence via `repeatIntervalMinutes` is separate and in scope.)
- iOS or web clients.
- Any dependency on the Python trading bot or its data.

---

## Design decisions (locked)

1. **Two categories are UI concepts, not two stores.** One `Task` table + one `Occurrence`
   table. `listKind: DAILY | TODO` only groups for display; `scheduleType: RECURRING | ONE_SHOT`
   drives behavior; `recurrence` is a field (do **not** hardcode "daily"); `dueAt: Instant?`;
   `softDueAt: Instant?` ("aim for this week"); `nagPolicy: NONE | ON_DUE |
   REPEAT_UNTIL_DONE`.
2. **Daily recurring tasks** repeat at the task's `repeatIntervalMinutes` (default **120**,
   presets 15 / 30 / 60 / 120, or custom) until acknowledged or stopped. Repetition is bounded
   and can never nag indefinitely: each task carries `quietHours` (default 22:00–07:00) and an
   end-of-day cut-off (`repeatStopTime`), plus an optional `maxRepeats` (null = unlimited within
   the active window). Repeats stop at the first of: the item is checked, quiet hours begin, the
   max cap is reached, or end of day. **To Do one-shot items** get a single/daily reminder only
   and **must never enter the repeat loop**. `nagPolicy` is per-task and enforces the
   distinction.
3. **Completion lives on the Occurrence, never on the Task.** Daily = one Occurrence per local
   day, keyed by unique `(taskId, occurrenceDate)`; "reset" is free because tomorrow simply has
   no completion row yet. To Do = a single Occurrence, terminal on completion, never recurs. The
   UI always resolves the relevant occurrence (today's for daily; the open one for To Do). A
   separate OccurrenceHistory query serves stats.
4. **Daily boundary = local midnight, implemented lazily:** resolve `today = LocalDate.now(zone)`
   at read time. **No scheduled midnight job and no midnight write.** `dueAt = null,
   softDueAt = null` means a pure backlog item; this hard/soft/none three-way is the honest
   model — no sentinel values.
5. **Scheduling:** the DB is the single source of truth. Arm **one one-shot alarm per
   occurrence**; when it fires, update state and re-arm. Never use `setRepeating` /
   `setInexactRepeating`. Primary call `setAlarmClock(...)` when `canScheduleExactAlarms()` is
   true — it is exact, Doze-exempt, and one of the exact-alarm forms that permits a background
   foreground-service start; if it is unavailable, fall back to `setExactAndAllowWhileIdle`, then
   to `setAndAllowWhileIdle` (still Doze-safe, may drift). Request `SCHEDULE_EXACT_ALARM` once, in
   context (at first reminder creation), with a plain rationale; show its status in Settings;
   never block the app. Avoid `USE_EXACT_ALARM` (Play policy restriction). Re-arm only while the
   occurrence is `PENDING`; Taken / Skip make it terminal and cancel the alarm + notification.
   A bounded foreground service (**~2 minutes**) may ring an alarm stream for a pending occurrence
   when exact alarms are available; no polling and no held wake locks. WorkManager is a
   backstop/housekeeping tool only, never used to wake at reminder time.
6. **Survival:** recompute-and-re-arm from the DB on `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`,
   `ACTION_TIME_CHANGED`, `ACTION_TIMEZONE_CHANGED`, `ACTION_DATE_CHANGED`. Store schedule as
   local wall-clock and occurrence as absolute epoch (`java.time`) to handle DST.
7. **Notifications:** a high-importance "Reminder" alarm channel (`reminders_alarm`; a new id so
   the immutable channel sound takes effect after an upgrade) with actions Taken / Skip / Snooze,
   plus a silent high-importance **foreground-service channel** (`reminders_alarm_fgs`) for the
   persistent alert. When exact alarms are available, a bounded foreground service rings the
   **alarm stream** (~2 minutes max) with vibration and a full-screen intent; after the ring it
   goes silent and the persistent notification stays until the user acts or it is replaced.
   Otherwise, or if the service cannot start, the app degrades to a notification-only alert (the
   existing ~5 second bundled tone). Skip always requires an explicit confirmation and Taken/Skip
   offer a ~60 second Undo. A deterministic notification ID derived from `occurrenceId` so repeat
   nags **replace** rather than stack. Room is the source of truth — a manifest-declared
   BroadcastReceiver receives the action, writes status, cancels alarm/notification/service;
   Compose observes a Room Flow. Dismiss is handled gracefully: treat as still pending and keep
   the chain alive.
8. **Daily review = one WorkManager `PeriodicWorkRequest` (24h; inexact/flex is fine)** with its
   own notification channel and a fixed notification ID. It is (a) a check-in prompt listing
   today's daily occurrences and open To Do items so the user checks off what got done, (b) text
   whose body carries a summary line, and (c) an idempotent overdue sweep. Skip posting the
   review if the user already opened the app / reviewed today. Separate channels + stable IDs
   prevent double-notification with the repeat chain.
9. **UI:** a single Activity + Compose + Material 3. One scrolling Home with a "Today" section
   (check-in card + daily checklist) and a "To Do" section (due/soft-due pinned first, then
   undated). Add bottom nav only when it outgrows one scroll. The review notification deep-links
   to Home with the check-in card expanded; there is no separate Review destination.
10. **Tech stack:** Kotlin, Jetpack Compose + Material 3, Room (KSP, Flow), DataStore for
    settings, AlarmManager, NotificationCompat, WorkManager (backstop only), `java.time`.
    `minSdk` 30 (`legacy`) / 34 (`modern`); `compileSdk`/`targetSdk` 36. No desugaring is needed at
    30 either (`java.time` is API 26). No DI framework at this size; no network.

---

## Data model

Two tables. Completion state lives on `Occurrence`; the `Task` is configuration only.

### `Task`

| Field          | Type                    | Notes                                                             |
| -------------- | ----------------------- | ----------------------------------------------------------------- |
| `id`           | `Long` (PK, autogen)    |                                                                   |
| `title`        | `String`                |                                                                   |
| `notes`        | `String?`               | optional detail (e.g. dose)                                       |
| `listKind`     | `DAILY \| TODO`         | UI grouping only                                                  |
| `scheduleType` | `RECURRING \| ONE_SHOT` | behavior driver                                                   |
| `recurrence`   | `String?`               | not hardcoded to "daily"; v1 implements daily only                |
| `dueAt`        | `Instant?`              | hard due (one-shot To Do); null = no hard due                     |
| `softDueAt`    | `Instant?`              | "aim for this week"; null = none                                  |
| `scheduledTime` | `LocalTime?`          | local wall-clock time for recurring tasks; null for one-shot      |
| `nagPolicy`    | `NONE \| ON_DUE \| REPEAT_UNTIL_DONE` | per-task; enforces daily vs To Do |
| `repeatIntervalMinutes` | `Int`          | repeat cadence; default 120; presets 15 / 30 / 60 / 120 or custom |
| `quietHours`   | `LocalTime` – `LocalTime` (start–end) | default 22:00–07:00; repeats suppressed inside       |
| `repeatStopTime` | `LocalTime?`          | end-of-day cut-off for repeats; null = end of local day            |
| `maxRepeats`   | `Int?`                  | optional per-occurrence cap; null = unlimited within the window    |
| `createdAt`    | `Instant`               |                                                                   |
| `archived`     | `Boolean`               | soft delete / hide                                                |

`dueAt` / `softDueAt` are genuinely nullable. The **hard / soft / none** three-way is the model;
do not encode "no due date" as `0`, `Long.MAX_VALUE`, `null`-string, or any sentinel. Recurring
tasks do **not** reuse `dueAt` as a daily anchor: their wall-clock time lives in `scheduledTime`
and `dueAt` stays null, so travel/DST can re-derive the local time without corrupting hard-due
semantics. The schema is at version 3 (`MIGRATION_2_3` adds `scheduledTime` and backfills it from
each recurring row's `dueAt` local time); schemas are exported for review.

`repeatIntervalMinutes`, `quietHours`, `repeatStopTime`, and `maxRepeats` apply only to
`RECURRING` tasks with `nagPolicy = REPEAT_UNTIL_DONE`; one-shot To Do items leave them unused.

### `Occurrence`

| Field             | Type                                  | Notes                                              |
| ----------------- | ------------------------------------- | -------------------------------------------------- |
| `id`              | `Long` (PK, autogen)                  | drives the deterministic notification ID           |
| `taskId`          | `Long` (FK → `Task.id`)               |                                                    |
| `occurrenceDate`  | `LocalDate?`                          | local day for recurring; null for one-shot         |
| `scheduledAt`     | `Instant?`                            | the wall-clock time this occurrence is due         |
| `status`          | `PENDING \| TAKEN \| SKIPPED \| EXPIRED` | completion state lives here, never on `Task`    |
| `completedAt`     | `Instant?`                            | when taken/skipped                                 |
| `snoozedUntil`    | `Instant?`                            | set by Snooze                                       |
| `createdAt`       | `Instant`                             |                                                    |

**Unique index:** `(taskId, occurrenceDate)` — one occurrence per task per local day for
recurring tasks. One-shot tasks use a single occurrence with `occurrenceDate = null`.

### OccurrenceHistory

A read-only query over `Occurrence` (completed/terminal rows, ordered by `completedAt`) used for
stats and the daily review summary. Not a separate table — do not duplicate state.

---

## Occurrence state machine

States: `PENDING`, `TAKEN`, `SKIPPED`, `EXPIRED`.

| From      | Event                     | To        | Side effects                                              |
| --------- | ------------------------- | --------- | --------------------------------------------------------- |
| `PENDING` | Reminder fires            | `PENDING` | Post/update notification (same ID → replace); re-arm at `repeatIntervalMinutes` unless a stop condition is met |
| `PENDING` | User taps **Taken**       | `TAKEN`   | Set `completedAt`; cancel alarm + notification + ring service; post a low-importance Undo prompt for ~60s |
| `PENDING` | User taps **Skip** (after an explicit confirmation) | `SKIPPED` | Set `completedAt`; cancel alarm + notification + ring service; post a low-importance Undo prompt for ~60s |
| `TAKEN` / `SKIPPED` | User taps **Undo** within the ~60s window | `PENDING` | Clear `completedAt`; cancel the Undo prompt and its timeout; re-arm at the retained `lastNotifiedAt + repeatIntervalMinutes` (no immediate re-alert) |
| `PENDING` | User taps **Snooze**      | `PENDING` | Set `snoozedUntil`; cancel the ring service; re-arm one-shot alarm; update notif   |
| `PENDING` | User dismisses notif      | `PENDING` | Treat as still pending; keep looping until checked or stopped (do not auto-complete). On the foreground-service path the notification is `setOngoing` while the ring runs and while a future re-arm exists; once the ring ends with no future alarm (a one-shot To Do, or the final repeat) the ongoing flag is cleared so the user can dismiss it. |
| `PENDING` | Stop condition reached (quiet hours / max cap / end of day) | `PENDING` | Cancel/suppress pending repeats; no wake; surface in next daily review |
| `PENDING` | Daily rollover (read)     | `EXPIRED` | Only for a past `occurrenceDate` never acted on. Derived lazily at read time; the idempotent stale-row sweep (or a suppressed alarm fire) may persist the `EXPIRED` write when the app next runs. No scheduled job. |
| `TAKEN`   | any                       | `TAKEN`   | Terminal; no alarm, no re-arm                             |
| `SKIPPED` | any                       | `SKIPPED` | Terminal; no alarm, no re-arm                             |
| `EXPIRED` | any                       | `EXPIRED` | Terminal                                                  |

Rules:

- Re-arm only while `PENDING`. Terminal states cancel the alarm and notification.
- Daily rollover is **derived lazily**: `today = LocalDate.now(zone)` at read time. Tomorrow has
  no completion row, which is what makes "reset" free — no midnight job, no midnight write. A
  past-day unacted row is surfaced as `EXPIRED` by the lazy read model; the idempotent stale-row
  sweep (or a suppressed alarm fire) may persist that `EXPIRED` write when the app next runs, but
  nothing is scheduled at midnight.
- One-shot occurrences never recur and never re-arm after terminal.
- An explicit **Snooze** is bounded by the same end-of-day cut-off and `maxRepeats` cap as any
  other re-arm. Once either is reached the snooze is refused (no alarm, no confirmation); the
  occurrence stays `PENDING` and surfaces in the next daily review.
- **Undo:** Taken and Skip are immediately reversible for ~60 s through a low-importance
  "Done — Undo" notification (and an in-app Snackbar when the action happens in-app; the Snackbar
  stays for the same ~60 s window, not a fixed short duration). Undo clears `completedAt` (and any
  `snoozedUntil`), returns the occurrence to `PENDING`, and re-arms it at the retained
  `lastNotifiedAt + repeatIntervalMinutes` (no immediate re-alert). Undo is refused outside the
  window and for `EXPIRED` rows. The prompt is a single shared slot owned by the most recent
  completion: a new completion replaces the prompt and cancels the previous occurrence's timeout,
  and a timeout only clears the prompt while that occurrence still owns it. A refused Undo clears
  the stale prompt and reports "Undo window expired".
- **Skip confirmation:** Skip is never a single tap; the notification Skip action opens the alert
  screen, which requires an explicit confirmation before committing.
- **"Done" for a daily occurrence means `TAKEN` only.** `SKIPPED` and `EXPIRED` are terminal
  (addressed) but are not done: a skipped dose is an explicit user action and must stay
  distinguishable from a taken one. Both the Today check-in card and the daily-review summary
  therefore count `TAKEN` as done and every other status (`PENDING`, `SKIPPED`, `EXPIRED`) as
  not-done / "pending"; the two surfaces must agree. Both count only occurrences of tasks still
  shown on the check-in card — active (`archived = 0`) `DAILY` tasks — so an archived task or a
  Daily→To Do switch never changes the summary. (This definition is about daily dose counts; the
  To Do checklist is "done" when its occurrence is terminal, as before.)

---

## Scheduling contract

- **Source of truth:** the Room DB. Scheduling is a pure function of persisted state.
- **One one-shot alarm per occurrence:** each pending occurrence is armed with its own
  `AlarmManager` alarm; when an alarm fires, update state and re-arm. There is no single global
  alarm and no repeating alarm — "one alarm per occurrence" is the intended design, not a
  contradiction with the one-shot rule.
- **Repeat cadence:** the re-arm step uses the task's `repeatIntervalMinutes` (default **120**,
  presets 15 / 30 / 60 / 120 or custom) — never a hardcoded cadence.
- **Stop conditions:** stop re-arming (and cancel/suppress the notification) at the first of: the
  item is checked (Taken / Skip), quiet hours begin, `maxRepeats` is reached, or end of day
  (`repeatStopTime`). An item still pending when quiet hours begin is not woken for again; it is
  carried into the next daily review.
- **Doze:** exact/inexact alarm selection is unchanged, and at the default 2h cadence Doze
  deferral is a non-issue.
- **Never** `setRepeating` / `setInexactRepeating` (repeating alarms are inexact under Doze and
  drift badly).
- **Exactness:** call `setAlarmClock(...)` when `canScheduleExactAlarms()` is true; if it is
  unavailable, fall back to `setExactAndAllowWhileIdle(...)`, and otherwise to
  `setAndAllowWhileIdle(...)` — still Doze-safe, may drift. The inexact fallback is a degraded
  mode, not a failure. On **API < 31** exact alarms are always allowed and
  `canScheduleExactAlarms()` does not exist: treat exactness as available and use the exact form
  directly.
- **Alert delivery:** when exact alarms are available and the FGS channel is not blocked, the fire
  starts a bounded foreground service that rings the alarm stream (~2 minutes), vibrates, and
  posts a persistent notification with an optional full-screen intent. If exactness is denied, the
  service cannot start, the channel is blocked, or `startForeground` throws (e.g. the FGS type is
  not allowed on that OS build), the app degrades to a notification-only alert instead of crashing.
- **Exact-alarm permission:** request `SCHEDULE_EXACT_ALARM` once, in context, at first reminder
  creation, with a plain rationale. Show its status in Settings. Never block the app on it.
  `ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` fires only on **grant**; revocation has no
  reliable broadcast. Revocation is detected on the next app start/resume or daily review (a blind
  window of up to ~24h), which re-arms with the inexact fallback and rebuilds a disarmed chain.
  Settings always shows the honest "not allowed — may be delayed" state with a path to re-grant.
- **Do not** request `USE_EXACT_ALARM` (Play policy restriction).
- A bounded foreground service may ring for at most ~2 minutes per fire (never indefinitely), and
  only while the occurrence is `PENDING` and exact alarms are available. **No** polling and **no**
  held wake locks. WorkManager is a backstop and housekeeping only — never the thing that wakes
  the user at reminder time.
- **Clock/timezone:** store schedule as local wall-clock and occurrence as absolute epoch via
  `java.time`, so DST is handled correctly.

---

## Notification behavior

Two channels, two concerns — never mixed.

### Reminder channel (high importance)

- Channel id `reminders_alarm`, `IMPORTANCE_HIGH`, with a bundled ~5 second alarm tone (raw
  resource) set as the channel sound and `AudioAttributes` `USAGE_ALARM` /
  `CONTENT_TYPE_SONIFICATION`. This is the **degraded / notification-only** path: the tone plays
  once and stops when the ~5s audio ends. Sound only; no TTS / spoken voice.
- **Foreground-service channel** `reminders_alarm_fgs`, `IMPORTANCE_HIGH`, `setSound(null)`: the
  service owns the ringtone, so the persistent (`setOngoing(true)`) notification is silent. The
  ringtone plays on the alarm stream for at most ~2 minutes, then only the audio stops and the
  notification stays posted. If a future re-arm exists (a repeating daily dose) it stays `ongoing`
  until acknowledged; a one-shot To Do with no future alarm has its ongoing flag cleared so it can
  be dismissed.
- **Undo channel** `reminders_undo`, `IMPORTANCE_LOW`, silent: the short "Done — Undo" prompt
  after Taken/Skip, on its own fixed notification ID so the ring-service notification's removal
  cannot clobber it.
- **Heads-up** eligible (`IMPORTANCE_HIGH` + notification `PRIORITY_HIGH`, `CATEGORY_REMINDER`).
  The notification stays posted until the user acts (Taken / Skip / Snooze) or it is replaced or
  cancelled; dismissing it is not completion.
- **Full-screen intent:** the alert notification carries a full-screen intent to an alert screen
  (`setShowWhenLocked` / `setTurnScreenOn`) showing Taken / Skip / Snooze. On API 34+ it is only
  attached when `NotificationManager.canUseFullScreenIntent()` is true; otherwise the alert
  degrades to a normal heads-up.
- Actions: **Taken**, **Skip**, **Snooze**. Skip is an explicit confirmation (the action opens the
  alert screen); Taken/Skip post the Undo prompt for ~60 seconds.
- Upgrade path: channel sound is immutable once created, so the pre-alarm `reminders` channel is
  deleted on start and the new `reminders_alarm` id carries the sound. The daily-review channel is
  untouched.
- **Deterministic notification ID derived from `occurrenceId`.** Repeat nags update/replace the
  same notification rather than stacking, and each repeat re-alerts with the same ~5s sound.
- Daily recurring tasks: `REPEAT_UNTIL_DONE` re-posts at `repeatIntervalMinutes` (default 120)
  until acknowledged or stopped. Repeat nags reuse the same stable notification ID.
- To Do one-shot tasks: `ON_DUE` posts once. **Never** enters the repeat loop.
- When quiet hours begin, cancel/suppress pending repeats for still-pending items; do not wake the
  user. Surface any unfulfilled item in the next daily review.
- Dismiss is handled gracefully: treat as still `PENDING`, keep looping until checked or stopped.
  Dismiss is not completion.

### Daily review channel (default/low importance)

- One `PeriodicWorkRequest` (24h; inexact/flex is fine).
- Fixed notification ID.
- Anti-double-notify: separate channel from Reminder, stable IDs, and different trigger logic.

### Action handling

- A **manifest-declared** `BroadcastReceiver` receives Taken / Skip / Snooze.
- The receiver writes status to Room, then cancels the alarm and notification.
- Compose observes a Room `Flow`; the UI updates without the receiver touching it.
- Room is always the source of truth; the notification is a projection.

---

## Permissions

| Permission                              | When                         | If denied                                                             |
| --------------------------------------- | ---------------------------- | --------------------------------------------------------------------- |
| `POST_NOTIFICATIONS` (Android 13+)      | Runtime, in context          | No notifications; app remains fully usable (checklist still works).   |
| `SCHEDULE_EXACT_ALARM` (Android 12+, denied by default on 14+) | Request once at first reminder creation | Degrade to a notification-only alert and `setAndAllowWhileIdle`; alarms may drift. Never block. |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SPECIAL_USE` | Manifest | The bounded ring service cannot start; fall back to notification-only. |
| `VIBRATE`                               | Manifest                     | No vibration alongside the ring; the tone still plays.                |
| `USE_FULL_SCREEN_INTENT`                | Manifest (special access on 34+) | No lock-screen takeover; the alert stays a heads-up. Settings shows the status with a route to grant it on 34+. |
| `RECEIVE_BOOT_COMPLETED`                | Manifest                     | Alarms are not restored on reboot until the app is opened.            |
| Battery-optimization exemption          | Offer, don't force           | Reminders may be delayed under aggressive OEM Doze; app still works.  |

Notes:

- Do **not** use `USE_EXACT_ALARM`.
- Battery-optimization exemption is an offer with a rationale, not a gate.
- **App notifications vs the reminder channel are distinct statuses.** Settings and the Home health
  card read `NotificationManagerCompat.areNotificationsEnabled()` (+ `POST_NOTIFICATIONS` on 33+)
  for the app-level row, and the `reminders_alarm` channel importance for the channel row; a
  disabled channel is never misreported as "notifications not granted". The silent
  foreground-service channel (`reminders_alarm_fgs`) is surfaced as its own row with its own route.
  Both routes use `Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS` with
  `EXTRA_APP_PACKAGE`/`EXTRA_CHANNEL_ID`, falling back to the app's notification settings when the
  channel screen is unavailable.
- **Reminder health card (Home):** an ordered list of issues by severity, each with a one-tap route
  to the exact system screen — app notifications → app notification settings (or the 33+ runtime
  request); reminder channel / ringing-reminders channel → channel settings; exact alarms (31+) →
  exact-alarm settings; full-screen intent (34+) → the FSI special-access screen; battery → battery
  settings. Two **warning-level, non-blocking** rows (ringer silent/vibrate, alarm volume 0) are
  informational and route best-effort to the system sound settings. The card shows progress
  ("X of Y set up") and is deferred with **"Remind me later"**, which re-surfaces after ~3 days, or
  sooner when a previously-granted blocker is found missing again or after a reboot / app update;
  automatic re-surfacing stops after a small cap unless a new blocker appears.
- **Test alert:** a "Test alert" action on the health card and in Settings posts a clearly-labelled
  notification on the real reminder channel (same ~5 s tone + vibration) using its own fixed
  negative notification id. It writes nothing to Room, creates no occurrence, and cannot interfere
  with the Undo prompt; when notifications are blocked it reports that instead of failing silently.
- On **API < 34** full-screen-intent access is implicit; Settings shows it as "Not required" with
  no action. On **API 34+** Settings reads `NotificationManager.canUseFullScreenIntent()` and, when
  not granted, routes to `Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT`, falling back to the
  app's notification settings if that screen is unavailable.
- On **API < 33** `POST_NOTIFICATIONS` is implicitly granted; the app-level status comes from
  `NotificationManagerCompat.areNotificationsEnabled()` and the runtime permission is never
  requested. On **API < 31** `SCHEDULE_EXACT_ALARM` does not exist and exact alarms are always
  allowed; `Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM` is never launched and the exact-alarm
  onboarding prompt is hidden.

---

## Daily review

- **One** `PeriodicWorkRequest`, 24h interval. Inexact/flex timing is acceptable.
- Own notification channel; fixed notification ID.
- Responsibilities:
  1. A check-in prompt listing today's daily occurrences plus open To Do items, so the user can
     check off what actually got done.
  2. Its notification body carries a summary line (`TAKEN` done vs. every other status pending,
     matching the Today check-in card).
  3. An **idempotent** overdue sweep (safe to run more than once).
  4. May mention items that rolled over from the previous day or were left unfulfilled when quiet
     hours began, so nothing is silently dropped.
- **Skip posting** if the user already opened the app / reviewed today.
- Separate channel + stable IDs prevent double-notification with the repeat chain.

---

## UI

- Single Activity, Jetpack Compose, Material 3.
- One scrolling **Home**:
  - **Today** — check-in card + daily checklist.
  - **To Do** — due / soft-due items pinned first, then undated items.
- Under the check-in card, a compact **"Next: \<task\> at \<locale time\>"** line with the remaining count for
  today. When a prior local day still has unresolved daily doses, a forgiving **"N missed"** chip
  toggles a small "From earlier" section listing them (reusing the same joined occurrence query);
  the wording never shames.
- Add bottom navigation only when the app outgrows a single scroll.
- The daily-review notification deep-links to Home with the check-in card expanded (a reminder's
  own body instead deep-links to its editor so it can be rescheduled). There is no separate Review
  destination.
- The UI always resolves the relevant occurrence: today's for daily tasks, the open one for To Do.

---

## Low-resource rules

**Do**

- Use one one-shot alarm per occurrence, re-armed on fire using the task's
  `repeatIntervalMinutes` (default 2h) — not a hardcoded cadence.
- Use `setAlarmClock` / `setExactAndAllowWhileIdle` / `setAndAllowWhileIdle` (Doze-safe).
- Lazy local-midnight boundary via `LocalDate.now(zone)` at read time.
- Let Room be the source of truth; drive UI with `Flow`.
- Use deterministic notification IDs from `occurrenceId`.
- Use WorkManager only as a backstop / for the daily review.

**Don't**

- Don't use `setRepeating` / `setInexactRepeating`.
- Don't run a polling loop or hold wake locks. The only foreground service is the bounded
  (~2 minute) ring, and only while an occurrence is `PENDING` and exact alarms are available.
- Don't use WorkManager to wake at reminder time.
- Don't schedule a midnight job. Derive the day lazily; a past-day row's `EXPIRED` status is
  persisted only when the app next runs (stale-row sweep / suppressed fire).
- Don't stack notifications for repeat nags.
- Don't hardcode a fixed repeat cadence; read `repeatIntervalMinutes` from the task.
- Don't put completion state on `Task`.
- Don't encode "no due date" as a sentinel.
- Don't use `USE_EXACT_ALARM`.
- Don't block the app on any permission.

---

## UI / UX Design

Concrete UI direction. Borrows **interaction patterns and layout ideas** from the best-rated apps;
see the licensing note — no copied code or assets.

### Design principles

- Calm and lightweight; no ads, upsell, or "rate us" chrome anywhere.
- One-glance checklist; the user should see what is due today without scrolling or drilling in.
- Minimal taps: complete a dose from the checklist row or straight from the notification.
- Calm by default: the repeat interval defaults to **2h**; the intensity control lets
  time-critical items opt down to 15 / 30 / 60 minutes, but nothing is pushed on the user.
- Material 3, dynamic color (Monet) with a restrained palette; generous touch targets.
- Status is never conveyed by color alone.

### Navigation

- Single Activity, one scrolling **Home**. Add bottom navigation only when Home outgrows one
  scroll.
- Home sections, top to bottom:
  1. **Today check-in card** — done / pending counts (done = `TAKEN` only; see the occurrence
     state machine rules), tap to expand into today's items.
  2. **Today's daily checklist** — recurring items for the current local day.
  3. **To Do** — due / soft-due pinned first, then undated.
- Optional History destination later; no separate Review destination (review deep-links to Home
  with the check-in card expanded).

### Borrowed patterns (source named)

- **Loop Habit Tracker:** calm checklist rows with a large, satisfying tap target and a clear done
  state; a forgiving "consistency" indicator instead of shaming streaks; today-only focus.
- **Round Health:** the **dose window** as a subtle progress / window indicator on each daily item
  (window start → middle → end), so a late-but-within-window check reads as "on time".
- **MedTimer:** a clean per-item schedule list showing next dose / interval, and a clear "all done"
  state.
- **Medisafe / Samsung:** the canonical lock-screen action triple, and for a daily item an "up next"
  / "overdue" status label.

### Component inventory

- Today card (counts, expand/collapse).
- Checklist row: icon · name · next-time · window indicator · checkbox.
- To Do row: title · soft-due chip · checkbox.
- FAB to add.
- Add/edit sheet: **one local time per daily reminder** (multiple times are modeled as multiple
  reminders, not as a list on one task), repeat-interval chips (15 / 30 / 60 / 120 min / custom;
  default 2h), a quiet-hours window (default 22:00–07:00), and an optional max-repeat cap.
- Editor **Back/Cancel** discards the unsaved draft (reopening reloads from the database); an
  in-progress draft is preserved across configuration changes such as rotation.
- Permission / reminder-health card: ordered issue rows with one-tap routes, progress text,
  "Test alert", and "Remind me later".
- Settings list: app notifications, reminder channel, ringing-reminders channel, exact alarms,
  full-screen notifications, battery, a Test alert action, and a sound warning when relevant.
- Empty states.
- Settings list.

### Notification-as-UI

- High-importance alert: a bounded foreground-service ring (~2 minutes max, alarm stream +
  vibration) with a full-screen intent when available, or a ~5 second tone on the degraded
  notification-only path. The ring stops at the cap while the persistent notification stays.
- Actions Taken / Skip / Snooze; Skip is confirmed, and Taken/Skip offer a ~60 second Undo (also
  surfaced as an in-app Snackbar when the action happens in-app).
- One notification per occurrence; deterministic stable IDs derived from `occurrenceId`. The
  notification persists until the occurrence is acknowledged, then is replaced by the Undo prompt
  and cancelled when the window closes.
- Tapping a reminder's body deep-links to the editor for that task (to reschedule); the
  daily-review notification instead deep-links to Home with the check-in card expanded.

### States & edge cases

- Empty ("nothing scheduled").
- All-done.
- Overdue.
- Permission-denied banner.
- OEM health-check incomplete.

### Accessibility

- TalkBack labels on every actionable element and meaningful icon.
- Minimum 48dp touch targets.
- Sufficient contrast; support dynamic type.
- No color-only status encoding.

### Localization & formatting

- The app ships **English** (default, `values/strings.xml`) and **Polish**
  (`values-pl/strings.xml`). Polish is the primary user language (usage location: Poland). Every
  translatable string and plural is mirrored 1:1; `LocalizationResourcesTest` enforces key parity,
  identical `%n$` format specifiers, and full Polish `one`/`few`/`many`/`other` coverage for the
  four plurals. `app_name` is a brand label and is marked `translatable="false"`.
- Times and dates are formatted from the device locale, never a hardcoded `HH:mm` /
  `yyyy-MM-dd HH:mm` pattern: times use `DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)`
  (Polish → 24 h, e.g. `14:30`); dates use `ofLocalizedDate(FormatStyle.MEDIUM)` and
  `ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)` (Polish → `11 wrz 2026`,
  `11 wrz 2026, 14:30`). This is presentation only — the stored wall-clock/epoch values and all
  timezone logic are unchanged.

### Licensing note

We reuse interaction patterns and layout ideas only, not copied code or assets. Loop Habit Tracker
and MedTimer are open source under GPLv3 (both). Copying their code into this app would make it a
derivative work subject to GPLv3. We deliberately borrow patterns only and implement
independently.

---

## Phased build plan

1. **Scaffold + Room + checklist CRUD** — Gradle project, Task/Occurrence entities + DAOs,
   Compose Home with Today and To Do sections, add/edit/complete.
2. **Notifications + action receivers + UI sync** — channels, Taken / Skip / Snooze receiver,
   Room `Flow` UI sync, deterministic IDs.
3. **Scheduling core** — one-shot chain, repeat-until-ack, boot/timezone/date receivers,
   exact-alarm flow with inexact fallback.
4. **Robustness / polish + tests** — DST edge cases, daily review, idempotent overdue sweep,
   settings/permission status, unit tests.

---

## Confirmed identifiers

| Item                                | Value                                        | Status    |
| ----------------------------------- | -------------------------------------------- | --------- |
| App label                           | `legacy` = `Reminders – A70`; `modern` = `Reminders – Pixel` | Confirmed |
| Namespace / `R` class               | `com.kimi.reminderapp`                       | Confirmed |
| `applicationId`                     | `legacy` = `com.kimi.reminderapp`; `modern` = `com.kimi.reminderapp.modern` | Confirmed |
| `minSdk`                            | `legacy` = 30; `modern` = 34                 | Confirmed |
| `compileSdk`                        | 36                                           | Confirmed |
| `targetSdk`                         | 36                                           | Confirmed |
| Distribution                        | Private / sideload now; Play later           | Confirmed |
| Test command                        | `./gradlew test`; per variant `testLegacyDebugUnitTest` / `testModernDebugUnitTest` | Confirmed |

Two product flavors on the `device` dimension ship one codebase as an Android 11 / API 30 build
for the Samsung Galaxy A70 (`legacy`) and an Android 14+ / API 34 build for modern phones such as
the Pixel 10 Pro (`modern`). `namespace` stays `com.kimi.reminderapp`, so the shared source and `R`
class are unchanged; only `applicationId`, `minSdk`, label and `versionNameSuffix` differ per
flavor. The existing runtime `Build.VERSION.SDK_INT` gates are kept so both flavors stay correct if
installed on a newer OS.

| Variant  | `applicationId`             | `minSdk` | Label                  | Debug APK                                                       |
| -------- | --------------------------- | -------- | ---------------------- | --------------------------------------------------------------- |
| `legacy` | `com.kimi.reminderapp`      | 30       | `Reminders – A70`      | `app/build/outputs/apk/legacy/debug/app-legacy-debug.apk`       |
| `modern` | `com.kimi.reminderapp.modern` | 34     | `Reminders – Pixel`    | `app/build/outputs/apk/modern/debug/app-modern-debug.apk`       |

`./gradlew assembleDebug` builds both; `assembleLegacyDebug` / `assembleModernDebug` build one.

> **`minSdk` note:** `legacy` stays at 30 for the Android 11 / API 30 Samsung Galaxy A70;
> `modern` is 34. API-level gates (exact-alarm onboarding and `SCHEDULE_EXACT_ALARM` below 31;
> runtime `POST_NOTIFICATIONS` below 33; full-screen-intent special access on 34+) remain runtime
> `Build.VERSION.SDK_INT` checks. Per-flavor unit tests target the variant-appropriate SDKs
> (`legacy` 30/36, `modern` 34/36) via
> `app/src/testLegacy|testModern/resources/robolectric.properties`.

---

## Open questions

- Snooze duration default (proposed: 30 minutes, configurable later).
- ~~Localization / date-format scope for v1.~~ **Resolved (2026-09-13):** English + Polish
  resources with locale-aware date/time formatting (see "Localization & formatting").

---

## Competitive Analysis & Improvement Backlog

### Competitor comparison

| App | Platform | Scheduling & reliability | Notification UX | Model / notes |
| --- | --- | --- | --- | --- |
| Medisafe | Android/iOS | Exact alarms (`SCHEDULE_EXACT_ALARM` + `USE_EXACT_ALARM`), boot receiver, wakelock; cloud-synced | Take / Skip / Snooze / Reschedule; repeat-until-ack capped by a user-set max | Freemium + ads + subscription; backlash over paywalling >2 meds outside the US; bloat/upsell, privacy concerns |
| MyTherapy | Android/iOS | Full-screen reminders; cloud sync (EU/GDPR) | Full-screen; 30-min snooze reported broken by some | Free unlimited, now ad-supported; "rate us" popups |
| MedTimer | Android (open source) | AlarmManager exact alarms, `RECEIVE_BOOT_COMPLETED`, foreground service, wake lock; fully offline Room | Confirm / dismiss / snooze; alarm-type notifications pierce silent mode | Free, no ads, no account; CSV/JSON export; flexible intervals / taper / weekend; less polished. Best offline-first reference |
| Round Health | iOS only | "Reminder windows" (nudge at start/middle/end, up to ~3h); a dose taken inside the window counts as on-time | Forgiving-window UX | Free, no IAP; best-in-class window UX |
| Pill Reminder & Med Tracker (Aida) | Android | Local exact notifications; auto-snooze up to 6x | Taken / Missed / Snooze on the lock screen | Free 3 meds then one-time IAP; reviews cite erratic, quiet alarm, no sync/migration |
| Samsung Health Medications | Android | Account-synced; snooze every 15 min then demotes to the notification shade | Gentle → strong priority | Built-in; "works a few days then stops", Watch bugs, account lock-in |
| Task apps (Google Tasks, Todoist, TickTick, Microsoft To Do, Habitica) | Android/iOS | Reminders are a bolt-on; sync / data-loss complaints; battery optimization kills reminders | Varies; Todoist paywalls reminders | Account / cloud lock-in |
| Loop Habit Tracker | Android (open source, GPLv3) | Fully offline, no account; notification persists until interacted | Persistent notification | Free, no ads; CSV/SQLite export; praised for meds adherence; utilitarian UI, no cross-device sync by default |
| Mango Health | — | — | — | Discontinued (removed from Play 2022) |

### Cross-cutting findings

- Reliability is the #1 complaint and it is structural, not one app's bug: Doze / App Standby
  defer alarms, and OEM battery managers (Huawei, Xiaomi, OnePlus, Samsung, Meizu, Asus) are the
  biggest factor. OnePlus reverts exemptions after OTAs; Samsung Sleeping Apps kills after ~3 days.
- Since Android 12, Habitica's developer publicly called battery optimization "a constant
  battle… sometimes 30 minutes off", and reverted `setAlarmClock` because the alarm icon annoyed
  users.
- Repeating alarms are inexact since API 19; `setExactAndAllowWhileIdle()` is the working
  primitive; `setAlarmClock()` is powerful but heavy-handed.
- Android 14 restricts full-screen intents (`USE_FULL_SCREEN_INTENT` is now special-access,
  default only for calling/alarm apps). Full-screen takeover is disliked (MyTherapy, Samsung
  "strong" alerts).
- Canonical lock-screen action set is Taken · Snooze · Skip. Repeat-until-ack is loved when
  intensity is user-controlled, hated as forced full-screen. One study reported ~26.7%
  "dismissed and forgot" and ~26.7% "too many notifications / fatigue".
- Ads / upsell / "rate us" notifications are a top uninstall reason.
- Simplicity beats feature bloat (Medisafe/MyTherapy called "bloated"; Loop/Round praised for
  doing one thing cleanly).
- Offline / no-account is the fastest-growing differentiator, but pure-local has a cost (no
  cross-device sync) — so local-first + optional user-controlled export.
- Data portability / migration is a recurring pain and a switching wedge.

### Improvement backlog

**Reliability**

1. One exact alarm per occurrence via `setAlarmClock()` (falling back to
   `setExactAndAllowWhileIdle()`); never repeating alarms.
2. Gate `SCHEDULE_EXACT_ALARM` correctly: check `canScheduleExactAlarms()`, handle the
   permission-revocation broadcast + reschedule, boot / timezone / time-change reschedule, and an
   inexact fallback with an honest "may be delayed" indicator. No `USE_EXACT_ALARM`.
3. First-run + persistent "Reminder Health Check": the Home health card and Settings show an
   ordered list of delivery issues (app notifications, reminder channel, ringing-reminders channel,
   exact alarms, full-screen intent, battery) with a one-tap route to the exact system screen, plus
   informational ringer/alarm-volume warnings. "Test alert" plays the real tone on demand and
   "Remind me later" time-boxes the card. OEM autostart / Recents-lock walkthrough is not present.
4. **Decided (implemented):** the alert takes over the lock screen with a full-screen intent when
   the platform allows it (`canUseFullScreenIntent()`), and degrades to a high-importance heads-up
   otherwise. A per-item "critical" opt-in remains a possible refinement.
5. Optional external fallback channel (SMS/Telegram/email) for critical doses — validate demand
   first.
6. Be transparent that no Android reminder is 100% reliable on aggressive OEMs; give controls
   instead of overpromising.

**Notification UX**

7. **Decided (implemented):** lock-screen actions Taken · Snooze · Skip, completable without
   opening the app; tapping the notification body opens the editor to reschedule. Undo is
   implemented (~60 s) and Skip is confirmed.
8. "Repeat until acknowledged" as an explicit intensity setting (Gentle / Persistent / Alarm) with
   caps (max N or end-of-window); default Gentle for the checklist side, Persistent for meds.
9. Never send ads / upsell / rate-us notifications.
10. Plain-language snooze presets (10/15/30/60 + custom) and a dose window: a dose taken inside the
    window counts as on-time; remind at start / mid / end.
11. One user-toggleable evening "missed today" digest.

**Feature gaps to exploit**

12. Offline-first, on-device, no account by default; optional encrypted backup/export.
13. No ads, no paywalled core; prefer one-time unlock over subscription.
14. The single-model bet (daily recurring checklist + weekly To Do backlog) is underserved; keep
    it tight.
15. First-class data portability: JSON/CSV export + import, PDF/print for clinicians, ideally an
    importer from other apps.
16. Privacy mode: hide names on the lock screen / optional nicknames, biometric app lock.
17. Widgets (+ later Wear OS bridge).

**Pitfalls to avoid**

18. Don't become a wellness super-app; keep the core primary.
19. Don't bait-and-switch monetization.
20. Don't require an account/server to schedule; but don't be local-only with no export.
21. Don't use shame / streak-reset mechanics; use a forgiving consistency score.
22. Don't trust one scheduling mechanism; reschedule on boot / timezone / app update (OTAs silently
    revert exemptions).

### Sources

- https://developer.android.com/develop/background-work/services/alarms
- https://dontkillmyapp.com/
- https://developer.android.com/about/versions/14/behavior-changes-14
- https://github.com/HabitRPG/habitica-android/issues/2091
- https://github.com/Futsch1/medTimer
- https://play.google.com/store/apps/details?id=org.isoron.uhabits
- https://play.google.com/store/apps/details?id=com.medisafe.android.client
- https://apps.apple.com/ph/app/round-health/id1059591124
