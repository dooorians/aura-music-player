# La page Favoris — conception courte

## Intention

Dans la bibliothèque, la tuile « Favoris » ouvre aujourd'hui directement la playlist des morceaux favoris. Elle ouvre désormais une
vraie page Favoris, qui réunit les albums favoris et les morceaux favoris, et qui permet de tout lancer d'un geste.

## La page Favoris (nouvelle route `favorites`)

De haut en bas, dans le style des pages album et artiste :
1. **Le titre** « Favoris », avec en sous-titre le nombre d'albums et de morceaux.
2. **Lecture et Aléatoire.** C'est la barre de boutons des pages album et artiste (`ActionBar`), sans sélecteur En ligne / Local.
   - Elle joue **tout** : les morceaux des albums favoris, puis les morceaux favoris, sans doublons (choix de Dorian).
   - Aléatoire joue le même ensemble mélangé.
3. **Albums.** Le titre de section « Albums » avec sa flèche ouvre la page de tous les albums favoris. Dessous, une rangée de pochettes
   qu'on fait défiler de côté, la même que sur les pages artiste. Toucher une pochette ouvre l'album.
4. **Morceaux favoris.** En bas, une ligne avec l'éventail des pochettes, le nombre de morceaux et une flèche. Elle ouvre la playlist
   Favoris actuelle.

Une section vide n'apparaît pas. Sans aucun favori, la page montre seulement son titre et un court message.

## La page « tous les albums favoris » (`album_list/favorites`, existante)

Elle gagne les mêmes boutons Lecture et Aléatoire, qui jouent les morceaux de tous ses albums.

## Approches

- **Choisie :** une nouvelle page, construite avec les pièces existantes (barre de boutons, rangée d'albums, page des albums
  favoris, playlist Favoris).
- **Écartée :** transformer la playlist Favoris en page mixte. Elle sert ailleurs (Home, menus), et elle mélangerait deux choses.

## Choix faits par Claude, à vérifier

- L'ordre de « Lecture » : les albums favoris dans l'ordre de la page des albums favoris, chacun dans l'ordre de ses pistes, puis les
  morceaux favoris dans l'ordre de la playlist.
- Les albums favoris en ligne dont les morceaux ne sont pas encore connus de Wisp ne sont pas récupérés pour la lecture : on joue ce
  que Wisp a déjà.
- L'animation d'ouverture depuis la tuile reste celle d'aujourd'hui.
