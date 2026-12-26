package fr.delaguila.cluster;

import android.os.Handler;
import android.os.Looper;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Valeurs partagées entre le service de lecture et les écrans. Processus unique,
 * aucune sortie réseau : c'est le seul point de passage des données véhicule.
 */
public final class Bus {

    public interface Listener { void onUpdate(); }

    public static final Map<String, Double> values = new ConcurrentHashMap<>();
    public static final Map<String, Long> stamps = new ConcurrentHashMap<>();
    /** Paramètres réellement déclarés par le calculateur (masque 0100). */
    public static final List<Pid.Def> supported = new CopyOnWriteArrayList<>();
    public static final List<String> dtcs = new CopyOnWriteArrayList<>();
    public static final List<String> log = new CopyOnWriteArrayList<>();

    public static volatile String state = "idle";
    public static volatile String detail = "";
    public static volatile String transport = "";
    public static volatile String deviceName = "";
    public static volatile boolean milOn;
    public static volatile int milCount = -1;
    public static volatile boolean running;

    private static final List<WeakReference<Listener>> listeners = new ArrayList<>();
    private static final Handler main = new Handler(Looper.getMainLooper());

    private Bus() {}

    public static void add(Listener l) {
        for (WeakReference<Listener> r : listeners) if (r.get() == l) return;
        listeners.add(new WeakReference<>(l));
    }

    public static void remove(Listener l) {
        for (int i = listeners.size() - 1; i >= 0; i--) {
            Listener x = listeners.get(i).get();
            if (x == null || x == l) listeners.remove(i);
        }
    }

    public static void fire() {
        main.post(() -> {
            for (WeakReference<Listener> r : new ArrayList<>(listeners)) {
                Listener l = r.get();
                if (l != null) l.onUpdate();
            }
        });
    }

    public static void logLine(String s) {
        log.add(s);
        while (log.size() > 200) log.remove(0);
        fire();
    }

    /** Âge d'une valeur en secondes, ou null si jamais reçue. Sert à griser un capteur muet. */
    public static Double ageDe(String cle) {
        Long t = stamps.get(cle);
        return t == null ? null : (System.currentTimeMillis() - t) / 1000.0;
    }

    public static void clearData() { values.clear(); stamps.clear(); }
}
