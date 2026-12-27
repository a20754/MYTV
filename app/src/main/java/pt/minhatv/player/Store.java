package pt.minhatv.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.TimeZone;

/** Identidade do aparelho e última configuração recebida do painel. */
public final class Store {
    public static final String VERSION = "2.9";
    private final Context ctx;
    private final SharedPreferences p;

    public Store(Context c) {
        ctx = c.getApplicationContext();
        p = ctx.getSharedPreferences("minhatv", Context.MODE_PRIVATE);
    }

    /** MAC virtual, estável mesmo após reinstalar (o Android não revela o MAC real). */
    public String mac() {
        String mac = p.getString("mac", null);
        if (mac != null) return mac;
        try {
            String id = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ANDROID_ID);
            byte[] h = MessageDigest.getInstance("SHA-256").digest(String.valueOf(id).getBytes("UTF-8"));
            mac = String.format("00:1A:79:%02X:%02X:%02X", h[0] & 255, h[1] & 255, h[2] & 255);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        p.edit().putString("mac", mac).apply();
        return mac;
    }

    private String key() {
        String key = p.getString("key", null);
        if (key != null) return key;
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x & 255));
        p.edit().putString("key", s.toString()).apply();
        return s.toString();
    }

    public String panelUrl() {
        // Definido ao gerar a app: o utilizador final não o pode mudar.
        return ctx.getString(R.string.panel_url).trim();
    }

    /** Favoritos, guardados por portal. */
    public JSONArray favorites() {
        try {
            return new JSONArray(p.getString("fav:" + portalName(), "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public boolean isFavorite(String id) {
        JSONArray a = favorites();
        for (int i = 0; i < a.length(); i++) {
            if (a.optJSONObject(i).optString("id").equals(id)) return true;
        }
        return false;
    }

    /** Devolve true se o canal passou a favorito. */
    public boolean toggleFavorite(Portal.Entry e) throws Exception {
        JSONArray a = favorites(), out = new JSONArray();
        boolean removed = false;
        for (int i = 0; i < a.length(); i++) {
            if (a.getJSONObject(i).optString("id").equals(e.id)) removed = true;
            else out.put(a.getJSONObject(i));
        }
        if (!removed) out.put(new JSONObject().put("id", e.id).put("name", e.name).put("data", e.data).put("logo", e.logo).put("archive", e.archive));
        p.edit().putString("fav:" + portalName(), out.toString()).apply();
        return !removed;
    }

    private String portalName() {
        JSONObject o = portals().optJSONObject(selectedPortal());
        return o == null ? "" : o.optString("name");
    }

    public JSONObject config() {
        try {
            return new JSONObject(p.getString("config", "{}"));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /**
     * Pede a configuração ao painel (não chamar na thread principal).
     * Devolve o estado: active, pending, blocked ou key_mismatch.
     */
    public String sync() throws Exception {
        String url = panelUrl();
        if (!url.startsWith("https://")) throw new Exception("O endereço do painel tem de começar por https://");
        JSONObject req = new JSONObject()
                .put("mac", mac()).put("key", key())
                .put("model", Build.MANUFACTURER + " " + Build.MODEL)
                .put("version", VERSION).put("vpn_code", ctx.getString(R.string.vpn_code));
        JSONObject res = new JSONObject(Http.postJson(url, req.toString()));
        String status = res.getString("status");
        // Se o aparelho deixar de estar ativo, a configuração antiga é apagada.
        p.edit().putString("status", status)
                .putString("config", "active".equals(status) ? res.toString() : "{}").apply();
        return status;
    }

    /** Última VPN que a app mandou ligar (vazio se o utilizador a desligou). */
    public String activeVpn() {
        return p.getString("activeVpn", "");
    }

    public void setActiveVpn(String value) {
        p.edit().putString("activeVpn", value).apply();
    }

    public String status() {
        return p.getString("status", "");
    }

    public JSONArray portals() {
        JSONArray a = config().optJSONArray("portals");
        return a == null ? new JSONArray() : a;
    }

    public JSONArray vpns() {
        JSONArray a = config().optJSONArray("vpn");
        return a == null ? new JSONArray() : a;
    }

    public int selectedPortal() {
        int i = p.getInt("portal", 0);
        return i < portals().length() ? i : 0;
    }

    public void selectPortal(int i) {
        p.edit().putInt("portal", i).apply();
    }

    public int selectedVpnId() {
        return p.getInt("vpnId", 0);
    }

    public void selectVpnId(int id) {
        p.edit().putInt("vpnId", id).apply();
    }

    /** A VPN escolhida, ou a primeira; null se não houver nenhuma. */
    public JSONObject selectedVpn() {
        JSONArray a = vpns();
        for (int i = 0; i < a.length(); i++) {
            if (a.optJSONObject(i).optInt("id") == selectedVpnId()) return a.optJSONObject(i);
        }
        return a.optJSONObject(0);
    }

    /** Utilizador e palavra-passe escritos na app; nunca vêm do painel nem saem do aparelho. */
    public String account(String key, String field) {
        return p.getString("acc:" + key + ":" + field, "");
    }

    public void saveAccount(String key, String user, String pass) {
        p.edit().putString("acc:" + key + ":user", user).putString("acc:" + key + ":pass", pass).apply();
    }

    public Portal openPortal() throws Exception {
        JSONObject o = portals().optJSONObject(selectedPortal());
        if (o == null) throw new Exception("Sem portais. Atribua um portal a este aparelho no painel.");
        if ("xtream".equals(o.optString("type"))) {
            return new XtreamPortal(o.getString("url"), account(o.getString("url"), "user"), account(o.getString("url"), "pass"));
        }
        return new StalkerPortal(o.getString("url"), config().optString("portal_mac", mac()), TimeZone.getDefault().getID());
    }
}
