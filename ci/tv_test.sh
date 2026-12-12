#!/bin/bash
# Real-device style test of Aether One on an Android TV / Google TV emulator.
# Usage: tv_test.sh <apk> <output-dir>
APK="$1"; OUT="$2"; mkdir -p "$OUT"
PKG=com.aether.one
log()  { echo "[$(date +%T)] $*" | tee -a "$OUT/steps.txt"; }
shot() { adb exec-out screencap -p > "$OUT/$1.png" 2>/dev/null; log "screenshot $1"; }
key()  { adb shell input keyevent "$@"; sleep 1; }
typ()  { adb shell input text "$1"; sleep 1; }
home() { adb shell am start -n $PKG/.MainActivity >/dev/null 2>&1; sleep 3; }   # singleTask -> focus on TALK
pss()  { adb shell dumpsys meminfo $PKG > "$OUT/$1.txt" 2>&1; local v; v=$(grep -m1 -E "TOTAL PSS:|^ *TOTAL " "$OUT/$1.txt" | awk '{for(i=1;i<=NF;i++) if($i ~ /^[0-9]+$/){print $i; exit}}'); log "memory $1: ${v:-?} KB PSS"; echo "$1 ${v:-?}" >> "$OUT/memory_summary.txt"; }
uidump() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml /tmp/u.xml >/dev/null 2>&1; }
tap_text() {   # tap the on-screen element with this exact text, like a user would
  uidump
  local xy; xy=$(python3 - "$1" <<'PY'
import re, sys
t = sys.argv[1]
try: s = open('/tmp/u.xml', encoding='utf-8').read()
except Exception: sys.exit()
for n in re.findall(r'<node[^>]*>', s):
    if 'text="%s"' % t in n:
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        if b:
            x1, y1, x2, y2 = map(int, b.groups()); print((x1 + x2) // 2, (y1 + y2) // 2); break
PY
)
  if [ -n "$xy" ]; then adb shell input tap $xy; log "tapped '$1' at $xy"; else log "text '$1' not found on screen"; fi
  sleep 2
}
focusinfo() {  # which element has focus / is selected
  uidump
  python3 - <<'PY' | tee -a "$OUT/steps.txt"
import re
try: s = open('/tmp/u.xml', encoding='utf-8').read()
except Exception: s = ''
for n in re.findall(r'<node[^>]*>', s):
    if 'focused="true"' in n or ('selected="true"' in n and 'com.aether.one' in n):
        t = re.search(r'text="([^"]*)"', n); c = re.search(r'class="([^"]*)"', n)
        state = 'focused' if 'focused="true"' in n else 'selected'
        print('    %s: %s %r' % (state, c.group(1) if c else '?', t.group(1) if t else ''))
PY
}
ask()  { home; key KEYCODE_DPAD_RIGHT; key KEYCODE_DPAD_CENTER; sleep 2; typ "$1"; key KEYCODE_ENTER; sleep "${3:-6}"; shot "$2"; }

log "waiting for boot"
adb wait-for-device
for i in $(seq 1 200); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break; sleep 3; done
# The package manager can come up after boot_completed on slow Google TV images
for i in $(seq 1 100); do adb shell pm path android 2>/dev/null | grep -q package: && break; sleep 3; done
log "system ready"
{ echo "android=$(adb shell getprop ro.build.version.release)"; echo "sdk=$(adb shell getprop ro.build.version.sdk)";
  echo "model=$(adb shell getprop ro.product.model)"; echo "characteristics=$(adb shell getprop ro.build.characteristics)";
  adb shell pm list features | grep -iE "leanback|television"; } | tr -d '\r' > "$OUT/device.txt"
cat "$OUT/device.txt"
sleep 30
shot 00_stock_tv_home
for p in com.google.android.apps.tv.launcherx com.google.android.tvlauncher; do
  v=$(adb shell dumpsys meminfo $p 2>/dev/null | grep -m1 -E "TOTAL PSS:|^ *TOTAL " | awk '{for(i=1;i<=NF;i++) if($i ~ /^[0-9]+$/){print $i; exit}}')
  [ -n "$v" ] && echo "$p $v" >> "$OUT/stock_launcher_memory.txt" && log "stock launcher $p: $v KB PSS"
done

adb logcat -c
log "installing"
adb install -r -g "$APK" > "$OUT/install.txt" 2>&1
adb shell pm grant $PKG android.permission.RECORD_AUDIO >> "$OUT/install.txt" 2>&1
cat "$OUT/install.txt"
adb shell am start -W -n $PKG/.MainActivity > "$OUT/start_time.txt" 2>&1
sleep 4; shot 01_first_launch
sleep 6; shot 01b_home_app_prompt          # app asks Android to become the Home app
log "accepting the system 'default home app' prompt like a user"
tap_text "Aether One"
tap_text "Set as default"
sleep 3; shot 01c_after_accept
adb shell cmd role get-role-holders --user 0 android.app.role.HOME > "$OUT/home_role_holder.txt" 2>&1
log "HOME role holder: $(tr -d '\r\n' < "$OUT/home_role_holder.txt")"
sleep 5
pss mem_1_home_idle

log "HOME key -> should open Aether One"
adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1; sleep 5
key KEYCODE_HOME; sleep 5; shot 02_after_home_key
adb shell dumpsys activity activities 2>/dev/null | grep -m1 -E "ResumedActivity" | tr -d '\r' > "$OUT/top_after_home.txt"
log "HOME with default-home only: $(cat "$OUT/top_after_home.txt")"
log "switching on the optional Google TV HOME-button fix (what the user does once in Accessibility)"
adb shell settings put secure enabled_accessibility_services $PKG/$PKG.HomeButtonService
adb shell settings put secure accessibility_enabled 1
sleep 4
adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1; sleep 5
key KEYCODE_HOME; sleep 6; shot 02b_home_key_with_fix
adb shell dumpsys activity activities 2>/dev/null | grep -m1 -E "ResumedActivity" | tr -d '\r' > "$OUT/top_after_home_fix.txt"
log "HOME with fix: $(cat "$OUT/top_after_home_fix.txt")"

log "typed commands"
ask "what%stime%sis%sit" 03_cmd_time 5
ask "volume%s30%skaro" 04_cmd_hinglish_volume 4
ask "status%sreport" 05_cmd_status 6
ask "set%sa%stimer%sfor%s10%sseconds" 06_cmd_timer 3
sleep 12; shot 07_timer_fired

log "free AI chat"
ask "Introduce%syourself%sin%sone%sshort%ssentence" 08_ai_chat 30
ask "switch%sto%squiz%smode" 09_mode_quiz 5
ask "assistant%smode" 10_mode_back 5

log "free AI image"
ask "draw%sa%sneon%stiger%sin%sthe%srain" 11_ai_image_wait 70
pss mem_2_with_image
key KEYCODE_BACK; sleep 2

log "app grid + options"
home; focusinfo
key KEYCODE_DPAD_DOWN; focusinfo
key KEYCODE_DPAD_DOWN; focusinfo
sleep 1; shot 12_grid_focus
key KEYCODE_DPAD_RIGHT; key KEYCODE_DPAD_RIGHT; focusinfo; shot 13_grid_moved
key KEYCODE_MENU; sleep 2; shot 14_app_options; uidump; grep -o 'text="[^"]*"' /tmp/u.xml | head -12 | tr '\n' ' ' >> "$OUT/steps.txt"; echo >> "$OUT/steps.txt"
key KEYCODE_BACK

log "phone setup (QR + real form post)"
home; for i in 1 2 3 4; do key KEYCODE_DPAD_RIGHT; done; key KEYCODE_DPAD_CENTER; sleep 3; shot 15_phone_qr
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml "$OUT/ui_phone.xml" >/dev/null 2>&1
URL=$(grep -o 'http://[0-9.]*:[0-9]*/[a-z0-9]*' "$OUT/ui_phone.xml" | head -1)
log "phone URL on screen: $URL"
if [ -n "$URL" ]; then
  PORT=$(echo "$URL" | sed -E 's#http://[^:]+:([0-9]+)/.*#\1#'); TOKEN=${URL##*/}
  adb forward tcp:$PORT tcp:$PORT
  curl -s -m 10 "http://127.0.0.1:$PORT/$TOKEN" > "$OUT/phone_page.html"; log "phone page bytes: $(wc -c < "$OUT/phone_page.html")"
  curl -s -m 10 -o /dev/null -w "%{http_code}" "http://127.0.0.1:$PORT/wrongtoken" > "$OUT/phone_wrong_token_code.txt"
  curl -s -m 10 -d "form=1&ai_provider=free&title=boss&name=Jarvis&lang=auto&city=Mumbai&greet=on" "http://127.0.0.1:$PORT/$TOKEN/save" > "$OUT/phone_save_response.html"
  sleep 6; shot 16_after_phone_save
  ask "what%sis%sthe%sweather" 17_weather_mumbai 10
fi

log "setup screen"
home; for i in 1 2 3 4 5; do key KEYCODE_DPAD_RIGHT; done; key KEYCODE_DPAD_CENTER; sleep 3; shot 18_setup; key KEYCODE_BACK

log "memory when another app is open"
adb shell am start -a android.settings.SETTINGS >/dev/null 2>&1; sleep 15
pss mem_3_background
home; sleep 5; shot 19_back_home
pss mem_4_home_again

log "crash / ANR check"
adb logcat -d > "$OUT/logcat_full.txt" 2>&1
adb logcat -d -b crash > "$OUT/crash_buffer.txt" 2>&1
grep -n -A25 "FATAL EXCEPTION" "$OUT/logcat_full.txt" | grep -B2 -A25 "$PKG" > "$OUT/crashes_aether.txt"
grep -n "ANR in $PKG" "$OUT/logcat_full.txt" > "$OUT/anr_aether.txt"
grep -E "AetherOne|$PKG|AndroidRuntime" "$OUT/logcat_full.txt" | grep -iE "error|exception|fatal" | head -80 > "$OUT/errors_aether.txt"
if [ -s "$OUT/crashes_aether.txt" ]; then echo CRASH > "$OUT/RESULT"; else echo NO_CRASH > "$OUT/RESULT"; fi
log "result: $(cat "$OUT/RESULT")"
exit 0
