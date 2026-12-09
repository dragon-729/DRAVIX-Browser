#!/usr/bin/env bash
# Frame statistics from the system while you use the app (scroll, switch tabs, open menus).
# Usage: tests/performance/jank.sh [seconds=30]
set -euo pipefail
PKG=com.dravix.browser
adb shell dumpsys gfxinfo "$PKG" reset >/dev/null
echo "Use the app now for ${1:-30} seconds..."
sleep "${1:-30}"
adb shell dumpsys gfxinfo "$PKG" | tr -d '\r' | grep -E "Total frames rendered|Janky frames|50th percentile|90th percentile|95th percentile|99th percentile"
