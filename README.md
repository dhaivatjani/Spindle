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
| `app/` | The original player that Spindle grew from |
| `designs/` | Early versions of Big Type, Crate and Dial as separate apps |

Spindle is written in Kotlin and plays music with [Media3](https://developer.android.com/media/media3).

## License

Copyright (C) 2026 dhaivatjani

Spindle is open source under the [GNU General Public License, version 3](LICENSE). You can use it, change it and share it. If you share a changed version, you must share its code under the same license. It comes with no warranty.

The album covers in the screenshots belong to their owners and are not part of the license.
