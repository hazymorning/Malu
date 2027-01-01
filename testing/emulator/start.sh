#!/usr/bin/env bash
# Installs the release app on a fresh Android 15, signed with a key that is thrown away, and starts it twice: as new,
# and signed in with a dashboard at an address nobody answers at. It fails if Android did not compile the app with its
# profile, or if the app crashes or hangs. What the screen showed is kept in the folder screens.
# Usage: start.sh app-release-unsigned.apk
set -euo pipefail

apk=$1
app=io.github.hazymorning.zuhause
image='system-images;android-35;default;x86_64'
sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
avdmanager="$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager"
tools="$ANDROID_HOME/build-tools/36.0.0"
adb="$ANDROID_HOME/platform-tools/adb"
work=$(mktemp -d)
export ANDROID_AVD_HOME="$work/avd"
mkdir -p "$ANDROID_AVD_HOME" screens

fail() {
  echo "::error::$1"
  "$adb" logcat -d -t 400
  exit 1
}

"$sdkmanager" emulator platform-tools 'build-tools;36.0.0' "$image" < <(yes) > /dev/null
"$avdmanager" create avd --force --name malu --package "$image" --device pixel_6 < <(echo no) > /dev/null

keytool -genkeypair -keystore "$work/key.p12" -storetype PKCS12 -storepass throwaway -alias test -dname CN=test -keyalg RSA
"$tools/zipalign" -p -f 4 "$apk" "$work/aligned.apk"
"$tools/apksigner" sign --ks "$work/key.p12" --ks-pass pass:throwaway --out "$work/malu.apk" "$work/aligned.apk"

"$ANDROID_HOME/emulator/emulator" -avd malu -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics \
  -gpu swiftshader_indirect > "$work/emulator.log" 2>&1 &
emulator=$!
trap 'kill "$emulator"' EXIT
timeout 600 "$adb" wait-for-device shell 'until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 1; done' ||
  { tail -20 "$work/emulator.log"; exit 1; }
# As an update installs, whole and at once: an incremental install, adb's own choice, compiles nothing.
"$adb" install --no-incremental "$work/malu.apk"

compiled=$("$adb" shell dumpsys package dexopt | grep -A 4 -F "[$app]" || true)
echo "$compiled"
grep -q 'status=speed-profile' <<< "$compiled" || fail "Android did not compile the app with its profile."

# Starts the app, taps it, as only an app that is asked for an answer can be found to hang, and looks at the log.
start() {
  "$adb" logcat -c
  "$adb" shell am start -W -n "$app/io.github.hazymorning.malu.MainActivity"
  sleep 10
  "$adb" shell input tap 540 1200
  sleep 10
  "$adb" exec-out screencap -p > "screens/$1.png"
  "$adb" shell pidof "$app" > /dev/null || fail "$1: the app is gone."
  ! "$adb" logcat -d -b crash | grep -F -e "$app" -e webview || fail "$1: the app or its page crashed."
  ! "$adb" logcat -d | grep -F "ANR in $app" || fail "$1: the app hangs."
}

start new

# The files belong to the app like those it made itself, with the same owner and security context.
"$adb" shell am force-stop "$app"
# A phone that has only just started may drop the connection, and what is asked of it at that moment with it.
for _ in 1 2 3; do "$adb" wait-for-device root && break; sleep 5; done
sleep 5
"$adb" wait-for-device push "$(dirname "$0")/signed-in" /data/local/tmp > /dev/null
"$adb" shell "cd /data/data/$app && cp -r /data/local/tmp/signed-in/* . &&
  chown -R \$(stat -c %u:%g files) files no_backup && chcon -R \$(stat -c %C files) files no_backup"
start signed-in
