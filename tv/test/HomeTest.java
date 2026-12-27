import br.ricardo.tv.HomeSwitch;
import java.util.*;

/** Uma TV de mentira: aplica os comandos, falha onde mandarmos e confere que nunca fica num estado perigoso. */
public class HomeTest {
    static final String G = HomeSwitch.GOOGLE, S = HomeSwitch.SETUP;
    static class Fake implements HomeSwitch.Tv {
        Set<String> off = new HashSet<>();
        boolean ours; String home = HomeSwitch.GOOGLE_HOME, wifi = "Wi-Fi is enabled\n ID: 0 SSID: \"Casa\"\n cuid=1000 cname=com.android.tv.settings", saved = "Network Id      SSID\n0   Casa   wpa2-psk\n", refuse = "?", flag = "";
        int calls, dieAt = -1, dieFor = 1;
        List<String> danger = new ArrayList<>();
        public String shell(String c) throws Exception {
            calls++;
            if (dieAt >= 0 && calls >= dieAt && calls < dieAt + dieFor) throw new java.io.IOException("caiu");
            String r = run(c);
            // com o Google TV desligado, a configuração do Google ligada toma a tela inicial
            if (off.contains(G) && !off.contains(S)) danger.add(c);
            if (off.contains(G) && !ours) danger.add("sem tela inicial: " + c);
            return r;
        }
        String run(String c) {
            if (c.contains(refuse)) return "Error: denied";
            if (c.startsWith("getprop ro.product.manu")) return "TCL\n";
            if (c.startsWith("getprop")) return flag;
            if (c.equals("pm list packages")) return "package:" + G + "\npackage:x\n";
            if (c.equals("pm list packages -d")) { StringBuilder b = new StringBuilder(); for (String o : off) b.append("package:").append(o).append('\n'); return b.toString(); }
            if (c.startsWith("dumpsys wifi")) return wifi;
            if (c.equals("cmd wifi list-networks")) return saved;
            if (c.startsWith("settings get")) return "1\n";
            if (c.startsWith("pm disable-user")) { off.add(c.substring(c.lastIndexOf(' ') + 1)); return "new state: disabled-user"; }
            if (c.startsWith("pm enable")) { off.remove(c.substring(c.lastIndexOf(' ') + 1)); return "new state: enabled"; }
            if (c.contains("set-home-activity")) { home = c.substring(c.lastIndexOf(' ') + 1); return "Success"; }
            if (c.contains("resolve-activity")) return "priority\n" + (!off.contains(G) ? HomeSwitch.GOOGLE_HOME : !off.contains(S) ? S + "/.RecoveryActivity" : ours ? "br.ricardo.tv/.Casa" : "none");
            return "";
        }
        public void ours(boolean on) { ours = on; }
        boolean google() { return off.isEmpty() && home.equals(HomeSwitch.GOOGLE_HOME) && !ours; }
        boolean mine() { return off.contains(G) && off.contains(S) && ours; }
    }
    static void ok(boolean b, String m) { if (!b) throw new AssertionError(m); }

    public static void main(String[] a) {
        Fake t = new Fake();
        HomeSwitch h = new HomeSwitch(t);
        ok(h.on() == null && t.mine() && t.danger.isEmpty(), "troca " + t.danger);
        ok(h.back() == null && t.google() && t.danger.isEmpty(), "volta " + t.danger);

        t = new Fake(); t.saved = ""; t.wifi = "cname=" + S; ok(new HomeSwitch(t).on().contains("Wi-Fi") && t.google(), "não apaga o Wi-Fi");
        String mine = "mWifiInfo SSID: \"Casa\", BSSID\n ID: 0 SSID: \"Casa\"\n cname=com.android.tv.settings\n", old = " ID: 3 SSID: \"Loja 2\"\n cuid=1 cname=" + S + "\n";
        t = new Fake(); t.wifi = mine + old; ok(new HomeSwitch(t).on() == null && t.mine(), "rede já esquecida só aparece no histórico");
        t = new Fake(); t.wifi = mine + old; t.saved += "3   Loja 2   wpa2-psk\n"; h = new HomeSwitch(t);
        ok(h.on().contains("Loja 2") && t.google() && h.nets.size() == 1 && !h.nets.get(0).now, "rede antiga: aponta o nome");
        t = new Fake(); t.wifi = "mWifiInfo SSID: Casa, BSSID\n ID: 0 SSID: \"Casa\"\n cname=" + S; h = new HomeSwitch(t);
        ok(h.on() != null && t.google() && h.nets.get(0).now, "rede em uso");
        t = new Fake(); t.wifi = ""; ok(new HomeSwitch(t).on() != null && t.google(), "na dúvida sobre o Wi-Fi, não troca");
        t = new Fake(); t.flag = "1"; ok(new HomeSwitch(t).on() != null && t.google(), "firmware proibido");
        for (String no : new String[]{"disable-user --user 0 " + S, "disable-user --user 0 " + G, "set-home-activity --user 0 br."}) {
            t = new Fake(); t.refuse = no;
            String e = new HomeSwitch(t).on();
            ok(e != null && e.contains("Voltei") && t.google() && t.danger.isEmpty(), "recusa " + no + ": " + e + t.danger);
        }
        int n = 0;
        for (int at = 1; at < 40; at++) for (int len = 1; len <= 2; len++) {     // conexão cai em cada passo
            t = new Fake(); t.dieAt = at; t.dieFor = len;
            String e = new HomeSwitch(t).on();
            ok(e == null ? t.mine() : t.google(), "queda no passo " + at + "/" + len + ": " + e);
            ok(t.danger.isEmpty(), "perigo na queda " + at + ": " + t.danger);
            n++;
        }
        for (int at = 1; at < 40; at++) {                                   // cai e não volta mais
            t = new Fake(); t.dieAt = at; t.dieFor = 9999;
            new HomeSwitch(t).on();
            ok(t.danger.isEmpty() && (!t.off.contains(G) || t.mine()), "queda total no passo " + at + ": " + t.off);
            t = new Fake(); h = new HomeSwitch(t); h.on(); t.calls = 0; t.dieAt = at; t.dieFor = 9999;
            h.back();
            ok(t.danger.isEmpty() && (!t.off.contains(G) || t.mine()), "volta interrompida no passo " + at + ": " + t.off);
            n += 2;
        }
        t = new Fake(); h = new HomeSwitch(t); h.on(); t.off.remove(S); t.danger.clear();     // atualização religou
        ok(h.heal() == null && t.mine(), "conserta");
        t.off.remove(S); t.refuse = "disable-user --user 0 " + S; ok(h.heal() == null && t.google(), "ou volta ao Google TV");
        ok(!h.extra("com.android.systemui", false) && !t.off.contains("com.android.systemui"), "fora da lista não desliga");
        System.out.println("OK, " + n + " quedas simuladas");
    }
}
