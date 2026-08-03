[![Contributors][contributors-shield]][contributors-url]
[![Forks][forks-shield]][forks-url]
[![Stargazers][stars-shield]][stars-url]
[![Issues][issues-shield]][issues-url]
[![Apache 2.0 License][license-shield]][license-url]

<div align="center">
  <h3 align="center">HTP-1 Controller</h3>

  <p align="center">
    A native app for controlling the Monolith HTP-1 home theater processor, for Android and iOS.
    <br />
    <a href="https://docs.htp1.app"><strong>Documentation »</strong></a>
    <br />
    <br />
    <a href="https://github.com/htp1-app/htp1-native-controller/issues/new?labels=bug">Report a Problem</a>
    &middot;
    <a href="https://github.com/htp1-app/htp1-native-controller/issues/new?labels=enhancement">Suggest an Improvement</a>
  </p>
</div>

<details>
  <summary>Table of Contents</summary>
  <ol>
    <li>
      <a href="#about-the-project">About The Project</a>
      <ul>
        <li><a href="#how-it-connects">How It Connects</a></li>
        <li><a href="#architecture">Architecture</a></li>
        <li><a href="#built-with">Built With</a></li>
      </ul>
    </li>
    <li><a href="#usage">Usage</a></li>
    <li>
      <a href="#getting-started">Getting Started</a>
      <ul>
        <li><a href="#prerequisites">Prerequisites</a></li>
        <li><a href="#building">Building</a></li>
      </ul>
    </li>
    <li><a href="#building-and-signing">Building And Signing</a></li>
    <li><a href="#roadmap">Roadmap</a></li>
    <li><a href="#contributing">Contributing</a></li>
    <li><a href="#license">License</a></li>
    <li><a href="#contact">Contact</a></li>
    <li><a href="#acknowledgments">Acknowledgments</a></li>
  </ol>
</details>

## About The Project

A native remote for the Monolith HTP-1: volume, inputs, upmixers, Dirac Live, Bass EQ, and the
settings used day to day.

The processor has a web interface that covers full setup and calibration. This app does not replace
it. It covers everyday control from a phone or tablet.

### How It Connects

The app connects directly to the processor over your local network, using the same control
connection the built-in web interface uses. There is no account, no cloud service, and nothing in
between.

Automatic discovery requires firmware 2.1.2 or newer. Older firmware can be reached by entering the
processor's address manually, but has not been tested.

### Architecture

Shared logic in Kotlin, native interface on each platform.

```
shared/       Kotlin Multiplatform: protocol client, connection handling, state,
              and reconnection logic
androidApp/   Jetpack Compose interface
iosApp/       SwiftUI interface, using the shared framework
```

The protocol and connection handling are written once so the two apps do not drift apart.

### Built With

[![Kotlin][kotlin-shield]][kotlin-url]
[![Jetpack Compose][compose-shield]][compose-url]
[![Swift][swift-shield]][swift-url]

## Usage

<p align="center">
  <img src="docs/screenshots/connect.png" width="24%" alt="Connect screen with a discovered processor">
  <img src="docs/screenshots/remote.png" width="24%" alt="Remote tab">
  <img src="docs/screenshots/sound.png" width="24%" alt="Sound tab">
  <img src="docs/screenshots/beq.png" width="24%" alt="Bass EQ catalog">
</p>

On first launch, tap Search to find the processor on your network, or enter its address. The app
remembers it and reconnects on its own after that.

The Remote tab holds volume, input, upmixer, and Dirac Live, with the current source format and
active Dirac slot shown at the top. The Sound tab holds night mode, dialog enhancement, Bass EQ,
PEQ, panel brightness, bass reinforcement, and lipsync.

Bass EQ filters come from the community BEQ catalog, which is bundled with the app and can be
updated from device settings. Applying one writes the processor's 16 PEQ bands, replacing whatever
was there.

<p align="center">
  <img src="docs/screenshots/tablet.png" width="70%" alt="Tablet layout with both tabs on one screen">
