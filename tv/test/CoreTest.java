import br.ricardo.tv.*;

public class CoreTest {
    static void eq(int a, int b) { if (a != b) throw new AssertionError(a + " != " + b); }
    static void ok(boolean b, String m) { if (!b) throw new AssertionError(m); }
    static float[] row(int n, float x, float step) { float[] r = new float[n]; for (int i = 0; i < n; i++) r[i] = x + i * step; return r; }

    public static void main(String[] z) {
        // apps em 200, 440, ... 1400; ferramentas em 130, 230, ... 730
        Nav n = new Nav(new float[][]{row(22, 0, 0), row(6, 200, 240), row(7, 130, 100)});
        n.go(1); n.move(1, 0); n.move(1, 0); eq(n.col(), 2);            // x = 680
        n.move(0, 1); eq(n.row(), 2); eq(n.col(), 5);                   // a de baixo mais próxima, não a primeira
        n.move(0, -1); eq(n.col(), 2);                                  // volta para onde estava
        n.move(1, 0); n.move(1, 0); n.move(1, 0); eq(n.col(), 5);
        n.move(0, 1); eq(n.col(), 6); n.move(0, -1); eq(n.col(), 5);    // ida e volta pela ponta
        n.move(0, -1); eq(n.row(), 0); n.move(1, 0); n.move(1, 0); eq(n.col(), 2);
        n.move(0, 1); eq(n.col(), 4);                                   // abaixo do cartão aberto
        n.move(0, -1); eq(n.col(), 2);                                  // a sanfona lembra o filme
        Nav e = new Nav(new float[][]{{}, {}, row(2, 100, 100)});
        eq(e.row(), 2); e.move(0, -1); eq(e.row(), 2);

        for (float p = 0; p <= 5; p += .1f)
            for (int i = 0; i < 9; i++) {
                float[] a = Strip.at(i, p), b = Strip.at(i + 1, p);
                float gap = b[0] - b[1] / 2 - a[0] - a[1] / 2;
                ok(gap > -.01f && gap < Strip.GAP + .01f, "cartões sem sobreposição");
                float[] c = Strip.at(i, p + .001f);
                ok(Math.abs(c[0] - a[0]) < 2 && Math.abs(c[1] - a[1]) < 2, "sem salto " + i + " " + p);
            }

        float[] out = new float[36], none = new float[9], one = new float[9];
        one[5] = 1;
        Dock.layout(none, 6, out);
        float end = out[20] + out[22];
        Dock.layout(one, 6, out);
        ok(Math.abs(end - 1510) < .1f && Math.abs(out[20] + out[22] - 1510) < .1f, "a fileira não passa da margem: " + end);
        ok(out[22] > out[18] * 1.4f, "o foco abre");

        Motion m = new Motion(6, 9, 0);
        m.word(100, 200, 9, 1, 0, 0);
        m.focus(7); m.slide(3);
        int frames = 0;
        while (m.step(1f / 60)) ok(++frames < 400, "precisa parar para a placa descansar");
        ok(m.open[7].v > .99f && m.open[0].v < .01f && Math.abs(m.dotX.v - 100) < .5f && Math.abs(m.pos.v - 3) < .01f, "estado final");
        ok(!m.step(1f / 60), "continua parado");
        m.flood(); m.step(5); ok(m.fill.v > .95f, "a cor toma a tela"); m.drain();
        while (m.step(1f / 60)) { }
        ok(m.fill.v < .01f, "e recolhe");
        // painel: o ponto vai para a linha e volta para o fim da palavra
        m.sheet(9, 2, 0, 848, 136, 62, true);
        m.word(300, 220, 12, 0, 1, 0);
        while (m.step(1f / 60)) { }
        ok(m.sheet.v > .99f && Math.abs(m.dotX.v - 848) < .5f && Math.abs(m.dotY.v - 291) < .5f, "o ponto marca a linha");
        m.closeSheet();
        while (m.step(1f / 60)) { }
        ok(m.sheet.v < .01f && Math.abs(m.dotX.v - 300) < .5f, "e volta para a palavra");
        Motion m2 = new Motion(6, 9, 1); m2.keep(m); ok(m2.dotX.to == 300, "continua ao refazer os botões");
        new Motion(0, 0, -1).focus(-1);

        ok((Led.color(new int[]{0xffff0000, 0xffffffff, 0xffe50914}) >> 16 & 255) == 255, "vermelho");
        eq(Led.color(new int[]{0xff000000, 0xffffffff}), 0xffe8f0ff);
        System.out.println("OK, parou em " + frames + " quadros");
    }
}
