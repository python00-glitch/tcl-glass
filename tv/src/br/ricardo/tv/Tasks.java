package br.ricardo.tv;

import java.util.*;
import java.util.regex.*;

/** Lê do Android as tarefas que ele guarda, da mais recente à mais antiga. Sem Android, para testar. */
public final class Tasks {
    static final String EXITS = "dumpsys activity exit-info | grep -E 'package:|reason='", FAST = "dumpsys activity recents; echo =PROCESSOS=; " + OpenApps.COMMAND;
    static final String COMMAND = "dumpsys activity recents; echo =PILHAS=; cmd activity stack list; echo =PROCESSOS=; " + OpenApps.COMMAND
            + "; echo =SAIDAS=; dumpsys activity exit-info | grep -E 'package:|reason='";
    public static final class Task {
        public final int id; public final String pkg; public final boolean front; public final long idle;      // segundos; -1 = não sei
        public boolean alive = true, empty;       // o processo ainda existe; as telas dele já foram embora
        public long memory;                       // KB, aproximado
        public String why = "";                   // por que fechou
        Task(int id, String pkg, boolean front, long idle) { this.id = id; this.pkg = pkg; this.front = front; this.idle = idle; }
    }
    private Tasks() { }

    private static final Pattern HEAD = Pattern.compile("^\\s*\\* Recent #\\d+: \\w+\\{\\S+ #(\\d+)(.*)$"), REAL = Pattern.compile("realActivity=\\{?([\\w.]+)/"),
            COMP = Pattern.compile("cmp=([\\w.]+)/"), NAME = Pattern.compile("\\bA=(?:\\d+:)?([\\w.]+)"), IDLE = Pattern.compile("inactive for (\\d+)s"),
            STACK = Pattern.compile("taskId=(\\d+): ([\\w.]+)/.*?visible=(\\w+)");

    /** Só os apps em allowed, um por app. */
    public static List<Task> read(String dump, Collection<String> allowed) {
        LinkedHashMap<String, Task> out = new LinkedHashMap<>();
        String[] whole = dump.split("=PROCESSOS="), parts = whole[0].split("=PILHAS=");
        Set<Integer> none = new HashSet<>();
        int id = -1; String head = "", real = null, comp = null; long idle = -1;
        for (String line : (parts[0] + "\n* Recent #999: Fim{x #0 }").split("\n")) {
            Matcher m = HEAD.matcher(line);
            if (m.find()) {
                if (id >= 0) add(out, allowed, id, head, real != null ? real : comp != null ? comp : find(NAME, head), idle);
                id = Integer.parseInt(m.group(1)); head = m.group(2); real = comp = null; idle = -1;
                continue;
            }
            if (line.trim().equals("Activities=[]")) none.add(id);
            if (real == null) real = find(REAL, line);
            if (comp == null) comp = find(COMP, line);
            String t = find(IDLE, line);
            if (t != null) idle = Long.parseLong(t);
        }
        // algumas TVs não guardam a lista de recentes, mas as pilhas estão sempre em ordem de uso
        if (parts.length > 1) {
            Matcher m = STACK.matcher(parts[1]);
            while (m.find()) if (allowed.contains(m.group(2)) && !out.containsKey(m.group(2))) out.put(m.group(2), new Task(Integer.parseInt(m.group(1)), m.group(2), m.group(3).equals("true"), -1));
        }
        List<Task> list = new ArrayList<>(out.values());
        for (Task t : list) t.empty = none.contains(t.id);
        if (whole.length > 1) {
            String[] rest = whole[1].split("=SAIDAS=");
            Set<String> running = new HashSet<>();
            for (String l : rest[0].split("\n")) { String[] w = l.trim().split("\\s+"); if (w.length > 1) running.add(w[1]); }
            Map<String, Long> kb = OpenApps.read(rest[0], out.keySet());
            if (running.size() > 5) for (Task t : list) {
                t.alive = t.front || running.contains(t.pkg);      // só um serviço (app:push) não segura as telas
                t.memory = kb.containsKey(t.pkg) ? kb.get(t.pkg) : 0;
                if (!t.alive && rest.length > 1) t.why = why(rest[1], t.pkg);
            }
        }
        return list;
    }
    private static void add(Map<String, Task> out, Collection<String> allowed, int id, String head, String pkg, long idle) {
        if (pkg == null || head.contains("type=home") || head.contains("type=recents") || !allowed.contains(pkg) || out.containsKey(pkg)) return;
        out.put(pkg, new Task(id, pkg, head.contains("visible=true"), idle));
    }
    private static String find(Pattern p, String s) { Matcher m = p.matcher(s); return m.find() ? m.group(1) : null; }

    private static final Pattern EXIT = Pattern.compile("process=(\\S+) reason=(\\d+)(?: \\([^)]*\\))?(?:.*?status=(-?\\d+))?");
    /** O Android anota a última saída de cada processo; a primeira anotação do app é a mais nova. */
    static String why(String exits, String pkg) {
        Matcher m = EXIT.matcher(exits);
        while (m.find()) {
            if (!m.group(1).equals(pkg)) continue;
            switch (Integer.parseInt(m.group(2))) {
                case 3: return "a TV fechou por falta de memória";
                case 2: return "9".equals(m.group(3)) ? "a TV fechou para liberar memória" : "a TV fechou";
                case 1: return "o app se fechou sozinho";
                case 4: case 5: case 6: return "o app travou e fechou";
                case 10: case 11: return "fechado por você";
                default: return "a TV fechou";
            }
        }
        return "a TV já fechou";
    }
    public static String size(long kb) { return kb < 1_000_000 ? Math.round(kb / 1024f) + " MB" : String.format(Locale.ROOT, "%.1f GB", kb / 1048576f).replace('.', ','); }

    /** Quem está na tela agora fica em primeiro, então o foco começa no anterior: segurar Início e dar OK alterna entre dois apps. */
    public static int start(List<Task> t) { return t.size() > 1 && t.get(0).front ? 1 : 0; }

    public static String ago(Task t) {
        if (t.front) return "na tela agora";
        if (t.idle < 0) return "aberto";
        if (t.idle < 60) return "agora há pouco";
        long m = t.idle / 60;
        return m < 60 ? "há " + m + " min" : m < 1440 ? "há " + m / 60 + " h" : m < 2880 ? "ontem" : "há " + m / 1440 + " dias";
    }
}
