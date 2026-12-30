# Plain Launcher 6.0: test report

30 December 2026. Tested on virtual phones only: Android 14 (full) and Android 8.0 (main features). **Not tested:** real phones, WhatsApp, contact photos, and Android 9 to 13 and 15 or newer.

60 scripted checks pass, with no crashes in Plain. Some ran before the last spacing and drawing changes; screen sizes, random input and Android 8 were tested on the final code.

## Checked

- Upgrade from 4.0 keeps home apps and the note
- Search, recent apps, calculator, contact search
- Contacts: add, call, SMS, view
- Every settings page opens; settings search; sliders and live preview
- Screen time, app limits, focus mode, to-dos, a timed reminder
- Custom gestures, every named theme except "Same as phone", reset
- Six screen sizes, 3,000 random inputs

Not checked one by one: the focus schedule, fonts, higher contrast, moving and removing contacts, and the "Same as phone" theme.

## Power

Average processor time over three rounds on the virtual phone. Single runs varied by up to 60 ms.

| | Each return home |
|---|---|
| 4.0 | 183 ms |
| 6.0 | 252 ms |
| 6.0 with usage tracking | 265 ms |

- Sitting still for 30 seconds: 10 ms and one redraw, for the minute change.
- A break reminder check costs about 2 ms in Plain and roughly 10 ms in Android.
- The redesign draws more than 4.0, which is why returning home costs more. Usage tracking makes no clear difference.
