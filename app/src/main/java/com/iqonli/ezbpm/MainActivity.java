package com.iqonli.ezbpm;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.SeekBar;
import android.widget.ImageView;
import android.view.Choreographer;
import android.view.Display;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ScrollView;
import android.widget.LinearLayout;
import android.widget.HorizontalScrollView;
import android.widget.TextView;
import android.widget.Switch;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.ConcurrentHashMap;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.ItemTouchHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.Locale;
import java.math.BigDecimal;

/** Existing ezBPM UI with independent native tempo, decoding, scheduling and playback engines. */
public class MainActivity extends Activity {
    private static final int BG = 0xFFF9F9F9, WHITE = Color.WHITE;
    private static final int FG = 0xFF333333, MUTED = 0xFF777777;
    private static final int BLUE = 0xFF1976D2, ACCENT = 0xFF2196F3;
    private static final int LINE = 0xFFE7E7E7;
    private static final int GREEN = 0xFF4CAF50;
    private static final int HAPTIC_BUTTON = 0, HAPTIC_TOGGLE = 1, HAPTIC_ACTION = 2;
    private static final int HAPTIC_CONFIRM = 3, HAPTIC_DELETE = 4, HAPTIC_TAP = 5, HAPTIC_LONG_PRESS = 6;
    private final ArrayList<CardItem> cards = new ArrayList<>();
    private String[] samples = {"Kick", "Clap", "Snare", "Closed hat", "Open hat", "Hi-hat", "Ride", "Crash"};
    private boolean[] sampleBuiltIn = {true, true, true, true, true, true, true, true};
    private File[] sampleSourceFiles = new File[8];
    private long nextId = 1;
    private boolean drumPage, swing, locked, playing;
    private EditHistory<LoopSnapshot> history;
    private boolean restoringHistory;
    private MenuItem undoMenu, redoMenu, editorMenu;
    private static final int MENU_UNDO=10001, MENU_REDO=10002, MENU_EDITOR=10003, MENU_SETTINGS=10004;
    private long sliderEditingId = -1;
    private final android.content.SharedPreferences.OnSharedPreferenceChangeListener volumeListener = this::onVolumesChanged;
    private int importing = -1, taps;
    private Double stableBpm;
    private Double displayBpm;
    private boolean tapUncertain;
    private FrameLayout pageHost;
    private LinearLayout root;
    private TextView[] tabs = new TextView[2];
    private View[] indicators = new View[2];
    private TextView tapValue;
    private BeatMarks beatMarks;
    private RecyclerView list;
    private CardAdapter adapter;
    private Button renderButton, playButton;
    private Button[] sampleButtons = new Button[8];
    private ImageButton addButton;
    private LinearLayout multiActionStack;
    private ImageButton[] multiActionButtons;
    private boolean multiSelectMode;
    private final Set<Long> selectedCardIds = new HashSet<>();
    private final CopyFeedback copyFeedback = new CopyFeedback();
    private boolean feedbackResumed;
    private final Choreographer.FrameCallback copyFrameCallback = frameTime -> {
        if (feedbackResumed) syncCopyFeedback();
    };

    // Backend state. These fields do not create or restyle any views.
    private String[] sampleUris = new String[8];
    private final ConcurrentHashMap<Integer, AtomicInteger> sampleLoadGeneration = new ConcurrentHashMap<>();
    private CardItem playMemory, waitMemory;
    private SamplePreviewPlayer previewPlayer;
    private float[] sampleLevels = new float[8];
    private int[] sampleShades = {-1,-1,-1,-1,-1,-1,-1,-1};
    private final Choreographer.FrameCallback visualFrameCallback = new Choreographer.FrameCallback() {
        @Override public void doFrame(long frameTimeNanos) {
            if (!feedbackResumed || !playing || !drumPage || isFinishing() || isDestroyed()) return;
            updatePlaybackVisuals();
            Choreographer.getInstance().postFrameCallback(this);
        }
    };
    private PcmSample[] pcmSamples;
    private volatile float[] liveGains;
    private TapTempoEngine tempoEngine;
    private LoopAudioPlayer loopPlayer;
    private ExecutorService backendExecutor;
    private ExecutorService sampleExecutor;
    private ExecutorService meterExecutor;
    private final AtomicBoolean meterPending = new AtomicBoolean();
    private final AtomicInteger meterGeneration = new AtomicInteger();
    private java.util.concurrent.Future<?> renderFuture;
    private Handler mainHandler;
    private final AtomicInteger renderGeneration = new AtomicInteger();
    private Runnable hotRenderTask;
    private Runnable saveTask;
    private boolean startPending;
    private AlertDialog variableRenameDialog;
    private boolean variableRenamePending;
    private boolean hotRenderInFlight;
    private final java.util.Map<DrumLoopRenderer.RenderedLoop,Set<Long>> variableUse=new java.util.WeakHashMap<>();
    private float dragGrabY, dragBaseX, dragBaseY;
    private boolean renderPlanInvalid;
    private int sampleJobs;
    private boolean waitingForSamples;
    private DrumLoopRenderer.RenderedLoop vibrationLoop;
    private long lastVibrationElapsed = -1L;

    static class CardItem {
        long id;
        boolean play, block, vibration, set, slide;
        String min = "0", max = "200", step = "1";
        String name = "";
        ArrayList<Integer> samples = new ArrayList<>(Collections.singletonList(0));
        String unit = "BPM", value = "120", numerator = "1", denominator = "1";
        CardItem(long id, boolean play) { this.id = id; this.play = play; }
        Bundle save() {
            Bundle b = new Bundle();
            b.putLong("id", id); b.putBoolean("play", play);
            b.putBoolean("set", set); b.putString("name", name);
            b.putBoolean("slide", slide); b.putString("min",min); b.putString("max",max); b.putString("step",step);
            b.putIntegerArrayList("sampleIndices", new ArrayList<>(samples));
            b.putBoolean("block", block); b.putBoolean("vibration", vibration);
            b.putString("unit", unit); b.putString("value", value);
            b.putString("n", numerator); b.putString("d", denominator); return b;
        }
        static CardItem restore(Bundle b) {
            CardItem c = new CardItem(b.getLong("id"), b.getBoolean("play"));
            c.set = b.getBoolean("set", false); c.name = b.getString("name", "");
            c.slide = b.getBoolean("slide",false); c.min=b.getString("min","0"); c.max=b.getString("max","200"); c.step=b.getString("step","1");
            ArrayList<Integer> saved = b.getIntegerArrayList("sampleIndices");
            if (saved != null) c.samples = new ArrayList<>(saved);
            else c.samples = new ArrayList<>(Collections.singletonList(b.getInt("sample", 0)));
            c.block = b.getBoolean("block"); c.vibration = b.getBoolean("vibration", false);
            c.unit = b.getString("unit", "BPM"); c.value = b.getString("value", "120");
            c.numerator = b.getString("n", "1"); c.denominator = b.getString("d", "1"); return c;
        }
    }

