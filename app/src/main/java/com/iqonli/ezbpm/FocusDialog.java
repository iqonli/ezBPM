package com.iqonli.ezbpm;
import android.app.AlertDialog;
import android.content.Context;
import android.view.MotionEvent;
import android.view.View;

final class FocusDialog extends AlertDialog {
    FocusDialog(Context context) { super(context); }
    static FocusDialog editor(Context context, String title, View content) {
        FocusDialog dialog = new FocusDialog(context); dialog.setTitle(title); dialog.setView(content); return dialog;
    }
    @Override protected void onStart() {
        super.onStart(); FocusLayout.enableIme(this);
    }
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (getWindow() != null) FocusLayout.clearOutside(getWindow().getDecorView(), event);
        return super.dispatchTouchEvent(event);
    }
}
