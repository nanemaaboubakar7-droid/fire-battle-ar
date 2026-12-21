# FIRE BATTLE

Jeu Android multijoueur en réalité augmentée, conçu pour des parties locales jusqu'à 4 joueurs.

## Vision
- Vue à la première personne en mode paysage.
- Caméra AR affichant l'environnement réel et des éléments virtuels.
- Partie locale via le point d'accès Wi-Fi d'un téléphone hôte, sans Internet.
- Mode LAST SURVIVOR : le dernier joueur encore en jeu gagne.
- Interface mobile inspirée des références visuelles fournies.

## Architecture prévue
- Android natif : Kotlin et Jetpack Compose.
- AR : ARCore (sur les appareils compatibles).
- Réseau local : découverte des parties et synchronisation des états de jeu.
- Communication : UDP pour les mises à jour rapides, avec mécanisme fiable séparé pour les événements importants.

## Sécurité et limites
FIRE BATTLE est un jeu vidéo avec effets et interactions entièrement virtuels. Aucun accessoire ou objet réel n'est nécessaire. Les tests doivent se faire dans un espace dégagé, en marchant calmement et sans courir.

## État du projet
Dépôt initialisé. La structure Android et la compilation automatisée seront ajoutées dans les prochaines étapes.
