#!/usr/bin/env bash
# Installs the APK on the CI emulator, opens every screen, saves screenshots
# and fails if the app crashed.
set -u
APK=dist/SyriaJobsFinder.apk
PKG=com.syriajobs.finder
OUT=e2e
mkdir -p $OUT
adb install -r "$APK"
adb logcat -c
shot() { sleep "$2"; adb exec-out screencap -p > "$OUT/$1.png"; echo "shot $1"; }
start() { adb shell am start -n $PKG/.MainActivity "$@" > /dev/null; }

start;                                   shot 01-home 45
start --es tab search;                   shot 02-search 6
adb shell input text "MEAL"; sleep 3; adb shell input keyevent 4; shot 03-search-meal 3
start --es tab categories;               shot 04-categories 5
start --es tab sources;                  shot 05-sources 5
start --es tab settings;                 shot 06-settings 4
start --ez first_job true;               shot 07-detail 10
# Arabic UI
adb shell am force-stop $PKG
adb shell "run-as $PKG true" 2>/dev/null
adb shell cmd locale set-app-locales $PKG --locales ar 2>/dev/null || adb shell "setprop persist.sys.locale ar; setprop ctl.restart zygote"
sleep 8
start;                                   shot 08-home-ar 25
start --es tab search;                   shot 09-search-ar 5

adb logcat -d > $OUT/logcat.txt
if grep -E "FATAL EXCEPTION|AndroidRuntime: Process: $PKG" $OUT/logcat.txt; then
  echo "APP CRASHED"; grep -A40 "FATAL EXCEPTION" $OUT/logcat.txt | head -80; exit 1
fi
echo "no crash"
