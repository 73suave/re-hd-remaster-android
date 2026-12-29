package ui.mansion;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.webkit.*;
import org.json.JSONObject;

/** Instanciar na thread principal. Apenas recursos locais confiáveis. */
public final class MansionView extends WebView {
    public interface Host {
        void event(String type, String json);
        void ready(MansionView view);
    }
    private final Host host;
    private final SharedPreferences prefs;
    private final boolean hud;
    @SuppressLint({"SetJavaScriptEnabled","AddJavascriptInterface"})
    public MansionView(Context context, boolean hud, Host host) {
        super(context);
        this.host = host;
        this.hud = hud;
        prefs = context.getSharedPreferences("mansion.v1", Context.MODE_PRIVATE);
        setBackgroundColor(hud?Color.TRANSPARENT:0xFF090504); // vc7 opaco no launcher
        // vc5: nao roubar foco do SDL/controle fisico (GameSir).
        setFocusable(false);
        setFocusableInTouchMode(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        getSettings().setJavaScriptEnabled(true);
        getSettings().setUseWideViewPort(false);
        getSettings().setLoadWithOverviewMode(false);
        getSettings().setTextZoom(100);
        getSettings().setMediaPlaybackRequiresUserGesture(false);
        getSettings().setAllowContentAccess(false);
        getSettings().setAllowFileAccess(false);
        getSettings().setBlockNetworkLoads(true);
        addJavascriptInterface(new Bridge(), "Mansion");
        setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,String url){return true;}
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
            @Override public void onPageFinished(WebView v,String url){host.ready(MansionView.this);}
        });
        loadUrl("file:///android_asset/mansion/index.html"+(hud?"#hud":""));
    }
    public final class Bridge {
        @JavascriptInterface public String read(String key){return prefs.getString(key,"null");}
        @JavascriptInterface public void write(String key,String value){
            if(key.matches("layout|hidden|options") && value.length()<16384)
                prefs.edit().putString(key,value).apply();
        }
        @JavascriptInterface public void copy(String text){
            post(()->{try{android.content.ClipboardManager cm=(android.content.ClipboardManager)getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("rehd",text));}catch(Exception ignored){}});
        }
        @JavascriptInterface public void event(String type,String json){
            if(type.matches(hud?"input|back":"play|settings|folder|verify|clear|log|back|importDriver|open|gate"))
                post(()->host.event(type,json));
        }
    }
    public void update(JSONObject info){
        evaluateJavascript("updateInfo(JSON.parse("+JSONObject.quote(info.toString())+"))",null);
    }
    public void stats(float fps,float ms,float temp){
        evaluateJavascript("stats("+fps+","+ms+","+temp+")",null);
    }
    public void backPressed(){evaluateJavascript("back()",null);}
    public void shaderProgress(int stage,long done,long total){
        post(()->evaluateJavascript("window.shaderProgress&&shaderProgress("+stage+","+done+","+total+")",null));
    }
    public void hideLoading(){
        post(()->evaluateJavascript("window.hideLoading&&hideLoading()",null));
    }
    public void padNav(String action){
        evaluateJavascript("window.padNav&&padNav('"+action+"')",null);
    }
    public void setAutoHidden(boolean v){evaluateJavascript("setAutoHidden("+v+")",null);}
    // V3: arma selecionada (1-4, 0 limpa) refletida no HUD.
    public void equipped(int slot){
        post(()->evaluateJavascript("window.equipped&&equipped("+slot+")",null));
    }
    @Override public void onPause(){evaluateJavascript("releaseAll()",null);super.onPause();}
}
