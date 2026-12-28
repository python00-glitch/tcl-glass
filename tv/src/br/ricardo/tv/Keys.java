package br.ricardo.tv;

import android.os.IBinder;
import android.os.SystemClock;
import android.view.*;
import java.io.*;
import java.lang.reflect.Method;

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
                    case 'k': int k = Integer.parseInt(v); if (!glass(k)) { key(k, true, 0); key(k, false, 0); } break;
                    case 'd': int d = Integer.parseInt(v); if (d == 3 ? SystemClock.uptimeMillis() > deaf && panel(-4) : glass(d)) taken = d; else { taken = 0; key(d, true, 0); } break;
                    case 'r': int r = Integer.parseInt(v); if (r != taken) key(r, true, 1); else if (!in.ready() && r != 164 && r != 3) glass(r); break;
                    case 'u': int u = Integer.parseInt(v); if (u == taken) { taken = 0; if (u == 3 && !panel(-5)) { key(3, true, 0); key(3, false, 0); } } else key(u, false, 0); break;
                    case 'q':       // sem os painéis, a tecla comum de cada um
                        boolean recent = v.equals("3");
                        if (!panel(recent ? -3 : 0)) { int c2 = recent ? KeyEvent.KEYCODE_APP_SWITCH : KeyEvent.KEYCODE_MENU; key(c2, true, 0); key(c2, false, 0); }
                        break;
                    case 't': type(v); break;
                    default:
                }
            } catch (Exception e) { System.err.println(e); }
        System.exit(0);
    }

    // ---- Painéis de vidro ----
    private static int taken;
    private static long deaf;
    private static Process sh;
    /** Volume e mudo vão para a pílula de vidro. Se ela não responder, segue a tecla comum. */
    private static boolean glass(int code) { return (code == 24 || code == 25 || code == 164) && SystemClock.uptimeMillis() > deaf && panel(code); }
    /** Uma sessão só, sempre aberta: abrir uma por toque custaria tempo. */
    private static boolean panel(int key) {
        try {
            if (sh == null) sh = new ProcessBuilder("sh").redirectErrorStream(true).start();
            sh.getOutputStream().write(("cmd activity broadcast --user 0 -f 0x10000000 -a br.ricardo.tv.PILULA -p br.ricardo.tv --ei key " + key + "; echo '#'\n").getBytes("UTF-8"));
            sh.getOutputStream().flush();
            StringBuilder b = new StringBuilder();
            InputStream i = sh.getInputStream();
            for (long end = SystemClock.uptimeMillis() + 900; SystemClock.uptimeMillis() < end; ) {
                if (i.available() == 0) { Thread.sleep(3); continue; }
                int c = i.read();
                if (c == '#') { boolean ok = b.indexOf("result=7") >= 0; if (!ok) deaf = SystemClock.uptimeMillis() + 8000; return ok; }
                b.append((char) c);
            }
        } catch (Exception e) { System.err.println(e); }
        if (sh != null) sh.destroy();
        sh = null;
        deaf = SystemClock.uptimeMillis() + 8000;
        return false;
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
