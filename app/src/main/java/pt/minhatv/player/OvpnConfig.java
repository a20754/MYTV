package pt.minhatv.player;

public final class OvpnConfig {
    private OvpnConfig() {}

    /** Mete o utilizador e a palavra-passe dentro da configuração, se o painel os tiver. */
    public static String withAuth(String config, String user, String pass) {
        if (user == null || user.isEmpty()) return config;
        String clean = config
                .replaceAll("(?s)<auth-user-pass>.*?</auth-user-pass>\\s*", "")
                .replaceAll("(?m)^[ \\t]*auth-user-pass([ \\t].*)?$\\r?\\n?", "");
        return clean.replaceAll("\\s*$", "") + "\n<auth-user-pass>\n" + user + "\n" + pass + "\n</auth-user-pass>\n";
    }
}
