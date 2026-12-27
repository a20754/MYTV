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
            Entry e = new Entry(o.optString("stream_id"), o.optString("name"),
                    films ? o.optString("container_extension", "mp4") : "ts");
            e.logo = o.optString("stream_icon");
            e.archive = o.optInt("tv_archive") == 1 ? o.optInt("tv_archive_duration", 1) : 0;
            out.add(e);
        }
        return new Page(out, false);
    }

    @Override
    public List<Entry> radios() throws Exception {
        java.util.Set<String> groups = new java.util.HashSet<>();
        for (Entry c : categories(false)) {
            if (Portal.isRadioGroup(c.name)) groups.add(c.id);
        }
        JSONArray a = api("&action=get_live_streams");
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            if (!o.optString("stream_type").startsWith("radio") && !groups.contains(o.optString("category_id"))) continue;
            Entry e = new Entry(o.optString("stream_id"), o.optString("name"), "ts");
            e.logo = o.optString("stream_icon");
            out.add(e);
        }
        return out;
    }

    @Override
    public String radioUrl(Entry e) {
        return streamUrl(false, e);
    }

    String expiry() throws Exception {
        long end = new org.json.JSONObject(request("")).getJSONObject("user_info").optLong("exp_date");
        return end <= 0 ? "sem limite" : new java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.ROOT)
                .format(new java.util.Date(end * 1000));
    }

    /** Todos os canais que o fornecedor grava no servidor. */
    List<Entry> archived() throws Exception {
        JSONArray a = api("&action=get_live_streams");
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            if (o.optInt("tv_archive") != 1) continue;
            Entry e = new Entry(o.optString("stream_id"), o.optString("name"), "ts");
            e.logo = o.optString("stream_icon");
            e.archive = o.optInt("tv_archive_duration", 1);
            out.add(e);
        }
        return out;
    }

    List<Entry> seriesCategories() throws Exception {
        JSONArray a = api("&action=get_series_categories");
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            out.add(new Entry(a.getJSONObject(i).optString("category_id"), a.getJSONObject(i).optString("category_name"), ""));
        }
        return out;
    }

    List<Entry> series(String category) throws Exception {
        JSONArray a = api("&action=get_series&category_id=" + Http.enc(category));
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Entry e = new Entry(o.optString("series_id"), o.optString("name"), "");
            e.logo = o.optString("cover");
            e.info = describe(o);
            e.backdrop = backdrop(o);
            out.add(e);
        }
        return out;
    }

    /** Informação TMDB tal como o fornecedor a envia. */
    private static String describe(JSONObject o) {
        StringBuilder s = new StringBuilder();
        String[][] fields = {{"Ano", "releasedate"}, {"Ano", "releaseDate"}, {"Género", "genre"},
                {"Pontuação", "rating"}, {"Duração", "duration"}, {"Elenco", "cast"}, {"", "plot"}};
        for (String[] f : fields) {
            String v = o.isNull(f[1]) ? "" : o.optString(f[1]);
            if (!v.isEmpty()) s.append(f[0].isEmpty() ? "\n" : f[0] + ": ").append(v).append('\n');
        }
        return s.toString();
    }

    private static String backdrop(JSONObject o) {
        JSONArray a = o.optJSONArray("backdrop_path");
        return a == null ? "" : a.optString(0);
    }

    String filmInfo(Entry e) throws Exception {
        JSONObject o = new JSONObject(request("&action=get_vod_info&vod_id=" + Http.enc(e.id))).optJSONObject("info");
        if (o == null) return "";
        e.backdrop = backdrop(o);
        return describe(o);
    }

    List<Entry> episodes(String id) throws Exception {
        JSONObject seasons = new JSONObject(request("&action=get_series_info&series_id=" + Http.enc(id)))
                .getJSONObject("episodes");
        List<Entry> out = new ArrayList<>();
        for (java.util.Iterator<String> it = seasons.keys(); it.hasNext(); ) {
            String season = it.next();
            JSONArray a = seasons.getJSONArray(season);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Entry(o.optString("id"), "T" + season + "  " + o.optString("title"),
                        o.optString("container_extension", "mp4")));
            }
        }
        return out;
    }

    String episodeUrl(Entry e) {
        return base + "/series/" + Http.enc(user) + "/" + Http.enc(pass) + "/" + e.id + "." + e.data;
    }

    /** Programas já emitidos e gravados no servidor. Em cada entrada, data é o endereço. */
    List<Entry> catchup(Entry channel) throws Exception {
        JSONArray a = new JSONObject(request("&action=get_simple_data_table&stream_id=" + Http.enc(channel.id)))
                .getJSONArray("epg_listings");
        List<Entry> out = new ArrayList<>();
        long now = System.currentTimeMillis() / 1000;
        for (int i = a.length() - 1; i >= 0; i--) {
            JSONObject o = a.getJSONObject(i);
            long from = o.optLong("start_timestamp"), to = o.optLong("stop_timestamp");
            String start = o.optString("start");
            if (o.optInt("has_archive") != 1 || to > now || start.length() < 16) continue;
            // O servidor espera a hora dele, no formato AAAA-MM-DD:HH-MM.
            String when = start.substring(0, 10) + ":" + start.substring(11, 16).replace(':', '-');
            out.add(new Entry(channel.id, start.substring(8, 10) + "/" + start.substring(5, 7) + " "
                    + start.substring(11, 16) + "  " + decode(o.optString("title")),
                    base + "/timeshift/" + Http.enc(user) + "/" + Http.enc(pass) + "/" + Math.max(1, (to - from) / 60)
                            + "/" + when + "/" + channel.id + ".ts"));
        }
        return out;
    }

    @Override
    public String streamUrl(boolean films, Entry e) {
        return base + (films ? "/movie/" : "/live/") + Http.enc(user) + "/" + Http.enc(pass) + "/" + e.id + "." + e.data;
    }
}
