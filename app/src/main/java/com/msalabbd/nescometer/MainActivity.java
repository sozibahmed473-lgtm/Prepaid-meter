package com.msalabbd.nescometer;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

public class MainActivity extends Activity {

    public static final String PREFS_NAME = "NescoPrefs";
    public static final String KEY_METER = "meter_no";
    public static final String KEY_LIMIT = "alert_limit";
    public static final String KEY_LAST_BAL = "last_balance";
    public static final String KEY_FIRST_BAL = "first_balance";
    public static final String KEY_FIRST_TIME = "first_time";
    public static final String KEY_DAILY_USAGE = "daily_usage_text";
    public static final String KEY_CHARGES_JSON = "charges_json";
    public static final String KEY_DAILY_JSON = "daily_json";
    public static final String DEFAULT_METER = "31011188512";

    private WebView webView;
    private TextView tvBalanceVal;
    private TextView tvDailyVal;
    private TextView tvChargeVal;
    private TextView tvSubInfo;
    private SharedPreferences prefs;
    private boolean triedHttpFallback = false;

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

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#121212"));

        // Header Bar
        LinearLayout headerBar = new LinearLayout(this);
        headerBar.setOrientation(LinearLayout.HORIZONTAL);
        headerBar.setBackgroundColor(Color.parseColor("#1A1A1A"));
        headerBar.setPadding(20, 14, 20, 10);
        headerBar.setGravity(Gravity.CENTER_VERTICAL);

        tvSubInfo = new TextView(this);
        tvSubInfo.setTextColor(Color.parseColor("#B0BEC5"));
        tvSubInfo.setTextSize(11);
        tvSubInfo.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        Button btnRefresh = createMiniButton("↻", "#263238");
        btnRefresh.setOnClickListener(v -> {
            triedHttpFallback = false;
            webView.loadUrl("https://prepaid.nesco.gov.bd");
        });

        Button btnCharges = createMiniButton("চার্জ", "#2E3B4E");
        LinearLayout.LayoutParams chgParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chgParams.setMargins(8, 0, 0, 0);
        btnCharges.setLayoutParams(chgParams);
        btnCharges.setOnClickListener(v -> showChargesAndUsageDialog());

        Button btnSettings = createMiniButton("সেটিংস", "#2C2C2C");
        LinearLayout.LayoutParams setParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        setParams.setMargins(8, 0, 0, 0);
        btnSettings.setLayoutParams(setParams);
        btnSettings.setOnClickListener(v -> showSettingsDialog());

        Button btnRecharge = createMiniButton("রিচার্জ", "#00796B");
        LinearLayout.LayoutParams recParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        recParams.setMargins(8, 0, 0, 0);
        btnRecharge.setLayoutParams(recParams);
        btnRecharge.setOnClickListener(v -> copyAndOpenBkash());

        headerBar.addView(tvSubInfo);
        headerBar.addView(btnRefresh);
        headerBar.addView(btnCharges);
        headerBar.addView(btnSettings);
        headerBar.addView(btnRecharge);

        // 3-Column Summary Dashboard
        LinearLayout statsRow = new LinearLayout(this);
        statsRow.setOrientation(LinearLayout.HORIZONTAL);
        statsRow.setBackgroundColor(Color.parseColor("#1E1E1E"));
        statsRow.setPadding(16, 10, 16, 12);

        tvBalanceVal = createStatCard(statsRow, "বর্তমান ব্যালেন্স", "#4DB6AC");
        tvDailyVal = createStatCard(statsRow, "দৈনিক ব্যবহার", "#FFB74D");
        tvChargeVal = createStatCard(statsRow, "সর্বশেষ চার্জ", "#E57373");

        updateDashboardUI();

