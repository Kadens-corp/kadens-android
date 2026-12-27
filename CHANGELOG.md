# Journal des versions

## [1.1.0] - non publiée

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
