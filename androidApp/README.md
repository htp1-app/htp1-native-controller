# androidApp

Jetpack Compose interface — Android-native behaviors and conventions throughout. Screens follow
the shared visual direction,
not here. All device logic lives in `:shared` (`Htp1Stack` / `Htp1Controller`); ViewModels stay
thin.

Build: `./gradlew :androidApp:assembleDebug` (unsigned without `key.properties` — by design).
