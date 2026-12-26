package pt.minhatv.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

public class MainActivity extends Activity {
    private static final long EVERY = 15 * 60 * 1000L;

    private final Handler timer = new Handler(Looper.getMainLooper());
    private Store store;
    private Vpn vpn;
    private TextView status, vpnStatus;
    private Button tv, films, portalButton, vpnButton, vpnChoose;
    private boolean autoDone, syncing;
    private android.webkit.WebView web;
    private volatile String state = "{}";

    private final Runnable periodic = new Runnable() {
        @Override
        public void run() {
            sync(false);
            timer.postDelayed(this, EVERY);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        vpn = new Vpn(this, s -> refresh());

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 32);
        col.setPadding(pad, pad / 2, pad, pad / 2);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        col.addView(header, new LinearLayout.LayoutParams(-1, -2));
        TextView title = Ui.text(this, header, getString(R.string.app_name), 30, Ui.ACCENT);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        android.widget.TextClock clock = new android.widget.TextClock(this);
        clock.setFormat24Hour("HH:mm  |  EEE, d MMM");
        clock.setFormat12Hour("HH:mm  |  EEE, d MMM");
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(20);
        header.addView(clock);
        status = Ui.text(this, col, "", 19, Color.WHITE);
        vpnStatus = Ui.text(this, col, "", 19, Color.WHITE);

        LinearLayout r1 = row(col), r2 = row(col), r3 = row(col);
        tv = tile(r1, R.drawable.ic_tv, "TV em direto e guia", () -> open(false));
        films = tile(r1, R.drawable.ic_film, "Filmes", () -> open(true));
        tile(r1, R.drawable.ic_rec, "Gravações", () -> startActivity(new Intent(this, RecordingsActivity.class)));
        portalButton = tile(r2, R.drawable.ic_portal, "Portal", this::choosePortal);
        tile(r2, R.drawable.ic_user, "Conta", this::account);
        tile(r2, R.drawable.ic_sync, "Atualizar do painel", () -> sync(true));
        vpnButton = tile(r3, R.drawable.ic_vpn, "Ligar VPN", this::toggleVpn);
        vpnChoose = tile(r3, R.drawable.ic_server, "Servidor VPN", this::chooseVpn);
        tile(r3, R.drawable.ic_key, "Código VPN", this::vpnCode);
        Ui.text(this, col, "MAC do aparelho: " + store.mac(), 13, Color.LTGRAY);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        scroll.addView(col);
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.addView(scroll);
        setContentView(root);
        tv.requestFocus();
        webHome(root);
        refresh();
        Reminders.schedule(this); // repõe os lembretes após reiniciar o aparelho
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout r = new LinearLayout(this);
        parent.addView(r, new LinearLayout.LayoutParams(-1, -2));
        return r;
    }

