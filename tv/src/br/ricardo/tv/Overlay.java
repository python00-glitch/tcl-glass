package br.ricardo.tv;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityManager;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.media.tv.*;
import android.net.ConnectivityManager;
import android.os.*;
import android.provider.Settings;
import android.util.Log;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Volume e menu rápido por cima de qualquer app. Recebe a tecla do controle antes do app; do celular, a ordem chega por
 * uma mensagem que só a depuração autorizada pode mandar. Roda em processo separado para nunca atrasar o controle.
 */
public final class Overlay extends AccessibilityService {
    static final String ACTION = "br.ricardo.tv.PILULA", INSIDE = "br.ricardo.tv.permission.PAINEIS";
    static final int OPEN = 0, PING = -1, LEARN = -2, RECENTS = -3, HOME_DOWN = -4, HOME_UP = -5, MINE = 7;
    private static final int SOUND = 1, TIMER = 2, HDMI = 3, WIFI = 4, APPS = 5, TUNE = 6, POWER = 7, NOTE = 8, SOON = 9, RECENT = 10, IMAGE = 11;
    private static final long HOLD = 3000, HINT = 500;      // segurar Início
    private static final int[] MINUTES = {0, 15, 30, 60, 90, 120};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager windows;
    private AudioManager audio;
    private SharedPreferences own;
    private Brush brush;
    private Sheet slideSheet, pillSheet, recentSheet;
    private final Recents recents = new Recents();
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
        Point size = new Point();
        windows.getDefaultDisplay().getRealSize(size);
        brush.k = size.x / 1600f;
        new Thread() { @Override public void run() { Slider.prepare(brush); } }.start();
        slideSheet = new Sheet(SLIDE);
        pillSheet = new Sheet(MENU);
        recentSheet = new Sheet(RECENT_ROW);
        registerReceiver(orders, new IntentFilter(ACTION), "android.permission.DUMP", handler);     // só a depuração tem essa permissão
        registerReceiver(orders, new IntentFilter(ACTION), INSIDE, handler);                         // e só este app tem esta
        IntentFilter f = new IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(system, f);
        remote = new Remote(this, direct);
        remote.start(taken());
        Log.i("TclGlass", "painéis de vidro prontos, botão " + quick());
    }
    /** Só chega a troca de janela, com o nome do app: é como sei de quem é a miniatura. */
    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (own == null || e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || e.getPackageName() == null) return;
        String pkg = e.getPackageName().toString();
        if (pkg.contains("inputmethod")) return;                                                      // o teclado abre por cima do app
        if (pkg.equals(getPackageName()) && !String.valueOf(e.getClassName()).startsWith(getPackageName())) return;      // nossos painéis também
        if (!pkg.equals(front)) { handler.removeCallbacks(warmUp); handler.postDelayed(warmUp, 2500); }
        front = pkg;
        teach();
    }
    @Override public void onInterrupt() { }
    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        tint.shutdown();
        work.shutdown();
        if (remote != null) remote.stop();
        if (own != null) { unregisterReceiver(orders); unregisterReceiver(system); slideSheet.drop(); pillSheet.drop(); recentSheet.drop(); }
        super.onDestroy();
    }

    // ---- Controle da TV, antes da TCL ----
    private static final int UP = 115, DOWN = 114, MUTE = 113, MENU_KEY = 139;      // códigos do próprio controle
    private Remote remote;
    private int held;
    private int scan() { return own.getInt("scan", MENU_KEY); }
    private String taken() { return scan() + (passing || audio.isVolumeFixed() ? "" : " " + UP + " " + DOWN + " " + MUTE); }
    private static int android(int scan) { return scan == UP ? KeyEvent.KEYCODE_VOLUME_UP : scan == DOWN ? KeyEvent.KEYCODE_VOLUME_DOWN : KeyEvent.KEYCODE_VOLUME_MUTE; }
    private final Remote.Keys direct = new Remote.Keys() {
        @Override public void key(final int code, final boolean down) {
            handler.post(new Runnable() {
                @Override public void run() {
                    try {
                        if (code == scan()) { if (down) toggle(); return; }
                        held = down ? code : 0;
                        handler.removeCallbacks(again);
                        if (!down) return;
                        volume(android(code), false);
                        if (code != MUTE) handler.postDelayed(again, 400);
                    } catch (Throwable t) { Log.w("TclGlass", "controle", t); }
                }
            });
        }
        @Override public void learned(final int code) {
            handler.post(new Runnable() {
                @Override public void run() {
                    learning = false;
                    own.edit().putInt("scan", code).apply();
                    remote.take(taken());
                    Log.i("TclGlass", "botão do menu rápido: " + code);
                    note("Pronto, aprendi esse botão", Icons.TUNE, 2200);
                }
            });
        }
        @Override public void state(final String s) {
            handler.post(new Runnable() { @Override public void run() { own.edit().putString("controle", s).commit(); remote.take(taken()); teach(); } });
        }
    };
    /** Botão segurado: o volume continua andando. */
    private final Runnable again = new Runnable() {
        @Override public void run() { if (held != UP && held != DOWN || !remote.on()) return; volume(android(held), false); handler.postDelayed(this, 80); }
    };
    /** Cada controle usa um código no botão de 3 listras. Na primeira vez, com a tela inicial aberta, pede para apertar. */
    private void teach() {
        if (own.contains("scan") || own.getInt("aulas", 0) >= 3 || !remote.on() || !getPackageName().equals(front)) return;
        handler.removeCallbacks(lesson);
        handler.postDelayed(lesson, 6000);
    }
    private final Runnable lesson = new Runnable() {
        @Override public void run() {
            if (own.contains("scan") || !remote.on() || !getPackageName().equals(front) || pill.isOpen() || recents.isOpen()) return;
            own.edit().putInt("aulas", own.getInt("aulas", 0) + 1).apply();
            learn();
        }
    };

    private int quick() { return own.getInt("botao", KeyEvent.KEYCODE_MENU); }
    private long toggled;
    private final BroadcastReceiver orders = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int k = i.getIntExtra("key", PING);
            boolean ok = true;
            long now = SystemClock.uptimeMillis();
            if ((k == OPEN || k == RECENTS) && now - toggled < 350) return;
            if (k == OPEN || k == RECENTS) toggled = now;
            try {
                if (k == OPEN) toggle();
                else if (k == LEARN) learn();
                else if (k == RECENTS) { if (recents.isOpen()) closeRecents(); else { snap(); openRecents(); } }
                else if (k == HOME_DOWN) home(true, 0);
                else if (k == HOME_UP) ok = home(false, 0);
                else if (k > 0) ok = volume(k, true);
            } catch (Throwable e) { ok = false; Log.w("TclGlass", "painel", e); }
            if (isOrderedBroadcast()) setResultCode(k == PING && passing ? MINE + 1 : ok ? MINE : 0);
        }
    };
    private final BroadcastReceiver system = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            learning = false;
            close();
            closeRecents();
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
        if (code == KeyEvent.KEYCODE_HOME && !learning) return home(down, e.getRepeatCount());
        if (code == quick() && !learning) { if (down && e.getRepeatCount() == 0) toggle(); return true; }
        if (sound) {
            if (!down) return mine;
            if (code == KeyEvent.KEYCODE_VOLUME_MUTE && e.getRepeatCount() > 0) return mine;
            return mine = volume(code, false);
        }
        return false;
    }
    // ---- Segurar Início ----
    private boolean homeDown;
    private long homeAt;
    /** O toque curto só vira Início ao soltar; por isso a tecla fica aqui e o Início é pedido de novo ao Android. */
    private boolean home(boolean down, int repeat) {
        if (down) {
            if (repeat > 0) return homeDown;
            homeDown = true;
            handler.removeCallbacks(filling);
            if (!recents.isOpen() && !pill.isOpen()) snap();
            homeAt = SystemClock.uptimeMillis();
            handler.postDelayed(filling, HINT);
            return true;
        }
        if (!homeDown) return false;
        homeDown = false;
        handler.removeCallbacks(filling);
        if (recents.isOpen()) { if (SystemClock.uptimeMillis() - homeAt >= HOLD) return true; }     // soltou depois de abrir
        close();
        closeRecents();
        if (shooting) { leaving = true; handler.postDelayed(leave, 220); }      // espera a miniatura, no máximo um piscar
        else leave.run();
        return true;
    }
    private boolean leaving;
    private final Runnable leave = new Runnable() {
        @Override public void run() { leaving = false; if (!performGlobalAction(GLOBAL_ACTION_HOME)) go(Home.intent()); }
    };

    // ---- Miniatura de onde a pessoa parou ----
    private String front;
    private boolean shooting;
    private void snap() {
        final String pkg = front;
        if (Build.VERSION.SDK_INT < 30 || shooting || pkg == null || pkg.equals(getPackageName()) || !shared().getBoolean("peek", true)) return;
        shooting = true;
        final Runnable taken = new Runnable() {
            @Override public void run() {
                handler.post(new Runnable() {
                    @Override public void run() { shooting = false; if (leaving) { handler.removeCallbacks(leave); leave.run(); } }
                });
            }
        };
        try {
            Shot.take(this, taken, new Shot.Done() { @Override public void on(Bitmap b) { if (b != null) brush.peek(pkg, b.getWidth() > 1 ? b : null); } });
        } catch (RuntimeException e) { shooting = false; Log.w("TclGlass", "prévia", e); }
    }
    private final Runnable filling = new Runnable() {
        @Override public void run() {
            if (!homeDown || recents.isOpen()) return;
            long t = SystemClock.uptimeMillis() - homeAt;
            if (t >= HOLD) { openRecents(); return; }
            if (t < HINT + 40) { close(); load(); }        // confere a lista enquanto a luz fecha
            recents.accent = accent();
            recents.hold((t - HINT) / (float) (HOLD - HINT));
            recentSheet.show();
            handler.postDelayed(this, 16);
        }
    };

    // ---- Recentes ----
    // A lista fica pronta de antemão: refeita uns segundos depois de cada troca de app. Abrir só mostra o que já está
    // aqui e confere por trás.
    private List<Recents.Card> warm;
    private boolean asking;
    private volatile Map<String, ResolveInfo> apps = new HashMap<>();
    private long appsAt;
    private Home line;                    // conexão que fica aberta; só a fila "work" usa
    private final java.util.concurrent.ExecutorService work = java.util.concurrent.Executors.newSingleThreadExecutor();
    private String ask(String command) throws Exception {
        if (line == null) line = new Home(this, 1500);
        try { return line.shell(command); } catch (Exception e) { return line.shell(command); }      // a conexão antiga caiu: abre outra
    }

    private void openRecents() {
        close();
        recents.accent = accent();
        recents.open();
        if (warm != null) {
            // quem está na tela agora vai para a frente, mesmo que a lista ainda não saiba
            List<Recents.Card> now = new ArrayList<>(warm);
            for (int i = 1; i < now.size(); i++) if (now.get(i).pkg.equals(front)) now.add(0, now.remove(i));
            put(now);
        }
        recentSheet.show();
        recentSheet.focus();
        load();
        handler.removeCallbacks(idleRecents);
        handler.postDelayed(idleRecents, 15_000);
    }
    private final Runnable idleRecents = new Runnable() { @Override public void run() { closeRecents(); } };
    private void closeRecents() {
        if (recentSheet == null) return;
        handler.removeCallbacks(idleRecents);
        recents.close();
        recentSheet.wake();
    }
    private Map<String, ResolveInfo> launchable() {
        Map<String, ResolveInfo> out = new HashMap<>();
        for (String c : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER})
            for (ResolveInfo i : getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(c), 0))
                if (!i.activityInfo.packageName.equals(getPackageName()) && !out.containsKey(i.activityInfo.packageName)) out.put(i.activityInfo.packageName, i);
        return out;
    }
    private final Runnable warmUp = new Runnable() { @Override public void run() { if (!recents.isOpen()) load(); } };
    private void load() {
        if (asking) return;
        asking = true;
        final int light = accent();
        work.execute(new Runnable() {
            @Override public void run() {
                List<Recents.Card> cards = null;
                try {
                    if (apps.isEmpty() || SystemClock.elapsedRealtime() - appsAt > 60_000) { apps = launchable(); appsAt = SystemClock.elapsedRealtime(); }
                    String dump = ask(Tasks.FAST);
                    List<Tasks.Task> got = Tasks.read(dump, apps.keySet());
                    boolean dead = false;
                    for (Tasks.Task t : got) dead |= !t.alive;
                    if (got.isEmpty()) got = Tasks.read(ask(Tasks.COMMAND), apps.keySet());                      // TV que não guarda recentes
                    else if (dead) got = Tasks.read(dump + "\n=SAIDAS=\n" + ask(Tasks.EXITS), apps.keySet());      // só pergunta por que fechou se algo fechou
                    cards = new ArrayList<>();
                    for (Tasks.Task t : got) {
                        ResolveInfo app = apps.get(t.pkg);
                        brush.picture(t.pkg, app);
                        String note = Tasks.ago(t) + (!t.alive ? ", " + t.why : (t.memory > 0 ? ", usando " + Tasks.size(t.memory) : "") + (t.empty ? ", abre do início" : "") + (OpenApps.closable(t.pkg) ? ". Para cima, fecha" : ""));
                        Recents.Card c = new Recents.Card(t.id, t.pkg, app.loadLabel(getPackageManager()).toString(), note);
                        if (!t.alive) c.tag = "Fechado";
                        c.mb = t.alive ? t.memory / 1024f : 0;
                        c.face = "cartao:" + t.pkg + ":" + c.tag + ":" + brush.version(t.pkg);      // igual ao de antes: já está desenhado
                        cards.add(c);
                    }
                    Recents.prepare(brush, cards, light);
                } catch (Exception e) { Log.w("TclGlass", "recentes", e); }
                final List<Recents.Card> list = cards;
                handler.post(new Runnable() {
                    @Override public void run() {
                        asking = false;
                        if (list != null) {
                            warm = list;
                            Set<String> keep = new HashSet<>();
                            for (Recents.Card c : list) keep.add(c.face);
                            for (Recents.Card c : recents.cards) keep.add(c.face);
                            brush.keep("cartao:", keep);
                        }
                        if (!recents.isOpen()) return;
                        if (list == null) { if (recents.selected() == null) { closeRecents(); note("Ligue a Depuração USB para ver os recentes", Icons.RECENT, 4000); } }
                        else if (list.isEmpty()) { closeRecents(); note("Nenhum app recente", Icons.RECENT, 2500); }
                        else put(list);
                    }
                });
            }
        });
    }
    private void put(List<Recents.Card> list) {
        if (list.isEmpty()) return;
        ram();
        recents.fill(list, list.size() > 1 && list.get(0).pkg.equals(front) ? 1 : 0);
        recentSheet.wake();
    }
    private void ram() {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(m);
        recents.ram(m.availMem / 1048576f, m.totalMem / 1048576f);
    }
    /** Traz a mesma tarefa de volta, sem abrir o app de novo: é isso que devolve a pessoa ao ponto em que estava. */
    private void resume(final Recents.Card c) {
        recents.press();
        final ResolveInfo app = apps.get(c.pkg);
        final Intent fresh = app == null ? null : new Intent(Intent.ACTION_MAIN).setClassName(c.pkg, app.activityInfo.name);
        try { ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).moveTaskToFront(c.task, 0); }
        catch (RuntimeException e) { Log.w("TclGlass", "tarefa " + c.task, e); if (fresh != null) go(fresh); closeRecents(); return; }
        closeRecents();
        new Thread() {
            @Override public void run() {
                boolean there = true;
                Home h = new Home(Overlay.this, 1500);
                try {
                    Thread.sleep(900);
                    there = h.shell("dumpsys activity activities | grep -E 'mResumedActivity|ResumedActivity:|topResumedActivity'").contains(c.pkg + "/");
                } catch (Exception ignored) { }
                h.close();
                if (!there && fresh != null) handler.post(new Runnable() { @Override public void run() { Log.i("TclGlass", "a tarefa não voltou; abrindo " + c.pkg); go(fresh); } });
            }
        }.start();
    }
    private void end(final Recents.Card c) {
        if (!OpenApps.closable(c.pkg)) return;
        recents.remove(c);
        if (warm != null) { List<Recents.Card> left = new ArrayList<>(warm); for (Iterator<Recents.Card> q = left.iterator(); q.hasNext(); ) if (q.next().pkg.equals(c.pkg)) q.remove(); warm = left; }
        if (recents.selected() == null) closeRecents();
        new Thread() {
            @Override public void run() { Home h = new Home(Overlay.this, 1500); try { h.shell("am force-stop " + c.pkg); Thread.sleep(700); } catch (Exception ignored) { }
                h.close();
                handler.post(new Runnable() { @Override public void run() { if (recents.isOpen()) { ram(); recentSheet.wake(); } } });
            }
        }.start();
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
            handler.postDelayed(new Runnable() { @Override public void run() { passing = false; stuck = 0; remote.take(taken()); } }, 10 * 60_000);
            remote.take(taken());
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
        closeRecents();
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
            if (learning) { learning = false; remote.say("n"); note("Nenhum botão novo foi apertado", Icons.TUNE, 3500); }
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
    private void learn() { learning = true; if (remote.on()) remote.say("l"); only(NOTE, "Aperte agora o botão de 3 listras no controle da TV", Icons.TUNE); present(15_000); }

    private void fill() {
        pill.items.clear();
        inputs.clear();
        pill.items.add(new Pill.Item(SOUND, "Som", Icons.SOUND).options(Arrays.asList(Sound.NAMES), Math.max(0, Math.min(Sound.NAMES.length - 1, shared().getInt("sound_mode", 0)))));
        Pill.Item image = new Pill.Item(IMAGE, "Imagem", Icons.PICTURE);
        if (!modes.isEmpty()) {
            image.options(new ArrayList<>(modes.keySet()), Math.max(0, new ArrayList<>(modes.keySet()).indexOf(mode)));
            image.note = mode == null ? "" : mode;
        }
        pill.items.add(image);
        if (picture != null && picture.works()) refresh(image);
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
        pill.items.add(new Pill.Item(RECENT, "Recentes", Icons.RECENT));
        pill.items.add(new Pill.Item(APPS, "Abertos", Icons.APPS));
        pill.items.add(new Pill.Item(TUNE, "Ajustes da TCL", Icons.TUNE));
        pill.items.add(new Pill.Item(POWER, "Desligar", Icons.POWER).options(Arrays.asList("Cancelar", "Apagar a tela"), 0));
    }
    private boolean online() {
        try { return ((ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).getActiveNetworkInfo() != null; } catch (SecurityException e) { return true; }
    }

    // ---- Imagem da TV ----
    private final LinkedHashMap<String, String> modes = new LinkedHashMap<>();      // nome na tela -> nome da TCL
    private String mode, route = "";
    private Picture picture;
    private final java.util.concurrent.ExecutorService tint = java.util.concurrent.Executors.newSingleThreadExecutor();
    /** O modo pode ter mudado pelo menu da TCL ou por um vídeo em HDR: lê de novo ao abrir. */
    private void refresh(final Pill.Item image) {
        tint.execute(new Runnable() {
            @Override public void run() {
                try {
                    final String now = Picture.family(picture.now(), modes);
                    handler.post(new Runnable() {
                        @Override public void run() {
                            mode = now;
                            image.note = now == null ? "" : now;
                            if (now != null) image.chosen = new ArrayList<>(modes.keySet()).indexOf(now);
                            pillSheet.wake();
                        }
                    });
                } catch (Exception e) { Log.w("TclGlass", "imagem", e); }
            }
        });
    }
    /** Descobre como esta TV troca a imagem, do caminho mais direto ao menos. Nada é mudado aqui. */
    private void explore() {
        note("Vendo os modos de imagem da TV", Icons.PICTURE, 15_000);
        tint.execute(new Runnable() {
            @Override public void run() {
                String how = "", now = null;
                LinkedHashMap<String, String> got = new LinkedHashMap<>();
                Picture p = null;
                try { p = Picture.find(Overlay.this); if (p.works()) { got = Picture.choose(p.names()); now = Picture.family(p.now(), got); how = "direto"; } } catch (Throwable e) { Log.w("TclGlass", "imagem", e); }
                Home h = new Home(Overlay.this, 1500);
                try {
                    if (got.isEmpty()) {
                        String s = h.shell(Picture.command(""));
                        int at = s.indexOf("MODOS ");
                        if (at >= 0) {
                            String[] w = s.substring(at + 6).trim().split("\\s+");
                            got = Picture.choose(Arrays.asList(w).subList(1, w.length));
                            now = Picture.family(w[0], got);
                            how = "depuração";
                        }
                    }
                    if (got.isEmpty()) {
                        for (String l : Picture.labels(h.shell(Picture.ask("__ler__", "foto" + SystemClock.uptimeMillis())))) got.put(l, l);
                        how = "ajustes";
                    }
                } catch (Exception e) { Log.w("TclGlass", "imagem", e); }
                h.close();
                Log.i("TclGlass", "imagem por " + (got.isEmpty() ? "nenhum caminho" : how) + ": " + got);
                final LinkedHashMap<String, String> all = got;
                final String by = how, current = now;
                final Picture direct = how.equals("direto") ? p : null;
                handler.post(new Runnable() {
                    @Override public void run() {
                        if (all.isEmpty()) { close(); panel(); return; }
                        modes.clear();
                        modes.putAll(all);
                        route = by; mode = current; picture = direct;
                        if (!pill.isOpen()) return;
                        fill();
                        pill.enter(IMAGE);
                        present(9000);
                    }
                });
            }
        });
    }
    /** Sem caminho para trocar daqui: abre o painel de imagem da própria TCL. */
    private void panel() {
        new Thread() {
            @Override public void run() {
                boolean ok = false;
                Home h = new Home(Overlay.this, 1500);
                try { ok = !h.shell(Picture.PANEL).toLowerCase(Locale.ROOT).contains("error"); } catch (Exception ignored) { }
                h.close();
                if (!ok) handler.post(new Runnable() { @Override public void run() { go(new Intent(Settings.ACTION_DISPLAY_SETTINGS)); } });
            }
        }.start();
    }
    private void paint(final Pill.Item i, final String label) {
        final String name = modes.get(label), by = route, before = mode;
        i.note = label;
        tint.execute(new Runnable() {
            @Override public void run() {
                boolean ok = false;
                Home h = new Home(Overlay.this, 1500);
                try {
                    if (by.equals("direto")) ok = picture.apply(name);
                    else if (by.equals("depuração")) ok = h.shell(Picture.command(name)).contains("TROCA true");
                    else { h.shell(Picture.ask(name, "foto" + SystemClock.uptimeMillis())); ok = true; }
                } catch (Throwable e) { Log.w("TclGlass", "imagem", e); }
                h.close();
                Log.i("TclGlass", "imagem " + name + " por " + by + ": " + ok);
                final boolean done = ok;
                handler.post(new Runnable() {
                    @Override public void run() {
                        mode = done ? label : before;
                        if (!done) note("A TV não aceitou " + label + " agora", Icons.PICTURE, 3000);
                    }
                });
            }
        });
    }

    private void act(Pill.Item i, int o) {
        switch (i.id) {
            case IMAGE: if (o < 0) explore(); else paint(i, i.options.get(o)); break;
            case SOUND: startForegroundService(new Intent(this, Sound.class).putExtra("mode", o)); break;
            case TIMER:
                timer(MINUTES[o]);
                own.edit().putInt("timer", o).apply();
                i.note = MINUTES[o] == 0 ? "" : MINUTES[o] + " min";
                break;
            case HDMI: close(); go(new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(inputs.get(o)))); break;
            case WIFI: close(); go(new Intent(Settings.ACTION_WIFI_SETTINGS)); break;
            case RECENT: close(); openRecents(); break;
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
        if (remote.on()) { remote.say("p " + scan()); return; }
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

    private static final int SLIDE = 0, MENU = 1, RECENT_ROW = 2;
    /** Janela transparente só do tamanho do painel. Some por completo quando ele se recolhe. */
    private final class Sheet extends View {
        private final int kind;
        private final boolean keys;
        private WindowManager.LayoutParams params;
        private boolean up;
        private long last;
        Sheet(int kind) { super(Overlay.this); this.kind = kind; keys = kind != SLIDE; setFocusable(keys); setFocusableInTouchMode(keys); setDefaultFocusHighlightEnabled(false); }

        void show() {
            if (!up) {
                Point s = new Point();
                windows.getDefaultDisplay().getRealSize(s);
                brush.k = s.x / 1600f;
                WindowManager.LayoutParams p = new WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, Math.round((kind == MENU ? Pill.H : kind == SLIDE ? Slider.H : Recents.H) * brush.k),
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                        | (kind == MENU ? 0 : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE), PixelFormat.TRANSLUCENT);
                p.gravity = keys ? Gravity.BOTTOM : Gravity.TOP;
                p.setTitle(kind == MENU ? "TCL Glass menu" : keys ? "TCL Glass recentes" : "TCL Glass volume");
                params = p;
                windows.addView(this, p);
                up = true;
                if (kind == MENU) requestFocus();
            }
            wake();
        }
        /** Só recebe as setas depois de aberto: segurar Início não pode tirar o foco do vídeo. */
        void focus() {
            if (!up || (params.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == 0) return;
            params.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            windows.updateViewLayout(this, params);
            requestFocus();
        }
        void drop() { if (up) { up = false; last = 0; windows.removeViewImmediate(this); } }
        void wake() { if (up) postInvalidateOnAnimation(); }

        @Override protected void onDraw(Canvas c) {
            long now = SystemClock.uptimeMillis();
            float dt = last == 0 ? 1 / 60f : Math.min(50, now - last) / 1000f;
            brush.on(c);
            boolean busy, gone;
            if (kind == RECENT_ROW) { recents.step(dt); recents.draw(brush); busy = recents.busy(); gone = recents.gone(); }
            else if (kind == MENU) { pill.step(dt, brush); pill.draw(brush); busy = pill.busy(); gone = pill.gone(); }
            else { slider.step(dt); slider.draw(brush); busy = slider.busy(); gone = slider.gone(); }
            last = busy ? now : 0;
            if (gone) handler.post(new Runnable() { @Override public void run() { if (kind == MENU ? pill.gone() : keys ? recents.gone() : slider.gone()) drop(); } });
            else if (busy) postInvalidateOnAnimation();
        }

        private boolean recentKey(int code, KeyEvent e) {
            handler.removeCallbacks(idleRecents);
            handler.postDelayed(idleRecents, 15_000);
            Recents.Card c = recents.selected();
            boolean once = e.getRepeatCount() == 0;
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_LEFT: recents.move(-1); break;
                case KeyEvent.KEYCODE_DPAD_RIGHT: recents.move(1); break;
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: if (once && c != null) resume(c); break;
                case KeyEvent.KEYCODE_DPAD_UP: if (once && c != null) end(c); break;
                case KeyEvent.KEYCODE_BACK: if (once) closeRecents(); break;
                case KeyEvent.KEYCODE_DPAD_DOWN: break;
                default: return super.onKeyDown(code, e);
            }
            wake();
            return true;
        }
        @Override public boolean onKeyDown(int code, KeyEvent e) {
            if (kind == RECENT_ROW) return recents.isOpen() ? recentKey(code, e) : super.onKeyDown(code, e);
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
        Brush(Context c) { this(c, new ConcurrentHashMap<String, Bitmap>()); }
        private Brush(Context c, Map<String, Bitmap> shared) { ctx = c; pictures = shared; p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); flat.setColor(Color.WHITE); }
        void on(Canvas c) { this.c = c; c.scale(k, k); }

        // ---- Capas dos apps ----
        private static final int PW = 438, PH = 246;
        private final Map<String, Bitmap> pictures;                                       // dividido entre a tela e quem prepara
        private final Map<String, BitmapShader> shaders = new HashMap<>();               // só deste pincel
        private final Matrix place = new Matrix();
        /** Guarda a miniatura mais nova de cada app; null apaga. No máximo oito, as mais recentes. */
        private final LinkedHashMap<String, Boolean> peeks = new LinkedHashMap<>();
        synchronized void peek(String pkg, Bitmap b) {
            peeks.remove(pkg);
            if (b == null) { pictures.remove("tela:" + pkg); return; }
            peeks.put(pkg, true);
            pictures.put("tela:" + pkg, b);
            if (peeks.size() > 8) { String old = peeks.keySet().iterator().next(); peeks.remove(old); pictures.remove("tela:" + old); }
        }
        /** Fora da linha da tela: o banner de TV do app ou, sem ele, o ícone no centro. */
        void picture(String pkg, ResolveInfo i) {
            if (i == null || pictures.containsKey(pkg)) return;
            try {
                PackageManager pm = ctx.getPackageManager();
                Drawable d = i.activityInfo.loadBanner(pm);
                boolean wide = d != null && d.getIntrinsicWidth() > 0;
                Drawable small = i.loadIcon(pm);
                Bitmap ib = Bitmap.createBitmap(72, 72, Bitmap.Config.ARGB_8888);
                small.setBounds(0, 0, 72, 72);
                small.draw(new Canvas(ib));
                pictures.put("icone:" + pkg, ib);
                if (!wide) d = i.loadIcon(pm);
                Bitmap b = Bitmap.createBitmap(PW, PH, Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b);
                if (wide) {       // preenche o cartão e corta o que sobrar
                    float z = Math.max(PW / (float) d.getIntrinsicWidth(), PH / (float) d.getIntrinsicHeight());
                    int w = Math.round(d.getIntrinsicWidth() * z), h = Math.round(d.getIntrinsicHeight() * z);
                    d.setBounds((PW - w) / 2, (PH - h) / 2, (PW + w) / 2, (PH + h) / 2);
                } else d.setBounds(PW / 2 - 66, PH / 2 - 66, PW / 2 + 66, PH / 2 + 66);
                d.draw(c);
                b.prepareToDraw();
                pictures.put(pkg, b);
            } catch (Throwable e) { Log.w("TclGlass", "capa de " + pkg, e); }      // fica o nome escrito
        }
        @Override public boolean image(String key, float x, float y, float w, float h, float r, float alpha) {
            Bitmap b = pictures.get(key);
            if (b == null) return false;
            p.setStyle(Paint.Style.FILL);
            p.setFilterBitmap(true);
            box.set(x, y, x + w, y + h);
            if (r <= 0) {
                p.setShader(null);
                p.setColor(Slider.alpha(0, alpha));
                c.drawBitmap(b, null, box, p);
                return true;
            }
            BitmapShader s = shaders.get(key);
            if (s == null || used.get(key) != b) { shaders.put(key, s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)); used.put(key, b); }
            place.setScale(w / b.getWidth(), h / b.getHeight());
            place.postTranslate(x, y);
            s.setLocalMatrix(place);
            p.setColor(Slider.alpha(0, alpha));
            p.setShader(s);
            c.drawRoundRect(box, r, r, p);
            return true;
        }

        private final Map<String, Bitmap> used = new HashMap<>();
        @Override public void prepare(String key, float w, float h, Painter what) {
            if (pictures.containsKey(key)) return;
            try {
                Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)), Bitmap.Config.ARGB_8888);
                Brush own = new Brush(ctx, pictures);      // outro pincel: a tela usa o dela ao mesmo tempo
                own.k = k;
                own.on(new Canvas(b));
                what.paint(own);
                b.prepareToDraw();
                pictures.put(key, b);
            } catch (Throwable e) { Log.w("TclGlass", "preparo de " + key, e); }      // segue desenhando na hora
        }
        void keep(String start, Set<String> only) { for (String q : pictures.keySet()) if (q.startsWith(start) && !only.contains(q)) pictures.remove(q); }
        int version(String pkg) { return System.identityHashCode(pictures.get("tela:" + pkg)); }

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
