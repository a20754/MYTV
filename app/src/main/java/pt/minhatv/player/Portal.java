package pt.minhatv.player;

import java.util.List;

/** Interface comum aos portais Stalker e Xtream. */
public interface Portal {
    final class Entry {
        public final String id;
        public final String name;
        /** Stalker: "cmd" do canal. Xtream: extensão do ficheiro. */
        public final String data;
        /** Capa ou logótipo, texto descritivo e dias de catch-up (vêm do fornecedor). */
        public String logo = "", info = "", backdrop = "";
        public int archive;

        public Entry(String id, String name, String data) {
            this.id = id;
            this.name = name;
            this.data = data;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    final class Page {
        public final List<Entry> entries;
        public final boolean hasMore;

        public Page(List<Entry> entries, boolean hasMore) {
            this.entries = entries;
            this.hasMore = hasMore;
        }
    }

    List<Entry> categories(boolean films) throws Exception;

    /** page começa em 1. */
    Page items(boolean films, String categoryId, int page) throws Exception;

    String streamUrl(boolean films, Entry e) throws Exception;

    /** Programa atual e seguintes de um canal. Lista vazia se o portal não tiver guia. */
    List<Program> epg(Entry channel) throws Exception;
}
