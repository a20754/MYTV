package pt.minhatv.player;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Categorias à esquerda, canais ou filmes à direita. */
public class BrowseActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Phone.wrap(base));
    }

    /** Partilhado com o leitor para mudar de canal. */
    static Portal portal;
    static final List<Portal.Entry> entries = new ArrayList<>();
    /** Último canal visto no leitor. */
    static int current;

    private boolean films;
    private TextView title;
    private ArrayAdapter<Portal.Entry> categories;
    private ArrayAdapter<String> items;
    private Portal.Entry category;
    private boolean hasMore, loading;
    private int page, request;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        films = getIntent().getBooleanExtra("films", false);
        entries.clear();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        int pad = Ui.dp(this, 16);
        root.setPadding(pad * 2, pad, pad * 3, pad);
        title = Ui.text(this, root, "A carregar…", 18, Color.WHITE);
        LinearLayout row = new LinearLayout(this);
        root.addView(row, new LinearLayout.LayoutParams(-1, 0, 1));
        ListView left = new ListView(this);
        ListView right = new ListView(this);
        row.addView(left, new LinearLayout.LayoutParams(0, -1, 1));
        row.addView(right, new LinearLayout.LayoutParams(0, -1, 2));
        setContentView(root);

        int layout = android.R.layout.simple_list_item_1;
        categories = new ArrayAdapter<>(this, layout);
        items = new ArrayAdapter<>(this, layout);
        left.setAdapter(categories);
        right.setAdapter(items);

        left.setOnItemClickListener((p, v, i, id) -> Parental.enter(this, categories.getItem(i), () -> {
            category = categories.getItem(i);
            entries.clear();
            items.clear();
            page = 0;
            loading = false;
            request++; // ignora respostas de uma categoria anterior
            loadPage();
        }));
        right.setOnItemClickListener((p, v, i, id) -> {
            if (i >= entries.size()) loadPage();
            else Parental.allow(this, entries.get(i),
                    () -> startActivity(new Intent(this, PlayerActivity.class).putExtra("films", films).putExtra("index", i)));
        });

        Ui.background(this, () -> {
            portal = new Store(this).openPortal();
            return portal.categories(films);
        }, list -> {
            categories.addAll(list);
            title.setText(films ? "Filmes: escolha uma categoria" : "TV: escolha uma categoria");
            left.requestFocus();
        }, this::failed);
    }

    private void failed(Exception e) {
        loading = false;
        title.setText("Erro: " + e.getMessage());
    }

    private void loadPage() {
        if (loading) return;
        loading = true;
        title.setText("A carregar " + category.name + "…");
        final int mine = request, next = page + 1;
        final Portal.Entry c = category;
        Ui.background(this, () -> portal.items(films, c.id, next), result -> {
            if (mine != request) return;
            loading = false;
            page = next;
            hasMore = result.hasMore;
            entries.addAll(result.entries);
            items.clear();
            for (Portal.Entry e : entries) items.add(e.toString());
            if (hasMore) items.add("Carregar mais…");
            String count = result.total > 0 ? String.valueOf(result.total) : entries.size() + (hasMore ? "+" : "");
            String word = "1".equals(count) ? (films ? " filme" : " canal") : (films ? " filmes" : " canais");
            title.setText(c.name + (entries.isEmpty() ? ": vazio" : "   (" + count + word + ")"));
        }, e -> {
            if (mine == request) failed(e);
        });
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        return Ui.menuKey(this, event) || super.dispatchKeyEvent(event);
    }
}
