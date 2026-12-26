package fr.delaguila.cluster;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.GridLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Le combiné. Deux grands cadrans choisis par l'utilisateur, puis une grille de
 * cadrans compacts pour tout ce que la voiture déclare.
 *
 * Le responsive est géométrique, pas déclaratif : le nombre de colonnes est calé
 * sur la largeur réellement mesurée, et GaugeView passe en mode compact sous
 * 150 dp. Une même hiérarchie sémantique s'applique donc du téléphone portrait à
 * la tablette paysage sans variante de layout.
 */
public class ClusterActivity extends AppCompatActivity implements Bus.Listener {

    /** Un cadran : clé OBD, bornes, précision, seuils d'alerte. */
    static final class Spec {
        final String key, label, unit;
        final float min, max;
        final int dec;
        final Float red, warnLo, warnHi, dangLo, dangHi;

        Spec(String key, String label, String unit, float min, float max, int dec,
             Float red, Float warnLo, Float warnHi, Float dangLo, Float dangHi) {
            this.key = key; this.label = label; this.unit = unit;
            this.min = min; this.max = max; this.dec = dec;
            this.red = red; this.warnLo = warnLo; this.warnHi = warnHi;
            this.dangLo = dangLo; this.dangHi = dangHi;
        }

        static Spec simple(String k, String l, String u, float min, float max, int dec) {
            return new Spec(k, l, u, min, max, dec, null, null, null, null, null);
        }
    }

    /** Table de cadrage : ce qui se regarde en conduisant, rien d'autre. */
    static final Spec[] SPECS = {
        new Spec("rpm", "Régime", "tr/min", 0, 8000, 0, 6000f, null, 6500f, null, null),
        new Spec("speed", "Vitesse", "km/h", 0, 240, 0, null, null, null, null, null),
        new Spec("coolant", "Liquide", "°C", -40, 150, 0, null, null, 105f, null, 115f),
        new Spec("oil_temp", "Huile", "°C", -40, 170, 0, null, null, 130f, null, 145f),
        new Spec("voltage", "Batterie", "V", 10, 16, 1, null, 12.2f, 14.9f, 11.5f, 15.3f),
        new Spec("fuel_level", "Carburant", "%", 0, 100, 0, null, 10f, null, 5f, null),
        Spec.simple("intake_temp", "Air adm.", "°C", -40, 80, 0),
        Spec.simple("engine_load", "Charge", "%", 0, 100, 0),
        Spec.simple("throttle", "Pédale", "%", 0, 100, 0),
        new Spec("maf", "Débit air", "g/s", 0, 60, 1, null, null, null, null, null),
        new Spec("timing", "Avance", "°", -90, 90, 1, null, null, null, null, null),
        new Spec("trim_long_1", "Mixage long", "%", -25, 25, 1, null, -10f, 10f, -18f, 18f),
        new Spec("trim_short_1", "Mixage court", "%", -25, 25, 1, null, -10f, 10f, -18f, 18f),
        Spec.simple("manifold_press", "Collecteur", "kPa", 0, 300, 0),
        new Spec("fuel_rate", "Conso", "L/h", 0, 40, 1, null, null, null, null, null),
        Spec.simple("runtime", "Service", "s", 0, 60000, 0),
        Spec.simple("dist_mil", "Depuis effac.", "km", 0, 65000, 0),
    };

    private SharedPreferences prefs;
    private TextView etat, defauts;
    private GaugeView gauche, droite;
    private GridLayout grille;
    private final List<GaugeView> petits = new ArrayList<>();
    private final List<String> clesPetits = new ArrayList<>();
    private int dernierNombreDeColonnes = 0;

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    private static Spec specDe(String cle) {
        for (Spec s : SPECS) if (s.key.equals(cle)) return s;
        Pid.Def d = Pid.byKey(cle);
        return d == null ? null : new Spec(d.key, d.label, d.unit, 0, 100, d.decimals,
                null, null, null, null, null);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        setContentView(R.layout.activity_cluster);

        // Le combiné sert à être regardé en conduisant : l'écran ne doit pas
        // s'éteindre tout seul. Le drapeau est lié à la fenêtre de cette
        // activité, il se relâche donc dès qu'on la quitte.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        etat = findViewById(R.id.etat);
        defauts = findViewById(R.id.defauts);
        gauche = findViewById(R.id.gauche);
        droite = findViewById(R.id.droite);
        grille = findViewById(R.id.grille);
        findViewById(R.id.btn_reglages).setOnClickListener(v ->
                startActivity(new Intent(this, ReglagesActivity.class)));

        appliquerTheme();
        if (Demo.estActif()) grille.post(this::construireGrille);
        configurerGrand(gauche, prefs.getString("grand_gauche", "rpm"));
        configurerGrand(droite, prefs.getString("grand_droit", "speed"));

        grille.post(this::construireGrille);
    }

