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
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Phone.wrap(base));
    }

    private PlayerView view;
    private ChannelNumber number;
    private ExoPlayer player;
    private boolean films;
    private int index, request, previous = -1;
    private Reconnect reconnect;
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
            // Telemóvel: o toque mostra as setas; na TV continua a pedir o número.
            touch.setOnClickListener(v -> {
                if (Phone.is(getApplicationContext())) toggleArrows();
                else number.ask();
            });
            touch.setOnLongClickListener(v -> {
                channelList();
                return true;
            });
            // Telemóvel: deslizar para cima ou para baixo muda de canal.
            android.view.GestureDetector swipe = new android.view.GestureDetector(this,
                    new android.view.GestureDetector.SimpleOnGestureListener() {
                        @Override
                        public boolean onFling(android.view.MotionEvent from, android.view.MotionEvent to,
                                               float speedX, float speedY) {
                            if (from == null || player == null) return false;
                            float dy = to.getY() - from.getY();
                            if (Math.abs(dy) < Ui.dp(PlayerActivity.this, 60)
                                    || Math.abs(dy) < Math.abs(to.getX() - from.getX())) return false;
                            step(dy < 0 ? 1 : -1);
                            return true;
                        }
                    });
            touch.setOnTouchListener((v, event) -> {
                if (!swipe.onTouchEvent(event)) return false;
                v.cancelLongPress();
                v.setPressed(false);
                return true; // foi um deslize, não um toque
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

    private android.widget.LinearLayout arrows;
    private final Runnable hideArrows = () -> arrows.setVisibility(View.GONE);

    /** Canal seguinte (+1) ou anterior (-1), dando a volta no fim da lista. */
    private void step(int by) {
        int size = BrowseActivity.entries.size();
        if (size > 0) change((index + by + size) % size);
    }

    private void toggleArrows() {
        if (arrows == null) {
            arrows = new android.widget.LinearLayout(this);
            arrows.setOrientation(android.widget.LinearLayout.VERTICAL);
            arrow("▲", () -> step(1));
            arrow("▼", () -> step(-1));
            arrow("Canais", this::channelList);
            arrow("Nº", () -> number.ask());
            FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(Ui.dp(this, 120), -2,
                    android.view.Gravity.END | android.view.Gravity.CENTER_VERTICAL);
            at.rightMargin = Ui.dp(this, 32);
            ((FrameLayout) view.getParent()).addView(arrows, at);
        } else if (arrows.getVisibility() == View.VISIBLE) {
            arrows.removeCallbacks(hideArrows);
            arrows.setVisibility(View.GONE);
            return;
        }
        arrows.setVisibility(View.VISIBLE);
        keepArrows();
    }

    private void arrow(String text, Runnable action) {
        Ui.button(this, arrows, text, () -> {
            keepArrows();
            action.run();
        });
    }

    private void keepArrows() {
        arrows.removeCallbacks(hideArrows);
        arrows.postDelayed(hideArrows, 5000);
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
        if (Parental.locked(BrowseActivity.entries.get(i))) {
            Parental.ask(this, () -> change(i), null);
            return;
        }
        previous = index;
        index = i;
        player.stop();
        play();
    }

    private void channelList() {
        String[] names = new String[BrowseActivity.entries.size()];
        for (int i = 0; i < names.length; i++) names[i] = (i + 1) + "  " + BrowseActivity.entries.get(i);
        android.app.AlertDialog d = new android.app.AlertDialog.Builder(this).setTitle("Canais")
                .setSingleChoiceItems(names, index, (dialog, i) -> {
                    dialog.dismiss();
                    change(i);
                }).show();
        d.getListView().setSelection(index);
    }

    private android.widget.LinearLayout banner;
    private final Runnable hideBanner = () -> banner.setVisibility(View.GONE);

    private android.widget.TextView label(android.widget.LinearLayout parent, int size, int color) {
        android.widget.TextView t = Ui.text(this, parent, "", size, color);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    /** Barra em baixo: logótipo, canal, hora e guia. Desaparece sozinha. */
    private void showProgram() {
        final Portal.Entry e = BrowseActivity.entries.get(index);
        final int channel = index;
        FrameLayout root = (FrameLayout) view.getParent();
        if (banner != null) {
            banner.removeCallbacks(hideBanner);
            root.removeView(banner);
        }
        banner = new android.widget.LinearLayout(this);
        banner.setGravity(android.view.Gravity.CENTER_VERTICAL);
        banner.setBackgroundColor(0xE60C1220);
        banner.setPadding(Ui.dp(this, 32), Ui.dp(this, 12), Ui.dp(this, 32), Ui.dp(this, 20));
        android.widget.ImageView logo = new android.widget.ImageView(this);
        banner.addView(logo, new android.widget.LinearLayout.LayoutParams(Ui.dp(this, 120), Ui.dp(this, 72)));
        Img.load(logo, e.logo);
        android.widget.LinearLayout text = new android.widget.LinearLayout(this);
        text.setOrientation(android.widget.LinearLayout.VERTICAL);
        text.setPadding(Ui.dp(this, 20), 0, Ui.dp(this, 20), 0);
        banner.addView(text, new android.widget.LinearLayout.LayoutParams(0, -2, 1));
        label(text, 24, android.graphics.Color.WHITE).setText((index + 1) + "  " + e.name);
        android.widget.TextView now = label(text, 19, Ui.ACCENT);
        android.widget.ProgressBar bar = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        text.addView(bar, new android.widget.LinearLayout.LayoutParams(-1, Ui.dp(this, 8)));
        android.widget.TextView next = label(text, 17, android.graphics.Color.LTGRAY);
        android.widget.TextClock clock = new android.widget.TextClock(this);
        clock.setFormat24Hour("HH:mm");
        clock.setFormat12Hour("HH:mm");
        clock.setTextSize(30);
        clock.setTextColor(android.graphics.Color.WHITE);
        banner.addView(clock);
        root.addView(banner, new FrameLayout.LayoutParams(-1, -2, android.view.Gravity.BOTTOM));
        banner.postDelayed(hideBanner, 6000);
        if (arrows != null) arrows.bringToFront();
        Ui.background(this, () -> BrowseActivity.portal.epg(e), list -> {
            if (channel != index) return;
            java.text.DateFormat hour = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT);
            long time = System.currentTimeMillis() / 1000;
            int shown = 0;
            for (Program p : list) {
                if (p.stop <= time) continue;
                String line = hour.format(new java.util.Date(p.start * 1000)) + "  " + p.title;
                if (shown == 0) {
                    now.setText(line);
                    bar.setProgress((int) Math.max(0, (time - p.start) * 100 / Math.max(1, p.stop - p.start)));
                } else next.setText("A seguir: " + line);
                if (++shown == 2) break;
            }
            if (shown == 0) now.setText("Sem guia para este canal");
        }, ex -> now.setText("Guia indisponível"));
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
        player = new ExoPlayer.Builder(this, Playback.renderers(this))
                .setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this, http)))
                .build();
        if (file == null && !films) {
            reconnect = new Reconnect(player, this::restart,
                    () -> Ui.toast(this, "Sem sinal: " + reconnect.reason + ". A tentar ligar…"));
            player.addListener(reconnect);
        } else {
            player.addListener(new Player.Listener() {
                @Override
                public void onPlayerError(PlaybackException error) {
                    if (Playback.recover(player, error)) return;
                    Ui.toast(PlayerActivity.this, "Canal ou vídeo indisponível neste momento");
                }
            });
        }
        view.setPlayer(player);
        View controls = view.findViewById(androidx.media3.ui.R.id.exo_controller);
        if (controls != null) controls.setPadding(Ui.dp(this, 32), 0, Ui.dp(this, 44), Ui.dp(this, 20));
        play();
    }

    @Override
    protected void onStop() {
        super.onStop();
        request++;
        if (reconnect != null) reconnect.cancel();
        number.cancel();
        if (player != null) player.release();
        player = null;
    }

    /** Volta a ligar o canal atual com um endereço novo, sem repetir a informação no ecrã. */
    private void restart() {
        if (player == null || index >= BrowseActivity.entries.size()) return;
        final Portal.Entry e = BrowseActivity.entries.get(index);
        final int mine = request;
        Ui.background(this, () -> BrowseActivity.portal.streamUrl(false, e), url -> {
            if (mine != request || player == null) return;
            player.stop();
            player.setMediaItem(MediaItem.fromUri(url));
            player.prepare();
            player.play();
        }, ex -> {
            if (mine == request && reconnect != null) reconnect.schedule();
        });
    }

    private void play() {
        if (reconnect != null) reconnect.cancel();
        if (file != null) {
            player.setMediaItem(MediaItem.fromUri(file.startsWith("http") ? file
                    : android.net.Uri.fromFile(new java.io.File(file)).toString()));
            player.prepare();
            player.play();
            return;
        }
        final Portal.Entry e = BrowseActivity.entries.get(index);
        if (Parental.locked(e)) {
            Parental.ask(this, () -> {
                if (player != null) play();
            }, this::finish);
            return;
        }
        if (!e.adult) Parental.lock();
        final int mine = ++request;
        player.stop();
        player.clearMediaItems(); // não deixa a imagem do canal anterior no ecrã
        if (!films) BrowseActivity.current = index;
        if (films) Ui.toast(this, e.name + "   (▲ legendas)");
        else showProgram();
        Ui.background(this, () -> BrowseActivity.portal.streamUrl(films, e), url -> {
            if (mine != request || player == null) return;
            player.setMediaItem(MediaItem.fromUri(url));
            player.prepare();
            player.play();
        }, ex -> {
            if (mine != request) return;
            Ui.toast(this, ex.getMessage());
            if (reconnect != null) reconnect.schedule();
        });
    }

    /** Escolher ou desligar as legendas do filme ou episódio. */
    private void subtitles() {
        java.util.List<String> names = new java.util.ArrayList<>();
        java.util.List<androidx.media3.common.TrackSelectionOverride> tracks = new java.util.ArrayList<>();
        names.add("Desligadas");
        for (androidx.media3.common.Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != androidx.media3.common.C.TRACK_TYPE_TEXT) continue;
            for (int t = 0; t < g.length; t++) {
                if (!g.isTrackSupported(t)) continue;
                String lang = g.getTrackFormat(t).language;
                names.add(lang == null ? "Legendas " + names.size()
                        : new java.util.Locale(lang).getDisplayLanguage(new java.util.Locale("pt", "PT")));
                tracks.add(new androidx.media3.common.TrackSelectionOverride(g.getMediaTrackGroup(), t));
            }
        }
        if (tracks.isEmpty()) {
            Ui.toast(this, "Este vídeo não tem legendas");
            return;
        }
        new android.app.AlertDialog.Builder(this).setTitle("Legendas")
                .setItems(names.toArray(new String[0]), (d, i) -> {
                    if (player == null) return;
                    androidx.media3.common.TrackSelectionParameters.Builder b =
                            player.getTrackSelectionParameters().buildUpon()
                                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, i == 0);
                    if (i > 0) b.setOverrideForType(tracks.get(i - 1));
                    player.setTrackSelectionParameters(b.build());
                }).show();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (Ui.menuKey(this, event)) return true;
        int k = event.getKeyCode();
        if (films && player != null && (k == KeyEvent.KEYCODE_CAPTIONS
                || k == KeyEvent.KEYCODE_DPAD_UP && !view.isControllerFullyVisible())) {
            if (event.getAction() == KeyEvent.ACTION_UP) subtitles();
            return true;
        }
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
            // VOLTAR sai para a grelha; o canal anterior fica na tecla própria do comando.
            boolean last = k == KeyEvent.KEYCODE_LAST_CHANNEL && previous >= 0;
            if (ok || info || last) {
                if (event.getAction() == KeyEvent.ACTION_UP) {
                    if (ok) channelList();
                    else if (info) showProgram();
                    else change(previous);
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
