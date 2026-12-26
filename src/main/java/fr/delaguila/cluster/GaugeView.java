package fr.delaguila.cluster;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.provider.Settings;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;

import java.util.Locale;

/**
 * Cadran demi-cercle dessiné à la main : graduations, zone rouge, aiguille et
 * lecture numérique. Pas de bitmap, pas de dépendance : il reste net sur n'importe
 * quelle densité et coûte peu en redraw.
 *
 * Deux rendus selon la taille :
 *   - grand  : aiguille + graduations chiffrées + libellé   (compte-tours, vitesse)
 *   - compact : arc seul + valeur                          (températures, tension…)
 * Le basculement est automatique, sur la largeur réellement mesurée — c'est ce qui
 * rend l'ensemble responsive sans variante de layout par écran.
 */
public class GaugeView extends View {

    private static final float START = 150f;   // degrés, en partant de la droite
    private static final float SWEEP = 240f;

    private String label = "";
    private String unit = "";
    private float min = 0f, max = 100f;
    private Float redFrom = null;              // début de zone rouge
    private Float warnLow = null, warnHigh = null, dangerLow = null, dangerHigh = null;
    private int decimals = 0;
    private float value = 0f;
    private float shown = 0f;                  // valeur affichée, lissée
    private boolean animate = true;
    private boolean hasValue = false;
    private ValueAnimator anim;

    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcValue = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickMajor = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txtBig = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint txtUnit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint needle = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();

    private int colTrack = 0xFF252D38, colAccent = 0xFFFFA928,
               colOk = 0xFF46C08A, colWarn = 0xFFFFC24B, colDanger = 0xFFFF5A5A,
               colInk = 0xFFF2F5F8, colMuted = 0xFF8C97A6;

    public GaugeView(Context c) { this(c, null); }
    public GaugeView(Context c, AttributeSet a) { super(c, a); init(); }

