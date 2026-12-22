package app.idlelune;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.TextView;

/** Paleta e utilitarios visuais do tema Painel Noturno. */
final class Ui {
    static final int TEXT = 0xFFF5F7FF;
    static final int TEXT2 = 0xFF9AA7C2;
    static final int LABEL = 0xFF7C8AA6;
    static final int TITLE = 0xFFFFFFFF;
    static final int ACCENT = 0xFF8FB2FF;
    static final int BLUE = 0xFF5B8CFF;
    static final int VIOLET = 0xFF7C5CFF;
    static final int GREEN = 0xFF34D399;
    static final int GREEN_FG = 0xFF6EE7B7;
    static final int GREEN_BG = 0x2934D399;
    static final int CARD = 0x0CFFFFFF;
    static final int CARD_STROKE = 0x14FFFFFF;
    static final int BTN = 0x0EFFFFFF;
    static final int BTN_STROKE = 0x16FFFFFF;
    static final int PANEL_STROKE = 0x248FB2FF;
    static final int CLOSE_BG = 0x0DFFFFFF;
    static final int CLOSE_STROKE = 0x388FB2FF;
    static final int CLOSE_FG = 0xFFC9D4F2;

    private Ui() {
    }

    static int dp(Context c, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                c.getResources().getDisplayMetrics()));
    }

    static GradientDrawable solid(Context c, int fill, float radiusDp, float strokeDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        if (strokeDp > 0) d.setStroke(Math.max(1, dp(c, strokeDp)), strokeColor);
        return d;
    }

    static GradientDrawable gradient(Context c, int[] colors, GradientDrawable.Orientation o,
                                     float radiusDp, float strokeDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable(o, colors);
        d.setShape(GradientDrawable.RECTANGLE);
        d.setCornerRadius(dp(c, radiusDp));
        if (strokeDp > 0) d.setStroke(Math.max(1, dp(c, strokeDp)), strokeColor);
        return d;
    }

    static GradientDrawable corners(Context c, int[] colors, GradientDrawable.Orientation o,
                                    float[] radiiDp, float strokeDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable(o, colors);
        d.setShape(GradientDrawable.RECTANGLE);
        float[] r = new float[radiiDp.length];
        for (int i = 0; i < radiiDp.length; i++) r[i] = dp(c, radiiDp[i]);
        d.setCornerRadii(r);
        if (strokeDp > 0) d.setStroke(Math.max(1, dp(c, strokeDp)), strokeColor);
        return d;
    }

    static GradientDrawable oval(Context c, int fill, float strokeDp, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(fill);
        if (strokeDp > 0) d.setStroke(Math.max(1, dp(c, strokeDp)), strokeColor);
        return d;
    }

    static Drawable ripple(Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, null);
    }

    static TextView text(Context c, String value, float sizeDp, int color, boolean bold) {
        TextView tv = new TextView(c);
        tv.setText(value);
        // dp (nao sp): mantem o layout do Painel Noturno consistente mesmo com font_scale do sistema.
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeDp);
        tv.setTextColor(color);
        tv.setIncludeFontPadding(false);
        if (bold) tv.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        return tv;
    }

    static TextView clickable(Context c, String value, float sizeDp, int color, boolean bold,
                             Drawable background, int heightDp) {
        TextView tv = text(c, value, sizeDp, color, bold);
        tv.setGravity(Gravity.CENTER);
        tv.setClickable(true);
        tv.setFocusable(true);
        tv.setBackground(background);
        if (heightDp > 0) tv.setMinHeight(dp(c, heightDp));
        tv.setPadding(dp(c, 6), dp(c, 4), dp(c, 6), dp(c, 4));
        return tv;
    }

    static void icon(TextView tv, Context c, int res, int tint, float paddingDp) {
        Drawable d = c.getDrawable(res);
        if (d == null) return;
        d = d.mutate();
        d.setTint(tint);
        tv.setCompoundDrawablesWithIntrinsicBounds(d, null, null, null);
        tv.setCompoundDrawablePadding(dp(c, paddingDp));
    }
}
