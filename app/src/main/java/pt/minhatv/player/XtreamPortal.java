package pt.minhatv.player;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public final class XtreamPortal implements Portal {
    private final String base, user, pass;
    private final java.util.Set<String> adultLive = new java.util.HashSet<>(), adultFilms = new java.util.HashSet<>(),
            adultSeries = new java.util.HashSet<>();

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
        if (films) out.add(new Entry(RECENT, "🕒 Recentes", ""));
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Entry c = new Entry(o.optString("category_id"), o.optString("category_name"), "");
            c.adult = Parental.isAdultName(c.name);
            if (c.adult) (films ? adultFilms : adultLive).add(c.id);
            out.add(c);
        }
        return out;
    }

    private boolean adultChannel(JSONObject o, Entry e) {
        return o.optInt("is_adult") == 1 || adultLive.contains(o.optString("category_id"))
                || Parental.isAdultName(e.name);
    }

    /** Os mais recentes primeiro, pela data que o fornecedor indica. */
    private static List<JSONObject> newest(JSONArray a, String dateField) throws Exception {
        List<JSONObject> list = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) list.add(a.getJSONObject(i));
        java.util.Collections.sort(list, (x, y) -> Long.compare(y.optLong(dateField), x.optLong(dateField)));
        return list;
    }

    /** Filmes recentes, sem conteúdo para adultos. */
    private List<Entry> recentFilms() throws Exception {
        List<Entry> out = new ArrayList<>();
        for (JSONObject o : newest(api("&action=get_vod_streams"), "added")) {
            Entry e = new Entry(o.optString("stream_id"), o.optString("name"), o.optString("container_extension", "mp4"));
            if (o.optInt("is_adult") == 1 || adultFilms.contains(o.optString("category_id"))
                    || Parental.isAdultName(e.name)) continue;
            e.logo = o.optString("stream_icon");
            out.add(e);
            if (out.size() == RECENT_LIMIT) break;
        }
        return out;
    }

    @Override
    public Page items(boolean films, String categoryId, int page) throws Exception {
        if (films && RECENT.equals(categoryId)) return new Page(recentFilms(), false);
        JSONArray a = api("&action=get_" + (films ? "vod" : "live") + "_streams&category_id=" + Http.enc(categoryId));
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Entry e = new Entry(o.optString("stream_id"), o.optString("name"),
                    films ? o.optString("container_extension", "mp4") : "ts");
            e.logo = o.optString("stream_icon");
            e.archive = o.optInt("tv_archive") == 1 ? o.optInt("tv_archive_duration", 1) : 0;
            e.adult = films ? o.optInt("is_adult") == 1 || adultFilms.contains(categoryId) : adultChannel(o, e);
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
        categories(false); // para saber que grupos são de adultos
        JSONArray a = api("&action=get_live_streams");
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            if (o.optInt("tv_archive") != 1) continue;
            Entry e = new Entry(o.optString("stream_id"), o.optString("name"), "ts");
            e.logo = o.optString("stream_icon");
            e.archive = o.optInt("tv_archive_duration", 1);
            e.adult = adultChannel(o, e);
            out.add(e);
        }
        return out;
    }

    List<Entry> seriesCategories() throws Exception {
        JSONArray a = api("&action=get_series_categories");
        List<Entry> out = new ArrayList<>();
        out.add(new Entry(RECENT, "🕒 Recentes", ""));
        for (int i = 0; i < a.length(); i++) {
            Entry c = new Entry(a.getJSONObject(i).optString("category_id"), a.getJSONObject(i).optString("category_name"), "");
            c.adult = Parental.isAdultName(c.name);
            if (c.adult) adultSeries.add(c.id);
            out.add(c);
        }
        return out;
    }

    List<Entry> series(String category) throws Exception {
        boolean recent = RECENT.equals(category);
        JSONArray a = api("&action=get_series" + (recent ? "" : "&category_id=" + Http.enc(category)));
        List<JSONObject> found = new ArrayList<>();
        if (recent) found = newest(a, "last_modified");
        else for (int i = 0; i < a.length(); i++) found.add(a.getJSONObject(i));
        List<Entry> out = new ArrayList<>();
        for (JSONObject o : found) {
            if (recent && (adultSeries.contains(o.optString("category_id"))
                    || Parental.isAdultName(o.optString("name")))) continue;
            if (recent && out.size() == RECENT_LIMIT) break;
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
