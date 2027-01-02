# LilyBloom Music for Linux

Compose Multiplatform Desktop shell, reusing the shared `shared` and
`sharedUi` modules that power Android. The Windows module on
`feature-windows` (Compose Desktop plus a Rust core) was audited first;
its desktop foundation and packaging approach are reused here, while the
UI is built from the shared v3 components instead of the old Windows shell.

Run: `./gradlew :linux:run`
Screenshot proof: `./gradlew :linux:run --args="--screenshot /tmp/lilybloom-linux.png"`
Package: `./gradlew :linux:packageDeb` (also Rpm and AppImage)

Android-only surfaces (floating lyrics overlay, Dynamic Island, widget)
have no Linux equivalent and are not claimed here. Playback, media keys
and tray adapters are the next layer on top of this shell.
