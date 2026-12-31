package com.msalabbd.nescometer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class BalanceCheckService extends JobService {

    private static final String CHANNEL_ID = "nesco_low_balance";

    @Override
    public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            try {
                SharedPreferences prefs = getSharedPreferences(MainActivity.PREFS_NAME, Context.MODE_PRIVATE);
                String meterNo = prefs.getString(MainActivity.KEY_METER, MainActivity.DEFAULT_METER);
                float limit = prefs.getFloat(MainActivity.KEY_LIMIT, 150.0f);

                Float currentBalance = fetchBalanceFromPortal(meterNo);
                if (currentBalance != null) {
                    prefs.edit().putFloat(MainActivity.KEY_LAST_BAL, currentBalance).apply();
                    if (currentBalance <= limit) {
                        sendLowBalanceNotification(meterNo, currentBalance);
                    }
                } else {
                    float savedBal = prefs.getFloat(MainActivity.KEY_LAST_BAL, -1f);
                    if (savedBal >= 0 && savedBal <= limit) {
                        sendLowBalanceNotification(meterNo, savedBal);
                    }
                }
            } finally {
                jobFinished(params, false);
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }

    private Float fetchBalanceFromPortal(String meterNo) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL("https://prepaid.nesco.gov.bd");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(15000);
            conn.setDoOutput(true);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");

            String postData = "cust_no=" + meterNo + "&submit=Submit";
            try (OutputStream os = conn.getOutputStream()) {
                os.write(postData.getBytes(StandardCharsets.UTF_8));
            }

            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append("\n");
            }
            reader.close();

            String html = sb.toString().replaceAll("<[^>]*>", " ");
            Pattern p = Pattern.compile("(?:Remaining|Balance|অবশিষ্ট)[^0-9\\-]*([0-9]+\\.[0-9]{2})", Pattern.CASE_INSENSITIVE);
            Matcher m = p.matcher(html);
            if (m.find()) {
                return Float.parseFloat(m.group(1));
            }
        } catch (Exception ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    private void sendLowBalanceNotification(String meterNo, float balance) {
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "NESCO Low Balance Alert",
                    NotificationManager.IMPORTANCE_HIGH
            );
            manager.createNotificationChannel(channel);
        }

        Intent intent = new Intent(this, MainActivity.class);
        intent.putExtra("OPEN_BKASH", true);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        PendingIntent pendingIntent = PendingIntent.getActivity(
                this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Notification.Builder builder = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        builder.setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("বিদ্যুৎ ব্যালেন্স কমে গেছে: " + String.format("%.2f", balance) + " ৳")
                .setContentText("মিটার (" + meterNo + ") কপি করে বিকাশে রিচার্জ করতে ট্যাপ করুন।")
                .setAutoCancel(true)
                .setContentIntent(pendingIntent);

        manager.notify(781, builder.build());
    }
}
