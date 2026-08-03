# iosApp

SwiftUI interface consuming the shared framework. iOS-native behaviors and conventions, equal
priority with Android (not a port of its layouts).

## Building

The Xcode project is **generated, never committed** (keeps signing/team details out of this
open-source repo):

```sh
brew install xcodegen
cd iosApp
xcodegen generate
open Htp1Controller.xcodeproj
```

Requirements:
- Xcode 26 or newer. The interface uses the iOS 26 Liquid Glass APIs, which earlier SDKs do not
  carry; the effect itself is gated at runtime, so the app still runs on earlier iOS releases
  with a material fallback.
- A JDK for the Kotlin framework build. The "Compile Kotlin Framework" script phase uses
  `$JAVA_HOME`, then `/usr/libexec/java_home`, then Android Studio's bundled JBR.
- Apple Silicon (the shared framework builds `iosArm64`/`iosSimulatorArm64` only; Intel
  simulator slices are excluded).
- To sign device builds, export `DEVELOPMENT_TEAM=<your team id>` before `xcodegen generate`
  (empty is fine for the simulator). No signing or store-distribution material belongs in this
  repository.

The BEQ catalog snapshot is bundled from `androidApp/src/main/assets/beq-catalog.json`
(project.yml references it directly; both platforms ship the identical snapshot).

## Structure

- `Htp1Controller/App` — `AppModel` (bridges the shared `Htp1Stack`, connection-state
  derivation, host persistence), `BeqCatalogModel`, app entry.
- `Htp1Controller/Screens` — Root shell (tabs, header, connection overlays), Remote, Sound,
  BEQ picker, Connect/Takeover, Device Settings + input editor.
- `Htp1Controller/Components` — volume cluster (hold-repeat steppers), segmented select, toast.
- `Htp1Controller/Discovery` — the one piece of Swift networking: Bonjour browse of the
  device-side `_htp1._tcp` responder via `NWBrowser` (entitlement-free). SSDP fallback for
  stock firmware is deferred (would need the Apple multicast entitlement).
- `Htp1Controller/Theme` — the "Cinema Native" design system (dark-first, single amber accent).

Shared-framework interop uses SKIE: `StateFlow`s are consumed as `AsyncSequence`s and Kotlin
sealed types pattern-match via `onEnum(of:)`. Never write mso paths directly — every intent
goes through the shared `Htp1Controller` (Dirac transition guard, clamps, BEQ conventions).
