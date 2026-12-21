# FIRE BATTLE

Prototype Android de jeu mobile en réalité augmentée, prévu pour **2 joueurs maximum**.

## Vision du jeu
- Mode paysage sur Android.
- Expérience AR avec caméra et éléments holographiques entièrement virtuels.
- Partie locale prévue via le point d'accès Wi-Fi d'un téléphone hôte, sans Internet.
- Deux joueurs maximum : un hôte et un invité.
- Défi de collecte d'orbes et classement par points.

## État actuel
- Structure Android native en Kotlin.
- Menu principal, écran de création de salle et saisie d'un code à 4 chiffres.
- Manche solo de 2 minutes avec collecte d'orbes, score, fin de manche et possibilité de rejouer.
- Compilation APK debug automatisée avec GitHub Actions.

## À développer
- Intégration de la caméra et d'une vraie couche AR, sur les appareils compatibles.
- Découverte et connexion réseau locale entre deux appareils.
- Synchronisation des scores et de l'état de la partie.
- Gestion de reconnexion, déconnexion et fin de manche.
- Tests sur deux téléphones Android réels.

## Réseau et performances
Le plafond de deux joueurs réduit la quantité de données à synchroniser par rapport à quatre joueurs. Cela ne garantit toutefois pas l'absence de latence : les performances dépendront du Wi-Fi local, des téléphones et de la fréquence de synchronisation. Le jeu devra être mesuré sur deux appareils.

## Sécurité
Les interactions sont virtuelles et abstraites : orbes et marqueurs holographiques. Aucun objet réel ni accessoire n'est nécessaire. Pour les essais AR, rester dans un espace dégagé, marcher calmement et garder l'attention sur l'environnement.

## Build
Le workflow GitHub Actions compile l'APK debug et le publie comme artefact de workflow.
