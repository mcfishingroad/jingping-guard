package com.jingping.guard;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A small on-screen numeric keypad, so no system keyboard is needed. */
public class PinActivity extends Activity {
    public static final String EXTRA_MODE = "mode";
    public static final String MODE_VERIFY = "verify";
    public static final String MODE_SET = "set";

    private final StringBuilder input = new StringBuilder();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private TextView title;
    private TextView hint;
    private TextView error;
    private TextView[] dots;

    private boolean settingMode;
    private int setStage;
    private String firstPin;
    private boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.applySystemBars(this);
        setContentView(R.layout.activity_pin);

        settingMode = MODE_SET.equals(getIntent().getStringExtra(EXTRA_MODE));
        if (!settingMode && !Prefs.isPinEnabled(this)) {
            setResult(RESULT_OK);
            finish();
            return;
        }

        title = (TextView) findViewById(R.id.tvPinTitle);
        hint = (TextView) findViewById(R.id.tvPinHint);
        error = (TextView) findViewById(R.id.tvPinError);
        dots = new TextView[] {
                (TextView) findViewById(R.id.dot1),
                (TextView) findViewById(R.id.dot2),
                (TextView) findViewById(R.id.dot3),
                (TextView) findViewById(R.id.dot4)
        };

        findViewById(R.id.btnPinCancel).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancel();
            }
        });

        buildKeypad();
        updateTitle();
        updateDots();
    }

    private void updateTitle() {
        if (settingMode) {
            title.setText(setStage == 0 ? "设置家长密码" : "再输入一次");
            hint.setText(setStage == 0 ? "请输入 4 位新密码" : "请再输入一次，确认没有记错");
        } else {
            title.setText("家长验证");
            hint.setText("请输入 4 位家长密码");
        }
    }

    private void buildKeypad() {
        LinearLayout keypad = (LinearLayout) findViewById(R.id.keypad);
        String[][] rows = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"取消", "0", "删除"}
        };
        int margin = Ui.dp(this, 5);
        int height = Ui.dp(this, 68);
        for (String[] rowLabels : rows) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            for (String label : rowLabels) {
                Button key = new Button(this);
                key.setText(label);
                key.setAllCaps(false);
                key.setTextColor(getColor(R.color.keypad_text));
                key.setTypeface(Typeface.DEFAULT_BOLD);
                key.setTextSize(TypedValue.COMPLEX_UNIT_SP, label.length() > 1 ? 19 : 27);
                key.setBackgroundResource(R.drawable.bg_keypad);
                key.setGravity(Gravity.CENTER);
                key.setMinHeight(0);
                key.setMinimumHeight(0);
                key.setMinWidth(0);
                key.setMinimumWidth(0);
                key.setPadding(0, 0, 0, 0);
                key.setStateListAnimator(null);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, height, 1f);
                lp.setMargins(margin, margin, margin, margin);
                key.setLayoutParams(lp);
                final String value = label;
                key.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        onKey(value);
                    }
                });
                row.addView(key);
            }
            keypad.addView(row);
        }
    }

    private void onKey(String value) {
        if (busy) return;
        if ("取消".equals(value)) {
            cancel();
            return;
        }
        if ("删除".equals(value)) {
            if (input.length() > 0) {
                input.setLength(input.length() - 1);
                error.setText("");
                updateDots();
            }
            return;
        }
        if (input.length() >= 4) return;
        input.append(value);
        error.setText("");
        updateDots();
        if (input.length() == 4) {
            busy = true;
            handler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    submit();
                }
            }, 130L);
        }
    }

    private void submit() {
        String pin = input.toString();
        busy = false;
        if (settingMode) {
            if (setStage == 0) {
                firstPin = pin;
                setStage = 1;
                input.setLength(0);
                error.setText("");
                updateTitle();
                updateDots();
            } else if (pin.equals(firstPin)) {
                PinUtils.setPin(this, pin);
                setResult(RESULT_OK);
                finish();
            } else {
                firstPin = null;
                setStage = 0;
                input.setLength(0);
                error.setText("两次输入不一致，请重新设置");
                updateTitle();
                updateDots();
            }
        } else {
            if (PinUtils.verify(this, pin)) {
                setResult(RESULT_OK);
                finish();
            } else {
                input.setLength(0);
                error.setText("密码不正确，请重试");
                updateDots();
            }
        }
    }

    private void updateDots() {
        for (int i = 0; i < dots.length; i++) {
            boolean filled = i < input.length();
            dots[i].setText(filled ? "●" : "○");
            dots[i].setTextColor(getColor(filled ? R.color.primary : R.color.text_muted));
        }
    }

    private void cancel() {
        setResult(RESULT_CANCELED, new Intent());
        finish();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
