package br.ricardo.tv;

import android.content.Context;
import java.io.File;
import java.lang.reflect.*;
import java.util.*;
import java.util.regex.*;

/**
 * Modos de imagem da TCL (Padrão, Dinâmico, Smart HDR...). Cada geração de TV guarda isso numa biblioteca diferente, sem
 * documentação; aqui o app procura nela, só lendo, quem tem "ler o modo" e "trocar o modo". Só troca quando a pessoa
 * escolhe, e confere lendo de volta. Também roda pela depuração (main), que alguns modelos exigem.
 */
public final class Picture {
    /** Nome interno -> nome na tela, na ordem do menu. */
    static final String[][] FAMILIES = {{"Padrão", "STANDARD"}, {"Dinâmico", "VIVID", "DYNAMIC"}, {"Smart HDR", "SMART_HDR", "SMARTHDR", "SDR_AI_ADAP", "SMART", "INTELL", "AI_ADAP"},
            {"Filme", "STUDIO", "MOVIE", "CINEMA"}, {"Esportes", "STADIUM", "SPORT"}, {"Jogo", "GAME"}, {"Pessoal", "PERSONAL", "USER", "CUSTOM"}};
    private static final String[] SKIP = {"DOLBY", "_DV", "DV_", "HDR10", "HLG", "IMAX", "MAX", "INVALID", "COUNT", "NUM"};

    /** Dos nomes que a TV tem, um por família: o mais curto, sem as variantes de HDR e Dolby, que a TV liga sozinha. */
    public static LinkedHashMap<String, String> choose(Collection<String> names) {
        LinkedHashMap<String, String> out = new LinkedHashMap<>();
        for (String[] f : FAMILIES) {
            String best = null;
            for (int i = 1; i < f.length && best == null; i++) for (String n : names) {
                String u = n.toUpperCase(Locale.ROOT);
                if (!u.contains(f[i]) || out.containsValue(n)) continue;
                boolean skip = false;
                for (String s : SKIP) if (u.contains(s)) skip = true;
                if (u.contains("HDR") && !u.contains("SMART")) skip = true;
                if (!skip && (best == null || n.length() < best.length())) best = n;
            }
            if (best != null) out.put(f[0], best);
        }
        return out;
    }
    public static String family(String name, Map<String, String> modes) { for (Map.Entry<String, String> e : modes.entrySet()) if (e.getValue().equals(name)) return e.getKey(); return null; }

    // ---- Direto na biblioteca da TCL ----
    private Object manager;
    private Method get, set;
    private final Map<String, Object> values = new LinkedHashMap<>();
    private final StringBuilder log = new StringBuilder();

