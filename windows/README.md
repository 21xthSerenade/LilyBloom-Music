# LilyBloom Music for Windows

LilyBloom Music for Windows is the desktop companion to the Android app.
It uses Kotlin Compose for the interface and a shared Rust core for local
library work and playback foundations.

## Status

Private beta foundation. Builds are tested by the maintainer before any
public release.

## Architecture

- `src/main/kotlin` contains the Compose Desktop application.
- `rust-core` contains the shared Rust library.
- The Android app remains in `../app`.
- Shared Kotlin code remains in `../shared` and `../sharedUi`.

The same structure is intended to support macOS and Linux after the Windows
beta is stable.

## Memory budget

Normal playback should stay below 400 MB RAM. Cover art caches, library
rows, and heavy pages must remain bounded, and the interface should release
heavy state when minimized to the tray.

## Development

Build the desktop module from the repository root:

```powershell
.\gradlew.bat :windows:run
```

Build the Windows installer on a Windows machine or Windows CI runner:

```powershell
.\gradlew.bat :windows:packageExe
```

Cargo must be installed for the Rust core to be embedded. Without Cargo,
the interface still builds and reports that the native core is unavailable.
