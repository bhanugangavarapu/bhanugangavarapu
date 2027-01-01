package com.hourflow.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;

public class GlassViews {

    public static int dp(Context ctx, float dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics()));
    }

    public static float dpf(Context ctx, float dp) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics());
    }

    public static int responsiveRingSizePx(Context ctx) {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        int byWidth = Math.round(dm.widthPixels * 0.56f);
        int byHeight = Math.round(dm.heightPixels * 0.29f);
        int minPx = dp(ctx, 188);
        int maxPx = dp(ctx, 250);
        return Math.max(minPx, Math.min(maxPx, Math.min(byWidth, byHeight)));
    }

    /** Multi-layer Liquid Glass card with high-contrast frosted fill & specular top-left rim. */
    public static Drawable glassCard(Context ctx, ThemePalette t, float radiusDp, boolean strong) {
        float r = dpf(ctx, radiusDp);
        int fillTop = strong ? t.glassStrong : t.glassFill;
        int fillBot = strong
                ? ThemePalette.withAlpha(t.glassFill, Math.min(242, Color.alpha(t.glassStrong) + 4))
                : ThemePalette.withAlpha(t.glassFill, Math.max(150, Color.alpha(t.glassFill) - 10));

        GradientDrawable base = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] {fillTop, fillBot}
        );
        base.setCornerRadius(r);
        base.setStroke(Math.max(1, dp(ctx, 1.0f)), t.glassBorder);

        GradientDrawable sheen = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] {
                        ThemePalette.withAlpha(t.glassHighlight, t.isLight ? 115 : 46),
                        0x00FFFFFF,
                        0x00FFFFFF
                }
        );
        sheen.setCornerRadius(r);

        return new LayerDrawable(new Drawable[] {base, sheen});
    }

    public static Drawable accentPill(Context ctx, ThemePalette t, float radiusDp) {
        GradientDrawable g = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[] {t.accent, t.accentSecondary}
        );
        g.setCornerRadius(dpf(ctx, radiusDp));
        g.setStroke(Math.max(1, dp(ctx, 0.8f)), ThemePalette.withAlpha(Color.WHITE, t.isLight ? 60 : 88));
        return g;
    }

    public static Drawable tintedPill(Context ctx, int color, float radiusDp, int fillAlpha, int strokeAlpha) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(ThemePalette.withAlpha(color, fillAlpha));
        g.setCornerRadius(dpf(ctx, radiusDp));
        g.setStroke(Math.max(1, dp(ctx, 1.0f)), ThemePalette.withAlpha(color, strokeAlpha));
        return g;
    }

    public static Drawable inputSurface(Context ctx, ThemePalette t, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(t.inputFill);
        g.setCornerRadius(dpf(ctx, radiusDp));
        g.setStroke(Math.max(1, dp(ctx, 1.0f)), ThemePalette.withAlpha(t.glassBorder, t.isLight ? 255 : 130));
        return g;
    }

    public static ImageView icon(Context ctx, int resId, int tintColor, float sizeDp) {
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(resId);
        iv.setColorFilter(tintColor);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int px = dp(ctx, sizeDp);
        iv.setLayoutParams(new android.widget.LinearLayout.LayoutParams(px, px));
        return iv;
    }

    /** Tactile spring press micro-interaction for buttons, cards, and chips. */
    public static void attachPressScale(View v) {
        v.setOnTouchListener((view, ev) -> {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                view.animate().scaleX(0.965f).scaleY(0.965f).setDuration(85L)
                        .setInterpolator(new DecelerateInterpolator()).start();
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                view.animate().scaleX(1f).scaleY(1f).setDuration(220L)
                        .setInterpolator(new OvershootInterpolator(2.0f)).start();
            }
            return false; // never consume click listener
        });
    }

    /** Smooth staggered entrance animation for cards & sections. */
    public static void animateEntrance(View v, int index) {
        v.setAlpha(0f);
        v.setTranslationY(dpf(v.getContext(), 14f));
        long delay = Math.min(260L, index * 42L);
        v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(delay)
                .setDuration(320L)
                .setInterpolator(new DecelerateInterpolator(1.8f))
                .start();
    }

    /** Luminous frosted-glass circular countdown ring with breathing halo & radial dial ticks. */
    public static class CountdownRingView extends View {
        private ThemePalette theme = ThemePalette.LIQUID_PRISM;
        private float progress = 0.65f;
        private float displayedProgress = 0.65f;
        private float breathPhase = 0f;
        private String timeText = "42:18";
        private String labelText = "NEXT REMINDER";
        private String subText = "at 6:00 PM";
        private boolean paused = false;

        private ValueAnimator breathAnim;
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
            timePaint.setFontFeatureSettings("tnum");
            labelPaint.setTextAlign(Paint.Align.CENTER);
            labelPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            subPaint.setTextAlign(Paint.Align.CENTER);
            subPaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (breathAnim == null) {
                breathAnim = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2.0));
                breathAnim.setDuration(4200L);
                breathAnim.setRepeatCount(ValueAnimator.INFINITE);
                breathAnim.addUpdateListener(a -> {
                    breathPhase = (float) a.getAnimatedValue();
                    invalidate();
                });
            }
            if (!breathAnim.isRunning()) breathAnim.start();
        }

        @Override
        protected void onDetachedFromWindow() {
            if (breathAnim != null) breathAnim.cancel();
            super.onDetachedFromWindow();
        }

        public void update(ThemePalette t, float targetProgress, String timeText, String label, String sub, boolean paused) {
            this.theme = t;
            this.progress = Math.max(0.02f, Math.min(1f, targetProgress));
            this.displayedProgress += (this.progress - this.displayedProgress) * 0.25f;
            if (Math.abs(this.progress - this.displayedProgress) < 0.004f) {
                this.displayedProgress = this.progress;
            }
            this.timeText = timeText;
            this.labelText = label;
            this.subText = sub;
            this.paused = paused;
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int size = responsiveRingSizePx(getContext());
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
            float scale = w / dpf(getContext(), 236f);
            float stroke = dpf(getContext(), 12.5f) * scale;
            float pad = stroke + dpf(getContext(), 13f) * scale;
            float r = Math.min(cx, cy) - pad;
            if (r <= stroke) return;
            oval.set(cx - r, cy - r, cx + r, cy + r);

            // Inner frosted glass disc for razor-sharp text legibility
            float innerR = r - stroke * 0.85f;
            RadialGradient disc = new RadialGradient(
                    cx - innerR * 0.22f, cy - innerR * 0.30f, innerR * 1.45f,
                    new int[] {
                            ThemePalette.withAlpha(theme.glassStrong, theme.isLight ? 235 : 210),
                            ThemePalette.withAlpha(theme.glassFill, theme.isLight ? 200 : 180)
                    },
                    new float[] {0f, 1f}, Shader.TileMode.CLAMP
            );
            innerGlassPaint.setShader(disc);
            c.drawCircle(cx, cy, innerR, innerGlassPaint);
            innerGlassPaint.setShader(null);
            innerBorderPaint.setColor(theme.glassBorder);
            innerBorderPaint.setStrokeWidth(dpf(getContext(), 1.1f));
            c.drawCircle(cx, cy, innerR, innerBorderPaint);

            // Radial clock ticks
            int ticks = 60;
            float tickOuter = r + stroke * 0.90f;
            float tickInnerMajor = r + stroke * 0.56f;
            float tickInnerMinor = r + stroke * 0.69f;
            tickPaint.setColor(ThemePalette.withAlpha(theme.textPrimary, theme.isLight ? 60 : 68));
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

            // Track
            trackPaint.setColor(theme.ringTrack);
            trackPaint.setStrokeWidth(stroke);
            c.drawArc(oval, 0f, 360f, false, trackPaint);

            int c1 = paused ? theme.warning : theme.accent;
            int c2 = paused ? ThemePalette.withAlpha(theme.warning, 210) : theme.accentSecondary;

            float sweep = 360f * displayedProgress;
            float pulseAlpha = 46 + 24 * (float) Math.sin(breathPhase);
            glowPaint.setColor(ThemePalette.withAlpha(c1, Math.round(pulseAlpha)));
            glowPaint.setStrokeWidth(stroke * (1.58f + 0.14f * (float) Math.sin(breathPhase)));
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
            dotPaint.setColor(Color.WHITE);
            c.drawCircle(dx, dy, stroke * 0.36f, dotPaint);

            labelPaint.setColor(paused ? theme.warning : theme.textMuted);
            labelPaint.setTextSize(dpf(getContext(), 10.5f) * scale);
            labelPaint.setLetterSpacing(0.14f);
            c.drawText(labelText, cx, cy - dpf(getContext(), 28f) * scale, labelPaint);

            timePaint.setColor(theme.textPrimary);
            float timeSp = (timeText.length() > 5 ? 34f : 42f) * scale;
            timePaint.setTextSize(dpf(getContext(), timeSp));
            c.drawText(timeText, cx, cy + dpf(getContext(), 14f) * scale, timePaint);

            subPaint.setColor(theme.textSecondary);
            subPaint.setTextSize(dpf(getContext(), 12.5f) * scale);
            c.drawText(subText, cx, cy + dpf(getContext(), 39f) * scale, subPaint);
        }
    }
}
