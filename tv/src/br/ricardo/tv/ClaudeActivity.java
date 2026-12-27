package br.ricardo.tv;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.*;
import android.webkit.*;
import android.widget.*;

/**
 * O Claude com a cara da tela: a pergunta em letras grandes à esquerda e a conversa num painel arredondado à direita.
 * É o site do Claude, com a sua conta; o login fica guardado aqui.
 */
public final class ClaudeActivity extends Activity {
    private WebView web;
    private View dot;
    private TextView about;

    private TextView text(Typeface font, int ink, float px, float alpha) {
        TextView t = new TextView(this);
        t.setTypeface(font);
        t.setTextColor(ink);
        t.setAlpha(alpha);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        return t;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme theme = Theme.of(getIntent().getStringExtra("theme"));
        String question = getIntent().getStringExtra("question");
        boolean asked = question != null && !question.isEmpty();
        final float k = getResources().getDisplayMetrics().widthPixels / 1600f;
        Typeface font = Typeface.createFromAsset(getAssets(), "Funnel.ttf");
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(theme.paper);

        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        String big = asked ? question : "Claude";
        TextView word = text(font, theme.ink, (big.length() < 12 ? 120 : big.length() < 40 ? 72 : big.length() < 110 ? 48 : 34) * k, 1);
        word.setFontVariationSettings("'wght' 560");
        word.setLetterSpacing(-.03f);
        word.setLineSpacing(0, .92f);
        word.setMaxLines(9);
        word.setEllipsize(android.text.TextUtils.TruncateAt.END);
        word.setText(big);
        side.addView(word);
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        dot = new View(this);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setColor(0xffff7a45);
        dot.setBackground(g);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams((int) (20 * k), (int) (20 * k));
        dp.rightMargin = (int) (18 * k);
        line.addView(dot, dp);
        about = text(font, theme.ink, 24 * k, .8f);
        about.setText("Abrindo o Claude");
        line.addView(about);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = (int) (30 * k);
        side.addView(line, lp);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams((int) (560 * k), -2);
        sp.leftMargin = (int) (90 * k);
        sp.topMargin = (int) (96 * k);
        root.addView(side, sp);
        setContentView(root);
        breathe();

        try {
            web = new WebView(this);
        } catch (Exception e) {
            stop("Esta TV não tem o componente de páginas da web");
            return;
        }
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setTextZoom(115);
        // o site acompanha o modo da tela: escuro no Black e no Grey, claro no White e no Kids
        if (Build.VERSION.SDK_INT >= 29) s.setForceDark(theme.light ? WebSettings.FORCE_DARK_OFF : WebSettings.FORCE_DARK_ON);
        web.setBackgroundColor(theme.light ? 0xffffffff : 0xff1b1c20);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            private boolean failed;
            @Override public void onPageStarted(WebView v, String url, Bitmap icon) { failed = false; }
            @Override public void onReceivedError(WebView v, WebResourceRequest q, WebResourceError e) {
                if (q.isForMainFrame()) { failed = true; stop("Sem conexão com o Claude. Confira o Wi-Fi"); }
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (failed) return;
                stop(url != null && url.contains("/login") ? "Entre na sua conta uma vez, pelo e-mail" : "Use as setas para rolar e o OK para escrever");
                v.animate().alpha(1).translationX(0).setDuration(420).setInterpolator(new android.view.animation.DecelerateInterpolator(2));
                v.requestFocus();
            }
        });
        web.setClipToOutline(true);
        web.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 40 * k); }
        });
        web.setElevation(24 * k);
        web.setAlpha(0);
        web.setTranslationX(90 * k);
        FrameLayout.LayoutParams wp = new FrameLayout.LayoutParams((int) (820 * k), (int) (780 * k));
        wp.leftMargin = (int) (700 * k);
        wp.topMargin = (int) (60 * k);
        root.addView(web, wp);
        web.loadUrl(getIntent().getDataString());
    }

    /** O ponto respira enquanto carrega. */
    private void breathe() {
        android.view.animation.ScaleAnimation a = new android.view.animation.ScaleAnimation(.7f, 1.35f, .7f, 1.35f,
                android.view.animation.Animation.RELATIVE_TO_SELF, .5f, android.view.animation.Animation.RELATIVE_TO_SELF, .5f);
        a.setDuration(620);
        a.setRepeatMode(android.view.animation.Animation.REVERSE);
        a.setRepeatCount(android.view.animation.Animation.INFINITE);
        dot.startAnimation(a);
    }
    private void stop(String message) { dot.clearAnimation(); about.setText(message); }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK && web != null && web.canGoBack()) { web.goBack(); return true; }
        return super.onKeyDown(code, e);
    }
    @Override protected void onPause() { if (web != null) web.onPause(); CookieManager.getInstance().flush(); super.onPause(); }
    @Override protected void onResume() { super.onResume(); if (web != null) web.onResume(); }
    @Override protected void onDestroy() { if (web != null) web.destroy(); super.onDestroy(); }
}
