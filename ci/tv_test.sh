#!/bin/bash
# Real-device style test of Aether One on Android TV / Google TV emulators.
# Usage: tv_test.sh <apk> <output-dir>
APK="$1"; OUT="$2"; mkdir -p "$OUT"
PKG=com.aether.one
log()  { echo "[$(date +%T)] $*" | tee -a "$OUT/steps.txt"; }
shot() { adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null; log "screenshot $1"; }
shot_small() {   # 4K screenshots are stored at 1920 px wide
  adb exec-out screencap -p > /tmp/big.png 2>/dev/null
  if command -v ffmpeg >/dev/null; then ffmpeg -loglevel error -y -i /tmp/big.png -vf "scale='min(1920,iw)':-2" "$OUT/$1.png"; else cp /tmp/big.png "$OUT/$1.png"; fi
  log "screenshot $1 ($(python3 -c "import struct;d=open('/tmp/big.png','rb').read(24);print('%dx%d'%struct.unpack('>II',d[16:24]))" 2>/dev/null))"
}
key()  { adb shell input keyevent "$@"; sleep 1; }
typ()  { adb shell input text "$1"; sleep 1; }
# After a test tap the TV is in touch mode; one UP press returns it to remote mode (no-op otherwise).
page() { adb shell am start -n $PKG/.MainActivity --es page "$1" >/dev/null 2>&1; sleep 3; adb shell input keyevent KEYCODE_DPAD_UP; sleep 1; }
pss()  {
  adb shell dumpsys meminfo "$2" > "$OUT/$1.txt" 2>&1
  local v; v=$(grep -m1 -E "TOTAL PSS:|^ *TOTAL " "$OUT/$1.txt" | awk '{for(i=1;i<=NF;i++) if($i ~ /^[0-9]+$/){print $i; exit}}')
  log "memory $1 ($2): ${v:-?} KB"; echo "$1 ${v:-?}" >> "$OUT/memory_summary.txt"
}
# /data/local/tmp works on every Android version (the 5.x dumper can't write to /sdcard)
uidump() { rm -f /tmp/u.xml; adb shell uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; adb pull /data/local/tmp/u.xml /tmp/u.xml >/dev/null 2>&1; }
xy_of() {   # centre of the on-screen element whose text matches (case-insensitive, exact or prefix)
  uidump
  python3 - "$1" <<'PY'
import re, sys
want = sys.argv[1].lower()
try: s = open('/tmp/u.xml', encoding='utf-8').read()
except Exception: sys.exit()
exact = None; partial = None
for n in re.findall(r'<node[^>]*>', s):
    m = re.search(r'text="([^"]*)"', n)
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
    if not m or not b: continue
    t = m.group(1).replace('&amp;', '&').lower()
    x1, y1, x2, y2 = map(int, b.groups())
    if x2 <= x1 or y2 <= y1: continue
    c = ((x1 + x2) // 2, (y1 + y2) // 2)
    if t == want: exact = c            # keep the LAST exact match (dialog buttons come after titles)
    elif partial is None and want in t: partial = c
best = exact or partial
if best: print(best[0], best[1])
PY
}
tap_text()  { local xy; xy=$(xy_of "$1"); if [ -n "$xy" ]; then adb shell input tap $xy; log "tapped '$1' at $xy"; else log "NOT FOUND on screen: '$1'"; fi; sleep "${2:-2}"; }
hold_text() { local xy; xy=$(xy_of "$1"); if [ -n "$xy" ]; then adb shell input swipe $xy $xy 1200; log "long-pressed '$1'"; else log "NOT FOUND on screen: '$1'"; fi; sleep 2; }
ask() {     # type a question for Jarvis on the Jarvis page
  page jarvis
  tap_text "ASK" 2
  typ "$1"; key KEYCODE_ENTER
  sleep "${3:-6}"; shot "$2"
  uidump; grep -o 'text="[^"]*"' /tmp/u.xml | sed 's/text=//' | tr -d '"' | grep -v '^$' | tail -12 | tr '\n' '|' | sed "s/^/    answer $2: /" >> "$OUT/steps.txt"; echo >> "$OUT/steps.txt"
}
top() { adb shell dumpsys activity activities 2>/dev/null | grep -m1 -E "ResumedActivity" | tr -d '\r'; }

# ------------------------------------------------------------------ boot
log "waiting for boot"
adb wait-for-device
for i in $(seq 1 200); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break; sleep 3; done
for i in $(seq 1 100); do adb shell pm path android 2>/dev/null | grep -q package: && break; sleep 3; done
SDK=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
{ echo "android=$(adb shell getprop ro.build.version.release)"; echo "sdk=$SDK";
  echo "model=$(adb shell getprop ro.product.model)"; adb shell wm size; adb shell wm density;
  adb shell pm list features | grep -iE "leanback|television|live_tv"; } | tr -d '\r' > "$OUT/device.txt"
cat "$OUT/device.txt"
sleep 25
shot 00_stock_tv_home
for p in com.google.android.apps.tv.launcherx com.google.android.tvlauncher com.google.android.leanbacklauncher; do
  v=$(adb shell dumpsys meminfo $p 2>/dev/null | grep -m1 -E "TOTAL PSS:|^ *TOTAL " | awk '{for(i=1;i<=NF;i++) if($i ~ /^[0-9]+$/){print $i; exit}}')
  [ -n "$v" ] && echo "$p $v" >> "$OUT/stock_launcher_memory.txt" && log "stock launcher $p: $v KB"
done

# ------------------------------------------------------------------ test files
python3 - "$OUT" <<'PY'
import struct, zlib, zipfile, os, sys
d = '/tmp/aethertest'; os.makedirs(d, exist_ok=True)
w, h = 320, 180
raw = b''.join(b'\x00' + b''.join(bytes([x * 255 // w, y * 255 // h, 200]) for x in range(w)) for y in range(h))
def chunk(t, data): return struct.pack('>I', len(data)) + t + data + struct.pack('>I', zlib.crc32(t + data) & 0xffffffff)
png = b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 2, 0, 0, 0)) + chunk(b'IDAT', zlib.compress(raw)) + chunk(b'IEND', b'')
open(d + '/photo.png', 'wb').write(png)
open(d + '/notes.txt', 'w').write('Aether One test file\nHello from the file manager!\n' * 20)
with zipfile.ZipFile(d + '/sample.zip', 'w') as z:
    z.writestr('sample/readme.txt', 'Extracted by Aether One')
    z.writestr('sample/inner/data.txt', '12345')
print('test files ready')
PY
if command -v ffmpeg >/dev/null; then ffmpeg -loglevel error -f lavfi -i testsrc=duration=6:size=640x360:rate=25 -f lavfi -i sine=frequency=440:duration=6 -pix_fmt yuv420p -shortest /tmp/aethertest/clip.mp4 && log "video created"; fi
adb shell mkdir -p /sdcard/Download/AetherTest
for f in /tmp/aethertest/*; do adb push "$f" /sdcard/Download/AetherTest/ >/dev/null 2>&1; done
adb shell ls -l /sdcard/Download/AetherTest >> "$OUT/steps.txt"

# ------------------------------------------------------------------ install
adb logcat -c
log "installing"
if [ "$SDK" -ge 23 ]; then adb install -r -g "$APK" > "$OUT/install.txt" 2>&1; else adb install -r "$APK" > "$OUT/install.txt" 2>&1; fi
adb shell pm grant $PKG android.permission.RECORD_AUDIO >> "$OUT/install.txt" 2>&1
adb shell appops set --uid $PKG MANAGE_EXTERNAL_STORAGE allow >> "$OUT/install.txt" 2>&1
adb shell pm grant $PKG android.permission.READ_EXTERNAL_STORAGE >> "$OUT/install.txt" 2>&1
adb shell pm grant $PKG android.permission.WRITE_EXTERNAL_STORAGE >> "$OUT/install.txt" 2>&1
cat "$OUT/install.txt"
log "accessibility services declared by Aether One: $(adb shell dumpsys package $PKG | grep -c BIND_ACCESSIBILITY_SERVICE)"
adb shell am start -W -n $PKG/.MainActivity > "$OUT/start_time.txt" 2>&1
sleep 8; shot 01_onboarding_welcome
tap_text "Hindi" 3; shot 01b_onboarding_step2
tap_text "Skip setup" 4
shot 02_home
if [ "$SDK" -ge 29 ]; then adb shell cmd role add-role-holder --user 0 android.app.role.HOME $PKG >> "$OUT/install.txt" 2>&1
else adb shell cmd package set-home-activity $PKG/.MainActivity >> "$OUT/install.txt" 2>&1; fi
pss mem_1_home_idle $PKG

# ------------------------------------------------------------------ home + widgets
page home; key KEYCODE_DPAD_DOWN; sleep 1; shot 03_home_widget_focus
key KEYCODE_MENU; sleep 2; shot 04_widget_menu
tap_text "Add or remove widgets" 3; shot 05_widget_picker
tap_text "Timers" 1; tap_text "Calendar" 1; tap_text "Sticky note" 1; tap_text "Save" 4
shot 06_widgets_added
key KEYCODE_DPAD_DOWN; key KEYCODE_DPAD_DOWN; key KEYCODE_DPAD_DOWN; sleep 1; shot 07_home_rows

# ------------------------------------------------------------------ apps
page apps; key KEYCODE_DPAD_DOWN; key KEYCODE_DPAD_DOWN; sleep 1; shot 08_apps_grid
key KEYCODE_MENU; sleep 2; shot 09_app_options; key KEYCODE_BACK

# ------------------------------------------------------------------ jarvis
page jarvis; shot 10_jarvis_page
ask "25%stimes%s48" 11_calc 4
ask "10%skm%sto%smiles" 12_units 4
ask "time%sin%sLondon" 13_world_time 4
ask "100%susd%sto%sinr" 14_currency 8
ask "Who%swas%sAPJ%sAbdul%sKalam?" 15_wikipedia_ai 35
pss mem_2_after_ai $PKG

# ------------------------------------------------------------------ files
page files; sleep 2; shot 16_files_root
tap_text "Download" 3; tap_text "AetherTest" 3; shot 17_files_folder
tap_text "photo.png" 5; shot 18_image_viewer; key KEYCODE_BACK
tap_text "notes.txt" 4; shot 19_text_viewer; key KEYCODE_BACK
tap_text "sample.zip" 3; tap_text "Extract here" 6; shot 20_after_extract
if adb shell ls -R /sdcard/Download/AetherTest 2>/dev/null | grep -q "readme.txt"; then log "ZIP EXTRACT OK"; else log "ZIP EXTRACT: file not found"; adb shell ls -R /sdcard/Download/AetherTest >> "$OUT/steps.txt"; fi
tap_text "clip.mp4" 3; shot 21_video_player; log "video opened: $(top)"
if top | grep -q PlayerActivity; then key KEYCODE_BACK; sleep 2; fi
hold_text "notes.txt"; shot 22_file_menu
tap_text "Rename" 2; adb shell input keyevent KEYCODE_MOVE_END; typ "_renamed"; tap_text "Rename" 3
adb shell ls /sdcard/Download/AetherTest/ | tr -d '\r' | tr '\n' ' ' | sed 's/^/    folder now: /' >> "$OUT/steps.txt"; echo >> "$OUT/steps.txt"
shot 23_after_rename

log "phone transfer"
tap_text "Phone transfer" 4; shot 24_transfer_qr
uidump; URL=$(grep -o 'http://[0-9.]*:[0-9]*/[a-z0-9]*' /tmp/u.xml | head -1); log "transfer URL on screen: $URL"
if [ -n "$URL" ]; then
  PORT=$(echo "$URL" | sed -E 's#http://[^:]+:([0-9]+)/.*#\1#'); TOKEN=${URL##*/}
  adb forward tcp:$PORT tcp:$PORT
  curl -s -m 10 "http://127.0.0.1:$PORT/$TOKEN" > "$OUT/transfer_page.html"; log "transfer page bytes: $(wc -c < "$OUT/transfer_page.html")"
  echo "uploaded from phone" > /tmp/from_phone.txt
  CODE=$(curl -s -m 20 -o /dev/null -w "%{http_code}" -T /tmp/from_phone.txt "http://127.0.0.1:$PORT/$TOKEN/up?dir=%2Fstorage%2Femulated%2F0%2FDownload%2FAetherTest&name=from_phone.txt")
  log "upload HTTP $CODE"
  curl -s -m 10 -o /tmp/dl.txt "http://127.0.0.1:$PORT/$TOKEN/dl?path=%2Fstorage%2Femulated%2F0%2FDownload%2FAetherTest%2Ffrom_phone.txt"
  log "download back: $(cat /tmp/dl.txt 2>/dev/null)"
  log "wrong token: $(curl -s -m 10 -o /dev/null -w '%{http_code}' "http://127.0.0.1:$PORT/bad/dl?path=%2Fsdcard")"
  log "path escape: $(curl -s -m 10 -o /dev/null -w '%{http_code}' "http://127.0.0.1:$PORT/$TOKEN/dl?path=%2Fdata%2Fdata%2Fcom.aether.one%2Fshared_prefs%2Faether.xml")"
fi
key KEYCODE_BACK; sleep 2; shot 25_files_after_upload

# ------------------------------------------------------------------ browser
page browser; shot 26_browser_page
tap_text "Wikipedia" 20; shot 27_browser_wikipedia
key KEYCODE_DPAD_DOWN; key KEYCODE_DPAD_DOWN; key KEYCODE_DPAD_RIGHT; key KEYCODE_DPAD_RIGHT; sleep 1; shot 28_browser_cursor
pss mem_3_browser_process $PKG:web
pss mem_3b_launcher_while_browsing $PKG
key KEYCODE_BACK; sleep 2; key KEYCODE_BACK; sleep 3
log "after closing browser: $(adb shell ps -A 2>/dev/null | grep -c "$PKG:web" ; adb shell ps 2>/dev/null | grep -c "$PKG:web") web process(es) left"

# ------------------------------------------------------------------ store
page store; shot 29_store
tap_text "Netflix" 6; shot 30_store_get_netflix; log "after GET: $(top)"; key KEYCODE_BACK; sleep 2

# ------------------------------------------------------------------ settings
page settings; shot 31_settings_top
tap_text "Sign in with Google" 6; shot 32_sign_in; log "sign-in opened: $(top)"; key KEYCODE_BACK; sleep 2
page settings; tap_text "Cast & mirror" 3; shot 33_cast_help; key KEYCODE_BACK
page settings; tap_text "Bluetooth & remotes" 4; log "bluetooth opened: $(top)"; key KEYCODE_BACK; sleep 2
page settings; tap_text "Date & time" 4; log "date opened: $(top)"; key KEYCODE_BACK; sleep 2
page settings; for i in 1 2 3 4 5; do key KEYCODE_DPAD_DOWN; done; tap_text "System update" 4; log "system update opened: $(top)"; shot 34_system_update; key KEYCODE_BACK; sleep 2
page settings; key KEYCODE_DPAD_DOWN; for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do key KEYCODE_DPAD_DOWN; done; sleep 1; shot 35_settings_bottom
tap_text "Clear cache" 2; tap_text "Reset" 3; shot 36_after_clear_cache
page settings; for i in $(seq 1 16); do key KEYCODE_DPAD_DOWN; done; for i in 1 2 3 4 5 6 7 8; do key KEYCODE_DPAD_RIGHT; done; tap_text "Factory reset TV" 2; shot 37_factory_confirm
tap_text "Continue" 4; log "factory reset screen: $(top)"; shot 38_factory_screen; key KEYCODE_BACK; sleep 2; key KEYCODE_BACK

log "backup and restore"
page settings; page settings; for i in $(seq 1 16); do key KEYCODE_DPAD_DOWN; done; for i in $(seq 1 10); do key KEYCODE_DPAD_LEFT; done; tap_text "Back up Aether" 4; shot 38b_backup_saved
uidump; grep -o 'Saved to:[^"]*' /tmp/u.xml | head -1 | sed 's/^/    /' >> "$OUT/steps.txt"
adb shell ls -l /sdcard/Download/Aether-backup.json >> "$OUT/steps.txt" 2>&1
key KEYCODE_BACK
tap_text "Restore backup" 4; shot 38c_restore_list; key KEYCODE_BACK

log "show from phone (any phone, iPhone too)"
page settings; page settings; key KEYCODE_DPAD_DOWN; key KEYCODE_DPAD_DOWN; tap_text "Show from phone" 4; shot 38d_show_from_phone
uidump; URL=$(grep -o 'http://[0-9.]*:[0-9]*/[a-z0-9]*' /tmp/u.xml | head -1); log "show URL: $URL"
if [ -n "$URL" ]; then
  PORT=$(echo "$URL" | sed -E 's#http://[^:]+:([0-9]+)/.*#\1#'); TOKEN=${URL##*/}
  adb forward tcp:$PORT tcp:$PORT
  CODE=$(curl -s -m 20 -o /dev/null -w "%{http_code}" -T /tmp/aethertest/photo.png "http://127.0.0.1:$PORT/$TOKEN/up?name=holiday.png")
  sleep 4; log "photo sent from phone: HTTP $CODE, now on screen: $(top)"; shot 38e_photo_on_tv
  key KEYCODE_BACK; sleep 1; key KEYCODE_BACK
fi

log "install a third-party app from a link"
page store; tap_text "Install from link" 3; typ "https://github.com/famybhatt2610/AetherOne/releases/download/latest/AetherOne.apk"; tap_text "Download" 25
log "after download: $(top)"; shot 38f_install_from_link; key KEYCODE_BACK; sleep 2; key KEYCODE_BACK

log "probing system settings screens on this TV"
for a in android.settings.SETTINGS android.settings.WIFI_SETTINGS android.settings.BLUETOOTH_SETTINGS android.settings.DISPLAY_SETTINGS \
         android.settings.SOUND_SETTINGS android.settings.DATE_SETTINGS android.settings.LOCALE_SETTINGS android.settings.INPUT_METHOD_SETTINGS \
         android.settings.ACCESSIBILITY_SETTINGS android.settings.INTERNAL_STORAGE_SETTINGS android.settings.MANAGE_APPLICATIONS_SETTINGS \
         android.settings.SYNC_SETTINGS android.settings.ADD_ACCOUNT_SETTINGS android.settings.DEVICE_INFO_SETTINGS android.settings.SYSTEM_UPDATE_SETTINGS \
         android.settings.DREAM_SETTINGS android.settings.SECURITY_SETTINGS android.settings.PRIVACY_SETTINGS android.settings.CAST_SETTINGS \
         android.settings.APPLICATION_DEVELOPMENT_SETTINGS android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION android.settings.MANAGE_UNKNOWN_APP_SOURCES \
         android.settings.FACTORY_RESET android.settings.TV_INPUT_SETTINGS com.google.android.finsky.VIEW_MY_DOWNLOADS; do
  r=$(adb shell cmd package query-activities --brief -a $a 2>/dev/null | tr -d '\r' | grep -v "^$" | grep -v "activities found" | head -2 | tr '\n' ' ')
  echo "$a => ${r:-NONE}" >> "$OUT/settings_intents.txt"
done
adb shell dumpsys package com.android.tv.settings 2>/dev/null | grep -iE "reset|factory" | head -20 > "$OUT/tv_settings_reset_activities.txt"

# ------------------------------------------------------------------ phone setup + weather
page settings; page settings; tap_text "Set up from phone" 4; shot 39_phone_setup_qr
uidump; URL=$(grep -o 'http://[0-9.]*:8765/[a-z0-9]*' /tmp/u.xml | head -1); log "phone setup URL: $URL"
if [ -n "$URL" ]; then
  TOKEN=${URL##*/}; adb forward tcp:8765 tcp:8765
  curl -s -m 10 -d "form=1&ai_provider=free&title=boss&name=Jarvis&lang=auto&city=Mumbai&greet=on" "http://127.0.0.1:8765/$TOKEN/save" > "$OUT/phone_save_response.html"
  log "phone setup saved: $(grep -o 'Saved[^<]*' "$OUT/phone_save_response.html")"
fi
sleep 8
ask "weather%stomorrow" 40_weather_tomorrow 10
page home; sleep 4; shot 41_home_with_weather

# ------------------------------------------------------------------ HOME button
adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1; sleep 5
key KEYCODE_HOME; sleep 5; log "HOME (default role only): $(top)"
ADDON="$(dirname "$APK")/AetherHomeButton.apk"
log "add-on: $( [ -f "$ADDON" ] && adb install -r "$ADDON" 2>&1 | tail -1 || echo missing)"
adb shell am start -n com.aether.one.home/.SetupActivity >/dev/null 2>&1; sleep 4; shot 42a_home_addon_setup; key KEYCODE_BACK
adb shell settings put secure enabled_accessibility_services com.aether.one.home/.HomeButtonService
adb shell settings put secure accessibility_enabled 1
sleep 4; adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1; sleep 5
key KEYCODE_HOME; sleep 6; log "HOME with fix: $(top)"; shot 42_home_button_fix

# ------------------------------------------------------------------ every TV size
log "every TV size: resolution and density"
for cfg in "1280x720 213 720p" "1920x1080 160 1080p-160dpi" "1920x1080 240 1080p-240dpi" "3840x2160 640 4k" "3840x2160 320 4k-320dpi"; do
  set -- $cfg
  adb shell wm size $1; adb shell wm density $2; sleep 4
  adb shell am force-stop $PKG; sleep 2
  adb shell am start -n $PKG/.MainActivity --es page home >/dev/null 2>&1; sleep 10
  shot_small "size_$3_home"
  page apps; shot_small "size_$3_apps"
  [ "$3" = "4k" ] && { page home; sleep 4; pss mem_6_4k_home $PKG; }
done
adb shell wm size reset; adb shell wm density reset; sleep 4

# ------------------------------------------------------------------ memory + crashes
adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1; sleep 15
pss mem_4_background $PKG
log "home screen copies in memory: $(grep -m1 -o 'Activities: *[0-9]*' "$OUT/mem_4_background.txt")"
page home; sleep 5; pss mem_5_home_again $PKG
adb logcat -d > "$OUT/logcat_full.txt" 2>&1
adb logcat -d -b crash > "$OUT/crash_buffer.txt" 2>&1
grep -iE "play ?protect|PackageVerif|VerifyApps|verifier" "$OUT/logcat_full.txt" | grep -i "aether" | head -40 > "$OUT/play_protect_log.txt"
grep -n -A30 "FATAL EXCEPTION" "$OUT/logcat_full.txt" | grep -B3 -A30 "$PKG" > "$OUT/crashes_aether.txt"
grep -n "ANR in $PKG" "$OUT/logcat_full.txt" > "$OUT/anr_aether.txt"
grep -E "$PKG|AndroidRuntime|System.err" "$OUT/logcat_full.txt" | grep -iE "exception|fatal|error" | head -120 > "$OUT/errors_aether.txt"
if [ -s "$OUT/crashes_aether.txt" ] || [ -s "$OUT/anr_aether.txt" ]; then echo CRASH > "$OUT/RESULT"; else echo NO_CRASH > "$OUT/RESULT"; fi
log "result: $(cat "$OUT/RESULT")"
exit 0
