package com.iqonli.ezbpm;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Toast;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class SampleVolumeActivity extends Activity {
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicReferenceArray<PcmSample> samples = new java.util.concurrent.atomic.AtomicReferenceArray<>(8);
    private SamplePreviewPlayer preview;
    private int[] volumes;
    private boolean resumed;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state); setTitle("Samples音量");
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);
        volumes = SampleVolumes.read(this);
        preview = new SamplePreviewPlayer(message -> runOnUiThread(() -> {
            if (!isFinishing() && !isDestroyed()) Toast.makeText(this, message, Toast.LENGTH_LONG).show();
        }));
        FocusLayout body = new FocusLayout(this); body.setPadding(dp(12), dp(8), dp(12), dp(16));
        for (int i = 0; i < 8; i++) {
            final int slot = i;
            LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL);
            Button number = button(String.valueOf(i + 1));
            number.setOnClickListener(v -> audition(slot)); row.addView(number, new LinearLayout.LayoutParams(dp(48), dp(48)));
            SeekBar slider = new SeekBar(this); slider.setMax(100); slider.setProgress(volumes[i]);
            slider.setContentDescription("Sample " + (i + 1) + " 音量");
            row.addView(slider, new LinearLayout.LayoutParams(0, dp(48), 1));
            Button value = button(String.valueOf(volumes[i]));
            row.addView(value, new LinearLayout.LayoutParams(dp(56), dp(48)));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                    value.setText(String.valueOf(progress));
                    if (fromUser) setVolume(slot, progress);
                }
                @Override public void onStartTrackingTouch(SeekBar bar) { }
                @Override public void onStopTrackingTouch(SeekBar bar) { }
            });
            value.setOnClickListener(v -> editVolume(slot, slider));
            body.addView(row, new LinearLayout.LayoutParams(-1, dp(56)));
            loader.execute(() -> {
                try { load(slot); }
                catch (Exception failure) { /* A failed Sample reports its cause when auditioned. */ }
            });
        }
        ScrollView scroll = new ScrollView(this); scroll.addView(body); setContentView(scroll);
    }

    private PcmSample load(int slot) throws Exception {
        if (samples.get(slot) == null) {
            PcmSample sample = PcmSampleStore.load(getFilesDir(), slot, "Sample " + (slot + 1));
            if (sample == null) sample = AudioSampleDecoder.decodeFile(this, BuiltInSamples.materialize(this, slot), BuiltInSamples.NAMES[slot]);
            samples.set(slot, sample);
        }
        return samples.get(slot);
    }

    private void audition(int slot) {
        loader.execute(() -> {
            try {
                PcmSample sample = load(slot);
                runOnUiThread(() -> { if (resumed && !isFinishing() && !isDestroyed()) preview.play(sample, volumes[slot] / 100f); });
            } catch (Exception failure) {
                runOnUiThread(() -> { if (!isFinishing() && !isDestroyed())
                    Toast.makeText(this, "试听失败：" + failure.getMessage(), Toast.LENGTH_LONG).show(); });
            }
        });
    }

    private void setVolume(int slot, int value) {
        volumes[slot] = value; SampleVolumes.set(this, slot, value);
        PcmSample sample = samples.get(slot); if (sample != null) preview.setGain(sample, value / 100f);
    }

    private void editVolume(int slot, SeekBar slider) {
        FocusLayout content = new FocusLayout(this); content.setPadding(dp(24), dp(8), dp(24), dp(8));
        EditText input = new EditText(this); input.setSingleLine(true); input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(volumes[slot])); input.setSelectAllOnFocus(true);
        content.addView(input, new LinearLayout.LayoutParams(-1, dp(48)));
        FocusDialog dialog = FocusDialog.editor(this, "设置音量", content);
        dialog.setButton(AlertDialog.BUTTON_NEGATIVE, "取消", (android.content.DialogInterface.OnClickListener) null);
        dialog.setButton(AlertDialog.BUTTON_POSITIVE, "确定", (android.content.DialogInterface.OnClickListener) null);
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                int value = Integer.parseInt(input.getText().toString().trim());
                if (value < 0 || value > 100) throw new NumberFormatException();
                setVolume(slot, value); slider.setProgress(value); dialog.dismiss();
            } catch (NumberFormatException invalid) { input.setError("0–100"); }
        });
        input.requestFocus(); input.post(() -> {
            InputMethodManager ime = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (ime != null) ime.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    private Button button(String text) {
        Button button = new Button(this); button.setText(text); button.setAllCaps(false);
        button.setPadding(0, 0, 0, 0); button.setMinWidth(0); button.setMinimumWidth(0);
        button.setStateListAnimator(null); button.setElevation(0);
        button.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP)
                v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            return false;
        });
        return button;
    }
    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    @Override public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }
    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        FocusLayout.clearOutside(getWindow().getDecorView(), event);
        return super.dispatchTouchEvent(event);
    }
    @Override protected void onResume() { super.onResume(); resumed = true; }
    @Override protected void onPause() { resumed = false; preview.stop(); super.onPause(); }
    @Override protected void onDestroy() { loader.shutdownNow(); preview.release(); super.onDestroy(); }
}