    private void appliquerTheme() {
        boolean nuit = !"jour".equals(prefs.getString("theme", "auto"));
        int bg = ContextCompat.getColor(this, nuit ? R.color.night_bg : R.color.bg);
        int surface = ContextCompat.getColor(this, nuit ? R.color.night_surface : R.color.surface);
        findViewById(R.id.cluster_root).setBackgroundColor(bg);
        int[] palette = {
            ContextCompat.getColor(this, R.color.track),
            ContextCompat.getColor(this, R.color.accent),
            ContextCompat.getColor(this, R.color.ok),
            ContextCompat.getColor(this, R.color.warn),
            ContextCompat.getColor(this, R.color.danger),
            ContextCompat.getColor(this, R.color.ink),
            ContextCompat.getColor(this, R.color.ink_muted) };
        gauche.palette(palette[0], palette[1], palette[2], palette[3], palette[4], palette[5], palette[6]);
        droite.palette(palette[0], palette[1], palette[2], palette[3], palette[4], palette[5], palette[6]);
        gauche.setAnimate(prefs.getBoolean("aiguille", true) && gauche.mouvementAutorise(this));
        droite.setAnimate(prefs.getBoolean("aiguille", true) && droite.mouvementAutorise(this));
        for (GaugeView g : petits) g.palette(palette[0], palette[1], palette[2],
                palette[3], palette[4], palette[5], palette[6]);
        getWindow().setStatusBarColor(bg);
        getWindow().setNavigationBarColor(bg);
        surface_ = surface;
    }
    private int surface_ = 0;

    private void configurerGrand(GaugeView g, String cle) {
        Spec s = specDe(cle);
        if (s == null) return;
        g.configure(s.label, s.unit, s.min, s.max, s.dec);
        if (s.red != null) g.redline(s.red);
        g.thresholds(s.warnLo, s.warnHi, s.dangLo, s.dangHi);
        g.setTag(cle);
    }

    /** Une colonne tous les ~118 dp, deux minimum, six maximum. */
    private int colonnes() {
        int dp = (int) (grille.getWidth() / getResources().getDisplayMetrics().density);
        if (dp <= 0) return 3;
        return Math.max(2, Math.min(6, Math.round(dp / 118f)));
    }

    private void construireGrille() {
        int cols = colonnes();
        grille.setColumnCount(cols);
        grille.removeAllViews();
        petits.clear();
        clesPetits.clear();

        String g1 = String.valueOf(gauche.getTag()), g2 = String.valueOf(droite.getTag());
        List<String> cles = new ArrayList<>();
        for (Pid.Def d : Bus.supported) {
            if (d.key.equals(g1) || d.key.equals(g2)) continue;
            if (specDe(d.key) != null && !cles.contains(d.key)) cles.add(d.key);
        }
        if (cles.isEmpty()) {
            for (Spec s : SPECS)
                if (!s.key.equals(g1) && !s.key.equals(g2) && Bus.values.containsKey(s.key)) cles.add(s.key);
        }

        for (String cle : cles) {
            Spec s = specDe(cle);
            GaugeView g = new GaugeView(this);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            lp.width = 0;
            lp.height = (int) (108 * getResources().getDisplayMetrics().density);
            lp.setMargins(4, 4, 4, 4);
            g.setLayoutParams(lp);
            g.setBackgroundResource(R.drawable.tuile);
            g.setPadding((int) dp(6), (int) dp(6), (int) dp(6), (int) dp(6));
            g.configure(s.label, s.unit, s.min, s.max, s.dec);
            if (s.red != null) g.redline(s.red);
            g.thresholds(s.warnLo, s.warnHi, s.dangLo, s.dangHi);
            g.setAnimate(prefs.getBoolean("aiguille", true));
            g.setTag(cle);
            petits.add(g);
            clesPetits.add(cle);
            grille.addView(g);
        }
        dernierNombreDeColonnes = cols;
        rafraichir();
    }

