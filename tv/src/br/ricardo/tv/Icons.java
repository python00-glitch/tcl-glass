package br.ricardo.tv;

/** Desenhos de linha dos painéis, numa caixa de mais ou menos 44x44 com o centro em 0,0. */
final class Icons {
    static final float[][] MUTE = {{-18, -6, -10, -6, 0, -15, 0, 15, -10, 6, -18, 6, -18, -6}, {8, -6, 20, 6}, {20, -6, 8, 6}};
    static final float[][] SOUND = {{-20, -6, -12, -6, -2, -15, -2, 15, -12, 6, -20, 6, -20, -6}, arc(-2, 0, 11, -45, 45), arc(-2, 0, 20, -45, 45)};
    static final float[][] TIMER = {arc(0, 0, 19, 0, 360), {0, -11, 0, 1, 8, 6}};
    static final float[][] HDMI = {{-19, -10, 19, -10, 19, 2, 12, 10, -12, 10, -19, 2, -19, -10}, {-10, -3, 10, -3}};
    static final float[][] WIFI = {arc(0, 14, 28, -135, -45), arc(0, 14, 18, -135, -45), arc(0, 14, 7, -135, -45)};
    static final float[][] APPS = {{-19, -8, 9, -8, 9, 16, -19, 16, -19, -8}, {-10, -16, 18, -16, 18, 8}};
    static final float[][] RECENT = {{-11, -16, 11, -16, 11, 16, -11, 16, -11, -16}, {-20, -10, -20, 10}, {20, -10, 20, 10}};
    static final float[][] PICTURE = {{-20, -13, 20, -13, 20, 13, -20, 13, -20, -13}, {-20, 8, -7, -3, 2, 5, 9, -1, 20, 8}, arc(10, -6, 2.5f, 0, 360)};
    static final float[][] TUNE = {{-19, -10, 1, -10}, {13, -10, 19, -10}, arc(7, -10, 5.5f, 0, 360), {-19, 10, -13, 10}, {-1, 10, 19, 10}, arc(-7, 10, 5.5f, 0, 360)};
    static final float[][] POWER = {arc(0, 2, 18, -52, 232), {0, -19, 0, -3}};

    static float[] arc(float x, float y, float r, float from, float to) {
        int n = Math.max(6, Math.round((to - from) / 14));
        float[] out = new float[n * 2 + 2];
        for (int i = 0; i <= n; i++) {
            double a = Math.toRadians(from + (to - from) * i / n);
            out[i * 2] = x + r * (float) Math.cos(a);
            out[i * 2 + 1] = y + r * (float) Math.sin(a);
        }
        return out;
    }
}
