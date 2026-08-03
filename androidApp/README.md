# androidApp

Jetpack Compose interface consuming the shared module. Android-native behaviors and conventions,
equal priority with iOS (not a port of its layouts). All device logic lives in `:shared`
(`Htp1Stack` / `Htp1Controller`); the ViewModel stays thin.

## Building

```sh
cp local.properties.example local.properties   # set sdk.dir to your Android SDK
./gradlew :androidApp:assembleDebug
```

Release builds are unsigned unless a `key.properties` exists at the repo root — by design, so
forks and pull requests build without any signing material:

```
storeFile=/path/to/upload.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

That file and the keystore it points to are gitignored and must never be committed. No signing
or store-distribution material belongs in this repository.

## Structure

- `AppViewModel` — bridges the shared `Htp1Stack`: connection-state derivation, host and
  unit-name persistence, app-local input visibility, BEQ catalog loading, transient toasts.
- `ui/RootScreen` — shell (header, power sheet, floating volume dock, tab pill, banners) plus
  the responsive branch described below.
- `ui/RemoteScreen`, `ui/SoundScreen` — the two control surfaces.
- `ui/BeqPickerSheet` — catalog search (debounced, off the main thread) and apply/clear.
- `ui/DeviceSettingsScreen` — processor info, app-local input visibility, catalog refresh.
- `ui/Components` — cards, segmented select, hold-repeat steppers, brightness bar.
- `discovery/NsdDiscovery` — the one piece of Android networking: DNS-SD browse of the
  device-side `_htp1._tcp` responder via `NsdManager`.
- `theme/Theme` — the "Cinema Native" design system (dark-first, single amber accent).

## Layout

One responsive branch keyed on window width, so split-screen and foldables follow the same rules
as physical size:

- Under 700 dp — tabbed Remote/Sound with a floating tab pill.
- 700 dp and up, portrait — one stacked column, everything visible at once, no tabs.
- 700 dp and up, landscape — Remote and Sound side by side.

The threshold sits above the 600 dp size-class boundary deliberately: 7-inch tablets land exactly
on it and are too narrow for the single-page view, where the three-across control cards clip
their titles.

Edge-to-edge is declared in `Theme.Htp1` rather than through `enableEdgeToEdge()`, which reaches
for window APIs deprecated in Android 15; the activity only opts the decor out of fitting system
windows. Never write mso paths directly — every intent goes through the shared `Htp1Controller`
(Dirac transition guard, clamps, BEQ conventions).
