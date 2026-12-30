# Plain Launcher 4.0: test report

30 December 2026. Tested on virtual phones running Android 8, 10, 12, 13 and 14. The full checklist ran on Android 14; the others got a shorter core test.

**Result: ready to try on a real phone.** No crashes. Five bugs found and fixed. Real phones are **not tested**.

## 1. Tests passed

The 79 checks in this table ran on Android 14, mostly on the original 4.0 build. Those marked * were repeated after fixes 1 to 4. After fix 5, the core test in section 6 ran on all five versions, and upgrades and theme switching were repeated on Android 14. Speed, memory and idle figures were measured before fix 5, which only affects switching to or from the Wallpaper theme.

| Area | What was run |
|---|---|
| Battery indicator | 7%, 63%, 100% and charging all match the phone |
| Clock | 12-hour, 24-hour, follows the phone's setting live, small size, tap opens alarms* |
| Gestures | Swipe left, swipe right, swipe up*, swipe down for notifications* |
| Icons | Own one-colour icon, normal icon, old-style icon, no icon, emoji name, very long name, Change icon* |
| Icon sizes | Small, medium, large |
| Themes | Black*, dark grey*, light*, wallpaper*, and 12 theme changes in a row |
| Animations | Icon press and app opening (seen in slowed-down screenshots), off switch (22 redraws on, 1 off) |
| Apps | Search*, rename, hide*, unhide, reorder, add, remove, six-app limit* |
| Settings | Note, reset*, and shortcuts to default launcher, wallpaper and phone settings |
| Saved settings | Identical after a full reboot; home apps and order too |
| Upgrades* | From 3.0 and from the first 4.0 build: settings, note and home apps kept |
| Installing apps | Install and uninstall while open and while in the background |
| Large list | 263 entries: searching and scrolling to the end |
| Empty cases* | No home apps, all apps hidden, Enter with no search results |
| Stress | 12 rapid open/close, 30 rapid gestures, 6 restarts, 2,500 random inputs* |
| Launcher switching* | Back and forth with Android's launcher 3 times |
| Rotation | Stays portrait with its layout intact |
| Screens | 6 sizes and densities, from 320×533 dp to 800×1280 dp, plus large system font |

## 2. Tests failed

No test fails on the final build. The original build failed the small-screen check (bugs 1 and 2) and the Wallpaper theme on Android 8 (bug 5).

A few checks first failed because of mistakes in the test scripts, not the app. Each was corrected and rerun, or confirmed from the recorded screen.

## 3. Bugs found and fixed

| # | Problem | Cause | Fix | Confirmed |
|---|---|---|---|---|
| 1 | Search cut off on small screens | Nothing checked whether the home screen fits | Rows shrink first, then the clock, only when space runs out | Yes |
| 2 | Date cut short ("Wednesday, 30 Dece…") | Full date is too wide for narrow screens | Uses "Wed, 30 Dec" when the full date doesn't fit | Yes |
| 3 | Black outline on the charging bolt in dark grey with the clock card off | Outline colour ignored that theme | Uses the theme's background colour | Yes |
| 4 | Resetting before apps had loaded could leave home empty | An empty list was saved as the choice | Nothing is saved until apps are loaded | Found by reading the code; the timing was not reproduced |
| 5 | On Android 8, the Wallpaper theme never appeared, and later changes didn't show until a restart | Android 8 returns the "open a new screen" request to the old screen | The old screen now closes first when that happens | Yes, both directions |

Only `HomeActivity.java` and `ClockView.java` changed. No features or libraries were added.

## 4. Remaining limitations

- A 320×533 dp screen with a long note and app names turned on still overflows.
- The real WhatsApp and Instagram were not tested: the virtual phone has no Play Store. Local test apps with the same kinds of icon were used.
- If an app update renames its launch screen, its home icon disappears until it is added again.
- No work profile apps, landscape mode, widgets, folders or notification dots.
- Swipe down for notifications uses an unofficial Android call that some phones may block.

## 5. Performance

| Measurement | Result |
|---|---|
| 5 minutes on the home screen | 40 ms processor time, 5 redraws |
| 5 minutes in the background | 0 ms (below the 10 ms the test can detect) |
| Memory | 37 MB when fresh, 23 MB after 5 minutes idle |
| Memory with 263 apps and list icons on | 55 MB |
| Cold start | 480–560 ms |
| Return to home | 141–203 ms |
| Clock app opened from its tile | 557–627 ms, mostly the Clock app's own loading |
| Slow frames, scrolling 263 apps | 6% |
| Slow frames, opening the app list | 36% with keyboard, 22% without |
| Memory leaks | None found: old screens are cleared, and memory falls back |
| Services, alarms, jobs, wake locks | None created by Plain |

The slow-frame figure for opening the app list is high. The original 4.0 build scores the same (38% and 20%), so the fixes did not cause it. Virtual phones draw less smoothly than real ones, so check this by eye on a real phone.

Battery drain in percent or mAh can't be measured on a virtual phone.

## 6. Android compatibility

| Version | Result |
|---|---|
| Android 8.0 (API 26) | Passed after fix 5 |
| Android 10 (API 29) | Passed |
| Android 12 (API 31) | Passed |
| Android 13 (API 33) | Passed |
| Android 14 (API 34) | Passed, full checklist |
| Android 9, 11, 15 and newer | **Not tested** |

The core test on each version: install, start as home screen, home apps, swipe up, search and open an app, swipe down for notifications, clock opens alarms, settings, light and wallpaper themes, home note, settings kept after a restart, crash check.

From reading the code only: calls that need Android 10, 11 or 13 are skipped on older versions. Below Android 13, apps without one of Plain's own icons show their first letter.

## 7. Privacy and security

- No internet permission, and no networking, web, analytics or advertising code.
- No network traffic was recorded for Plain during the idle test.
- Three permissions, all used: open notifications, open alarms, ask to uninstall an app.
- Stored on the phone: settings, home apps, renamed and hidden apps, and the note.
- Android's own backup is allowed, so if Google backup is on, those settings **and the note** can be included.

## 8. Final APK

`plain-launcher.apk` in the project folder

- Package `app.plain.launcher`, version 4.0 (code 4), Android 8.0 or newer (API 26), target API 35
- 59,447 bytes
- SHA-256 `880bc185c4ec6f56718c247619714ca385a014c7933fd39c27f2867f7d9afc7c`

The version number is the same as earlier 4.0 builds, so use the SHA-256 to tell them apart.

## 9. Signing identity: unchanged

- `signing.keystore` is byte-for-byte the same as before testing (SHA-256 `da3a95ac…147e77a`).
- Certificate SHA-256: `a05b327c603ed6dc1be946946546f4179f6915db45618bccbeecd0e2c3369d89`, the same as before.
- Signature valid (v2 and v3), and it installs over older builds.
- The key's password is written in `build.ps1`, so don't share the project folder publicly with the key in it.
