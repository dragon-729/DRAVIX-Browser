# Compatibility test plan

Nothing here has been run yet. Fill the Result column on real devices (record model, Android version, WebView version).

| # | Area | Scenario | Pass criteria | Result |
|---|---|---|---|---|
| 1 | Layout | Wikipedia article, news site with ads, a responsive web shop | Renders correctly in portrait and landscape; no horizontal scroll; text selectable | not run |
| 2 | JavaScript apps | Google Maps, a web email client, an online editor | Loads, interactive, no endless spinner | not run |
| 3 | Video | YouTube 1080p, fullscreen, rotate, background app and return | Plays; fullscreen works; audio stops when intended | not run |
| 4 | Video DRM | A DRM-protected stream | Plays (protected media allowed) | not run |
| 5 | Login | Sign in to a site with cookies; restart app | Stays signed in (normal tab); signed out in a new private tab | not run |
| 6 | Third-party login | "Sign in with ..." popup flow | Popup opens as a tab and returns to the opener | not run |
| 7 | Downloads | PDF, image, ZIP; an APK (warning shown); an http file (warning shown) | File arrives in Downloads; list and open work | not run |
| 8 | File upload | A site with an upload button | **Known gap: file chooser is not implemented** | expected fail |
| 9 | Camera / microphone | A web call test page | Prompt appears; Allow works; Block works; saved choice honoured and resettable | not run |
| 10 | Location | A web map "my location" | Same as above | not run |
| 11 | HTTPS-first | Open `http://neverssl.com` and a site without https | Warning page; "Continue" works for that host only | not run |
| 12 | Certificates | A badly-configured test site (e.g. expired certificate test page) | Stops with warning, no way to bypass | not run |
| 13 | Ad blocking | Ad-heavy news site with and without protection; page still usable | Fewer ads; no broken layout; shield count > 0 | not run |
| 14 | False positives | 20 popular sites (login, checkout, video, maps) in Standard and Strict | Record any broken feature and the rule responsible | not run |
| 15 | Private tabs | Visit site, close all private tabs, reopen | No history; cookies gone; no screenshot possible | not run |
| 16 | Memory | Open 20 tabs; use for 30 minutes | No crash; background tabs suspend and restore; use tests/performance/memory.sh | not run |
| 17 | Crash recovery | Open a very heavy page, force renderer kill (`adb shell kill` the sandboxed process) | Tab shows reload page; app stays open | not run |
| 18 | Backup | Create backup, clear app data, restore | Settings, bookmarks, lists, permissions return; wrong password rejected | not run |
| 19 | Bookmarks | Import a Chrome/Firefox export; export and import elsewhere | Counts match; no unsafe links imported | not run |
| 20 | Accessibility | TalkBack through address bar, menu, tab switcher | Controls announced; none unlabeled | not run (known: tab counter and some icons lack labels) |