    static class BatchSpec {
        boolean play = true;
        // 0=ignore, 1=unselected, 2=selected, independently for each Sample.
        final int[] sampleStates = new int[8];
        int mode = -1;
        boolean vibrationEnabled, vibrationValue;
        String value = "", unit = "", numerator = "", denominator = "";
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        mainHandler = new Handler(Looper.getMainLooper());
        backendExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "ezBPM-Backend");
            thread.setPriority(Thread.NORM_PRIORITY);
            return thread;
        });
        sampleExecutor = Executors.newSingleThreadExecutor(r -> new Thread(r,"ezBPM-SampleIO"));
        meterExecutor = Executors.newSingleThreadExecutor(r -> new Thread(r,"ezBPM-Meter"));
        pcmSamples = new PcmSample[8];
        previewPlayer = new SamplePreviewPlayer(message -> mainHandler.post(() -> {
            if (!isFinishing() && !isDestroyed()) {
                AppMessages.error(this, "试听失败：" + message);
            }
        }));
        tempoEngine = new TapTempoEngine();
        loopPlayer = new LoopAudioPlayer(message -> mainHandler.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (loopPlayer.isRunning()) return;
            playing = false; startPending = false; hotRenderInFlight = false;
            renderGeneration.incrementAndGet();
            if (renderFuture != null) renderFuture.cancel(true);
            if (hotRenderTask != null) mainHandler.removeCallbacks(hotRenderTask);
            hotRenderTask = null;
            updatePlayback();
            AppMessages.error(this, "播放失败：" + message);
        }));

        if (state == null) {
            if (!loadProject()) {
                CardItem variable = new CardItem(nextId++,false);
                variable.set=true; variable.name="var1"; variable.value="120"; cards.add(variable);
                CardItem play = new CardItem(nextId++,true); play.vibration=true; cards.add(play);
                CardItem wait = new CardItem(nextId++, false);
                wait.value = "var1";
                cards.add(wait);
                saveProjectNow();
            }
        } else {
            drumPage = state.getBoolean("drum");
            swing = state.getBoolean("swing");
            locked = state.getBoolean("locked");
            // An AudioTrack belongs to the old Activity instance; recreation resumes in stopped state.
            playing = false;
            taps = state.getInt("taps");
            importing = state.getInt("importing", -1);
            nextId = state.getLong("nextId", 1L);
            tapUncertain=state.getBoolean("tapUncertain",false);
            if (state.containsKey("bpm")) stableBpm = state.getDouble("bpm");
            if(state.containsKey("displayBpm"))displayBpm=state.getDouble("displayBpm");
            else displayBpm=stableBpm;
            String[] savedSamples = state.getStringArray("samples");
            if (savedSamples != null) { resizeSampleBank(savedSamples.length); System.arraycopy(savedSamples, 0, samples, 0, savedSamples.length); }
            String[] savedUris = state.getStringArray("sampleUris");
            if (savedUris != null) { resizeSampleBank(savedUris.length); System.arraycopy(savedUris, 0, sampleUris, 0, savedUris.length); }
            boolean[] savedBuiltIn = state.getBooleanArray("sampleBuiltIn");
            if (savedBuiltIn != null) { resizeSampleBank(savedBuiltIn.length); System.arraycopy(savedBuiltIn, 0, sampleBuiltIn, 0, savedBuiltIn.length); }
            ArrayList<Bundle> saved = state.getParcelableArrayList("cards");
            if (saved != null) for (Bundle b : saved) cards.add(CardItem.restore(b));
            Bundle savedPlayMemory = state.getBundle("playMemory");
            Bundle savedWaitMemory = state.getBundle("waitMemory");
            playMemory = savedPlayMemory == null ? null : CardItem.restore(savedPlayMemory);
            waitMemory = savedWaitMemory == null ? null : CardItem.restore(savedWaitMemory);
        }
        tempoEngine.setMode(swing ? TapTempoEngine.Mode.SWING : TapTempoEngine.Mode.NORMAL);
        if (displayBpm == null) displayBpm = stableBpm;
        if (stableBpm != null) tempoEngine.restoreReadout(stableBpm);
        getWindow().setStatusBarColor(BLUE);
        getWindow().setNavigationBarColor(BLUE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        Object retained = getLastNonConfigurationInstance();
        if (retained instanceof EditHistory<?>) history = (EditHistory<LoopSnapshot>) retained;
        else history = new EditHistory<>(snapshot(), 100);
        commitHistory();
        buildScreen();
        liveGains = SampleVolumes.gains(this); loopPlayer.setSampleGains(liveGains);
        SampleVolumes.preferences(this).registerOnSharedPreferenceChangeListener(volumeListener);
        loadSavedSamples();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        if(variableRenameDialog!=null)variableRenameDialog.dismiss();
        finishSliderGesture(); clearInput();
        if(variableRenameDialog!=null)variableRenameDialog.dismiss();
        commitHistory();
        super.onSaveInstanceState(out);
        out.putBoolean("drum", drumPage); out.putBoolean("swing", swing); out.putBoolean("locked", locked);
        out.putBoolean("playing", playing); out.putInt("taps", taps); out.putLong("nextId", nextId);
        out.putInt("importing", importing); out.putStringArray("samples", samples);
        out.putStringArray("sampleUris", sampleUris);
        out.putBooleanArray("sampleBuiltIn", sampleBuiltIn);
        out.putBoolean("tapUncertain",tapUncertain);
        if (stableBpm != null) out.putDouble("bpm", stableBpm);
        if (displayBpm != null) out.putDouble("displayBpm", displayBpm);
        ArrayList<Bundle> saved = new ArrayList<>(); for (CardItem c : cards) saved.add(c.save());
        out.putParcelableArrayList("cards", saved);
        if (playMemory != null) out.putBundle("playMemory", playMemory.save());
        if (waitMemory != null) out.putBundle("waitMemory", waitMemory.save());
    }

    private int nextSampleGeneration(int slot) {
        return sampleLoadGeneration.computeIfAbsent(slot, key -> new AtomicInteger()).incrementAndGet();
    }

    private int currentSampleGeneration(int slot) {
        AtomicInteger generation = sampleLoadGeneration.get(slot);
        return generation == null ? 0 : generation.get();
    }

    private void resizeSampleBank(int size) {
        if (size <= samples.length) return;
        int old = samples.length;
        samples = Arrays.copyOf(samples, size);
        sampleBuiltIn = Arrays.copyOf(sampleBuiltIn, size);
        sampleSourceFiles = Arrays.copyOf(sampleSourceFiles, size);
        sampleUris = Arrays.copyOf(sampleUris, size);
        sampleButtons = Arrays.copyOf(sampleButtons, size);
        pcmSamples = Arrays.copyOf(pcmSamples, size);
        sampleLevels = Arrays.copyOf(sampleLevels, size);
        sampleShades = Arrays.copyOf(sampleShades, size);
        Arrays.fill(sampleShades, old, size, -1);
        for (int i = old; i < size; i++) samples[i] = "Sample " + (i + 1);
    }

    private boolean compact() { return getResources().getConfiguration().screenHeightDp < 480; }

    private void buildScreen() {
        root = column(); root.setBackgroundColor(BG); root.setFocusableInTouchMode(true);
        setTitle("ezBPM");
        LinearLayout tabBar = row(); tabBar.setBackgroundColor(WHITE); tabBar.setElevation(dp(2));
        for (int i = 0; i < 2; i++) {
            final int index = i;
            LinearLayout cell = column(); cell.setBackgroundResource(selectable());
            tabs[i] = label(i == 0 ? "Tap Tempo" : "Loop", 14, MUTED);
            tabs[i].setGravity(Gravity.CENTER); tabs[i].setTypeface(Typeface.create("sans-serif-medium", 0));
            cell.addView(tabs[i], lp(-1, 0, 1));
            indicators[i] = new View(this); cell.addView(indicators[i], lp(-1, 3));
            installHaptics(cell, HAPTIC_TOGGLE);
            cell.setOnClickListener(v -> { if (drumPage != (index == 1)) { if (multiSelectMode) exitMultiSelect(); clearInput(); drumPage = index == 1; renderPage(); syncCopyFeedback(); } });
            tabBar.addView(cell, lp(0, 48, 1));
        }
        root.addView(tabBar, lp(-1, 48));
        pageHost = new FrameLayout(this); root.addView(pageHost, lp(-1, 0, 1));
        setContentView(root); root.requestFocus(); requestHighestRefreshRate(); renderPage();
    }

    private void renderPage() {
        pageHost.removeAllViews(); tapValue = null; beatMarks = null;
        invalidateOptionsMenu();
        updateHistoryButtons();
        for (int i = 0; i < 2; i++) {
            boolean active = drumPage == (i == 1);
            tabs[i].setTextColor(active ? BLUE : MUTED);
            indicators[i].setBackgroundColor(active ? ACCENT : Color.TRANSPARENT);
        }
        if (drumPage) buildDrum();
        else {
            if (previewPlayer != null) previewPlayer.stop();
            buildTap();
        }
        syncVisualUpdates();
    }

    private void recordTap(long time) {
        TapTempoEngine.Result result=tempoEngine.tap(time);
        taps=result.acceptedTaps;setTapResult(result.isStable()?result.bpm:null);
        tapUncertain=result.tempoChangePending;refreshTapValue();
        if(beatMarks!=null)beatMarks.invalidate();
    }

    private void buildTap() {
        FrameLayout tapSurface = new FrameLayout(this);
        tapSurface.setBackground(new RippleDrawable(ColorStateList.valueOf(0x182196F3), null, shape(WHITE, 0)));
        tapSurface.setContentDescription("点击测速区域");
        pageHost.addView(tapSurface, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout center = column(); center.setGravity(Gravity.CENTER);
        tapValue = label(tapUncertain || displayBpm == null ? "TAP" : format(displayBpm), 88, FG);
        tapValue.setTypeface(Typeface.create("sans-serif-light", 0)); tapValue.setGravity(Gravity.CENTER);
        tapValue.setAutoSizeTextTypeUniformWithConfiguration(32, 88, 1, TypedValue.COMPLEX_UNIT_SP);
        center.addView(tapValue, lp(-1, compact() ? 80 : 116));
        beatMarks = new BeatMarks(this);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-1, -1);
        cp.setMargins(dp(24), 0, dp(24), dp(88)); tapSurface.addView(center, cp);
        final boolean[] touchClick={false},tracking={false};
        tapSurface.setHapticFeedbackEnabled(true);
        tapSurface.setOnClickListener(v->{
            if(!touchClick[0]) { recordTap(SystemClock.uptimeMillis());TapSettings.feedback(v,"release"); }
        });
        tapSurface.setOnTouchListener((v,event)->{
            switch(event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    tracking[0]=true;v.setPressed(true);
                    if(TapSettings.onDown(this))recordTap(event.getEventTime());
                    TapSettings.feedback(v,"press");break;
                case MotionEvent.ACTION_UP:
                    if(tracking[0]) {
                        if(!TapSettings.onDown(this))recordTap(event.getEventTime());
                        TapSettings.feedback(v,"release");
                        touchClick[0]=true;v.performClick();touchClick[0]=false;
                    }
                    tracking[0]=false;v.setPressed(false);break;
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_POINTER_DOWN:
                    tracking[0]=false;v.setPressed(false);break;
            }
            return true;
        });

        LinearLayout dock = column(); dock.setPadding(dp(12), dp(8), dp(12), dp(8));
        dock.setBackground(shape(WHITE, 4)); dock.setElevation(dp(4));
        LinearLayout first = row();
        Button mode = button(swing ? "Swing" : "Normal", false); swap(mode);
        installHaptics(mode, HAPTIC_TOGGLE);
        first.addView(mode, lp(0, 48, 1));
        Button reset = textButton("Reset"); installHaptics(reset, HAPTIC_ACTION); first.addView(reset, lp(80, 48)); dock.addView(first);
        mode.setOnClickListener(v -> {
            swing = !swing;
            tempoEngine.setMode(swing ? TapTempoEngine.Mode.SWING : TapTempoEngine.Mode.NORMAL);
            taps = 0; tapUncertain=false; refreshTapValue(); beatMarks.invalidate();
            mode.setText(swing ? "Swing" : "Normal"); swap(mode);
            saveProjectDebounced();
        });
        reset.setOnClickListener(v -> {
            tempoEngine.reset(); taps = 0; setTapResult(null); beatMarks.invalidate();
        });
        LinearLayout scale = row();
        Button half = textButton("× 0.5"), twice = textButton("× 2");
        installHaptics(half, HAPTIC_ACTION); installHaptics(twice, HAPTIC_ACTION);
        first.removeView(mode);first.removeView(reset);
        first.addView(half,lp(0,48,1));first.addView(twice,lp(0,48,1));first.addView(mode,lp(0,48,1.5f));first.addView(reset,lp(0,48,1));
        half.setOnClickListener(v -> applyDisplayScale(0.5));
        twice.setOnClickListener(v -> applyDisplayScale(2.0));
        FrameLayout.LayoutParams d = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        d.setMargins(dp(20), 0, dp(20), dp(20)); tapSurface.addView(dock, d);
    }

    public void setTapResult(Double bpm) {
        tapUncertain=false;
        stableBpm = bpm != null && Double.isFinite(bpm) && bpm > 0 ? bpm : null;
        // Every new TAP result replaces any temporary display scaling with the engine's 1x BPM.
        displayBpm = stableBpm;
        refreshTapValue();
    }

    private void applyDisplayScale(double factor) {
        if (tapUncertain || displayBpm == null) return;
        double scaled = displayBpm * factor;
        if (!Double.isFinite(scaled) || scaled <= 0) return;
        displayBpm = scaled;
        refreshTapValue();
    }

    private void refreshTapValue() {
        if (tapValue != null) {
            tapValue.setText(tapUncertain || displayBpm == null ? "TAP" : format(displayBpm));
        }
    }

    private class BeatMarks extends View {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        BeatMarks(Context c) { super(c); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
        @Override protected void onDraw(Canvas canvas) {
            float step = getWidth() / 12f;
            for (int i = 0; i < 12; i++) {
                paint.setColor(taps > 0 && i == (taps - 1) % 12 ? BLUE : 0xFFDDDDDD);
                float height = dp(i % 3 == 0 ? 14 : 7);
                canvas.drawRoundRect(i * step + dp(5), (getHeight() - height) / 2f,
                        (i + 1) * step - dp(5), (getHeight() + height) / 2f, dp(2), dp(2), paint);
            }
        }
    }

    private void buildDrum() {
        LinearLayout body = column(); pageHost.addView(body, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout strip = compact() ? row() : column();
        strip.setBackgroundColor(WHITE); body.addView(strip); dragTargets=strip;
        LinearLayout bank = column(); bank.setPadding(dp(12), dp(10), dp(12), dp(8)); bank.setBackgroundColor(WHITE);
        sampleButtons = new Button[8];
        LinearLayout sampleRow = row();
        for (int i = 0; i < 8; i++) {
            final int sample = i;
            Button b = button(String.valueOf(i + 1), false); sampleButtons[i] = b; b.setTextSize(17); b.setPadding(0, 0, 0, 0);
            installHaptics(b, HAPTIC_ACTION);
            b.setContentDescription("Sample " + (i + 1) + "，" + samples[i] + "，点击导入，长按恢复内置Sample");
            sampleRow.addView(b, lp(0, 48, 1));
            b.setOnClickListener(v -> { if (editable()) chooseSampleFile(sample); });
            b.setOnLongClickListener(v -> { if (editable()) { performHaptic(v, HAPTIC_LONG_PRESS); resetSample(sample); } return true; });
        }
        bank.addView(sampleRow); strip.addView(bank, compact() ? lp(0, -2, 1) : lp(-1, -2));
        if (!compact()) divider(strip);

        LinearLayout transport = column(); transport.setPadding(dp(12), dp(8), dp(12), dp(10)); transport.setBackgroundColor(WHITE);
        LinearLayout controls = row();
        renderButton = button(locked ? "锁定" : "热渲染", false); swap(renderButton);
        installHaptics(renderButton, HAPTIC_TOGGLE);
        controls.addView(renderButton, lp(0, 48, 1));
        playButton = button(playing ? "Stop" : "Play loop", true); playIcon(playButton);
        installHaptics(playButton, () -> playing ? HAPTIC_ACTION : HAPTIC_CONFIRM);
        controls.addView(playButton, lp(0, 48, 1)); transport.addView(controls);
        strip.addView(transport, compact() ? lp(0, -2, 1) : lp(-1, -2));
        renderButton.setOnClickListener(v -> {
            if (playing) return;
            locked = !locked; renderButton.setText(locked ? "锁定" : "热渲染"); swap(renderButton);
            saveProjectDebounced(); updatePlayback();
        });
        playButton.setOnClickListener(v -> {
            clearInput();
            boolean auditioning = previewPlayer != null && previewPlayer.isPlaying();
            if (previewPlayer != null) previewPlayer.stop();
            if (auditioning && (loopPlayer == null || !loopPlayer.isRunning())) {
                updatePlayback();
                return;
            }
            toggleLoopPlayback();
        });

        FrameLayout editor = new FrameLayout(this); body.addView(editor, lp(-1, 0, 1));
        list = new RecyclerView(this); list.setLayoutManager(new LinearLayoutManager(this));
        list.setClipToPadding(false); list.setPadding(dp(12), dp(12), dp(12), dp(88));
        adapter = new CardAdapter(); list.setAdapter(adapter);
        editor.addView(list, new FrameLayout.LayoutParams(-1, -1));
        installNativeSorting();
        addButton = new ImageButton(this);
        addButton.setImageTintList(ColorStateList.valueOf(WHITE));
        addButton.setElevation(dp(6));
        addButton.setOnClickListener(v -> { performHaptic(v, HAPTIC_ACTION); showAdd(); });
        FrameLayout.LayoutParams fab = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM | Gravity.END);
        fab.setMargins(0, 0, dp(20), dp(20)); editor.addView(addButton, fab);

        multiActionStack = column();
        multiActionStack.setGravity(Gravity.CENTER);
        multiActionStack.setClipChildren(false); multiActionStack.setClipToPadding(false);
        editor.setClipChildren(false); editor.setClipToPadding(false);
        multiActionButtons = new ImageButton[4];
        int[] icons = {R.drawable.ic_delete_fab, R.drawable.ic_copy, R.drawable.ic_edit, R.drawable.ic_select_all};
        int[] colors = {0xFFD32F2F, 0xFF4CAF50, BLUE, BLUE};
        String[] descriptions = {"删除已选卡片", "复制已选卡片", "批量替换", "全选"};
        for (int i = 0; i < multiActionButtons.length; i++) {
            final int action = i;
            ImageButton button = new ImageButton(this);
            image(button, icons[i]);
            button.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            button.setPadding(dp(16), dp(16), dp(16), dp(16));
            button.setStateListAnimator(null); button.setTranslationZ(0);
            button.setImageTintList(ColorStateList.valueOf(WHITE));
            button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), shape(colors[i], 28), null));
            button.setElevation(dp(6));
            button.setContentDescription(descriptions[i]);
            button.setOnClickListener(v -> {
                performHaptic(v, action == 0 ? HAPTIC_DELETE : HAPTIC_ACTION);
                if (action == 0) deleteSelectedCards();
                else if (action == 1) copySelectedCards();
                else if (action == 2) showBatchReplace();
                else selectAllCards();
            });
            multiActionButtons[i] = button;
            LinearLayout.LayoutParams buttonParams = lp(56, 56);
            if (i > 0) buttonParams.topMargin = dp(8);
            multiActionStack.addView(button, buttonParams);
        }
        FrameLayout.LayoutParams stackParams = new FrameLayout.LayoutParams(dp(56), -2, Gravity.BOTTOM | Gravity.END);
        stackParams.setMargins(0, 0, dp(20), dp(20));
        editor.addView(multiActionStack, stackParams);
        updateFab();
        updatePlayback();
    }

    private boolean editable() { return !(locked && playing); }

    private void enterMultiSelect(long id) {
        clearInput();
        if (!editable() || cards.stream().noneMatch(card -> card.id == id)) return;
        multiSelectMode = true;
        selectedCardIds.clear();
        selectedCardIds.add(id);
        performHaptic(getWindow().getDecorView(), HAPTIC_LONG_PRESS);
        if (adapter != null) adapter.notifyDataSetChanged();
        updateFab();
    }

    private void toggleCardSelection(long id) {
        if (!multiSelectMode || !editable() || cards.stream().noneMatch(card -> card.id == id)) return;
        if (!selectedCardIds.add(id)) selectedCardIds.remove(id);
        if (adapter != null) adapter.notifyDataSetChanged();
        updateFab();
    }

    private void exitMultiSelect() {
        if (!multiSelectMode) return;
        multiSelectMode = false;
        selectedCardIds.clear();
        if (adapter != null) adapter.notifyDataSetChanged();
        updateFab();
    }

    private void showBatchReplace() {
        if (!editable() || !multiSelectMode || selectedCardIds.isEmpty()) return;
        BatchSpec match = new BatchSpec();
        BatchSpec replacement = new BatchSpec();
        LinearLayout content = new FocusLayout(this);
        content.setPadding(dp(12), 0, dp(12), dp(8));
        Button type = textButton("PLAY"); swap(type);
        LinearLayout matchArea = column();
        LinearLayout replacementArea = column();
        Runnable rebuild = () -> {
            boolean play = match.play;
            matchArea.removeAllViews();
            replacementArea.removeAllViews();
            match.play = play;
            replacement.play = play;
            buildBatchSpecCard(matchArea, match, false);
            buildBatchSpecCard(replacementArea, replacement, true);
            type.setText(play ? "PLAY" : "WAIT");
        };
        LinearLayout firstTitle = row();
        TextView matchLabel = label("将选中的", 14, FG); matchLabel.setTypeface(null, Typeface.BOLD);
        firstTitle.addView(matchLabel, lp(-2, 48));
        final AlertDialog[] batchDialog = {null};
        type.setOnClickListener(v -> {
            View focused = content.findFocus(); if (focused != null) focused.clearFocus();
            match.play = !match.play;
            replacement.play = match.play;
            rebuild.run();
            if (batchDialog[0] != null) FocusLayout.enableIme(batchDialog[0]);
        });
        firstTitle.addView(type, lp(112, 48));
        content.addView(firstTitle);
        content.addView(matchArea);
        divider(content);
        TextView replaceLabel = label("替换为", 14, FG);
        replaceLabel.setTypeface(null, Typeface.BOLD);
        replaceLabel.setPadding(0, dp(12), 0, dp(6));
        content.addView(replaceLabel);
        content.addView(replacementArea);
        Button apply = button("替换", true);
        content.addView(apply, lp(-1, 48));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        AlertDialog dialog = FocusDialog.editor(this, "批量替换", scroll);
        batchDialog[0] = dialog;
        rebuild.run();
        apply.setOnClickListener(v -> {
            View focused = content.findFocus();
            if (focused != null) focused.clearFocus();
            try {
                ArrayList<CardItem> staged = new ArrayList<>();
                for (CardItem card : cards) {
                    CardItem candidate = CardItem.restore(card.save());
                    if (selectedCardIds.contains(card.id) && matchesBatch(card, match))
                        applyBatchReplacement(candidate, replacement);
                    staged.add(candidate);
                }
                LoopProgram.validate(commandsFor(staged));
            } catch (IllegalArgumentException invalid) {
                AppMessages.error(this, invalid.getMessage());
                return;
            }
            int matched = 0, changed = 0;
            for (CardItem card : cards) {
                if (!selectedCardIds.contains(card.id) || !matchesBatch(card, match)) continue;
                matched++;
                if (applyBatchReplacement(card, replacement)) { changed++; rememberCard(card); }
            }
            if (matched == 0) {
                ToastMessages.show(this, "没有匹配的已选卡片", Toast.LENGTH_SHORT);
                return;
            }
            adapter.notifyDataSetChanged();
            if (changed > 0) onProjectEdited();
            updateFab();
            performHaptic(apply, HAPTIC_CONFIRM);
            dialog.dismiss();
        });
        dialog.show(); FocusLayout.enableIme(dialog);
        content.requestFocus();
    }

    private void buildBatchSpecCard(LinearLayout parent, BatchSpec spec, boolean replacement) {
        FrameLayout surface = new FrameLayout(this);
        surface.setBackground(shape(WHITE, 4));
        TextView watermark = label(spec.play ? "PLAY" : "WAIT", 64, 0xFFEEEEEE);
        watermark.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        watermark.setIncludeFontPadding(false); watermark.setLetterSpacing(-.04f);
        watermark.setGravity(Gravity.TOP | Gravity.START);
        watermark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams water = new FrameLayout.LayoutParams(-1, dp(76));
        water.leftMargin = dp(8); surface.addView(watermark, water);
        LinearLayout panel = column(); panel.setPadding(dp(8), dp(8), dp(8), dp(8));
        surface.addView(panel, new FrameLayout.LayoutParams(-1, -2));
        if (spec.play) {
            ArrayList<Button> choices = new ArrayList<>();
            LinearLayout grid = column();
            for (int y = 0; y < 2; y++) {
                LinearLayout line = row();
                for (int x = 0; x < 4; x++) {
                    final int slot = y * 4 + x;
                    Button sample = button(String.valueOf(slot + 1), false);
                    sample.setTextSize(17); sample.setPadding(0, 0, 0, 0);
                    sample.setBackground(withoutRipple(sample.getBackground()));
                    updateBatchSampleButton(sample, spec.sampleStates[slot]);
                    sample.setOnClickListener(v -> {
                        spec.sampleStates[slot] = (spec.sampleStates[slot] + 1) % 3;
                        if (spec.sampleStates[slot] == 2) playSamplePreview(slot);
                        updateBatchSampleButtons(choices, spec);
                    });
                    choices.add(sample); line.addView(sample, lp(0, 48, 1));
                }
                grid.addView(line);
            }
            Button mode = textButton(batchModeName(spec.mode)); swap(mode);
            installHaptics(mode, HAPTIC_TOGGLE);
            mode.setOnClickListener(v -> {
                spec.mode = spec.mode < 0 ? 0 : spec.mode == 0 ? 1 : -1;
                mode.setText(batchModeName(spec.mode));
            });
            panel.addView(playControls(grid, mode), lp(-1, 96));
            parent.addView(surface, lp(-1, -2));
            LinearLayout vibrationLine = row(), left = row();
            TextView label = label(replacement ? "替换振动" : "匹配振动", 14, FG);
            Switch enabled = new Switch(this);
            enabled.setChecked(spec.vibrationEnabled);
            enabled.setContentDescription(replacement ? "替换振动" : "匹配振动");
            left.addView(label, lp(0, 48, 1)); left.addView(enabled, lp(-2, 48));
            vibrationLine.addView(left, lp(0, 48, 1));
            FrameLayout right = new FrameLayout(this);
            Button state = button(batchVibrationName(spec.vibrationValue), spec.vibrationValue);
            updateBatchVibrationButton(state, spec.vibrationValue);
            state.setVisibility(spec.vibrationEnabled ? View.VISIBLE : View.INVISIBLE);
            right.addView(state, new FrameLayout.LayoutParams(dp(112), dp(48), Gravity.END | Gravity.CENTER_VERTICAL));
            vibrationLine.addView(right, lp(0, 48, 1));
            enabled.setOnCheckedChangeListener((buttonView, checked) -> {
                performHaptic(enabled, HAPTIC_TOGGLE); spec.vibrationEnabled = checked;
                state.setVisibility(checked ? View.VISIBLE : View.INVISIBLE);
            });
            label.setOnClickListener(v -> enabled.setChecked(!enabled.isChecked()));
            state.setOnClickListener(v -> {
                spec.vibrationValue = !spec.vibrationValue;
                updateBatchVibrationButton(state, spec.vibrationValue);
            });
            parent.addView(vibrationLine, lp(-1, 48));
        } else {
            LinearLayout line = row();
            EditText value = input(spec.value, "WAIT数值");
            value.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            line.addView(value, lp(0, 48, 1));
            Button unit = textButton(spec.unit.isEmpty() ? "NONE" : spec.unit);
            unit.setPadding(dp(6), 0, dp(4), 0); swap(unit);
            installHaptics(unit, HAPTIC_TOGGLE);
            unit.setOnClickListener(v -> {
                spec.unit = spec.unit.isEmpty() ? "BPM" : spec.unit.equalsIgnoreCase("BPM") ? "ms" : "";
                unit.setText(spec.unit.isEmpty() ? "NONE" : spec.unit);
            });
            line.addView(unit, lp(84, 48));
            EditText numerator = input(spec.numerator, "分子"), denominator = input(spec.denominator, "分母");
            line.addView(numerator, lp(54, 48));
            TextView slash = label("/", 18, MUTED); slash.setGravity(Gravity.CENTER);
            line.addView(slash, lp(18, 48)); line.addView(denominator, lp(54, 48));
            panel.addView(line, lp(-1, 48));
            watch(value, x -> spec.value = x.trim());
            watch(numerator, x -> spec.numerator = x.trim());
            watch(denominator, x -> spec.denominator = x.trim());
            parent.addView(surface, lp(-1, -2));
        }
    }

    private void updateBatchSampleButtons(ArrayList<Button> choices, BatchSpec spec) {
        for (int i = 0; i < choices.size(); i++) updateBatchSampleButton(choices.get(i), spec.sampleStates[i]);
    }

    // Retain the platform content drawable rather than rebuilding the button shape.
    private Drawable withoutRipple(Drawable drawable) {
        if(drawable instanceof RippleDrawable) {
            RippleDrawable ripple=(RippleDrawable)drawable;
            ArrayList<Drawable> content=new ArrayList<>();
            for(int i=0;i<ripple.getNumberOfLayers();i++)
                if(ripple.getId(i)!=android.R.id.mask)content.add(withoutRipple(ripple.getDrawable(i)));
            if(content.size()==1)return content.get(0);
            return new LayerDrawable(content.toArray(new Drawable[0]));
        }
        if(drawable instanceof android.graphics.drawable.DrawableWrapper) {
            android.graphics.drawable.DrawableWrapper wrapper=(android.graphics.drawable.DrawableWrapper)drawable;
            wrapper.setDrawable(withoutRipple(wrapper.getDrawable()));
        } else if(drawable instanceof LayerDrawable) {
            LayerDrawable layers=(LayerDrawable)drawable;
            for(int i=0;i<layers.getNumberOfLayers();i++)layers.setDrawable(i,withoutRipple(layers.getDrawable(i)));
        }
        return drawable;
    }

    private void updateBatchSampleButton(Button button, int state) {
        int color=state==0 ? WHITE : state==1 ? 0xFFEEEEEE : ACCENT;
        button.setBackgroundTintList(ColorStateList.valueOf(color));
        button.setTextColor(state==2 ? WHITE : FG);
        button.setContentDescription("Sample " + button.getText() + "：" + (state==0 ? "忽略" : state==1 ? "未选中" : "选中"));
    }

    private void updateBatchVibrationButton(Button button, boolean enabled) {
        button.setText(batchVibrationName(enabled));
        button.setBackgroundTintList(ColorStateList.valueOf(enabled ? 0xFF9C27B0 : ACCENT));
        button.setTextColor(WHITE);
    }

    private String batchVibrationName(boolean enabled) { return enabled ? "振动：开" : "振动：关"; }
    private String batchModeName(int mode) { return mode < 0 ? "NONE" : mode == 0 ? "AWAIT" : "BLOCK"; }

    static boolean matchesBatch(CardItem card, BatchSpec spec) {
        if (card.set || card.play != spec.play) return false;
        if (spec.play) {
            for(int i=0;i<spec.sampleStates.length;i++) {
                int state=spec.sampleStates[i];
                if(state!=0 && card.samples.contains(i)!=(state==2))return false;
            }
            if (spec.mode >= 0 && card.block != (spec.mode == 1)) return false;
            return !spec.vibrationEnabled || card.vibration == spec.vibrationValue;
        }
        return (spec.value.isEmpty() || sameNumber(card.value, spec.value))
                && (spec.unit.isEmpty() || card.unit.equalsIgnoreCase(spec.unit))
                && (spec.numerator.isEmpty() || sameNumber(card.numerator, spec.numerator))
                && (spec.denominator.isEmpty() || sameNumber(card.denominator, spec.denominator));
    }

    static boolean applyBatchReplacement(CardItem card, BatchSpec spec) {
        if (card.set || card.play != spec.play) return false;
        boolean changed = false;
        if (spec.play) {
            for(int i=0;i<spec.sampleStates.length;i++) {
                int state=spec.sampleStates[i];
                if(state==1) {
                    if(card.samples.remove(Integer.valueOf(i)))changed=true;
                } else if(state==2 && !card.samples.contains(i)) {
                    card.samples.add(i);changed=true;
                }
            }
            if(changed)Collections.sort(card.samples);
            if (spec.mode >= 0 && card.block != (spec.mode == 1)) {
                card.block = spec.mode == 1; changed = true;
            }
            if (spec.vibrationEnabled && card.vibration != spec.vibrationValue) {
                card.vibration = spec.vibrationValue; changed = true;
            }
        } else {
            if (!spec.value.isEmpty() && !sameNumber(card.value, spec.value)) { card.value = spec.value; changed = true; }
            if (!spec.unit.isEmpty() && !card.unit.equalsIgnoreCase(spec.unit)) { card.unit = spec.unit; changed = true; }
            if (!spec.numerator.isEmpty() && !sameNumber(card.numerator, spec.numerator)) { card.numerator = spec.numerator; changed = true; }
            if (!spec.denominator.isEmpty() && !sameNumber(card.denominator, spec.denominator)) { card.denominator = spec.denominator; changed = true; }
        }
        return changed;
    }

    private static boolean sameNumber(String a, String b) {
        try { return new BigDecimal(a.trim()).compareTo(new BigDecimal(b.trim())) == 0; }
        catch (RuntimeException invalid) { return a.trim().equals(b.trim()); }
    }

    private void deleteSelectedCards() {
        if (!editable() || selectedCardIds.isEmpty()) return;
        boolean removed = cards.removeIf(card -> selectedCardIds.contains(card.id));
        exitMultiSelect();
        if (removed) performHaptic(getWindow().getDecorView(), HAPTIC_DELETE);
        onProjectEdited();
    }

    private void updateFab() {
        if (getActionBar() != null) {
            getActionBar().setDisplayHomeAsUpEnabled(multiSelectMode);
            if (multiSelectMode) {
                getActionBar().setHomeAsUpIndicator(icon(R.drawable.ic_back,BLUE));
                getActionBar().setHomeActionContentDescription("取消多选");
            }
        }
        updateHistoryButtons();
        if (addButton == null) return;
        image(addButton, R.drawable.ic_add);
        addButton.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), shape(ACCENT, 28), null));
        addButton.setContentDescription("在底部添加卡片");
        addButton.setEnabled(editable());
        addButton.setVisibility(multiSelectMode || !editable() ? View.GONE : View.VISIBLE);
        if (multiActionStack != null) {
            multiActionStack.setVisibility(multiSelectMode ? View.VISIBLE : View.GONE);
            boolean allSelected = !cards.isEmpty() && cards.stream().allMatch(c -> selectedCardIds.contains(c.id));
            image(multiActionButtons[3], allSelected ? R.drawable.ic_deselect_all : R.drawable.ic_select_all);
            multiActionButtons[3].setContentDescription(allSelected ? "取消全选" : "全选");
            for (ImageButton button : multiActionButtons) {
                button.setEnabled(editable() && (!selectedCardIds.isEmpty() || button == multiActionButtons[3]));
                button.setAlpha(button.isEnabled() ? 1f : .4f);
            }
        }
    }

    private void selectAllCards() {
        if (!editable() || !multiSelectMode) return;
        boolean allSelected = !cards.isEmpty() && cards.stream().allMatch(c -> selectedCardIds.contains(c.id));
        selectedCardIds.clear();
        if (!allSelected) for (CardItem card : cards) selectedCardIds.add(card.id);
        if (adapter != null) adapter.notifyDataSetChanged();
        updateFab();
    }

    private void copySelectedCards() {
        if (!editable() || selectedCardIds.isEmpty()) return;
        ArrayList<CardItem> copies = new ArrayList<>();
        for (CardItem card : cards) {
            if (!selectedCardIds.contains(card.id)) continue;
            CardItem copy = CardItem.restore(card.save());
            copy.id = nextId++;
            copyFeedback.mark(card.id, copy.id, SystemClock.uptimeMillis());
            copies.add(copy);
            rememberCard(copy);
        }
        if (copies.isEmpty()) return;
        int start = cards.size();
        cards.addAll(copies);
        adapter.notifyItemRangeInserted(start, copies.size());
        exitMultiSelect();
        syncCopyFeedback();
        onProjectEdited();
    }

    private void syncCopyFeedback() {
        Choreographer.getInstance().removeFrameCallback(copyFrameCallback);
        long now = SystemClock.uptimeMillis();
        boolean active = copyFeedback.active(now);
        if (list != null && drumPage) for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            RecyclerView.ViewHolder holder = list.getChildViewHolder(child);
            ((GradientDrawable) child.getBackground()).setColor(copyFeedback.color(holder.getItemId(), now));
        }
        if (active && feedbackResumed && drumPage) Choreographer.getInstance().postFrameCallback(copyFrameCallback);
    }

    private void updateSampleButtonInteraction() {
        for (Button sample : sampleButtons) if (sample != null) {
            sample.setEnabled(true);
            sample.setClickable(editable());
            sample.setLongClickable(editable());
        }
    }
    private void updatePlayback() {
        if (playButton != null) {
            playButton.setText(playing ? "Stop" : "Play loop");
            playIcon(playButton);
        }
        if (renderButton != null) renderButton.setEnabled(!playing);
        if (editorMenu != null) updateMenuState(editorMenu,editable());
        updateSampleButtonInteraction();
        updateFab();
        if (adapter != null && sliderEditingId<0 && !(getCurrentFocus() instanceof EditText)) adapter.notifyDataSetChanged();
        syncVisualUpdates();
    }

    private class CardHolder extends RecyclerView.ViewHolder {
        final FrameLayout card;
        final LinearLayout content;
        final TextView watermark;
        final ImageButton drag;
        final ClipDrawable progressFill;
        Runnable pendingHandlePress;
        CardHolder(FrameLayout card, LinearLayout content, TextView watermark, ImageButton drag, ClipDrawable progressFill) {
            super(card); this.card = card; this.content = content; this.watermark = watermark;
            this.drag = drag; this.progressFill = progressFill;
        }
    }
    private class CardAdapter extends RecyclerView.Adapter<CardHolder> {
        CardAdapter() { setHasStableIds(true); }
        @Override public long getItemId(int p) { return cards.get(p).id; }
        @Override public void onViewRecycled(CardHolder holder) {
            if (holder.getItemId()==sliderEditingId) finishSliderGesture();
            if (holder.pendingHandlePress != null) mainHandler.removeCallbacks(holder.pendingHandlePress);
            holder.pendingHandlePress = null;
            holder.drag.setPressed(false);
            super.onViewRecycled(holder);
        }
        @Override public int getItemCount() { return cards.size(); }
        @Override public CardHolder onCreateViewHolder(ViewGroup parent, int type) {
            FrameLayout card = new FrameLayout(MainActivity.this) {
                @Override public boolean onInterceptTouchEvent(MotionEvent event) {
                    return multiSelectMode || super.onInterceptTouchEvent(event);
                }
            };
            card.setBackground(shape(WHITE, 4)); card.setElevation(dp(1));
            card.setClipToOutline(true);
            RecyclerView.LayoutParams p = new RecyclerView.LayoutParams(-1, -2); p.bottomMargin = dp(12);
            card.setLayoutParams(p);

            // Decorative type is behind the controls and excluded from accessibility reading.
            TextView watermark = label("", 64, 0xFFEEEEEE);
            watermark.setTypeface(Typeface.create("sans-serif", 0));
            watermark.setLetterSpacing(-.04f); watermark.setIncludeFontPadding(false);
            watermark.setGravity(Gravity.TOP | Gravity.START);
            watermark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams wp = new FrameLayout.LayoutParams(-1, dp(76), Gravity.TOP);
            wp.setMargins(dp(48), 0, dp(8), dp(3)); card.addView(watermark, wp);

            ImageButton drag = new ImageButton(MainActivity.this);
            image(drag, R.drawable.ic_drag); drag.setImageTintList(ColorStateList.valueOf(0xFFBBBBBB));
            ClipDrawable progressFill = new ClipDrawable(shape(GREEN, 0), Gravity.TOP, ClipDrawable.VERTICAL);
            LayerDrawable handleLayers = new LayerDrawable(new Drawable[]{new ColorDrawable(Color.TRANSPARENT), progressFill});
            drag.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22000000), handleLayers, shape(WHITE, 0)));
            drag.setPadding(dp(10), 0, dp(10), 0);
            FrameLayout.LayoutParams gp = new FrameLayout.LayoutParams(dp(40), -1, Gravity.START);
            card.addView(drag, gp);

            drag.setElevation(dp(2));
            LinearLayout content = column();
            content.setElevation(dp(2));
            FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-1, -2);
            cp.setMargins(dp(48), dp(8), dp(10), dp(8)); card.addView(content, cp);
            return new CardHolder(card, content, watermark, drag, progressFill);
        }
        @Override public void onBindViewHolder(CardHolder h, int p) {
            if (h.pendingHandlePress != null) mainHandler.removeCallbacks(h.pendingHandlePress);
            h.pendingHandlePress = null;
            h.drag.setPressed(false);
            h.content.removeAllViews(); h.content.setTag(null);
            CardItem item = cards.get(p);
            h.watermark.setText(cardType(item));
            ((GradientDrawable) h.card.getBackground()).setColor(copyFeedback.color(item.id, SystemClock.uptimeMillis()));
            h.drag.setContentDescription(cardType(item) + "，卡片 " + item.id);
            h.card.setOnLongClickListener(v -> {
                if (!editable()) return false;
                if (multiSelectMode) toggleCardSelection(item.id); else enterMultiSelect(item.id);
                return true;
            });
            h.card.setOnClickListener(v -> {
                if (multiSelectMode) { performHaptic(v, HAPTIC_TOGGLE); toggleCardSelection(item.id); }
            });
            h.drag.setOnTouchListener(null);
            h.drag.setOnClickListener(null);
            h.drag.setOnLongClickListener(null);
            if (multiSelectMode) {
                boolean selected = selectedCardIds.contains(item.id);
                image(h.drag, selected ? R.drawable.ic_check_box : R.drawable.ic_check_box_outline_blank);
                h.drag.setImageTintList(ColorStateList.valueOf(selected ? BLUE : MUTED));
                h.drag.setOnTouchListener(null);
                h.drag.setOnClickListener(v -> { performHaptic(v, HAPTIC_TOGGLE); toggleCardSelection(item.id); });
                installHaptics(h.drag, HAPTIC_TOGGLE);
            } else {
                image(h.drag, R.drawable.ic_drag);
                h.drag.setImageTintList(ColorStateList.valueOf(0xFFBBBBBB));
                h.drag.setOnClickListener(null);
                h.drag.setOnTouchListener(null);
                installDrag(h);
            }
            if (item.set) buildSet(h.content, item);
            else if (item.play) buildPlay(h.content, item); else buildWait(h.content, item);
            LoopPlaybackEngine.PlaybackPosition position = loopPlayer == null ? null : loopPlayer.getPlaybackPosition();
            float progress = position == null || !playing ? 0f : cardProgress(item,position);
            h.progressFill.setLevel(Math.round(progress * 10000f));
            enableTree(h.card, editable() && !multiSelectMode);
            if(item.set && h.content.getTag() instanceof SetControls)setResult(item,(SetControls)h.content.getTag());
            h.card.setEnabled(editable());
            h.card.setClickable(multiSelectMode);
            h.card.setLongClickable(editable());
            h.drag.setEnabled(editable());
            h.drag.setClickable(true);
            h.card.setAlpha(item.id == draggedId ? 0f : (editable() ? 1f : .55f));
        }
    }

    private static final long NO_CARD=-1;
    private long draggedId=NO_CARD;
    private ItemTouchHelper touchHelper;
    private View dragTargets;
    private android.widget.ImageView ghost,fabGhost;
    private LinearLayout dropPanel;
    private float pointerX,pointerY,dragGrabX;
    private int releaseAction,hoverAction,dragOriginalPosition=-1;
    private android.animation.ObjectAnimator scaleAnimation,opacityAnimation;
    private android.animation.ValueAnimator tintAnimation;
    private int ghostTint=WHITE;
    private final Rect targetBounds=new Rect();
    private final int[] screenPosition=new int[2],overlayOrigin=new int[2];
    private FrameLayout overlay,dragVisualLayer;
    private RecyclerView.ViewHolder dragOwner;

    private void installNativeSorting() {
        touchHelper=new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP|ItemTouchHelper.DOWN,0) {
            @Override public boolean isLongPressDragEnabled(){return false;}
            @Override public boolean isItemViewSwipeEnabled(){return false;}
            @Override public int getMovementFlags(RecyclerView r,RecyclerView.ViewHolder h){return editable()&&!multiSelectMode?super.getMovementFlags(r,h):0;}
            @Override public boolean onMove(RecyclerView r,RecyclerView.ViewHolder source,RecyclerView.ViewHolder target) {
                if(!editable()||hoverAction!=0)return false;
                int a=source.getBindingAdapterPosition(),b=target.getBindingAdapterPosition();
                if(a<0||b<0)return false;
                for(int i=a;i!=b;i+=a<b?1:-1)Collections.swap(cards,i,i+(a<b?1:-1));
                adapter.notifyItemMoved(a,b);return true;
            }
            @Override public void onSwiped(RecyclerView.ViewHolder h,int direction){}
            @Override public void onSelectedChanged(RecyclerView.ViewHolder h,int state) {
                if(h!=null&&state==ItemTouchHelper.ACTION_STATE_DRAG) {
                    // ItemTouchHelper can reselect a recovering card without another handle DOWN.
                    // Reuse that session; never overwrite references to attached shadow views.
                    if(dragOwner==h&&ghost!=null){releaseAction=0;super.onSelectedChanged(h,state);return;}
                    clearDragViews();
                    clearInput();dragOwner=h;draggedId=h.getItemId();
                    dragOriginalPosition=h.getBindingAdapterPosition();releaseAction=0;
                    overlay=(FrameLayout)getWindow().getDecorView();overlay.getLocationOnScreen(overlayOrigin);
                    dragVisualLayer=new FrameLayout(MainActivity.this);
                    dragVisualLayer.setClipChildren(false);dragVisualLayer.setClipToPadding(false);dragVisualLayer.setElevation(dp(24));
                    overlay.addView(dragVisualLayer,new FrameLayout.LayoutParams(-1,-1));
                    ghost=snapshot(h.itemView,dp(24));
                    dragGrabX=pointerX-screenPosition[0];ghost.setPivotX(dragGrabX);dragGrabY=pointerY-screenPosition[1];ghost.setPivotY(dragGrabY);
                    fabGhost=snapshot(addButton,dp(40));
                    addButton.setVisibility(View.INVISIBLE);h.itemView.setAlpha(0);
                    performHaptic(h.itemView, HAPTIC_LONG_PRESS);
                }
                super.onSelectedChanged(h,state);
            }
            @Override public void onChildDraw(Canvas canvas,RecyclerView r,RecyclerView.ViewHolder h,float dx,float dy,int state,boolean active) {
                super.onChildDraw(canvas,r,h,dx,dy,state,active);
                if(h==dragOwner&&ghost!=null) {
                    h.itemView.setAlpha(0f);
                    h.itemView.getLocationOnScreen(screenPosition);overlay.getLocationOnScreen(overlayOrigin);
                    int itemX=screenPosition[0],itemY=screenPosition[1];
                    int action=active?dropAction():0;
                    dragBaseX=active&&action!=0?pointerX-dragGrabX-overlayOrigin[0]:itemX-overlayOrigin[0];
                    dragBaseY=itemY-overlayOrigin[1];
                    positionDragGhost();
                    if(active)updateDropPanel(action);
                }
            }
            @Override public int interpolateOutOfBoundsScroll(RecyclerView r,int size,int out,int total,long elapsed) {
                return hoverAction!=0?0:super.interpolateOutOfBoundsScroll(r,size,out,total,elapsed);
            }
            @Override public long getAnimationDuration(RecyclerView r,int type,float dx,float dy) {
                if (releaseAction == 1) return 0;
                if (releaseAction == 2) return 100;
                return super.getAnimationDuration(r,type,dx,dy);
            }
            @Override public void clearView(RecyclerView r,RecyclerView.ViewHolder holder) {
                super.clearView(r,holder);holder.itemView.setAlpha(releaseAction==1&&holder==dragOwner?0f:(editable()?1f:.55f));
                if(holder==dragOwner)finishNativeDrag();
            }
        });
        touchHelper.attachToRecyclerView(list);
    }
    private void installDrag(CardHolder holder) {
        final float[] down = new float[2];
        final boolean[] armed = {false}, longPressed = {false};
        holder.drag.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (!editable() || multiSelectMode || draggedId != NO_CARD) return false;
                    down[0] = e.getRawX(); down[1] = e.getRawY();
                    armed[0] = true; longPressed[0] = false;
                    v.setPressed(true);
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    int boundPosition = holder.getBindingAdapterPosition();
                    if (boundPosition < 0 || boundPosition >= cards.size()) return false;
                    long cardId = cards.get(boundPosition).id;
                    holder.pendingHandlePress = () -> {
                        if (!armed[0] || !v.isAttachedToWindow() || holder.getItemId() != cardId || !editable() || multiSelectMode || draggedId != NO_CARD) return;
                        armed[0] = false; longPressed[0] = true;
                        v.setPressed(false);
                        v.getParent().requestDisallowInterceptTouchEvent(false);
                        enterMultiSelect(cardId);
                    };
                    mainHandler.postDelayed(holder.pendingHandlePress, android.view.ViewConfiguration.getLongPressTimeout());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (armed[0] && Math.hypot(e.getRawX() - down[0], e.getRawY() - down[1])
                            > android.view.ViewConfiguration.get(this).getScaledTouchSlop()) {
                        if (holder.pendingHandlePress != null) mainHandler.removeCallbacks(holder.pendingHandlePress);
                        armed[0] = false;
                        v.setPressed(false);
                        v.getParent().requestDisallowInterceptTouchEvent(false);
                        pointerX = e.getRawX(); pointerY = e.getRawY();
                        touchHelper.startDrag(holder);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (holder.pendingHandlePress != null) mainHandler.removeCallbacks(holder.pendingHandlePress);
                    armed[0] = false; v.setPressed(false);
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                default: return false;
            }
        });
    }
    private android.widget.ImageView snapshot(View view,float elevation) {
        android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(view.getWidth(),view.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        android.widget.ImageView image=new android.widget.ImageView(this);image.setImageBitmap(bitmap);
        view.getLocationOnScreen(screenPosition);
        dragVisualLayer.addView(image,new FrameLayout.LayoutParams(view.getWidth(),view.getHeight()));
        image.setX(screenPosition[0]-overlayOrigin[0]);image.setY(screenPosition[1]-overlayOrigin[1]);image.setElevation(elevation);
        return image;
    }
    private int dropAction() {
        dragTargets.getLocationOnScreen(screenPosition);
        targetBounds.set(screenPosition[0],screenPosition[1],screenPosition[0]+dragTargets.getWidth(),screenPosition[1]+dragTargets.getHeight());
        return targetBounds.contains((int)pointerX,(int)pointerY)?(pointerX<targetBounds.centerX()?1:2):0;
    }
    private void updateDropPanel(int action) {
        if(action!=0&&dropPanel==null) {
            dropPanel=row();
            for(int i=0;i<2;i++){
                FrameLayout target=new FrameLayout(this);target.setBackgroundColor(i==0?0xFFD32F2F:BLUE);
                android.widget.ImageView icon=new android.widget.ImageView(this);
                image(icon, i==0?R.drawable.ic_delete:R.drawable.ic_copy);icon.setImageTintList(ColorStateList.valueOf(WHITE));
                icon.setPadding(dp(32),dp(16),dp(32),dp(16));icon.setScaleX(.6f);icon.setScaleY(.6f);
                target.addView(icon,new FrameLayout.LayoutParams(-1,-1));dropPanel.addView(target,lp(0,-1,1));
            }
            pageHost.getLocationOnScreen(screenPosition);
            FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(targetBounds.width(),targetBounds.height(),Gravity.TOP|Gravity.START);
            params.leftMargin=targetBounds.left-screenPosition[0];params.topMargin=targetBounds.top-screenPosition[1];pageHost.addView(dropPanel,params);
        }
        if(dropPanel!=null)dropPanel.setVisibility(action==0?View.GONE:View.VISIBLE);
        if(action!=hoverAction&&ghost!=null) {
            if(action!=0)performHaptic(ghost, HAPTIC_TOGGLE);
            if(dropPanel!=null)for(int i=0;i<2;i++){
                View icon=((FrameLayout)dropPanel.getChildAt(i)).getChildAt(0);
                float size=action==i+1?.72f:.6f;
                icon.animate().cancel();icon.animate().scaleX(size).scaleY(size).setDuration(120).start();
            }
            if(scaleAnimation!=null)scaleAnimation.cancel();
            if(opacityAnimation!=null)opacityAnimation.cancel();
            if(tintAnimation!=null)tintAnimation.cancel();
            if(action!=0) {
                ghost.setPivotX(ghost.getWidth()/2f);
                ghost.setPivotY(ghost.getHeight()/2f);
            }
            float scale=action==0?1f:.5f;
            scaleAnimation=android.animation.ObjectAnimator.ofPropertyValuesHolder(ghost,
                android.animation.PropertyValuesHolder.ofFloat("scaleX",ghost.getScaleX(),scale),
                android.animation.PropertyValuesHolder.ofFloat("scaleY",ghost.getScaleY(),scale));
            final android.widget.ImageView animatedGhost=ghost;
            if(action==0)scaleAnimation.addListener(new android.animation.AnimatorListenerAdapter(){
                private boolean cancelled;
                @Override public void onAnimationCancel(android.animation.Animator a){cancelled=true;}
                @Override public void onAnimationEnd(android.animation.Animator a){
                    if(!cancelled && ghost==animatedGhost && hoverAction==0) {
                        ghost.setPivotX(dragGrabX);ghost.setPivotY(dragGrabY);
                    }
                }
            });
            scaleAnimation.addUpdateListener(a->positionDragGhost());
            scaleAnimation.setDuration(220);scaleAnimation.setInterpolator(new android.view.animation.DecelerateInterpolator());scaleAnimation.start();
            opacityAnimation=android.animation.ObjectAnimator.ofFloat(ghost,"alpha",ghost.getAlpha(),action==0?1f:.6f);
            opacityAnimation.setDuration(220);opacityAnimation.start();
            int target=action==1?0xFFD32F2F:action==2?BLUE:WHITE;
            tintAnimation=android.animation.ValueAnimator.ofArgb(ghostTint,target);tintAnimation.setDuration(220);
            tintAnimation.addUpdateListener(a->{ghostTint=(Integer)a.getAnimatedValue();if(ghost!=null)ghost.setColorFilter(ghostTint,android.graphics.PorterDuff.Mode.MULTIPLY);});tintAnimation.start();
        }
        hoverAction=action;
    }
    private void positionDragGhost() {
        if(ghost==null)return;
        float amount=Math.max(0f,Math.min(1f,(1f-ghost.getScaleX())*2f));
        float centeredX=pointerX-overlayOrigin[0]-ghost.getWidth()/2f;
        float centeredY=pointerY-overlayOrigin[1]-ghost.getHeight()/2f;
        ghost.setX(dragBaseX+(centeredX-dragBaseX)*amount);
        ghost.setY(dragBaseY+(centeredY-dragBaseY)*amount);
    }
    private void finishNativeDrag() {
        long id=draggedId;int action=releaseAction;int original=dragOriginalPosition;
        RecyclerView.ViewHolder owner=dragOwner;
        clearDragViews();
        if(action==2)performHaptic(getWindow().getDecorView(), HAPTIC_ACTION);
        if(action==1&&owner!=null)owner.itemView.setAlpha(0f);
        list.post(()->{
            int position=-1;for(int i=0;i<cards.size();i++)if(cards.get(i).id==id){position=i;break;}
            if(position>=0&&action==1){
                cards.remove(position);adapter.notifyItemRemoved(position);
                performHaptic(getWindow().getDecorView(), HAPTIC_DELETE);
            } else if(position>=0&&action==2){
                if(original>=0&&position!=original){
                    CardItem moving=cards.remove(position);
                    int restored=Math.max(0,Math.min(original,cards.size()));
                    cards.add(restored,moving);adapter.notifyItemMoved(position,restored);position=restored;
                }
                View anchor=list.getLayoutManager().findViewByPosition(position);
                int offset=anchor==null?0:anchor.getTop()-list.getPaddingTop();
                CardItem copy=CardItem.restore(cards.get(position).save());copy.id=nextId++;
                cards.add(copy);rememberCard(copy);adapter.notifyItemInserted(cards.size()-1);
                copyFeedback.mark(id, copy.id, SystemClock.uptimeMillis());
                syncCopyFeedback();
                ((LinearLayoutManager)list.getLayoutManager()).scrollToPositionWithOffset(position,offset);
            }
            onProjectEdited();
        });
    }
    private void clearDragViews() {
        if(scaleAnimation!=null)scaleAnimation.cancel();if(opacityAnimation!=null)opacityAnimation.cancel();if(tintAnimation!=null)tintAnimation.cancel();
        scaleAnimation=null;opacityAnimation=null;tintAnimation=null;ghostTint=WHITE;
        if(ghost!=null)ghost.setImageDrawable(null);
        if(fabGhost!=null)fabGhost.setImageDrawable(null);
        // Remove the ownership container as a unit, including any superseded child.
        if(dragVisualLayer!=null){
            dragVisualLayer.removeAllViews();
            if(dragVisualLayer.getParent() instanceof ViewGroup)((ViewGroup)dragVisualLayer.getParent()).removeView(dragVisualLayer);
        }
        if(dropPanel!=null&&dropPanel.getParent() instanceof ViewGroup)((ViewGroup)dropPanel.getParent()).removeView(dropPanel);
        if(dragOwner!=null)dragOwner.itemView.setAlpha(editable()?1f:.55f);
        dragOwner=null;dragVisualLayer=null;ghost=null;fabGhost=null;dropPanel=null;draggedId=NO_CARD;hoverAction=0;releaseAction=0;dragOriginalPosition=-1;
        if(addButton!=null)updateFab();
    }
    @Override protected void onResume(){
        super.onResume();
        tempoEngine.setChangeRatio(TapSettings.tolerance(this));
        tapUncertain=tempoEngine.tapChangePending();
        refreshTapValue();
        feedbackResumed = true;
        syncCopyFeedback();
        requestHighestRefreshRate();
        syncVisualUpdates();
    }
    @Override protected void onPause(){
        if(variableRenameDialog!=null)variableRenameDialog.dismiss();
        finishSliderGesture(); clearInput();
        if(variableRenameDialog!=null)variableRenameDialog.dismiss();
        feedbackResumed = false;
        Choreographer.getInstance().removeFrameCallback(copyFrameCallback);
        Choreographer.getInstance().removeFrameCallback(visualFrameCallback);
        if(previewPlayer!=null)previewPlayer.stop();
        if(draggedId!=NO_CARD){releaseAction=0;touchHelper.attachToRecyclerView(null);clearDragViews();touchHelper.attachToRecyclerView(list);}
        super.onPause();
    }

    private void buildPlay(LinearLayout card, CardItem item) {
        LinearLayout samplesGrid = column();
        ArrayList<Button> choices = new ArrayList<>();
        int columns = 4;
        int rows = 2;
        for (int y = 0; y < rows; y++) {
            LinearLayout line = row();
            for (int x = 0; x < columns; x++) {
                final int n = y * columns + x;
                if (n >= samples.length) {
                    line.addView(new View(this), lp(0, 48, 1));
                    continue;
                }
                boolean selected = item.samples.contains(n);
                Button b = button(String.valueOf(n + 1), selected);
                b.setTextSize(17); b.setPadding(0, 0, 0, 0);
                updatePlaySampleButton(b, selected, item.vibration);
                installHaptics(b, HAPTIC_TOGGLE);
                b.setContentDescription("PLAY Sample " + (n + 1));
                choices.add(b); line.addView(b, lp(0, 48, 1));
                b.setOnClickListener(v -> {
                    if (!editable()) return;
                    if (!item.samples.remove(Integer.valueOf(n))) item.samples.add(n);
                    Collections.sort(item.samples);
                    updatePlaySampleButtons(item, choices);
                    rememberCard(item);
                    playSamplePreview(n);
                    onProjectEdited();
                });
                b.setOnLongClickListener(v -> {
                    if (!editable()) return true;
                    item.vibration = !item.vibration;
                    updatePlaySampleButtons(item, choices);
                    performHaptic(v, HAPTIC_LONG_PRESS);
                    rememberCard(item);
                    onProjectEdited();
                    return true;
                });
            }
            samplesGrid.addView(line);
        }
        Button mode = textButton(item.block ? "BLOCK" : "AWAIT");
        swap(mode); installHaptics(mode, HAPTIC_TOGGLE);
        mode.setOnClickListener(v -> {
            if (!editable()) return;
            item.block = !item.block; mode.setText(item.block ? "BLOCK" : "AWAIT");
            swap(mode); rememberCard(item); onProjectEdited();
        });
        card.addView(playControls(samplesGrid, mode), lp(-1, 96));
    }

    private FrameLayout playControls(LinearLayout grid, Button mode) {
        FrameLayout layout = new FrameLayout(this) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int cell = sampleButtons[0] == null ? 0 : sampleButtons[0].getMeasuredWidth();
                if (cell <= 0) cell = Math.max(1, (pageHost.getMeasuredWidth() - dp(24)) / 8);
                grid.getLayoutParams().width = Math.min(cell * 4, Math.max(0, View.MeasureSpec.getSize(widthSpec) - dp(112)));
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        layout.addView(grid, new FrameLayout.LayoutParams(dp(192), dp(96), Gravity.TOP | Gravity.END));
        FrameLayout.LayoutParams position = new FrameLayout.LayoutParams(dp(112), dp(48), Gravity.TOP | Gravity.START);
        position.topMargin = dp(48); layout.addView(mode, position);
        return layout;
    }

    private void updatePlaySampleButton(Button button, boolean selected, boolean vibration) {
        int color = selected ? (vibration ? 0xFF9C27B0 : ACCENT) : (vibration ? 0xFFE4D6E7 : 0xFFEEEEEE);
        button.setBackgroundTintList(ColorStateList.valueOf(color));
        button.setTextColor(selected ? WHITE : FG);
    }

    private void updatePlaySampleButtons(CardItem item, ArrayList<Button> choices) {
        int buttonIndex = 0;
        for (int slot = 0; slot < samples.length; slot++) {
            if (buttonIndex >= choices.size()) break;
            Button button = choices.get(buttonIndex++);
            updatePlaySampleButton(button, item.samples.contains(slot), item.vibration);
        }
    }

    private void playSamplePreview(int slot) {
        if (previewPlayer == null || slot < 0 || slot >= pcmSamples.length) return;
        PcmSample sample = pcmSamples[slot];
        if (sample != null) previewPlayer.play(sample, SampleVolumes.read(this)[slot] / 100f);
        else ToastMessages.show(this, "Sample仍在载入", Toast.LENGTH_SHORT);
    }

    private void buildWait(LinearLayout card, CardItem item) {
        LinearLayout line=row();
        EditText value=input(item.value,"速度或毫秒值");value.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        line.addView(value,lp(0,48,1));
        Button unit=textButton(item.unit);unit.setPadding(dp(6),0,dp(4),0);swap(unit);installHaptics(unit,HAPTIC_TOGGLE);line.addView(unit,lp(84,48));
        EditText numerator=input(item.numerator,"分子"),denominator=input(item.denominator,"分母");
        line.addView(numerator,lp(54,48));
        TextView slash=label("/",18,MUTED);slash.setGravity(Gravity.CENTER);line.addView(slash,lp(18,48));
        line.addView(denominator,lp(54,48));card.addView(line,lp(-1,48));
        TextView result=label("",13,MUTED);result.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        card.addView(result,lp(-1,-2)); card.setTag(result); waitResult(item,result);
        watch(value,x->{item.value=x;waitResult(item,result);rememberCard(item);onNumericEdited();});
        watch(numerator,x->{item.numerator=x;waitResult(item,result);rememberCard(item);onNumericEdited();});
        watch(denominator,x->{item.denominator=x;waitResult(item,result);rememberCard(item);onNumericEdited();});
        unit.setOnClickListener(v->{if(!editable())return;item.unit=item.unit.equals("BPM")?"ms":"BPM";unit.setText(item.unit);swap(unit);waitResult(item,result);rememberCard(item);onProjectEdited();});
    }

    private String cardType(CardItem item) { return item.set ? (item.slide ? "SLIDE" : "SET") : item.play ? "PLAY" : "WAIT"; }

    private ArrayList<LoopFormatCodec.Command> commandsFor(List<CardItem> items) {
        ArrayList<LoopFormatCodec.Command> commands = new ArrayList<>();
        for (CardItem item : items) commands.add(commandFor(item));
        return commands;
    }

    private LoopFormatCodec.Command commandFor(CardItem item) {
        if (item.set) return LoopFormatCodec.Command.set(item.name, item.value,
                item.slide ? item.min : null,item.slide ? item.max : null,item.slide ? item.step : null);
        if (item.play) return LoopFormatCodec.Command.play(item.block ? "block" : "await", oneBasedSamples(item.samples), item.vibration);
        return LoopFormatCodec.Command.waitFor(item.value, item.unit, item.numerator, item.denominator);
    }

    private static final class SetControls {
        final EditText value;
        final SeekBar slider;
        final TextView result;
        SliderRange range;
        SetControls(EditText value, SeekBar slider, TextView result) {
            this.value=value; this.slider=slider; this.result=result;
        }
    }

    private void buildSet(LinearLayout card, CardItem item) {
        LinearLayout line = row();
        EditText name = input(item.name, "变量名 name");
        name.setHint("name"); name.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        EditText value = input(item.value, "变量值 value");
        value.setHint("value"); value.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        Button mode = textButton(item.slide ? "" : "=");
        mode.setPadding(dp(4),0,dp(4),0);
        mode.setCompoundDrawablesRelativeWithIntrinsicBounds(item.slide ? icon(R.drawable.ic_slide,BLUE) : null,
                null,icon(R.drawable.ic_swap_horiz,MUTED),null);
        mode.setCompoundDrawablePadding(dp(2));
        mode.setContentDescription(item.slide ? "SLIDE，点击切换为SET" : "SET，点击切换为SLIDE");
        mode.setOnClickListener(v -> {
            if (!editable() || multiSelectMode) return;
            clearInput(); finishSliderGesture(); item.slide=!item.slide;
            int index=cards.indexOf(item);
            if(index>=0)adapter.notifyItemChanged(index);
            onProjectEdited();
        });
        line.addView(name,lp(0,48,1)); line.addView(mode,lp(72,48));
        line.addView(value,lp(0,48,1)); card.addView(line);
        SeekBar slider = item.slide ? new SeekBar(this) : null;
        TextView result=label("",13,MUTED); result.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        if (slider != null) {
            slider.setElevation(dp(2));
            slider.setContentDescription("变量 " + item.name + " 滑动条");
            card.addView(slider,lp(-1,32));
            LinearLayout bottom=row();
            LinearLayout parameters=row();
            addSliderParameter(parameters,"MIN",item.min,x->item.min=x);
            addSliderParameter(parameters,"MAX",item.max,x->item.max=x);
            addSliderParameter(parameters,"STEP",item.step,x->item.step=x);
            bottom.addView(parameters,lp(0,-2,4)); bottom.addView(result,lp(0,-2,1));
            card.addView(bottom,lp(-1,-2));
        } else card.addView(result,lp(-1,-2));
        SetControls controls=new SetControls(value,slider,result);
        card.setTag(controls);
        watch(name,x->renameSetVariable(item,x));
        watch(value,x->{item.value=x; onNumericEdited();});
        if (slider != null) slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar bar) {
                beginSliderGesture(item.id); applySliderProgress(item,controls,bar.getProgress());
            }
            @Override public void onProgressChanged(SeekBar bar,int progress,boolean fromUser) {
                if (!fromUser || !editable() || multiSelectMode || controls.range==null) return;
                boolean discrete = sliderEditingId!=item.id;
                if(discrete)beginSliderGesture(item.id);
                applySliderProgress(item,controls,progress);
                if(discrete)finishSliderGesture();
            }
            @Override public void onStopTrackingTouch(SeekBar bar) { finishSliderGesture(); }
        });
        setResult(item,controls);
    }

    static boolean renameVariableReferences(List<CardItem> items,String oldName,String newName,boolean apply) {
        boolean changed=false;
        for(CardItem item:items) {
            if(item.play && !item.set)continue;
            String value=NumericExpression.renameVariable(item.value,oldName,newName);
            String n=NumericExpression.renameVariable(item.numerator,oldName,newName);
            String d=NumericExpression.renameVariable(item.denominator,oldName,newName);
            String min=NumericExpression.renameVariable(item.min,oldName,newName);
            String max=NumericExpression.renameVariable(item.max,oldName,newName);
            String step=NumericExpression.renameVariable(item.step,oldName,newName);
            if(!value.equals(item.value) || (item.set
                    ? !min.equals(item.min)||!max.equals(item.max)||!step.equals(item.step)
                    : !n.equals(item.numerator)||!d.equals(item.denominator)))changed=true;
            if(apply) {
                item.value=value;
                if(item.set){item.min=min;item.max=max;item.step=step;}
                else {item.numerator=n;item.denominator=d;}
            }
        }
        return changed;
    }

    private void renameSetVariable(CardItem item,String next) {
        if(variableRenameDialog!=null)variableRenameDialog.dismiss();
        String old=item.name;
        item.name=next;
        if(!NumericExpression.validName(old) || !NumericExpression.validName(next)
                || !renameVariableReferences(cards,old,next,false)) {
            onNumericEdited();return;
        }
        variableRenamePending=true;
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("变量重命名")
                .setMessage("重命名所有"+old+"为"+next+"？")
                .setNegativeButton("拒绝",null)
                .setPositiveButton("重命名",(d,which)->renameVariableReferences(cards,old,next,true)).create();
        variableRenameDialog=dialog;
        dialog.setOnDismissListener(d->{
            variableRenameDialog=null;variableRenamePending=false;
            if(adapter!=null)adapter.notifyDataSetChanged();
            onProjectEdited();
        });
        dialog.show();
    }

    private void applySliderProgress(CardItem item,SetControls controls,int progress) {
        if(controls.range==null || !editable() || multiSelectMode)return;
        String next=controls.range.valueAt(progress);
        if(!next.equals(item.value)) {
            item.value=next; controls.value.setText(next);
            refreshNumericResults(); saveProjectDebounced(); scheduleHotRender();
        }
    }

    private void addSliderParameter(LinearLayout parent,String title,String initial,Changed changed) {
        LinearLayout cell=row();
        TextView caption=label(title,10,MUTED); caption.setGravity(Gravity.CENTER);
        cell.addView(caption,lp(-2,48));
        EditText input=input(initial,title); input.setTextSize(13);
        cell.addView(input,lp(0,48,1)); parent.addView(cell,lp(0,48,1));
        watch(input,x->{changed.value(x);onNumericEdited();});
    }

    private void beginSliderGesture(long id) {
        if(sliderEditingId==id)return;
        clearInput(); finishSliderGesture(); commitHistory(); sliderEditingId=id;
    }

    private void finishSliderGesture() {
        if(sliderEditingId<0)return;
        sliderEditingId=-1; commitHistory(); saveProjectDebounced(); scheduleHotRender(); updateHistoryButtons();
    }

    private void setResult(CardItem item, SetControls controls) {
        try {
            LoopProgram program=new LoopProgram(commandsFor(cards));
            double current=program.variable(item.name);
            String suffix="";
            if(controls.slider!=null) {
                controls.range=program.range(commandFor(item));
                controls.slider.setMax(controls.range.intervals);
                controls.slider.setProgress(controls.range.indexOf(current));
                controls.slider.setEnabled(editable() && !multiSelectMode);
                if(controls.range.outside(current))suffix="\n当前值超出滑动范围";
            }
            controls.result.setText("= " + new BigDecimal(Double.toString(current),java.math.MathContext.DECIMAL64)
                    .stripTrailingZeros().toPlainString() + suffix);
            controls.result.setTextColor(MUTED);
        } catch (IllegalArgumentException invalid) {
            controls.range=null;
            if(controls.slider!=null)controls.slider.setEnabled(false);
            controls.result.setText(invalid.getMessage()); controls.result.setTextColor(0xFFD32F2F);
        }
    }

    private void waitResult(CardItem item, TextView output) {
        try {
            LoopFormatCodec.Command c = new LoopProgram(commandsFor(cards)).resolveWait(commandFor(item));
            DrumLoopRenderer.Card wait = new DrumLoopRenderer.Card(false, 0, false,
                    c.unit, c.value, c.numerator, c.denominator);
            output.setText("= " + format(DrumLoopRenderer.waitDurationMs(wait)) + " ms");
            output.setTextColor(MUTED);
        } catch (IllegalArgumentException invalid) {
            output.setText(invalid.getMessage()); output.setTextColor(0xFFD32F2F);
        }
    }

    private void refreshNumericResults() {
        if (list == null) return;
        for (int i=0;i<list.getChildCount();i++) {
            CardHolder holder=(CardHolder)list.getChildViewHolder(list.getChildAt(i));
            int p=holder.getBindingAdapterPosition();
            if(p<0 || p>=cards.size())continue;
            CardItem item=cards.get(p); Object tag=holder.content.getTag();
            if(item.set && tag instanceof SetControls)setResult(item,(SetControls)tag);
            else if(!item.play && !item.set && tag instanceof TextView)waitResult(item,(TextView)tag);
        }
    }
    private double number(String s) { try { return Double.parseDouble(s); } catch (Exception e) { return Double.NaN; } }
    private String format(double d) { return String.format(Locale.US, "%.2f", d); }
    private void enableTree(View v, boolean enabled) {
        v.setEnabled(enabled);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) enableTree(((ViewGroup) v).getChildAt(i), enabled);
    }
    private void cardActions(CardHolder h) {
        int p = h.getBindingAdapterPosition(); if (p < 0 || !editable()) return;
        new AlertDialog.Builder(this).setTitle(cardType(cards.get(p)))
                .setItems(new String[]{"上移", "下移", "删除"}, (d, action) -> {
                    int current = h.getBindingAdapterPosition(); if (current < 0 || !editable()) return;
                    if (action == 2) {
                        cards.remove(current); adapter.notifyItemRemoved(current);
                        performHaptic(getWindow().getDecorView(), HAPTIC_DELETE);
                    } else {
                        performHaptic(getWindow().getDecorView(), HAPTIC_ACTION);
                        int target = current + (action == 0 ? -1 : 1);
                        if (target >= 0 && target < cards.size()) {
                            Collections.swap(cards, current, target);
                            adapter.notifyItemMoved(current, target);
                        }
                    }
                    onProjectEdited();
                }).show();
    }
    private void showAdd() {
        if (!editable()) return;
        new AlertDialog.Builder(this).setTitle("添加")
                .setItems(new String[]{"PLAY", "WAIT", "SET"}, (d, which) -> {
                    performHaptic(getWindow().getDecorView(), HAPTIC_TOGGLE);
                    if (!editable()) return;
                    CardItem added;
                    if (which == 2) {
                        added = new CardItem(nextId++, false); added.set = true; added.value = "0";
                        java.util.Set<String> names = new HashSet<>();
                        for (CardItem c : cards) if (c.set) names.add(c.name);
                        int suffix = 1; while (names.contains("var" + suffix)) suffix++;
                        added.name = "var" + suffix;
                    } else added = createCard(which == 0);
                    cards.add(added); adapter.notifyItemInserted(cards.size() - 1);
                    list.smoothScrollToPosition(cards.size() - 1);
                    onProjectEdited();
                }).show();
    }
    private void rememberCard(CardItem item) {
        if (item.set) return;
        CardItem memory = new CardItem(0L, item.play);
        memory.samples = new ArrayList<>(item.samples);
        memory.block = item.block; memory.vibration = item.vibration;
        memory.unit = item.unit; memory.value = item.value;
        memory.numerator = item.numerator; memory.denominator = item.denominator;
        if (item.play) playMemory = memory; else waitMemory = memory;
    }

    private CardItem createCard(boolean play) {
        CardItem card = new CardItem(nextId++, play), memory = play ? playMemory : waitMemory;
        if (memory != null) {
            card.samples = new ArrayList<>(memory.samples);
            card.block = memory.block; card.vibration = memory.vibration;
            card.unit = memory.unit; card.value = memory.value;
            card.numerator = memory.numerator; card.denominator = memory.denominator;
        }
        return card;
    }

    private JSONObject cardMemoryToJson(CardItem card) throws Exception {
        JSONObject json = new JSONObject();
        JSONArray sampleIndices = new JSONArray();
        for (int sample : card.samples) sampleIndices.put(sample);
        json.put("sampleIndices", sampleIndices); json.put("block", card.block); json.put("vibration", card.vibration);
        json.put("unit", card.unit); json.put("value", card.value);
        json.put("numerator", card.numerator); json.put("denominator", card.denominator);
        return json;
    }

    private CardItem cardMemoryFromJson(JSONObject json, boolean play) {
        if (json == null) return null;
        CardItem card = new CardItem(0L, play);
        JSONArray saved = json.optJSONArray("sampleIndices");
        if (saved != null) {
            card.samples.clear();
            for (int i = 0; i < saved.length(); i++) {
                int sample = saved.optInt(i, -1);
                if (sample >= 0 && !card.samples.contains(sample)) card.samples.add(sample);
            }
        } else if (json.has("sample")) {
            card.samples = new ArrayList<>(Collections.singletonList(Math.max(0, json.optInt("sample", 0))));
        }
        card.block = json.optBoolean("block", false); card.vibration = json.optBoolean("vibration", false);
        card.unit = json.optString("unit", "BPM"); card.value = json.optString("value", "120");
        card.numerator = json.optString("numerator", "1"); card.denominator = json.optString("denominator", "1");
        return card;
    }

    private void resetSample(int slot) {
        if (!editable() || slot < 0 || slot >= samples.length) return;
        String oldUri = sampleUris[slot];
        final int token;
        synchronized (PcmSampleStore.class) {
            token = nextSampleGeneration(slot);
            PcmSampleStore.delete(getFilesDir(), slot);
        }
        if (oldUri != null) {
            try {
                getContentResolver().releasePersistableUriPermission(
                        Uri.parse(oldUri), Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException | IllegalArgumentException ignored) {}
        }
        if (previewPlayer != null) previewPlayer.stop();
        sampleUris[slot] = null;
        sampleBuiltIn[slot] = slot < BuiltInSamples.NAMES.length;
        samples[slot] = slot < BuiltInSamples.NAMES.length ? BuiltInSamples.NAMES[slot] : "Sample " + (slot + 1);
        pcmSamples[slot] = null;
        sampleSourceFiles[slot] = null;
        if (slot >= BuiltInSamples.NAMES.length) {
            updateSampleDescriptions(); saveProjectNow(); scheduleHotRender(); return;
        }
        final int index = slot;
        sampleJobs++;
        sampleExecutor.execute(() -> {
            PcmSample decoded = null;
            File source = null;
            String failure = null;
            try {
                source = BuiltInSamples.materialize(this, index);
                decoded = AudioSampleDecoder.decodeFile(this, source, BuiltInSamples.NAMES[index]);
            } catch (Exception error) {
                failure = error.getMessage() == null ? "无法解码原始采样" : error.getMessage();
            }
            final PcmSample loaded = decoded;
            final File original = source;
            final String errorMessage = failure;
            mainHandler.post(() -> {
                sampleJobs--;
                if (token != currentSampleGeneration(index) || isFinishing() || isDestroyed()) {
                    samplesSettled();
                    return;
                }
                if (loaded == null) {
                    pcmSamples[index] = BuiltInSamples.create(index);
                    AppMessages.error(this, "恢复原始Sample失败：" + errorMessage);
                } else {
                    pcmSamples[index] = loaded;
                    sampleSourceFiles[index] = original;
                    updateSampleDescriptions();
                    ToastMessages.show(this, "Sample " + (index + 1) + " 已恢复原始采样", Toast.LENGTH_SHORT);
                }
                saveProjectNow();
                scheduleHotRender();
                samplesSettled();
            });
        });
        updateSampleDescriptions();
        saveProjectNow();
        scheduleHotRender();
    }
    private void syncVisualUpdates(){
        meterGeneration.incrementAndGet();
        Choreographer choreographer = Choreographer.getInstance();
        choreographer.removeFrameCallback(visualFrameCallback);
        if(feedbackResumed&&playing&&drumPage&&sampleButtons.length>0&&sampleButtons[0]!=null){
            for(int i=0;i<sampleShades.length;i++)sampleShades[i]=-1;
            choreographer.postFrameCallback(visualFrameCallback);
            return;
        }
        vibrationLoop = null; lastVibrationElapsed = -1L;
        resetSampleMeters();
        resetCardProgress();
    }
    private void updatePlaybackVisuals(){
        if(loopPlayer==null)return;
        LoopPlaybackEngine.PlaybackPosition position=loopPlayer.getPlaybackPosition();
        if(position==null)return;
        updateCardProgress(position);
        updateVibration(position);
        requestSampleMeter(position);
    }
    private void updateVibration(LoopPlaybackEngine.PlaybackPosition position) {
        if (position == null || position.loop == null) return;
        if (vibrationLoop != position.loop) {
            vibrationLoop = position.loop;
            lastVibrationElapsed = -1L;
        }
        long current = position.elapsedFrames;
        if (current < lastVibrationElapsed) lastVibrationElapsed = -1L;
        long from = lastVibrationElapsed + 1L;
        long length = position.loop.frameCount;
        if (from <= current) {
            HashSet<Long> fired = new HashSet<>();
            for (int frame : position.loop.vibrationFrames()) {
                long firstCycle = Math.max(0L, (from - frame + length - 1L) / length);
                long lastCycle = Math.max(-1L, (current - frame) / length);
                for (long cycle = firstCycle; cycle <= lastCycle; cycle++) {
                    long eventFrame = cycle * length + frame;
                    if (eventFrame >= from && eventFrame <= current) fired.add(eventFrame);
                }
            }
            if (!fired.isEmpty()) TapSettings.feedback(getWindow().getDecorView(), "loop");
        }
        lastVibrationElapsed = current;
    }

    private void requestSampleMeter(LoopPlaybackEngine.PlaybackPosition position){
        if(meterExecutor==null||!meterPending.compareAndSet(false,true))return;
        final int generation=meterGeneration.get();
        final float[] levels=new float[position.loop.sampleCount];
        try{
            meterExecutor.execute(()->{
                boolean sampled=false;
                try{position.loop.sampleRmsAt(position.frame,levels,liveGains);sampled=true;}
                finally{
                    final boolean ready=sampled;
                    mainHandler.post(()->{
                        meterPending.set(false);
                        if(!ready||generation!=meterGeneration.get()||!playing||!drumPage||isFinishing()||isDestroyed())return;
                        LoopPlaybackEngine.PlaybackPosition current=loopPlayer==null?null:loopPlayer.getPlaybackPosition();
                        if(current==null||current.loop!=position.loop)return;
                        updateSampleMeterLevels(levels);
                    });
                }
            });
        }catch(java.util.concurrent.RejectedExecutionException ignored){meterPending.set(false);}
    }
    private void updateSampleMeterLevels(float[] levels){
        if (levels.length > sampleLevels.length) resizeSampleBank(levels.length);
        System.arraycopy(levels,0,sampleLevels,0,Math.min(levels.length,sampleLevels.length));
        for(int i=0;i<sampleButtons.length&&i<levels.length;i++){
            Button button=sampleButtons[i];if(button==null)continue;
            int shade=238-Math.round(238f*Math.min(1f,sampleLevels[i]/0.65f));
            if(sampleShades[i]!=shade){
                sampleShades[i]=shade;
                button.setBackgroundTintList(ColorStateList.valueOf(Color.rgb(shade,shade,shade)));
                button.setTextColor(Color.rgb(255-shade,255-shade,255-shade));
            }
        }
    }
    private void resetSampleMeters(){
        for(int i=0;i<sampleButtons.length;i++){
            Button button=sampleButtons[i];sampleShades[i]=238;
            if(button!=null){button.setBackgroundTintList(ColorStateList.valueOf(0xFFEEEEEE));button.setTextColor(FG);}
        }
    }
    private float cardProgress(CardItem item,LoopPlaybackEngine.PlaybackPosition position) {
        if(!playing || position==null)return 0f;
        if(item.set)return variableUse.getOrDefault(position.loop,Collections.emptySet()).contains(item.id)?1f:0f;
        return position.loop.cardProgress(item.id,position.frame);
    }

    private void updateCardProgress(){
        if(loopPlayer==null)return;LoopPlaybackEngine.PlaybackPosition p=loopPlayer.getPlaybackPosition();
        if(p==null){resetCardProgress();return;}updateCardProgress(p);
    }
    private void updateCardProgress(LoopPlaybackEngine.PlaybackPosition p){
        if(list==null||adapter==null||p==null)return;
        for(int i=0;i<cards.size();i++){
            RecyclerView.ViewHolder holder=list.findViewHolderForAdapterPosition(i);
            if(holder instanceof CardHolder)((CardHolder)holder).progressFill.setLevel(Math.round(cardProgress(cards.get(i),p)*10000f));
        }
    }
    private void resetCardProgress(){
        if(list==null||adapter==null)return;
        for(int i=0;i<cards.size();i++){
            RecyclerView.ViewHolder holder=list.findViewHolderForAdapterPosition(i);
            if(holder instanceof CardHolder)((CardHolder)holder).progressFill.setLevel(0);
        }
    }

    private void chooseSampleFile(int sample) {
        importing = sample;
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT).setType("audio/*")
                .addCategory(Intent.CATEGORY_OPENABLE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivityForResult(intent, 100); }
        catch (android.content.ActivityNotFoundException e) {
            importing = -1;
            new AlertDialog.Builder(this).setMessage("系统没有可用的文件选择器")
                    .setPositiveButton("确定", (dialog, which) -> performHaptic(getWindow().getDecorView(), HAPTIC_CONFIRM)).show();
        }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 100) return;
        int sample = importing;
        importing = -1;
        if (result != RESULT_OK || data == null || data.getData() == null || sample < 0 || sample >= samples.length) return;

        Uri uri = data.getData();
        String name = getDisplayName(uri);
        final int slot = sample;
        final int token = nextSampleGeneration(slot);
        sampleJobs++;
        sampleExecutor.execute(() -> {
            PcmSample decoded = null;
            String failure = null;
            try {
                decoded = AudioSampleDecoder.decode(this, uri, name);
                synchronized(PcmSampleStore.class) {
                    if (token == currentSampleGeneration(slot)) PcmSampleStore.save(getFilesDir(), slot, decoded);
                }
            } catch (Exception error) {
                failure = error.getMessage() == null ? "未知解码或缓存错误" : error.getMessage();
                decoded = null;
            }
            final PcmSample loaded = decoded;
            final String errorMessage = failure;
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                sampleJobs--;
                if (token != currentSampleGeneration(slot)) { samplesSettled(); return; }
                if (loaded == null) {
                    AppMessages.error(this, "音频导入失败：" + errorMessage);
                    samplesSettled(); return;
                }
                pcmSamples[slot] = loaded;
                samples[slot] = name;
                sampleUris[slot] = null;
                sampleBuiltIn[slot] = false;
                sampleSourceFiles[slot] = null;
                updateSampleDescriptions();
                saveProjectNow();
                scheduleHotRender();
                String message = "已载入Sample " + (slot + 1);
                if (loaded.truncated) message += "（已截取前 15 秒）";
                ToastMessages.show(this, message, Toast.LENGTH_SHORT);
                samplesSettled();
            });
        });
    }

    private String getDisplayName(Uri uri) {
        String name = uri.getLastPathSegment();
        try (Cursor cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (column >= 0) name = cursor.getString(column);
            }
        } catch (RuntimeException ignored) {
            // A provider may omit optional display-name metadata.
        }
        return name == null ? "音频" : name;
    }

    private void loadSavedSamples() {
        for (int slot = 0; slot < sampleUris.length; slot++) {
            final int index = slot;
            final String savedUri = sampleUris[index];
            final String savedName = samples[index];
            final boolean requestedBuiltIn = sampleBuiltIn[index];
            final int token = nextSampleGeneration(index);
            sampleJobs++;
            sampleExecutor.execute(() -> {
                PcmSample decoded = null;
                File source = null;
                boolean useBuiltIn = requestedBuiltIn && index < BuiltInSamples.NAMES.length;
                String failure = null;
                try {
                    if (useBuiltIn) {
                        PcmSampleStore.delete(getFilesDir(), index);
                        source = BuiltInSamples.materialize(this, index);
                        decoded = AudioSampleDecoder.decodeFile(this, source, BuiltInSamples.NAMES[index]);
                    } else {
                        try {
                            decoded = PcmSampleStore.load(getFilesDir(), index, savedName);
                        } catch (Exception corruptCache) {
                            PcmSampleStore.delete(getFilesDir(), index);
                        }
                        if (decoded == null && savedUri != null && !savedUri.isEmpty()) {
                            decoded = AudioSampleDecoder.decode(this, Uri.parse(savedUri), savedName);
                            synchronized (PcmSampleStore.class) {
                                if (token == currentSampleGeneration(index)) PcmSampleStore.save(getFilesDir(), index, decoded);
                            }
                        }
                        if (decoded == null && index < BuiltInSamples.NAMES.length) {
                            source = BuiltInSamples.materialize(this, index);
                            decoded = AudioSampleDecoder.decodeFile(this, source, BuiltInSamples.NAMES[index]);
                            useBuiltIn = true;
                        }
                    }
                } catch (Exception error) {
                    failure = error.getMessage() == null ? "无法载入Sample" : error.getMessage();
                    if (index < BuiltInSamples.NAMES.length && (requestedBuiltIn || savedUri == null || savedUri.isEmpty())) {
                        decoded = BuiltInSamples.create(index);
                        useBuiltIn = true;
                    }
                }
                final PcmSample loaded = decoded;
                final File original = source;
                final boolean restoredBuiltIn = useBuiltIn;
                final String errorMessage = failure;
                mainHandler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    sampleJobs--;
                    if (token != currentSampleGeneration(index)) {
                        samplesSettled();
                        return;
                    }
                    if (loaded != null) {
                        pcmSamples[index] = loaded;
                        if (restoredBuiltIn) {
                            sampleBuiltIn[index] = true;
                            samples[index] = BuiltInSamples.NAMES[index];
                            sampleUris[index] = null;
                            sampleSourceFiles[index] = original;
                            if (!requestedBuiltIn) saveProjectNow();
                        } else {
                            sampleBuiltIn[index] = false;
                            samples[index] = loaded.name;
                            sampleSourceFiles[index] = null;
                        }
                        if (loaded.truncated) {
                            ToastMessages.show(this, "Sample " + (index + 1) + " 已截取前 15 秒", Toast.LENGTH_SHORT);
                        }
                        if (errorMessage != null && restoredBuiltIn && original == null) {
                            AppMessages.error(this, "原始采样载入失败，暂用合成Sample：" + errorMessage);
                        }
                    } else if (errorMessage != null) {
                        AppMessages.error(this, "Sample " + (index + 1) + " 载入失败：" + errorMessage);
                    }
                    updateSampleDescriptions();
                    scheduleHotRender();
                    samplesSettled();
                });
            });
        }
    }

    private void samplesSettled() {
        if (sampleJobs == 0 && waitingForSamples) {
            waitingForSamples = false;
            if (hotRenderTask != null) mainHandler.removeCallbacks(hotRenderTask);
            hotRenderTask = null;
            renderLoopAsync(startPending);
        }
    }

    private void updateSampleDescriptions() {
        for (int i = 0; i < sampleButtons.length; i++) {
            if (sampleButtons[i] != null) {
                sampleButtons[i].setContentDescription("Sample " + (i + 1) + ", " + samples[i] + "，点击导入，长按恢复内置Sample");
            }
        }
    }

    private boolean loadProject() {
        String raw = ProjectStore.load(this);
        if (raw == null || raw.isEmpty()) return false;
        try {
            JSONObject project = new JSONObject(raw);
            nextId = Math.max(1L, project.optLong("nextId", 1L));
            swing = project.optBoolean("swing", false);
            locked = project.optBoolean("locked", false);
            playMemory = cardMemoryFromJson(project.optJSONObject("playMemory"), true);
            waitMemory = cardMemoryFromJson(project.optJSONObject("waitMemory"), false);

            JSONArray savedSamples = project.optJSONArray("samples");
            if (savedSamples != null) {
                resizeSampleBank(savedSamples.length());
                for (int i = 0; i < savedSamples.length(); i++) {
                    JSONObject item = savedSamples.optJSONObject(i);
                    if (item == null) continue;
                    String defaultName = i < BuiltInSamples.NAMES.length ? BuiltInSamples.NAMES[i] : "Sample " + (i + 1);
                    String savedName = item.optString("name", defaultName);
                    String uri = item.optString("uri", "");
                    boolean builtIn = item.has("builtIn")
                            ? item.optBoolean("builtIn", false)
                            : uri.isEmpty() && BuiltInSamples.isDefaultNameForSlot(i, savedName);
                    if (!uri.isEmpty()) builtIn = false;
                    sampleBuiltIn[i] = builtIn && i < BuiltInSamples.NAMES.length;
                    samples[i] = sampleBuiltIn[i] ? BuiltInSamples.NAMES[i] : savedName;
                    sampleUris[i] = uri.isEmpty() ? null : uri;
                }
            }

            JSONArray savedCards = project.optJSONArray("cards");
            if (savedCards == null) return false;
            ArrayList<CardItem> restored = new ArrayList<>();
            java.util.HashSet<Long> ids = new java.util.HashSet<>();
            nextId = 1;
            for (int i = 0; i < savedCards.length(); i++) {
                JSONObject item = savedCards.optJSONObject(i);
                if (item == null) continue;
                long id = item.optLong("id", nextId);
                if (id <= 0 || id >= Long.MAX_VALUE - savedCards.length() || !ids.add(id)) {
                    while (ids.contains(nextId)) nextId++;
                    id = nextId; ids.add(id);
                }
                CardItem card = new CardItem(id, item.optBoolean("play", false));
                card.set = item.optBoolean("set", false); card.name = item.optString("name", "");
                card.slide=item.optBoolean("slide",false); card.min=item.optString("min","0"); card.max=item.optString("max","200"); card.step=item.optString("step","1");
                JSONArray sampleIndices = item.optJSONArray("sampleIndices");
                if (sampleIndices != null) {
                    card.samples.clear();
                    for (int j = 0; j < sampleIndices.length(); j++) {
                        int sample = sampleIndices.optInt(j, -1);
                        if (sample >= 0 && !card.samples.contains(sample)) card.samples.add(sample);
                    }
                } else {
                    card.samples = new ArrayList<>(Collections.singletonList(Math.max(0, item.optInt("sample", 0))));
                }
                        card.block = item.optBoolean("block", false);
                card.vibration = item.optBoolean("vibration", false);
                card.unit = item.optString("unit", "BPM");
                card.value = item.optString("value", "120");
                card.numerator = item.optString("numerator", "1");
                card.denominator = item.optString("denominator", "1");
                restored.add(card);
                nextId = Math.max(nextId, card.id + 1);
            }
            cards.clear(); cards.addAll(restored);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private void saveProjectNow() {
        if (mainHandler != null && saveTask != null) {
            mainHandler.removeCallbacks(saveTask);
            saveTask = null;
        }
        if (isDestroyed()) return;
        try {
            JSONObject project = new JSONObject();
            project.put("version", 3);
            project.put("nextId", nextId);
            project.put("swing", swing);
            project.put("locked", locked);
            project.put("playMemory", playMemory == null ? JSONObject.NULL : cardMemoryToJson(playMemory));
            project.put("waitMemory", waitMemory == null ? JSONObject.NULL : cardMemoryToJson(waitMemory));

            JSONArray savedSamples = new JSONArray();
            for (int i = 0; i < samples.length; i++) {
                JSONObject item = new JSONObject();
                item.put("name", samples[i]);
                item.put("uri", sampleUris[i] == null ? "" : sampleUris[i]);
                item.put("builtIn", sampleBuiltIn[i]);
                savedSamples.put(item);
            }
            project.put("samples", savedSamples);

            JSONArray savedCards = new JSONArray();
            for (CardItem card : cards) {
                JSONObject item = new JSONObject();
                item.put("id", card.id);
                item.put("play", card.play);
                item.put("set", card.set); item.put("name", card.name);
                item.put("slide",card.slide); item.put("min",card.min); item.put("max",card.max); item.put("step",card.step);
                JSONArray sampleIndices = new JSONArray();
                for (int sample : card.samples) sampleIndices.put(sample);
                item.put("sampleIndices", sampleIndices);
                item.put("vibration", card.vibration);
                item.put("block", card.block);
                item.put("unit", card.unit);
                item.put("value", card.value);
                item.put("numerator", card.numerator);
                item.put("denominator", card.denominator);
                savedCards.put(item);
            }
            project.put("cards", savedCards);
            ProjectStore.save(this, project.toString());
        } catch (Exception ignored) {
            AppMessages.error(this, "工程保存失败，请检查设备可用存储空间后重试。");
        }
    }

    private void saveProjectDebounced() {
        if (mainHandler == null) return;
        if (saveTask != null) mainHandler.removeCallbacks(saveTask);
        saveTask = this::saveProjectNow;
        mainHandler.postDelayed(saveTask, 250);
    }

    private void onVolumesChanged(android.content.SharedPreferences prefs, String key) {
        if (key == null || !key.startsWith("volume_")) return;
        liveGains = SampleVolumes.gains(this);
        if (loopPlayer != null) loopPlayer.setSampleGains(liveGains);
        if (previewPlayer != null) for (int i = 0; i < Math.min(8, pcmSamples.length); i++)
            if (pcmSamples[i] != null) previewPlayer.setGain(pcmSamples[i], liveGains[i]);
        scheduleHotRender(); // Refresh the baseline later; live output gains already changed above.
    }

    @Override public boolean onCreateOptionsMenu(Menu menu) {
        undoMenu = menu.add(0,MENU_UNDO,0,"撤销").setIcon(icon(R.drawable.ic_undo,BLUE));
        redoMenu = menu.add(0,MENU_REDO,1,"重做").setIcon(icon(R.drawable.ic_redo,BLUE));
        editorMenu = menu.add(0,MENU_EDITOR,2,"编辑Loop").setIcon(icon(R.drawable.ic_edit,BLUE));
        MenuItem settings = menu.add(0,MENU_SETTINGS,3,"设置").setIcon(icon(R.drawable.ic_settings,BLUE));
        for (MenuItem item : new MenuItem[]{undoMenu,redoMenu,editorMenu,settings}) {
            item.setContentDescription(item.getTitle());
            item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        }
        return true;
    }

    @Override public boolean onPrepareOptionsMenu(Menu menu) {
        updateHistoryButtons();
        if (editorMenu != null) { editorMenu.setVisible(drumPage); updateMenuState(editorMenu,editable()); }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.home && multiSelectMode) { exitMultiSelect(); return true; }
        if (id == MENU_UNDO) { restoreHistory(false); return true; }
        if (id == MENU_REDO) { restoreHistory(true); return true; }
        if (id == MENU_EDITOR) { clearInput(); showLoopEditor(); return true; }
        if (id == MENU_SETTINGS) {
            clearInput(); startActivity(new Intent(this,SettingsActivity.class)); return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private LoopSnapshot snapshot() { return LoopSnapshot.capture(cards, playMemory, waitMemory); }

    private void commitHistory() {
        if (history == null || restoringHistory || variableRenamePending || sliderEditingId>=0) return;
        LoopSnapshot next = snapshot();
        Set<Long> before = new HashSet<>();
        for (LoopSnapshot.Card card : history.current().cards()) before.add(card.id());
        if (history.record(next)) {
            for (LoopSnapshot.Card card : next.cards()) if (!before.contains(card.id()))
                copyFeedback.added(card.id(), SystemClock.uptimeMillis());
            syncCopyFeedback();
        }
        updateHistoryButtons();
    }

    private void onNumericEdited() { onProjectEdited(); }

    private void updateMenuState(MenuItem item,boolean enabled) {
        item.setEnabled(enabled);
        Drawable drawable=item.getIcon();
        if(drawable!=null) {
            drawable.mutate(); drawable.setTint(enabled ? BLUE : MUTED);
            drawable.setAlpha(enabled ? 255 : 97);
        }
    }

    private void updateHistoryButtons() {
        if (undoMenu == null || history == null) return;
        boolean pending = !snapshot().equals(history.current());
        undoMenu.setVisible(drumPage); redoMenu.setVisible(drumPage);
        updateMenuState(undoMenu,editable() && (pending || history.canUndo()));
        updateMenuState(redoMenu,editable() && !pending && history.canRedo());
    }

    private void restoreHistory(boolean redo) {
        if (!editable() || history == null) return;
        clearInput(); commitHistory();
        if (redo ? !history.canRedo() : !history.canUndo()) return;
        Set<Long> previous = new HashSet<>();
        for (CardItem card : cards) previous.add(card.id);
        LoopSnapshot state = redo ? history.redo() : history.undo();
        restoringHistory = true;
        try {
            cards.clear();
            for (LoopSnapshot.Card saved : state.cards()) {
                cards.add(saved.restore()); nextId = Math.max(nextId, saved.id() + 1);
            }
            playMemory = state.playMemory() == null ? null : state.playMemory().restore();
            waitMemory = state.waitMemory() == null ? null : state.waitMemory().restore();
            copyFeedback.clearHistory();
            for (CardItem card : cards) if (!previous.contains(card.id))
                copyFeedback.restored(card.id, SystemClock.uptimeMillis());
            selectedCardIds.clear(); multiSelectMode = false;
            if (adapter != null) adapter.notifyDataSetChanged();
            updateFab(); syncCopyFeedback(); saveProjectDebounced(); scheduleHotRender();
        } finally { restoringHistory = false; }
    }

    @Override public Object onRetainNonConfigurationInstance() { commitHistory(); return history; }

    private void onProjectEdited() {
        refreshNumericResults();
        commitHistory();
        saveProjectDebounced();
        scheduleHotRender();
    }

    private void scheduleHotRender() {
        if (sliderEditingId>=0 && (hotRenderTask!=null || hotRenderInFlight)) return;
        if (loopPlayer == null || backendExecutor == null) return;
        if (locked && playing) { renderPlanInvalid = true; return; }
        if (hotRenderTask != null) mainHandler.removeCallbacks(hotRenderTask);
        if (renderFuture != null) renderFuture.cancel(true);

        if (startPending) {
            // An edit made while the initial render is being built invalidates that snapshot.
            renderGeneration.incrementAndGet();
            hotRenderTask = () -> {
                hotRenderTask = null;
                renderLoopAsync(true);
            };
            mainHandler.postDelayed(hotRenderTask, 160);
            return;
        }
        if (!loopPlayer.isRunning()) return;
        renderGeneration.incrementAndGet();
        hotRenderInFlight = false;

        hotRenderTask = () -> {
            hotRenderTask = null;
            renderLoopAsync(false);
        };
        mainHandler.postDelayed(hotRenderTask, 160);
    }

    private void toggleLoopPlayback() {
        if (loopPlayer == null) return;
        if (playing) {
            if (hotRenderTask != null || hotRenderInFlight || startPending) renderPlanInvalid = true;
            if (hotRenderTask != null) mainHandler.removeCallbacks(hotRenderTask);
            hotRenderTask = null;
            renderGeneration.incrementAndGet();
            if (renderFuture != null) renderFuture.cancel(true);
            startPending = false;
            hotRenderInFlight = false;
            waitingForSamples = false;
            loopPlayer.stop();
            playing = false;
            updatePlayback();
            return;
        }
        if (startPending) {
            if (hotRenderTask != null) mainHandler.removeCallbacks(hotRenderTask);
            hotRenderTask = null;
            renderGeneration.incrementAndGet();
            startPending = false;
            waitingForSamples = false;
            if (renderFuture != null) renderFuture.cancel(true);
            return;
        }
        if (sampleJobs > 0) { renderLoopAsync(true); return; }
        if (hotRenderTask != null) mainHandler.removeCallbacks(hotRenderTask);
        hotRenderTask = null;
        renderLoopAsync(true);
    }

    private void renderLoopAsync(boolean startWhenReady) {
        if (sampleJobs > 0) {
            waitingForSamples = true;
            if (startWhenReady) startPending = true;
            return;
        }
        waitingForSamples = false;
        if (startWhenReady) {
            startPending = true;
            hotRenderInFlight = false;
        } else {
            hotRenderInFlight = true;
        }
        final int generation = renderGeneration.incrementAndGet();
        final ArrayList<LoopFormatCodec.Command> commands = commandsFor(cards);
        final ArrayList<Long> cardIds = new ArrayList<>();
        for (CardItem item : cards) cardIds.add(item.id);
        final PcmSample[] bank = pcmSamples.clone();
        final float[] gains = new float[bank.length]; Arrays.fill(gains, 1f);
        System.arraycopy(SampleVolumes.gains(this), 0, gains, 0, Math.min(8, gains.length));

        if (renderFuture != null) renderFuture.cancel(true);
        renderFuture = backendExecutor.submit(() -> {
            if (generation != renderGeneration.get() || Thread.currentThread().isInterrupted()) return;
            DrumLoopRenderer.RenderedLoop rendered = null;
            Set<Long> usedVariables=Collections.emptySet();
            String failure = null;
            try {
                LoopProgram program = LoopProgram.validate(commands);
                usedVariables=VariableUsage.usedCardIds(commands,cardIds);
                final ArrayList<DrumLoopRenderer.Card> plan = new ArrayList<>();
                for (int i=0; i<commands.size(); i++) {
                    LoopFormatCodec.Command c = commands.get(i);
                    if (c.set) continue;
                    if (!c.play) {
                        try { c = program.resolveWait(c); }
                        catch (IllegalArgumentException invalid) {
                            throw new IllegalArgumentException("第" + (i + 1) + "张卡片：" + invalid.getMessage(),invalid);
                        }
                    }
                    ArrayList<Integer> zeroBased = new ArrayList<>();
                    for (int sample : c.samples) zeroBased.add(sample - 1);
                    plan.add(new DrumLoopRenderer.Card(cardIds.get(i), c.play, zeroBased, c.block, c.vibration,
                            c.unit, c.value, c.numerator, c.denominator));
                }
                rendered = DrumLoopRenderer.render(plan, bank, gains, () -> generation != renderGeneration.get());
            } catch (Exception error) {
                failure = error.getMessage() == null ? "播放计划无效" : error.getMessage();
            }
            final DrumLoopRenderer.RenderedLoop result = rendered;
            final Set<Long> renderedVariableUse=usedVariables;
            final String errorMessage = failure;
            mainHandler.post(() -> {
                if (isFinishing() || isDestroyed() || generation != renderGeneration.get()) return;
                if (startWhenReady) startPending = false;
                else hotRenderInFlight = false;
                renderPlanInvalid = result == null;
                if (result == null) {
                    if (startWhenReady) {
                        playing = false;
                        updatePlayback();
                    }
                    if (startWhenReady) AppMessages.error(this, "无法渲染循环：" + errorMessage);
                    return;
                }
                variableUse.put(result,renderedVariableUse);
                if (startWhenReady) {
                    try {
                        loopPlayer.start(result);
                        playing = true;
                        updatePlayback();
                    } catch (RuntimeException error) {
                        playing = false;
                        updatePlayback();
                        AppMessages.error(this, "无法启动音频：" + error.getMessage());
                    }
                } else if (loopPlayer.isRunning()) {
                    loopPlayer.updateLoop(result);
                }
            });
        });
    }

    @Override protected void onStop() {
        saveProjectNow();
        super.onStop();
    }

    @Override protected void onDestroy() {
        if(variableRenameDialog!=null)variableRenameDialog.dismiss();
        AppMessages.dismiss(this);
        Choreographer.getInstance().removeFrameCallback(copyFrameCallback);
        playing=false;
        SampleVolumes.preferences(this).unregisterOnSharedPreferenceChangeListener(volumeListener);
        Choreographer.getInstance().removeFrameCallback(visualFrameCallback);
        renderGeneration.incrementAndGet();
        startPending = false;
        hotRenderInFlight = false;
        renderPlanInvalid = false;
        if (mainHandler != null) {
            if (hotRenderTask != null) mainHandler.removeCallbacks(hotRenderTask);
            if (saveTask != null) mainHandler.removeCallbacks(saveTask);
        }
        if (previewPlayer != null) previewPlayer.release();
        for (int i = 0; i < samples.length; i++) nextSampleGeneration(i);
        if (backendExecutor != null) backendExecutor.shutdownNow();
        if (sampleExecutor != null) sampleExecutor.shutdownNow();
        meterGeneration.incrementAndGet();
        if (meterExecutor != null) meterExecutor.shutdownNow();
        if (loopPlayer != null) loopPlayer.release();
        super.onDestroy();
    }

    private LinearLayout column() { LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private LinearLayout row() { LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.HORIZONTAL); v.setGravity(Gravity.CENTER_VERTICAL); return v; }
    private LinearLayout.LayoutParams lp(int w, int h) { return lp(w, h, 0); }
    private LinearLayout.LayoutParams lp(int w, int h, float weight) { return new LinearLayout.LayoutParams(w < 0 ? w : dp(w), h < 0 ? h : dp(h), weight); }
    private TextView label(String text, int size, int color) {
        TextView v = new TextView(this); v.setText(text); v.setTextSize(size); v.setTextColor(color); v.setGravity(Gravity.CENTER_VERTICAL); return v;
    }
    private Button button(String text, boolean primary) {
        // Keep the platform Material button drawable, including its insets and ripple.
        Button b = new Button(this); b.setText(text); b.setAllCaps(false); b.setTextSize(14);
        b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(0); b.setMinimumHeight(0);
        b.setPadding(dp(12), 0, dp(12), 0); b.setStateListAnimator(null); b.setElevation(0);
        b.setTextColor(primary ? WHITE : FG);
        b.setBackgroundTintList(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}}, new int[]{0xFFE0E0E0, primary ? ACCENT : 0xFFEEEEEE}));
        installHaptics(b, HAPTIC_BUTTON);
        return b;
    }
    private Button textButton(String text) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle); b.setText(text); b.setAllCaps(false);
        b.setTextSize(14); b.setTextColor(BLUE); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setPadding(dp(8), 0, dp(8), 0);
        installHaptics(b, HAPTIC_BUTTON);
        return b;
    }
    private void swap(Button b) {
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, icon(R.drawable.ic_swap_horiz, MUTED), null);
        b.setCompoundDrawablePadding(dp(4));
    }
    private void playIcon(Button b) {
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(playing ? R.drawable.ic_stop : R.drawable.ic_play, WHITE), null, null, null);
        b.setCompoundDrawablePadding(dp(4));
    }
    private Drawable icon(int resource, int color) { Drawable d = UiIcons.get(this,resource); d.setTint(color); return d; }
    private void image(ImageView view, int resource) { view.setImageDrawable(UiIcons.get(this,resource)); }
    private GradientDrawable shape(int color, int radius) { GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d; }
    private void divider(LinearLayout parent) { View line = new View(this); line.setBackgroundColor(LINE); parent.addView(line, lp(-1, 1)); }
    private int selectable() { TypedValue v = new TypedValue(); getTheme().resolveAttribute(android.R.attr.selectableItemBackground, v, true); return v.resourceId; }
    private int selectableBorderless() { TypedValue v = new TypedValue(); getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, v, true); return v.resourceId; }
    private EditText input(String value, String description) {
        EditText e = new EditText(this); e.setSingleLine(true); e.setText(value); e.setTextSize(16); e.setTextColor(FG);
        e.setGravity(Gravity.CENTER); e.setPadding(dp(3), 0, dp(3), 0); e.setSelectAllOnFocus(true);
        e.setContentDescription(description); e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setOnEditorActionListener((v, action, event) -> { if (action == EditorInfo.IME_ACTION_DONE) {
            e.clearFocus(); View focusRoot = e.getRootView(); focusRoot.setFocusableInTouchMode(true); focusRoot.requestFocus();
            InputMethodManager imm = (InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(e.getWindowToken(),0); return true;
        } return false; }); return e;
    }
    private interface Changed { void value(String s); }
    private void watch(EditText e, Changed changed) {
        final String[] committed = {e.getText().toString().trim()};
        e.setOnFocusChangeListener((view, focused) -> {
            if (focused) return;
            String next = e.getText().toString().trim();
            if (!next.equals(committed[0])) {
                committed[0] = next;
                changed.value(next);
            }
        });
    }
    private void clearInput() {
        View v = getCurrentFocus(); if (v == null) return;
        v.clearFocus(); root.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        pointerX=e.getRawX();pointerY=e.getRawY();
        if(draggedId!=NO_CARD) {
            if(e.getActionMasked()==MotionEvent.ACTION_MOVE)updateDropPanel(dropAction());
            else if(e.getActionMasked()==MotionEvent.ACTION_UP){
                releaseAction=dropAction();
                if(releaseAction==1&&ghost!=null)ghost.setVisibility(View.INVISIBLE);
                updateDropPanel(0);
            }
            else if(e.getActionMasked()==MotionEvent.ACTION_CANCEL){releaseAction=0;updateDropPanel(0);}
        }
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && getCurrentFocus() instanceof EditText) {
            Rect r = new Rect(); getCurrentFocus().getGlobalVisibleRect(r);
            if (!r.contains((int) e.getRawX(), (int) e.getRawY())) clearInput();
        }
        return super.dispatchTouchEvent(e);
    }
    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }    
    @Override public void onBackPressed() {
        if (multiSelectMode) { exitMultiSelect(); return; }
        super.onBackPressed();
    }

    private void requestHighestRefreshRate() {
        if (Build.VERSION.SDK_INT < 23) return;
        Display display = getWindowManager().getDefaultDisplay();
        Display.Mode current = display.getMode(), best = current;
        for (Display.Mode mode : display.getSupportedModes()) {
            if (mode.getPhysicalWidth() == current.getPhysicalWidth()
                    && mode.getPhysicalHeight() == current.getPhysicalHeight()
                    && mode.getRefreshRate() > best.getRefreshRate()) best = mode;
        }

        float refreshRate = best.getRefreshRate();
        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        boolean changed = false;
        if (attributes.preferredDisplayModeId != best.getModeId()) {
            attributes.preferredDisplayModeId = best.getModeId();
            changed = true;
        }
        if (Math.abs(attributes.preferredRefreshRate - refreshRate) > 0.1f) {
            attributes.preferredRefreshRate = refreshRate;
            changed = true;
        }
        if (changed) getWindow().setAttributes(attributes);
    }

    private void installHaptics(View view, int kind) { installHaptics(view, () -> kind); }

    private void installHaptics(View view, java.util.function.IntSupplier kind) {
        final float[] down = new float[2];
        final long[] downTime = new long[1];
        final boolean[] moved = new boolean[1];
        view.setHapticFeedbackEnabled(true);
        view.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = event.getX(); down[1] = event.getY();
                    downTime[0] = event.getEventTime(); moved[0] = false; break;
                case MotionEvent.ACTION_MOVE:
                    if (Math.hypot(event.getX() - down[0], event.getY() - down[1])
                            > android.view.ViewConfiguration.get(this).getScaledTouchSlop()) moved[0] = true;
                    break;
                case MotionEvent.ACTION_UP:
                    if (!moved[0] && v.isEnabled() && event.getX() >= 0 && event.getX() < v.getWidth()
                            && event.getY() >= 0 && event.getY() < v.getHeight()
                            && event.getEventTime() - downTime[0] < android.view.ViewConfiguration.getLongPressTimeout())
                        performHaptic(v, kind.getAsInt());
                    break;
                case MotionEvent.ACTION_CANCEL: moved[0] = true; break;
            }
            return false;
        });
    }

    private void performHaptic(View view, int kind) {
        int feedback;
        switch (kind) {
            case HAPTIC_TAP:
                feedback = Build.VERSION.SDK_INT >= 30 ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.VIRTUAL_KEY; break;
            case HAPTIC_TOGGLE: feedback = HapticFeedbackConstants.CLOCK_TICK; break;
            case HAPTIC_ACTION: feedback = HapticFeedbackConstants.CONTEXT_CLICK; break;
            case HAPTIC_CONFIRM:
                feedback = Build.VERSION.SDK_INT >= 30 ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.VIRTUAL_KEY; break;
            case HAPTIC_DELETE:
                feedback = Build.VERSION.SDK_INT >= 30 ? HapticFeedbackConstants.REJECT : HapticFeedbackConstants.VIRTUAL_KEY; break;
            case HAPTIC_LONG_PRESS: feedback = HapticFeedbackConstants.LONG_PRESS; break;
            default: feedback = HapticFeedbackConstants.VIRTUAL_KEY; break;
        }
        view.performHapticFeedback(feedback);
    }

    private List<Integer> oneBasedSamples(List<Integer> zeroBased) {
        ArrayList<Integer> result = new ArrayList<>();
        for (int sample : zeroBased) result.add(sample + 1);
        return result;
    }

    private void showLoopEditor() {
        if (!drumPage || !editable()) return;
        String remembered = getPreferences(MODE_PRIVATE).getString("loop_editor_format", "JSON");
        LoopFormatCodec.Format initial = "TEXT".equalsIgnoreCase(remembered) ? LoopFormatCodec.Format.TEXT : LoopFormatCodec.Format.JSON;
        ArrayList<LoopFormatCodec.Command> commands = commandsFor(cards);

        LinearLayout content = column();
        content.setPadding(dp(12), 0, dp(12), dp(8));
        EditText input = new EditText(this);
        input.setTypeface(Typeface.MONOSPACE); input.setTextSize(12); input.setTextColor(FG);
        input.setMinLines(8); input.setMaxLines(18); input.setGravity(Gravity.TOP | Gravity.START);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setHorizontallyScrolling(false);
        input.setText(initial == LoopFormatCodec.Format.JSON ? LoopFormatCodec.toJson(commands) : LoopFormatCodec.toText(commands));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true); scroll.addView(input, new ScrollView.LayoutParams(-1, -2));
        content.addView(scroll, lp(-1, compact() ? 240 : 300));

        LinearLayout actions = row();
        Button convert = button("转换", false), copy = button("复制", false), paste = button("粘贴", false), confirm = button("确认", false);
        actions.addView(convert, lp(0, 48, 1)); actions.addView(copy, lp(0, 48, 1));
        actions.addView(paste, lp(0, 48, 1)); actions.addView(confirm, lp(0, 48, 1));
        content.addView(actions, lp(-1, 48));

        AlertDialog dialog = FocusDialog.editor(this, "编辑Loop", content);
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        convert.setOnClickListener(v -> {
            try {
                input.setText(LoopFormatCodec.convert(input.getText().toString()));
                input.setSelection(0); input.setError(null); scroll.scrollTo(0, 0);
            } catch (IllegalArgumentException error) { input.setError(error.getMessage()); AppMessages.error(this, error.getMessage()); }
        });
        copy.setOnClickListener(v -> {
            if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("ezBPM Loop", input.getText().toString()));
        });
        paste.setOnClickListener(v -> {
            if (clipboard == null || clipboard.getPrimaryClip() == null || clipboard.getPrimaryClip().getItemCount() == 0) return;
            CharSequence pasted = clipboard.getPrimaryClip().getItemAt(0).coerceToText(this);
            input.setText(pasted == null ? "" : pasted); input.setSelection(0); input.setError(null); scroll.scrollTo(0, 0);
        });
        confirm.setOnClickListener(v -> {
            try {
                LoopFormatCodec.Parsed parsed = LoopFormatCodec.parse(input.getText().toString());
                ArrayList<CardItem> staged = new ArrayList<>(parsed.commands.size());
                long stagedNextId = nextId;
                for (LoopFormatCodec.Command command : parsed.commands) {
                    if (command.play) {
                        for (int sample : command.samples) {
                            if (sample > samples.length) throw new IllegalArgumentException("Sample" + sample + "不存在");
                        }
                    }
                    CardItem item = new CardItem(stagedNextId++, command.play);
                    if (command.set) {
                        item.set = true; item.name = command.name; item.value = command.value;
                        item.slide = command.hasRange();
                        if (item.slide) { item.min=command.min; item.max=command.max; item.step=command.step; }
                    } else if (command.play) {
                        item.samples.clear();
                        for (int sample : command.samples) item.samples.add(sample - 1);
                        item.block = command.block; item.vibration = command.vibration;
                    }
                    else {
                        item.value = command.value; item.unit = command.unit.equals("bpm") ? "BPM" : "ms";
                        item.numerator = command.numerator; item.denominator = command.denominator;
                    }
                    staged.add(item);
                }
                boolean unchanged = cards.size() == staged.size();
                for (int i = 0; unchanged && i < cards.size(); i++)
                    unchanged = LoopSnapshot.Card.capture(cards.get(i)).sameContent(LoopSnapshot.Card.capture(staged.get(i)));
                if (unchanged) {
                    getPreferences(MODE_PRIVATE).edit().putString("loop_editor_format", parsed.format.name()).apply();
                    dialog.dismiss(); return;
                }
                CardItem lastPlay = null, lastWait = null;
                for (CardItem item : staged) {
                    if (item.set) continue;
                    if (item.play) lastPlay = item;
                    else lastWait = item;
                }
                cards.clear(); cards.addAll(staged); nextId = stagedNextId;
                if (lastPlay != null) rememberCard(lastPlay);
                if (lastWait != null) rememberCard(lastWait);
                selectedCardIds.clear(); multiSelectMode = false;
                getPreferences(MODE_PRIVATE).edit().putString("loop_editor_format", parsed.format.name()).apply();
                updateFab();
                if (adapter != null) adapter.notifyDataSetChanged();
                onProjectEdited(); saveProjectNow(); dialog.dismiss();
            } catch (IllegalArgumentException error) { input.setError(error.getMessage()); AppMessages.error(this, error.getMessage()); }
        });
        installHaptics(convert, HAPTIC_ACTION); installHaptics(copy, HAPTIC_ACTION);
        installHaptics(paste, HAPTIC_ACTION); installHaptics(confirm, HAPTIC_CONFIRM);
        dialog.show();
        int titleId = getResources().getIdentifier("alertTitle", "id", "android");
        if (titleId != 0) {
            TextView title = dialog.getWindow() == null ? null : dialog.getWindow().getDecorView().findViewById(titleId);
            if (title != null) { title.setTextSize(20); title.setTextColor(FG); }
        }
        input.clearFocus(); content.requestFocus();
        if (dialog.getWindow() != null) dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
    }
}

