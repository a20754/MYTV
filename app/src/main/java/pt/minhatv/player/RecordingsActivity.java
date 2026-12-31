package pt.minhatv.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class RecordingsActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Phone.wrap(base));
    }

    private final List<File> files = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private final List<Portal.Entry> server = new ArrayList<>();
    private Portal portal;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        root.setPadding(Ui.dp(this, 32), Ui.dp(this, 20), Ui.dp(this, 32), Ui.dp(this, 16));
        Ui.text(this, root, "Gravações", 22, Color.WHITE);
        ListView list = new ListView(this);
        root.addView(list, new LinearLayout.LayoutParams(-1, -1));
        setContentView(root);
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> {
            Parental.lock(); // cada gravação de adultos pede o código
            if (i < server.size()) VodActivity.catchup(this, portal, server.get(i));
            else {
                File f = files.get(i - server.size());
                Portal.Entry check = new Portal.Entry("", f.getName(), "");
                check.adult = Parental.isAdultName(f.getName());
                Parental.allow(this, check, () -> options(f));
            }
        });
        Ui.toast(this, "A carregar os canais gravados pelo fornecedor…");
        Ui.background(this, () -> {
            portal = new Store(this).openPortal();
            return portal instanceof XtreamPortal ? ((XtreamPortal) portal).archived() : new ArrayList<Portal.Entry>();
        }, found -> {
            server.addAll(found);
            load();
            if (found.isEmpty()) Ui.toast(this, "O fornecedor não indica canais com gravação");
        }, e -> Ui.toast(this, e.getMessage()));
    }

    @Override
    protected void onStart() {
        super.onStart();
        load();
    }

    private void load() {
        files.clear();
        adapter.clear();
        for (Portal.Entry e : server) adapter.add("↺  " + e + "   (" + e.archive + " dias)");
        File[] found = RecordService.folder(this).listFiles((d, n) -> n.endsWith(".ts"));
        if (found == null) return;
        Arrays.sort(found, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (File f : found) {
            files.add(f);
            boolean now = f.getName().equals(RecordService.current);
            adapter.add((now ? "● A GRAVAR  " : "") + f.getName() + "  (" + f.length() / 1_000_000 + " MB)");
        }
    }

    private void options(File f) {
        boolean now = f.getName().equals(RecordService.current);
        String[] items = {"Ver", now ? "Parar gravação" : "Apagar"};
        new AlertDialog.Builder(this).setTitle(f.getName()).setItems(items, (d, i) -> {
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

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        return Ui.menuKey(this, event) || super.dispatchKeyEvent(event);
    }
}
