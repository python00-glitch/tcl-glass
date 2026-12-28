package br.ricardo.tv;

import java.util.*;

/** As portas para o painel de imagem da TCL, da mais direta à mais geral. Muda de modelo para modelo, então confere se abriu. */
public final class TclPanel {
    static final String FOCUS = "dumpsys window | grep -m1 mCurrentFocus";
    private static final String[] WAYS = {"com.tcl.settings PicturePreset", "com.tcl.settings picture", "com.android.tv.settings PicturePreset", "com.android.tv.settings picture"};
    private TclPanel() { }

    /** A que funcionou da última vez vem primeiro. */
    public static List<String> order(String last) {
        List<String> out = new ArrayList<>(Arrays.asList(WAYS));
        if (out.remove(last)) out.add(0, last);
        return out;
    }
    public static String command(String way) {
        String[] w = way.split(" ");
        return "am startservice -n " + w[0] + "/com.tcl.settings.ShowWindowService -a com.tcl.settings.SHOW_WINDOW --es Type " + w[1] + " 2>&1";
    }
    public static boolean refused(String out) { String s = out.toLowerCase(Locale.ROOT); return s.contains("error") || s.contains("exception") || s.contains("not found"); }
    /** O foco foi para uma janela da TCL que não estava na frente antes. */
    public static boolean opened(String before, String after) {
        String a = after.trim();
        return !a.equals(before.trim()) && (a.contains("com.tcl") || a.contains("tv.settings")) && !a.contains("br.ricardo.tv");
    }
}
