# OpenStove

Application Android libre pour piloter un poêle à granulés connecté, en remplacement de l'appli officielle.
*Free Android app to control connected pellet stoves — see [English](#english) below.*

> **Projet non officiel.** OpenStove n'est ni développé, ni approuvé, ni soutenu par Piazzetta, Micronova
> ou un autre fabricant. Les marques citées appartiennent à leurs propriétaires et indiquent seulement la
> compatibilité. Le fabricant peut modifier ou bloquer son service à tout moment.

## Installer

1. Sur ton téléphone Android (8.0 ou plus récent), ouvre la page
   **[Releases](https://github.com/angeldustneo287/openstove/releases/latest)** et télécharge
   `OpenStove-x.y.z.apk` (dans « Assets »).
2. Ouvre le fichier téléchargé. Android demande d'autoriser l'installation depuis ton navigateur
   (ou ton gestionnaire de fichiers) : accepte, puis touche **Installer**.
3. Connecte-toi avec ton compte **MyPiazzetta**. Pas encore de compte ? Voir [Premier démarrage](#premier-démarrage--compte-et-poêle).

Pour mettre à jour, télécharge et installe le nouvel APK de la même façon : tes réglages sont conservés.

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

## Premier démarrage : compte et poêle

OpenStove utilise le compte de l'appli officielle **MyPiazzetta**. Créer le compte et ajouter le poêle se fait
**une seule fois**, dans MyPiazzetta (le fabricant l'explique mal, d'où ce guide, aussi disponible dans l'appli :
« Pas encore de compte ? » sur l'écran de connexion).

**Avant de commencer**
- Mets-toi à côté du poêle, branché et sous tension. Aucun bouton à presser sur le poêle.
- Active le Bluetooth et la localisation du téléphone, et accepte les autorisations demandées par MyPiazzetta
  (appareils à proximité, localisation) : Android en a besoin pour trouver le poêle.
- Prépare le nom et le mot de passe de ton Wi-Fi et le numéro de série du poêle (étiquette du poêle ou du module Wi-Fi).

**Dans MyPiazzetta** ([Play Store](https://play.google.com/store/apps/details?id=it.piazzetta.mypiazzetta))
1. Crée ton compte (e-mail et mot de passe) et accepte les conditions.
2. Saisis le code à 6 chiffres reçu par e-mail (regarde aussi dans les spams).
3. Ajoute ton poêle : numéro de série, ou QR code de l'étiquette du module.
4. Bluetooth : l'appli se connecte au module du poêle (nom commençant par T009). Reste près du poêle.
5. Wi-Fi : choisis le réseau de ta maison et tape son mot de passe ; le module l'utilise pour aller sur Internet.
6. Quand le poêle apparaît dans MyPiazzetta, connecte-toi à OpenStove avec le même e-mail et mot de passe.

**Bon à savoir**
- « Navel » est simplement le nom du module Wi-Fi/Bluetooth du poêle. Le poêle crée aussi son propre réseau Wi-Fi
  (T009…) : inutile de s'y connecter, c'est une solution de secours pour la configuration.
- Si le Wi-Fi ne passe pas : vérifie le mot de passe, la portée, et choisis le réseau 2,4 GHz si ta box en a deux.
- Toujours bloqué : « Supprimer poêle » dans MyPiazzetta, vide le cache de l'appli et recommence. En dernier recours,
  réinitialise le module (bouton RESET 5 s, puis coupe son alimentation 30 s).

## Langues

Français, English, Italiano, Español, Deutsch, Português. L'appli suit la langue du téléphone ; sur Android 13+,
on peut aussi la choisir pour OpenStove seule (Paramètres → Applications → OpenStove → Langue).
Traductions à relire ou nouvelles langues : voir [CONTRIBUTING.md](CONTRIBUTING.md).

## Vie privée

OpenStove ne collecte **aucune** donnée. Identifiants, historique et réglages restent sur le téléphone ; l'appli
ne parle qu'au serveur du fabricant, comme l'appli officielle. Détails : [PRIVACY.md](PRIVACY.md).

## Licence

[GPL-3.0](LICENSE). Fourni sans aucune garantie. Respecte toujours la notice de ton poêle.

---

## English

OpenStove is a free, unofficial Android app for connected pellet stoves. It currently supports Piazzetta stoves
through the MyPiazzetta cloud (Agua IOT by Micronova). It reads each stove's register map from the cloud, so other
models from the same platform should work; please send a technical report (app menu → *Technical report*) in a
GitHub issue to help add yours. No data is collected: credentials and history stay on the phone. Available in
English, French, Italian, Spanish, German and Portuguese; corrections and new languages are welcome.

**Install:** on your Android phone (8.0+), open the
[latest release](https://github.com/angeldustneo287/openstove/releases/latest), download `OpenStove-x.y.z.apk`
from *Assets*, open it and allow installation from your browser, then log in with your MyPiazzetta account.
Updates install the same way and keep your settings. Building from source: see [CONTRIBUTING.md](CONTRIBUTING.md#compiler).

**First setup:** the account and the stove are set up once in the official MyPiazzetta app: create the account,
enter the 6-digit code from the email, add the stove (serial number or QR code), let the app connect to the stove
over Bluetooth (module name starting with T009, stay close, allow nearby devices and location), then give it your
home Wi-Fi (2.4 GHz if your router has two networks). Then log in to OpenStove with the same credentials. The app
shows this guide too ("No account yet?" on the login screen). Licensed under GPL-3.0, without any warranty.
