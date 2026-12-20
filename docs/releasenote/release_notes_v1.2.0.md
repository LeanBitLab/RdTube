### 💖 Support Our Work

As an open-source, community-funded project, we operate on a very limited budget. If RdTube helps you daily, please consider supporting us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org). Sharing RdTube with friends and family makes a huge difference!

## RdTube 1.2.0

---

### Added
- **In-App Updates (#37)**: RdTube checks GitHub Releases once a day and when you tap **Check for updates** in About. A newer version shows its release notes, downloads in the app with progress and opens the system installer. This adds the install packages permission.
- **Media Types (#38)**: A new setting lets feeds show Videos, GIFs & Videos (the default) or All. All adds still-image posts, which open in a new image page with title, comments and share. Galleries and GIF files without a video version are skipped.
- **TV Player Buttons**: Prev and Next buttons in the player. Down opens the controls and lands on Next.

### Changed
- **TV Player Keys**: Left and Right seek and OK plays or pauses, with the controls shown or hidden. Up and Down no longer change video in one state and move focus in the other.
- **TV Side Rail**: The rail shows icons only and opens with labels when it has focus. Moving left from the grid lands on the open tab.
- **Support Dialog**: It shows once after every update, without a "Never show again" option. QR codes shrink to fit short screens.
- **TV Gesture Guide**: The first-run gesture guide no longer shows on TV.

### Fixed
- **TV Grid**: The focused card's zoom no longer enlarges its focus area, so the grid does not scroll to fit it.

---

### Downloads

| File | Description | Architecture |
| :--- | :--- | :---: |
| **`app-release.apk`** | Release APK for RdTube v1.2.0 | Universal (arm64-v8a, armeabi-v7a, x86_64) |
