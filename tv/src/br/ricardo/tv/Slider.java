package br.ricardo.tv;

/**
 * O volume: uma pílula de vidro com um fio de luz dentro. A conta desliza por ele com o número; atrás dela o vidro é
 * grosso e aceso, à frente é um fio fino. Nada vibra nem passa do ponto: a conta sai macia e para onde deve.
 */
public final class Slider {
    public static final float W = 1600, H = 230, Y = 104, WIDE = 940, HALF = 53, R = 40;
    private static final float LEFT = (W - WIDE) / 2, FROM = LEFT + HALF, TO = LEFT + WIDE - HALF;
    private static final int COLS = 131, TIP = 12;
    // atravessando o vidro, de cima para baixo: posição; a cor sai de shade()
    private static final float[] CROSS = {-1.9f, -1.12f, -1, -.72f, -.42f, -.1f, .3f, .7f, 1, 1.12f, 1.9f};
    private static final int ROWS = CROSS.length;

    private final float[] xy = new float[COLS * ROWS * 2];
    private final int[] col = new int[COLS * ROWS];
    private static final short[] INDEX = index();
    private float p, vp, show, vs, still, kick;
    private float to = -1, target;
    private int level, max = 100;
    private boolean mute;
    public int accent = 0xffffb21a;

    public void set(int level, int max, boolean mute) {
        this.level = level; this.max = Math.max(1, max); this.mute = mute;
        float v = Math.max(0, Math.min(1, level / (float) this.max));
        if (to < 0 || show < .02f) { p = v; vp = 0; still = mute ? 1 : 0; }
        to = v;
        target = 1;
        if (!mute) kick = 1;
    }
    public void hide() { target = 0; }
    public boolean gone() { return target == 0 && show < .01f; }
    public boolean busy() {
        return Math.abs(target - show) > .002f || Math.abs(vs) > .01f || Math.abs(to - p) > .0003f || Math.abs(vp) > .003f || kick > .01f || Math.abs((mute ? 1 : 0) - still) > .01f;
    }
    /** Onde a conta está, de 0 a 1. */
    public float at() { return p; }

    public void step(float dt) {
        // molas no amortecimento crítico: chegam rápido e nunca passam do ponto
        for (float left = Math.min(dt, .05f); left > 0; left -= 1 / 240f) {
            float h = Math.min(left, 1 / 240f);
            vp += ((to - p) * 150 - vp * 24.5f) * h; p += vp * h;
            vs += ((target - show) * 170 - vs * 26.1f) * h; show += vs * h;
        }
        still += ((mute ? 1 : 0) - still) * Math.min(1, dt * 9);
        kick *= (float) Math.exp(-dt * 4);
    }

    static final float PAD = 44;
    /** Deixa o vidro pronto em imagem. */
    public static void prepare(Ink ink) {
        ink.prepare("volume", WIDE + PAD * 2, HALF * 2 + PAD * 2, new Ink.Painter() { @Override public void paint(Ink i) { Pill.glass(i, PAD, PAD, WIDE, HALF * 2, HALF, 1, true); } });
    }

