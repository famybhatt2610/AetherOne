# Aether One: futuristic AI home screen for every TV

**One small app** (about 170 KB) that replaces your TV home screen: a sci-fi interface, a **hologram AI assistant (Jarvis)** that understands Hindi, English and Hinglish, **J.A.R.V.I.S-style icons for every app**, a full **file manager**, a **web browser**, an **app store page** and Android-TV-style **settings**. It fits **every TV size** (720p, 1080p, 4K, any density) by itself, sets itself up on first start, and keeps its memory **under 40 MB**.

**Download:** [AetherOne.apk from the latest release](https://github.com/famybhatt2610/AetherOne/releases/latest)

## Which TV can run what
| TV software | Brands | What you get |
|---|---|---|
| **Android TV / Google TV** | Sony, TCL, Philips, Xiaomi, Hisense (Android models), OnePlus, Nvidia Shield, Chromecast with Google TV, any Android TV box | **Full Aether One app**, as your home screen |
| **Fire TV (Fire OS)** | Amazon Fire TV Stick / Cube, Fire TV Edition TVs | **Full Aether One app**, opened from Your Apps (Amazon doesn't let any app replace its home screen) |
| **Tizen** | Samsung | **Aether Web** in the TV's browser |
| **webOS** | LG | **Aether Web** in the TV's browser |
| **VIDAA** | Hisense, Toshiba | **Aether Web** in the TV's browser |
| **Roku OS, Apple tvOS** | Roku, Apple TV | Not possible: no outside home screens, no general web browser, and apps only through the maker's store |

Samsung, LG, Hisense, Roku and Apple let only their own home screen run, and accept apps only through their own stores (a developer account and review that only the app's owner can do). **Aether Web** gives those TVs Jarvis, the widgets and answers with nothing to install.

### Aether Web (Samsung, LG, Hisense and any TV with a browser)
Open the TV's web browser and go to **famybhatt2610.github.io/AetherOne** (bookmark it). Hologram Jarvis, clock, weather with forecast, world clock, quick links, and answers to any question with their source. Use the arrows, OK and BACK on the remote.
*Repository owner, one time: GitHub → this repo → Settings → Pages → Build and deployment → Deploy from a branch → `main` / `/docs` → Save.*

## What's inside
| Page | What it does |
|---|---|
| **Home** | Widgets (clock, weather with 4-day forecast, Jarvis, system, quick actions, timers, calendar, note, world clock, tip): add, remove and reorder them. Rows for Favourites, TV inputs (HDMI), your apps and suggested apps. |
| **Apps** | Every installed app, each with a generated **J.A.R.V.I.S icon** (its own icon in a holographic HUD emblem lit in the app's colour; Settings → App icons switches back to banners). Search, A–Z or most-used sort, favourites, hide, app info, uninstall. |
| **Jarvis** | Hologram assistant. Talk or type. Instant answers for maths, units, currency and world time; facts from Wikipedia with the source shown; free AI chat and AI images with no sign-in; 7 modes (assistant, translator, teacher, kids stories, movie guide, chef, quiz). |
| **Files** | Internal storage and USB drives. Copy, cut, paste, rename, delete, new folder, ZIP and unzip, sort, hidden files, details. Photo viewer, text viewer, video and music player, APK installer. **Phone transfer:** scan a QR code to send files between phone and TV over Wi-Fi. |
| **Browser** | Full web browser with a **mouse pointer** you move with the remote, bookmarks, history, downloads, desktop mode and zoom. It runs separately and gives all its memory back when you close it. |
| **Store** | YouTube, Netflix, Prime Video, JioHotstar, ZEE5, SonyLIV, Spotify, YouTube Kids, Plex, VLC, Kodi and more: **Open** if installed, **Get** opens Google Play (or the Amazon Appstore on Fire TV) on the right page. Search the store. **Install from link**: any third-party Android app (APK) from a web address. |
| **Settings** | Google sign-in (existing or new email or phone number), streaming sign-in help, Wi-Fi, Bluetooth, display, sound, cast and mirror guide, date and time, language, keyboard, accessibility, storage, apps, about. Updates (Aether One, Play Store apps, TV system). Theme colour, background, animations, screensaver, hidden apps, PIN lock, home-screen options. Resets (see below). |

## Ready on first start
- **Your apps and sign-ins stay exactly as they are.** Aether One only opens your apps; it never touches their data, so Netflix, YouTube, Prime Video and the rest stay signed in.
- The apps you already have (YouTube, Netflix, Prime Video, JioHotstar, Spotify…) are **put on Home as Favourites** automatically.
- Your **city is found automatically** for the weather (from the TV's internet address; change it any time).
- The layout **fits the screen by itself**: 720p, 1080p and 4K, whatever pixel density the TV maker chose, with safe margins for TVs that crop the edges.

## Install on the TV
1. **Download** `AetherOne.apk` from the [latest release](https://github.com/famybhatt2610/AetherOne/releases/latest).
2. Copy it to a USB stick and open it on the TV with any file manager, or with a computer: `adb connect <TV-IP>` then `adb install AetherOne.apk`.
3. Follow the 4-step welcome screen: language, **Set as Home**, **Sign in with Google**, meet Jarvis.

> **Upgrading from version 3 or older:** uninstall the old Aether One once first. Version 4 uses a new permanent signing key, so from now on every update (4.0 → 4.1 and later) installs straight over the previous one, keeping your settings.

**Google TV** (Chromecast with Google TV, Sony, TCL, Hisense): Google TV always sends the HOME button to its own home screen. Aether One works fully without changing that: open it from the apps row. If you want HOME to open Aether One, add the small optional **Aether One Home button** add-on (`AetherHomeButton.apk` in the same release): Settings → Jarvis & home screen → Google TV HOME fix. It only notices when Google's home screen opens, reads nothing on screen and has no internet access. It's a separate app because it needs accessibility access (see Google Play Protect below).

## Google Play Protect
- **Aether One asks for none of the permissions that Play Protect's fraud protection blocks** for sideloaded apps (reading or receiving SMS, notification access, accessibility). Every build is checked automatically; the result is in `play_protect_check.txt` on the `build-output` branch. Its permissions: internet, network state, microphone (voice), storage (file manager), install and uninstall requests (app installer, updates), all asked only when you use those features.
- Installing any app from outside Google Play can show **"Scan app"** for an app Google hasn't seen before: choose Scan app, then Install.
- The optional **Home button add-on** does use accessibility, so where fraud protection is active (India, Brazil, Singapore, Thailand and more) Play Protect blocks it when installed from a browser or file manager. Install it from a computer instead: `adb install AetherHomeButton.apk`, then `adb shell appops set com.aether.one.home ACCESS_RESTRICTED_SETTINGS allow`, then switch it on in Settings → Accessibility.
- **Developer verification (2027):** Google is extending its developer check worldwide in 2027 to apps on certified devices; so far its rules name phones and tablets, not TVs. To be ready, the owner of this repository can register in the Android Developer Console: a **free limited-distribution account covers up to 50 devices** (no government ID), a full account costs $25. Registration needs a private signing key instead of the public one in this repository; open an issue and the build can be switched over.

## Accounts and sign-in
- **Google account:** Settings → *Sign in with Google* opens the TV's own Google sign-in. Use your existing Gmail or phone number, or create a new account. This one sign-in is used by Google Play, YouTube and Cast.
- **Streaming apps** (Netflix, Prime Video, JioHotstar…) each keep their own account. Open the app and sign in once. Most show a code or QR to finish on your phone, or accept your mobile number with an OTP.
- **Other AIs** (ChatGPT, Gemini, Claude, Groq, OpenRouter, DeepSeek, or your own PC with Ollama): Settings → *Set up from phone*, scan the QR code, choose the AI and paste its key on your phone. The free AI works without any of this.

## Resets
| Reset | What happens |
|---|---|
| Clear cache | Frees space; nothing personal is removed |
| Reset Jarvis & AI | Keys, AI choice, voice and smart-home settings, conversation |
| Reset home layout | Widgets, favourites, hidden apps, colours |
| Reset browser | Bookmarks, history, cookies, saved logins |
| Reset Aether One | Everything in Aether One, as on first start. Your files and other apps stay. |
| Return to Android TV's home | Stops Aether One from taking the HOME button and opens the TV's own home screen |
| **Back up Aether** | Saves your whole setup (widgets, favourites, theme, city, Jarvis name and mode, bookmarks) to a USB drive, the Download folder, or your phone by QR code. AI keys and the PIN are left out on purpose. |
| **Restore backup** | Brings it all back in one step: from Settings, or the welcome screen after a reset or on a new TV. |
| **Factory reset TV** | Opens the TV's own factory reset screen. It erases everything and brings back the **original Android TV software**, exactly as it came from the shop. Aether One offers **Back up first**; after the reset, install Aether One again and choose **Restore a backup**. |

## Updates
Aether One checks once a day (or Settings → Updates → *Check for a new version*) and installs new versions over the old one, keeping your settings. Play Store apps and the TV's own software are updated from the same Settings section.

## Try saying
| English | Hindi / Hinglish |
|---|---|
| "Open Netflix" · "Install JioHotstar" | "Netflix kholo" · "Hotstar download karo" |
| "25 times 48" · "18% of 2499" | "12 guna 12 kitna hai" |
| "10 km to miles" · "100 dollars to rupees" | |
| "Time in London" · "Weather tomorrow" | "Dubai mein time kya hai" · "Kal ka mausam" |
| "Who was APJ Abdul Kalam?" | "Taj Mahal kisne banwaya?" |
| "Search the web for cricket score" · "Open files" | "Google pe search karo…" |
| "Volume 30" · "Mute" · "Set a timer for 10 minutes" | "Awaaz badhao" · "10 minute ka timer lagao" |
| "Draw a dragon over Mumbai" | "Ek dragon ki photo banao" |
| "How do I cast my phone?" · "Sign in" | "Phone se TV pe kaise chalaye" |

## Why it's light
| Technique | Effect |
|---|---|
| No libraries at all (no AndroidX, Kotlin, OkHttp, Glide) | The whole app is a **~170 KB** APK |
| Self-managed memory limit; pictures capped at 2× density | Stays under 40 MB, even on a 4K TV |
| Pages are built only when opened; the app grid recycles its tiles | Memory doesn't grow with the number of apps |
| Icon cache capped at 3 MB; banners in RGB_565 | Half the image memory |
| Voice starts on first use; pages you aren't on and all pictures are dropped when another app opens | RAM goes back to the app you're watching |
| Browser in its own process that ends when closed | The web costs nothing after you close it |
| Background drawn once; the Home hologram moves only while Jarvis listens, thinks or speaks | No CPU or GPU use while you browse |

## Honest limits
- **Apps can't be put inside a launcher.** Netflix, YouTube, Prime Video, Hotstar and Google Play are separate apps owned by their companies. Aether One opens them, or installs them through Google Play in one click.
- **iPhone:** YouTube, Netflix, Prime Video, JioHotstar and Spotify cast straight from their iPhone apps (the Cast icon) to the TV's built-in Chromecast. Photos and videos: **Show from phone** (scan a QR code, pick files, they open on the TV — no app). Only *whole-screen* mirroring uses Apple's AirPlay, which Apple keeps for its own devices; Aether One sets up a free AirPlay receiver in one click.
- **Factory reset** erases every installed app, Aether One included — that's how Android protects your data. Back up first, and Restore brings your setup back in one step. (Only a TV maker or a rooted TV can build Aether One into the system so it survives a reset; see `rom/README.md`.)
- **Memory:** Aether One keeps itself under **40 MB**. Above 34 MB it lets go of pages you aren't looking at and spare pictures by itself.
- Speech recognition comes from the TV (usually the Google app). Without it, type with **Ask**.
- The free AI is shared by many people and allows about one answer per 45 seconds. Add your own key for unlimited speed.
- "Allow access to all files" must be switched on once for the file manager on Android 11+ (the app opens the right screen).
- The signing key (`app/aether-release.jks`) is public in this repository so GitHub can build every version. Only install Aether One from this repository's releases.

## Build it yourself
Every push to `main` builds the APK on GitHub Actions and installs and uses it on TV emulators. Locally: open the folder in Android Studio, or run `./gradlew assembleRelease`.

## Tested on
Every build is installed and used automatically on **five TV system images**: Android TV 5.1, 9 and 11, and Google TV 14 and 16. The test goes through the whole launcher the way a person would: setup, widgets, the app grid and app options, Jarvis (calculator, units, currency, world time, a Wikipedia-backed AI answer, weather), the file manager (photo, text, unzip, video, rename, phone transfer up and down plus two security checks), the browser, the Store, Google sign-in, settings shortcuts, the factory-reset screen, phone setup, **backup**, **show from phone**, **install from a link**, the HOME button, and finally **five screen setups on each TV** (720p; 1080p at 160 and 240 dpi; 4K at 640 and 320 dpi). Aether Web is screenshotted in Chrome at 720p, 1080p and 4K with live weather and answers. Screenshots and logs are on the `build-output` branch.

Results of the build in the latest release (4.0.18, build 1018; memory is the app's real total, PSS):

| | Android TV 5.1 | Android TV 9 | Android TV 11 | Google TV 14 | Google TV 16 |
|---|---|---|---|---|---|
| Crashes / freezes | none | none | none | none | none |
| Home screen, idle | 17 MB | 26 MB | 34 MB | 35 MB | 28 MB |
| After AI answers | 22 MB | 31 MB | 33 MB | 36 MB | 30 MB |
| Another app in front | 12 MB | 26 MB | 27 MB | 25 MB | 20 MB |
| Back on the home screen | 16 MB | 26 MB | 29 MB | 30 MB | 24 MB |
| TV's own launcher (for comparison) | 49 MB | 41 MB | 44 MB | 60 MB | 66 MB |
| HOME button (with the add-on) | Android asks once which home to use | Aether One | Aether One | Aether One | Aether One |
| Play Protect pre-check | clear | clear | clear | clear | clear |

No crashes or freezes on any version, and the layout is identical on every screen setup. Memory never went above 36 MB (the limit is 40 MB). Aether One declares no accessibility service on any version. It varies by a few MB from run to run.
