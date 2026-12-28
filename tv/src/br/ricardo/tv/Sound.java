package br.ricardo.tv;

import android.app.*;
import android.content.*;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.DynamicsProcessing.*;
import android.media.audiofx.Equalizer;
import android.os.Build;
import android.os.IBinder;

/**
 * Motor de som: equalizador de 10 faixas, compressor de 3 faixas e limitador, presos à saída geral da TV.
 * Fica num serviço para continuar valendo com outro app aberto.
 */
public final class Sound extends Service {
    static final String[] NAMES = {"Som original", "Vozes claras", "Cinema", "Noite", "Música", "Jogos", "Infantil", "Meu som"};
    static final String[] ABOUT = {"", "diálogos à frente", "graves e impacto", "menos sustos", "equilíbrio", "passos e detalhes", "volume protegido", "você ajusta"};
    private static final float[] CUT = {80, 160, 315, 630, 1250, 2500, 4000, 6300, 10000, 20000};
    private static final float[][] EQ = {null,
            {-8, -5, -2, 0, 2, 5, 5, 3, 1, 0},
            {3, 3, 1, 0, 0, 1, 2, 2, 2, 2},
            {-9, -5, -1, 0, 1, 3, 3, 1, -1, -2},
            {2, 2, 0, -1, 0, 1, 1, 2, 2, 2},
            {1, 0, -1, 0, 1, 3, 4, 4, 3, 2},
            {-3, -2, 0, 0, 1, 1, 0, -2, -3, -4}};
    /** Compressor por faixa (graves, vozes, agudos): limiar dB, proporção, ganho depois dB. */
    private static final float[][] MBC = {null,
            {-30, 2.5f, -2, -34, 3, 5, -30, 2, 1},
            {-20, 1.4f, 1, -24, 1.5f, 2, -22, 1.4f, 1},
            {-40, 5, 3, -40, 5, 9, -40, 5, 5},
            {-18, 1.3f, 0, -18, 1.2f, 0, -18, 1.2f, 0},
            {-24, 1.8f, 0, -28, 2, 3, -28, 2, 3},
            {-32, 4, 0, -32, 3, 3, -32, 4, 0}};
    /** O que aconteceu na última tentativa, para mostrar sem enfeite. */
    static volatile String status = "";
    private DynamicsProcessing dyn;
    private Equalizer eq;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("tela", MODE_PRIVATE); }

    static void apply(Context c) {
        Intent i = new Intent(c, Sound.class);
        if (prefs(c).getInt("sound_mode", 0) == 0) { c.stopService(i); status = "som original"; }
        else c.startForegroundService(i);
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel("som", "Modo de som", NotificationManager.IMPORTANCE_MIN));
        if (i != null && i.hasExtra("mode")) prefs(this).edit().putInt("sound_mode", i.getIntExtra("mode", 0)).commit();      // veio do menu rápido
        int mode = Math.max(0, Math.min(NAMES.length - 1, prefs(this).getInt("sound_mode", 0)));
        startForeground(1, new Notification.Builder(this, "som").setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
                .setContentTitle("Modo de som: " + NAMES[mode]).build());
        release();
        if (mode == 0) { stopSelf(); return START_NOT_STICKY; }
        float[] gains, comp;
        if (mode == NAMES.length - 1) {
            SharedPreferences p = prefs(this);
            float v = p.getInt("s_voz", 5) - 5, g = p.getInt("s_grave", 5) - 5, a = p.getInt("s_agudo", 5) - 5, n = p.getInt("s_nivel", 0);
            gains = new float[]{g * 1.6f, g * 1.4f, g * .7f, 0, v * .6f, v * 1.2f, v * 1.2f + a * .4f, a, a * 1.4f, a * 1.4f};
            float ratio = 1 + n * .4f, limit = -18 - n * 2.2f;
            comp = new float[]{limit, ratio, n * .4f, limit, ratio, n * .9f, limit, ratio, n * .5f};
        } else { gains = EQ[mode]; comp = MBC[mode]; }
        boolean soft = mode == 3 || mode == 6;
        try {
            if (Build.VERSION.SDK_INT < 28) throw new UnsupportedOperationException();
            dynamics(gains, comp, soft ? -9 : -1);
            status = "motor completo ativo";
        } catch (Throwable e) {
            release();
            try {
                simple(gains);
                status = "a TV só aceitou o equalizador simples";
            } catch (Throwable e2) {
                release();
                status = "esta TV não deixou mudar o som geral (" + e2.getMessage() + ")";
            }
        }
        return START_STICKY;
    }

    private void dynamics(float[] gains, float[] comp, float ceiling) {
        float top = 0;
        for (float g : gains) top = Math.max(top, g);
        Eq pre = new Eq(true, true, CUT.length);
        for (int i = 0; i < CUT.length; i++) pre.setBand(i, new EqBand(true, CUT[i], gains[i]));
        float[] cut = {200, 4000, 20000};
        Mbc mbc = new Mbc(true, true, 3);
        for (int i = 0; i < 3; i++)      // ataque e soltura curtos para vozes, sem "bombear"
            mbc.setBand(i, new MbcBand(true, cut[i], i == 0 ? 12 : 5, i == 0 ? 180 : 110, comp[i * 3 + 1], comp[i * 3], 6, -90, 1, 0, comp[i * 3 + 2]));
        DynamicsProcessing.Config.Builder b = new DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2, true, CUT.length, true, 3, false, 0, true);
        b.setPreferredFrameDuration(10);
        b.setInputGainAllChannelsTo(-top * .6f);      // folga para não distorcer
        b.setPreEqAllChannelsTo(pre);
        b.setMbcAllChannelsTo(mbc);
        b.setLimiterAllChannelsTo(new Limiter(true, true, 0, 1, 60, 10, ceiling, 0));
        dyn = new DynamicsProcessing(100, 0, b.build());
        if (dyn.setEnabled(true) != 0 || !dyn.getEnabled()) throw new IllegalStateException("efeito recusado");
    }

    private void simple(float[] gains) {
        eq = new Equalizer(100, 0);
        short[] range = eq.getBandLevelRange();
        for (short b = 0; b < eq.getNumberOfBands(); b++) {
            float hz = eq.getCenterFreq(b) / 1000f;
            int k = 0;
            while (k < CUT.length - 1 && CUT[k] < hz) k++;
            eq.setBandLevel(b, (short) Math.max(range[0], Math.min(range[1], gains[k] * 100)));
        }
        if (eq.setEnabled(true) != 0) throw new IllegalStateException("equalizador recusado");
    }

    private void release() {
        if (dyn != null) dyn.release();
        if (eq != null) eq.release();
        dyn = null;
        eq = null;
    }

    @Override public void onDestroy() { release(); super.onDestroy(); }

    /** Volta o modo escolhido quando a TV liga. */
    public static final class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) return;
            SharedPreferences p = c.getSharedPreferences("tela", Context.MODE_PRIVATE);
            if (!Home.enabled(c, HomeSwitch.GOOGLE) || p.getBoolean("alexa", false) || p.getBoolean("wemo", false)) wake(c, goAsync(), p);
            if (prefs(c).getInt("sound_mode", 0) != 0) apply(c);
        }
        /** Confere a tela inicial (uma atualização pode religar a do Google) e refaz o que a TV esquece ao desligar. */
        private static void wake(final Context c, final PendingResult done, final SharedPreferences p) {
            new Thread() {
                @Override public void run() {
                    Home h = new Home(c, 1500);
                    for (int n = 0; n < 5 && new HomeSwitch(h).heal() != null; n++)      // a depuração demora a subir
                        try { sleep(5000); } catch (InterruptedException e) { break; }
                    if (p.getBoolean("alexa", false)) new Alexa(h).repair();
                    if (p.getBoolean("wemo", false)) Wemo.start(h, Home.VOICE_NAME, Home.version(c));
                    h.close();
                    done.finish();
                }
            }.start();
        }
    }
}
