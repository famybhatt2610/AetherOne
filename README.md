# Aether One: holographic AI home screen for Android TV

**One app** that replaces your TV home screen. It has a futuristic HUD, an AI voice assistant (default name: **Jarvis**) that understands **Hindi, English and Hinglish**, and it's designed for **very low memory** and a **tiny install size**.

## Features
| | |
|---|---|
| **Home screen** | Holographic reactor clock, all TV apps (with banners), pinning, search, hide apps, sort by most used, PIN-locked Setup, clock screensaver |
| **Voice** | TALK button, remote mic key, or hands-free wake word. Commands in English, Hindi and Hinglish ("YouTube kholo", "awaaz badhao", "light band karo") |
| **Free AI built in** | Chat and image creation work **right after install, with no sign-in or key** (Pollinations free service) |
| **Easy phone setup** | Press **PHONE** on the TV, scan the QR code, and choose your AI and paste keys comfortably on your phone |
| **AI (all major providers)** | Claude, ChatGPT (OpenAI), Google Gemini, Groq, OpenRouter (hundreds of models), DeepSeek, or **local/offline AI** on your own PC (Ollama / LM Studio) |
| **7 AI modes** | Assistant · Translator (Hindi⇄English) · Teacher · Kids storyteller · Movie guide · Chef · Quiz master |
| **AI images** | "Draw a neon tiger in the rain" or "ek mountain ki photo banao" creates the picture and shows it on the TV |
| **AI actions** | The AI can open apps, change volume, search YouTube, set timers, control the home and create images by itself |
| **Daily tools** | Weather (free, no key needed), timers and reminders, time/date, status report, Wi-Fi/Bluetooth/Settings by voice |
| **Smart home** | Lights, fans, ACs, curtains, locks and scenes through Home Assistant (works with most brands) |

## Why it's light
| Technique | Effect |
|---|---|
| No libraries at all (no AndroidX, Kotlin, OkHttp, Glide) | Release APK is expected to be **about 60–120 KB** |
| Recycling app grid: only on-screen tiles hold images | Memory doesn't grow with the number of apps |
| Icons pre-scaled to tile size; banners in RGB_565 | Half the image memory; icon cache capped at **3 MB** |
| Voice and TTS start only when first used, and are freed after 10 minutes away | Nothing loaded at startup |
| Every image is dropped the moment you open another app | Gives RAM back to Netflix, YouTube and others |
| The HUD animates only while the assistant is active | Zero CPU/GPU while you browse |
| App list cached on disk | Home screen appears instantly |

