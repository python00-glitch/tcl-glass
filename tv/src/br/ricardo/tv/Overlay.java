package br.ricardo.tv;

import android.accessibilityservice.AccessibilityService;
import android.content.*;
import android.graphics.*;
import android.media.AudioManager;
import android.media.tv.*;
import android.net.ConnectivityManager;
import android.os.*;
import android.provider.Settings;
import android.util.Log;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import java.util.*;

/**
 * Volume e menu rápido por cima de qualquer app. Recebe a tecla do controle antes do app; do celular, a ordem chega por
 * uma mensagem que só a depuração autorizada pode mandar. Roda em processo separado para nunca atrasar o controle.
 */
public final class Overlay extends AccessibilityService {
    static final String ACTION = "br.ricardo.tv.PILULA";
    static final int OPEN = 0, PING = -1, LEARN = -2, MINE = 7;
    private static final int SOUND = 1, TIMER = 2, HDMI = 3, WIFI = 4, APPS = 5, TUNE = 6, POWER = 7, NOTE = 8, SOON = 9;
    private static final int[] MINUTES = {0, 15, 30, 60, 90, 120};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager windows;
    private AudioManager audio;
    private SharedPreferences own;
    private Brush brush;
    private Sheet slideSheet, pillSheet;
    private final Slider slider = new Slider();
    private final Pill pill = new Pill(new Pill.Act() { @Override public void done(Pill.Item i, int option) { act(i, option); } });
    private final List<String> inputs = new ArrayList<>();
    private boolean learning, mine, passing;
    private int stuck, swallow = -1;
    private long sleepAt;

