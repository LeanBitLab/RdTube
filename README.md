# RdTube

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/rdtube_banner_dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/images/rdtube_banner_light.svg">
  <img alt="RdTube Banner" src="docs/images/rdtube_banner_light.svg">
</picture>

<div align="center">

[![Latest Release](https://img.shields.io/github/v/release/LeanBitLab/RdTube?style=flat-square&color=4f46e5&label=Release)](https://github.com/LeanBitLab/RdTube/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/LeanBitLab/RdTube/total?style=flat-square&color=059669&label=Downloads)](https://github.com/LeanBitLab/RdTube/releases)
[![Stars](https://img.shields.io/github/stars/LeanBitLab/RdTube?style=flat-square&color=dc2626&label=Stars)](https://github.com/LeanBitLab/RdTube/stargazers)
[![License: GPL v3](https://img.shields.io/badge/License-GPL_v3-blue.svg?style=flat-square)](https://www.gnu.org/licenses/gpl-3.0)
[![Sponsor](https://img.shields.io/badge/Sponsor-LeanBitLab-db2777?style=flat-square&logo=githubsponsors&logoColor=white)](https://github.com/sponsors/LeanBitLab)
[![Donate on Open Collective](https://img.shields.io/badge/Donate-Open_Collective-1f6feb?style=flat-square&logo=opencollective&logoColor=white)](https://opencollective.com/leanbitlab-org)

**A private, fast and sleek open-source video client for Reddit.**<br>
Built with Media3 ExoPlayer and Jetpack Compose. OLED pitch black, feed prefetching and zero tracking.

[Download](#download) • [Features](#features) • [Setup](#setup) • [More LeanBitLab apps](#more-leanbitlab-apps) • [Support](#support)

</div>

<p align="center">
  <img src="docs/images/R1.png" width="18%" alt="Subreddit feed"/>
  <img src="docs/images/R2.png" width="18%" alt="Video player"/>
  <img src="docs/images/R3.png" width="18%" alt="Watch history"/>
  <img src="docs/images/R4.png" width="18%" alt="Feed sorting"/>
  <img src="docs/images/R5.png" width="18%" alt="About and socials"/>
</p>

<p align="center">
  <img src="docs/images/TV1.png" width="24%" alt="Android TV video grid"/>
  <img src="docs/images/TV2.png" width="24%" alt="Android TV paused player"/>
  <img src="docs/images/TV3.png" width="24%" alt="Android TV player options"/>
  <img src="docs/images/TV4.png" width="24%" alt="Android TV subreddit search"/>
</p>

## Why RdTube

- **Private by design**: liked videos, watch history and subscriptions stay strictly on your device with zero telemetry.
- **Fast video playback**: hardware-accelerated Media3 ExoPlayer playback with configurable background feed prefetching.
- **Tactile gestures**: vertical edge sliders for brightness and volume, double-tap seeking and horizontal swipe actions.
- **Search and discovery**: real-time video search filters, unified search history and multi-subreddit feeds.
- **Anonymous or signed in**: browse out of the box with zero registration, or sign in with read-only Reddit OAuth to unlock restricted feeds.
- **Android TV ready**: a TV home screen with a side rail, a remote friendly player with side panels and QR codes for sign-in and support.

## Download

<table border="0">
  <tr>
    <td align="center"><a href="https://github.com/LeanBitLab/RdTube/releases/latest"><img alt="Get it on GitHub" src="docs/images/get-it-on-github.png" height="70"></a></td>
    <td align="center"><a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/LeanBitLab/RdTube"><img alt="Get it on Obtainium" src="docs/images/get-it-on-obtainium.png" height="48"></a></td>
  </tr>
</table>

One universal APK (`app-release.apk`) for all devices. Requires Android 7.0+.

## Features

| Area | Highlights |
| :--- | :--- |
| **Video playback** | Hardware-accelerated Media3 ExoPlayer; configurable feed prefetching; source preview thumbnails; MP4 export with audio; loop, auto-advance, speed (0.5x to 2.0x) and mute controls; persistent rotation lock |
| **Gestures & navigation** | Vertical edge sliders for brightness and volume; double-tap seeking (10s); swipe to like or dismiss with haptics; 5-slot floating dock; sequential back stack |
| **Search & discovery** | Top search bar; subreddits and videos tabs; real-time filters (Relevance, Hot, Top, New, Comments); unified search history; multi-subreddit feed sorting |
| **Privacy & data** | Strictly local library for likes, history and subscriptions; instant history clearing via StateFlow; zero tracking or external sync. GIFs in comments load from GIPHY |
| **Reddit access** | Zero-setup anonymous guest browsing; optional 1-tap read-only OAuth for unrestricted and NSFW feeds; optional developer API key overrides |
| **Comments** | Account-free discussion bottom sheet (side panel on TV); top comments; post metadata with author and score badges |
| **Android TV** | Home grid with a side rail that shows icons until focused; pause and press Left for player options (speed, quality, comments, open subreddit and more); quality, sort and comments in side panels; TV settings; sign in by scanning a QR code with your phone |
| **Media types** | Choose Videos, GIFs & Videos, or All (adds still images with a built-in image page) under **Settings → Feed & Media** on TV and the Settings page on phone |
| **Updates** | Checks GitHub Releases once a day and on demand (**About → Check for updates**); downloads in the app and opens the system installer |
| **Look & feel** | Pitch black OLED theme; auto-mute NSFW videos; thumbnail quality settings with 1-tap cache clear; tactile haptics |

## Setup

RdTube works immediately out of the box with zero setup and no account required. Signing in via Reddit OAuth is optional and unlocks unrestricted subreddits.

| Mode | Access | Settings screen |
| :--- | :--- | :--- |
| **Guest** (default) | Standard and SFW feeds, shared guest quota | None (ready out of the box) |
| **Signed In (OAuth)** | Unrestricted and NSFW feeds, dedicated user quota (100 req/min) | **Settings → Reddit Account & API Keys → Connect Reddit Account (1-Tap)** |
| **Developer Overrides** | Custom Client ID, User Agent and Redirect URI | **Settings → Reddit Account & API Keys → Enable Overrides** |

<details>
<summary><b>Reddit API notes and developer overrides</b></summary>

- **Reddit app restrictions**: direct OAuth app creation on `reddit.com/prefs/apps` is restricted by Reddit Developer Terms. Out of the box, RdTube requires no personal Client ID.
- **Developer overrides**: if you hold an approved Reddit developer application, toggle on **Enable Overrides** under **Settings → Reddit Account & API Keys** to configure your personal Client ID, User Agent and Redirect URI.
- **Account safety**: authentication uses official read-only scopes (`identity`, `read`, `mysubreddits`) in your browser. Passwords are never handled or stored by RdTube.

</details>

<details>
<summary><b>Building from source</b></summary>

Prerequisites: Android Studio, JDK 17+, Android SDK API 36 (min API 24).

```bash
git clone https://github.com/LeanBitLab/RdTube.git
cd RdTube
./gradlew assembleRelease
```

</details>

## More LeanBitLab apps

| App | What it is |
| :--- | :--- |
| [L2TvLauncher](https://github.com/LeanBitLab/L2TvLauncher) | Ultra-lightweight Android TV launcher, fully in Kotlin |
| [LeanFiles](https://github.com/LeanBitLab/LeanFiles) | Fast, ultra-lightweight offline file manager for Android |
| [LeanType](https://github.com/LeanBitLab/LeanType) | Private, smart and customizable keyboard with AI, voice and offline options |
| [LtvLauncher](https://github.com/leanbitlab-org/LtvLauncher) | Fast, private and ad-free launcher for Android TV |
| [Lwidget](https://github.com/LeanBitLab/Lwidget) | Material You information widget with no internet permission |

See [all LeanBitLab projects](https://github.com/LeanBitLab#-android-apps).

## Community

[Issues](https://github.com/LeanBitLab/RdTube/issues)

<p align="center">
  <a href="https://discord.gg/StrXS7PZqm"><img src="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-discord.svg" alt="Discord"></a>
  &nbsp;
  <a href="https://t.me/LeanBitLab"><img src="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-telegram.svg" alt="Telegram"></a>
  &nbsp;
  <a href="https://www.youtube.com/@LeanBitLab"><img src="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-youtube.svg" alt="YouTube"></a>
  &nbsp;
  <a href="https://www.reddit.com/r/LeanBitLab_/"><img src="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-reddit.svg" alt="Reddit"></a>
  &nbsp;
  <a href="https://x.com/LeanBitLab"><picture><source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-x-dark.svg"><img src="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-x-light.svg" alt="X (Twitter)"></picture></a>
</p>

## Support

RdTube is community-funded. If it improves your daily video browsing, consider backing development on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org).

## Credits and license

Inspired by [Continuum](https://github.com/alien-m/continuum) by alien-m, built with [Media3 ExoPlayer](https://github.com/androidx/media) and [Jetpack Compose](https://developer.android.com/jetpack/compose). Thanks to all [contributors](https://github.com/LeanBitLab/RdTube/graphs/contributors).

Licensed under [GPL-3.0](LICENSE).
