package br.ricardo.controle;
import java.io.*; import java.net.*; import java.nio.*; import java.util.*;
/** Uma TV de mentira que fala o protocolo da depuração e roda as ordens num shell com comandos falsos. */
public class AdbTest {
    static DataInputStream in; static OutputStream out;
    static synchronized void send(int c, int a, int b, byte[] d) throws IOException {
        ByteBuffer x = ByteBuffer.allocate(24 + d.length).order(ByteOrder.LITTLE_ENDIAN);
        x.putInt(c).putInt(a).putInt(b).putInt(d.length).putInt(0).putInt(~c).put(d); out.write(x.array()); out.flush();
    }
    static final int CNXN = 0x4e584e43, AUTH = 0x48545541, OPEN = 0x4e45504f, OKAY = 0x59414b4f, CLSE = 0x45534c43, WRTE = 0x45545257;
    static final Map<Integer, Process> run = new HashMap<>();
    static void tv(Socket s) throws Exception {
        in = new DataInputStream(s.getInputStream()); out = s.getOutputStream(); int next = 100;
        while (true) {
            byte[] h = new byte[24]; in.readFully(h); ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
            int c = b.getInt(), a0 = b.getInt(), a1 = b.getInt(); byte[] d = new byte[b.getInt()]; in.readFully(d);
            if (c == CNXN) send(AUTH, 1, 0, new byte[20]);
            else if (c == AUTH) { if (a0 == 2) send(AUTH, 1, 0, new byte[20]); else { Thread.sleep(300); send(CNXN, 0x01000001, 4096, "device::".getBytes()); } }
            else if (c == OPEN) {
                final int id = next++, peer = a0; String cmd = new String(d, "UTF-8").replace("shell:", "").replace("\0", "");
                ProcessBuilder p = new ProcessBuilder("timeout", "10", "sh", "-c", cmd).redirectErrorStream(true); p.environment().put("PATH", "/tmp/adbt/bin:/usr/bin:/bin");
                final Process q = p.start(); run.put(id, q); send(OKAY, id, peer, new byte[0]);
                new Thread() { { setDaemon(true); } public void run() { try { byte[] z = new byte[500]; for (int n; (n = q.getInputStream().read(z)) > 0;) send(WRTE, id, peer, Arrays.copyOf(z, n)); send(CLSE, id, peer, new byte[0]); } catch (Exception e) { } } }.start();
            } else if (c == WRTE) { OutputStream o = run.get(a1).getOutputStream(); o.write(d); o.flush(); Thread.sleep(5); send(OKAY, a1, a0, new byte[0]); }
        }
    }
    public static void main(String[] z) throws Exception {
        final ServerSocket ss = new ServerSocket(5555);
        Thread t = new Thread() { public void run() { while (true) try { tv(ss.accept()); } catch (Exception e) { } } }; t.setDaemon(true); t.start();
        final boolean[] asked = {false};
        final Adb a = Adb.connect(new android.content.Context(), "127.0.0.1", 5000, new Adb.Approval() { public void waiting() { asked[0] = true; } });
        if (!asked[0]) throw new AssertionError("não avisou que a TV vai perguntar");
        if (!a.shell("echo oi").trim().equals("oi")) throw new AssertionError("shell");
        final List<String> got = Collections.synchronizedList(new ArrayList<String>());
        new Thread() { { setDaemon(true); } public void run() { try { a.talk(RemoteText.CMD, new Adb.Lines() { public void line(String l) { got.add(l); } }); } catch (Exception e) { got.add("fim"); } } }.start();
        for (int i = 0; i < 30; i++) a.say("k " + (19 + i % 4));
        String text = "olá mundo; $USER \"aspas\" `date`"; a.say("t " + text);
        Thread.sleep(4500);
        List<String> log = java.nio.file.Files.readAllLines(new File("/tmp/adbt/log").toPath());
        if (log.size() != 31 || !log.get(0).equals("keyevent 19") || !log.get(30).equals("text " + text)) throw new AssertionError("ordem " + log);
        if (!got.contains("S1") || got.contains("fim")) throw new AssertionError("estado " + got);
        for (Process q : run.values()) q.destroy();
        System.out.println("OK: 30 teclas na ordem, texto intacto, estado " + got);
        System.exit(0);
    }
}
