package br.ricardo.tv;

import java.util.*;
import java.util.regex.*;

/**
 * Troca a tela inicial da TV e desfaz a troca. Sem Android, para poder simular a TV nos testes.
 * Ordem e cuidados vêm do Free My TV (MIT), que foi testado neste mesmo modelo (Smart TV Pro, RTD2880, Android 11):
 * a tela de configuração do Google sai antes da tela inicial e volta depois dela. Com a inicial desligada e ela
 * ligada, a TV pode abrir a recuperação no lugar da tela inicial. Nada é desinstalado.
 */
public final class HomeSwitch {
    public interface Tv {
        /** Roda um comando na TV; lança erro se a conexão cair. */
        String shell(String command) throws Exception;
        /** Liga ou desliga a nossa entrada de tela inicial. */
        void ours(boolean on) throws Exception;
    }
    public static final String OURS = "br.ricardo.tv/.Casa", SETUP = "com.google.android.tungsten.setupwraith",
            GOOGLE = "com.google.android.apps.tv.launcherx", GOOGLE_HOME = GOOGLE + "/.home.HomeActivity";

    /** O que pode ser desligado sem risco para imagem, som, entradas, controle, loja e Alexa. Nome para a tela. */
    public static final String[][] EXTRAS = {
            {"com.google.android.youtube.tvmusic", "YouTube Music"}, {"com.google.android.play.games", "Play Jogos"},
            {"com.tcl.messagebox", "Mensagens da TCL"}, {"com.tcl.usercenter", "Conta TCL"},
            {"com.tcl.esticker", "Demonstração de loja"}, {"com.tcl.ocean.instructions", "Manual da TV"},
            {"com.tcl.logkit", "Relatórios da TCL"}, {"com.tcl.miracast", "Espelhar a tela do celular"}};

    private final Tv tv;
    public HomeSwitch(Tv tv) { this.tv = tv; }

    private Set<String> off() throws Exception {
        Set<String> s = new HashSet<>();
        for (String l : tv.shell("pm list packages -d").split("\n")) if (l.trim().startsWith("package:")) s.add(l.trim().substring(8));
        return s;
    }
    private boolean disable(String pkg) throws Exception {
        tv.shell("pm disable-user --user 0 " + pkg);
        return off().contains(pkg);           // confere no sistema, em vez de confiar na resposta
    }
    private boolean enable(String pkg) throws Exception {
        tv.shell("pm enable " + pkg);
        return !off().contains(pkg);
    }
    private String current() throws Exception {
        String[] l = tv.shell("cmd package resolve-activity --brief --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME").trim().split("\n");
        return l[l.length - 1].trim();
    }

    /** Só leitura: null se pode trocar, ou o motivo para não trocar. */
    public String check() {
        try {
            if (!tv.shell("getprop ro.product.manufacturer").toUpperCase(Locale.ROOT).contains("TCL")) return "Só testei este roteiro em TVs TCL";
            if ("1".equals(tv.shell("getprop ro.CVT_EN_COMMON_HOME_INTENT").trim())) return "Esta TV só liga com a tela inicial de fábrica";
            String all = tv.shell("pm list packages");
            if (!all.contains("package:" + GOOGLE + "\n") && !all.trim().endsWith("package:" + GOOGLE)) return "Não achei o Google TV para poder voltar depois";
            // desligar o app que salvou o Wi-Fi apagaria a rede, e não dá para recuperar
            String wifi = tv.shell("dumpsys wifi | grep -o -E 'cname=[^ ]*|^Wi-Fi is [a-z]+'");
            boolean known = wifi.contains("cname=") || wifi.contains("Wi-Fi is");
            if (!known && !"0".equals(tv.shell("settings get global wifi_on").trim())) return "Não consegui conferir quem salvou o Wi-Fi";
            Matcher m = Pattern.compile("cname=([\\w.]+)").matcher(wifi);
            while (m.find()) if (m.group(1).equals(SETUP) || m.group(1).equals(GOOGLE))
                return "Antes, esqueça o Wi-Fi nas configurações da TV e conecte de novo";
            return null;
        } catch (Exception e) {
            return "Perdi a conexão com a TV antes de começar";
        }
    }

    /** Faz a troca; null se deu certo. Qualquer falha desfaz tudo antes de responder. */
    public String on() {
        String why = check();
        if (why != null) return why;
        try {
            tv.shell("appops set br.ricardo.tv AUTO_START allow || appops set br.ricardo.tv APP_AUTO_START allow");
            tv.ours(true);
            if (!tv.shell("cmd package set-home-activity --user 0 " + OURS).contains("Success")) return undo("O Android não aceitou a tela nova");
            if (!disable(SETUP)) return undo("A TV não deixou desligar a configuração do Google");
            if (!disable(GOOGLE)) return undo("A TV não deixou desligar o Google TV");
            if (!current().startsWith("br.ricardo.tv/")) return undo("O botão Home continuou no Google TV");
            return null;
        } catch (Exception e) {
            return undo("A conexão caiu no meio da troca");
        }
    }
    private String undo(String why) {
        String more = off(false);
        return why + (more == null ? ". Voltei tudo como era" : ". E não consegui voltar sozinho: use o voltar.bat no PC");
    }

    /** Volta ao Google TV; null se deu certo. */
    public String back() { return off(true); }

    private String off(boolean drop) {
        for (int attempt = 0; attempt < 3; attempt++)
            try {
                if (!enable(GOOGLE)) continue;
                boolean home = tv.shell("cmd package set-home-activity --user 0 " + GOOGLE_HOME).contains("Success");
                if (!home || !enable(SETUP)) continue;                        // sempre depois da tela inicial
                tv.shell("cmd package set-home-activity --user 0 " + GOOGLE_HOME);
                tv.ours(false);
                return null;
            } catch (Exception ignored) { }
        return "Não consegui voltar. Use o voltar.bat no PC";
    }

    /** Uma atualização da TV pode religar a configuração do Google. Ela nunca pode ficar ligada sem a tela inicial. */
    public String heal() {
        try {
            Set<String> off = off();
            if (!off.contains(GOOGLE) || off.contains(SETUP) || disable(SETUP)) return null;
            return back();
        } catch (Exception e) {
            return "sem conexão";
        }
    }

    /** Liga ou desliga um app da lista segura. */
    public boolean extra(String pkg, boolean on) {
        for (String[] e : EXTRAS) if (e[0].equals(pkg)) try { return on ? enable(pkg) : disable(pkg); } catch (Exception x) { return false; }
        return false;
    }
}
