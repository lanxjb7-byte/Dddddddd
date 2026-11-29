# LIXXZY AI Android native update

## Native changes
- Floating bubble size is now controlled by `LixxzyAndroid.setFloatingSize(1..100)`.
- 1% maps to a 1dp dot; 100% maps to the original 62dp bubble.
- The selected size is persisted in Android SharedPreferences and applied live.
- `setFloatingEnabled(boolean)` and the older `setFloating(boolean)` are both supported.
- `LixxzyAndroid.requestBiometric()` opens the AndroidX BiometricPrompt from the main screen or floating panel.
- The floating panel hands off to the Android activity for the system prompt, then receives the result back.
- Result is sent to the WebView as:
  `window` event `lixxzy-biometric-result`, with `event.detail.success` and `event.detail.code`.

## Website JavaScript integration
Use these from the website's settings / verify UI:

```js
// Floating window
window.LixxzyAndroid?.setFloatingEnabled(true);
window.LixxzyAndroid?.setFloatingSize(Number(percent)); // 1..100

// Native biometric
window.addEventListener("lixxzy-biometric-result", (event) => {
  if (event.detail?.success) {
    // Android biometric prompt succeeded; now show the website's VERIFY step.
  } else {
    // Do not mark the account verified.
  }
});

// Call only in response to a user pressing the biometric action button.
window.LixxzyAndroid?.requestBiometric();
```

The Android prompt reports only success/failure. Android does not expose fingerprint images or a scan percentage to apps. Any 1-100 animation shown by the website is UI progress only and must not be treated as sensor data.

## Build
- Commit the project to GitHub and run Actions > Lixxzy AI APK BUILDER.
- AndroidX Biometric dependencies are declared in `app/build.gradle`.
- `google-services.json` is not included in the supplied source ZIP. This update therefore does not yet implement remote Firebase Cloud Messaging delivery. The existing foreground notification only indicates that the floating service is active.
- To enable real push notifications, add the Firebase Android app config (`app/google-services.json`), Google Services Gradle plugin, Firebase Messaging dependency, a `FirebaseMessagingService`, runtime notification permission handling, and a trusted server sender (for example a Netlify function using Firebase Admin credentials). Never put service-account private keys in the APK.
