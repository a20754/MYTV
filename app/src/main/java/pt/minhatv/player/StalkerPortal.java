package pt.minhatv.player;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Portal Stalker / Ministra, identificado pelo MAC. */
public final class StalkerPortal implements Portal {
    private static final String UA = "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 "
            + "(KHTML, like Gecko) MAG200 stbapp ver: 2 rev: 250 Safari/533.3";

    private final String url, mac, timezone;
    private String endpoint;
    private volatile String token = "";
    private JSONArray channels;
    private final java.util.Set<String> adultLive = new java.util.HashSet<>(), adultFilms = new java.util.HashSet<>();

    public StalkerPortal(String url, String mac, String timezone) {
        this.url = url.trim();
        this.mac = mac;
        this.timezone = timezone;
    }

    private Map<String, String> headers() {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("User-Agent", UA);
        h.put("X-User-Agent", "Model: MAG254; Link: Ethernet");
        h.put("Referer", url);
        h.put("Cookie", "mac=" + Http.enc(mac) + "; stb_lang=pt; timezone=" + Http.enc(timezone));
        if (!token.isEmpty()) h.put("Authorization", "Bearer " + token);
        return h;
    }

    private Object raw(String query) throws Exception {
        String body = Http.get(endpoint + "?" + query + "&JsHttpRequest=1-xml", headers()).trim();
        if (!body.startsWith("{")) throw new IOException("O portal não autorizou este MAC.");
        return new JSONObject(body).opt("js");
    }

    /** Os portais usam caminhos diferentes: tenta os habituais até um responder ao handshake. */
    private synchronized void connect() throws Exception {
        if (!token.isEmpty()) return;
        URL u = new URL(url);
        String root = u.getProtocol() + "://" + u.getAuthority();
        String dir = u.getPath().replaceAll("/(c/?)?(index\\.html)?$", "").replaceAll("/$", "");
        String[] candidates = url.endsWith(".php") ? new String[]{url} : new String[]{
                root + dir + "/portal.php",
                root + dir + "/server/load.php",
                root + "/portal.php",
                root + "/stalker_portal/server/load.php"};
        Exception last = null, notFound = null;
        for (String c : candidates) {
            endpoint = c;
            try {
                Object js = raw("type=stb&action=handshake&token=");
                if (js instanceof JSONObject) {
                    token = ((JSONObject) js).optString("token");
                    if (!token.isEmpty()) {
                        raw("type=stb&action=get_profile");
                        return;
                    }
                }
            } catch (Exception e) {
                token = "";
                // Um 404 só diz que este caminho não existe: não esconde um erro mais útil.
                if (String.valueOf(e.getMessage()).contains("404")) notFound = e;
                else last = e;
            }
        }
        if (last == null) last = notFound;
        throw new IOException("Portal Stalker: não foi possível ligar" + (last == null ? "" : " (" + last.getMessage() + ")")
                + ". Confirme o endereço e se o MAC está ativo.");
    }

    private Object call(String query) throws Exception {
        connect();
        try {
            return raw(query);
        } catch (Exception e) {
            token = ""; // o token pode ter expirado: repete uma vez
            connect();
            return raw(query);
        }
    }

