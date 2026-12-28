package br.ricardo.tv;

import java.util.*;

/**
 * O menu rápido: uma pílula de vidro que flutua embaixo da tela. O item escolhido se abre e mostra o nome; a bolha de
 * luz escorre de um para o outro. Itens com opções trocam o que há dentro da mesma pílula.
 */
public final class Pill {
    public static final float W = 1600, H = 260, Y = 128, HALF = 53;
    private static final float SLOT = 94, STRIP = 980;

    public static class Item {
        final int id; final String name; final float[][] icon;
        List<String> options;                 // null: OK faz a ação direto
        int chosen;
        String note = "";
        float open, v;
        Item(int id, String name, float[][] icon) { this.id = id; this.name = name; this.icon = icon; }
        Item options(List<String> o, int chosen) { options = o; this.chosen = chosen; return this; }
        String label() { return note.isEmpty() ? name : name + "  " + note; }
    }
    public interface Act { void done(Item item, int option); }

    public final List<Item> items = new ArrayList<>();
    public int accent = 0xffffb21a;
    int sel, opt = -1;                        // opt >= 0: dentro das opções
    private final Act act;
    private float show, vs, target, wide = 106, vw, bx, vx, bw = 90, vbw, deep, vd, slide, vsl, press;
    private boolean fresh = true;
    private Item last;

    public Pill(Act act) { this.act = act; }
    public void open() { target = 1; opt = -1; if (show < .02f) fresh = true; if (sel >= items.size()) sel = 0; }
    /** Já abre dentro das opções de um item. */
    void enter(int id) { for (int i = 0; i < items.size(); i++) if (items.get(i).id == id && items.get(i).options != null) { sel = i; last = items.get(i); opt = Math.max(0, Math.min(last.options.size() - 1, last.chosen)); slide = opt; vsl = 0; } }
    public void close() { target = 0; }
    public boolean isOpen() { return target > 0; }
    public boolean gone() { return target == 0 && show < .01f; }

    /** Devolve se a tecla mudou alguma coisa. Setas: -1 e 1. */
    public boolean move(int d) {
        if (opt >= 0) { int n = Math.max(0, Math.min(items.get(sel).options.size() - 1, opt + d)); if (n == opt) return false; opt = n; return true; }
        int n = items.size();
        sel = (sel + d + n) % n;
        return true;
    }
    public void ok() {
        press = 1;
        Item i = items.get(sel);
        if (opt >= 0) { int o = opt; i.chosen = o; opt = -1; act.done(i, o); }
        else if (i.options != null && !i.options.isEmpty()) { last = i; opt = Math.max(0, Math.min(i.options.size() - 1, i.chosen)); slide = opt; vsl = 0; }
        else act.done(i, -1);
    }
    /** Volta um nível; false quando já estava no primeiro. */
    public boolean back() { if (opt < 0) return false; opt = -1; return true; }

    public boolean busy() {
        if (fresh || press > .01f || Math.abs(target - show) + Math.abs(vs) > .004f || Math.abs(vw) + Math.abs(vx) + Math.abs(vbw) > 1.5f || Math.abs((opt >= 0 ? 1 : 0) - deep) + Math.abs(vd) > .004f) return true;
        if (opt >= 0 && Math.abs(opt - slide) + Math.abs(vsl) > .004f) return true;
        for (int i = 0; i < items.size(); i++) if (Math.abs((i == sel ? 1 : 0) - items.get(i).open) + Math.abs(items.get(i).v) > .006f) return true;
        return false;
    }

    private float need(Ink ink, Item i) { return ink.measure(i.label(), 29, 540) + 30; }

