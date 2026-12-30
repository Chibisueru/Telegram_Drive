# Telegram Drive

[<img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="54">](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/Chibisueru/Telegram_Drive)
[<img src="https://fdroid.gitlab.io/artwork/badge/get-it-on.png" alt="Get it on F-Droid" height="54">](https://flutterhex.com/fdroid/repo?fingerprint=EE6FEF6EC23445861EC0107227437107D6BDE2D4D4A6F69C238A873F0AE85205)

The F-Droid button adds my repo, `https://flutterhex.com/fdroid/repo` (fingerprint `EE6FEF6EC23445861EC0107227437107D6BDE2D4D4A6F69C238A873F0AE85205`), which has all my Android apps. Both get you updates automatically.

A cloud-drive app for **Android, Linux and Windows** (Material 3, Jetpack Compose / Compose
for Desktop) that stores your files in a private channel in your own Telegram account, so
storage costs nothing. Phones and computers signed in to the same account share one drive.

- **Folders**: create, rename, move and delete folders and files, nested as deep as you like,
  with breadcrumbs, search, sorting and a list or grid view.
- **View in the app, no download needed**: video and audio stream straight from Telegram and
  you can seek anywhere. Images open with pinch-zoom, PDFs and text files render in the app.
  Anything else can be opened in another app or shared.
- **Audio tracks and subtitles**: pick the audio track or subtitles of videos that have several,
  or a subtitle file (.srt, .vtt, .ass) from the same folder; one named like the video turns on
  by itself. Styled subtitles (ASS/SSA) show as made: in the video's own fonts, with their colors,
  places and animation. Fonts (.ttf, .otf) in the video's folder are used too. During playback a tap hides the title bar, controls and system bars.
- **Up to 2 GB per file** (4 GB with Telegram Premium). Each file is one Telegram message.
- **Works on all your phones**: sign in on another phone and your drive and folders come back.
- **Background transfers**: uploads and downloads run one after another in a queue that keeps
  going with the screen off. The notification shows two bars: files done and the current file.
  **Transfers** (the ⇅ button at the top of Drive) lists everything, with cancel and retry. Optional **Wi-Fi only** mode.
- **App lock**: optional PIN, with fingerprint/face unlock. The PIN always works as a fallback.
- **Upload a whole folder**: *New → Upload a folder* recreates the folder and all its subfolders.
- **Music library** (the Music tab): songs, albums, artists, playlists, folders and liked songs
  from the drive folders you choose (subfolders included), with search, sorting and shuffle.
  Titles, artists and covers are read from the songs once, by default on Wi-Fi only; playlists
  and what's been read are shared between your devices.
- **Music player**: cover art and tags, queue, shuffle, repeat and likes. Pull the small player up
  for the whole one, and pull that up for what plays next; swipe between the library's pages. It keeps playing in the background with lock-screen and
  notification controls, and a mini player sits above the tabs.
- **Photos and videos swipe together**: swipe from a photo to a video and on, in the folder's order.
- **Share to the app**: "Share → Telegram Drive" from any app uploads files into a folder you pick.
- **Select several items** (long-press) to download, move, copy, favorite or delete them together.
- **Notes** (the Notes tab): notes with Markdown, categories and favorites. They're kept on the phone
  so they work offline, and stored as `.md` files in the drive's *Notes* folder, so every device
  has them. Any `.md` file in the drive opens in the same editor.
- **Send to a Telegram chat**: send files, folders or a note to any of your chats, groups or
  channels (or Saved Messages) right from the drive. They arrive as normal Telegram files.
- **Copy** files and folders: copies point at the same Telegram message, so they're instant and
  take no extra space.
- **Download a folder as one .zip**, or share files and folders to other apps.
- **Duplicate songs**: the Music tab finds songs you have more than once.
- **Trash**: deleted items can be restored for 30 days (with an instant Undo).
- **Camera backup**: new photos and videos from DCIM/Camera upload automatically, optionally
  only on Wi-Fi and while charging.
- **Favorites and Recent** shortcuts at the top of My Drive.
- Five views (list, compact list, grid, large grid, gallery) and six sort orders.
- Material You dynamic color, or the app's own Telegram-blue look with a dark hex backdrop; light/dark theme, edge-to-edge, predictive back.
- Requires **Android 16 (API 36) or newer**.

### Desktop app (Linux and Windows)

The same drive on your computer, with the same folders, favorites and trash:

- **Downloads**: `.deb` (Debian, Ubuntu, Mint…), `.rpm` (Fedora, openSUSE…),
  `.pkg.tar.zst` (Arch, Manjaro…), a `.flatpak` (any distribution), and for Windows an `.msi` installer, on the
  [releases page](https://github.com/Chibisueru/Telegram_Drive/releases). Java is bundled;
  nothing else to install. 64-bit only. On Linux it needs glibc 2.34+ and OpenSSL 3
  (Ubuntu 22.04+, Debian 12+, Fedora 35+, current Arch).
- **Drag and drop** files or whole folders onto the window to upload them (folders keep their
  structure, subfolders included). Or use **Upload → Files…/Folders…**.
- Click opens a folder or file. Select with the checkbox that appears on hover, **Ctrl**-click,
  **Shift**-click or **Ctrl+A**; right-click for the menu. **Delete** trashes, **F2** renames,
  **Backspace** goes up.
- **Built-in players, no other apps needed**: videos and music play in the app (FFmpeg is
  bundled, so practically every format works: MP4, MKV, WebM, MOV, AVI, MP3, FLAC, Opus, Ogg,
  AAC/M4A, WAV, ALAC…). They stream straight from Telegram, so they start at once and you can
  seek anywhere; when the download can't keep up, playback pauses to buffer instead of
  dropping the picture. **Audio tracks and subtitles** (the video's own, a subtitle file from the
  same folder or from your computer) are in the player's menu, styled ones (ASS/SSA) in their own fonts; portrait phone videos show
  upright. Images (mouse-wheel zoom), PDFs and text files open in the app too; **←/→**
  steps through the folder, **Space** plays/pauses, double-click a video for fullscreen.
- **Music library and player**: the same Music tab as on Android, with playlists, likes, queue,
  shuffle and repeat, and a mini player at the bottom of the window that keeps playing while you browse.
- **Keeps working when closed**: closing the window leaves the app in the tray, so uploads,
  downloads and music go on. Click the tray icon or start the app again to bring it back; quit
  from the tray menu, *Settings* or with **Ctrl+Q**. Can be turned off in Settings.
- **Notes, Markdown files, Send to a Telegram chat, Copy and duplicate songs**, as on Android.
  A folder downloads as one `.tar.zst` (or `.zip`). A sidebar has the drive's places; drag a box
  from an empty spot to select.
- Downloads go to your Downloads folder (changeable in Settings).
- **Colors follow your desktop**: light/dark mode and the accent color (GNOME, KDE, Windows,
  or an accent set in GTK 4's gtk.css by matugen/pywal), or the whole wallpaper palette of
  iNiR / illogical-impulse.
- Installing on Arch from the package file: `sudo pacman -U telegram-drive-*.pkg.tar.zst`.
  On Debian/Ubuntu: `sudo apt install ./telegram-drive_*.deb`. On Fedora:
  `sudo dnf install ./telegram-drive-*.rpm`. Flatpak: `flatpak install --user telegram-drive.flatpak` (it signs
  in separately from a natively installed copy).
- Windows: the installer isn't code-signed, so SmartScreen warns on first run
  (*More info → Run anyway*).

## Setup (once)

1. Tap **Open my.telegram.org** in the app, log in there with your phone number, open
   **API development tools** and create an app (any title and short name).
2. Copy **App api_id** and **App api_hash** into the app, add your phone number and tap
   **Log in**. Enter the code Telegram sends you (and your two-step verification password,
   if you use one).
3. The app creates a private channel called "Telegram Drive" in your account. Your files go
   there.

On another phone or a computer, do the same: the app finds your existing "Telegram Drive"
channel and restores your folders. Each device needs its own login (an API ID/hash can be
reused).

## Build

```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug         # install on a connected phone
```

You need JDK 17+ and the Android SDK with platform 37 (`local.properties` → `sdk.dir`).

Desktop app (`desktop/`):

```bash
./gradlew :desktop:run                          # run it
./gradlew :desktop:createDistributable          # app image (Linux packages are built from it)
packaging/linux/build-packages.sh desktop/build/compose/binaries/main/app/TelegramDrive 2.0.0 dist
./gradlew :desktop:packageMsi                   # on Windows
./gradlew -PdesktopOnly=true :desktop:test      # without configuring the Android app
packaging/libass/build.sh                       # libass, for styled subtitles (see the script; plain text without it)
desktop/make-media-samples.sh                   # test files for the player tests (needs ffmpeg)
```

Packages can only be built for the OS you're on (Windows installers on Windows). Gradle
downloads a Temurin JDK 21 for the bundled runtime. The GitHub Actions workflow
`.github/workflows/desktop.yml` builds all of them. The `.deb`/`.rpm` (needs `dpkg-deb` and
`rpmbuild`) and `packaging/arch/PKGBUILD` repackage the Linux app image, with the menu entry and
icons as package files so upgrades keep them.

Signed release builds read the signing key from `local.properties`, which is never committed:

```properties
release.storeFile=/path/to/your-release.jks
release.storePassword=...
release.keyAlias=...
release.keyPassword=...
```

Then run `./gradlew assembleRelease`. Without these lines the release APK is left unsigned.

## How it works

The app is a Telegram client for one purpose. It talks to Telegram directly over MTProto
through [TDLib](https://github.com/tdlib/td), Telegram's official client library, using
[tdl-coroutines](https://github.com/g000sha256/tdl-coroutines). There is no server in between.

| Piece | Where |
|---|---|
| Login and the saved session | `telegram/Telegram.kt` |
| Uploads, downloads, thumbnails | `telegram/TgFiles.kt` |
| Finding or creating the drive channel | `telegram/DriveProvisioner.kt` |
| ExoPlayer `DataSource` that plays while TDLib downloads | `player/TelegramDataSource.kt` |
| Transfer queue (Room) and the foreground service that works through it | `transfer/` |
| PIN lock and biometrics | `security/` |
| Camera backup (WorkManager job watching MediaStore) | `backup/CameraBackup.kt` |
| Local index (Room): folders and which message holds which file | `data/db/` |
| Index backup to the channel | `data/IndexSync.kt` |
| Screens | `ui/setup`, `ui/browser`, `ui/transfers`, `ui/viewer`, `ui/settings`, `ui/security` |
| Desktop app (same Telegram layer, index kept in a JSON file) | `desktop/` |

**Files** are document messages in the drive channel, with a thumbnail for photos and videos.

**Folders** don't exist in Telegram, so the folder tree lives in a local database. After every
change (debounced) the whole index goes up to the channel as `tgdrive_index.json`, and the
channel's description is updated to point at it (`#tgdrive index:<message id>`). A new phone
reads the description, downloads that message and rebuilds the folders.

**Several devices**: when a device opens (and every minute on desktop) it checks whether the
channel points at a newer index and adopts it. Before posting its own changes it merges in any
newer index from another device: a three-way merge against the last index it posted or
adopted, so whatever only one device changed is kept. Only when two devices changed the *same*
item before syncing does the one saving last win. Items deleted for good are listed in the
index (`purged`) so a merge can't bring them back.

**Streaming**: when you play a video, TDLib starts downloading from the byte the player asks
for. The player reads bytes as soon as they're on disk. Seeking restarts the download at the
new position.

This design follows [caamer20/Telegram-Drive](https://github.com/caamer20/Telegram-Drive),
which also stores files through the user's own account. Unlike that app, this one keeps one
channel and supports nested folders.

## Limits and caveats

- **The PIN protects the app's screens, not its files.** It stops someone with your unlocked
  phone from opening the drive. It doesn't encrypt the Telegram session stored by the app.
- **Your Telegram session is stored on the phone** (app-private, excluded from backups) so you
  stay signed in. Anyone who can extract it could use your Telegram account. Use a phone lock
  screen. You can end the session at any time in Telegram → Settings → Devices, or with
  *Settings → Sign out* in the app.
- **Privacy**: the channel is private, but files are not end-to-end encrypted, so Telegram's
  servers can read them. Don't store anything you wouldn't trust to a normal cloud provider.
- **Uploads need free space**: Android only hands out the file's content, not a path, so each
  file is copied into the app's cache before upload and deleted afterwards.
- Don't post or delete messages in the storage channel by hand, and don't edit its description.
- If two devices change the *same* file or folder before either has synced, the device that
  saves last wins for that item. Devices still on 1.0.x don't merge: update all of them.
- This app isn't affiliated with Telegram. Telegram can rate-limit or restrict accounts that
  move very large amounts of data.
