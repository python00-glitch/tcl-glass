package br.ricardo.tv;

/**
 * Reparo do caminho Alexa -> TCL Assistant -> TV. A skill e a nuvem são da TCL e não dá para mexer nelas; o que falha
 * nesta TV é o firmware colocar os apps da Alexa para dormir. Tudo aqui é permissão e pode ser desfeito.
 */
public final class Alexa {
    static final String[] APPS = {"com.tcl.smartalexa", "com.tcl.assistant"};
    /** Nomes de ajustes de espera desta TV, para a ficha: cada firmware chama de um jeito. */
    static final String REPORT = "for n in system secure global; do settings list $n | grep -iE 'standby|wol|wake|quick|fast_?(boot|start)|sleep'; done; "
            + "getprop | grep -iE 'wol|wowl|standby|quick|fastboot|str_|suspend'; "
            + "for p in com.tcl.smartalexa com.tcl.assistant; do echo \"[$p]\"; appops get $p | grep -iE 'start|background'; am get-standby-bucket $p; pidof $p; done; "
            + "dumpsys deviceidle whitelist | grep -iE 'tcl|ricardo'";
    private final HomeSwitch.Tv tv;
    public Alexa(HomeSwitch.Tv tv) { this.tv = tv; }

    /** Devolve quantos dos dois apps ficaram liberados e acordados; -1 sem conexão. */
    public int repair() {
        try {
            int ok = 0;
            String all = tv.shell("pm list packages"), off = tv.shell("pm list packages -d");
            tv.shell("settings put global wifi_sleep_policy 2");             // o Wi-Fi não dorme com a tela apagada
            for (String p : APPS) {
                if (!has(all, p)) continue;
                if (has(off, p)) tv.shell("pm enable " + p);
                tv.shell("appops set " + p + " AUTO_START allow || appops set " + p + " APP_AUTO_START allow; "
                        + "appops set " + p + " RUN_IN_BACKGROUND allow; appops set " + p + " RUN_ANY_IN_BACKGROUND allow; "
                        + "dumpsys deviceidle whitelist +" + p + "; am set-standby-bucket " + p + " active");
                if (tv.shell("dumpsys deviceidle whitelist").contains("," + p + ",")) ok++;
            }
            return ok;
        } catch (Exception e) {
            return -1;
        }
    }
    private static boolean has(String list, String pkg) { return ("\n" + list + "\n").contains("\npackage:" + pkg + "\n"); }
}