    public void step(float dt, Ink ink) {
        if (items.isEmpty()) return;
        float total = 22;
        for (int i = 0; i < items.size(); i++) total += SLOT + (i == sel ? need(ink, items.get(i)) : 0);
        float at = -total / 2 + 11, want = 0, size = 0;
        for (int i = 0; i < items.size(); i++) {
            float w = SLOT + (i == sel ? need(ink, items.get(i)) : 0);
            if (i == sel) { want = at + w / 2; size = w - 8; }
            at += w;
        }
        if (opt >= 0) { total = STRIP; want = 34; size = ink.measure(items.get(sel).options.get(opt), 31, 560) + 64; }
        if (fresh) { wide = 106; bx = 0; bw = 90; vw = vx = vbw = deep = vd = 0; for (int i = 0; i < items.size(); i++) items.get(i).open = i == sel ? 1 : 0; fresh = false; }
        if (target == 0) total = 106;
        for (float left = Math.min(dt, .05f); left > 0; left -= 1 / 240f) {
            float h = Math.min(left, 1 / 240f);
            vs += ((target - show) * 170 - vs * 24) * h; show += vs * h;
            if (show > .35f || target == 0) { vw += ((total - wide) * 190 - vw * 23) * h; wide += vw * h; }
            vx += ((want - bx) * 260 - vx * 25) * h; bx += vx * h;
            vbw += ((size - bw) * 240 - vbw * 23) * h; bw += vbw * h;
            vd += (((opt >= 0 ? 1 : 0) - deep) * 190 - vd * 26) * h; deep += vd * h;
            if (opt >= 0) { vsl += ((opt - slide) * 210 - vsl * 25) * h; slide += vsl * h; }
            for (int i = 0; i < items.size(); i++) { Item t = items.get(i); t.v += (((i == sel ? 1 : 0) - t.open) * 230 - t.v * 26) * h; t.open += t.v * h; }
        }
        press *= (float) Math.exp(-dt * 8);
    }

    public void draw(Ink ink) {
        float s = Math.max(0, Math.min(1, show));
        if (s < .01f) return;
        float cx = W / 2, cy = Y + (1 - show) * 170, w = Math.max(HALF * 2, wide), x = cx - w / 2, y = cy - HALF, h = HALF * 2;
        glass(ink, x, y, w, h, HALF, s);

        // bolha de luz: estica na direção em que corre
        float pull = Math.min(70, Math.abs(vx) * .05f), bh = 88 - pull * .22f - press * 5, b = Math.min(w - 16, Math.max(88, bw + pull)) - press * 8;
        float mid = Math.max(x + 8 + b / 2, Math.min(x + w - 8 - b / 2, cx + bx));
        float inside = Math.min(1, Math.max(0, (w - 380) / 260)) * s;
        bubble(ink, mid, cy, b, bh, inside);

        float d = Math.max(0, Math.min(1, deep)), a = (1 - d) * inside;
        if (a > .01f) {
            float total = 22;
            for (Item i : items) total += SLOT + Math.max(0, i.open) * need(ink, i);
            float at = cx - total / 2 + 11;
            for (Item i : items) {
                float o = Math.max(0, Math.min(1, i.open)), full = need(ink, i), iw = SLOT + Math.max(0, i.open) * full;
                float edge = Math.min(1, Math.max(0, (w / 2 - Math.abs(at + SLOT / 2 - cx)) / 50));
                ink.lines(i.icon, at + SLOT / 2, cy, 1, 3.2f, Slider.alpha(0xffffffff, (.74f + .26f * o) * a * edge));
                if (o > .55f) ink.text(i.label(), at + SLOT - 8 - (1 - o) * 26, cy + 10, 29, 540, Slider.alpha(0xffffffff, (o - .55f) / .45f * a * edge));
                at += iw;
            }
        }
        Item from = opt >= 0 ? items.get(sel) : last;
        if (d > .01f && from != null) {
            float k = d * s;
            ink.lines(from.icon, x + 58, cy, 1, 3.2f, Slider.alpha(0xffffffff, .62f * k));
            ink.round(x + 100, cy - 20, 1.6f, 40, .8f, Slider.alpha(0xffffffff, .28f * k), Slider.alpha(0xffffffff, .28f * k));
            float[] pos = new float[from.options.size()];
            for (int i = 1; i < pos.length; i++) pos[i] = pos[i - 1] + ink.measure(from.options.get(i - 1), 31, 560) / 2 + ink.measure(from.options.get(i), 31, 560) / 2 + 68;
            int lo = Math.max(0, Math.min(pos.length - 1, (int) Math.floor(slide))), hi = Math.min(pos.length - 1, lo + 1);
            float here = pos[lo] + (pos[hi] - pos[lo]) * (slide - lo);
            for (int i = 0; i < pos.length; i++) {
                String t = from.options.get(i);
                float tw = ink.measure(t, 31, 560), px = cx + 34 + (pos[i] - here) * (.6f + .4f * d), l = px - tw / 2 - (x + 112), r = x + w - 26 - (px + tw / 2);
                float edge = Math.max(0, Math.min(1, Math.min(l, r) / 46)), on = Math.max(0, 1 - Math.abs(i - slide));
                if (edge <= 0) continue;
                ink.text(t, px - tw / 2, cy + 10.5f, 31, 560, Slider.alpha(0xffffffff, (.58f + .42f * on) * edge * k));
                if (i == from.chosen) ink.ball(px, cy + 29, 3.6f, px, cy + 29, Slider.alpha(accent, edge * k), Slider.alpha(accent, edge * k));
            }
        }
    }

