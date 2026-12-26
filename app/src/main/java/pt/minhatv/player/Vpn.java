package pt.minhatv.player;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Ikev2VpnProfile;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.VpnManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;

/** VPN IKEv2 do próprio Android (11 ou superior), sem outras aplicações. */
public final class Vpn {
    public static final int REQ_VPN = 42;

    public interface Listener {
        void onVpnState(String state);
    }

    private final Activity activity;
    private final Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String state = "NOPROCESS";
    private boolean bound;

    private final Runnable timeout = () -> {
        if (!state.equals("CONNECTING")) return;
        stop();
        set("Erro VPN: sem resposta. Confirme o endereço, o utilizador e a senha.");
        Ui.toast(activity(), state);
    };

    private final ConnectivityManager.NetworkCallback network = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(Network n) {
            ui.removeCallbacks(timeout);
            set("CONNECTED");
        }

        @Override
        public void onLost(Network n) {
            set("NOPROCESS");
        }
    };

    public Vpn(Activity a, Listener l) {
        activity = a;
        listener = l;
    }

    private Activity activity() {
        return activity;
    }

    private void set(String s) {
        state = s;
        listener.onVpnState(s);
    }

    public String state() {
        return state;
    }

    public boolean isOn() {
        return state.equals("CONNECTED") || state.equals("CONNECTING");
    }

    private ConnectivityManager connectivity() {
        return (ConnectivityManager) activity.getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    public void bind() {
        if (bound) return;
        NetworkRequest r = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build();
        connectivity().registerNetworkCallback(r, network, ui);
        bound = true;
    }

    public void unbind() {
        ui.removeCallbacks(timeout);
        if (bound) connectivity().unregisterNetworkCallback(network);
        bound = false;
    }

    private boolean supported() {
        return Build.VERSION.SDK_INT >= 30
                && activity.getPackageManager().hasSystemFeature(PackageManager.FEATURE_IPSEC_TUNNELS);
    }

    public void connect(JSONObject vpn) {
        if (!supported()) {
            fail("este aparelho não suporta IKEv2 (precisa de Android 11 ou superior)");
            return;
        }
        String server = vpn.optString("server").trim();
        if (server.isEmpty()) {
            fail("falta o endereço do servidor IKEv2 no painel");
            return;
        }
        try {
            X509Certificate ca = null;
            String pem = vpn.optString("config");
            if (pem.contains("BEGIN CERTIFICATE")) {
                ca = (X509Certificate) CertificateFactory.getInstance("X.509")
                        .generateCertificate(new ByteArrayInputStream(pem.getBytes("UTF-8")));
            }
            Ikev2VpnProfile profile = new Ikev2VpnProfile.Builder(server, vpn.optString("username"))
                    .setAuthUsernamePassword(vpn.optString("username"), vpn.optString("password"), ca)
                    .build();
            Intent ask = manager().provisionVpnProfile(profile);
            if (ask != null) activity.startActivityForResult(ask, REQ_VPN);
            else proceed();
        } catch (Exception e) {
            fail(e.getMessage());
        }
    }

    private VpnManager manager() {
        return activity.getSystemService(VpnManager.class);
    }

    /** Liga o perfil já autorizado. */
    @SuppressWarnings("deprecation")
    public void proceed() {
        if (!supported()) return;
        try {
            ui.removeCallbacks(timeout);
            manager().startProvisionedVpnProfile();
            set("CONNECTING");
            ui.postDelayed(timeout, 30000);
        } catch (Exception e) {
            fail(e.getMessage());
        }
    }

    @SuppressWarnings("deprecation")
    private void stop() {
        if (!supported()) return;
        try {
            manager().stopProvisionedVpnProfile();
        } catch (Exception ignored) {
            // não havia perfil ligado
        }
    }

    public void disconnect() {
        ui.removeCallbacks(timeout);
        stop();
        set("NOPROCESS");
    }

    public void cancel() {
        set("NOPROCESS");
    }

    private void fail(String why) {
        set("Erro VPN: " + why);
        Ui.toast(activity, state);
    }
}
