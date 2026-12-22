# Manager architecture

The manager is split into a data layer (`me.aqnya.nekosu.data`) and a UI layer
(`me.aqnya.nekosu.ui`). Dependencies only point from UI to data.

## Data layer (`data/`)

- Owns models, repository/store singletons, preference access, root/ncore
  commands, file/network I/O and background sessions.
- Must not import Compose runtime/UI packages or `ui.feice.mochi.*`.
- Observable state is exposed as `kotlinx.coroutines.flow.StateFlow`.
  Screens never depend on `mutableStateOf` from the data layer.
- Android resources are only used where the resource id is part of the domain
  data (for example user-facing labels stored in `SuProfile` tables).
- Startup work is grouped in `AppInitializer`; the activity only triggers it.

Key repositories:

| Repository | Responsibility |
| --- | --- |
| `NekoStatusRepository` | Kernel/ncore/module status |
| `DeviceInfoRepository` | Device, system and manager metadata |
| `SuProfileStore` | su policy profiles and kernel synchronization |
| `InstalledAppsRepository` | Installed application inventory |
| `ModuleStore` / `ModuleRepository` | Module list and management operations |
| `ModuleUpdates` | Module update checks |
| `ModuleRepoRepository` | Registry catalog/detail/download |
| `ModuleInstallSession` | Streaming module install session |
| `InitBootInstallSession` | init_boot patching session |
| `AppearanceSettings` / `LanguageSettings` | Persisted preferences as `StateFlow` |
| `LogExportCoordinator` | Bugreport collection/export state machine |

Business rules that operate on data belong here as pure functions, for example
`AppGroups.kt` (`buildSuperUserApps`, `splitSuperUserSections`,
`recentAppGroups`) and `RepoQuery.kt` (`filterRepoModules`, `RepoSort`).

## UI layer (`ui/`)

- `ui/viewmodel/` contains one `ViewModel` per screen or route concern. It
  exposes a single immutable `UiState` via `StateFlow` and receives user
  actions as methods. One-shot navigation effects use a buffered `Channel` /
  `Flow`.
- Compose screens collect the state with `collectAsState()` and render it.
  They must not call repositories, stores or sessions directly; they may use
  data models and pure helpers.
- ViewModels receive an application `Context` (or repository interfaces) in
  their constructor. Use `appViewModel { ... }` in `ui/viewmodel/ViewModelUtils.kt`
  to create them with a unique `key` per screen/argument. Keys must be unique
  across different ViewModel classes because the navigator shares the
  activity's `ViewModelStore`.
- Theme/toolkit types (`MochiTopBarStyle`, Compose colors) stay in the UI
  layer; data enums such as `TopBarStyle` are mapped in `ui/theme/Theme.kt`.
- UI-only helpers such as icon bitmap caches (`AppIcons`, `RepoIcon`) live in
  the UI layer; the underlying cache/download logic (`RepoIcons`) lives in the
  data layer and returns platform `Bitmap`s.

## Adding a feature

1. Put model types, I/O and stateful repositories in `data/` with `StateFlow`.
2. Put pure filtering/sorting/validation logic in `data/` so it can be tested
   without Android UI classes.
3. Add a `ViewModel` in `ui/viewmodel/` with an immutable `UiState`.
4. Keep the Compose screen limited to rendering and user-event forwarding.
5. Add `AppInitializer` preload only when startup latency requires it.
