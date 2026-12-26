package pt.minhatv.player;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.Uri;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import org.json.JSONObject;

import de.blinkt.openvpn.api.IOpenVPNAPIService;
import de.blinkt.openvpn.api.IOpenVPNStatusCallback;

/** Controla a app "OpenVPN for Android" através da API externa oficial. */
public final class Vpn {
    public static final String PACKAGE = "de.blinkt.openvpn";
    public static final int REQ_API = 41, REQ_VPN = 42;

    public interface Listener {
        void onVpnState(String state);
    }

    private final Activity activity;
    private final Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private IOpenVPNAPIService service;
    private JSONObject pending;
    private boolean bound;
    private String state = "NOPROCESS";

    public Vpn(Activity a, Listener l) {
        activity = a;
        listener = l;
    }

    public String state() {
        return state;
    }

    public boolean isOn() {
        return !state.equals("NOPROCESS") && !state.equals("EXITING") && !state.equals("AUTH_FAILED");
    }

    private final IOpenVPNStatusCallback callback = new IOpenVPNStatusCallback.Stub() {
        @Override
        public void newStatus(String uuid, final String s, String message, String level) {
            ui.post(() -> {
                state = s == null ? "NOPROCESS" : s;
                listener.onVpnState(state);
            });
        }
    };

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = IOpenVPNAPIService.Stub.asInterface(binder);
            proceed();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            service = null;
        }
    };

    public boolean installed() {
        try {
            activity.getPackageManager().getPackageInfo(PACKAGE, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public void openInstallPage() {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + PACKAGE)));
        } catch (Exception e) {
            listener.onVpnState("Instale a app \"OpenVPN for Android\" (de.blinkt.openvpn)");
        }
    }

    public void bind() {
        if (bound || !installed()) return;
        Intent i = new Intent(IOpenVPNAPIService.class.getName());
        i.setPackage(PACKAGE);
        bound = activity.bindService(i, connection, Context.BIND_AUTO_CREATE);
    }

    public void unbind() {
        if (!bound) return;
        try {
            if (service != null) service.unregisterStatusCallback(callback);
        } catch (Exception ignored) {
            // o serviço pode já ter terminado
        }
        activity.unbindService(connection);
        bound = false;
        service = null;
    }

    public void connect(JSONObject vpn) {
        if (!installed()) {
            openInstallPage();
            return;
        }
        pending = vpn;
        if (service == null) bind();
        else proceed();
    }

    public void disconnect() {
        pending = null;
        try {
            if (service != null) service.disconnect();
        } catch (Exception e) {
            listener.onVpnState("Erro VPN: " + e.getMessage());
        }
    }

    /** Pede as autorizações em falta e depois liga. Chamado de novo após cada autorização. */
    public void proceed() {
        if (service == null) return;
        try {
            Intent ask = service.prepare(activity.getPackageName());
            if (ask != null) {
                // Só pede quando o utilizador quer ligar, para não incomodar ao abrir.
                if (pending != null) activity.startActivityForResult(ask, REQ_API);
                return;
            }
            service.registerStatusCallback(callback);
            if (pending == null) return;
            ask = service.prepareVPNService();
            if (ask != null) {
                activity.startActivityForResult(ask, REQ_VPN);
                return;
            }
            service.startVPN(OvpnConfig.withAuth(pending.getString("config"),
                    pending.optString("username"), pending.optString("password")));
            pending = null;
        } catch (Exception e) {
            pending = null;
            listener.onVpnState("Erro VPN: " + e.getMessage());
        }
    }

    public void cancel() {
        pending = null;
    }
}
