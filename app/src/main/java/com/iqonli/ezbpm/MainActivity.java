package com.iqonli.ezbpm;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;

/** UI prototype only. No tempo estimator, decoder, audio renderer or playback clock. */
public class MainActivity extends Activity {
    private static final int BG = 0xFFF9F9F9, WHITE = Color.WHITE;
    private static final int FG = 0xFF333333, MUTED = 0xFF777777;
    private static final int BLUE = 0xFF1976D2, ACCENT = 0xFF2196F3;
    private static final int LINE = 0xFFE7E7E7;
    private final ArrayList<CardItem> cards = new ArrayList<>();
    private final String[] samples = {"Kick", "Snare", "Closed hat", "Open hat", "Clap", "Rim", "Tom", "Shaker"};
    private long nextId = 1;
    private boolean drumPage, swing, locked, playing;
    private int importing = -1, taps;
    private Double stableBpm;
    private FrameLayout pageHost;
    private LinearLayout root;
    private TextView[] tabs = new TextView[2];
    private View[] indicators = new View[2];
    private TextView tapValue, tapHint, sequenceSummary, playbackStatus;
    private BeatMarks beatMarks;
    private RecyclerView list;
    private CardAdapter adapter;
    private ItemTouchHelper touchHelper;
    private Button renderButton, playButton;
    private final Button[] sampleButtons = new Button[8];
    private ImageButton addButton;

    private static class CardItem {
        long id;
        boolean play;
        int sample = 0;
        boolean block;
        String unit = "BPM", value = "110.12", numerator = "1", denominator = "1";
        CardItem(long id, boolean play) { this.id = id; this.play = play; }
        Bundle save() {
            Bundle b = new Bundle();
            b.putLong("id", id); b.putBoolean("play", play); b.putInt("sample", sample);
            b.putBoolean("block", block); b.putString("unit", unit); b.putString("value", value);
            b.putString("n", numerator); b.putString("d", denominator); return b;
        }
        static CardItem restore(Bundle b) {
            CardItem c = new CardItem(b.getLong("id"), b.getBoolean("play"));
            c.sample = b.getInt("sample"); c.block = b.getBoolean("block");
            c.unit = b.getString("unit", "BPM"); c.value = b.getString("value", "110.12");
            c.numerator = b.getString("n", "1"); c.denominator = b.getString("d", "1"); return c;
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state == null) {
            cards.add(new CardItem(nextId++, true));
            CardItem wait = new CardItem(nextId++, false); wait.denominator = "3"; cards.add(wait);
            CardItem second = new CardItem(nextId++, true); second.sample = 2; cards.add(second);
            CardItem rest = new CardItem(nextId++, false); rest.numerator = "2"; rest.denominator = "3"; cards.add(rest);
        } else {
            drumPage = state.getBoolean("drum"); swing = state.getBoolean("swing");
            locked = state.getBoolean("locked"); playing = state.getBoolean("playing"); taps = state.getInt("taps");
            importing = state.getInt("importing", -1); nextId = state.getLong("nextId");
            if (state.containsKey("bpm")) stableBpm = state.getDouble("bpm");
            String[] savedSamples = state.getStringArray("samples");
            if (savedSamples != null) System.arraycopy(savedSamples, 0, samples, 0, 8);
            ArrayList<Bundle> saved = state.getParcelableArrayList("cards");
            if (saved != null) for (Bundle b : saved) cards.add(CardItem.restore(b));
        }
        getWindow().setStatusBarColor(BLUE);
        getWindow().setNavigationBarColor(BLUE);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        buildScreen();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("drum", drumPage); out.putBoolean("swing", swing); out.putBoolean("locked", locked);
        out.putBoolean("playing", playing); out.putInt("taps", taps); out.putLong("nextId", nextId);
        out.putInt("importing", importing); out.putStringArray("samples", samples);
        if (stableBpm != null) out.putDouble("bpm", stableBpm);
        ArrayList<Bundle> saved = new ArrayList<>(); for (CardItem c : cards) saved.add(c.save());
        out.putParcelableArrayList("cards", saved);
    }

    private boolean compact() { return getResources().getConfiguration().screenHeightDp < 480; }

