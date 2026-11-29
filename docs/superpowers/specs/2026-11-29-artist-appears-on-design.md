# « Apparaît sur » sur la page artiste — conception

## Intention

Sur la page d'un artiste, une section « Apparaît sur », comme sur Apple Music : les albums d'**autres** artistes où il est présent.
On y découvre ses collaborations et les bandes originales où il a un morceau, aujourd'hui invisibles. Les featurings sont dans le
classement des morceaux, mais l'album d'où ils viennent n'est montré nulle part.

## Ce qu'elle contient

- **Oui :** les albums, EP et singles d'un autre artiste principal où il est crédité sur au moins un titre (featuring, duo, invité).
- **Oui :** les bandes originales (film, série, jeu), même sans artiste principal.
- **Non :** les compilations commerciales (« NRJ Hits », best-of, ambiances, « Various Artists » qui ne sont pas une bande originale).
- **Non :** ce que la page écarte déjà (hommages, karaokés, reprises, instrumentaux, parodies, berceuses).
- **Non :** ses propres sorties, déjà dans « Albums » et « Singles & EP ».

Anti-objectif : une section pleine de compilations sans intérêt. Mieux vaut une section courte ou absente qu'une section bruitée.

## Approches envisagées

- **A. MusicBrainz seul.** Le tri est fiable, mais c'est lent (une requête par seconde), il n'y a rien pour un artiste absent de
  MusicBrainz, et chaque album doit être retrouvé sur YouTube Music pour pouvoir l'ouvrir.
- **B. YouTube Music seul.** C'est rapide et chaque album s'ouvre directement, mais YouTube Music ne distingue pas une bande originale
  d'une compilation : il faudrait deviner d'après les titres.
- **C. Choisie.** YouTube Music d'abord, MusicBrainz ensuite pour trier et compléter, comme la page le fait déjà pour ses propres
  albums : elle montre ce qu'elle trouve, puis le vérifie avec les catalogues.

## Ce qui a été décidé

### En ligne

1. **Candidats YouTube Music.** La recherche d'albums faite par la page (`YtmClient.artistAlbums` → `searchAlbums(name)`) rend déjà
   des albums d'autres artistes, qu'elle jette aujourd'hui. On les garde comme candidats, sans les filtres déjà appliqués (titres
   de compilation, hommages…). La recherche de titres ne donne pas l'album d'un morceau, donc ne sert pas ici.
2. **Vérification.** On ouvre chaque candidat (`client.album(id)`, en cache) et on le garde si au moins un titre crédite l'artiste
   (`ArtistNames.anyCompatible`), avec un album principal d'un autre artiste.
3. **Tri par MusicBrainz (arrière-plan).** Si l'artiste est connu de MusicBrainz, on lit les sorties où il apparaît sur un titre
   (`release?track_artist=<mbid>&inc=release-groups+artist-credits`, deux pages de 100 au plus, avec le rythme d'une requête par
   seconde déjà imposé par le client).
   - On garde les groupes de sortie de type principal Album, EP ou Single dont l'artiste principal est quelqu'un d'autre.
   - On garde ceux de type secondaire « Soundtrack ».
   - On retire ceux de type secondaire « Compilation » qui ne sont pas aussi « Soundtrack », ainsi que les « DJ-mix ».
   - Un candidat YouTube Music que MusicBrainz classe comme compilation commerciale est retiré.
4. **Complément.** Une sortie MusicBrainz retenue mais absente des candidats est cherchée sur YouTube Music (`searchAlbums("titre
   artiste")`) et ajoutée si le titre et l'artiste normalisés correspondent. Sans correspondance, elle n'est pas montrée : on ne
   pourrait pas l'ouvrir.
5. **Sans MusicBrainz** (artiste inconnu, réseau en échec) : on garde les candidats vérifiés en 2. Une bande originale y est
   reconnue par son titre (« Soundtrack », « OST », « Original Score », « Bande originale », « from the Motion Picture », « from the
   Series », « from the Game »). Les autres albums « Various Artists » sont retirés.

### Local

Les albums de ta bibliothèque dont l'artiste principal est un autre et dont au moins un titre crédite l'artiste (mêmes règles de
crédit). Le tri est le même que pour la version en ligne : MusicBrainz quand il répond, sinon le repli par le titre. Toucher un
album ouvre l'album local.

### Sur la page

- **Place :** après « Singles & EP », avant « Artistes similaires » (l'ordre d'Apple Music).
- **Présentation :** la rangée d'albums de la page (`ArtistAlbumCard`), avec en sous-titre l'artiste principal de l'album, pas
  l'année. Le titre « Apparaît sur » ouvre la liste complète, comme celui des albums (`ReleasesTitle`).
- **Ordre :** du plus récent au plus ancien, ceux sans année à la fin.
- **Vide :** la section n'apparaît pas.
- **Chargement :** pas de squelette. La section arrive quand elle a ses albums, avec l'animation d'arrivée de la page.
- **Mémoire :** le résultat est gardé avec le reste de la page de l'artiste (le cache des pages en ligne), donc rouvrir l'artiste
  ne refait pas les requêtes.

## Contraintes

- Rien ne doit retarder l'affichage du reste de la page : tout se fait en arrière-plan, après les sections existantes.
- On respecte la limite de MusicBrainz (une requête par seconde) et on plafonne le nombre d'albums ouverts sur YouTube Music
  (20 candidats au plus).
- Les visuels existants ne changent pas.

## Laissé à celui qui code

- Le découpage exact entre `OnlineArtistPage`, `ArtistDiscographies` et le client MusicBrainz.
- Le nom des champs ajoutés aux états (`YtmArtistState`, `ArtistUiState`).
- La liste exacte des mots de bande originale du repli, à partir de celle ci-dessus.

## Choix faits par Claude, à vérifier

- La place dans la page et le sous-titre (artiste principal plutôt qu'année).
- Les singles d'autres artistes sont inclus (un featuring sort souvent en single).
- Une sortie que MusicBrainz trouve mais que YouTube Music ne connaît pas n'est pas montrée.
- 20 candidats au plus ouverts sur YouTube Music.
