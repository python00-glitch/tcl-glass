package br.ricardo.tv;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

/** Liga o roteiro da troca (HomeSwitch) a esta TV e desfaz a troca sozinho se a tela começar a cair. */
final class Home implements HomeSwitch.Tv {
    private final Context ctx;
    private final int wait;
    private Adb adb;
    /** wait: quanto esperar pela permissão na TV. */
    Home(Context c, int waitMs) { ctx = c.getApplicationContext(); wait = waitMs; }

    @Override public String shell(String command) throws Exception {
        if (adb == null) adb = Adb.connect(ctx, wait, null);
        try {
            return adb.shell(command);
        } catch (Exception e) {
            close();            // a próxima tentativa abre outra conexão
            throw e;
        }
    }
    @Override public void ours(boolean on) {
        ctx.getPackageManager().setComponentEnabledSetting(new ComponentName(ctx.getPackageName(), "br.ricardo.tv.Casa"),
                on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP);
    }
    void close() { if (adb != null) adb.close(); adb = null; }

    /** Nome que a Echo mostra; pode ser trocado no app Alexa. */
    static final String VOICE_NAME = "Minha Tela";
    static String version(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; } catch (PackageManager.NameNotFoundException e) { return "?"; }
    }

    static Intent intent() {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }
    /** Esta tela é a inicial da TV agora? Pergunta ao sistema, porque o voltar.bat pode ter mudado. */
    static boolean active(Context c) {
        ResolveInfo r = c.getPackageManager().resolveActivity(intent(), PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo.packageName.equals(c.getPackageName());
    }
    static boolean installed(Context c, String pkg) {
        try { c.getPackageManager().getApplicationInfo(pkg, 0); return true; } catch (PackageManager.NameNotFoundException e) { return false; }
    }
    static boolean enabled(Context c, String pkg) {
        try { return c.getPackageManager().getApplicationInfo(pkg, 0).enabled; } catch (PackageManager.NameNotFoundException e) { return false; }
    }

    // ---- Vigia: se a tela cair 3 vezes em 5 minutos, o Google TV volta ----
    private static boolean counted;
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("vigia", Context.MODE_PRIVATE); }
    static void front(Context c, boolean on) { prefs(c).edit().putBoolean("front", on).commit(); }

    /** No começo do processo: se o anterior morreu com a tela aberta, foi queda (do app ou da placa de vídeo). */
    static boolean falling(Context c) {
        if (counted) return false;
        counted = true;
        SharedPreferences p = prefs(c);
        if (!p.getBoolean("front", false)) return false;
        long now = System.currentTimeMillis();
        StringBuilder keep = new StringBuilder();
        int n = 1;
        for (String s : p.getString("quedas", "").split(","))
            if (!s.isEmpty() && Math.abs(now - Long.parseLong(s)) < 300_000) { keep.append(s).append(','); n++; }
        p.edit().putBoolean("front", false).putString("quedas", n >= 3 ? "" : keep.append(now).toString()).commit();
        return n >= 3;
    }

    /** Tela simples, sem vidro, que só devolve o Google TV. */
    public static final class Rescue extends Activity {
        @Override protected void onCreate(Bundle b) {
            super.onCreate(b);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            final TextView t = new TextView(this);
            t.setText("A tela falhou algumas vezes. Voltando ao Google TV...");
            t.setTextSize(28);
            t.setTextColor(0xffffffff);
            t.setBackgroundColor(0xff000000);
            t.setGravity(Gravity.CENTER);
            t.setPadding(120, 0, 120, 0);
            setContentView(t);
            new Thread() {
                @Override public void run() {
                    Home h = new Home(Rescue.this, 15_000);
                    final String problem = new HomeSwitch(h).back();
                    h.close();
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (problem != null) { t.setText(problem); return; }
                            startActivity(intent());
                            finish();
                        }
                    });
                }
            }.start();
        }
    }
}
