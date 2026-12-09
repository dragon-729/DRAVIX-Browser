# Extension architecture study

Status: **study only. No extension system exists, and DRAVIX does not claim Chrome Web Store compatibility.**

## Findings
| Platform | Engine | Chrome extensions? |
|---|---|---|
| Android | System WebView | **No.** WebView has no extension runtime (no manifest parsing, no `chrome.*` APIs, no Web Store). Full extension support needs a full Chromium build (as Kiwi/Edge-style browsers did), which this project deliberately does not do |
| Windows | CEF | **Partial and unsupported for general use.** CEF's Chrome runtime can load some unpacked Manifest V3 extensions, but extension UI, install flow, permissions prompts and Web Store install are not provided; behaviour varies by CEF version. Needs a spike on the exact CEF build before any promise |

## What can be offered safely (proposal, not built)
1. **Built-in features instead of extensions**: ad/tracker blocking (done), cosmetic filtering (done), later: dark-page mode, reader mode.
2. **DRAVIX user scripts (Android, later)**: a tiny, DRAVIX-specific format (not Chrome extensions): a script with a match pattern list and a permission list, injected with `WebViewCompat.addDocumentStartJavaScript` restricted to the declared origins. No network or storage APIs except through a narrow, audited bridge. Needs its own threat model before implementation.
3. **Desktop (Windows)**: evaluate loading curated, locally-bundled MV3 extensions through CEF's Chrome runtime after a spike.

## Requirements any future system must meet
- **Install**: only from a source the user chooses; package integrity checked (hash/signature); no silent installs.
- **Permissions**: declared per origin; shown to the user at install; denied by default; revocable; changes on update require re-approval.
- **Isolation**: separate process/world from page scripts and from the browser UI; no access to the app's data (bookmarks, history, backups, settings) unless explicitly granted.
- **Updates**: signed, user-visible, rollback possible, never auto-granting new permissions.
- **Private mode**: disabled by default in private tabs.
