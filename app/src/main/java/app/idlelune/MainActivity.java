package app.idlelune;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.text.InputFilter;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.StyleSpan;
import android.graphics.Typeface;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.webkit.ProfileStore;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Idle Lune - atividade unica. Pilha de WebViews (uma por tela, em perfil isolado quando
 * MULTI_PROFILE e suportado), com apenas a tela ativa desenhada, drawer programatico e
 * modo 24/7 embutido (toggle "Modo AFK 24/7" liga/desliga a tela sempre acesa; o brilho
 * da janela segue o do aparelho).
 */
public class MainActivity extends Activity {
    private static final String TAG = "IdleLune";
    private static final int REQ_NOTIFICATIONS = 1001;
    private static final int TAB_SCREENS = 0;
    private static final int TAB_HEALTH = 1;
    private static final int TAB_HUB = 2;
    private static final int DRAWER_WIDTH_DP = 300;
    /** true apenas no APK de validacao (CDP via adb); false no APK final. */
    private static final boolean WEBVIEW_DEBUG = false;

    private static final int ISSUE_NONE = 0;
    private static final int ISSUE_NETWORK = 1;
    private static final int ISSUE_HTTP = 2;
    private static final int ISSUE_STALLED = 3;
    private static final int ISSUE_UNRESPONSIVE = 4;
    private static final int ISSUE_CRASHED = 5;
    private static final int ISSUE_TIMEOUT = 6;
    private static final long BATTERY_CHECK_MS = 10_000L;

    private boolean multiProfileSupported;
    private boolean documentStartSupported;

    private SharedPreferences prefs;
    private int panes;
    private int activeIndex;
    /** Modo AFK 24/7: true mantem a tela acesa mesmo sem interacao. */
    private boolean afkKeepAwake = true;
    private boolean muteAll = false;
    private boolean healthAlerts = true;
    private PerfMode perfMode = PerfMode.BALANCED;
    /** Tela realmente exibida no momento (-1 = nenhuma ainda). */
    private int shownIndex = -1;
    /** true entre onStart e onStop (activity visivel). */
    private boolean appVisible = false;
    private boolean pumpActive = false;
    private final Handler bgPumpHandler = new Handler(Looper.getMainLooper());
    // Pump nativo: roda sempre (foreground e background). Na tela ativa __ilPump e no-op
    // (standby=false); nas telas em espera ele entrega o loop mesmo se os timers nativos
    // da pagina estiverem throttlados/congelados pelo Chromium. O intervalo segue o modo
    // de desempenho.
    private final Runnable bgPumpRunnable = new Runnable() {
        @Override
        public void run() {
            if (!pumpActive) return;
            enforceKeepAwakeOff();
            for (int i = 0; i < webViews.size() && i < paneStates.size(); i++) {
                if (paneStates.get(i).paused) continue;
                evaluate(webViews.get(i), "window.__ilPump && window.__ilPump()");
            }
            if (!pumpActive) return;
            bgPumpHandler.postDelayed(this, perfMode.pumpIntervalMs);
        }
    };

    private final Handler watchdogHandler = new Handler(Looper.getMainLooper());
    private final Runnable watchdogTick = new Runnable() {
        @Override
        public void run() {
            watchdogHandler.postDelayed(this, WatchdogPolicy.WATCHDOG_TICK_MS);
            runWatchdog();
        }
    };
    private AlertCenter alertCenter;
    private ConnectivityManager.NetworkCallback networkCallback;
    private long lastProbeAt = 0L;
    private long lastBatteryCheckAt = 0L;
    private int chargeStallCount = 0;

    private FrameLayout webContainer;
    private LinearLayout drawer;
    private ImageView handle;
    private RelativeLayout root;
    private TextView paneNotice;
    private ScrollView drawerScroll;
    private int drawerScrollY = 0;
    private int drawerTab = TAB_SCREENS;
    private HealthView healthView;
    private final Map<Integer, TextView> drawerStatusViews = new HashMap<>();
    private final Map<Integer, View> drawerStatusDots = new HashMap<>();
    private final Map<Integer, ImageView> drawerPauseIcons = new HashMap<>();

    private final List<WebView> webViews = new ArrayList<>();
    private final List<String> paneUrls = new ArrayList<>();
    private final List<PaneRuntime> paneStates = new ArrayList<>();
    /** Regras de origem ja registradas por WebView para o script de standby. */
    private final Map<WebView, Set<String>> installedOriginRules = new HashMap<>();
    // Hub (PokeIdle Hub portado): runtime + regras de injecao do bundle por WebView.
    private static final Set<String> HUB_RULES = Collections.unmodifiableSet(new HashSet<>(
            java.util.Arrays.asList(HubBundle.ORIGIN_RULE, HubBundle.ORIGIN_RULE_WILDCARD)));
    private HubRuntime hubRuntime;
    private final Map<WebView, Set<String>> installedHubOrigins = new HashMap<>();
    private final Handler hubUiHandler = new Handler(Looper.getMainLooper());
    private boolean hubUiRefreshPending = false;
    private final Runnable hubUiRefresh = () -> {
        hubUiRefreshPending = false;
        if (isDrawerOpen() && drawerTab == TAB_HUB) rebuildDrawer();
    };

    // Aviso compacto do Sniper/Extensao (HUD): pilula de uma linha no topo, sem bloquear toques.
    private LinearLayout hubHud;
    private View hubHudDot;
    private TextView hubHudText;
    private String lastHubHudKey = "";
    private long lastHubHudAt = 0L;
    private final HubRuntime.HudListener hubHudListener = (pane, title, message, kind) ->
            showHubHud(pane, title, message, kind);
    private final Runnable hubHudHide = () -> {
        if (hubHud == null) return;
        hubHud.animate().cancel();
        hubHud.animate().alpha(0f).setDuration(180).withEndAction(() -> {
            if (hubHud != null && hubHud.getAlpha() == 0f) hubHud.setVisibility(View.GONE);
        }).start();
    };

    /** Estado de execucao de cada tela para o vigia, status e pausa. */
    private static final class PaneRuntime {
        PaneStatus status = PaneStatus.LOADING;
        int issue = ISSUE_NONE;
        int httpCode = 0;
        String name = "";
        boolean paused = false;
        boolean loadHadError = false;
        int consecutiveFailures = 0;
        int stallCount = 0;
        int lastFrames = -1;
        boolean probePending = false;
        long probeSentAt = 0L;
        long loadStartedAt = 0L;
        long nextRetryAt = 0L;
        int generation = 0;
        int reloadCount = 0;
        String lastGoodUrl = "";
        final List<Long> crashTimes = new ArrayList<>();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        prefs = getSharedPreferences(Games.PREFS, MODE_PRIVATE);
        migrateLegacyPrefs();
        panes = Games.clampPanes(prefs.getInt(Games.KEY_PANES, Games.DEFAULT_PANES));
        activeIndex = prefs.getInt(Games.KEY_ACTIVE, 0);
        if (activeIndex < 0 || activeIndex >= panes) activeIndex = 0;
        afkKeepAwake = prefs.getBoolean(Games.KEY_AFK_24_7, true);
        muteAll = prefs.getBoolean(Games.KEY_MUTE_ALL, false);
        healthAlerts = prefs.getBoolean(Games.KEY_HEALTH_ALERTS, true);
        perfMode = PerfMode.fromKey(prefs.getString(Games.KEY_PERF_MODE, PerfMode.BALANCED.key));
        alertCenter = new AlertCenter(this);

