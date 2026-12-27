package br.ricardo.tv;

/** Escolhe a cor do LED a partir dos pixels do ícone (ARGB). Sem Android, para testar. */
public final class Led {
    public static int color(int[] px) {
        float[] w = new float[24], r = new float[24], g = new float[24], b = new float[24];
        float total = 0;
        int opaque = 0;
        for (int p : px) {
            if ((p >>> 24) < 128) continue;
            opaque++;
            int R = p >> 16 & 255, G = p >> 8 & 255, B = p & 255;
            int max = Math.max(R, Math.max(G, B)), d = max - Math.min(R, Math.min(G, B));
            if (max < 60 || d < max * .35f) continue;     // preto, branco e cinza não contam
            float h = max == R ? (G - B) / (float) d : max == G ? 2 + (B - R) / (float) d : 4 + (R - G) / (float) d;
            int k = ((int) Math.floor(h * 4) + 24) % 24;
            float s = d / 255f;
            w[k] += s; r[k] += R * s; g[k] += G * s; b[k] += B * s; total += s;
        }
        if (total <= opaque * .02f) return 0xffe8f0ff;    // ícone sem cor: LED branco
        int best = 0;
        for (int i = 1; i < 24; i++) if (w[i] > w[best]) best = i;
        float R = r[best] / w[best], G = g[best] / w[best], B = b[best] / w[best];
        float k = 255 / Math.max(R, Math.max(G, B));      // brilho máximo, mesma matiz
        return 0xff000000 | Math.round(R * k) << 16 | Math.round(G * k) << 8 | Math.round(B * k);
    }
}
