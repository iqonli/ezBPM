package com.iqonli.ezbpm;

import android.content.Context;
import android.widget.Toast;

import java.util.regex.Pattern;

final class ToastMessages {
    private static final Pattern CJK_TO_LATIN = Pattern.compile(
            "(?<=[\\p{IsHan}，。；：！？、])\\s+(?=[A-Za-z0-9])");
    private static final Pattern LATIN_TO_CJK_OR_DIGIT = Pattern.compile(
            "(?<=[A-Za-z])\\s+(?=[\\p{IsHan}0-9])");
    private static final Pattern DIGIT_TO_CJK = Pattern.compile(
            "(?<=\\d)\\s+(?=\\p{IsHan})");

    private ToastMessages() {}

    static String compact(String message) {
        if (message == null || message.isEmpty()) return message == null ? "" : message;
        String result = CJK_TO_LATIN.matcher(message).replaceAll("");
        result = LATIN_TO_CJK_OR_DIGIT.matcher(result).replaceAll("");
        return DIGIT_TO_CJK.matcher(result).replaceAll("");
    }

    static void show(Context context, String message, int duration) {
        Toast.makeText(context, compact(message), duration).show();
    }
}