    static Picture find(Context c) {
        Picture p = new Picture();
        LinkedHashSet<String> names = new LinkedHashSet<>(Arrays.asList("com.tcl.tv.pq.TvPictureModeManager", "com.tcl.tv.pq.TvPictureManager", "com.tcl.tv.pq.TvPicModeManager", "com.tcl.tvmanager.TTvPictureManager"));
        List<String> jars = new ArrayList<>();
        for (String d : new String[]{"/system/framework", "/system_ext/framework", "/product/framework", "/vendor/framework"}) {
            File[] all = new File(d).listFiles();
            if (all != null) for (File f : all) if (f.getName().endsWith(".jar") && f.getName().toLowerCase(Locale.ROOT).matches(".*(tcl|tvos).*")) jars.add(f.getPath());
        }
        ClassLoader own = Picture.class.getClassLoader(), wide = own;
        if (!jars.isEmpty()) {
            StringBuilder path = new StringBuilder();
            for (String j : jars) {
                path.append(path.length() > 0 ? ":" : "").append(j);
                try {
                    dalvik.system.DexFile d = new dalvik.system.DexFile(j);
                    for (Enumeration<String> e = d.entries(); e.hasMoreElements(); ) { String n = e.nextElement(), l = n.toLowerCase(Locale.ROOT); if (l.contains("pic") && l.endsWith("manager")) names.add(n); }
                    d.close();
                } catch (Throwable e) { p.log.append("jar ").append(j).append(' ').append(e).append('\n'); }
            }
            wide = new dalvik.system.PathClassLoader(path.toString(), own);
        }
        p.log.append("bibliotecas ").append(jars).append('\n');
        for (String n : names) if (p.open(c, n, own) || p.open(c, n, wide)) return p;
        return p;
    }
    private boolean open(Context c, String name, ClassLoader l) {
        Class<?> k;
        try { k = Class.forName(name, true, l); } catch (Throwable e) { return false; }
        for (Method m : k.getMethods()) if (m.getName().toLowerCase(Locale.ROOT).matches("(get|set).*pic.*mode.*")) log.append(m).append('\n');
        for (Method g : k.getMethods()) {
            if (!g.getName().matches("(?i)getPic(ture)?Mode") || g.getParameterTypes().length > 0 || !g.getReturnType().isEnum()) continue;
            for (Method s : k.getMethods()) {
                if (!s.getName().matches("(?i)setPic(ture)?Mode") || !Arrays.asList(s.getParameterTypes()).contains(g.getReturnType())) continue;
                try {
                    Object o = null;
                    if (!Modifier.isStatic(g.getModifiers())) {
                        try { o = k.getMethod("getInstance").invoke(null); } catch (NoSuchMethodException e) { o = k.getMethod("getInstance", Context.class).invoke(null, c); }
                        if (o == null) { log.append(name).append(": sem objeto\n"); continue; }
                    }
                    Object now = g.invoke(o);
                    log.append(name).append(" agora ").append(now).append('\n');
                    if (now == null || arguments(s, now) == null) continue;
                    manager = o; get = g; set = s;
                    for (Object v : g.getReturnType().getEnumConstants()) values.put(((Enum<?>) v).name(), v);
                    log.append("nomes ").append(values.keySet()).append('\n');
                    return true;
                } catch (Throwable e) { log.append(name).append(' ').append(e.getCause() == null ? e : e.getCause()).append('\n'); }
            }
        }
        return false;
    }
    /** Os outros valores que a TCL pede: valer para a fonte atual, aplicar e guardar. Algo desconhecido = não arrisca. */
    static Object[] arguments(Method m, Object mode) {
        Class<?>[] t = m.getParameterTypes();
        Object[] a = new Object[t.length];
        for (int i = 0; i < t.length; i++) {
            if (t[i].isInstance(mode)) { a[i] = mode; continue; }
            if (!t[i].isEnum()) return null;
            for (String want : new String[]{"APPLY_CURRENT", "EXEC_SAVE", "FIELD_NORMAL"}) for (Object v : t[i].getEnumConstants()) if (a[i] == null && ((Enum<?>) v).name().endsWith(want)) a[i] = v;
            if (a[i] == null) return null;
        }
        return a;
    }
    boolean works() { return set != null; }
    Set<String> names() { return values.keySet(); }
    String now() throws Exception { Object v = get.invoke(manager); return v == null ? "" : ((Enum<?>) v).name(); }
    boolean apply(String name) throws Exception {
        set.invoke(manager, arguments(set, values.get(name)));
        for (int i = 0; i < 8; i++) { if (name.equals(now())) return true; Thread.sleep(120); }
        return false;
    }

    /** Pela depuração: sem nada, conta o que achou; com um nome, troca. */
    public static void main(String[] a) throws Exception {
        Context c = null;
        try {
            android.os.Looper.prepareMainLooper();
            Class<?> t = Class.forName("android.app.ActivityThread");
            c = (Context) t.getMethod("getSystemContext").invoke(t.getMethod("systemMain").invoke(null));
        } catch (Throwable e) { System.out.println("contexto " + e); }
        Picture p = find(c);
        System.out.print(p.log);
        if (p.works()) System.out.println(a.length == 0 ? "MODOS " + p.now() + " " + p.names().toString().replaceAll("[\\[\\],]", "") : "TROCA " + p.apply(a[0]));
        System.out.flush();
        System.exit(0);
    }
    static String command(String name) { return "CLASSPATH=$(pm path br.ricardo.tv | head -1 | cut -d: -f2) app_process /system/bin br.ricardo.tv.Picture " + name; }

    // ---- Pelos próprios Ajustes da TCL, a porta que o assistente de voz usa ----
    private static final String DOOR = "am startservice -n com.tcl.settings/com.tcl.settings.ShowWindowService -a com.tcl.settings.SHOW_WINDOW ";
    static String ask(String label, String mark) {
        return "log -t TclGlass " + mark + "; " + DOOR + "--es Type Settings --es ITEM picture_mode --es MOTION SET --es MOTION_VALUE " + HomeSwitch.quote(label)
                + " >/dev/null 2>&1; sleep 0.6; am startservice -n com.tcl.settings/com.tcl.settings.ShowWindowService -a com.tcl.quickmenu.dismiss >/dev/null 2>&1; "
                + "logcat -d -t 1500 | sed -n '/" + mark + "/,$p' | grep -iE 'valueArray|picturemode' | tail -20";
    }
    /** A TV escreve no registro a lista com os nomes que mostra na tela. */
    public static List<String> labels(String logcat) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("valueArray\\s*=\\s*\\[([^\\]]+)\\]").matcher(logcat);
        if (m.find()) for (String s : m.group(1).split(",")) if (!s.trim().isEmpty()) out.add(s.trim());
        return out;
    }
    /** Só os painéis da TCL, quando nada acima existe: o de modos e, se não houver, o de imagem inteiro. */
    static final String PANEL = DOOR + "--es Type picture 2>&1";
}
