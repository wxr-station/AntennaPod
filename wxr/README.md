# AntennaPod WXR

A personal fork of [AntennaPod](https://github.com/AntennaPod/AntennaPod), GPL-3.0 like the original. It has its own
application ID (`io.github.wxrstation.antennapod`), so it installs beside the original app and shares no data with it.

## What is different

- The video player opens upright, with full screen when the phone is turned or the corner is tapped. "Listen only" and
  "Watch" switch between video and the listening player without losing the place.
- Solid play and pause icons, and round skip arrows with the number of seconds, also in picture-in-picture.
- The system controls show round skip arrows and the picture of the episode. The next episode button is off by default.
- A larger header on the page of a show, wide pictures for its videos, and a wide picture on the page of an episode.
- Podcast servers behind Cloudflare Access work: the app signs in with the browser and keeps the login on the phone.

Our own files are named `wxr_*`, or sit next to the code that uses them. Changes to upstream's files are kept small, so
that new releases merge easily.

## Build

    nix-shell wxr/shell.nix --run './gradlew --no-scan :app:assembleFreeDebug'
    nix-shell wxr/shell.nix --run wxr/build.ts

The second command builds the signed release, `app/build/wxr/antennapod-<version>.apk`. It uses the `play` flavor, the
one with Google Cast, as on Google Play.

The version is upstream's with `-wxr.<n>` behind it, set in `app/build.gradle`.

## Signing key

The key is not in this repository. `wxr/build.ts` reads `~/.config/antennapod-wxr/keystore.properties`
(or the file named in `ANTENNAPOD_WXR_SIGNING`):

    storeFile=release.jks
    storePassword=...
    keyAlias=...
    keyPassword=...

Keep a backup of that folder. Android only installs an update that is signed with the same key.

## A new upstream release

Merge the release tag of upstream into `wxr` with a merge commit, set the version, then build and test.
