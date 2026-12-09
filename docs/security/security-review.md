# Security review (Android) - Phase 7

**What this is:** a code review of the project by the same AI assistant that wrote it, plus fixes. It is **not** an independent audit, penetration test, fuzzing run or dependency-vulnerability scan. None of the code has been built or run yet, so none of the fixes below are verified on a device. Get an independent review before a public release.

## Scope and trust boundaries
Untrusted inputs: web pages, filter lists (third-party downloads), backup files, bookmark files, links from other apps, server-suggested download names, and permission requests from pages.
Assets: private-browsing data, cookies/site data, bookmarks/history, settings, the signing key.

## Findings fixed in this review
| # | Finding | Fix |
|---|---|---|
| 1 | A page link with a `file:`/`content:`/other scheme and a user gesture was handed to the system as an Intent, which can crash the app (file URI exposure) or be abused | Only `mailto`, `tel`, `sms`, `smsto`, `geo` may open another app; everything else is ignored |
| 2 | Server-suggested download names could contain path separators or reserved characters | `DownloadSafety.sanitizeFileName` (separators removed, no leading dots, length bounded), used for every download |
| 3 | A hostile or buggy filter list could contain very long or very wildcard-heavy rules, and a huge URL could make matching slow (denial of service) | Rules over 1024 characters or 16 segments are rejected; URLs are matched only up to 4096 characters |
| 4 | Remembering a camera/microphone/location choice in a private tab wrote the visited origin to the database | Private tabs never save permission choices |
| 5 | Private tabs could feed the system autofill service | Autofill disabled for private WebViews |
| 6 | Backup restore is an attack surface | Backup files: AES-256-GCM with the header authenticated, PBKDF2-HMAC-SHA256 600,000 iterations, iteration bounds, 20 MB cap; JSON is validated field by field (http(s) URLs only, https-only filter lists/permissions, enum whitelists, bounded sizes); bookmark import drops `javascript:`/`data:`/`file:` links |

## Properties checked (by reading the code)
- No JavaScript bridges are exposed to web content; file and content access are off; mixed content is never allowed; Safe Browsing stays on; certificate errors always stop the page and cannot be bypassed; `dravix-proceed:` is accepted only from our own warning page for the exact address it showed.
- Filter-list text is never executed: element-hiding selectors are embedded only as escaped string literals and validated in a detached fragment; list downloads are HTTPS-only with a size cap and format check.
- No secrets in the repository: signing keys come only from environment variables set by the release workflow from repository secrets; `.gitignore` excludes keystores; the release workflow refuses to publish unsigned builds.
- Components: only `MainActivity` is exported (launcher and http/https VIEW). `allowBackup` is off.
- Private data: history, tab session, closed-tab list, permission choices and download list entries are skipped for private tabs; the private WebView profile is deleted when the last private tab closes (and at the next start if the app died); screenshots are blocked while a private tab is shown.

## Known risks and gaps (not fixed)
1. **Cleartext traffic is allowed** (a browser must open http pages). Protection is HTTPS-first plus the warning page; plain http sites are still readable by the network.
2. **Ad blocking does not see everything**: `shouldInterceptRequest` does not cover WebSocket connections or service-worker requests; POST bodies are not inspected; request types are inferred.
3. **WebView shares one renderer process** across all tabs and across normal and private profiles; a renderer exploit would not be contained per tab or per profile.
4. **Data at rest is not encrypted by the app** (Room database, DataStore, cached filter lists). It relies on Android's per-app storage and device encryption. This matters once a password manager or sync exists.
5. **Filter lists are trusted on the strength of HTTPS only** (no signature check). A compromised list host could ship rules that break sites or hide content.
6. **Downloads** go through the system DownloadManager to the public Downloads folder; file content is not scanned; cookies are attached to non-private downloads.
7. **Permission prompts are per requesting origin**, not per top-level site, and no "while using the app" re-prompt exists for saved allows.
8. **Backup password strength** is only length-checked (8+ characters). A weak password can be brute-forced offline.
9. **Safe Browsing** relies on Google Play services being present; without it WebView shows no warnings.
10. **Accessibility** gaps (unlabeled icons) are tracked in the compatibility plan.
11. **Supply chain**: dependency versions are pinned but not hash-verified (no Gradle dependency verification), no automated vulnerability scanning, GitHub Actions are not yet pinned to commit SHAs, builds are not reproducible, no SBOM.
12. **Not done**: fuzzing of the filter parser and backup reader, static analysis (lint/detekt/semgrep) results, instrumentation (on-device) security tests, threat modelling for a future sync server and extension system (see shared/sync and docs/architecture/extensions.md).

## Third-party components and licenses (check before choosing the project license)
| Component | License | Note |
|---|---|---|
| Android System WebView / Chromium | BSD-style (Chromium) | Used as a system component, not bundled |
| AndroidX, Jetpack Compose, Room, DataStore, WebKit, Profile Installer, Benchmark | Apache-2.0 | |
| Kotlin and kotlinx.coroutines | Apache-2.0 | |
| EasyList / EasyPrivacy | GPL-3.0 or CC BY-SA 3.0 (dual) | **Downloaded by the user's device at run time, not bundled** in the app or repository. Bundling them later would bring those license terms with it |
| org.json (test-only dependency) | JSON License ("good, not evil") | Used only in unit tests, not shipped; replace if that is a concern |
| DRAVIX logo and icons | User-supplied | The owner must confirm they hold the rights; the repository has no license yet (see LICENSE) |
| Default search engine DuckDuckGo; optional Brave Search, Google, Bing | Their own terms | Only links to their search pages; no API keys |

## Recommended next steps before a public release
Independent security review; run the compatibility plan on real devices; add parser/backup fuzz tests; enable Gradle dependency verification and vulnerability scanning; pin Actions to SHAs; decide on encrypted storage before adding passwords or sync; choose a license.
