# polishLessonApp — Device Test Plan

> Build type to test: **release** (the shipping artifact; exercises R8). Keep the debug APKs only for diagnosing failures with `logcat`/a debugger.

## Which build on which device

| Device | APK | Why |
|---|---|---|
| **A70** | `app/build/outputs/apk/legacy/release/app-legacy-release.apk` | `legacy` flavor, minSdk 30 (A70 is API 30) |
| **Pixel** | `app/build/outputs/apk/modern/release/app-modern-release.apk` | `modern` flavor, minSdk 34 |

- The two flavors have **different applicationIds** (`…englishlessonapp` vs `…englishlessonapp.modern`), so they can coexist on one device.
- **Debug and release of the same flavor share an applicationId but are signed differently** — uninstall the debug build first or `adb install` fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`.

```
adb uninstall com.kimi.englishlessonapp         # legacy (A70)
adb uninstall com.kimi.englishlessonapp.modern  # modern (Pixel)
adb install -r <apk>
```

## Setup before testing
- [ ] Install the correct release APK on each device.
- [ ] Set the daily reminder a couple of minutes ahead and grant `POST_NOTIFICATIONS`.
- [ ] Disable battery optimization for the app (so Doze timing is a fair test).

## 1. First run / offline
- [ ] Clean install → cold start shows onboarding; **Learner** is the default role; no crash.
- [ ] Bundled `core` pack installs and lessons are visible.
- [ ] Enable **airplane mode** → everything still works (app must be fully offline).

## 2. Reader
- [ ] Open lsn1 + lsn2 → Polish diacritics render correctly (ą ć ę ł ń ó ś ź ż).
- [ ] Learner role: teacher notes / circle answer keys hidden; switch to Teacher in Settings → they appear.
- [ ] Screen stays on while reading; reduce-motion is honored.
- [ ] At the last section the sticky **Mark done** bar is fully tappable with **both** 3-button and
  gesture navigation (the button is never covered by the system navigation bar), and — when a
  fill-in-the-blank field has focused the soft keyboard — the bar is not covered by the IME.

## 3. TTS (device-only)
- [ ] Play buttons produce actual Polish audio (not silence/English); slow toggle works; dialogue shadowing works.
- [ ] With no Polish voice installed → the TTS notice appears and routes to voice settings.

### Installing an offline Polish voice

The app requires a voice with `locale == pl` **and** `isNetworkConnectionRequired == false` (see `tts/PolishVoiceSelector.kt`). Merely selecting Polish is not enough — a network-based voice is rejected by design and the app shows "No offline Polish voice is installed…" and stays silent.

**A70 (Android 11 / One UI 3.1)**
1. Settings → General management → Language and input → Text-to-speech → **Preferred engine** → "Speech Services by Google" (Samsung's engine often has no Polish; install/enable it from Play if missing).
2. Tap the engine's **gear** → **Install voice data** → **Polish** → download (needs network once; afterwards it is offline/on-device).
3. Reopen the app so it re-queries voices, then retest the play buttons.

**Pixel (`modern` flavor)**
1. Settings → System → Languages & input → Text-to-speech output → engine "Speech Services by Google" → gear → **Install voice data** → **Polish** → download.
2. Reopen the app and retest.

- The app's TTS notice has a button that deep-links to `com.android.settings.TTS_SETTINGS` — use it to jump to the right page.
- "Listen to an example" in system TTS settings uses the *selected* language, so it does not prove Polish works — verify from the app's lesson play button.
- No code fix is pending for TTS; this is device setup only. Allowing network voices would require `INTERNET`, which this app intentionally does not request.

## 4. Review
- [ ] Cold-start straight into Review as Learner → uses the **saved caps**, not defaults (S1 fix).
- [ ] Reveal works; grade row (Again/Hard/Good/Easy) shows interval labels.
- [ ] Undo works.
- [ ] Colorblind rendering: grade shown by color **and** glyph **and** label.
- [ ] Grade row is disabled while a grade is in flight (flake fix — should be reliable).

## 5. Settings
- [ ] Pack shows the manifest **title**, not the raw `packId` (N8).
- [ ] **Uninstall is absent for the bundled `core` pack** (S3).
- [ ] New/review-cap steppers, role switch, and throttle status all render.

## 6. Import / export + rotation (S2)
- [ ] Export progress over USB; import works via SAF; no ANR/jank while the dialog is open.
- [ ] Import a **partial** progress file, then **rotate while the import dialog is open** → after **Override**, local role/onboarding prefs are preserved.

## 7. Notifications (device-only)
- [ ] Reminder fires at the set time.
- [ ] It posts and self-reschedules for the next day (one-shot reschedule).

## 8. Release-specific (R8)
- [ ] Walk every screen, grade a card, import/export, trigger a reminder → watch `logcat` for `ClassNotFoundException` / `NoSuchMethodError` (R8 keep-rule regressions only surface in release).

## 9. Interactive fill-in-the-blank (new)
- [ ] Tap a `___` in Practice → the field focuses and the keyboard opens; type the word, then **Check** (or IME **Done**) → ✓ correct / ≈ close (shows the correct spelling) / ✗ wrong (reveals the answer).
- [ ] For lsn1 #5, type `Ile to kosztuje` **without** the `?` → counts as **correct** (punctuation ignored).
- [ ] Multi-blank item (lsn2 #7) → IME **Next** moves to the next blank; the last uses **Done**.
- [ ] Scroll the Practice section away and back, and rotate the device → typed answers and results persist.
- [ ] Press Check with one blank still empty → that blank stays neutral (no red, no reveal).
- [ ] Learner sees no answer before attempting; Teacher still sees the key.
- [ ] TalkBack: each blank announces its label and state, and reads back what you typed.

## How to report a failure
Record the **device + APK**, exact steps, expected vs actual, and a `logcat` snippet if it is a crash/exception.
