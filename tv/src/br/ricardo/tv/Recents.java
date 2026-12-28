package br.ricardo.tv;

import java.util.*;

/**
 * Os últimos apps, num painel de vidro embaixo da tela. Enquanto a pessoa segura Início, uma conta de vidro vai se
 * fechando em luz; completa, ela se abre no painel.
 */
public final class Recents {
    public static final float W = 1600, H = 480;
    private static final float BOTTOM = 410, BEAD = 106, TALL = 306, STEP = 316, CW = 292, CH = 164, SIDE = 40;
    public static final class Card {
        final int task; final String pkg, name, note;
        float on, v, x = Float.NaN, vx, in;
        public Card(int task, String pkg, String name, String note) { this.task = task; this.pkg = pkg; this.name = name; this.note = note; }
    }
    public int accent = 0xffffb21a;
    final List<Card> cards = new ArrayList<>();
    int sel;
    private float show, vs, target, grow, vg, hold, off, vo, press, spin;
    private boolean open, holding;

    /** Segurando: 0..1 do tempo. */
    public void hold(float t) { if (!open) { holding = true; hold = Math.max(0, Math.min(1, t)); target = 1; } }
    public void open() { open = true; holding = false; hold = 1; target = 1; }
    public void fill(List<Card> list, int start) {
        cards.clear(); cards.addAll(list);
        sel = Math.max(0, Math.min(list.size() - 1, start));
        off = scroll(); vo = 0;
    }
    public void close() { target = 0; holding = false; }
    public boolean isOpen() { return open && target > 0; }
    public boolean gone() { if (target == 0 && show < .01f) { open = false; hold = 0; grow = 0; vg = 0; cards.clear(); return true; } return false; }
    public boolean move(int d) { int n = Math.max(0, Math.min(cards.size() - 1, sel + d)); if (n == sel) return false; sel = n; return true; }
    public Card selected() { return cards.isEmpty() ? null : cards.get(sel); }
    public void press() { press = 1; }
    public void remove(Card c) { if (cards.remove(c)) sel = Math.max(0, Math.min(sel, cards.size() - 1)); }

    private int seen() { return Math.min(4, Math.max(1, cards.size())); }
    /** Quantos cartões a fileira andou: o escolhido fica à vista. */
    private float scroll() { float over = cards.size() - 4; return over <= 0 ? 0 : Math.max(0, Math.min(over, sel - 1.5f)); }

    public boolean busy() {
        if (holding || open && cards.isEmpty() && target > 0 || press > .01f || Math.abs(target - show) + Math.abs(vs) > .004f) return true;
        if (Math.abs((open && !cards.isEmpty() ? 1 : 0) - grow) + Math.abs(vg) > .004f || Math.abs(scroll() - off) + Math.abs(vo) > .004f) return true;
        for (int i = 0; i < cards.size(); i++) { Card c = cards.get(i); if (Math.abs((i == sel ? 1 : 0) - c.on) + Math.abs(c.v) > .006f || Math.abs(c.vx) > .02f || Math.abs(i - c.x) > .003f || c.in < .99f) return true; }
        return false;
    }
    public void step(float dt) {
        float full = open && !cards.isEmpty() && target > 0 ? 1 : 0;
        for (float left = Math.min(dt, .05f); left > 0; left -= 1 / 240f) {
            float h = Math.min(left, 1 / 240f);
            vs += ((target - show) * 170 - vs * 26.1f) * h; show += vs * h;
            vg += ((full - grow) * 130 - vg * 22.8f) * h; grow += vg * h;
            vo += ((scroll() - off) * 160 - vo * 25.3f) * h; off += vo * h;
            for (int i = 0; i < cards.size(); i++) {
                Card c = cards.get(i);
                if (Float.isNaN(c.x)) c.x = i;
                c.v += (((i == sel ? 1 : 0) - c.on) * 210 - c.v * 29) * h; c.on += c.v * h;
                c.vx += ((i - c.x) * 160 - c.vx * 25.3f) * h; c.x += c.vx * h;
            }
        }
        for (int i = 0; i < cards.size(); i++) if (grow > .3f) cards.get(i).in += (1 - cards.get(i).in) * Math.min(1, dt * (11 - Math.min(5, i)));
        press *= (float) Math.exp(-dt * 8);
        spin = (spin + dt * 1.1f) % 1;
    }

