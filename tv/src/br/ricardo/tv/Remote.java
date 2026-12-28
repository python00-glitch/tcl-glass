package br.ricardo.tv;

import android.content.Context;
import android.util.Log;
import java.io.File;
import java.util.concurrent.*;

/**
 * Mantém o programa native/controle.c rodando na TV pela depuração. Ele entrega aqui as teclas separadas antes de a TCL
 * vê-las. Sem depuração, ou se a TV não deixar, nada muda: o controle segue comum.
 */
final class Remote {
    interface Keys { void key(int code, boolean down); void learned(int code); void state(String s); }

    private final Context ctx;
    private final Keys keys;
    private final ExecutorService out = Executors.newSingleThreadExecutor();
    private volatile Adb adb;
    private volatile boolean stop;
    private volatile int devices;
    private volatile String codes = "";

    Remote(Context c, Keys k) { ctx = c; keys = k; }
    boolean on() { return adb != null && devices > 0; }

    void start(String first) {
        codes = first;
        new Thread("controle") {
            @Override public void run() {
                for (int wait = 3; !stop; ) {
                    long began = System.nanoTime();
                    try { session(); } catch (Exception e) { Log.i("TclGlass", "controle: " + e.getMessage()); }
                    Adb a = adb;
                    adb = null;
                    if (a != null) a.close();
                    if (devices > 0) { devices = 0; keys.state("comum"); }
                    wait = System.nanoTime() - began > 60_000_000_000L ? 3 : Math.min(120, wait * 2);      // insiste cada vez menos
                    try { sleep(wait * 1000L); } catch (InterruptedException e) { return; }
                }
            }
        }.start();
    }
    void stop() { stop = true; Adb a = adb; if (a != null) a.close(); out.shutdown(); }

    private void session() throws Exception {
        File f = new File(ctx.getApplicationInfo().nativeLibraryDir, "libcontrole.so");
        final Adb a = Adb.connect(ctx, 1500, null);
        if (stop) { a.close(); return; }
        String to = "/data/local/tmp/tclglass-controle";
        Thread beat = new Thread() {
            @Override public void run() {
                say("i " + codes);
                while (adb == a && !stop) { say("."); try { sleep(3500); } catch (InterruptedException e) { return; } }
            }
        };
        adb = a;
        beat.start();
        a.talk("cp " + f + " " + to + " && chmod 755 " + to + " && exec " + to, new Adb.Lines() {
            @Override public void line(String l) {
                String[] w = l.split(" ");
                try {
                    switch (w[0]) {
                        case ".": break;
                        case "k": keys.key(Integer.parseInt(w[1]), w[2].equals("1")); break;
                        case "L": keys.learned(Integer.parseInt(w[1])); break;
                        case "R": devices = Integer.parseInt(w[1]); keys.state(devices > 0 ? "direto" : "comum"); Log.i("TclGlass", "controles: " + devices); break;
                        case "E": keys.state("a TV não deixou (" + l.substring(2) + ")"); Log.w("TclGlass", "controle " + l); break;
                        default: if (!l.isEmpty()) Log.i("TclGlass", "controle " + l);
                    }
                } catch (RuntimeException e) { Log.w("TclGlass", "controle " + l, e); }
            }
        });
    }
    /** Quais teclas ficam conosco; as outras seguem direto para o Android. */
    void take(String list) { if (!list.equals(codes)) { codes = list; say("i " + list); } }
    void say(final String line) {
        final Adb a = adb;
        if (a == null || out.isShutdown()) return;
        out.execute(new Runnable() { @Override public void run() { try { a.say(line); } catch (Exception e) { a.close(); } } });
    }
}