    @Override
    public List<Entry> categories(boolean films) throws Exception {
        Object js = call(films ? "type=vod&action=get_categories" : "type=itv&action=get_genres");
        if (!(js instanceof JSONArray)) throw new IOException("O portal não devolveu categorias.");
        JSONArray a = (JSONArray) js;
        List<Entry> out = new ArrayList<>();
        if (films) out.add(new Entry(RECENT, "🕒 Recentes", ""));
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Entry c = new Entry(o.optString("id"), o.optString("title"), "");
            c.adult = o.optInt("censored") == 1 || Parental.isAdultName(c.name);
            if (c.adult) (films ? adultFilms : adultLive).add(c.id);
            out.add(c);
        }
        return out;
    }

    @Override
    public synchronized Page items(boolean films, String categoryId, int page) throws Exception {
        List<Entry> out = new ArrayList<>();
        if (films) {
            boolean recent = RECENT.equals(categoryId);
            JSONObject js = (JSONObject) call("type=vod&action=get_ordered_list&category="
                    + (recent ? "*" : Http.enc(categoryId)) + "&sortby=added&p=" + page);
            JSONArray a = js.getJSONArray("data");
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Entry e = new Entry(o.optString("id"), o.optString("name"), o.optString("cmd"));
                e.adult = o.optInt("censored") == 1 || adultFilms.contains(categoryId)
                        || adultFilms.contains(o.optString("category_id"));
                if (!recent || !e.adult && !Parental.isAdultName(e.name)) out.add(e);
            }
            int per = js.optInt("max_page_items", 0);
            Page result = new Page(out, per > 0 && page * per < js.optInt("total_items", 0));
            result.total = recent ? 0 : js.optInt("total_items", 0);
            return result;
        }
        if (channels == null) {
            channels = ((JSONObject) call("type=itv&action=get_all_channels")).getJSONArray("data");
        }
        for (int i = 0; i < channels.length(); i++) {
            JSONObject o = channels.getJSONObject(i);
            if ("*".equals(categoryId) || categoryId.equals(o.optString("tv_genre_id"))) {
                Entry e = new Entry(o.optString("id"), o.optString("name"), o.optString("cmd"));
                e.adult = o.optInt("censored") == 1 || adultLive.contains(o.optString("tv_genre_id"))
                        || Parental.isAdultName(e.name);
                out.add(e);
            }
        }
        return new Page(out, false);
    }

    /** Primeiro a secção de rádio do portal; se não houver, os grupos de TV chamados "Rádio". */
    @Override
    public List<Entry> radios() throws Exception {
        List<Entry> out = new ArrayList<>();
        Exception failure = null;
        try {
            for (int page = 1; page <= 100; page++) {
                JSONObject js = (JSONObject) call("type=radio&action=get_ordered_list&sortby=number&p=" + page);
                JSONArray a = js.getJSONArray("data");
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    Entry e = new Entry(o.optString("id"), o.optString("name"), o.optString("cmd"));
                    e.info = "radio";
                    String logo = o.optString("logo");
                    if (logo.startsWith("http")) e.logo = logo;
                    out.add(e);
                }
                if (a.length() == 0 || out.size() >= js.optInt("total_items", 0)) break;
            }
        } catch (Exception e) {
            failure = e;
        }
        if (!out.isEmpty()) return out;
        for (Entry c : categories(false)) {
            if (Portal.isRadioGroup(c.name)) out.addAll(items(false, c.id, 1).entries);
        }
        if (out.isEmpty() && failure != null) throw failure;
        return out;
    }

    @Override
    public String radioUrl(Entry e) throws Exception {
        if (!"radio".equals(e.info)) return streamUrl(false, e);
        String link = e.data.trim().replaceFirst("^\\S+\\s+(?=[a-z]+://)", "");
        if (!link.matches("(?i)^(https?|rtsp|rtmp)://.*")) throw new IOException("O portal não devolveu o endereço da rádio.");
        return link;
    }

    @Override
    public List<Program> epg(Entry channel) throws Exception {
        connect();
        // Sem repetição: um portal sem guia não deve obrigar a novo início de sessão.
        Object js = raw("type=itv&action=get_short_epg&size=8&ch_id=" + Http.enc(channel.id));
        List<Program> out = new ArrayList<>();
        if (!(js instanceof JSONArray)) return out;
        JSONArray a = (JSONArray) js;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            out.add(new Program(o.optString("name"), o.optString("descr"),
                    o.optLong("start_timestamp"), o.optLong("stop_timestamp")));
        }
        return out;
    }

    @Override
    public String streamUrl(boolean films, Entry e) throws Exception {
        Object js = call("type=" + (films ? "vod" : "itv") + "&action=create_link&cmd=" + Http.enc(e.data));
        String cmd = js instanceof JSONObject ? ((JSONObject) js).optString("cmd") : "";
        // A resposta costuma vir como "ffmpeg http://..."
        String link = cmd.trim().replaceFirst("^\\S+\\s+(?=[a-z]+://)", "");
        if (!link.matches("(?i)^(https?|rtsp|rtmp)://.*")) throw new IOException("O portal não devolveu o endereço do vídeo.");
        return link;
    }
}
