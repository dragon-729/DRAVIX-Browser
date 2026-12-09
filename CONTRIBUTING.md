# Contributing

1. Build and test before you push: `cd android && ./gradlew :app:testDebugUnitTest :app:assembleDebug`.
2. Keep modules small; no giant files. Add unit tests for logic (parsers, policies, crypto, formats).
3. Security rules: never disable TLS or WebView security settings for convenience, never log URLs or page content, never commit keys, keystores or tokens, treat filter lists, backup files and page content as untrusted input.
4. Do not mark a feature done in the README until it has been built, run and tested; list limits honestly.
5. New third-party dependencies need a license check and a note in docs/security/security-review.md.
