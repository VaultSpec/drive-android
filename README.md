# VaultSpec Drive for Android

Encrypted files and photos. The Android client of [VaultSpec Drive](https://drive.vaultspec.me), written in Kotlin with Jetpack Compose. Files, folder names and thumbnails are encrypted on the phone before they leave it; the server only stores ciphertext.

What it does so far:

- **Phase A1:** sign up or sign in with a VaultSpec account (the shared account library, as Pass and Mail use), fingerprint or face unlock. Browse folders as a list or a grid with thumbnails, preview images and text, open a file in another app or save a copy, upload from the picker or "Share to Drive" from any app, new folder, rename, move, Trash and restore, links with an optional password, and sharing with another VaultSpec address. A folder made on the web opens here and the other way round.

- **Phase A2:** offline files and Shared with me. Any file or folder can be kept on the phone, still encrypted, and opens without a connection after fingerprint or face unlock. Things shared with your VaultSpec address open like your own folders, can be kept offline, and can be left.

- **Phase A3:** photo backup. Off until turned on; photos and videos from the camera go into Camera uploads, encrypted on the phone, on Wi-Fi (or mobile data if allowed), even while Drive is locked. For that the phone keeps only the Camera uploads folder's key and the signing keys, in a Keystore key; turning backup off deletes them.

- **Phase A4 (part):** version history and search. A file's menu lists its versions (the newest 25 are kept): open an older one, make it current, delete it (your own files), or upload a new version. Search matches names on the phone after decrypting them, so nothing typed is sent; it walks the place, or the folder open, folder by folder, reusing folders already read. In Offline it matches what's kept.

- **Phase A4 (part):** tablets and foldables. The layout follows the window's width, not the device: a bottom bar on phones, a rail from 600 dp, a sidebar with Trash and storage from 1200 dp, and from 840 dp a file opens beside the list. On a foldable held like a book the two panes meet at the hinge; half open on a table, a photo stays above the fold. Text says "tablet" on tablets.

The Play listing comes next (rest of A4).

## What's here

| Path | What it is |
|---|---|
| `data/DriveSession.kt` | A signed-in drive: opens the account's "drive" and "mail" keys (made the first time), then hands them to the Drive core |
| `data/Files.kt` | The open drive's state: My files, Shared with me, Offline and Trash, transfers, thumbnails, and every action on files |
| `data/Backup.kt` | Photo backup: the WorkManager jobs, the camera's photos and what's backed up, and the narrow keys it runs with |
| `data/Offline.kt` | Offline copies: each file kept as the server stores it (encrypted), with the names and keys sealed by the drive key |
| `data/Device.kt` | What the phone keeps: the refresh token under an Android Keystore key, and the keys only under a Keystore key that needs a fingerprint or face |
| `ui/` | Theme (the VaultSpec app tokens with Drive's teal), Lucide icons, the Drive logo, sign-in and unlock (`Auth.kt`, `Account.kt`), the files screen (`FilesApp.kt`) |

The encryption, the Drive API client, signature checks, links and sharing live in [drive-core](https://github.com/VaultSpec/drive-core), the Rust library the desktop app uses too, through its UniFFI Kotlin bindings (`me.vaultspec.drive.core`).

## Build

Needs JDK 17+, the Android SDK (`sdk.dir` in `local.properties`) and a drive-core build for Android: run `./build-android.sh` in a drive-core checkout next to this one, or point `drive.core.dir` in `local.properties` at its `dist/android/vaultspec-drive-core`. The first build downloads the account library release (pinned by version and SHA-256 in `app/build.gradle.kts`) into `.deps/`.

```bash
./gradlew assembleDebug
```

Debug builds can point at a local stack with `drive.base.url`, `mail.base.url`, `cloud.base.url` and `web.url` in `local.properties` (on the emulator: `http://10.0.2.2:8098`, `:8097`, `:8095`). The local file store signs URLs for `127.0.0.1:8334`; forward it with `adb reverse tcp:8334 tcp:8334`. Debug builds allow plain HTTP to `10.0.2.2` and `127.0.0.1` only; release builds are HTTPS only.

Releases go through Google Play.

## Licence

GPL-3.0, like the other VaultSpec apps. Third-party icons and fonts: [ICONS.md](ICONS.md).
