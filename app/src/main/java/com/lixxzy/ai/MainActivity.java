package com.lixxzy.ai;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.List;
import java.util.concurrent.Executors;
import android.view.ViewGroup;

import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

import java.util.concurrent.Executor;

public class MainActivity extends FragmentActivity {

    private static final int OVERLAY_REQUEST = 1001;
    public static final String ACTION_SHOW_BIOMETRIC =
            "com.lixxzy.ai.ACTION_SHOW_BIOMETRIC";
    private static final String WEBSITE = "https://lixxzy-ai.netlify.app";
    private WebView webView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        webView = new WebView(this);
        webView.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        setContentView(webView);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);

        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String host = uri.getHost();
                if (host != null && ((host.equals("lixxzy-ai.netlify.app") || host.equals("lixxzy-ai.web.id")
                        || host.equals("lixxzy-ai.web.id")))) {
                    return false;
                }
                // Keep non-HTTPS and external destinations out of the trusted WebView.
                if ("https".equalsIgnoreCase(uri.getScheme())) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, uri));
                    } catch (Exception ignored) { }
                }
                return true;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                Uri uri = Uri.parse(url);
                String host = uri.getHost();
                return host == null || !((host.equals("lixxzy-ai.netlify.app") || host.equals("lixxzy-ai.web.id")
                        || host.equals("lixxzy-ai.web.id")));
            }
        });

        webView.addJavascriptInterface(new AndroidBridge(), "LixxzyAndroid");
        webView.loadUrl(WEBSITE);

        if (getIntent() != null && ACTION_SHOW_BIOMETRIC.equals(getIntent().getAction())) {
            webView.post(this::showBiometricPrompt);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && ACTION_SHOW_BIOMETRIC.equals(intent.getAction())) {
            showBiometricPrompt();
        }
    }

    public class AndroidBridge {

        @JavascriptInterface
        public void setFloating(boolean enabled) {
            setFloatingEnabled(enabled);
        }

        @JavascriptInterface
        public void setFloatingEnabled(boolean enabled) {
            runOnUiThread(() -> {
                if (enabled) {
                    enableFloating();
                } else {
                    stopService(new Intent(MainActivity.this, FloatingService.class));
                }
            });
        }

        /**
         * Sets the native floating bubble size. 1 = tiny, 100 = original 62dp.
         * The setting is persisted and applied immediately if the bubble is active.
         */
        @JavascriptInterface
        public void setFloatingSize(double requestedPercent) {
            int percent = (int) Math.round(requestedPercent);
            percent = Math.max(1, Math.min(100, percent));

            getSharedPreferences(FloatingService.PREFS_NAME, MODE_PRIVATE)
                    .edit()
                    .putInt(FloatingService.PREF_BUBBLE_SIZE, percent)
                    .apply();

            Intent update = new Intent(FloatingService.ACTION_UPDATE_BUBBLE_SIZE);
            update.setPackage(getPackageName());
            update.putExtra(FloatingService.EXTRA_BUBBLE_SIZE, percent);
            sendBroadcast(update);
        }

        /**
         * Starts the Android system biometric prompt.
         * Result is delivered to the page as a lixxzy-biometric-result event.
         */
        @JavascriptInterface
        public void requestBiometric() {
            runOnUiThread(MainActivity.this::showBiometricPrompt);
        }

        /**
         * Returns launchable installed apps to a named JavaScript callback.
         * The reported size is the installed APK file(s), not app data/cache.
         * Example: LixxzyAndroid.getInstalledApps('onLixxzyAppsLoaded')
         */
        /**
         * Shows an in-app consent prompt, then scans launchable apps.
         * Android does not show a runtime permission dialog for this scoped launcher query.
         * Progress is based on the number of apps actually processed.
         */
        @JavascriptInterface
        public void loadInstalledApps(String callbackName, String progressCallbackName) {
            if (!isValidJsName(callbackName) || !isValidJsName(progressCallbackName)) return;
            runOnUiThread(() -> new android.app.AlertDialog.Builder(MainActivity.this)
                    .setTitle("Akses Tools App")
                    .setMessage("Lixxzy AI akan membaca nama, ikon, dan ukuran file APK aplikasi yang memiliki ikon peluncur di perangkat ini. Data hanya ditampilkan di halaman Tools App.")
                    .setNegativeButton("BATAL", (dialog, which) -> {
                        dispatchAppsProgress(progressCallbackName, 0, "Akses dibatalkan");
                    })
                    .setPositiveButton("IZINKAN", (dialog, which) ->
                            scanInstalledApps(callbackName, progressCallbackName))
                    .setCancelable(true)
                    .show());
        }

        @JavascriptInterface
        public void getInstalledApps(String callbackName) {
            if (!isValidJsName(callbackName)) return;
            scanInstalledApps(callbackName, null);
        }

        private boolean isValidJsName(String name) {
            return name != null && name.matches("[A-Za-z_$][A-Za-z0-9_$]*");
        }

        private void scanInstalledApps(String callbackName, String progressCallbackName) {
            Executors.newSingleThreadExecutor().execute(() -> {
                JSONArray apps = new JSONArray();
                PackageManager pm = getPackageManager();
                Intent launcherIntent = new Intent(Intent.ACTION_MAIN, null);
                launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
                List<android.content.pm.ResolveInfo> resolved =
                        pm.queryIntentActivities(launcherIntent, 0);
                int total = Math.max(1, resolved.size());
                int processed = 0;
                if (progressCallbackName != null) {
                    dispatchAppsProgress(progressCallbackName, 1, "Menyiapkan daftar aplikasi…");
                }

                for (android.content.pm.ResolveInfo item : resolved) {
                    try {
                        ApplicationInfo appInfo = item.activityInfo.applicationInfo;
                        String packageName = appInfo.packageName;
                        if (!getPackageName().equals(packageName)) {
                            JSONObject app = new JSONObject();
                            app.put("name", item.loadLabel(pm).toString());
                            app.put("packageName", packageName);
                            app.put("apkSizeBytes", getApkFileSize(appInfo));
                            app.put("icon", drawableToDataUri(item.loadIcon(pm)));
                            apps.put(app);
                        }
                    } catch (Exception ignored) { }
                    processed++;
                    if (progressCallbackName != null) {
                        int percent = Math.min(99, Math.max(1, (processed * 99) / total));
                        dispatchAppsProgress(progressCallbackName, percent,
                                "Memuat aplikasi " + processed + " dari " + resolved.size());
                    }
                }

                runOnUiThread(() -> {
                    if (webView == null) return;
                    String payload = apps.toString();
                    webView.evaluateJavascript(
                            "if(typeof window." + callbackName + "==='function'){" +
                            "window." + callbackName + "(" + JSONObject.quote(payload) + ");}",
                            null
                    );
                    if (progressCallbackName != null) {
                        dispatchAppsProgress(progressCallbackName, 100, "Selesai");
                    }
                });
            });
        }

        private void dispatchAppsProgress(String callbackName, int percent, String message) {
            if (callbackName == null) return;
            runOnUiThread(() -> {
                if (webView == null) return;
                String safeMessage = JSONObject.quote(message == null ? "" : message);
                webView.evaluateJavascript(
                        "if(typeof window." + callbackName + "==='function'){" +
                        "window." + callbackName + "(" + percent + "," + safeMessage + ");}",
                        null
                );
            });
        }

        private long getApkFileSize(ApplicationInfo info) {
            long total = 0L;
            if (info.sourceDir != null) total += new File(info.sourceDir).length();
            if (info.splitSourceDirs != null) {
                for (String path : info.splitSourceDirs) {
                    if (path != null) total += new File(path).length();
                }
            }
            return total;
        }

        private String drawableToDataUri(Drawable drawable) {
            int width = Math.max(1, drawable.getIntrinsicWidth());
            int height = Math.max(1, drawable.getIntrinsicHeight());
            width = Math.min(width, 144);
            height = Math.min(height, 144);
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            drawable.setBounds(0, 0, width, height);
            drawable.draw(canvas);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.PNG, 90, output);
            bitmap.recycle();
            return "data:image/png;base64," +
                    Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP);
        }
    }

    private void showBiometricPrompt() {
        int availability = BiometricManager.from(this)
                .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG);

        if (availability != BiometricManager.BIOMETRIC_SUCCESS) {
            dispatchBiometricResult(false, availability);
            Toast.makeText(this,
                    "Sidik jari kuat belum tersedia atau belum disiapkan di perangkat",
                    Toast.LENGTH_LONG).show();
            return;
        }

        Executor executor = ContextCompat.getMainExecutor(this);
        BiometricPrompt prompt = new BiometricPrompt(
                this,
                executor,
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(
                            BiometricPrompt.AuthenticationResult result) {
                        super.onAuthenticationSucceeded(result);
                        dispatchBiometricResult(true, 0);
                    }

                    @Override
                    public void onAuthenticationError(int errorCode, CharSequence errString) {
                        super.onAuthenticationError(errorCode, errString);
                        dispatchBiometricResult(false, errorCode);
                    }

                    @Override
                    public void onAuthenticationFailed() {
                        super.onAuthenticationFailed();
                        // Keep the native prompt open; a failed scan is not success.
                    }
                }
        );

        BiometricPrompt.PromptInfo info = new BiometricPrompt.PromptInfo.Builder()
                .setTitle("Verifikasi Lixxzy AI")
                .setSubtitle("Konfirmasi identitas dengan biometrik perangkat")
                .setNegativeButtonText("Batal")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .build();

        prompt.authenticate(info);
    }

    private void dispatchBiometricResult(boolean success, int code) {
        if (webView == null) return;
        String js = "window.dispatchEvent(new CustomEvent('lixxzy-biometric-result'," +
                "{detail:{success:" + success + ",code:" + code + "}}));";
        Intent result = new Intent(FloatingService.ACTION_BIOMETRIC_RESULT);
        result.setPackage(getPackageName());
        result.putExtra(FloatingService.EXTRA_BIOMETRIC_SUCCESS, success);
        result.putExtra(FloatingService.EXTRA_BIOMETRIC_CODE, code);
        sendBroadcast(result);
        runOnUiThread(() -> {
            if (webView != null) webView.evaluateJavascript(js, null);
        });
    }

    private void enableFloating() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && !Settings.canDrawOverlays(this)) {
            Intent intent = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())
            );
            startActivityForResult(intent, OVERLAY_REQUEST);
            Toast.makeText(this,
                    "Izinkan tampil di atas aplikasi lain",
                    Toast.LENGTH_LONG).show();
            return;
        }
        startFloatingService();
    }

    private void startFloatingService() {
        Intent intent = new Intent(this, FloatingService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == OVERLAY_REQUEST) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                    || Settings.canDrawOverlays(this)) {
                startFloatingService();
            } else {
                Toast.makeText(this,
                        "Izin overlay belum diberikan",
                        Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.stopLoading();
            webView.removeJavascriptInterface("LixxzyAndroid");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
            }

                                             
