### 💖 Support Our Work

As an open-source, community-funded project, we operate on a very limited budget. If RdTube helps you daily, please consider supporting us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org). Sharing RdTube with friends and family makes a huge difference!

## RdTube 1.3.8

---

### Added
- **Images**: Like and Hide on phone image posts, and Subscribe in the TV image options.

### Changed
- **Thumbnails**: The memory cache has a size limit set by the device, and images are decoded to fit their card.
- **Buffering**: Video buffers grow after playback stalls and shrink again once playback is smooth.
- **Rate Limits**: Requests slow down when Reddit reports that few are left.
- **TV Back**: Leaving the app takes two presses, as on phone.

### Fixed
- **Paging**: Lists stop loading at the end, wait after a failed load, and no longer remember a failed search as empty.
- **Playback**: A video can be retried after an error, and a late link no longer unmutes it or starts it in the background.
- **Feed**: A feed refresh no longer swaps the video being watched.
- **TV Panels**: Back closes the side panels on TVs below Android 13.
- **TV Focus**: Infinite scroll and remote focus work after leaving a subreddit, and in Library and Search.

---

### Downloads

| File | Description | Architecture |
| :--- | :--- | :---: |
| **`app-release.apk`** | Release APK for RdTube v1.3.8 | Universal (arm64-v8a, armeabi-v7a, x86_64) |
