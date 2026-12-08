# AndroidIV

Editor and archive manager for **GTA V on Android**, inspired by [OpenIV](https://openiv.com/).

AndroidIV opens, browses and rebuilds GTA V RPF7 archives and installs `.oiv` packages
(OpenIV package format 2.x). It uses [Shizuku](https://shizuku.rikka.app/) to run its file
operations as the `shell` (or `root`) user, which is what makes paths such as
`/storage/emulated/0/Android/data/...` reachable on modern Android without root.

> AndroidIV is not affiliated with Rockstar Games or the OpenIV team.
> It ships **no** game data and **no** encryption keys.

## Features

- **RPF7 browser** — navigate `common.rpf`, `x64*.rpf`, `update/update.rpf`, ... and inspect
  directory contents, sizes and entry types.
- **Archive editing** — add files, delete entries, extract files, then rebuild the archive.
  New archives are written unencrypted (`OPEN`), which OpenIV and OpenRPF load.
- **OIV packages** — parse `assembly.xml`, show package metadata and contents, and apply
  `add` / `delete` / `archive` / `text` / `xml` commands. A dry-run mode previews the operations.
- **Mods folder** — optionally write loose files and edited archives under `mods/`, leaving the
  base game untouched (matching OpenIV's mods behaviour).
- **Key management** — import your own NG/AES key files; they are stored in app-private storage.
- **Shizuku integration** — a `UserService` runs as shell/root and hands file descriptors to the
  app, so multi-gigabyte archives are read in place instead of being copied.

## Requirements

- Android 8.0 (API 26) or newer.
- [Shizuku](https://shizuku.rikka.app/) running (started through ADB or root) and permission
  granted to AndroidIV. Shizuku is required for `Android/data` and other protected paths.
- A copy of GTA V whose RPF archives you are allowed to edit.

## Encryption keys

Encrypted retail archives need key material that AndroidIV does **not** include. Import these
files from the **Keys** tab:

| File | Purpose | Size |
| --- | --- | --- |
| `gtav_ng_key.dat` | NG keys (101 entries) | 27,472 bytes |
| `gtav_ng_decrypt_tables.dat` | NG decrypt tables | 278,528 bytes |
| `gtav_hash_lut.dat` | Name hash lookup table | 256 bytes |
| `gtav_aes_key.dat` | AES-256 key (AES archives) | 32 bytes |

NG archives need the first three files. AES archives need the AES key. Writing always produces
`OPEN` archives, so no keys are required to save.

## Building

Requirements: JDK 21+, Android SDK with platform 36 and build-tools 36.0.0.

```bash
# Point Gradle at your SDK
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_SDK_ROOT=$ANDROID_HOME

# Debug APK
./gradlew :app:assembleDebug

# Core unit tests (no Android SDK needed)
./gradlew :core:test -Pandroidiv.skipApp=true
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

The project pins a Gradle wrapper (9.5.1) because AGP 8.13 does not support Gradle 9.6+.

## Architecture

```
core/   Pure Kotlin JVM library — no Android dependencies.
        rpf/    RPF7 reader, tree model, writer, AES/NG crypto, sources
        oiv/    OIV parser, text/XML editors, installer
        vfs/    GameFileSystem abstraction (local + Shizuku-backed)
app/    Android app — Jetpack Compose UI, Shizuku bridge, sessions, preferences
        ipc/      AIDL for the privileged file service
        shizuku/  Shizuku controller, user service, PFD-backed RPF source
        archive/  Mutable ArchiveSession (open → edit → rebuild)
        ui/       Screens, view model, theme
```

`RpfWriter` always emits RPF7 with the `OPEN` flag; AES table-of-contents encryption is
supported, NG encryption cannot be written because the encrypt tables are not distributable.

## Notes and limitations

- PSO/META (`.meta`, `.pso`) editing and non-RPF7 archive types are not implemented yet; the
  installer reports them instead of silently skipping.
- Adding a file that starts with an `RSC7` header is treated as a resource entry; nested `.rpf`
  and `.awc` files are stored without recompression.
- Very large nested archives are copied through app cache during OIV installation; make sure the
  device has enough free space.
