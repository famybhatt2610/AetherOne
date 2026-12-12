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

adb logcat -c
log "installing"
adb install -r -g "$APK" > "$OUT/install.txt" 2>&1
adb shell pm grant $PKG android.permission.RECORD_AUDIO >> "$OUT/install.txt" 2>&1
cat "$OUT/install.txt"
adb shell am start -W -n $PKG/.MainActivity > "$OUT/start_time.txt" 2>&1
sleep 4; shot 01_first_launch
sleep 6; shot 01b_home_app_prompt          # app asks Android to become the Home app
adb shell uiautomator dump /sdcard/ui_prompt.xml >/dev/null 2>&1; adb pull /sdcard/ui_prompt.xml "$OUT/ui_home_prompt.xml" >/dev/null 2>&1
key KEYCODE_BACK
# accept the role from the shell (same as the user choosing Aether One)
adb shell cmd role add-role-holder --user 0 android.app.role.HOME $PKG >> "$OUT/install.txt" 2>&1 || \
  adb shell cmd package set-home-activity $PKG/.MainActivity >> "$OUT/install.txt" 2>&1
sleep 8
pss mem_1_home_idle

log "HOME key -> should stay on Aether One"
key KEYCODE_HOME; sleep 4; shot 02_after_home_key
adb shell dumpsys activity activities 2>/dev/null | grep -m3 -E "ResumedActivity" | tr -d '\r' > "$OUT/top_after_home.txt"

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
home; key KEYCODE_DPAD_DOWN; key KEYCODE_DPAD_DOWN; key KEYCODE_DPAD_DOWN; sleep 2; shot 12_grid_focus
key KEYCODE_DPAD_RIGHT; key KEYCODE_DPAD_RIGHT; shot 13_grid_moved
key KEYCODE_MENU; sleep 2; shot 14_app_options; key KEYCODE_BACK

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
