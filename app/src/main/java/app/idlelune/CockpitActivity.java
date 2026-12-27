package app.idlelune;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.webkit.WebViewAssetLoader;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Cockpit do Rotom Sniper (PokeIdle Hub portado): WebView local em paisagem servida por
 * WebViewAssetLoader em https://appassets.androidplatform.net/assets/hub/cockpit.html, com a
 * bridge do HubRuntime restrita a essa origem. O token do fallback (quando o aparelho nao
 * suporta WebMessageListener) e entregue por hub-token.js interceptado em shouldInterceptRequest.
 */
public class CockpitActivity extends Activity {
    private static final String TAG = "IdleLuneHub";
    private static final int REQ_FILE = 2001;
    private static final String COCKPIT_URL =
            "https://appassets.androidplatform.net/assets/hub/cockpit.html";
    private static final String ASSETS_HOST = "appassets.androidplatform.net";
    private static final String TOKEN_PATH = "/assets/hub/hub-token.js";

    private WebView webView;
    private HubRuntime hubRuntime;
    private WebViewAssetLoader assetLoader;
    private ValueCallback<Uri[]> fileChooserCallback;
    private final HubRuntime.FileSaver fileSaver = new HubRuntime.FileSaver() {
        @Override
        public String saveTextFile(String filename, String content) {
            return CockpitActivity.this.saveTextFile(filename, content);
        }
    };

