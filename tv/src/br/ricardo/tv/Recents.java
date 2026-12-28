package br.ricardo.tv;

import java.util.*;

/**
 * Os últimos apps, num painel de vidro embaixo da tela. Enquanto a pessoa segura Início, uma conta de vidro vai se
 * fechando em luz; completa, ela se abre no painel.
 */
public final class Recents {
    public static final float W = 1600, H = 530;
    private static final float BOTTOM = 466, BEAD = 106, TALL = 362, STEP = 316, CW = 292, CH = 164, SIDE = 40;
    public static final class Card {
        final int task; public final String pkg; final String name, note;
        /** Rótulo no cartão quando o app já não está aberto; e quanto ele ocupa, em MB. */
        public String tag = ""; public float mb;
        public String face;
        float on, v, x = Float.NaN, vx, in;
        public Card(int task, String pkg, String name, String note) { this.task = task; this.pkg = pkg; this.name = name; this.note = note; face = "cartao:" + pkg; }
    }
    public int accent = 0xffffb21a;
    private float free, total, used, mine;                // MB
    private String left = "";
    public void ram(float freeMb, float totalMb) {
        if (total == 0) used = totalMb - freeMb;
        free = freeMb; total = totalMb;
        left = Tasks.size((long) (freeMb * 1024)) + " livres de " + Tasks.size((long) (totalMb * 1024)) + " de RAM";
    }
    final List<Card> cards = new ArrayList<>();
    int sel;
    private float show, vs, target, grow, vg, hold, off, vo, press, spin;
    private boolean open, holding;

    /** Segurando: 0..1 do tempo. */
    public void hold(float t) { if (!open) { holding = true; hold = Math.max(0, Math.min(1, t)); target = 1; } }
    public void open() { if (!isOpen()) moved = false; open = true; holding = false; hold = 1; target = 1; }
    /** Mostra a lista. Se já havia uma, os cartões seguem de onde estavam e a escolha da pessoa continua. */
    public void fill(List<Card> list, int start) {
        boolean first = cards.isEmpty();
        String chosen = first || !moved ? null : cards.get(sel).pkg;
        int at = Math.max(0, Math.min(list.size() - 1, start));
        for (int i = 0; i < list.size(); i++) {
            Card n = list.get(i);
            if (n.pkg.equals(chosen)) at = i;
            if (first) { n.x = i; n.on = i == at ? 1 : 0; n.v = n.vx = n.in = 0; }
            else for (Card o : cards) if (o != n && o.pkg.equals(n.pkg)) { n.x = o.x; n.vx = o.vx; n.on = o.on; n.v = o.v; n.in = o.in; }
        }
        cards.clear(); cards.addAll(list);
        sel = at;
        if (first) { off = scroll(); vo = 0; moved = false; }
    }
    private boolean moved;
    public void close() { target = 0; holding = false; }
    public boolean isOpen() { return open && target > 0; }
    public boolean gone() { if (target == 0 && show < .01f) { open = false; hold = 0; grow = 0; vg = 0; cards.clear(); return true; } return false; }
    public boolean move(int d) { int n = Math.max(0, Math.min(cards.size() - 1, sel + d)); if (n == sel) return false; sel = n; moved = true; return true; }
    public Card selected() { return cards.isEmpty() ? null : cards.get(sel); }
    public void press() { press = 1; }
    public void remove(Card c) { if (cards.remove(c)) sel = Math.max(0, Math.min(sel, cards.size() - 1)); }

