# DRAVIX performance engineering (Android)

Rule: no number below is a target until a baseline has been **measured** on reference hardware. Nothing has been measured yet,
because the app has not been built or run. Fill the table in from real runs before setting any goals.

## What the app does for performance (written, not yet measured)

| Area | Mechanism |
|---|---|
| Startup | Room, DataStore and the ad-block engine are created lazily/off the main thread; non-active restored tabs create no WebView; filter lists load from a binary cache; history trimming runs every 50 visits |
| Tab memory | WebViews are created lazily. Background tabs beyond a memory-class based budget, tabs idle for 10 minutes, and (under system memory warnings) all but the active tab are suspended: state saved, WebView destroyed, restored on selection. Loading tabs and warning pages are never suspended; the idle sweep is skipped while audio may be playing |
| Crash recovery | Renderer process crash/kill no longer kills the app: the tab shows a reload page; the session is saved continuously so an app crash restores the tabs; the last uncaught exception is kept in a local file |
| UI | Page-progress updates are throttled to 10% steps to avoid recomposing the UI on every tick |
| Network filtering | Token-indexed rules; list updates use ETag so unchanged lists cost almost nothing |
| Database | Index on history time; newest-history query is limited to 500 rows |

Limitations: WebView shares **one renderer process** across all tabs, so a renderer kill affects every tab; per-tab CPU/memory limits are not available; cache size cannot be configured; background-tab suspension cannot know whether a page is playing media (only a global audio check).

## How to measure

1. **In the app: menu > Diagnostics.** Live numbers for this run: startup timeline, memory, tabs (open / live WebViews), ad-block check latency (p50/p95/max), page-load times, WebView creation time, frame times and jank, renderer crashes, last crash. "Copy report" puts the text on the clipboard for sharing.
2. **Perfetto / Android Studio profiler.** Trace sections: `AdBlock.readCache`, `AdBlock.parse`, `AdBlock.build`. The build is `profileable`.
3. **Scripts (real device over adb):** `tests/performance/startup.sh` (cold/warm start, median), `memory.sh` (long-session memory CSV including WebView renderer processes), `jank.sh` (system frame statistics).
4. **Macrobenchmark** (device only): `./gradlew -Pdravix.benchmark=true :benchmark:connectedBenchmarkAndroidTest` for startup timing, and `BaselineProfileGenerator` to create a baseline profile (copy the result to `app/src/main/baseline-prof.txt`). UI interaction, tab-switch and page-load benchmarks are not written yet.
5. **Battery:** `adb shell dumpsys batterystats --reset`, use the app for a fixed scenario, then `adb shell dumpsys batterystats com.dravix.browser`. Not scripted yet.

Run on a release-like build (`benchmark` build type or release), with the filter lists already downloaded, the same pages, the device charged and cool, and record the device model and Android/WebView version.

## Baseline (to be filled in from real runs)

| Metric | Reference device | Result |
|---|---|---|
| Cold start (ms, median of 10) | not measured | not measured |
| Warm start (ms, median of 10) | not measured | not measured |
| Ad-block check p95 (us) | not measured | not measured |
| Engine build with / without cache (ms) | not measured | not measured |
| App + renderer PSS, 1 / 5 / 10 tabs (MB) | not measured | not measured |
| Janky frames while scrolling (%) | not measured | not measured |
| 30-minute session: memory growth, crashes | not measured | not measured |
| Battery per hour of browsing (%) | not measured | not measured |
