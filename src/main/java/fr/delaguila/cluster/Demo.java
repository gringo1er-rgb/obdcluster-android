package fr.delaguila.cluster;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Banc d'essai : alimente le combiné avec une séquence moteur simulée, sans
 * boîtier ni réseau. Sert à régler les cadrans depuis le canapé, et à vérifier
 * l'affichage avant de brancher quoi que ce soit.
 */
public final class Demo {

    private static Thread fil;
    private static volatile boolean actif;

    private Demo() {}

    public static boolean estActif() { return actif; }

    public static void demarrer() {
        if (actif) return;
        actif = true;
        Bus.transport = "ESSAI";
        Bus.deviceName = "simulateur";
        Bus.state = "ready";
        Bus.milOn = false;
        Bus.milCount = 0;
        Bus.dtcs.clear();
        List<Pid.Def> defs = new ArrayList<>();
        for (Pid.Def d : Pid.ALL) {
            if (d.key.equals("oil_temp_b") || d.key.equals("egt") || d.key.equals("cat_b1c1")
                    || d.key.equals("dist_mil") || d.key.equals("baro") || d.key.equals("rail_pressure")
                    || d.key.equals("egt_b1s1") || d.key.equals("rail_abs") || d.key.equals("ac_command")
                    || d.key.equals("idle_time") || d.key.equals("egr") || d.key.equals("egr_error")
                    || d.key.equals("dist_clear") || d.key.equals("dtc_count")) continue;
            defs.add(d);
        }
        defs.add(Pid.VOLTS);
        Bus.supported.clear();
        Bus.supported.addAll(defs);

        fil = new Thread(() -> {
            long t0 = System.currentTimeMillis();
            while (actif) {
                double s = (System.currentTimeMillis() - t0) / 1000.0;
                // ralenti, reprise franche, retour en croisière : de quoi voir
                // l'aiguille travailler et repérer un cadran mal borné
                double phase = s % 22;
                double rpm, vitesse, charge, pedale, maf, avance;
                if (phase < 5)       { rpm = 820 + Math.sin(s * 3) * 40; vitesse = 0; charge = 18; pedale = 0; maf = 2.1; avance = 18; }
                else if (phase < 11) { double k = (phase - 5) / 6.0;   rpm = 820 + k * 4600; vitesse = k * 130; charge = 18 + k * 70; pedale = k * 95; maf = 2.1 + k * 42; avance = 18 + k * 12; }
                else if (phase < 16) { double k = (phase - 11) / 5.0;  rpm = 2400 + Math.sin(s * 2) * 60; vitesse = 96 - k * 8; charge = 42; pedale = 26; maf = 4.6; avance = 26; }
                else                 { double k = (phase - 16) / 6.0;  rpm = 2400 - k * 1500; vitesse = 88 - k * 70; charge = 42 - k * 24; pedale = 26 - k * 24; maf = 4.6 - k * 2.4; avance = 26 - k * 8; }

                mettre("rpm", rpm);
                mettre("speed", vitesse);
                mettre("engine_load", charge);
                mettre("throttle", pedale);
                mettre("maf", maf);
                mettre("timing", avance);
                mettre("coolant", 88 + Math.sin(s / 9.0) * 4);
                mettre("intake_temp", 26 + Math.sin(s / 14.0) * 3);
                mettre("voltage", 13.9 + Math.sin(s / 6.0) * 0.15);
                mettre("fuel_level", Math.max(6, 58 - s / 90.0));
                mettre("trim_long_1", -2 + Math.sin(s / 11.0) * 3);
                mettre("trim_short_1", Math.sin(s / 3.0) * 4);
                mettre("manifold_press", 40 + (pedale / 100.0) * 60);
                mettre("fuel_rate", 0.6 + (rpm / 1000.0) * (charge / 100.0) * 5.5);
                mettre("runtime", s);
                Bus.fire();
                try { Thread.sleep(120); } catch (InterruptedException e) { return; }
            }
        }, "demo-boucle");
        fil.setDaemon(true);
        fil.start();
    }

    public static void arreter() {
        actif = false;
        if (fil != null) { fil.interrupt(); fil = null; }
        Bus.clearData();
        Bus.supported.clear();
        Bus.state = "idle";
        Bus.transport = "";
        Bus.deviceName = "";
        Bus.fire();
    }

    private static void mettre(String cle, double v) {
        Bus.values.put(cle, Double.parseDouble(String.format(Locale.US, "%.2f", v)));
        Bus.stamps.put(cle, System.currentTimeMillis());
    }
}
