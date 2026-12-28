package br.ricardo.tv;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.AssetFileDescriptor;
import android.Manifest;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.media.tv.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.speech.*;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

public final class MainActivity extends Activity {
    /** Ordem escolhida pela casa. Casa pelo nome que o próprio app informa. */
    private static final String[][] APPS = {
            {"youtube"}, {"netflix"}, {"hbo max", "max"}, {"disney+", "disney"}, {"apple tv"}, {"echo music"}};
    private static final int CARDS = 0, HOME = 1, TOOLS = 2, VOICE = 7;

    private final List<Tile> apps = new ArrayList<>(), tools = new ArrayList<>();
    private final List<String> shown = new ArrayList<>();
    private Nav nav;
    private GlassView view;
    private Info info = new Info();
    private SharedPreferences prefs;
    private Theme theme;
    private Sfx sfx;
    private Monitor monitor;
    private Setup setup;
    private long loaded;
    private int request;
    private boolean down, held, front;
    private float hz = 60;
    private final Handler handler = new Handler();
    private final ExecutorService pictures = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(final Runnable r) { return new Thread() { @Override public void run() { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND); r.run(); } }; }
    });
    private final ExecutorService words = Executors.newSingleThreadExecutor();
    private final ExecutorService lines = Executors.newSingleThreadExecutor();      // linhas dos painéis, fora da tela
    private final BroadcastReceiver clock = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { view.strip(GlassView.TOP, view.screen.header(info)); load(false); }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Home.active(this)) {
            if (Home.falling(this)) { finish(); startActivity(new Intent(this, Home.Rescue.class)); return; }
            // Aberta pelo instalador ou pela lista de apps: usa a tela inicial que já está aberta, sem criar outra.
            Intent from = getIntent();
            if (!from.hasCategory(Intent.CATEGORY_HOME)) {
                Intent home = Home.intent();
                if (from.getExtras() != null) home.putExtras(from.getExtras());
                finish();
                startActivity(home);
                return;
            }
        }
        prefs = getSharedPreferences("tela", MODE_PRIVATE);
        theme = Theme.of(prefs.getString("theme", "black"));
        fromInstaller(getIntent());
        go = b == null ? getIntent().getStringExtra("go") : null;
        sfx = new Sfx(this);
        sfx.on = prefs.getBoolean("sound", true);
        monitor = new Monitor(this);
        createView();
        if (prefs.getInt("sound_mode", 0) != 0) Sound.apply(this);
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    }

    /** Escolhe a tela: na resolução que a TV usa para apps (ou a pedida), sempre com a maior frequência do painel. */
    private void createView() {
        Display d = getWindowManager().getDefaultDisplay();
        if (prefs.getInt("tuned", 0) < 106)         // o desenho mudou: mede de novo, sem as escolhas da versão lenta
            prefs.edit().putInt("tuned", 106).remove("auto").remove("level").apply();
        int want = prefs.getInt("res", 0) > 0 ? prefs.getInt("res", 0) : prefs.getInt("auto", 0);
        Display.Mode now = d.getMode(), best = now;
        int target = now.getPhysicalWidth();
        if (want > 0) for (Display.Mode m : d.getSupportedModes()) if (m.getPhysicalWidth() == want) target = want;
        for (Display.Mode m : d.getSupportedModes()) {
            if (m.getPhysicalWidth() != target) continue;
            if (best.getPhysicalWidth() != target || m.getRefreshRate() > best.getRefreshRate() + .5f) best = m;
        }
        if (best.getModeId() != now.getModeId()) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.preferredDisplayModeId = best.getModeId();
            getWindow().setAttributes(lp);
        }
        hz = best.getRefreshRate();
        Point size = new Point();
        d.getRealSize(size);
        int width = want > 0 ? want : Math.max(1280, Math.min(3840, Math.max(size.x, size.y)));
        view = new GlassView(this, width, hz, new Runnable() {
            @Override public void run() {
                prefs.edit().putInt("auto", view.renderWidth > 1920 ? 1920 : 1280).putInt("level", view.renderWidth > 1920 ? 0 : 2).apply();
                recreate();
            }
        });
        view.pinned = prefs.getInt("res", 0) > 0;
        view.screen.theme = theme;
        view.level = prefs.getInt("level", 0);
        look();
        view.setSoundEffectsEnabled(false);
        setContentView(view);
    }

    private void look() { view.look(theme, prefs.getBoolean("lite", false)); view.alive(prefs.getBoolean("alive", true)); }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (fromInstaller(i)) loaded = 0;     // onResume vem em seguida e recarrega
        String to = i.getStringExtra("go");
        if (to != null) go = to;
        else if (i.hasCategory(Intent.CATEGORY_HOME)) toApps();      // botão Home
    }

    private void toApps() {
        if (nav == null) return;
        closeAll();
        nav.go(HOME);
        view.focus(flat());
        say();
    }
    @Override public void onBackPressed() {
        if (Home.active(this)) toApps(); else super.onBackPressed();      // a tela inicial não fecha
    }

    /** O instalador do PC pode mandar a chave TMDB e a cidade, para não digitar com o controle. */
    private boolean fromInstaller(Intent i) {
        boolean any = false;
        for (String k : new String[]{"tmdb", "city"}) {
            String v = i == null ? null : i.getStringExtra(k);
            if (v == null || v.trim().isEmpty()) continue;
            prefs.edit().putString(k, v.trim()).apply();
            any = true;
        }
        return any;
    }

    @Override protected void onResume() {
        super.onResume();
        front = true;
        Home.front(this, true);
        view.onResume();
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        registerReceiver(clock, f);
        maybeIntro();
        build();
        load(false);
        if (SystemClock.uptimeMillis() < introUntil) handler.postDelayed(new Runnable() { @Override public void run() { if (front) settle(); } }, 3200);
        else settle();
    }

    /** O que pode esperar a abertura terminar. */
    private void settle() {
        watch();
        if ("abertos".equals(go)) { closeAll(); openApps(); }     // veio do menu rápido
        go = null;
        glass();
        handler.removeCallbacks(quiet);
        handler.postDelayed(quiet, 20_000);
        dream(prefs.getBoolean("dream", true), false);
        if (prefs.getBoolean("wemo", false)) wemo(null);         // confere se o comando local segue de pé
    }

    private String go;
    /** Recém-instalado, o Android interpreta o app aos poucos, o que é lento numa TV. Uma vez por versão, pede para compilar tudo. */
    private void compile() {
        final String now = Home.version(this);
        if (now.equals(prefs.getString("compilado", ""))) return;
        new Thread() {
            @Override public void run() {
                Home h = new Home(MainActivity.this, 1500);
                try { if (h.shell("dumpsys package " + getPackageName() + " | grep status=").contains("status=speed]") || h.shell("cmd package compile -m speed -f " + getPackageName()).contains("Success")) prefs.edit().putString("compilado", now).apply(); } catch (Exception ignored) { }
                h.close();
            }
        }.start();
    }
    /** Parar o app à força desliga o serviço dos painéis; aqui ele volta, se a pessoa não o desligou. */
    private void glass() {
        final boolean want = prefs.getBoolean("glass", true);
        if (Access.in(Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)) == want) return;
        new Thread() {
            @Override public void run() { Home h = new Home(MainActivity.this, 1500); try { Access.set(h, want); } catch (Exception ignored) { } h.close(); }
        }.start();
    }

    @Override public void onWindowFocusChanged(boolean has) { super.onWindowFocusChanged(has); if (view != null) view.still(!has && front); }

    @Override protected void onPause() {
        front = false;
        Home.front(this, false);
        stopSong();
        if (listening) stopListening();
        down = false;
        unregisterReceiver(clock);
        view.onPause();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (sfx != null) unregisterReceiver(screenOff);
        if (sfx != null) sfx.release();      // pode fechar antes de abrir (veja onCreate)
        pictures.shutdownNow();
        lines.shutdownNow();
        words.shutdownNow();
        if (setup != null) setup.close();
        super.onDestroy();
    }

    /** Barra de consumo a cada 2 segundos, só com esta tela na frente. */
    private void watch() {
        final int mine = ++request;
        new Thread("consumo") {
            @Override public void run() {
                if (prefs.getBoolean("adb", false) && !monitor.linked()) monitor.link(1500);
                while (front && mine == request) {
                    if (!view.asleep && prefs.getBoolean("hud", true) && SystemClock.uptimeMillis() > hintUntil) {
                        final Bitmap b = view.screen.hud(monitor.line(view.speed(), view.level, hz, view.renderWidth));
                        view.strip(GlassView.HUD, b);
                    }
                    try { Thread.sleep(2000); } catch (InterruptedException e) { return; }
                }
                if (!front) monitor.close();
            }
        }.start();
    }

    private List<ResolveInfo> launchable() {
        PackageManager pm = getPackageManager();
        Map<String, ResolveInfo> found = new LinkedHashMap<>();
        for (String category : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER})
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category), 0)) {
                String pkg = r.activityInfo.packageName;
                if (!pkg.equals(getPackageName()) && !found.containsKey(pkg)) found.put(pkg, r);
            }
        return new ArrayList<>(found.values());
    }

    private Intent open(ResolveInfo r) {
        return new Intent(Intent.ACTION_MAIN)
                .setClassName(r.activityInfo.packageName, r.activityInfo.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    private void build() {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> all = launchable();
        // voltou de um app e nada mudou: a tela já está pronta
        StringBuilder same = new StringBuilder(theme.id).append(prefs.getInt("sound_mode", 0)).append(home());
        for (ResolveInfo r : all) same.append(r.activityInfo.packageName).append(',');
        TvInputManager inputs = (TvInputManager) getSystemService(Context.TV_INPUT_SERVICE);
        if (inputs != null) for (TvInputInfo in : inputs.getTvInputList()) if (in.getType() == TvInputInfo.TYPE_HDMI) same.append(in.getId()).append(in.loadCustomLabel(this));
        if (nav != null && same.toString().equals(built)) { titles(); return; }
        built = same.toString();
        apps.clear();
        shown.clear();
        // o Echo Music, quando chega depois, entra na tela sozinho uma única vez
        if (!prefs.getBoolean("echo", false))
            for (ResolveInfo r : all)
                if (r.loadLabel(pm).toString().trim().equalsIgnoreCase("Echo Music")) {
                    List<String> now = home();
                    if (!now.contains(r.activityInfo.packageName) && now.size() < 9) { now.add(r.activityInfo.packageName); saveHome(now); }
                    prefs.edit().putBoolean("echo", true).apply();
                }
        for (String pkg : home()) {
            ResolveInfo match = null;
            for (ResolveInfo r : all) if (r.activityInfo.packageName.equals(pkg)) match = r;
            if (match == null) continue;   // app desinstalado: o cartão some
            shown.add(pkg);
            Tile t = new Tile(match.loadLabel(pm).toString(), art(match), null, open(match));
            t.about = "Segure OK para mover ou tirar da tela";
            apps.add(t);
        }

        tools.clear();
        TvInputManager tv = (TvInputManager) getSystemService(Context.TV_INPUT_SERVICE);
        if (tv != null)
            for (TvInputInfo in : tv.getTvInputList()) {
                if (in.getType() != TvInputInfo.TYPE_HDMI || in.getParentId() != null || tools.size() == 4) continue;
                CharSequence custom = in.loadCustomLabel(this);
                Tile t = new Tile(custom == null ? in.loadLabel(this).toString() : custom.toString(), null, "hdmi",
                        new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(in.getId())));
                t.about = "Entrada de vídeo";
                t.led = 0xffffffff;
                tools.add(t);
            }
        String[] names = {"Claude", "Som", "Modo", "Recentes", "Abertos", "Todos", "Ajustes", "Desligar"};
        String[] about = {"Pergunte falando no controle", Sound.NAMES[prefs.getInt("sound_mode", 0)], theme.label,
                "Voltar a um app de onde você parou", "Ver e fechar os apps abertos", all.size() + " apps nesta TV", "Rede, imagem, chave TMDB e mais", "Apagar a tela ou desligar de verdade"};
        int[] led = {0xffff7a45, 0xff35b8ff, 0xffb48cff, 0xffffb21a, 0xffff6f91, 0xff3ad08a, 0xffffc531, 0xffff3b30};
        for (int i = 0; i < names.length; i++) {
            Tile t = new Tile(names[i], null, names[i].toLowerCase(Locale.ROOT), null);
            t.about = about[i];
            t.led = led[i];
            tools.add(t);
        }

        float[] at = new float[(apps.size() + tools.size()) * 4];
        Dock.layout(new float[at.length / 4], apps.size(), at);
        float[] one = new float[apps.size()], two = new float[tools.size()];
        for (int i = 0; i < one.length; i++) one[i] = at[i * 4] + at[i * 4 + 2] / 2;
        for (int i = 0; i < two.length; i++) two[i] = at[(one.length + i) * 4] + at[(one.length + i) * 4 + 2] / 2;
        rowOne = one;
        rowTwo = two;
        navigate();
        view.show(new Scene(view.screen, apps, tools), flat(), nav.col(CARDS));
        titles();
    }
    private final Runnable quiet = new Runnable() { @Override public void run() { if (front) compile(); } };
    private String built = "";               // o que a tela mostra agora, para não refazer à toa
    private float[] rowOne, rowTwo;
    private void navigate() {
        Nav old = nav;
        nav = new Nav(new float[][]{new float[info.titles.size()], rowOne, rowTwo});
        if (old != null) for (int r = 0; r < 3; r++) nav.set(r, old.col(r));
        nav.go(old == null ? HOME : old.row());
    }
    /** Hora, clima, filmes e a palavra; os botões ficam como estão. */
    private void titles() {
        int before = flat();
        navigate();
        if (flat() != before) view.focus(flat());
        if (nav.row() == CARDS) view.slide(nav.col());
        view.strip(GlassView.TOP, view.screen.header(info));
        if (!prefs.getBoolean("hud", true)) view.strip(GlassView.HUD, view.screen.hud(""));
        if (!asked) cards();
        say();
    }

    /** Índice do botão em foco para o desenho; -1 = carrossel. */
    private int flat() { return nav.row() == CARDS ? -1 : nav.row() == HOME ? nav.col() : apps.size() + nav.col(); }

    private Tile focused() { return (nav.row() == HOME ? apps : tools).get(nav.col()); }

    // ---- Painel de vidro ----
    private final ArrayList<Panel> panels = new ArrayList<>();      // o último é o que está na tela
    private volatile long hintUntil;
    private Panel panel() { return panels.isEmpty() ? null : panels.get(panels.size() - 1); }

    /** Mostra uma lista nova por cima da atual (Voltar retorna para a anterior). */
    private void show(Panel p) { panels.add(p); render(p); }

    private void render(Panel p) {
        speak(p.title, p.about, p.more, 6, accent());
        fill(p);
    }
    private void fill(Panel p) {
        p.sel = Math.max(0, Math.min(p.items.size() - 1, p.sel));
        view.sheet(p.items.size(), p.sel, true);
        for (int i = Math.max(0, p.sel - 9); i < Math.min(p.items.size(), p.sel + 10); i++) line(p, i);
    }
    private int accent() { return nav.row() == CARDS ? cardColor(nav.col()) : focused().led; }

    private void pick(int to) {
        Panel p = panel();
        int old = p.sel;
        p.sel = Math.max(0, Math.min(p.items.size() - 1, to));
        if (p.sel == old) return;
        sfx.hover(.3f);
        view.sheet(p.items.size(), p.sel, false);
        int ahead = p.sel + (p.sel > old ? 9 : -9);       // prepara a linha que está para aparecer
        if (ahead >= 0 && ahead < p.items.size()) line(p, ahead);
    }

    private void redraw(Panel.Item it) {
        int i = panel() == null ? -1 : panel().items.indexOf(it);
        if (i >= 0) line(panel(), i);
    }
    private volatile Panel onScreen;
    /** Desenha uma linha em segundo plano (ícones de apps demoram) e entrega se o painel ainda for o mesmo. */
    private void line(final Panel p, final int i) {
        final Panel.Item it = p.items.get(i);
        onScreen = p;
        lines.execute(new Runnable() {
            @Override public void run() {
                if (onScreen != p) return;
                if (it.icon == null && it.app != null) it.icon = art(it.app);
                Bitmap b = view.screen.row(it);
                if (onScreen == p) view.row(i, b);
            }
        });
    }

    private void back() {
        Panel p = panels.remove(panels.size() - 1);
        if (p.closed != null) p.closed.run();
        if (panel() != null) render(panel());
        else { view.closeSheet(); say(); }
    }
    private void closeAll() {
        if (panels.isEmpty()) return;
        while (!panels.isEmpty()) { Panel p = panels.remove(panels.size() - 1); if (p.closed != null) p.closed.run(); }
        view.closeSheet();
        say();
    }

    private boolean panelKey(int code, KeyEvent e) {
        Panel p = panel();
        Panel.Item it = p.items.isEmpty() ? null : p.items.get(p.sel);
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: pick(p.sel - 1); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: pick(p.sel + 1); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (it != null && it.level >= 0) {
                    int v = Math.max(0, Math.min(10, it.level + (code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1)));
                    if (v != it.level) { it.level = v; redraw(it); sfx.hover(v / 5f - 1); it.changed.to(v); }
                } else if (code == KeyEvent.KEYCODE_DPAD_LEFT && e.getRepeatCount() == 0) back();
                return true;
            case KeyEvent.KEYCODE_BACK: if (e.getRepeatCount() == 0) back(); return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (e.getRepeatCount() > 0 || it == null || it.action == null) return true;
                sfx.select(.3f);
                view.press();
                if (!it.stay) closeAll();
                it.action.run();
                return true;
            default: return code == KeyEvent.KEYCODE_MENU;
        }
    }

    /** Aviso curto na linha de baixo, no lugar do balão do Android. */
    private void hint(String text) {
        hintUntil = SystemClock.uptimeMillis() + 5000;
        view.strip(GlassView.HUD, view.screen.hud("Aviso\n" + text));
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (SystemClock.uptimeMillis() >= hintUntil && !prefs.getBoolean("hud", true)) view.strip(GlassView.HUD, view.screen.hud(""));
            }
        }, 5100);
    }

    // ---- Carrossel ----
    private Bitmap[] cards;
    private boolean asked;

    private int[] tint = new int[0];         // cor de cada cartão, tirada da imagem

    /** A palavra grande sempre diz onde você está. */
    private void say() {
        if (panel() != null || listening) return;
        if (nav.row() != CARDS) {
            Tile t = focused();
            speak(t.label, t.about, "", 3, t.led);
            return;
        }
        Info.Title t = info.titles.get(nav.col());
        speak(t.name, t.meta, t.overview, 3, cardColor(nav.col()));
    }
    private final java.util.concurrent.atomic.AtomicInteger spoken = new java.util.concurrent.atomic.AtomicInteger();
    /** Monta a palavra fora da tela. Navegando rápido, só a última é desenhada. */
    private void speak(final String name, final String about, final String more, final int most, final int color) {
        final int mine = spoken.incrementAndGet();
        words.execute(new Runnable() {
            @Override public void run() {
                if (spoken.get() != mine) return;
                Screen.Word w = view.screen.word(name, about, more, most);
                if (spoken.get() == mine) view.word(w, color);
            }
        });
    }
    private int cardColor(int i) { return i < tint.length && tint[i] != 0 ? theme.visible(tint[i]) : theme.dot; }

    private void cards() {
        asked = true;
        final int n = info.titles.size();
        final Bitmap[] mine = cards = new Bitmap[Math.max(1, n)];
        final int[] colors = tint = new int[n];
        if (n == 0) mine[0] = view.screen.blank(info.listProblem == null ? "Buscando filmes e séries" : info.listProblem);
        final String[] names = new String[n];
        for (int i = 0; i < n; i++) names[i] = info.titles.get(i).name;
        view.cards(mine);
        for (int i = 0; i < n; i++) {
            final int at = i;
            final String url = info.titles.get(i).image;
            pictures.execute(new Runnable() {
                @Override public void run() {
                    if (cards != mine) return;
                    Bitmap b = picture(url);
                    if (b != null) colors[at] = Scene.ledOf(b);
                    else b = view.screen.blank(names[at]);
                    view.card(at, b, mine);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (tint == colors && nav.row() == CARDS && nav.col() == at) view.tint(cardColor(at));
                        }
                    });
                }
            });
        }
    }

    /** Baixa uma vez e guarda no espaço temporário da TV (até 60 imagens). */
    private Bitmap picture(String url) {
        File dir = new File(getCacheDir(), "cartoes"), f = new File(dir, url.substring(url.lastIndexOf('/') + 1));
        try {
            if (!f.exists()) {
                dir.mkdirs();
                byte[] b = Info.bytes(url, null);
                File tmp = new File(dir, f.getName() + ".tmp");
                try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(b); }
                tmp.renameTo(f);
                File[] all = dir.listFiles();
                if (all != null && all.length > 60) {
                    Arrays.sort(all, new Comparator<File>() {
                        @Override public int compare(File a, File c) { return Long.compare(a.lastModified(), c.lastModified()); }
                    });
                    for (int i = 0; i < all.length - 60; i++) all[i].delete();
                }
            }
            Bitmap b = BitmapFactory.decodeFile(f.getPath());
            if (b == null || b.getWidth() <= 704) return b;
            Bitmap small = Bitmap.createScaledBitmap(b, 704, Math.max(1, b.getHeight() * 704 / b.getWidth()), true);   // o tamanho do cartão na tela, a partir de um original maior
            b.recycle();
            return small;
        } catch (Exception e) {
            return null;
        }
    }

    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).toLowerCase(Locale.ROOT).replace("+", "plus").replaceAll("[^a-z0-9]", "");
    }

    /** OK num cartão: onde assistir no Brasil (nos apps que você tem) e o trailer. */
    private void openTitle(final Info.Title t) {
        final Panel wait = new Panel(t.name), full = new Panel(t.name);
        wait.about = full.about = t.meta;
        wait.more = full.more = t.overview;
        wait.add("Buscando onde assistir", null);
        show(wait);
        final String key = prefs.getString("tmdb", "");
        new Thread() {
            @Override public void run() {
                List<Panel.Item> elsewhere = new ArrayList<>();
                try {
                    JSONObject o = Info.tmdb(t.type + "/" + t.id + "?append_to_response=watch/providers,videos&include_video_language=pt,en", key);
                    JSONObject br = o.getJSONObject("watch/providers").getJSONObject("results").optJSONObject("BR");
                    JSONArray flat = br == null ? null : br.optJSONArray("flatrate");
                    List<ResolveInfo> all = launchable();
                    Set<String> seen = new HashSet<>();
                    for (int i = 0; flat != null && i < flat.length(); i++) {
                        String name = flat.getJSONObject(i).getString("provider_name"), k = plain(name);
                        ResolveInfo hit = null;
                        for (ResolveInfo r : all) {
                            String l = plain(r.loadLabel(getPackageManager()).toString());
                            if (hit == null && l.length() > 2 && (k.startsWith(l) || l.startsWith(k))) hit = r;
                        }
                        if (hit == null) { elsewhere.add(new Panel.Item(name, null).detail("não instalado")); continue; }
                        if (!seen.add(hit.activityInfo.packageName)) continue;
                        final Intent go = open(hit);
                        full.add(hit.loadLabel(getPackageManager()).toString(), new Runnable() {
                            @Override public void run() { MainActivity.this.start(go); }
                        }).detail("Assistir").icon = art(hit);
                    }
                    JSONArray v = o.getJSONObject("videos").getJSONArray("results");
                    for (int i = 0; i < v.length(); i++) {
                        JSONObject x = v.getJSONObject(i);
                        if (!"YouTube".equals(x.optString("site")) || !"Trailer".equals(x.optString("type"))) continue;
                        link(full, "Ver o trailer", "https://www.youtube.com/watch?v=" + x.getString("key"));
                        break;
                    }
                } catch (Exception ignored) { }
                link(full, "Buscar no YouTube", "https://www.youtube.com/results?search_query=" + Uri.encode(t.name));
                full.items.addAll(elsewhere);
                full.add("Onde assistir: dados do JustWatch", null);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (panel() != wait) return;           // já fechou
                        panels.set(panels.size() - 1, full);
                        fill(full);
                    }
                });
            }
        }.start();
    }
    private void link(Panel p, String label, String url) {
        final Intent go = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        p.add(label, new Runnable() { @Override public void run() { start(go); } });
    }

    /** A arte do app na maior densidade disponível, para não borrar. */
    private Drawable art(ResolveInfo r) {
        PackageManager pm = getPackageManager();
        try {
            ApplicationInfo app = r.activityInfo.applicationInfo;
            int id = r.activityInfo.banner != 0 ? r.activityInfo.banner : app.banner;
            if (id == 0) id = r.getIconResource();
            Drawable d = pm.getResourcesForApplication(app).getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null);
            if (d != null) return d;
        } catch (Exception ignored) { }
        return r.loadIcon(pm);
    }

    /** Pacotes na tela inicial. Na primeira vez, os escolhidos pela casa que estiverem instalados. */
    private List<String> home() {
        String saved = prefs.getString("home", null);
        if (saved != null) return new ArrayList<>(Arrays.asList(saved.split(",")));
        PackageManager pm = getPackageManager();
        List<ResolveInfo> all = launchable();
        List<String> out = new ArrayList<>();
        for (String[] names : APPS) {
            String match = null;
            for (String name : names)
                for (ResolveInfo r : all)
                    if (match == null && r.loadLabel(pm).toString().trim().toLowerCase(Locale.ROOT).equals(name))
                        match = r.activityInfo.packageName;
            for (ResolveInfo r : all)
                if (match == null && r.loadLabel(pm).toString().toLowerCase(Locale.ROOT).startsWith(names[0]))
                    match = r.activityInfo.packageName;
            if (match != null && !out.contains(match)) out.add(match);
        }
        return out;
    }

    private void saveHome(List<String> list) {
        StringBuilder b = new StringBuilder();
        for (String s : list) b.append(b.length() > 0 ? "," : "").append(s);
        prefs.edit().putString("home", b.toString()).apply();
    }

    /** Clima e catálogo: no máximo uma vez por hora, ou quando os ajustes mudam. */
    private void load(boolean force) {
        if (!force && System.currentTimeMillis() - loaded < 3600_000) return;
        loaded = System.currentTimeMillis();
        final String key = prefs.getString("tmdb", ""), city = prefs.getString("city", "");
        final Theme was = theme;
        new Thread() {
            @Override public void run() {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                final Info i = Info.load(key, city, was == Theme.KIDS);
                handler.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (isDestroyed() || was != theme) return;
                        if (i.listProblem != null && !info.titles.isEmpty()) i.titles.addAll(info.titles);   // mantém o que já tinha
                        info = i;
                        if (i.weatherProblem != null || i.listProblem != null && !key.isEmpty()) loaded = System.currentTimeMillis() - 3540_000;   // tenta em 1 minuto
                        asked = false;
                        titles();
                    }
                }, Math.max(0, introUntil - SystemClock.uptimeMillis()));
            }
        }.start();
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (view.wake()) return true;                // o primeiro toque só traz a tela de volta
        boolean volume = code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE;
        if (listening && !volume) { if (e.getRepeatCount() == 0) stopListening(); return true; }
        if (panel() != null && panelKey(code, e)) return true;
        int row = nav.row(), col = nav.col();
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT: nav.move(-1, 0); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: nav.move(1, 0); break;
            case KeyEvent.KEYCODE_DPAD_UP: nav.move(0, -1); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: nav.move(0, 1); break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (e.getRepeatCount() == 0) { down = true; held = false; }
                else if (down && !held && nav.row() == HOME) { held = true; appMenu(nav.col()); }
                return true;
            case KeyEvent.KEYCODE_MENU:
                if (nav.row() == HOME) appMenu(nav.col());
                return true;
            default: return super.onKeyDown(code, e);
        }
        if (nav.row() == row && nav.col() == col) return true;
        sfx.hover(pan());
        if (nav.row() == CARDS && row == CARDS) view.slide(nav.col());
        else view.focus(flat());
        say();
        return true;
    }

    @Override public boolean onKeyUp(int code, KeyEvent e) {
        if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER) return super.onKeyUp(code, e);
        if (down && !held) click();
        down = false;
        return true;
    }

    private float pan() {
        if (nav.row() == CARDS) return .3f;
        return nav.row() == HOME ? (nav.col() + .5f) / apps.size() * 2 - 1 : (nav.col() - 6) / 8f;
    }

    private void click() {
        sfx.select(pan());
        view.press();
        if (nav.row() == CARDS) { openTitle(info.titles.get(nav.col())); return; }
        final Tile t = focused();
        if (t.intent != null) view.flood();
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (t.intent != null) start(t.intent);
                else if (t.label.equals("Claude")) talk();
                else if (t.label.equals("Som")) soundMenu();
                else if (t.label.equals("Modo")) themeMenu();
                else if (t.label.equals("Abertos")) openApps();
                else if (t.label.equals("Recentes")) order(Overlay.RECENTS);
                else if (t.label.equals("Todos")) allApps(false);
                else if (t.label.equals("Desligar")) powerMenu();
                else settings();
            }
        }, t.intent != null ? 300 : 160);
    }

    /** Segurar OK sobre um app: mover, tirar da tela ou ver informações (para limpar o cache). */
    private void appMenu(final int col) {
        down = false;
        final String pkg = shown.get(col);
        Panel p = new Panel(apps.get(col).label);
        p.about = "O que fazer com este app";
        p.add("Mover para a esquerda", new Runnable() { @Override public void run() { swap(col, -1); } });
        p.add("Mover para a direita", new Runnable() { @Override public void run() { swap(col, 1); } });
        p.add("Tirar da tela", new Runnable() {
            @Override public void run() { List<String> l = new ArrayList<>(shown); l.remove(col); saveHome(l); build(); }
        }).detail("continua instalado");
        p.add("Informações do app", new Runnable() {
            @Override public void run() { start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg))); }
        }).detail("limpar cache, desinstalar");
        show(p);
    }
    private void swap(int col, int by) {
        List<String> list = new ArrayList<>(shown);
        int to = Math.max(0, Math.min(list.size() - 1, col + by));
        Collections.swap(list, col, to);
        nav.set(HOME, to);
        saveHome(list);
        build();
    }

    private void start(Intent i) {
        closeAll();
        try {
            startActivity(i);
        } catch (Exception e) {
            view.calm();
            hint("Não consegui abrir");
        }
    }

    private void allApps(final boolean add) {
        Panel p = new Panel(add ? "Adicionar" : "Todos");
        p.about = add ? "Escolha um app para a tela inicial" : "Os apps desta TV";
        for (final ResolveInfo r : launchable()) {
            final String pkg = r.activityInfo.packageName;
            Panel.Item it = p.add(r.loadLabel(getPackageManager()).toString(), new Runnable() {
                @Override public void run() {
                    if (!add) { start(open(r)); return; }
                    List<String> list = new ArrayList<>(shown);
                    if (list.size() >= 9) { hint("Cabem até 9 apps: tire um antes"); return; }
                    if (!list.contains(pkg)) list.add(pkg);
                    saveHome(list);
                    build();
                }
            });
            it.app = r;
            it.checked = add && shown.contains(pkg);
        }
        show(p);
    }

    // ---- Claude ----
    private static final int CLAUDE = 0xffff7a45;
    private SpeechRecognizer ear;
    private boolean listening;
    private String heard = "";

    /** Você fala no controle, a frase cresce na tela e o Claude abre com a pergunta, na sua conta. */
    private void talk() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, VOICE);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { systemVoice(); return; }
        listening = true;
        heard = "";
        spoken.incrementAndGet();
        view.word(view.screen.word("Pode falar", "O Claude está ouvindo", "Aperte qualquer tecla para cancelar"), CLAUDE);
        ear = SpeechRecognizer.createSpeechRecognizer(this);
        ear.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle b) { }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float db) { if (listening) view.pulse(Math.max(0, Math.min(1, db / 10))); }
            @Override public void onBufferReceived(byte[] b) { }
            @Override public void onEndOfSpeech() { if (listening) view.pulse(0); }
            @Override public void onPartialResults(Bundle b) { hear(b); }
            @Override public void onEvent(int t, Bundle b) { }
            @Override public void onResults(Bundle b) {
                if (!listening) return;
                hear(b);
                String said = heard;
                stopListening();
                if (said.isEmpty()) hint("Não ouvi nada. Tente de novo");
                else claude(said);
            }
            @Override public void onError(int code) {
                if (!listening) return;
                stopListening();
                if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) hint("Não ouvi nada. Tente de novo");
                else systemVoice();          // esta TV só libera o microfone pela tela dela
            }
        });
        try {
            ear.startListening(speech().putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true));
        } catch (Exception e) {
            stopListening();
            systemVoice();
        }
    }

    private void hear(Bundle b) {
        List<String> said = b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (!listening || said == null || said.isEmpty() || said.get(0).isEmpty() || said.get(0).equals(heard)) return;
        heard = said.get(0);
        spoken.incrementAndGet();
        view.word(view.screen.word(heard, "", ""), CLAUDE);
    }

    private void stopListening() {
        listening = false;
        if (ear != null) { ear.cancel(); ear.destroy(); ear = null; }
        say();
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] ok) {
        if (code != VOICE) return;
        if (ok.length > 0 && ok[0] == PackageManager.PERMISSION_GRANTED) talk();
        else claude("");
    }

    private Intent speech() {
        return new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName())
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Pergunte ao Claude");
    }
    private void systemVoice() {
        try { startActivityForResult(speech(), VOICE); } catch (Exception e) { claude(""); }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != VOICE || result != RESULT_OK || data == null) return;
        List<String> said = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (said != null && !said.isEmpty()) claude(said.get(0));
    }

    private void claude(String question) {
        Uri page = Uri.parse("https://claude.ai/new" + (question.isEmpty() ? "" : "?q=" + Uri.encode(question)));
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, page).setPackage("com.anthropic.claude"));
        } catch (Exception e) {
            start(new Intent(this, ClaudeActivity.class).setData(page).putExtra("theme", theme.id).putExtra("question", question));
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }
    }

    // ---- Som ----
    private void soundMenu() {
        final Panel p = new Panel("Som");
        p.about = "Como a TV deve soar em todos os apps";
        p.sel = prefs.getInt("sound_mode", 0);
        for (int i = 0; i < Sound.NAMES.length; i++) {
            final int at = i;
            p.add(Sound.NAMES[i], new Runnable() {
                @Override public void run() {
                    prefs.edit().putInt("sound_mode", at).apply();
                    Sound.apply(MainActivity.this);
                    for (int k = 0; k < p.items.size(); k++) { p.items.get(k).checked = k == at; redraw(p.items.get(k)); }
                    for (Tile t : tools) if (t.label.equals("Som")) t.about = Sound.NAMES[at];
                    if (at == Sound.NAMES.length - 1) { mySound(); return; }
                    handler.postDelayed(new Runnable() { @Override public void run() { hint("Som: " + Sound.status); } }, 700);
                }
            }).detail(Sound.ABOUT[i]).checked(i == p.sel).stay();
        }
        show(p);
    }

    private void mySound() {
        Panel p = new Panel("Meu som");
        p.about = "Setas para os lados mudam o nível";
        String[][] all = {{"s_voz", "Vozes"}, {"s_grave", "Graves"}, {"s_agudo", "Agudos"}, {"s_nivel", "Nivelar volume"}};
        for (final String[] one : all) {
            Panel.Item it = p.add(one[1], null);
            it.level = prefs.getInt(one[0], one[0].equals("s_nivel") ? 0 : 5);
            it.changed = new Panel.Changed() {
                @Override public void to(int v) {
                    prefs.edit().putInt(one[0], v).apply();
                    handler.removeCallbacks(retune);
                    handler.postDelayed(retune, 250);
                }
            };
        }
        show(p);
    }
    private final Runnable retune = new Runnable() { @Override public void run() { Sound.apply(MainActivity.this); } };

    // ---- Modos e ajustes ----
    private void themeMenu() {
        final Panel p = new Panel("Modo");
        p.about = "A cor da tela inteira";
        p.sel = theme.ordinal();
        for (final Theme t : Theme.values())
            p.add(t.label, new Runnable() { @Override public void run() { change(t, p); } }).checked(t == theme).stay();
        show(p);
    }

    private void change(Theme t, Panel p) {
        if (t == theme) { back(); return; }
        boolean kids = theme == Theme.KIDS || t == Theme.KIDS;
        theme = view.screen.theme = t;
        prefs.edit().putString("theme", t.id).apply();
        look();
        if (kids) { info.titles.clear(); info.listProblem = null; }
        asked = false;
        build();
        for (int i = 0; i < p.items.size(); i++) p.items.get(i).checked = Theme.values()[i] == t;
        spoken.incrementAndGet();
        view.word(view.screen.word(p.title, p.about, ""), accent());
        for (Panel.Item x : p.items) redraw(x);
        if (kids) load(true);
    }

    private void settings() {
        final boolean lite = prefs.getBoolean("lite", false), sound = prefs.getBoolean("sound", true), hud = prefs.getBoolean("hud", true);
        final int res = prefs.getInt("res", 0);
        Display.Mode m = getWindowManager().getDefaultDisplay().getMode();
        Panel p = new Panel("Ajustes");
        p.about = "Tela em " + m.getPhysicalWidth() + "x" + m.getPhysicalHeight() + " a " + Math.round(m.getRefreshRate()) + " Hz";
        p.add("Configurar pelo celular", new Runnable() { @Override public void run() { phone(); } }).detail("chave e cidade").stay();
        p.add("Adicionar app à tela", new Runnable() { @Override public void run() { allApps(true); } }).stay();
        final boolean mine = !Home.enabled(this, HomeSwitch.GOOGLE);
        p.add(mine ? "Voltar ao Google TV" : "Usar como tela inicial", new Runnable() {
            @Override public void run() { homeAsk(!mine); }
        }).detail(mine ? "desfaz a troca" : "no lugar do Google TV").stay();
        p.add("Desligar o que não uso", new Runnable() { @Override public void run() { extras(); } }).detail("TV mais leve").stay();
        p.add("Alexa", new Runnable() { @Override public void run() { alexa(); } }).detail("ligar a TV por voz").stay();
        p.add("Volume e menu rápido", new Runnable() { @Override public void run() { glassMenu(); } }).detail("em vidro").stay();
        final boolean sea = prefs.getBoolean("dream", true);
        p.add("Descanso de tela", new Runnable() {
            @Override public void run() { prefs.edit().putBoolean("dream", !sea).apply(); dream(!sea, true); }
        }).detail(sea ? "TCL Glass" : "o do Google");
        p.add("Imagem da TV", new Runnable() {
            @Override public void run() { firstOf("android.settings.PICTURE_SETTINGS", "com.android.tv.settings.PICTURE", Settings.ACTION_DISPLAY_SETTINGS); }
        }).detail("filtro, brilho, nitidez");
        p.add("Wi-Fi", new Runnable() { @Override public void run() { start(new Intent(Settings.ACTION_WIFI_SETTINGS)); } });
        p.add("Configurações da TV", new Runnable() { @Override public void run() { start(new Intent(Settings.ACTION_SETTINGS)); } });
        p.add("CPU e GPU na linha de consumo", new Runnable() { @Override public void run() { permit(); } }).detail(monitor.linked() ? "liberadas" : "liberar");
        p.add("Linha de consumo", new Runnable() {
            @Override public void run() { prefs.edit().putBoolean("hud", !hud).apply(); view.strip(GlassView.HUD, view.screen.hud("")); }
        }).detail(hud ? "ligada" : "desligada");
        p.add("Sons da tela", new Runnable() {
            @Override public void run() { prefs.edit().putBoolean("sound", !sound).apply(); sfx.on = !sound; }
        }).detail(sound ? "ligados" : "desligados");
        p.add("Refração do vidro", new Runnable() {
            @Override public void run() { prefs.edit().putBoolean("lite", !lite).apply(); look(); }
        }).detail(lite ? "desligada" : "ligada");
        final boolean alive = prefs.getBoolean("alive", true);
        p.add("Tela viva em repouso", new Runnable() {
            @Override public void run() { prefs.edit().putBoolean("alive", !alive).apply(); look(); }
        }).detail(alive ? "ligada" : "desligada");
        final boolean opening = prefs.getBoolean("intro", true);
        p.add("Abertura ao ligar", new Runnable() {
            @Override public void run() { prefs.edit().putBoolean("intro", !opening).apply(); if (!opening) playIntro(); }
        }).detail(opening ? "ligada" : "desligada");
        p.add("Fluidez", new Runnable() { @Override public void run() { view.setLevel(0); if (prefs.getInt("auto", 0) > 0) { prefs.edit().remove("auto").apply(); recreate(); } } }).detail(view.level < 3 ? view.level == 0 ? "máxima" : "ajustada para 60 fps" : "economia");
        p.add("Resolução", new Runnable() {
            @Override public void run() { prefs.edit().putInt("res", res == 0 ? 1920 : res == 1920 ? 1280 : 0).putInt("level", 0).apply(); recreate(); }
        }).detail(res == 0 ? prefs.getInt("auto", 0) == 1280 ? "automática, em 720p" : "automática" : res * 9 / 16 + "p");
        p.add("Digitar a chave e a cidade", new Runnable() { @Override public void run() { askKey(); } });
        p.add("Sobre", new Runnable() { @Override public void run() { about(); } }).stay();
        show(p);
    }

    /** Descanso de tela da TV inteira: o nosso ou o que ela usava antes. O Google às vezes põe o dele de volta, então confere sempre. */
    private void dream(final boolean want, final boolean tell) {
        if (Rest.ours(this) == want) return;
        final Job job = new Job() { @Override public Object run(Home h) throws Exception { h.shell(want ? Rest.ON : Rest.OFF); return true; } };
        if (tell) ask(job, new Then() { @Override public void on(Object ok) { hint(Boolean.TRUE.equals(ok) ? want ? "Descanso: mar de pontos na TV inteira" : "Voltou o descanso que a TV usava" : "A TV não aceitou. Confira a Depuração USB"); } });
        else new Thread() { @Override public void run() { Home h = new Home(MainActivity.this, 1500); try { job.run(h); } catch (Exception ignored) { } h.close(); } }.start();
    }

    private void glassMenu() {
        final boolean on = prefs.getBoolean("glass", true);
        Panel p = new Panel("Volume");
        p.about = "Pílulas de vidro no volume e no botão de 3 listras. Segurar Início por 3 segundos mostra os recentes";
        String remote = getSharedPreferences("pilula", MODE_MULTI_PROCESS).getString("controle", "comum");
        p.more = "Controle da TV: " + remote + ". Funcionam por cima de qualquer app. Desligados, voltam os painéis da TCL.";
        p.add(on ? "Voltar aos painéis da TCL" : "Usar os painéis de vidro", new Runnable() {
            @Override public void run() {
                ask(new Job() { @Override public Object run(Home h) throws Exception { return Access.set(h, !on); } }, new Then() {
                    @Override public void on(Object ok) {
                        if (Boolean.TRUE.equals(ok)) prefs.edit().putBoolean("glass", !on).apply();
                        hint(!Boolean.TRUE.equals(ok) ? "A TV não aceitou. Confira a Depuração USB" : on ? "Voltaram os painéis da TCL" : "Painéis de vidro ligados");
                    }
                });
            }
        });
        if (on) {
            p.add("Abrir o menu rápido", new Runnable() { @Override public void run() { order(Overlay.OPEN); } });
            final boolean peek = prefs.getBoolean("peek", true);
            p.add("Prévia nos recentes", new Runnable() {
                @Override public void run() { prefs.edit().putBoolean("peek", !peek).commit(); hint(peek ? "Recentes sem miniatura da tela" : "Recentes com miniatura de onde você parou"); }
            }).detail(peek ? "ligada" : "desligada");
            p.add("Ensinar o botão do controle", new Runnable() { @Override public void run() { order(Overlay.LEARN); } }).detail("se ele abrir o da TCL");
        }
        show(p);
    }
    private void order(final int key) {
        sendOrderedBroadcast(new Intent(Overlay.ACTION).setPackage(getPackageName()).putExtra("key", key).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), null, new android.content.BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (getResultCode() != Overlay.MINE && !isDestroyed()) hint("Ligue os painéis de vidro em Ajustes, Volume e menu rápido");
            }
        }, null, 0, null, null);
    }

    private void powerMenu() {
        Panel p = new Panel("Desligar");
        p.about = "Até onde a TV deve dormir";
        p.more = "Desligada totalmente, ela sai da rede: a Alexa e o celular não conseguem ligar. Só o botão do controle ou o da TV.";
        p.add("Desligar totalmente", new Runnable() { @Override public void run() { power("svc power shutdown || reboot -p"); } }).detail("só o controle liga");
        p.add("Apagar a tela", new Runnable() { @Override public void run() { power("input keyevent 223"); } }).detail("Alexa e celular ligam");
        p.add("Reiniciar", new Runnable() { @Override public void run() { power("svc power reboot || reboot"); } }).detail("limpa a memória");
        show(p);
    }
    private void power(final String command) {
        hint("Desligando");
        ask(new Job() { @Override public Object run(Home h) throws Exception { h.shell(command); return true; } }, new Then() {
            // ao desligar, a conexão cai antes da resposta: só reclama se a tela continuar aqui
            @Override public void on(Object ok) {
                handler.postDelayed(new Runnable() { @Override public void run() { if (front) hint("A TV não aceitou. Confira a Depuração USB"); } }, 12_000);
            }
        });
    }

    // ---- Abertura ----
    /** Uma vez por ligada: quando a TV inicia e quando volta da tela apagada. Abrir e fechar apps não repete. */
    private void maybeIntro() {
        int boot = Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, 0);
        if (!prefs.getBoolean("intro", true) || !slept && prefs.getInt("boot", -1) == boot) return;
        slept = false;
        prefs.edit().putInt("boot", boot).apply();
        playIntro();
    }
    private void playIntro() {
        stopSong();
        if (prefs.getBoolean("sound", true))
            try (AssetFileDescriptor f = getAssets().openFd("abertura.ogg")) {
                song = new android.media.MediaPlayer();
                song.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
                song.setDataSource(f.getFileDescriptor(), f.getStartOffset(), f.getLength());
                song.setVolume(.8f, .8f);
                song.prepare();                      // só toca quando o primeiro quadro aparecer
            } catch (Exception e) { stopSong(); }    // sem som, a abertura toca do mesmo jeito
        final android.media.MediaPlayer mine = song;
        introUntil = SystemClock.uptimeMillis() + 3200;
        view.intro(new Runnable() { @Override public void run() { try { if (mine != null) mine.start(); } catch (IllegalStateException e) { } } });
    }
    private long introUntil;                         // até lá, nada pesado na tela
    private android.media.MediaPlayer song;
    private void stopSong() { if (song != null) song.release(); song = null; }
    private boolean slept;
    private final BroadcastReceiver screenOff = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { slept = true; } };

    // ---- Apps abertos ----
    private interface Job { Object run(Home h) throws Exception; }
    private interface Then { void on(Object result); }
    /** Fala com a TV fora da tela e volta com o resultado (null = falhou). */
    private void ask(final Job job, final Then then) {
        new Thread() {
            @Override public void run() {
                Home h = new Home(MainActivity.this, 60_000);
                Object r = null;
                try { r = job.run(h); } catch (Exception ignored) { }
                h.close();
                final Object got = r;
                runOnUiThread(new Runnable() { @Override public void run() { if (!isDestroyed()) then.on(got); } });
            }
        }.start();
    }

    private void openApps() {
        final Map<String, ResolveInfo> can = new LinkedHashMap<>();
        for (ResolveInfo r : launchable()) if (OpenApps.closable(r.activityInfo.packageName)) can.put(r.activityInfo.packageName, r);
        final Panel p = new Panel("Abertos");
        p.about = "Procurando os apps abertos";
        show(p);
        ask(new Job() { @Override public Object run(Home h) throws Exception { return OpenApps.read(h.shell(OpenApps.COMMAND), can.keySet()); } },
                new Then() {
            @Override public void on(Object got) {
                if (panel() != p) return;
                @SuppressWarnings("unchecked") final Map<String, Long> open = (Map<String, Long>) got;
                if (open == null) {
                    p.about = "Não consegui falar com a TV";
                    p.more = "Ligue a Depuração USB nas Opções do desenvolvedor e escolha Permitir quando a TV perguntar.";
                    render(p);
                    return;
                }
                p.about = open.isEmpty() ? "Nenhum app aberto agora" : open.size() == 1 ? "1 app aberto. OK fecha" : open.size() + " apps abertos. OK fecha";
                if (!open.isEmpty()) p.more = "Fechar força a parada do app. Música e downloads dele também param. A memória é aproximada.";
                PackageManager pm = getPackageManager();
                final Map<String, Panel.Item> lines = new LinkedHashMap<>();
                if (open.size() > 1) p.add("Fechar todos", new Runnable() { @Override public void run() { stop(lines); } }).stay();
                for (final String pkg : open.keySet()) {
                    ResolveInfo r = can.get(pkg);
                    final Panel.Item it = p.add(r.loadLabel(pm).toString(), null).detail(Math.max(1, open.get(pkg) / 1024) + " MB").stay();
                    it.app = r;
                    it.action = new Runnable() { @Override public void run() { stop(Collections.singletonMap(pkg, it)); } };
                    lines.put(pkg, it);
                }
                render(p);
            }
        });
    }
    private void stop(Map<String, Panel.Item> which) {
        final Map<String, Panel.Item> todo = new LinkedHashMap<>();
        for (Map.Entry<String, Panel.Item> e : which.entrySet())
            if (!e.getValue().detail.equals("fechado") && !e.getValue().detail.equals("fechando")) {
                todo.put(e.getKey(), e.getValue());
                e.getValue().detail = "fechando";
                redraw(e.getValue());
            }
        if (todo.isEmpty()) return;
        ask(new Job() {
            @Override public Object run(Home h) throws Exception {
                for (String pkg : todo.keySet()) h.shell("am force-stop " + pkg);
                Thread.sleep(400);
                return OpenApps.read(h.shell(OpenApps.COMMAND), todo.keySet());
            }
        }, new Then() {
            @Override public void on(Object got) {
                for (Map.Entry<String, Panel.Item> e : todo.entrySet()) {
                    // alguns apps se abrem de novo sozinhos: melhor dizer do que fingir
                    e.getValue().detail = got == null ? "não deu" : ((Map<?, ?>) got).containsKey(e.getKey()) ? "voltou sozinho" : "fechado";
                    redraw(e.getValue());
                }
            }
        });
    }

    // ---- Alexa ----
    private void alexa() {
        final Panel p = new Panel("Alexa");
        p.about = "Para ela ligar a TV sempre";
        p.more = "A skill é da TCL e fica na nuvem dela. Aqui eu arrumo o lado da TV: deixe Espera em rede e Início rápido ligados "
                + "e faça o reparo. O comando local é um segundo caminho, que não usa a skill.";
        final Panel.Item fix = p.add("Reparar a conexão", null).detail(prefs.getBoolean("alexa", false) ? "ativo" : "fazer agora").stay();
        fix.action = new Runnable() {
            @Override public void run() {
                fix.detail = "aguarde";
                redraw(fix);
                ask(new Job() { @Override public Object run(Home h) { return new Alexa(h).repair(); } }, new Then() {
                    @Override public void on(Object n) {
                        int ok = n == null ? -1 : (Integer) n;
                        if (ok > 0) prefs.edit().putBoolean("alexa", true).apply();
                        fix.detail = ok < 0 ? "sem depuração" : ok == 0 ? "a TV não deixou" : ok == 1 ? "1 app liberado" : "2 apps liberados";
                        redraw(fix);
                    }
                });
            }
        };
        p.add("Espera em rede", new Runnable() { @Override public void run() { start(new Intent(Settings.ACTION_WIFI_SETTINGS)); } }).detail("abrir e ligar");
        p.add("Início rápido", new Runnable() { @Override public void run() { start(new Intent(Settings.ACTION_SETTINGS)); } }).detail("em Sistema ou Energia");
        final Panel.Item local = p.add("Comando local", null).detail(prefs.getBoolean("wemo", false) ? "verificando" : "desligado").stay();
        local.action = new Runnable() {
            @Override public void run() {
                if (local.detail.equals("aguarde")) return;
                boolean on = !prefs.getBoolean("wemo", false);
                prefs.edit().putBoolean("wemo", on).apply();
                local.detail = "aguarde";
                redraw(local);
                wemo(local);
            }
        };
        show(p);
        if (prefs.getBoolean("wemo", false)) wemo(local);
    }
    /** Liga, confere ou encerra o comando local, conforme a escolha guardada. */
    private void wemo(final Panel.Item line) {
        final boolean on = prefs.getBoolean("wemo", false);
        ask(new Job() {
            @Override public Object run(Home h) {
                if (!on) { Wemo.ask("sair"); return "desligado"; }
                if (!Wemo.start(h, Home.VOICE_NAME, Home.version(MainActivity.this))) return "não iniciou";
                String[] s = Wemo.ask("estado");
                if (s == null || s.length < 4) return "ligado";
                if (!s[2].equals("0")) return (s[3].equals("1") ? "ligou às " : "desligou às ") + new java.text.SimpleDateFormat("HH:mm").format(new Date(Long.parseLong(s[2])));
                return s[1].equals("0") ? "esperando a Echo" : "a Echo encontrou";
            }
        }, new Then() {
            @Override public void on(Object r) { if (line != null) { line.detail = r == null ? "não iniciou" : (String) r; redraw(line); } }
        });
    }

    // ---- Tela inicial da TV ----
    private boolean switching;
    private void homeAsk(final boolean on) {
        Panel p = new Panel(on ? "Tela inicial" : "Google TV");
        p.about = on ? "O botão Home passa a abrir esta tela" : "O botão Home volta a abrir a tela do Google";
        if (on) p.more = "Nada é apagado: Ajustes > Voltar ao Google TV desfaz tudo. Param de funcionar os ajustes rápidos da TCL, "
                + "a busca de filmes por voz do Google e talvez a transmissão do celular.";
        p.add("Agora não", new Runnable() { @Override public void run() { back(); } }).stay();
        p.add(on ? "Fazer a troca" : "Voltar ao Google TV", new Runnable() { @Override public void run() { homeSwitch(on); } });
        show(p);
    }
    private void homeSwitch(final boolean on) {
        if (switching) return;
        switching = true;
        hint((on ? "Trocando" : "Voltando ao Google TV") + ". Não desligue a TV. Se ela perguntar, escolha Permitir");
        new Thread() {
            @Override public void run() {
                Home h = new Home(MainActivity.this, 60_000);
                final HomeSwitch s = new HomeSwitch(h);
                final String problem = on ? s.on() : s.back();
                if (problem != null) android.util.Log.w("TclGlass", "troca: " + problem);
                h.close();
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        switching = false;
                        if (problem == null) { finish(); startActivity(Home.intent()); return; }
                        closeAll();
                        if (on && s.nets != null && !s.nets.isEmpty()) { wifiFix(s.nets); return; }
                        Panel p = new Panel("Não deu");          // fica na tela para ler com calma
                        p.about = on ? "A troca não foi feita" : "O Google TV não voltou";
                        p.more = problem;
                        p.add("Entendi", new Runnable() { @Override public void run() { back(); } }).stay();
                        show(p);
                    }
                });
            }
        }.start();
    }

    /** O Wi-Fi foi salvo pelos apps que a troca desliga: resolve aqui e segue com a troca. */
    private void wifiFix(final List<HomeSwitch.Net> nets) {
        HomeSwitch.Net at = null;
        for (HomeSwitch.Net n : nets) if (n.now) at = n;
        final HomeSwitch.Net now = at;
        Panel p = new Panel("Falta o Wi-Fi");
        p.about = now == null ? "Redes antigas impedem a troca" : "A rede em uso impede a troca";
        p.more = now == null ? "A configuração do Google salvou: " + HomeSwitch.names(nets) + ". Você não está usando essas redes. A troca apagaria todas de qualquer jeito."
                : "A configuração do Google salvou a rede " + now.ssid + ". Eu a esqueço e conecto de novo com a senha que você digitar. A senha não fica guardada no app.";
        p.add("Agora não", new Runnable() { @Override public void run() { back(); } }).stay();
        p.add(now == null ? "Esquecer e fazer a troca" : "Digitar a senha do Wi-Fi", new Runnable() {
            @Override public void run() { if (now == null) wifiRun(nets, null, null); else wifiPassword(nets, now.ssid); }
        });
        show(p);
    }
    private void wifiPassword(final List<HomeSwitch.Net> nets, final String ssid) {
        final EditText[] f = new EditText[1];
        form("Senha do Wi-Fi.", new String[]{"Senha da rede " + ssid}, new String[]{""}, "Conectar e trocar", f, new Runnable() {
            @Override public void run() { wifiRun(nets, ssid, f[0].getText().toString()); }
        });
        f[0].setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
    }
    private void wifiRun(final List<HomeSwitch.Net> nets, final String ssid, final String pass) {
        if (pass != null && !pass.isEmpty() && pass.length() < 8) { hint("A senha do Wi-Fi tem pelo menos 8 letras ou números"); return; }
        hint(ssid == null ? "Esquecendo as redes antigas" : "Conectando de novo em " + ssid + ". Leva até 20 segundos");
        ask(new Job() {
            @Override public Object run(Home h) throws Exception {
                HomeSwitch s = new HomeSwitch(h);
                s.nets = nets;
                if (ssid != null && !s.canJoin()) return "Esta TV não deixa o app conectar no Wi-Fi";      // antes de esquecer qualquer coisa
                s.forget();
                return ssid == null || s.join(ssid, pass) ? "" : "A rede não conectou. Confira a senha em Ajustes > Wi-Fi e tente a troca de novo";
            }
        }, new Then() {
            @Override public void on(Object r) {
                if ("".equals(r)) { homeSwitch(true); return; }
                closeAll();
                Panel p = new Panel("Wi-Fi");
                p.about = "A troca não foi feita";
                p.more = r == null ? "Perdi a conexão com a depuração da TV. Tente de novo." : (String) r;
                p.add("Abrir o Wi-Fi", new Runnable() { @Override public void run() { start(new Intent(Settings.ACTION_WIFI_SETTINGS)); } });
                show(p);
            }
        });
    }

    /** Apps que podem dormir sem mexer em imagem, som, HDMI, controle, loja ou Alexa. Cada um é escolha da pessoa. */
    private void extras() {
        Panel p = new Panel("Desligar");
        p.about = "OK desliga ou liga de novo";
        p.more = "Desligar não apaga o app. HDMI, som, microfone, Alexa e loja não estão aqui porque precisam ficar ligados.";
        for (final String[] e : HomeSwitch.EXTRAS) {
            if (!Home.installed(this, e[0])) continue;
            final Panel.Item it = p.add(e[1], null).detail(Home.enabled(this, e[0]) ? "ligado" : "desligado").stay();
            it.action = new Runnable() { @Override public void run() { toggle(e[0], it); } };
        }
        show(p);
    }
    private void toggle(final String pkg, final Panel.Item it) {
        if (it.detail.equals("aguarde")) return;
        final boolean on = !Home.enabled(this, pkg);
        it.detail = "aguarde";
        redraw(it);
        new Thread() {
            @Override public void run() {
                Home h = new Home(MainActivity.this, 60_000);
                final boolean ok = new HomeSwitch(h).extra(pkg, on);
                h.close();
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        it.detail = !ok ? "a TV não deixou" : on ? "ligado" : "desligado";
                        redraw(it);
                    }
                });
            }
        }.start();
    }

    private void firstOf(String... actions) {
        for (String a : actions) {
            Intent i = new Intent(a);
            if (i.resolveActivity(getPackageManager()) != null) { start(i); return; }
        }
        start(new Intent(Settings.ACTION_SETTINGS));
    }

    private void about() {
        Panel p = new Panel("TCL Glass");
        p.about = "Feita para esta casa";
        p.more = "Este produto usa a API do TMDB, mas não é endossado nem certificado pelo TMDB.";
        String[][] all = {{"Filmes e séries", "TMDB"}, {"Onde assistir", "JustWatch"}, {"Clima", "Open-Meteo"},
                {"Letra", "Funnel Display, OFL"}, {"Troca da tela inicial, CPU e GPU", "Free My TV, MIT"},
                {"Comando local da Alexa", "Fauxmo, MIT"}};
        for (String[] a : all) p.add(a[0], null).detail(a[1]);
        show(p);
    }

    private void permit() {
        if (monitor.linked()) return;
        hint("Se a TV perguntar, marque Sempre permitir e escolha Permitir");
        new Thread() {
            @Override public void run() {
                final boolean ok = monitor.link(60_000);
                if (ok) prefs.edit().putBoolean("adb", true).apply();
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        hint(ok ? "Pronto: CPU e GPU vão aparecer na barra"
                                : "Não deu: ligue a Depuração USB nas Opções do desenvolvedor (" + monitor.problem + ")");
                    }
                });
            }
        }.start();
    }

    /** Abre uma página na rede de casa, só enquanto este aviso estiver na tela. */
    private void phone() {
        try {
            if (setup != null) setup.close();
            setup = new Setup(new Setup.Got() {
                @Override public String report() { return monitor.report(); }
                @Override public void values(final Map<String, String> v) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            for (String k : new String[]{"tmdb", "city"})
                                if (v.get(k) != null && !v.get(k).isEmpty()) prefs.edit().putString(k, v.get(k)).apply();
                            hint("Salvo");
                            load(true);
                        }
                    });
                }
            });
            String at = setup.address();
            Panel p = new Panel("No celular");
            p.about = at == null ? "Conecte a TV ao Wi-Fi primeiro" : "Aponte a câmera do celular para o código";
            p.more = "Ou digite o endereço ao lado no navegador. O celular precisa estar no mesmo Wi-Fi da TV.";
            if (at != null) { p.add(at, null); view.strip(GlassView.CODE, view.screen.code(at)); }
            p.add("Terminei", new Runnable() { @Override public void run() { back(); } }).stay();
            p.closed = new Runnable() { @Override public void run() { if (setup != null) setup.close(); setup = null; view.strip(GlassView.CODE, null); } };
            show(p);
        } catch (IOException e) {
            hint("Não consegui abrir a página: " + e.getMessage());
        }
    }

    private void askKey() {
        final EditText[] f = new EditText[2];
        form("Chave e cidade.", new String[]{"Chave de API do TMDB", "Cidade"}, new String[]{prefs.getString("tmdb", ""), prefs.getString("city", "")}, "Salvar", f, new Runnable() {
            @Override public void run() {
                prefs.edit().putString("tmdb", f[0].getText().toString().trim()).putString("city", f[1].getText().toString().trim()).apply();
                load(true);
            }
        });
    }
    private void form(String name, String[] hints, String[] values, String button, EditText[] fields, final Runnable done) {
        final Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar);
        d.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(theme.paper));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final float k = getResources().getDisplayMetrics().widthPixels / 1600f;
        box.setPadding((int) (90 * k), (int) (90 * k), (int) (700 * k), 0);
        Typeface font = Typeface.createFromAsset(getAssets(), "Funnel.ttf");
        TextView title = new TextView(this);
        title.setText(name);
        title.setTypeface(font);
        title.setTextColor(theme.ink);
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 76 * k);
        box.addView(title);
        for (int i = 0; i < hints.length; i++) fields[i] = field(box, font, k, hints[i], values[i]);
        TextView ok = new TextView(this);
        ok.setText(button);
        ok.setTypeface(font);
        ok.setFocusable(true);
        ok.setClickable(true);
        ok.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 28 * k);
        ok.setGravity(Gravity.CENTER);
        ok.setPadding(0, (int) (18 * k), 0, (int) (18 * k));
        glow(ok, k);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                done.run();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams((int) (330 * k), -2);
        lp.topMargin = (int) (34 * k);
        box.addView(ok, lp);
        d.setContentView(box);
        d.show();
    }

    private EditText field(LinearLayout box, Typeface font, float k, String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine();
        e.setTypeface(font);
        e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 28 * k);
        e.setHintTextColor(theme.ink & 0xffffff | 0x80000000);
        glow(e, k);
        int s = (int) (22 * k);
        e.setPadding(s, s, s, s);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = (int) (28 * k);
        box.addView(e, lp);
        return e;
    }

    /** Contorno fino em repouso; com foco, contorno na cor do ponto. */
    private void glow(final TextView v, final float k) {
        v.setTextColor(theme.ink);
        View.OnFocusChangeListener f = new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View x, boolean on) {
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setCornerRadius(26 * k);
                g.setColor(theme.ink & 0xffffff | (on ? 0x1c000000 : 0x0d000000));
                g.setStroke(Math.max(1, (int) ((on ? 3 : 1.4f) * k)), on ? theme.dot : theme.ink & 0xffffff | 0x55000000);
                v.setBackground(g);
            }
        };
        v.setOnFocusChangeListener(f);
        f.onFocusChange(v, false);
    }
}
