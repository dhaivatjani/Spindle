<p align="center"><img src="docs/logo.png" width="140" alt="Spindle logo: a turntable"></p>

<h1 align="center">Spindle</h1>

A free, open source and fully offline music player for Android. It plays the songs already on your phone. There is no account and there are no ads, and the app never asks for internet permission, so it can't go online.

It's light enough for old phones: it was built and tested on a Samsung Galaxy J2 running Android 5.1, with about 2,500 songs.

## Four themes

Switch between them at any time from the palette button.

<table>
  <tr>
    <th width="25%">Default</th>
    <th width="25%">Big Type</th>
    <th width="25%">Crate</th>
    <th width="25%">Dial</th>
  </tr>
  <tr>
    <td width="25%"><img src="docs/default-list.jpg" alt="Song list in Default: dark, with small covers and pink highlights"></td>
    <td width="25%"><img src="docs/big-type-list.jpg" alt="Song list in Big Type: large thin text on black"></td>
    <td width="25%"><img src="docs/crate-list.jpg" alt="Song list in Crate: each row takes its colour from the album cover"></td>
    <td width="25%"><img src="docs/dial-list.jpg" alt="Song list in Dial: a pale radio with a red needle under the tabs"></td>
  </tr>
  <tr>
    <td width="25%"><img src="docs/default-player.jpg" alt="Player in Default: cover over a blurred background"></td>
    <td width="25%"><img src="docs/big-type-player.jpg" alt="Player in Big Type: a huge song title over the cover"></td>
    <td width="25%"><img src="docs/crate-player.jpg" alt="Player in Crate: the screen takes the cover's colour"></td>
    <td width="25%"><img src="docs/dial-player.jpg" alt="Player in Dial: the song shown as a tuning scale"></td>
  </tr>
</table>

## What it does

- **Library:** browse by playlist, artist, album, song or genre. Artists, albums and genres can be shown as a list or a grid.
- **Search:** one search box, with a tab for each kind of result.
- **Queue:** play a song next, add it to the end, or drag the queue into a new order.
- **Playlists:** make your own, and keep your favourites in one place.
- **Tag editor:** fix the title, artist, album, genre, year, cover and more, for one song or a whole album. It works on MP3 files.
- **Sleep timer:** pauses the music after a set time.

### Swipes

| Where | Swipe | What happens |
|---|---|---|
| Library and search | Left or right | Moves to the next or previous tab |
| Library and search | Hold a song, then slide it right | Adds it to the queue |
| Inside an album, artist, playlist or genre | Slide a song right | Adds it to the queue |
| Player | Down | Shrinks the player to the bar at the bottom |

A song is only added once you slide it 40% of the way across. Let go earlier to cancel.

## Android 4 version

`legacy/` holds a copy of Spindle for phones as old as Android 4.0.3. It was built and tested on a **Sony Xperia mini (ST15i)** running **Android 4.0.4**, with a 320 × 480 screen, 340 MB of memory and 2,501 songs on its SD card.

<table>
  <tr>
    <th width="25%">Default</th>
    <th width="25%">Big Type</th>
    <th width="25%">Crate</th>
    <th width="25%">Dial</th>
  </tr>
  <tr>
    <td width="25%"><img src="docs/android-4/default-list.jpg" alt="Song list in Default on the Xperia mini"></td>
    <td width="25%"><img src="docs/android-4/big-type-list.jpg" alt="Song list in Big Type on the Xperia mini"></td>
    <td width="25%"><img src="docs/android-4/crate-list.jpg" alt="Song list in Crate on the Xperia mini"></td>
    <td width="25%"><img src="docs/android-4/dial-list.jpg" alt="Song list in Dial on the Xperia mini"></td>
  </tr>
  <tr>
    <td width="25%"><img src="docs/android-4/default-player.jpg" alt="Player in Default on the Xperia mini"></td>
    <td width="25%"><img src="docs/android-4/big-type-player.jpg" alt="Player in Big Type on the Xperia mini"></td>
    <td width="25%"><img src="docs/android-4/crate-player.jpg" alt="Player in Crate on the Xperia mini"></td>
    <td width="25%"><img src="docs/android-4/dial-player.jpg" alt="Player in Dial on the Xperia mini"></td>
  </tr>
</table>

It has the same four themes and everything listed above, and it is offline too. It also has some things the main version doesn't have yet:

- **Playlist covers:** 12 designs coloured from the first songs' covers, or a picture of your own.
- **Playlist page:** a + to search for songs and add them, and a search inside the playlist.
- **Order of songs:** each playlist can be sorted by name, by date added (oldest or newest first), or in your own order. **Edit order** lets you drag songs into place.
- **Add to playlist from the player:** a + beside the heart opens a tick list of your playlists.
- **Whole albums and playlists** can be played next or added to the queue, in their own order.
- **Grid view for playlists.**

To fit Android 4 and a small screen, it differs from the main version in a few ways:

- It plays music with Android's own player instead of Media3, which needs Android 5. Controls show in the notification, on the lock screen and on headphones.
- The player's buttons are smaller on screens under 560 dp tall, so the cover gets more room.
- Covers have square corners, and buttons show a plain colour when pressed instead of a ripple.
- The looks' fonts come with the app: Android 4.0 only has Roboto Regular and Bold.
- The tag editor writes straight to the song file. Android 4 has no folder picker, and its storage permission allows it.

Build it and run its tests from the main folder:

```sh
./gradlew -p legacy assembleRelease testReleaseUnitTest
```

The app is saved as `legacy/app/build/outputs/apk/release/app-release.apk`. It installs beside the main version, under the same name.

## Build it

You need JDK 17 and the Android SDK (platform 36), with `ANDROID_HOME` pointing to the SDK. From the main folder:

```sh
./gradlew -p themed assembleRelease
```

On Windows, use `gradlew.bat` instead of `./gradlew`. The app is saved as `themed/app/build/outputs/apk/release/app-release.apk`, and it runs on Android 5.1 or newer.

To run the tests:

```sh
./gradlew -p themed testReleaseUnitTest
```

Release builds are signed with your computer's debug key, so there is nothing else to set up.

## What's in this repo

| Folder | What it is |
|---|---|
| `themed/` | **Spindle**, the app described here |
| `legacy/` | Spindle for Android 4, described above |
| `app/` | The original player that Spindle grew from |
| `designs/` | Early versions of Big Type, Crate and Dial as separate apps |

Spindle is written in Kotlin and plays music with [Media3](https://developer.android.com/media/media3).

## License

Copyright (C) 2026 dhaivatjani

Spindle is open source under the [GNU General Public License, version 3](LICENSE). You can use it, change it and share it. If you share a changed version, you must share its code under the same license. It comes with no warranty.

The Android 4 version includes the [Roboto](https://github.com/googlefonts/roboto) fonts, trimmed to Latin letters, under the Apache License 2.0. A copy of that license is in `legacy/app/src/main/assets/fonts/`.

The album covers in the screenshots belong to their owners and are not part of the license.
