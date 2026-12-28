package br.ricardo.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * Anima na velocidade do painel enquanto algo se move. Em repouso, desenha só 30 vezes por segundo para o ponto e a onda
 * (Life) e, sem uso por alguns minutos, deixa só o mar de pontos, a 15 quadros. Se a TV não acompanhar, reduz a refração sozinha.
 */
final class GlassView extends GLSurfaceView implements GLSurfaceView.Renderer {
    static final int TOP = 0, HUD = 1, CODE = 2;                           // faixas de texto
    private static final float[][] AT = {{0, 0, 1600, 100}, {0, 798, 1600, 44}, {90, 486, 270, 270}};
    private static final int SOFT = 160;                         // cópia minúscula: o fosco do painel
    private static final int SMALL = 640;                        // cópia pequena do fundo, só para a borda do vidro

    final Screen screen;
    final int renderWidth;
    volatile float fps;
    volatile int level;           // 0 a 2: camada do vidro com menos pontos (textos sempre nítidos); 3: vidro sem refração
    private static final int[] WIDTHS = {1280, 1120, 960};
    private volatile long moved;  // último quadro em movimento
    private final float period;   // segundos entre quadros do painel
    private final Runnable tooSlow;

    // usados apenas na thread do desenho
    private Scene scene;
    private final Bitmap[] strips = new Bitmap[3];
    private final int[] stripTex = new int[3];
    private Bitmap[] cards = new Bitmap[0];
    private int[] cardTex = new int[0], artTex = new int[0];
    private Screen.Word word;
    private int wordTex, oldTex;
    private Bitmap[] rows = new Bitmap[0];
    private int[] rowTex = new int[0];
    private boolean[] rowNew = new boolean[0], cardNew = new boolean[0];
    private final int[] plain = new int[2];               // cartão ainda sem imagem, em fundo escuro e claro
    private int heavyTex, heavyFbo, heavyW, fine;      // camada do vidro; largura do que está sendo desenhado
    private float way = 1;                             // -1 ao desenhar em textura
    private long born;
    private int slowRuns;
    boolean pinned;                                    // a pessoa escolheu a resolução: não mudar
    private int hazeTex, hazeFbo, softTex, softFbo, blankTex, gridTex, gridFbo;
    private Motion motion;
    private Theme theme = Theme.BLACK, before = Theme.BLACK;
    private float fromX = 800, fromY = 450;
    private Gl start, text, tent, cell, img, glass, card, bg, letters, dot, sheet, blur;
    private int smallTex, fbo, width, tick, shown, slowCount;
    private long last;
    private float slowSum, spanSum;
    private boolean ready, lite;
    private final Life life = new Life();
    private volatile boolean alive = true;
    private float intro = -1;                // segundos da abertura; -1 = não está tocando
    private boolean small;                   // abertura desenhada em 2/3 do tamanho
    private boolean seen;                    // a tela inicial já foi fotografada para o mergulho
    private int logoTex, homeTex, homeFbo, cellTex, midTex, midFbo, out;
    private final Opening op = new Opening();
    private final ByteBuffer cells = ByteBuffer.allocateDirect(Opening.GRID * Opening.GRID * 4);
    private long began;                      // a abertura segue o relógio da música: se um quadro atrasa, ela pula, não arrasta
    private int beats;
    private Runnable sing;
    private Bitmap logo;
    volatile boolean asleep;                 // só o mar de pontos na tela
    private int rest;                        // quadros desde que tudo parou
    private volatile boolean still;           // um painel de vidro está por cima: a placa fica toda para ele
    private final Runnable next = new Runnable() { @Override public void run() { if (!still) requestRender(); } };
    void still(boolean on) { if (still == on) return; still = on; if (!on) onGl(new Runnable() { @Override public void run() { } }); }
    private FloatBuffer quad;

    GlassView(Context ctx, int renderWidth, float hz, Runnable tooSlow) {
        super(ctx);
        this.renderWidth = renderWidth;
        this.tooSlow = tooSlow;
        period = 1f / Math.max(24, hz);
        small = ctx.getSharedPreferences("tela", 0).getBoolean("intro_small", false);
        screen = new Screen(ctx, renderWidth);
        setEGLContextClientVersion(2);
        setEGLConfigChooser(false);              // nada aqui usa profundidade
        getHolder().setFixedSize(renderWidth, renderWidth * 9 / 16);
        setRenderer(this);
        setPreserveEGLContextOnPause(true);      // voltar de um app é instantâneo
        setRenderMode(RENDERMODE_WHEN_DIRTY);
    }

    private interface Change { void on(Motion m); }

