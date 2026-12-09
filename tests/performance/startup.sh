#!/usr/bin/env bash
# Start-up time of DRAVIX on a connected device (adb).
# Usage: tests/performance/startup.sh [runs=10] [cold|warm]
# Cold: the process is killed before each run. Warm: the app is already running and only the activity is started.
# Record the device model, Android version, battery/thermal state and whether the filter lists were already downloaded.
set -euo pipefail
PKG=com.dravix.browser
ACT="$PKG/.MainActivity"
RUNS="${1:-10}"
MODE="${2:-cold}"
adb get-state >/dev/null

if [ "$MODE" = warm ]; then adb shell am start -n "$ACT" >/dev/null; sleep 4; fi
times=()
for i in $(seq 1 "$RUNS"); do
  if [ "$MODE" = cold ]; then adb shell am force-stop "$PKG"; else adb shell input keyevent KEYCODE_HOME; fi
  sleep 2
  t=$(adb shell am start -W -n "$ACT" | tr -d '\r' | awk '/TotalTime/ {print $2}')
  echo "run $i: ${t} ms"
  times+=("$t")
done
printf '%s\n' "${times[@]}" | sort -n | awk '{a[NR]=$1} END {print "median:", a[int((NR+1)/2)], "ms   min:", a[1], "ms   max:", a[NR], "ms"}'
