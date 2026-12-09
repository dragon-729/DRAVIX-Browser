# DRAVIX Browser

Chromium-based browser for Android (Kotlin, Jetpack Compose, system WebView) and Windows 10/11 (C++, CEF). Goal: Brave-class features and a smooth UI, with a violet palette taken from the logo.

## Project status at a glance

| | Android | Windows (CEF) |
|---|---|---|
| Phase 1 shell, address bar, tabs | written, **not built or run** | **not started** |
| Phase 2 bookmarks, history, downloads, settings | written, not run | not started |
| Phase 3 ad and tracker blocking | written, not run | not started |
| Phase 4 privacy and security | written, not run | not started |
| Phase 5 performance work and tooling | written, **nothing measured** | not started |
| Phase 6 backup, bookmark import/export | written, not run | not started |
| Phase 6 sync, extensions | **specification / study only** | not started |
| Phase 7 security review, signed release workflow, test plan | written; **review is self-review, tests not run** | not started |

**This is not a finished product.** It has never been compiled or run on a device, the Windows browser does not exist, and the compatibility, performance and security results are still to be produced (see docs/). Treat every "written" above as "source exists", not "works".

## Status

Nothing here has been compiled or run yet. Source and unit tests are written; the first GitHub Actions build will show real compile errors.

### Phase 1 (Android)
Address bar, back/forward/reload, multi-tab with lazy WebViews, tab switcher, home screen, logo and launcher icon. Windows CEF shell: **pending**.

### Phase 2 (Android), written
| Feature | Notes |
|---|---|
| Bookmarks | Room database; add/remove from menu, list screen, newest bookmarks become home-screen shortcuts |
| History | Recorded per page visit, capped at 5000 entries, delete one or clear all |
| Downloads | System DownloadManager (notifications included); list screen with progress, open, cancel, remove |
| Settings | Search engine (DuckDuckGo, Brave, Google, Bing), theme, custom home page (DataStore) |
| Tab management | Duplicate tab, reopen closed tab (last 10), close all, session restore after restart |
| Links from other apps | http(s) links open in DRAVIX |

Pending from the Phase 2 list: **tab groups**, custom search engines, bookmark import/export, download pause/resume, per-site settings.

### Phase 3 (Android), written
| Feature | Notes |
|---|---|
| Network filtering | Native engine in `adblock/`: Adblock Plus / EasyList syntax (`||`, `\|`, `*`, `^`, `@@`, `$third-party`, `$domain=`, type options, `$important`), token-indexed matching, runs in `shouldInterceptRequest` |
| EasyList + EasyPrivacy | Downloaded over HTTPS (not bundled), auto-updated when older than 5 days, manual "Update now" |
| Custom subscriptions and own rules | Add any https list URL; write your own rules in the dashboard |
| Element hiding | Site-specific `##` rules always; generic rules in Strict (capped at 6000 selectors); selectors are validated and escaped before injection |
| Levels | Standard, Strict (adds generic hiding), Custom (choose hiding options) |
| Per-site control | Shield in the address bar: on/off per site, blocked count for the page |
| Dashboard | All-time and session counts, top blocked domains, rules loaded, lists, allowed sites |
| Built-in starter rules | ~30 well-known third-party ad/tracker domains, active before lists are downloaded |

Known limits: regex rules, scriptlets, `$redirect`/`$csp`/`$removeparam`, extended CSS (`:has-text`, ...) and `$popup` are skipped, not half-applied. WebView does not report resource types, so types are inferred (extension, Accept header); `fetch()` requests count as "other". Third-party detection uses a short built-in suffix list, not the full Public Suffix List. Blocking statistics persist only the all-time total; the per-domain list is per app run. Accuracy and false-positive rates are **not measured yet**: the unit tests cover the matching rules, and a real measurement needs the full lists and a site corpus (Phase 5).

