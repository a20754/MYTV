package pt.minhatv.player;

import java.util.List;

/** Interface comum aos portais Stalker e Xtream. */
public interface Portal {
    /** Categoria especial com o último conteúdo adicionado. */
    String RECENT = "recentes";
    int RECENT_LIMIT = 100;

    final class Entry {
        public final String id;
        public final String name;
        /** Stalker: "cmd" do canal. Xtream: extensão do ficheiro. */
        public final String data;
        /** Capa ou logótipo, texto descritivo e dias de catch-up (vêm do fornecedor). */
        public String logo = "", info = "", backdrop = "";
        public int archive;
        /** Conteúdo para adultos: pede o código parental. */
        public boolean adult;

        public Entry(String id, String name, String data) {
            this.id = id;
            this.name = name;
            this.data = data;
        }

        @Override
        public String toString() {
            return adult ? "🔒 " + name : name;
        }
    }

    final class Page {
        public final List<Entry> entries;
        public final boolean hasMore;
        /** Total indicado pelo portal; 0 se não for conhecido. */
        public int total;

        public Page(List<Entry> entries, boolean hasMore) {
            this.entries = entries;
            this.hasMore = hasMore;
        }
    }

    List<Entry> categories(boolean films) throws Exception;

    /** page começa em 1. */
    Page items(boolean films, String categoryId, int page) throws Exception;

    String streamUrl(boolean films, Entry e) throws Exception;

    /** Todas as rádios que o portal disponibiliza. */
    List<Entry> radios() throws Exception;

    String radioUrl(Entry e) throws Exception;

    /** Grupos com "Rádio" no nome também contam como rádios. */
    static boolean isRadioGroup(String name) {
        return java.util.regex.Pattern.compile("(^|[^\\p{L}])r[aá]dios?($|[^\\p{L}])",
                java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE)
                .matcher(name).find();
    }

    /** Programa atual e seguintes de um canal. Lista vazia se o portal não tiver guia. */
    List<Program> epg(Entry channel) throws Exception;
}
