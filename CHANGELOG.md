# Journal des versions

## [1.0.0] - non publiée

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