    public void draw(Ink ink) {
        float s = Math.max(0, Math.min(1, show));
        if (s < .01f) return;
        // a pílula desce do alto já se abrindo
        float grow = Math.max(0, Math.min(1, (s - .25f) / .75f)), y0 = Y - (1 - s) * 150, w = HALF * 2 + (WIDE - HALF * 2) * grow, x0 = W / 2 - w / 2;
        if (grow < .998f || !ink.image("volume", LEFT - PAD, y0 - HALF - PAD, WIDE + PAD * 2, HALF * 2 + PAD * 2, 0, s)) Pill.glass(ink, x0, y0 - HALF, w, HALF * 2, HALF, s);

        float a = s * Math.max(0, Math.min(1, (grow - .1f) / .5f));
        float bx = W / 2 + (FROM + p * (TO - FROM) - W / 2) * grow, half = 3 + 8.5f * p * (1 - still * .6f);
        float left = x0 + 30, right = x0 + w - 30, run = Math.min(150, Math.abs(vp) * 210);
        for (int c = 0; c < COLS; c++) {
            // a ponta redonda ganha mais pontos do que o trecho reto
            float x = c < TIP ? left + half * (1 - (float) Math.cos(c * Math.PI / 2 / TIP)) : left + half + (right - left - half) * (c - TIP) / (COLS - 1 - TIP), d = Math.abs(x - bx);
            boolean full = x < bx;
            // o vidro se junta na conta e se alonga atrás dela enquanto ela corre
            float reach = 78 + (vp > 0 == full ? run : 0), near = Math.max(0, 1 - Math.max(0, d - R * .8f) / reach);
            float t = full ? half : 1.5f, end = Math.max(0, Math.min(1, Math.min(x - left, right - x) / (full ? half : 3)));
            t = t * (float) Math.sqrt(1 - (1 - end) * (1 - end)) + R * .42f * near * near * near * (full ? 1 : .8f) * end;
            float fade = a * Math.min(1, Math.max(0, (d - R * .72f) / (R * .2f)));
            for (int r = 0; r < ROWS; r++) {
                int i = c * ROWS + r;
                float f = CROSS[r], off = f * t;
                if (r == 0 || r == ROWS - 1) off = Math.signum(f) * (t * 1.15f + 6);                 // sombra que some
                if (r == 1 || r == ROWS - 2) off = Math.signum(f) * (t + 1.1f);                         // borda lisa
                xy[i * 2] = x; xy[i * 2 + 1] = y0 + off;
                col[i] = shade(r, full, fade, .25f * kick, near);
            }
        }
        ink.mesh(xy, col, INDEX, COLS * ROWS, INDEX.length);

        // a conta: uma bola de vidro com a luz dentro
        float r = R * (.6f + .4f * grow);
        int glow = blend(accent, 0xff8a8f99, still);
        ink.ball(bx, y0, r * 1.5f, bx, y0, alpha(0xff000000, .30f * a), alpha(0xff000000, 0));
        ink.ball(bx, y0, r, bx, y0 - r * .35f, alpha(0xff3a3f4a, .70f * a), alpha(0xff0c0e13, .86f * a));
        ink.ball(bx, y0 + r * .42f, r * .56f, bx, y0 + r * .5f, alpha(glow, (.66f + .34f * kick) * a), alpha(glow, 0));
        ink.ring(bx - r, y0 - r, r * 2, r * 2, r, 2.2f, alpha(0xffffffff, .95f * a), alpha(glow, .85f * a));
        for (int i = 0; i < 5; i++) { float g = r - 3 - i * 2, k = (1 - i / 5f) * a; ink.ring(bx - g, y0 - g, g * 2, g * 2, g, 2.2f, alpha(0xffffffff, .30f * k), alpha(glow, .34f * k)); }
        if (mute) ink.lines(Icons.MUTE, bx, y0, .9f, 3.4f, alpha(0xffffffff, a));
        else { String v = String.valueOf(level); ink.text(v, bx - ink.measure(v, 33, 600) / 2, y0 + 11.8f, 33, 600, alpha(0xffffffff, a)); }
    }

    private int shade(int row, boolean full, float a, float glint, float near) {
        switch (row) {
            case 0: case 10: return 0;
            case 1: case 9: return alpha(0xff000000, .30f * a);
            case 2: return alpha(0xffeaf4ff, (.88f + .12f * glint) * a);
            case 3: return alpha(0xffffffff, (.42f + .5f * glint) * a);
            case 4: return alpha(0xffbfe0ff, (.24f + .45f * glint) * a);
            case 5: return alpha(0xff20242c, .40f * a);
            case 6: return alpha(blend(0xff20242c, accent, full ? .55f * (1 - still) : .1f), .46f * a);
            case 7: return alpha(blend(0xffffffff, accent, full ? .85f * (1 - still) : .1f), (full ? .80f : .45f) * a);
            default: return alpha(0xffffe9d2, .72f * a);
        }
    }

    static int alpha(int c, float a) { return c & 0xffffff | Math.round(Math.max(0, Math.min(1, a)) * 255) << 24; }
    static int blend(int a, int b, float t) {
        int out = 0xff000000;
        for (int s = 0; s <= 16; s += 8) out |= Math.round((a >> s & 255) + ((b >> s & 255) - (a >> s & 255)) * Math.max(0, Math.min(1, t))) << s;
        return out;
    }
    private static short[] index() {
        short[] out = new short[(COLS - 1) * (ROWS - 1) * 6];
        int n = 0;
        for (int c = 0; c < COLS - 1; c++) for (int r = 0; r < ROWS - 1; r++) {
            int a = c * ROWS + r, b = a + ROWS;
            for (int v : new int[]{a, b, a + 1, a + 1, b, b + 1}) out[n++] = (short) v;
        }
        return out;
    }
}
