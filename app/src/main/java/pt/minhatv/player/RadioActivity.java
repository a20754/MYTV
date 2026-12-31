package pt.minhatv.player;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.WindowManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;

/** Lista de rádios: um toque liga, outro toque na mesma rádio desliga. */
public class RadioActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Phone.wrap(base));
    }

    private Portal portal;
    private ExoPlayer player;
    private ArrayAdapter<Portal.Entry> stations;
    private TextView title, playing;
    private Portal.Entry selected;
    private int request;
    private Reconnect reconnect;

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
        stations = new ArrayAdapter<Portal.Entry>(this, 0) {
            @Override
            public View getView(int i, View old, ViewGroup parent) {
                LinearLayout row = (LinearLayout) old;
                if (row == null) {
                    row = new LinearLayout(RadioActivity.this);
                    row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                    int p = Ui.dp(RadioActivity.this, 8);
                    row.setPadding(p, p, p, p);
                    row.addView(new ImageView(RadioActivity.this),
                            new LinearLayout.LayoutParams(Ui.dp(RadioActivity.this, 64), Ui.dp(RadioActivity.this, 44)));
                    TextView name = new TextView(RadioActivity.this);
                    name.setTextColor(Color.WHITE);
                    name.setTextSize(19);
                    name.setSingleLine(true);
                    name.setPadding(p * 2, 0, 0, 0);
                    row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
                }
                Portal.Entry e = getItem(i);
                ImageView logo = (ImageView) row.getChildAt(0);
                Img.load(logo, e.logo);
                if (e.logo.isEmpty()) logo.setImageResource(R.drawable.ic_radio);
                ((TextView) row.getChildAt(1)).setText(e.toString());
                return row;
            }
        };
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
        reconnect = new Reconnect(player, this::restart,
                () -> Ui.toast(this, "Sem sinal: " + reconnect.reason + ". A tentar ligar…"));
        player.addListener(reconnect);
    }

    @Override
    protected void onStop() {
        super.onStop();
        request++;
        if (reconnect != null) reconnect.cancel();
        selected = null;
        playing.setText("");
        if (player != null) player.release();
        player = null;
    }

    private void toggle(Portal.Entry e) {
        if (player == null) return;
        final int mine = ++request;
        reconnect.cancel();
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

    private void restart() {
        final Portal.Entry e = selected;
        final int mine = request;
        if (e == null || player == null) return;
        Ui.background(this, () -> portal.radioUrl(e), url -> {
            if (mine != request || player == null) return;
            player.stop();
            player.setMediaItem(MediaItem.fromUri(url));
            player.prepare();
            player.play();
        }, ex -> {
            if (mine == request) reconnect.schedule();
        });
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        return Ui.menuKey(this, event) || super.dispatchKeyEvent(event);
    }
}
