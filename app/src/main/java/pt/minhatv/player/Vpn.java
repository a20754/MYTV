package pt.minhatv.player;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.VpnService;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import org.json.JSONObject;

import java.io.StringReader;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import de.blinkt.openvpn.VpnProfile;
import de.blinkt.openvpn.core.ConfigParser;
import de.blinkt.openvpn.core.ConnectionStatus;
import de.blinkt.openvpn.core.IOpenVPNServiceInternal;
import de.blinkt.openvpn.core.OpenVPNService;
import de.blinkt.openvpn.core.ProfileManager;
import de.blinkt.openvpn.core.VPNLaunchHelper;
import de.blinkt.openvpn.core.VpnStatus;

/** VPN OpenVPN dentro da própria app (motor ics-openvpn). */
public final class Vpn {
    public static final int REQ_VPN = 42;

    public interface Listener {
        void onVpnState(String state);
    }

    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static Listener current;
    private static String state = "NOPROCESS";
    private static boolean listening;

    private static final VpnStatus.StateListener STATUS = new VpnStatus.StateListener() {
        @Override
        public void updateState(String s, String message, int resId, ConnectionStatus level, Intent intent) {
            if (level == null || level == ConnectionStatus.UNKNOWN_LEVEL) return;
            if (level == ConnectionStatus.LEVEL_CONNECTED) publish("CONNECTED");
            else if (level == ConnectionStatus.LEVEL_AUTH_FAILED) publish("AUTH_FAILED");
            else if (level == ConnectionStatus.LEVEL_NOTCONNECTED) UI.post(() -> {
                // Não apaga a mensagem de palavra-passe recusada.
                if (!state.equals("AUTH_FAILED")) set("NOPROCESS");
            });
            else publish("CONNECTING");
        }

        @Override
        public void setConnectedVPN(String uuid) {
        }
    };

    private final Activity activity;
    private final Listener listener;
    private JSONObject pending;

    public Vpn(Activity a, Listener l) {
        activity = a;
        listener = l;
        if (!listening) {
            listening = true;
            VpnStatus.addStateListener(STATUS);
        }
    }

    private static void set(String s) {
        state = s;
        if (current != null) current.onVpnState(s);
    }

    private static void publish(String s) {
        UI.post(() -> set(s));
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
        final String name = pending.optString("name", "VPN");
        // O utilizador e a senha vêm do painel; o cliente não escreve nada.
        final String text = OvpnConfig.withAuth(pending.optString("config"),
                pending.optString("username"), pending.optString("password"));
        final Context context = activity.getApplicationContext();
        pending = null;
        set("CONNECTING");
        IO.execute(() -> {
            try {
                ConfigParser parser = new ConfigParser();
                parser.parseConfig(new StringReader(text));
                VpnProfile profile = parser.convertProfile();
                int type = profile.mAuthenticationType;
                if ((type == VpnProfile.TYPE_KEYSTORE || type == VpnProfile.TYPE_USERPASS_KEYSTORE
                        || type == VpnProfile.TYPE_EXTERNAL_APP) && profile.mAlias == null) {
                    publish("Erro VPN: o ficheiro .ovpn do painel não traz os certificados");
                    return;
                }
                if ((type == VpnProfile.TYPE_USERPASS || type == VpnProfile.TYPE_USERPASS_CERTIFICATES)
                        && (profile.mPassword == null || profile.mPassword.isEmpty())) {
                    publish("Erro VPN: falta o utilizador e a senha da VPN no painel");
                    return;
                }
                profile.mName = name;
                ProfileManager.setTemporaryProfile(context, profile);
                VPNLaunchHelper.startOpenVpn(profile, context, "painel", true);
            } catch (Exception e) {
                publish("Erro VPN: ficheiro .ovpn inválido no painel");
            }
        });
    }

    public void disconnect() {
        pending = null;
        final Context context = activity.getApplicationContext();
        Intent intent = new Intent(context, OpenVPNService.class).setAction(OpenVPNService.START_SERVICE);
        ServiceConnection connection = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName n, IBinder binder) {
                try {
                    IOpenVPNServiceInternal.Stub.asInterface(binder).stopVPN(false);
                    set("NOPROCESS");
                } catch (Exception e) {
                    set("Erro VPN: " + e);
                }
                context.unbindService(this);
            }

            @Override
            public void onServiceDisconnected(ComponentName n) {
            }
        };
        if (!context.bindService(intent, connection, 0)) {
            context.unbindService(connection);
            set("NOPROCESS");
        }
    }

    public void cancel() {
        pending = null;
    }
}
