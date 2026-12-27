package br.ricardo.tv;

/** Foco por linhas. Ao trocar de linha, vai para o que está logo acima ou abaixo de onde você estava. */
public final class Nav {
    private final float[][] centers;      // centro x de cada item; a linha 0 (sanfona) lembra a própria posição
    private final int[] cols;
    private int row;
    private float x;                      // coluna "de verdade": só muda quando você anda para os lados

    public Nav(float[][] centers) {
        this.centers = centers;
        cols = new int[centers.length];
        while (row < centers.length - 1 && centers[row].length == 0) row++;
        aim();
    }
    private void aim() { x = row == 0 ? Strip.CENTER : centers[row].length == 0 ? 0 : centers[row][cols[row]]; }

    public void move(int dx, int dy) {
        for (int r = row + dy; dy != 0 && r >= 0 && r < centers.length; r += dy)
            if (centers[r].length > 0) {
                row = r;
                if (r > 0) {
                    int best = 0;
                    for (int i = 1; i < centers[r].length; i++)
                        if (Math.abs(centers[r][i] - x) < Math.abs(centers[r][best] - x)) best = i;
                    cols[r] = best;
                }
                break;
            }
        if (dx != 0) { set(row, cols[row] + dx); aim(); }
    }
    /** Põe a coluna de uma linha (sem mudar de linha), dentro do limite. */
    public void set(int r, int col) { cols[r] = Math.max(0, Math.min(centers[r].length - 1, col)); if (r == row) aim(); }
    public void go(int r) { if (r >= 0 && r < centers.length && centers[r].length > 0) { row = r; aim(); } }
    public int row() { return row; }
    public int col() { return cols[row]; }
    public int col(int r) { return cols[r]; }
}
