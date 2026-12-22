<p align="center"><img src="docs/logo.png" width="140" alt="Spindle logo: a turntable"></p>

<h1 align="center">Spindle Pro</h1>

Spindle Pro is [Spindle](README.md) with your Spotify playlists, photos of your artists and synced lyrics. It does everything Spindle does, and this page covers what it adds.

**It still plays only the songs on your phone.** Pro reads your playlists' song lists from Spotify and finds those songs among your own files. It doesn't play or download music from Spotify.

There are two builds: one for Android 5.1 or newer, and [one for Android 4](#spindle-pro-for-android-4). Both are on the [`spindle-pro` branch](https://github.com/dhaivatjani/Spindle/tree/spindle-pro), and the [README](README.md#build-it) shows how to build them.

<table>
  <tr>
    <th width="33%">Playlists</th>
    <th width="33%">A playlist from Spotify</th>
    <th width="33%">Artists</th>
  </tr>
  <tr>
    <td width="33%"><img src="docs/pro/playlists.jpg" width="200" alt="Playlists tab with a From Spotify button and Spotify's mark on a synced playlist"></td>
    <td width="33%"><img src="docs/pro/synced-playlist.jpg" width="200" alt="A playlist's page with a Sync with Spotify button"></td>
    <td width="33%"><img src="docs/pro/artists.jpg" width="200" alt="Artists tab with photos from Spotify"></td>
  </tr>
</table>

## Set it up

1. Open the **Playlists** tab and tap **From Spotify**.
2. Tap **Use your own Spotify app** and follow the steps there. It takes about two minutes, and [this section](#use-your-own-spotify-app) says why it helps.
3. Tap **Log in with Spotify**. The login opens in your browser, so Pro never sees your password.

## Spotify playlists

<table>
  <tr>
    <th width="50%">Find a playlist</th>
    <th width="50%">Match it with your songs</th>
  </tr>
  <tr>
    <td width="50%"><img src="docs/pro/spotify-list.jpg" width="274" alt="Spotify playlists, searched for the word mix"></td>
    <td width="50%"><img src="docs/pro/matches.jpg" width="274" alt="A playlist with 47 of 51 songs found, and four to confirm, one of them ticked"></td>
  </tr>
</table>

### Find a playlist

**From Spotify** lists every playlist on your account. You can search it by name and sort it six ways:

- Name (A to Z, or Z to A)
- Last changed (newest or oldest first), which goes by the last song added
- Songs (most or fewest first)

### Match it with your songs

Tap a playlist and Pro looks for each of its songs on your phone. It shows how many it found, in three groups:

| Group | What it means |
|---|---|
| **Is this the same song?** | Pro found something close but isn't sure. It shows both songs, and you tick the ones that match. |
| **Not on this phone** | You don't have these. Tap one to open it on Spotify. |
| **On this phone** | Found, with the same title, artist and length. |

Matching ignores capitals, accents, punctuation, guest singers and words like "Remastered". It treats remixes, live versions and covers as different songs. If an artist's song is spelled a little differently, as Hindi and Punjabi titles often are, Pro asks you.

### Save it and keep it up to date

**Save** makes a normal Spindle playlist from the songs that were found, in Spotify's order. It works offline from then on, and has Spotify's mark on its cover.

When the playlist changes on Spotify, open yours and tap **Sync with Spotify**. Pro tells you how many songs were added and removed. It remembers the matches you confirmed or turned down, and asks only about new ones.

Spotify doesn't let apps read the playlists it makes itself.

## Artist photos

<table>
  <tr>
    <th width="50%">The photo card</th>
    <th width="50%">An artist's page</th>
  </tr>
  <tr>
    <td width="50%"><img src="docs/pro/artist-photos.jpg" width="274" alt="The Artist photos from Spotify card, open, with its two switches and progress"></td>
    <td width="50%"><img src="docs/pro/artist-page.jpg" width="274" alt="An artist's page with a large photo from Spotify"></td>
  </tr>
</table>

Pro can show each artist's photo instead of one of their album covers. This is off until you turn it on. Once you're logged in, a card appears at the top of the **Artists** tab. Tap it to open or fold it.

- **Fetch photos** looks up your artists in the background. Turning it off stops this and brings the album covers back. Photos already saved stay on the phone.
- **Show instead of album covers** hides the photos without stopping the fetching.
- **Progress** shows how many artists have been checked.
- **Refresh** checks every artist again. Otherwise Pro checks each one about once a week and picks up new artists every day.
- **Artists not found** lists the names Spotify doesn't know. Tap one to search under another spelling and pick the right person, or choose **No photo**. Pro never overwrites your choice.

A large library takes a while. Pro waits a few seconds between artists, because Spotify blocks apps that ask too fast. If Spotify asks for a break, Pro says until when and carries on by itself afterwards.

Spaces, dots and accents in names don't matter: "100 RBH" and "100RBH" are the same artist.

## Lyrics

<p><img src="docs/pro/lyrics.jpg" width="274" alt="Lyrics in place of the cover, with the line being sung lit up"></p>

Tap the quote marks at the top of the player to swap the cover for the song's lyrics. The line being sung lights up and the list follows the song. Tap a line to jump to it. Tap the quote marks again, or press Back, to return to the cover.

- **Where they come from:** first the song's own file, then [LRCLIB](https://lrclib.net), a free collection anyone can add to. LRCLIB is only asked about songs whose lyrics you open.
- **Punjabi and Urdu:** each line has its pronunciation in English letters below it. Pro uses a version someone wrote if LRCLIB has one, and otherwise works it out itself. Urdu leaves out most short vowels, so expect some mistakes there.
- **Offline:** lyrics found once are kept on the phone.
- **Missing ones:** some songs only have lyrics without timings, which stay still, and some have none. Pro looks again after a week.

## Use your own Spotify app

Everything that talks to Spotify does it through a "Spotify app", a free registration on Spotify's website. Pro has one built in, but it has two problems: it only lets in people its owner has added, and everyone who uses it shares one limit.

With your own, you don't need to be added and the limit is all yours:

1. Open [developer.spotify.com/dashboard](https://developer.spotify.com/dashboard) and log in.
2. Tap **Create app**, and give it any name and description.
3. Under **Redirect URIs**, add `localplayer-spotify://callback`.
4. Tick **Web API**, agree to the terms and save.
5. Open **Settings** in your new app and copy its **Client ID** into Pro.

Pro never asks for the Client Secret, so don't share it with anyone.

## Spindle Pro for Android 4

<table>
  <tr>
    <th width="25%">Playlists</th>
    <th width="25%">A playlist from Spotify</th>
    <th width="25%">Find a playlist</th>
    <th width="25%">Match your songs</th>
  </tr>
  <tr>
    <td width="25%"><img src="docs/pro/android-4/playlists.jpg" width="140" alt="Playlists tab on the Xperia mini"></td>
    <td width="25%"><img src="docs/pro/android-4/synced-playlist.jpg" width="140" alt="A synced playlist's page on the Xperia mini"></td>
    <td width="25%"><img src="docs/pro/android-4/spotify-list.jpg" width="140" alt="Spotify playlists, searched for the word mix, on the Xperia mini"></td>
    <td width="25%"><img src="docs/pro/android-4/matches.jpg" width="140" alt="A playlist with 47 of 51 songs found, on the Xperia mini"></td>
  </tr>
  <tr>
    <th width="25%">Artists</th>
    <th width="25%">The photo card</th>
    <th width="25%">An artist's page</th>
    <th width="25%">Lyrics</th>
  </tr>
  <tr>
    <td width="25%"><img src="docs/pro/android-4/artists.jpg" width="140" alt="Artists tab with photos from Spotify on the Xperia mini"></td>
    <td width="25%"><img src="docs/pro/android-4/artist-photos.jpg" width="140" alt="The artist photo card, open, on the Xperia mini"></td>
    <td width="25%"><img src="docs/pro/android-4/artist-page.jpg" width="140" alt="An artist's page with a large photo on the Xperia mini"></td>
    <td width="25%"><img src="docs/pro/android-4/lyrics.jpg" width="140" alt="Lyrics in place of the cover on the Xperia mini"></td>
  </tr>
</table>

It does the same things, except for how you log in. Browsers on Android 4 are too old to open Spotify's login page, so you log in from a newer phone:

1. On a newer phone with Spindle Pro, open **From Spotify** and tap **Log in another phone**.
2. Log in. Pro makes a small login file.
3. Send the file to the old phone by Bluetooth, and accept it there.
4. On the old phone, open **From Spotify** and tap **Use login from another phone**.

If the newer phone uses your own Spotify app, the old phone will too.

**Only send that file to your own phone.** Anyone who has it can see your playlists.

Android 4 also can't make the secure connections Spotify needs, so this build comes with [Conscrypt](https://github.com/google/conscrypt), which can. The other differences are the same as in [Spindle for Android 4](README.md#the-android-4-versions).

## Your privacy

- **What Pro can see:** your playlists, including private ones and those you share with others. It asks Spotify for nothing else, and it can't change them.
- **What it sends:** requests go straight from your phone to Spotify. If photos are on, that includes the names of your artists. Opening a song's lyrics sends its title and artist to LRCLIB, unless they are already on the phone. There is no Spindle server.
- **Logging out** removes your login from the phone. Your saved playlists and the small artist photos stay.

## License

Spindle Pro is open source under the [GNU General Public License, version 3](LICENSE), like Spindle. Spotify is a trademark of Spotify AB, and Spindle isn't connected with or endorsed by them. The album covers and artist photos in the screenshots belong to their owners.
