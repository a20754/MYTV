package pt.minhatv.player;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Elementos de ecrã criados por código, com foco bem visível para o comando da TV. */
final class Ui {
    static final int BG = Color.rgb(12, 18, 32), ACCENT = Color.rgb(252, 163, 17);
    private static final ExecutorService IO = Executors.newFixedThreadPool(3);

    interface Done<T> {
        void accept(T value);
    }

    static <T> void background(Activity a, Callable<T> work, Done<T> done, Done<Exception> fail) {
        IO.execute(() -> {
            try {
                T r = work.call();
                a.runOnUiThread(() -> {
                    if (!a.isFinishing() && !a.isDestroyed()) done.accept(r);
                });
            } catch (Exception e) {
                a.runOnUiThread(() -> {
                    if (!a.isFinishing() && !a.isDestroyed()) fail.accept(e);
                });
            }
        });
    }

    static int dp(Activity a, int v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable box(Activity a, int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(a, 8));
        return d;
    }

    static Button button(Activity a, LinearLayout parent, String text, Runnable action) {
        Button b = new Button(a);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(18);
        b.setTextColor(Color.WHITE);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, box(a, Color.rgb(180, 105, 0)));
        s.addState(new int[]{android.R.attr.state_pressed}, box(a, Color.rgb(180, 105, 0)));
        s.addState(new int[]{}, box(a, Color.rgb(32, 45, 74)));
        b.setBackground(s);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(a, 52));
        lp.topMargin = dp(a, 8);
        parent.addView(b, lp);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    static TextView text(Activity a, LinearLayout parent, String value, int size, int color) {
        TextView t = new TextView(a);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(0, dp(a, 4), 0, dp(a, 4));
        parent.addView(t);
        return t;
    }

    static void toast(Activity a, String msg) {
        Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
    }

    static boolean menuKey(android.app.Activity a, android.view.KeyEvent event) {
        int key = event.getKeyCode();
        if (key != android.view.KeyEvent.KEYCODE_MENU && key != android.view.KeyEvent.KEYCODE_SETTINGS) return false;
        if (event.getAction() == android.view.KeyEvent.ACTION_UP) {
            a.startActivity(new android.content.Intent(a, MainActivity.class)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }
        return true;
    }
}