    private static final float GLOW = 26;
    private static float full(int cards) { return Math.max(640, Math.min(4, Math.max(1, cards)) * STEP - (STEP - CW) + SIDE * 2); }
    /** Fora da linha da tela, antes de abrir: painel, luz e cartões viram imagens prontas. */
    public static void prepare(Ink ink, List<Card> list, final int accent) {
        final float w = full(list.size()), pad = Slider.PAD;
        ink.prepare("painel:" + Math.round(w), w + pad * 2, TALL + pad * 2, new Ink.Painter() { @Override public void paint(Ink i) { Pill.glass(i, pad, pad, w, TALL, 64, 1, true); } });
        ink.prepare("luz:" + accent, CW + GLOW * 2, CH + GLOW * 2, new Ink.Painter() { @Override public void paint(Ink i) { halo(i, accent, GLOW, GLOW, CW, CH, 24, 1); } });
        for (final Card c : list) ink.prepare(c.face, CW, CH, new Ink.Painter() { @Override public void paint(Ink i) { face(i, c, 0, 0, CW, CH, 1, 1); } });
    }
    private static void halo(Ink ink, int accent, float l, float t, float w, float h, float r, float a) {
        for (int q = 4; q > 0; q--) ink.round(l - q * 4, t - q * 4 + 6, w + q * 8, h + q * 8, r + q * 4, Slider.alpha(accent, .03f * a), Slider.alpha(accent, .10f * a));
    }
    /** Um cartão inteiro: imagem, ícone, etiqueta e borda. */
    private static void face(Ink ink, Card c, float l, float t, float cw, float ch, float k, float a) {
        float cr = 24 * k, lit = a * (c.tag.isEmpty() ? 1 : .5f);
        ink.round(l, t, cw, ch, cr, Slider.alpha(0xff3a3f4a, a), Slider.alpha(0xff1b1e25, a));
        boolean peek = ink.image("tela:" + c.pkg, l, t, cw, ch, cr, lit);
        if (!peek && !ink.image(c.pkg, l, t, cw, ch, cr, lit)) {
            float size = 34 * k, m = ink.measure(c.name, size, 600);
            if (m > cw - 30) { size *= (cw - 30) / m; m = cw - 30; }
            ink.text(c.name, l + (cw - m) / 2, t + ch / 2 + size * .35f, size, 600, Slider.alpha(0xffffffff, lit));
        }
        if (peek) {      // a prévia diz onde parou; o ícone, de qual app é
            float e = 46 * k;
            ink.round(l + 10 * k - 3, t + ch - e - 10 * k - 3, e + 6, e + 6, 15 * k, Slider.alpha(0xff000000, .45f * a), Slider.alpha(0xff000000, .55f * a));
            ink.image("icone:" + c.pkg, l + 10 * k, t + ch - e - 10 * k, e, e, 12 * k, a);
        }
        if (!c.tag.isEmpty()) {
            float tw = ink.measure(c.tag, 19 * k, 560), lw = tw + 24 * k, lh = 32 * k, lx = l + cw - lw - 10 * k, ly = t + 10 * k;
            ink.round(lx, ly, lw, lh, lh / 2, Slider.alpha(0xff0c0e13, .82f * a), Slider.alpha(0xff0c0e13, .82f * a));
            ink.ring(lx, ly, lw, lh, lh / 2, 1.2f, Slider.alpha(0xffffffff, .45f * a), Slider.alpha(0xffffffff, .2f * a));
            ink.text(c.tag, lx + 12 * k, ly + 22.5f * k, 19 * k, 560, Slider.alpha(0xffffffff, a));
        }
        ink.ring(l + 1, t + 1, cw - 2, ch - 2, cr - 1, 1.6f, Slider.alpha(0xffffffff, .34f * a), Slider.alpha(0xffffffff, .12f * a));
    }

    private int seen() { return Math.min(4, Math.max(1, cards.size())); }
    /** Quantos cartões a fileira andou: o escolhido fica à vista. */
    private float scroll() { float over = cards.size() - 4; return over <= 0 ? 0 : Math.max(0, Math.min(over, sel - 1.5f)); }

    public boolean busy() {
        if (holding || open && cards.isEmpty() && target > 0 || press > .01f || Math.abs(target - show) + Math.abs(vs) > .004f) return true;
        if (Math.abs((open && !cards.isEmpty() ? 1 : 0) - grow) + Math.abs(vg) > .004f || Math.abs(scroll() - off) + Math.abs(vo) > .004f) return true;
        if (Math.abs(total - free - used) > 1 || selected() != null && Math.abs(selected().mb - mine) > .5f) return true;
        for (int i = 0; i < cards.size(); i++) { Card c = cards.get(i); if (Math.abs((i == sel ? 1 : 0) - c.on) + Math.abs(c.v) > .006f || Math.abs(c.vx) > .02f || Math.abs(i - c.x) > .003f || c.in < .99f) return true; }
        return false;
    }
    public void step(float dt) {
        float full = open && !cards.isEmpty() && target > 0 ? 1 : 0;
        for (float left = Math.min(dt, .05f); left > 0; left -= 1 / 240f) {
            float h = Math.min(left, 1 / 240f);
            vs += ((target - show) * 300 - vs * 34.6f) * h; show += vs * h;
            vg += ((full - grow) * 300 - vg * 34.6f) * h; grow += vg * h;
            vo += ((scroll() - off) * 380 - vo * 39f) * h; off += vo * h;
            for (int i = 0; i < cards.size(); i++) {
                Card c = cards.get(i);
                if (Float.isNaN(c.x)) c.x = i;
                c.v += (((i == sel ? 1 : 0) - c.on) * 460 - c.v * 42.9f) * h; c.on += c.v * h;
                c.vx += ((i - c.x) * 380 - c.vx * 39f) * h; c.x += c.vx * h;
            }
        }
        for (int i = 0; i < cards.size(); i++) if (grow > .3f) cards.get(i).in += (1 - cards.get(i).in) * Math.min(1, dt * 18);
        Card now = selected();
        used += (total - free - used) * Math.min(1, dt * 9);
        mine += ((now == null ? 0 : now.mb) - mine) * Math.min(1, dt * 11);
        press *= (float) Math.exp(-dt * 8);
        spin = (spin + dt * 1.1f) % 1;
    }

