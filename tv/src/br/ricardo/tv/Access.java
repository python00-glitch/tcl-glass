package br.ricardo.tv;

/** Liga e desliga o serviço dos painéis de vidro sem mexer em outros serviços de acessibilidade da TV. */
public final class Access {
    static final String SERVICE = "br.ricardo.tv/br.ricardo.tv.Overlay", READ = "settings get secure enabled_accessibility_services";

    public static boolean in(String list) { return (":" + (list == null ? "" : list.trim()) + ":").contains(":" + SERVICE + ":"); }
    /** A lista nova: a mesma de antes, com ou sem o nosso serviço. */
    public static String merge(String list, boolean on) {
        StringBuilder b = new StringBuilder();
        if (list != null && !list.trim().equals("null"))
            for (String s : list.trim().split(":")) if (!s.isEmpty() && !s.equals(SERVICE)) b.append(b.length() > 0 ? ":" : "").append(s);
        if (on) b.append(b.length() > 0 ? ":" : "").append(SERVICE);
        return b.toString();
    }
    static boolean set(HomeSwitch.Tv tv, boolean on) throws Exception {
        String now = tv.shell(READ), next = merge(now, on);
        if (in(now) != on) {
            tv.shell(next.isEmpty() ? "settings delete secure enabled_accessibility_services" : "settings put secure enabled_accessibility_services " + HomeSwitch.quote(next));
            tv.shell("settings put secure accessibility_enabled " + (next.isEmpty() ? 0 : 1));
        }
        return in(tv.shell(READ)) == on;
    }
}
