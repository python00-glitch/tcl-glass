package br.ricardo.tv;

import android.accessibilityservice.AccessibilityService;
import android.graphics.*;
import android.hardware.HardwareBuffer;
import android.view.Display;
import java.util.concurrent.*;

/** Miniatura da tela no instante de sair do app. Fica só na memória desta TV e some quando ela reinicia. Android 11 ou mais novo. */
final class Shot {
    interface Done { void on(Bitmap small); }       // null = não deu; vazia (1x1) = tela protegida ou preta
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private Shot() { }

    static void take(AccessibilityService s, final Runnable taken, final Done done) {
        s.takeScreenshot(Display.DEFAULT_DISPLAY, WORK, new AccessibilityService.TakeScreenshotCallback() {
            @Override public void onSuccess(AccessibilityService.ScreenshotResult r) {
                taken.run();
                Bitmap out = null;
                HardwareBuffer b = r.getHardwareBuffer();
                try {
                    Bitmap hard = Bitmap.wrapHardwareBuffer(b, r.getColorSpace()), full = hard.copy(Bitmap.Config.ARGB_8888, false);
                    hard.recycle();
                    Bitmap half = Bitmap.createScaledBitmap(full, 960, 540, true);      // em dois passos, para não serrilhar
                    full.recycle();
                    out = Bitmap.createScaledBitmap(half, 438, 246, true);
                    half.recycle();
                    if (dark(out)) out = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
                } catch (Throwable e) { android.util.Log.w("TclGlass", "prévia", e); }
                b.close();
                done.on(out);
            }
            @Override public void onFailure(int code) { taken.run(); done.on(null); }
        });
    }
    /** Netflix e outros protegem o vídeo: a captura vem preta, e aí a capa do app diz mais. */
    private static boolean dark(Bitmap b) {
        int lit = 0, all = 0;
        for (int y = 6; y < b.getHeight(); y += 8) for (int x = 6; x < b.getWidth(); x += 8) {
            int c = b.getPixel(x, y);
            all++;
            if (Math.max(c >> 16 & 255, Math.max(c >> 8 & 255, c & 255)) > 28) lit++;
        }
        return lit * 100 < all * 4;
    }
}
