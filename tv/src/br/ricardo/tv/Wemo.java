package br.ricardo.tv;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Segundo caminho para a Alexa, sem skill e sem nuvem da TCL: a TV se apresenta na rede de casa como um interruptor
 * que a Echo reconhece sozinha. Liga e desliga a TV, e nada mais. Protocolo conforme o projeto Fauxmo (MIT).
 *
 * Roda pela depuração da própria TV (app_process), fora do app: assim o firmware da TCL não o encerra junto com os
 * apps em segundo plano. Só usa Java puro, para poder testar no computador.
 */
public final class Wemo {
    public static final int PORT = 8095;
    static final String SERIAL = "221517K0101769", USN = "uuid:Socket-1_0-" + SERIAL;
    public interface Power { void set(boolean on); boolean on(); }

    private final String name, version;
    private final Power power;
    private final int port;
    private volatile long found, told, until;      // descoberta, último comando, até quando valer o estado pedido
    private volatile boolean asked;

    public Wemo(String name, String version, int port, Power power) { this.name = name; this.version = version; this.port = port; this.power = power; }

    /** Partida pela depuração: nome e versão. */
    public static void main(String[] a) throws Exception {
        final Wemo w = new Wemo(a[0], a[1], PORT, new Power() {
            @Override public void set(boolean on) { run("input keyevent " + (on ? 224 : 223)); }
            @Override public boolean on() { return run("dumpsys power | grep -m1 mWakefulness=").contains("Awake"); }
        });
        ServerSocket s = new ServerSocket();
        s.setReuseAddress(true);
        s.bind(new InetSocketAddress(PORT));            // se já houver um rodando, este termina aqui
        new Thread() { @Override public void run() { w.discovery(); } }.start();
        w.serve(s);
        System.exit(0);
    }
    private static String run(String command) {
        try {
            Process p = new ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[1024];
            for (int n; (n = p.getInputStream().read(b)) > 0; ) o.write(b, 0, n);
            p.waitFor();
            return o.toString("UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    // ---- Descoberta (a Echo pergunta para a rede inteira) ----
    private void discovery() {
        while (true)
            try (MulticastSocket m = new MulticastSocket(null)) {
                m.setReuseAddress(true);
                m.bind(new InetSocketAddress(1900));
                NetworkInterface net = null;
                InetAddress me = null;
                for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                    if (!n.isUp() || n.isLoopback()) continue;
                    for (InetAddress i : Collections.list(n.getInetAddresses()))
                        if (i instanceof Inet4Address && i.isSiteLocalAddress()) { net = n; me = i; }
                }
                if (net == null) throw new IOException("sem rede");
                m.joinGroup(new InetSocketAddress("239.255.255.250", 1900), net);
                m.setSoTimeout(300_000);                // refaz a inscrição: o endereço da TV pode ter mudado
                byte[] b = new byte[2048];
                while (true) {
                    DatagramPacket p = new DatagramPacket(b, b.length);
                    m.receive(p);
                    String r = answer(new String(p.getData(), 0, p.getLength(), StandardCharsets.UTF_8), me.getHostAddress());
                    if (r == null || !p.getAddress().isSiteLocalAddress()) continue;
                    byte[] out = r.getBytes(StandardCharsets.UTF_8);
                    m.send(new DatagramPacket(out, out.length, p.getSocketAddress()));
                }
            } catch (SocketTimeoutException again) {
            } catch (Exception e) {
                try { Thread.sleep(5000); } catch (InterruptedException x) { return; }
            }
    }

    /** Resposta a uma busca, ou null se ela não é para nós. */
    public String answer(String search, String ip) {
        String low = search.toLowerCase(Locale.ROOT);
        if (!low.contains("man: \"ssdp:discover\"")) return null;
        String st = null;
        for (String s : new String[]{"urn:Belkin:device:**", "urn:Belkin:service:basicevent:1", "upnp:rootdevice", "ssdp:all"})
            if (st == null && low.contains("st: " + s.toLowerCase(Locale.ROOT))) st = s;
        if (st == null) return null;
        return "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=86400\r\nDATE: " + date() + "\r\nEXT:\r\nLOCATION: http://" + ip + ":" + port
                + "/setup.xml\r\nOPT: \"http://schemas.upnp.org/upnp/1/0/\"; ns=01\r\n01-NLS: " + UUID.randomUUID()
                + "\r\nSERVER: Unspecified, UPnP/1.0, Unspecified\r\nST: " + st + "\r\nUSN: " + USN + "::" + st + "\r\n\r\n";
    }
    private static String date() {
        SimpleDateFormat f = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("GMT"));
        return f.format(new Date());
    }

    // ---- Comandos ----
    public void serve(ServerSocket server) {
        while (!server.isClosed())
            try {
                final Socket s = server.accept();
                final ServerSocket all = server;
                new Thread() {
                    @Override public void run() {
                        try (Socket c = s) { talk(c, all); } catch (Exception ignored) { }
                    }
                }.start();
            } catch (IOException e) { return; }
    }

    private void talk(Socket c, ServerSocket all) throws IOException {
        c.setSoTimeout(5000);
        if (!c.getInetAddress().isSiteLocalAddress() && !c.getInetAddress().isLoopbackAddress()) return;     // só a rede de casa
        InputStream in = c.getInputStream();
        StringBuilder head = new StringBuilder();
        for (int b; head.indexOf("\r\n\r\n") < 0 && head.length() < 8192 && (b = in.read()) >= 0; ) head.append((char) b);
        String h = head.toString(), low = h.toLowerCase(Locale.ROOT), body = "";
        int at = low.indexOf("content-length:");
        if (at >= 0) {
            int n = Math.min(8192, Integer.parseInt(low.substring(at + 15, low.indexOf('\r', at)).trim())), got = 0;
            byte[] b = new byte[n];
            for (int k; got < n && (k = in.read(b, got, n - got)) > 0; ) got += k;
            body = new String(b, 0, got, StandardCharsets.UTF_8);
        }
        boolean own = c.getInetAddress().isLoopbackAddress();
        if (own && h.startsWith("GET /sair ")) { try { reply(c, "ok"); } finally { all.close(); } return; }
        if (own && h.startsWith("GET /estado ")) { reply(c, version + "\n" + found + "\n" + told + "\n" + (asked ? 1 : 0)); return; }
        if (h.startsWith("GET /setup.xml")) { if (!own) found = System.currentTimeMillis(); reply(c, setup()); }
        else if (h.startsWith("GET /eventservice.xml") || h.startsWith("GET /metainfoservice.xml")) reply(c, h.contains("/event") ? EVENTS : META);
        else if (h.startsWith("POST /upnp/control/basicevent1")) {
            if (low.contains("#getbinarystate")) reply(c, soap("Get", "BinaryState", state() ? "1" : "0"));
            else if (low.contains("#getfriendlyname")) reply(c, soap("Get", "FriendlyName", name));
            else if (low.contains("#setbinarystate") && body.matches("(?s).*<BinaryState>[01]</BinaryState>.*")) {
                final boolean on = body.contains("<BinaryState>1<");
                asked = on;
                told = System.currentTimeMillis();
                until = told + 12_000;                 // a Echo confere logo em seguida, antes de a TV acordar
                new Thread() { @Override public void run() { power.set(on); } }.start();
                reply(c, soap("Set", "BinaryState", on ? "1" : "0"));
            }
        }
    }
    private boolean state() { return System.currentTimeMillis() < until ? asked : power.on(); }

    private static void reply(Socket c, String text) throws IOException {
        byte[] b = text.getBytes(StandardCharsets.UTF_8);
        OutputStream o = c.getOutputStream();
        o.write(("HTTP/1.1 200 OK\r\nCONTENT-LENGTH: " + b.length + "\r\nCONTENT-TYPE: text/xml\r\nDATE: " + date()
                + "\r\nLAST-MODIFIED: Sat, 01 Jan 2000 00:01:15 GMT\r\nSERVER: Unspecified, UPnP/1.0, Unspecified\r\nCONNECTION: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        o.write(b);
        o.flush();
    }
    private static String soap(String action, String type, String value) {
        String tag = "u:" + action + type + "Response";
        return "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><"
                + tag + " xmlns:u=\"urn:Belkin:service:basicevent:1\"><" + type + ">" + value + "</" + type + "></" + tag + "></s:Body></s:Envelope>";
    }
    private static String service(String n, String page) {
        return "<service><serviceType>urn:Belkin:service:" + n + ":1</serviceType><serviceId>urn:Belkin:serviceId:" + n + "1</serviceId><controlURL>/upnp/control/"
                + n + "1</controlURL><eventSubURL>/upnp/event/" + n + "1</eventSubURL><SCPDURL>/" + page + ".xml</SCPDURL></service>";
    }
    private String setup() {
        return "<?xml version=\"1.0\"?><root><specVersion><major>1</major><minor>0</minor></specVersion><device><deviceType>urn:Belkin:device:controllee:1</deviceType>"
                + "<friendlyName>" + name + "</friendlyName><manufacturer>Belkin International Inc.</manufacturer><modelName>Emulated Socket</modelName>"
                + "<modelNumber>3.1415</modelNumber><serialNumber>" + SERIAL + "</serialNumber><UDN>" + USN + "</UDN><serviceList>"
                + service("basicevent", "eventservice") + service("metainfo", "metainfoservice") + "</serviceList></device></root>";
    }
    private static String action(String n, String way) {
        return "<action><name>" + n + "</name><argumentList><argument><retval/><name>BinaryState</name><relatedStateVariable>BinaryState</relatedStateVariable>"
                + "<direction>" + way + "</direction></argument></argumentList></action>";
    }
    private static final String EVENTS = "<scpd xmlns=\"urn:Belkin:service-1-0\"><actionList>" + action("SetBinaryState", "in") + action("GetBinaryState", "out")
            + "</actionList><serviceStateTable><stateVariable sendEvents=\"yes\"><name>BinaryState</name><dataType>Boolean</dataType><defaultValue>0</defaultValue>"
            + "</stateVariable></serviceStateTable></scpd>\r\n\r\n";
    private static final String META = "<scpd xmlns=\"urn:Belkin:service-1-0\"><specVersion><major>1</major><minor>0</minor></specVersion><actionList><action>"
            + "<name>GetMetaInfo</name><argumentList><retval/><name>GetMetaInfo</name><relatedStateVariable>MetaInfo</relatedStateVariable><direction>in</direction>"
            + "</argumentList></action></actionList><serviceStateTable><stateVariable sendEvents=\"yes\"><name>MetaInfo</name><dataType>string</dataType>"
            + "<defaultValue>0</defaultValue></stateVariable></serviceStateTable></scpd>\r\n\r\n";

    // ---- Lado do app ----
    /** Pergunta ao que está rodando; null se não há nenhum. */
    static String[] ask(String page) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", PORT), 700);
            s.setSoTimeout(2000);
            s.getOutputStream().write(("GET /" + page + " HTTP/1.1\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[1024];
            for (int n; (n = s.getInputStream().read(b)) > 0; ) o.write(b, 0, n);
            String t = o.toString("UTF-8");
            return t.substring(t.indexOf("\r\n\r\n") + 4).split("\n");
        } catch (Exception e) {
            return null;
        }
    }
    /** Deixa rodando a versão atual; true se está de pé. */
    static boolean start(HomeSwitch.Tv tv, String name, String version) {
        String[] now = ask("estado");
        if (now != null && now[0].equals(version)) return true;
        try {
            for (int i = 0; now != null && i < 10; i++) {       // o antigo precisa soltar a porta
                ask("sair");
                Thread.sleep(300);
                now = ask("estado");
            }
            tv.shell("CLASSPATH=$(pm path br.ricardo.tv | head -1 | cut -d: -f2) setsid nohup app_process /system/bin br.ricardo.tv.Wemo '"
                    + name + "' " + version + " >/dev/null 2>&1 </dev/null &");
            for (int i = 0; i < 12; i++) {
                Thread.sleep(500);
                now = ask("estado");
                if (now != null && now[0].equals(version)) return true;
            }
        } catch (Exception ignored) { }
        return false;
    }
}
