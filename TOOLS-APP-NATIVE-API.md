# LIXXZY AI — Tools App native integration

- `LixxzyAndroid.loadInstalledApps(dataCallback, progressCallback)` displays an in-app consent dialog, then enumerates launcher-visible apps.
- `dataCallback` receives a JSON string array with `name`, `packageName`, `apkSizeBytes`, and `icon` (PNG data URI).
- `progressCallback` receives `(percent, message)`; the percentage follows the actual app enumeration work.
- The list includes apps with launcher activities visible through Android package visibility. It does not expose every hidden/system package.
- Android does not show a special runtime permission dialog for this narrowly scoped launcher query; the APK displays its own clear consent dialog before reading the list.
- APK size is base/split APK file size, not app data/cache size.
- Website uses `intro.mp4` beside `index.html` for the looping, muted intro video. Add your own video before deployment.
- WebView allows `lixxzy-ai.netlify.app` and `lixxzy-ai.web.id`.

## Build
Run the repository's GitHub Actions workflow. The source has not been built or tested in this environment.