</p>

On a tablet both tabs appear on one screen, stacked in portrait and side by side in landscape.

## Getting Started

### Prerequisites

- JDK 17 or newer (21 recommended)
- Android SDK (Android Studio, or just the command-line tools: install `platform-tools`,
  `platforms;android-36`, `build-tools;36.0.0`)
- Xcode 26 or newer on macOS, for the iOS app (see [`iosApp/README.md`](iosApp/README.md))

### Building

```sh
git clone https://github.com/htp1-app/htp1-native-controller.git
cd htp1-native-controller
cp local.properties.example local.properties   # set sdk.dir to your Android SDK

./gradlew :shared:allTests            # shared-core test suite (no hardware needed)
./gradlew :androidApp:assembleDebug   # debug APK in androidApp/build/outputs/apk/debug/
```

The shared core is unit-tested against a scripted device double, so everything except the final
on-hardware pass works without an HTP-1 on the network.

## Building And Signing

Everything needed to build and run the app is in the repository. Signing keys and store credentials
are not.

Keys, credentials, and tokens are excluded by `.gitignore` and supplied at build time.
`key.properties.example` and `local.properties.example` show the expected format.

Release builds are unsigned unless you supply your own keystore. This is intended: anyone can build
and test without credentials, and a pull request cannot reach them.

## Roadmap

- [x] Project scaffold (Kotlin Multiplatform, Gradle, CI)
- [x] Protocol client and connection handling in shared code, fully unit-tested
- [x] iOS app: remote, sound controls, Dirac, Bass EQ catalog, discovery
- [x] Android app, mirroring the iOS feature set
- [ ] App Store release (in progress)
- [ ] Google Play release (in progress)

See the [open issues](https://github.com/htp1-app/htp1-native-controller/issues) for the current list.

## Contributing

Contributions are welcome.

1. Fork the project
2. Create your branch (`git checkout -b feature/input-picker`)
3. Commit your change (`git commit -m 'Add input picker'`)
4. Push to the branch (`git push origin feature/input-picker`)
5. Open a pull request

Never commit signing keys, store credentials, or tokens.

## License

Distributed under the Apache License 2.0. See [`LICENSE`](LICENSE) for details.

## Contact

Project home: [https://github.com/htp1-app](https://github.com/htp1-app)

Questions and discussion: [open an issue](https://github.com/htp1-app/htp1-native-controller/issues)

## Acknowledgments

- The HTP-1 core team, for the processor and its firmware
- The HTP-1 owners' community
- [Best-README-Template](https://github.com/othneildrew/Best-README-Template)

[contributors-shield]: https://img.shields.io/github/contributors/htp1-app/htp1-native-controller.svg?style=for-the-badge
[contributors-url]: https://github.com/htp1-app/htp1-native-controller/graphs/contributors
[forks-shield]: https://img.shields.io/github/forks/htp1-app/htp1-native-controller.svg?style=for-the-badge
[forks-url]: https://github.com/htp1-app/htp1-native-controller/network/members
[stars-shield]: https://img.shields.io/github/stars/htp1-app/htp1-native-controller.svg?style=for-the-badge
[stars-url]: https://github.com/htp1-app/htp1-native-controller/stargazers
[issues-shield]: https://img.shields.io/github/issues/htp1-app/htp1-native-controller.svg?style=for-the-badge
[issues-url]: https://github.com/htp1-app/htp1-native-controller/issues
[license-shield]: https://img.shields.io/github/license/htp1-app/htp1-native-controller.svg?style=for-the-badge
[license-url]: https://github.com/htp1-app/htp1-native-controller/blob/main/LICENSE
[kotlin-shield]: https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white
[kotlin-url]: https://kotlinlang.org/
[compose-shield]: https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white
[compose-url]: https://developer.android.com/compose
[swift-shield]: https://img.shields.io/badge/SwiftUI-F05138?style=for-the-badge&logo=swift&logoColor=white
[swift-url]: https://developer.apple.com/xcode/swiftui/
