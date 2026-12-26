package pt.minhatv.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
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
        Ui.text(this, col, getString(R.string.app_name), 30, Ui.ACCENT);
        Ui.text(this, col, "MAC do aparelho: " + store.mac(), 16, Color.LTGRAY);
        status = Ui.text(this, col, "", 16, Color.WHITE);
        vpnStatus = Ui.text(this, col, "", 16, Color.WHITE);

        tv = Ui.button(this, col, "TV em direto", () -> browse(false));
        films = Ui.button(this, col, "Filmes", () -> browse(true));
        portalButton = Ui.button(this, col, "Portal", this::choosePortal);
        vpnButton = Ui.button(this, col, "Ligar VPN", this::toggleVpn);
        vpnChoose = Ui.button(this, col, "Servidor VPN", this::chooseVpn);
        Ui.button(this, col, "Atualizar do painel", () -> sync(true));
        Ui.button(this, col, "Endereço do painel", this::editPanel);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        scroll.addView(col);
        setContentView(scroll);
        tv.requestFocus();
        refresh();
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
        if (request == Vpn.REQ_API || request == Vpn.REQ_VPN) {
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
        vpn.connect(v);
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
        vpnStatus.setText("VPN: " + label + (v == null ? "" : " · " + v.optString("name")));
        vpnButton.setText(vpn.isOn() ? "Desligar VPN" : "Ligar VPN");
        vpnButton.setEnabled(v != null || vpn.isOn());
        vpnChoose.setEnabled(store.vpns().length() > 1);

        JSONObject portal = store.portals().optJSONObject(store.selectedPortal());
        portalButton.setText(portal == null ? "Sem portal" : "Portal: " + portal.optString("name"));
        tv.setEnabled(portal != null);
        films.setEnabled(portal != null);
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

    private void editPanel() {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        e.setText(store.panelUrl());
        new AlertDialog.Builder(this).setTitle("Endereço do painel (…/api.php)").setView(e)
                .setPositiveButton("Guardar", (d, i) -> {
                    store.setPanelUrl(e.getText().toString());
                    sync(true);
                })
                .setNegativeButton("Cancelar", null).show();
    }
}
