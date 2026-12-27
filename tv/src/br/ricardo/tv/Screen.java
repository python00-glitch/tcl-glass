package br.ricardo.tv;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import java.text.SimpleDateFormat;
import java.util.*;

/** Desenha textos e ícones na resolução da tela. Medidas em 1600x900. */
final class Screen {
    /** A palavra grande e o lugar do ponto que a termina (em coordenadas da tela). */
    static final class Word { Bitmap bitmap; float x, y, r; }
    static final float WORD_X = 80, WORD_Y = 112, WORD_W = 716, WORD_H = 412;
    private static final Locale BR = new Locale("pt", "BR");

    private final Typeface font;
    private final android.content.res.AssetManager assets;
    private final Map<String, String> icons = new HashMap<>();
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    volatile Theme theme = Theme.BLACK;
    final float k;     // pixels por unidade de desenho

    Screen(Context ctx, int width) {
        assets = ctx.getAssets();
        font = Typeface.createFromAsset(assets, "Funnel.ttf");
        for (String l : Gl.text(ctx, "icons.txt").split("\n"))
            if (l.indexOf(' ') > 0) icons.put(l.substring(0, l.indexOf(' ')), l.substring(l.indexOf(' ') + 1));
        k = width / 1600f;
    }

    private Bitmap sheet(float w, float h) {
        return Bitmap.createBitmap(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)), Bitmap.Config.ARGB_8888);
    }

    /** Só a transparência do texto; a cor entra no desenho. Largura múltipla de 4, como a placa exige. */
    private Bitmap mask(float w, float h) {
        return Bitmap.createBitmap((Math.round(w * k) + 3) / 4 * 4, Math.max(1, Math.round(h * k)), Bitmap.Config.ALPHA_8);
    }

    private Canvas canvas(Bitmap b) {
        Canvas c = new Canvas(b);
        c.scale(k, k);
        return c;
    }

    private final Map<Integer, Typeface> weights = new HashMap<>();
    /** Cada peso da letra é montado uma vez só: refazer a cada texto custava caro na navegação rápida. */
    private Typeface weight(int w) {
        Typeface t = weights.get(w);
        if (t == null) weights.put(w, t = new Typeface.Builder(assets, "Funnel.ttf").setFontVariationSettings("'wght' " + w).build());
        return t == null ? font : t;
    }

    private void set(int weight, float size, float alpha) {
        p.setTypeface(weight(weight));
        p.setTextSize(size);
        p.setLetterSpacing(size > 50 ? -.032f : 0);
        p.setTextAlign(Paint.Align.LEFT);
        p.setStyle(Paint.Style.FILL);
        p.setColor(theme.ink);
        p.setAlpha(Math.round(alpha * 255));
    }

    /** Quebra o texto em linhas que cabem na largura; null se passar do limite de linhas. */
    private List<String> wrap(String text, float max, int lines, boolean cut) {
        List<String> out = new ArrayList<>();
        String line = "";
        for (String w : text.trim().split("\\s+")) {
            String next = line.isEmpty() ? w : line + " " + w;
            if (p.measureText(next) <= max) { line = next; continue; }
            if (line.isEmpty()) { if (!cut) return null; line = w.substring(0, p.breakText(w, true, max, null)); continue; }
            if (out.size() == lines - 1) {
                if (!cut) return null;
                while (!line.isEmpty() && p.measureText(line + "…") > max) line = line.substring(0, line.length() - 1);
                out.add(line.trim() + "…");
                return out;
            }
            out.add(line);
            if (p.measureText(w) > max && !cut) return null;
            line = w;
        }
        out.add(line);
        return out;
    }

    /** A palavra que toma a tela, com a linha de dados e um resumo curto. */
    synchronized Word word(String name, String about, String more) { return word(name, about, more, 3); }

    synchronized Word word(String name, String about, String more, int most) {
        Word w = new Word();
        w.bitmap = mask(WORD_W, WORD_H);
        Canvas c = canvas(w.bitmap);
        List<String> lines = null;
        float size = 156, max = WORD_W - 30;
        for (; size >= 58 && lines == null; size -= 6) {
            set(560, size, 1);
            lines = wrap(name, max - size * .22f, size > 96 ? 2 : 3, false);
            if (lines != null && lines.size() * size * .98f > 246) lines = null;
        }
        size += 6;
        if (lines == null) { size = 58; set(560, size, 1); lines = wrap(name, max - 14, 3, true); }
        float y = size * .98f, end = 0;
        for (int i = 0; i < lines.size(); i++, y += size * .98f) {
            c.drawText(lines.get(i), 8, y, p);
            end = 8 + p.measureText(lines.get(i));
        }
        y -= size * .98f;
        w.r = size * .082f;
        w.x = WORD_X + end + w.r + size * .035f;
        w.y = WORD_Y + y - w.r;
        y += Math.max(44, size * .24f + 26);
        if (!about.isEmpty()) {
            set(520, 24, .92f);
            c.drawText(wrap(about, max, 1, true).get(0), 10, y, p);
            y += 38;
        }
        set(400, 21, .66f);
        int room = (int) ((WORD_H - y) / 29) + 1;
        if (!more.isEmpty() && room > 0)
            for (String l : wrap(more, 620, Math.min(most, room), true)) { c.drawText(l, 10, y, p); y += 29; }
        return w;
    }

    /** Hora e data à esquerda, clima à direita: 1600x100. */
    synchronized Bitmap header(Info info) {
        Bitmap b = mask(1600, 100);
        Canvas c = canvas(b);
        Date now = new Date();
        String time = new SimpleDateFormat("HH:mm", BR).format(now);
        set(560, 30, 1);
        c.drawText(time, 90, 72, p);
        float x = 90 + p.measureText(time) + 18;
        set(400, 22, .66f);
        c.drawText(new SimpleDateFormat("EEEE, d 'de' MMMM", BR).format(now), x, 71, p);
        x = 1510;
        String next = info.forecast == null ? "" : info.forecast, sky = info.temp != null ? info.sky : info.weatherProblem == null ? "" : info.weatherProblem;
        if (!next.isEmpty()) { x -= p.measureText(next); c.drawText(next, x, 71, p); x -= 34; }
        x -= p.measureText(sky);
        c.drawText(sky, x, 71, p);
        if (info.temp != null) {
            set(560, 30, 1);
            c.drawText(info.temp, x - 14 - p.measureText(info.temp), 72, p);
        }
        return b;
    }

    /** Linha de consumo, 1600x44. Cada item é "nome\nvalor". */
    synchronized Bitmap hud(String line) {
        Bitmap b = mask(1600, 44);
        if (line.isEmpty()) return b;
        Canvas c = canvas(b);
        float x = 90;
        for (String item : line.split("\t")) {
            String[] w = item.split("\n");
            set(400, 18, .58f);
            c.drawText(w[0], x, 28, p);
            x += p.measureText(w[0]) + 8;
            set(540, 18, .95f);
            c.drawText(w[1], x, 28, p);
            x += p.measureText(w[1]) + 30;
        }
        return b;
    }

    /** Uma linha do painel de vidro. O começo fica livre para o ponto. */
    synchronized Bitmap row(Panel.Item it) {
        float w = Panel.W, h = Panel.ROW, x = 62, right = w - 34;
        Bitmap b = sheet(w, h);
        Canvas c = canvas(b);
        if (it.icon != null) {
            Drawable d = it.icon;
            float iw = Math.max(1, d.getIntrinsicWidth()), ih = Math.max(1, d.getIntrinsicHeight()), z = Math.min(62 / iw, 38 / ih);
            RectF r = new RectF(x, h / 2 - ih * z / 2, x + iw * z, h / 2 + ih * z / 2);
            c.save();
            Path clip = new Path();
            clip.addRoundRect(r, 8, 8, Path.Direction.CW);
            c.clipPath(clip);
            d.setBounds(Math.round(r.left), Math.round(r.top), Math.round(r.right), Math.round(r.bottom));
            d.draw(c);
            c.restore();
            x += 78;
        }
        if (it.checked) {
            set(400, 10, 1);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.6f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            Path v = new Path();
            v.moveTo(right - 20, h / 2 + 1);
            v.lineTo(right - 13, h / 2 + 8);
            v.lineTo(right, h / 2 - 7);
            c.drawPath(v, p);
            right -= 40;
        }
        if (it.level >= 0) {
            float a = right - 250, y = h / 2;
            set(400, 10, .22f);
            c.drawRoundRect(a, y - 3, right, y + 3, 3, 3, p);
            set(400, 10, 1);
            c.drawRoundRect(a, y - 3, a + 250 * it.level / 10f, y + 3, 3, 3, p);
            c.drawCircle(a + 250 * it.level / 10f, y, 9, p);
            right = a - 24;
        } else if (!it.detail.isEmpty()) {
            set(400, 20, .62f);
            String d = wrap(it.detail, 330, 1, true).get(0);
            right -= p.measureText(d);
            c.drawText(d, right, h / 2 + 7, p);
            right -= 20;
        }
        set(520, 25, 1);
        c.drawText(wrap(it.label, right - x, 1, true).get(0), x, h / 2 + 9, p);
        return b;
    }

    /** QR Code num cartão branco, 270x270. */
    synchronized Bitmap code(String text) {
        Bitmap b = sheet(270, 270);
        Canvas c = canvas(b);
        set(400, 10, 1);
        p.setColor(0xffffffff);
        c.drawRoundRect(0, 0, 270, 270, 28, 28, p);
        p.setColor(0xff000000);
        p.setAntiAlias(false);
        boolean[][] m = Qr.encode(text);
        float u = 206f / Qr.SIZE;
        for (int y = 0; y < Qr.SIZE; y++) for (int x = 0; x < Qr.SIZE; x++)
            if (m[y][x]) c.drawRect(32 + x * u, 32 + y * u, 32 + (x + 1) * u, 32 + (y + 1) * u, p);
        p.setAntiAlias(true);
        return b;
    }

    /** Cartão enquanto a imagem não chega (ou com um aviso). */
    synchronized Bitmap blank(String message) {
        Bitmap b = Bitmap.createBitmap(576, 324, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(576 / 780f, 576 / 780f);
        c.drawColor(theme.light ? 0xffffffff : 0xff26272c);
        set(540, 44, .9f);
        float y = 90;
        for (String l : wrap(message, 660, 6, true)) { c.drawText(l, 50, y, p); y += 52; }
        return b;
    }

    /** O ícone (ou banner) oficial do app, sem distorcer e com cantos arredondados. */
    synchronized Bitmap app(Drawable d, float w, float h) {
        Bitmap b = sheet(w, h);
        Canvas c = canvas(b);
        float iw = Math.max(1, d.getIntrinsicWidth()), ih = Math.max(1, d.getIntrinsicHeight());
        float z = Math.min((w - 40) / iw, (h - 34) / ih);
        RectF r = new RectF(w / 2 - iw * z / 2, h / 2 - ih * z / 2, w / 2 + iw * z / 2, h / 2 + ih * z / 2);
        Path clip = new Path();
        clip.addRoundRect(r, 18, 18, Path.Direction.CW);
        c.clipPath(clip);
        d.setBounds(Math.round(r.left), Math.round(r.top), Math.round(r.right), Math.round(r.bottom));
        d.draw(c);
        return b;
    }

    /** Ícone de linha, da lista icons.txt (grade de 24). */
    /** O nome da abertura, com o ponto na cor do modo: 860x215. */
    synchronized Bitmap logo() {
        Bitmap b = sheet(860, 215);
        Canvas c = canvas(b);
        set(620, 150, 1);
        float w = p.measureText("TCL Glass"), x = (860 - w - 34) / 2;
        c.drawText("TCL Glass", x, 158, p);
        p.setColor(theme.dot);
        c.drawCircle(x + w + 20, 146, 13, p);
        return b;
    }

    synchronized Bitmap icon(String name, float w, float h) {
        Bitmap b = sheet(w, h);
        Canvas c = canvas(b);
        c.translate(w / 2 - 16.5f, h / 2 - 16.5f);
        c.scale(1.375f, 1.375f);
        set(400, 10, 1);
        p.setStrokeWidth(1.7f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        String all = icons.get(name);
        for (String one : (all == null ? "" : all).split(";")) {
            String[] w1 = one.trim().split("\\s+");
            float[] v = new float[w1.length];
            for (int i = 1; i < v.length; i++) v[i - 1] = Float.parseFloat(w1[i]);
            char op = w1[0].isEmpty() ? ' ' : w1[0].charAt(0);
            p.setStyle(op == 'd' || op == 'h' ? Paint.Style.FILL : Paint.Style.STROKE);
            if (op == 'l') {
                Path path = new Path();
                path.moveTo(v[0], v[1]);
                for (int i = 2; i + 1 < v.length; i += 2) path.lineTo(v[i], v[i + 1]);
                c.drawPath(path, p);
            } else if (op == 'c' || op == 'd') c.drawCircle(v[0], v[1], v[2], p);
            else if (op == 'r') c.drawRoundRect(v[0], v[1], v[0] + v[2], v[1] + v[3], v[4], v[4], p);
            else if (op == 'a' || op == 'h') c.drawArc(v[0] - v[2], v[1] - v[2], v[0] + v[2], v[1] + v[2], v[3], v[4], op == 'h', p);
        }
        p.setStyle(Paint.Style.FILL);
        return b;
    }
}