    @Override protected void onResume() {
        super.onResume();
        Bus.add(this);
        if (!Bus.running && !Demo.estActif()) {
            String mac = prefs.getString("mac", "");
            if (!mac.isEmpty()) {
                Intent i = new Intent(ObdService.ACTION_CONNECT, null, this, ObdService.class);
                i.putExtra(ObdService.EXTRA_MAC, mac);
                i.putExtra(ObdService.EXTRA_TRANSPORT, prefs.getString("transport", ""));
                startForegroundService(i);
            } else {
                startActivity(new Intent(this, ConnectActivity.class));
                finish();
            }
        }
        onUpdate();
    }

    @Override protected void onPause() { super.onPause(); Bus.remove(this); }
    @Override protected void onDestroy() { super.onDestroy(); Bus.remove(this); }

    @Override public void onUpdate() {
        if (isFinishing()) return;
        runOnUiThread(() -> {
            if (grille.getWidth() > 0 && colonnes() != dernierNombreDeColonnes) construireGrille();
            rafraichir();
        });
    }

    private void rafraichir() {
        boolean pret = "ready".equals(Bus.state);
        Double age = Bus.ageDe(String.valueOf(gauche.getTag()));
        long depuis = age == null ? -1 : age.longValue();

        String s;
        int couleur;
        if (!pret) {
            s = libelleEtat(Bus.state);
            couleur = ContextCompat.getColor(this, "err".equals(Bus.state) ? R.color.danger : R.color.warn);
        } else if (depuis > 8) {
            s = getString(R.string.hors_service, depuis + " s");
            couleur = ContextCompat.getColor(this, R.color.warn);
        } else {
            s = "En ligne · " + Bus.transport + (Bus.deviceName.isEmpty() ? "" : " · " + Bus.deviceName);
            couleur = ContextCompat.getColor(this, R.color.ok);
        }
        etat.setText(s);
        etat.setTextColor(couleur);

        if (Bus.milOn) {
            defauts.setText("VOYANT " + Bus.milCount);
            defauts.setTextColor(ContextCompat.getColor(this, R.color.danger));
        } else if (!Bus.dtcs.isEmpty()) {
            defauts.setText(String.join(" ", Bus.dtcs));
            defauts.setTextColor(ContextCompat.getColor(this, R.color.warn));
        } else if (Bus.milCount == 0) {
            defauts.setText("aucun défaut");
            defauts.setTextColor(ContextCompat.getColor(this, R.color.ink_muted));
        } else {
            defauts.setText("");
        }

        pousser(gauche);
        pousser(droite);
        for (int i = 0; i < petits.size(); i++) {
            GaugeView g = petits.get(i);
            Double v = Bus.values.get(clesPetits.get(i));
            g.setValue(v == null ? null : v.floatValue());
        }
    }

    private void pousser(GaugeView g) {
        Double v = Bus.values.get(String.valueOf(g.getTag()));
        g.setValue(v == null ? null : v.floatValue());
    }

    private String libelleEtat(String s) {
        switch (s) {
            case "conn": return "Connexion au boîtier…";
            case "init": return "Initialisation…";
            case "err": return "Erreur — " + Bus.detail;
            case "lost": return "Liaison perdue";
            default: return getString(R.string.etat_hors);
        }
    }

    static List<String> clesDisponibles() {
        List<String> out = new ArrayList<>();
        for (Spec s : SPECS) out.add(s.key);
        return out;
    }

    static String libelleDe(String cle) {
        Spec s = specDe(cle);
        return s == null ? cle : s.label;
    }
}