package app.idlelune;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Aba "Saude" do drawer: temperatura, bateria, FPS da tela ativa e tempo online. */
@SuppressLint("ViewConstructor")
final class HealthView extends LinearLayout {
    private final Activity activity;
    private final TextView tempV, tempS, battV, battS, fpsV, fpsS, timeV, timeS;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private WebView target;
    private boolean running;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    HealthView(Activity a, int fpsCap) {
        super(a);
        activity = a;
        setOrientation(VERTICAL);
        setBaselineAligned(false);

        TextView sec = Ui.text(a, a.getString(R.string.health_section), 10.5f, Ui.LABEL, true);
        sec.setLetterSpacing(0.12f);
        sec.setPadding(Ui.dp(a, 2), Ui.dp(a, 14), 0, Ui.dp(a, 8));
        addView(sec);

        Card temp = card(a, a.getString(R.string.health_temp_label), 23f);
        Card batt = card(a, a.getString(R.string.health_battery_label), 23f);
        Card fps = card(a, a.getString(R.string.health_fps_label), 23f);
        Card time = card(a, a.getString(R.string.health_time_label), 20f);
        addRow(temp.root, batt.root);
        addRow(fps.root, time.root);
        tempV = temp.value;
        tempS = temp.sub;
        battV = batt.value;
        battS = batt.sub;
        fpsV = fps.value;
        fpsS = fps.sub;
        timeV = time.value;
        timeS = time.sub;

        TextView note = Ui.text(a, a.getString(R.string.health_note), 10f, Ui.LABEL, false);
        note.setLineSpacing(Ui.dp(a, 2), 1f);
        note.setPadding(Ui.dp(a, 2), Ui.dp(a, 12), Ui.dp(a, 2), 0);
        addView(note);

        String unknown = a.getString(R.string.value_unknown);
        tempV.setText(unknown);
        battV.setText(unknown);
        fpsV.setText(unknown);
        timeV.setText(unknown);
        fpsS.setText(a.getString(R.string.health_fps_sub_cap, fpsCap));
    }

    void start(WebView wv) {
        target = wv;
        running = true;
        handler.removeCallbacks(tick);
        refresh();
        handler.postDelayed(tick, 1000);
    }

    void stop() {
        running = false;
        handler.removeCallbacks(tick);
        target = null;
    }

    private static final class Card {
        LinearLayout root;
        TextView value;
        TextView sub;
    }

    private static Card card(Activity a, String label, float valueSize) {
        Card c = new Card();
        c.root = new LinearLayout(a);
        c.root.setOrientation(VERTICAL);
        c.root.setPadding(Ui.dp(a, 12), Ui.dp(a, 11), Ui.dp(a, 10), Ui.dp(a, 12));
        c.root.setMinimumHeight(Ui.dp(a, 104));
        c.root.setBackground(Ui.solid(a, Ui.CARD, 16, 1, Ui.CARD_STROKE));
        TextView l = Ui.text(a, label, 9.5f, Ui.LABEL, true);
        l.setLetterSpacing(0.06f);
        c.root.addView(l);
        c.value = Ui.text(a, a.getString(R.string.value_unknown), valueSize, Ui.TITLE, true);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = Ui.dp(a, 6);
        c.root.addView(c.value, vlp);
        c.sub = Ui.text(a, "", 10.5f, Ui.TEXT2, false);
        c.sub.setMaxLines(2);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(a, 4);
        c.root.addView(c.sub, slp);
        return c;
    }

