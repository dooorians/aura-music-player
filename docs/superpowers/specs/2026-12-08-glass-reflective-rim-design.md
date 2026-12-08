# Le verre de Wisp : contour qui reflète et lumière qui suit l'inclinaison — conception courte

## Intention

Rapprocher le verre de Wisp du Liquid Glass d'Apple sur ses deux traits les plus reconnaissables :
1. **Le contour reflète** : le bord du verre prend les couleurs de ce qui est derrière (au-dessus d'une pochette rouge, il s'allume en
   rouge à cet endroit), au lieu du liseré blanc fixe d'aujourd'hui.
2. **La lumière suit l'inclinaison** : le reflet glisse le long du contour quand on incline le téléphone.

Choix de Dorian : **partout, en pleine résolution** (option A).

## Ce qui existe

- Le shader du verre (`WispGlassShader`, `WispGlass.kt`) a déjà le reflet directionnel coloré (`highlightAlpha`, couleurs prises au
  contenu derrière par `glassVibrant`) et le fin liseré (`rimAlpha`), avec un angle de lumière (`nativeCasdfHighlightCoverage`, angle 0
  aujourd'hui). Ils sont **éteints** (`highlightAlpha = 0`, `rimAlpha = 0`), parce que le verre est calculé à 40 % de la résolution
  (`WISP_GLASS_SCALE = 0.4`) et qu'un trait fin y devenait flou. À la place, `pillEdge` dessine un liseré blanc net.
- Les menus en verre (`GlassRenderer`) ont déjà ce reflet allumé (`highlightAlpha = 1`, `rimAlpha` 1 en sombre, 0,55 en clair) : ils
  sont la référence.
- Le mini lecteur et la barre de recherche sont déjà en pleine résolution ; les autres surfaces `wispGlass` sont à 40 %.

## Ce qui change

1. **Toutes les surfaces `wispGlass` / `wispGlassButton` en pleine résolution** (`resolutionScale` 1.0 par défaut).
2. **Le reflet du shader allumé** sur ces surfaces, aux réglages des menus, à la place du liseré blanc `pillEdge` (qui reste pour les
   surfaces « plates », sans contenu derrière à refléter, et pour la capsule des onglets).
3. **La lumière suit l'inclinaison** : un angle de lumière commun à toute l'appli, lu au capteur de gravité, donne l'angle du reflet
   (menus compris).
   - Au repos à plat, ou sans capteur : la lumière vient d'en haut, comme aujourd'hui.
   - Le capteur n'écoute que quand l'appli est au premier plan ; il est coupé en économie d'énergie et quand les animations sont
     désactivées dans Android.
   - Le mouvement est filtré (pas de tremblement) et limité (environ ±35° de part et d'autre du haut).

## Approches

- **Choisie : A, partout en pleine résolution.** Contour vraiment coloré par ce qui est derrière, dans toute l'appli ; coût GPU plus élevé
  pour les petites surfaces aujourd'hui à 40 %.
- Écartée : B, seulement le mini lecteur et la barre (deux styles de verre côte à côte).
- Écartée : C, liseré coloré par des couleurs moyennes (ne reflète pas le détail, moins « vrai verre »).

## Contraintes

- Fluidité : mesurée avant/après (ouverture et retour d'album, défilement de l'Accueil). Si une surface devient trop chère, son intérieur
  peut repasser à une résolution plus basse, le contour restant net.
- Les changements d'angle ne doivent pas refaire l'effet de verre à chaque petite variation : angle arrondi, rythme limité.
- Économie d'énergie : comme aujourd'hui, le verre est remplacé par une surface simple ; pas de capteur.

## Choix faits par Claude, à vérifier

- L'intensité du reflet : celle des menus (déjà validée à l'œil dans l'appli).
- L'amplitude de l'inclinaison : environ ±35°, et le reflet opposé (en bas) suit aussi, comme le fait déjà le shader.
- `Frosted` (les petits boutons sur les pochettes en plein écran) et `liquidGlass` (ancien verre, presque plus utilisé) ne sont pas
  concernés dans un premier temps : ils n'ont pas ce shader.
