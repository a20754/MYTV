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
        String body = Http.get(base + "/player_api.php?username=" + Http.enc(user)
                + "&password=" + Http.enc(pass) + query, null).trim();
        if (!body.startsWith("[")) throw new Exception("O portal recusou o utilizador ou a palavra-passe.");
        return new JSONArray(body);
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