    private void addRow(LinearLayout left, LinearLayout right) {
        Activity a = activity;
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(HORIZONTAL);
        row.setBaselineAligned(false);
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        l.setMargins(0, 0, Ui.dp(a, 4), Ui.dp(a, 8));
        LinearLayout.LayoutParams r = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        r.setMargins(Ui.dp(a, 4), 0, 0, Ui.dp(a, 8));
        row.addView(left, l);
        row.addView(right, r);
        addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void refresh() {
        Activity a = activity;
        // Bateria / temperatura / carga (broadcast sticky do sistema).
        try {
            Intent bi = a.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bi != null) {
                int level = bi.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = bi.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int pct = (level >= 0 && scale > 0) ? Math.round(level * 100f / scale) : -1;
                int tenths = bi.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
                int status = bi.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                int plugged = bi.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                if (tenths != Integer.MIN_VALUE) {
                    tempV.setText(String.format(Locale.getDefault(), "%.1f °C", tenths / 10f));
                }
                battV.setText(pct >= 0 ? pct + "%" : a.getString(R.string.value_unknown));
                battS.setText(batteryStatus(a, status, plugged));
            }
        } catch (Exception ignored) {
        }
        tempS.setText(a.getString(R.string.health_thermal_sub, thermalStatus(a)));

        // FPS da tela ativa (medidor injetado em standby.js; teto de 30 fps).
        final WebView wv = target;
        if (wv == null) {
            fpsV.setText(R.string.value_unknown);
            fpsS.setText(R.string.health_fps_no_pane);
        } else {
            try {
                wv.evaluateJavascript("(window.__ilTakeFps ? window.__ilTakeFps() : -1)", value -> {
                    if (!running) return;
                    double fps = -1;
                    try {
                        String s = value == null ? "" : value.trim();
                        if (s.startsWith("\"") && s.endsWith("\"") && s.length() > 1) {
                            s = s.substring(1, s.length() - 1);
                        }
                        if (!s.isEmpty() && !"null".equals(s)) fps = Double.parseDouble(s);
                    } catch (Exception ignored) {
                    }
                    fpsV.setText(fps >= 0 ? String.format(Locale.getDefault(), "%.1f", fps)
                            : activity.getString(R.string.value_unknown));
                });
            } catch (Exception ignored) {
                fpsV.setText(R.string.value_unknown);
            }
        }

        // Tempo online: processo do app (farm) e aparelho ligado.
        long device = SystemClock.elapsedRealtime();
        long farm = device - android.os.Process.getStartElapsedRealtime();
        timeV.setText(clock(farm));
        timeS.setText(a.getString(R.string.health_device_on, span(device)));
    }

    private static String batteryStatus(Activity a, int status, int plugged) {
        String base;
        if (status == BatteryManager.BATTERY_STATUS_CHARGING) {
            base = a.getString(R.string.battery_charging);
        } else if (status == BatteryManager.BATTERY_STATUS_FULL) {
            base = a.getString(R.string.battery_full);
        } else if (status == BatteryManager.BATTERY_STATUS_DISCHARGING) {
            base = a.getString(R.string.battery_discharging);
        } else if (status == BatteryManager.BATTERY_STATUS_NOT_CHARGING) {
            base = a.getString(plugged != 0
                    ? R.string.battery_not_charging_plugged : R.string.battery_in_use);
        } else {
            base = a.getString(R.string.value_unknown);
        }
        if (plugged == 0) return base;
        String src;
        if (plugged == BatteryManager.BATTERY_PLUGGED_AC) {
            src = a.getString(R.string.source_ac);
        } else if (plugged == BatteryManager.BATTERY_PLUGGED_USB) {
            src = a.getString(R.string.source_usb);
        } else if (plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS) {
            src = a.getString(R.string.source_wireless);
        } else {
            src = a.getString(R.string.source_other);
        }
        return a.getString(R.string.battery_status_plugged, base, src);
    }

    private static String thermalStatus(Activity a) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return a.getString(R.string.thermal_na);
        }
        try {
            PowerManager pm = (PowerManager) a.getSystemService(Activity.POWER_SERVICE);
            int s = pm == null ? 0 : pm.getCurrentThermalStatus();
            switch (s) {
                case PowerManager.THERMAL_STATUS_NONE:
                    return a.getString(R.string.thermal_normal);
                case PowerManager.THERMAL_STATUS_LIGHT:
                    return a.getString(R.string.thermal_light);
                case PowerManager.THERMAL_STATUS_MODERATE:
                    return a.getString(R.string.thermal_moderate);
                case PowerManager.THERMAL_STATUS_SEVERE:
                    return a.getString(R.string.thermal_severe);
                case PowerManager.THERMAL_STATUS_CRITICAL:
                    return a.getString(R.string.thermal_critical);
                case PowerManager.THERMAL_STATUS_EMERGENCY:
                    return a.getString(R.string.thermal_emergency);
                case PowerManager.THERMAL_STATUS_SHUTDOWN:
                    return a.getString(R.string.thermal_shutdown);
                default:
                    return a.getString(R.string.thermal_na);
            }
        } catch (Exception e) {
            return a.getString(R.string.thermal_na);
        }
    }

    private static String clock(long ms) {
        if (ms < 0) ms = 0;
        long h = ms / 3600000;
        long m = (ms / 60000) % 60;
        long s = (ms / 1000) % 60;
        return String.format(Locale.ROOT, "%02d:%02d:%02d", h, m, s);
    }

    private static String span(long ms) {
        if (ms < 0) ms = 0;
        long minutes = ms / 60000;
        long days = minutes / 1440;
        long hours = (minutes % 1440) / 60;
        long mins = minutes % 60;
        if (days > 0) return days + "d " + hours + "h";
        if (hours > 0) return hours + "h " + mins + "min";
        return mins + "min";
    }
}
