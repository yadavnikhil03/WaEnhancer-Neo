**English** | [Português (Brasil)](docs/README.pt-BR.md)

<a href="https://yadavnikhil03.github.io/WaEnhancer-Neo/"><img src="website/img/social.png" alt="WaEnhancer Neo: more control over WhatsApp"></a>

# WaEnhancer Neo

[![CI](https://github.com/yadavnikhil03/WaEnhancer-Neo/actions/workflows/ci.yml/badge.svg)](https://github.com/yadavnikhil03/WaEnhancer-Neo/actions/workflows/ci.yml)
[![Website](https://github.com/yadavnikhil03/WaEnhancer-Neo/actions/workflows/website.yml/badge.svg)](https://yadavnikhil03.github.io/WaEnhancer-Neo/)
[![License: GPL v3](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)

An open-source Xposed module that adds privacy, message, media and theme settings to WhatsApp and WhatsApp Business. It hooks the official app at runtime, so there is no modified WhatsApp APK.

**[Website](https://yadavnikhil03.github.io/WaEnhancer-Neo/)** · **[All settings](https://yadavnikhil03.github.io/WaEnhancer-Neo/#settings)** · **[Install](#install)** · **[Development](#development)** · **[Theme guide](Theme.md)** · **[XDA thread](https://xdaforums.com/t/mod-xposed-9-waenhancer-neo-1-0-0-waenhancer-fork-with-a-redesigned-app-and-voice-transcription.4815142/)**

> [!WARNING]
> Modifying WhatsApp can get your account banned. Use it at your own risk.

<a href="https://github.com/yadavnikhil03/WaEnhancer-Neo/releases"><img src="https://raw.githubusercontent.com/yadavnikhil03/WaEnhancer-Neo/stats/downloads.svg" alt="Total downloads over time, from GitHub and the LSPosed module repository"></a>

## Features

| Area | Examples |
| --- | --- |
| **Privacy** | Hide blue ticks, typing, recording and status views; freeze last seen; per-contact privacy; call blocking |
| **Messages** | Keep messages deleted by others or by you, search and restore them, show edit history with changes highlighted, remove the forward limit, double tap to react, Google Translate |
| **Media** | Download statuses and view once media, HD photos and videos, voice message transcription, dictation, call recording |
| **Home screen** | Switch between chats and groups in the title bar, separate business chats, chat filters, remove Meta AI, Instagram-style status, toolbar button order, hide tabs |
| **Customization** | Looks that change everything in one tap, such as iOS 27 or Material You; colors, chat bubbles, wallpaper, CSS themes, DPI, floating glass bottom bar |

| Home | Privacy | Looks | Search |
| --- | --- | --- | --- |
| <img src="website/img/home.webp" alt="Home tab" width="190"> | <img src="website/img/privacy.webp" alt="Privacy tab in the light theme" width="190"> | <img src="website/img/looks.webp" alt="Looks for WhatsApp in the Customize tab" width="190"> | <img src="website/img/search.webp" alt="Settings search" width="190"> |

Guides: [install and fix problems](https://yadavnikhil03.github.io/WaEnhancer-Neo/install/) · [hide blue ticks](https://yadavnikhil03.github.io/WaEnhancer-Neo/hide-blue-ticks/) · [keep deleted messages](https://yadavnikhil03.github.io/WaEnhancer-Neo/deleted-messages/) · [transcribe voice messages](https://yadavnikhil03.github.io/WaEnhancer-Neo/transcribe-voice-messages/) · [CSS themes](https://yadavnikhil03.github.io/WaEnhancer-Neo/themes/)

## Install

**Requirements:** a rooted device with Android 9 or newer, [Vector](https://github.com/JingMatrix/Vector/releases) or [LSPosed](https://lsposed.org/), and WhatsApp or WhatsApp Business 2.26.46 to 2.27.1.

1. Download the APK from [Releases](https://github.com/yadavnikhil03/WaEnhancer-Neo/releases).
2. If the original WaEnhancer or Neo 1.7.2 is installed, export your settings and uninstall it. Neo now has its own package name, `io.github.yadavnikhil03.neo`, so it installs as a new app. Two versions must not be active in WhatsApp at once. If you use Hide My App List, allow the new name for WhatsApp there.
3. Install the APK and enable the module for WhatsApp **and the System Framework**.
4. Reboot, open WhatsApp, then open the module. WhatsApp should have a green check.

Not connecting? Run **Root Diagnostics** on the home tab. It checks SELinux policy, the Magisk DenyList and Hide My App List.

<details>
<summary>Verify a download</summary>

Run `apksigner verify --print-certs <file>.apk` and compare the certificate. It prints the same value in lowercase without colons.

```text
SHA-256: 5D:C6:9C:0D:7F:A2:98:68:5A:38:45:80:C2:C6:F4:3D:A2:D0:08:1F:13:C4:A2:7D:6A:19:EF:65:09:98:90:15
```

</details>

## Questions

**Is WaEnhancer Neo a modified WhatsApp?** No. It is a module that changes the official app while it runs.

**Does it need root?** Yes. Only rooted phones with Vector or LSPosed are supported.

**Can my account be banned?** Yes, it is possible. Don't use it on an account you cannot afford to lose.

**Is it free?** Yes. It is free and open source under GPL-3.0.

**How is it different from WaEnhancer and WaEnhancer X?** Neo is a separately maintained fork of WaEnhancer with a redesigned app, its own fixes and its own releases. WaEnhancer X is a different project. [Compare the three](https://yadavnikhil03.github.io/WaEnhancer-Neo/waenhancer-vs-neo/).

**Are any features paid?** No. There is no Pro version, no license key and no login, and you can build the complete app from this repository.

## Development

You need JDK 21 and the Android SDK.

```bash
git clone --recursive https://github.com/yadavnikhil03/WaEnhancer-Neo.git
cd WaEnhancer-Neo
./gradlew assembleWhatsappDebug
```

To contribute, fork the repository, branch from `master` and open a pull request with a single change. Say which WhatsApp and Android versions you tested on.

## Credits

WaEnhancer Neo is developed and maintained independently by [yadavnikhil03](https://github.com/yadavnikhil03) and its [contributors](https://github.com/yadavnikhil03/WaEnhancer-Neo/graphs/contributors). Report problems in [this repository](https://github.com/yadavnikhil03/WaEnhancer-Neo/issues), and ask questions in the [XDA thread](https://xdaforums.com/t/mod-xposed-9-waenhancer-neo-1-0-0-waenhancer-fork-with-a-redesigned-app-and-voice-transcription.4815142/).

It started from [WaEnhancer](https://github.com/Waenhancer-Dev/WaEnhancer) by [Dev4Mod](https://github.com/Dev4Mod) and its contributors, and much of the module is their work.

The edited message comparison is adapted from [WaEnhancerX](https://github.com/WaEnhancerX/WaEnhancer), © Mubashar Dev and the WaEnhancerX Organization, under the [Apache License 2.0](licenses/Apache-2.0.txt). Voice dictation, parallel downloads, custom time formats and custom transcription servers are based on its ideas.

Thanks also to [chiteroman](https://github.com/chiteroman) (Bootloader Spoofer), [LSPosed](https://github.com/LSPosed) (framework core patch) and [rhunk](https://github.com/rhunk) (bridge client and server).

## License and legal

[GPL-3.0](LICENSE), the same as the original project. Derivative works must also publish their source under GPL-3.0.

The app uses the [Inter Tight](https://github.com/rsms/inter-tight) font, under the [SIL Open Font License 1.1](licenses/OFL-1.1.txt).

This repository contains no WhatsApp or Meta source code and distributes no WhatsApp APKs. The module does not unlock paid features or weaken WhatsApp's encryption. The project is not affiliated with WhatsApp or Meta.
