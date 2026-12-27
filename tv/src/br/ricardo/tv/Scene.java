package br.ricardo.tv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import java.util.List;

/** O que a placa de vídeo precisa das duas fileiras: desenhos, medidas e cores dos LEDs. */
final class Scene {
    final int apps;
    final Bitmap[] art;
    final int[] led;
    final float appW;

    Scene(Screen s, List<Tile> appTiles, List<Tile> tools) {
        apps = appTiles.size();
        appW = Dock.appWidth(apps);
        int n = apps + tools.size();
        art = new Bitmap[n];
        led = new int[n];
        for (int i = 0; i < n; i++) {
            Tile t = i < apps ? appTiles.get(i) : tools.get(i - apps);
            art[i] = i < apps ? s.app(t.art, appW, Dock.APPS_H) : s.icon(t.icon, Dock.TOOL_W, Dock.TOOLS_H);
            led[i] = t.led = s.theme.visible(i < apps ? ledOf(t.art) : t.led);
        }
    }

    private static int ledOf(Drawable d) {
        Bitmap b = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, 48, 48);
        d.draw(new Canvas(b));
        int c = ledOf(b);
        b.recycle();
        return c;
    }

    /** A cor dominante de uma imagem. */
    static int ledOf(Bitmap b) {
        Bitmap s = Bitmap.createScaledBitmap(b, 48, 48, true);
        int[] px = new int[48 * 48];
        s.getPixels(px, 0, 48, 0, 0, 48, 48);
        return Led.color(px);
    }
}
