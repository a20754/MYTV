package pt.minhatv.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Mudança de canal por número: teclas do comando ou teclado no ecrã. */
final class ChannelNumber {
    interface Go {
        void to(int number);
    }

    private static final long WAIT = 2000;

    private final Activity activity;
    private final Go go;
    private final TextView label;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final StringBuilder digits = new StringBuilder();
    private final Runnable confirm = this::confirm;
    private int swallowUp;

    ChannelNumber(Activity activity, FrameLayout root, Go go) {
        this.activity = activity;
        this.go = go;
        label = new TextView(activity);
        label.setTextSize(36);
        label.setTextColor(Color.WHITE);
        label.setBackgroundColor(Color.argb(220, 12, 18, 32));
        int p = Ui.dp(activity, 16);
        label.setPadding(p, p / 2, p, p / 2);
        label.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        // Margem maior: há TVs que cortam as bordas do ecrã.
        lp.setMargins(p, Ui.dp(activity, 40), Ui.dp(activity, 64), p);
        root.addView(label, lp);
    }

    /** Devolve true se a tecla foi usada para o número. */
    boolean key(KeyEvent event) {
        int k = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (!down && k == swallowUp) {
            swallowUp = 0;
            return true;
        }
        int digit = -1;
        if (k >= KeyEvent.KEYCODE_0 && k <= KeyEvent.KEYCODE_9) digit = k - KeyEvent.KEYCODE_0;
        if (k >= KeyEvent.KEYCODE_NUMPAD_0 && k <= KeyEvent.KEYCODE_NUMPAD_9) digit = k - KeyEvent.KEYCODE_NUMPAD_0;
        if (digit >= 0) {
            if (down && event.getRepeatCount() == 0) {
                if (digits.length() >= 5) digits.setLength(0);
                digits.append(digit);
                label.setText(digits);
                label.setVisibility(View.VISIBLE);
                handler.removeCallbacks(confirm);
                handler.postDelayed(confirm, WAIT);
            }
            return true;
        }
        if (digits.length() == 0 || !down) return false;
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER
                || k == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            swallowUp = k;
            confirm();
            return true;
        }
        if (k == KeyEvent.KEYCODE_BACK) {
            swallowUp = k;
            cancel();
            return true;
        }
        return false;
    }

    /** Para telemóvel e tablet, sem teclas numéricas. */
    void ask() {
        cancel();
        EditText input = new EditText(activity);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint("Número do canal");
        new AlertDialog.Builder(activity).setTitle("Ir para o canal").setView(input)
                .setPositiveButton("Ver", (d, w) -> send(input.getText().toString()))
                .setNegativeButton("Cancelar", null).show();
        input.requestFocus();
    }

    void cancel() {
        handler.removeCallbacks(confirm);
        digits.setLength(0);
        label.setVisibility(View.GONE);
    }

    private void confirm() {
        String value = digits.toString();
        cancel();
        send(value);
    }

    private void send(String value) {
        try {
            go.to(Integer.parseInt(value.trim()));
        } catch (NumberFormatException ignored) {
            // vazio ou demasiado grande
        }
    }
}
