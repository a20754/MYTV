package pt.minhatv.player;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public final class XtreamPortal implements Portal {
    private final String base, user, pass;

    public XtreamPortal(String url, String user, String pass) {
        this.base = url.trim().replaceAll("/(player_api\\.php.*)?$", "");
        this.user = user;
        this.pass = pass;
    }

    private JSONArray api(String query) throws Exception {
        String body = request(query);
        if (!body.startsWith("[")) throw new Exception("O portal recusou o utilizador ou a palavra-passe.");
        return new JSONArray(body);
    }

    private String request(String query) throws Exception {
        try {
            return Http.get(base + "/player_api.php?username=" + Http.enc(user)
                    + "&password=" + Http.enc(pass) + query, null).trim();
        } catch (java.io.IOException e) {
            throw new java.io.IOException("Portal Xtream: " + e.getMessage()
                    + ". Confirme no painel o tipo e o endereço do portal.");
        }
    }

    private static String decode(String s) {
        try {
            return new String(android.util.Base64.decode(s, android.util.Base64.DEFAULT), "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    @Override
    public List<Program> epg(Entry channel) throws Exception {
        List<Program> out = new ArrayList<>();
        String body = request("&action=get_short_epg&limit=8&stream_id=" + Http.enc(channel.id));
        if (!body.startsWith("{")) return out;
        JSONArray a = new JSONObject(body).optJSONArray("epg_listings");
        for (int i = 0; a != null && i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            out.add(new Program(decode(o.optString("title")), decode(o.optString("description")),
                    o.optLong("start_timestamp"), o.optLong("stop_timestamp")));
        }
        return out;
    }

    @Override
    public List<Entry> categories(boolean films) throws Exception {
        JSONArray a = api("&action=get_" + (films ? "vod" : "live") + "_categories");
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            out.add(new Entry(o.optString("category_id"), o.optString("category_name"), ""));
        }
        return out;
    }

    @Override
    public Page items(boolean films, String categoryId, int page) throws Exception {
        JSONArray a = api("&action=get_" + (films ? "vod" : "live") + "_streams&category_id=" + Http.enc(categoryId));
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            out.add(new Entry(o.optString("stream_id"), o.optString("name"),
                    films ? o.optString("container_extension", "mp4") : "ts"));
        }
        return new Page(out, false);
    }

    @Override
    public String streamUrl(boolean films, Entry e) {
        return base + (films ? "/movie/" : "/live/") + Http.enc(user) + "/" + Http.enc(pass) + "/" + e.id + "." + e.data;
    }
}
