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
    private AlertDialog storageDialog;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("设置");
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12), dp(8), dp(12), dp(16));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true); scroll.addView(body); setContentView(scroll);
        label(body, "ezBPM", 36);
        String version;
        try { version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (android.content.pm.PackageManager.NameNotFoundException impossible) { throw new IllegalStateException(impossible); }
        label(body, "版本 " + version, 14);
        body.addView(new View(this),new LinearLayout.LayoutParams(1,dp(16)));
        label(body,"by IQ Online Studio, github.com/iqonli/ezBPM. 本项目使用MIT许可证。",16);
        body.addView(new View(this),new LinearLayout.LayoutParams(1,dp(16)));
        preference(body, "判定与振动").setOnClickListener(v -> {
            feedback(v); startActivity(new Intent(this, TapSettingsActivity.class));
        });
        preference(body, "Samples音量").setOnClickListener(v -> {
            feedback(v); startActivity(new Intent(this, SampleVolumeActivity.class));
        });
        preference(body, "存储空间").setOnClickListener(v -> { feedback(v); showStorage(); });
        preference(body, "GitHub").setOnClickListener(v -> {
            feedback(v);
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/iqonli/ezBPM"));
            try { startActivity(intent); }
            catch (android.content.ActivityNotFoundException unavailable) {
                new AlertDialog.Builder(this).setMessage("https://github.com/iqonli/ezBPM")
                        .setPositiveButton(android.R.string.ok, null).show();
            }
        });
    }

    private void showStorage() {
        usage = new TextView(this); usage.setText("…"); usage.setTextSize(16);
        usage.setPadding(dp(24), dp(12), dp(24), dp(12));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("存储空间").setView(usage)
                .setPositiveButton("清除缓存", null).create();
        dialog.setOnDismissListener(ignored -> { if (storageDialog == dialog) storageDialog = null; });
        storageDialog = dialog;
        dialog.show(); clear = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        clear.setOnClickListener(v -> {
            feedback(v);
            scan(true);
        });
        scan(false);
    }

    @Override public boolean onOptionsItemSelected(android.view.MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }

    private void scan(boolean clean) {
        if (storageDialog == null || !storageDialog.isShowing()) return;
        final TextView output = usage;
        final Button action = clear;
        action.setEnabled(false);
        storage.execute(() -> {
            boolean success = !clean || clearContents(getCacheDir()) & clearContents(getCodeCacheDir());
            long data = size(getFilesDir()) + size(new File(getApplicationInfo().dataDir, "shared_prefs"));
            long cache = size(getCacheDir()) + size(getCodeCacheDir());
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                output.setText("数据：" + Formatter.formatFileSize(this, data)
                        + "\n缓存：" + Formatter.formatFileSize(this, cache)
                        + (success ? "" : "\n部分缓存文件无法删除。"));
                action.setEnabled(true);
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
        view.setTextColor(0xFF757575); view.setPadding(dp(4), dp(10), dp(4), dp(6));
        body.addView(view, new LinearLayout.LayoutParams(-1, -2)); return view;
    }

    private Button preference(LinearLayout body, String text) {
        Button button = new Button(this); button.setText(text); button.setAllCaps(false);
        button.setStateListAnimator(null); button.setElevation(0); button.setTranslationZ(0);
        button.setTextSize(16); button.setTextColor(0xFF333333);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        android.util.TypedValue value = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        button.setBackgroundResource(value.resourceId);
        button.setPadding(dp(4), dp(12), dp(4), dp(12)); button.setMinHeight(dp(56));
        body.addView(button, new LinearLayout.LayoutParams(-1, -2));
        View divider = new View(this); divider.setBackgroundColor(0xFFDDDDDD);
        body.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        return button;
    }

    private void feedback(View view) { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    @Override protected void onDestroy() { if (storageDialog != null) storageDialog.dismiss(); storage.shutdown(); super.onDestroy(); }
}
