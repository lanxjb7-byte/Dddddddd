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
                if (host != null && (host.equals("lixxzy-ai.netlify.app")
                        || host.endsWith(".lixxzy-ai.netlify.app"))) {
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
                return host == null || !(host.equals("lixxzy-ai.netlify.app")
                        || host.endsWith(".lixxzy-ai.netlify.app"));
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
                                                                
