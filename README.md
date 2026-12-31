# Braisio

Application Android libre pour piloter un poêle à granulés connecté, en remplacement de l'appli officielle.
*Free Android app to control connected pellet stoves — see [English](#english) below.*

*Anciennement « OpenStove » (jusqu'à la version 0.2.1) — formerly OpenStove.*

> **Projet non officiel.** Braisio n'est ni développé, ni approuvé, ni soutenu par Piazzetta, Micronova
> ou un autre fabricant. Les marques citées appartiennent à leurs propriétaires et indiquent seulement la
> compatibilité. Le fabricant peut modifier ou bloquer son service à tout moment.

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="30%" alt="Tableau de bord / Dashboard">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="30%" alt="Historique et granulés / History and pellets">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="30%" alt="Thème clair / Light theme">
</p>

*Captures en anglais ; l'appli existe aussi en français, italien, espagnol, allemand et portugais.*

## Installer

1. Sur ton téléphone Android (8.0 ou plus récent), ouvre la page
   **[Releases](https://github.com/angeldustneo287/braisio/releases/latest)** et télécharge
   `Braisio-x.y.z.apk` (dans « Assets »).
2. Ouvre le fichier téléchargé. Android demande d'autoriser l'installation depuis ton navigateur
   (ou ton gestionnaire de fichiers) : accepte, puis touche **Installer**.
3. Connecte-toi avec ton compte **MyPiazzetta** (ou celui de l'appli de ton poêle : choisis-la sur l'écran de connexion). Pas encore de compte ? Voir [Premier démarrage](#premier-démarrage--compte-et-poêle).

Pour mettre à jour, télécharge et installe le nouvel APK de la même façon : tes réglages sont conservés.

## Poêles pris en charge

| Fabricant | Service | Modèles testés | État |
|---|---|---|---|
| Piazzetta | MyPiazzetta (Agua IOT / Micronova) | P122 T TOP | ✅ testé au quotidien |
| Piazzetta | MyPiazzetta | autres modèles | 🟡 devrait fonctionner : l'appli lit la carte des registres de chaque poêle |
| Easy Connect Plus (Cadel) | Agua IOT | Perla3 7 | 🟢 confirmé par un propriétaire : lecture, température, puissance, allumage et arrêt par internet ; lecture, température et puissance en Bluetooth. Allumage et arrêt en Bluetooth, et notifications d'alarme : pas encore essayés sur un vrai poêle |
| 34 autres applis (Jolly Mec, Edilkamin, Extraflame…) | Agua IOT | aucun | 🧪 **lecture seule** : jamais testée avec un vrai compte |

Ton poêle n'est pas dans la liste, ou quelque chose cloche ? Voir [Ajouter un modèle](CONTRIBUTING.md).

## Fonctions

- Tableau de bord : température, objectif (et sortie d'air gauche si installée), puissance, état, fumées, granulés.
- Allumer / éteindre, minuteur d'allumage ou d'extinction.
- Plannings P1 à P6, économie d'énergie (arrêt / rallumage automatiques).
- Mode absent / vacances : hors-gel ou arrêt, retour programmé avec préchauffage.
- Historique des températures et estimation de la consommation de granulés (réservoir, coût).
- Notifications : alarme, réserve de granulés, entretien, sonde de température perdue.
- Widget d'écran d'accueil et tuile des réglages rapides.
- Thème clair ou sombre (ou comme le téléphone), taille d'affichage réglable.
- Pilotage d'un Piazzetta ou d'un Cadel en Bluetooth, sans internet ni serveur du fabricant (Android 12 et plus, près du poêle).
- Raison du dernier arrêt (Piazzetta uniquement) : température atteinte, objectif baissé, fin de planning, réservoir vide…
- « Essais et rapport » : tous les essais sur un écran et un seul rapport anonyme, pour ajouter un modèle.
- Codes d'erreur expliqués, mise à l'heure du poêle, chargement de la vis.

## Premier démarrage : compte et poêle

Braisio utilise le compte de l'appli officielle **MyPiazzetta**. Créer le compte et ajouter le poêle se fait
**une seule fois**, dans MyPiazzetta (le fabricant l'explique mal, d'où ce guide, aussi disponible dans l'appli :
« Pas encore de compte ? » sur l'écran de connexion).

**Avant de commencer**
- Mets-toi à côté du poêle, branché et sous tension (voyant POWER du module allumé). Pas besoin d'appuyer sur un bouton.
- Active le Bluetooth et la localisation du téléphone, et accepte les autorisations demandées par MyPiazzetta
  (appareils à proximité, localisation) : Android en a besoin pour trouver le poêle.
- Prépare le nom et le mot de passe de ton Wi-Fi et le numéro de série du poêle (étiquette du poêle ou du module Wi-Fi).

**Dans MyPiazzetta** ([Play Store](https://play.google.com/store/apps/details?id=it.piazzetta.mypiazzetta))
1. Crée ton compte (e-mail et mot de passe) et accepte les conditions.
2. Saisis le code à 6 chiffres reçu par e-mail (regarde aussi dans les spams).
3. Ajoute ton poêle : numéro de série, ou QR code de l'étiquette du module.
4. Connecte le téléphone au module du poêle (nom commençant par `T009_`, le nom exact est affiché dans MyPiazzetta),
   au choix :
   - **en Bluetooth**, dans les réglages Bluetooth du téléphone ;
   - **en Wi-Fi**, au réseau `T009_…` créé par le module, dans les réglages Wi-Fi du téléphone.
5. Reviens dans MyPiazzetta, choisis le Wi-Fi de ta maison, tape son mot de passe et appuie sur « Connect ».
   Patiente quelques minutes : c'est réussi quand les voyants BLE, WI-FI et SERVER du module restent allumés sans clignoter.
6. Si tu es passé par le réseau `T009_`, reconnecte le téléphone à ton Wi-Fi habituel. Quand le poêle apparaît dans
   MyPiazzetta, connecte-toi à Braisio avec le même e-mail et mot de passe.

**Bon à savoir**
- « Navel » est le nom du module Wi-Fi/Bluetooth du poêle (fabriqué par Micronova), pas un mode. Son Bluetooth et son
  réseau Wi-Fi portent le même nom `T009_…` : ce sont deux façons équivalentes de le configurer.
- Autre méthode, si ta box a un bouton WPS : appuie sur la touche RESET du module jusqu'à ce que tous ses voyants
  clignotent, puis sur le bouton WPS de la box.
- Si le Wi-Fi ne passe pas : vérifie le mot de passe (majuscules, caractères spéciaux), la portée, et essaie le réseau
  2,4 GHz si ta box en a deux.
- Toujours bloqué : « Supprimer poêle » dans MyPiazzetta, vide le cache de l'appli et recommence. En dernier recours,
  réinitialise le module (bouton RESET 5 s, puis coupe son alimentation 30 s).

Sources : [manuel MyPiazzetta](https://www.hwam.dk/pub/media/hwam/manuals/Piazzetta/MyPiazzetta-permium-infinity.pdf)
(§ 5.3) et [notice d'installation du kit Wi-Fi](https://www.cheminees-seguin.com/wp-content/uploads/2025/03/Notice-dinstallation-KIT-WIFI-MYPIAZZETTA.pdf) (WPS).

## Langues

Français, English, Italiano, Español, Deutsch, Português. L'appli suit la langue du téléphone ; sur Android 13+,
on peut aussi la choisir pour Braisio seule (Paramètres → Applications → Braisio → Langue).
Traductions à relire ou nouvelles langues : voir [CONTRIBUTING.md](CONTRIBUTING.md).

## Vie privée

Braisio ne collecte **aucune** donnée. Identifiants, historique et réglages restent sur le téléphone ; l'appli
ne parle qu'au serveur du fabricant, comme l'appli officielle. Détails : [PRIVACY.md](PRIVACY.md).

## Soutenir le projet

Braisio est gratuite et le restera, sans publicité ni fonction payante. Si elle te rend service, tu peux
[faire un don via GitHub Sponsors](https://github.com/sponsors/angeldustneo287), ponctuel ou mensuel (compte GitHub nécessaire).
Signaler un problème, relire une traduction ou envoyer le rapport technique de ton poêle aide tout autant.

## Licence

[GPL-3.0](LICENSE). Fourni sans aucune garantie. Respecte toujours la notice de ton poêle.

La liste des serveurs des autres marques (`data/Brands.kt`) vient du projet
[home_assistant_micronova_agua_iot](https://github.com/vincentwolsink/home_assistant_micronova_agua_iot)
de Vincent Wolsink, sous licence [Apache-2.0](LICENSES/Apache-2.0.txt), convertie en Kotlin.

---

## English

Braisio is a free, unofficial Android app for connected pellet stoves. It supports Piazzetta stoves
through the MyPiazzetta cloud (Agua IOT by Micronova) and Cadel stoves (Easy Connect Plus, confirmed on a Perla3 7), over the
Internet or over Bluetooth near the stove (Android 12+). 34 other Agua IOT apps can be tried, reading only. It reads each stove's register map from the cloud, so other
models from the same platform should work; please send a technical report (app menu → *Tests and report*) in a
GitHub issue to help add yours. No data is collected: credentials and history stay on the phone. Available in
English, French, Italian, Spanish, German and Portuguese; corrections and new languages are welcome.

**Install:** on your Android phone (8.0+), open the
[latest release](https://github.com/angeldustneo287/braisio/releases/latest), download `Braisio-x.y.z.apk`
from *Assets*, open it and allow installation from your browser, then log in with your MyPiazzetta account.
Updates install the same way and keep your settings. Building from source: see [CONTRIBUTING.md](CONTRIBUTING.md#compiler).

**Support:** Braisio is free and will stay free, with no ads or paid features. If you find it useful, you can
[sponsor it on GitHub](https://github.com/sponsors/angeldustneo287), once or monthly (GitHub account required). Bug reports, translation fixes and
technical reports help just as much.

**First setup:** the account and the stove are set up once in the official MyPiazzetta app: create the account,
enter the 6-digit code from the email, add the stove (serial number or QR code), connect the phone to the stove's module (name starting with T009_),
either over Bluetooth in the phone's Bluetooth settings or to the module's T009_ Wi-Fi network (allow nearby devices
and location), then pick your home Wi-Fi in the app (BLE, WI-FI and SERVER lights steady = done; try 2.4 GHz if your
router has two networks; WPS also works). Then log in to Braisio with the same credentials. The app
shows this guide too ("No account yet?" on the login screen). Licensed under GPL-3.0, without any warranty.
