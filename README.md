# Kadens Plan

App Android native (Kotlin, Compose) pour construire ses plans d'entraînement Kadens. Elle ne remplace ni [Kadens Live](https://github.com/Kadens-corp/kadens-mobile), qui suit la séance du jour, ni le site.

Les plans vivent sur le téléphone et s'envoient au compte Kadens dès qu'il y a du réseau. Sans compte, l'app marche aussi.

## Ce qu'elle fait

- **Semaine** : les jours en colonnes. On pose une séance vide ou une séance existante, et les muscles et le volume réagissent aussitôt.
- **Séance** : blocs, supersets, six types d'effort, séries détaillées, repos, effort visé, consigne. La dernière fois et la semaine d'avant restent sous les yeux.
- **Plan entier** : toutes les semaines d'un coup. Recopier, alléger, retirer, déplacer.
- **Progression** : faire monter une charge, des répétitions, une distance ou des tours, avec l'aperçu avant d'appliquer, puis le réalisé par-dessus le prévu.
- **Suivi** : pour un plan au calendrier, la même grille avec ce qui s'est passé, en lecture seule (`ui/FollowScreen.kt`). Le Plan, lui, ne dit jamais ce qui est fait.
- **Réalisé** : ce qui a été fait sert de référence à la suite, dans la séance, la progression et le tableau. Le plan, lui, ne change jamais tout seul (`model/Done.kt`).
- **Compte** : placer au calendrier, partager par un lien, exporter en tableur, s'abonner depuis un agenda, créer ses exercices.
- **Coaching** : les plans et les séances des athlètes suivis, avec leurs charges et leurs objectifs.

Le détail, fonction par fonction : [docs/parite-site.md](docs/parite-site.md). Le contrat avec le serveur : `docs/api-mobile.md` du dépôt `kadens`, §6.14 à §6.17.

Un plan modifié ici et sur le site n'est jamais écrasé en silence : l'app demande quelle version garder.

La langue des exercices et la silhouette sont celles choisies sur le site.

Une série compte 1 pour chaque muscle principal et 0,5 pour chaque secondaire. Le site compte encore 1 partout ([Kadens-corp/kadens#151](https://github.com/Kadens-corp/kadens/issues/151)).

## Lancer

```bash
./gradlew :app:installDebug
```

```bash
./gradlew :app:testDebugUnitTest
```

En debug, l'app vise le site lancé sur le Mac. Téléphone branché :

```bash
adb reverse tcp:8000 tcp:8000
```

## Données embarquées

Les silhouettes, et la bibliothèque qui sert avant la première connexion, viennent du dépôt du site. À relancer quand elles y changent :

```bash
php tools/import-from-kadens.php ../kadens
```

Les silhouettes viennent de `react-native-body-highlighter` (MIT, © 2022 ELABBASSI Hicham), les icônes de Lucide (ISC), les polices de Barlow (OFL). Les textes sont dans `licenses/`.

## Publier une version

1. Dans `app/build.gradle.kts`, changer `versionName` et **augmenter `versionCode`**, même pour une bêta.
2. Ajouter une section `## [X.Y.Z]` dans `CHANGELOG.md`.
3. Une fois le tout sur `main`, pousser un tag `vX.Y.Z`, identique au `versionName`.

Pour une bêta, utiliser `X.Y.Z-beta.N` aux trois endroits : la release est alors marquée « pre-release ».

Le workflow `release.yml` contrôle la version, lance les tests, construit et signe l'APK, vérifie l'empreinte du certificat, puis crée la release que lit [TNT Store](https://store.antoninpamart.fr/app/Kadens-corp/kadens-android).

Il utilise la clé de Kadens Live, avec quatre secrets : `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` et `ANDROID_KEY_PASSWORD`. Où trouver la clé : README de [kadens-mobile](https://github.com/Kadens-corp/kadens-mobile#signature-et-restauration-du-keystore).
