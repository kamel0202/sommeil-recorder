# Sommeil Recorder

Application Android **originale** (codée de zéro, sans aucun code tiers) d'enregistrement du sommeil :
elle écoute le micro pendant la nuit et enregistre automatiquement les sons — ronflements,
paroles, bruits — sous forme d'extraits audio horodatés.

> ⚠️ Cette application est une réimplémentation indépendante : aucun fichier de l'APK
> « Prime Sleep Recorder » joint n'a été décompilé ou réutilisé.

## Fonctionnalités

- **Détection vocale automatique** : le service écoute en continu (service de premier plan,
  avec notification et wake lock) et n'enregistre que lorsqu'un son dépasse le seuil réglé.
- **Mode continu** : option pour tout enregistrer toute la nuit.
- **Réglages** : sensibilité du micro, durée d'un son avant déclenchement, durée de silence
  avant coupure, durée maximale d'un extrait, arrêt automatique (6 à 12 h).
- **Liste des enregistrements** : horodatage, durée, titre personnalisable.
- **Lecture** intégrée (bouton play/pause par extrait).
- **Partage** d'un extrait vers n'importe quelle application (WhatsApp, e-mail…).
- **Renommer / supprimer** un extrait, ou **tout supprimer** d'un coup.
- **Statistiques de la nuit** : nombre d'événements et minutes enregistrées depuis 18 h.
- **Fichiers WAV 16 kHz mono**, stockés uniquement **sur votre téléphone**
  (`Android/data/com.kamel.sleeprecorder/files/recordings/`) — aucune donnée ne quitte l'appareil.
- Interface en français, thème clair/sombre (Material 3), Android 8.0+ (API 26 → 34).

## Obtenir l'APK — option 1 : GitHub Actions (recommandé, rien à installer)

1. Créez un compte sur [github.com](https://github.com), puis un **nouveau dépôt** (vide).
2. Envoyez-y le contenu de ce dossier `SommeilRecorder`
   (bouton *Uploading an existing file*, ou `git push` en ligne de commande).
3. Le workflow `.github/workflows/build-apk.yml` compile automatiquement l'APK
   (~5-10 min, gratuit pour les dépôts publics).
4. Ouvrez l'exécution du workflow (onglet *Actions*), tout en bas de la page :
   dans la section **Artifacts**, téléchargez `sommeil-recorder-debug`.
   Décompressez le ZIP : vous obtenez `app-debug.apk`.
5. Sur le téléphone : transférez l'APK, autorisez les « sources inconnues » et installez-le.

## Obtenir l'APK — option 2 : Android Studio

1. Installez [Android Studio](https://developer.android.com/studio).
2. *File → Open* → choisissez le dossier `SommeilRecorder`.
   Android Studio téléchargera Gradle et les dépendances automatiquement
   (le fichier `gradle/wrapper/gradle-wrapper.properties` suffit).
3. *Build → Build Bundle(s) / APK(s) → Build APK(s)*.
   L'APK se trouve dans `app/build/outputs/apk/debug/app-debug.apk`.

## Remarques

- L'APK produit est **signé avec la clé de debug** : parfait pour un usage personnel,
  mais à re-signer avec votre propre clé pour une publication sur le Play Store.
- Pour un enregistrement nocturne fiable : lancez l'enregistrement avant de dormir,
  gardez le téléphone branché, et éventuellement exempte d'optimisation de batterie
  (Paramètres → Batterie → « Autoriser en arrière-plan »).
- Première utilisation : accorderez la permission **Micro** demandée au lancement.

## Structure

```
SommeilRecorder/
├── .github/workflows/build-apk.yml   # compilation automatique de l'APK
├── build.gradle.kts / settings.gradle.kts / gradle.properties
└── app/src/main/
    ├── AndroidManifest.xml
    ├── java/com/kamel/sleeprecorder/
    │   ├── MainActivity.kt          # écran principal, démarrage/arrêt, stats
    │   ├── RecordingService.kt      # service micro + détection + écriture WAV
    │   ├── RecordingsActivity.kt    # liste, lecture, partage, renommage, suppression
    │   ├── RecordingsAdapter.kt
    │   ├── RecordingStore.kt        # index JSON des extraits
    │   ├── Recording.kt
    │   └── SettingsActivity.kt      # préférences
    └── res/                         # layouts, chaînes FR, icônes, préférences
```
