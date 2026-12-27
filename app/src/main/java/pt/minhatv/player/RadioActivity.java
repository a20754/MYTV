package pt.minhatv.player;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.ArrayAdapter;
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

/** Lista de rádios: um toque liga, outro toque na mesma rádio desliga. */
public class RadioActivity extends Activity {
    private Portal portal;
    private ExoPlayer player;
    private ArrayAdapter<Portal.Entry> stations;
    private TextView title, playing;
    private Portal.Entry selected;
    private int request;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        int pad = Ui.dp(this, 16);
        root.setPadding(pad * 2, pad, pad * 3, pad);
        title = Ui.text(this, root, "A carregar…", 22, Color.WHITE);
        playing = Ui.text(this, root, "", 18, Ui.ACCENT);
        ListView list = new ListView(this);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        stations = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1);
        list.setAdapter(stations);
        list.setOnItemClickListener((p, v, i, id) -> toggle(stations.getItem(i)));

        Ui.background(this, () -> {
            portal = new Store(this).openPortal();
            return portal.radios();
        }, result -> {
            stations.addAll(result);
            title.setText(result.isEmpty() ? "Este portal não tem rádios"
                    : "Rádios   (" + result.size() + (result.size() == 1 ? " estação)" : " estações)"));
            list.requestFocus();
        }, e -> title.setText("Erro: " + e.getMessage()));
    }

    @Override
    protected void onStart() {
        super.onStart();
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent("Lavf53.32.100")
                .setAllowCrossProtocolRedirects(true);
        player = new ExoPlayer.Builder(this, Playback.renderers(this))
                .setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this, http)))
                .build();
        player.addListener(new Player.Listener() {
            @Override
            public void onPlayerError(PlaybackException error) {
                if (Playback.recover(player, error)) return;
                playing.setText("");
                selected = null;
                Ui.toast(RadioActivity.this, "Rádio indisponível neste momento");
            }
        });
    }

    @Override
    protected void onStop() {
        super.onStop();
        request++;
        selected = null;
        playing.setText("");
        if (player != null) player.release();
        player = null;
    }

    private void toggle(Portal.Entry e) {
        if (player == null) return;
        final int mine = ++request;
        player.stop();
        if (e == selected) {
            selected = null;
            playing.setText("");
            return;
        }
        selected = e;
        playing.setText("▶  " + e.name);
        Ui.background(this, () -> portal.radioUrl(e), url -> {
            if (mine != request || player == null) return;
            player.setMediaItem(MediaItem.fromUri(url));
            player.prepare();
            player.play();
        }, ex -> {
            if (mine != request) return;
            selected = null;
            playing.setText("");
            Ui.toast(this, ex.getMessage());
        });
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        return Ui.menuKey(this, event) || super.dispatchKeyEvent(event);
    }
}
