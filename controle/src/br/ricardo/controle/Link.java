package br.ricardo.controle;

import android.content.Context;
import android.content.SharedPreferences;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

/** A ligação com a TV: procura, conecta, manda as teclas e acorda a TV pela rede. */
final class Link {
    interface Events { void on(String what, String value); }

    /** Na TV: o receptor rápido do TCL Glass; se ele não estiver instalado, os comandos comuns, mais lentos. */
    private static final String REMOTE = "A=$(pm path br.ricardo.tv | head -1 | cut -d: -f2); "
            + "if [ -n \"$A\" ] && CLASSPATH=$A app_process /system/bin br.ricardo.tv.Keys; then exit; fi; "
            + "(while true; do dumpsys power | grep -q mWakefulness=Awake && echo S1 || echo S0; sleep 3; done) & P=$!; "
            + "while read -r c v; do case $c in k|d) input keyevent $v;; q) if [ $v = 3 ]; then input keyevent 187; else input keyevent 82; fi;; t) input text \"$v\";; esac; done; kill $P";

    private final Context ctx;
    private final Events ui;
    private final SharedPreferences prefs;
    private final ExecutorService out = Executors.newSingleThreadExecutor();
    private volatile Adb adb;
    private volatile Thread worker;
    private volatile boolean waking, open;
    private volatile String state = "";

    Link(Context c, Events ui) { ctx = c; this.ui = ui; prefs = c.getSharedPreferences("tv", Context.MODE_PRIVATE); }

    String saved() { return prefs.getString("ip", ""); }
    private void state(String s) { if (!s.equals(state)) { state = s; ui.on("state", s); } }

