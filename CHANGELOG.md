# Journal des versions

## [1.2.1] - 2026-12-30

Une nouvelle icône. Rien à changer sur le site.

### Modifié

- Nouvelle icône : un P dessiné avec les pièces du K de Kadens Live, à la même échelle que les autres logos. Elle suit aussi les icônes à thème d'Android.
- Le Suivi n'affiche plus la légende « Plein : fait. Contour : à venir. » à côté du bonhomme.

## [1.2.0] - 2026-12-30

Le plan et ce qui s'est passé ne se mélangent plus, et on voit d'où viennent les écrans. Rien à changer sur le site.

### Ajouté

- Un plan au calendrier a deux vues, « Plan » et « Suivi », dans Semaine et dans Plan entier. Un plan sans dates n'a pas de suivi.
- Le Suivi montre la même grille en lecture seule : en plein ce qui est fait, en contour ce qui reste, en gris ce qui est raté. Une séance passée sans rien de noté affiche « à noter ».
- Une séance ouverte depuis le Suivi montre le réalisé exercice par exercice, le prévu en petit. Sans détail noté, elle le dit au lieu de montrer une autre date. Un fractionné importé affiche son total.
- « Ajuster la prochaine » ouvre la même séance, la prochaine fois qu'elle revient dans le plan.
- Les déplacements se voient : un écran ouvert arrive de la droite et y repart, les semaines, « Plan » et « Suivi » glissent côte à côte. Les onglets du bas restent instantanés, et tout l'est si le téléphone coupe les animations.

### Modifié

- Le Plan ne porte plus aucune marque de fait ou de raté. La dernière fois reste écrite sous chaque exercice.
- Un plan s'ouvre sur la semaine en cours, côté Suivi : la dernière s'il est fini. Pas encore commencé, il s'ouvre sur la première, côté Plan. Sans dates, sur la dernière semaine remplie.
- « Progression » s'ouvre sur « Semaine par semaine ».
- Fermer une séance ramène l'écran du plan comme on l'avait laissé, au même endroit.
- Revenir dans l'app relit le compte : une séance faite entre-temps dans Kadens Live apparaît sans relancer l'app.

## [1.1.0] - 2026-12-27

Le réalisé devient la référence, et le plan reste le plan. Demande un site qui envoie le réalisé série par série (`calendar.done[].lines`) ; avec un site plus ancien, l'app continue de comparer au prévu.

### Ajouté

- Sous chaque exercice, ce qui a été fait la dernière fois, série par série, et l'écart avec ce que tu prévois. Le prévu d'origine s'affiche s'il était différent.
- « Reprendre » ramène une ligne à ce qui a été fait, « Reprendre tout le réalisé » toute la séance. Des répétitions irrégulières ne donnent que la charge.
- Une séance passée dit si tout est passé, ce qui manque et ce qui a été fait en plus.
- Dans « Faire progresser », une proposition pour repartir de ce qui a vraiment été fait. Rien ne change sans ton accord.

### Modifié

- « Semaine par semaine » compte le réalisé des semaines passées, avec le prévu en dessous s'il en diffère.
- Une séance ratée ne sert plus de référence et ne compte plus comme un cran de progression.
- Un exercice ajouté arrive avec les dernières charges faites dans le plan, plus avec les dernières prévues.

## [1.0.0] - 2026-12-27

Tout ce que le site sait faire pour composer un plan ou une séance. Demande le site à jour : la migration `Version20261227180000` et les routes `/api/plans`, `/api/workouts` et `/api/exercises/{uuid}`.

### Ajouté

- Envoi et réception des plans, des séances et des exercices, dans les deux sens. Une modification faite des deux côtés demande quelle version garder.
- Toutes les activités dans une même séance : muscu, course, vélo, natation, mobilité.
- Blocs, supersets, séries détaillées, max de répétitions, contre la montre, repos, effort visé, consignes, durée estimée.
- Le plan entier sur un écran : recopier, alléger, ajouter, retirer des semaines, déplacer une séance au doigt.
- Progression automatique avec aperçu. Les séances déjà faites ne bougent pas.
- Placement au calendrier, à une date ou pour finir le jour d'un objectif.
- Mes séances, hors de tout plan.
- Création d'exercices, avec photo et vidéo.
- Partage par un lien (tout le plan ou quelques semaines), export en tableur, abonnement depuis un agenda.
- Plans et séances des athlètes suivis.

### Modifié

- Une séance a maintenant la même forme que sur le site. Les plans faits avec la 0.2.0 sont repris.

## [0.2.0]

Prototype. Les plans restaient sur le téléphone.
