package br.ricardo.tv;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.SoundPool;

/** Toque grave e abafado ao passar; acorde grave ao escolher. O som acompanha a posição na tela. */
final class Sfx {
    private final SoundPool pool = new SoundPool.Builder().setMaxStreams(4)
            .setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
    private final int hover, select;
    boolean on = true;

    Sfx(Context ctx) {
        hover = load(ctx, "hover.wav");
        select = load(ctx, "select.wav");
    }

    private int load(Context ctx, String name) {
        try (AssetFileDescriptor f = ctx.getAssets().openFd(name)) {
            return pool.load(f, 1);
        } catch (Exception e) {
            return 0;
        }
    }

    /** pan: -1 esquerda, 1 direita. */
    private void play(int id, float vol, float pan) {
        if (on) pool.play(id, vol * Math.min(1, 1 - pan * .45f), vol * Math.min(1, 1 + pan * .45f), 1, 0, 1);
    }
    void hover(float pan) { play(hover, .8f, pan); }
    void select(float pan) { play(select, .9f, pan); }
    void release() { pool.release(); }
}
