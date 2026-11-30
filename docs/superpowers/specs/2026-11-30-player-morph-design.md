# Le mini lecteur qui devient le lecteur — conception

## Intention

L'ouverture et la fermeture du lecteur plein écran doivent suivre la maquette de Dorian (`wisp-lecteur-ouverture-fermeture.mp4`).
- **Ce qui compte :** le mouvement. Le design de la maquette n'est pas à reproduire 1:1.
- **L'idée :** le mini lecteur *est* le lecteur, il se transforme. Il n'y a plus de carte qui arrive d'ailleurs pendant que le mini lecteur s'efface.

## Ce que fait Wisp aujourd'hui (filmé sur l'iKKO, 2026-11-30)

- **Ouverture :**
  - Le mini lecteur s'efface.
  - Un bloc gris uni apparaît en bas et reste figé environ 65 ms, le temps que le lecteur se dessine.
  - Le lecteur entier glisse ensuite vers le haut, pochette comprise, sur toute la largeur : environ 200 ms pour l'essentiel, puis environ 250 ms de traîne.
  - L'accueil derrière s'assombrit.
- **Fermeture :**
  - Le lecteur glisse vers le bas jusqu'à sortir de l'écran, en environ 190 ms.
  - Le bas de l'écran reste vide environ 80 ms.
  - Puis le mini lecteur réapparaît en fondu, en environ 70 ms.
- **Code :**
  - Un seul nombre pilote tout : `SheetCard.edge`, le bord haut de la carte, en fraction de l'écran.
  - Le lecteur est dans son propre calque (`NowPlayingScreen`, `graphicsLayer` : `translationY = edge × hauteur`, coins `cornerAt`).
  - Le mini lecteur (`GlassPlayerPill` / `FloatingPlayerPill`) est un élément à part.

## Ce que montre la maquette (mesuré image par image, 60 images/s, écran de 720 × 826 px)

**Ouverture, environ 300 ms en tout, identique les deux fois :**
1. **Couleur (2 images, environ 33 ms) :** le verre du mini lecteur se remplit de la couleur de la pochette, sans bouger.
2. **Croissance (16 images, environ 270 ms) :**
   - Le bas du cadre reste à la place du mini lecteur, et le haut monte jusqu'en haut de l'écran.
   - Vitesse du haut : environ 70 px par image pendant 4 images, puis 62, 54, 46, 40, 30, 26, 20, 14, 12, 10, 7 et 1. C'est un démarrage à pleine vitesse suivi d'un freinage régulier, sans rebond, proche d'un *easeOutQuad*.
   - Les marges latérales passent de 20 à 0 px sur toute la durée. Les coins restent arrondis jusqu'à la fin.
3. **Contenu :**
   - Le titre et l'artiste restent sur le cadre, en bas à gauche, pendant qu'il grandit.
   - Lecture et suivant restent en bas à droite, puis deviennent la rangée de commandes.
   - La barre de progression, aléatoire, répéter et la poignée apparaissent dans le dernier tiers.
4. **L'accueil reste visible derrière,** sans assombrissement.

**Fermeture rapide (Retour ou tap), environ 170 ms puis l'atterrissage :**
1. **Descente :** le haut descend de 12, 42, 58, 70, 80, 82, 78, 70, 60 et 56 px par image. Il accélère, puis ralentit sans s'arrêter.
2. **Atterrissage :**
   - Le cadre arrive avec de l'élan. Son bas dépasse d'environ 45 px sous la place du mini lecteur, soit environ 5 % de l'écran, puis remonte.
   - La largeur fait un petit aller-retour : le cadre devient un peu plus étroit que le mini lecteur, puis reprend sa taille.
3. **Couleur :** posé, le cadre repasse de la couleur de la pochette au verre du mini lecteur en environ 5 images.
4. **Contenu :** les éléments propres au lecteur disparaissent dès le début de la descente.

**Fermeture au doigt :**
- La carte suit le doigt pendant environ 300 ms : elle descend d'environ 10 px par image et se détache un peu des bords (marges de 0 à 6 px).
- Au lâcher, elle finit avec la même chute rebondie.

## Approches envisagées

- **A. Redimensionner le lecteur à chaque image.** Fidèle, mais trop lourd : le lecteur se mettrait en page à chaque image, sur un téléphone où l'ouverture est déjà limitée par le processeur graphique.
- **B. Choisie : un cadre qui se déforme, et quelques éléments qui voyagent.**
  - Le lecteur reste dessiné à sa taille finale, dans son calque. Seule une découpe arrondie, qui va du rectangle du mini lecteur au plein écran, change à chaque image.
  - Le titre, l'artiste et les deux boutons sont dessinés par-dessus et déplacés par translation et mise à l'échelle, sans recalcul de mise en page.
  - Le reste du lecteur apparaît en fondu à la fin.
- **C. Garder la carte actuelle et ajouter seulement le rebond et la couleur.** Simple, mais ce n'est pas la transformation demandée.

## Ce qui a été décidé

### Un seul pilote : la progression de la transformation