    private void onGl(final Runnable r) {
        jobs.add(r);
        if (!still) requestRender();
    }
    /**
     * Pedidos da tela, feitos no começo do quadro seguinte. Não pode ser queueEvent: ao voltar de um app ele roda antes de
     * a placa ter uma superfície, e os ícones enviados nessa hora ficavam pretos.
     */
    private final java.util.concurrent.ConcurrentLinkedQueue<Runnable> jobs = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private int budget;                    // pontos de imagem que ainda cabem neste quadro
    private boolean waiting;               // sobrou imagem para o próximo
    private boolean fits(Bitmap b) {
        if (budget <= 0) { waiting = true; return false; }
        budget -= b.getWidth() * b.getHeight();
        return true;
    }
    private void move(final Change c) { onGl(new Runnable() { @Override public void run() { if (motion != null) c.on(motion); } }); }

    @Override public void onResume() { super.onResume(); move(new Change() { @Override public void on(Motion m) { m.drain(); } }); }

    /** Troca o modo: a cor nova se abre a partir do botão em foco. */
    void look(final Theme t, final boolean liteGlass) {
        onGl(new Runnable() {
            @Override public void run() {
                lite = liteGlass;
                if (t == theme) return;
                before = theme;
                theme = t;
                if (motion != null) { fromX = motion.atX; fromY = motion.atY; motion.reveal = 0; }
                else before = t;
            }
        });
    }

    /** Toca a abertura por cima de tudo. */
    void intro(final Runnable first) {
        final Bitmap b = screen.logo();
        onGl(new Runnable() { @Override public void run() { logo = b; intro = 0; seen = false; logoTex = homeTex = midTex = 0; began = 0; sing = first; } });
    }

    /** Uma tecla durante o descanso só acorda a tela. */
    boolean wake() {
        if (!asleep) return false;
        asleep = false;
        onGl(new Runnable() { @Override public void run() { life.touch(); } });
        return true;
    }

    /** Quadros por segundo do movimento mais recente; 0 com a tela parada, que desenha menos de propósito. */
    float speed() { return System.nanoTime() - moved < 2_500_000_000L ? fps : 0; }

    /** Liga ou desliga as animações de repouso. */
    void alive(boolean on) { alive = on; onGl(new Runnable() { @Override public void run() { } }); }

    void setLevel(final int l) { level = l; getContext().getSharedPreferences("tela", 0).edit().putInt("level", l).apply(); onGl(new Runnable() { @Override public void run() { slowCount = 0; slowSum = 0; } }); }

    void show(final Scene s, final int focus, final int card) {
        onGl(new Runnable() {
            @Override public void run() {
                Motion old = motion;
                scene = s;
                motion = new Motion(s.apps, s.art.length, focus);
                motion.pos.jump(card);
                if (old != null) motion.keep(old);      // a tela já estava aberta: sem repetir a entrada
                if (ready) uploadScene();
            }
        });
    }

    void strip(final int which, final Bitmap b) {
        onGl(new Runnable() {
            @Override public void run() { strips[which] = b; if (ready && b != null) Gl.upload(stripTex[which], b); }
        });
    }

    void word(final Screen.Word w, final int color) {
        onGl(new Runnable() {
            @Override public void run() {
                word = w;
                int t = oldTex; oldTex = wordTex; wordTex = t;
                if (ready) Gl.upload(wordTex, w.bitmap);
                float[] c = Theme.rgb(color);
                if (motion != null) motion.word(w.x, w.y, w.r, c[0], c[1], c[2]);
            }
        });
    }

    void tint(final int color) {
        move(new Change() {
            @Override public void on(Motion m) { float[] c = Theme.rgb(color); for (int i = 0; i < 3; i++) m.color[i].to = c[i]; }
        });
    }

    /** Troca a lista de cartões; cada imagem chega depois, por card(). */
    void cards(final Bitmap[] first) {
        onGl(new Runnable() { @Override public void run() { cards = first; if (ready) uploadCards(); } });
    }

    void card(final int i, final Bitmap b, final Bitmap[] owner) {
        onGl(new Runnable() {
            @Override public void run() {
                if (cards != owner) return;        // a lista já mudou
                cards[i] = b;                      // vai para a placa quando for aparecer, uma por quadro
                cardNew[i] = true;
            }
        });
    }