    /** Corpo de vidro: fumê fino, borda grossa que concentra a luz e um fio de cor onde ela se separa. */
    static void glass(Ink ink, float x, float y, float w, float h, float r, float a) { glass(ink, x, y, w, h, r, a, false); }
    /** fine: todas as camadas, só para desenhar uma vez numa imagem. Em movimento, menos camadas com a mesma soma. */
    static void glass(Ink ink, float x, float y, float w, float h, float r, float a, boolean fine) {
        for (int n = fine ? 9 : 6, i = n; i > 0; i--) { float g = i * 28.8f / n, z = 9f / n; ink.round(x - g, y - g + 9, w + g * 2, h + g * 2, r + g, Slider.alpha(0xff000000, .010f * z * a), Slider.alpha(0xff000000, .024f * z * a)); }
        ink.round(x, y, w, h, r, Slider.alpha(0xff343944, .50f * a), Slider.alpha(0xff14161c, .64f * a));
        edge(ink, x, y, w, h, r, a, 0xffffffff, .5f, fine ? 6 : 4);
        ink.ring(x + 4.5f, y + 4.5f, w - 9, h - 9, r - 4.5f, 1.4f, Slider.alpha(0xff9fd0ff, .26f * a), Slider.alpha(0xffffc79a, .24f * a));
        ink.ring(x + 1, y + 1, w - 2, h - 2, r - 1, 2, Slider.alpha(0xffffffff, .88f * a), Slider.alpha(0xffffffff, .34f * a));
    }
    /** A luz se acumula perto da borda, como na beira de uma lente. */
    private static void edge(Ink ink, float x, float y, float w, float h, float r, float a, int bottom, float power, int n) {
        for (int i = 0; i < n; i++) {
            float g = 2 + (i * 6f / n + (6f / n - 1) / 2) * 2.4f, k = (1 - i / (float) n) * (1 - i / (float) n) * power * a;
            ink.ring(x + g, y + g, w - g * 2, h - g * 2, r - g, 2.6f * 6 / n, Slider.alpha(0xffffffff, .34f * k), Slider.alpha(bottom, .30f * k));
        }
    }
    private void bubble(Ink ink, float x, float y, float w, float h, float a) {
        float r = h / 2, l = x - w / 2, t = y - r;
        for (int i = 4; i > 0; i--) ink.round(l - i * 2, t - i * 2 + 4, w + i * 4, h + i * 4, r + i * 2, 0, Slider.alpha(0xff000000, .07f * a));
        ink.round(l, t, w, h, r, Slider.alpha(0xffffffff, .20f * a), Slider.alpha(Slider.blend(0xffffffff, accent, .8f), (.34f + .3f * press) * a));
        ink.round(l + 2, y, w - 4, r - 2, r - 2, Slider.alpha(accent, 0), Slider.alpha(accent, .20f * a));
        edge(ink, l, t, w, h, r, a, accent, 1.3f, 4);
        ink.ring(l + 1, t + 1, w - 2, h - 2, r - 1, 1.9f, Slider.alpha(0xffffffff, .95f * a), Slider.alpha(Slider.blend(accent, 0xffffffff, .3f), .9f * a));
    }
}
