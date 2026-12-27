package br.ricardo.tv;

/**
 * O que se mexe quando nada acontece: gestos curtos do ponto e uma onda lenta nos pontos do fundo.
 * Depois de MINUTES sem uso, os textos e botões somem e fica só um mar de pontos, desenhado poucas vezes por segundo.
 */
public final class Life {
    static final float MINUTES = 3, PAUSE = .55f;
    private static final float[] SECONDS = {.62f, .55f, .8f, .8f};      // pulo, batida, espiada, gelatina
    /** Deslocamento e achatamento do ponto, em raios; força (0..1) e posição da onda. */
    public float dx, dy, sx = 1, sy = 1, amp, drift, sea;
    private float t, left = MINUTES * 60, calm;
    private int gesture;

    public void step(float dt, boolean busy, boolean on) {
        left = busy ? MINUTES * 60 : Math.max(0, left - dt);
        boolean live = on && left > 0;
        amp += ((on ? 1 : 0) - amp) * Math.min(1, dt * 1.6f);
        if (!on && amp < .01f) amp = 0;
        drift = (drift + dt * (sea > .5f ? 70 : 170)) % 1e5f;
        sea = Math.max(0, Math.min(1, sea + (on && left <= 0 ? dt / 2.5f : -dt / .45f)));
        calm += ((live && !busy ? 1 : 0) - calm) * Math.min(1, dt * (busy ? 14 : 4));
        if (!live && calm < .01f) calm = 0;
        if (busy) t = -.6f; else t += dt;
        if (t >= SECONDS[gesture] + PAUSE) { t = 0; gesture = (gesture + 1) % SECONDS.length; }
        dx = dy = 0;
        sx = sy = 1;
        float u = t / SECONDS[gesture];
        if (u > 0 && u < 1) pose(u);
        dx *= calm; dy *= calm;
        sx = 1 + (sx - 1) * calm; sy = 1 + (sy - 1) * calm;
    }

    private void pose(float u) {
        float pi = (float) Math.PI, s;
        switch (gesture) {
            case 0:                                              // agacha, pula e amassa ao cair
                if (u < .2f) s = -(float) Math.sin(u / .2f * pi / 2) * .24f;
                else if (u < .72f) {
                    float k = (u - .2f) / .52f, in = Math.min(1, k * 4), out = Math.min(1, (1 - k) * 4);
                    dy = -1.5f * 4 * k * (1 - k) + .24f * (1 - in);
                    s = (.2f * Math.abs(1 - 2 * k) * in - .24f * (1 - in)) * out;
                }
                else { float k = (u - .72f) / .28f; s = -.26f * (float) (Math.sin(k * pi) * (1 - k * .4)); }
                sy = 1 + s; sx = 1 - s * .8f;
                if (u < .2f || u >= .72f) dy = 1 - sy;                     // o pé fica no chão
                break;
            case 1:                                              // duas batidas
                s = .24f * bump(u, .22f, .14f) + .15f * bump(u, .58f, .16f);
                sx = sy = 1 + s;
                break;
            case 2:                                              // espia para um lado e para o outro
                dx = .55f * (float) (Math.sin(u * 2 * pi) * Math.sin(u * pi));
                sx = 1 + .16f * (float) Math.abs(Math.cos(u * 2 * pi) * Math.sin(u * pi)); sy = 2 - sx;
                break;
            default:                                             // gelatina
                s = .24f * (float) (Math.sin(u * 6 * pi) * (1 - u) * (1 - u));
                sx = 1 + s; sy = 1 - s;
        }
    }
    private static float bump(float u, float at, float w) { float x = Math.abs(u - at) / w; return x >= 1 ? 0 : (1 - x * x) * (1 - x * x); }

    /** Mexeram no controle. */
    public void touch() { left = MINUTES * 60; }

    /** Ainda há algo para desenhar? */
    public boolean moving(boolean on) { return on || amp > 0 || calm > 0 || sea > 0; }
}
