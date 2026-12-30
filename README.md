# Plain Launcher

A calm, monochrome home screen for Android. No internet access, no advertisements, no tracking and no libraries.

| Home | Contacts | Settings | Layout | Light |
|---|---|---|---|---|
| ![Home screen](docs/home.png) | ![Favourite contacts](docs/contacts.png) | ![Settings](docs/settings.png) | ![Layout page](docs/layout.png) | ![Light theme](docs/light.png) |

## What it does

- **Home:** clock, date, battery, screen time and six apps
- **Swipe right:** six favourite contacts to call, text or message on WhatsApp
- **Swipe up:** all apps, with instant search, a calculator and optional contact search
- **Swipe down:** notifications
- **Focus mode:** only your essential apps, with an optional daily schedule
- **Wellbeing:** time in each app, daily limits and break reminders
- **Notes:** a home screen note, to-dos and reminders
- **Your look:** themes, fonts, sizes, spacing, gestures and icon styles

See [CHANGELOG.md](CHANGELOG.md) for every version and what improved.

## Install

Download the APK from [Releases](../../releases) and open it on a phone with Android 8.0 or newer. Then hold an empty part of the home screen and choose **Set as default launcher**.

## Permissions

| Permission | Why | When |
|---|---|---|
| Expand the status bar | Swipe down for notifications | Always |
| Set alarm | Tapping the clock opens your alarms | Always |
| Request package deletion | "Uninstall" in the app menu | Always |
| Exact alarms | Reminders arrive on time | Always |
| Usage access | Screen time, limits and break reminders | Only if you turn tracking on |
| Notifications | Reminders | Only if you use them |
| Phone calls | "Call" places the call | Only if you use it |
| Contacts | Contact photos and contact search | Only if you use them |

There is no internet permission.

## Limits

- Focus mode and app limits work inside Plain. They can't stop an app opened from a notification or recent apps.
- Swiping down for notifications uses an unofficial Android call that some phones may block.
- Work profile apps, landscape mode, widgets and folders are not supported.

## Build

The build is a short PowerShell script for Windows. It needs no Gradle and no Android Studio.

1. Unpack these into a `tools` folder in the project: a JDK (17), Android build tools 35 and Android platform 35.
2. Run `.\build.ps1`

The first build creates its own `signing.keystore`. Keep it private and keep a copy: updates only install over an app signed with the same key. The key used for the official releases is not in this repository.

## Code

| File | What it holds |
|---|---|
| `HomeActivity.java` | Home screen, app list, search, gestures, focus mode |
| `ContactsPage.java` | Favourite contacts |
| `SettingsScreen.java` | Every settings page |
| `Ui.java` | Colours, type, cards, rows, switches |
| `ClockView.java`, `BatteryView.java` | Drawn clock digits and battery |
| `Usage.java`, `BreakReminder.java` | App usage and break reminders |
| `NoteReminder.java`, `Calculator.java` | Timed reminders and sums |

## Developer

Made by [Muhilan R](https://github.com/Muhilan-raja). Vibe coded: designed by describing it, and coded with Claude.
