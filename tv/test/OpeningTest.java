import br.ricardo.tv.Opening;
public class OpeningTest {
    static void ok(boolean b, String m) { if (!b) throw new AssertionError(m); }
    public static void main(String[] z) {
        Opening o = new Opening(); int rest = 0;
        o.at(2.5f);
        for (int j = 9; j < 23; j++) for (int k = 4; k < 28; k++) { int i = (j * 32 + k) * 4, c = o.cells[i] & 255, s = o.cells[i + 1] & 255; if ((c == 0 || c == 127 || c == 254) && (s == 0 || s == 127 || s == 254)) rest++; }
        ok(rest == 14 * 24, "arcos parados precisam estar em ângulo reto: " + rest);
        o.at(2.699f); ok(o.halfX > 800 + 159 && o.halfY > 450 + 159 && o.into == 1 && Math.abs(o.size - 1) < 1e-3, "termina exatamente na tela inicial");
        long t = System.nanoTime(); for (int i = 0; i < 2000; i++) o.at(i * .00135f);
        System.out.println("OK, contas por quadro: " + (System.nanoTime() - t) / 2000 / 1000 + " µs neste computador");
    }
}
