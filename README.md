# Dragon Files

Android file manager with a Rust engine (Kotlin + Jetpack Compose UI).

## Features
- Home with category tiles: Downloads, Videos, Photos, Documents, Archives, Other, plus full storage browse
- Sort by name, size or date; views: list, icons, preview thumbnails
- Long-press or three-dot menu: open, share, rename, copy, cut/move, paste, details, delete, extract
- Rust-powered copy and extraction with live speed bar and cancel
- Archives: zip, rar (read/extract), 7z, tar, tar.gz
- Utilities: image to PDF, merge PDFs, split PDF, storage usage
- Themes: Black & White, Orange & Black, Black + any accent colour (AMOLED black base)
- Animation on/off switch in Settings

## Build the APK (free, on GitHub)
1. Create a GitHub repo and upload this whole folder.
2. Open the Actions tab. The "Build Dragon Files APK" workflow runs on each push.
3. Download the `DragonFiles-release` artifact. It contains the APK.

## Local build (optional)
Requires Android Studio, Rust with the Android targets, cargo-ndk and the NDK:
    cd rust && cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o ../app/src/main/jniLibs build --release
    ./gradlew assembleRelease

## Notes
- The app asks for "All files access" on first launch, since a file manager needs it.
- Release builds are signed with the debug key so they install directly. Use your own keystore before publishing to the Play Store.
