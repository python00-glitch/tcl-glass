package br.ricardo.tv;

/** Fileiras de botões: o do foco se alarga e empurra os vizinhos. Medidas em 1600x900. */
public final class Dock {
    public static final int LEFT = 90, WIDTH = 1420, GAP = 14, APPS_Y = 536, APPS_H = 128, TOOLS_Y = 706, TOOLS_H = 64, TOOL_W = 84;
    private Dock() { }

    /** Largura de um app sem foco: é a medida do desenho dentro dele. */
    public static float appWidth(int apps) { return apps == 0 ? 0 : Math.min(260, (WIDTH - GAP * (apps - 1)) / (apps + .5f)); }

    /** Retângulos (x, y, largura, altura) com o quanto cada botão está aberto (0..1). */
    public static void layout(float[] open, int apps, float[] out) {
        float w = appWidth(apps), x = LEFT;
        // a fileira inteira tem sempre a mesma largura quando algum app está aberto; em repouso, divide por igual
        float sum = 0;
        for (int i = 0; i < apps; i++) sum += 1 + .5f * open[i];
        float room = Math.min(WIDTH, w * (apps + .5f) + GAP * (apps - 1)) - GAP * (apps - 1);
        for (int i = 0; i < open.length; i++) {
            boolean app = i < apps;
            if (i == apps) x = LEFT;
            float width = app ? room * (1 + .5f * open[i]) / sum : TOOL_W + 44 * open[i];
            out[i * 4] = x;
            out[i * 4 + 1] = app ? APPS_Y : TOOLS_Y;
            out[i * 4 + 2] = width;
            out[i * 4 + 3] = app ? APPS_H : TOOLS_H;
            x += width + GAP;
        }
    }
}
