package com.msalabbd.nescometer;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends AppCompatActivity {

    public static final String PREFS_NAME = "NescoPrefs";
    public static final String KEY_METER = "meter_no";
    public static final String KEY_LIMIT = "alert_limit";
    public static final String KEY_LAST_BAL = "last_balance";
    public static final String DEFAULT_METER = "31011188512";

    private WebView webView;
    private TextView tvInfo;
    private SharedPreferences prefs;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        if (!prefs.contains(KEY_METER)) {
            prefs.edit().putString(KEY_METER, DEFAULT_METER).apply();
        }
        if (!prefs.contains(KEY_LIMIT)) {
            prefs.edit().putFloat(KEY_LIMIT, 150.0f).apply();
        }

        requestNotificationPermission();
        scheduleBackgroundCheck();

        if (getIntent() != null && getIntent().getBooleanExtra("OPEN_BKASH", false)) {
            copyAndOpenBkash();
        }

        // Minimalist Dark Layout
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#121212"));

        // Compact Top Bar
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setBackgroundColor(Color.parseColor("#1E1E1E"));
        topBar.setPadding(24, 16, 24, 16);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        tvInfo = new TextView(this);
        tvInfo.setTextColor(Color.parseColor("#E0E0E0"));
        tvInfo.setTextSize(13);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        tvInfo.setLayoutParams(infoParams);
        updateTopInfo();

        Button btnSettings = createMiniButton("সেটিংস", "#2C2C2C");
        btnSettings.setOnClickListener(v -> showSettingsDialog());

        Button btnRecharge = createMiniButton("রিচার্জ (bKash)", "#00796B");
        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        btnParams.setMargins(14, 0, 0, 0);
        btnRecharge.setLayoutParams(btnParams);
        btnRecharge.setOnClickListener(v -> copyAndOpenBkash());

        topBar.addView(tvInfo);
        topBar.addView(btnSettings);
        topBar.addView(btnRecharge);

        // WebView Setup
        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#121212"));
        LinearLayout.LayoutParams webParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
        webView.setLayoutParams(webParams);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);

        webView.addJavascriptInterface(new NescoJsBridge(), "AndroidBridge");
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                String meter = prefs.getString(KEY_METER, DEFAULT_METER);
                String js = "javascript:(function() {" +
                        "var inputs = document.querySelectorAll('input[type=\"text\"], input[type=\"number\"]');" +
                        "if(inputs.length > 0 && !inputs[0].value) {" +
                        "  inputs[0].value = '" + meter + "';" +
                        "  inputs[0].dispatchEvent(new Event('input', { bubbles: true }));" +
                        "}" +
                        "setTimeout(function() {" +
                        "  AndroidBridge.onPageText(document.body.innerText);" +
                        "}, 2500);" +
                        "})()";
                view.evaluateJavascript(js, null);
            }
        });

        root.addView(topBar);
        root.addView(webView);
        setContentView(root);

        webView.loadUrl("https://prepaid.nesco.gov.bd");
    }

    private Button createMiniButton(String text, String hexColor) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(12);
        btn.setAllCaps(false);
        btn.setBackgroundColor(Color.parseColor(hexColor));
        btn.setPadding(22, 8, 22, 8);
        btn.setMinimumHeight(0);
        btn.setMinHeight(0);
        return btn;
    }

    private void updateTopInfo() {
        String meter = prefs.getString(KEY_METER, DEFAULT_METER);
        float lastBal = prefs.getFloat(KEY_LAST_BAL, -1f);
        float limit = prefs.getFloat(KEY_LIMIT, 150f);
        String balText = (lastBal >= 0) ? String.format("%.2f ৳", lastBal) : "চেক করুন";
        tvInfo.setText("মিটার: " + meter + "\nব্যালেন্স: " + balText + " | অ্যালার্ট: <" + (int) limit + "৳");
    }

    private void showSettingsDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 32, 48, 16);

        final EditText etMeter = new EditText(this);
        etMeter.setHint("মিটার নম্বর");
        etMeter.setInputType(InputType.TYPE_CLASS_NUMBER);
        etMeter.setText(prefs.getString(KEY_METER, DEFAULT_METER));

        final EditText etLimit = new EditText(this);
        etLimit.setHint("লো-ব্যালেন্স অ্যালার্ট সীমা (টাকা)");
        etLimit.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etLimit.setText(String.valueOf((int) prefs.getFloat(KEY_LIMIT, 150f)));

        layout.addView(etMeter);
        layout.addView(etLimit);

        new AlertDialog.Builder(this)
                .setTitle("মিটার ও অ্যালার্ট সেটিংস")
                .setView(layout)
                .setPositiveButton("সেভ", (d, w) -> {
                    String m = etMeter.getText().toString().trim();
                    String l = etLimit.getText().toString().trim();
                    if (!m.isEmpty()) {
                        prefs.edit().putString(KEY_METER, m).apply();
                    }
                    if (!l.isEmpty()) {
                        prefs.edit().putFloat(KEY_LIMIT, Float.parseFloat(l)).apply();
                    }
                    updateTopInfo();
                    webView.reload();
                })
                .setNegativeButton("বাতিল", null)
                .show();
    }

    public void copyAndOpenBkash() {
        String meter = prefs.getString(KEY_METER, DEFAULT_METER);
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("NESCO Meter", meter));
        }
        Toast.makeText(this, "মিটার নম্বর কপি হয়েছে: " + meter, Toast.LENGTH_SHORT).show();

        Intent bkashIntent = getPackageManager().getLaunchIntentForPackage("com.bKash.customerapp");
        if (bkashIntent != null) {
            startActivity(bkashIntent);
        } else {
            Toast.makeText(this, "ফোনে bKash অ্যাপ পাওয়া যায়নি, নম্বর কপি করা আছে।", Toast.LENGTH_LONG).show();
        }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }
    }

    private void scheduleBackgroundCheck() {
        PeriodicWorkRequest workRequest = new PeriodicWorkRequest.Builder(
                BalanceCheckWorker.class, 6, TimeUnit.HOURS)
                .build();
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                "NescoBalanceMonitor",
                ExistingPeriodicWorkPolicy.KEEP,
                workRequest
        );
    }

    private class NescoJsBridge {
        @JavascriptInterface
        public void onPageText(String text) {
            if (text == null) return;
            Pattern p = Pattern.compile("(?:Remaining|Balance|অবশিষ্ট)[^0-9\\-]*([0-9]+\\.[0-9]{2})", Pattern.CASE_INSENSITIVE);
            Matcher m = p.matcher(text);
            if (m.find()) {
                try {
                    float bal = Float.parseFloat(m.group(1));
                    prefs.edit().putFloat(KEY_LAST_BAL, bal).apply();
                    runOnUiThread(() -> updateTopInfo());
                } catch (Exception ignored) {
                }
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
