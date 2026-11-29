# Les feats sous le titre — conception

## Intention

Quand un morceau est un feat, Wisp doit le dire et nommer l'artiste invité, aujourd'hui ce n'est jamais le cas.
- C'est demandé pour la liste Morceaux, les pages artistes et les pages album.
- Le feat s'affiche **sous le titre**, dans la ligne grise (choix de Dorian), pas dans le titre.

## Pourquoi il manque

YouTube Music, à travers la bibliothèque qui le lit (NewPipe), donne un seul artiste par morceau, celui de la chaîne (« Angèle - Topic »), dans ses recherches comme dans ses pages d'album. Le titre ne contient souvent pas de « (feat. X) ».

Les morceaux téléchargés gardent ce même artiste : le catalogue de Wisp porte leur titre et leur artiste, sans tags dans les fichiers.

Seule la page d'un morceau nomme tous ses artistes, dans sa description « Titre · Angèle · Dua Lipa ». `YtmClient.details(videoId).artists` la lit déjà.

## Approches envisagées

- **A. Choisie.** Lire la page de chaque morceau une seule fois et garder la liste de ses artistes.
- **B.** Lire l'interface interne de YouTube Music (une requête par album). Fragile, gros à faire, et il faudrait A pour la bibliothèque quand même.
- **C.** Ne se servir que du titre et du champ artiste. Ça ne règle rien pour YouTube Music.

## Ce qui a été décidé

### Les crédits d'un morceau

- Seuls les morceaux YouTube Music (id `ytm:<videoId>`) ont besoin d'une lecture. Leurs crédits sont `details(videoId).artists`.
- Les autres sources gardent ce qu'elles ont :
  - un fichier local : son tag artiste et le « feat. » de son titre ;
  - JioSaavn : son champ artiste.
- Ils sont gardés dans la table de cache existante (`remote_cache`), clé `credits:<videoId>`, valeur les noms séparés par un saut de ligne. Il n'y a pas de nouvelle table, donc **pas de migration de la base** (les données de Dorian ne sont pas touchées), et pas d'expiration : les crédits d'un morceau ne changent pas.
- Un échec réseau ne garde rien, et le morceau sera relu plus tard. Une page lue sans artistes garde une liste vide, pour ne pas relire.

### Quand ils sont lus

- **Morceaux affichés :** quand une ligne s'affiche sans crédits connus, le morceau est mis en file. Le feat apparaît dès qu'il est lu, sans que la ligne bouge, puisque la ligne grise est déjà là.
- **Bibliothèque :** en arrière-plan, pendant que l'app est ouverte, les morceaux YouTube Music de la bibliothèque sont lus un à la fois, avec une pause entre deux. Les morceaux affichés passent toujours avant.
- **Plafond :** une seule lecture à la fois pour toute l'app. Le lecteur et les pages ne doivent jamais attendre derrière.

### La ligne sous le titre

Une seule règle, pour les trois écrans. Les « autres » sont les crédits du morceau moins l'artiste dont on parle (celui de la page, ou de l'album) :

- **Liste Morceaux** : l'artiste principal, puis les autres. Par exemple « Angèle feat. Dua Lipa ».
- **Page album** : `feat. Dua Lipa`, comme aujourd'hui, mais alimenté par les crédits lus. Rien quand le morceau est du seul artiste de l'album.
- **Page artiste**, les morceaux du classement : la ligne actuelle (album, année) reste, précédée des autres. Sur la page d'Angèle : « feat. Dua Lipa · Nonante-Cinq ». Sur la page de Dua Lipa, pour un morceau d'Angèle : « Angèle · Nonante-Cinq ».
- **Titres avec « (feat. X) » :** le « (feat. X) » est retiré du titre et dit dans la ligne, sur les trois écrans (la page album le fait déjà).
- **Lecteur plein écran et mini lecteur** (ajouté par Dorian) : le sous-titre est celui de la liste Morceaux, « Angèle feat. Dua Lipa », et le titre perd son « (feat. X) ».
- **Menu de l'artiste dans le lecteur** (ajouté par Dorian) : quand le morceau a plusieurs artistes, le menu propose une ligne « Voir l'artiste » par artiste, l'artiste principal d'abord. L'artiste principal s'ouvre comme aujourd'hui ; un artiste invité s'ouvre par son nom (`YtmArtistPattern.route(name)`, la page qui a le sélecteur En ligne / Local).
- **Noms :** les crédits sont comparés nom pour nom (la même règle que « Apparaît sur »), pour que « Ariana » ne retire pas « Ariana Grande ».

## Non-objectifs

- La file d'attente, la recherche, la notification et le widget ne changent pas pour l'instant.
- On ne réécrit pas l'artiste stocké d'un morceau : les crédits ne servent qu'à l'affichage.

## Contraintes

- Pas de migration de base.
- Rien sur le fil principal : la lecture des pages et le calcul des lignes se font en arrière-plan.
- Les lignes ne changent pas de hauteur quand un feat arrive.

## Laissé à celui qui code

- Le nom des classes (le magasin de crédits, la file).
- La durée exacte de la pause entre deux lectures en arrière-plan (de l'ordre de 2 s).

## Choix faits par Claude, à vérifier

- Le « (feat. X) » est retiré du titre partout, et pas seulement sur la page album.
- La forme sur la page artiste : « feat. X · Album » quand c'est son morceau, « Artiste principal · Album » quand il y est invité.
- La bibliothèque est complétée en arrière-plan, petit à petit, pendant que l'app est ouverte.
- La file, la recherche et la notification sont laissées pour plus tard.
