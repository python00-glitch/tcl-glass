package br.ricardo.tv;

/** Sanfona de cartões ancorada à esquerda: o do foco abre, os próximos se comprimem e os anteriores se fecham. */
public final class Strip {
    public static final float LEFT = 812, H = 316, MID = 290, OPEN = 510, GAP = 14, CENTER = LEFT + 48 + OPEN / 2;
    private static final float[] AFTER = {OPEN, 118, 70, 44, 30, 24, 24}, BEFORE = {OPEN, 34, 0, 0};

    static float width(float d) {
        float[] w = d < 0 ? BEFORE : AFTER;
        d = Math.min(Math.abs(d), w.length - 1.001f);
        int i = (int) d;
        return w[i] + (w[i + 1] - w[i]) * (d - i);
    }

    /** Centro x e largura do cartão i com a sanfona na posição pos (que pode ser fracionária). */
    public static float[] at(int i, float pos) {
        float x = LEFT;
        for (int k = Math.max(0, (int) Math.floor(pos) - 2); k < i; k++) {
            float w = width(k - pos);
            x += w + GAP * Math.min(1, w / 30);
        }
        float w = width(i - pos);
        return new float[]{x + w / 2, w};
    }
}
