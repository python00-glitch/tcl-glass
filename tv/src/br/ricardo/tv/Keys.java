package br.ricardo.tv;

import android.os.IBinder;
import android.os.SystemClock;
import android.view.*;
import java.io.*;
import java.lang.reflect.Method;

/**
 * Lado da TV do controle pelo celular. Roda pela depuração que você autorizou (app_process), lendo uma ordem por linha
 * na própria conexão: não abre porta nenhuma. "input keyevent" levaria quase um segundo por toque; assim é imediato.
 *   d 19 / u 19: aperta e solta uma tecla;  k 19: toque;  t texto: digita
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
                    case 'k': int k = Integer.parseInt(v); key(k, true, 0); key(k, false, 0); break;
                    case 'd': key(Integer.parseInt(v), true, 0); break;
                    case 'r': key(Integer.parseInt(v), true, 1); break;
                    case 'u': key(Integer.parseInt(v), false, 0); break;
                    case 't': type(v); break;
                    default:
                }
            } catch (Exception e) { System.err.println(e); }
        System.exit(0);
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
