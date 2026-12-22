<p align="center"><img src="docs/logo.png" width="140" alt="Spindle logo: a turntable"></p>

<h1 align="center">Spindle</h1>

A free, open source music player for Android that plays the songs already on your phone. It has no ads and needs no account, and it's light enough for old phones: it was built and tested on phones from 2011 and 2015, with about 2,500 songs.

There are four versions: **Spindle** and **Spindle Pro**, each for newer and for older phones.

## Which version is for you?

| | Android 5.1 or newer | Android 4.0.3 to 5.0 |
|---|---|---|
| **Fully offline** | **Spindle**<br>[`themed/` on the `offline` branch](https://github.com/dhaivatjani/Spindle/tree/offline/themed) | **Spindle for Android 4**<br>[`legacy/` on the `offline` branch](https://github.com/dhaivatjani/Spindle/tree/offline/legacy) |
| **With Spotify playlists, artist photos and synced lyrics** | **Spindle Pro**<br>[`themed/` on the `spindle-pro` branch](https://github.com/dhaivatjani/Spindle/tree/spindle-pro/themed) | **Spindle Pro for Android 4**<br>[`legacy-spotify/` on the `spindle-pro` branch](https://github.com/dhaivatjani/Spindle/tree/spindle-pro/legacy-spotify) |

Two questions decide it:

1. **Do you want Spotify playlists, artist photos or lyrics?** If not, take Spindle.
2. **How old is your phone?** The Android 4 versions are for phones that can't run the main ones.

### Why there are four

- **Spindle** is the base: a complete player that can't go online. It never asks for internet permission, so Android itself keeps it offline.
- **Spindle Pro** is Spindle plus the things that need the internet: finding your Spotify playlists among the songs on your phone, showing photos of your artists and showing synced lyrics. It's a separate app so that Spindle can stay fully offline. **[Read what Pro can do](PRO.md).**
- **The two Android 4 versions** exist because the main ones play music with Media3, which needs Android 5. They use Android's own player instead, and their screens are fitted to small phones.

### Side by side

| | Spindle | Spindle for Android 4 | Spindle Pro | Spindle Pro for Android 4 |
|---|---|---|---|---|
| Runs on | Android 5.1+ | Android 4.0.3+ | Android 5.1+ | Android 4.0.3+ |
| Tested on | Samsung Galaxy J2, Android 5.1 | Sony Xperia mini, Android 4.0.4 | Samsung Galaxy J2, Android 5.1 | Sony Xperia mini, Android 4.0.4 |
| Library, queue, playlists, tag editor, sleep timer | Yes | Yes | Yes | Yes |
| Four themes | Yes | Yes | Yes | Yes |
| Spotify playlists | No | No | Yes | Yes |
| Artist photos | No | No | Yes | Yes |
| Synced lyrics | No | No | Yes | Yes |
| Internet permission | Never asked for | Never asked for | Used for Spotify and lyrics only | Used for Spotify and lyrics only |

They all install beside each other, so you can try more than one. Each keeps its own playlists.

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
    <td width="25%"><img src="docs/default-list.jpg" width="140" alt="Song list in Default: dark, with small covers and pink highlights"></td>
    <td width="25%"><img src="docs/big-type-list.jpg" width="140" alt="Song list in Big Type: large thin text on black"></td>
    <td width="25%"><img src="docs/crate-list.jpg" width="140" alt="Song list in Crate: each row takes its colour from the album cover"></td>
    <td width="25%"><img src="docs/dial-list.jpg" width="140" alt="Song list in Dial: a pale radio with a red needle under the tabs"></td>
  </tr>
  <tr>
    <td width="25%"><img src="docs/default-player.jpg" width="140" alt="Player in Default: cover over a blurred background"></td>
    <td width="25%"><img src="docs/big-type-player.jpg" width="140" alt="Player in Big Type: a huge song title over the cover"></td>
    <td width="25%"><img src="docs/crate-player.jpg" width="140" alt="Player in Crate: the screen takes the cover's colour"></td>
    <td width="25%"><img src="docs/dial-player.jpg" width="140" alt="Player in Dial: the song shown as a tuning scale"></td>
  </tr>
</table>

## What it does

- **Library:** browse by playlist, artist, album, song or genre. Playlists, artists, albums and genres can be shown as a list or a grid.
- **Sorting:** each tab keeps its own order, chosen from the line under the tabs.
- **Search:** one search box, with a tab for each kind of result.
- **Queue:** play a song next, add it to the end, or drag the queue into a new order. Whole albums and playlists can be queued too, in their own order.
- **Playlists:** make your own, and keep your favourites in one place, marked with a white heart.
  - **Covers:** 12 designs coloured from the first songs' covers, or a picture of your own.
  - **Adding songs:** a + on the playlist page to search for songs and add them, or a + beside the heart in the player that opens a tick list of your playlists.
  - **Search inside a playlist.**
  - **Order of songs:** sort by name, by date added (oldest or newest first), or in your own order. **Edit order** lets you drag songs into place.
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

## What's new

Added to Spindle since the last version of this page. All four versions have it.

<table>
  <tr>
    <th width="33%">Albums by year</th>
    <th width="33%">The sort list</th>
    <th width="33%">Favourites</th>
  </tr>
  <tr>
    <td width="33%"><img src="docs/albums-by-year.jpg" width="200" alt="Albums tab sorted by newest year, with the year shown on each album"></td>
    <td width="33%"><img src="docs/sort-list.jpg" width="200" alt="The list of eight ways to sort albums"></td>
    <td width="33%"><img src="docs/playlists.jpg" width="200" alt="Playlists tab with a white heart on the Favourites cover"></td>
  </tr>
</table>

- **Every tab sorts on its own.** Before, sorting only changed the Songs tab. Now playlists, artists, albums, songs and genres each remember their own order.
- **A sort line under the tabs.** It shows how many there are and the order in use, like "1346 albums" and "Newest year". Tap the order to change it. It used to be hidden in the three-dot menu.
- **More ways to sort, named the same way everywhere:**

  | Tab | Sorts by |
  |---|---|
  | Songs | Title, artist, date added, length |
  | Albums | Name, date added, number of songs, year |
  | Playlists, artists, genres | Name, date added, number of songs |

  Each one goes both ways, except artist, which is A to Z.
- **Years on albums,** beside the artist and the number of songs.
- **Tabs keep their place.** Come back to a tab and it's where you left it.
- **A heart on Favourites.** Its cover has a small white heart and can't be changed, so it's always easy to find.
- **Shuffle and repeat light up** in the theme's colour when they're on.
- **Back closes the queue first,** then the player.
- **A turntable icon in the status bar** while music plays.
- **Fixes on Android 4:** album and playlist covers show whole on short screens, and changing the theme no longer leaves the last theme's colours behind.

## The Android 4 versions

They were built and tested on a **Sony Xperia mini (ST15i)** running **Android 4.0.4**, with a 320 × 480 screen, 340 MB of memory and 2,501 songs on its SD card.

<table>
  <tr>
    <th width="25%">Default</th>
    <th width="25%">Big Type</th>
    <th width="25%">Crate</th>
    <th width="25%">Dial</th>
  </tr>
  <tr>
    <td width="25%"><img src="docs/android-4/default-list.jpg" width="140" alt="Song list in Default on the Xperia mini"></td>
    <td width="25%"><img src="docs/android-4/big-type-list.jpg" width="140" alt="Song list in Big Type on the Xperia mini"></td>
    <td width="25%"><img src="docs/android-4/crate-list.jpg" width="140" alt="Song list in Crate on the Xperia mini"></td>
    <td width="25%"><img src="docs/android-4/dial-list.jpg" width="140" alt="Song list in Dial on the Xperia mini"></td>
  </tr>
  <tr>
    <td width="25%"><img src="docs/android-4/default-player.jpg" width="140" alt="Player in Default on the Xperia mini"></td>
    <td width="25%"><img src="docs/android-4/big-type-player.jpg" width="140" alt="Player in Big Type on the Xperia mini"></td>
    <td width="25%"><img src="docs/android-4/crate-player.jpg" width="140" alt="Player in Crate on the Xperia mini"></td>
    <td width="25%"><img src="docs/android-4/dial-player.jpg" width="140" alt="Player in Dial on the Xperia mini"></td>
  </tr>
</table>

They have the same themes and do everything listed above. To fit Android 4 and a small screen, they differ in a few ways:

- They play music with Android's own player. Controls show in the notification, on the lock screen and on headphones.
- The player's buttons are smaller on screens under 560 dp tall, so the cover gets more room.
- Covers have square corners, and buttons show a plain colour when pressed instead of a ripple.
- The themes' fonts come with the app: Android 4.0 only has Roboto Regular and Bold.
- The tag editor writes straight to the song file. Android 4 has no folder picker, and its storage permission allows it.

## Build it

You need JDK 17 and the Android SDK (platform 36), with `ANDROID_HOME` pointing to the SDK. Pick the version, then run its two commands from the main folder:

| Version | Get the branch | Build it |
|---|---|---|
| Spindle | `git checkout offline` | `./gradlew -p themed assembleRelease` |
| Spindle for Android 4 | `git checkout offline` | `./gradlew -p legacy assembleRelease` |
| Spindle Pro | `git checkout spindle-pro` | `./gradlew -p themed assembleRelease` |
| Spindle Pro for Android 4 | `git checkout spindle-pro` | `./gradlew -p legacy-spotify assembleRelease` |

On Windows, use `gradlew.bat` instead of `./gradlew`. The app is saved as `app/build/outputs/apk/release/app-release.apk` inside that version's folder.

To run a version's tests, use `testReleaseUnitTest` in place of `assembleRelease`.

Release builds are signed with your computer's debug key, so there is nothing else to set up.

## What's in this repo

| Folder | Branch | What it is |
|---|---|---|
| `themed/` | `offline` | **Spindle** |
| `legacy/` | `offline` | **Spindle for Android 4** |
| `themed/` | `spindle-pro` | **Spindle Pro** |
| `legacy-spotify/` | `spindle-pro` | **Spindle Pro for Android 4** |
| `app/` | both | The original player that Spindle grew from |
| `designs/` | both | Early versions of Big Type, Crate and Dial as separate apps |

Spindle is written in Kotlin. The main versions play music with [Media3](https://developer.android.com/media/media3).

## License

Copyright (C) 2026 dhaivatjani

Spindle is open source under the [GNU General Public License, version 3](LICENSE). You can use it, change it and share it. If you share a changed version, you must share its code under the same license. It comes with no warranty.

The Android 4 apps include the [Roboto](https://github.com/googlefonts/roboto) fonts, trimmed to Latin letters, under the Apache License 2.0. A copy of that license is in each app's `src/main/assets/fonts/` folder.

The album covers and artist photos in the screenshots belong to their owners and are not part of the license.
