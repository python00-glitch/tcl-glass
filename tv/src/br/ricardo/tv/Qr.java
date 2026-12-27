package br.ricardo.tv;

/** QR Code versão 3, correção L (até 53 letras): o bastante para um endereço da rede de casa. Sem Android, para testar. */
public final class Qr {
    public static final int SIZE = 29;
    private Qr() { }

    public static boolean[][] encode(String text) {
        byte[] in = text.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        if (in.length > 53) throw new IllegalArgumentException("endereço longo demais");
        int[] data = new int[70];
        int bits = 0;
        int[][] head = {{4, 4}, {in.length, 8}};
        for (int[] h : head) for (int i = h[1] - 1; i >= 0; i--, bits++) if ((h[0] >> i & 1) != 0) data[bits / 8] |= 128 >> bits % 8;
        for (byte b : in) for (int i = 7; i >= 0; i--, bits++) if ((b >> i & 1) != 0) data[bits / 8] |= 128 >> bits % 8;
        bits = Math.min(440, bits + 4);
        for (int i = (bits + 7) / 8, k = 0; i < 55; i++, k++) data[i] = k % 2 == 0 ? 0xec : 0x11;
        // Reed-Solomon, 15 bytes de correção
        int[] g = new int[16];
        g[0] = 1;
        int root = 1;
        for (int i = 0; i < 15; i++, root = mul(root, 2))
            for (int j = i + 1; j > 0; j--) g[j] ^= mul(g[j - 1], root);
        int[] r = new int[70];
        System.arraycopy(data, 0, r, 0, 55);
        for (int i = 0; i < 55; i++) { int f = r[i]; for (int j = 0; j <= 15; j++) r[i + j] ^= mul(g[j], f); }
        System.arraycopy(r, 55, data, 55, 15);

        boolean[][] m = new boolean[SIZE][SIZE], fixed = new boolean[SIZE][SIZE];
        finder(m, fixed, 0, 0); finder(m, fixed, SIZE - 7, 0); finder(m, fixed, 0, SIZE - 7);
        for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) put(m, fixed, 22 + x, 22 + y, Math.max(Math.abs(x), Math.abs(y)) != 1);
        for (int i = 8; i < SIZE - 8; i++) { put(m, fixed, i, 6, i % 2 == 0); put(m, fixed, 6, i, i % 2 == 0); }
        // formato: correção L, máscara 0
        int f = 1 << 3, rem = f;
        for (int i = 0; i < 10; i++) rem = rem << 1 ^ (rem >> 9) * 0x537;
        int fmt = (f << 10 | rem) ^ 0x5412;
        for (int i = 0; i < 15; i++) {
            boolean b = (fmt >> i & 1) != 0;
            if (i < 6) put(m, fixed, 8, i, b); else if (i < 8) put(m, fixed, 8, i + 1, b); else if (i == 8) put(m, fixed, 7, 8, b); else put(m, fixed, 14 - i, 8, b);
            if (i < 8) put(m, fixed, SIZE - 1 - i, 8, b); else put(m, fixed, 8, SIZE - 15 + i, b);
        }
        put(m, fixed, 8, SIZE - 8, true);
        int n = 0;
        for (int right = SIZE - 1; right > 0; right -= 2) {
            if (right == 6) right = 5;
            for (int v = 0; v < SIZE; v++) for (int j = 0; j < 2; j++) {
                int x = right - j, y = (right + 1 & 2) == 0 ? SIZE - 1 - v : v;
                if (fixed[y][x]) continue;
                boolean b = n < 560 && (data[n / 8] >> 7 - n % 8 & 1) != 0;
                n++;
                m[y][x] = b ^ (x + y) % 2 == 0;
            }
        }
        return m;
    }

    private static void put(boolean[][] m, boolean[][] fixed, int x, int y, boolean on) { m[y][x] = on; fixed[y][x] = true; }
    private static void finder(boolean[][] m, boolean[][] fixed, int x0, int y0) {
        for (int y = -1; y <= 7; y++) for (int x = -1; x <= 7; x++) {
            int X = x0 + x, Y = y0 + y, d = Math.max(Math.abs(x - 3), Math.abs(y - 3));
            if (X >= 0 && Y >= 0 && X < SIZE && Y < SIZE) put(m, fixed, X, Y, d != 2 && d != 4);
        }
    }
    private static int mul(int a, int b) {
        int p = 0;
        for (; b > 0; b >>= 1) { if ((b & 1) != 0) p ^= a; a <<= 1; if (a > 255) a ^= 0x11d; }
        return p;
    }
}
