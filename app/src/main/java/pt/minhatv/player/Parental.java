package pt.minhatv.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.app.Application;
import android.os.Bundle;
import android.text.InputType;
import android.widget.EditText;

import java.util.regex.Pattern;

/** Controlo parental: os conteúdos para adultos pedem um código de 4 algarismos. */
final class Parental {
    /**
     * Aberto só enquanto se está dentro do conteúdo para adultos. Volta a fechar ao entrar noutro
     * grupo ou canal, ao voltar ao menu e quando a app sai do ecrã.
     */
    private static boolean unlocked, watching;
    private static int screens;
    private static final Pattern ADULT = Pattern.compile(
            "adult(?!\\s*swim)|porn|xxx|er[oó]tic|\\+\\s?18|18\\s?\\+|18\\s?anos|playboy|hustler|brazzers"
                    + "|penthouse|dorcel|redlight|\\bsexy?\\b(?!\\s+(and|&|education))|\\bhot\\s?(club|tv)\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private Parental() {
    }

    static boolean isAdultName(String name) {
        // NFKC: alguns fornecedores escrevem os nomes com letras "decorativas".
        return ADULT.matcher(java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKC)).find();
    }

    static boolean locked(Portal.Entry e) {
        return e != null && e.adult && !unlocked;
    }

    static void lock() {
        unlocked = false;
    }

    private static void open() {
        unlocked = true;
    }

    /** Entrar num grupo: se for de adultos pede sempre o código. */
    static void enter(Activity a, Portal.Entry group, Runnable then) {
        if (group.adult) ask(a, then, null);
        else {
            lock();
            then.run();
        }
    }

    /** Bloqueia quando nenhum ecrã da app está visível (botão Início, TV desligada). */
    static void watch(Application app) {
        if (watching) return;
        watching = true;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityStarted(Activity a) {
                screens++;
            }

            @Override
            public void onActivityStopped(Activity a) {
                if (--screens <= 0 && !a.isChangingConfigurations()) {
                    screens = 0;
                    lock();
                }
            }

            @Override
            public void onActivityCreated(Activity a, Bundle b) {
            }

            @Override
            public void onActivityResumed(Activity a) {
            }

            @Override
            public void onActivityPaused(Activity a) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity a, Bundle b) {
            }

            @Override
            public void onActivityDestroyed(Activity a) {
            }
        });
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("parental", Context.MODE_PRIVATE);
    }

    static boolean hasCode(Context c) {
        return prefs(c).contains("code");
    }

    /** Corre a ação logo, ou só depois do código se o conteúdo estiver bloqueado. */
    static void allow(Activity a, Portal.Entry e, Runnable then) {
        if (!locked(e)) then.run();
        else ask(a, then, null);
    }

    static void ask(Activity a, Runnable ok, Runnable cancel) {
        if (!hasCode(a)) {
            create(a, () -> {
                open();
                ok.run();
            }, cancel);
            return;
        }
        input(a, "Código parental", code -> {
            if (code.equals(prefs(a).getString("code", ""))) {
                open();
                ok.run();
            } else {
                Ui.toast(a, "Código errado");
                if (cancel != null) cancel.run();
            }
        }, cancel);
    }

    /** Opção do menu: criar o código, ou trocá-lo depois de escrever o atual. */
    static void change(Activity a) {
        if (!hasCode(a)) create(a, null, null);
        else input(a, "Código atual", code -> {
            if (code.equals(prefs(a).getString("code", ""))) create(a, null, null);
            else Ui.toast(a, "Código errado");
        }, null);
    }

    private static void create(Activity a, Runnable done, Runnable cancel) {
        input(a, "Novo código para adultos (4 algarismos)", first -> {
            if (!first.matches("\\d{4}")) {
                Ui.toast(a, "O código tem de ter 4 algarismos");
                if (cancel != null) cancel.run();
                return;
            }
            input(a, "Repita o código", second -> {
                if (!first.equals(second)) {
                    Ui.toast(a, "Os códigos não são iguais");
                    if (cancel != null) cancel.run();
                    return;
                }
                prefs(a).edit().putString("code", first).apply();
                Ui.toast(a, "Código guardado");
                if (done != null) done.run();
            }, cancel);
        }, cancel);
    }

    private static void input(Activity a, String heading, Ui.Done<String> done, Runnable cancel) {
        EditText field = new EditText(a);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        AlertDialog d = new AlertDialog.Builder(a).setTitle(heading).setView(field)
                .setPositiveButton("OK", (x, i) -> done.accept(field.getText().toString()))
                .setNegativeButton("Cancelar", (x, i) -> {
                    if (cancel != null) cancel.run();
                })
                .setOnCancelListener(x -> {
                    if (cancel != null) cancel.run();
                })
                .show();
        field.requestFocus();
    }
}