    // ---- Procura: quem atende na porta de depuração dentro da rede de casa ----
    void scan() {
        new Thread() {
            @Override public void run() {
                String me = address();
                if (me == null) { ui.on("scanned", "0"); return; }
                final String net = me.substring(0, me.lastIndexOf('.') + 1);
                ExecutorService all = Executors.newFixedThreadPool(48);
                final java.util.concurrent.atomic.AtomicInteger n = new java.util.concurrent.atomic.AtomicInteger();
                for (int i = 1; i < 255; i++) {
                    final String ip = net + i;
                    if (ip.equals(me)) continue;
                    all.execute(new Runnable() {
                        @Override public void run() {
                            try (Socket s = new Socket()) { s.connect(new InetSocketAddress(ip, 5555), 900); n.incrementAndGet(); ui.on("found", ip); } catch (Exception ignored) { }
                        }
                    });
                }
                all.shutdown();
                try { all.awaitTermination(12, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
                ui.on("scanned", String.valueOf(n.get()));
            }
        }.start();
    }
    private static String address() {
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces()))
                if (n.isUp() && !n.isLoopback() && !n.getName().startsWith("rmnet") && !n.getName().startsWith("tun"))
                    for (InetAddress i : Collections.list(n.getInetAddresses())) if (i instanceof Inet4Address && i.isSiteLocalAddress()) return i.getHostAddress();
        } catch (Exception ignored) { }
        return null;
    }

    // ---- Conexão ----
    void open(String ip) {
        prefs.edit().putString("ip", ip).apply();
        close();
        open = true;
        resume();
    }
    /** Mantém uma conexão enquanto o app está na tela. */
    synchronized void resume() {
        open = true;
        if (saved().isEmpty() || worker != null && worker.isAlive()) return;
        worker = new Thread("tv") {
            @Override public void run() {
                boolean first = true;
                while (open && worker == this) {
                    if (first && !waking) state("wait");
                    first = false;
                    session(this);
                    if (worker != this) return;
                    adb = null;
                    if (open && !waking) state("off");
                    try { sleep(waking ? 400 : 3000); } catch (InterruptedException e) { return; }
                }
            }
        };
        worker.start();
    }
    private void session(final Thread mine) {
        try {
            // só a primeira vez espera a pessoa escolher Permitir na TV
            Adb a = Adb.connect(ctx, saved(), prefs.getBoolean("known", false) ? 8000 : 60_000, new Adb.Approval() { @Override public void waiting() { if (worker == mine) state("ask"); } });
            if (!open || worker != mine) { a.close(); return; }
            adb = a;
            prefs.edit().putBoolean("known", true).apply();
            Set<String> macs = new TreeSet<>();
            Matcher m = Pattern.compile("(?:[0-9a-f]{2}:){5}[0-9a-f]{2}").matcher(a.shell("cat /sys/class/net/wlan0/address /sys/class/net/eth0/address; ip link"));
            while (m.find()) if (!m.group().equals("00:00:00:00:00:00") && !m.group().equals("ff:ff:ff:ff:ff:ff")) macs.add(m.group());
            if (!macs.isEmpty()) prefs.edit().putStringSet("macs", macs).apply();
            if (waking) { waking = false; a.shell("input keyevent 224"); }
            a.talk(REMOTE, new Adb.Lines() {
                @Override public void line(String l) { if (worker == mine && (l.equals("S1") || l.equals("S0"))) state(l.equals("S1") ? "on" : "sleep"); }
            });
        } catch (Exception e) {
            android.util.Log.i("controle", "conexão: " + e.getMessage());
        } finally {
            Adb a = adb;
            if (a != null && worker == mine) a.close();
        }
    }
    void pause() { open = false; close(); }
    private synchronized void close() {
        Thread t = worker;
        worker = null;
        final Adb a = adb;
        adb = null;
        state = "";
        if (a != null) out.execute(new Runnable() { @Override public void run() { a.close(); } });
        if (t != null) t.interrupt();
    }

    void send(final String line) {
        final Adb a = adb;
        if (a != null) out.execute(new Runnable() { @Override public void run() { try { a.say(line); } catch (Exception e) { a.close(); } } });
    }

    // ---- Ligar ----
    /** Tela apagada: um toque resolve. TV dormindo na rede: chama pelo pacote de despertar e insiste por 20 segundos. */
    void power() {
        if (state.equals("on")) { send("k 223"); return; }
        if (state.equals("sleep")) { send("k 224"); return; }
        if (waking) return;
        waking = true;
        state = "";
        state("waking");
        new Thread() {
            @Override public void run() {
                for (int i = 0; i < 20 && waking && open; i++) {
                    magic();
                    try { sleep(1000); } catch (InterruptedException e) { return; }
                }
                if (waking) { waking = false; if (open) state("off"); if (open) ui.on("failed", prefs.getStringSet("macs", new TreeSet<String>()).isEmpty() ? "nunca" : "dorme"); }
            }
        }.start();
        Thread t = worker;
        if (t != null) t.interrupt();       // não espera a próxima tentativa
        worker = null;
        resume();
    }
    private void magic() {
        try (DatagramSocket s = new DatagramSocket()) {
            s.setBroadcast(true);
            String ip = saved();
            for (String mac : prefs.getStringSet("macs", new TreeSet<String>())) {
                byte[] b = packet(mac);
                for (String to : new String[]{"255.255.255.255", ip.substring(0, ip.lastIndexOf('.') + 1) + "255", ip})
                    for (int port : new int[]{9, 7})
                        try { s.send(new DatagramPacket(b, b.length, InetAddress.getByName(to), port)); } catch (Exception ignored) { }
            }
        } catch (Exception ignored) { }
    }
    /** Pacote de despertar: seis FF e o endereço da placa dezesseis vezes. */
    static byte[] packet(String mac) {
        byte[] b = new byte[102];
        Arrays.fill(b, 0, 6, (byte) 0xff);
        String[] p = mac.split(":");
        for (int i = 6; i < b.length; i++) b[i] = (byte) Integer.parseInt(p[i % 6], 16);
        return b;
    }
}
