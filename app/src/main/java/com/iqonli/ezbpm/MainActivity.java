package com.iqonli.ezbpm;

import android.app.Activity;
import android.app.AlertDialog;
import android.animation.LayoutTransition;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * ezBPM
 *
 * Native Android Views, following ezCD's Theme.Material.Light approach.
 * No Compose, AndroidX, Material Components, or third-party UI dependency.
 */
public class MainActivity extends Activity {
    private static final int BG = Color.rgb(244, 247, 251);
    private static final int SURFACE = Color.WHITE;
    private static final int SURFACE_SECONDARY = Color.rgb(234, 240, 246);
    private static final int FG = Color.rgb(12, 24, 48);
    private static final int SECONDARY = Color.rgb(96, 112, 137);
    private static final int ACCENT = Color.rgb(33, 150, 243);
    private static final int ACCENT_DARK = Color.rgb(25, 118, 210);
    private static final int ACCENT_SOFT = Color.rgb(227, 242, 253);
    private static final int OUTLINE = Color.rgb(216, 225, 236);
    private static final int BPM_GRAY = Color.rgb(66, 66, 66);
    private static final int DANGER = Color.rgb(183, 63, 75);

    private LinearLayout root;
    private FrameLayout pageHost;
    private LinearLayout cardList;
    private TextView tapTabText;
    private TextView drumTabText;
    private View tapTabIndicator;
    private View drumTabIndicator;
    private TextView tapValue;
    private ImageButton addFab;

    private boolean drumPage;
    private String algorithm = "Normal";
    private Double stableBpm;
    private int touchSlop;

    private final ArrayList<CardItem> cards = new ArrayList<>();
    private long nextCardId = 1L;

    private static final class CardItem {
        final long id;
        final String type;
        int selectedSample = 1;
        String playMode = "AWAIT";
        String waitUnit = "BPM";
        String waitValue = "110.12";
        String numerator = "1";
        String denominator = "1";
        TextView waitResult;

        CardItem(long id, String type) {
            this.id = id;
            this.type = type;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        cards.add(new CardItem(nextCardId++, "PLAY"));
        cards.add(new CardItem(nextCardId++, "WAIT"));

        getWindow().setStatusBarColor(ACCENT_DARK);
        getWindow().setNavigationBarColor(ACCENT_DARK);
        getWindow().getDecorView().setSystemUiVisibility(0);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        buildScreen();
    }

    private void buildScreen() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setFocusableInTouchMode(true);

        // ezCD-style native app bar: flat Material Light surface with a small elevation.
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(18), 0, dp(8), 0);
        toolbar.setBackgroundColor(SURFACE);
        toolbar.setElevation(dp(4));

        TextView title = text("ezBPM", 22, FG, Typeface.BOLD);
        toolbar.addView(title, new LinearLayout.LayoutParams(0, dp(56), 1));

