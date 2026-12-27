package com.sh.launcher;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.TextView;

final class GlassUi {

    static final int BG_BASE = 0xFF060912;
    static final int TEXT_PRIMARY = 0xFFF8FAFC;
    static final int TEXT_SECONDARY = 0xFF94A3B8;
    static final int ACCENT_CYAN = 0xFF38BDF8;
    static final int ACCENT_GREEN = 0xFF34D399;
    static final int ACCENT_RED = 0xFFFB7185;
    static final int ACCENT_AMBER = 0xFFFBBF24;
    static final int ACCENT_PURPLE = 0xFFA78BFA;

    private GlassUi() {}

    static int dp(Context ctx, float v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density + 0.5f);
    }

    static GradientDrawable rounded(int fill, int strokeColor, int strokePx, float radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fill);
        gd.setCornerRadius(radiusPx);
        if (strokePx > 0) gd.setStroke(strokePx, strokeColor);
        return gd;
    }

    static GradientDrawable card(Context ctx, int fill, int stroke, float radiusDp) {
        return rounded(fill, stroke, dp(ctx, 1), dp(ctx, radiusDp));
    }

    static GradientDrawable glassCard(Context ctx) {
        return card(ctx, 0x1CFFFFFF, 0x3DFFFFFF, 20);
    }

    static GradientDrawable terminalCard(Context ctx) {
        return card(ctx, 0xE6080B12, 0x40FFFFFF, 20);
    }

    static Drawable chipBackground(Context ctx, boolean accent, int accentColor) {
        float r = dp(ctx, 22);

        GradientDrawable normal = new GradientDrawable();
        normal.setShape(GradientDrawable.RECTANGLE);
        normal.setCornerRadius(r);
        if (accent) {
            normal.setColor(withAlpha(accentColor, 0x33));
            normal.setStroke(dp(ctx, 1), withAlpha(accentColor, 0x88));
        } else {
            normal.setColor(0x1AFFFFFF);
            normal.setStroke(dp(ctx, 1), 0x3DFFFFFF);
        }

        GradientDrawable pressed = new GradientDrawable();
        pressed.setShape(GradientDrawable.RECTANGLE);
        pressed.setCornerRadius(r);
        if (accent) {
            pressed.setColor(withAlpha(accentColor, 0x55));
            pressed.setStroke(dp(ctx, 1), withAlpha(accentColor, 0xCC));
        } else {
            pressed.setColor(0x38FFFFFF);
            pressed.setStroke(dp(ctx, 1), 0x66FFFFFF);
        }

        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_pressed}, pressed);
        sl.addState(new int[]{android.R.attr.state_selected}, pressed);
        sl.addState(new int[]{}, normal);
        return sl;
    }

    static TextView chip(Context ctx, String text, boolean accent, int accentColor,
                         View.OnClickListener listener) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(accent ? accentColor : TEXT_PRIMARY);
        tv.setTextSize(12);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(ctx, 14), dp(ctx, 8), dp(ctx, 14), dp(ctx, 8));
        tv.setBackground(chipBackground(ctx, accent, accentColor));
        tv.setClickable(true);
        tv.setFocusable(true);
        if (listener != null) tv.setOnClickListener(listener);
        return tv;
    }

    static TextView pill(Context ctx, String text, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(10);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(ctx, 10), dp(ctx, 4), dp(ctx, 10), dp(ctx, 4));
        tv.setBackground(rounded(withAlpha(color, 0x26), withAlpha(color, 0x77),
                dp(ctx, 1), dp(ctx, 14)));
        return tv;
    }

    static EditText input(Context ctx, String hint, boolean mono) {
        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setSingleLine(true);
        et.setTextSize(13);
        et.setTextColor(TEXT_PRIMARY);
        et.setHintTextColor(0xFF64748B);
        et.setPadding(dp(ctx, 12), dp(ctx, 9), dp(ctx, 12), dp(ctx, 9));
        et.setBackground(rounded(0x1AFFFFFF, 0x38FFFFFF, dp(ctx, 1), dp(ctx, 14)));
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        if (mono) et.setTypeface(android.graphics.Typeface.MONOSPACE);
        return et;
    }

    static View divider(Context ctx) {
        View v = new View(ctx);
        v.setBackgroundColor(0x22FFFFFF);
        v.setLayoutParams(new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 0.5f))));
        return v;
    }

    static View dot(Context ctx, int color, int sizeDp) {
        View v = new View(ctx);
        int s = dp(ctx, sizeDp);
        v.setLayoutParams(new android.widget.LinearLayout.LayoutParams(s, s));
        v.setBackground(rounded(color, 0x55FFFFFF, 0, s / 2f));
        return v;
    }

    static void styleDialog(AlertDialog dialog) {
        if (dialog == null) return;
        Window w = dialog.getWindow();
        if (w == null) return;

        Context ctx = dialog.getContext();
        w.setBackgroundDrawable(new InsetDrawable(
                card(ctx, 0xF2131829, 0x4DFFFFFF, 20),
                dp(ctx, 14), dp(ctx, 14), dp(ctx, 14), dp(ctx, 14)));

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                w.setBackgroundBlurRadius(dp(ctx, 28));
            } catch (Throwable ignored) {
            }
        }
    }

    static void showDialog(AlertDialog.Builder builder) {
        AlertDialog d = builder.create();
        d.show();
        styleDialog(d);
    }

    static void applyWindowColors(android.app.Activity activity) {
        Window w = activity.getWindow();
        if (w != null) {
            w.setStatusBarColor(BG_BASE);
            w.setNavigationBarColor(BG_BASE);
        }
    }

    static View ambientBackground(Context ctx) {
        return new AmbientView(ctx);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    static class AmbientView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float w, h;

        AmbientView(Context ctx) {
            super(ctx);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }

        @Override
        protected void onSizeChanged(int width, int height, int oldw, int oldh) {
            super.onSizeChanged(width, height, oldw, oldh);
            w = width;
            h = height;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (w <= 0 || h <= 0) return;

            paint.setShader(new LinearGradient(
                    0, 0, w, h,
                    new int[]{0xFF070B16, 0xFF0D1424, 0xFF050810},
                    null, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);

            paint.setShader(new RadialGradient(
                    w * 0.15f, h * 0.18f, w * 0.65f,
                    new int[]{0x5538BDF8, 0x221E40AF, 0x00000000},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);

            paint.setShader(new RadialGradient(
                    w * 0.90f, h * 0.45f, w * 0.70f,
                    new int[]{0x4CA855F7, 0x1F6D28D9, 0x00000000},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);

            paint.setShader(new RadialGradient(
                    w * 0.25f, h * 0.88f, w * 0.70f,
                    new int[]{0x3A2DD4BF, 0x1414B8A6, 0x00000000},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);

            paint.setShader(null);
        }
    }
}
