package com.hourflow.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;
import android.view.View;

public class GlassViews {

    public static int dp(Context ctx, float dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics()));
    }

    public static float dpf(Context ctx, float dp) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics());
    }

    public static Drawable glassCard(Context ctx, ThemePalette t, float radiusDp, boolean strong) {
        int fillTop = strong
                ? ThemePalette.withAlpha(t.glassStrong, Math.min(240, Color.alpha(t.glassStrong) + 14))
                : ThemePalette.withAlpha(t.glassFill, Math.min(220, Color.alpha(t.glassFill) + 10));
        int fillBottom = strong ? t.glassStrong : t.glassFill;

        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] {fillTop, fillBottom}
        );
        base.setCornerRadius(dpf(ctx, radiusDp));
        base.setStroke(Math.max(1, dp(ctx, 1.0f)), t.glassBorder);

        GradientDrawable sheen = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] {
                        ThemePalette.withAlpha(t.glassHighlight, t.isLight ? 95 : 42),
                        0x00FFFFFF,
                        0x00FFFFFF
                }
        );
        sheen.setCornerRadius(dpf(ctx, radiusDp));

        return new LayerDrawable(new Drawable[] {base, sheen});
    }

    public static Drawable accentPill(Context ctx, ThemePalette t, float radiusDp) {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {t.accent, t.accentSecondary}
        );
        g.setCornerRadius(dpf(ctx, radiusDp));
        return g;
    }

    public static Drawable tintedPill(Context ctx, int color, float radiusDp, int fillAlpha, int strokeAlpha) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(ThemePalette.withAlpha(color, fillAlpha));
        g.setCornerRadius(dpf(ctx, radiusDp));
        g.setStroke(Math.max(1, dp(ctx, 1.0f)), ThemePalette.withAlpha(color, strokeAlpha));
        return g;
    }

    /** Animated multi-orb aurora mesh background for rich glassmorphic depth. */
    public static class AuroraBackgroundView extends View {
        private ThemePalette theme = ThemePalette.AURORA_GLASS;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float phase = 0f;
        private boolean animating = true;
        private final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (!animating || !isAttachedToWindow()) return;
                phase += 0.008f;
                invalidate();
                postDelayed(this, 45L);
            }
        };

        public AuroraBackgroundView(Context ctx) {
            super(ctx);
        }

        public void setTheme(ThemePalette t) {
            this.theme = t;
            invalidate();
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            animating = true;
            removeCallbacks(tick);
            post(tick);
        }

        @Override
        protected void onDetachedFromWindow() {
            animating = false;
            removeCallbacks(tick);
            super.onDetachedFromWindow();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;

            c.drawColor(theme.bgBase);

            float maxDim = Math.max(w, h);
            drawOrb(c,
                    w * (0.18f + 0.12f * (float) Math.sin(phase)),
                    h * (0.14f + 0.06f * (float) Math.cos(phase * 0.9f)),
                    maxDim * 0.56f, theme.orb1);
            drawOrb(c,
                    w * (0.86f + 0.10f * (float) Math.cos(phase * 0.8f)),
                    h * (0.30f + 0.09f * (float) Math.sin(phase * 1.1f)),
                    maxDim * 0.52f, theme.orb2);
            drawOrb(c,
                    w * (0.45f + 0.18f * (float) Math.sin(phase * 0.7f + 1.8f)),
                    h * (0.82f + 0.08f * (float) Math.cos(phase * 0.85f)),
                    maxDim * 0.58f, theme.orb3);
            drawOrb(c,
                    w * (0.15f + 0.08f * (float) Math.cos(phase * 0.6f + 2.5f)),
                    h * (0.62f + 0.07f * (float) Math.sin(phase * 0.75f)),
                    maxDim * 0.40f, ThemePalette.withAlpha(theme.accent, theme.isLight ? 40 : 48));
        }

        private void drawOrb(Canvas c, float cx, float cy, float r, int color) {
            RadialGradient rg = new RadialGradient(
                    cx, cy, r,
                    new int[] {color, ThemePalette.withAlpha(color, 0)},
                    new float[] {0f, 1f},
                    Shader.TileMode.CLAMP
            );
            paint.setShader(rg);
            c.drawCircle(cx, cy, r, paint);
            paint.setShader(null);
        }
    }

    /** Luminous frosted-glass circular countdown ring with radial dial ticks. */
    public static class CountdownRingView extends View {
        private ThemePalette theme = ThemePalette.AURORA_GLASS;
        private float progress = 0.65f;
        private String timeText = "42:18";
        private String labelText = "NEXT REMINDER";
        private String subText = "at 6:00 PM";
        private boolean paused = false;

        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerGlassPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint innerBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint timePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();

        public CountdownRingView(Context ctx) {
            super(ctx);
            trackPaint.setStyle(Paint.Style.STROKE);
            trackPaint.setStrokeCap(Paint.Cap.ROUND);
            glowPaint.setStyle(Paint.Style.STROKE);
            glowPaint.setStrokeCap(Paint.Cap.ROUND);
            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);
            innerBorderPaint.setStyle(Paint.Style.STROKE);
            timePaint.setTextAlign(Paint.Align.CENTER);
            timePaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            labelPaint.setTextAlign(Paint.Align.CENTER);
            labelPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            subPaint.setTextAlign(Paint.Align.CENTER);
        }

        public void update(ThemePalette t, float progress, String timeText, String label, String sub, boolean paused) {
            this.theme = t;
            this.progress = Math.max(0.02f, Math.min(1f, progress));
            this.timeText = timeText;
            this.labelText = label;
            this.subText = sub;
            this.paused = paused;
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int size = dp(getContext(), 248);
            int w = resolveSize(size, widthMeasureSpec);
            int h = resolveSize(size, heightMeasureSpec);
            int d = Math.min(w, h);
            setMeasuredDimension(d, d);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;
            float cx = w / 2f;
            float cy = h / 2f;
            float stroke = dpf(getContext(), 13.5f);
            float pad = stroke + dpf(getContext(), 12f);
            float r = Math.min(cx, cy) - pad;
            if (r <= stroke) return;
            oval.set(cx - r, cy - r, cx + r, cy + r);

            float innerR = r - stroke * 0.92f;
            RadialGradient disc = new RadialGradient(
                    cx - innerR * 0.25f, cy - innerR * 0.35f, innerR * 1.4f,
                    new int[] {
                            ThemePalette.withAlpha(theme.glassStrong, theme.isLight ? 180 : 62),
                            ThemePalette.withAlpha(theme.glassFill, theme.isLight ? 110 : 28)
                    },
                    new float[] {0f, 1f}, Shader.TileMode.CLAMP
            );
            innerGlassPaint.setShader(disc);
            c.drawCircle(cx, cy, innerR, innerGlassPaint);
            innerGlassPaint.setShader(null);
            innerBorderPaint.setColor(theme.glassBorder);
            innerBorderPaint.setStrokeWidth(dpf(getContext(), 1.0f));
            c.drawCircle(cx, cy, innerR, innerBorderPaint);

            int ticks = 60;
            float tickOuter = r + stroke * 0.92f;
            float tickInnerMajor = r + stroke * 0.56f;
            float tickInnerMinor = r + stroke * 0.68f;
            tickPaint.setColor(ThemePalette.withAlpha(theme.textPrimary, theme.isLight ? 52 : 58));
            for (int i = 0; i < ticks; i++) {
                double ang = Math.toRadians(i * (360.0 / ticks) - 90.0);
                boolean major = (i % 5 == 0);
                tickPaint.setStrokeWidth(dpf(getContext(), major ? 1.8f : 1.0f));
                float ti = major ? tickInnerMajor : tickInnerMinor;
                c.drawLine(
                        cx + (float) Math.cos(ang) * ti,
                        cy + (float) Math.sin(ang) * ti,
                        cx + (float) Math.cos(ang) * tickOuter,
                        cy + (float) Math.sin(ang) * tickOuter,
                        tickPaint
                );
            }

            trackPaint.setColor(theme.ringTrack);
            trackPaint.setStrokeWidth(stroke);
            c.drawArc(oval, 0f, 360f, false, trackPaint);

            int c1 = paused ? theme.warning : theme.accent;
            int c2 = paused ? ThemePalette.withAlpha(theme.warning, 190) : theme.accentSecondary;

            float sweep = 360f * progress;
            glowPaint.setColor(ThemePalette.withAlpha(c1, 60));
            glowPaint.setStrokeWidth(stroke * 1.65f);
            c.drawArc(oval, -90f, sweep, false, glowPaint);

            SweepGradient sg = new SweepGradient(cx, cy, new int[] {c1, c2, c1}, new float[] {0f, 0.55f, 1f});
            c.save();
            c.rotate(-90f, cx, cy);
            arcPaint.setShader(sg);
            arcPaint.setStrokeWidth(stroke);
            c.drawArc(oval, 0f, sweep, false, arcPaint);
            arcPaint.setShader(null);
            c.restore();

            double endAng = Math.toRadians(sweep - 90.0);
            float dx = cx + (float) Math.cos(endAng) * r;
            float dy = cy + (float) Math.sin(endAng) * r;
            dotPaint.setColor(ThemePalette.withAlpha(Color.WHITE, 235));
            c.drawCircle(dx, dy, stroke * 0.34f, dotPaint);

            labelPaint.setColor(paused ? theme.warning : theme.textMuted);
            labelPaint.setTextSize(dpf(getContext(), 10.5f));
            labelPaint.setLetterSpacing(0.14f);
            c.drawText(labelText, cx, cy - dpf(getContext(), 28f), labelPaint);

            timePaint.setColor(theme.textPrimary);
            timePaint.setTextSize(dpf(getContext(), 44f));
            c.drawText(timeText, cx, cy + dpf(getContext(), 15f), timePaint);

            subPaint.setColor(theme.textSecondary);
            subPaint.setTextSize(dpf(getContext(), 13f));
            c.drawText(subText, cx, cy + dpf(getContext(), 40f), subPaint);
        }
    }

    /** Mini live theme preview card shown inside Settings. */
    public static class ThemeCardPreviewView extends View {
        private final ThemePalette palette;
        private boolean selected;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        public ThemeCardPreviewView(Context ctx, ThemePalette palette, boolean selected) {
            super(ctx);
            this.palette = palette;
            this.selected = selected;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(
                    resolveSize(dp(getContext(), 120), widthMeasureSpec),
                    resolveSize(dp(getContext(), 68), heightMeasureSpec)
            );
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = dpf(getContext(), 14f);
            rect.set(dpf(getContext(), 1.5f), dpf(getContext(), 1.5f), w - dpf(getContext(), 1.5f), h - dpf(getContext(), 1.5f));

            LinearGradient lg = new LinearGradient(0, 0, w, h,
                    new int[] {palette.bgBase, ThemePalette.withAlpha(palette.orb2, 235), palette.bgBase},
                    new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(lg);
            c.drawRoundRect(rect, r, r, paint);
            paint.setShader(null);

            paint.setColor(ThemePalette.withAlpha(palette.orb1, 180));
            c.drawCircle(w * 0.2f, h * 0.25f, h * 0.42f, paint);
            paint.setColor(ThemePalette.withAlpha(palette.orb3, 170));
            c.drawCircle(w * 0.85f, h * 0.78f, h * 0.46f, paint);

            float pad = dpf(getContext(), 8f);
            RectF mini = new RectF(pad, pad + dpf(getContext(), 2f), w - pad, h - pad - dpf(getContext(), 2f));
            paint.setColor(palette.glassStrong);
            c.drawRoundRect(mini, dpf(getContext(), 9f), dpf(getContext(), 9f), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dpf(getContext(), 0.9f));
            paint.setColor(palette.glassBorder);
            c.drawRoundRect(mini, dpf(getContext(), 9f), dpf(getContext(), 9f), paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dpf(getContext(), 3.2f));
            paint.setColor(palette.accent);
            float rr = dpf(getContext(), 10f);
            float rcx = mini.left + dpf(getContext(), 18f);
            float rcy = mini.centerY();
            c.drawCircle(rcx, rcy, rr, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(palette.textPrimary);
            c.drawRoundRect(rcx + rr + dpf(getContext(), 8f), rcy - dpf(getContext(), 5f), mini.right - dpf(getContext(), 12f), rcy - dpf(getContext(), 0.5f), 4f, 4f, paint);
            paint.setColor(palette.accentSecondary);
            c.drawRoundRect(rcx + rr + dpf(getContext(), 8f), rcy + dpf(getContext(), 3f), mini.right - dpf(getContext(), 28f), rcy + dpf(getContext(), 7f), 4f, 4f, paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dpf(getContext(), selected ? 2.4f : 1.0f));
            paint.setColor(selected ? palette.accent : ThemePalette.withAlpha(palette.glassBorder, 140));
            c.drawRoundRect(rect, r, r, paint);
        }
    }
}
