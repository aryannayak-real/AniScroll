# Changelog

## [Unreleased]

### Fixed

- About: the Website link now opens the official AniScroll website.
- Security: the novel reader now enforces the app lock when the app returns to the foreground.
- Novel library: fixed the startup splash delay, duplicate toolbar counts, search by author/folder, and blank zero-result search screens.
- Anime downloads: downloaded episode folders now follow episode title and scanlator changes during source sync, and the anime download cache is invalidated with the regular download cache.
- Updater: canceling an update now stops the active download and clears the correct notification.
- Statistics: the Anime and Novels tabs now exclude manga reading history from their graphs and streaks, so each tab reflects only its own activity.
- Statistics: the All tab now calculates average reading speed from manga and novel reading time only, excluding anime watch time.
- Player: scrubbing the seek bar while paused no longer records elapsed time as anime watch time.

## [1.2.1] - 2026-12-16

### Added

- Profile: added a compact "My Profile" entry to the More screen and a separate profile page showing the existing AniScroll ID, with copy support and a local-identity note.
- Statistics: added a "Total time spent" card that shows the cumulative all-time reading time, independent of the selected day, week, month, or year. Long durations are shown in days and hours, so 28 hours appears as "1 day 4 hours" instead of "28 hours".
- Statistics: added an Anime tab with total watch time, anime and episode counts, completed anime, watch streak, a watch-time graph by day, week, month, or year, and per-anime breakdowns with cover art, last-watched dates, and watch time.
- Statistics: the All tab now includes anime watch time, anime library and completion counts, and watched episodes alongside manga and novel activity.
- Player: anime playback now records actual watch time, excluding pauses and long buffering gaps, so statistics stay accurate going forward.

### Fixed

- The app logo on the More and About screens is now clipped to a circle, so its square black background no longer appears in light mode.
- Profile: the More and Profile screens now share the same identity state, persistence failures are shown accurately, and the Profile screen handles Scaffold insets correctly.
- Chat: a failed send now leaves the composer text in place so it can be retried without retyping.
- Anime extensions: incognito mode now applies to playback, history, progress, sync, and Discord RPC for the selected extension.
- Online novel extensions: chapter images with relative, protocol-relative, or lazy-loaded URLs now resolve correctly, using the extension's referer and user agent when available.
- Background services: downloads, OCR, extension installation, and Discord RPC now handle Android's `dataSync` foreground-service timeout and start failures without crashing.
- Extension installation: an install that cannot open the system confirmation screen now fails cleanly instead of crashing the app, its pending installer session is released, and a cancelled install can no longer disturb the next extension in the queue.

## [1.2.0] - 2026-12-05

### Added

- Chat message reporting from any message, with a reason picker, optional details, confirmation, duplicate-report protection, and a success notice.
- A first-time chat welcome and rules screen with a Continue button. The acknowledgement is remembered on the device.

### Changed

- Redesigned the chat screen with a cleaner top bar, room description, connection and AniScroll ID pills, custom room switcher, avatars, grouped message bubbles, date dividers, compact message actions, an improved empty state, and a rounded composer.

### Fixed

- Report submission now uses the correct RPC parameters and supports reporting messages, users, or rooms.
- Consecutive messages and date dividers now group consistently in the chat timeline.

## [1.1.12] - 2026-12-04

### Added

- Full-screen AniScroll Chat, opened from the Library top bar. It uses the existing visible AniScroll ID and account-free anonymous authentication, with room switching, history, realtime messages, and deletion of your own messages.

### Fixed

- Chat no longer leaves a large blank gap or jumps awkwardly when the on-screen keyboard opens. The composer stays above the keyboard and the latest messages remain visible.
- Chat now removes its realtime channel and closes the websocket when you leave the screen, preventing background CPU, battery, and connection overhead after exiting chat.

## [1.1.11] - 2026-11-30

### Fixed

- Novel reader HUD now closes on a second center tap, when tapping the page, or when reading resumes. Tapping text while the HUD is open no longer selects a word instead of dismissing it.
- Long-strip reading progress now uses the scroll position instead of walking every text node each second, reducing scroll jank in continuous mode.

## [1.1.10] - 2026-11-29

### Fixed

- Fixed Extensions and Anime Extensions crashing when duplicate repository entries produced repeated list keys. Entries are now deduplicated before rendering, and list keys use stable package/signature identities instead of object hash codes.
- Extension update checks now require the available package signature to match the installed extension, so a same-named package from another store cannot trigger an unsafe update prompt.
- Legacy extension store URLs ending in `/index.pb` now fall back to the sibling `repo.json` when the old index is unavailable, repairing stores such as the stale `yuzono/manga-repo` URL during refresh.
- GitHub Actions builds and tests now retry transient Maven Central HTTP 429 dependency failures instead of failing immediately.

## [1.1.9] - 2026-11-29

### Fixed

- Restored installing LNReader novel plugins whose repository index does not provide SHA-256 checksums. Repositories that provide checksums are still verified, and checksum-less HTTPS plugins are pinned on first install.
- Fixed novel extension repository URLs gaining an extra `/index.min.json`, including existing saved repositories and the copy action.

## [1.1.6] - 2026-11-22

### Added

- Optional password-protected backups using AES-256-GCM with PBKDF2 key derivation. Legacy unencrypted backups remain readable.
- Password entry when restoring encrypted backups.
- Dedicated unit-test workflow for pull requests, pushes to `main`, and manual runs.

### Security

- Novel source plugins are now verified against repository-provided SHA-256 checksums; unverified remote JavaScript is refused.
- Hardened reader and dictionary WebViews by disabling universal file-origin access and restricting mixed content.
- Release builds now trust only system certificate authorities; debug builds may still trust user-installed CAs for local proxies.
- Enabled WebView Safe Browsing.
- Exported video player intents now validate media URI schemes and readability, and restrict YouTube links to trusted hosts.
- Removed the non-functional “Encrypt database” setting.

### Fixed

- Startup no longer blocks the first frame on novel and dictionary directory migrations.
- Download workers no longer block on synchronous WorkManager queries.
- Resumed downloads now detect mismatched `Content-Range` offsets and incomplete files.
- Restore validation now runs off the main thread.
- Backup and restore fail closed if an encryption password expired before the worker started, instead of silently falling back to plaintext.

### Changed

- Aligned the SQLDelight dialect version with the runtime.

## [1.1.7] - 2026-11-22

### Changed

- Replaced the legacy app icon with the new AniScroll logo across the launcher, splash screen, in-app header, widgets, and notifications.

## [Unreleased]

## [1.1.8] - 2026-11-25

### Added

- Online dictionary fallback when no offline dictionary is imported: Jisho/JMdict for Japanese and Wiktionary for Chinese, Korean, and other languages. Offline ZIP dictionary imports remain available.
- Simplified Chinese lookups follow the traditional form on Wiktionary when a page only contains a character redirect.
