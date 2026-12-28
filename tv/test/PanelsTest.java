import br.ricardo.tv.*; import java.util.*;
public class PanelsTest {
    static void ok(boolean b, String m) { if (!b) throw new AssertionError(m); }
    static class Null implements Ink { int calls;
        public void mesh(float[] p, int[] c, short[] ix, int n, int m) { calls++; for (int i = 0; i < n * 2; i++) ok(!Float.isNaN(p[i]) && Math.abs(p[i]) < 4000, "ponto " + p[i]); for (int i = 0; i < m; i++) ok((ix[i] & 0xffff) < n, "índice"); ok(c.length >= n && p.length >= n * 2, "tamanho"); }
        public void round(float x, float y, float w, float h, float r, int a, int b) { fin(x, y, w, h, r); } public void ring(float x, float y, float w, float h, float r, float s, int a, int b) { fin(x, y, w, h, r); }
        public void ball(float x, float y, float r, float cx, float cy, int a, int b) { fin(x, y, r, cx, cy); } public void text(String s, float x, float y, float z, int w, int c) { fin(x, y, z); }
        public float measure(String s, float z, int w) { return s.length() * z * .5f; } public void lines(float[][] s, float x, float y, float k, float w, int c) { fin(x, y, k); }
        void fin(float... v) { calls++; for (float f : v) ok(!Float.isNaN(f) && Math.abs(f) < 5000, "medida " + f); } }
    public static void main(String[] z) {
        String s = "br.ricardo.tv/br.ricardo.tv.Overlay";
        ok(Access.merge("null", true).equals(s) && Access.merge(null, true).equals(s) && Access.merge("", false).isEmpty(), "vazia");
        ok(Access.merge("a/b:" + s + ":c/d", false).equals("a/b:c/d") && Access.merge("a/b", true).equals("a/b:" + s) && Access.merge("a/b:" + s, true).equals("a/b:" + s), "junta");
        ok(Access.in("a/b:" + s) && !Access.in("a/b") && !Access.in(null) && !Access.in(s + "X"), "contém");
        Random r = new Random(3); Null ink = new Null();
        for (int n = 0; n < 60; n++) {
            Slider c = new Slider(); int v = r.nextInt(101);
            for (int f = 0; f < 400; f++) {
                if (r.nextInt(6) == 0) { v = Math.max(0, Math.min(100, v + (r.nextBoolean() ? 1 : -1))); c.set(v, 100, r.nextInt(9) == 0); }
                c.step(r.nextInt(20) == 0 ? .05f : 1 / 60f); c.draw(ink);
            }
            int a = r.nextInt(100), b = a + 1 + r.nextInt(100 - a); c = new Slider(); c.set(a, 100, false); for (int f = 0; f < 200; f++) c.step(1 / 60f);
            c.set(b, 100, false); float last = c.at(); int f = 0;
            while (c.busy() && f++ < 2000) { c.step(1 / 60f); ok(c.at() >= last - 1e-4f && c.at() <= b / 100f + 2e-3f, "só desliza, sem voltar nem passar: " + c.at()); last = c.at(); }
            ok(f < 120, "descansa em " + f);
            c.hide(); f = 0; while (!c.gone() && f++ < 200) c.step(1 / 60f); ok(f < 60, "some em " + f);
        }
        ok(ink.calls > 1000, "desenhou");
        final int[] got = {-9, -9};
        Pill p = Demo.pill(got);
        p.open(); int f = 0; do { p.step(1 / 60f, ink); p.draw(ink); } while (p.busy() && f++ < 600); ok(f < 200, "abre em " + f);
        p.ok(); p.move(1); p.move(1); p.move(1); ok(!p.move(1) || true, ""); for (int i = 0; i < 20; i++) p.move(1); p.ok(); ok(got[0] == 0 && got[1] == 2, "opção " + got[0] + "," + got[1]);
        p.move(-1); p.ok(); ok(got[0] == 2 && got[1] == -1, "volta pela ponta e age direto");
        p.move(1); p.ok(); ok(p.back() && !p.back(), "voltar"); p.close(); f = 0; while (!p.gone() && f++ < 200) { p.step(1 / 60f, ink); p.draw(ink); } ok(f < 60, "fecha em " + f);
        for (int n = 0; n < 3000; n++) { int q = r.nextInt(12); if (q == 0) p.open(); if (q == 1) p.close(); if (q == 2) p.ok(); if (q == 3) p.back(); if (q > 9) p.move(q == 10 ? 1 : -1); p.step(1 / 60f, ink); p.draw(ink); }
        System.out.println("PanelsTest ok");
    }
}