    @SuppressWarnings("deprecation")
    private void applyImmersive() {
        try {
            View decor = getWindow().getDecorView();
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyImmersive();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                getWindow().setAttributes(lp);
            } catch (Exception ignored) {
            }
        }
        applyImmersive();
        assetLoader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF070B14);
        root.setFitsSystemWindows(false);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(0xFF0B1020);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Ui.dp(this, 8);
        bar.setPadding(pad, pad, pad, pad);
        bar.setMinimumHeight(Ui.dp(this, 44));

        TextView back = Ui.clickable(this, getString(R.string.cockpit_back), 13f, Ui.CLOSE_FG,
                true, Ui.ripple(Ui.solid(this, Ui.CLOSE_BG, 11f, 1f, Ui.CLOSE_STROKE)), 40);
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = Ui.text(this, getString(R.string.cockpit_title), 14f, Ui.TITLE, true);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.leftMargin = Ui.dp(this, 10);
        bar.addView(title, titleLp);
        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout holder = new FrameLayout(this);
        webView = createCockpitWebView();
        holder.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(holder, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        hubRuntime = HubRuntime.get(this);
        hubRuntime.attachCockpit(webView);
        hubRuntime.setFileSaver(fileSaver);
        webView.loadUrl(COCKPIT_URL);
    }

    @SuppressLint({"SetJavaScriptEnabled", "RequiresFeature"})
    @SuppressWarnings("deprecation")
    private WebView createCockpitWebView() {
        WebView wv = new WebView(this);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setAllowFileAccess(false);
        // allowContentAccess ligado apenas para o <input type=file> de importar JSON.
        s.setAllowContentAccess(true);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false);
        s.setSafeBrowsingEnabled(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);

        wv.setBackgroundColor(Color.BLACK);
        wv.setWebViewClient(new CockpitClient());
        wv.setWebChromeClient(new CockpitChromeClient());
        return wv;
    }

    private String tokenScript() {
        String token = hubRuntime == null ? null : hubRuntime.cockpitFallbackToken();
        return "window.__ilHubToken=" + (token == null ? "null" : HubJs.stringLiteral(token)) + ";";
    }

    private static boolean isAssetsHost(Uri uri) {
        if (uri == null) return false;
        String scheme = uri.getScheme();
        String host = uri.getHost();
        return scheme != null && scheme.equalsIgnoreCase("https")
                && host != null && host.equalsIgnoreCase(ASSETS_HOST);
    }

    private final class CockpitClient extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            try {
                Uri uri = request == null ? null : request.getUrl();
                if (!isAssetsHost(uri)) return null;
                String path = uri.getPath();
                if (TOKEN_PATH.equals(path)) {
                    WebResourceResponse res = new WebResourceResponse("application/javascript",
                            "utf-8", new ByteArrayInputStream(
                                    tokenScript().getBytes(StandardCharsets.UTF_8)));
                    return res;
                }
                return assetLoader.shouldInterceptRequest(uri);
            } catch (Exception e) {
                Log.w(TAG, "Falha ao interceptar requisicao do Cockpit", e);
                return null;
            }
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri uri = request == null ? null : request.getUrl();
            if (uri == null) return true;
            if (isAssetsHost(uri)) return false;
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, uri);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            } catch (Exception ignored) {
            }
            return true;
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            finish();
            return true;
        }
    }

    private final class CockpitChromeClient extends WebChromeClient {
        @Override
        public boolean onConsoleMessage(ConsoleMessage message) {
            if (message != null) {
                Log.i(TAG, "cockpit: " + message.message() + " @ " + message.sourceId()
                        + ":" + message.lineNumber() + " [" + message.messageLevel() + "]");
            }
            return true;
        }

        @Override
        public boolean onJsAlert(WebView view, String url, String message,
                                 final android.webkit.JsResult result) {
            if (isFinishing()) {
                result.cancel();
                return true;
            }
            try {
                new AlertDialog.Builder(CockpitActivity.this)
                        .setMessage(message)
                        .setPositiveButton(getString(R.string.cockpit_js_ok),
                                (d, w) -> result.confirm())
                        .setOnCancelListener(d -> result.cancel())
                        .show();
            } catch (Exception e) {
                result.cancel();
            }
            return true;
        }

        @Override
        public boolean onJsConfirm(WebView view, String url, String message,
                                   final android.webkit.JsResult result) {
            if (isFinishing()) {
                result.cancel();
                return true;
            }
            try {
                new AlertDialog.Builder(CockpitActivity.this)
                        .setMessage(message)
                        .setPositiveButton(getString(R.string.cockpit_js_ok),
                                (d, w) -> result.confirm())
                        .setNegativeButton(getString(R.string.cockpit_js_cancel),
                                (d, w) -> result.cancel())
                        .setOnCancelListener(d -> result.cancel())
                        .show();
            } catch (Exception e) {
                result.cancel();
            }
            return true;
        }

        @Override
        public boolean onJsPrompt(WebView view, String url, String message, String defaultValue,
                                  final android.webkit.JsPromptResult result) {
            if (isFinishing()) {
                result.cancel();
                return true;
            }
            try {
                final EditText ed = new EditText(CockpitActivity.this);
                ed.setInputType(InputType.TYPE_CLASS_TEXT);
                ed.setSingleLine(true);
                if (defaultValue != null) ed.setText(defaultValue);
                ed.setSelection(ed.getText().length());
                FrameLayout wrap = new FrameLayout(CockpitActivity.this);
                int padH = Ui.dp(CockpitActivity.this, 20);
                wrap.setPadding(padH, Ui.dp(CockpitActivity.this, 8), padH, 0);
                wrap.addView(ed, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                new AlertDialog.Builder(CockpitActivity.this)
                        .setMessage(message)
                        .setView(wrap)
                        .setPositiveButton(getString(R.string.cockpit_js_ok),
                                (d, w) -> result.confirm(ed.getText().toString()))
                        .setNegativeButton(getString(R.string.cockpit_js_cancel),
                                (d, w) -> result.cancel())
                        .setOnCancelListener(d -> result.cancel())
                        .show();
            } catch (Exception e) {
                result.cancel();
            }
            return true;
        }

        @Override
        public boolean onShowFileChooser(WebView view,
                                         ValueCallback<Uri[]> filePathCallback,
                                         FileChooserParams params) {
            if (fileChooserCallback != null) {
                try {
                    fileChooserCallback.onReceiveValue(null);
                } catch (Exception ignored) {
                }
            }
            fileChooserCallback = filePathCallback;
            try {
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                intent.putExtra(Intent.EXTRA_MIME_TYPES,
                        new String[]{"application/json", "text/plain"});
                startActivityForResult(intent, REQ_FILE);
            } catch (Exception e) {
                fileChooserCallback = null;
                try {
                    filePathCallback.onReceiveValue(null);
                } catch (Exception ignored) {
                }
            }
            return true;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQ_FILE) {
            if (fileChooserCallback != null) {
                Uri[] out = (resultCode == RESULT_OK && data != null && data.getData() != null)
                        ? new Uri[]{data.getData()} : null;
                try {
                    fileChooserCallback.onReceiveValue(out);
                } catch (Exception ignored) {
                }
                fileChooserCallback = null;
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    private void toastOnUi(final String msg) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    Toast.makeText(CockpitActivity.this, msg, Toast.LENGTH_SHORT).show();
                } catch (Exception ignored) {
                }
            }
        });
    }

    /**
     * Exporta o texto para Downloads/IdleLune. API 29+ via MediaStore.Downloads (sem permissao);
     * API 28 em getExternalFilesDir(DOWNLOADS)/IdleLune. Devolve o caminho exibido ou null.
     */
    private String saveTextFile(String filename, String content) {
        if (filename == null || filename.isEmpty()) filename = "rotom-sniper-config.json";
        byte[] bytes = (content == null ? "" : content).getBytes(StandardCharsets.UTF_8);
        try {
            String shown;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentResolver resolver = getContentResolver();
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, filename);
                values.put(MediaStore.MediaColumns.MIME_TYPE, "application/json");
                values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/IdleLune");
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) throw new IllegalStateException("insert falhou");
                try (OutputStream os = resolver.openOutputStream(uri)) {
                    if (os == null) throw new IllegalStateException("openOutputStream falhou");
                    os.write(bytes);
                    os.flush();
                } catch (Exception e) {
                    try {
                        resolver.delete(uri, null, null);
                    } catch (Exception ignored) {
                    }
                    throw e;
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                resolver.update(uri, done, null, null);
                shown = "Download/IdleLune/" + filename;
            } else {
                File dir = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "IdleLune");
                if (!dir.exists() && !dir.mkdirs()) {
                    throw new IllegalStateException("mkdirs falhou");
                }
                File out = new File(dir, filename);
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(bytes);
                    fos.flush();
                }
                shown = out.getAbsolutePath();
            }
            toastOnUi(getString(R.string.cockpit_saved, shown));
            return shown;
        } catch (Exception e) {
            Log.w(TAG, "Falha ao exportar arquivo do Cockpit", e);
            toastOnUi(getString(R.string.cockpit_save_failed));
            return null;
        }
    }

    @Override
    protected void onDestroy() {
        if (fileChooserCallback != null) {
            try {
                fileChooserCallback.onReceiveValue(null);
            } catch (Exception ignored) {
            }
            fileChooserCallback = null;
        }
        if (hubRuntime != null) {
            hubRuntime.clearFileSaver(fileSaver);
            hubRuntime.detachCockpit(webView);
        }
        if (webView != null) {
            try {
                ViewGroup parent = (ViewGroup) webView.getParent();
                if (parent != null) parent.removeView(webView);
                webView.destroy();
            } catch (Exception ignored) {
            }
            webView = null;
        }
        super.onDestroy();
    }
}
