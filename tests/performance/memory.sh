#!/usr/bin/env bash
# Samples memory of DRAVIX and WebView renderer processes into a CSV, for long-session stability runs.
# Usage: tests/performance/memory.sh [minutes=30] [interval_seconds=10]
# Close other apps that use Android System WebView first: their renderer processes are counted too.
set -euo pipefail
PKG=com.dravix.browser
MINUTES="${1:-30}"
INTERVAL="${2:-10}"
OUT="memory_$(date +%Y%m%d_%H%M%S).csv"
echo "seconds,app_pss_kb,webview_renderer_pss_kb" > "$OUT"

pss_sum() { # $1 = text to look for on a "Total PSS by process" line
  echo "$DUMP" | awk -v pat="$1" '/^ *[0-9][0-9,]*K: / { n = $1; gsub(/[,K:]/, "", n); if (index($0, pat) > 0) s += n } END { print s + 0 }'
}

END=$((SECONDS + MINUTES * 60))
START=$SECONDS
while [ "$SECONDS" -lt "$END" ]; do
  DUMP=$(adb shell dumpsys meminfo | tr -d '\r')
  echo "$((SECONDS - START)),$(pss_sum ": $PKG "),$(pss_sum "sandboxed_process")" | tee -a "$OUT"
  sleep "$INTERVAL"
done
echo "written to $OUT"