**Live proof:** the info line on the HUD shows **APP RAM xx MB** (the app's real memory use, PSS). Turn off *Animations* in Setup for the lightest mode.

> **About "20 MB":** on Android, even an empty app reports roughly 15–30 MB, because every app shares the Android system's own code, and how much of that gets counted varies by TV and Android version. Aether One is built so that its *own* memory use is as small as possible. Expect roughly 20–35 MB on the HUD, and less after you switch to another app. Check the APP RAM number on your TV.

## Build the APK
- **GitHub (no software needed):** upload this folder to a new GitHub repository. Open **Actions**, wait for the green tick, then download **AetherOne-apk**.
- **Android Studio:** open the folder, then run Build → Build APK(s), or `assembleRelease`.

## Install on the TV
```
adb connect <TV-IP>
adb install app-release.apk
adb shell pm grant com.aether.one android.permission.RECORD_AUDIO
```
Or copy the APK to a USB stick and open it with a file manager on the TV. On first start, Android asks **"Set Aether One as your default home app?"** Choose Aether One, then **Set as default**.

**Google TV (Chromecast with Google TV, Sony/TCL/Hisense Google TV):** Google TV keeps the remote's HOME button for its own launcher even after you choose another default. Fix it once: **SETUP → tick "Google TV fix: HOME button always opens Aether One" → Save**. Then switch on **Aether One Home button** in the Accessibility screen that opens. This service only notices when Google's home screen opens and reads nothing else. On TVs without an Accessibility menu, see `rom/README.md` for the ADB method.

## Setup
**Easiest:** press **PHONE** on the TV, scan the QR code with your phone (same Wi-Fi), fill in the page and tap **SAVE TO TV**. Or use the **SETUP** button with the remote.

Big AI companies don't let other apps sign in with your ChatGPT, Gemini or Claude account. Their official way is an **API key**: you sign in on their website, create a key, and paste it once. The phone page links to each one.


| Field | What to enter |
|---|---|
| Voice language | Auto / English (India) / English (UK) / **Hindi** |
| AI provider + key | **Free AI** needs nothing. Or pick another provider. Keys: console.anthropic.com (Claude), platform.openai.com (OpenAI), aistudio.google.com (Gemini, has a free tier), console.groq.com (Groq, has a free tier), openrouter.ai, platform.deepseek.com |
| Model | Leave empty for the default. If a provider retires a model, type the new name here. |
| Local AI | Install Ollama on a PC, run `ollama pull llama3.2`, and start it so it listens on the network (`OLLAMA_HOST=0.0.0.0`). Then enter `http://<PC-IP>:11434/v1`. Free and private. |
| Image key | Optional. Free images work without it; an OpenAI key gives higher quality. |
| City | Turns on the weather |
| Home Assistant | Address + long-lived token (Profile → Security in Home Assistant) |

**Tip:** to type long keys, use the **Google TV app** on your phone as a keyboard, or run `adb shell input text "your-key"` while the field is selected.

## Try saying
| English | Hindi / Hinglish |
|---|---|
| "Open Netflix" | "Netflix kholo" / "नेटफ्लिक्स खोलो" |
| "Volume up" / "Volume 30" / "Mute" | "Awaaz badhao" / "Volume 30 karo" / "Awaaz band karo" |
| "Play lofi music on YouTube" | "Lofi music YouTube pe chalao" |
| "What's the weather?" | "Aaj ka mausam kaisa hai?" |
| "Set a timer for 10 minutes" | "10 minute ka timer lagao" |
| "Remind me in 20 minutes to call mom" | |
| "Turn off the bedroom light" | "Bedroom light band karo" |
| "Draw a dragon over Mumbai" | "Ek dragon ki photo banao" |
| "Switch to translator mode" | "Kahani mode" / "Quiz mode" |
| "Status report" | "System kaisa hai" |
| Anything else | The AI answers in the language you used |

**Remote keys:** OK opens an app · Hold OK or MENU shows app options (pin, move, hide, info, uninstall) · BACK stops the assistant or clears search · HOME jumps to the top.

## Tested on
Every build is automatically installed and used on **Google TV (Android 14)** and **Android TV (Android 11)** system images on GitHub. The tests cover launch, the Home-app prompt, typed commands (English and Hinglish), free AI chat, free AI images, app grid navigation and options, phone QR setup with a real form post, weather, Setup and memory, with crash and freeze (ANR) checks. Test screenshots and logs are published to the `build-output` branch.

| Measured | Android TV 11 | Google TV 14 |
|---|---|---|
| Aether One, home screen idle | ~25 MB | ~25 MB |
| Google's own launcher | ~36 MB | ~63 MB |
| Aether One after AI chat + image | ~28–34 MB | ~34–39 MB |
| Crashes / freezes | none | none |

## Honest limits
- Speech recognition comes from the TV, usually the Google app. Without it, use **ASK** to type.
- Some TVs send the remote's mic button to Google Assistant. If so, use TALK or the wake word.
- The wake word listens only while the home screen is visible; Android blocks hidden background listening.
- AI answers need internet, except with a local AI. Weather needs internet. Timers last only while the TV stays on.
- The free AI service is shared by many people, so it can be slow or busy at times. For guaranteed speed, add your own AI key.
- Image creation with an OpenAI key costs a few cents per image on your OpenAI account.

## Make it the OS
`rom/` has the system-app kit and an original holographic **boot animation**, so the TV boots straight into Aether One. See `rom/README.md`.
