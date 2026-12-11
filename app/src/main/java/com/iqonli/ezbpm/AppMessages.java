package com.iqonli.ezbpm;

import android.app.Activity;
import android.app.AlertDialog;
import java.util.Map;
import java.util.WeakHashMap;

/** One error window per Activity; informational Toasts keep their existing behavior. */
final class AppMessages {
    private static final Map<Activity, AlertDialog> dialogs = new WeakHashMap<>();
    private AppMessages() {}

    static void error(Activity activity, String message) {
        activity.runOnUiThread(() -> show(activity, message));
    }

    private static void show(Activity activity, String message) {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        String body = message == null || message.trim().isEmpty() ? "操作未完成，请检查后重试。" : message.trim();
        AlertDialog current = dialogs.get(activity);
        if (current != null && current.isShowing()) { current.setMessage(body); return; }
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle("错误").setMessage(body)
                .setPositiveButton("确定", null).create();
        dialogs.put(activity, dialog);
        dialog.setOnDismissListener(ignored -> dialogs.remove(activity));
        dialog.show();
    }

    static void dismiss(Activity activity) {
        AlertDialog dialog = dialogs.remove(activity);
        if (dialog != null) { dialog.setOnDismissListener(null); dialog.dismiss(); }
    }
}
