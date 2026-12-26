package fr.delaguila.cluster;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.IBinder;
import android.preference.PreferenceManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Service de premier plan : garde la liaison ELM327 et interroge les paramètres
 * déclarés par le calculateur. Rien ne sort du téléphone — il n'y a pas de
 * permission réseau dans le manifeste.
 */
public class ObdService extends Service {

    public static final String ACTION_CONNECT = "fr.delaguila.cluster.CONNECT";
    public static final String ACTION_DISCONNECT = "fr.delaguila.cluster.DISCONNECT";
    public static final String ACTION_STOP = "fr.delaguila.cluster.STOP";
    public static final String EXTRA_MAC = "mac";
    public static final String EXTRA_TRANSPORT = "transport";

    private static final int NOTIF = 7101;
    private static final String CANAL = "cluster";

    private Elm327 elm;
    private Thread boucle;
    private volatile boolean alive;
    private SharedPreferences prefs;

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm.getNotificationChannel(CANAL) == null) {
                nm.createNotificationChannel(new NotificationChannel(CANAL,
                        getString(R.string.notif_canal), NotificationManager.IMPORTANCE_LOW));
            }
        }
    }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        String a = i == null ? "" : String.valueOf(i.getAction());
        if (ACTION_STOP.equals(a)) { stop(); stopSelf(); return START_NOT_STICKY; }
        demarrerNotification();
        Bus.running = true;
        if (ACTION_DISCONNECT.equals(a)) { stop(); return START_STICKY; }
        if (ACTION_CONNECT.equals(a)) {
            String mac = i.getStringExtra(EXTRA_MAC);
            if (mac == null || mac.isEmpty()) return START_STICKY;
            stop();
            start(mac, i.getStringExtra(EXTRA_TRANSPORT));
        }
        return START_STICKY;
    }

    private void start(String mac, String tr) {
        alive = true;
        Bus.state = "conn"; Bus.detail = mac; Bus.fire();
        boucle = new Thread(() -> run(mac, tr), "obd-boucle");
        boucle.setDaemon(true);
        boucle.start();
    }

    private void stop() {
        alive = false;
        if (boucle != null) { boucle.interrupt(); boucle = null; }
        if (elm != null) { elm.close(); elm = null; }
        Bus.state = "idle"; Bus.detail = ""; Bus.fire();
    }

    private void run(String mac, String tr) {
        try {
            elm = new Elm327(this, Bus::logLine);
            elm.setStateListener((s, d) -> { Bus.state = s; Bus.detail = d; Bus.fire(); });
            Elm327.Transport forced = null;
            if ("CLASSIC".equals(tr)) forced = Elm327.Transport.CLASSIC;
            if ("BLE".equals(tr)) forced = Elm327.Transport.BLE;

            android.bluetooth.BluetoothDevice dev = elm.remote(mac);
            if (dev == null) throw new Exception("Adresse Bluetooth invalide : " + mac);
            elm.connect(dev, forced);
            Bus.transport = elm.transport().name();
            try { Bus.deviceName = dev.getName(); } catch (Exception ignored) { Bus.deviceName = mac; }

            List<Pid.Def> defs = new ArrayList<>();
            int[] sup = elm.obd("0100", 3000);
            // le mode 01 PID 00 répond 0x40 (et non 0x41) : piège classique
            if (sup.length >= 3 && (sup[0] == 0x40 || sup[0] == 0x41) && sup[1] == 0x00) {
                int[] mask = new int[sup.length - 2];
                System.arraycopy(sup, 2, mask, 0, mask.length);
                defs = Pid.supported(mask);
                Bus.logLine("masque " + hex(sup) + " → " + defs.size() + " paramètres");
            } else {
                for (Pid.Def d : Pid.ALL) defs.add(d);
                defs.add(Pid.VOLTS);
            }
            Bus.supported.clear();
            for (Pid.Def d : defs) Bus.supported.add(d);
            Bus.state = "ready"; Bus.fire();

            while (alive) {
                long t0 = System.currentTimeMillis();
                for (Pid.Def d : defs) {
                    if (!alive) return;
                    if (d.pid == 0x01) continue;
                    try {
                        int[] r = elm.obd(d.hex(), 1800);
                        if (r.length >= 3 && r[0] == 0x41 && r[1] == d.pid) {
                            int[] body = new int[r.length - 2];
                            System.arraycopy(r, 2, body, 0, body.length);
                            Double v = Pid.decode(d.pid, body);
                            if (v != null) {
                                Bus.values.put(d.key, v);
                                Bus.stamps.put(d.key, System.currentTimeMillis());
                            }
                        }
                    } catch (Exception e) { if (!alive) return; }
                    Bus.fire();
                }
                try {
                    String v = elm.send("ATRV", 1500);
                    String digits = v.replaceAll("[^0-9.]", "");
                    if (!digits.isEmpty()) {
                        Bus.values.put("voltage", Double.parseDouble(digits));
                        Bus.stamps.put("voltage", System.currentTimeMillis());
                    }
                } catch (Exception ignored) { }
                try {
                    int[] r = elm.obd("0101", 1500);
                    if (r.length >= 3 && r[0] == 0x41 && r[1] == 0x01) {
                        int a = r[2] & 0xFF;
                        Bus.milOn = (a & 0x80) != 0;
                        Bus.milCount = a & 0x7F;
                    }
                } catch (Exception ignored) { }
                long elapsed = System.currentTimeMillis() - t0;
                dormir(Math.max(200, 900 - elapsed));
            }
        } catch (Exception e) {
            if (alive) {
                Bus.state = "err";
                Bus.detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                Bus.logLine("ERREUR : " + Bus.detail);
                Bus.fire();
            }
        } finally {
            alive = false;
            if (elm != null) { elm.close(); elm = null; }
        }
    }

    private void demarrerNotification() {
        Intent i = new Intent(this, ClusterActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, i,
                Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        Double sp = Bus.values.get("speed");
        Double rpm = Bus.values.get("rpm");
        String texte = "ready".equals(Bus.state)
                ? String.format(Locale.FRANCE, "%.0f km/h · %.0f tr/min",
                    sp == null ? 0 : sp, rpm == null ? 0 : rpm)
                : Bus.state + (Bus.detail.isEmpty() ? "" : " · " + Bus.detail);

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CANAL) : new Notification.Builder(this);
        Notification n = b.setContentTitle(getString(R.string.notif_titre))
                .setContentText(texte)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentIntent(pi).setOngoing(true).build();

        if (Build.VERSION.SDK_INT >= 34)
            startForeground(NOTIF, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        else startForeground(NOTIF, n);
    }

    private static String hex(int[] a) {
        StringBuilder s = new StringBuilder();
        for (int v : a) s.append(String.format("%02X ", v));
        return s.toString().trim();
    }

    private static void dormir(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    @Override public void onDestroy() { stop(); Bus.running = false; super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