    void focus(final int i) { move(new Change() { @Override public void on(Motion m) { m.focus(i); } }); }
    void slide(final int i) { move(new Change() { @Override public void on(Motion m) { m.slide(i); } }); }
    void press() { move(new Change() { @Override public void on(Motion m) { m.click(); } }); }
    /** Abre (ou atualiza) o painel; as linhas chegam por row(). jump = lista nova, sem rolar desde a anterior. */
    void sheet(final int count, final int sel, final boolean jump) {
        onGl(new Runnable() {
            @Override public void run() {
                if (jump) {
                    for (int t : rowTex) Gl.delete(t);
                    rows = new Bitmap[count];
                    rowTex = new int[count];
                    rowNew = new boolean[count];
                }
                if (motion != null) motion.sheet(Math.min(count, Panel.LINES), sel, Panel.scroll(sel, count),
                        Panel.X + 36, Panel.Y + Panel.PAD, Panel.ROW, jump);
            }
        });
    }
    void row(final int i, final Bitmap b) {
        onGl(new Runnable() {
            @Override public void run() {
                if (i >= rows.length) return;
                rows[i] = b;
                rowNew[i] = true;
            }
        });
    }
    void closeSheet() { move(new Change() { @Override public void on(Motion m) { m.closeSheet(); } }); }
    void pulse(final float level) { move(new Change() { @Override public void on(Motion m) { m.pulse(level); } }); }

    void calm() { move(new Change() { @Override public void on(Motion m) { m.drain(); } }); }
    void flood() { move(new Change() { @Override public void on(Motion m) { m.flood(); } }); }

    private void uploadScene() {
        for (int t : artTex) Gl.delete(t);
        artTex = new int[scene.art.length];
        for (int i = 0; i < artTex.length; i++) { artTex[i] = Gl.texture(); Gl.upload(artTex[i], scene.art[i]); }
    }

    private void uploadCards() {
        for (int t : cardTex) Gl.delete(t);
        cardTex = new int[cards.length];
        cardNew = new boolean[cards.length];
        Arrays.fill(cardNew, true);
    }

