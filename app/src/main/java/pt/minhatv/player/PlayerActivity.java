package pt.minhatv.player;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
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
    private ExoPlayer player;
    private boolean films;
    private int index, request;
    private String file;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        films = getIntent().getBooleanExtra("films", false);
        index = getIntent().getIntExtra("index", 0);
        file = getIntent().getStringExtra("file");
        if (file != null) films = true; // gravação: sem mudança de canal
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        view = new PlayerView(this);
        setContentView(view);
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
        if (player != null) player.release();
        player = null;
    }

    private void play() {
        if (file != null) {
            player.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(new java.io.File(file)).toString()));
            player.prepare();
            player.play();
            return;
        }
        final Portal.Entry e = BrowseActivity.entries.get(index);
        final int mine = ++request;
        Ui.toast(this, e.name);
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
        int step = 0;
        if (!films) {
            if (k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_CHANNEL_UP) step = 1;
            if (k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_CHANNEL_DOWN) step = -1;
        }
        if (step != 0 && !BrowseActivity.entries.isEmpty() && player != null) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                int n = BrowseActivity.entries.size();
                index = (index + step + n) % n;
                player.stop();
                play();
            }
            return true;
        }
        return view.dispatchKeyEvent(event) || super.dispatchKeyEvent(event);
    }
}
