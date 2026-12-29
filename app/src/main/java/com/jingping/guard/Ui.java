package com.jingping.guard;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.widget.TextView;
import android.widget.Toast;

import java.text.NumberFormat;
import java.util.Locale;

/** Small UI helpers shared by the activities. */
public final class Ui {
    private Ui() {
    }

    public static void applySystemBars(Activity activity) {
        Window window = activity.getWindow();
        if (Build.VERSION.SDK_INT >= 23) {
            window.setStatusBarColor(activity.getColor(R.color.background));
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            window.getDecorView().setSystemUiVisibility(flags);
        }
        window.setNavigationBarColor(activity.getColor(R.color.primary_dark));
    }

    public static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    public static void toast(Context context, String text) {
        Toast.makeText(context.getApplicationContext(), text, Toast.LENGTH_SHORT).show();
    }

    public static String formatCount(long value) {
        return NumberFormat.getIntegerInstance(Locale.CHINA).format(value);
    }

    public static void setBadge(TextView view, String text, int backgroundRes, int colorRes) {
        view.setText(text);
        view.setBackgroundResource(backgroundRes);
        view.setTextColor(view.getContext().getColor(colorRes));
        view.setVisibility(View.VISIBLE);
    }

    public static int parseColor(String hex) {
        return Color.parseColor(hex);
    }
}
