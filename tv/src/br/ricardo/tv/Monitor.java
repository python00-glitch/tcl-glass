package br.ricardo.tv;

import android.app.ActivityManager;
import android.content.Context;
import android.net.TrafficStats;
import android.os.StatFs;
import android.os.SystemClock;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.Locale;

/** Consumo da TV. CPU e GPU totais só aparecem com a depuração permitida: o Android esconde isso dos apps. */
final class Monitor {
    private static final Locale BR = new Locale("pt", "BR");
    private static final String READ = "head -1 /proc/stat; "
            + "for f in /sys/class/misc/mali0/device/utilization /sys/class/misc/mali0/device/utilisation "
            + "/sys/kernel/ged/hal/gpu_utilization /proc/mtk_mali/utilization /proc/mali/utilization "
            + "/sys/kernel/gpu/gpu_busy /sys/module/mali_kbase/parameters/mali_gpu_utilization "
            + "/sys/class/mpgpu/utilization /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage "
            + "/sys/class/devfreq/*mali*/device/utilization /sys/class/devfreq/*gpu*/device/utilization; do "
            + "[ -r $f ] && echo GPU $(head -1 $f) && break; done; "
            + "for z in /sys/class/thermal/thermal_zone*; do echo TEMP $(cat $z/temp) $(cat $z/type); done 2>/dev/null";

    private final Context ctx;
    private volatile Adb adb;
    private long rx, at, idle, total;
    String problem;

    Monitor(Context c) { ctx = c; }

    /** Pede a permissão na TV (com approval) ou reconecta calado. Fora da thread principal. */
    synchronized boolean link(int waitMs) {
        close();
        try {
            adb = Adb.connect(ctx, waitMs, null);
            problem = null;
            return true;
        } catch (Exception e) {
            problem = e.getMessage();
            return false;
        }
    }

    synchronized void close() { if (adb != null) adb.close(); adb = null; }
    boolean linked() { return adb != null; }

    synchronized String shell(String command) {
        if (adb == null) return "";
        try {
            return adb.shell(command);
        } catch (Exception e) {
            close();
            return "";
        }
    }

    private static long number(String file) {
        try (BufferedReader r = new BufferedReader(new FileReader(file))) {
            return Long.parseLong(r.readLine().trim());
        } catch (Exception e) {
            return -1;
        }
    }

    private static String gb(long bytes) { return String.format(BR, "%.1f", bytes / 1073741824.0); }

    synchronized String line(float fps, int level, float hz, int width) {
        StringBuilder out = new StringBuilder();
        String gpu = null, temp = null, cpu = null;
        for (String l : shell(READ).split("\n")) {
            String[] w = l.trim().split("\\s+");
            if (w[0].equals("cpu") && w.length > 5) {
                long t = 0;
                for (int i = 1; i < Math.min(w.length, 9); i++) t += num(w[i]);
                long i = num(w[4]) + num(w[5]);
                if (total > 0 && t > total) cpu = Math.round(100 - 100f * (i - idle) / (t - total)) + "%";
                total = t; idle = i;
            } else if (w[0].equals("GPU") && w.length > 1) {
                String n = w[1].replaceAll("[^0-9].*", "");
                if (!n.isEmpty() && num(n) <= 100) gpu = n + "%";
            } else if (w[0].equals("TEMP") && w.length > 1 && temp == null) {
                long v = num(w[1]);
                if (v > 1000) v /= 1000;
                if (v > 15 && v < 125) temp = v + " °C";
            }
        }
        if (cpu == null) {      // sem a permissão: o quanto os núcleos estão acelerados
            long now = 0, max = 0;
            for (int i = 0; i < Runtime.getRuntime().availableProcessors(); i++) {
                String d = "/sys/devices/system/cpu/cpu" + i + "/cpufreq/";
                long c = number(d + "scaling_cur_freq"), m = number(d + "cpuinfo_max_freq");
                if (c > 0 && m > 0) { now += c; max += m; }
            }
            if (max > 0) cpu = String.format(BR, "%.1f GHz", now / 1e6 / Runtime.getRuntime().availableProcessors());
        }
        add(out, "CPU", cpu);
        add(out, "GPU", gpu);
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        ((ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(m);
        add(out, "RAM", gb(m.totalMem - m.availMem) + " de " + gb(m.totalMem) + " GB");
        try {
            StatFs s = new StatFs(new File("/data").getPath());
            add(out, "Livre", gb(s.getAvailableBytes()) + " GB");
        } catch (Exception ignored) { }
        long bytes = TrafficStats.getTotalRxBytes(), t = SystemClock.elapsedRealtime();
        if (at > 0 && t > at && bytes >= rx) add(out, "Rede", String.format(BR, "%.1f Mb/s", (bytes - rx) * 8 / 1000.0 / (t - at)));
        rx = bytes; at = t;
        add(out, "Temp", temp);
        add(out, "Tela", (fps > 0 ? Math.round(fps) + " fps em " : "") + Math.round(hz) + " Hz, " + width * 9 / 16 + "p"
                + (level == 0 ? "" : " (economia)"));
        return out.toString();
    }

    private static void add(StringBuilder b, String name, String v) {
        if (v != null) b.append(b.length() > 0 ? "\t" : "").append(name).append('\n').append(v);
    }
    private static long num(String s) { try { return Long.parseLong(s); } catch (Exception e) { return 0; } }

    /** Ficha da TV para ajustar a próxima versão: modelo, telas, placa, som e nomes dos ajustes de imagem. */
    String report() {
        if (!linked()) return "Permita a depuração em Ajustes > Liberar CPU e GPU para ver a ficha completa.";
        return shell("getprop ro.product.model; getprop ro.board.platform; getprop ro.build.version.release; wm size; wm density; "
                + "echo; echo MODOS; dumpsys display | grep -iE 'mSupportedModes|supportedModes|mActiveMode|fps=' | head -20; "
                + "echo; echo PLACA; dumpsys SurfaceFlinger | grep -i 'GLES' | head -3; "
                + "echo; echo EFEITOS DE SOM; dumpsys media.audio_flinger | grep -iE 'effect|session' | head -40; "
                + "echo; echo AJUSTES; for n in system secure global; do echo \"[$n]\"; settings list $n | "
                + "grep -iE 'picture|backlight|sharp|contrast|satur|color|hdr|memc|motion|sound|audio|dolby|eq_|refresh|vrr'; done; echo; echo ALEXA; " + Alexa.REPORT);
    }
}
