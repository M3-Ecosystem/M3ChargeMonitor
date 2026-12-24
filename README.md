<p align="center">
  <img src="./docs/images/m3chargemonitor_icon.png" width="160" height="160" alt="M3 Charge Monitor">
</p>

<h1 align="center">M3 Charge Monitor</h1>

<p align="center">
  Français · <a href="#english">English</a>
</p>

---

## Français

M3 Charge Monitor est une application Android qui mesure la charge de la batterie en temps réel : la puissance réellement reçue, le pic de la session, la vitesse de charge et une estimation de fin de charge. Elle est écrite en Kotlin avec Jetpack Compose et utilise le thème ReadYou du [M3 Design System](https://github.com/M3-Ecosystem/M3DesignSystem).

> [!NOTE]
> Les versions actuelles portent le suffixe `-diag` : l'estimation de fin de charge est encore en calibration, et un écran de diagnostic temporaire produit un rapport sur le système.

### Fonctions

**Mesure en direct**

- Puissance actuelle, pic reçu par la batterie et courbe de la puissance au fil de la session.
- Vitesse de charge et fin de charge estimée, qui apprend d'une session à l'autre et tient compte du plafond du chargeur et de l'acceptation de la batterie.
- Indication claire des états : en attente du chargeur, branché sans charge, charge terminée.

**Sessions et comparaison**

- Historique des sessions, avec nom, modification et suppression.
- Chargeur et câble utilisés pour chaque session, avec leur comparaison : le plus rapide ressort en tête.
- Export CSV dans Téléchargements, et copie de sécurité automatique toutes les 5 minutes pendant un enregistrement.

**Au quotidien**

- Démarrage automatique au branchement, y compris après un redémarrage du téléphone.
- Widget : puissance, niveau et fin de charge estimée.
- Notification de veille que l'on peut masquer, car Android impose une notification tant que l'app surveille le branchement.
- Indication de la restriction de batterie, qui peut empêcher le démarrage automatique.

### Installation

1. Ouvrir la page des [Releases](../../releases) et télécharger le dernier `M3ChargeMonitor-v<version>.apk`.
2. Installer l'APK, en autorisant l'installation depuis cette source si Android le demande.
3. Ouvrir l'application, accepter les notifications et choisir « Autoriser en arrière-plan », pour que le démarrage automatique fonctionne.

**Android 11 ou plus est nécessaire.** L'interface est en français.

### Mises à jour

Chaque version porte un numéro de la forme `0.1.10-diag-b<build>`, et son numéro interne augmente à chaque build. Une nouvelle version s'installe par-dessus la précédente, sans désinstaller, car tous les APK sont signés avec la même clé.

### Compiler soi-même

Prérequis : JDK 17 et le SDK Android (plateforme 36). Le design system est un sous-module Git.

```bash
git clone --recurse-submodules https://github.com/M3-Ecosystem/M3ChargeMonitor.git
cd M3ChargeMonitor
./gradlew :app:assembleRelease
```

L'APK est produit dans `app/build/outputs/apk/release/`, avec R8 pour réduire le code et les ressources. Sans clé de signature, il est signé avec la clé de débogage.

L'intégration continue (`.github/workflows/build.yml`) compile à chaque push sur `main`, puis publie l'APK dans une release numérotée. Elle lit la clé de signature dans les secrets GitHub `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` et `KEY_PASSWORD`.

### Limites connues

- Interface en français uniquement.
- Le dossier Téléchargements doit être accessible pour l'export et la copie de sécurité.
- Les mesures de puissance dépendent de ce que le fabricant expose au système : certains appareils donnent des valeurs peu précises.
- L'estimation de fin de charge est peu fiable tant qu'une seule session a été enregistrée.

### Crédits et licence

M3 Charge Monitor utilise le [M3 Design System](https://github.com/M3-Ecosystem/M3DesignSystem), qui reprend du code de [ReadYou](https://github.com/Ashinch/ReadYou).

Ce projet est distribué sous licence [GNU GPLv3](LICENSE), comme le design system. Voir aussi `m3ds/NOTICE.md`.

---

<a id="english"></a>

## English

M3 Charge Monitor is an Android app that measures battery charging in real time: the power actually received, the session peak, the charging speed and an estimate of when charging will finish. It is written in Kotlin with Jetpack Compose and uses the ReadYou theme of the [M3 Design System](https://github.com/M3-Ecosystem/M3DesignSystem).

> [!NOTE]
> Current versions carry the `-diag` suffix: the charge-end estimate is still being calibrated, and a temporary diagnostic screen produces a system report.

### Features

**Live measurement**

- Current power, peak received by the battery and a power curve over the session.
- Charging speed and estimated end of charge, which learns from one session to the next and accounts for the charger's ceiling and the battery's acceptance.
- Clear states: waiting for the charger, plugged in but not charging, charge complete.

**Sessions and comparison**

- Session history, with naming, editing and deletion.
- The charger and cable used for each session, and a comparison between them: the fastest comes out on top.
- CSV export to Downloads, and an automatic backup every 5 minutes during a recording.

**Everyday use**

- Automatic start when plugged in, including after the phone restarts.
- Widget: power, level and estimated end of charge.
- A standby notification that can be hidden, since Android requires a notification while the app watches for a charger.
- An indicator of battery restriction, which can stop the automatic start.

### Installation

1. Open the [Releases](../../releases) page and download the latest `M3ChargeMonitor-v<version>.apk`.
2. Install the APK, allowing installs from this source if Android asks.
3. Open the app, accept notifications and choose "Allow in background" so that automatic start works.

**Android 11 or newer is required.** The interface is in French.

### Updates

Each version is numbered `0.1.10-diag-b<build>` and its internal number increases with every build. A new version installs over the previous one without uninstalling, because all APKs are signed with the same key.

### Building it yourself

Requirements: JDK 17 and the Android SDK (platform 36). The design system is a Git submodule.

```bash
git clone --recurse-submodules https://github.com/M3-Ecosystem/M3ChargeMonitor.git
cd M3ChargeMonitor
./gradlew :app:assembleRelease
```

The APK is produced in `app/build/outputs/apk/release/`, with R8 shrinking code and resources. Without a signing key, it is signed with the debug key.

Continuous integration (`.github/workflows/build.yml`) builds on every push to `main`, then publishes the APK in a numbered release. It reads the signing key from the GitHub secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.

### Known limitations

- Interface in French only.
- The Downloads folder must be accessible for export and backup.
- Power readings depend on what the manufacturer exposes to the system: some devices give imprecise values.
- The end-of-charge estimate is unreliable until more than one session has been recorded.

### Credits and license

M3 Charge Monitor uses the [M3 Design System](https://github.com/M3-Ecosystem/M3DesignSystem), which reuses code from [ReadYou](https://github.com/Ashinch/ReadYou).

This project is released under the [GNU GPLv3](LICENSE) license, like the design system. See also `m3ds/NOTICE.md`.
