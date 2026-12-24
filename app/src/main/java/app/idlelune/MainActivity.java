package app.idlelune;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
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
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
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
import java.util.ArrayList;
import java.util.Collections;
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
    private static final int DRAWER_WIDTH_DP = 300;
    /** true apenas no APK de validacao (CDP via adb); false no APK final. */
    private static final boolean WEBVIEW_DEBUG = false;

    private boolean multiProfileSupported;
    private boolean documentStartSupported;

    private SharedPreferences prefs;
    private int panes;
    private int activeIndex;
    /** Modo AFK 24/7: true mantem a tela acesa mesmo sem interacao. */
    private boolean afkKeepAwake = true;
    /** Tela realmente exibida no momento (-1 = nenhuma ainda). */
    private int shownIndex = -1;
    /** true entre onStart e onStop (activity visivel). */
    private boolean appVisible = false;
    private static final long BG_PUMP_MS = 400L;
    private final Handler bgPumpHandler = new Handler(Looper.getMainLooper());
    // Pump nativo: roda sempre (foreground e background). Na tela ativa __ilPump e no-op
    // (standby=false); nas telas em espera ele entrega o loop mesmo se os timers nativos
    // da pagina estiverem throttlados/congelados pelo Chromium.
    private final Runnable bgPumpRunnable = new Runnable() {
        @Override
        public void run() {
            enforceKeepAwakeOff();
            for (WebView wv : webViews) {
                evaluate(wv, "window.__ilPump && window.__ilPump()");
            }
            bgPumpHandler.postDelayed(this, BG_PUMP_MS);
        }
    };

    private FrameLayout webContainer;
    private LinearLayout drawer;
    private ImageView handle;
    private RelativeLayout root;
    private int drawerTab = TAB_SCREENS;
    private HealthView healthView;

    private final List<WebView> webViews = new ArrayList<>();
    private final List<String> paneUrls = new ArrayList<>();
    /** Regras de origem ja registradas por WebView para o script de standby. */
    private final Map<WebView, Set<String>> installedOriginRules = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        prefs = getSharedPreferences(Games.PREFS, MODE_PRIVATE);
        migrateLegacyPrefs();
        panes = Games.clampPanes(prefs.getInt(Games.KEY_PANES, Games.DEFAULT_PANES));
        activeIndex = prefs.getInt(Games.KEY_ACTIVE, 0);
        if (activeIndex < 0 || activeIndex >= panes) activeIndex = 0;
        afkKeepAwake = prefs.getBoolean(Games.KEY_AFK_24_7, true);

        multiProfileSupported = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE);
        documentStartSupported = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT);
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

        setContentView(root);
        rebuildDrawer();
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
        if (healthView != null) healthView.stop();
        healthView = null;
        drawer.removeAllViews();

        ScrollView scroll = new ScrollView(this);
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

        // Abas: Telas | Saude.
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(Ui.solid(this, 0x12FFFFFF, 13f, 1f, 0x12FFFFFF));
        tabs.setPadding(dp(4), dp(4), dp(4), dp(4));
        for (int t = 0; t < 2; t++) {
            final int tab = t;
            boolean sel = drawerTab == t;
            TextView b = Ui.text(this, t == 0 ? getString(R.string.tab_screens) : getString(R.string.tab_health),
                    13.5f, sel ? Ui.TITLE : Ui.TEXT2, sel);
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

        LinearLayout.LayoutParams afkLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        afkLp.topMargin = dp(10);
        content.addView(buildAfkToggle(), afkLp);

        if (drawerTab == TAB_HEALTH) {
            healthView = new HealthView(this);
            content.addView(healthView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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
        if (drawerTab == TAB_HEALTH && isDrawerOpen()) {
            int idx = shownIndex >= 0 ? shownIndex : activeIndex;
            WebView wv = (idx >= 0 && idx < webViews.size()) ? webViews.get(idx) : null;
            healthView.start(wv);
        }
    }

    /** Botao toggle global do modo AFK 24/7 (tela sempre acesa mesmo sem interacao). */
    private LinearLayout buildAfkToggle() {
        boolean on = afkKeepAwake;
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
        row.setContentDescription(getString(on ? R.string.afk_desc_on : R.string.afk_desc_off));
        row.setOnClickListener(v -> setAfkKeepAwake(!afkKeepAwake));

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView title = Ui.text(this, getString(R.string.afk_title), 13.5f,
                on ? Ui.TITLE : Ui.TEXT, true);
        texts.addView(title);
        TextView sub = Ui.text(this, getString(on ? R.string.afk_sub_on : R.string.afk_sub_off),
                10f, on ? Ui.GREEN_FG : Ui.TEXT2, false);
        sub.setPadding(0, dp(3), 0, 0);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Switch em formato de pilha: trilho retangular com cantos de raio = metade da altura
        // (Ui.oval virava elipse esticada) e polegar circular com folga nas bordas.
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
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        row.setPadding(dp(10), 0, dp(10), 0);
        GradientDrawable bg = active
                ? Ui.gradient(this, new int[]{0x4D5B8CFF, 0x1A7C5CFF},
                        GradientDrawable.Orientation.LEFT_RIGHT, 14f, 1f, 0x8C84A4FF)
                : Ui.solid(this, 0x0CFFFFFF, 14f, 1f, 0x12FFFFFF);
        row.setBackground(Ui.ripple(bg));
        row.setClickable(true);
        row.setFocusable(true);
        row.setContentDescription(getString(active ? R.string.active_label : R.string.pane_label, idx + 1));
        row.setOnClickListener(v -> {
            showPane(idx);
            setDrawerOpen(false);
        });

        TextView num = Ui.text(this, String.valueOf(idx + 1), 12.5f, active ? Color.WHITE : 0xFFC7D2FE, true);
        num.setGravity(Gravity.CENTER);
        num.setBackground(active
                ? Ui.gradient(this, new int[]{0xFF5B8CFF, 0xFF7C5CFF},
                        GradientDrawable.Orientation.TL_BR, 9f, 0, 0)
                : Ui.solid(this, 0x14FFFFFF, 9f, 0, 0));
        row.addView(num, new LinearLayout.LayoutParams(dp(28), dp(28)));

        TextView name = Ui.text(this, getString(R.string.pane_label, idx + 1), 14.5f, Ui.TITLE, true);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.leftMargin = dp(10);
        row.addView(name, nlp);
        row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        TextView tag = Ui.text(this, gameLabelForUrl(url), 10f, tagFg(url), true);
        tag.setPadding(dp(8), dp(3), dp(8), dp(3));
        tag.setBackground(Ui.solid(this, tagBg(url), 100f, 0, 0));
        tag.setSingleLine(true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(6);
        row.addView(tag, tlp);

        if (active) {
            TextView ativa = Ui.text(this, getString(R.string.badge_active), 8.5f, Ui.GREEN_FG, true);
            ativa.setLetterSpacing(0.06f);
            ativa.setPadding(dp(6), dp(3), dp(6), dp(3));
            ativa.setBackground(Ui.solid(this, Ui.GREEN_BG, 7f, 0, 0));
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.leftMargin = dp(6);
            row.addView(ativa, alp);
        } else {
            View dot = new View(this);
            dot.setBackground(Ui.oval(this, Ui.GREEN, 0, 0));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(7), dp(7));
            dlp.leftMargin = dp(8);
            row.addView(dot, dlp);
        }
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = dp(6);
        row.setLayoutParams(rlp);
        return row;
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
            webContainer.removeView(wv);
            try { wv.destroy(); } catch (Exception ignored) {}
        }
        // Cria as WebViews que faltam.
        while (webViews.size() < target) {
            int idx = webViews.size();
            WebView wv = createWebView(idx);
            webViews.add(wv);
            webContainer.addView(wv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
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

        String url = index < paneUrls.size() ? paneUrls.get(index) : Games.URL_DEFAULT;
        if (url == null || url.isEmpty()) url = Games.URL_DEFAULT;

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

        // Script de quadros/espera antes de qualquer script da pagina (apenas nas origens
        // do catalogo e do site configurado nesta tela).
        installStandbyScript(wv, url);

        wv.loadUrl(url);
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

    /** Mostra a tela index: pausa a anterior (standby) e acorda a nova. */
    private void showPane(int index) {
        if (index < 0 || index >= webViews.size()) return;
        if (index == shownIndex) return;

        if (shownIndex >= 0 && shownIndex < webViews.size()) {
            WebView prev = webViews.get(shownIndex);
            evaluate(prev, "window.__ilStandby && window.__ilStandby(true)");
            prev.setVisibility(View.GONE);
        }

        WebView next = webViews.get(index);
        next.setVisibility(View.VISIBLE);
        next.requestFocus();
        // So acorda se o app esta visivel; senao a tela entra em espera.
        evaluate(next, "window.__ilStandby && window.__ilStandby(" + (appVisible ? "false" : "true") + ")");

        shownIndex = index;
        activeIndex = index;
        prefs.edit().putInt(Games.KEY_ACTIVE, activeIndex).apply();
        rebuildDrawer();
    }

    private void evaluate(WebView wv, String script) {
        if (wv == null) return;
        try {
            wv.evaluateJavascript(script, null);
        } catch (Exception ignored) {
        }
    }

    private void reloadActive() {
        if (activeIndex >= 0 && activeIndex < webViews.size()) {
            webViews.get(activeIndex).reload();
        }
    }

    private void reloadAll() {
        for (WebView wv : webViews) {
            wv.reload();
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
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.custom_url_title))
                .setView(wrap)
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    String raw = input.getText() == null ? "" : input.getText().toString();
                    String canonical = Games.canonicalizeHttps(raw);
                    if (canonical == null) {
                        Toast.makeText(this, R.string.custom_url_invalid, Toast.LENGTH_LONG).show();
                    } else {
                        setUrlForActive(canonical);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void setUrlForActive(String url) {
        String canonical = Games.canonicalizeHttps(url);
        if (canonical == null) return;
        if (activeIndex < 0 || activeIndex >= paneUrls.size()) return;
        paneUrls.set(activeIndex, canonical);
        prefs.edit().putString(Games.KEY_URL_PREFIX + activeIndex, canonical).apply();
        if (activeIndex < webViews.size()) {
            WebView wv = webViews.get(activeIndex);
            installStandbyScript(wv, canonical);
            wv.loadUrl(canonical);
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
        }
        ed.apply();
        for (int i = 0; i < webViews.size(); i++) {
            installStandbyScript(webViews.get(i), url);
            webViews.get(i).loadUrl(url);
        }
        rebuildDrawer();
        Toast.makeText(this, R.string.same_all_applied, Toast.LENGTH_SHORT).show();
    }

    private void changePanes(int target) {
        if (target < Games.MIN_PANES || target > Games.MAX_PANES) return;
        panes = target;
        prefs.edit().putInt(Games.KEY_PANES, panes).apply();
        boolean activeRemoved = activeIndex >= panes;
        ensurePanes(panes);
        if (activeRemoved) {
            activeIndex = panes - 1;
            shownIndex = -1;
            prefs.edit().putInt(Games.KEY_ACTIVE, activeIndex).apply();
        }
        showPane(activeIndex);
        rebuildDrawer();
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
        appVisible = true;
        bgPumpHandler.removeCallbacks(bgPumpRunnable);
        bgPumpHandler.postDelayed(bgPumpRunnable, BG_PUMP_MS);
        if (shownIndex >= 0 && shownIndex < webViews.size()) {
            evaluate(webViews.get(shownIndex), "window.__ilStandby && window.__ilStandby(false)");
        }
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
        appVisible = false;
        setDrawerOpen(false);
        // App foi para segundo plano / tela apagou: mantem o loop pela espera (timer 2 Hz + pump nativo).
        if (shownIndex >= 0 && shownIndex < webViews.size()) {
            evaluate(webViews.get(shownIndex), "window.__ilStandby && window.__ilStandby(true)");
        }
        bgPumpHandler.removeCallbacks(bgPumpRunnable);
        bgPumpHandler.postDelayed(bgPumpRunnable, BG_PUMP_MS);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        bgPumpHandler.removeCallbacks(bgPumpRunnable);
        if (healthView != null) {
            healthView.stop();
            healthView = null;
        }
        for (WebView wv : new ArrayList<>(webViews)) {
            try {
                webContainer.removeView(wv);
                wv.destroy();
            } catch (Exception ignored) {
            }
        }
        webViews.clear();
        installedOriginRules.clear();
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
            boolean front = (idx >= 0 && idx == shownIndex && appVisible);
            // Reforca o estado: tela da frente acorda; as demais entram em espera.
            evaluate(view, "window.__ilStandby && window.__ilStandby(" + (front ? "false" : "true") + ")");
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
    private void recoverWebView(WebView old) {
        int idx = webViews.indexOf(old);
        if (idx < 0) return;
        webViews.remove(idx);
        installedOriginRules.remove(old);
        try {
            webContainer.removeView(old);
            old.destroy();
        } catch (Exception ignored) {
        }
        WebView fresh = createWebView(idx);
        webViews.add(idx, fresh);
        webContainer.addView(fresh, idx, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        boolean front = idx == shownIndex && appVisible;
        fresh.setVisibility(idx == shownIndex ? View.VISIBLE : View.GONE);
        evaluate(fresh, "window.__ilStandby && window.__ilStandby(" + (front ? "false" : "true") + ")");
        if (idx == shownIndex) fresh.requestFocus();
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
