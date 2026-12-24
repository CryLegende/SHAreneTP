<div align="center">

<img src="assets/logo.png" alt="SkyHand" width="140">

# SHAreneTP

*Téléporte un joueur à un point de l'arène, loin des joueurs qui s'y trouvent, parmi une liste de points.*

<img src="https://img.shields.io/badge/Paper-26.4-f2a900?style=for-the-badge" alt="Paper 26.4"> <img src="https://img.shields.io/badge/Java-25-e76f00?style=for-the-badge" alt="Java 25"> <img src="https://img.shields.io/badge/SkyHand-Opale-3aa655?style=for-the-badge" alt="SkyHand Opale">

</div>

---

## Présentation

Téléporte un joueur à un point de l'arène, loin des joueurs qui s'y trouvent, parmi une liste de points.

Utilisé sur : **Opale**.

## Dépendances

- Optionnelle : `SHWorlds` (chargé avant lui pour que les mondes de l'arène existent)

## Commandes

Racine d'administration `/sharenetp` (console comprise sauf `add`). Sans argument, elle rappelle les sous-commandes que l'on a le droit d'utiliser.

| Commande | Alias | Description | Permission |
|---|---|---|---|
| `/sharenetp tp <joueur>` | `/shatp <joueur>` | Téléporte le joueur (pseudo entier) à un point de l'arène, au hasard parmi les plus loin des combattants. Le PNJ de l'arène lance `shatp <joueur>` en console. | `sharenetp.admin.tp` |
| `/sharenetp add` | `/shatpadd` | Ajoute la position du joueur aux points de l'arène. | `sharenetp.admin.add` |
| `/sharenetp list` | — | Liste les points numérotés. | `sharenetp.admin.list` |
| `/sharenetp remove <numéro>` | — | Retire un point ; les numéros suivants reculent d'un cran. | `sharenetp.admin.remove` |
| `/sharenetp reload` | — | Recharge `config.yml` et `messages.yml`. Un fichier illisible ne change rien : le message donne le fichier et l'erreur. | `sharenetp.admin.reload` |

## Permissions

| Permission | Description | Par défaut |
|---|---|---|
| `sharenetp.admin` | Toute l'administration (parent des cinq permissions suivantes). | `op` |
| `sharenetp.admin.tp` | `/sharenetp tp` et `/shatp`. | `op` |
| `sharenetp.admin.add` | `/sharenetp add` et `/shatpadd`. | `op` |
| `sharenetp.admin.list` | `/sharenetp list`. | `op` |
| `sharenetp.admin.remove` | `/sharenetp remove`. | `op` |
| `sharenetp.admin.reload` | `/sharenetp reload`. | `op` |

## Points d'arène

Chaque point garde son monde par son nom (`world`, `x`, `y`, `z`, `yaw`, `pitch`) et le monde est cherché au moment de la téléportation : un monde pas encore chargé au démarrage (SHWorlds ou un autre) ne fait perdre aucun point, et un point dont le monde est absent est simplement laissé de côté. Un point bouché depuis par un bloc est laissé pour un autre, et la console dit lequel déplacer. Le morceau de monde du point est chargé hors du fil du jeu avant le départ. `add` et `remove` relisent `config.yml` avant d'y écrire : une option changée à la main reste. Les points des premières versions (`==: org.bukkit.Location`) sont convertis à la première lecture.

## Configuration

Fichiers par défaut, avec des valeurs d'exemple. Cliquez sur un fichier pour l'ouvrir :

<pre>
plugins/SHAreneTP/
├── <a href="src/main/resources/config.yml">config.yml</a>     son de téléportation et points de l'arène (données)
└── <a href="src/main/resources/messages.yml">messages.yml</a>   messages du plugin
</pre>

## Compilation

Java 25 et Maven :

```bash
mvn clean package
```

Le pom parent et les classes communes viennent de [SHSocle](https://github.com/CryLegende/SHSocle) : `mvn install` dans son dossier avant la première compilation.

Le jar est généré dans `target/`.

---

<div align="center">

<sub>Développé par <b>Cry_Legende</b> pour le serveur <b>SkyHand</b> · Tous droits réservés</sub>

</div>