    public void draw(Ink ink) {
        float s = Math.max(0, Math.min(1, show));
        if (s < .01f) return;
        float g = Math.max(0, Math.min(1, grow)), n = seen();
        float w = BEAD + (full(cards.size()) - BEAD) * g, h = BEAD + (TALL - BEAD) * g, x = W / 2 - w / 2, y = BOTTOM - h + (1 - s) * 130, r = Math.min(h / 2, 53 + 11 * g);
        float pad = Slider.PAD;
        if (g < .998f || Math.abs(w - full(cards.size())) > .5f || !ink.image("painel:" + Math.round(w), x - pad, y - pad, w + pad * 2, h + pad * 2, 0, s)) Pill.glass(ink, x, y, w, h, r, s);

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
        meter(ink, x + SIDE, y + h - 34, w - SIDE * 2, s * Math.max(0, (g - .8f) / .2f));
        for (int pass = 0; pass < 2; pass++) for (int i = 0; i < cards.size(); i++) {
            Card c = cards.get(i);
            if ((i == sel) != (pass == 1) || Float.isNaN(c.x)) continue;      // o escolhido por cima
            float o = Math.max(0, Math.min(1, c.on)), px = start + (c.x - off) * STEP;
            float room = Math.min(px - x, x + w - px) - CW * .30f, a = s * Math.min(1, Math.max(0, c.in)) * Math.min(1, Math.max(0, room / 70)) * Math.min(1, g * 1.4f);
            if (a < .01f) continue;
            float k = (.90f + .10f * o - .03f * press * o) * (.94f + .06f * c.in), cw = CW * k, ch = CH * k, l = px - cw / 2, t = row - ch / 2 + 4 * (1 - o), cr = 24 * k;
            if (o > .02f && !ink.image("luz:" + accent, px - (CW / 2 + GLOW) * k, t + ch / 2 - (CH / 2 + GLOW) * k, (CW + GLOW * 2) * k, (CH + GLOW * 2) * k, 0, o * a)) halo(ink, accent, l, t, cw, ch, cr, o * a);
            if (!ink.image(c.face, l, t, cw, ch, 0, a * (.74f + .26f * o))) face(ink, c, l, t, cw, ch, k, a * (.74f + .26f * o));
            if (o > .02f) ink.ring(l + 1, t + 1, cw - 2, ch - 2, cr - 1, 2.5f, Slider.alpha(0xffffffff, .94f * o * a), Slider.alpha(accent, .92f * o * a));
            if (o > .4f) {
                float q = (o - .4f) / .6f * a * Math.max(0, (g - .8f) / .2f), wn = ink.measure(c.name, 29, 560), wt = ink.measure(c.note, 22, 430);
                ink.text(c.name, inside(px, wn, x, w), row + CH / 2 + 46, 29, 560, Slider.alpha(0xffffffff, q));
                ink.text(c.note, inside(px, wt, x, w), row + CH / 2 + 78, 22, 430, Slider.alpha(0xffffffff, .72f * q));
            }
        }
    }
    /** A memória da TV num fio de vidro: o que está ocupado, em claro; a parte do app escolhido, na cor da luz. */
    private void meter(Ink ink, float x, float y, float w, float a) {
        if (total <= 0 || a < .01f) return;
        float tw = ink.measure(left, 21, 460), bw = w - tw - 26, h = 10, u = Math.max(0, Math.min(1, used / total)), m = Math.min(u, mine / total);
        ink.round(x, y - h / 2, bw, h, h / 2, Slider.alpha(0xff000000, .42f * a), Slider.alpha(0xffffffff, .14f * a));
        if (u * bw > h) ink.round(x, y - h / 2, u * bw, h, h / 2, Slider.alpha(0xffffffff, .72f * a), Slider.alpha(0xffffffff, .40f * a));
        if (m * bw > 2) {
            float mw = Math.max(h, m * bw), mx = x + Math.max(h, u * bw) - mw;
            ink.round(mx - 3, y - h / 2 - 3, mw + 6, h + 6, h / 2 + 3, Slider.alpha(accent, .22f * a), Slider.alpha(accent, .32f * a));
            ink.round(mx, y - h / 2, mw, h, h / 2, Slider.alpha(Slider.blend(accent, 0xffffffff, .35f), a), Slider.alpha(accent, a));
        }
        ink.text(left, x + w - tw, y + 7.5f, 21, 460, Slider.alpha(0xffffffff, .82f * a));
    }
    private static float inside(float px, float text, float x, float w) { return Math.max(x + 34, Math.min(x + w - 34 - text, px - text / 2)); }
}
