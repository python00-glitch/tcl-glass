package br.ricardo.tv;

/** O que os painéis precisam para se desenhar. Na TV é o Canvas; no computador, a prévia usa o mesmo desenho. Medidas em 1600 de largura. */
public interface Ink {
    /** Malha de triângulos com uma cor por ponto: a placa mistura as cores, então o vidro sai de graça. */
    void mesh(float[] xy, int[] color, short[] index, int points, int indices);
    void round(float x, float y, float w, float h, float r, int top, int bottom);
    void ring(float x, float y, float w, float h, float r, float stroke, int top, int bottom);
    /** Círculo com a cor indo do centro (cx, cy) até a borda. */
    void ball(float x, float y, float r, float cx, float cy, int inner, int outer);
    void text(String s, float x, float y, float size, int weight, int color);
    /** Imagem com cantos redondos; false se ainda não chegou. */
    boolean image(String key, float x, float y, float w, float h, float r, float alpha);
    float measure(String s, float size, int weight);
    void lines(float[][] strokes, float x, float y, float scale, float width, int color);
}
