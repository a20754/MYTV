package pt.minhatv.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Guia de TV: pré-visualização, programa atual e seguinte, e opções do canal. */
public class LiveActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Phone.wrap(base));
    }

    private static final String FAVORITES = "★ Favoritos";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService guideWorker = Executors.newFixedThreadPool(2);
    private final Map<String, List<Program>> guide = new HashMap<>();
    private final Map<String, Long> fetched = new HashMap<>();
    private final Set<String> fetching = new HashSet<>();
    private final List<Portal.Entry> channels = new ArrayList<>();
    private final List<Portal.Entry> categories = new ArrayList<>();

    private Store store;
    private Portal portal;
    private PlayerView preview;
    private ExoPlayer player;
    private TextView groupButton, infoTitle, infoTime, infoText;
    private ListView list;
    private LinearLayout panel;
    private View side;
    private ChannelNumber number;
    private boolean returning;
    private Rows rows;
    private android.widget.ProgressBar progress;
    private Portal.Entry selected;
    private String playingId = "";
    private int request, streamRequest;
    private String groupName = "";
    private Reconnect reconnect;
    private boolean started;

    private final Runnable previewSelected = () -> startPreview(selected);
    private final Runnable loadVisible = this::loadGuide;
    private final Runnable clock = new Runnable() {
        @Override
        public void run() {
            loadGuide();
            rows.notifyDataSetChanged();
            showInfo();
            ui.postDelayed(this, 60000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        store = new Store(this);
        int pad = Ui.dp(this, 10);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);
        LinearLayout col = new LinearLayout(this);
        col.setPadding(Ui.dp(this, 32), Ui.dp(this, 20), Ui.dp(this, 32), Ui.dp(this, 16)); // margem para TVs que cortam as bordas
        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout leftCol = new LinearLayout(this);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        col.addView(leftCol, new LinearLayout.LayoutParams(0, -1, 1));
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(pad, 0, 0, 0);
        col.addView(info, new LinearLayout.LayoutParams(0, -1, 1));
        android.widget.TextClock time = new android.widget.TextClock(this);
        time.setFormat24Hour("HH:mm  |  EEE, d MMM");
        time.setFormat12Hour("HH:mm  |  EEE, d MMM");
        time.setTextColor(Color.WHITE);
        time.setTextSize(20);
        time.setIncludeFontPadding(false);
        time.setGravity(android.view.Gravity.END);
        info.addView(time);
        preview = new PlayerView(this);
        preview.setUseController(false);
        preview.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS);
        preview.setBackgroundColor(Color.BLACK);
        preview.setFocusable(false);
        FrameLayout video = new FrameLayout(this);
        video.addView(preview, new FrameLayout.LayoutParams(-1, -1));
        // Camada por cima do vídeo: tocar na pré-visualização abre o ecrã inteiro.
        View touch = new View(this);
        touch.setOnClickListener(v -> {
            if (selected != null) fullScreen(selected);
        });
        touch.setFocusable(false);
        video.addView(touch, new FrameLayout.LayoutParams(-1, -1));
        // Pré-visualização pequena (16:9, 32% da altura) para o guia ficar mais acima.
        int videoHeight = Math.round(Math.min(getResources().getDisplayMetrics().heightPixels,
                getResources().getDisplayMetrics().widthPixels) * 0.34f);
        LinearLayout.LayoutParams videoSize = new LinearLayout.LayoutParams(videoHeight * 16 / 9, videoHeight);
        videoSize.gravity = android.view.Gravity.START; // encostada à lista
        videoSize.topMargin = Ui.dp(this, 6);
        info.addView(video, videoSize);
        infoTitle = Ui.text(this, info, "A carregar…", 26, Color.WHITE);
        infoTime = Ui.text(this, info, "", 21, Ui.ACCENT);
        progress = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        info.addView(progress, new LinearLayout.LayoutParams(-1, Ui.dp(this, 6)));
        infoText = Ui.text(this, info, "", 19, Color.LTGRAY);
        infoText.setMaxLines(14);

        LinearLayout bar = new LinearLayout(this);
        leftCol.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        groupButton = Ui.button(this, bar, "Grupo", this::chooseGroup);
        groupButton.setLayoutParams(new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 3));
        View go = Ui.button(this, bar, "Nº do canal", () -> number.ask());
        go.setLayoutParams(new LinearLayout.LayoutParams(0, Ui.dp(this, 52), 1));
        list = new ListView(this);
        leftCol.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        list.setSelector(new android.graphics.drawable.ColorDrawable(Color.argb(110, 252, 163, 17)));
        rows = new Rows();
        list.setAdapter(rows);

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.rgb(24, 33, 56));
        panel.setPadding(pad, pad, pad, pad);
        panel.setClickable(true);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(panel);
        FrameLayout.LayoutParams right = new FrameLayout.LayoutParams(Ui.dp(this, 300), -1);
        right.gravity = android.view.Gravity.END;
        // Esconde-se o contentor inteiro: vazio e visível, apanhava os toques à direita.
        side = scroll;
        side.setVisibility(View.GONE);
        root.addView(scroll, right);
        number = new ChannelNumber(this, root, this::goTo);
        setContentView(root);

        list.setOnItemClickListener((p, v, i, id) -> {
            Portal.Entry e = channels.get(i);
            // Primeiro toque: pré-visualizar. Segundo toque no mesmo canal: ecrã inteiro.
            Parental.allow(this, e, () -> {
                if (e.id.equals(playingId)) fullScreen(e);
                else {
                    rows.notifyDataSetChanged();
                    select(e);
                    startPreview(e);
                }
            });
        });
        list.setOnItemLongClickListener((p, v, i, id) -> {
            select(channels.get(i));
            openPanel();
            return true;
        });
        list.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> p, View v, int i, long id) {
                select(channels.get(i));
                ui.removeCallbacks(previewSelected);
                ui.postDelayed(previewSelected, 500);
            }

            @Override
            public void onNothingSelected(AdapterView<?> p) {
            }
        });
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView v, int state) {
            }

            @Override
            public void onScroll(AbsListView v, int first, int count, int total) {
                ui.removeCallbacks(loadVisible);
                ui.postDelayed(loadVisible, 500);
            }
        });

        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }

        Ui.background(this, () -> {
            portal = store.openPortal();
            return portal.categories(false);
        }, result -> {
            BrowseActivity.portal = portal;
            categories.add(new Portal.Entry(FAVORITES, FAVORITES, ""));
            categories.addAll(result);
            // Nunca abre sozinho num grupo de adultos.
            Portal.Entry start = categories.get(0);
            for (int i = 1; store.favorites().length() == 0 && i < categories.size(); i++) {
                if (!categories.get(i).adult) {
                    start = categories.get(i);
                    break;
                }
            }
            openGroup(start);
        }, this::failed);
    }

    private void failed(Exception e) {
        infoTitle.setText("Não foi possível carregar");
        infoText.setText(e.getMessage());
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent("Lavf53.32.100")
                .setAllowCrossProtocolRedirects(true);
        player = new ExoPlayer.Builder(this, Playback.renderers(this))
                .setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this, http)))
                .build();
        reconnect = new Reconnect(player, this::restartPreview,
                () -> Ui.toast(this, "Sem sinal: " + reconnect.reason + ". A tentar ligar…"));
        player.addListener(reconnect);
        preview.setPlayer(player);
        ui.post(clock);
        // De volta do ecrã inteiro: fica no canal que se estava a ver.
        if (returning) {
            returning = false;
            int i = BrowseActivity.current;
            if (i >= 0 && i < channels.size()) show(i);
        } else if (selected != null) {
            startPreview(selected);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        started = false;
        if (reconnect != null) reconnect.cancel();
        number.cancel();
        ui.removeCallbacksAndMessages(null);
        fetching.clear();
        streamRequest++;
        playingId = "";
        if (player != null) player.release();
        player = null;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        guideWorker.shutdownNow();
    }

    private void chooseGroup() {
        if (categories.isEmpty()) return;
        String[] names = new String[categories.size()];
        for (int i = 0; i < names.length; i++) names[i] = categories.get(i).toString();
        new AlertDialog.Builder(this).setTitle("País / grupo")
                .setItems(names, (d, i) -> Parental.enter(this, categories.get(i), () -> openGroup(categories.get(i)))).show();
    }

    private void openGroup(Portal.Entry group) {
        groupName = group.name;
        groupButton.setText("Grupo: " + groupName);
        final int mine = ++request;
        if (group.id.equals(FAVORITES)) {
            List<Portal.Entry> out = new ArrayList<>();
            JSONArray a = store.favorites();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                Portal.Entry f = new Portal.Entry(o.optString("id"), o.optString("name"), o.optString("data"));
                f.logo = o.optString("logo");
                f.archive = o.optInt("archive");
                f.adult = o.optBoolean("adult") || Parental.isAdultName(f.name);
                out.add(f);
            }
            showChannels(out);
            return;
        }
        Ui.background(this, () -> portal.items(false, group.id, 1), result -> {
            if (mine == request) showChannels(result.entries);
        }, e -> {
            if (mine == request) failed(e);
        });
    }

    private void showChannels(List<Portal.Entry> result) {
        channels.clear();
        channels.addAll(result);
        groupButton.setText("Grupo: " + groupName + "   (" + channels.size()
                + (channels.size() == 1 ? " canal)" : " canais)"));
        rows.notifyDataSetChanged();
        list.setSelection(0);
        list.requestFocus();
        selected = channels.isEmpty() ? null : channels.get(0);
        showInfo();
        if (channels.isEmpty()) infoTitle.setText("Sem canais neste grupo");
        ui.postDelayed(loadVisible, 300);
    }

    private void select(Portal.Entry e) {
        selected = e;
        showInfo();
        fetch(e);
    }

    /** Pede o guia só dos canais visíveis. */
    private void loadGuide() {
        if (!started) return;
        int first = list.getFirstVisiblePosition();
        for (int i = first; i < Math.min(channels.size(), first + list.getChildCount() + 1); i++) {
            fetch(channels.get(i));
        }
    }

    private void fetch(Portal.Entry e) {
        Long when = fetched.get(e.id);
        if (portal == null || guideWorker.isShutdown() || fetching.contains(e.id)
                || (when != null && System.currentTimeMillis() - when < 10 * 60000)) return;
        fetching.add(e.id);
        guideWorker.execute(() -> {
            List<Program> result;
            try {
                result = portal.epg(e);
            } catch (Exception ex) {
                result = new ArrayList<>();
            }
            final List<Program> found = result;
            ui.post(() -> {
                fetching.remove(e.id);
                fetched.put(e.id, System.currentTimeMillis());
                guide.put(e.id, found);
                rows.notifyDataSetChanged();
                showInfo();
            });
        });
    }

    private List<Program> upcoming(Portal.Entry e) {
        List<Program> out = new ArrayList<>();
        List<Program> all = guide.get(e.id);
        long now = System.currentTimeMillis() / 1000;
        for (int i = 0; all != null && i < all.size(); i++) {
            if (all.get(i).stop > now) out.add(all.get(i));
        }
        return out;
    }

    private static String hour(long seconds) {
        return new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(seconds * 1000));
    }

    private void showInfo() {
        if (selected == null) {
            infoTitle.setText("");
            infoTime.setText("");
            infoText.setText("");
            return;
        }
        if (Parental.locked(selected)) {
            infoTitle.setText("🔒 Canal bloqueado");
            infoTime.setText("");
            progress.setProgress(0);
            infoText.setText("Carregue em OK e escreva o código.");
            return;
        }
        List<Program> next = upcoming(selected);
        infoTitle.setText(selected.name);
        if (next.isEmpty()) {
            infoTime.setText("");
            progress.setProgress(0);
            infoText.setText(guide.containsKey(selected.id) ? "Sem guia para este canal" : "");
            return;
        }
        Program p = next.get(0);
        infoTime.setText(hour(p.start) + " - " + hour(p.stop) + "  " + p.title);
        long now = System.currentTimeMillis() / 1000;
        progress.setProgress((int) Math.max(0, (now - p.start) * 100 / Math.max(1, p.stop - p.start)));
        StringBuilder later = new StringBuilder();
        for (int i = 1; i < Math.min(6, next.size()); i++) {
            later.append('\n').append(hour(next.get(i).start)).append("  ").append(next.get(i).title);
        }
        String about = p.description.length() > 140 ? p.description.substring(0, 140) + "…" : p.description;
        infoText.setText((later.length() > 0 ? later.substring(1) + "\n\n" : "") + about);
    }

    /** Volta a ligar o canal da pré-visualização com um endereço novo. */
    private void restartPreview() {
        final Portal.Entry e = selected;
        final int mine = streamRequest;
        if (e == null || !started || !e.id.equals(playingId)) return;
        Ui.background(this, () -> portal.streamUrl(false, e), url -> {
            if (mine != streamRequest || player == null) return;
            player.stop();
            player.setMediaItem(MediaItem.fromUri(url));
            player.prepare();
            player.play();
        }, ex -> {
            if (mine == streamRequest) reconnect.schedule();
        });
    }

    private void startPreview(Portal.Entry e) {
        if (e == null || !started || e.id.equals(playingId)) return;
        reconnect.cancel();
        if (Parental.locked(e)) {
            streamRequest++;
            playingId = "";
            if (player != null) {
                player.stop();
                player.clearMediaItems();
            }
            return;
        }
        if (!e.adult) Parental.lock();
        playingId = e.id;
        final int mine = ++streamRequest;
        if (player != null) {
            player.stop();
            player.clearMediaItems(); // não deixa a imagem do canal anterior no ecrã
        }
        Ui.background(this, () -> portal.streamUrl(false, e), url -> {
            if (mine != streamRequest || player == null) return;
            player.setMediaItem(MediaItem.fromUri(url));
            player.prepare();
            player.play();
        }, ex -> {
            if (mine != streamRequest) return;
            playingId = "";
            Ui.toast(this, ex.getMessage());
        });
    }

    private void fullScreen(Portal.Entry e) {
        if (Parental.locked(e)) {
            Parental.ask(this, () -> fullScreen(e), null);
            return;
        }
        int index = channels.indexOf(e);
        if (index < 0) return;
        ui.removeCallbacks(previewSelected);
        BrowseActivity.entries.clear();
        BrowseActivity.entries.addAll(channels);
        BrowseActivity.current = index;
        returning = true;
        // Liberta a ligação antes de o leitor pedir outra (há contas com uma só).
        streamRequest++;
        playingId = "";
        if (player != null) player.stop();
        startActivity(new Intent(this, PlayerActivity.class).putExtra("index", index));
    }

    /** Número tal como aparece na lista do grupo aberto. */
    private void goTo(int n) {
        if (n < 1 || n > channels.size()) {
            Ui.toast(this, "Não há canal " + n + " neste grupo");
            return;
        }
        show(n - 1);
    }

    private void show(int i) {
        Portal.Entry e = channels.get(i);
        ui.removeCallbacks(previewSelected);
        list.requestFocus();
        list.setSelection(i);
        select(e);
        startPreview(e);
    }

    private void openPanel() {
        final Portal.Entry e = selected;
        if (e == null) return;
        if (Parental.locked(e)) {
            Parental.ask(this, this::openPanel, null);
            return;
        }
        ui.removeCallbacks(previewSelected);
        panel.removeAllViews();
        Ui.text(this, panel, e.name, 18, Ui.ACCENT);
        View first = Ui.button(this, panel, "Ecrã inteiro", () -> {
            closePanel();
            fullScreen(e);
        });
        Ui.button(this, panel, RecordService.current == null ? "● Gravar" : "■ Parar gravação", () -> {
            closePanel();
            record(e);
        });
        Ui.button(this, panel, "Lembrete", () -> {
            closePanel();
            reminder(e);
        });
        Ui.button(this, panel, store.isFavorite(e.id) ? "Retirar dos favoritos" : "★ Adicionar aos favoritos", () -> {
            closePanel();
            try {
                Ui.toast(this, store.toggleFavorite(e) ? "Adicionado aos favoritos" : "Retirado dos favoritos");
                rows.notifyDataSetChanged();
            } catch (Exception ex) {
                Ui.toast(this, ex.getMessage());
            }
        });
        Ui.button(this, panel, "Gravações do servidor", () -> {
            closePanel();
            VodActivity.catchup(this, portal, e);
        });
        Ui.button(this, panel, "Fechar", this::closePanel);
        side.setVisibility(View.VISIBLE);
        first.requestFocus();
    }

    private void closePanel() {
        side.setVisibility(View.GONE);
        list.requestFocus();
    }

    private void record(Portal.Entry e) {
        if (RecordService.current != null) {
            RecordService.requestStop();
            Ui.toast(this, "A parar a gravação…");
            return;
        }
        List<Program> next = upcoming(e);
        List<String> labels = new ArrayList<>();
        List<Integer> minutes = new ArrayList<>();
        if (!next.isEmpty()) {
            int left = (int) ((next.get(0).stop - System.currentTimeMillis() / 1000) / 60) + 2;
            labels.add("Até ao fim do programa (" + hour(next.get(0).stop) + ")");
            minutes.add(left);
        }
        for (int m : new int[]{30, 60, 120}) {
            labels.add(m + " minutos");
            minutes.add(m);
        }
        new AlertDialog.Builder(this).setTitle("Gravar agora")
                .setItems(labels.toArray(new String[0]), (d, i) -> {
                    // A pré-visualização é parada para não ocupar outra ligação ao fornecedor.
                    ui.removeCallbacks(previewSelected);
                    streamRequest++;
                    playingId = "";
                    if (reconnect != null) reconnect.cancel();
                    if (player != null) {
                        player.stop();
                        player.clearMediaItems(); // apaga a última imagem
                    }
                    Ui.background(this, () -> portal.streamUrl(false, e), url -> {
                        startService(new Intent(this, RecordService.class)
                                .putExtra("url", url).putExtra("name", e.name).putExtra("minutes", (int) minutes.get(i)));
                        Ui.toast(this, "A gravar. Veja em Gravações.");
                    }, ex -> Ui.toast(this, ex.getMessage()));
                }).show();
    }

    private void reminder(Portal.Entry e) {
        final List<Program> later = new ArrayList<>();
        long now = System.currentTimeMillis() / 1000;
        for (Program p : upcoming(e)) if (p.start > now) later.add(p);
        if (later.isEmpty()) {
            Ui.toast(this, "O guia não tem próximos programas para este canal");
            return;
        }
        String[] labels = new String[later.size()];
        for (int i = 0; i < labels.length; i++) {
            Program p = later.get(i);
            labels[i] = (Reminders.has(this, e.name, p.start) ? "✓ " : "") + hour(p.start) + "  " + p.title;
        }
        new AlertDialog.Builder(this).setTitle("Lembrar-me de").setItems(labels, (d, i) -> {
            try {
                Ui.toast(this, Reminders.toggle(this, e.name, later.get(i))
                        ? "Lembrete criado" : "Lembrete retirado");
            } catch (Exception ex) {
                Ui.toast(this, ex.getMessage());
            }
        }).show();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (Ui.menuKey(this, event)) return true;
        int k = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (side.getVisibility() != View.VISIBLE && number.key(event)) return true;
        if (k == KeyEvent.KEYCODE_DPAD_LEFT && side.getVisibility() != View.VISIBLE && list.hasFocus()) {
            if (!down) chooseGroup();
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_RIGHT && side.getVisibility() != View.VISIBLE && list.hasFocus()
                && selected != null) {
            if (!down) VodActivity.catchup(this, portal, selected);
            return true;
        }
        if (k == KeyEvent.KEYCODE_MENU) {
            if (down) openPanel();
            return true;
        }
        if (k == KeyEvent.KEYCODE_BACK && side.getVisibility() == View.VISIBLE) {
            if (!down) closePanel();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    /** Uma linha por canal: nome, programa atual e seguinte. */
    private final class Rows extends BaseAdapter {
        @Override
        public int getCount() {
            return channels.size();
        }

        @Override
        public Object getItem(int i) {
            return channels.get(i);
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View old, ViewGroup parent) {
            LinearLayout row = (LinearLayout) old;
            if (row == null) {
                row = new LinearLayout(LiveActivity.this);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                int v = Ui.dp(LiveActivity.this, 8);
                row.setPadding(v, v, v, v);
                TextView n = new TextView(LiveActivity.this);
                n.setTextColor(Color.LTGRAY);
                n.setTextSize(17);
                row.addView(n, new LinearLayout.LayoutParams(Ui.dp(LiveActivity.this, 40), -2));
                row.addView(new android.widget.ImageView(LiveActivity.this),
                        new LinearLayout.LayoutParams(Ui.dp(LiveActivity.this, 48), Ui.dp(LiveActivity.this, 30)));
                TextView t = new TextView(LiveActivity.this);
                t.setTextColor(Color.WHITE);
                t.setTextSize(19);
                t.setSingleLine(true);
                t.setEllipsize(TextUtils.TruncateAt.END);
                t.setPadding(v, 0, 0, 0);
                row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            }
            Portal.Entry e = channels.get(i);
            List<Program> next = upcoming(e);
            ((TextView) row.getChildAt(0)).setText(String.valueOf(i + 1));
            Img.load((android.widget.ImageView) row.getChildAt(1), e.logo);
            ((TextView) row.getChildAt(2)).setText((store.isFavorite(e.id) ? "★ " : "") + (e.archive > 0 ? "↺ " : "")
                    + e.name + (next.isEmpty() ? "" : "  - " + next.get(0).title));
            if (Parental.locked(e)) {
                ((android.widget.ImageView) row.getChildAt(1)).setVisibility(View.INVISIBLE);
                ((TextView) row.getChildAt(2)).setText("🔒 " + e.name);
            } else ((android.widget.ImageView) row.getChildAt(1)).setVisibility(View.VISIBLE);
            return row;
        }
    }
}
