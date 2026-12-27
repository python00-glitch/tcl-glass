package br.ricardo.tv;

import java.util.*;

/** Lê a lista de processos (ps -A -o RSS,NAME) e soma a memória por app. Sem Android, para testar. */
public final class OpenApps {
    static final String COMMAND = "ps -A -o RSS,NAME";
    private OpenApps() { }

    /** App -> memória em KB, do mais pesado ao mais leve; só os que estão em allowed. */
    public static LinkedHashMap<String, Long> read(String ps, Collection<String> allowed) {
        final Map<String, Long> sum = new HashMap<>();
        for (String line : ps.split("\n")) {
            String[] w = line.trim().split("\\s+");
            if (w.length < 2 || !w[0].matches("\\d+")) continue;
            String pkg = w[1].split(":")[0];                      // com.app:servico é o mesmo app
            if (!allowed.contains(pkg)) continue;
            Long old = sum.get(pkg);
            sum.put(pkg, (old == null ? 0 : old) + Long.parseLong(w[0]));
        }
        List<String> order = new ArrayList<>(sum.keySet());
        Collections.sort(order, new Comparator<String>() {
            @Override public int compare(String a, String b) { int c = sum.get(b).compareTo(sum.get(a)); return c != 0 ? c : a.compareTo(b); }
        });
        LinkedHashMap<String, Long> out = new LinkedHashMap<>();
        for (String k : order) out.put(k, sum.get(k));
        return out;
    }

    /** O sistema, a TCL (imagem, Alexa) e esta tela não entram na lista: fechá-los só traz problema. */
    public static boolean closable(String pkg) {
        return !pkg.startsWith("br.ricardo.") && !pkg.startsWith("com.tcl.") && !pkg.startsWith("com.android.") && !pkg.startsWith("android")
                && !pkg.startsWith("com.google.android.gms") && !pkg.startsWith("com.google.android.gsf") && !pkg.equals("com.google.android.katniss")
                && !pkg.equals("com.google.android.tv.assistant") && !pkg.startsWith("com.google.android.inputmethod");
    }
}
