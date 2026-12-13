# Aether One 4.0: futuristic AI home screen for Android TV

**One small app** that replaces your TV home screen: a sci-fi interface, a **hologram AI assistant (Jarvis)** that understands Hindi, English and Hinglish, a full **file manager**, a **web browser**, an **app store page** for every streaming app, and Android-TV-style **settings**. It needs no libraries and runs on **Android TV 5.0 and newer**, including Google TV.

**Download:** [AetherOne.apk from the latest release](https://github.com/famybhatt2610/AetherOne/releases/latest)

## What's inside
| Page | What it does |
|---|---|
| **Home** | Widgets (clock, weather with 4-day forecast, Jarvis, system, quick actions, timers, calendar, note, world clock, tip): add, remove and reorder them. Rows for Favourites, TV inputs (HDMI), your apps and suggested apps. |
| **Apps** | Every installed app with banners, search, A–Z or most-used sort, favourites, hide, app info, uninstall. |
| **Jarvis** | Hologram assistant. Talk or type. Instant answers for maths, units, currency and world time; facts from Wikipedia with the source shown; free AI chat and AI images with no sign-in; 7 modes (assistant, translator, teacher, kids stories, movie guide, chef, quiz). |
| **Files** | Internal storage and USB drives. Copy, cut, paste, rename, delete, new folder, ZIP and unzip, sort, hidden files, details. Photo viewer, text viewer, video and music player, APK installer. **Phone transfer:** scan a QR code to send files between phone and TV over Wi-Fi. |
| **Browser** | Full web browser with a **mouse pointer** you move with the remote, bookmarks, history, downloads, desktop mode and zoom. It runs separately and gives all its memory back when you close it. |
| **Store** | YouTube, Netflix, Prime Video, JioHotstar, ZEE5, SonyLIV, Spotify, YouTube Kids, Plex, VLC, Kodi, AirScreen and more: **Open** if installed, **Get** opens Google Play on the right page. Search all of Google Play. |
| **Settings** | Google sign-in (existing or new email or phone number), streaming sign-in help, Wi-Fi, Bluetooth, display, sound, cast and mirror guide, date and time, language, keyboard, accessibility, storage, apps, about. Updates (Aether One, Play Store apps, TV system). Theme colour, background, animations, screensaver, hidden apps, PIN lock, home-screen options. Resets (see below). |

## Install on the TV
1. **Download** `AetherOne.apk` from the [latest release](https://github.com/famybhatt2610/AetherOne/releases/latest).
2. Copy it to a USB stick and open it on the TV with any file manager, or with a computer: `adb connect <TV-IP>` then `adb install AetherOne.apk`.
3. Follow the 4-step welcome screen: language, **Set as Home**, **Sign in with Google**, meet Jarvis.

> **Upgrading from version 3 or older:** uninstall the old Aether One once first. Version 4 uses a new permanent signing key, so from now on every update installs straight over the previous one.

**Google TV** (Chromecast with Google TV, Sony, TCL, Hisense): Google TV keeps the HOME button for its own launcher. Turn on **Settings → Jarvis & home screen → Google TV HOME fix** once. It switches on the *Aether One Home button* accessibility service, which only notices when Google's home screen opens and reads nothing else.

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
| **Factory reset TV** | Opens the TV's own factory reset. It erases everything and brings back the **original Android TV software** exactly as it came from the shop (Aether One is removed too). The TV asks again before erasing. |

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
| No libraries at all (no AndroidX, Kotlin, OkHttp, Glide) | APK of a few hundred KB |
| Pages are built only when opened; the app grid recycles its tiles | Memory doesn't grow with the number of apps |
| Icon cache capped at 3 MB; banners in RGB_565 | Half the image memory |
| Voice starts on first use; images are dropped when another app opens | RAM goes back to the app you're watching |
| Browser in its own process that ends when closed | The web costs nothing after you close it |
| Background drawn once; hologram animates only while active | No CPU or GPU use while you browse |

## Honest limits
- **Apps can't be put inside a launcher.** Netflix, YouTube, Prime Video, Hotstar and Google Play are separate apps owned by their companies. Aether One opens them, or installs them through Google Play in one click.
- **Screen mirroring** uses the Chromecast built into Android TV (Android phones and casting from apps). iPhone AirPlay needs the free AirScreen app; the Store page installs it.
- **A launcher can't replace Android itself.** A factory reset always brings back the TV's original software, as requested; it also removes Aether One.
- Speech recognition comes from the TV (usually the Google app). Without it, type with **Ask**.
- The free AI is shared by many people and allows about one answer per 45 seconds. Add your own key for unlimited speed.
- "Allow access to all files" must be switched on once for the file manager on Android 11+ (the app opens the right screen).
- The signing key (`app/aether-release.jks`) is public in this repository so GitHub can build every version. Only install Aether One from this repository's releases.

## Build it yourself
Every push to `main` builds the APK on GitHub Actions and installs and uses it on TV emulators. Locally: open the folder in Android Studio, or run `./gradlew assembleRelease`.

## Tested on
TEST_RESULTS_PLACEHOLDER
