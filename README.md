<a id="readme-top"></a>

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
    <li>
      <a href="#getting-started">Getting Started</a>
      <ul>
        <li><a href="#prerequisites">Prerequisites</a></li>
        <li><a href="#installation">Installation</a></li>
      </ul>
    </li>
    <li><a href="#usage">Usage</a></li>
    <li><a href="#building-and-signing">Building And Signing</a></li>
    <li><a href="#roadmap">Roadmap</a></li>
    <li><a href="#contributing">Contributing</a></li>
    <li><a href="#license">License</a></li>
    <li><a href="#contact">Contact</a></li>
    <li><a href="#acknowledgments">Acknowledgments</a></li>
  </ol>
</details>

## About The Project

A proper native remote for the HTP-1 — volume, inputs, upmixers, Dirac Live slots, and the settings
you actually reach for — on the phone or tablet that is already in your hand.

The processor has a capable web interface, and this is not a replacement for it. It is for the
things a native app does better: launching instantly, feeling like the rest of your phone, and
staying out of the way.

<p align="right">(<a href="#readme-top">back to top</a>)</p>

### How It Connects

The app talks **directly to your processor on your own network**, over the same local control
connection the built-in web interface uses. No account, no
cloud, no server — nothing sits between your phone and the processor, and the app works with
stock firmware 2.1.2 or above from day one (earlier versions of the firmware are likely able to be controlled as well, though the auto-find feature requires 
 >2.1.2 and functionality has not been tested against older firmware versions).


<p align="right">(<a href="#readme-top">back to top</a>)</p>

### Architecture

Shared logic in Kotlin, native interface on each platform.

```
shared/       Kotlin Multiplatform — the protocol client, connection handling,
              state, and reconnection logic
androidApp/   Jetpack Compose interface
iosApp/       SwiftUI interface, using the shared framework
```

Writing the protocol and connection handling once avoids the two implementations drifting apart,
while each platform keeps an interface that belongs on it.

<p align="right">(<a href="#readme-top">back to top</a>)</p>

### Built With

[![Kotlin][kotlin-shield]][kotlin-url]
[![Jetpack Compose][compose-shield]][compose-url]
[![Swift][swift-shield]][swift-url]

<p align="right">(<a href="#readme-top">back to top</a>)</p>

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
./gradlew :androidApp:assembleDebug   # debug APK → androidApp/build/outputs/apk/debug/
```

The shared core is fully unit-tested against a scripted device double, so everything except the
final on-hardware pass works without an HTP-1 on the network.

<p align="right">(<a href="#readme-top">back to top</a>)</p>

## Usage

<!-- TODO: screenshots and a walkthrough of pairing and everyday use -->

<p align="right">(<a href="#readme-top">back to top</a>)</p>

## Building And Signing

Everything needed to **build and run** this app is in the repository. Everything needed to **publish
it to a store** deliberately is not.

Signing keys, store credentials, and service tokens are excluded by `.gitignore` and supplied at
build time. Template files (`key.properties.example`, `local.properties.example`) show what is
expected without containing anything sensitive.

As a result, **forks and pull requests build unsigned by design**. That is the intended behavior,
not a misconfiguration: it means anyone can build and test the app without needing credentials, and
a pull request can never reach one.

<p align="right">(<a href="#readme-top">back to top</a>)</p>

## Roadmap

- [x] Project scaffold (Kotlin Multiplatform, Gradle, CI)
- [x] Protocol client and connection handling in shared code, fully unit-tested
- [x] iOS app: remote, sound controls, Dirac, Bass EQ catalog, discovery
- [x] Android app, mirroring the iOS feature set
- [ ] App Store release (in progress)
- [ ] Google Play release (in progress)

See the [open issues](https://github.com/htp1-app/htp1-native-controller/issues) for the current list.

<p align="right">(<a href="#readme-top">back to top</a>)</p>

## Contributing

Contributions are welcome.

1. Fork the project
2. Create your branch (`git checkout -b feature/input-picker`)
3. Commit your change (`git commit -m 'Add input picker'`)
4. Push to the branch (`git push origin feature/input-picker`)
5. Open a pull request

Never commit signing keys, store credentials, or tokens.

<p align="right">(<a href="#readme-top">back to top</a>)</p>

## License

Distributed under the Apache License 2.0. See [`LICENSE`](LICENSE) for details.

<p align="right">(<a href="#readme-top">back to top</a>)</p>

## Contact

Project home: [https://github.com/htp1-app](https://github.com/htp1-app)

Questions and discussion: [open an issue](https://github.com/htp1-app/htp1-native-controller/issues)

<p align="right">(<a href="#readme-top">back to top</a>)</p>

## Acknowledgments

- The HTP-1 core team, for the processor and its firmware
- The HTP-1 owners' community
- [Best-README-Template](https://github.com/othneildrew/Best-README-Template)

<p align="right">(<a href="#readme-top">back to top</a>)</p>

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