    public void draw(Ink ink) {
        float s = Math.max(0, Math.min(1, show));
        if (s < .01f) return;
        float g = Math.max(0, Math.min(1, grow)), n = seen(), wide = n * STEP - (STEP - CW) + SIDE * 2;
        float w = BEAD + (Math.max(420, wide) - BEAD) * g, h = BEAD + (TALL - BEAD) * g, x = W / 2 - w / 2, y = BOTTOM - h + (1 - s) * 130, r = Math.min(h / 2, 53 + 11 * g);
        Pill.glass(ink, x, y, w, h, r, s);

        float b = s * Math.max(0, 1 - g * 3);
        if (b > .01f) {
            float cy = y + h / 2;
            ink.lines(Icons.RECENT, W / 2, cy, 1, 3.2f, Slider.alpha(0xffffffff, b));
            // a luz dá a volta na conta: do tempo segurado, ou girando enquanto a lista chega
            float from = open ? spin * 360 : 0, len = open ? 80 : hold * 360;
            if (len > 2) {
                float[][] arc = {Icons.arc(0, 0, 42, from - 90, from - 90 + len)};
                ink.lines(arc, W / 2, cy, 1, 9, Slider.alpha(accent, .22f * b));
                ink.lines(arc, W / 2, cy, 1, 3.6f, Slider.alpha(accent, b));
            }
        }
        if (g < .05f) return;
        float row = y + 26 + CH / 2, start = W / 2 - (n - 1) * STEP / 2;
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < cards.size(); i++) {
            Card c = cards.get(i);
            if ((i == sel) != (pass == 1) || Float.isNaN(c.x)) continue;      // o escolhido por cima
            float o = Math.max(0, Math.min(1, c.on)), px = start + (c.x - off) * STEP;
            float room = Math.min(px - x, x + w - px) - CW * .30f, a = s * Math.min(1, Math.max(0, c.in)) * Math.min(1, Math.max(0, room / 70)) * Math.min(1, g * 1.4f);
            if (a < .01f) continue;
            float k = (.90f + .10f * o - .03f * press * o) * (.94f + .06f * c.in), cw = CW * k, ch = CH * k, l = px - cw / 2, t = row - ch / 2 + 4 * (1 - o), cr = 24 * k;
            if (o > .02f) for (int q = 4; q > 0; q--) ink.round(l - q * 4, t - q * 4 + 6, cw + q * 8, ch + q * 8, cr + q * 4, Slider.alpha(accent, .03f * o * a), Slider.alpha(accent, .10f * o * a));
            ink.round(l, t, cw, ch, cr, Slider.alpha(0xff3a3f4a, a), Slider.alpha(0xff1b1e25, a));
            if (!ink.image(c.pkg, l, t, cw, ch, cr, a * (.72f + .28f * o))) {
                float size = 34, m = ink.measure(c.name, size, 600);
                if (m > cw - 30) { size *= (cw - 30) / m; m = cw - 30; }
                ink.text(c.name, px - m / 2, t + ch / 2 + size * .35f, size, 600, Slider.alpha(0xffffffff, a * (.7f + .3f * o)));
            }
            ink.ring(l + 1, t + 1, cw - 2, ch - 2, cr - 1, 1.6f + .9f * o, Slider.alpha(0xffffffff, (.34f + .6f * o) * a), Slider.alpha(Slider.blend(0xffffffff, accent, o), (.12f + .8f * o) * a));
            if (o > .4f) {
                float q = (o - .4f) / .6f * a * Math.max(0, (g - .8f) / .2f), wn = ink.measure(c.name, 29, 560), wt = ink.measure(c.note, 22, 430);
                ink.text(c.name, inside(px, wn, x, w), row + CH / 2 + 46, 29, 560, Slider.alpha(0xffffffff, q));
                ink.text(c.note, inside(px, wt, x, w), row + CH / 2 + 78, 22, 430, Slider.alpha(0xffffffff, .72f * q));
            }
        }
    }
    private static float inside(float px, float text, float x, float w) { return Math.max(x + 34, Math.min(x + w - 34 - text, px - text / 2)); }
}
