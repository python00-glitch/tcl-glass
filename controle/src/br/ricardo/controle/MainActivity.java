package br.ricardo.controle;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.os.*;
import android.view.*;
import android.webkit.*;
import org.json.JSONObject;

/** A tela é desenhada em WebGL (assets/index.html), sem internet. Aqui ficam só a rede, a vibração e os botões do aparelho. */
public final class MainActivity extends Activity {
    private WebView web;
    private Link link;
    private String top = "0";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        w.setStatusBarColor(0);
        w.setNavigationBarColor(0);
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setHapticFeedbackEnabled(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setBlockNetworkLoads(true);               // a página nunca acessa a internet
        s.setTextZoom(100);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
        });
        web.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets i) {
                float d = getResources().getDisplayMetrics().density;
                top = i.getSystemWindowInsetTop() / d + "," + i.getSystemWindowInsetBottom() / d;
                tell("insets", top);
                return i;
            }
        });
        link = new Link(getApplicationContext(), new Link.Events() { @Override public void on(String what, String value) { tell(what, value); } });
        web.addJavascriptInterface(new Bridge(), "TV");
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }

    private void tell(final String what, final String value) {
        runOnUiThread(new Runnable() {
            @Override public void run() { if (web != null) web.evaluateJavascript("window.tell&&tell(" + JSONObject.quote(what) + "," + JSONObject.quote(value) + ")", null); }
        });
    }

    final class Bridge {
        @JavascriptInterface public String saved() { return link.saved(); }
        @JavascriptInterface public String insets() { return top; }
        @JavascriptInterface public void ready() { link.resume(); }
        @JavascriptInterface public void scan() { link.scan(); }
        @JavascriptInterface public void open(String ip) { if (ip.matches("\\d{1,3}(\\.\\d{1,3}){3}")) link.open(ip); }
        @JavascriptInterface public void send(String line) { if (line.matches("[kdruq] \\d{1,3}") || line.startsWith("t ") && line.indexOf('\n') < 0) link.send(line); }
        @JavascriptInterface public void power() { link.power(); }
        @JavascriptInterface public void buzz(int strong) {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null) return;
            if (Build.VERSION.SDK_INT >= 29) v.vibrate(VibrationEffect.createPredefined(strong > 0 ? VibrationEffect.EFFECT_CLICK : VibrationEffect.EFFECT_TICK));
            else v.vibrate(VibrationEffect.createOneShot(strong > 0 ? 18 : 8, 90));
        }
    }

    /** Os botões de volume do celular mexem no volume da TV. */
    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) { link.send("k " + code); tell("volume", code == KeyEvent.KEYCODE_VOLUME_UP ? "1" : "-1"); return true; }
        return super.onKeyDown(code, e);
    }
    @Override public boolean onKeyUp(int code, KeyEvent e) {
        return code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || super.onKeyUp(code, e);
    }
    @Override public void onBackPressed() {
        web.evaluateJavascript("back()", new ValueCallback<String>() { @Override public void onReceiveValue(String v) { if (!"true".equals(v)) finish(); } });
    }
    @Override protected void onResume() { super.onResume(); web.onResume(); link.resume(); }
    @Override protected void onPause() { link.pause(); web.onPause(); super.onPause(); }
    @Override protected void onDestroy() { web.destroy(); web = null; super.onDestroy(); }
}