        multiProfileSupported = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE);
        documentStartSupported = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT);
        hubRuntime = HubRuntime.get(this);
        hubRuntime.setChangeListener(() -> {
            if (hubUiRefreshPending) return;
            hubUiRefreshPending = true;
            hubUiHandler.postDelayed(hubUiRefresh, 400);
        });
        // Inspecao das paginas via adb/DevTools (so para validacao; desligado no APK final).
        WebView.setWebContentsDebuggingEnabled(WEBVIEW_DEBUG);

        // Janela: tela ligada apenas se o modo AFK 24/7 estiver ativo; o brilho segue o do
        // aparelho (sem override na janela).
        applyKeepAwake();

        // Imersivo: barras de sistema ocultas (reaparecem ao deslizar da borda).
        applyImmersive();

        loadPaneUrls();

        buildUi();

        ensurePanes(panes);
        showPane(activeIndex);

        // Servico keep-alive + wake lock (24/7).
        try {
            KeepAliveService.start(this, panes);
        } catch (Exception e) {
            Log.w(TAG, "Falha ao iniciar KeepAliveService", e);
        }

        // Permissao de notificacao (Android 13+).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
        }

        watchdogHandler.postDelayed(watchdogTick, WatchdogPolicy.WATCHDOG_TICK_MS);
        registerNetworkWatcher();
        refreshPaneUi();
    }

    /**
     * Migra uma unica vez as preferencias da versao anterior (nome antigo) para
     * {@link Games#PREFS}. Mantem telas, URLs e posicao da alca.
     */
    private void migrateLegacyPrefs() {
        if (prefs.contains(Games.KEY_PANES)) return;
        SharedPreferences legacy = getSharedPreferences(Games.PREFS_LEGACY, MODE_PRIVATE);
        Map<String, ?> all = legacy.getAll();
        if (all == null || all.isEmpty()) return;
        SharedPreferences.Editor ed = prefs.edit();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            String k = e.getKey();
            Object v = e.getValue();
            if (v instanceof Integer) ed.putInt(k, (Integer) v);
            else if (v instanceof String) ed.putString(k, (String) v);
            else if (v instanceof Boolean) ed.putBoolean(k, (Boolean) v);
            else if (v instanceof Long) ed.putLong(k, (Long) v);
            else if (v instanceof Float) ed.putFloat(k, (Float) v);
        }
        ed.apply();
    }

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

    /** Aplica o flag de tela sempre acesa conforme o modo AFK 24/7. */
    private void applyKeepAwake() {
        if (afkKeepAwake) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            clearKeepScreenOn(getWindow().getDecorView());
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    /**
     * Com o modo AFK desligado, a tela deve seguir o tempo de bloqueio do aparelho. Paginas
     * (ex.: PokeIdle via Screen Wake Lock) podem marcar keepScreenOn nas WebViews, o que faz o
     * ViewRootImpl re-adicionar FLAG_KEEP_SCREEN_ON; limpamos essas marcas periodicamente.
     */
    private void enforceKeepAwakeOff() {
        if (afkKeepAwake) return;
        if (clearKeepScreenOn(getWindow().getDecorView())) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private static boolean clearKeepScreenOn(View v) {
        if (v == null) return false;
        boolean cleared = false;
        if (v.getKeepScreenOn()) {
            v.setKeepScreenOn(false);
            cleared = true;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                if (clearKeepScreenOn(g.getChildAt(i))) cleared = true;
            }
        }
        return cleared;
    }

    private void setAfkKeepAwake(boolean enabled) {
        afkKeepAwake = enabled;
        prefs.edit().putBoolean(Games.KEY_AFK_24_7, enabled).apply();
        applyKeepAwake();
        rebuildDrawer();
    }

    /** Mute geral: aplica o estado de audio em todas as WebViews na hora. */
    private void setMuteAll(boolean enabled) {
        muteAll = enabled;
        prefs.edit().putBoolean(Games.KEY_MUTE_ALL, enabled).apply();
        for (WebView wv : webViews) {
            evaluate(wv, "window.__ilMute && window.__ilMute(" + enabled + ")");
        }
        rebuildDrawer();
    }

    private void setHealthAlerts(boolean enabled) {
        healthAlerts = enabled;
        prefs.edit().putBoolean(Games.KEY_HEALTH_ALERTS, enabled).apply();
        if (enabled) lastBatteryCheckAt = 0L;
        rebuildDrawer();
    }

    /** Modo de desempenho: reconfigura fps/passo das paginas e o intervalo do pump. */
    private void setPerfMode(PerfMode mode) {
        if (mode == null) return;
        if (mode == perfMode) {
            rebuildDrawer();
            return;
        }
        perfMode = mode;
        prefs.edit().putString(Games.KEY_PERF_MODE, mode.key).apply();
        String cfg = "window.__ilConfig && window.__ilConfig({fps:" + mode.activeFps
                + ",stepMs:" + mode.standbyStepMs + "})";
        for (WebView wv : webViews) {
            evaluate(wv, cfg);
        }
        if (pumpActive) {
            bgPumpHandler.removeCallbacks(bgPumpRunnable);
            bgPumpHandler.postDelayed(bgPumpRunnable, mode.pumpIntervalMs);
        }
        rebuildDrawer();
    }

    private String displayName(int idx) {
        String fallback = getString(R.string.pane_label, idx + 1);
        String saved = prefs.getString(Games.KEY_NAME_PREFIX + idx, "");
        if (saved == null) return fallback;
        saved = saved.trim();
        return saved.isEmpty() ? fallback : saved;
    }

    private void showRenameDialog(int idx) {
        if (idx < 0 || idx >= panes) return;
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setSingleLine(true);
        input.setFilters(new android.text.InputFilter[]{new InputFilter.LengthFilter(24)});
        String saved = prefs.getString(Games.KEY_NAME_PREFIX + idx, "");
        if (saved != null) input.setText(saved.trim());
        input.setSelection(input.getText().length());
        input.setHint(getString(R.string.rename_hint, getString(R.string.pane_label, idx + 1)));
        FrameLayout wrap = new FrameLayout(this);
        int padH = dp(20);
        wrap.setPadding(padH, dp(8), padH, 0);
        wrap.addView(input, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.rename_title))
                .setView(wrap)
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    String raw = input.getText() == null ? "" : input.getText().toString().trim();
                    if (raw.length() > 24) raw = raw.substring(0, 24).trim();
                    SharedPreferences.Editor ed = prefs.edit();
                    if (raw.isEmpty()) {
                        ed.remove(Games.KEY_NAME_PREFIX + idx);
                    } else {
                        ed.putString(Games.KEY_NAME_PREFIX + idx, raw);
                    }
                    ed.apply();
                    if (idx < paneStates.size()) {
                        paneStates.get(idx).name = raw.isEmpty()
                                ? getString(R.string.pane_label, idx + 1) : raw;
                    }
                    syncHubPane(idx);
                    rebuildDrawer();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /** Pausa/retoma uma tela: pausada nao carrega, nao recebe pump nem sondagens. */
    private void togglePanePaused(int idx) {
        if (idx < 0 || idx >= paneStates.size() || idx >= webViews.size()) return;
        PaneRuntime st = paneStates.get(idx);
        boolean pause = !st.paused;
        st.paused = pause;
        prefs.edit().putBoolean(Games.KEY_PAUSED_PREFIX + idx, pause).apply();
        st.generation++;
        st.issue = ISSUE_NONE;
        st.httpCode = 0;
        st.loadHadError = false;
        st.consecutiveFailures = 0;
        st.stallCount = 0;
        st.lastFrames = -1;
        st.probePending = false;
        st.probeSentAt = 0L;
        st.loadStartedAt = 0L;
        st.nextRetryAt = 0L;
        st.crashTimes.clear();
        if (pause) {
            st.status = PaneStatus.PAUSED;
            try {
                webViews.get(idx).stopLoading();
            } catch (Exception ignored) {
            }
            applyPaneState(idx);
        } else {
            st.status = PaneStatus.LOADING;
            loadPane(idx, retryUrl(idx), true);
        }
        refreshPaneUi();
    }

    private void loadPaneUrls() {
        paneUrls.clear();
        for (int i = 0; i < panes; i++) {
            String saved = prefs.getString(Games.KEY_URL_PREFIX + i, Games.URL_DEFAULT);
            paneUrls.add(Games.normalizeUrl(saved));
        }
    }

    /* ---------------- UI ---------------- */

    private void buildUi() {
        root = new RelativeLayout(this);
        root.setBackgroundColor(Color.BLACK);

        webContainer = new FrameLayout(this);
        webContainer.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(webContainer);

        // Aviso central quando a tela ativa esta pausada ou aguardando nova tentativa.
        paneNotice = Ui.text(this, "", 12.5f, Ui.TEXT, true);
        paneNotice.setGravity(Gravity.CENTER);
        paneNotice.setPadding(dp(14), dp(10), dp(14), dp(10));
        paneNotice.setBackground(Ui.solid(this, 0xE60B1220, 12f, 1f, Ui.PANEL_STROKE));
        paneNotice.setElevation(dp(6));
        paneNotice.setClickable(false);
        paneNotice.setFocusable(false);
        paneNotice.setVisibility(View.GONE);
        RelativeLayout.LayoutParams noticeLp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noticeLp.addRule(RelativeLayout.CENTER_IN_PARENT);
        noticeLp.leftMargin = dp(24);
        noticeLp.rightMargin = dp(24);
        root.addView(paneNotice, noticeLp);

        // Alca flutuante (abre/fecha o drawer; arrastavel na vertical). Tema Painel Noturno.
        handle = new ImageView(this);
        handle.setImageResource(R.drawable.ic_handle);
        handle.setContentDescription(getString(R.string.handle_desc));
        handle.setBackground(Ui.corners(this,
                new int[]{0xFF5B8CFF, 0xFF6D5BFF},
                GradientDrawable.Orientation.TOP_BOTTOM,
                new float[]{24, 24, 0, 0, 0, 0, 24, 24}, 0, 0));
        handle.setPadding(dp(11), dp(11), dp(11), dp(11));
        handle.setElevation(dp(8));
        RelativeLayout.LayoutParams hp = new RelativeLayout.LayoutParams(dp(48), dp(76));
        hp.addRule(RelativeLayout.ALIGN_PARENT_END);
        hp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        hp.setMargins(0, savedHandleY(), 0, dp(16));
        root.addView(handle, hp);
        installHandleTouch(hp);

        // Drawer (largura 0 = fechado): painel translucido azul-marinho com cantos arredondados.
        drawer = new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setBackground(Ui.corners(this,
                new int[]{0xF2101626, 0xF7090C16},
                GradientDrawable.Orientation.TOP_BOTTOM,
                new float[]{0, 0, 30, 30, 30, 30, 0, 0}, 1f, Ui.PANEL_STROKE));
        drawer.setGravity(Gravity.START);
        drawer.setPadding(dp(16), dp(18), dp(16), dp(14));
        drawer.setLayoutParams(new RelativeLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
        drawer.setElevation(dp(14));
        root.addView(drawer);

        // Pilula de aviso do Sniper (HUD compacto): topo central (na faixa acima do cabecalho
        // do jogo), uma linha com reticencias, some sozinha e nao intercepta toques (vai por
        // cima do WebView ativo).
        hubHud = new LinearLayout(this);
        hubHud.setOrientation(LinearLayout.HORIZONTAL);
        hubHud.setGravity(Gravity.CENTER_VERTICAL);
        hubHud.setPadding(dp(10), dp(4), dp(12), dp(4));
        hubHud.setBackground(Ui.solid(this, 0xF20B1220, 16f, 1f, Ui.PANEL_STROKE));
        hubHud.setElevation(dp(20));
        hubHud.setClickable(false);
        hubHud.setFocusable(false);
        hubHud.setLongClickable(false);
        hubHud.setVisibility(View.GONE);
        hubHudDot = new View(this);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dotLp.rightMargin = dp(7);
        hubHud.addView(hubHudDot, dotLp);
        hubHudText = Ui.text(this, "", 10.5f, Ui.TEXT, true);
        hubHudText.setSingleLine(true);
        hubHudText.setEllipsize(TextUtils.TruncateAt.END);
        hubHudText.setClickable(false);
        hubHudText.setFocusable(false);
        hubHudText.setLongClickable(false);
        hubHud.addView(hubHudText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        RelativeLayout.LayoutParams hudLp = new RelativeLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hudLp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        hudLp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        hudLp.leftMargin = dp(12);
        hudLp.rightMargin = dp(12);
        hudLp.topMargin = dp(5);
        root.addView(hubHud, hudLp);

        setContentView(root);
        rebuildDrawer();
    }

    /** Cor de destaque por severidade do aviso (mesmos tons da paleta do Painel Noturno). */
    private static int hudAccent(String kind) {
        if ("success".equals(kind) || "confirmed".equals(kind)) return 0xFF34D399;
        if ("shiny".equals(kind)) return 0xFFF2C14E;
        if ("warning".equals(kind) || "slot_limit".equals(kind) || "scheduled".equals(kind)) return 0xFFF0A03C;
        if ("error".equals(kind) || "rejected".equals(kind)) return 0xFFF87171;
        return 0xFF8FB2FF;
    }

    /** Mostra o aviso compacto no topo; chamado na thread principal pelo HubRuntime. */
    private void showHubHud(int paneIdx, String title, String message, String kind) {
        if (hubHud == null || isFinishing()) return;
        String t = title == null ? "" : title.trim();
        String m = message == null ? "" : message.trim();
        if (t.isEmpty() && m.isEmpty()) return;
        long now = SystemClock.uptimeMillis();
        String key = kind + "|" + t + "|" + m;
        if (key.equals(lastHubHudKey) && now - lastHubHudAt < 1500L) return;
        lastHubHudKey = key;
        lastHubHudAt = now;

        int accent = hudAccent(kind);
        String paneName = (paneIdx >= 0 && paneIdx < panes)
                ? displayName(paneIdx) : getString(R.string.pane_label, Math.max(0, paneIdx) + 1);
        StringBuilder line = new StringBuilder();
        if (!paneName.isEmpty()) line.append(paneName).append(" \u00B7 ");
        if (!t.isEmpty()) line.append(t).append(" \u00B7 ");
        line.append(m);

        hubHudDot.setBackground(Ui.oval(this, accent, 0, 0));
        hubHud.setBackground(Ui.solid(this, 0xF20B1220, 16f, 1f,
                0x66000000 | (accent & 0x00FFFFFF)));
        hubHudText.setText(line.toString());
        hubHud.animate().cancel();
        hubHud.setVisibility(View.VISIBLE);
        hubHud.setAlpha(1f);
        hubUiHandler.removeCallbacks(hubHudHide);
        hubUiHandler.postDelayed(hubHudHide, 2800L);
    }

    private int savedHandleY() {
        int maxY = getResources().getDisplayMetrics().heightPixels - dp(80);
        int y = prefs.getInt(Games.KEY_HANDLE_Y, (int) (getResources().getDisplayMetrics().heightPixels * 0.35f));
        if (y < dp(8)) y = dp(8);
        if (y > maxY) y = maxY;
        return y;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void installHandleTouch(RelativeLayout.LayoutParams hp) {
        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        final float[] down = new float[2];
        final int[] startMargin = new int[2];
        handle.setOnTouchListener((v, ev) -> {
            RelativeLayout.LayoutParams lp = (RelativeLayout.LayoutParams) v.getLayoutParams();
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = ev.getRawX();
                    down[1] = ev.getRawY();
                    startMargin[0] = lp.topMargin;
                    startMargin[1] = lp.rightMargin;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(ev.getRawY() - down[1]) > slop) {
                        int newTop = startMargin[0] + (int) (ev.getRawY() - down[1]);
                        int maxTop = getResources().getDisplayMetrics().heightPixels - v.getHeight() - dp(16);
                        if (newTop < dp(8)) newTop = dp(8);
                        if (newTop > maxTop) newTop = maxTop;
                        lp.topMargin = newTop;
                        v.setLayoutParams(lp);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    boolean moved = Math.abs(ev.getRawY() - down[1]) > slop;
                    if (!moved && ev.getActionMasked() == MotionEvent.ACTION_UP) {
                        v.performClick();
                    } else {
                        prefs.edit().putInt(Games.KEY_HANDLE_Y, lp.topMargin).apply();
                    }
                    return true;
                default:
                    return false;
            }
        });
        handle.setOnClickListener(v -> setDrawerOpen(!isDrawerOpen()));
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }

    private void rebuildDrawer() {
        if (drawerScroll != null) drawerScrollY = drawerScroll.getScrollY();
        if (healthView != null) healthView.stop();
        healthView = null;
        drawerStatusViews.clear();
        drawerStatusDots.clear();
        drawerPauseIcons.clear();
        drawer.removeAllViews();

        ScrollView scroll = new ScrollView(this);
        drawerScroll = scroll;
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        drawer.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Cabecalho: titulo + resumo dos jogos + contador de telas.
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.text(this, getString(R.string.drawer_title), 25f, Ui.TITLE, true);
        title.setLetterSpacing(-0.01f);
        left.addView(title);
        TextView sub = Ui.text(this, gamesSummary(), 11.5f, Ui.TEXT2, false);
        sub.setPadding(0, dp(3), 0, 0);
        left.addView(sub);
        header.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout counter = new LinearLayout(this);
        counter.setOrientation(LinearLayout.VERTICAL);
        counter.setGravity(Gravity.CENTER);
        counter.setBackground(Ui.solid(this, 0x295B8CFF, 13f, 1f, 0x7384A4FF));
        counter.setPadding(dp(10), dp(6), dp(10), dp(6));
        TextView count = Ui.text(this, String.valueOf(panes), 20f, Ui.TITLE, true);
        count.setGravity(Gravity.CENTER);
        counter.addView(count);
        TextView countLbl = Ui.text(this, getString(R.string.drawer_counter_sub, panes), 8f, 0xFFA9BBFF, true);
        countLbl.setLetterSpacing(0.06f);
        counter.addView(countLbl);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(8);
        header.addView(counter, clp);
        content.addView(header);

        // Abas: Telas | Saude | Hub.
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(Ui.solid(this, 0x12FFFFFF, 13f, 1f, 0x12FFFFFF));
        tabs.setPadding(dp(4), dp(4), dp(4), dp(4));
        for (int t = 0; t < 3; t++) {
            final int tab = t;
            boolean sel = drawerTab == t;
            TextView b = Ui.text(this, getString(tabTitle(t)),
                    12.5f, sel ? Ui.TITLE : Ui.TEXT2, sel);
            b.setSingleLine(true);
            b.setGravity(Gravity.CENTER);
            b.setClickable(true);
            b.setFocusable(true);
            if (sel) {
                b.setBackground(Ui.gradient(this, new int[]{0xFF5B8CFF, 0xFF7C5CFF},
                        GradientDrawable.Orientation.LEFT_RIGHT, 10f, 0, 0));
            }
            b.setOnClickListener(v -> {
                if (drawerTab != tab) {
                    drawerTab = tab;
                    rebuildDrawer();
                }
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(38), 1f);
            blp.setMargins(dp(2), 0, dp(2), 0);
            tabs.addView(b, blp);
        }
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(14);
        content.addView(tabs, tlp);

        LinearLayout.LayoutParams globalLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        globalLp.topMargin = dp(10);
        content.addView(buildToggleRow(getString(R.string.afk_title),
                getString(R.string.afk_sub_on), getString(R.string.afk_sub_off),
                getString(R.string.afk_desc_on), getString(R.string.afk_desc_off),
                afkKeepAwake, () -> setAfkKeepAwake(!afkKeepAwake)), globalLp);
        LinearLayout.LayoutParams muteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        muteLp.topMargin = dp(8);
        content.addView(buildToggleRow(getString(R.string.mute_title),
                getString(R.string.mute_sub_on), getString(R.string.mute_sub_off),
                getString(R.string.mute_desc_on), getString(R.string.mute_desc_off),
                muteAll, () -> setMuteAll(!muteAll)), muteLp);
        LinearLayout.LayoutParams perfLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        perfLp.topMargin = dp(12);
        content.addView(buildPerfSelector(), perfLp);

        if (drawerTab == TAB_HEALTH) {
            LinearLayout.LayoutParams alertLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alertLp.topMargin = dp(10);
            content.addView(buildToggleRow(getString(R.string.alerts_title),
                    getString(R.string.alerts_sub_on), getString(R.string.alerts_sub_off),
                    getString(R.string.alerts_desc_on), getString(R.string.alerts_desc_off),
                    healthAlerts, () -> setHealthAlerts(!healthAlerts)), alertLp);
            healthView = new HealthView(this, perfMode.activeFps);
            content.addView(healthView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else if (drawerTab == TAB_HUB) {
            buildHubTab(content);
        } else {
            buildScreensTab(content);
        }

        // Rodape fixo: dica + FECHAR + versao.
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        TextView hint = Ui.text(this, getString(R.string.handle_hint), 10f, Ui.TEXT2, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(10), 0, dp(8));
        footer.addView(hint);
        TextView close = Ui.clickable(this, getString(R.string.btn_close), 13f, Ui.CLOSE_FG, true,
                Ui.ripple(Ui.solid(this, Ui.CLOSE_BG, 13f, 1f, Ui.CLOSE_STROKE)), 48);
        close.setLetterSpacing(0.1f);
        Ui.icon(close, this, R.drawable.ic_close, Ui.CLOSE_FG, 7f);
        close.setOnClickListener(v -> setDrawerOpen(false));
        footer.addView(close, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView version = Ui.text(this, getString(R.string.version_footer, BuildConfig.VERSION_NAME),
                9.5f, Ui.LABEL, false);
        version.setGravity(Gravity.CENTER);
        version.setPadding(0, dp(8), 0, 0);
        footer.addView(version);
        drawer.addView(footer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        content.requestLayout();
        final int restoreY = drawerScrollY;
        scroll.post(() -> {
            View child = scroll.getChildAt(0);
            int max = child == null ? 0 : Math.max(0, child.getHeight() - scroll.getHeight());
            scroll.scrollTo(0, Math.min(restoreY, max));
        });
        if (drawerTab == TAB_HEALTH && isDrawerOpen()) {
            int idx = shownIndex >= 0 ? shownIndex : activeIndex;
            WebView wv = (idx >= 0 && idx < webViews.size()) ? webViews.get(idx) : null;
            healthView.start(wv);
        }
        refreshPaneUi();
    }

    private static int tabTitle(int tab) {
        if (tab == TAB_HEALTH) return R.string.tab_health;
        if (tab == TAB_HUB) return R.string.tab_hub;
        return R.string.tab_screens;
    }

    private static boolean boolVal(Map<String, Object> map, String key, boolean fallback) {
        if (map == null) return fallback;
        Object v = map.get(key);
        return v instanceof Boolean ? (Boolean) v : fallback;
    }

    private static long longVal(Map<String, Object> map, String key, long fallback) {
        if (map == null) return fallback;
        Object v = map.get(key);
        return v instanceof Number ? ((Number) v).longValue() : fallback;
    }

    private static long clampLong(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String formatMillis(long millis) {
        try {
            return new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault())
                    .format(new Date(millis));
        } catch (Exception e) {
            return String.valueOf(millis);
        }
    }

    /** Aba Hub: controles das automacoes portadas do PokeIdle Hub e status do Passe. */
    private void buildHubTab(LinearLayout content) {
        if (hubRuntime == null) return;
        HubStore store = hubRuntime.store();
        Map<String, Object> g = store.getGlobal();
        final boolean enabled = boolVal(g, "enabled", false);
        final long intervalMs = clampLong(longVal(g, "intervalMs", 800L), 150L, 5000L);
        final boolean potencial = boolVal(g, "hub_potencial", true);
        final boolean passeOn = boolVal(g, "hub_passe_auto", false);

        TextView credit = Ui.text(this, getString(R.string.hub_credit), 9.5f, Ui.LABEL, false);
        credit.setPadding(0, dp(10), 0, 0);
        credit.setLineSpacing(dp(1), 1f);
        content.addView(credit);

        LinearLayout.LayoutParams capLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        capLp.topMargin = dp(8);
        content.addView(buildToggleRow(getString(R.string.hub_auto_capture_title),
                getString(R.string.hub_auto_capture_sub_on), getString(R.string.hub_auto_capture_sub_off),
                getString(R.string.hub_auto_capture_desc_on), getString(R.string.hub_auto_capture_desc_off),
                enabled, () -> {
                    hubRuntime.setGlobal(Collections.singletonMap("enabled", !enabled));
                    rebuildDrawer();
                }), capLp);

        LinearLayout.LayoutParams intLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        intLp.topMargin = dp(8);
        content.addView(buildHubIntervalRow(intervalMs), intLp);

        LinearLayout.LayoutParams potLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        potLp.topMargin = dp(8);
        content.addView(buildToggleRow(getString(R.string.hub_potencial_title),
                getString(R.string.hub_potencial_sub_on), getString(R.string.hub_potencial_sub_off),
                getString(R.string.hub_potencial_desc_on), getString(R.string.hub_potencial_desc_off),
                potencial, () -> {
                    hubRuntime.setGlobal(Collections.singletonMap("hub_potencial", !potencial));
                    rebuildDrawer();
                }), potLp);

        LinearLayout.LayoutParams passeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        passeLp.topMargin = dp(8);
        content.addView(buildToggleRow(getString(R.string.hub_passe_title),
                getString(R.string.hub_passe_sub_on), getString(R.string.hub_passe_sub_off),
                getString(R.string.hub_passe_desc_on), getString(R.string.hub_passe_desc_off),
                passeOn, () -> {
                    if (!passeOn) {
                        hubRuntime.setGlobal(Collections.singletonMap("hub_passe_auto", true));
                        hubRuntime.resetPasseProxima(panes);
                    } else {
                        hubRuntime.setGlobal(Collections.singletonMap("hub_passe_auto", false));
                    }
                    rebuildDrawer();
                }), passeLp);

        // Status do Passe por tela (ultimo resgate e proxima tentativa).
        LinearLayout statusCard = new LinearLayout(this);
        statusCard.setOrientation(LinearLayout.VERTICAL);
        statusCard.setBackground(Ui.solid(this, 0x0CFFFFFF, 13f, 1f, 0x16FFFFFF));
        statusCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        TextView statusTitle = Ui.text(this, getString(R.string.hub_passe_status_title), 11f,
                Ui.TITLE, true);
        statusCard.addView(statusTitle);
        long now = System.currentTimeMillis();
        for (int i = 0; i < panes; i++) {
            Map<String, Object> p = store.getPaneOnly(i);
            String lastText = null;
            Object rawUltimo = p == null ? null : p.get("passe_ultimo");
            if (rawUltimo instanceof Map) {
                Map<?, ?> u = (Map<?, ?>) rawUltimo;
                Object quando = u.get("quando");
                if (quando instanceof Number) {
                    Object texto = u.get("texto");
                    String txt = texto == null ? "" : String.valueOf(texto);
                    lastText = getString(R.string.hub_passe_last,
                            formatMillis(((Number) quando).longValue()), txt);
                }
            }
            String nextText = null;
            long proxima = longVal(p, "passe_proxima", 0L);
            if (proxima > now) {
                nextText = getString(R.string.hub_passe_next, formatMillis(proxima));
            }
            String details;
            if (lastText == null && nextText == null) {
                details = getString(R.string.hub_passe_none);
            } else if (lastText != null && nextText != null) {
                details = lastText + " \u00b7 " + nextText;
            } else {
                details = lastText != null ? lastText : nextText;
            }
            String nome = displayName(i);
            SpannableStringBuilder sb = new SpannableStringBuilder();
            sb.append(nome);
            sb.setSpan(new StyleSpan(Typeface.BOLD), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(": ").append(details);
            TextView line = Ui.text(this, sb.toString(), 10.5f, Ui.TEXT2, false);
            line.setPadding(0, dp(5), 0, 0);
            statusCard.addView(line);
        }
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = dp(8);
        content.addView(statusCard, stLp);

        TextView cockpit = Ui.clickable(this, getString(R.string.hub_open_cockpit), 13.5f,
                Color.WHITE, true, Ui.ripple(Ui.gradient(this,
                        new int[]{0xFF5B8CFF, 0xFF7C5CFF},
                        GradientDrawable.Orientation.LEFT_RIGHT, 13f, 0, 0)), 48);
        cockpit.setMinHeight(dp(48));
        cockpit.setPadding(dp(12), dp(10), dp(12), dp(10));
        cockpit.setOnClickListener(v -> {
            setDrawerOpen(false);
            try {
                startActivity(new Intent(MainActivity.this, CockpitActivity.class));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, R.string.cockpit_title, Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams ckLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ckLp.topMargin = dp(10);
        content.addView(cockpit, ckLp);

        TextView hubHint = Ui.text(this, getString(R.string.hub_hint), 10f, Ui.TEXT2, false);
        hubHint.setPadding(dp(10), dp(6), dp(10), dp(6));
        hubHint.setLineSpacing(dp(1), 1f);
        content.addView(hubHint);
    }

    /** Linha do intervalo do Auto capturar, com passo de 50 ms entre 150 e 5000 ms. */
    private LinearLayout buildHubIntervalRow(final long ms) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setPadding(dp(12), dp(8), dp(12), dp(8));
        row.setBackground(Ui.solid(this, 0x0CFFFFFF, 13f, 1f, 0x16FFFFFF));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.text(this, getString(R.string.hub_interval_title), 13.5f, Ui.TEXT, true));
        TextView value = Ui.text(this, getString(R.string.hub_interval_value, ms), 11f,
                Ui.GREEN_FG, true);
        value.setPadding(0, dp(3), 0, 0);
        texts.addView(value);
        TextView desc = Ui.text(this, getString(R.string.hub_interval_desc), 9.5f, Ui.TEXT2, false);
        desc.setPadding(0, dp(2), 0, 0);
        texts.addView(desc);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView dec = Ui.clickable(this, "\u2212", 20f, Ui.TITLE, true,
                Ui.ripple(Ui.solid(this, Ui.BTN, 12f, 1f, Ui.BTN_STROKE)), 44);
        dec.setMinWidth(dp(44));
        dec.setContentDescription(getString(R.string.hub_desc_dec));
        dec.setOnClickListener(v -> changeHubInterval(ms, -50L));
        LinearLayout.LayoutParams decLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        decLp.leftMargin = dp(6);
        row.addView(dec, decLp);

        TextView inc = Ui.clickable(this, "+", 20f, Ui.TITLE, true,
                Ui.ripple(Ui.solid(this, Ui.BTN, 12f, 1f, Ui.BTN_STROKE)), 44);
        inc.setMinWidth(dp(44));
        inc.setContentDescription(getString(R.string.hub_desc_inc));
        inc.setOnClickListener(v -> changeHubInterval(ms, 50L));
        LinearLayout.LayoutParams incLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        incLp.leftMargin = dp(6);
        row.addView(inc, incLp);
        return row;
    }

    private void changeHubInterval(long ms, long delta) {
        if (hubRuntime == null) return;
        long base = Math.round(ms / 50.0) * 50L;
        long next = clampLong(base + delta, 150L, 5000L);
        if (next == ms) return;
        hubRuntime.setGlobal(Collections.singletonMap("intervalMs", next));
        rebuildDrawer();
    }

    /** Linha global com titulo, subtitulo e switch em pilula (AFK, mute, alertas). */
    private LinearLayout buildToggleRow(String titleText, String subOn, String subOff,
                                        String descOn, String descOff, boolean on,
                                        Runnable onToggle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(56));
        row.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable bg = on
                ? Ui.gradient(this, new int[]{0x4D34D399, 0x1A5B8CFF},
                        GradientDrawable.Orientation.LEFT_RIGHT, 13f, 1f, 0x8C34D399)
                : Ui.solid(this, 0x0CFFFFFF, 13f, 1f, 0x16FFFFFF);
        row.setBackground(Ui.ripple(bg));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(on ? descOn : descOff);
        row.setOnClickListener(v -> onToggle.run());

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.text(this, titleText, 13.5f, on ? Ui.TITLE : Ui.TEXT, true);
        texts.addView(title);
        TextView sub = Ui.text(this, on ? subOn : subOff, 10f, on ? Ui.GREEN_FG : Ui.TEXT2, false);
        sub.setPadding(0, dp(3), 0, 0);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout track = new FrameLayout(this);
        track.setBackground(on
                ? Ui.solid(this, Ui.GREEN, 12f, 1f, 0xFF2BBF86)
                : Ui.solid(this, 0xFF2B3346, 12f, 1f, 0xFF5A6782));
        View knob = new View(this);
        knob.setBackground(Ui.oval(this, on ? Color.WHITE : 0xFFC4CEE4, 0, 0));
        knob.setElevation(dp(1));
        FrameLayout.LayoutParams klp = new FrameLayout.LayoutParams(dp(18), dp(18));
        klp.gravity = (on ? Gravity.END : Gravity.START) | Gravity.CENTER_VERTICAL;
        klp.setMargins(dp(3), 0, dp(3), 0);
        track.addView(knob, klp);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(44), dp(24));
        tlp.leftMargin = dp(10);
        row.addView(track, tlp);
        return row;
    }

    /** Seletor de modo de desempenho (Economico / Equilibrado / Desempenho). */
    private LinearLayout buildPerfSelector() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView section = Ui.text(this, getString(R.string.perf_section), 10.5f, Ui.LABEL, true);
        section.setLetterSpacing(0.12f);
        section.setPadding(dp(2), 0, 0, dp(7));
        box.addView(section);

        PerfMode[] modes = {PerfMode.ECO, PerfMode.BALANCED, PerfMode.PERFORMANCE};
        int[] labels = {R.string.perf_eco, R.string.perf_balanced, R.string.perf_perf};
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setContentDescription(getString(R.string.perf_desc, getString(perfModeLabelRes())));
        for (int i = 0; i < modes.length; i++) {
            final PerfMode mode = modes[i];
            boolean sel = mode == perfMode;
            TextView b = Ui.text(this, getString(labels[i]), 11f, sel ? Color.WHITE : Ui.TEXT2, sel);
            b.setGravity(Gravity.CENTER);
            b.setSingleLine(true);
            b.setClickable(true);
            b.setFocusable(true);
            b.setMinHeight(dp(40));
            b.setBackground(Ui.ripple(sel
                    ? Ui.gradient(this, new int[]{0xFF5B8CFF, 0xFF7C5CFF},
                            GradientDrawable.Orientation.LEFT_RIGHT, 10f, 0, 0)
                    : Ui.solid(this, 0x0CFFFFFF, 10f, 1f, 0x14FFFFFF)));
            b.setOnClickListener(v -> setPerfMode(mode));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            blp.setMargins(dp(2), 0, dp(2), 0);
            row.addView(b, blp);
        }
        box.addView(row);
        TextView desc = Ui.text(this, getString(perfModeDescRes()), 9.5f, Ui.TEXT2, false);
        desc.setPadding(dp(2), dp(6), 0, 0);
        box.addView(desc);
        return box;
    }

    private int perfModeLabelRes() {
        switch (perfMode) {
            case ECO: return R.string.perf_eco;
            case PERFORMANCE: return R.string.perf_perf;
            default: return R.string.perf_balanced;
        }
    }

    private int perfModeDescRes() {
        switch (perfMode) {
            case ECO: return R.string.perf_eco_desc;
            case PERFORMANCE: return R.string.perf_perf_desc;
            default: return R.string.perf_balanced_desc;
        }
    }

    private String gamesSummary() {
        int io = 0, valor = 0, custom = 0;
        for (int i = 0; i < panes; i++) {
            String u = i < paneUrls.size() ? paneUrls.get(i) : Games.URL_DEFAULT;
            String n = Games.normalizeUrl(u);
            if (Games.URL_POKEIDLE_IO.equals(n)) io++;
            else if (Games.URL_VALOR_IDLE.equals(n)) valor++;
            else custom++;
        }
        StringBuilder sb = new StringBuilder();
        if (io > 0) appendPart(sb, getString(R.string.summary_count, io, getString(R.string.btn_pokeidle_io)));
        if (valor > 0) appendPart(sb, getString(R.string.summary_count, valor, getString(R.string.btn_valor_idle)));
        if (custom > 0) {
            String label = getString(custom == 1
                    ? R.string.summary_custom : R.string.summary_custom_plural);
            appendPart(sb, getString(R.string.summary_count, custom, label));
        }
        if (sb.length() == 0) {
            return getString(R.string.drawer_subtitle,
                    shownIndex >= 0 ? shownIndex + 1 : activeIndex + 1, panes);
        }
        return sb.toString();
    }

    private static void appendPart(StringBuilder sb, String part) {
        if (sb.length() > 0) sb.append(" · ");
        sb.append(part);
    }

    private String gameLabelForUrl(String url) {
        String n = Games.normalizeUrl(url);
        if (Games.URL_POKEIDLE_IO.equals(n)) return getString(R.string.btn_pokeidle_io);
        if (Games.URL_VALOR_IDLE.equals(n)) return getString(R.string.btn_valor_idle);
        return getString(R.string.btn_custom_short);
    }

    private void buildScreensTab(LinearLayout content) {
        content.addView(sectionLabel(getString(R.string.section_screens)));
        for (int i = 0; i < panes; i++) {
            String url = i < paneUrls.size() ? paneUrls.get(i) : Games.URL_DEFAULT;
            content.addView(screenRow(i, i == activeIndex, url));
        }

        content.addView(sectionLabel(getString(R.string.section_pane_count)));
        LinearLayout step = new LinearLayout(this);
        step.setOrientation(LinearLayout.HORIZONTAL);
        step.setGravity(Gravity.CENTER_VERTICAL);
        TextView count = Ui.text(this, getString(R.string.panes_stepper, panes, Games.MAX_PANES),
                13f, Ui.TEXT, true);
        step.addView(count, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView minus = stepButton("−", getString(R.string.desc_dec_panes));
        minus.setOnClickListener(v -> changePanes(panes - 1));
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(42), dp(42));
        mlp.leftMargin = dp(8);
        step.addView(minus, mlp);
        TextView plus = stepButton("+", getString(R.string.desc_inc_panes));
        plus.setOnClickListener(v -> changePanes(panes + 1));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(42), dp(42));
        plp.leftMargin = dp(8);
        step.addView(plus, plp);
        content.addView(step);

        content.addView(sectionLabel(getString(R.string.section_game)));
        String currentUrl = (activeIndex >= 0 && activeIndex < paneUrls.size())
                ? paneUrls.get(activeIndex) : Games.URL_DEFAULT;
        String normalizedCurrent = Games.normalizeUrl(currentUrl);
        String[] labels = {
                getString(R.string.btn_pokeidle_io),
                getString(R.string.btn_valor_idle),
                getString(R.string.btn_custom_url)
        };
        String[] urls = {Games.URL_POKEIDLE_IO, Games.URL_VALOR_IDLE, null};
        for (int i = 0; i < urls.length; i++) {
            boolean selected = urls[i] != null
                    ? Games.normalizeUrl(urls[i]).equals(normalizedCurrent)
                    : Games.isCustomUrl(currentUrl);
            String label = labels[i];
            if (urls[i] == null && selected) label = getString(R.string.custom_in_use, label);
            final int which = i;
            content.addView(gameOptionRow(label, selected, v -> chooseGameForActive(which)));
        }

        content.addView(sectionLabel(getString(R.string.section_actions)));
        TextView rename = actionButton(getString(R.string.btn_rename), R.drawable.ic_edit, 13f);
        rename.setOnClickListener(v -> showRenameDialog(activeIndex));
        LinearLayout.LayoutParams renameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        renameLp.bottomMargin = dp(8);
        content.addView(rename, renameLp);

        TextView same = actionButton(getString(R.string.btn_same_all), R.drawable.ic_same_all, 13f);
        same.setOnClickListener(v -> confirmApplySameGameToAll());
        LinearLayout.LayoutParams sameLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sameLp.bottomMargin = dp(8);
        content.addView(same, sameLp);

        LinearLayout reloadRow = new LinearLayout(this);
        reloadRow.setOrientation(LinearLayout.HORIZONTAL);
        reloadRow.setBaselineAligned(false);
        TextView reload = actionButton(getString(R.string.btn_reload), R.drawable.ic_refresh, 11.5f);
        reload.setOnClickListener(v -> reloadActive());
        TextView reloadAll = actionButton(getString(R.string.btn_reload_all), R.drawable.ic_reload_all, 11.5f);
        reloadAll.setOnClickListener(v -> reloadAll());
        LinearLayout.LayoutParams r1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        r1.rightMargin = dp(4);
        LinearLayout.LayoutParams r2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        r2.leftMargin = dp(4);
        reloadRow.addView(reload, r1);
        reloadRow.addView(reloadAll, r2);
        content.addView(reloadRow);

        if (!multiProfileSupported) {
            TextView warn = Ui.text(this, getString(R.string.multi_profile_warn), 11f, Ui.TEXT2, false);
            warn.setPadding(dp(2), dp(10), 0, 0);
            content.addView(warn);
        }
    }

    private TextView sectionLabel(String value) {
        TextView tv = Ui.text(this, value, 10.5f, Ui.LABEL, true);
        tv.setLetterSpacing(0.12f);
        tv.setPadding(dp(2), dp(14), 0, dp(8));
        return tv;
    }

    private LinearLayout screenRow(int idx, boolean active, String url) {
        PaneRuntime st = idx < paneStates.size() ? paneStates.get(idx) : null;
        String display = displayName(idx);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(10), dp(7), dp(8), dp(7));
        GradientDrawable bg = active
                ? Ui.gradient(this, new int[]{0x4D5B8CFF, 0x1A7C5CFF},
                        GradientDrawable.Orientation.LEFT_RIGHT, 14f, 1f, 0x8C84A4FF)
                : Ui.solid(this, 0x0CFFFFFF, 14f, 1f, 0x12FFFFFF);
        row.setBackground(Ui.ripple(bg));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(active ? getString(R.string.pane_desc_active, display) : display);
        row.setOnClickListener(v -> {
            showPane(idx);
            setDrawerOpen(false);
        });
        row.setOnLongClickListener(v -> {
            showRenameDialog(idx);
            return true;
        });

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView num = Ui.text(this, String.valueOf(idx + 1), 12f, active ? Color.WHITE : 0xFFC7D2FE, true);
        num.setGravity(Gravity.CENTER);
        num.setBackground(active
                ? Ui.gradient(this, new int[]{0xFF5B8CFF, 0xFF7C5CFF},
                        GradientDrawable.Orientation.TL_BR, 9f, 0, 0)
                : Ui.solid(this, 0x14FFFFFF, 9f, 0, 0));
        top.addView(num, new LinearLayout.LayoutParams(dp(26), dp(26)));

        TextView name = Ui.text(this, display, 14f, Ui.TITLE, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nlp.leftMargin = dp(8);
        top.addView(name, nlp);

        ImageView edit = rowIconButton(R.drawable.ic_edit, Ui.TEXT2,
                getString(R.string.desc_edit_pane, display), v -> showRenameDialog(idx));
        top.addView(edit, new LinearLayout.LayoutParams(dp(32), dp(32)));

        boolean paused = st != null && st.paused;
        ImageView pause = rowIconButton(paused ? R.drawable.ic_play : R.drawable.ic_pause,
                paused ? Ui.GREEN_FG : Ui.TEXT2,
                getString(paused ? R.string.desc_resume_pane : R.string.desc_pause_pane, display),
                v -> togglePanePaused(idx));
        pause.setTag(paused);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(dp(32), dp(32));
        plp.leftMargin = dp(4);
        top.addView(pause, plp);
        if (st != null) drawerPauseIcons.put(idx, pause);
        row.addView(top);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(6);
        blp.leftMargin = dp(34);

        TextView tag = Ui.text(this, gameLabelForUrl(url), 9.5f, tagFg(url), true);
        tag.setPadding(dp(8), dp(3), dp(8), dp(3));
        tag.setBackground(Ui.solid(this, tagBg(url), 100f, 0, 0));
        tag.setSingleLine(true);
        bottom.addView(tag, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View dot = new View(this);
        dot.setBackground(Ui.oval(this, Ui.TEXT2, 0, 0));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(7), dp(7));
        dlp.leftMargin = dp(8);
        bottom.addView(dot, dlp);

        TextView status = Ui.text(this, "", 10f, Ui.TEXT2, false);
        status.setSingleLine(true);
        status.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        slp.leftMargin = dp(5);
        bottom.addView(status, slp);
        row.addView(bottom, blp);

        if (st != null) {
            drawerStatusDots.put(idx, dot);
            drawerStatusViews.put(idx, status);
        }
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(6);
        row.setLayoutParams(rlp);
        return row;
    }

    private ImageView rowIconButton(int res, int tint, String desc, View.OnClickListener click) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        iv.setColorFilter(tint);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        iv.setPadding(dp(7), dp(7), dp(7), dp(7));
        iv.setBackground(Ui.ripple(Ui.solid(this, 0x0DFFFFFF, 9f, 1f, 0x14FFFFFF)));
        iv.setClickable(true);
        iv.setFocusable(true);
        iv.setContentDescription(desc);
        iv.setOnClickListener(click);
        return iv;
    }

    private static int tagBg(String url) {
        String n = Games.normalizeUrl(url);
        if (Games.URL_POKEIDLE_IO.equals(n)) return 0x388B5CF6;
        if (Games.URL_VALOR_IDLE.equals(n)) return 0x3314B8A6;
        return 0x2E94A3B8;
    }

    private static int tagFg(String url) {
        String n = Games.normalizeUrl(url);
        if (Games.URL_POKEIDLE_IO.equals(n)) return 0xFFC9BCFF;
        if (Games.URL_VALOR_IDLE.equals(n)) return 0xFF6EE7D8;
        return 0xFFCBD5E1;
    }

    private TextView stepButton(String symbol, String desc) {
        TextView b = Ui.clickable(this, symbol, 20f, Ui.TEXT, true,
                Ui.ripple(Ui.solid(this, Ui.BTN, 11f, 1f, Ui.BTN_STROKE)), 42);
        b.setContentDescription(desc);
        return b;
    }

    private LinearLayout gameOptionRow(String label, boolean selected, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(46));
        row.setPadding(dp(12), 0, dp(10), 0);
        GradientDrawable bg = selected
                ? Ui.gradient(this, new int[]{0x4D5B8CFF, 0x1A7C5CFF},
                        GradientDrawable.Orientation.LEFT_RIGHT, 12f, 1f, 0x8C84A4FF)
                : Ui.solid(this, 0x0BFFFFFF, 12f, 1f, 0x12FFFFFF);
        row.setBackground(Ui.ripple(bg));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(click);

        FrameLayout radio = new FrameLayout(this);
        View outer = new View(this);
        outer.setBackground(Ui.oval(this, 0x00000000, 2f, selected ? Ui.ACCENT : 0xFF4B5875));
        radio.addView(outer, new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER));
        if (selected) {
            View inner = new View(this);
            inner.setBackground(Ui.oval(this, Ui.ACCENT, 0, 0));
            radio.addView(inner, new FrameLayout.LayoutParams(dp(8), dp(8), Gravity.CENTER));
        }
        row.addView(radio, new LinearLayout.LayoutParams(dp(18), dp(18)));

        TextView tv = Ui.text(this, label, 14f, selected ? Ui.TITLE : Ui.TEXT2, selected);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(9);
        row.addView(tv, lp);

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(6);
        row.setLayoutParams(rlp);
        return row;
    }

    private TextView actionButton(String label, int iconRes, float sizeDp) {
        Drawable bg = Ui.ripple(Ui.solid(this, Ui.BTN, 12f, 1f, Ui.BTN_STROKE));
        TextView b = Ui.clickable(this, label, sizeDp, 0xFFE3E9F7, true, bg, 46);
        b.setPadding(dp(8), dp(6), dp(8), dp(6));
        b.setMaxLines(2);
        Ui.icon(b, this, iconRes, Ui.ACCENT, 6f);
        return b;
    }

    /* ---------------- WebViews / telas ---------------- */

    private void ensurePanes(int target) {
        // URLs primeiro: cobre telas novas com a URL salva (ou padrao).
        while (paneUrls.size() < target) {
            int i = paneUrls.size();
            String saved = prefs.getString(Games.KEY_URL_PREFIX + i, Games.URL_DEFAULT);
            paneUrls.add(Games.normalizeUrl(saved));
        }
        while (paneUrls.size() > target) {
            paneUrls.remove(paneUrls.size() - 1);
        }
        // Remove WebViews excedentes.
        while (webViews.size() > target) {
            int idx = webViews.size() - 1;
            WebView wv = webViews.remove(idx);
            installedOriginRules.remove(wv);
            installedHubOrigins.remove(wv);
            if (hubRuntime != null) hubRuntime.removePane(idx);
            webContainer.removeView(wv);
            try { wv.destroy(); } catch (Exception ignored) {}
        }
        // Remove estados excedentes.
        while (paneStates.size() > target) {
            int last = paneStates.size() - 1;
            paneStates.remove(last);
            drawerStatusViews.remove(last);
            drawerStatusDots.remove(last);
            drawerPauseIcons.remove(last);
        }
        // Cria as WebViews que faltam (sem carregar ainda) e o estado de cada tela.
        List<Integer> created = new ArrayList<>();
        while (webViews.size() < target) {
            int idx = webViews.size();
            WebView wv = createWebView(idx);
            webViews.add(wv);
            if (hubRuntime != null) hubRuntime.attachPane(wv, idx, retryUrl(idx), displayName(idx));
            webContainer.addView(wv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            PaneRuntime st = new PaneRuntime();
            st.name = displayName(idx);
            st.paused = prefs.getBoolean(Games.KEY_PAUSED_PREFIX + idx, false);
            st.status = st.paused ? PaneStatus.PAUSED : PaneStatus.LOADING;
            paneStates.add(st);
            created.add(idx);
        }
        // Carrega apenas as telas novas que nao estao pausadas.
        for (int idx : created) {
            if (!paneStates.get(idx).paused) {
                loadPane(idx, retryUrl(idx), true);
            }
        }
        refreshPaneUi();
    }

    @SuppressLint("RequiresFeature")
    @SuppressWarnings("deprecation")
    private WebView createWebView(int index) {
        WebView wv = new WebView(this);

        // Isolamento por perfil: cookies/localStorage/IndexedDB separados por tela.
        if (multiProfileSupported) {
            try {
                ProfileStore store = ProfileStore.getInstance();
                store.getOrCreateProfile(Games.profileName(index));
                WebViewCompat.setProfile(wv, Games.profileName(index));
                Log.i(TAG, "tela " + index + " perfil=" + WebViewCompat.getProfile(wv).getName()
                        + " perfis=" + store.getAllProfileNames());
            } catch (Exception e) {
                Log.w(TAG, "Falha ao definir perfil da tela " + index, e);
            }
        }

        // Endurecimento da WebView: sem acesso a arquivos/content, sem mixed content,
        // sem janelas/popups automaticos e com Safe Browsing.
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false);
        s.setSafeBrowsingEnabled(true);

        wv.setWebViewClient(new IdleLuneWebViewClient());
        wv.setWebChromeClient(new WebChromeClient());
        wv.setBackgroundColor(Color.BLACK);
        wv.setVisibility(View.GONE);
        return wv;
    }

    /**
     * Registra standby.js em document-start para as origens permitidas da URL atual da tela.
     * Pode ser chamado de novo quando a URL muda; o proprio script ignora injecao duplicada.
     */
    @SuppressLint("RequiresFeature")
    private void installStandbyScript(WebView wv, String paneUrl) {
        if (!documentStartSupported || wv == null) return;
        Set<String> rules = Games.originRulesFor(paneUrl);
        if (rules.isEmpty()) return;
        Set<String> installed = installedOriginRules.get(wv);
        if (installed == null) {
            installed = new HashSet<>();
            installedOriginRules.put(wv, installed);
        }
        Set<String> missing = new HashSet<>(rules);
        missing.removeAll(installed);
        if (missing.isEmpty()) return;
        try {
            WebViewCompat.addDocumentStartJavaScript(wv, readAsset("standby.js"),
                    Collections.unmodifiableSet(missing));
            installed.addAll(missing);
        } catch (Exception e) {
            Log.w(TAG, "Falha ao injetar standby.js", e);
        }
    }

    /** true para hosts do PokeIdle (pokeidle.io e subdominios), onde o bundle do Hub e injetado. */
    private static boolean isPokeIdleHost(String url) {
        if (url == null) return false;
        Uri uri;
        try {
            uri = Uri.parse(url);
        } catch (Exception e) {
            return false;
        }
        String scheme = uri.getScheme();
        if (scheme == null) return false;
        scheme = scheme.toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") && !scheme.equals("http")) return false;
        String host = uri.getHost();
        if (host == null) return false;
        host = host.toLowerCase(Locale.ROOT);
        return host.equals("pokeidle.io") || host.endsWith(".pokeidle.io");
    }

    /**
     * Registra o bundle do PokeIdle Hub (core + idle, CSS e bridge) em document-start para as
     * origens do PokeIdle. So vale para telas do PokeIdle; Valor Idle/URL custom nao recebem.
     */
    @SuppressLint("RequiresFeature")
    private void installHubScripts(WebView wv, String paneUrl) {
        if (!documentStartSupported || wv == null || hubRuntime == null) return;
        if (!isPokeIdleHost(paneUrl)) return;
        Set<String> installed = installedHubOrigins.get(wv);
        if (installed == null) {
            installed = new HashSet<>();
            installedHubOrigins.put(wv, installed);
        }
        Set<String> missing = new HashSet<>(HUB_RULES);
        missing.removeAll(installed);
        if (missing.isEmpty()) return;
        int idx = webViews.indexOf(wv);
        String token = idx >= 0 ? hubRuntime.fallbackToken(idx) : null;
        try {
            String bundle = HubBundle.paneBundle(this, token);
            WebViewCompat.addDocumentStartJavaScript(wv, bundle,
                    Collections.unmodifiableSet(missing));
            installed.addAll(missing);
        } catch (Exception e) {
            Log.e(TAG, "Falha ao injetar Hub", e);
        }
    }

    /** Mantem o HubRuntime com a URL, o nome e o estado ativo da tela idx. */
    private void syncHubPane(int idx) {
        if (hubRuntime == null || idx < 0) return;
        hubRuntime.updatePane(idx,
                idx < paneUrls.size() ? paneUrls.get(idx) : Games.URL_DEFAULT,
                displayName(idx),
                idx == activeIndex);
    }

    private String readAsset(String name) {
        try (InputStream is = getAssets().open(name)) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = is.read(buf)) != -1) baos.write(buf, 0, r);
            return baos.toString("UTF-8");
        } catch (Exception e) {
            Log.e(TAG, "Falha ao ler asset " + name, e);
            return "";
        }
    }

    /** Mostra a tela index: poe a anterior em espera e aplica o estado na nova. */
    private void showPane(int index) {
        if (index < 0 || index >= webViews.size()) return;
        if (index == shownIndex) return;

        int prev = shownIndex;
        if (prev >= 0 && prev < webViews.size()) {
            webViews.get(prev).setVisibility(View.GONE);
        }

        WebView next = webViews.get(index);
        next.setVisibility(View.VISIBLE);
        next.requestFocus();

        shownIndex = index;
        activeIndex = index;
        if (hubRuntime != null) hubRuntime.setActivePane(index);
        prefs.edit().putInt(Games.KEY_ACTIVE, activeIndex).apply();
        if (prev >= 0 && prev < webViews.size()) applyPaneState(prev);
        applyPaneState(index);
        rebuildDrawer();
    }

    private void evaluate(WebView wv, String script) {
        evaluate(wv, script, null);
    }

    private void evaluate(WebView wv, String script, ValueCallback<String> callback) {
        if (wv == null) return;
        try {
            wv.evaluateJavascript(script, callback);
        } catch (Exception ignored) {
        }
    }

    /** Aplica config de desempenho, mute, espera/frente e pausa na WebView da tela. */
    private void applyPaneState(int idx) {
        if (idx < 0 || idx >= webViews.size() || idx >= paneStates.size()) return;
        PaneRuntime st = paneStates.get(idx);
        boolean front = idx == shownIndex && appVisible;
        String js = "window.__ilConfig && window.__ilConfig({fps:" + perfMode.activeFps
                + ",stepMs:" + perfMode.standbyStepMs + "});"
                + "window.__ilMute && window.__ilMute(" + muteAll + ");"
                + "window.__ilStandby && window.__ilStandby(" + (!front) + ");"
                + "window.__ilPause && window.__ilPause(" + st.paused + ");";
        evaluate(webViews.get(idx), js);
    }

    /** URL configurada (ou padrao) da tela, normalizada. */
    private String retryUrl(int idx) {
        String url = (idx >= 0 && idx < paneUrls.size()) ? paneUrls.get(idx) : Games.URL_DEFAULT;
        return Games.normalizeUrl(url);
    }

    /** URL https canonica permitida nesta tela, ou null. */
    private String allowedUrlForPane(int idx, String rawUrl) {
        String canonical = Games.canonicalizeHttps(rawUrl);
        if (canonical == null) return null;
        if (!Games.isAllowedInAppHost(Games.hostOf(canonical), retryUrl(idx))) return null;
        return canonical;
    }

    /** URL para recarregar/tentar de novo: pagina atual valida, ultima boa ou configurada. */
    private String reloadUrlFor(int idx) {
        if (idx >= 0 && idx < webViews.size()) {
            String c = allowedUrlForPane(idx, webViews.get(idx).getUrl());
            if (c != null) return c;
        }
        if (idx >= 0 && idx < paneStates.size()) {
            String c = allowedUrlForPane(idx, paneStates.get(idx).lastGoodUrl);
            if (c != null) return c;
        }
        return retryUrl(idx);
    }

    private void reloadActive() {
        int idx = activeIndex;
        if (idx < 0 || idx >= webViews.size() || idx >= paneStates.size()) return;
        if (paneStates.get(idx).paused) {
            Toast.makeText(this, R.string.pane_paused_reload, Toast.LENGTH_SHORT).show();
            return;
        }
        loadPane(idx, reloadUrlFor(idx), true);
    }

    private void reloadAll() {
        int reloaded = 0;
        for (int i = 0; i < webViews.size() && i < paneStates.size(); i++) {
            if (paneStates.get(i).paused) continue;
            loadPane(i, reloadUrlFor(i), true);
            reloaded++;
        }
        if (reloaded == 0) {
            Toast.makeText(this, R.string.all_panes_paused, Toast.LENGTH_SHORT).show();
        }
    }

    private void chooseGameForActive(int which) {
        if (which == 0) {
            setUrlForActive(Games.URL_POKEIDLE_IO);
        } else if (which == 1) {
            setUrlForActive(Games.URL_VALOR_IDLE);
        } else {
            showCustomUrlDialog();
        }
    }

    private void showCustomUrlDialog() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setSingleLine(true);
        String current = activeIndex < paneUrls.size() ? paneUrls.get(activeIndex) : Games.URL_DEFAULT;
        if (Games.isCustomUrl(current)) {
            input.setText(current);
            input.setSelection(input.getText().length());
        }
        input.setHint(getString(R.string.custom_url_hint));
        FrameLayout wrap = new FrameLayout(this);
        int padH = dp(20);
        wrap.setPadding(padH, dp(8), padH, 0);
        wrap.addView(input, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(getString(R.string.custom_url_title))
                .setView(wrap)
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String raw = input.getText() == null ? "" : input.getText().toString();
            String canonical = Games.canonicalizeHttps(raw);
            if (canonical == null) {
                String msg = getString(R.string.custom_url_invalid);
                input.setError(msg);
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            } else {
                setUrlForActive(canonical);
                dialog.dismiss();
            }
        });
    }

    private void setUrlForActive(String url) {
        String canonical = Games.canonicalizeHttps(url);
        if (canonical == null) return;
        if (activeIndex < 0 || activeIndex >= paneUrls.size()) return;
        paneUrls.set(activeIndex, canonical);
        prefs.edit().putString(Games.KEY_URL_PREFIX + activeIndex, canonical).apply();
        syncHubPane(activeIndex);
        if (activeIndex < paneStates.size()) {
            PaneRuntime st = paneStates.get(activeIndex);
            st.lastGoodUrl = "";
            if (!st.paused && activeIndex < webViews.size()) {
                loadPane(activeIndex, canonical, true);
            }
        }
        rebuildDrawer();
    }

    private void confirmApplySameGameToAll() {
        if (activeIndex < 0 || activeIndex >= paneUrls.size()) return;
        if (panes <= 1) {
            applySameGameNow();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.same_all_confirm_title))
                .setMessage(getString(R.string.same_all_confirm_msg, panes))
                .setPositiveButton(android.R.string.ok, (d, which) -> applySameGameNow())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void applySameGameNow() {
        if (activeIndex < 0 || activeIndex >= paneUrls.size()) return;
        String url = paneUrls.get(activeIndex);
        SharedPreferences.Editor ed = prefs.edit();
        for (int i = 0; i < panes; i++) {
            paneUrls.set(i, url);
            ed.putString(Games.KEY_URL_PREFIX + i, url);
            if (i < paneStates.size()) paneStates.get(i).lastGoodUrl = "";
            syncHubPane(i);
        }
        ed.apply();
        for (int i = 0; i < webViews.size() && i < paneStates.size(); i++) {
            if (paneStates.get(i).paused) continue;
            loadPane(i, url, true);
        }
        rebuildDrawer();
        Toast.makeText(this, R.string.same_all_applied, Toast.LENGTH_SHORT).show();
    }

    private void changePanes(int target) {
        if (target < Games.MIN_PANES || target > Games.MAX_PANES) return;
        panes = target;
        prefs.edit().putInt(Games.KEY_PANES, panes).apply();
        boolean activeRemoved = activeIndex >= panes;
        if (shownIndex >= panes) shownIndex = -1;
        ensurePanes(panes);
        if (activeRemoved) {
            activeIndex = panes - 1;
            shownIndex = -1;
            prefs.edit().putInt(Games.KEY_ACTIVE, activeIndex).apply();
        }
        showPane(activeIndex);
        rebuildDrawer();
    }

    /* ---------------- vigia, carregamento e alertas ---------------- */

    /** Carrega (ou recarrega) a tela idx. Pausadas nunca carregam. */
    private void loadPane(int idx, String url, boolean resetFailures) {
        if (idx < 0 || idx >= webViews.size() || idx >= paneStates.size()) return;
        PaneRuntime st = paneStates.get(idx);
        if (st.paused) return;
        String target = Games.canonicalizeHttps(url);
        if (target == null) target = retryUrl(idx);
        st.generation++;
        st.status = PaneStatus.LOADING;
        st.issue = ISSUE_NONE;
        st.httpCode = 0;
        st.loadHadError = false;
        st.lastFrames = -1;
        st.stallCount = 0;
        st.probePending = false;
        st.probeSentAt = 0L;
        st.loadStartedAt = SystemClock.elapsedRealtime();
        st.nextRetryAt = 0L;
        if (resetFailures) st.consecutiveFailures = 0;
        WebView wv = webViews.get(idx);
        installStandbyScript(wv, target);
        installHubScripts(wv, target);
        syncHubPane(idx);
        wv.loadUrl(target);
        refreshPaneUi();
    }

    private void markPaneOnline(int idx, String url) {
        if (idx < 0 || idx >= paneStates.size()) return;
        PaneRuntime st = paneStates.get(idx);
        if (st.paused) return;
        st.status = PaneStatus.ONLINE;
        st.issue = ISSUE_NONE;
        st.httpCode = 0;
        st.loadHadError = false;
        st.consecutiveFailures = 0;
        st.stallCount = 0;
        st.lastFrames = -1;
        st.probePending = false;
        st.probeSentAt = 0L;
        st.loadStartedAt = 0L;
        st.nextRetryAt = 0L;
        String good = allowedUrlForPane(idx, url);
        if (good != null) st.lastGoodUrl = good;
        refreshPaneUi();
    }

    /** Registra uma falha e agenda nova tentativa com backoff exponencial. */
    private void handlePaneFailure(int idx, int issue, int code) {
        if (idx < 0 || idx >= paneStates.size()) return;
        PaneRuntime st = paneStates.get(idx);
        if (st.paused) return;
        st.issue = issue;
        st.httpCode = code;
        st.consecutiveFailures++;
        st.stallCount = 0;
        st.lastFrames = -1;
        st.probePending = false;
        st.probeSentAt = 0L;
        st.loadStartedAt = 0L;
        long now = SystemClock.elapsedRealtime();
        st.nextRetryAt = now + WatchdogPolicy.retryDelayMs(st.consecutiveFailures);
        st.status = PaneStatus.RETRY_WAIT;
        st.reloadCount++;
        if (healthAlerts && alertCenter != null) {
            String name = displayName(idx);
            if (issue == ISSUE_STALLED || issue == ISSUE_UNRESPONSIVE
                    || issue == ISSUE_TIMEOUT || issue == ISSUE_CRASHED) {
                alertCenter.notifyPaneUnresponsive(idx, name);
            } else if (st.consecutiveFailures >= 3) {
                alertCenter.notifyPaneLoadFailed(name);
            }
        }
        refreshPaneUi();
    }

    private void probeAllPanes(long now) {
        if (!documentStartSupported) return;
        for (int i = 0; i < webViews.size() && i < paneStates.size(); i++) {
            PaneRuntime st = paneStates.get(i);
            if (st.paused || st.status != PaneStatus.ONLINE || st.probePending) continue;
            st.probePending = true;
            st.probeSentAt = now;
            final int idx = i;
            final int gen = st.generation;
            evaluate(webViews.get(i), "(window.__ilHealth ? window.__ilHealth() : '')",
                    raw -> onHealthResult(idx, gen, raw));
        }
    }

    private void onHealthResult(int idx, int generation, String raw) {
        if (idx < 0 || idx >= paneStates.size()) return;
        PaneRuntime st = paneStates.get(idx);
        if (st.generation != generation || st.paused || st.status != PaneStatus.ONLINE) return;
        int[] health = parseHealth(raw);
        st.probePending = false;
        st.probeSentAt = 0L;
        // Sonda respondida sem script de espera (recurso indisponivel na pagina): nao ha
        // como medir travamento; o timeout de carga e a recuperacao de crash continuam.
        if (health == null) return;
        int frames = health[0];
        int pending = health[1];
        int prev = st.lastFrames;
        st.stallCount = WatchdogPolicy.nextStallCount(prev, frames, pending, st.stallCount);
        st.lastFrames = frames;
        if (WatchdogPolicy.isStalled(st.stallCount)) {
            handlePaneFailure(idx, ISSUE_STALLED, 0);
        }
    }

    /** Le a string devolvida por __ilHealth ("frames,pending,standby,paused,muted"). */
    static int[] parseHealth(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1).trim();
        }
        if (s.isEmpty() || "null".equals(s) || "undefined".equals(s)) return null;
        String[] parts = s.split(",", -1);
        if (parts.length < 5) return null;
        int[] out = new int[5];
        try {
            for (int i = 0; i < 5; i++) out[i] = Integer.parseInt(parts[i].trim());
        } catch (NumberFormatException e) {
            return null;
        }
        return out;
    }

    private void runWatchdog() {
        long now = SystemClock.elapsedRealtime();
        if (lastBatteryCheckAt == 0L || now - lastBatteryCheckAt >= BATTERY_CHECK_MS) {
            lastBatteryCheckAt = now;
            checkHealthAlerts();
        }
        boolean probeDue = now - lastProbeAt >= WatchdogPolicy.PROBE_INTERVAL_MS;
        if (probeDue) lastProbeAt = now;
        for (int i = 0; i < webViews.size() && i < paneStates.size(); i++) {
            PaneRuntime st = paneStates.get(i);
            if (st.paused) {
                if (st.status != PaneStatus.PAUSED) {
                    st.status = PaneStatus.PAUSED;
                    st.probePending = false;
                }
                continue;
            }
            switch (st.status) {
                case ONLINE:
                    if (st.probePending
                            && now - st.probeSentAt >= WatchdogPolicy.PROBE_TIMEOUT_MS) {
                        handlePaneFailure(i, ISSUE_UNRESPONSIVE, 0);
                    }
                    break;
                case LOADING:
                    if (WatchdogPolicy.isLoadTimedOut(now, st.loadStartedAt)) {
                        handlePaneFailure(i, ISSUE_TIMEOUT, 0);
                    }
                    break;
                case RETRY_WAIT:
                    if (st.nextRetryAt > 0L && now >= st.nextRetryAt) {
                        loadPane(i, reloadUrlFor(i), false);
                    }
                    break;
                default:
                    break;
            }
        }
        if (probeDue) probeAllPanes(now);
        refreshPaneUi();
    }

    private void checkHealthAlerts() {
        try {
            Intent bi = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bi == null) return;
            int tenths = bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
            int plugged = bi.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            int status = bi.getIntExtra(BatteryManager.EXTRA_STATUS,
                    BatteryManager.BATTERY_STATUS_UNKNOWN);
            int thermal = thermalStatus();
            if (healthAlerts && alertCenter != null
                    && HealthRules.isOverheated(tenths, thermal)) {
                String detail = tenths != Integer.MIN_VALUE
                        ? String.format(Locale.getDefault(), "%.1f °C", tenths / 10f)
                        : getString(R.string.value_unknown);
                if (thermal >= HealthRules.THERMAL_SEVERE) {
                    int label = thermalLabelRes(thermal);
                    detail = detail + " · " + getString(R.string.thermal_detail, getString(label));
                }
                alertCenter.notifyHot(detail);
            }
            boolean chargingOrFull = status == BatteryManager.BATTERY_STATUS_CHARGING
                    || status == BatteryManager.BATTERY_STATUS_FULL
                    || status == BatteryManager.BATTERY_STATUS_UNKNOWN;
            chargeStallCount = HealthRules.nextChargeStallCount(
                    plugged != 0, chargingOrFull, chargeStallCount);
            if (healthAlerts && alertCenter != null
                    && HealthRules.isChargeStalled(chargeStallCount)) {
                alertCenter.notifyChargeStalled();
            }
        } catch (Exception e) {
            Log.w(TAG, "Falha ao verificar alertas de saude", e);
        }
    }

    private int thermalStatus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0;
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            return pm == null ? 0 : pm.getCurrentThermalStatus();
        } catch (Exception e) {
            return 0;
        }
    }

    private static int thermalLabelRes(int status) {
        switch (status) {
            case PowerManager.THERMAL_STATUS_NONE: return R.string.thermal_normal;
            case PowerManager.THERMAL_STATUS_LIGHT: return R.string.thermal_light;
            case PowerManager.THERMAL_STATUS_MODERATE: return R.string.thermal_moderate;
            case PowerManager.THERMAL_STATUS_SEVERE: return R.string.thermal_severe;
            case PowerManager.THERMAL_STATUS_CRITICAL: return R.string.thermal_critical;
            case PowerManager.THERMAL_STATUS_EMERGENCY: return R.string.thermal_emergency;
            case PowerManager.THERMAL_STATUS_SHUTDOWN: return R.string.thermal_shutdown;
            default: return R.string.thermal_na;
        }
    }

    private void registerNetworkWatcher() {
        if (networkCallback != null) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return;
            networkCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(Network network) {
                    watchdogHandler.post(MainActivity.this::handleNetworkAvailable);
                }
            };
            cm.registerDefaultNetworkCallback(networkCallback);
        } catch (Exception e) {
            networkCallback = null;
            Log.w(TAG, "Falha ao observar a rede", e);
        }
    }

    private void unregisterNetworkWatcher() {
        if (networkCallback == null) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm != null) cm.unregisterNetworkCallback(networkCallback);
        } catch (Exception ignored) {
        }
        networkCallback = null;
    }

    /** Quando a rede volta, telas aguardando nova tentativa tentam na hora. */
    private void handleNetworkAvailable() {
        if (isFinishing() || isDestroyed()) return;
        for (int i = 0; i < webViews.size() && i < paneStates.size(); i++) {
            PaneRuntime st = paneStates.get(i);
            if (st.paused || st.status != PaneStatus.RETRY_WAIT) continue;
            loadPane(i, reloadUrlFor(i), false);
        }
    }

    /* ---------------- status/avisos na interface ---------------- */

    private String retryStatusText(PaneRuntime st, long now) {
        int secs = (int) WatchdogPolicy.remainingSeconds(now, st.nextRetryAt);
        switch (st.issue) {
            case ISSUE_HTTP: return getString(R.string.status_http_retry, secs);
            case ISSUE_TIMEOUT: return getString(R.string.status_timeout_retry, secs);
            case ISSUE_STALLED: return getString(R.string.status_stalled_retry, secs);
            case ISSUE_UNRESPONSIVE: return getString(R.string.status_unresponsive_retry, secs);
            case ISSUE_CRASHED: return getString(R.string.status_crashed_retry, secs);
            default: return getString(R.string.status_error_retry, secs);
        }
    }

    private void refreshPaneUi() {
        long now = SystemClock.elapsedRealtime();
        for (Map.Entry<Integer, TextView> e : drawerStatusViews.entrySet()) {
            int idx = e.getKey();
            if (idx < 0 || idx >= paneStates.size()) continue;
            PaneRuntime st = paneStates.get(idx);
            int dotColor;
            int textColor;
            String text;
            switch (st.status) {
                case ONLINE:
                    dotColor = Ui.GREEN;
                    textColor = Ui.GREEN_FG;
                    text = getString(R.string.status_online);
                    break;
                case LOADING:
                    dotColor = 0xFFFACC15;
                    textColor = Ui.TEXT2;
                    text = getString(R.string.status_loading);
                    break;
                case RETRY_WAIT:
                    dotColor = 0xFFF87171;
                    textColor = 0xFFFCA5A5;
                    text = retryStatusText(st, now);
                    break;
                case PAUSED:
                default:
                    dotColor = Ui.LABEL;
                    textColor = Ui.TEXT2;
                    text = getString(R.string.status_paused);
                    break;
            }
            TextView tv = e.getValue();
            if (tv != null) {
                if (!TextUtils.equals(text, tv.getText())) tv.setText(text);
                if (tv.getCurrentTextColor() != textColor) tv.setTextColor(textColor);
            }
            View dot = drawerStatusDots.get(idx);
            if (dot != null) {
                Object tag = dot.getTag();
                if (!(tag instanceof Integer) || (Integer) tag != dotColor) {
                    dot.setTag(dotColor);
                    Drawable bg = dot.getBackground();
                    if (bg instanceof GradientDrawable) {
                        ((GradientDrawable) bg).setColor(dotColor);
                    } else {
                        dot.setBackground(Ui.oval(this, dotColor, 0, 0));
                    }
                }
            }
            ImageView pause = drawerPauseIcons.get(idx);
            if (pause != null) {
                boolean paused = st.paused;
                Object tag = pause.getTag();
                if (!(tag instanceof Boolean) || (Boolean) tag != paused) {
                    pause.setTag(paused);
                    pause.setImageResource(paused ? R.drawable.ic_play : R.drawable.ic_pause);
                    pause.setColorFilter(paused ? Ui.GREEN_FG : Ui.TEXT2);
                    pause.setContentDescription(getString(paused
                            ? R.string.desc_resume_pane : R.string.desc_pause_pane, displayName(idx)));
                }
            }
        }
        updatePaneNotice();
    }

    private void updatePaneNotice() {
        if (paneNotice == null) return;
        String text = "";
        int idx = shownIndex >= 0 ? shownIndex : activeIndex;
        if (idx >= 0 && idx < paneStates.size()) {
            PaneRuntime st = paneStates.get(idx);
            if (st.paused) {
                text = getString(R.string.notice_paused);
            } else if (st.status == PaneStatus.RETRY_WAIT) {
                text = retryStatusText(st, SystemClock.elapsedRealtime());
            }
        }
        boolean show = !text.isEmpty();
        if (show && !TextUtils.equals(text, paneNotice.getText())) {
            paneNotice.setText(text);
        }
        int vis = show ? View.VISIBLE : View.GONE;
        if (paneNotice.getVisibility() != vis) paneNotice.setVisibility(vis);
    }

    /* ---------------- drawer ---------------- */

    private boolean isDrawerOpen() {
        ViewGroup.LayoutParams lp = drawer.getLayoutParams();
        return lp != null && lp.width > 0;
    }

    private void setDrawerOpen(boolean open) {
        ViewGroup.LayoutParams lp = drawer.getLayoutParams();
        if (lp == null) return;
        if (open == isDrawerOpen()) return;
        lp.width = open ? dp(DRAWER_WIDTH_DP) : 0;
        drawer.setLayoutParams(lp);
        if (open) {
            drawerScrollY = 0;
            drawerTab = TAB_SCREENS;
            rebuildDrawer();
        } else {
            if (healthView != null) {
                healthView.stop();
                healthView = null;
            }
            drawerTab = TAB_SCREENS;
        }
    }

    /* ---------------- ciclo de vida ---------------- */

    @Override
    protected void onStart() {
        super.onStart();
        if (hubRuntime != null) hubRuntime.setHudListener(hubHudListener);
        appVisible = true;
        pumpActive = true;
        bgPumpHandler.removeCallbacks(bgPumpRunnable);
        bgPumpHandler.postDelayed(bgPumpRunnable, perfMode.pumpIntervalMs);
        for (int i = 0; i < webViews.size() && i < paneStates.size(); i++) {
            applyPaneState(i);
        }
        refreshPaneUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            KeepAliveService.update(this, panes);
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onStop() {
        if (hubRuntime != null) {
            hubRuntime.clearHudListener(hubHudListener);
            hubRuntime.flush();
        }
        hubUiHandler.removeCallbacks(hubHudHide);
        if (hubHud != null) {
            hubHud.animate().cancel();
            hubHud.setVisibility(View.GONE);
            hubHud.setAlpha(0f);
        }
        appVisible = false;
        setDrawerOpen(false);
        // App foi para segundo plano / tela apagou: telas em espera (standby) e o pump nativo
        // continua rodando no intervalo do modo de desempenho.
        for (int i = 0; i < webViews.size() && i < paneStates.size(); i++) {
            applyPaneState(i);
        }
        if (pumpActive) {
            bgPumpHandler.removeCallbacks(bgPumpRunnable);
            bgPumpHandler.postDelayed(bgPumpRunnable, perfMode.pumpIntervalMs);
        }
        refreshPaneUi();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        pumpActive = false;
        bgPumpHandler.removeCallbacks(bgPumpRunnable);
        watchdogHandler.removeCallbacks(watchdogTick);
        unregisterNetworkWatcher();
        if (healthView != null) {
            healthView.stop();
            healthView = null;
        }
        if (hubRuntime != null) {
            hubRuntime.clearHudListener(hubHudListener);
            hubRuntime.setChangeListener(null);
            hubRuntime.detachAllPanes();
            hubRuntime.flush();
        }
        hubUiHandler.removeCallbacks(hubUiRefresh);
        hubUiHandler.removeCallbacks(hubHudHide);
        installedHubOrigins.clear();
        for (WebView wv : new ArrayList<>(webViews)) {
            try {
                webContainer.removeView(wv);
                wv.destroy();
            } catch (Exception ignored) {
            }
        }
        webViews.clear();
        paneStates.clear();
        paneUrls.clear();
        installedOriginRules.clear();
        drawerStatusViews.clear();
        drawerStatusDots.clear();
        drawerPauseIcons.clear();
        if (isFinishing()) {
            try {
                stopService(new Intent(this, KeepAliveService.class));
            } catch (Exception ignored) {
            }
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (isDrawerOpen()) {
            setDrawerOpen(false);
        } else {
            // Nao fecha a atividade: mantem o farm rodando em segundo plano.
            moveTaskToBack(true);
        }
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            setDrawerOpen(!isDrawerOpen());
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    /**
     * WebViewClient: mantem a navegacao no app para hosts do catalogo e para o site
     * configurado na tela (e subdominios); http e promovido para https; links de outros
     * sites abrem no navegador do sistema; esquemas desconhecidos sao ignorados.
     */
    private class IdleLuneWebViewClient extends WebViewClient {
        @Override
        public void onPageFinished(WebView view, String url) {
            int idx = webViews.indexOf(view);
            if (idx < 0 || idx >= paneStates.size()) return;
            PaneRuntime st = paneStates.get(idx);
            applyPaneState(idx);
            if (!st.paused && !st.loadHadError) {
                markPaneOnline(idx, url);
            }
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request,
                                    WebResourceError error) {
            if (request != null && !request.isForMainFrame()) return;
            int code = error != null ? error.getErrorCode() : 0;
            if (code == -3 || code == -10) return;
            int idx = webViews.indexOf(view);
            if (idx < 0 || idx >= paneStates.size()) return;
            PaneRuntime st = paneStates.get(idx);
            if (st.paused) return;
            st.loadHadError = true;
            handlePaneFailure(idx, ISSUE_NETWORK, code);
        }

        @Override
        public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                        WebResourceResponse errorResponse) {
            if (request == null || !request.isForMainFrame()) return;
            int code = errorResponse != null ? errorResponse.getStatusCode() : 0;
            boolean retriable = (code >= 500 && code <= 599) || code == 408 || code == 429;
            if (!retriable) return;
            int idx = webViews.indexOf(view);
            if (idx < 0 || idx >= paneStates.size()) return;
            PaneRuntime st = paneStates.get(idx);
            if (st.paused) return;
            st.loadHadError = true;
            handlePaneFailure(idx, ISSUE_HTTP, code);
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            return handleNavigation(view, url);
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            if (request != null && !request.isForMainFrame()) return false;
            Uri uri = request == null ? null : request.getUrl();
            return handleNavigation(view, uri == null ? null : uri.toString());
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            boolean crashed = detail != null && detail.didCrash();
            Log.w(TAG, "Render process encerrado (crash=" + crashed + "); recriando a tela");
            recoverWebView(view);
            return true;
        }
    }

    /**
     * Recria a WebView cujo processo de renderizacao morreu (OOM ou crash), mantendo a
     * posicao, o perfil e o estado de espera. Chamado na thread principal.
     */
    private void recoverWebView(final WebView old) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            watchdogHandler.post(() -> recoverWebView(old));
            return;
        }
        int idx = webViews.indexOf(old);
        if (idx < 0) return;
        PaneRuntime st = idx < paneStates.size() ? paneStates.get(idx) : null;
        String oldUrl = null;
        try {
            oldUrl = old.getUrl();
        } catch (Exception ignored) {
        }
        webViews.remove(idx);
        installedOriginRules.remove(old);
        installedHubOrigins.remove(old);
        if (hubRuntime != null) hubRuntime.removePane(idx);
        try {
            webContainer.removeView(old);
            old.destroy();
        } catch (Exception ignored) {
        }
        WebView fresh = createWebView(idx);
        webViews.add(idx, fresh);
        if (hubRuntime != null) hubRuntime.attachPane(fresh, idx, retryUrl(idx), displayName(idx));
        webContainer.addView(fresh, idx, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        fresh.setVisibility(idx == shownIndex ? View.VISIBLE : View.GONE);
        if (idx == shownIndex) fresh.requestFocus();
        if (st == null) return;
        st.generation++;
        if (st.paused) {
            st.status = PaneStatus.PAUSED;
            st.probePending = false;
            st.issue = ISSUE_NONE;
            st.httpCode = 0;
            st.loadStartedAt = 0L;
            st.nextRetryAt = 0L;
            applyPaneState(idx);
            refreshPaneUi();
            return;
        }
        String target = allowedUrlForPane(idx, oldUrl);
        if (target == null) target = retryUrl(idx);
        long now = SystemClock.elapsedRealtime();
        st.crashTimes.add(now);
        while (!st.crashTimes.isEmpty()
                && now - st.crashTimes.get(0) > WatchdogPolicy.CRASH_WINDOW_MS) {
            st.crashTimes.remove(0);
        }
        if (st.crashTimes.size() >= WatchdogPolicy.CRASH_WINDOW) {
            st.crashTimes.clear();
            handlePaneFailure(idx, ISSUE_CRASHED, 0);
        } else {
            loadPane(idx, target, false);
        }
        refreshPaneUi();
    }

    private boolean handleNavigation(WebView view, String url) {
        if (url == null) return true;
        Uri uri;
        try {
            uri = Uri.parse(url);
        } catch (Exception e) {
            return true;
        }
        String scheme = uri.getScheme();
        if (scheme == null) return true;
        scheme = scheme.toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            return true;
        }
        int idx = webViews.indexOf(view);
        String paneUrl = (idx >= 0 && idx < paneUrls.size()) ? paneUrls.get(idx) : Games.URL_DEFAULT;
        if (Games.isAllowedInAppHost(uri.getHost(), paneUrl)) {
            if (scheme.equals("http")) {
                // O app nao aceita cleartext: promove a navegacao para https.
                String secured = Games.canonicalizeHttps(url);
                if (secured != null) {
                    view.loadUrl(secured);
                    return true;
                }
                return true;
            }
            return false;
        }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, uri);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ignored) {
        }
        return true;
    }
}
