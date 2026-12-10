package com.iqonli.ezbpm;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;

final class FocusLayout extends LinearLayout {
    FocusLayout(Context context) {
        super(context); setOrientation(VERTICAL); setFocusableInTouchMode(true);
    }
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        clearOutside(this, event); return super.dispatchTouchEvent(event);
    }
    static void clearOutside(View root, MotionEvent event) {
        View focused = root.findFocus();
        if (event.getActionMasked() != MotionEvent.ACTION_DOWN || !(focused instanceof EditText)) return;
        Rect bounds = new Rect(); focused.getGlobalVisibleRect(bounds);
        if (bounds.contains((int) event.getRawX(), (int) event.getRawY())) return;
        focused.clearFocus(); root.setFocusableInTouchMode(true);
        if (root instanceof android.view.ViewGroup) ((android.view.ViewGroup) root).setDescendantFocusability(FOCUS_BEFORE_DESCENDANTS);
        root.requestFocus();
        InputMethodManager ime = (InputMethodManager) root.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (ime != null) ime.hideSoftInputFromWindow(focused.getWindowToken(), 0);
    }
    static void enableIme(AlertDialog dialog) {
        if (dialog.getWindow() == null) return;
        dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }
}