    private android.graphics.drawable.Drawable card() {
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, shape(0xFFE08A00, 0xFFFFFFFF));
        s.addState(new int[]{android.R.attr.state_pressed}, shape(0xFFE08A00, 0xFFFFFFFF));
        s.addState(new int[]{}, shape(0xFF182744, 0xFF2C4270));
        return s;
    }

    private android.graphics.drawable.GradientDrawable shape(int fill, int line) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(fill);
        d.setStroke(Ui.dp(this, 2), line);
        d.setCornerRadius(Ui.dp(this, 14));
        return d;
    }

    /** Cartão do menu: os cartões da mesma linha dividem a largura. */
    private Button tile(LinearLayout row, int icon, String text, Runnable action) {
        Button b = Ui.button(this, row, text, action);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 92), 1);
        lp.setMargins(Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6), 0);
        b.setLayoutParams(lp);
        lp.height = Ui.dp(this, 112);
        b.setTextSize(21);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setCompoundDrawablesWithIntrinsicBounds(0, icon, 0, 0);
        b.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 12));
        b.setBackground(card());
        return b;
    }

    /** Ecrã inicial vindo do painel. Se falhar, ficam os botões nativos por baixo. */
    private void webHome(android.widget.FrameLayout root) {
        String panel = store.panelUrl();
        if (!panel.startsWith("https://")) return;
        String home = panel.substring(0, panel.lastIndexOf('/') + 1) + "app/index.html";
        String host = android.net.Uri.parse(home).getHost();
        web = new android.webkit.WebView(this);
        web.setVisibility(android.view.View.INVISIBLE);
        web.getSettings().setJavaScriptEnabled(true);
        web.addJavascriptInterface(new Bridge(), "Tv");
        web.setWebViewClient(new android.webkit.WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(android.webkit.WebView v, android.webkit.WebResourceRequest r) {
                // A ponte com a app só pode ficar disponível para o próprio painel.
                return !"https".equals(r.getUrl().getScheme()) || !host.equals(r.getUrl().getHost());
            }
        });
        root.addView(web);
        web.loadUrl(home);
    }

    private final class Bridge {
        @android.webkit.JavascriptInterface
        public void ready() {
            runOnUiThread(() -> {
                web.setVisibility(android.view.View.VISIBLE);
                web.requestFocus();
            });
        }

        @android.webkit.JavascriptInterface
        public void open(String what) {
            runOnUiThread(() -> {
                if (what.equals("live") && tv.isEnabled()) tv.performClick();
                else if (what.equals("films") && films.isEnabled()) films.performClick();
                else if (what.equals("records")) startActivity(new Intent(MainActivity.this, RecordingsActivity.class));
                else if (what.equals("portal")) choosePortal();
                else if (what.equals("account")) account();
                else if (what.equals("series")) series();
                else if (what.equals("schedule")) {
                    String[] list = Reminders.list(MainActivity.this);
                    if (list.length == 0) Ui.toast(MainActivity.this, "Sem programas agendados. Crie um lembrete num canal.");
                    else new AlertDialog.Builder(MainActivity.this).setTitle("Cronograma").setItems(list, null).show();
                }
                else if (what.equals("vpn") && vpnButton.isEnabled()) toggleVpn();
                else if (what.equals("server") && vpnChoose.isEnabled()) chooseVpn();
                else if (what.equals("code")) vpnCode();
                else if (what.equals("sync")) {
                    sync(true);
                    web.reload();
                }
            });
        }

        @android.webkit.JavascriptInterface
        public String info() {
            return state;
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        vpn.bind();
        timer.post(periodic);
    }

    @Override
    protected void onStop() {
        super.onStop();
        timer.removeCallbacks(periodic);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        vpn.unbind(); // a VPN continua ligada; só se desliga a comunicação
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == Vpn.REQ_VPN) {
            if (result == RESULT_OK) vpn.proceed();
            else vpn.cancel();
        }
    }

    private void sync(boolean manual) {
        if (syncing) return;
        syncing = true;
        if (manual) status.setText("A atualizar…");
        Ui.background(this, store::sync, s -> {
            syncing = false;
            refresh();
            applyVpnChanges();
            if (manual) Ui.toast(this, "Configuração atualizada");
        }, e -> {
            syncing = false;
            refresh();
            if (manual || store.status().isEmpty()) Ui.toast(this, "Sem ligação ao painel: " + e.getMessage());
        });
    }

    /** Liga automaticamente e volta a ligar se o ficheiro .ovpn mudar no painel. */
    private void applyVpnChanges() {
        JSONObject v = store.selectedVpn();
        String activeVpn = store.activeVpn();
        if (!"active".equals(store.status())) {
            if (!activeVpn.isEmpty()) vpn.disconnect();
            store.setActiveVpn("");
            return;
        }
        if (v == null) return;
        if (!activeVpn.isEmpty() && vpn.isOn() && !activeVpn.equals(v.toString())) {
            startVpn(v);
        } else if (!autoDone && store.config().optBoolean("vpn_auto") && !vpn.isOn()) {
            startVpn(v);
        }
        autoDone = true;
    }

    private void startVpn(JSONObject v) {
        store.setActiveVpn(v.toString());
        String key = "vpn" + v.optInt("id");
        // Só pede dados se o ficheiro .ovpn exigir utilizador e palavra-passe.
        if (!v.optString("username").isEmpty() || !v.optString("config").matches("(?s).*(^|\\n)[ \\t]*auth-user-pass[ \\t\\r]*(\\n.*|$)")) {
            vpn.connect(v);
        } else if (store.account(key, "user").isEmpty()) {
            login("VPN: " + v.optString("name"), key, () -> startVpn(v));
        } else {
            try {
                vpn.connect(new JSONObject(v.toString()).put("username", store.account(key, "user"))
                        .put("password", store.account(key, "pass")));
            } catch (org.json.JSONException e) {
                Ui.toast(this, e.getMessage());
            }
        }
    }

    private JSONObject currentPortal() {
        return store.portals().optJSONObject(store.selectedPortal());
    }

    private void open(boolean isFilms) {
        JSONObject o = currentPortal();
        if (o == null) return;
        String url = o.optString("url");
        if ("xtream".equals(o.optString("type")) && store.account(url, "user").isEmpty()) {
            login(o.optString("name"), url, () -> open(isFilms));
        } else if (isFilms && "xtream".equals(o.optString("type"))) {
            startActivity(new Intent(this, VodActivity.class));
        } else if (isFilms) {
            browse(true);
        } else {
            startActivity(new Intent(this, LiveActivity.class));
        }
    }

    private void series() {
        JSONObject o = currentPortal();
        if (o == null || !"xtream".equals(o.optString("type"))) {
            Ui.toast(this, "Séries só em portais Xtream");
        } else if (store.account(o.optString("url"), "user").isEmpty()) {
            login(o.optString("name"), o.optString("url"), this::series);
        } else {
            startActivity(new Intent(this, VodActivity.class).putExtra("series", true));
        }
    }

    /** Alterar os dados guardados do portal e, se houver, da VPN. */
    private void account() {
        JSONObject o = currentPortal(), v = store.selectedVpn();
        java.util.List<String> names = new java.util.ArrayList<>(), keys = new java.util.ArrayList<>();
        if (o != null && "xtream".equals(o.optString("type"))) {
            names.add(o.optString("name"));
            keys.add(o.optString("url"));
        }
        if (v != null) {
            names.add("VPN: " + v.optString("name"));
            keys.add("vpn" + v.optInt("id"));
        }
        if (names.isEmpty()) {
            Ui.toast(this, "Este portal usa o MAC do aparelho");
            return;
        }
        new AlertDialog.Builder(this).setTitle("Conta").setItems(names.toArray(new String[0]),
                (d, i) -> login(names.get(i), keys.get(i), () -> { })).show();
    }

    private void login(String title, String key, Runnable then) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        android.widget.EditText user = new android.widget.EditText(this);
        android.widget.EditText pass = new android.widget.EditText(this);
        user.setHint("Utilizador");
        user.setSingleLine(true);
        user.setText(store.account(key, "user"));
        pass.setHint("Palavra-passe");
        pass.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(user);
        box.addView(pass);
        new AlertDialog.Builder(this).setTitle(title).setView(box)
                .setPositiveButton("Entrar", (d, w) -> {
                    String u = user.getText().toString().trim(), s = pass.getText().toString().trim();
                    if (u.isEmpty() || s.isEmpty()) {
                        Ui.toast(this, "Preencha os dois campos");
                        return;
                    }
                    store.saveAccount(key, u, s);
                    then.run();
                })
                .setNegativeButton("Cancelar", null).show();
    }

    /** Código definido no painel; sem ele o painel não entrega a VPN. */
    private void vpnCode() {
        android.widget.EditText code = new android.widget.EditText(this);
        code.setSingleLine(true);
        code.setText(store.account("panel", "pass"));
        new AlertDialog.Builder(this).setTitle("Código VPN do painel").setView(code)
                .setPositiveButton("Guardar", (d, w) -> {
                    store.saveAccount("panel", "vpn", code.getText().toString().trim());
                    sync(true);
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void refresh() {
        String s = store.status();
        String msg;
        if (s.equals("active")) msg = "Aparelho ativo";
        else if (s.equals("pending")) msg = "A aguardar aprovação no painel";
        else if (s.equals("blocked")) msg = "Aparelho bloqueado";
        else if (s.equals("key_mismatch")) msg = "Peça para repor a chave deste aparelho no painel";
        else msg = "Ainda sem configuração";
        status.setText(msg);

        String state = vpn.state();
        String label = state.equals("CONNECTED") ? "ligada" : vpn.isOn() ? "a ligar…"
                : state.equals("AUTH_FAILED") ? "utilizador ou palavra-passe recusados" : "desligada";
        if (state.startsWith("Erro") || state.startsWith("Instale")) label = state;
        JSONObject v = store.selectedVpn();
        if (v == null && !vpn.isOn()) label = "sem servidor: " + store.config().optString("vpn_info", "atualize o api.php no servidor");
        vpnStatus.setText("VPN: " + label + (v == null ? "" : " · " + v.optString("name")));
        vpnButton.setText(vpn.isOn() ? "Desligar VPN" : "Ligar VPN");
        
        vpnChoose.setEnabled(store.vpns().length() > 1);

        JSONObject portal = store.portals().optJSONObject(store.selectedPortal());
        portalButton.setText(portal == null ? "Sem portal" : "Portal: " + portal.optString("name"));
        tv.setEnabled(portal != null);
        films.setEnabled(portal != null);
        try {
            state = new JSONObject().put("status", msg).put("vpn", vpnStatus.getText().toString())
                    .put("portal", portalButton.getText().toString()).put("mac", store.mac()).toString();
        } catch (org.json.JSONException ignored) {
        }
    }

    private void browse(boolean isFilms) {
        startActivity(new Intent(this, BrowseActivity.class).putExtra("films", isFilms));
    }

    private void toggleVpn() {
        if (vpn.isOn()) {
            store.setActiveVpn("");
            vpn.disconnect();
        } else if (store.selectedVpn() != null) {
            startVpn(store.selectedVpn());
        } else {
            Ui.toast(this, vpnStatus.getText().toString());
            sync(true);
        }
    }

    private String[] names(JSONArray a) {
        String[] n = new String[a.length()];
        for (int i = 0; i < n.length; i++) n[i] = a.optJSONObject(i).optString("name");
        return n;
    }

    private void choosePortal() {
        JSONArray a = store.portals();
        if (a.length() < 2) return;
        new AlertDialog.Builder(this).setTitle("Portal").setItems(names(a), (d, i) -> {
            store.selectPortal(i);
            refresh();
        }).show();
    }

    private void chooseVpn() {
        JSONArray a = store.vpns();
        new AlertDialog.Builder(this).setTitle("Servidor VPN").setItems(names(a), (d, i) -> {
            store.selectVpnId(a.optJSONObject(i).optInt("id"));
            if (vpn.isOn()) startVpn(store.selectedVpn());
            refresh();
        }).show();
    }
}
