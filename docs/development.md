# Development

## Build

Requires JDK 21, Android SDK platform 36, `curl`, and `sha256sum`. Set `ANDROID_HOME` if your SDK is outside `~/Android/Sdk`.

```sh
./prepare-deps.sh
./gradlew :patches:build --no-daemon
./patch-youtube.sh /path/to/morphe-patches.mpp /path/to/youtube.apk /path/to/output.apk
```

The patch script applies Morphe's patches without its Hold gesture, plus this bundle, and writes an **unsigned APK**. It never installs anything and refuses to overwrite an existing output. Use Morphe Manager to patch, sign and install on a phone.

Morphe Desktop 2.5.0 supplies the Patcher 2.7 API at build time. The extension also calls Morphe's own extension classes that are already in the patched app (`VideoInformation`, `CustomPlaybackSpeedPatch`, `RememberPlaybackSpeedPatch`, `PlayerType`, `ShortsPlayerState`, `Utils`). It compiles against small stubs of them in `extension/src/stubs`, which are not packaged.

## Releases

Push a tag such as `v1.0.0` matching the version in `build.gradle.kts`. The workflow builds the patch, checks the version, and publishes a GitHub Release with the `.mpp` and `SHA256SUMS`. For a new version, also update the bundle filename in `patch-youtube.sh`.

## How it hooks

- **Regular player:** the runnable that starts YouTube's tap and hold at 2x (anchored on `Handler.removeCallbacks`, the "already faster" check and the `2.0f` literal). When the extension takes over, the app's own 2x and its controls toggle are skipped.
- **Shorts:** the Shorts page long press, at the haptic right before log event `307700` ("speedmaster"). The hook takes that haptic's branch label, so both ways into the faster playback reach it.
- **Overlay:** the badge for the regular player is added to the player overlay frame (`inset_overlay_view_layout`). On Shorts it is added to the held page.
- **Haptics:** YouTube buzzes for 25ms as tap and hold starts, which cuts off the long press haptic. The vibrator is withheld only while a hold of this patch runs.
- **Touches:** after the long press, a window callback takes the touch from the app until the finger lifts, like Morphe's Hold gesture.
- **Shorts speed:** a lock in Shorts is registered as Morphe's selected Shorts speed, which Morphe reapplies to every new Short until the Shorts player closes.
