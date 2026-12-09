# Politique de confidentialité — OpenStove

*Dernière mise à jour : décembre 2026*

OpenStove ne collecte, ne stocke sur un serveur, ne vend et ne partage **aucune donnée personnelle**.
Il n'y a ni compte OpenStove, ni publicité, ni statistiques d'utilisation, ni traceur.

## Ce qui reste sur ton téléphone

- L'e-mail et le mot de passe du compte du fabricant (ex. MyPiazzetta), dans le stockage privé de l'appli,
  pour pouvoir se reconnecter seule (le service ne fournit pas de jeton de longue durée).
- L'historique des relevés du poêle (90 jours), les réglages de l'appli, les remplissages de granulés.

La sauvegarde Android est désactivée pour ces données. Tout est effacé en désinstallant l'appli.

## Ce qui est envoyé, et à qui

L'appli communique **uniquement** avec le serveur du fabricant du poêle (pour Piazzetta :
`piazzetta-iot.app2cloud.it`), exactement comme l'application officielle : identifiants pour se connecter,
lectures et commandes du poêle. Ce traitement relève de la politique de confidentialité du fabricant.

## Rapport technique

Le menu « Rapport technique » prépare un texte avec la carte des registres et leurs valeurs (températures,
états, compteurs), **sans** e-mail, nom du poêle, numéro de série, adresse MAC ni position. Il n'est jamais
envoyé automatiquement : tu choisis de le partager (par exemple dans un ticket GitHub public).

## Permissions

- Internet : joindre le serveur du fabricant.
- Notifications : alertes (alarme, granulés, entretien, poêle injoignable).
- Alarmes exactes et démarrage du téléphone : minuteur et mode absent à l'heure prévue.

## Contact

Ouvre un ticket sur le dépôt du projet.
