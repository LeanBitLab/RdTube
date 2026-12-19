### 💖 Support Our Work

As an open-source, community-funded project, we operate on a very limited budget. If RdTube helps you daily, please consider supporting us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org). Sharing RdTube with friends and family makes a huge difference!

## RdTube 1.1.1

---

### Added
- **Support Dialog (#36)**: A support dialog shows once after an update, with QR codes on TV and buttons on phone. TV Settings also has a Support entry.
- **Play and Pause Keys on TV**: The player now responds to the Play and Pause remote keys.

### Changed
- **TV Pairing**: Each pairing connection uses its own thread with a 3 second read timeout, and only the first valid session is accepted. The pairing dialog warns you to continue only when pairing was started on your own TV.
- **Home Feed Polish**: Smaller top gap, a 300 ms thumbnail fade, and larger duration and subreddit text on TV cards.
- **Search Header**: The header slides slower and settles fully hidden or shown when you let go.

### Fixed
- **TV Resume**: OK and play/pause keys resume a paused video while the overlay is visible.
- **Search Header Clipping**: The collapsing header now hides completely.
- **Downloads**: RdTube now tells you when the audio track could not be saved and deletes partial audio files.

---

### Downloads

| File | Description | Architecture |
| :--- | :--- | :---: |
| **`app-release.apk`** | Release APK for RdTube v1.1.1 | Universal (arm64-v8a, armeabi-v7a, x86_64) |
