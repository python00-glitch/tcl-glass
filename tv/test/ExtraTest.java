import br.ricardo.tv.*;
import java.io.*; import java.net.*; import java.util.*;
public class ExtraTest {
    static void ok(boolean b, String m) { if (!b) throw new AssertionError(m); }
    static String http(int port, String req) throws Exception {
        try (Socket s = new Socket("127.0.0.1", port)) {
            s.getOutputStream().write(req.getBytes("UTF-8"));
            ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[999];
            for (int n; (n = s.getInputStream().read(b)) > 0;) o.write(b, 0, n);
            return o.toString("UTF-8");
        }
    }
    static String soap(String a, String body) { return "POST /upnp/control/basicevent1 HTTP/1.1\r\nSOAPACTION: \"urn:Belkin:service:basicevent:1#" + a + "\"\r\nContent-Length: " + body.length() + "\r\n\r\n" + body; }
    public static void main(String[] z) throws Exception {
        final boolean[] tv = {false};
        Wemo w = new Wemo("Minha Tela", "9", 18095, new Wemo.Power() {
            public void set(boolean on) { try { Thread.sleep(1500); } catch (Exception e) { } tv[0] = on; }
            public boolean on() { return tv[0]; }
        });
        final ServerSocket s = new ServerSocket(18095); final Wemo ww = w;
        new Thread() { public void run() { ww.serve(s); } }.start();
        ok(w.answer("M-SEARCH * HTTP/1.1\r\nMAN: \"ssdp:discover\"\r\nST: urn:Belkin:device:**\r\n\r\n", "192.168.0.6").contains("LOCATION: http://192.168.0.6:18095/setup.xml"), "busca");
        ok(w.answer("M-SEARCH * HTTP/1.1\r\nMAN: \"ssdp:discover\"\r\nST: urn:dial\r\n\r\n", "1") == null && w.answer("NOTIFY", "1") == null, "ignora o resto");
        javax.xml.parsers.DocumentBuilder x = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder();
        for (String p : new String[]{"setup", "eventservice", "metainfoservice"}) {
            String r = http(18095, "GET /" + p + ".xml HTTP/1.1\r\n\r\n");
            x.parse(new ByteArrayInputStream(r.substring(r.indexOf("\r\n\r\n") + 4).trim().getBytes("UTF-8")));
        }
        ok(http(18095, soap("GetBinaryState", "")).contains(">0<"), "desligada");
        long t = System.nanoTime();
        ok(http(18095, soap("SetBinaryState", "<BinaryState>1</BinaryState>")).contains("SetBinaryStateResponse"), "liga");
        ok(System.nanoTime() - t < 500e6, "responde antes de a TV acordar");
        ok(http(18095, soap("GetBinaryState", "")).contains(">1<") && !tv[0], "diz ligada enquanto acorda");
        Thread.sleep(1700); ok(tv[0], "ligou");
        http(18095, soap("SetBinaryState", "<BinaryState>7</BinaryState>")); ok(tv[0], "ignora lixo");
        http(18095, "GET /sair HTTP/1.1\r\n\r\n"); Thread.sleep(100); ok(s.isClosed(), "sai");

        Map<String, Long> m = OpenApps.read("  RSS NAME\n 1000 com.a\n 5000 com.b:push\n 900 com.b\n 77 kworker/0:1\n x y\n", Arrays.asList("com.a", "com.b", "com.c"));
        ok(m.toString().equals("{com.b=5900, com.a=1000}"), "" + m);
        ok(!OpenApps.closable("com.tcl.smartalexa") && !OpenApps.closable("br.ricardo.tv") && OpenApps.closable("com.netflix.ninja"), "protegidos");

        Life l = new Life();
        float up = 0, wide = 0; int frames = 0;
        for (int i = 0; i < 30; i++) l.step(1 / 60f, true, true);
        ok(Math.abs(l.dx) + Math.abs(l.dy) < 1e-3 && l.sx == 1, "quieto durante o uso");
        while (l.sea < 1 && frames < 30 * 400) {
            float ox = l.dx, oy = l.dy, os = l.sy; l.step(1 / 30f, false, true); frames++;
            ok(Math.abs(l.dx - ox) < .45f && Math.abs(l.dy - oy) < .75f && Math.abs(l.sy - os) < .3f, "salto brusco no quadro " + frames);
            up = Math.min(up, l.dy); wide = Math.max(wide, Math.abs(l.dx));
        }
        ok(up < -1.2f && up > -1.7f && wide < .6f, "tamanho dos gestos " + up + " " + wide);
        ok(frames / 30 >= 180 && frames / 30 < 185, "mar depois de 3 minutos: " + frames / 30 + " s");
        l.touch(); for (int i = 0; i < 20; i++) l.step(1 / 30f, false, true);
        ok(l.sea == 0, "acorda rápido");
        for (int i = 0; i < 400; i++) l.step(1 / 30f, false, false);
        ok(!l.moving(false) && l.dy == 0, "desligada, para de vez");
        System.out.println("OK, viva por " + frames / 30 + " s");
    }
}
