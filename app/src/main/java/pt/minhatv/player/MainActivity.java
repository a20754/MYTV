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
    private Button tv, accountItem, vpnItem, serverItem;
    private TextView expiry;
    private boolean autoDone, syncing;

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

        LinearLayout screen = new LinearLayout(this);
        screen.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, new int[]{0xFF1B2B52, 0xFF070B14}));

        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(Ui.dp(this, 24), Ui.dp(this, 18), Ui.dp(this, 14), Ui.dp(this, 18));
        Ui.text(this, menu, getString(R.string.app_name), 28, Ui.ACCENT);
        tv = entry(menu, R.drawable.ic_tv, "TV", () -> open(false));
        entry(menu, R.drawable.ic_film, "Filmes", () -> open(true));
        entry(menu, R.drawable.ic_film, "Séries", this::series);
        entry(menu, R.drawable.ic_sync, "Atualizar a lista", () -> sync(true));
        entry(menu, R.drawable.ic_rec, "Gravações", () -> startActivity(new Intent(this, RecordingsActivity.class)));
        entry(menu, R.drawable.ic_key, "Cronograma", this::schedule);
        android.view.View line = new android.view.View(this);
        line.setBackgroundColor(0x55FFFFFF);
        menu.addView(line, new LinearLayout.LayoutParams(-1, Ui.dp(this, 1)));
        accountItem = entry(menu, R.drawable.ic_user, "Conta", this::account);
        vpnItem = entry(menu, R.drawable.ic_vpn, "Ligar VPN", this::toggleVpn);
        serverItem = entry(menu, R.drawable.ic_server, "Servidor VPN", this::chooseVpn);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xE6101D40);
        scroll.addView(menu);
        screen.addView(scroll, new LinearLayout.LayoutParams(Ui.dp(this, 300), -1));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(android.view.Gravity.END);
        col.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 40), Ui.dp(this, 24));
        android.widget.TextClock clock = new android.widget.TextClock(this);
        clock.setFormat24Hour("HH:mm  |  EEE, d MMM");
        clock.setFormat12Hour("HH:mm  |  EEE, d MMM");
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(22);
        col.addView(clock);
        status = Ui.text(this, col, "", 18, Color.WHITE);
        vpnStatus = Ui.text(this, col, "", 18, Color.WHITE);
        expiry = Ui.text(this, col, "", 20, Ui.ACCENT);
        Ui.text(this, col, "MAC: " + store.mac(), 14, Color.LTGRAY);
        screen.addView(col, new LinearLayout.LayoutParams(0, -1, 1));
        setContentView(screen);
        tv.requestFocus();
        refresh();
        Reminders.schedule(this); // repõe os lembretes após reiniciar o aparelho
    }

    /** Linha do menu lateral: ícone à esquerda e destaque arredondado. */
    private Button entry(LinearLayout menu, int icon, String text, Runnable action) {
        Button b = Ui.button(this, menu, text, action);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 40));
        lp.topMargin = Ui.dp(this, 2);
        b.setLayoutParams(lp);
        b.setTextSize(18);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setGravity(android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.START);
        b.setCompoundDrawablesWithIntrinsicBounds(icon, 0, 0, 0);
        b.setCompoundDrawablePadding(Ui.dp(this, 14));
        b.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 8), 0);
        android.graphics.drawable.StateListDrawable bg = new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, pill(0xFFE08A00));
        bg.addState(new int[]{android.R.attr.state_pressed}, pill(0xFFE08A00));
        bg.addState(new int[]{}, pill(0x00000000));
        b.setBackground(bg);
        return b;
    }

    private android.graphics.drawable.GradientDrawable pill(int color) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(Ui.dp(this, 23));
        return d;
    }

    private void schedule() {
        String[] list = Reminders.list(this);
        if (list.length == 0) Ui.toast(this, "Sem programas agendados. Crie um lembrete num canal.");
        else new AlertDialog.Builder(this).setTitle("Cronograma").setItems(list, null).show();
    }

    /** Data de expiração da conta, pedida ao fornecedor. */
    private void loadExpiry() {
        Ui.background(this, () -> {
            Portal p = store.openPortal();
            return p instanceof XtreamPortal ? ((XtreamPortal) p).expiry() : "indisponível neste portal";
        }, text -> expiry.setText("Expira: " + text), e -> expiry.setText("Expira: indisponível"));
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

    /** Liga ao abrir só se o painel o pedir; volta a ligar se o ficheiro mudar com a VPN ligada. */
    private void applyVpnChanges() {
        JSONObject v = store.selectedVpn();
        String activeVpn = store.activeVpn();
        if (!"active".equals(store.status())) {
            if (!activeVpn.isEmpty()) vpn.disconnect();
            store.setActiveVpn("");
            return;
        }
        if (v == null) return;
        if (vpn.isOn()) {
            if (!activeVpn.isEmpty() && !activeVpn.equals(v.toString())) startVpn(v);
        } else if (!autoDone && store.config().optBoolean("vpn_auto")) {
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
        vpnStatus.setVisibility(v != null || vpn.isOn() ? android.view.View.VISIBLE : android.view.View.GONE);

        JSONObject portal = currentPortal();
        boolean account = v != null && !v.optString("username").isEmpty()
                || portal != null && "xtream".equals(portal.optString("type"));
        accountItem.setVisibility(account ? android.view.View.VISIBLE : android.view.View.GONE);
        vpnItem.setText(vpn.isOn() ? "Desligar VPN" : "Ligar VPN");
        vpnItem.setVisibility(v != null || vpn.isOn() ? android.view.View.VISIBLE : android.view.View.GONE);
        serverItem.setVisibility(store.vpns().length() > 1 ? android.view.View.VISIBLE : android.view.View.GONE);
        loadExpiry();
        Updater.check(this, store.config());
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