    @Override protected void onServiceConnected() {
        windows = (WindowManager) getSystemService(WINDOW_SERVICE);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        own = getSharedPreferences("pilula", MODE_PRIVATE);
        brush = new Brush(this);
        slideSheet = new Sheet(false);
        pillSheet = new Sheet(true);
        registerReceiver(orders, new IntentFilter(ACTION), "android.permission.DUMP", handler);     // só a depuração tem essa permissão
        IntentFilter f = new IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(system, f);
        Log.i("TclGlass", "painéis de vidro prontos, botão " + quick());
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }
    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (own != null) { unregisterReceiver(orders); unregisterReceiver(system); slideSheet.drop(); pillSheet.drop(); }
        super.onDestroy();
    }

    private int quick() { return own.getInt("botao", KeyEvent.KEYCODE_MENU); }
    private final BroadcastReceiver orders = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int k = i.getIntExtra("key", PING);
            boolean ok = true;
            try {
                if (k == OPEN) toggle();
                else if (k == LEARN) learn();
                else if (k > 0) ok = volume(k, true);
            } catch (Throwable e) { ok = false; Log.w("TclGlass", "painel", e); }
            if (isOrderedBroadcast()) setResultCode(ok ? MINE : 0);
        }
    };
    private final BroadcastReceiver system = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            learning = false;
            close();
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) timer(0);
        }
    };

    // ---- Teclas ----
    /** Qualquer problema aqui devolve a tecla para a TV: o controle nunca pode parar. */
    @Override protected boolean onKeyEvent(KeyEvent e) {
        try { return own != null && key(e); } catch (Throwable t) { Log.w("TclGlass", "tecla", t); return false; }
    }
    private boolean key(KeyEvent e) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (code == swallow && !down) { swallow = -1; return true; }
        boolean sound = code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE;
        if (learning && down && !sound && !common(code)) {
            learning = false;
            swallow = code;
            own.edit().putInt("botao", code).apply();
            Log.i("TclGlass", "botão aprendido: " + code);
            note("Pronto, aprendi esse botão", Icons.TUNE, 2200);
            return true;
        }
        if (code == quick() && !learning) { if (down && e.getRepeatCount() == 0) toggle(); return true; }
        if (sound) {
            if (!down) return mine;
            if (code == KeyEvent.KEYCODE_VOLUME_MUTE && e.getRepeatCount() > 0) return mine;
            return mine = volume(code, false);
        }
        return false;
    }
    private static boolean common(int code) {
        return code >= KeyEvent.KEYCODE_DPAD_UP && code <= KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_BACK
                || code == KeyEvent.KEYCODE_HOME || code == KeyEvent.KEYCODE_POWER || code == KeyEvent.KEYCODE_SLEEP || code == KeyEvent.KEYCODE_WAKEUP;
    }

    // ---- Volume ----
    /** false: esta saída de som não obedece por aqui (soundbar pelo HDMI, por exemplo) e a TV cuida do jeito dela. */
    private boolean volume(int code, boolean phone) {
        if (passing || audio.isVolumeFixed()) return false;
        int type = AudioManager.STREAM_MUSIC, was = audio.getStreamVolume(type), max = audio.getStreamMaxVolume(type);
        boolean muted = audio.isStreamMute(type);
        int step = code == KeyEvent.KEYCODE_VOLUME_UP ? 1 : code == KeyEvent.KEYCODE_VOLUME_DOWN ? -1 : 0;
        audio.adjustStreamVolume(type, step > 0 ? AudioManager.ADJUST_RAISE : step < 0 ? AudioManager.ADJUST_LOWER : AudioManager.ADJUST_TOGGLE_MUTE, 0);
        int now = audio.getStreamVolume(type);
        boolean quiet = audio.isStreamMute(type);
        boolean moved = now != was || quiet != muted || step > 0 && was >= max || step < 0 && was <= 0;
        if (moved) stuck = 0;
        else if (++stuck >= 2) {
            passing = true;
            handler.postDelayed(new Runnable() { @Override public void run() { passing = false; stuck = 0; } }, 10 * 60_000);
            slider.hide();
            Log.i("TclGlass", "volume não obedece aqui; fica com a TV");
            return false;
        }
        slider.accent = accent();
        slider.set(quiet && now == 0 ? was : now, max, quiet || now == 0);
        slideSheet.show();
        handler.removeCallbacks(hideSlider);
        handler.postDelayed(hideSlider, 1700);
        return true;
    }
    private final Runnable hideSlider = new Runnable() { @Override public void run() { slider.hide(); slideSheet.wake(); } };
    private int accent() { return Theme.of(shared().getString("theme", "black")).dot; }
    /** As escolhas da tela principal, que vive em outro processo: relê o arquivo se mudou. */
    @SuppressWarnings("deprecation") private SharedPreferences shared() { return getSharedPreferences("tela", MODE_MULTI_PROCESS); }

    // ---- Menu rápido ----
    private void toggle() {
        learning = false;
        if (pill.isOpen()) { close(); return; }
        fill();
        pill.sel = 0;
        present(9000);
    }
    private void present(long stay) {
        pill.accent = accent();
        pill.open();
        pillSheet.show();
        handler.removeCallbacks(idle);
        handler.postDelayed(idle, stay);
    }
    private final Runnable idle = new Runnable() {
        @Override public void run() {
            if (learning) { learning = false; note("Esse botão a TV não deixa trocar", Icons.TUNE, 3500); }
            else close();
        }
    };
    private void close() {
        if (pillSheet == null) return;
        handler.removeCallbacks(idle);
        pill.close();
        pillSheet.wake();
    }
    private void note(String text, float[][] icon, long stay) { only(NOTE, text, icon); present(stay); }
    private void only(int id, String text, float[][] icon) { pill.items.clear(); pill.items.add(new Pill.Item(id, text, icon)); pill.sel = 0; }
    private void learn() { learning = true; only(NOTE, "Aperte agora o botão de 3 listras no controle da TV", Icons.TUNE); present(15_000); }

    private void fill() {
        pill.items.clear();
        inputs.clear();
        pill.items.add(new Pill.Item(SOUND, "Som", Icons.SOUND).options(Arrays.asList(Sound.NAMES), Math.max(0, Math.min(Sound.NAMES.length - 1, shared().getInt("sound_mode", 0)))));
        long left = sleepAt - SystemClock.elapsedRealtime();
        Pill.Item t = new Pill.Item(TIMER, "Timer", Icons.TIMER).options(Arrays.asList("Sem timer", "15 min", "30 min", "1 hora", "1h30", "2 horas"), own.getInt("timer", 0));
        if (sleepAt > 0 && left > 0) t.note = Math.max(1, Math.round(left / 60000f)) + " min"; else t.chosen = 0;
        pill.items.add(t);
        List<String> names = new ArrayList<>();
        TvInputManager tv = (TvInputManager) getSystemService(TV_INPUT_SERVICE);
        if (tv != null) for (TvInputInfo in : tv.getTvInputList()) {
            if (in.getType() != TvInputInfo.TYPE_HDMI || in.getParentId() != null) continue;
            CharSequence n = in.loadCustomLabel(this);
            inputs.add(in.getId());
            names.add(String.valueOf(n == null ? in.loadLabel(this) : n));
        }
        if (!names.isEmpty()) pill.items.add(new Pill.Item(HDMI, "Entradas", Icons.HDMI).options(names, 0));
        Pill.Item w = new Pill.Item(WIFI, "Wi-Fi", Icons.WIFI);
        w.note = online() ? "" : "sem rede";
        pill.items.add(w);
        pill.items.add(new Pill.Item(APPS, "Abertos", Icons.APPS));
        pill.items.add(new Pill.Item(TUNE, "Ajustes da TCL", Icons.TUNE));
        pill.items.add(new Pill.Item(POWER, "Desligar", Icons.POWER).options(Arrays.asList("Cancelar", "Apagar a tela"), 0));
    }
    private boolean online() {
        try { return ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).getActiveNetworkInfo() != null; } catch (SecurityException e) { return true; }
    }

    private void act(Pill.Item i, int o) {
        switch (i.id) {
            case SOUND: startForegroundService(new Intent(this, Sound.class).putExtra("mode", o)); break;
            case TIMER:
                timer(MINUTES[o]);
                own.edit().putInt("timer", o).apply();
                i.note = MINUTES[o] == 0 ? "" : MINUTES[o] + " min";
                break;
            case HDMI: close(); go(new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(inputs.get(o)))); break;
            case WIFI: close(); go(new Intent(Settings.ACTION_WIFI_SETTINGS)); break;
            case APPS: close(); go(new Intent(this, MainActivity.class).putExtra("go", "abertos")); break;
            case TUNE: close(); original(); break;
            case POWER: if (o == 1) { close(); sleep(); } break;
            case SOON: timer(0); note("Timer cancelado", Icons.TIMER, 2000); break;
            default: if (!learning) close();
        }
    }
    private boolean go(Intent i) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; } catch (RuntimeException e) { note("A TV não tem essa tela", Icons.TUNE, 2500); return false; }
    }
    /** O menu original: a mesma tecla, mandada pela depuração, não passa por aqui e chega à TCL. */
    private void original() {
        final int code = quick();
        new Thread() {
            @Override public void run() {
                Home h = new Home(Overlay.this, 1500);
                try { h.shell("input keyevent " + code); }
                catch (Exception e) { handler.post(new Runnable() { @Override public void run() { go(new Intent(Settings.ACTION_SETTINGS)); } }); }
                h.close();
            }
        }.start();
    }

    // ---- Timer e desligar ----
    private void timer(int minutes) {
        handler.removeCallbacks(warn);
        handler.removeCallbacks(off);
        sleepAt = 0;
        if (minutes == 0) return;
        sleepAt = SystemClock.elapsedRealtime() + minutes * 60_000L;
        handler.postDelayed(warn, minutes * 60_000L - 60_000);
        handler.postDelayed(off, minutes * 60_000L);
    }
    private final Runnable warn = new Runnable() {
        @Override public void run() { only(SOON, "Desliga em 1 minuto. OK cancela", Icons.TIMER); present(12_000); }
    };
    private final Runnable off = new Runnable() { @Override public void run() { sleepAt = 0; sleep(); } };
    private void sleep() {
        if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (!((PowerManager) getSystemService(POWER_SERVICE)).isInteractive()) return;
                new Thread() {      // a TV não aceitou o caminho direto
                    @Override public void run() { Home h = new Home(Overlay.this, 1500); try { h.shell("input keyevent 223"); } catch (Exception ignored) { } h.close(); }
                }.start();
            }
        }, 1500);
    }

    /** Janela transparente só do tamanho do painel. Some por completo quando ele se recolhe. */
    private final class Sheet extends View {
        private final boolean menu;
        private boolean up;
        private long last;
        Sheet(boolean menu) { super(Overlay.this); this.menu = menu; setFocusable(menu); setFocusableInTouchMode(menu); setDefaultFocusHighlightEnabled(false); }

        void show() {
            if (!up) {
                Point s = new Point();
                windows.getDefaultDisplay().getRealSize(s);
                brush.k = s.x / 1600f;
                WindowManager.LayoutParams p = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, Math.round((menu ? Pill.H : Slider.H) * brush.k),
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                        | (menu ? 0 : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE), PixelFormat.TRANSLUCENT);
                p.gravity = menu ? Gravity.BOTTOM : Gravity.TOP;
                p.setTitle(menu ? "TCL Glass menu" : "TCL Glass volume");
                windows.addView(this, p);
                up = true;
                if (menu) requestFocus();
            }
            wake();
        }
        void drop() { if (up) { up = false; last = 0; windows.removeViewImmediate(this); } }
        void wake() { if (up) postInvalidateOnAnimation(); }

        @Override protected void onDraw(Canvas c) {
            long now = SystemClock.uptimeMillis();
            float dt = last == 0 ? 1 / 60f : Math.min(50, now - last) / 1000f;
            brush.on(c);
            boolean busy, gone;
            if (menu) { pill.step(dt, brush); pill.draw(brush); busy = pill.busy(); gone = pill.gone(); }
            else { slider.step(dt); slider.draw(brush); busy = slider.busy(); gone = slider.gone(); }
            last = busy ? now : 0;
            if (gone) handler.post(new Runnable() { @Override public void run() { if (menu ? pill.gone() : slider.gone()) drop(); } });
            else if (busy) postInvalidateOnAnimation();
        }

        @Override public boolean onKeyDown(int code, KeyEvent e) {
            if (!pill.isOpen()) return super.onKeyDown(code, e);
            handler.removeCallbacks(idle);
            handler.postDelayed(idle, learning ? 15_000 : 9000);
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT: pill.move(-1); break;
                case KeyEvent.KEYCODE_DPAD_RIGHT: pill.move(1); break;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: if (e.getRepeatCount() == 0) pill.ok(); break;
                case KeyEvent.KEYCODE_BACK: if (e.getRepeatCount() == 0 && !pill.back()) { learning = false; close(); } break;
                case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: break;
                default: return super.onKeyDown(code, e);
            }
            wake();
            return true;
        }
        @Override public boolean onKeyUp(int code, KeyEvent e) { return code == KeyEvent.KEYCODE_BACK || super.onKeyUp(code, e); }
    }

    /** O Canvas da TV fazendo o papel de Ink. */
    private static final class Brush implements Ink {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG), flat = new Paint();
        private final RectF box = new RectF();
        private final Path path = new Path();
        private final Map<Integer, Typeface> weights = new HashMap<>();
        private final Context ctx;
        private Canvas c;
        float k = 1;
        Brush(Context c) { ctx = c; p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); flat.setColor(Color.WHITE); }
        void on(Canvas c) { this.c = c; c.scale(k, k); }

        private void paint(float y, float h, int a, int b) {
            if (a == b) { p.setShader(null); p.setColor(a); }
            else { p.setColor(Color.BLACK); p.setShader(new LinearGradient(0, y, 0, y + h, a, b, Shader.TileMode.CLAMP)); }
        }
        @Override public void mesh(float[] xy, int[] color, short[] index, int points, int indices) {
            c.drawVertices(Canvas.VertexMode.TRIANGLES, points * 2, xy, 0, null, 0, color, 0, index, 0, indices, flat);
        }
        @Override public void round(float x, float y, float w, float h, float r, int top, int bottom) {
            if (w <= 0 || h <= 0) return;
            p.setStyle(Paint.Style.FILL);
            paint(y, h, top, bottom);
            box.set(x, y, x + w, y + h);
            c.drawRoundRect(box, r, r, p);
        }
        @Override public void ring(float x, float y, float w, float h, float r, float stroke, int top, int bottom) {
            if (w <= 0 || h <= 0) return;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(stroke);
            paint(y, h, top, bottom);
            box.set(x, y, x + w, y + h);
            c.drawRoundRect(box, r, r, p);
        }
        @Override public void ball(float x, float y, float r, float cx, float cy, int inner, int outer) {
            if (r < .5f) return;
            p.setStyle(Paint.Style.FILL);
            p.setColor(Color.BLACK);
            p.setShader(new RadialGradient(cx, cy, r, inner, outer, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, p);
        }
        private void letter(float size, int weight) {
            Typeface t = weights.get(weight);
            if (t == null) weights.put(weight, t = new Typeface.Builder(ctx.getAssets(), "Funnel.ttf").setFontVariationSettings("'wght' " + weight).build());
            p.setTypeface(t);
            p.setTextSize(Math.max(1, size));
        }
        @Override public void text(String s, float x, float y, float size, int weight, int color) {
            letter(size, weight);
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setColor(color);
            c.drawText(s, x, y, p);
        }
        @Override public float measure(String s, float size, int weight) { letter(size, weight); return p.measureText(s); }
        @Override public void lines(float[][] strokes, float x, float y, float scale, float width, int color) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(width);
            p.setShader(null);
            p.setColor(color);
            path.rewind();
            for (float[] q : strokes) {
                path.moveTo(x + q[0] * scale, y + q[1] * scale);
                for (int i = 2; i < q.length; i += 2) path.lineTo(x + q[i] * scale, y + q[i + 1] * scale);
            }
            c.drawPath(path, p);
        }
    }
}
