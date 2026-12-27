#!/bin/bash

set -euo pipefail

package="$1"
newApk="$2"
previousApk="${3:-}"

launchAndCheck() {
    adb logcat -b all -c || true
    adb shell monkey -p "$package" -c android.intent.category.LAUNCHER 1
    sleep 30
    if ! adb shell pidof "$package"; then
        echo "App is not running after launch"
        adb logcat -b crash -d
        exit 1
    fi
    crashes=$(adb logcat -b crash -d)
    if grep -qF "$package" <<< "$crashes"; then
        echo "App crashed after launch"
        echo "$crashes"
        exit 1
    fi
}

if [ -n "$previousApk" ]; then
    adb install "$previousApk"
    launchAndCheck
    adb shell am force-stop "$package"
fi

adb install -r "$newApk"
launchAndCheck
adb shell dumpsys package "$package" | grep -E "versionCode|versionName"