### Phase 4 (Android), written
| Feature | Notes |
|---|---|
| Private tabs | Separate WebView profile (own cookies, storage, cache), deleted when the last private tab closes; no history, no saved session, no "reopen closed tab"; screenshots and the recent-apps preview are blocked while one is open. Needs a WebView with multi-profile support, otherwise private tabs are not offered (no fake isolation) |
| Cookie controls | Allow all / block third-party (default) / block all, applied to normal and private tabs |
| HTTPS-first | http:// is upgraded to https://; if the site has no HTTPS a warning page offers "Continue (not secure)" for that host only |
| Certificate errors | Always stop the page with a warning; never bypassable |
| Connection indicator | Lock for https, warning icon and "Not secure" for http, warning icon on error pages |
| Pop-up blocking | Allow / block unsolicited (default) / block all; allowed pop-ups open as a new tab |
| Site permissions | Camera, microphone, location: ask first (https sites only), remember per site, or block by default; Android runtime permissions requested only after the site is allowed; manage and reset in Privacy and security |
| Download checks | Warns before installable or executable files (apk, exe, ...) and downloads over http |
| Safe Browsing | WebView's built-in Safe Browsing stays on (needs Google Play services); the app does not call a Safe Browsing API itself |
| Clear browsing data | History (last hour / 24 hours / all), cookies and site data, cache, downloads list, site permissions |

Known limits: cookies, site data and cache can only be cleared completely (WebView cannot clear by time). Downloads from private tabs are not listed in the app and do not carry cookies. The app stores no passwords or other secrets yet, so nothing needs encrypted storage; that comes with Phase 6 (password manager / sync). `android:usesCleartextTraffic` is on because a browser must be able to open http pages; HTTPS-first and the warning page are the protection. Private tabs share the tab list with normal tabs (no separate private window).

### Phase 5 (Android), written, **nothing measured yet**
| Feature | Notes |
|---|---|
| Tab memory management | Background tabs beyond a memory-based budget, idle tabs (10 min) and all but the active tab under system memory warnings are suspended (state saved, WebView freed) and restored on selection |
| Crash recovery | Renderer crash or memory kill shows a reload page instead of closing the app; last uncaught exception kept in a local file; tabs restored after an app crash |
| Faster ad-block start | Parsed filter lists are cached in a binary file and checked against the source file; ETag makes unchanged list updates nearly free |
| UI and database | Page-progress updates throttled; history index; history trimming every 50 visits |
| Diagnostics (menu) | Startup timeline, memory, tabs, ad-block latency, page loads, frame/jank stats, crashes, copyable report |
| Benchmark tooling | adb scripts in `tests/performance/`, optional macrobenchmark module (`-Pdravix.benchmark=true`), baseline profile generator, Perfetto trace sections. See docs/development/performance.md |

No performance target is set: the baseline table in docs/development/performance.md is empty until real measurements exist. No baseline profile is included yet (it must be generated on a device). Battery use and tab-switch/page-load macrobenchmarks are not measured or written. WebView uses one renderer process for all tabs, so per-tab resource limits are not possible.

### Phase 6 (Android), written
| Feature | Notes |
|---|---|
| Encrypted backup and restore | One file with settings, bookmarks, filter subscriptions, your rules, allowed sites and site permissions; AES-256-GCM, password-derived key (PBKDF2, 600,000 iterations); strict validation on restore. No history, downloads, tabs, cookies or private data |
| Bookmark import/export | Netscape HTML format (Chrome, Firefox, Brave, Edge); unsafe links are dropped |
| Sync | Protocol specified in `shared/sync/PROTOCOL.md`; **not implemented**, no server |
| Extensions | Study in `docs/architecture/extensions.md`; **no extension system**; Android WebView cannot run Chrome extensions |
| Advanced desktop features | **Not started** (needs the Windows browser) |

### Phase 7, written
Security review with fixes (`docs/security/security-review.md`), signed release workflow (`.github/workflows/release.yml`: signing only from repository secrets, signature verification, SHA-256 checksums, GitHub Release), release process, install guide, compatibility test plan (`docs/development/compatibility-test-plan.md`, all results empty), CHANGELOG, CONTRIBUTING and LICENSE (no license chosen yet). The Windows installer and Windows release are not covered.

### Pending
Windows browser (CEF) and installer; tab groups, custom search engines, download pause/resume, per-site settings, file chooser (uploads do not work yet); sync and extensions implementation; real-device testing, measurements and an independent security audit.

## Build (Android)

One-time: `cd android && gradle wrapper --gradle-version 8.9` and commit the wrapper.

    cd android
    ./gradlew testDebugUnitTest assembleDebug

APK: `android/app/build/outputs/apk/debug/`. Needs JDK 17 and the Android SDK (API 35).
