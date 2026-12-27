# Kadens Plan

App Android native (Kotlin, Compose) pour construire ses plans d'entraînement Kadens. Elle ne remplace ni [Kadens Live](https://github.com/Kadens-corp/kadens-mobile), qui suit la séance du jour, ni le site.

**État : prototype.** Les plans restent sur le téléphone. L'app lit le compte Kadens (`GET /api/planning`), elle n'y écrit rien.

## Ce qu'elle fait

- Créer un plan, puis remplir sa semaine jour par jour : une séance vide, une séance du plan, ou une séance existante du compte.
- Voir aussitôt les muscles travaillés et le volume de course de la semaine.
- Régler les charges en voyant la semaine d'avant, ou la dernière fois que l'exercice a été fait.
- Composer une course par étapes : distance ou durée, allure, zone, répétitions.
- Recopier une semaine, refaire une séance d'autres jours.
- Suivre le plan entier : volume, charge par exercice et séries par muscle, semaine par semaine.

La langue des exercices et la silhouette sont celles choisies sur le site. Les exercices sont triés par nombre de fois faits.

Une série compte 1 pour chaque muscle principal et 0,5 pour chaque secondaire. Le site compte encore 1 partout ([Kadens-corp/kadens#151](https://github.com/Kadens-corp/kadens/issues/151)).

Pas encore : vélo et natation, supersets et séries détaillées (ramenées à une ligne), envoi du plan vers Kadens.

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

Les silhouettes viennent de `react-native-body-highlighter` (MIT, © 2022 ELABBASSI Hicham), les icônes de Lucide (ISC).