    private void buildScreen() {
        root = column(); root.setBackgroundColor(BG); root.setFocusableInTouchMode(true);
        int barHeight = compact() ? 48 : 56;
        LinearLayout bar = row(); bar.setPadding(dp(20), 0, dp(12), 0); bar.setBackgroundColor(0xFFFAFAFA);
        bar.addView(label("ezBPM", 21, FG), lp(0, barHeight, 1));
        TextView demo = label("UI DEMO", 11, MUTED); demo.setLetterSpacing(.12f);
        bar.addView(demo, lp(-2, barHeight));
        root.addView(bar, lp(-1, barHeight));
        LinearLayout tabBar = row(); tabBar.setBackgroundColor(WHITE); tabBar.setElevation(dp(2));
        for (int i = 0; i < 2; i++) {
            final int index = i;
            LinearLayout cell = column(); cell.setBackgroundResource(selectable());
            tabs[i] = label(i == 0 ? "点击测速" : "鼓机", 19, MUTED);
            tabs[i].setGravity(Gravity.CENTER); tabs[i].setTypeface(Typeface.create("sans-serif-medium", 0));
            cell.addView(tabs[i], lp(-1, 0, 1));
            indicators[i] = new View(this); cell.addView(indicators[i], lp(-1, 3));
            cell.setOnClickListener(v -> { if (drumPage != (index == 1)) { clearInput(); drumPage = index == 1; renderPage(); } });
            tabBar.addView(cell, lp(0, barHeight, 1));
        }
        root.addView(tabBar, lp(-1, barHeight));
        pageHost = new FrameLayout(this); root.addView(pageHost, lp(-1, 0, 1));
        setContentView(root); root.requestFocus(); renderPage();
    }

    private void renderPage() {
        pageHost.removeAllViews(); tapValue = null; beatMarks = null;
        for (int i = 0; i < 2; i++) {
            boolean active = drumPage == (i == 1);
            tabs[i].setTextColor(active ? BLUE : MUTED);
            indicators[i].setBackgroundColor(active ? ACCENT : Color.TRANSPARENT);
        }
        if (drumPage) buildDrum(); else buildTap();
    }

    private void buildTap() {
        FrameLayout tapSurface = new FrameLayout(this);
        tapSurface.setBackground(new RippleDrawable(ColorStateList.valueOf(0x182196F3), null, shape(WHITE, 0)));
        tapSurface.setContentDescription("点击测速区域");
        pageHost.addView(tapSurface, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout center = column(); center.setGravity(Gravity.CENTER);
        TextView caption = label("BPM", 14, MUTED); caption.setLetterSpacing(.18f); caption.setGravity(Gravity.CENTER);
        center.addView(caption, lp(-1, compact() ? 24 : 32));
        tapValue = label(stableBpm == null ? "TAP" : format(stableBpm), 88, FG);
        tapValue.setTypeface(Typeface.create("sans-serif-light", 0)); tapValue.setGravity(Gravity.CENTER);
        tapValue.setAutoSizeTextTypeUniformWithConfiguration(32, 88, 1, TypedValue.COMPLEX_UNIT_SP);
        center.addView(tapValue, lp(-1, compact() ? 80 : 116));
        beatMarks = new BeatMarks(this); center.addView(beatMarks, lp(192, compact() ? 0 : 36));
        tapHint = label("跟随节奏，点击任意空白处", 14, MUTED); tapHint.setGravity(Gravity.CENTER);
        center.addView(tapHint, lp(-1, compact() ? 24 : 40));
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-1, -1);
        cp.setMargins(dp(24), 0, dp(24), dp(compact() ? 88 : 132)); tapSurface.addView(center, cp);
        tapSurface.setOnClickListener(v -> {
            taps++; beatMarks.invalidate();
            tapHint.setText("已点击 " + taps + " 次 · 测速算法待接入");
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        });

        LinearLayout dock = column(); dock.setPadding(dp(12), dp(8), dp(12), dp(8));
        dock.setBackground(shape(WHITE, 4)); dock.setElevation(dp(4));
        LinearLayout first = row();
        Button mode = button(swing ? "Swing" : "Normal", false); swap(mode);
        first.addView(mode, lp(0, 48, 1));
        Button reset = textButton("重置"); first.addView(reset, lp(80, 48)); dock.addView(first);
        mode.setOnClickListener(v -> { swing = !swing; mode.setText(swing ? "Swing" : "Normal"); swap(mode); });
        reset.setOnClickListener(v -> { taps = 0; setTapResult(null); tapHint.setText("跟随节奏，点击任意空白处"); beatMarks.invalidate(); });
        LinearLayout scale = row();
        Button half = textButton("× 0.5"), twice = textButton("× 2");
        if (compact()) { first.addView(half, lp(0, 48, 1)); first.addView(twice, lp(0, 48, 1)); }
        else { scale.addView(half, lp(0, 48, 1)); scale.addView(twice, lp(0, 48, 1)); dock.addView(scale); }
        half.setOnClickListener(v -> { if (stableBpm != null) setTapResult(stableBpm * .5); });
        twice.setOnClickListener(v -> { if (stableBpm != null) setTapResult(stableBpm * 2); });
        FrameLayout.LayoutParams d = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        d.setMargins(dp(20), 0, dp(20), dp(20)); tapSurface.addView(dock, d);
    }

