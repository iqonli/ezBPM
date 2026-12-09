package com.iqonli.ezbpm;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

public class MainActivity extends Activity {
    private static final int BG = Color.rgb(244, 247, 251);
    private static final int SURFACE = Color.WHITE;
    private static final int SURFACE_ALT = Color.rgb(234, 240, 246);
    private static final int FG = Color.rgb(12, 24, 48);
    private static final int SECONDARY = Color.rgb(96, 112, 137);
    private static final int ACCENT = Color.rgb(19, 190, 185);
    private static final int ACCENT_TEXT = Color.rgb(11, 107, 104);
    private static final int ACCENT_SOFT = Color.rgb(221, 247, 245);
    private static final int OUTLINE = Color.rgb(216, 225, 236);

    private LinearLayout pageHost;
    private TextView tapValue;
    private TextView tapTab;
    private TextView drumTab;

    private boolean drumPage = false;
    private Double stableBpm = null;
    private String algorithm = "N";
    private String playMode = "AWAIT";
    private String waitUnit = "BPM";
    private int selectedSample = 1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                        | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        );
        buildScreen();
    }

    private void buildScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);

        LinearLayout shell = new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(dp(18), dp(12), dp(18), dp(24));
        scroll.addView(shell);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);

        TextView title = text("ezBPM", 23, FG, Typeface.BOLD);
        toolbar.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1));

        TextView info = text("ⓘ", 23, SECONDARY, Typeface.NORMAL);
        info.setGravity(Gravity.CENTER);
        info.setBackground(background(SURFACE, OUTLINE, 24));
        toolbar.addView(info, new LinearLayout.LayoutParams(dp(44), dp(44)));
        info.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("ezBPM")
                .setMessage("前端 UI 原型。测速算法与音频播放引擎尚未接入。")
                .setPositiveButton("知道了", null)
                .show());

        shell.addView(toolbar);
        shell.addView(space(10));

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(4), dp(4), dp(4), dp(4));
        tabs.setBackground(background(SURFACE_ALT, Color.TRANSPARENT, 18));

        tapTab = tab("点击测速", false);
        drumTab = tab("鼓机", false);
        tabs.addView(tapTab, new LinearLayout.LayoutParams(0, dp(46), 1));
        tabs.addView(drumTab, new LinearLayout.LayoutParams(0, dp(46), 1));
        tapTab.setOnClickListener(v -> {
            drumPage = false;
            renderPage();
        });
        drumTab.setOnClickListener(v -> {
            drumPage = true;
            renderPage();
        });
        shell.addView(tabs);
        shell.addView(space(16));

        pageHost = new LinearLayout(this);
        pageHost.setOrientation(LinearLayout.VERTICAL);
        shell.addView(pageHost, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        setContentView(scroll);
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
    }

    private void buildTapPage() {
        FrameLayout tapTarget = new FrameLayout(this);
        tapTarget.setBackground(background(SURFACE, OUTLINE, 22));
        tapTarget.setMinimumHeight(dp(360));
        tapTarget.setClickable(true);
        tapTarget.setFocusable(true);

        tapValue = text("TAP", 58, FG, Typeface.create("sans-serif-light", Typeface.NORMAL).getStyle());
        tapValue.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        tapValue.setGravity(Gravity.CENTER);
        tapTarget.addView(tapValue, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        // TODO: 接入测速引擎。结果稳定时调用 setTapResult(bpm)，失稳时调用 setTapResult(null)。
        tapTarget.setOnClickListener(v -> onTapPressed());

        pageHost.addView(tapTarget, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(360)
        ));
        pageHost.addView(space(14));
        pageHost.addView(buildTapControls());
    }

    private void onTapPressed() {
        // 空壳阶段不伪造测速结果；后续在这里接入真实的点击时间序列。
    }

    /**
     * 测速模块的 UI 回调入口：
     * 传入稳定 BPM 时，TAP 区域直接显示数值；
     * 传入 null、非正数或非有限值时，恢复显示 TAP。
     */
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

        LinearLayout algorithmGroup = new LinearLayout(this);
        algorithmGroup.setOrientation(LinearLayout.HORIZONTAL);
        algorithmGroup.setPadding(dp(3), dp(3), dp(3), dp(3));
        algorithmGroup.setBackground(background(SURFACE_ALT, OUTLINE, 14));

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
        if (stableBpm != null) {
            setTapResult(stableBpm * factor);
        }
    }

    private void buildDrumPage() {
        LinearLayout playCard = card();
        LinearLayout playHeader = new LinearLayout(this);
        playHeader.setGravity(Gravity.CENTER_VERTICAL);
        playHeader.setOrientation(LinearLayout.HORIZONTAL);

        TextView playHandle = dragHandle();
        playHeader.addView(playHandle, new LinearLayout.LayoutParams(dp(28), dp(42)));
        playHeader.addView(text("PLAY", 18, FG, Typeface.BOLD),
                new LinearLayout.LayoutParams(0, dp(42), 1));

        LinearLayout playModes = segmentGroup();
        TextView await = compactOption("AWAIT", playMode.equals("AWAIT"));
        TextView block = compactOption("BLOCK", playMode.equals("BLOCK"));
        playModes.addView(await, new LinearLayout.LayoutParams(0, dp(38), 1));
        playModes.addView(block, new LinearLayout.LayoutParams(0, dp(38), 1));
        await.setOnClickListener(v -> {
            playMode = "AWAIT";
            styleCompactOption(await, true);
            styleCompactOption(block, false);
        });
        block.setOnClickListener(v -> {
            playMode = "BLOCK";
            styleCompactOption(await, false);
            styleCompactOption(block, true);
        });
        playHeader.addView(playModes, new LinearLayout.LayoutParams(dp(154), dp(44)));
        playCard.addView(playHeader);

        playCard.addView(space(12));
        for (int row = 0; row < 2; row++) {
            LinearLayout sampleRow = new LinearLayout(this);
            sampleRow.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 4; col++) {
                int sample = row * 4 + col + 1;
                TextView item = action(String.valueOf(sample), selectedSample == sample);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(44), 1);
                if (col > 0) params.leftMargin = dp(6);
                sampleRow.addView(item, params);
                item.setOnClickListener(v -> {
                    selectedSample = sample;
                    refreshSampleButtons(playCard);
                });
            }
            playCard.addView(sampleRow);
            if (row == 0) playCard.addView(space(7));
        }

        LinearLayout waitCard = card();
        LinearLayout waitHeader = new LinearLayout(this);
        waitHeader.setGravity(Gravity.CENTER_VERTICAL);
        waitHeader.setOrientation(LinearLayout.HORIZONTAL);
        waitHeader.addView(dragHandle(), new LinearLayout.LayoutParams(dp(28), dp(42)));
        waitHeader.addView(text("WAIT", 18, FG, Typeface.BOLD),
                new LinearLayout.LayoutParams(0, dp(42), 1));
        waitHeader.addView(text("×", 19, FG, Typeface.NORMAL),
                new LinearLayout.LayoutParams(dp(28), dp(42)));

        LinearLayout fraction = new LinearLayout(this);
        fraction.setOrientation(LinearLayout.VERTICAL);
        fraction.setGravity(Gravity.CENTER);
        EditText numerator = numberInput("1");
        EditText denominator = numberInput("1");
        fraction.addView(numerator, new LinearLayout.LayoutParams(dp(46), dp(27)));
        View divider = new View(this);
        divider.setBackgroundColor(SECONDARY);
        fraction.addView(divider, new LinearLayout.LayoutParams(dp(38), dp(1)));
        fraction.addView(denominator, new LinearLayout.LayoutParams(dp(46), dp(27)));
        waitHeader.addView(fraction, new LinearLayout.LayoutParams(dp(48), dp(58)));
        waitCard.addView(waitHeader);

        waitCard.addView(space(14));
        LinearLayout waitFooter = new LinearLayout(this);
        waitFooter.setOrientation(LinearLayout.HORIZONTAL);
        waitFooter.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout unitGroup = segmentGroup();
        TextView bpm = compactOption("BPM", waitUnit.equals("BPM"));
        TextView ms = compactOption("ms", waitUnit.equals("ms"));
        unitGroup.addView(bpm, new LinearLayout.LayoutParams(0, dp(42), 1));
        unitGroup.addView(ms, new LinearLayout.LayoutParams(0, dp(42), 1));
        bpm.setOnClickListener(v -> {
            waitUnit = "BPM";
            styleCompactOption(bpm, true);
            styleCompactOption(ms, false);
        });
        ms.setOnClickListener(v -> {
            waitUnit = "ms";
            styleCompactOption(bpm, false);
            styleCompactOption(ms, true);
        });
        waitFooter.addView(unitGroup, new LinearLayout.LayoutParams(dp(142), dp(48)));

        TextView calculated = text("=  — ms", 16, SECONDARY, Typeface.NORMAL);
        calculated.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        waitFooter.addView(calculated, new LinearLayout.LayoutParams(0, dp(48), 1));
        waitCard.addView(waitFooter);

        pageHost.addView(playCard, fullWidth());
        pageHost.addView(space(14));
        pageHost.addView(waitCard, fullWidth());
    }

    private void refreshSampleButtons(LinearLayout playCard) {
        // Rebuild only the number buttons, keeping the selected sample state.
        for (int i = 0; i < playCard.getChildCount(); i++) {
            View child = playCard.getChildAt(i);
            if (child instanceof LinearLayout) {
                LinearLayout row = (LinearLayout) child;
                for (int j = 0; j < row.getChildCount(); j++) {
                    View item = row.getChildAt(j);
                    if (item instanceof TextView) {
                        TextView label = (TextView) item;
                        try {
                            int number = Integer.parseInt(label.getText().toString());
                            styleAction(label, number == selectedSample);
                        } catch (NumberFormatException ignored) {
                            // Header and mode controls are not sample buttons.
                        }
                    }
                }
            }
        }
    }

    private LinearLayout card() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(14), dp(12), dp(14), dp(14));
        layout.setBackground(background(SURFACE, OUTLINE, 18));
        return layout;
    }

    private LinearLayout segmentGroup() {
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.HORIZONTAL);
        group.setPadding(dp(3), dp(3), dp(3), dp(3));
        group.setBackground(background(SURFACE_ALT, OUTLINE, 14));
        return group;
    }

    private TextView dragHandle() {
        TextView handle = text("≡", 24, SECONDARY, Typeface.NORMAL);
        handle.setGravity(Gravity.CENTER);
        handle.setContentDescription("拖动排序");
        return handle;
    }

    private EditText numberInput(String value) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(value);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        input.setTextColor(FG);
        input.setGravity(Gravity.CENTER);
        input.setPadding(0, 0, 0, 0);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setBackgroundColor(Color.TRANSPARENT);
        return input;
    }

    private TextView tab(String label, boolean selected) {
        TextView view = text(label, 15, FG, Typeface.BOLD);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(8), 0, dp(8), 0);
        return view;
    }

    private void styleTab(TextView view, boolean selected) {
        view.setBackground(background(
                selected ? SURFACE : Color.TRANSPARENT,
                selected ? OUTLINE : Color.TRANSPARENT,
                14
        ));
        view.setTextColor(selected ? ACCENT_TEXT : SECONDARY);
    }

    private TextView action(String label, boolean selected) {
        TextView view = text(label, 14, selected ? ACCENT_TEXT : FG, Typeface.BOLD);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(6), 0, dp(6), 0);
        styleAction(view, selected);
        return view;
    }

    private void styleAction(TextView view, boolean selected) {
        view.setBackground(background(
                selected ? ACCENT_SOFT : SURFACE_ALT,
                selected ? ACCENT : OUTLINE,
                14
        ));
        view.setTextColor(selected ? ACCENT_TEXT : FG);
    }

    private TextView compactOption(String label, boolean selected) {
        TextView view = text(label, 12, selected ? ACCENT_TEXT : SECONDARY, Typeface.BOLD);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(5), 0, dp(5), 0);
        styleCompactOption(view, selected);
        return view;
    }

    private void styleCompactOption(TextView view, boolean selected) {
        view.setBackground(background(
                selected ? SURFACE : Color.TRANSPARENT,
                selected ? OUTLINE : Color.TRANSPARENT,
                11
        ));
        view.setTextColor(selected ? ACCENT_TEXT : SECONDARY);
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
        if (stroke != Color.TRANSPARENT) {
            drawable.setStroke(dp(1), stroke);
        }
        return drawable;
    }

    private LinearLayout.LayoutParams fullWidth() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
    }

    private LinearLayout.LayoutParams weighted(float weight, int heightDp) {
        return new LinearLayout.LayoutParams(0, dp(heightDp), weight);
    }

    private View space(int heightDp) {
        return new View(this) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                setMeasuredDimension(0, dp(heightDp));
            }
        };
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