        // WebView Setup
        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor("#181818"));
        webView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        settings.setUserAgentString("Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36");

        webView.addJavascriptInterface(new NescoJsBridge(), "AndroidBridge");
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @SuppressLint("WebViewClientOnReceivedSslError")
            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.proceed();
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request != null && request.isForMainFrame() && !triedHttpFallback) {
                    triedHttpFallback = true;
                    view.loadUrl("http://prepaid.nesco.gov.bd");
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                String meter = prefs.getString(KEY_METER, DEFAULT_METER);
                String js = buildExtractionAndDarkModeJs(meter);
                view.evaluateJavascript(js, null);
            }
        });

        root.addView(headerBar);
        root.addView(statsRow);
        root.addView(webView);
        setContentView(root);

        webView.loadUrl("https://prepaid.nesco.gov.bd");
    }

    private TextView createStatCard(LinearLayout parent, String title, String valueColorHex) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundColor(Color.parseColor("#252525"));
        card.setPadding(14, 10, 14, 10);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        cardParams.setMargins(5, 0, 5, 0);
        card.setLayoutParams(cardParams);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextColor(Color.parseColor("#9E9E9E"));
        tvTitle.setTextSize(10);

        TextView tvValue = new TextView(this);
        tvValue.setText("লোড হচ্ছে...");
        tvValue.setTextColor(Color.parseColor(valueColorHex));
        tvValue.setTextSize(12);
        tvValue.setTypeface(null, Typeface.BOLD);
        tvValue.setPadding(0, 4, 0, 0);

        card.addView(tvTitle);
        card.addView(tvValue);
        parent.addView(card);
        return tvValue;
    }

    private Button createMiniButton(String text, String hexColor) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(11);
        btn.setAllCaps(false);
        btn.setBackgroundColor(Color.parseColor(hexColor));
        btn.setPadding(14, 6, 14, 6);
        btn.setMinimumHeight(0);
        btn.setMinHeight(0);
        btn.setMinimumWidth(0);
        btn.setMinWidth(0);
        return btn;
    }

    private String buildExtractionAndDarkModeJs(String meter) {
        return "javascript:(function() {" +
                "if (!document.body || !document.body.innerText || document.body.innerText.trim().length < 5) return;" +
                "if (!document.getElementById('nesco-dark-css')) {" +
                "  var style = document.createElement('style');" +
                "  style.id = 'nesco-dark-css';" +
                "  style.innerHTML = 'body, .container, .card, .panel, .box, table, td, th { background-color: #161616 !important; color: #E0E0E0 !important; border-color: #333 !important; } input, select { background-color: #262626 !important; color: #FFF !important; border: 1px solid #555 !important; padding: 6px !important; } th { background-color: #1F2937 !important; }';" +
                "  document.head.appendChild(style);" +
                "}" +
                "var inputs = document.querySelectorAll('input[type=\"text\"], input[type=\"number\"]');" +
                "if (inputs.length > 0 && !inputs[0].value) {" +
                "  inputs[0].value = '" + meter + "';" +
                "  inputs[0].dispatchEvent(new Event('input', { bubbles: true }));" +
                "  inputs[0].dispatchEvent(new Event('change', { bubbles: true }));" +
                "  var hasCaptcha = document.body.innerText.toLowerCase().includes('captcha') || inputs.length > 1;" +
                "  if (!hasCaptcha) {" +
                "    var btn = document.querySelector('button[type=\"submit\"], input[type=\"submit\"]');" +
                "    if (btn) btn.click();" +
                "  }" +
                "}" +
                "function parsePortalData() {" +
                "  var text = document.body.innerText || '';" +
                "  var balMatch = text.match(/(?:Remaining|Balance|অবশিষ্ট)[^0-9\\-]*([0-9]+\\.[0-9]{2})/i);" +
                "  var balance = balMatch ? balMatch[1] : '';" +
                "  var dailyRows = [];" +
                "  var chargeRows = [];" +
                "  var tables = document.querySelectorAll('table');" +
                "  tables.forEach(function(tbl) {" +
                "    var headerText = (tbl.innerText || '').toLowerCase();" +
                "    var rows = tbl.querySelectorAll('tr');" +
                "    rows.forEach(function(tr, idx) {" +
                "      if (idx === 0) return;" +
                "      var cols = Array.from(tr.querySelectorAll('td, th')).map(function(c){ return c.innerText.trim().replace(/\\s+/g, ' '); });" +
                "      if (cols.length >= 2) {" +
                "        if (headerText.includes('vat') || headerText.includes('demand') || headerText.includes('recharge') || headerText.includes('token') || headerText.includes('rent')) {" +
                "          chargeRows.push(cols.join(' | '));" +
                "        } else if (headerText.includes('kwh') || headerText.includes('unit') || headerText.includes('consumption') || headerText.includes('date')) {" +
                "          dailyRows.push(cols.join(' | '));" +
                "        }" +
                "      }" +
                "    });" +
                "  });" +
                "  var payload = JSON.stringify({ balance: balance, daily: dailyRows.slice(0, 15), charges: chargeRows.slice(0, 10) });" +
                "  AndroidBridge.onPortalData(payload);" +
                "}" +
                "setTimeout(parsePortalData, 2000);" +
                "setTimeout(parsePortalData, 5000);" +
                "})()";
    }

    private void updateDashboardUI() {
        String meter = prefs.getString(KEY_METER, DEFAULT_METER);
        float limit = prefs.getFloat(KEY_LIMIT, 150f);
        float lastBal = prefs.getFloat(KEY_LAST_BAL, -1f);

        tvSubInfo.setText(meter + "\nঅ্যালার্ট: <" + (int) limit + "৳");

        if (lastBal >= 0) {
            tvBalanceVal.setText(String.format(Locale.US, "%.2f ৳", lastBal));
        } else {
            tvBalanceVal.setText("সাবমিট করুন");
        }

        String dailyStr = prefs.getString(KEY_DAILY_USAGE, "");
        if (!dailyStr.isEmpty()) {
            tvDailyVal.setText(dailyStr);
        } else {
            float firstBal = prefs.getFloat(KEY_FIRST_BAL, -1f);
            long firstTime = prefs.getLong(KEY_FIRST_TIME, 0L);
            if (firstBal > lastBal && lastBal >= 0 && firstTime > 0) {
                double days = (System.currentTimeMillis() - firstTime) / (1000.0 * 60 * 60 * 24);
                if (days >= 0.25) {
                    double perDay = (firstBal - lastBal) / days;
                    int estDays = perDay > 0 ? (int) (lastBal / perDay) : 0;
                    tvDailyVal.setText(String.format(Locale.US, "~%.1f ৳/দিন (%d দিন)", perDay, estDays));
                } else {
                    tvDailyVal.setText("হিসাব চলছে...");
                }
            } else {
                tvDailyVal.setText("পোর্টাল দেখুন");
            }
        }

        try {
            JSONArray charges = new JSONArray(prefs.getString(KEY_CHARGES_JSON, "[]"));
            if (charges.length() > 0) {
                String latest = charges.getString(0);
                tvChargeVal.setText(latest.length() > 20 ? latest.substring(0, 20) + "..." : latest);
            } else {
                tvChargeVal.setText("৫% ভ্যাট + ফিক্সড");
            }
        } catch (Exception e) {
            tvChargeVal.setText("৫% ভ্যাট + ফিক্সড");
        }
    }

    private void showChargesAndUsageDialog() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#1A1A1A"));

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(36, 28, 36, 28);

        TextView tvContent = new TextView(this);
        tvContent.setTextColor(Color.parseColor("#E0E0E0"));
        tvContent.setTextSize(13);
        tvContent.setLineSpacing(6f, 1.1f);

        StringBuilder sb = new StringBuilder();
        float lastBal = prefs.getFloat(KEY_LAST_BAL, -1f);
        sb.append("• বর্তমান অবশিষ্ট ব্যালেন্স: ")
          .append(lastBal >= 0 ? String.format(Locale.US, "%.2f টাকা", lastBal) : "পোর্টালে লোড হয়নি")
          .append("\n\n");

        sb.append("━━ পোর্টালের রিচার্জ ও সকল চার্জ ━━\n");
        try {
            JSONArray charges = new JSONArray(prefs.getString(KEY_CHARGES_JSON, "[]"));
            if (charges.length() > 0) {
                for (int i = 0; i < charges.length(); i++) {
                    sb.append(i + 1).append(". ").append(charges.getString(i)).append("\n");
                }
            } else {
                sb.append("পোর্টালে মিটার নম্বর সাবমিট হলে সর্বশেষ রিচার্জের ভ্যাট, ডিমান্ড চার্জ, মিটার ভাড়া ও টোকেন এখানে অটোমেটিক সেভ হবে।\n");
            }
        } catch (Exception ignored) {
        }

        sb.append("\n━━ দৈনিক ব্যবহার (Daily Usage) ━━\n");
        try {
            JSONArray daily = new JSONArray(prefs.getString(KEY_DAILY_JSON, "[]"));
            if (daily.length() > 0) {
                for (int i = 0; i < daily.length(); i++) {
                    sb.append("• ").append(daily.getString(i)).append("\n");
                }
            } else {
                sb.append("পোর্টালে দৈনিক খরচের টেবিল ওপেন করলে প্রতিদিনের ইউনিট ও টাকার হিসাব এখানে দেখা যাবে।\n");
            }
        } catch (Exception ignored) {
        }

        sb.append("\n━━ নেসকো নির্ধারিত মাসিক ও রিচার্জ চার্জ ━━\n")
          .append("• সরকারি ভ্যাট: প্রতিটি রিচার্জে ৫%\n")
          .append("• প্রিপেইড রিবেট: নিট বিলে ০.৫% ছাড়\n")
          .append("• ডিমান্ড চার্জ (মাসে একবার): ৪২ টাকা / প্রতি কিলোওয়াট\n")
          .append("  (১ kW = ৪২৳, ২ kW = ৮৪৳, ৩ kW = ১২৬৳)\n")
          .append("• সিঙ্গেল ফেজ মিটার ভাড়া (মাসে একবার): ৪০ টাকা\n");

        tvContent.setText(sb.toString());
        container.addView(tvContent);
        scroll.addView(container);

        new AlertDialog.Builder(this)
                .setTitle("দৈনিক ব্যবহার ও সকল চার্জ")
                .setView(scroll)
                .setPositiveButton("ঠিক আছে", null)
                .setNeutralButton("পোর্টাল রিফ্রেশ", (d, w) -> {
                    triedHttpFallback = false;
                    webView.loadUrl("https://prepaid.nesco.gov.bd");
                })
                .show();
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
                    updateDashboardUI();
                    triedHttpFallback = false;
                    webView.loadUrl("https://prepaid.nesco.gov.bd");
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
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }
    }

    private void scheduleBackgroundCheck() {
        JobScheduler scheduler = (JobScheduler) getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler != null) {
            ComponentName componentName = new ComponentName(this, BalanceCheckService.class);
            JobInfo jobInfo = new JobInfo.Builder(781, componentName)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(6 * 60 * 60 * 1000L)
                    .setPersisted(true)
                    .build();
            scheduler.schedule(jobInfo);
        }
    }

    private class NescoJsBridge {
        @JavascriptInterface
        public void onPortalData(String jsonStr) {
            if (jsonStr == null || jsonStr.isEmpty()) return;
            try {
                JSONObject obj = new JSONObject(jsonStr);
                SharedPreferences.Editor editor = prefs.edit();

                String balStr = obj.optString("balance", "");
                if (!balStr.isEmpty()) {
                    float bal = Float.parseFloat(balStr);
                    editor.putFloat(KEY_LAST_BAL, bal);
                    if (!prefs.contains(KEY_FIRST_BAL) || prefs.getFloat(KEY_FIRST_BAL, -1f) < bal) {
                        editor.putFloat(KEY_FIRST_BAL, bal);
                        editor.putLong(KEY_FIRST_TIME, System.currentTimeMillis());
                    }
                }

                JSONArray dailyArr = obj.optJSONArray("daily");
                if (dailyArr != null && dailyArr.length() > 0) {
                    editor.putString(KEY_DAILY_JSON, dailyArr.toString());
                    String firstRow = dailyArr.getString(0);
                    String[] parts = firstRow.split("\\|");
                    if (parts.length >= 2) {
                        editor.putString(KEY_DAILY_USAGE, parts[parts.length - 1].trim());
                    }
                }

                JSONArray chargesArr = obj.optJSONArray("charges");
                if (chargesArr != null && chargesArr.length() > 0) {
                    editor.putString(KEY_CHARGES_JSON, chargesArr.toString());
                }

                editor.apply();
                runOnUiThread(() -> updateDashboardUI());
            } catch (Exception ignored) {
            }
        }
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