    @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        Context c = getContext();
        start = new Gl(c, "quad.vert", "intro.frag");
        cell = new Gl(c, "quad.vert", "cell.frag");
        img = new Gl(c, "img.vert", "img.frag");
        letters = new Gl(c, "img.vert", "word.frag");
        text = new Gl(c, "img.vert", "text.frag");
        tent = new Gl(c, "quad.vert", "tent.frag");
        bg = new Gl(c, "quad.vert", "dots.frag");
        dot = new Gl(c, "quad.vert", "dot.frag");
        glass = new Gl(c, "quad.vert", "glass.frag");
        card = new Gl(c, "quad.vert", "card.frag");
        sheet = new Gl(c, "quad.vert", "sheet.frag");
        blur = new Gl(c, "quad.vert", "blur.frag");
        quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quad.put(new float[]{0, 0, 1, 0, 0, 1, 1, 1}).position(0);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        smallTex = Gl.texture();
        fbo = target(smallTex, SMALL);
        gridTex = Gl.texture();
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST);
        gridFbo = target(gridTex, 64);
        GLES20.glDisable(GLES20.GL_DITHER);
        softTex = Gl.texture();
        softFbo = target(softTex, SOFT);
        hazeTex = Gl.texture();
        hazeFbo = target(hazeTex, SOFT);
        for (int i = 0; i < 3; i++) { stripTex[i] = Gl.texture(); if (strips[i] != null) Gl.upload(stripTex[i], strips[i]); }
        wordTex = Gl.texture();
        oldTex = Gl.texture();
        Bitmap none = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        Gl.upload(oldTex, none);
        blankTex = Gl.texture();
        Gl.upload(blankTex, none);
        rowTex = new int[rows.length];
        rowNew = new boolean[rows.length];
        Arrays.fill(rowNew, true);
        for (int i = 0; i < 2; i++) {
            plain[i] = Gl.texture();
            none.eraseColor(i == 0 ? 0xff26272c : 0xffffffff);
            Gl.upload(plain[i], none);
        }
        none.eraseColor(0);
        Gl.upload(wordTex, word == null ? none : word.bitmap);
        artTex = new int[0];
        cardTex = new int[0];
        ready = true;
        heavyTex = heavyFbo = heavyW = 0;
        born = System.nanoTime();
        tick = 0;
        logoTex = homeTex = midTex = 0;                   // a abertura refaz as texturas dela
        seen = false;
        if (scene != null) uploadScene();
        uploadCards();
    }

    @Override public void onSurfaceChanged(GL10 gl, int w, int h) { width = w; GLES20.glViewport(0, 0, w, h); }

    private static int target(int tex, int w) {
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, w * 9 / 16, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        int[] f = new int[1];
        GLES20.glGenFramebuffers(1, f, 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, f[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, tex, 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        return f[0];
    }

    private void box(Gl p, float x, float y, float w, float h) {
        p.f("box", x, y, w, h);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
    }
    private void picture(Gl p, float x, float y, float w, float h) { box(p, x + w / 2, y + h / 2, w / 2, h / 2); }

    /** Mede os quadros em movimento e reduz o gasto se a TV não acompanha. */
    private void govern(float dt) {
        if (System.nanoTime() - born < 5_000_000_000L) return;      // abrindo: carregar filmes não é lentidão do desenho
        if (dt > .3f) return;           // pausa isolada (carregou uma imagem)
        slowSum += dt;
        if (++slowCount < 45) return;
        float avg = slowSum / slowCount;
        slowCount = 0;
        slowSum = 0;
        // busca os 60: os primeiros passos quase não se notam; os últimos, só se estiver lento de verdade
        if (avg < period * (level < 2 ? 1.06f : 1.35f)) { slowRuns = 0; return; }
        if (++slowRuns < 2) return;     // só reage se a lentidão se repetir
        slowRuns = 0;
        if (pinned && level >= 2) return;
        if (!pinned && (renderWidth > 1920 || level == 2 && renderWidth > 1280)) {   // menos pontos antes de abrir mão do vidro
            slowCount = -10_000; post(tooSlow); }
        else if (level < 3) getContext().getSharedPreferences("tela", 0).edit().putInt("level", ++level).apply();
    }

    /** Calcula os 64x36 pontos da malha; paper() os desenha quantas vezes precisar no mesmo quadro. */
    private void cells(float near, float sea) {
        float[] a = Theme.rgb(before.paper), b = Theme.rgb(theme.paper), i = Theme.rgb(theme.ink);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, gridFbo);
        GLES20.glViewport(0, 0, 64, 36);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        GLES20.glDisable(GLES20.GL_BLEND);
        cell.use();
        cell.f("flip", -1);
        cell.f("ca", a[0], a[1], a[2]);
        cell.f("cb", b[0], b[1], b[2]);
        cell.f("ink", i[0], i[1], i[2]);
        cell.f("acc", motion.color[0].v, motion.color[1].v, motion.color[2].v);
        cell.f("at", motion.atX, motion.atY);
        cell.f("from", fromX, fromY);
        cell.f("reveal", reveal());
        cell.f("wave", motion.wave);
        cell.f("near", near);
        cell.f("kids", theme == Theme.KIDS ? 1 : 0);
        cell.f("drift", life.drift);
        cell.f("amp", life.amp);
        cell.f("sea", sea);
        a = Theme.rgb(theme.deep);
        b = Theme.rgb(theme.dot);
        cell.f("deep", a[0], a[1], a[2]);
        cell.f("foam", b[0], b[1], b[2]);
        box(cell, 0, 0, 1600, 900);
    }
    private float reveal() { float e = 1 - motion.reveal; return motion.reveal >= 1 ? 5000 : (1 - e * e * e) * 1900; }

    private void paper(float flip, float sea, float cover) {
        float[] a = Theme.rgb(before.paper), b = Theme.rgb(theme.paper);
        bg.use();
        bg.i("cells", 0);
        Gl.bind(0, gridTex);
        bg.f("flip", flip);
        bg.f("ca", a[0], a[1], a[2]);
        bg.f("cb", b[0], b[1], b[2]);
        bg.f("from", fromX, fromY);
        bg.f("reveal", reveal());
        bg.f("sea", sea);
        bg.f("cover", cover);
        bg.f("clock", life.drift * .01f);
        bg.f("px", fine / 1600f);
        box(bg, 0, 0, 1600, 900);
    }

    @Override public void onDrawFrame(GL10 gl) {
        for (Runnable r; (r = jobs.poll()) != null; ) {
            r.run();
            if (getRenderMode() != RENDERMODE_CONTINUOUSLY) last = 0;
            setRenderMode(RENDERMODE_CONTINUOUSLY);
        }
        budget = 200_000;
        waiting = false;
        if (scene == null || motion == null) { GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT); return; }
        long now = System.nanoTime();
        float dt = last == 0 ? period : (now - last) / 1e9f;
        if (last != 0) {
            boolean moving = getRenderMode() == RENDERMODE_CONTINUOUSLY;     // em repouso o ritmo é baixo de propósito
            if (moving && intro < 0) { govern(dt); spanSum += dt; }
            if (moving) moved = now;
            if (moving && ++shown >= 30) { fps = shown / spanSum; shown = 0; spanSum = 0; }
        }
        last = now;
        motion.lite = lite || level >= 3;
        boolean busy = motion.step(Math.min(dt, .05f));
        life.step(Math.min(dt, .1f), busy || intro >= 0, alive);
        asleep = life.sea > .3f;
        rest = busy ? 0 : rest + 1;

        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, quad);
        if (intro >= 0 && opening(now)) return;
        if (life.sea < 1) everything(busy);
        if (life.sea > 0) {
            cells(0, 1);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            GLES20.glViewport(0, 0, width, width * 9 / 16);
            if (life.sea >= 1) GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            GLES20.glEnable(GLES20.GL_BLEND);
            fine = width;
            paper(1, 1, life.sea);
        }
        if (busy || waiting && life.sea < 1) return;
        setRenderMode(RENDERMODE_WHEN_DIRTY);
        removeCallbacks(next);
        if (life.moving(alive)) postDelayed(next, life.sea >= 1 ? 60 : level == 0 ? 25 : 45);
    }

    /** Um quadro da abertura; false quando ela acabou e a tela normal já deve aparecer. */
    private boolean opening(long now) {
        if (logoTex == 0) {                           // tudo o que pesa vem antes do primeiro quadro
            logoTex = Gl.texture();
            Gl.upload(logoTex, logo);
            homeTex = Gl.texture();
            homeFbo = target(homeTex, width);
            cellTex = Gl.texture();
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST);
            midTex = Gl.texture();
            midFbo = target(midTex, width * 2 / 3);
            began = 0;
            beats = 0;
        }
        if (began == 0 && beats++ == 2) {             // imagem na tela: agora a música
            began = now;
            beats = 0;
            if (sing != null) sing.run();
            sing = null;
        }
        intro = began == 0 ? 0 : (now - began) / 1e9f;
        // a TV não acompanhou os primeiros quadros: desenha com menos pontos e lembra disso nas próximas
        if (beats > 0 && intro > .35f) {
            float fps = beats / intro;
            beats = -1;
            if (fps * period < .85f) { small = true; getContext().getSharedPreferences("tela", 0).edit().putBoolean("intro_small", true).apply(); }
        } else if (began != 0 && beats >= 0) beats++;
        if (intro < Opening.END) {
            if (!seen && intro > 1.5f) {              // uma foto só: o mergulho não redesenha a tela inteira a cada quadro
                seen = true;
                out = homeFbo;
                rest = 0;
                everything(true);
                out = 0;
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            }
            GLES20.glDisable(GLES20.GL_BLEND);
            float[] a = Theme.rgb(theme.paper), b = Theme.rgb(theme.ink), c = Theme.rgb(theme.dot);
            start.use();
            start.i("home", 0);
            start.i("logo", 1);
            start.f("flip", small ? -1 : 1);
            op.at(intro);
            start.f("t", intro);
            start.f("lens", op.halfX, op.halfY);
            start.f("look", op.zoom, op.base, op.radius);
            start.f("dive", op.dive, op.scale, op.into, op.size);
            start.f("open", op.open);
            start.f("fade", op.fade);
            start.f("thick", op.thick);
            start.i("cells", 2);
            cells.clear();
            cells.put(op.cells).position(0);
            Gl.bind(2, cellTex);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, Opening.GRID, Opening.GRID, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, cells);
            start.f("light", theme.light ? 1 : 0);
            start.f("paper", a[0], a[1], a[2]);
            start.f("ink", b[0], b[1], b[2]);
            start.f("acc", c[0], c[1], c[2]);
            Gl.bind(1, logoTex);
            Gl.bind(0, homeTex);
            if (small) { GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, midFbo); GLES20.glViewport(0, 0, width * 2 / 3, width * 2 / 3 * 9 / 16); }
            else { GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0); GLES20.glViewport(0, 0, width, width * 9 / 16); }
            box(start, 0, 0, 1600, 900);
            if (small) {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
                GLES20.glViewport(0, 0, width, width * 9 / 16);
                img.use();
                img.i("art", 0);
                img.f("flip", 1);
                img.f("rot", 1, 0);
                img.f("alpha", 1);
                Gl.bind(0, midTex);
                picture(img, 0, 0, 1600, 900);
            }
            return true;
        }
        intro = -1;
        Gl.delete(logoTex);
        Gl.delete(homeTex);
        Gl.delete(cellTex);
        Gl.delete(midTex);
        Gl.bind(0, 0);
        GLES20.glDeleteFramebuffers(2, new int[]{homeFbo, midFbo}, 0);
        logo = null;
        return false;
    }

    /** A tela inteira, na TV ou na foto usada pela abertura. */
    private void everything(boolean busy) {
        GLES20.glDisable(GLES20.GL_BLEND);
        float near = motion.focus < 0 ? .35f : 1, open = Math.max(0, Math.min(1, motion.sheet.v));
        cells(near, 0);
        if (busy ? tick++ % (level == 0 ? 2 : 3) == 0 : rest % (open > .99f ? 6 : 3) == 1) {      // painel parado: o reflexo quase não muda
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo);
            GLES20.glViewport(0, 0, SMALL, SMALL * 9 / 16);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);   // sem isto a placa recarrega o quadro antigo antes de desenhar
            fine = SMALL;
            paper(-1, 0, 1);
            if (open > .01f) {
                GLES20.glEnable(GLES20.GL_BLEND);
                fan(-1);
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, hazeFbo);
                GLES20.glViewport(0, 0, SOFT, SOFT * 9 / 16);
                GLES20.glDisable(GLES20.GL_BLEND);
                blur.use();
                blur.i("art", 0);
                blur.f("flip", -1);
                Gl.bind(0, smallTex);
                box(blur, 0, 0, 1600, 900);
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, softFbo);
                tent.use();
                tent.i("art", 0);
                tent.f("flip", -1);
                Gl.bind(0, hazeTex);
                box(tent, 0, 0, 1600, 900);
            }
        }
        // 1. O que pesa (pontos, cartões e vidro) em até 1280 de largura
        int want = Math.min(width, WIDTHS[Math.min(level, 2)]);
        if (want < width && want != heavyW) {
            Gl.delete(heavyTex);
            if (heavyFbo != 0) GLES20.glDeleteFramebuffers(1, new int[]{heavyFbo}, 0);
            heavyTex = Gl.texture();
            heavyFbo = target(heavyTex, want);
            heavyW = want;
        }
        boolean apart = want < width;
        way = apart ? -1 : 1;
        fine = want;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, apart ? heavyFbo : out);
        GLES20.glViewport(0, 0, want, want * 9 / 16);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        paper(way, 0, 1);
        GLES20.glEnable(GLES20.GL_BLEND);
        fan(way);
        if (open < .99f) dock(1 - open);
        if (open > .01f) list(open);

        // 2. Por cima, na resolução da TV: textos, ícones e o ponto
        way = 1;
        fine = width;
        img.use();
        img.i("art", 0);
        if (apart) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, out);
            GLES20.glViewport(0, 0, width, width * 9 / 16);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            GLES20.glDisable(GLES20.GL_BLEND);
            img.f("flip", 1);
            img.f("rot", 1, 0);
            img.f("alpha", 1);
            Gl.bind(0, heavyTex);
            picture(img, 0, 0, 1600, 900);
            GLES20.glEnable(GLES20.GL_BLEND);
        }
        img.f("flip", 1);
        img.f("rot", 1, 0);
        img.f("alpha", 1);
        float[] ink = Theme.rgb(theme.ink);
        text.use();
        text.i("art", 0);
        text.f("flip", 1);
        text.f("rot", 1, 0);
        text.f("ink", ink[0], ink[1], ink[2]);
        for (int i = 0; i < 2; i++) {
            if (strips[i] == null) continue;
            Gl.bind(0, stripTex[i]);
            picture(text, AT[i][0], AT[i][1], AT[i][2], AT[i][3]);
        }
        if (open < .99f) icons(1 - open);
        if (strips[CODE] != null && open > .01f) {
            img.use();
            img.f("alpha", open);
            Gl.bind(0, stripTex[CODE]);
            picture(img, AT[CODE][0], AT[CODE][1], AT[CODE][2], AT[CODE][3]);
        }
        letters.use();
        letters.i("art", 0);
        letters.f("flip", 1);
        letters.f("rot", 1, 0);
        letters.f("v", motion.word);
        letters.f("ink", ink[0], ink[1], ink[2]);
        if (motion.word < 1) { letters.f("leaving", 1); Gl.bind(0, oldTex); picture(letters, Screen.WORD_X, Screen.WORD_Y, Screen.WORD_W, Screen.WORD_H); }
        letters.f("leaving", 0);
        Gl.bind(0, wordTex);
        picture(letters, Screen.WORD_X, Screen.WORD_Y, Screen.WORD_W, Screen.WORD_H);

        if (open > .01f) lines(open);
        dot.use();
        dot.f("flip", 1);
        dot.f("px", width / 1600f);
        float tx = Math.max(-150, Math.min(150, motion.dotX.vel * .035f)), ty = Math.max(-150, Math.min(150, motion.dotY.vel * .035f));
        dot.f("acc", motion.color[0].v, motion.color[1].v, motion.color[2].v);
        float r = motion.dotR.v, x = motion.dotX.v + life.dx * r, y = motion.dotY.v + life.dy * r;
        blob(x, y, x - tx, y - ty, r, life.sx, life.sy);
        if (motion.fill.v > .004f) blob(motion.fillX, motion.fillY, motion.fillX, motion.fillY, motion.fill.v * 1750, 1, 1);
    }

    private void glassOn() {
        glass.use();
        glass.i("bg", 0);
        glass.i("art", 1);
        glass.f("flip", way);
        glass.f("lite", motion.lite ? 1 : 0);
        glass.f("light", theme.light ? 1 : 0);
        glass.f("px", fine / 1600f);
        Gl.bind(1, blankTex);           // os ícones vêm depois, nítidos
        glass.f("run", motion.run);
        Gl.bind(0, smallTex);
    }

    private void dock(float alpha) {
        if (motion.n == 0) return;
        glassOn();
        if (motion.focus >= 0) drop(alpha);
        glass.f("alpha", alpha);
        for (int i = 0; i < motion.n; i++) if (i != motion.focus) tile(i);
        if (motion.focus >= 0) tile(motion.focus);
    }

    private void list(float open) {
        float x = Panel.X + 90 * (1 - open), h = motion.lines.v * Panel.ROW + Panel.PAD * 2, top = Panel.Y + Panel.PAD;
        float[] c = Theme.rgb(theme.paper);
        sheet.use();
        sheet.i("bg", 0);
        sheet.i("soft", 1);
        sheet.f("flip", way);
        sheet.f("rc", x + Panel.W / 2, Panel.Y + h / 2, Panel.W / 2, h / 2);
        sheet.f("paper", c[0], c[1], c[2]);
        sheet.f("alpha", open);
        sheet.f("light", theme.light ? 1 : 0);
        sheet.f("lite", motion.lite ? 1 : 0);
        sheet.f("px", fine / 1600f);
        Gl.bind(1, softTex);
        Gl.bind(0, smallTex);
        box(sheet, x - 90, Panel.Y - 70, Panel.W + 180, h + 190);
        if (rows.length == 0) return;

        float y = top + (motion.sel.v - motion.scroll.v + .5f) * Panel.ROW;
        glassOn();
        glass.f("lite", 1);                 // sem refração na linha escolhida: a leitura vem primeiro
        glass.i("mode", 1);
        glass.f("alpha", open);
        glass.f("rc", x + Panel.W / 2, y, Panel.W / 2 - 14, Panel.ROW / 2 - 3);
        glass.f("art2", 1, 1);
        glass.f("glow", .62f);
        glass.f("press", motion.press);
        glass.f("led", motion.color[0].v, motion.color[1].v, motion.color[2].v);
        Gl.bind(1, blankTex);
        box(glass, x + 14 - 40, y - Panel.ROW / 2 - 40, Panel.W + 52, Panel.ROW + 80);
    }

    /** Ícones dos botões, acompanhando o vidro. */
    private void icons(float alpha) {
        img.use();
        img.f("alpha", alpha);
        float[] r = motion.rects;
        for (int i = 0; i < motion.n; i++) {
            float z = 1 + .06f * motion.open[i].v;
            boolean app = i < scene.apps;
            Gl.bind(0, artTex[i]);
            box(img, r[i * 4] + r[i * 4 + 2] / 2, r[i * 4 + 1] + r[i * 4 + 3] / 2, (app ? scene.appW : Dock.TOOL_W) / 2 * z, (app ? Dock.APPS_H : Dock.TOOLS_H) / 2f * z);
        }
    }

    /** Textos das linhas do painel. */
    private void lines(float open) {
        float x = Panel.X + 90 * (1 - open), top = Panel.Y + Panel.PAD;
        img.use();
        img.i("art", 0);
        img.f("flip", 1);
        img.f("rot", 1, 0);
        for (int i = Math.max(0, (int) motion.scroll.v - 1); i < Math.min(rows.length, motion.scroll.v + Panel.LINES + 1); i++) {
            float at = i - motion.scroll.v;
            if (rowNew[i] && rows[i] != null && fits(rows[i])) {
                if (rowTex[i] == 0) rowTex[i] = Gl.texture();
                Gl.upload(rowTex[i], rows[i]);
                rowNew[i] = false;
            }
            if (rowTex[i] == 0) continue;
            // as linhas entram uma depois da outra e somem suavemente nas pontas
            float in = Math.max(0, Math.min(1, open * 2.2f - .12f * at)), edge = Math.min(1, Math.min(at + 1, motion.lines.v - at));
            if (in * edge <= 0) continue;
            img.f("alpha", in * edge);
            Gl.bind(0, rowTex[i]);
            picture(img, x + 26 * (1 - in), top + at * Panel.ROW, Panel.W, Panel.ROW);
        }
    }

    private void blob(float x, float y, float x2, float y2, float r, float sx, float sy) {
        dot.f("sq", sx, sy);
        dot.f("seg", x, y, x2, y2);
        dot.f("r", r);
        r *= Math.max(1, Math.max(sx, sy));
        float x0 = Math.max(0, Math.min(x, x2) - r - 2), y0 = Math.max(0, Math.min(y, y2) - r - 2);
        float x1 = Math.min(1600, Math.max(x, x2) + r + 2), y1 = Math.min(900, Math.max(y, y2) + r + 2);
        if (x1 > x0 && y1 > y0) box(dot, x0, y0, x1 - x0, y1 - y0);
    }

    private void fan(float flip) {
        if (cardTex.length == 0) return;
        card.use();
        card.i("art", 0);
        card.f("flip", flip);
        card.f("px", fine / 1600f);
        card.f("shade", theme.shade);
        int mid = Math.round(motion.pos.v);
        for (int i = Math.min(cardTex.length - 1, mid + 8); i > mid; i--) one(i);
        for (int i = Math.max(0, mid - 2); i <= mid; i++) one(i);
    }

    private void one(int i) {
        float pos = motion.pos.v, d = Math.abs(i - pos), near = Math.max(0, 1 - d);
        float[] c = Strip.at(i, pos);
        if (c[1] < 3 || c[0] - c[1] / 2 > 1650) return;
        float hw = c[1] / 2, hh = (Strip.H - 14 * Math.min(d, 4)) / 2, z = .5f * near * motion.on.v;
        card.f("rc", c[0], Strip.MID - 4 * z, hw + 5 * z, hh + 5 * z);
        card.f("on", near * motion.on.v);
        float soft = 13 + 17 * near, pad = soft * 1.67f;
        card.f("soft", soft);
        card.f("dim", Math.max(.5f, 1 - .14f * d) * (.72f + .28f * motion.on.v));
        card.f("alpha", Math.min(1, c[1] / 24) * (1 - .35f * Math.max(0, Math.min(1, motion.sheet.v))));
        if (cardNew[i] && cards[i] != null && fits(cards[i])) {
            if (cardTex[i] == 0) cardTex[i] = Gl.texture();
            Gl.upload(cardTex[i], cards[i]);
            cardNew[i] = false;
        }
        Gl.bind(0, cardTex[i] == 0 ? plain[theme.light ? 1 : 0] : cardTex[i]);
        box(card, c[0] - hw - 5 - pad, Strip.MID - hh - 5 - pad, hw * 2 + 10 + pad * 2, hh * 2 + 10 + pad * 2.4f);
    }

    private void color(int i) { float[] c = Theme.rgb(scene.led[i]); glass.f("led", c[0], c[1], c[2]); }

    private void drop(float most) {
        Motion.Spring[] f = motion.lead, t = motion.tail;
        float alpha = Math.min(1, (Math.abs(f[0].v - t[0].v) + Math.abs(f[1].v - t[1].v)) / 40);
        if (alpha < .02f) return;
        glass.i("mode", 2);
        glass.f("alpha", alpha * .9f * most);
        glass.f("rc", f[0].v, f[1].v, f[2].v, f[3].v);
        glass.f("rc2", t[0].v, t[1].v, t[2].v * .7f, t[3].v * .7f);
        color(motion.focus);
        float x0 = Math.min(f[0].v - f[2].v, t[0].v - t[2].v) - 30, y0 = Math.min(f[1].v - f[3].v, t[1].v - t[3].v) - 30;
        float x1 = Math.max(f[0].v + f[2].v, t[0].v + t[2].v) + 30, y1 = Math.max(f[1].v + f[3].v, t[1].v + t[3].v) + 30;
        box(glass, x0, y0, x1 - x0, y1 - y0);
    }

    private void tile(int i) {
        float[] r = motion.rects;
        float hw = r[i * 4 + 2] / 2, hh = r[i * 4 + 3] / 2, cx = r[i * 4] + hw, cy = r[i * 4 + 1] + hh;
        float z = 1 + .06f * motion.open[i].v, glow = Math.max(0, motion.led[i].v);
        glass.i("mode", 1);
        glass.f("rc", cx, cy, hw, hh * (1 + .03f * motion.open[i].v));
        if (i < scene.apps) glass.f("art2", scene.appW / 2 * z, Dock.APPS_H / 2f * z);
        else glass.f("art2", Dock.TOOL_W / 2f * z, Dock.TOOLS_H / 2f * z);
        glass.f("glow", glow);
        glass.f("press", i == motion.focus ? motion.press : 1);
        color(i);
        float pad = 66 * glow + 6;
        box(glass, cx - hw - pad, cy - hh - pad, (hw + pad) * 2, (hh + pad) * 2);
    }
}
