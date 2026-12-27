package br.ricardo.tv;

/** As contas da abertura que valem para a tela inteira ou para um arco inteiro. Sem Android, para testar. */
public final class Opening {
    public static final float END = 2.7f;
    public static final int GRID = 32;                   // arcos por lado na textura; a tela usa os do meio
    public final byte[] cells = new byte[GRID * GRID * 4];
    public float open, zoom, base, halfX, halfY, radius, dive, scale, into, size, fade, thick;

    private static float ease(float a, float b, float x) { x = Math.max(0, Math.min(1, (x - a) / (b - a))); return x * x * (3 - 2 * x); }
    private static float fract(float x) { return x - (float) Math.floor(x); }
    /** O mesmo sorteio em toda abertura: o desenho dos arcos é sempre este. */
    static float hash(float x, float y) {
        x = fract(x * .1031f); y = fract(y * .1130f);
        float d = x * (y + 33.33f) + y * (x + 33.33f);
        x += d; y += d;
        return fract((x + y) * x);
    }

    public void at(float t) {
        open = ease(.50f, .92f, t);
        float wide = ease(.86f, 1.22f, t);
        dive = Math.max(0, Math.min(1, (t - 1.72f) / .92f));
        open += .10f * (float) Math.sin(Math.max(0, Math.min(1, (t - .72f) / .5f)) * 3.14159f);
        scale = (float) Math.exp(dive * dive * 3.3);
        zoom = 1.3f - .3f * ease(0, 1.8f, t);
        base = .80f - .60f * ease(.55f, 1.15f, t);
        halfX = (135 + 345 * wide) * open * scale + .001f;
        halfY = radius = 135 * open * scale;
        thick = Math.max(.001f, Math.min(radius * .8f, 74 * (float) Math.sqrt(scale)));
        into = ease(.10f, .52f, dive);
        size = 1 - .42f * (1 - dive) * (1 - dive);
        fade = t < .98f ? 0 : 1 - ease(.16f, .46f, dive);
        for (int j = 9; j < GRID - 9; j++)               // só os arcos que cabem na tela
            for (int i = 4; i < GRID - 4; i++) {
                int n = (j * GRID + i) * 4, x = i - GRID / 2, y = j - GRID / 2;
                float t0 = .35f + .9f * hash(x + 7, y + 7), r = (float) Math.hypot(x + .5, y + .5) * 100;
                double a = ((hash(x, y) >= .5f ? 1 : 0) + ease(t0, t0 + .4f, t) * (hash(x + 3, y + 3) >= .4f ? 1 : 0)) * Math.PI / 2;
                float grow = Math.max(0, Math.min(1, (t * 1500 - r) / 260)), z = (r - (t - .30f) * 1000) / 170;
                // 0 a 254, com 127 no meio: assim 0, 1 e -1 são exatos e os arcos parados se encontram
                cells[n] = (byte) Math.round((Math.cos(a) + 1) * 127);
                cells[n + 1] = (byte) Math.round((Math.sin(a) + 1) * 127);
                cells[n + 2] = (byte) Math.round(grow * (2 - grow) * 255);
                cells[n + 3] = (byte) Math.round(Math.exp(-z * z) * 255);
            }
    }
}
