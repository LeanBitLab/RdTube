### 💖 Support Our Work

As an open-source, community-funded project, we operate on a very limited budget. If RdTube helps you daily, please consider supporting us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org). Sharing RdTube with friends and family makes a huge difference!

## RdTube 1.3.1

---

### Fixed
- **Background Playback**: The video resumes when you return to the app. Before, it stayed paused after Home. A video you paused yourself stays paused.
- **TV Long Press**: Long-press OK opens the player panel on remotes that send one long-press event instead of repeating the key.
- **Update Checks**: A failed automatic check is logged and tried again after 6 hours, not on every launch.

### Maintenance
- **Downloads**: Audio links in a video manifest must use https, otherwise the download falls back to video only.
- **Preferences**: One shared name for the app's settings file.

---

### Downloads

| File | Description | Architecture |
| :--- | :--- | :---: |
| **`app-release.apk`** | Release APK for RdTube v1.3.1 | Universal (arm64-v8a, armeabi-v7a, x86_64) |
