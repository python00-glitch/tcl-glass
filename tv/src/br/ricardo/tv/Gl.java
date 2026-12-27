package br.ricardo.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Scanner;

/** Um programa da placa de vídeo e os utilitários de textura. */
final class Gl {
    final int id;
    private final HashMap<String, Integer> at = new HashMap<>();

    Gl(Context c, String vert, String frag) {
        id = GLES20.glCreateProgram();
        attach(GLES20.GL_VERTEX_SHADER, text(c, vert));
        attach(GLES20.GL_FRAGMENT_SHADER, text(c, frag));
        GLES20.glBindAttribLocation(id, 0, "p");
        GLES20.glLinkProgram(id);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(id, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException(frag + ": " + GLES20.glGetProgramInfoLog(id));
    }

    private void attach(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new RuntimeException(GLES20.glGetShaderInfoLog(s));
        GLES20.glAttachShader(id, s);
    }

    static String text(Context c, String name) {
        try (InputStream in = c.getAssets().open(name)) {
            return new Scanner(in, "UTF-8").useDelimiter("\\A").next();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    int u(String name) {
        Integer v = at.get(name);
        if (v == null) at.put(name, v = GLES20.glGetUniformLocation(id, name));
        return v;
    }
    void use() { GLES20.glUseProgram(id); }
    void i(String n, int v) { GLES20.glUniform1i(u(n), v); }
    void f(String n, float v) { GLES20.glUniform1f(u(n), v); }
    void f(String n, float a, float b) { GLES20.glUniform2f(u(n), a, b); }
    void f(String n, float a, float b, float c) { GLES20.glUniform3f(u(n), a, b, c); }
    void f(String n, float a, float b, float c, float d) { GLES20.glUniform4f(u(n), a, b, c, d); }

    static int texture() {
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
        for (int k : new int[]{GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T})
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, k, GLES20.GL_CLAMP_TO_EDGE);
        for (int k : new int[]{GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_TEXTURE_MAG_FILTER})
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, k, GLES20.GL_LINEAR);
        return t[0];
    }

    static void upload(int tex, Bitmap b) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0);
    }

    /** map = imagem do globo: repete na horizontal e tem versões menores, que a placa lê mais rápido. */
    static int asset(Context c, String name, boolean map) {
        int t = texture();
        try (InputStream in = c.getAssets().open(name)) {
            Bitmap b = BitmapFactory.decodeStream(in);
            upload(t, b);
            b.recycle();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        if (map) {
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_NEAREST);
            GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
        }
        return t;
    }

    static void bind(int unit, int tex) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
    }

    static void delete(int t) { if (t != 0) GLES20.glDeleteTextures(1, new int[]{t}, 0); }
}
