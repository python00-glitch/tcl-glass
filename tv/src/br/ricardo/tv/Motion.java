package br.ricardo.tv;

/** Todo o movimento da tela, com molas (sem Android, para poder testar). Coordenadas em 1600x900. */
public final class Motion {
    public static final class Spring {
        public float v, vel, to;
        void step(float dt, float k, float c) {
            for (float t = dt; t > 0; t -= 1f / 240) {
                float h = Math.min(t, 1f / 240);
                vel += ((to - v) * k - vel * c) * h;
                v += vel * h;
            }
        }
        void snap() { v = to; vel = 0; }
        void jump(float x) { v = to = x; vel = 0; }
        boolean busy(float eps) { return Math.abs(to - v) > eps || Math.abs(vel) > eps * 10; }
    }

    public final int n, apps;
    /** x, y, largura, altura de cada botão agora. */
    public final float[] rects;
    public final Spring[] open, led;
    /** Gota de vidro entre os botões: a frente corre e a cauda atrasa. */
    public final Spring[] lead = springs(4), tail = springs(4);
    /** O ponto: posição, raio e cor. */
    public final Spring dotX = new Spring(), dotY = new Spring(), dotR = new Spring();
    public final Spring[] color = springs(3);
    public final Spring pos = new Spring(), on = new Spring(), fill = new Spring();
    /** Painel: aberto (0..1), rolagem e linha escolhida (em linhas), quantas linhas ele mostra. */
    public final Spring sheet = new Spring(), scroll = new Spring(), sel = new Spring(), lines = new Spring();
    private float homeX, homeY, homeR;        // o fim da palavra, para onde o ponto volta
    public float wave = 1, word = 1, press = 1, run = 1, reveal = 1;   // 0..1; 1 = terminou
    public float atX = Strip.CENTER, atY = Strip.MID, fillX = 800, fillY = 450;
    public int focus = -1;           // -1 = o foco está na sanfona
    public boolean lite;
    private final float[] goal, gate;

    public Motion(int apps, int n, int focused) {
        this.n = n;
        this.apps = apps;
        rects = new float[n * 4];
        goal = new float[n * 4];
        gate = new float[n];
        open = springs(n);
        led = springs(n);
        focus(focused);
        for (int i = 0; i < n; i++) { open[i].snap(); led[i].snap(); }
        for (int i = 0; i < 4; i++) { lead[i].snap(); tail[i].snap(); }
        on.snap();
        layout();
    }

    private static Spring[] springs(int n) {
        Spring[] s = new Spring[n];
        for (int i = 0; i < n; i++) s[i] = new Spring();
        return s;
    }

    private void layout() {
        for (int i = 0; i < n; i++) gate[i] = open[i].v;
        Dock.layout(gate, apps, rects);
    }

    public void focus(int i) {
        int old = focus;
        focus = n == 0 ? -1 : i;
        for (int k = 0; k < n; k++) { open[k].to = led[k].to = gate[k] = k == focus ? 1 : 0; }
        Dock.layout(gate, apps, goal);
        on.to = focus < 0 ? 1 : 0;
        wave = 0;
        run = 0;
        if (focus < 0) { atX = Strip.CENTER; atY = Strip.MID; return; }
        float w = goal[i * 4 + 2], h = goal[i * 4 + 3];
        atX = goal[i * 4] + w / 2;
        atY = goal[i * 4 + 1] + h / 2;
        float[] to = {atX, atY, w / 2 + 7, h / 2 + 7};
        for (int k = 0; k < 4; k++) { lead[k].to = tail[k].to = to[k]; if (old < 0) { lead[k].snap(); tail[k].snap(); } }
    }

    /** Continua de onde a tela anterior parou (quando os botões são refeitos). */
    public void keep(Motion o) {
        Spring[] a = {o.dotX, o.dotY, o.dotR, o.color[0], o.color[1], o.color[2], o.fill, o.sheet, o.scroll, o.sel, o.lines},
                b = {dotX, dotY, dotR, color[0], color[1], color[2], fill, sheet, scroll, sel, lines};
        for (int i = 0; i < a.length; i++) { b[i].v = a[i].v; b[i].to = a[i].to; b[i].vel = a[i].vel; }
        reveal = o.reveal; word = o.word; fillX = o.fillX; fillY = o.fillY;
        homeX = o.homeX; homeY = o.homeY; homeR = o.homeR;
    }

