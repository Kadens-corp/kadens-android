<?php

declare(strict_types=1);

/*
 * Copie dans l'app les données qui vivent dans le dépôt du site : la
 * bibliothèque globale d'exercices et les silhouettes.
 *
 *     php tools/import-from-kadens.php ../kadens
 *
 * La bibliothèque embarquée ne sert qu'avant la première connexion : ensuite,
 * elle vient de `GET /api/planning`. Les clés sont les mêmes des deux côtés.
 */

$kadens = rtrim($argv[1] ?? __DIR__.'/../../kadens', '/');
$assets = __DIR__.'/../app/src/main/assets';
$json = static fn (mixed $data): string => json_encode($data, \JSON_THROW_ON_ERROR | \JSON_UNESCAPED_UNICODE | \JSON_UNESCAPED_SLASHES);

$exercises = [];
foreach (json_decode((string) file_get_contents($kadens.'/data/exercises.json'), true, 512, \JSON_THROW_ON_ERROR) as $row) {
    $exercises[] = [
        'key' => $row['key'],
        'name' => $row['name'],
        'nameEn' => $row['nameEn'],
        'activity' => $row['activity'],
        'description' => $row['description'],
        'areas' => $row['targetAreas'],
        // Même règle que Exercise::getPrimaryAreas() : non précisé, tout est principal.
        'primary' => $row['primaryAreas'] ?? $row['targetAreas'],
    ];
}
file_put_contents($assets.'/exercises.json', $json($exercises));

// La table zone → muscle dessiné est celle du site (App\Service\BodyLoad).
preg_match('/AREA_TO_SLUG = \[(.*?)\];/s', (string) file_get_contents($kadens.'/src/Service/BodyLoad.php'), $m);
preg_match_all("/'([a-z_]+)' => '([a-z-]+)'/", $m[1], $pairs);
$areaOf = array_combine($pairs[2], $pairs[1]);

$plates = [];
foreach (require $kadens.'/data/body-plates.php' as $name => $plate) {
    $muscles = [];
    foreach ($plate['muscles'] as $shape) {
        $muscles[] = ['area' => $areaOf[$shape['slug']] ?? throw new RuntimeException('Muscle inconnu : '.$shape['slug']), 'paths' => $shape['paths']];
    }
    $plates[$name] = [
        'viewBox' => array_map(floatval(...), preg_split('/\s+/', trim($plate['viewBox']))),
        'outline' => $plate['outline'],
        'hair' => array_merge(...array_column(array_filter($plate['inert'], static fn (array $s): bool => 'hair' === $s['slug']), 'paths')),
        'inert' => array_merge(...array_column(array_filter($plate['inert'], static fn (array $s): bool => 'hair' !== $s['slug']), 'paths')),
        'muscles' => $muscles,
    ];
}
file_put_contents($assets.'/body.json', $json($plates));

printf("%d exercices, %d silhouettes\n", count($exercises), count($plates));
