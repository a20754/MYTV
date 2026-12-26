package pt.minhatv.player;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.view.WindowManager;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;

public class PlayerActivity extends Activity {
    private PlayerView view;
    private ChannelNumber number;
    private ExoPlayer player;
    private boolean films;
    private int index, request, previous = -1;
    private String file;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        films = getIntent().getBooleanExtra("films", false);
        index = getIntent().getIntExtra("index", 0);
        file = getIntent().getStringExtra("file");
        if (file != null) films = true; // gravação: sem mudança de canal
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(android.graphics.Color.BLACK);
        view = new PlayerView(this);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        if (!films) {
            view.setUseController(false);
            // Tocar no ecrã abre a escolha do número.
            View touch = new View(this);
            touch.setOnClickListener(v -> number.ask());
            touch.setOnLongClickListener(v -> {
                channelList();
                return true;
            });
            touch.setFocusable(false);
            root.addView(touch, new FrameLayout.LayoutParams(-1, -1));
        }
        number = new ChannelNumber(this, root, this::goTo);
        setContentView(root);
    }

    /** Ecrã inteiro a sério: sem barra de estado nem botões de navegação. */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) return;
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void goTo(int n) {
        if (player == null) return;
        if (n < 1 || n > BrowseActivity.entries.size()) {
            Ui.toast(this, "Não há canal " + n + " neste grupo");
            return;
        }
        change(n - 1);
    }

    private void change(int i) {
        if (player == null || i == index) return;
        previous = index;
        index = i;
        player.stop();
        play();
    }

    private void channelList() {
        String[] names = new String[BrowseActivity.entries.size()];
        for (int i = 0; i < names.length; i++) names[i] = (i + 1) + "  " + BrowseActivity.entries.get(i).name;
        android.app.AlertDialog d = new android.app.AlertDialog.Builder(this).setTitle("Canais")
                .setSingleChoiceItems(names, index, (dialog, i) -> {
                    dialog.dismiss();
                    change(i);
                }).show();
        d.getListView().setSelection(index);
    }

    private void showProgram() {
        final Portal.Entry e = BrowseActivity.entries.get(index);
        Ui.background(this, () -> BrowseActivity.portal.epg(e), list -> {
            StringBuilder s = new StringBuilder((index + 1) + "  " + e.name);
            java.text.DateFormat hour = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT);
            long now = System.currentTimeMillis() / 1000;
            int shown = 0;
            for (Program p : list) {
                if (p.stop <= now || shown++ == 2) continue;
                s.append('\n').append(hour.format(new java.util.Date(p.start * 1000))).append("  ").append(p.title);
            }
            Ui.toast(this, s.toString());
        }, ex -> Ui.toast(this, e.name));
    }

    @Override
    protected void onStart() {
        super.onStart();
        // Se o Android tiver fechado a app em segundo plano, a lista perdeu-se.
        if (file == null && index >= BrowseActivity.entries.size()) {
            finish();
            return;
        }
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent("Lavf53.32.100")
                .setAllowCrossProtocolRedirects(true);
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this, http)))
                .build();
        player.addListener(new Player.Listener() {
            @Override
            public void onPlayerError(PlaybackException error) {
                Ui.toast(PlayerActivity.this, "Não foi possível reproduzir (" + error.getErrorCodeName() + ")");
            }
        });
        view.setPlayer(player);
        play();
    }

    @Override
    protected void onStop() {
        super.onStop();
        request++;
        number.cancel();
        if (player != null) player.release();
        player = null;
    }

    private void play() {
        if (file != null) {
            player.setMediaItem(MediaItem.fromUri(file.startsWith("http") ? file
                    : android.net.Uri.fromFile(new java.io.File(file)).toString()));
            player.prepare();
            player.play();
            return;
        }
        final Portal.Entry e = BrowseActivity.entries.get(index);
        final int mine = ++request;
        if (!films) BrowseActivity.current = index;
        Ui.toast(this, films ? e.name : (index + 1) + "  " + e.name);
        Ui.background(this, () -> BrowseActivity.portal.streamUrl(films, e), url -> {
            if (mine != request || player == null) return;
            player.setMediaItem(MediaItem.fromUri(url));
            player.prepare();
            player.play();
        }, ex -> Ui.toast(this, ex.getMessage()));
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int k = event.getKeyCode();
        if (!films && number.key(event)) return true;
        if (!films && k == KeyEvent.KEYCODE_DPAD_RIGHT && !BrowseActivity.entries.isEmpty()) {
            if (event.getAction() == KeyEvent.ACTION_UP) {
                VodActivity.catchup(this, BrowseActivity.portal, BrowseActivity.entries.get(index));
            }
            return true;
        }
        if (!films && player != null && !BrowseActivity.entries.isEmpty()) {
            boolean ok = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER;
            boolean info = k == KeyEvent.KEYCODE_INFO || k == KeyEvent.KEYCODE_MENU;
            // VOLTAR: regressa uma vez ao canal anterior; a seguir sai.
            boolean back = k == KeyEvent.KEYCODE_BACK && previous >= 0;
            if (ok || info || back) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    if (ok) channelList();
                    else if (info) showProgram();
                    else {
                        change(previous);
                        previous = -1;
                    }
                }
                return true;
            }
        }
        int step = 0;
        if (!films) {
            if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_CHANNEL_UP) step = 1;
            if (k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_CHANNEL_DOWN) step = -1;
        }
        if (step != 0 && !BrowseActivity.entries.isEmpty() && player != null) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                int n = BrowseActivity.entries.size();
                number.cancel();
                change((index + step + n) % n);
            }
            return true;
        }
        return view.dispatchKeyEvent(event) || super.dispatchKeyEvent(event);
    }
}