    private void init() {
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.ROUND);
        arcValue.setStyle(Paint.Style.STROKE);
        arcValue.setStrokeCap(Paint.Cap.ROUND);
        needle.setStyle(Paint.Style.STROKE);
        needle.setStrokeCap(Paint.Cap.ROUND);
        txt.setTextAlign(Paint.Align.CENTER);
        txtBig.setTextAlign(Paint.Align.CENTER);
        txtUnit.setTextAlign(Paint.Align.CENTER);
        txtBig.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        // chiffres à chasse fixe : sinon la valeur « danse » à chaque changement
        txtBig.setFontFeatureSettings("tnum");
        txt.setLinearText(true);
    }

    public GaugeView configure(String label, String unit, float min, float max, int decimals) {
        this.label = label; this.unit = unit == null ? "" : unit;
        this.min = min; this.max = max; this.decimals = decimals;
        invalidate();
        return this;
    }

    public GaugeView redline(float from) { this.redFrom = from; return this; }

    /** Seuils d'affichage : au-delà, la valeur change de couleur (et l'arc). */
    public GaugeView thresholds(Float warnLow, Float warnHigh, Float dangerLow, Float dangerHigh) {
        this.warnLow = warnLow; this.warnHigh = warnHigh;
        this.dangerLow = dangerLow; this.dangerHigh = dangerHigh;
        return this;
    }

    public GaugeView palette(int track, int accent, int ok, int warn, int danger, int ink, int muted) {
        colTrack = track; colAccent = accent; colOk = ok; colWarn = warn;
        colDanger = danger; colInk = ink; colMuted = muted;
        invalidate();
        return this;
    }

    public void setAnimate(boolean on) { this.animate = on; }

    /** Valeur courante. {@code Float.MIN_VALUE} = pas de donnée (capteur non déclaré). */
    public void setValue(Float v) {
        boolean absent = v == null || v == Float.MIN_VALUE || v.isNaN();
        boolean first = !hasValue;
        hasValue = !absent;
        if (absent) { invalidate(); return; }
        float cible = Math.max(min, Math.min(max, v));
        value = cible;
        if (!animate || first || getWidth() == 0) { shown = cible; invalidate(); return; }
        if (Math.abs(shown - cible) < (max - min) / 400f) { shown = cible; invalidate(); return; }
        if (anim != null && anim.isRunning()) anim.cancel();
        final float de = shown;
        anim = ValueAnimator.ofFloat(de, cible);
        anim.setDuration(260);
        anim.setInterpolator(new AccelerateDecelerateInterpolator());
        anim.addUpdateListener(a -> { shown = (float) a.getAnimatedValue(); invalidate(); });
        anim.start();
    }

    private int statusColor() {
        if (dangerLow != null && shown <= dangerLow) return colDanger;
        if (dangerHigh != null && shown >= dangerHigh) return colDanger;
        if (warnLow != null && shown <= warnLow) return colWarn;
        if (warnHigh != null && shown >= warnHigh) return colWarn;
        if (redFrom != null && shown >= redFrom) return colDanger;
        return colOk;
    }

    private float angleOf(float v) {
        float t = (v - min) / (max - min);
        return START + SWEEP * Math.max(0f, Math.min(1f, t));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        boolean compact = w < dp(150);
        float stroke = compact ? dp(7) : dp(11);
        float pad = stroke / 2f + dp(3);
        box.set(pad, pad, w - pad, h - pad);

        arc.setColor(colTrack);
        arc.setStrokeWidth(stroke);
        c.drawArc(box, START, SWEEP, false, arc);

        // zone rouge
        if (redFrom != null && !compact) {
            arc.setColor(colDanger);
            arc.setAlpha(120);
            c.drawArc(box, angleOf(redFrom), angleOf(max) - angleOf(redFrom), false, arc);
            arc.setAlpha(255);
        }

        // graduations
        if (!compact) {
            int pas = 10;
            tick.setColor(colMuted); tick.setStrokeWidth(dp(1.4f));
            tickMajor.setColor(colInk); tickMajor.setStrokeWidth(dp(2.4f));
            txt.setColor(colMuted);
            txt.setTextSize(dp(9));
            float rOut = box.width() / 2f, cx = box.centerX(), cy = box.centerY();
            for (int i = 0; i <= pas; i++) {
                float frac = i / (float) pas;
                float ang = (float) Math.toRadians(START + SWEEP * frac);
                boolean major = i % 2 == 0;
                float r1 = rOut - (major ? dp(15) : dp(9));
                c.drawLine(cx + (float) Math.cos(ang) * r1, cy + (float) Math.sin(ang) * r1,
                            cx + (float) Math.cos(ang) * (rOut - dp(3)),
                            cy + (float) Math.sin(ang) * (rOut - dp(3)),
                            major ? tickMajor : tick);
                if (major) {
                    float rv = min + (max - min) * frac;
                    c.drawText(String.valueOf(Math.round(rv)),
                            cx + (float) Math.cos(ang) * (rOut - dp(27)),
                            cy + (float) Math.sin(ang) * (rOut - dp(27)) + dp(3.5f), txt);
                }
            }
        }

        // arc de valeur
        float t = (shown - min) / (max - min);
        if (t > 0.001f) {
            arcValue.setColor(hasValue ? statusColor() : colTrack);
            arcValue.setStrokeWidth(stroke);
            c.drawArc(box, START, SWEEP * Math.max(0f, Math.min(1f, t)), false, arcValue);
        }

        float cx = box.centerX(), cy = box.centerY(), r = box.width() / 2f;

        // aiguille
        if (!compact && hasValue) {
            float ang = (float) Math.toRadians(angleOf(shown));
            needle.setColor(colAccent);
            needle.setStrokeWidth(dp(3.4f));
            c.drawLine(cx, cy, cx + (float) Math.cos(ang) * (r - stroke - dp(6)),
                       cy + (float) Math.sin(ang) * (r - stroke - dp(6)), needle);
            needle.setColor(colAccent);
            c.drawCircle(cx, cy, dp(4.5f), needle);
        }

        // lecture numérique
        String v = hasValue ? String.format(Locale.FRANCE, decimals == 0 ? "%.0f" : "%." + decimals + "f", shown) : "–";
        txtBig.setColor(hasValue ? statusColor() : colMuted);
        txtBig.setTextSize(compact ? dp(20) : dp(38));
        float yNum = compact ? cy + dp(7) : cy + dp(2);
        c.drawText(v, cx, yNum, txtBig);

        if (!unit.isEmpty()) {
            txtUnit.setColor(colMuted);
            txtUnit.setTextSize(compact ? dp(9) : dp(12));
            c.drawText(unit, cx, yNum + (compact ? dp(13) : dp(17)), txtUnit);
        }

        if (!label.isEmpty()) {
            txt.setColor(colMuted);
            txt.setTextSize(compact ? dp(9) : dp(11));
            txt.setLetterSpacing(0.06f);
            float y = compact ? box.top + dp(11) : cy + dp(34);
            c.drawText(label.toUpperCase(Locale.FRANCE), cx, y, txt);
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    /** L'animation de l'aiguille est coupée si le système demande moins de mouvement. */
    public boolean mouvementAutorise(Context c) {
        return Settings.Global.getFloat(c.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f;
    }
}
