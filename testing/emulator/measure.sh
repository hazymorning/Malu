#!/usr/bin/env bash
# Measures cold starts of the last release and of this build, signed in at the test home: measure.sh app-release-unsigned.apk
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
apk=$1
app=io.github.hazymorning.zuhause
image='system-images;android-35;default;x86_64'
sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
avdmanager="$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager"
tools="$ANDROID_HOME/build-tools/36.0.0"
export ADB="$ANDROID_HOME/platform-tools/adb"
adb=$ADB
work=$(mktemp -d)
export ANDROID_AVD_HOME="$work/avd"
mkdir -p "$ANDROID_AVD_HOME" screens

"$sdkmanager" emulator platform-tools 'build-tools;36.0.0' "$image" < <(yes) > /dev/null
"$avdmanager" create avd --force --name malu --package "$image" --device pixel_6 < <(echo no) > /dev/null
keytool -genkeypair -keystore "$work/key.p12" -storetype PKCS12 -storepass throwaway -alias test -dname CN=test -keyalg RSA
sign() {
  "$tools/zipalign" -p -f 4 "$1" "$work/aligned.apk"
  "$tools/apksigner" sign --ks "$work/key.p12" --ks-pass pass:throwaway --out "$2" "$work/aligned.apk"
}
curl -fsSL -o "$work/released.apk" https://github.com/hazymorning/Malu/releases/download/v0.4.0/Malu-0.4.0.apk
sign "$work/released.apk" "$work/old.apk"
sign "$apk" "$work/new.apk"

"$ANDROID_HOME/emulator/emulator" -avd malu -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics -cores 4 -memory 4096 \
  -gpu swiftshader_indirect > "$work/emulator.log" 2>&1 &
emulator=$!
trap 'kill "$emulator"' EXIT
timeout 600 "$adb" wait-for-device shell 'until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 1; done'
"$adb" shell cmd wifi connect-network AndroidWifi open || true
sleep 20
"$adb" shell dumpsys connectivity | grep -E "Active default network|NetworkAgentInfo" | cut -c1-300 | head -5

shot() { "$adb" exec-out screencap -p > "screens/$1.png"; }
trouble() { shot "trouble-$1"; python3 "$here/ui.py" show; "$adb" logcat -d -t 300; exit 1; }
open() { "$adb" shell am start -W -n "$app/io.github.hazymorning.malu.MainActivity" "$@"; }

"$adb" install --no-incremental "$work/old.apk"
open
python3 "$here/ui.py" tap server-address 60 || trouble address
"$adb" shell input text 10.0.2.2:8123
sleep 1
"$adb" shell input keyevent 66
for step in 1 2 3 4 5 6 7 8 9 10 11 12; do
  sleep 4
  shot "sign-in-$step"
  if python3 "$here/ui.py" wait start-malu 1; then break; fi
  python3 "$here/ui.py" tap Confirm 1 || true
done
python3 "$here/ui.py" tap Confirm 3 || true
python3 "$here/ui.py" tap start-malu 20 || trouble sign-in
sleep 25
shot dashboard-old

starts() {
  local name=$1 count=$2
  for turn in $(seq 1 "$count"); do
    "$adb" shell input keyevent HOME
    sleep 1.5
    "$adb" shell am force-stop "$app"
    sleep 1.5
    python3 "$here/home.py" light.bed_light > /dev/null || true
    "$adb" logcat -c
    open > /dev/null
    for _ in $(seq 1 30); do
      "$adb" logcat -d -s ActivityTaskManager | grep -q "Fully drawn $app" && break
      sleep 0.3
    done
    sleep 1
    echo "==== start $turn" >> "screens/$name.log"
    "$adb" logcat -d -v epoch | grep -E "MaluStart|Displayed $app|Fully drawn $app" >> "screens/$name.log" || true
  done
  shot "$name"
  # What the user sees, and what the phone does meanwhile.
  for turn in 1 2; do
    "$adb" shell input keyevent HOME
    sleep 1.5
    "$adb" shell am force-stop "$app"
    python3 "$here/home.py" light.bed_light || true
    "$adb" shell "screenrecord --time-limit 7 /sdcard/film.mp4" &
    local film=$!
    sleep 2
    open > /dev/null
    wait "$film"
    "$adb" pull /sdcard/film.mp4 "screens/$name-$turn.mp4" > /dev/null
  done
  "$adb" shell input keyevent HOME
  sleep 1.5
  "$adb" shell am force-stop "$app"
  "$adb" shell "perfetto -o /data/misc/perfetto-traces/start.pftrace -t 8s -b 96mb -a $app sched freq idle am wm gfx view binder_driver dalvik res webview" &
  local trace=$!
  sleep 2.5
  open > /dev/null
  wait "$trace"
  "$adb" pull /data/misc/perfetto-traces/start.pftrace "screens/$name.pftrace" > /dev/null || true
}

"$adb" root > /dev/null
sleep 4
"$adb" wait-for-device
starts old 12
"$adb" install -r --no-incremental "$work/new.apk"
open
sleep 15
starts new 12
"$adb" logcat -d -b crash | tail -50
python3 "$here/times.py" screens
