package fr.delaguila.cluster;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.TextUtils;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Écran d'appairage : la seule façon d'atteindre le combiné. */
public class ConnectActivity extends AppCompatActivity implements Bus.Listener {

    private Spinner spinner;
    private EditText macManual;
    private TextView statut;
    private SharedPreferences prefs;
    private final List<BluetoothDevice> devices = new ArrayList<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        setContentView(R.layout.activity_connect);
        spinner = findViewById(R.id.devices);
        macManual = findViewById(R.id.mac_manual);
        statut = findViewById(R.id.statut);
        findViewById(R.id.btn_connect).setOnClickListener(v -> connecter());
        findViewById(R.id.btn_essai).setOnClickListener(v -> {
            Demo.demarrer();
            startActivity(new Intent(this, ClusterActivity.class));
            finish();
        });
        demanderPermissions();
        rafraichirListe();
        Bus.add(this);
    }

    @Override protected void onResume() { super.onResume(); Bus.add(this); }
    @Override protected void onPause() { super.onPause(); Bus.remove(this); }
    @Override protected void onDestroy() { super.onDestroy(); Bus.remove(this); }

    private void demanderPermissions() {
        List<String> need = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31)
            for (String p : new String[]{android.Manifest.permission.BLUETOOTH_CONNECT,
                    android.Manifest.permission.BLUETOOTH_SCAN})
                if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) need.add(p);
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(this, "android.permission.POST_NOTIFICATIONS")
                    != PackageManager.PERMISSION_GRANTED) need.add("android.permission.POST_NOTIFICATIONS");
        if (!need.isEmpty())
            ActivityCompat.requestPermissions(this, need.toArray(new String[0]), 11);
    }

    @SuppressLint("MissingPermission")
    private void rafraichirListe() {
        devices.clear();
        android.bluetooth.BluetoothAdapter a = Elm327.adapterOf(this);
        if (a == null) { statut.setText("Cet appareil n'a pas de Bluetooth"); return; }
        if (!a.isEnabled()) statut.setText("Bluetooth éteint — active-le dans les Réglages");
        try { if (a.getBondedDevices() != null) devices.addAll(a.getBondedDevices()); }
        catch (SecurityException ignored) { }
        List<String> noms = new ArrayList<>();
        for (BluetoothDevice d : devices) {
            String n;
            try { n = TextUtils.isEmpty(d.getName()) ? d.getAddress() : d.getName(); }
            catch (SecurityException e) { n = d.getAddress(); }
            noms.add(n + "  ·  " + d.getAddress());
        }
        if (noms.isEmpty()) noms.add("Aucun appareil appairé");
        spinner.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_dropdown_item, noms));
    }

    private void connecter() {
        String mac = macManual.getText().toString().trim().toUpperCase(Locale.US);
        if (mac.length() < 17) {
            int pos = spinner.getSelectedItemPosition();
            if (pos < 0 || pos >= devices.size()) {
                statut.setText("Choisis le boîtier appairé ou saisis son adresse MAC");
                return;
            }
            mac = devices.get(pos).getAddress();
        }
        int checked = ((RadioGroup) findViewById(R.id.transports)).getCheckedRadioButtonId();
        String tr = checked == R.id.tr_classic ? "CLASSIC" : checked == R.id.tr_ble ? "BLE" : "";
        prefs.edit().putString("mac", mac).putString("transport", tr).apply();

        Intent i = new Intent(ObdService.ACTION_CONNECT, null, this, ObdService.class);
        i.putExtra(ObdService.EXTRA_MAC, mac);
        i.putExtra(ObdService.EXTRA_TRANSPORT, tr);
        startForegroundService(i);
        statut.setText("Connexion…");
    }

    @Override
    public void onUpdate() {
        runOnUiThread(() -> {
            if ("ready".equals(Bus.state)) {
                startActivity(new Intent(this, ClusterActivity.class));
                finish();
            } else if ("err".equals(Bus.state)) {
                statut.setText("Erreur : " + Bus.detail);
            } else if ("conn".equals(Bus.state) || "init".equals(Bus.state)) {
                statut.setText("Connexion…");
            }
        });
    }
}