        TextView info = text("ⓘ", 24, SECONDARY, Typeface.NORMAL);
        info.setGravity(Gravity.CENTER);
        info.setBackgroundResource(selectableItemBackground());
        toolbar.addView(info, new LinearLayout.LayoutParams(dp(48), dp(48)));
        info.setContentDescription("About ezBPM");
        info.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("ezBPM")
                .setMessage("Native Material UI prototype. Tap-tempo calculation and audio playback are not connected yet.")
                .setPositiveButton("OK", null)
                .show());

        root.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(56)));

        // Two equal-width tabs. Each entire half is clickable; the indicator spans the full tab.
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackgroundColor(SURFACE);
        tabs.setElevation(dp(1));

        LinearLayout tapTab = createTab("点击测速");
        tapTabText = (TextView) tapTab.getChildAt(0);
        tapTabIndicator = tapTab.getChildAt(1);
        LinearLayout drumTab = createTab("鼓机");
        drumTabText = (TextView) drumTab.getChildAt(0);
        drumTabIndicator = drumTab.getChildAt(1);

        tabs.addView(tapTab, new LinearLayout.LayoutParams(0, dp(56), 1));
        tabs.addView(drumTab, new LinearLayout.LayoutParams(0, dp(56), 1));
        tapTab.setOnClickListener(v -> {
            drumPage = false;
            renderPage();
        });
        drumTab.setOnClickListener(v -> {
            drumPage = true;
            renderPage();
        });
        root.addView(tabs, new LinearLayout.LayoutParams(-1, dp(56)));

        pageHost = new FrameLayout(this);
        root.addView(pageHost, new LinearLayout.LayoutParams(-1, 0, 1));

        setContentView(root);
        root.requestFocus();
        renderPage();
    }

    private LinearLayout createTab(String label) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setBackgroundResource(selectableItemBackground());

        TextView caption = text(label, 18, SECONDARY, Typeface.BOLD);
        caption.setGravity(Gravity.CENTER);
        cell.addView(caption, new LinearLayout.LayoutParams(-1, 0, 1));

        View indicator = new View(this);
        indicator.setBackgroundColor(ACCENT);
        cell.addView(indicator, new LinearLayout.LayoutParams(-1, dp(3)));
        return cell;
    }

    private void renderPage() {
        pageHost.removeAllViews();
        updateTabs();
        if (drumPage) {
            buildDrumPage();
        } else {
            buildTapPage();
        }
    }

    private void updateTabs() {
        tapTabText.setTextColor(drumPage ? SECONDARY : ACCENT_DARK);
        drumTabText.setTextColor(drumPage ? ACCENT_DARK : SECONDARY);
        tapTabIndicator.setVisibility(drumPage ? View.INVISIBLE : View.VISIBLE);
        drumTabIndicator.setVisibility(drumPage ? View.VISIBLE : View.INVISIBLE);
    }

    private void buildTapPage() {
        FrameLayout card = new FrameLayout(this);
        card.setBackground(cardBackground());
        card.setElevation(dp(2));
        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(-1, -1);
        cardParams.setMargins(dp(16), dp(16), dp(16), dp(16));
        pageHost.addView(card, cardParams);

        tapValue = text(stableBpm == null ? "TAP" : formatBpm(stableBpm),
                62, BPM_GRAY, Typeface.NORMAL);
        tapValue.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        tapValue.setGravity(Gravity.CENTER);
        card.addView(tapValue, new FrameLayout.LayoutParams(-1, -1));
        card.setOnClickListener(v -> onTapPressed());

        // The controls float over the bottom edge of the TAP surface.
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(dp(4), dp(2), dp(4), dp(2));

        Button half = nativeButton("×0.5", false);
        Button twice = nativeButton("×2", false);
        Button algorithmButton = nativeButton(algorithm, false);
        Button reset = nativeButton("Reset", false);
        addSwapIcon(algorithmButton);

        addWeightedControl(controls, half, 1f);
        addWeightedControl(controls, twice, 1f);
        addWeightedControl(controls, algorithmButton, 1.55f);
        addWeightedControl(controls, reset, 1f);

        half.setOnClickListener(v -> scaleBpm(0.5));
        twice.setOnClickListener(v -> scaleBpm(2.0));
        algorithmButton.setOnClickListener(v -> {
            algorithm = algorithm.equals("Normal") ? "Swing" : "Normal";
            algorithmButton.setText(algorithm);
            addSwapIcon(algorithmButton);
        });
        reset.setOnClickListener(v -> setTapResult(null));

        FrameLayout.LayoutParams controlsParams = new FrameLayout.LayoutParams(
                -1, dp(58), Gravity.BOTTOM);
        controlsParams.setMargins(dp(8), 0, dp(8), dp(8));
        card.addView(controls, controlsParams);
    }

    private void onTapPressed() {
        // TODO: Connect the tap interval estimator.
    }

    /** Called by the future tap-tempo engine. Null means the current estimate is unstable. */
    public void setTapResult(Double bpm) {
        if (bpm == null || !Double.isFinite(bpm) || bpm <= 0) {
            stableBpm = null;
        } else {
            stableBpm = bpm;
        }
        if (tapValue != null) {
            tapValue.setText(stableBpm == null ? "TAP" : formatBpm(stableBpm));
            tapValue.setTextColor(BPM_GRAY);
        }
    }

    private String formatBpm(double bpm) {
        return String.format(Locale.US, "%.2f", bpm);
    }

    private void scaleBpm(double factor) {
        if (stableBpm != null) {
            setTapResult(stableBpm * factor);
        }
    }

    private void buildDrumPage() {
        FrameLayout drumRoot = new FrameLayout(this);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);

        cardList = new LinearLayout(this);
        cardList.setOrientation(LinearLayout.VERTICAL);
        cardList.setPadding(dp(16), dp(16), dp(16), dp(96));
        cardList.setLayoutTransition(createCardListTransition());
        scroll.addView(cardList, new ScrollView.LayoutParams(-1, -2));

        for (CardItem item : cards) {
            addCardView(item, cardList.getChildCount());
        }

        drumRoot.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        // A real floating action button, independent of the scrolling card list.
        addFab = new ImageButton(this);
        addFab.setImageResource(R.drawable.ic_add);
        addFab.setScaleType(ImageButton.ScaleType.CENTER);
        addFab.setPadding(0, 0, 0, 0);
        addFab.setBackgroundResource(R.drawable.fab_background);
        addFab.setElevation(dp(6));
        addFab.setStateListAnimator(null);
        addFab.setContentDescription("Add card");
        addFab.setOnClickListener(v -> showAddCardDialog());

        FrameLayout.LayoutParams fabParams = new FrameLayout.LayoutParams(dp(56), dp(56), Gravity.BOTTOM | Gravity.END);
        fabParams.setMargins(0, 0, dp(20), dp(20));
        drumRoot.addView(addFab, fabParams);

        pageHost.addView(drumRoot, new FrameLayout.LayoutParams(-1, -1));
    }

    private LayoutTransition createCardListTransition() {
        LayoutTransition transition = new LayoutTransition();
        transition.setDuration(LayoutTransition.CHANGING, 180);
        transition.setInterpolator(LayoutTransition.CHANGING,
                new android.view.animation.AccelerateDecelerateInterpolator());
        transition.disableTransitionType(LayoutTransition.APPEARING);
        transition.disableTransitionType(LayoutTransition.DISAPPEARING);
        transition.disableTransitionType(LayoutTransition.CHANGE_APPEARING);
        transition.disableTransitionType(LayoutTransition.CHANGE_DISAPPEARING);
        return transition;
    }

    private void showAddCardDialog() {
        new AlertDialog.Builder(this)
                .setTitle("添加卡片")
                .setItems(new String[]{"PLAY", "WAIT"}, (dialog, which) -> {
                    CardItem item = new CardItem(nextCardId++, which == 0 ? "PLAY" : "WAIT");
                    cards.add(item);
                    addCardView(item, cardList.getChildCount());
                    cardList.getChildAt(cardList.getChildCount() - 1).requestFocus();
                })
                .show();
    }

    private void addCardView(CardItem item, int index) {
        View card = item.type.equals("PLAY") ? buildPlayCard(item) : buildWaitCard(item);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(12);
        cardList.addView(card, index, params);
    }

    private View buildPlayCard(CardItem item) {
        LinearLayout card = createCard();

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView handle = dragHandle();
        TextView title = text("PLAY", 18, FG, Typeface.BOLD);
        View dragSpace = new View(this);

        header.addView(handle, new LinearLayout.LayoutParams(dp(34), dp(48)));
        header.addView(title, new LinearLayout.LayoutParams(-2, dp(48)));
        header.addView(dragSpace, new LinearLayout.LayoutParams(0, dp(48), 1));

        Button mode = nativeButton(item.playMode, false);
        mode.setMinWidth(dp(112));
        mode.setPadding(dp(10), 0, dp(10), 0);
        addSwapIcon(mode);
        mode.setOnClickListener(v -> {
            item.playMode = item.playMode.equals("AWAIT") ? "BLOCK" : "AWAIT";
            mode.setText(item.playMode);
            addSwapIcon(mode);
        });
        header.addView(mode, new LinearLayout.LayoutParams(dp(132), dp(48)));

        installCardGesture(handle, card, item);
        installCardGesture(title, card, item);
        installCardGesture(dragSpace, card, item);
        card.addView(header);

        card.addView(space(10));
        ArrayList<Button> sampleButtons = new ArrayList<>();
        for (int rowIndex = 0; rowIndex < 2; rowIndex++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int column = 0; column < 4; column++) {
                int sample = rowIndex * 4 + column + 1;
                Button sampleButton = nativeButton(String.valueOf(sample), sample == item.selectedSample);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(46), 1);
                if (column > 0) p.leftMargin = dp(6);
                row.addView(sampleButton, p);
                sampleButtons.add(sampleButton);
                sampleButton.setOnClickListener(v -> {
                    item.selectedSample = sample;
                    for (int i = 0; i < sampleButtons.size(); i++) {
                        styleNativeButton(sampleButtons.get(i), i + 1 == item.selectedSample);
                    }
                });
            }
            card.addView(row);
            if (rowIndex == 0) card.addView(space(7));
        }
        return card;
    }

    private View buildWaitCard(CardItem item) {
        LinearLayout card = createCard();

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView handle = dragHandle();
        TextView title = text("WAIT", 18, FG, Typeface.BOLD);
        View dragSpace = new View(this);

        header.addView(handle, new LinearLayout.LayoutParams(dp(34), dp(48)));
        header.addView(title, new LinearLayout.LayoutParams(-2, dp(48)));
        header.addView(dragSpace, new LinearLayout.LayoutParams(0, dp(48), 1));

        EditText numerator = decimalInput(item.numerator);
        EditText denominator = decimalInput(item.denominator);
        numerator.setGravity(Gravity.CENTER);
        denominator.setGravity(Gravity.CENTER);
        numerator.setHint("n");
        denominator.setHint("m");

        LinearLayout fraction = new LinearLayout(this);
        fraction.setOrientation(LinearLayout.HORIZONTAL);
        fraction.setGravity(Gravity.CENTER_VERTICAL);
        fraction.addView(numerator, new LinearLayout.LayoutParams(dp(42), dp(44)));
        TextView slash = text("/", 17, SECONDARY, Typeface.NORMAL);
        slash.setGravity(Gravity.CENTER);
        fraction.addView(slash, new LinearLayout.LayoutParams(dp(18), dp(44)));
        fraction.addView(denominator, new LinearLayout.LayoutParams(dp(42), dp(44)));
        header.addView(fraction, new LinearLayout.LayoutParams(-2, dp(48)));

        installCardGesture(handle, card, item);
        installCardGesture(title, card, item);
        installCardGesture(dragSpace, card, item);
        card.addView(header);

        addTextWatcher(numerator, value -> {
            item.numerator = value;
            updateWaitResult(item, item.waitResult);
        });
        addTextWatcher(denominator, value -> {
            item.denominator = value;
            updateWaitResult(item, item.waitResult);
        });

        card.addView(space(8));

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);

        // The numeric value is deliberately placed before the BPM/ms toggle.
        EditText baseValue = decimalInput(item.waitValue);
        baseValue.setGravity(Gravity.CENTER);
        baseValue.setHint("110.12");
        inputRow.addView(baseValue, new LinearLayout.LayoutParams(dp(100), dp(48)));

        Button unitButton = nativeButton(item.waitUnit, false);
        unitButton.setMinWidth(dp(112));
        unitButton.setPadding(dp(8), 0, dp(8), 0);
        addSwapIcon(unitButton);
        LinearLayout.LayoutParams unitParams = new LinearLayout.LayoutParams(dp(126), dp(48));
        unitParams.leftMargin = dp(8);
        inputRow.addView(unitButton, unitParams);

        unitButton.setOnClickListener(v -> {
            item.waitUnit = item.waitUnit.equals("BPM") ? "ms" : "BPM";
            unitButton.setText(item.waitUnit);
            addSwapIcon(unitButton);
            updateWaitResult(item, item.waitResult);
        });
        addTextWatcher(baseValue, value -> {
            item.waitValue = value;
            updateWaitResult(item, item.waitResult);
        });

        card.addView(inputRow);

        TextView result = text("", 14, SECONDARY, Typeface.NORMAL);
        item.waitResult = result;
        result.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        result.setSingleLine(true);
        result.setPadding(0, dp(4), dp(2), 0);
        card.addView(result, new LinearLayout.LayoutParams(-1, dp(30)));
        updateWaitResult(item, result);

        return card;
    }

    private LinearLayout createCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(8), dp(12), dp(10));
        card.setBackground(cardBackground());
        card.setElevation(dp(2));
        card.setClipToOutline(true);
        return card;
    }

    private TextView dragHandle() {
        TextView handle = text("≡", 27, SECONDARY, Typeface.NORMAL);
        handle.setGravity(Gravity.CENTER);
        handle.setContentDescription("拖动排序，左右滑动删除");
        return handle;
    }

    private void installCardGesture(View dragZone, View card, CardItem item) {
        final float[] down = new float[2];
        final float[] grabOffsetY = new float[1];
        final int[] gesture = new int[]{0}; // 0 pending, 1 vertical drag, 2 horizontal swipe

        dragZone.setOnTouchListener((view, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = event.getRawX();
                    down[1] = event.getRawY();
                    int[] cardLocation = new int[2];
                    card.getLocationOnScreen(cardLocation);
                    grabOffsetY[0] = event.getRawY() - cardLocation[1];
                    gesture[0] = 0;
                    return true;

                case MotionEvent.ACTION_MOVE: {
                    float dx = event.getRawX() - down[0];
                    float dy = event.getRawY() - down[1];

                    if (gesture[0] == 0 && Math.max(Math.abs(dx), Math.abs(dy)) > touchSlop) {
                        gesture[0] = Math.abs(dx) > Math.abs(dy) ? 2 : 1;
                        if (gesture[0] == 1) {
                            card.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                            card.setElevation(dp(8));
                            card.animate().scaleX(1.015f).scaleY(1.015f).setDuration(90).start();
                        }
                        cardList.requestDisallowInterceptTouchEvent(true);
                    }

                    if (gesture[0] == 1) {
                        int[] currentLocation = new int[2];
                        card.getLocationOnScreen(currentLocation);
                        float layoutTop = currentLocation[1] - card.getTranslationY();
                        card.setTranslationY(event.getRawY() - grabOffsetY[0] - layoutTop);
                        reorderCardDuringDrag(card, event.getRawY());
                    } else if (gesture[0] == 2) {
                        card.setTranslationX(dx);
                        float fade = Math.min(0.45f, Math.abs(dx) / Math.max(1f, card.getWidth()) * 0.45f);
                        card.setAlpha(1f - fade);
                    }
                    return true;
                }

                case MotionEvent.ACTION_UP: {
                    float dx = event.getRawX() - down[0];
                    float dy = event.getRawY() - down[1];

                    if (gesture[0] == 1) {
                        reorderCard(card, event.getRawY());
                        card.setElevation(dp(2));
                        card.animate().scaleX(1f).scaleY(1f).translationY(0)
                                .setDuration(180)
                                .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                                .start();
                    } else if (gesture[0] == 2) {
                        if (Math.abs(dx) >= card.getWidth() * 0.24f) {
                            deleteCardWithAnimation(card, item, dx >= 0 ? 1 : -1);
                        } else {
                            card.animate().translationX(0).alpha(1f).setDuration(180)
                                    .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                                    .start();
                        }
                    }
                    cardList.requestDisallowInterceptTouchEvent(false);
                    return true;
                }

                case MotionEvent.ACTION_CANCEL:
                    card.setElevation(dp(2));
                    card.animate().translationX(0).translationY(0).scaleX(1f).scaleY(1f)
                            .alpha(1f).setDuration(160).start();
                    cardList.requestDisallowInterceptTouchEvent(false);
                    return true;

                default:
                    return true;
            }
        });
    }

    private void reorderCardDuringDrag(View card, float rawY) {
        if (cardList == null) return;
        int from = cardList.indexOfChild(card);
        if (from < 0) return;

        int target = 0;
        for (int i = 0; i < cardList.getChildCount(); i++) {
            View other = cardList.getChildAt(i);
            if (other == card) continue;
            int[] location = new int[2];
            other.getLocationOnScreen(location);
            if (rawY > location[1] + other.getHeight() / 2f) target++;
        }
        target = Math.max(0, Math.min(cards.size() - 1, target));
        if (target == from) return;

        // Keep the dragged card visually attached to the finger while siblings
        // animate into their new positions through LayoutTransition.
        int[] before = new int[2];
        card.getLocationOnScreen(before);
        float visualTop = before[1];
        ViewGroup.LayoutParams params = card.getLayoutParams();

        CardItem moved = cards.remove(from);
        cards.add(target, moved);
        card.setTranslationY(0);
        cardList.removeView(card);
        cardList.addView(card, target, params);

        cardList.post(() -> {
            if (card.getParent() != cardList) return;
            int[] after = new int[2];
            card.getLocationOnScreen(after);
            card.setTranslationY(visualTop - after[1]);
        });
    }

    private void reorderCard(View card, float rawY) {
        if (cardList == null) return;
        int from = cardList.indexOfChild(card);
        if (from < 0) return;

        int target = 0;
        for (int i = 0; i < cardList.getChildCount(); i++) {
            View other = cardList.getChildAt(i);
            if (other == card) continue;
            int[] location = new int[2];
            other.getLocationOnScreen(location);
            if (rawY > location[1] + other.getHeight() / 2f) target++;
        }
        target = Math.max(0, Math.min(cards.size() - 1, target));
        if (target == from) {
            card.setTranslationY(0);
            return;
        }

        int[] before = new int[2];
        card.getLocationOnScreen(before);
        float visualTop = before[1];
        ViewGroup.LayoutParams params = card.getLayoutParams();

        CardItem moved = cards.remove(from);
        cards.add(target, moved);
        card.setTranslationY(0);
        cardList.removeView(card);
        cardList.addView(card, target, params);

        cardList.post(() -> {
            int[] after = new int[2];
            card.getLocationOnScreen(after);
            card.setTranslationY(visualTop - after[1]);
            card.animate().translationY(0).setDuration(190)
                    .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                    .start();
        });
    }

    private void deleteCardWithAnimation(View card, CardItem item, int direction) {
        float targetX = direction * Math.max(card.getWidth(), dp(240));
        card.animate().translationX(targetX).alpha(0f).setDuration(190)
                .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                .withEndAction(() -> {
                    int index = cardList.indexOfChild(card);
                    if (index >= 0) cardList.removeViewAt(index);
                    cards.remove(item);
                }).start();
    }

    private EditText decimalInput(String value) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(value);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        input.setTextColor(FG);
        input.setHintTextColor(SECONDARY);
        input.setPadding(dp(3), 0, dp(3), 0);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setSelectAllOnFocus(true);
        input.setBackgroundTintList(ColorStateList.valueOf(ACCENT));
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setMinHeight(dp(44));
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                v.clearFocus();
                hideKeyboard(v);
                return true;
            }
            return false;
        });
        return input;
    }

    private void updateWaitResult(CardItem item, TextView output) {
        if (output == null) return;
        double value = parseNumber(item.waitValue);
        double numerator = parseNumber(item.numerator);
        double denominator = parseNumber(item.denominator);

        if (!Double.isFinite(value) || !Double.isFinite(numerator)
                || !Double.isFinite(denominator) || value <= 0
                || denominator == 0 || numerator < 0) {
            output.setText("= — ms");
            return;
        }

        double beatMs = item.waitUnit.equals("BPM") ? 60000.0 / value : value;
        double duration = beatMs * numerator / denominator;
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

    private void addTextWatcher(EditText input, ValueChanged listener) {
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                listener.onChanged(s.toString());
            }
            @Override public void afterTextChanged(Editable s) { }
        });
    }

    private interface ValueChanged {
        void onChanged(String value);
    }

    private Button nativeButton(String label, boolean selected) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(0);
        button.setMinHeight(dp(48));
        button.setPadding(dp(5), 0, dp(5), 0);
        button.setStateListAnimator(null);
        button.setElevation(0);
        styleNativeButton(button, selected);
        return button;
    }

    private void styleNativeButton(Button button, boolean selected) {
        button.setBackgroundResource(selected ? R.drawable.button_primary : R.drawable.button_secondary);
        button.setTextColor(selected ? ACCENT_DARK : FG);
    }

    private void addSwapIcon(Button button) {
        Drawable icon = getDrawable(R.drawable.ic_swap_horiz);
        if (icon == null) return;
        icon = icon.mutate();
        icon.setTint(SECONDARY);
        int size = dp(18);
        icon.setBounds(0, 0, size, size);
        button.setCompoundDrawablesRelative(null, null, icon, null);
        button.setCompoundDrawablePadding(dp(5));
    }

    private TextView text(String value, float size, int color, int style) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        view.setTextColor(color);
        view.setTypeface(Typeface.create("sans-serif", style));
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private View space(int heightDp) {
        View view = new View(this);
        view.setLayoutParams(new LinearLayout.LayoutParams(1, dp(heightDp)));
        return view;
    }

    private GradientDrawable cardBackground() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(SURFACE);
        drawable.setCornerRadius(dp(4));
        drawable.setStroke(dp(1), OUTLINE);
        return drawable;
    }

    private int selectableItemBackground() {
        TypedValue value = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, value, true);
        return value.resourceId;
    }

    private void addWeightedControl(LinearLayout row, Button button, float weight) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(48), weight);
        params.setMargins(dp(3), 0, dp(3), 0);
        row.addView(button, params);
        button.setElevation(dp(3));
    }

    private void hideKeyboard(View view) {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            View focused = getCurrentFocus();
            if (focused instanceof EditText) {
                Rect bounds = new Rect();
                focused.getGlobalVisibleRect(bounds);
                if (!bounds.contains((int) event.getRawX(), (int) event.getRawY())) {
                    focused.clearFocus();
                    hideKeyboard(focused);
                }
            }
        }
        return super.dispatchTouchEvent(event);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
