package pt.minhatv.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONObject;
import pt.minhatv.player.Portal;

public final class Store {
    public static final String VERSION = "3.3";
    private final Context ctx;
    private final SharedPreferences p;

    public Store(Context context) {
        Context applicationContext = context.getApplicationContext();
        this.ctx = applicationContext;
        this.p = applicationContext.getSharedPreferences("minhatv", 0);
    }

    public String mac() {
        String string = this.p.getString("mac", null);
        if (string != null) {
            return string;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(String.valueOf(Settings.Secure.getString(this.ctx.getContentResolver(), "android_id")).getBytes("UTF-8"));
            String format = String.format("00:1A:79:%02X:%02X:%02X", Integer.valueOf(digest[0] & 255), Integer.valueOf(digest[1] & 255), Integer.valueOf(digest[2] & 255));
            this.p.edit().putString("mac", format).apply();
            return format;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String key() {
        String string = this.p.getString("key", null);
        if (string != null) {
            return string;
        }
        byte[] bArr = new byte[32];
        new SecureRandom().nextBytes(bArr);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 32; i++) {
            sb.append(String.format("%02x", Integer.valueOf(bArr[i] & 255)));
        }
        this.p.edit().putString("key", sb.toString()).apply();
        return sb.toString();
    }

    public String panelUrl() {
        return this.ctx.getString(R.string.panel_url).trim();
    }

    public JSONArray favorites() {
        try {
            return new JSONArray(this.p.getString("fav:" + portalName(), "[]"));
        } catch (Exception unused) {
            return new JSONArray();
        }
    }

    public boolean isFavorite(String str) {
        JSONArray favorites = favorites();
        for (int i = 0; i < favorites.length(); i++) {
            if (favorites.optJSONObject(i).optString("id").equals(str)) {
                return true;
            }
        }
        return false;
    }

    public boolean toggleFavorite(Portal.Entry entry) throws Exception {
        JSONArray favorites = favorites();
        JSONArray jSONArray = new JSONArray();
        boolean z = false;
        for (int i = 0; i < favorites.length(); i++) {
            if (favorites.getJSONObject(i).optString("id").equals(entry.id)) {
                z = true;
            } else {
                jSONArray.put(favorites.getJSONObject(i));
            }
        }
        if (!z) {
            jSONArray.put(new JSONObject().put("id", entry.id).put("name", entry.name).put("data", entry.data).put("logo", entry.logo).put("archive", entry.archive));
        }
        this.p.edit().putString("fav:" + portalName(), jSONArray.toString()).apply();
        return !z;
    }

    private String portalName() {
        JSONObject optJSONObject = portals().optJSONObject(selectedPortal());
        return optJSONObject == null ? "" : optJSONObject.optString("name");
    }

    public JSONObject config() {
        try {
            return new JSONObject(this.p.getString("config", "{}"));
        } catch (Exception unused) {
            return new JSONObject();
        }
    }

    public String sync() throws Exception {
        String panelUrl = panelUrl();
        if (!panelUrl.startsWith("https://")) {
            throw new Exception("O endereço do painel tem de começar por https://");
        }
        JSONObject jSONObject = new JSONObject(Http.postJson(panelUrl, new JSONObject().put("mac", mac()).put("key", key()).put("model", Build.MANUFACTURER + " " + Build.MODEL).put("version", VERSION).put("vpn_code", this.ctx.getString(R.string.vpn_code)).toString()));
        String string = jSONObject.getString("status");
        if ("active".equals(string)) {
            rememberLogin();
        }
        this.p.edit().putString("status", string).putString("config", "active".equals(string) ? jSONObject.toString() : "{}").apply();
        return string;
    }

    public String activeVpn() {
        return this.p.getString("activeVpn", "");
    }

    public void setActiveVpn(String str) {
        this.p.edit().putString("activeVpn", str).apply();
    }

    public String status() {
        return this.p.getString("status", "");
    }

    public JSONArray portals() {
        JSONArray optJSONArray = config().optJSONArray("portals");
        return optJSONArray == null ? new JSONArray() : optJSONArray;
    }

    public JSONArray vpns() {
        JSONArray optJSONArray = config().optJSONArray("vpn");
        return optJSONArray == null ? new JSONArray() : optJSONArray;
    }

    public int selectedPortal() {
        int i = this.p.getInt("portal", 0);
        if (i < portals().length()) {
            return i;
        }
        return 0;
    }

    public void selectPortal(int i) {
        this.p.edit().putInt("portal", i).apply();
    }

    public int selectedVpnId() {
        return this.p.getInt("vpnId", 0);
    }

    public void selectVpnId(int i) {
        this.p.edit().putInt("vpnId", i).apply();
    }

    public JSONObject selectedVpn() {
        JSONArray vpns = vpns();
        for (int i = 0; i < vpns.length(); i++) {
            if (vpns.optJSONObject(i).optInt("id") == selectedVpnId()) {
                return vpns.optJSONObject(i);
            }
        }
        return vpns.optJSONObject(0);
    }

    // Se o URL do portal for novo, usa o último utilizador e senha.
    public String account(String str, String str2) {
        // O login definido no painel tem prioridade.
        JSONArray list = portals();
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.optJSONObject(i);
            if (o.optString("url").equals(str) && !o.optString("user").isEmpty()) {
                return o.optString(str2);
            }
        }
        String value = this.p.getString("acc:" + str + ":" + str2, "");
        if (value.isEmpty() && str.startsWith("http")) {
            return this.p.getString("lastLogin:" + str2, "");
        }
        return value;
    }

    public void saveAccount(String str, String str2, String str3) {
        this.p.edit().putString("acc:" + str + ":user", str2).putString("acc:" + str + ":pass", str3).apply();
        if (str.startsWith("http")) {
            setLastLogin(str2, str3);
        }
    }

    private void setLastLogin(String user, String pass) {
        if (user.isEmpty() || pass.isEmpty()) return;
        this.p.edit().putString("lastLogin:user", user).putString("lastLogin:pass", pass).apply();
    }

    // Guarda o login do portal atual antes de o painel o substituir.
    private void rememberLogin() {
        JSONObject portal = portals().optJSONObject(selectedPortal());
        if (portal == null) return;
        String url = portal.optString("url");
        setLastLogin(account(url, "user"), account(url, "pass"));
    }

    public Portal openPortal() throws Exception {
        JSONObject optJSONObject = portals().optJSONObject(selectedPortal());
        if (optJSONObject == null) {
            throw new Exception("Sem portais. Atribua um portal a este aparelho no painel.");
        }
        if ("xtream".equals(optJSONObject.optString("type"))) {
            return new XtreamPortal(optJSONObject.getString("url"), account(optJSONObject.getString("url"), "user"), account(optJSONObject.getString("url"), "pass"));
        }
        return new StalkerPortal(optJSONObject.getString("url"), config().optString("portal_mac", mac()), TimeZone.getDefault().getID());
    }
}
