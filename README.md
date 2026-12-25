**English** | [Português (Brasil)](docs/README.pt-BR.md)

# WaEnhancer Neo

[![CI](https://github.com/yadavnikhil03/WaEnhancer-Neo/actions/workflows/ci.yml/badge.svg)](https://github.com/yadavnikhil03/WaEnhancer-Neo/actions/workflows/ci.yml)
[![License: GPL v3](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)

An Xposed module that adds privacy, media and customization options to WhatsApp and WhatsApp Business.

> [!NOTE]
> **This is an unofficial fork.** The original project is [**WaEnhancer**](https://github.com/Waenhancer-Dev/WaEnhancer), created by [**Dev4Mod**](https://github.com/Dev4Mod) and its contributors. Neo reworks the settings app; the module itself is their work. See [Credits](#credits).

> [!WARNING]
> For educational use. Modifying WhatsApp can get your account banned. Use it at your own risk.

## What Neo changes

- **Home screen** shows whether the module, WhatsApp and WhatsApp Business are working, with a Restart or Open button for each.
- **Quick settings** put the most used privacy switches on the first screen.
- **Search** covers every setting and accepts words in any order.
- **Settings lists** are grouped and show the selected option without opening it.
- **Restart WhatsApp** is in the toolbar on every tab.
- **Reset** asks for confirmation, and importing an unrelated file no longer wipes your settings.

## Requirements

- A rooted device with Android 9 or newer
- [Vector](https://github.com/JingMatrix/Vector/releases) or [LSPosed](https://lsposed.org/)
- WhatsApp or WhatsApp Business 2.26.46 to 2.27.1

The app's home screen lists the exact versions supported by your build.

## Install

1. Download the APK from [Releases](https://github.com/yadavnikhil03/WaEnhancer-Neo/releases). If there is no release yet, open the latest successful [CI run](https://github.com/yadavnikhil03/WaEnhancer-Neo/actions/workflows/ci.yml) and download its debug APKs.
2. Install it. If the original WaEnhancer is installed, export your settings and uninstall it first: both use the same package name.
3. In Vector or LSPosed, enable the module for WhatsApp **and the System Framework**.
4. Reboot, open WhatsApp, then open the module. The home screen should show WhatsApp with a green check.

**Not connecting?** Run **Root Diagnostics** on the home screen. It checks for SELinux problems, the Magisk DenyList and Hide My App List.

## Features

| Area | Examples |
| --- | --- |
| **Privacy** | Hide blue ticks, typing, recording and status views; freeze last seen; per-contact privacy; call blocking |
| **Messages** | Keep deleted messages, show edit history, remove the forward limit, double tap to react, Google Translate |
| **Media** | Download statuses and view once media, HD photos and videos, voice message transcription, call recording |
| **Home screen** | Separate groups, chat filters, Instagram-style status, toolbar button order, hide tabs |
| **Customization** | Colors, chat bubbles, wallpaper, CSS themes, DPI, floating bottom bar |

To write your own CSS theme, see [Theme.md](Theme.md).

## Build

You need **JDK 21** and the Android SDK. Gradle downloads the NDK and CMake once the SDK licenses are accepted.

```bash
git clone --recursive https://github.com/yadavnikhil03/WaEnhancer-Neo.git
cd WaEnhancer-Neo
./gradlew assembleWhatsappDebug    # or assembleBusinessDebug
./gradlew testWhatsappDebugUnitTest
```

If you cloned without `--recursive`, run `git submodule update --init --recursive`.

## CI and releases

| Workflow | Runs | Does |
| --- | --- | --- |
| `ci.yml` | Every push to `master` or `dev`, and every pull request | Unit tests and debug APKs for both variants |
| `release.yml` | Manually, from the Actions tab | Unit tests, signed APKs and a GitHub release with `changelog.txt` as its notes |
| `lsposed.yml` | Original project only | Publishes to the LSPosed module repository |

Set these repository secrets before your first release. Without them the APKs get a temporary key and users have to uninstall before every update.

| Secret | Value |
| --- | --- |
| `KEY_STORE` | Your `.jks` keystore, base64 encoded |
| `KEY_STORE_PASSWORD` | Keystore password |
| `ALIAS` | Key alias |
| `KEY_PASSWORD` | Key password |
| `BOT_TOKEN`, `CHANNEL_ID` | Optional, to announce releases on Telegram |

## Credits

WaEnhancer Neo exists because of the original project:

- **[Dev4Mod](https://github.com/Dev4Mod)**, creator of [WaEnhancer](https://github.com/Waenhancer-Dev/WaEnhancer)
- **[All WaEnhancer contributors](https://github.com/Waenhancer-Dev/WaEnhancer/graphs/contributors)**, including frknkrc44, mubashardev, masbentoooredoo, zhongerxll and BryanGIG
- **[chiteroman](https://github.com/chiteroman)** for Bootloader Spoofer
- **[LSPosed](https://github.com/LSPosed)** for the framework core patch
- **[rhunk](https://github.com/rhunk)** for the bridge client and server

If the module is useful to you, please star the [original repository](https://github.com/Waenhancer-Dev/WaEnhancer) too. Report problems with Neo [here](https://github.com/yadavnikhil03/WaEnhancer-Neo/issues), not to the original developers.

## Legal

- This repository contains no WhatsApp or Meta source code and distributes no WhatsApp APKs, modified or not. The APKs here are only the Xposed module.
- It does not unlock paid features, and it does not break or weaken WhatsApp's encryption or servers.
- Changes happen in memory on your own device. The WhatsApp app itself is not altered.
- This project is not affiliated with WhatsApp or Meta. You are responsible for how you use it.

## License

[GPL-3.0](LICENSE), the same as the original project. Forks and derivative works must also publish their source under GPL-3.0.
