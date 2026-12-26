# OBD Combiné

Combiné d'instruments **autonome** pour Android : il lit le bus OBD‑II d'un
dongle ELM327 et affiche vitesse, régime et températures. **Aucune connexion
réseau, aucune IA, aucun serveur** — l'app est compilée sans la permission
`INTERNET`, ce qui se vérifie dans les autorisations du système, pas seulement
dans le code.

![Combiné, portrait](docs/combin%C3%A9-portrait.png)

## Télécharger

`OBD-Cluster-1.1.apk` — voir la page [Releases](../../releases) ou le lien de
distribution habituel. Signature `CN=OBD Bridge`, donc installable à côté
d'OBD Bridge sans conflit.

## Ce qu'il affiche

Deux grands cadrans au choix (réglages), plus une grille de cadrans compacts
pour **tout ce que le calculateur déclare** réellement via le masque `0100` :

| Cadran | Bornes | Alertes |
|---|---|---|
| Régime | 0–8000 tr/min | zone rouge dès 6000 |
| Vitesse | 0–240 km/h | — |
| Liquide de refroidissement | −40 à 150 °C | ambre ≥ 105, rouge ≥ 115 |
| Huile | −40 à 170 °C | ambre ≥ 130, rouge ≥ 145 |
| Batterie | 10–16 V | rouge < 11,5 et > 15,3 |
| Carburant | 0–100 % | ambre < 10, rouge < 5 |
| Mixages long / court | ±25 % | ambre ±10, rouge ±18 |
| Charge, pédale, débit d'air, avance, collecteur, conso, service | selon le capteur | — |

Bandeau supérieur : état de liaison, **voyant moteur (MIL) et nombre de défauts
confirmés** lus au PID `0101`, et détection de données périmées (« aucune donnée
depuis N s ») quand le boîtier ne répond plus.

## Banc d'essai

Sur l'écran de connexion, **« Voir le combiné sans boîtier (essai) »** lance une
séquence moteur simulée (ralenti, accélération, croisière). Permet de régler les
cadrans sans voiture, et sert de test visuel reproductible.

## Choix de conception

- **Responsive par géométrie, pas par variantes de layout.** Le nombre de
  colonnes de la grille est calculé depuis la largeur réellement mesurée (une
  colonne tous les ~118 dp, 2 à 6), et `GaugeView` bascule en mode compact sous
  150 dp. Un seul fichier de layout tient du téléphone portrait à la tablette
  paysage.
- **Cadrans dessinés à la main** (`Canvas`, aucun bitmap, aucune dépendance) :
  nets à toute densité, redraw peu coûteux. Chiffres à chasse fixe (`tnum`) pour
  que la valeur ne « danse » pas à chaque mesure.
- **L'aiguille respecte `animator_duration_scale`** : si l'utilisateur a coupé les
  animations système, elle se pose directement sur la valeur.
- **Le service de lecture est séparé de l'affichage** (bus en mémoire, processus
  unique), donc le combiné peut être fermé et rouvert sans couper la liaison.

## Contraintes connues

- Nécessite un ELM327 (Bluetooth classique ou BLE). Les clones qui ré-émettent la
  commande (`ATE0` ignoré) sont pris en charge : le retrait de l'écho est dans
  `Elm327.send()`.
- Les paramètres affichés dépendent de ce que le véhicule déclare. Un diesel ou un
  moteur sans certains capteurs aura une grille plus courte, volontairement : rien
  n'est simulé.
- **Pas de mise en veille forcée** : l'écran reste allumé pendant la lecture, ce
  qu'on attend d'un combiné, mais consomme.

## Construire

```bash
export ANDROID_HOME=/opt/android-sdk
/opt/gradle-8.11.1/bin/gradle assembleRelease --no-daemon
```

La clé de signature est lue dans `/root/.hermes/obd-signing/` au moment du build ;
elle n'est pas dans le dépôt.

## Vérifications faites

- build sans erreur, APK signé `CN=OBD Bridge`
- **absence de permission `INTERNET` vérifiée sur l'APK compilé** (`aapt2 dump badging`)
- lancé sur émulateur en mode essai : aucun crash, statut « En ligne · ESSAI »,
  rendu des cadrans confirmé par analyse d'images (aiguilles, graduations,
  zone rouge, valeurs)
- **non vérifié** : le paysage (la rotation de l'émulateur n'a pas tenu) et le
  comportement sur un véhicule réel, qui demande le boîtier

## Notes de version

- **1.1** — arcs supprimés (ils n'étaient pas lisibles en l'état, voir le
  commentaire de commit) ; zone rouge du compte-tours rendue en graduations
  rouges ; fond de tuile sur les petits cadrans ; **écran maintenu allumé** tant
  que le combiné est affiché (`FLAG_KEEP_SCREEN_ON`, relâché en quittant l'écran).
