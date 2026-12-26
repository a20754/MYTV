package pt.minhatv.player;

import android.app.Activity;
import android.content.Intent;
import android.net.VpnService;
import android.os.Handler;
import android.os.Looper;

import com.wireguard.android.backend.GoBackend;
import com.wireguard.android.backend.Tunnel;
import com.wireguard.config.Config;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** VPN WireGuard dentro da própria app. */
public final class Vpn {
    public static final int REQ_VPN = 42;

    public interface Listener {
        void onVpnState(String state);
    }

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static GoBackend backend;
    private static Listener current;
    private static String state = "NOPROCESS";

    private static final Tunnel TUNNEL = new Tunnel() {
        @Override
        public String getName() {
            return "dark";
        }

        @Override
        public void onStateChange(Tunnel.State s) {
            publish(s == Tunnel.State.UP ? "CONNECTED" : "NOPROCESS");
        }
    };

    private final Activity activity;
    private final Listener listener;
    private JSONObject pending;

    public Vpn(Activity a, Listener l) {
        activity = a;
        listener = l;
        if (backend == null) backend = new GoBackend(a.getApplicationContext());
    }

    private static void publish(String s) {
        UI.post(() -> {
            state = s;
            if (current != null) current.onVpnState(s);
        });
    }

    public String state() {
        return state;
    }

    public boolean isOn() {
        return state.equals("CONNECTED") || state.equals("CONNECTING");
    }

    public void bind() {
        current = listener;
        listener.onVpnState(state);
    }

    public void unbind() {
        if (current == listener) current = null;
    }

    public void connect(JSONObject vpn) {
        pending = vpn;
        Intent ask = VpnService.prepare(activity);
        if (ask != null) activity.startActivityForResult(ask, REQ_VPN);
        else proceed();
    }

    /** Liga depois de o Android autorizar a VPN. */
    public void proceed() {
        if (pending == null) return;
        final String text = pending.optString("config");
        pending = null;
        publish("CONNECTING");
        IO.execute(() -> {
            try {
                Config config = Config.parse(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
                backend.setState(TUNNEL, Tunnel.State.UP, config);
                publish("CONNECTED");
            } catch (Exception e) {
                publish(e instanceof com.wireguard.config.BadConfigException
                        ? "Erro VPN: ficheiro .conf com chave ou dados inválidos no painel" : "Erro VPN: " + e);
            }
        });
    }

    public void disconnect() {
        pending = null;
        IO.execute(() -> {
            try {
                backend.setState(TUNNEL, Tunnel.State.DOWN, null);
                publish("NOPROCESS");
            } catch (Exception e) {
                publish("Erro VPN: " + e);
            }
        });
    }

    public void cancel() {
        pending = null;
    }
}
