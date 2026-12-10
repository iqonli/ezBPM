package com.iqonli.ezbpm;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Uses ezCD's native page spacing, labels and flat buttons. */
public final class SettingsActivity extends Activity {
    private final ExecutorService storage = Executors.newSingleThreadExecutor();
    private TextView usage;
    private Button clear;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12), dp(8), dp(12), dp(16));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true); scroll.addView(body); setContentView(scroll);
        Button back = button(body, "‹  Settings");
        back.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        back.setOnClickListener(v -> { feedback(v); finish(); });
        label(body, "ezBPM", 36);
        String version;
        try { version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (android.content.pm.PackageManager.NameNotFoundException impossible) { throw new IllegalStateException(impossible); }
        label(body, "Version " + version, 14);
        label(body, "Storage", 18);
        usage = label(body, "…", 14);
        clear = button(body, "Clear cache");
        clear.setOnClickListener(v -> {
            feedback(v);
            new AlertDialog.Builder(this).setTitle("Clear cache?")
                    .setMessage("Loop and imported Samples will be kept.")
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton("Clear", (dialog, which) -> scan(true)).show();
        });
        button(body, "GitHub").setOnClickListener(v -> {
            feedback(v);
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/iqonli/ezBPM"));
            try { startActivity(intent); }
            catch (android.content.ActivityNotFoundException unavailable) {
                new AlertDialog.Builder(this).setMessage("https://github.com/iqonli/ezBPM")
                        .setPositiveButton(android.R.string.ok, null).show();
            }
        });
        scan(false);
    }

    private void scan(boolean clean) {
        clear.setEnabled(false);
        storage.execute(() -> {
            boolean success = !clean || clearContents(getCacheDir()) & clearContents(getCodeCacheDir());
            long data = size(getFilesDir()) + size(new File(getApplicationInfo().dataDir, "shared_prefs"));
            long cache = size(getCacheDir()) + size(getCodeCacheDir());
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                usage.setText("Data: " + Formatter.formatFileSize(this, data)
                        + "\nCache: " + Formatter.formatFileSize(this, cache)
                        + (success ? "" : "\nSome cache files could not be removed."));
                clear.setEnabled(true);
            });
        });
    }

    static long size(File file) {
        if (!file.isDirectory()) return file.length();
        long total = 0;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) total += size(child);
        return total;
    }

    static boolean clearContents(File directory) {
        File[] files = directory.listFiles();
        if (files == null) return !directory.exists() || !directory.isDirectory();
        boolean success = true;
        for (File file : files) {
            if (file.isDirectory()) success &= clearContents(file);
            success &= file.delete();
        }
        return success;
    }

    private TextView label(LinearLayout body, String text, int sp) {
        TextView view = new TextView(this); view.setText(text); view.setTextSize(sp);
        view.setTextColor(0xFF333333); view.setPadding(dp(4), dp(10), dp(4), dp(6));
        body.addView(view, new LinearLayout.LayoutParams(-1, -2)); return view;
    }

    private Button button(LinearLayout body, String text) {
        Button button = new Button(this); button.setText(text); button.setAllCaps(false);
        button.setStateListAnimator(null); button.setElevation(0);
        body.addView(button, new LinearLayout.LayoutParams(-1, -2)); return button;
    }

    private void feedback(View view) { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    @Override protected void onDestroy() { storage.shutdown(); super.onDestroy(); }
}
