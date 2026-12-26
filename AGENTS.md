# weather — fiche pour les agents

Application météo de Tarek : site web (React 19, Vite 8, TypeScript, Tailwind 4, Leaflet, Highcharts) et application
Android (Capacitor 9) avec un widget d'écran d'accueil en Kotlin (Glance). Lis cette fiche avant d'explorer le dépôt ;
le détail du chantier Android est dans `docs/android-plan.md`.

## Commandes

| But | Commande | Remarque |
|---|---|---|
| Installer | `pnpm install` | pnpm figé par `packageManager` ; réglages dans `pnpm-workspace.yaml` (ci-dessous) |
| Serveur de dev | `pnpm dev` | HTTPS sur https://localhost:5173 (certificats `vite-plugin-mkcert`). **Un seul serveur** : si le port est pris, un serveur tourne déjà, ne pas en lancer un second sur 5174 |
| Build | `pnpm build` | `tsc` puis `vite build` ; ouvre `stats.html` (ignoré par git, ne pas le committer) |
| Lint | `pnpm lint` | ESLint ; `pnpm knip` pour le code et les dépendances inutilisés |
| Android | `pnpm android:sync`, `pnpm android:run` | build web puis `cap sync android` |

Tests : `pnpm test` (Node, `src/**/*.test.ts`) et `./gradlew :app:testDebugUnitTest` dans `android/` ; la CI lance les deux.
Vérifier un changement : `pnpm build`, `pnpm lint` et `pnpm test` sans erreur, puis la page dans le navigateur (console sans erreur, mode clair et sombre). Annoncer ce qui a été vu, et ce qui ne l'a pas été.

## Services externes (aucune clé d'API)

| Service | Usage | Pièges connus |
|---|---|---|
| OpenStreetMap `tile.openstreetmap.org` | fond de carte | CARTO (Positron, Dark Matter, Voyager) affichait « API key required » en décembre 2026 : ne pas y revenir |
| NASA GIBS, couche `VIIRS_NOAA20_CorrectedReflectance_TrueColor` | satellite « True Color » | la couche VIIRS_SNPP renvoyait des 404 en décembre 2026, NOAA20 la remplace ; date = **la veille en UTC** (l'image du jour est partielle), jamais une date en dur ; tester une tuile avec `curl -I` avant de toucher au code |
| RainViewer `api.rainviewer.com` | radar de pluie (`radar.past`) | le flux satellite infrarouge (`satellite.infrared`) est vide : ne pas le réactiver |
| Open-Meteo (`api`, `geocoding-api`, `air-quality-api`) | prévisions (SDK `openmeteo`), recherche de ville, qualité de l'air | |
| BigDataCloud | géocodage inverse | |
| openweathermap.org/img | icônes des codes WMO (`src/lib/wmo-codes.ts`) | |

Un service qui « marchait avant » a souvent changé chez son fournisseur : lire sa doc et sa page d'état, et appeler
l'URL directement, avant de soupçonner le code. La date de l'environnement est la bonne.

## Organisation du code

- `src/components/` : écrans et cartes (`map.tsx` pour la carte et ses couches, `charts/` pour les graphiques et
  le filtre de période partagé entre eux).
- `src/services/` : appels aux services ci-dessus ; `widget-bridge.ts` envoie les données au widget Android.
- `src/hooks/use-weather-queries.ts`, `src/lib/query-client.ts` : TanStack Query, cache persisté.
- `src/i18n/` : **trois langues, `en.ts`, `fr.ts`, `ar.ts`** (arabe, de droite à gauche). Une clé ajoutée va dans
  les trois.
- Thème clair et sombre : `src/providers/theme-provider.tsx`. Tout changement visuel se vérifie dans les deux.

## Android (Capacitor, widget Glance)

- `appId` `dev.keyof.weather` ; `android/` est versionné. Le code web dans l'app vient de `dist/` par `cap sync` :
  corriger `src/`, jamais les copies générées sous `android/app/src/main/assets/`.
- Widget : `android/app/src/main/java/dev/keyof/weather/widget/` (`WeatherWidget.kt`, receiver, worker, stockage).
  Glance 1.2.0 : `SizeMode.Exact` et `LocalSize` pour suivre la taille (`WidgetLayout.kt` répartit la surface) ; les données passent par l'état
  Glance de chaque widget, pas par SharedPreferences (`docs/android-plan.md`, phase 5). Avant de changer d'API Glance,
  lire sa doc à jour (Context7), pas le bytecode.
- Alertes pluie : `android/app/src/main/java/dev/keyof/weather/alerts/`, appelées par `WeatherWorker` toutes les 15 min
  environ, app fermée comprise. Les règles (`AlertRules.kt`) sont pures et testées ; l'app web ne fait que partager les
  réglages (`src/services/weather-alerts.ts`).
- Les heures affichées sont celles de la ville (`timezone` d'Open-Meteo), jamais celles de l'appareil.
- Vérifier sur le téléphone de Tarek par `adb` : installer, lancer, captures d'écran (`adb exec-out screencap -p`),
  journaux (`adb logcat`). Le GPS de l'émulateur est peu fiable : choisir une ville à la main.
- CI : `.forgejo/workflows/build-android.yml` (APK debug, sur PR vers `main` et sur `main`), conteneur
  `git.lab.keyof.dev/tarek/weather-android-ci:<commit>` construit depuis `ci/android-ci.Dockerfile`. Les images passent
  par `git.lab.keyof.dev` (LAN), jamais par `git.keyof.dev` (Cloudflare, 100 Mo). `upload-artifact` en v3 : la v4 est
  refusée par Forgejo.

## Dépendances et déploiement

- `pnpm-workspace.yaml` : `nodeLinker: hoisted` (Windows bloque les jonctions dans les commandes d'OpenCode) et
  `minimumReleaseAge: 1440` (pas de paquet publié depuis moins de 24 h). Ne pas les retirer.
- Renovate ouvre les PR de dépendances et fusionne seul ce qui passe.
- Site : image Docker (`Dockerfile`, nginx) déployée par Coolify sur le G8.

## Git

Branche puis PR sur https://git.keyof.dev/tarek/weather ; Tarek fusionne. Ne pas committer `stats.html`, `dist/`
ni un `pnpm-lock.yaml` régénéré sans raison.