    public void setTapResult(Double bpm) {
        stableBpm = bpm != null && Double.isFinite(bpm) && bpm > 0 ? bpm : null;
        if (tapValue != null) tapValue.setText(stableBpm == null ? "TAP" : format(stableBpm));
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
        strip.setBackgroundColor(WHITE); body.addView(strip);
        LinearLayout bank = column(); bank.setPadding(dp(12), dp(10), dp(12), dp(8)); bank.setBackgroundColor(WHITE);
        TextView bankTitle = label("音色", 13, MUTED); bankTitle.setPadding(dp(4), 0, 0, 0);
        bank.addView(bankTitle, lp(-1, 24));
        LinearLayout sampleRow = row();
        for (int i = 0; i < 8; i++) {
            final int sample = i;
            Button b = button(String.valueOf(i + 1), false); sampleButtons[i] = b; b.setTextSize(17); b.setPadding(0, 0, 0, 0);
            b.setContentDescription("音色 " + (i + 1) + "，" + samples[i] + "，点击加载音频");
            sampleRow.addView(b, lp(0, 48, 1)); b.setOnClickListener(v -> { if (editable()) chooseSampleFile(sample); });
        }
        bank.addView(sampleRow); strip.addView(bank, compact() ? lp(0, -2, 1) : lp(-1, -2));
        if (!compact()) divider(strip);

        LinearLayout transport = column(); transport.setPadding(dp(12), dp(8), dp(12), dp(10)); transport.setBackgroundColor(WHITE);
        LinearLayout controls = row();
        renderButton = button(locked ? "锁定" : "热渲染", false); swap(renderButton);
        controls.addView(renderButton, lp(0, 48, 1));
        playButton = button(playing ? "暂停" : "Play loop", true); playIcon(playButton);
        controls.addView(playButton, lp(0, 48, 1)); transport.addView(controls);
        playbackStatus = label("", 12, MUTED); playbackStatus.setPadding(dp(4), dp(2), 0, 0);
        transport.addView(playbackStatus, lp(-1, 26)); strip.addView(transport, compact() ? lp(0, -2, 1) : lp(-1, -2));
        renderButton.setOnClickListener(v -> {
            if (playing) return;
            locked = !locked; renderButton.setText(locked ? "锁定" : "热渲染"); swap(renderButton); updatePlayback();
        });
        playButton.setOnClickListener(v -> { clearInput(); playing = !playing; updatePlayback(); adapter.notifyDataSetChanged(); });

        LinearLayout listHeader = row(); listHeader.setPadding(dp(20), dp(8), dp(20), 0);
        sequenceSummary = label("", 13, MUTED); listHeader.addView(sequenceSummary, lp(0, 34, 1));
        TextView gestureHint = label("拖动排序 · 左右滑动删除", 11, MUTED); listHeader.addView(gestureHint, lp(-2, 34));
        body.addView(listHeader);
        FrameLayout editor = new FrameLayout(this); body.addView(editor, lp(-1, 0, 1));
        list = new RecyclerView(this); list.setLayoutManager(new LinearLayoutManager(this));
        list.setClipToPadding(false); list.setPadding(dp(16), dp(4), dp(16), dp(88));
        adapter = new CardAdapter(); list.setAdapter(adapter);
        editor.addView(list, new FrameLayout.LayoutParams(-1, -1));
        touchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) {
            @Override public boolean isLongPressDragEnabled() { return false; }
            @Override public boolean isItemViewSwipeEnabled() { return editable(); }
            @Override public int getMovementFlags(RecyclerView r, RecyclerView.ViewHolder h) {
                return editable() ? super.getMovementFlags(r, h) : 0;
            }
            @Override public boolean onMove(RecyclerView r, RecyclerView.ViewHolder source, RecyclerView.ViewHolder target) {
                if (!editable()) return false;
                int a = source.getBindingAdapterPosition(), b = target.getBindingAdapterPosition();
                if (a < 0 || b < 0) return false;
                // Adjacent swaps keep the model and RecyclerView's move notification identical.
                for (int i = a; i != b; i += a < b ? 1 : -1) Collections.swap(cards, i, i + (a < b ? 1 : -1));
                adapter.notifyItemMoved(a, b); return true;
            }
            @Override public void onSwiped(RecyclerView.ViewHolder h, int direction) {
                int p = h.getBindingAdapterPosition(); if (p < 0) return;
                if (!editable()) { adapter.notifyItemChanged(p); return; }
                cards.remove(p); adapter.notifyItemRemoved(p); updateSummary();
            }
            @Override public void onSelectedChanged(RecyclerView.ViewHolder h, int state) {
                if (h != null && state != ItemTouchHelper.ACTION_STATE_IDLE) { clearInput(); h.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); }
                super.onSelectedChanged(h, state);
            }
        });
        touchHelper.attachToRecyclerView(list);
        addButton = new ImageButton(this); addButton.setImageResource(R.drawable.ic_add);
        addButton.setImageTintList(ColorStateList.valueOf(WHITE)); addButton.setContentDescription("在底部添加卡片");
        GradientDrawable circle = shape(ACCENT, 28);
        addButton.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), circle, null));
        addButton.setElevation(dp(6)); addButton.setOnClickListener(v -> showAdd());
        FrameLayout.LayoutParams fab = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM | Gravity.END);
        fab.setMargins(0, 0, dp(20), dp(20)); editor.addView(addButton, fab);
        updateSummary(); updatePlayback();
    }

    private boolean editable() { return !(locked && playing); }
    private void updatePlayback() {
        playButton.setText(playing ? "暂停" : "Play loop"); playIcon(playButton);
        renderButton.setEnabled(!playing);
        for (Button sample : sampleButtons) sample.setEnabled(editable());
        addButton.setEnabled(editable()); addButton.setAlpha(editable() ? 1f : .4f);
        playbackStatus.setText(playing ? (locked ? "播放状态演示 · 暂停后可编辑" : "播放状态演示 · 可随时编辑") : "交互演示 · 不输出声音");
    }
    private void updateSummary() { if (sequenceSummary != null) sequenceSummary.setText("卡片序列  /  " + cards.size()); }

    private class CardHolder extends RecyclerView.ViewHolder {
        final LinearLayout content;
        CardHolder(LinearLayout view) { super(view); content = view; }
    }
    private class CardAdapter extends RecyclerView.Adapter<CardHolder> {
        CardAdapter() { setHasStableIds(true); }
        @Override public long getItemId(int p) { return cards.get(p).id; }
        @Override public int getItemCount() { return cards.size(); }
        @Override public CardHolder onCreateViewHolder(ViewGroup parent, int type) {
            LinearLayout card = column(); card.setPadding(dp(12), dp(4), dp(12), dp(8));
            card.setBackground(shape(WHITE, 4)); card.setElevation(dp(1));
            RecyclerView.LayoutParams p = new RecyclerView.LayoutParams(-1, -2); p.bottomMargin = dp(10);
            card.setLayoutParams(p); return new CardHolder(card);
        }
        @Override public void onBindViewHolder(CardHolder h, int p) {
            h.content.removeAllViews(); CardItem item = cards.get(p);
            LinearLayout header = row();
            LinearLayout dragZone = row();
            ImageButton grip = new ImageButton(MainActivity.this); grip.setImageResource(R.drawable.ic_drag);
            grip.setImageTintList(ColorStateList.valueOf(MUTED)); grip.setBackgroundColor(Color.TRANSPARENT);
            grip.setClickable(false); grip.setFocusable(false); grip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            dragZone.addView(grip, lp(28, 48));
            TextView type = label(item.play ? "PLAY" : "WAIT", 15, item.play ? BLUE : FG);
            type.setTypeface(Typeface.create("sans-serif-medium", 0)); type.setLetterSpacing(.06f);
            dragZone.addView(type, lp(0, 48, 1)); header.addView(dragZone, lp(0, 48, 1));
            dragZone.setContentDescription((item.play ? "PLAY" : "WAIT") + "，拖动排序或左右滑动删除");
            final float[] down = new float[2];
            dragZone.setOnTouchListener((v, e) -> {
                if (!editable()) return false;
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    down[0] = e.getRawX(); down[1] = e.getRawY();
                    list.requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    float dx = e.getRawX() - down[0], dy = e.getRawY() - down[1];
                    int slop = android.view.ViewConfiguration.get(MainActivity.this).getScaledTouchSlop();
                    if (Math.max(Math.abs(dx), Math.abs(dy)) > slop) {
                        clearInput();
                        list.requestDisallowInterceptTouchEvent(false);
                        if (Math.abs(dx) > Math.abs(dy)) touchHelper.startSwipe(h);
                        else touchHelper.startDrag(h);
                    }
                    return true;
                }
                if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    list.requestDisallowInterceptTouchEvent(false);
                    if (e.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
                    return true;
                }
                return false;
            });
            // Accessibility services can reorder/delete without touch gestures.
            dragZone.setOnClickListener(v -> cardActions(h));
            dragZone.setOnLongClickListener(v -> { cardActions(h); return true; });
            if (item.play) {
                Button mode = textButton(item.block ? "BLOCK" : "AWAIT"); swap(mode);
                header.addView(mode, lp(116, 48));
                mode.setOnClickListener(v -> { if (!editable()) return; item.block = !item.block; mode.setText(item.block ? "BLOCK" : "AWAIT"); swap(mode); });
            }
            h.content.addView(header);
            divider(h.content);
            if (item.play) buildPlay(h.content, item); else buildWait(h.content, item);
            enableTree(h.content, editable());
            h.content.setAlpha(editable() ? 1f : .55f);
        }
    }

    private void buildPlay(LinearLayout card, CardItem item) {
        LinearLayout r = row();
        TextView caption = label("音色", 13, MUTED); r.addView(caption, lp(44, 52));
        Button select = textButton((item.sample + 1) + "   " + samples[item.sample]);
        select.setGravity(Gravity.START | Gravity.CENTER_VERTICAL); select.setSingleLine(true); select.setEllipsize(TextUtils.TruncateAt.END);
        r.addView(select, lp(0, 52, 1)); card.addView(r);
        select.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, icon(R.drawable.ic_expand, BLUE), null);
        select.setOnClickListener(v -> {
            PopupMenu menu = new PopupMenu(this, select);
            for (int i = 0; i < 8; i++) menu.getMenu().add(0, i, i, (i + 1) + "  " + samples[i]);
            menu.setOnMenuItemClickListener(choice -> {
                if (!editable()) return true;
                item.sample = choice.getItemId(); select.setText((item.sample + 1) + "   " + samples[item.sample]); return true;
            }); menu.show();
        });
    }

    private void buildWait(LinearLayout card, CardItem item) {
        LinearLayout r = row(); r.setPadding(0, dp(4), 0, 0);
        EditText value = input(item.value, "速度或毫秒值"); value.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        r.addView(value, lp(0, 48, 1.35f));
        Button unit = textButton(item.unit); unit.setPadding(dp(4), 0, dp(4), 0); swap(unit);
        r.addView(unit, lp(82, 48));
        TextView multiply = label("×", 15, MUTED); multiply.setGravity(Gravity.CENTER); r.addView(multiply, lp(24, 48));
        EditText numerator = input(item.numerator, "分子"), denominator = input(item.denominator, "分母");
        r.addView(numerator, lp(0, 48, .8f));
        TextView slash = label("/", 18, MUTED); slash.setGravity(Gravity.CENTER); r.addView(slash, lp(18, 48));
        r.addView(denominator, lp(0, 48, .8f)); card.addView(r);
        TextView result = label("", 13, MUTED); result.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        card.addView(result, lp(-1, 30)); waitResult(item, result);
        watch(value, s -> { item.value = s; waitResult(item, result); });
        watch(numerator, s -> { item.numerator = s; waitResult(item, result); });
        watch(denominator, s -> { item.denominator = s; waitResult(item, result); });
        unit.setOnClickListener(v -> { if (!editable()) return; item.unit = item.unit.equals("BPM") ? "ms" : "BPM"; unit.setText(item.unit); swap(unit); waitResult(item, result); });
    }

    private void waitResult(CardItem item, TextView output) {
        double v = number(item.value), n = number(item.numerator), d = number(item.denominator);
        double ms = (item.unit.equals("BPM") ? 60000 / v : v) * n / d;
        output.setText(v > 0 && n >= 0 && d > 0 && Double.isFinite(ms) ? "= " + format(ms) + " ms" : "= — ms");
    }
    private double number(String s) { try { return Double.parseDouble(s); } catch (Exception e) { return Double.NaN; } }
    private String format(double d) { return String.format(Locale.US, "%.2f", d); }
    private void enableTree(View v, boolean enabled) {
        v.setEnabled(enabled);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) enableTree(((ViewGroup) v).getChildAt(i), enabled);
    }
    private void cardActions(CardHolder h) {
        int p = h.getBindingAdapterPosition(); if (p < 0 || !editable()) return;
        new AlertDialog.Builder(this).setTitle(cards.get(p).play ? "PLAY" : "WAIT")
                .setItems(new String[]{"上移", "下移", "删除"}, (d, action) -> {
                    int current = h.getBindingAdapterPosition(); if (current < 0 || !editable()) return;
                    if (action == 2) { cards.remove(current); adapter.notifyItemRemoved(current); updateSummary(); }
                    else { int target = current + (action == 0 ? -1 : 1); if (target >= 0 && target < cards.size()) { Collections.swap(cards, current, target); adapter.notifyItemMoved(current, target); } }
                }).show();
    }
    private void showAdd() {
        if (!editable()) return;
        new AlertDialog.Builder(this).setTitle("添加到序列末尾")
                .setItems(new String[]{"PLAY · 播放音色", "WAIT · 等待"}, (d, which) -> {
                    if (!editable()) return;
                    cards.add(new CardItem(nextId++, which == 0)); adapter.notifyItemInserted(cards.size() - 1);
                    updateSummary(); list.smoothScrollToPosition(cards.size() - 1);
                }).show();
    }
    private void chooseSampleFile(int sample) {
        importing = sample;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(intent, 100); }
        catch (android.content.ActivityNotFoundException e) {
            importing = -1;
            new AlertDialog.Builder(this).setMessage("系统没有可用的文件选择器").setPositiveButton("确定", null).show();
        }
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != 100) return;
        int sample = importing; importing = -1;
        if (result != RESULT_OK || data == null || data.getData() == null || sample < 0 || sample > 7) return;
        Uri uri = data.getData(); String name = uri.getLastPathSegment();
        try (Cursor cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
        } catch (RuntimeException ignored) { /* Providers may omit optional display-name metadata. */ }
        samples[sample] = name == null ? "音频 " + (sample + 1) : name;
        if (drumPage) renderPage();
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
        return b;
    }
    private Button textButton(String text) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle); b.setText(text); b.setAllCaps(false);
        b.setTextSize(14); b.setTextColor(BLUE); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setPadding(dp(8), 0, dp(8), 0); return b;
    }
    private void swap(Button b) {
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, icon(R.drawable.ic_swap_horiz, MUTED), null);
        b.setCompoundDrawablePadding(dp(4));
    }
    private void playIcon(Button b) {
        b.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(playing ? R.drawable.ic_pause : R.drawable.ic_play, WHITE), null, null, null);
        b.setCompoundDrawablePadding(dp(4));
    }
    private Drawable icon(int resource, int color) { Drawable d = getDrawable(resource).mutate(); d.setTint(color); return d; }
    private GradientDrawable shape(int color, int radius) { GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d; }
    private void divider(LinearLayout parent) { View line = new View(this); line.setBackgroundColor(LINE); parent.addView(line, lp(-1, 1)); }
    private int selectable() { TypedValue v = new TypedValue(); getTheme().resolveAttribute(android.R.attr.selectableItemBackground, v, true); return v.resourceId; }
    private EditText input(String value, String description) {
        EditText e = new EditText(this); e.setSingleLine(true); e.setText(value); e.setTextSize(16); e.setTextColor(FG);
        e.setGravity(Gravity.CENTER); e.setPadding(dp(3), 0, dp(3), 0); e.setSelectAllOnFocus(true);
        e.setContentDescription(description); e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setOnEditorActionListener((v, action, event) -> { if (action == EditorInfo.IME_ACTION_DONE) { clearInput(); return true; } return false; }); return e;
    }
    private interface Changed { void value(String s); }
    private void watch(EditText e, Changed changed) {
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { changed.value(s.toString()); }
            @Override public void afterTextChanged(Editable s) {}
        });
    }
    private void clearInput() {
        View v = getCurrentFocus(); if (v == null) return;
        v.clearFocus(); root.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && getCurrentFocus() instanceof EditText) {
            Rect r = new Rect(); getCurrentFocus().getGlobalVisibleRect(r);
            if (!r.contains((int) e.getRawX(), (int) e.getRawY())) clearInput();
        }
        return super.dispatchTouchEvent(e);
    }
    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
}