    public void slide(int card) { pos.to = card; wave = 0; }

    /** Palavra nova na tela: as letras entram e o ponto voa para o fim dela. */
    public void word(float x, float y, float r, float red, float green, float blue) {
        word = 0;
        homeX = x; homeY = y; homeR = r;
        if (sheet.to == 0) { dotX.to = x; dotY.to = y; dotR.to = r; }
        color[0].to = red; color[1].to = green; color[2].to = blue;
        if (dotR.v == 0) { dotX.snap(); dotY.jump(y - 420); dotY.to = y; dotR.snap(); for (Spring s : color) s.snap(); }
    }

    /** O ponto sai da palavra e marca a linha escolhida do painel. */
    public void sheet(int count, int row, float first, float x, float top, float height, boolean jump) {
        boolean opening = sheet.to == 0;
        sheet.to = 1;
        lines.to = count;
        sel.to = row;
        scroll.to = first;
        if (opening || jump) { sel.snap(); scroll.snap(); }
        if (opening) lines.snap();
        dotX.to = x; dotY.to = top + (row - first + .5f) * height; dotR.to = 6.5f;
        run = 0;
    }
    public void closeSheet() { if (sheet.to == 0) return; sheet.to = 0; dotX.to = homeX; dotY.to = homeY; dotR.to = homeR; }
    /** O ponto respira com a voz. */
    public void pulse(float level) { dotR.to = homeR * (1 + 1.5f * level); }

    public void click() { press = 0; wave = 0; }

    /** A cor do app toma a tela antes de ele abrir. */
    public void flood() { fillX = atX; fillY = atY; fill.jump(0); fill.to = 1; }
    /** De volta do app: a cor recolhe para o botão. */
    public void drain() { if (fill.to == 1) { fill.jump(1); fill.to = 0; } }

    private static float run(float v, float dt, float seconds) { return Math.min(1, v + dt / seconds); }

    /** Avança o tempo; devolve false quando tudo parou (a placa de vídeo pode descansar). */
    public boolean step(float dt) {
        if (lite) dt *= 1.6f;         // no modo leve, tudo termina antes
        boolean busy = wave < 1 || word < 1 || press < 1 || run < 1 || reveal < 1;
        for (int i = 0; i < n; i++) {
            open[i].step(dt, 230, 23);
            led[i].step(dt, 140, 22);
            busy |= open[i].busy(.002f) | led[i].busy(.004f);
        }
        for (int i = 0; i < 4; i++) {
            lead[i].step(dt, 420, 33);
            tail[i].step(dt, 130, 20);
            busy |= lead[i].busy(.3f) | tail[i].busy(.3f);
        }
        dotX.step(dt, 95, 15);
        dotY.step(dt, 150, 15);
        dotR.step(dt, 120, 18);
        busy |= dotX.busy(.2f) | dotY.busy(.2f) | dotR.busy(.1f);
        for (Spring s : color) { s.step(dt, 90, 19); busy |= s.busy(.004f); }
        pos.step(dt, 170, 24);
        on.step(dt, 160, 24);
        fill.step(dt, 90, 19);
        sheet.step(dt, 150, 23);
        lines.step(dt, 170, 24);
        sel.step(dt, 330, 31);
        scroll.step(dt, 210, 28);
        busy |= sheet.busy(.003f) | lines.busy(.01f) | sel.busy(.004f) | scroll.busy(.004f);
        busy |= pos.busy(.002f) | on.busy(.005f) | fill.busy(.003f);
        wave = run(wave, dt, 1.15f);
        word = run(word, dt, .62f);
        press = run(press, dt, .45f);
        run = run(run, dt, 1.3f);
        reveal = run(reveal, dt, .9f);
        layout();
        return busy;
    }
}
