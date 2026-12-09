# OpenStove

Application Android libre pour piloter un poêle à granulés connecté, en remplacement de l'appli officielle.
*Free Android app to control connected pellet stoves — see [English](#english) below.*

> **Projet non officiel.** OpenStove n'est ni développé, ni approuvé, ni soutenu par Piazzetta, Micronova
> ou un autre fabricant. Les marques citées appartiennent à leurs propriétaires et indiquent seulement la
> compatibilité. Le fabricant peut modifier ou bloquer son service à tout moment.

## Poêles pris en charge

| Fabricant | Service | Modèles testés | État |
|---|---|---|---|
| Piazzetta | MyPiazzetta (Agua IOT / Micronova) | P122 T TOP | ✅ testé au quotidien |
| Piazzetta | MyPiazzetta | autres modèles | 🟡 devrait fonctionner : l'appli lit la carte des registres de chaque poêle |

Ton poêle n'est pas dans la liste, ou quelque chose cloche ? Voir [Ajouter un modèle](CONTRIBUTING.md).

## Fonctions

- Tableau de bord : température, consigne (et sortie d'air gauche si installée), puissance, état, fumées, granulés.
- Allumer / éteindre, minuteur d'allumage ou d'extinction.
- Plannings P1 à P6, économie d'énergie (arrêt / rallumage automatiques).
- Mode absent / vacances : hors-gel ou arrêt, retour programmé avec préchauffage.
- Historique des températures et estimation de la consommation de granulés (réservoir, coût).
- Notifications : alarme, réserve de granulés, entretien, poêle injoignable.
- Widget d'écran d'accueil et tuile des réglages rapides.
- Codes d'erreur expliqués, mise à l'heure du poêle, chargement de la vis.

## Langues

Français, English, Italiano, Español, Deutsch, Português. L'appli suit la langue du téléphone ; sur Android 13+,
on peut aussi la choisir pour OpenStove seule (Paramètres → Applications → OpenStove → Langue).
Traductions à relire ou nouvelles langues : voir [CONTRIBUTING.md](CONTRIBUTING.md).

## Vie privée

OpenStove ne collecte **aucune** donnée. Identifiants, historique et réglages restent sur le téléphone ; l'appli
ne parle qu'au serveur du fabricant, comme l'appli officielle. Détails : [PRIVACY.md](PRIVACY.md).

## Compiler

Prérequis : JDK 17 ou plus, SDK Android (API 35).

```sh
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease        # APK non signé sans keystore.properties
```

Pour signer la version publiée, créer `keystore.properties` à la racine (jamais commité) :

```properties
storeFile=/chemin/vers/openstove.jks
storePassword=...
keyAlias=openstove
keyPassword=...
```

## Licence

[GPL-3.0](LICENSE). Fourni sans aucune garantie. Respecte toujours la notice de ton poêle.

---

## English

OpenStove is a free, unofficial Android app for connected pellet stoves. It currently supports Piazzetta stoves
through the MyPiazzetta cloud (Agua IOT by Micronova). It reads each stove's register map from the cloud, so other
models from the same platform should work; please send a technical report (app menu → *Technical report*) in a
GitHub issue to help add yours. No data is collected: credentials and history stay on the phone. Available in
English, French, Italian, Spanish, German and Portuguese; corrections and new languages are welcome. Licensed under GPL-3.0, without any warranty.
