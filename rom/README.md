# Phase 4: Make Aether HUD the OS (ROM kit)

There are two levels. Use whichever your device allows.

---

## Level A: No custom ROM (rooted TV / box)

Gives you the boot animation and makes Aether HUD the only home screen.

1. **Install the boot animation** (needs root):
   ```
   adb root
   adb remount
   adb push bootanimation.zip /product/media/bootanimation.zip
   ```
   On older devices, use `/system/media/bootanimation.zip` instead.
2. **Make Aether HUD the only launcher** (no root needed):
   ```
   adb shell cmd package set-home-activity com.aether.one/.MainActivity
   adb shell pm disable-user --user 0 com.google.android.tvlauncher
   adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
   ```
   To undo, run `adb shell pm enable <package>`.
3. **Grant the microphone permission** so it never asks:
   ```
   adb shell pm grant com.aether.one android.permission.RECORD_AUDIO
   ```
4. Reboot. You get the holographic boot animation, then the HUD, then the spoken greeting.

---

## Level B: Built into a custom ROM (AOSP / LineageOS Android TV)

1. Build the release APK (see the main README) and rename it to `AetherOne.apk`.
2. Copy this whole `rom/` folder into your source tree as `vendor/aether/` and put `AetherOne.apk` inside it.
3. Add this line to your device makefile (for example `device/<vendor>/<board>/device.mk`):
   ```
   $(call inherit-product, vendor/aether/aether.mk)
   ```
4. Build the ROM as usual (`source build/envsetup.sh`, `lunch <your TV target>`, `m`), then flash it.

What this does:
- Installs Aether HUD as a **privileged system app** that can't be uninstalled
- **Replaces** the stock TV launchers, so the first boot goes straight into the HUD
- Grants the **microphone** permission at first boot
- Installs the **holographic boot animation**

---

## Custom boot animation
```
pip install pillow
python3 make_bootanimation.py --name AETHER --size 1920x1080 --fps 30
```
- `--name` is the word shown under the rings (for example your own name).
- Use `--size` to match your TV's resolution. 1280x720 keeps the file small and runs smoothly on low-end boxes.

## Notes
- Building a ROM needs device-specific kernel, device tree and vendor drivers for your exact TV or box. This kit is the Aether part on top of that.
- Google apps (Play Store, certified Netflix) can't be added to a self-built ROM unless you're a certified manufacturer.
