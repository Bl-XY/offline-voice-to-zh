package app.t2t.offlinevoice;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebMessage;
import android.webkit.WebMessagePort;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// The message channel is transferred only to the bundled page at its exact origin.
final class GlassUi {
    static final String ORIGIN = "https://appassets.androidplatform.net";
    static final String PAGE = ORIGIN + "/voice-ui.html";
    interface Host {
        void action(String action, JSONObject data);
        void fallback();
    }

    private final Host host;
    private final View nativeUi;
    private final WebView web;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WebMessagePort port;
    private boolean active, closed;

    static boolean supported(String agent) {
        if (agent == null) return false;
        Matcher match = Pattern.compile("Chrome/([0-9]{1,4})[.]").matcher(agent);
        return match.find() && Integer.parseInt(match.group(1)) >= 93;
    }

    static GlassUi attach(Activity activity, View nativeUi, Host host) {
        try {
            if (!supported(WebSettings.getDefaultUserAgent(activity))) return null;
            return new GlassUi(activity, nativeUi, host);
        } catch (RuntimeException | LinkageError unavailable) {
            nativeUi.setVisibility(View.VISIBLE);
            return null;
        }
    }

    @SuppressLint("SetJavaScriptEnabled") // Network blocked, two packaged resources only, no Java object exposed.
    private GlassUi(Activity activity, View nativeUi, Host host) {
        this.host = host;
        this.nativeUi = nativeUi;
        web = new WebView(activity);
        web.setBackgroundColor(Color.TRANSPARENT);
        web.setSaveEnabled(false);
        WebSettings settings = web.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setBlockNetworkLoads(true);
        settings.setJavaScriptEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        if (Build.VERSION.SDK_INT >= 26) web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        if (Build.VERSION.SDK_INT >= 30) {
            web.setOnApplyWindowInsetsListener((v, insets) -> {
                var safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                FrameLayout.LayoutParams bounds = (FrameLayout.LayoutParams) v.getLayoutParams();
                if (bounds.topMargin != safe.top || bounds.leftMargin != safe.left || bounds.bottomMargin != safe.bottom || bounds.rightMargin != safe.right) {
                    bounds.setMargins(safe.left, safe.top, safe.right, safe.bottom);
                    v.setLayoutParams(bounds);
                }
                return insets;
            });
        }
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                boolean page = PAGE.equals(url);
                if (page || (ORIGIN + "/voice-ui.js").equals(url)) {
                    try {
                        return new WebResourceResponse(page ? "text/html" : "application/javascript", "UTF-8",
                                activity.getAssets().open(page ? "voice-ui.html" : "voice-ui.js"));
                    } catch (IOException ignored) { main.post(GlassUi.this::fail); }
                }
                return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0]));
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, String url) { return true; }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) { return true; }
            @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                fail();
                return true;
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (closed || port != null || !PAGE.equals(url)) return;
                WebMessagePort[] pair = view.createWebMessageChannel();
                port = pair[0];
                port.setWebMessageCallback(new WebMessagePort.WebMessageCallback() {
                    @Override public void onMessage(WebMessagePort channel, WebMessage message) {
                        if (closed || message.getData() == null) return;
                        try {
                            JSONObject data = new JSONObject(message.getData());
                            String action = data.getString("action");
                            if (action.equals("fallback")) { fail(); return; }
                            if (action.equals("ready") && !active) {
                                // React has mounted, but the first frame may still be in the renderer.
                                web.postVisualStateCallback(0, new WebView.VisualStateCallback() {
                                    @Override public void onComplete(long id) {
                                        if (closed || active) return;
                                        active = true;
                                        web.setVisibility(View.VISIBLE);
                                        web.requestApplyInsets();
                                        host.action("ready", data);
                                    }
                                });
                                return;
                            }
                            if (active || action.equals("init")) host.action(action, data);
                        } catch (JSONException invalid) { fail(); }
                    }
                });
                view.postWebMessage(new WebMessage("voice", new WebMessagePort[]{pair[1]}), Uri.parse(ORIGIN));
            }
        });
        // Never draw fallback controls behind the loading WebView.
        nativeUi.setVisibility(View.GONE);
        web.setVisibility(View.INVISIBLE);
        activity.addContentView(web, new FrameLayout.LayoutParams(-1,-1));
        web.loadUrl(PAGE);
        main.postDelayed(() -> { if (!active) fail(); }, 8000);
    }

    void send(JSONObject state) {
        if (closed || port == null) return;
        try { port.postMessage(new WebMessage(state.toString())); }
        catch (IllegalStateException e) { main.post(this::fail); }
    }

    boolean back(Runnable finish) {
        if (!active || closed) return false;
        web.evaluateJavascript("window.voiceBack && window.voiceBack()", handled -> {
            if (!closed && !"true".equals(handled)) finish.run();
        });
        return true;
    }

    private void fail() {
        if (closed) return;
        close();
        nativeUi.setVisibility(View.VISIBLE);
        nativeUi.requestApplyInsets();
        host.fallback();
    }

    void close() {
        if (closed) return;
        closed = true;
        main.removeCallbacksAndMessages(null);
        if (port != null) port.close();
        if (web.getParent() instanceof ViewGroup parent) parent.removeView(web);
        web.destroy();
    }
}
