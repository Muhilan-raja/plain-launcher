# Changelog

Every version of Plain, and what improved. Each one is tagged in this repository.

## 6.4: lighter on memory

- App icons are loaded at the size they are shown, so opening the app list the first time needs less memory
- A safeguard makes sure only one copy of the home screen is ever kept in memory

## 6.3: about and permissions

- About names the developer, with a link to GitHub
- About explains what each permission is for, and shows whether it's on

## 6.2: WhatsApp fix

- Fixed: tapping WhatsApp on a contact could return to the home screen without opening the chat
- WhatsApp no longer needs contacts access

## 6.1: better contacts

- Only the six tiles slide between apps and contacts. The clock, screen time and search stay still
- The tiles follow the finger in either direction, and the page dots are in the same order as the pages
- Fixed: contacts always slid in from the left, even when swiping from the right
- "Call" places the call. Without permission it opens the phone app with the number ready
- Favourite contacts can be turned off under Layout & Appearance
- Fixed: "Screen time today" was cut off on phones with wider letters

## 6.0: redesign

**Home screen**
- New clock card: thin digits, AM/PM, a separator, then the date and an upright battery
- Screen time card with a "Stay focused" button
- App tiles with the name inside, in a 3 × 2 grid
- Search bar with a calculator button
- Page dots and an arrow showing that all apps are a swipe up

**Favourite contacts**
- New second page, one swipe to the right, that follows the finger
- Six people with Call, Send SMS, WhatsApp (when installed) and View contact
- Chosen in Android's own picker, so no permission is needed to add them

**Search**
- Calculator, recently opened apps and optional contact search
- Names are prepared once instead of on every key press

**Settings**
- New settings home with nine categories, each with its own page
- Live preview of the home screen with sliders for clock, icons and spacing
- Search within settings
- Custom actions for swipe up, down, left, right and double tap

**Wellbeing and notes**
- Focus mode shows only essential apps, with an optional daily schedule
- Daily app limits that ask before opening an app
- To-do list and timed reminders

**Look**
- "Same as phone" theme, five fonts, higher contrast, and three animation levels
- Vibration on touch, which can be turned off

## 5.0: never released

5.0 was planned as a wellbeing and search update. The 6.0 redesign replaced it, and most of its ideas are in 6.0.

## 4.1: app usage (test version)

- Optional app usage tracking: today's time and opens for each app, read from the log Android keeps
- Optional break reminders after a long time in one app, using one timer and no background service
- Fixed: hours when the phone was off no longer count after a sudden power loss
- Fixed: reminders arrive on time without an extra permission

## 4.0: new clock and animations

- Clock digits drawn for Plain in the same rounded line style as the icons
- Battery icon that fills with the level and shows a bolt while charging
- Animations: icons pop in, changed clock digits draw themselves, apps grow out of their icon, icons shrink when pressed
- Animations can be turned off
- Fixed after testing:
  - Search was cut off on small screens
  - The date was cut short on narrow screens
  - The charging bolt had the wrong outline colour in dark grey
  - Resetting before apps had loaded could leave the home screen empty
  - The Wallpaper theme never appeared on Android 8
- Tested on Android 8, 10, 12, 13 and 14

## 3.0: sketch layout and lower power use

- Layout from a hand-drawn sketch: clock card, 3 × 2 grid, search at the bottom
- 20 line icons drawn for Plain, with "Change icon" for each app
- Other apps use their own one-colour icon (Android 13 and newer) or their first letter
- Lower power use: no redraw for battery messages that change nothing, and no work in the background when apps change
- Fixed: leftover images when switching to the Wallpaper theme

## 2.0: icons and settings

- Six app icons instead of a text list, filled in automatically on first start
- Launcher settings screen
- Black, dark grey, white and wallpaper themes
- Icon grid, icon row or text; colour or greyscale icons; sizes and alignment
- Battery level, a home note, and swipe left and right shortcuts
- Fixed: icons jumped to the top when there were fewer than six

## 1.0: first version

- Black home screen with a clock, the date and up to seven apps as text
- Swipe up for all apps with instant search; swipe down for notifications
- Rename, hide, reorder and uninstall apps
- Tap the clock for alarms and the date for the calendar
- No libraries and no internet access
