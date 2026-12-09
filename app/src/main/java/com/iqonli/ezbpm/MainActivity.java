package com.iqonli.ezbpm;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {
    // Material Design 2 light palette, following ezCD's native View implementation.
    private static final int BG = Color.rgb(250, 250, 250);
    private static final int SURFACE = Color.WHITE;
    private static final int SURFACE_ALT = Color.rgb(245, 245, 245);
    private static final int FG = Color.rgb(33, 33, 33);
    private static final int SECONDARY = Color.rgb(117, 117, 117);
    private static final int ACCENT = Color.rgb(33, 150, 243);
    private static final int ACCENT_DARK = Color.rgb(25, 118, 210);
    private static final int ACCENT_SOFT = Color.rgb(227, 242, 253);
    private static final int OUTLINE = Color.rgb(221, 221, 221);
    private static final int BPM_TEXT = Color.rgb(66, 66, 66);

    private LinearLayout pageHost;
    private LinearLayout cardList;
    private TextView tapValue;
    private TextView tapTab;
    private TextView drumTab;
    private View tapIndicator;
    private View drumIndicator;

    private boolean drumPage = false;
    private Double stableBpm = null;
    private String algorithm = "N";
    private long nextCardId = 1L;
    private final ArrayList<CardItem> cardItems = new ArrayList<>();

    private static final class CardItem {
        final long id;
        final String type;
        int selectedSample = 1;
        String playMode = "AWAIT";
        String waitUnit = "BPM";
        String waitValue = "110.12";
        String numerator = "1";
        String denominator = "1";

        CardItem(long id, String type) {
            this.id = id;
            this.type = type;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cardItems.add(new CardItem(nextCardId++, "PLAY"));
        cardItems.add(new CardItem(nextCardId++, "WAIT"));
        buildScreen();
    }

    private void buildScreen() {
        getWindow().setStatusBarColor(ACCENT_DARK);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        );

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        // Flat Material 2 app bar.
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setPadding(dp(16), 0, dp(8), 0);
        toolbar.setBackgroundColor(SURFACE);
        toolbar.setElevation(dp(4));

        TextView title = text("ezBPM", 20, FG, Typeface.BOLD);
        toolbar.addView(title, new LinearLayout.LayoutParams(0, dp(56), 1));

        TextView info = text("ⓘ", 22, SECONDARY, Typeface.NORMAL);
        info.setGravity(Gravity.CENTER);
        info.setBackground(selectableBackground());
        toolbar.addView(info, new LinearLayout.LayoutParams(dp(48), dp(48)));
        info.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("ezBPM")
                .setMessage("原生 Android 前端原型。测速算法与音频播放引擎尚未接入。")
                .setPositiveButton("知道了", null)
                .show());
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(56)));

        // Material 2 tabs use a text label and a thin active indicator.
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackgroundColor(SURFACE);
        tabs.setElevation(dp(1));

        LinearLayout tapCell = new LinearLayout(this);
        tapCell.setOrientation(LinearLayout.VERTICAL);
        tapTab = tab("点击测速");
        tapIndicator = new View(this);
        tapIndicator.setBackgroundColor(ACCENT);
        tapCell.addView(tapTab, new LinearLayout.LayoutParams(-1, dp(46)));
        tapCell.addView(tapIndicator, new LinearLayout.LayoutParams(-1, dp(2)));

        LinearLayout drumCell = new LinearLayout(this);
        drumCell.setOrientation(LinearLayout.VERTICAL);
        drumTab = tab("鼓机");
        drumIndicator = new View(this);
        drumIndicator.setBackgroundColor(ACCENT);
        drumCell.addView(drumTab, new LinearLayout.LayoutParams(-1, dp(46)));
        drumCell.addView(drumIndicator, new LinearLayout.LayoutParams(-1, dp(2)));

        tabs.addView(tapCell, new LinearLayout.LayoutParams(0, dp(48), 1));
        tabs.addView(drumCell, new LinearLayout.LayoutParams(0, dp(48), 1));
        tapTab.setOnClickListener(v -> {
            drumPage = false;
            renderPage();
        });
        drumTab.setOnClickListener(v -> {
            drumPage = true;
            renderPage();
        });
        root.addView(tabs, new LinearLayout.LayoutParams(-1, dp(48)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);

        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(shell);

        pageHost = new LinearLayout(this);
        pageHost.setOrientation(LinearLayout.VERTICAL);
        shell.addView(pageHost, new LinearLayout.LayoutParams(-1, -2));

        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        renderPage();
    }

    private void renderPage() {
        updateTabs();
        pageHost.removeAllViews();
        if (drumPage) {
            buildDrumPage();
        } else {
            buildTapPage();
        }
    }

    private void updateTabs() {
        styleTab(tapTab, !drumPage);
        styleTab(drumTab, drumPage);
        tapIndicator.setVisibility(drumPage ? View.INVISIBLE : View.VISIBLE);
        drumIndicator.setVisibility(drumPage ? View.VISIBLE : View.INVISIBLE);
    }

    private void buildTapPage() {
        FrameLayout tapTarget = new FrameLayout(this);
        tapTarget.setBackground(background(SURFACE, Color.TRANSPARENT, 4));
        tapTarget.setElevation(dp(2));
        tapTarget.setMinimumHeight(dp(360));
        tapTarget.setClickable(true);
        tapTarget.setFocusable(true);

        tapValue = text("TAP", 58, BPM_TEXT, Typeface.NORMAL);
        tapValue.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        tapValue.setGravity(Gravity.CENTER);
        tapTarget.addView(tapValue, new FrameLayout.LayoutParams(-1, -1));

        // TODO: Connect the real tap-tempo engine here.
        tapTarget.setOnClickListener(v -> onTapPressed());

        pageHost.addView(tapTarget, new LinearLayout.LayoutParams(-1, dp(360)));
        pageHost.addView(space(14));
        pageHost.addView(buildTapControls());
        setTapResult(stableBpm);
    }

    private void onTapPressed() {
        // Intentionally does not fabricate a BPM value before the timing engine exists.
    }

    /** UI callback: stable BPM displays a number; unstable input returns to TAP. */
    public void setTapResult(Double bpm) {
        if (bpm == null || !Double.isFinite(bpm) || bpm <= 0) {
            stableBpm = null;
        } else {
            stableBpm = bpm;
        }
        if (tapValue != null) {
            tapValue.setText(stableBpm == null
                    ? "TAP"
                    : String.format(Locale.US, "%.2f", stableBpm));
            tapValue.setTextColor(BPM_TEXT);
        }
    }

    private LinearLayout buildTapControls() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView half = action("×0.5", false);
        TextView twice = action("×2", false);
        TextView reset = action("Reset", false);

        row.addView(half, weighted(1, 48));
        row.addView(spaceHorizontal(6));
        row.addView(twice, weighted(1, 48));
        row.addView(spaceHorizontal(6));

        LinearLayout algorithmGroup = segmentGroup();
        TextView normal = compactOption("N", algorithm.equals("N"));
        TextView swing = compactOption("SW", algorithm.equals("SW"));
        algorithmGroup.addView(normal, new LinearLayout.LayoutParams(0, dp(40), 1));
        algorithmGroup.addView(swing, new LinearLayout.LayoutParams(0, dp(40), 1));
        normal.setOnClickListener(v -> {
            algorithm = "N";
            refreshAlgorithmOptions(normal, swing);
        });
        swing.setOnClickListener(v -> {
            algorithm = "SW";
            refreshAlgorithmOptions(normal, swing);
        });

        row.addView(algorithmGroup, new LinearLayout.LayoutParams(0, dp(48), 2));
        row.addView(spaceHorizontal(6));
        row.addView(reset, weighted(1, 48));

        half.setOnClickListener(v -> scaleBpm(0.5));
        twice.setOnClickListener(v -> scaleBpm(2.0));
        reset.setOnClickListener(v -> setTapResult(null));
        return row;
    }

    private void refreshAlgorithmOptions(TextView normal, TextView swing) {
        styleCompactOption(normal, algorithm.equals("N"));
        styleCompactOption(swing, algorithm.equals("SW"));
    }

    private void scaleBpm(double factor) {
        if (stableBpm != null) setTapResult(stableBpm * factor);
    }

    private void buildDrumPage() {
        cardList = new LinearLayout(this);
        cardList.setOrientation(LinearLayout.VERTICAL);
        pageHost.addView(cardList, new LinearLayout.LayoutParams(-1, -2));
        refreshCardViews();

        TextView addCard = action("+ 添加卡片", false);
        addCard.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        addCard.setTextColor(ACCENT_DARK);
        addCard.setBackground(rippleBackground(SURFACE, ACCENT, 2));
        pageHost.addView(addCard, new LinearLayout.LayoutParams(-1, dp(48)));
        addCard.setOnClickListener(v -> showAddCardDialog());
    }

    private void refreshCardViews() {
        if (cardList == null) return;
        cardList.removeAllViews();
        for (CardItem item : cardItems) {
            View card = "PLAY".equals(item.type) ? buildPlayCard(item) : buildWaitCard(item);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.bottomMargin = dp(12);
            cardList.addView(card, params);
        }
    }

    private void showAddCardDialog() {
        new AlertDialog.Builder(this)
                .setTitle("添加卡片")
                .setItems(new String[]{"PLAY", "WAIT"}, (dialog, which) -> {
                    cardItems.add(new CardItem(nextCardId++, which == 0 ? "PLAY" : "WAIT"));
                    refreshCardViews();
                })
                .show();
    }

    private View buildPlayCard(CardItem item) {
        LinearLayout playCard = card();
        playCard.setTag(item);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);

        header.addView(dragHandle(item, playCard), new LinearLayout.LayoutParams(dp(32), dp(44)));
        header.addView(text("PLAY", 17, FG, Typeface.BOLD),
                new LinearLayout.LayoutParams(0, dp(44), 1));

        LinearLayout modes = segmentGroup();
        TextView await = compactOption("AWAIT", item.playMode.equals("AWAIT"));
        TextView block = compactOption("BLOCK", item.playMode.equals("BLOCK"));
        modes.addView(await, new LinearLayout.LayoutParams(0, dp(38), 1));
        modes.addView(block, new LinearLayout.LayoutParams(0, dp(38), 1));
        await.setOnClickListener(v -> {
            item.playMode = "AWAIT";
            styleCompactOption(await, true);
            styleCompactOption(block, false);
        });
        block.setOnClickListener(v -> {
            item.playMode = "BLOCK";
            styleCompactOption(await, false);
            styleCompactOption(block, true);
        });
        header.addView(modes, new LinearLayout.LayoutParams(dp(150), dp(44)));
        playCard.addView(header);

        playCard.addView(space(10));
        ArrayList<TextView> sampleButtons = new ArrayList<>();
        for (int row = 0; row < 2; row++) {
            LinearLayout sampleRow = new LinearLayout(this);
            sampleRow.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 4; col++) {
                int sample = row * 4 + col + 1;
                TextView button = action(String.valueOf(sample), item.selectedSample == sample);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(44), 1);
                if (col > 0) params.leftMargin = dp(6);
                sampleRow.addView(button, params);
                sampleButtons.add(button);
                button.setOnClickListener(v -> {
                    item.selectedSample = sample;
                    for (int i = 0; i < sampleButtons.size(); i++) {
                        styleAction(sampleButtons.get(i), i + 1 == item.selectedSample);
                    }
                });
            }
            playCard.addView(sampleRow);
            if (row == 0) playCard.addView(space(6));
        }
        return playCard;
    }

    private View buildWaitCard(CardItem item) {
        LinearLayout waitCard = card();
        waitCard.setTag(item);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.addView(dragHandle(item, waitCard), new LinearLayout.LayoutParams(dp(32), dp(44)));
        header.addView(text("WAIT", 17, FG, Typeface.BOLD),
                new LinearLayout.LayoutParams(0, dp(44), 1));

        TextView remove = text("×", 24, SECONDARY, Typeface.NORMAL);
        remove.setGravity(Gravity.CENTER);
        remove.setBackground(selectableBackground());
        header.addView(remove, new LinearLayout.LayoutParams(dp(36), dp(44)));
        remove.setOnClickListener(v -> deleteCard(item));

        LinearLayout fraction = new LinearLayout(this);
        fraction.setOrientation(LinearLayout.VERTICAL);
        fraction.setGravity(Gravity.CENTER);
        EditText numerator = numberInput(item.numerator);
        EditText denominator = numberInput(item.denominator);
        numerator.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        denominator.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        numerator.setHint("1");
        denominator.setHint("1");
        fraction.addView(numerator, new LinearLayout.LayoutParams(dp(48), dp(27)));
        View divider = new View(this);
        divider.setBackgroundColor(SECONDARY);
        fraction.addView(divider, new LinearLayout.LayoutParams(dp(38), dp(1)));
        fraction.addView(denominator, new LinearLayout.LayoutParams(dp(48), dp(27)));
        header.addView(fraction, new LinearLayout.LayoutParams(dp(52), dp(58)));
        waitCard.addView(header);

        waitCard.addView(space(12));
        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout unitGroup = segmentGroup();
        TextView bpm = compactOption("BPM", item.waitUnit.equals("BPM"));
        TextView ms = compactOption("ms", item.waitUnit.equals("ms"));
        unitGroup.addView(bpm, new LinearLayout.LayoutParams(0, dp(40), 1));
        unitGroup.addView(ms, new LinearLayout.LayoutParams(0, dp(40), 1));
        bpm.setOnClickListener(v -> {
            item.waitUnit = "BPM";
            styleCompactOption(bpm, true);
            styleCompactOption(ms, false);
            updateWaitResult(item, calculated);
        });
        ms.setOnClickListener(v -> {
            item.waitUnit = "ms";
            styleCompactOption(bpm, false);
            styleCompactOption(ms, true);
            updateWaitResult(item, calculated);
        });
        inputRow.addView(unitGroup, new LinearLayout.LayoutParams(dp(108), dp(46)));

        EditText baseValue = numberInput(item.waitValue);
        baseValue.setHint(item.waitUnit.equals("BPM") ? "110.12" : "ms");
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(dp(82), dp(46));
        valueParams.leftMargin = dp(8);
        inputRow.addView(baseValue, valueParams);

        TextView calculated = text("= — ms", 14, SECONDARY, Typeface.NORMAL);
        calculated.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        calculated.setSingleLine(true);
        calculated.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        LinearLayout.LayoutParams resultParams = new LinearLayout.LayoutParams(0, dp(46), 1);
        resultParams.leftMargin = dp(6);
        inputRow.addView(calculated, resultParams);
        waitCard.addView(inputRow);

        addValueWatcher(numerator, value -> {
            item.numerator = value;
            updateWaitResult(item, calculated);
        });
        addValueWatcher(denominator, value -> {
            item.denominator = value;
            updateWaitResult(item, calculated);
        });
        addValueWatcher(baseValue, value -> {
            item.waitValue = value;
            updateWaitResult(item, calculated);
        });
        updateWaitResult(item, calculated);
        return waitCard;
    }

    private void updateWaitResult(CardItem item, TextView output) {
        double value = parseNumber(item.waitValue);
        double numerator = parseNumber(item.numerator);
        double denominator = parseNumber(item.denominator);
        if (!Double.isFinite(value) || !Double.isFinite(numerator)
                || !Double.isFinite(denominator) || value <= 0 || denominator == 0
                || numerator < 0) {
            output.setText("= — ms");
            return;
        }
        double baseMs = item.waitUnit.equals("BPM") ? 60000.0 / value : value;
        double duration = baseMs * numerator / denominator;
        if (!Double.isFinite(duration) || duration < 0) {
            output.setText("= — ms");
        } else {
            output.setText(String.format(Locale.US, "= %.2f ms", duration));
        }
    }

    private double parseNumber(String value) {
        try {
            return Double.parseDouble(value.trim().replace(',', '.'));
        } catch (Exception ignored) {
            return Double.NaN;
        }
    }

    private void addValueWatcher(EditText input, java.util.function.Consumer<String> consumer) {
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                consumer.accept(s.toString());
            }
            @Override public void afterTextChanged(Editable s) { }
        });
    }

    private void deleteCard(CardItem item) {
        int index = cardItems.indexOf(item);
        if (index < 0) return;
        cardItems.remove(index);
        if (cardList != null && index < cardList.getChildCount()) {
            cardList.removeViewAt(index);
        }
        Toast.makeText(this, "已删除卡片", Toast.LENGTH_SHORT).show();
    }

    private TextView dragHandle(CardItem item, View card) {
        TextView handle = text("≡", 24, SECONDARY, Typeface.NORMAL);
        handle.setGravity(Gravity.CENTER);
        handle.setContentDescription("上下拖动排序，向右滑动删除");
        final float[] down = new float[2];
        final boolean[] dragging = new boolean[1];
        final boolean[] removed = new boolean[1];

        handle.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = event.getRawX();
                    down[1] = event.getRawY();
                    dragging[0] = false;
                    removed[0] = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (removed[0]) return true;
                    float dx = event.getRawX() - down[0];
                    float dy = event.getRawY() - down[1];
                    if (dx > dp(76)) {
                        removed[0] = true;
                        deleteCard(item);
                        return true;
                    }
                    if (Math.abs(dy) > dp(8)) {
                        dragging[0] = true;
                        card.setElevation(dp(8));
                        card.setAlpha(0.94f);
                        reorderCard(card, event.getRawY());
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    card.setElevation(dp(2));
                    card.setAlpha(1f);
                    card.setTranslationX(0);
                    return true;
                default:
                    return true;
            }
        });
        return handle;
    }

    private void reorderCard(View card, float rawY) {
        if (cardList == null) return;
        int from = cardList.indexOfChild(card);
        if (from < 0) return;
        int target = from;
        int count = cardList.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = cardList.getChildAt(i);
            int[] location = new int[2];
            child.getLocationOnScreen(location);
            float center = location[1] + child.getHeight() / 2f;
            if (rawY > center) {
                target = i + 1;
            } else {
                target = i;
                break;
            }
        }
        target = Math.max(0, Math.min(count - 1, target));
        if (target == from) return;

        CardItem moving = cardItems.remove(from);
        cardItems.add(target, moving);
        ViewGroup.LayoutParams params = card.getLayoutParams();
        cardList.removeViewAt(from);
        cardList.addView(card, target, params);
    }

    private LinearLayout card() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(14), dp(10), dp(14), dp(14));
        layout.setBackground(background(SURFACE, OUTLINE, 4));
        layout.setElevation(dp(2));
        layout.setClipToOutline(true);
        return layout;
    }

    private LinearLayout segmentGroup() {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.HORIZONTAL);
        group.setPadding(dp(2), dp(2), dp(2), dp(2));
        group.setBackground(background(SURFACE_ALT, Color.TRANSPARENT, 2));
        return group;
    }

    private EditText numberInput(String value) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(value);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        input.setTextColor(FG);
        input.setGravity(Gravity.CENTER);
        input.setPadding(dp(2), 0, dp(2), 0);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setSelectAllOnFocus(true);
        input.setBackgroundTintList(ColorStateList.valueOf(ACCENT));
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        return input;
    }

    private TextView tab(String label) {
        TextView view = text(label, 14, SECONDARY, Typeface.BOLD);
        view.setGravity(Gravity.CENTER);
        view.setBackground(selectableBackground());
        return view;
    }

    private void styleTab(TextView view, boolean selected) {
        view.setTextColor(selected ? ACCENT_DARK : SECONDARY);
    }

    private TextView action(String label, boolean selected) {
        TextView view = text(label, 14, selected ? ACCENT_DARK : FG, Typeface.BOLD);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(6), 0, dp(6), 0);
        styleAction(view, selected);
        return view;
    }

    private void styleAction(TextView view, boolean selected) {
        view.setBackground(rippleBackground(
                selected ? ACCENT_SOFT : SURFACE,
                selected ? ACCENT : OUTLINE,
                2
        ));
        view.setTextColor(selected ? ACCENT_DARK : FG);
    }

    private TextView compactOption(String label, boolean selected) {
        TextView view = text(label, 12, selected ? ACCENT_DARK : SECONDARY, Typeface.BOLD);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(5), 0, dp(5), 0);
        styleCompactOption(view, selected);
        return view;
    }

    private void styleCompactOption(TextView view, boolean selected) {
        view.setBackground(rippleBackground(
                selected ? SURFACE : Color.TRANSPARENT,
                selected ? OUTLINE : Color.TRANSPARENT,
                2
        ));
        view.setTextColor(selected ? ACCENT_DARK : SECONDARY);
    }

    private TextView text(String value, float sizeSp, int color, int style) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        view.setTextColor(color);
        view.setTypeface(Typeface.create("sans-serif", style));
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private GradientDrawable background(int fill, int stroke, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(dp(radiusDp));
        if (stroke != Color.TRANSPARENT) drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private RippleDrawable rippleBackground(int fill, int stroke, int radiusDp) {
        return new RippleDrawable(
                ColorStateList.valueOf(Color.argb(32, 0, 0, 0)),
                background(fill, stroke, radiusDp),
                null
        );
    }

    private Drawable selectableBackground() {
        TypedValue value = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, value, true)) {
            return getDrawable(value.resourceId);
        }
        return background(Color.TRANSPARENT, Color.TRANSPARENT, 0);
    }

    private LinearLayout.LayoutParams weighted(float weight, int heightDp) {
        return new LinearLayout.LayoutParams(0, dp(heightDp), weight);
    }

    private View space(int heightDp) {
        View view = new View(this);
        view.setLayoutParams(new LinearLayout.LayoutParams(1, dp(heightDp)));
        return view;
    }

    private View spaceHorizontal(int widthDp) {
        View view = new View(this);
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(widthDp), 1));
        return view;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