- **La progression `p` :** `SheetCard` gagne `p`, de 0 (le rectangle du mini lecteur) à 1 (le plein écran).
- **Le cadre :** le rectangle du cadre se calcule depuis `p` et le rectangle du mini lecteur, mesuré dans la fenêtre (`onGloballyPositioned` du mini lecteur affiché, glass ou floating).
  - haut = mix(haut du mini lecteur, 0, p) ;
  - gauche et droite = mix(marges du mini lecteur, 0, p) ;
  - bas = mix(bas du mini lecteur, bas de l'écran, p) ;
  - rayon = mix(rayon du mini lecteur, rayon des coins de l'écran, p).
- **`edge` :** il reste, calculé depuis le haut du cadre, pour tout ce qui le lit déjà (le mini lecteur caché, les pages, `PageBackHandler`…).

### Le cadre

- **Le lecteur :** il est dessiné entier, à sa place finale, dans son calque, sans translation. La découpe arrondie du calque suit le rectangle du cadre (`shape` + `clip`). Seule la découpe change, donc le contenu du calque n'est pas redessiné.
- **Le fond pendant la transformation :** c'est le fond du lecteur (`PlayerCoverGround`), le même qu'à l'arrivée. Tout le reste du lecteur (pochette, titre, commandes, barre) est à l'opacité 0 jusqu'à p = 0,66, puis monte à 1 entre 0,66 et 1.
- **À la fermeture :** il redescend à 0 entre p = 1 et 0,8.

### Les éléments qui voyagent

- **Titre, artiste, lecture et suivant :** ils sont dessinés par-dessus le cadre. Chacun part de sa place et de sa taille dans le mini lecteur (mesurées) et arrive à sa place et à sa taille dans le lecteur (mesurées), par translation et mise à l'échelle, au rythme de `p`.
- **À l'arrivée :** ils passent la main aux éléments du lecteur, qui viennent d'atteindre l'opacité 1. À la fermeture, c'est l'inverse.
- **La vignette de pochette du mini lecteur** s'efface dans le premier quart.

### La couleur

- **À l'ouverture :** le cadre apparaît exactement sur le mini lecteur, et le fond du lecteur y monte de 0 à 1 en 33 ms, avant toute croissance. Ce moment recouvre l'attente actuelle « le lecteur se dessine » (`OPEN_SETTLE_FRAMES`, `ready`) : on ne voit plus de bloc gris, on voit le mini lecteur prendre la couleur de la pochette.
- **À la fermeture :** posé, le fond redescend de 1 à 0 en environ 80 ms sur le vrai mini lecteur, qui est déjà là dessous. Le bas de l'écran n'est plus jamais vide.

### Les courbes

- **Ouverture :** `p` de 0 à 1 en 270 ms, *easeOutQuad* (`CubicBezier(0.25, 0.46, 0.45, 0.94)`), après les 33 ms de couleur.
- **Fermeture par tap ou Retour :**
  - `p` de 1 à 0 en environ 170 ms, sur une courbe qui accélère puis ralentit sans s'arrêter ;
  - puis un atterrissage en ressort amorti sous-critique, qui emmène le bas jusqu'à environ 5 % de l'écran sous sa place, et la largeur jusqu'à environ 1 % sous celle du mini lecteur, avant de revenir.
  - Les profils mesurés plus haut servent de critère d'acceptation.
- **Au doigt :**
  - Le haut du cadre suit le doigt, et les marges passent de 0 à environ 6 px sur les 20 premiers pour cent du trajet.
  - Au lâcher, l'élan est repris (`releaseVelocity`) : il ferme avec l'atterrissage ou rouvre avec la courbe d'ouverture, selon les seuils actuels.

### Derrière le cadre

- **Plus d'assombrissement** de l'accueil (`SHEET_DIM`) pendant le trajet, comme dans la maquette.
- **La page sous le cadre est dessinée en entier** tant que le cadre est plus étroit que l'écran : on la voit sur les côtés. Aujourd'hui, elle n'est dessinée qu'au-dessus du bord haut. Elle est découpée hors du rectangle du cadre (là où il la cache), pour ne pas dessiner deux fois.

## Contraintes

- **La fluidité d'abord.** À aucune image le lecteur ne se remet en page :
  - le cadre change par la découpe du calque ;
  - les éléments qui voyagent changent par translation et mise à l'échelle.
- **On mesure avant et après :** intervalles des images présentées (`dumpsys SurfaceFlinger --latency`), plusieurs allers-retours A/B, selon la méthode habituelle. La nouvelle version ne doit pas être moins fluide que l'actuelle.
- **Ce qui ne change pas :**
  - les trajets vers une page album ou artiste depuis le lecteur, les paroles et la file d'attente ;
  - l'apparence du lecteur ouvert et celle du mini lecteur au repos.
- **Le mini lecteur glass et le mini lecteur floating** se transforment tous les deux. Ils partent de leur rectangle mesuré.

## Laissé à celui qui code

- Les constantes exactes du ressort d'atterrissage, réglées pour retrouver le profil mesuré (dépassement d'environ 5 %, retour en 3 ou 4 images).
- Le découpage des fichiers. Le calcul du rectangle et des courbes devrait être une fonction pure, testée, à part de `NowPlayingScreen`.
- La façon de mesurer les places des éléments qui voyagent dans le lecteur sans le remettre en page.

## Choix faits par Claude, à vérifier

- L'accueil ne s'assombrit plus pendant le trajet.
- Le reste du lecteur apparaît entre 66 % et 100 % du trajet, et disparaît entre 100 % et 80 % à la fermeture.
- La vignette de pochette du mini lecteur s'efface au lieu de voyager.
- Les seuils actuels de la fermeture au doigt sont gardés.
