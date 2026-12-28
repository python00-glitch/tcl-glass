package br.ricardo.tv;

/**
 * O volume é uma corda de vidro esticada entre os dois lados da TV. Cada toque a puxa onde está a conta, e ela vibra
 * como corda de verdade: cinco harmônicos, cada um morrendo no seu tempo. Mais volume, corda mais grossa e mais força.
 */
public final class Cord {
    public static final float W = 1600, H = 210, Y = 100, FROM = 110, TO = 1490, R = 43;
    private static final int COLS = 201, MODES = 5;
    // atravessando o vidro, de cima para baixo: posição e opacidade; a cor sai de shade()
    private static final float[] CROSS = {-1.9f, -1.12f, -1, -.72f, -.42f, -.1f, .3f, .7f, 1, 1.12f, 1.9f};
    private static final int ROWS = CROSS.length;

    private final float[] xy = new float[COLS * ROWS * 2];
    private final int[] col = new int[COLS * ROWS];
    private static final short[] INDEX = index();
    private final float[] amp = new float[MODES], phase = new float[MODES];
    private float p, vp, show, vs, still, light, kick, tick;
    private float to = -1, target;
    private int level, max = 100;
    private boolean mute;
    public int accent = 0xffffb21a;

    /** Novo volume. step: 1 ou -1 quando veio de um toque; 0 quando só mudou. */
    public void set(int level, int max, boolean mute, int step) {
        this.level = level; this.max = Math.max(1, max); this.mute = mute;
        float v = Math.max(0, Math.min(1, level / (float) this.max));
        if (to < 0 || show < .02f) { p = v; vp = 0; }
        to = v;
        target = 1;
        if (mute) return;
        float force = (20 + 34 * v) * (step < 0 ? -1 : 1), at = .069f + p * .862f;
        for (int k = 0; k < MODES; k++) {
            // a corda real responde menos nos harmônicos altos e nada onde o toque cai num nó
            float a = amp[k] * (float) Math.cos(phase[k]) + force * (float) Math.sin((k + 1) * Math.PI * at) / ((k + 1) * (k + 1) * .55f + .45f);
            amp[k] = Math.max(-(56 - k * 9), Math.min(56 - k * 9, a));
            phase[k] = 0;
        }
        kick = 1;
    }
    public void hide() { target = 0; }
    public boolean gone() { return target == 0 && show < .01f; }
    public boolean busy() {
        float a = 0;
        for (float v : amp) a += Math.abs(v);
        return a > .25f || Math.abs(target - show) > .002f || Math.abs(vs) > .01f || Math.abs(to - p) > .0004f || Math.abs(vp) > .004f || kick > .01f || Math.abs((mute ? 1 : 0) - still) > .01f;
    }

    public void step(float dt) {
        for (float left = Math.min(dt, .05f); left > 0; left -= 1 / 240f) {
            float h = Math.min(left, 1 / 240f);
            vp += ((to - p) * 210 - vp * 22) * h; p += vp * h;
            vs += ((target - show) * (target > 0 ? 150 : 120) - vs * 23) * h; show += vs * h;
        }
        for (int k = 0; k < MODES; k++) {
            phase[k] += dt * (float) (2 * Math.PI) * 2.6f * (k + 1);
            amp[k] *= (float) Math.exp(-dt * ((mute ? 9 : 1.7f) + k * .9f));
        }
        still += ((mute ? 1 : 0) - still) * Math.min(1, dt * 9);
        kick *= (float) Math.exp(-dt * 5);
        light = (light + dt * .11f) % 1;
    }

    /** Altura da corda em x (0..1). As pontas ficam presas nos lados da TV. */
    public float wave(float x) {
        float y = 0;
        for (int k = 0; k < MODES; k++) y += amp[k] * (float) (Math.cos(phase[k]) * Math.sin((k + 1) * Math.PI * x));
        return y;
    }

    public void draw(Ink ink) {
        float s = Math.max(0, Math.min(1, show));
        if (s < .01f) return;
        float bx = FROM + p * (TO - FROM), half = 2.6f + 9.5f * p * (1 - still * .7f), n = 0;
        float ball = R * s * (1 + .10f * kick);
        // a corda nasce na conta e corre para os dois lados
        float left = bx - s * (bx + 30), right = bx + s * (W + 30 - bx), by = Y + wave(bx / W) - (1 - s) * 40;
        for (int c = 0; c < COLS; c++) {
            float x = left + (right - left) * c / (COLS - 1), u = Math.max(0, Math.min(1, x / W)), y = Y + wave(u) - (1 - s) * 40;
            float d = Math.abs(x - bx), near = Math.max(0, 1 - Math.max(0, d - ball * .8f) / 95);
            // o vidro se junta na conta como líquido
            float t = x < bx ? half : 1.5f;
            t += ball * .42f * near * near * near * (x < bx ? 1 : .8f);
            float fade = s * Math.min(1, Math.max(0, (d - ball * .72f) / (ball * .2f + .1f))) * Math.min(1, Math.min(x - left, right - x) / 60 + .0f + (s > .97f ? 1 : 0));
            float glint = 1 - Math.min(1, Math.abs((x / W - light * 1.6f + .3f)) * 7);
            for (int r = 0; r < ROWS; r++) {
                int i = c * ROWS + r;
                float f = CROSS[r], off = f * t;
                if (r == 0 || r == ROWS - 1) off = Math.signum(f) * (t * 1.15f + 7);                 // sombra que some
                if (r == 1 || r == ROWS - 2) off = Math.signum(f) * (t + 1.1f);                         // borda lisa
                xy[i * 2] = x; xy[i * 2 + 1] = y + off;
                col[i] = shade(r, x < bx, fade, Math.max(0, glint), near);
            }
        }
        ink.mesh(xy, col, INDEX, COLS * ROWS, INDEX.length);

        // a conta: uma bola de vidro com a luz dentro
        float r = ball, a = s;
        int glow = blend(accent, 0xff8a8f99, still);
        ink.ball(bx, by, r * 1.75f, bx, by, alpha(0xff000000, .34f * a), alpha(0xff000000, 0));
        ink.ball(bx, by, r, bx, by - r * .35f, alpha(0xff3a3f4a, .62f * a), alpha(0xff0c0e13, .80f * a));
        ink.ball(bx, by + r * .42f, r * .56f, bx, by + r * .5f, alpha(glow, (.62f + .38f * kick) * a), alpha(glow, 0));
        ink.ring(bx - r, by - r, r * 2, r * 2, r, 2.2f, alpha(0xffffffff, .95f * a), alpha(glow, .75f * a));
        ink.ring(bx - r + 3, by - r + 3, r * 2 - 6, r * 2 - 6, r - 3, 1.2f, alpha(0xffa9d4ff, .35f * a), alpha(0xffffd2a8, .30f * a));
for (int i = 0; i < 5; i++) ink.ring(bx - r + 3 + i * 2, by - r + 3 + i * 2, (r - 3 - i * 2) * 2, (r - 3 - i * 2) * 2, r - 3 - i * 2, 2.2f, alpha(0xffffffff, .30f * (1 - i / 5f) * a), alpha(glow, .34f * (1 - i / 5f) * a));
        if (mute) ink.lines(Icons.MUTE, bx, by, .95f * s, 3.4f, alpha(0xffffffff, a));
        else { String v = String.valueOf(level); ink.text(v, bx - ink.measure(v, 35 * s, 600) / 2, by + 12.5f * s, 35 * s, 600, alpha(0xffffffff, a)); }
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
