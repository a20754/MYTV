package pt.minhatv.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Gravações no estilo de um guia: dias à esquerda, gravações do dia à direita. */
public class RecordingsActivity extends Activity {
    private static final Locale PT = new Locale("pt", "PT");
    private static final Pattern NAME = Pattern.compile("(.*) (\\d{4}-\\d{2}-\\d{2} \\d{2}-\\d{2}-\\d{2})\\.ts");
    private static final int PANEL = Color.rgb(20, 62, 150), CYAN = Color.rgb(30, 190, 245);

    private static final class Rec {
        File file;
        String title;
        Date date;
    }

    private final TreeMap<String, List<Rec>> days = new TreeMap<>();
    private LinearLayout dayBox, recBox;
    private ScrollView dayScroll;
    private View dayView;
    private String day = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(16, 30, 110), Color.rgb(20, 90, 185)}));
        int pad = Ui.dp(this, 20);
        root.setPadding(pad, pad, pad, pad);

        LinearLayout left = column();
        left.setBackgroundColor(PANEL);
        TextView back = label(left, "↩  |  Gravações", 22);
        back.setPadding(pad, pad, pad / 2, pad);
        back.setOnClickListener(v -> finish());
        dayBox = column();
        dayScroll = new ScrollView(this);
        dayScroll.addView(dayBox);
        left.addView(dayScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(left, new LinearLayout.LayoutParams(0, -1, 3));

        recBox = column();
        recBox.setPadding(pad, pad, pad, pad);
        ScrollView recScroll = new ScrollView(this);
        recScroll.addView(recBox);
        root.addView(recScroll, new LinearLayout.LayoutParams(0, -1, 7));
        setContentView(root);
    }

    @Override
    protected void onStart() {
        super.onStart();
        load();
    }

    private void load() {
        days.clear();
        File[] found = RecordService.folder(this).listFiles((d, n) -> n.endsWith(".ts"));
        if (found != null) {
            for (File f : found) {
                Rec r = new Rec();
                r.file = f;
                Matcher m = NAME.matcher(f.getName());
                boolean ok = m.matches();
                r.title = ok ? m.group(1) : f.getName();
                r.date = ok ? new SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.ROOT)
                        .parse(m.group(2), new ParsePosition(0)) : null;
                if (r.date == null) r.date = new Date(f.lastModified());
                String key = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(r.date);
                if (!days.containsKey(key)) days.put(key, new ArrayList<>());
                days.get(key).add(r);
            }
        }
        dayBox.removeAllViews();
        dayView = null;
        if (days.isEmpty()) {
            recBox.removeAllViews();
            label(recBox, "Ainda não há gravações", 18).setFocusable(false);
            return;
        }
        if (!days.containsKey(day)) day = days.lastKey();
        for (Map.Entry<String, List<Rec>> e : days.entrySet()) addDay(e.getKey(), e.getValue().get(0).date);
        showDay();
        final View current = dayView;
        current.post(() -> {
            current.requestFocus();
            dayScroll.scrollTo(0, current.getTop() - dayScroll.getHeight() / 2);
        });
    }

    private void addDay(String key, Date date) {
        TextView t = label(dayBox, new SimpleDateFormat("EEEE\nMMMM d", PT).format(date), 16);
        t.setId(View.generateViewId());
        t.setPadding(Ui.dp(this, 24), Ui.dp(this, 8), 0, Ui.dp(this, 8));
        t.setTag(key);
        paintDay(t);
        if (key.equals(day)) dayView = t;
        t.setOnFocusChangeListener((v, focus) -> {
            if (focus) select(v);
            paintDay(v);
        });
        t.setOnClickListener(this::select);
    }

    private void select(View v) {
        if (v == dayView) return;
        View old = dayView;
        dayView = v;
        day = (String) v.getTag();
        if (old != null) paintDay(old);
        paintDay(v);
        showDay();
    }

    private void paintDay(View v) {
        GradientDrawable d = new GradientDrawable();
        float r = Ui.dp(this, 40);
        d.setCornerRadii(new float[]{0, 0, r, r, r, r, 0, 0});
        d.setColor(v.isFocused() ? CYAN : v.getTag().equals(day) ? Color.rgb(30, 120, 215) : Color.TRANSPARENT);
        v.setBackground(d);
    }

    private void showDay() {
        recBox.removeAllViews();
        List<Rec> list = days.get(day);
        java.util.Collections.sort(list, (a, b) -> a.date.compareTo(b.date));
        TextView header = label(recBox, new SimpleDateFormat("d 'de' MMMM", PT).format(list.get(0).date), 22);
        header.setFocusable(false);
        for (Rec r : list) addRec(r);
    }

    private void addRec(Rec r) {
        boolean now = r.file.getName().equals(RecordService.current);
        LinearLayout row = new LinearLayout(this);
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        row.setFocusable(true);
        row.setNextFocusLeftId(dayView.getId());
        TextView time = text(new SimpleDateFormat("HH:mm", PT).format(r.date), 16);
        row.addView(time, new LinearLayout.LayoutParams(Ui.dp(this, 62), -2));
        TextView icon = text(now ? "REC" : "▶", now ? 12 : 16);
        icon.setTextColor(now ? Color.rgb(255, 90, 90) : Color.WHITE);
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 36), -2));
        LinearLayout body = column();
        body.addView(text(r.title, 17));
        TextView info = text((now ? "A gravar agora · " : "Gravado · ") + r.file.length() / 1_000_000
                + " MB\nPrima OK para ver" + (now ? " ou parar a gravação." : " ou apagar."), 13);
        info.setVisibility(View.GONE);
        body.addView(info);
        row.addView(body, new LinearLayout.LayoutParams(0, -2, 1));
        row.setOnFocusChangeListener((v, focus) -> {
            GradientDrawable d = new GradientDrawable();
            d.setColor(focus ? CYAN : Color.TRANSPARENT);
            d.setCornerRadius(Ui.dp(this, 4));
            v.setBackground(d);
            info.setVisibility(focus ? View.VISIBLE : View.GONE);
        });
        row.setOnClickListener(v -> options(r));
        recBox.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void options(Rec r) {
        File f = r.file;
        boolean now = f.getName().equals(RecordService.current);
        String[] items = {"Ver", now ? "Parar gravação" : "Apagar"};
        new AlertDialog.Builder(this).setTitle(r.title).setItems(items, (d, i) -> {
            if (i == 0) {
                startActivity(new Intent(this, PlayerActivity.class).putExtra("file", f.getAbsolutePath()));
            } else if (now) {
                RecordService.requestStop();
                Ui.toast(this, "A parar…");
            } else {
                f.delete();
                load();
            }
        }).show();
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView text(String value, int size) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        return t;
    }

    private TextView label(LinearLayout parent, String value, int size) {
        TextView t = text(value, size);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setFocusable(true);
        parent.addView(t, new LinearLayout.LayoutParams(-1, -2));
        return t;
    }
}
