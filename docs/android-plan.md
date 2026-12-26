# Plan : application Android (Capacitor)

> **Avancement** : phases 1 (coque + géoloc native), 2 (alertes locales) et
> 3 (widget Glance + WorkManager) implémentées et testées sur émulateur **et
> sur téléphone physique**. Icônes / splash régénérées (`@capacitor/assets`).
> Phase 4 : workflow CI Forgejo `build-android.yml` **vert** — APK debug buildé
> en ~2 min par run dans l'image CI maison (registre LAN), artifact
> `weather-debug-apk` ; keystore de release reporté.
> Phase 6 : widgets à taille fixe (petit/moyen/grand) implémentés et testés
> sur téléphone physique (décembre 2026).

## Objectif

Transformer le site weather.keyof.dev en application Android, avec :

1. une app Capacitor reprenant l'intégralité de l'app React existante ;
2. des notifications locales « pluie imminente » / « éclaircies » ;
3. des widgets d'écran d'accueil (Android natif).

Le site web (Docker/nginx sur Coolify) continue d'être servi depuis la même
base de code, sans modification de déploiement.

## Décisions actées

- **Capacitor** plutôt qu'une réécriture Kotlin (une seule base de code pour le
  site et l'app ; les widgets restent le seul morceau Kotlin, inévitable car
  aucune techno web ne produit de widgets Android natifs) et plutôt qu'une PWA
  (pas de widgets, push laborieux).
- **Notifications 100 % locales** au départ (`@capacitor/local-notifications`),
  sans serveur. Une variante « worker serveur + ntfy » reste possible plus tard
  si on veut des alertes fiables sans ouvrir l'app.
- Deno n'intervient pas : Capacitor consomme le `dist/` statique de Vite.

## Contexte technique (état du code au moment du plan)

- React 19 + TypeScript + Vite 8, Tailwind 4, shadcn/ui, Highcharts, Leaflet,
  TanStack Query persisté en localStorage (superjson), i18n en/fr/ar avec RTL.
