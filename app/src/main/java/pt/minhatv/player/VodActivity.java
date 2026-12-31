package pt.minhatv.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** Filmes e séries (Xtream): categorias, capas e informação. */
public class VodActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Phone.wrap(base));
    }

    private XtreamPortal portal;
    private boolean series;
    private ArrayAdapter<Portal.Entry> categories, items;
    private ImageView cover, back;
    private TextView title, info, header;
    private Portal.Entry selected;
    private int request;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        series = getIntent().getBooleanExtra("series", false);
        LinearLayout root = new LinearLayout(this);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(this, 32), Ui.dp(this, 20), Ui.dp(this, 44), Ui.dp(this, 20));
        ListView left = new ListView(this);
        root.addView(left, new LinearLayout.LayoutParams(0, -1, 2));
        GridView grid = new GridView(this);
        grid.setNumColumns(4);
        grid.setDrawSelectorOnTop(true);
        grid.setSelector(new android.graphics.drawable.ColorDrawable(Color.argb(90, 25, 211, 240)));
        LinearLayout middle = new LinearLayout(this);
        middle.setOrientation(LinearLayout.VERTICAL);
        root.addView(middle, new LinearLayout.LayoutParams(0, -1, 5));
        header = Ui.text(this, middle, "", 18, Color.WHITE);
        middle.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        cover = new ImageView(this);
        side.addView(cover, new LinearLayout.LayoutParams(-1, Ui.dp(this, 240)));
        title = Ui.text(this, side, "A carregar…", 18, Ui.ACCENT);
        info = Ui.text(this, side, "", 13, Color.LTGRAY);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(side);
        root.addView(scroll, new LinearLayout.LayoutParams(0, -1, 3));
        android.widget.FrameLayout screen = new android.widget.FrameLayout(this);
        screen.setBackgroundColor(Ui.BG);
        back = new ImageView(this);
        back.setScaleType(ImageView.ScaleType.CENTER_CROP);
        back.setAlpha(0.3f);
        screen.addView(back);
        root.setBackgroundColor(Color.TRANSPARENT);
        screen.addView(root);
        setContentView(screen);
        Ui.button(this, side, "▶  Ver", () -> {
            if (selected != null) play(selected);
        });

        categories = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        items = new ArrayAdapter<Portal.Entry>(this, 0) {
            @Override
            public View getView(int i, View old, ViewGroup parent) {
                LinearLayout cell = (LinearLayout) old;
                if (cell == null) {
                    cell = new LinearLayout(VodActivity.this);
                    cell.setOrientation(LinearLayout.VERTICAL);
                    int p = Ui.dp(VodActivity.this, 5);
                    cell.setPadding(p, p, p, p);
                    ImageView image = new ImageView(VodActivity.this);
                    image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    image.setBackgroundColor(Color.rgb(32, 45, 74));
                    cell.addView(image, new LinearLayout.LayoutParams(-1, Ui.dp(VodActivity.this, 160)));
                    TextView name = new TextView(VodActivity.this);
                    name.setTextColor(Color.WHITE);
                    name.setTextSize(12);
                    name.setSingleLine(true);
                    name.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    cell.addView(name);
                }
                Img.load((ImageView) cell.getChildAt(0), getItem(i).logo);
                ((TextView) cell.getChildAt(1)).setText(getItem(i).name);
                return cell;
            }
        };
        left.setAdapter(categories);
        grid.setAdapter(items);
        left.setOnItemClickListener((p, v, i, id) ->
                Parental.enter(this, categories.getItem(i), () -> open(categories.getItem(i))));
        grid.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> p, View v, int i, long id) {
                show(items.getItem(i));
            }

            @Override
            public void onNothingSelected(AdapterView<?> p) {
            }
        });
        // Toque: o primeiro mostra a informação, o segundo abre.
        grid.setOnItemClickListener((p, v, i, id) -> {
            Portal.Entry e = items.getItem(i);
            if (e != selected) show(e);
            else play(e);
        });
        Ui.background(this, () -> {
            portal = (XtreamPortal) new Store(this).openPortal();
            return series ? portal.seriesCategories() : portal.categories(true);
        }, list -> {
            categories.addAll(list);
            title.setText("Escolha uma categoria");
            for (Portal.Entry c : list) {
                if (c.adult || Portal.RECENT.equals(c.id) && list.size() > 1) continue;
                open(c);
                break;
            }
            left.requestFocus();
        }, e -> title.setText(e.getMessage()));
    }

    private void open(Portal.Entry c) {
        final int mine = ++request;
        items.clear();
        selected = null;
        title.setText("A carregar…");
        header.setText(c.name);
        Ui.background(this, () -> series ? portal.series(c.id) : portal.items(true, c.id, 1).entries, list -> {
            if (mine != request) return;
            items.addAll(list);
            String word = series ? (list.size() == 1 ? " série)" : " séries)") : (list.size() == 1 ? " filme)" : " filmes)");
            header.setText(c.name + "   (" + list.size() + word);
            title.setText(c.name);
        }, e -> title.setText(e.getMessage()));
    }

    private void show(Portal.Entry e) {
        selected = e;
        title.setText(e.name);
        info.setText(e.info);
        Img.load(cover, e.logo);
        Img.load(back, e.backdrop);
        if (!series && e.info.isEmpty()) {
            Ui.background(this, () -> portal.filmInfo(e), text -> {
                e.info = text;
                if (selected == e) {
                    info.setText(text);
                    Img.load(back, e.backdrop);
                }
            }, x -> { });
        }
    }

    private void play(Portal.Entry e) {
        if (Parental.locked(e)) {
            Parental.ask(this, () -> play(e), null);
            return;
        }
        if (!series) {
            watch(this, portal.streamUrl(true, e));
            return;
        }
        Ui.background(this, () -> portal.episodes(e.id),
                list -> pick(this, e.name, list, x -> watch(this, portal.episodeUrl(x))),
                x -> Ui.toast(this, x.getMessage()));
    }

    static void watch(Activity a, String url) {
        a.startActivity(new Intent(a, PlayerActivity.class).putExtra("file", url));
    }

    private static void pick(Activity a, String heading, List<Portal.Entry> list, Ui.Done<Portal.Entry> then) {
        if (list.isEmpty()) {
            Ui.toast(a, "Sem conteúdo disponível");
            return;
        }
        ArrayAdapter<Portal.Entry> adapter = new ArrayAdapter<>(a, android.R.layout.simple_list_item_1, list);
        new AlertDialog.Builder(a).setTitle(heading).setAdapter(adapter, (d, i) -> then.accept(list.get(i))).show();
    }

    static void catchup(Activity a, Portal portal, Portal.Entry channel) {
        if (Parental.locked(channel)) {
            Parental.ask(a, () -> catchup(a, portal, channel), null);
            return;
        }
        if (!(portal instanceof XtreamPortal) || channel.archive < 1) {
            Ui.toast(a, "Este canal não tem gravações no servidor");
            return;
        }
        Ui.background(a, () -> ((XtreamPortal) portal).catchup(channel),
                list -> pick(a, channel.name, list, x -> watch(a, x.data)),
                e -> Ui.toast(a, e.getMessage()));
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        return Ui.menuKey(this, event) || super.dispatchKeyEvent(event);
    }
}
