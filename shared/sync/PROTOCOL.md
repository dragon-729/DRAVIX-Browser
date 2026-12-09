# DRAVIX sync protocol (specification, version 0)

Status: **specification only. Nothing is implemented, and there is no server.** Writing it down now keeps Android and Windows compatible. Decisions still open are listed at the end.

## Goals
End-to-end encrypted sync of bookmarks, settings, filter subscriptions and user rules between devices, where the server (if any) can never read the data.

## Model
- **Sync chain**: created on the first device. A random 256-bit *chain key* is generated on device and never leaves it unencrypted.
- **Adding a device**: the new device obtains the chain key by scanning a QR code / typing a one-time code shown on an already-synced device (key transfer is device-to-device, encrypted with a key derived from the one-time code). Alternative: a user passphrase (PBKDF2/Argon2id) wraps the chain key.
- **Records**: each item is a record `{id (random 128-bit), type, updatedAt (hybrid logical clock), deleted (bool), payload}`. Types: `bookmark`, `setting`, `filterList`, `userRules`, `sitePermission`. History, cookies, tabs and downloads are **not** synced in version 0.
- **Encryption**: the whole record is encrypted with AES-256-GCM using a per-record key derived (HKDF-SHA256) from the chain key and the record id; the record id and `updatedAt` are the only plaintext, plus the record type is hidden inside the ciphertext.
- **Conflicts**: last-writer-wins per record by `updatedAt` (hybrid logical clock to tolerate clock skew); deletions are tombstones kept 90 days; bookmark folders (when added) merge by record, not by tree.
- **Transport**: `GET /v0/records?since=<cursor>` and `PUT /v0/records` (batched), HTTPS only, bearer token per device, token revocable from any synced device. Server stores opaque blobs only.
- **Schema versioning**: a `version` integer in every payload; clients ignore records with a higher version and tell the user to update.

## Threats considered
Server compromise (sees only ciphertext and record ids/timestamps), device loss (revoke device token; rotate chain key and re-encrypt), replay/rollback by server (cursor + record clocks, client rejects older `updatedAt`), malicious payloads (same validation as backup import: bounded sizes, http(s) only, enum whitelists).

## Open decisions
1. Where the server runs and who pays (self-hosted, WebDAV/S3-compatible, or a hosted service).
2. Passphrase vs device-to-device key transfer only.
3. Whether to sync bookmark folders and history later.

The encrypted backup file (`BackupFormat` / `BackupCrypto` in the Android app) is the first building block: the same validated record shapes and AES-GCM approach.
