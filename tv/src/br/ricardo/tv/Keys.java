package br.ricardo.tv;

import android.content.Intent;
import android.os.IBinder;
import android.os.SystemClock;
import android.view.*;
import java.io.*;
import java.lang.reflect.Method;
import java.util.Scanner;

/**
 * Lado da TV do controle pelo celular. Roda pela depuração que você autorizou (app_process), lendo uma ordem por linha
 * na própria conexão: não abre porta nenhuma. "input keyevent" levaria quase um segundo por toque; assim é imediato.
 *   d 19 / u 19: aperta e solta uma tecla;  k 19: toque;  t texto: digita;  q 0: menu rápido;  q 3: recentes
 * Responde "S1" ou "S0" (tela acesa ou apagada) sempre que muda e a cada 2 segundos.
 */
public final class Keys {
    private static Object input, power, clip;
    private static Method inject, awake;
    private static long downAt;

    public static void main(String[] a) throws Exception {
        try {
            Class<?> c;
            try { c = Class.forName("android.hardware.input.InputManagerGlobal"); } catch (ClassNotFoundException e) { c = Class.forName("android.hardware.input.InputManager"); }
            input = c.getMethod("getInstance").invoke(null);
            inject = c.getMethod("injectInputEvent", InputEvent.class, int.class);
        } catch (Exception e) { inject = null; }           // cai no comando lento
        watch();
        try {
            power = service("power", "android.os.IPowerManager");
            awake = power.getClass().getMethod("isInteractive");
        } catch (Exception e) { awake = null; }
        final PrintStream out = System.out;
        Thread t = new Thread() {
            @Override public void run() {
                String last = "";
                for (int n = 0; ; n++) {
                    String now = state();
                    if (!now.equals(last) || n % 8 == 0) { synchronized (out) { out.println(now); out.flush(); } last = now; }
                    if (out.checkError()) System.exit(0);
                    try { sleep(250); } catch (InterruptedException e) { return; }
                }
            }
        };
        t.setDaemon(true);
        t.start();
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, "UTF-8"));
        for (String l; (l = in.readLine()) != null; )
            try {
                if (l.length() < 3) continue;
                String v = l.substring(2);
                switch (l.charAt(0)) {
                    case 'k': int k = Integer.parseInt(v); if (sound(k)) panel(k); else { key(k, true, 0); key(k, false, 0); } break;
                    case 'd': int d = Integer.parseInt(v); if (d == 3 && here) { taken = 3; panel(-4); } else if (sound(d)) { taken = d; panel(d); } else { taken = 0; key(d, true, 0); } break;
                    case 'r': int r = Integer.parseInt(v); if (r != taken) key(r, true, 1); else if (r != 164 && r != 3) panel(r); break;
                    case 'u': int u = Integer.parseInt(v); if (u != taken) key(u, false, 0); else { taken = 0; if (u == 3) panel(-5); } break;
                    case 'q':       // sem os painéis, a tecla comum de cada um
                        boolean recent = v.equals("3");
                        if (here) panel(recent ? -3 : 0);
                        else { int c2 = recent ? KeyEvent.KEYCODE_APP_SWITCH : KeyEvent.KEYCODE_MENU; key(c2, true, 0); key(c2, false, 0); }
                        break;
                    case 't': type(v); break;
                    default:
                }
            } catch (Exception e) { System.err.println(e); }
        System.exit(0);
    }

    // ---- Painéis de vidro ----
    private static int taken;
    private static volatile boolean here = true, volume = true;      // os painéis respondem; o volume é deles
    private static boolean sound(int code) { return here && volume && (code == 24 || code == 25 || code == 164); }

    /** Pergunta de tempos em tempos se os painéis estão vivos, sem atrasar tecla nenhuma. */
    private static void watch() {
        Thread t = new Thread() {
            @Override public void run() {
                for (int miss = 0; ; ) {
                    try {
                        Process p = new ProcessBuilder("cmd", "activity", "broadcast", "--user", "0", "-f", "0x10000000", "-a", "br.ricardo.tv.PILULA", "-p", "br.ricardo.tv", "--ei", "key", "-1").redirectErrorStream(true).start();
                        String s = new Scanner(p.getInputStream(), "UTF-8").useDelimiter("\\A").next();
                        p.waitFor();
                        boolean yes = s.contains("result=7") || s.contains("result=8");
                        miss = yes ? 0 : miss + 1;
                        if (yes) { here = true; volume = s.contains("result=7"); }
                        else if (miss >= 2) here = false;
                        sleep(yes ? 10_000 : 1500);
                    } catch (Exception e) { try { sleep(10_000); } catch (InterruptedException x) { return; } }
                }
            }
        };
        t.setDaemon(true);
        t.start();
    }

    private static Object activity;
    private static java.lang.reflect.Method cast;
    /** Entrega a ordem e segue: esperar a resposta fazia a TV lenta parecer sem painel, e a tecla comum fechava tudo. */
    private static void panel(int key) {
        Intent i = new Intent("br.ricardo.tv.PILULA").setPackage("br.ricardo.tv").addFlags(Intent.FLAG_RECEIVER_FOREGROUND).putExtra("key", key);
        try {
            if (cast == null) {
                activity = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null);
                for (java.lang.reflect.Method m : Class.forName("android.app.IActivityManager").getMethods())
                    if (m.getName().equals("broadcastIntentWithFeature") || cast == null && m.getName().equals("broadcastIntent")) cast = m;
            }
            Class<?>[] t = cast.getParameterTypes();
            Object[] a = new Object[t.length];
            int ints = 0;
            for (int n = 0; n < t.length; n++)
                a[n] = t[n] == Intent.class ? i : t[n] == int.class ? (Object) (ints++ == 1 ? -1 : 0) : t[n] == boolean.class ? (Object) false : null;      // resultado, permissão extra (nenhuma), usuário
            cast.invoke(activity, a);
        } catch (Throwable e) {
            try { new ProcessBuilder("cmd", "activity", "broadcast", "--user", "0", "-f", "0x10000000", "-a", "br.ricardo.tv.PILULA", "-p", "br.ricardo.tv", "--ei", "key", String.valueOf(key)).redirectErrorStream(true).redirectOutput(new java.io.File("/dev/null")).start(); }
            catch (Exception x) { System.err.println(x); }
        }
    }

    private static Object service(String name, String type) throws Exception {
        Object b = Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, name);
        return Class.forName(type + "$Stub").getMethod("asInterface", IBinder.class).invoke(null, b);
    }
    private static String state() {
        try { return awake == null ? "S?" : (Boolean) awake.invoke(power) ? "S1" : "S0"; } catch (Exception e) { return "S?"; }
    }
    private static void key(int code, boolean down, int repeat) throws Exception {
        long now = SystemClock.uptimeMillis();
        if (down && repeat == 0) downAt = now;
        if (inject == null) { if (down) Runtime.getRuntime().exec(new String[]{"input", "keyevent", String.valueOf(code)}).waitFor(); return; }
        send(new KeyEvent(downAt, now, down ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP, code, repeat, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                repeat > 0 ? KeyEvent.FLAG_LONG_PRESS : 0, InputDevice.SOURCE_KEYBOARD));
    }
    private static void send(KeyEvent e) throws Exception { inject.invoke(input, e, 0); }

    private static void type(String text) throws Exception {
        KeyEvent[] all = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray());
        if (all != null && inject != null) { for (KeyEvent e : all) send(KeyEvent.changeTimeRepeat(e, SystemClock.uptimeMillis(), 0)); return; }
        // acentos não têm tecla no teclado virtual: vão pela área de transferência
        if (clip == null) clip = service("clipboard", "android.content.IClipboard");
        for (Method m : clip.getClass().getMethods()) {
            if (!m.getName().equals("setPrimaryClip")) continue;
            Class<?>[] p = m.getParameterTypes();
            Object[] v = new Object[p.length];
            for (int i = 0, s = 0; i < p.length; i++)
                v[i] = p[i] == int.class ? (Object) 0 : p[i] == String.class ? (s++ == 0 ? "com.android.shell" : null) : android.content.ClipData.newPlainText("", text);
            m.invoke(clip, v);
            key(KeyEvent.KEYCODE_PASTE, true, 0);
            key(KeyEvent.KEYCODE_PASTE, false, 0);
            return;
        }
    }
}
