# Ajouter un modèle de poêle

## Poêle Piazzetta (ou autre poêle du service MyPiazzetta)

1. Installe Braisio et connecte-toi avec ton compte MyPiazzetta.
2. Vérifie le tableau de bord : température, objectif, puissance, état. Note ce qui est faux ou absent.
3. Menu ⋮ → **Essais et rapport** → lance les lectures, puis partage le rapport (le texte est anonyme : voir PRIVACY.md).
4. Ouvre un ticket avec le rapport, le **modèle exact** du poêle et, si tu les connais, la consommation
   (kg/h) à puissance mini et maxi et la capacité du réservoir (fiche technique).

**Ne teste pas de commandes au hasard** : n'écris jamais dans un registre dont tu ne connais pas l'effet.

## Comment l'appli s'adapte

- `data/Stove.kt` → `Reg` : offsets par défaut (P122 T TOP), remplacés par la carte du serveur via les clés
  Micronova (`status_get`, `temp_air_set`, `power_set`…). Une fonction absente de la carte est masquée.
- `data/Programs.kt` : plannings, à partir de `chrono_pN_enable_set` (+1 début, +2 fin, +3 température,
  +4 puissance, +7 jours).
- `data/History.kt` : consommation, réglable dans l'appli (Historique → ⚙ Réglages).
- `data/Bridge.kt` : client du service cloud.

## Autres marques

D'autres fabricants utilisent d'autres services (Micronova Navel, MCZ Maestro, Edilkamin, Palazzetti…).
Les prendre en charge demande un nouveau client dans `data/` et des tests sur un vrai poêle, avec son
propriétaire. Propose-le d'abord dans un ticket.

## Code

Kotlin, Jetpack Compose, Glance (widget), WorkManager.

## Traductions

Les textes sont dans `app/src/main/res/values*/strings.xml` (`values` = anglais, langue par défaut ;
`values-fr`, `-it`, `-es`, `-de`, `-pt`). Pour une nouvelle langue : copier `values/strings.xml` dans
`values-xx/`, traduire, et ajouter `xx` dans `res/xml/locales_config.xml`. Garder les `%1$s`, `%2$s`…
Les listes des alarmes (`alarm_*_you`, `alarm_*_tech`) ont un élément par ligne (`\n`).
Les traductions actuelles (sauf le français) ont été faites sans relecture native : corrections bienvenues.

## Compiler

Prérequis : JDK 17 ou plus, SDK Android (API 35).

```sh
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease        # APK non signé sans keystore.properties
```

Pour signer la version publiée, créer `keystore.properties` à la racine (jamais commité) :

```properties
storeFile=/chemin/vers/braisio.jks
storePassword=...
keyAlias=braisio
keyPassword=...
```
