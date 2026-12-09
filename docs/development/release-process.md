# Release process (Android)

Before tagging:
- [ ] CI green on main (unit tests + debug build).
- [ ] Compatibility test plan run on at least two real devices; results recorded (docs/development/compatibility-test-plan.md).
- [ ] Performance baseline filled in or the release notes say it is not measured (docs/development/performance.md).
- [ ] Security review items still open are acknowledged (docs/security/security-review.md).
- [ ] CHANGELOG.md updated; a license has been chosen (LICENSE).
- [ ] Actions pinned to commit SHAs; the four signing secrets exist.

Release: `git tag v0.5.0 && git push origin v0.5.0`. The workflow refuses to publish when a signing secret is missing, verifies the APK signature, and publishes APK, AAB and SHA256SUMS.txt. Tags with a hyphen (`v0.5.0-beta1`) are published as pre-releases. The version code is the workflow run number, so it always increases.

Not covered yet: Windows installer, Google Play upload, reproducible builds, SBOM, dependency-vulnerability scanning.
