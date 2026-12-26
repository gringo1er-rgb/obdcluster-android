package fr.delaguila.cluster;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.RadioGroup;
import android.widget.Spinner;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;

/** Choix des deux grands cadrans, de l'ambiance et de l'animation. */
public class ReglagesActivity extends AppCompatActivity {

    private SharedPreferences prefs;
    private Spinner gauche, droite;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        setContentView(R.layout.activity_reglages);

        // on propose les paramètres déclarés par la voiture, complétés par la
        // table connue pour pouvoir préparer l'affichage branché à vide
        List<String> cles = new ArrayList<>();
        List<String> titres = new ArrayList<>();
        for (Pid.Def d : Bus.supported) {
            if (!cles.contains(d.key)) { cles.add(d.key); titres.add(ClusterActivity.libelleDe(d.key)); }
        }
        for (String k : ClusterActivity.clesDisponibles())
            if (!cles.contains(k) && Bus.values.containsKey(k)) {
                cles.add(k); titres.add(ClusterActivity.libelleDe(k));
            }
        if (cles.isEmpty()) { cles.addAll(ClusterActivity.clesDisponibles()); }
        for (String k : cles) if (!titres.contains(ClusterActivity.libelleDe(k))) titres.add(ClusterActivity.libelleDe(k));

        ArrayAdapter<String> ad = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, titres);
        gauche = findViewById(R.id.choix_gauche);
        droite = findViewById(R.id.choix_droite);
        gauche.setAdapter(ad);
        droite.setAdapter(ad);
        selectionner(gauche, cles, prefs.getString("grand_gauche", "rpm"));
        selectionner(droite, cles, prefs.getString("grand_droit", "speed"));

        int th = prefs.getInt("theme_idx", 0);
        ((RadioGroup) findViewById(R.id.themes)).check(
                th == 1 ? R.id.th_nuit : th == 2 ? R.id.th_jour : R.id.th_auto);
        ((CheckBox) findViewById(R.id.cb_aiguille)).setChecked(prefs.getBoolean("aiguille", true));

        findViewById(R.id.btn_deconnecter).setOnClickListener(v -> {
            if (Demo.estActif()) Demo.arreter();
            Intent i = new Intent(ObdService.ACTION_DISCONNECT, null, this, ObdService.class);
            startForegroundService(i);
            prefs.edit().putString("mac", "").apply();
            Intent r = new Intent(this, ConnectActivity.class);
            r.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(r);
        });
    }

    private void selectionner(Spinner s, List<String> cles, String cle) {
        int i = cles.indexOf(cle);
        if (i >= 0) s.setSelection(i);
    }

    @Override
    protected void onPause() {
        super.onPause();
        List<String> cles = new ArrayList<>();
        for (Pid.Def d : Bus.supported) if (!cles.contains(d.key)) cles.add(d.key);
        for (String k : ClusterActivity.clesDisponibles())
            if (!cles.contains(k) && Bus.values.containsKey(k)) cles.add(k);
        if (cles.isEmpty()) cles.addAll(ClusterActivity.clesDisponibles());

        int ig = gauche.getSelectedItemPosition();
        int id = droite.getSelectedItemPosition();
        prefs.edit()
            .putString("grand_gauche", ig < cles.size() ? cles.get(ig) : "rpm")
            .putString("grand_droit", id < cles.size() ? cles.get(id) : "speed")
            .putInt("theme_idx", themeIdx())
            .putBoolean("aiguille", ((CheckBox) findViewById(R.id.cb_aiguille)).isChecked())
            .apply();
    }

    private int themeIdx() {
        int c = ((RadioGroup) findViewById(R.id.themes)).getCheckedRadioButtonId();
        return c == R.id.th_nuit ? 1 : c == R.id.th_jour ? 2 : 0;
    }
}