package br.ricardo.tv;

import android.content.Context;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.service.dreams.DreamService;
import java.nio.*;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** O descanso de tela da TV inteira: o mesmo mar de pontos, no lugar das fotos do Google. Qualquer tecla sai. */
public final class Rest extends DreamService {
    /** Guardam o descanso que a TV usava antes e o devolvem. O instalar.bat e o voltar.bat usam os mesmos comandos. */
    static final String ON = "S=br.ricardo.tv/br.ricardo.tv.Rest; O=$(settings get secure screensaver_components); case $O in $S) ;; *) settings put global tclglass_descanso $O;; esac; settings put secure screensaver_components $S; settings put secure screensaver_enabled 1; settings put secure screensaver_activate_on_sleep 1",
            OFF = "O=$(settings get global tclglass_descanso); case $O in null|'') settings delete secure screensaver_components;; *) settings put secure screensaver_components $O;; esac";
    static boolean ours(Context c) { return (c.getPackageName() + "/br.ricardo.tv.Rest").equals(android.provider.Settings.Secure.getString(c.getContentResolver(), "screensaver_components")); }

    private Sea sea;
    @Override public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        sea = new Sea(this);
        setContentView(sea);
    }
    @Override public void onDreamingStarted() { super.onDreamingStarted(); sea.play(true); }
    @Override public void onDreamingStopped() { sea.play(false); super.onDreamingStopped(); }

    private static final class Sea extends GLSurfaceView implements GLSurfaceView.Renderer {
        private final Theme theme;
        private final FloatBuffer quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
        private final Runnable next = new Runnable() { @Override public void run() { if (on) { requestRender(); postDelayed(this, 60); } } };      // 16 quadros por segundo bastam
        private boolean on;
        private Gl cell, dots;
        private int grid, fbo, w, h;
        private float drift, light;
        private long last;

        @SuppressWarnings("deprecation") Sea(Context c) {
            super(c);
            theme = Theme.of(c.getSharedPreferences("tela", MODE_MULTI_PROCESS).getString("theme", "black"));
            quad.put(new float[]{0, 0, 1, 0, 0, 1, 1, 1}).position(0);
            setEGLContextClientVersion(2);
            setEGLConfigChooser(false);
            getHolder().setFixedSize(1920, 1080);
            setRenderer(this);
            setRenderMode(RENDERMODE_WHEN_DIRTY);
        }
        void play(boolean yes) { on = yes; removeCallbacks(next); if (yes) { onResume(); post(next); } else onPause(); }

        @Override public void onSurfaceCreated(GL10 gl, EGLConfig e) {
            cell = new Gl(getContext(), "quad.vert", "cell.frag");
            dots = new Gl(getContext(), "quad.vert", "dots.frag");
            grid = Gl.texture();
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, 64, 36, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
            int[] f = new int[1];
            GLES20.glGenFramebuffers(1, f, 0);
            fbo = f[0];
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo);
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, grid, 0);
            GLES20.glDisable(GLES20.GL_BLEND);
            last = 0;
        }
        @Override public void onSurfaceChanged(GL10 gl, int width, int height) { w = width; h = height; }

        @Override public void onDrawFrame(GL10 gl) {
            long now = System.nanoTime();
            float dt = last == 0 ? 0 : Math.min(.2f, (now - last) / 1e9f);
            last = now;
            drift = (drift + dt * 70) % 1e5f;
            light = Math.min(1, light + dt / 1.6f);
            float[] p = Theme.rgb(theme.paper), i = Theme.rgb(theme.ink), d = Theme.rgb(theme.deep), a = Theme.rgb(theme.dot);
            GLES20.glEnableVertexAttribArray(0);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, fbo);
            GLES20.glViewport(0, 0, 64, 36);
            both(cell, -1, p);
            cell.f("ink", i[0], i[1], i[2]);
            cell.f("acc", a[0], a[1], a[2]);
            cell.f("at", 800, 450);
            cell.f("wave", 1);
            cell.f("near", 0);
            cell.f("kids", theme == Theme.KIDS ? 1 : 0);
            cell.f("drift", drift);
            cell.f("amp", 1);
            cell.f("deep", d[0], d[1], d[2]);
            cell.f("foam", a[0], a[1], a[2]);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            GLES20.glViewport(0, 0, w, h);
            both(dots, 1, p);
            dots.i("cells", 0);
            Gl.bind(0, grid);
            dots.f("cover", light);
            dots.f("clock", drift * .01f);
            dots.f("px", w / 1600f);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        }
        private void both(Gl g, float flip, float[] p) {
            g.use();
            GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, quad);
            g.f("box", 0, 0, 1600, 900);
            g.f("flip", flip);
            g.f("ca", p[0], p[1], p[2]);
            g.f("cb", p[0], p[1], p[2]);
            g.f("from", 800, 450);
            g.f("reveal", 5000);
            g.f("sea", 1);
        }
    }
}