- Aucune backend : APIs publiques sans clé — Open-Meteo (météo + qualité de
  l'air, multi-villes), geocoding Open-Meteo, BigDataCloud (adresse inversée),
  RainViewer / NASA GIBS (carte).
- Géolocalisation déjà isolée dans `src/services/geolocation.ts`
  (`fetchGeolocation`), facile à brancher sur un plugin natif.
- Les données déjà fetchées (probabilités de précipitations horaires, codes WMO,
  couverture nuageuse) suffisent aux règles d'alerte, sans appel réseau
  supplémentaire.
- Environnement local : Node 24, JDK 21, pnpm 10 — compatibles Capacitor 7.
  Il manque Android Studio (+ SDK).

## Phase 0 — Prérequis

1. Installer Android Studio (embarque le SDK et le JDK approprié), définir
   `ANDROID_HOME`.
2. Travailler sur la branche `feat/android-capacitor` (déjà créée depuis main).

## Phase 1 — Coque Capacitor

- `pnpm add @capacitor/core @capacitor/android`, `pnpm add -D @capacitor/cli`.
- `npx cap init Weather dev.keyof.weather --web-dir dist`.
- `npx cap add android` : le dossier `android/` est commité dans le repo.
- Géolocalisation native : `@capacitor/geolocation`, branché dans
  `fetchGeolocation` quand `Capacitor.isNativePlatform()`, avec la gestion des
  permissions runtime Android ; le web garde `navigator.geolocation`.
- Icône et splash screen régénérées depuis `public/social-logo.webp`.
- Permissions localisation dans `AndroidManifest.xml`, ajustements
  status bar / safe area.
- Boucle de dev : `pnpm build && npx cap sync android && npx cap run android`
  (APK debug signé automatiquement).

## Phase 2 — Notifications locales pluie / éclaircies

- Plugin `@capacitor/local-notifications` : `requestPermissions`
  (POST_NOTIFICATIONS sur Android 13+), `schedule` à date future,
  `getPending`/`cancel` pour la déduplication.
- Nouveau module `src/services/weather-alerts.ts` : moteur de règles sur les
  données météo déjà en cache :
  - **Pluie imminente** : probabilité de précipitations ≥ seuil (ex. 60 %) ou
    pluie au-delà d'un seuil dans les ~6 heures prochaines.
  - **Éclaircies** : code WMO actuel de pluie (51–67, 80–82, 95–99) qui cède
    la place à un ciel dégagé (0–3) dans les heures suivantes.
- Resynchronisation à chaque refetch : annulation des notifications obsolètes
  puis reprogrammation.
- UX : un toggle « Alertes météo » ; la permission système est demandée à
  l'activation du toggle, jamais au lancement.
- Note Android 12+ : sans la permission « alarmes exactes », le plugin retombe
  sur des alarms inexactes — suffisant pour de la météo.

## Phase 3 — Widget d'écran d'accueil (Kotlin / Glance)

- Widget **Jetpack Glance** dans le projet `android/` (formats 2×2 et/ou 4×2)
  avec **WorkManager** pour le rafraîchissement périodique (~30 min, aligné sur
  le `refetchInterval` actuel).
- Partage de données : l'app écrit la ville sélectionnée (lat/lon + nom) dans
  les SharedPreferences via `@capacitor/preferences` ; le widget les lit côté
  natif et interroge lui-même Open-Meteo (gratuit, sans clé). Le widget
  fonctionne donc sans jamais ouvrir l'app.
- Affichage : ville, température actuelle, icône (mapping WMO déjà présent dans
  `src/lib/wmo-codes.ts`), minimales/maximales du jour, probabilité de pluie.

## Phase 4 — Finitions (optionnel)

- **CI Forgejo Actions** (fait, **verte**) : `.forgejo/workflows/build-android.yml`
  build l'APK debug sur chaque PR vers `main` (`pull_request`) et après merge
  (`push`), et publie l'APK en artifact `weather-debug-apk`. (Déclencheur
  initial limité à `feat/android-capacitor`, supprimée après le merge de la
  PR #20 — plus aucun push ne le déclenchait ; corrigé dans la PR #21.) Le job tourne dans l'image CI maison
  `git.lab.keyof.dev/tarek/weather-android-ci:<commit>` (`ci/android-ci.Dockerfile` :
  Node 24, JDK 21 Temurin — toolchain Java 21 exigée par les modules de plugins
  Capacitor 9 —, pnpm 10, Android SDK 37, caches pnpm/Gradle pré-chauffés ; build
  Gradle ~50 s). Points réglés en route : label du runner (`docker`, pas
  `ubuntu-latest`) ; l'image est buildée et poussée **depuis le PC ou m5-ai sous
  Tailscale** via la route LAN `git.lab.keyof.dev` (jamais `git.keyof.dev`, dont
  Cloudflare limite une requête à 100 Mo) avec un jeton portant le scope
  `write:package` (un jeton git `write:repository` reçoit un 401 au push) ;
  artifact en `upload-artifact@v3` (le protocole Artifacts-v2 de v4+ est refusé
  par Forgejo) ; runner sur le G8 (`forgejo-runner`, dind) pullant le package
  anonymement.
- Keystore personnel pour des APK signés stables (mises à jour propres) —
  **reporté** : à faire avant une éventuelle diffusion hors side-loading.
- Plus tard, si besoin : `cap add ios` (le code est déjà prêt ; un Mac est
  nécessaire pour builder).

## Phase 5 — Correctifs du widget (après retours terrain)

Trois bugs constatés sur téléphone réel, corrigés dans la même PR :

- **Redimensionnement mort** : en `SizeMode.Single` (défaut), le `resize()` de
  Glance 1.2.0 sort en début de méthode et `update()` recompose l'arbre
  capturé à la création de session. Corrigé par `SizeMode.Exact` + lecture de
  `LocalAppWidgetOptions` dans le contenu composable (la session re-fournit ce
  local à chaque resize ; fallback sur la taille lue à la création, les options
  d'une session fraîche pouvant être vides). Le receiver n'a plus d'override
  `onAppWidgetOptionsChanged` : la voie de base (goAsync + resize) suffit.
- **Données figées** : `update()` sur une session existante recharge l'état
  Glance persistant (`UpdateGlanceState` → `ConfigManager.getValue`), jamais
  `provideGlance`. Le snapshot du worker vit donc désormais dans l'état Glance
  de chaque instance (une clé `"appWidget-<id>"` par widget, JSON dans les
  préférences DataStore par défaut) : le worker écrit via `GlanceState.updateValue`
  (même ConfigManager/DataStore cacheé que les sessions) puis appelle
  `update()`, qui fait recharger l'état et recomposer. L'ancien cache
  SharedPreferences du widget est supprimé.
- **Horloge + date** : affichées dans le widget quand la cellule est grande
  (assez de place) — la détection jour/nuit d'un `TextClock` natif passant par
  `AndroidRemoteViews` n'a pas de palette Glance, d'où du texte simple.

## Estimation

~2 à 3 jours étalés, chaque phase étant livrable et testable séparément :

| Phase | Charge |
| --- | --- |
| 1 — Coque Capacitor | ~ demi-journée |
| 2 — Notifications locales | ~ 1 jour |
| 3 — Widget Glance | ~ 1 jour |
| 4 — Finitions | optionnel |

## Points de vigilance

- Licence Highcharts : usage personnel OK, à revoir si diffusion commerciale.
- La permission notifications (Android 13+) doit être déclenchée par une
  interaction utilisateur.
- `vite-plugin-mkcert` et le dev server HTTPS restent propres au web ; l'app
  consomme les assets buildés.
- Le déploiement Coolify (Dockerfile) est inchangé par ce plan.

## Phase 6 — Widgets à taille fixe (décembre 2026)

Retour terrain : l'widget adaptatif de la phase 5 restait illisible à
certaines tailles — il lisait la taille via `OPTION_APPWIDGET_MIN_WIDTH/HEIGHT`
des `LocalAppWidgetOptions`, qui sont des **bornes inférieures** et non la
taille courante (le launcher décide). Option retenue avec Tarek : trois
widgets à taille fixe plutôt qu'un widget adaptatif (`LocalSize` /
`SizeMode.Responsive` écartés).

- Trois `GlanceAppWidget` — petit 2×2, moyen 4×2, grand 4×4 — chacun avec son
  receiver et ses métadonnées à `targetCell` fixe, `SizeMode.Exact` et une
  mise en page figée par taille : plus aucune détection de taille à
  l'exécution.
- Priorité d'affichage : température > icône > ville > min/max > pluie ;
  horloge et date en plus dans le grand format, quand la place reste.
- Pluie ajoutée au flux du worker (`precipitation_probability_max`
  d'Open-Meteo) et au snapshot (`rainProbability`, rétro-compatible via
  `optInt` : les anciens snapshots JSON se lisent toujours).
- Le worker rafraîchit toutes les instances des trois receivers ; une classe
  de base commune rafraîchit à la pose et annule le travail périodique à la
  suppression de la dernière instance, tous formats confondus.
- Vérifié sur SM-S938B (Android 17, One UI) : les trois tailles rendent les
  données en direct en clair et en sombre ; un tap ouvre l'app. L'ancienne
  instance du receiver supprimé disparaît de la mise à jour ; rien à migrer.

## Phase 7 — Un seul widget responsif (décembre 2026)

Retour terrain : les trois tailles fixes laissaient le widget à moitié vide.
Remplacées par un contenu unique, calculé depuis la taille réelle.

- `LocalSize` (et non les bornes `OPTION_APPWIDGET_MIN_*`) avec
  `SizeMode.Exact` ; `planFor` (`WidgetLayout.kt`) répartit toute la hauteur
  entre météo actuelle, prochaines heures, détails et prochains jours.
- Le worker demande aussi à Open-Meteo le ressenti, le vent, 8 heures et
  5 jours ; les anciens snapshots se lisent toujours.
- Un seul widget dans le menu (4×2, redimensionnable) ; les récepteurs petit
  et grand restent, masqués, pour les widgets déjà posés.

## Phase 8 — Alertes en tâche de fond (décembre 2026)

Retour terrain : les alertes de la phase 2 étaient calculées et programmées
seulement quand l'app était ouverte. Pluies manquées sinon, et fausses alertes
quand la prévision changeait après la programmation.

- `WeatherWorker` vérifie la prévision à chaque passage (15 min environ), même
  app fermée et sans widget posé ; données au quart d'heure d'Open-Meteo.
- `AlertRules.kt` : une seule alerte par épisode de pluie (coupures de moins
  d'une heure comprises), rien pendant les heures calmes, fin de la pluie
  annoncée une fois.
- Réglages dans l'app : sensibilité, délai, types d'alerte, heures calmes. Ils
  passent par `@capacitor/preferences` (clé `weather-alerts`), comme la ville.
- `MainActivity` écoute ces préférences : un changement de ville ou de réglage
  rafraîchit le widget et les alertes tout de suite.
- Limite : Android peut retarder la tâche en veille (Doze, batterie Samsung).
