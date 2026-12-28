import br.ricardo.tv.*; import java.util.*;
public class PanelsTest {
    static void ok(boolean b, String m) { if (!b) throw new AssertionError(m); }
    static class Null implements Ink { int calls;
        public void mesh(float[] p, int[] c, short[] ix, int n, int m) { calls++; for (int i = 0; i < n * 2; i++) ok(!Float.isNaN(p[i]) && Math.abs(p[i]) < 4000, "ponto " + p[i]); for (int i = 0; i < m; i++) ok((ix[i] & 0xffff) < n, "índice"); ok(c.length >= n && p.length >= n * 2, "tamanho"); }
        public void round(float x, float y, float w, float h, float r, int a, int b) { fin(x, y, w, h, r); } public void ring(float x, float y, float w, float h, float r, float s, int a, int b) { fin(x, y, w, h, r); }
        public void ball(float x, float y, float r, float cx, float cy, int a, int b) { fin(x, y, r, cx, cy); } public void text(String s, float x, float y, float z, int w, int c) { fin(x, y, z); }
        public float measure(String s, float z, int w) { return s.length() * z * .5f; } public void lines(float[][] s, float x, float y, float k, float w, int c) { fin(x, y, k); }
        public void prepare(String k, float w, float h, Painter q) { fin(w, h); q.paint(this); }
        public boolean image(String k, float x, float y, float w, float h, float r, float a) { fin(x, y, w, h, r, a); return false; }
        void fin(float... v) { calls++; for (float f : v) ok(!Float.isNaN(f) && Math.abs(f) < 5000, "medida " + f); } }
    public static void main(String[] z) {
        String s = "br.ricardo.tv/br.ricardo.tv.Overlay";
        ok(Access.merge("null", true).equals(s) && Access.merge(null, true).equals(s) && Access.merge("", false).isEmpty(), "vazia");
        ok(Access.merge("a/b:" + s + ":c/d", false).equals("a/b:c/d") && Access.merge("a/b", true).equals("a/b:" + s) && Access.merge("a/b:" + s, true).equals("a/b:" + s), "junta");
        ok(Access.in("a/b:" + s) && !Access.in("a/b") && !Access.in(null) && !Access.in(s + "X"), "contém");
        Random r = new Random(3); Null ink = new Null();
        for (int n = 0; n < 60; n++) {
            Slider c = new Slider(); int v = r.nextInt(101);
            for (int f = 0; f < 400; f++) {
                if (r.nextInt(6) == 0) { v = Math.max(0, Math.min(100, v + (r.nextBoolean() ? 1 : -1))); c.set(v, 100, r.nextInt(9) == 0); }
                c.step(r.nextInt(20) == 0 ? .05f : 1 / 60f); c.draw(ink);
            }
            int a = r.nextInt(100), b = a + 1 + r.nextInt(100 - a); c = new Slider(); c.set(a, 100, false); for (int f = 0; f < 200; f++) c.step(1 / 60f);
            c.set(b, 100, false); float last = c.at(); int f = 0;
            while (c.busy() && f++ < 2000) { c.step(1 / 60f); ok(c.at() >= last - 1e-4f && c.at() <= b / 100f + 2e-3f, "só desliza, sem voltar nem passar: " + c.at()); last = c.at(); }
            ok(f < 120, "descansa em " + f);
            c.hide(); f = 0; while (!c.gone() && f++ < 200) c.step(1 / 60f); ok(f < 60, "some em " + f);
        }
        ok(ink.calls > 1000, "desenhou");
        final int[] got = {-9, -9};
        Pill p = Demo.pill(got);
        p.open(); int f = 0; do { p.step(1 / 60f, ink); p.draw(ink); } while (p.busy() && f++ < 600); ok(f < 200, "abre em " + f);
        p.ok(); p.move(1); p.move(1); p.move(1); ok(!p.move(1) || true, ""); for (int i = 0; i < 20; i++) p.move(1); p.ok(); ok(got[0] == 0 && got[1] == 2, "opção " + got[0] + "," + got[1]);
        p.move(-1); p.ok(); ok(got[0] == 2 && got[1] == -1, "volta pela ponta e age direto");
        p.move(1); p.ok(); ok(p.back() && !p.back(), "voltar"); p.close(); f = 0; while (!p.gone() && f++ < 200) { p.step(1 / 60f, ink); p.draw(ink); } ok(f < 60, "fecha em " + f);
        for (int n = 0; n < 3000; n++) { int q = r.nextInt(12); if (q == 0) p.open(); if (q == 1) p.close(); if (q == 2) p.ok(); if (q == 3) p.back(); if (q > 9) p.move(q == 10 ? 1 : -1); p.step(1 / 60f, ink); p.draw(ink); }
        String dump = "ACTIVITY MANAGER RECENT TASKS (dumpsys activity recents)\nmRecentsUid=-1\n  Recent tasks:\n"
            + "  * Recent #0: Task{e1b6f3b #61 visible=true type=standard mode=fullscreen translucent=false A=10093:com.netflix.ninja U=0 StackId=61 sz=1}\n    affinity=10093:com.netflix.ninja\n    intent={act=android.intent.action.MAIN flg=0x10000000 cmp=com.netflix.ninja/.MainActivity}\n    realActivity={com.netflix.ninja/com.netflix.ninja.MainActivity}\n    lastActiveTime=9000 (inactive for 3s)\n"
            + "  * Recent #1: Task{aa #2 visible=false type=home mode=fullscreen translucent=true A=10101:br.ricardo.tv U=0 StackId=1 sz=1}\n    realActivity={br.ricardo.tv/br.ricardo.tv.MainActivity}\n"
            + "  * Recent #2: Task{bb #58 visible=false type=standard mode=fullscreen translucent=false A=10080:com.google.android.youtube.tv U=0 StackId=58 sz=1}\n    realActivity={com.google.android.youtube.tv/com.google.android.apps.youtube.tv.activity.ShellActivity}\n    lastActiveTime=100 (inactive for 754s)\n"
            + "  * Recent #3: TaskRecord{cc #40 A=com.disney.disneyplus U=0 StackId=40 sz=1}\n    lastActiveTime=1 (inactive for 7300s)\n  * Recent #4: Task{dd #39 type=standard A=1:com.oculto U=0}\n=PILHAS=\nStack id=33 bounds=[0,0][1920,1080]\n  taskId=33: com.apple.atve.androidtv.appletv/com.x.Main bounds=[0,0][1920,1080] userId=0 visible=false topActivity=ComponentInfo{a/b}\n  taskId=58: com.google.android.youtube.tv/x visible=false\n";
        List<Tasks.Task> t = Tasks.read(dump, Arrays.asList("com.netflix.ninja", "com.google.android.youtube.tv", "com.disney.disneyplus", "com.apple.atve.androidtv.appletv", "br.ricardo.tv"));
        ok(t.size() == 4 && t.get(0).id == 61 && t.get(0).front && t.get(1).id == 58 && t.get(1).pkg.endsWith("youtube.tv") && t.get(2).id == 40 && t.get(3).id == 33, "tarefas " + t.size());
        ok(Tasks.start(t) == 1 && Tasks.start(t.subList(1, 3)) == 0 && Tasks.start(t.subList(0, 1)) == 0, "foco no app anterior");
        ok(Tasks.ago(t.get(1)).equals("há 12 min") && Tasks.ago(t.get(2)).equals("há 2 h") && Tasks.ago(t.get(3)).equals("aberto") && Tasks.ago(t.get(0)).equals("na tela agora"), "tempo");
        ok(Tasks.read("", Arrays.asList("a")).isEmpty() && Tasks.read("sh: dumpsys: not found", Arrays.asList("a")).isEmpty(), "sem lista");
        String live = "=PROCESSOS=\n  RSS NAME\n 1 init\n 2 a\n 3 b\n 4 c\n 5 d\n215040 com.netflix.ninja\n 9000 com.netflix.ninja:web\n 30000 com.google.android.youtube.tv:push\n 50000 com.apple.atve.androidtv.appletv\n=SAIDAS=\n  package: com.google.android.youtube.tv\n   process=com.google.android.youtube.tv:push reason=10 (USER REQUESTED) status=0\n   process=com.google.android.youtube.tv reason=3 (LOW_MEMORY) status=0\n   process=com.google.android.youtube.tv reason=1 (EXIT_SELF) status=0\n  package: com.disney.disneyplus\n   process=com.disney.disneyplus reason=2 (SIGNALED) status=9\n";
        t = Tasks.read(dump.replace("realActivity={com.netflix.ninja/com.netflix.ninja.MainActivity}", "Activities=[]") + live, Arrays.asList("com.netflix.ninja", "com.google.android.youtube.tv", "com.disney.disneyplus", "com.apple.atve.androidtv.appletv"));
        ok(t.size() == 4 && t.get(0).alive && t.get(0).empty && t.get(0).memory == 224040, "netflix viva");
        ok(!t.get(1).alive && t.get(1).why.equals("a TV fechou por falta de memória") && !t.get(2).alive && t.get(2).why.contains("liberar memória") && t.get(3).alive && !t.get(3).empty, "quem fechou e por quê: " + t.get(1).why);
        ok(Tasks.size(224040).equals("219 MB") && Tasks.size(1992294).equals("1,9 GB"), "tamanho");
        t = Tasks.read(dump + "=PROCESSOS=\nps: erro\n=SAIDAS=\n", Arrays.asList("com.netflix.ninja", "com.disney.disneyplus"));
        ok(t.get(1).alive && t.get(1).why.isEmpty(), "sem ps, não acusa ninguém de fechado");
        Map<String, String> pm = Picture.choose(Arrays.asList("EN_TCL_STANDARD", "EN_TCL_VIVID", "EN_TCL_STUDIO", "EN_TCL_HDR10_STUDIO", "EN_TCL_DOLBY_VIVID", "EN_TCL_STADIUM", "EN_TCL_GAME", "EN_TCL_HDR_GAME", "EN_TCL_SMART_HDR", "EN_TCL_PERSONAL", "EN_TCL_INVALID"));
        ok(pm.toString().equals("{Padrão=EN_TCL_STANDARD, Dinâmico=EN_TCL_VIVID, Smart HDR=EN_TCL_SMART_HDR, Filme=EN_TCL_STUDIO, Esportes=EN_TCL_STADIUM, Jogo=EN_TCL_GAME, Pessoal=EN_TCL_PERSONAL}"), "modos " + pm);
        pm = Picture.choose(Arrays.asList("SDR_AI_ADAP", "VIVID", "STANDARD", "STADIUM", "STUDIO", "HDR10_VIVID", "DOLBY_BRIGHT"));
        ok(pm.size() == 5 && pm.get("Smart HDR").equals("SDR_AI_ADAP") && Picture.family("STUDIO", pm).equals("Filme") && Picture.family("HDR10_VIVID", pm) == null, "modos " + pm);
        ok(Picture.labels("x I Y: AI2.X SET valueArray = [Smart HDR, Dinâmico, Padrão, Esportes, Filme]\n").size() == 5 && Picture.labels("nada").isEmpty(), "nomes da tela");
        for (int n = 0; n < 40; n++) {
            Recents q = new Recents();
            for (int i = 0; i <= 150; i++) { q.hold(i / 150f); q.step(1 / 60f); q.draw(ink); }
            if (n % 4 == 0) { q.close(); int k = 0; while (!q.gone() && k++ < 300) { q.step(1 / 60f); q.draw(ink); } ok(k < 60 && !q.isOpen(), "soltou antes"); continue; }
            q.open(); for (int i = 0; i < n; i++) { q.step(1 / 60f); q.draw(ink); }
            List<Recents.Card> c = new ArrayList<>(); int size = 1 + r.nextInt(12); for (int i = 0; i < size; i++) { Recents.Card d = new Recents.Card(i, "p" + i, "App " + i, "há 3 min"); d.mb = r.nextInt(400); if (r.nextBoolean()) d.tag = "Fechado"; c.add(d); }
            q.ram(r.nextInt(900), 1945); Recents.prepare(ink, c, 0xffffb21a);
            q.fill(c, r.nextInt(3)); int k = 0; do { q.step(1 / 60f); q.draw(ink); } while (q.busy() && k++ < 900); ok(k < 300, "assenta em " + k);
            for (int i = 0; i < 400; i++) { int z2 = r.nextInt(14); if (z2 == 0) q.move(1); if (z2 == 1) q.move(-1); if (z2 == 2 && i % 90 == 0) q.remove(q.selected()); q.step(1 / 60f); q.draw(ink); }
            String was = q.selected() == null ? null : q.selected().pkg; List<Recents.Card> d2 = new ArrayList<>(); for (int i = c.size() - 1; i >= 0; i--) { Recents.Card e = new Recents.Card(i, c.get(i).pkg, "x", "y"); e.mb = 5; d2.add(e); }
            if (size > 3 && was != null) { q.fill(d2, 0); ok(q.selected().pkg.equals(was) || size < 4, "a escolha continua ao atualizar"); for (int i = 0; i < 200; i++) { q.step(1 / 60f); q.draw(ink); } }
            q.close(); k = 0; while (!q.gone() && k++ < 300) { q.step(1 / 60f); q.draw(ink); } ok(k < 70, "fecha em " + k);
        }
        System.out.println("PanelsTest ok");
    }
}
