# Swift for Android 10 and newer

A lightweight Android browser with uBlock Origin and a VPN built in, for Android 10 and newer.
It is Swift for Android 7 (`../android-7`) without its file manager, media player and document
viewer: downloaded files, videos, music and documents open in the apps on your phone.

From 3.2.1 it looks and moves like Chrome: the same address bar, menu, tab grid, new tab page,
Settings, History, Bookmarks and Downloads, in your phone's own colours and light or dark as your
phone is.

## Download

Swift 3.4.0 for Android 10 and newer comes in two files:

- **[Swift-Android10-64bit-3.4.0.apk](https://github.com/ibad20sohail/SwiftBrowser/releases/download/v3.4.0-android10/Swift-Android10-64bit-3.4.0.apk)**
  (64-bit ARM, about 209 MB): for almost every Android 10 phone.
- **[Swift-Android10-3.4.0.apk](https://github.com/ibad20sohail/SwiftBrowser/releases/download/v3.4.0-android10/Swift-Android10-3.4.0.apk)**
  (32-bit ARM, about 169 MB): for the few phones that run only 32-bit apps.

Either installs over an earlier Swift, Swift for Android 7 too, and keeps tabs and settings. Swift
updates itself (Settings → About Swift → Check for updates) with the releases tagged
`v<version>-android10`; the other releases on GitHub are Swift for Android 7 (`../android-7`).

## What Swift does

### Browsing

- **Firefox engine** (GeckoView 160), kept up to date with Firefox's releases.
- **Address bar** as Chrome's, at the top or the bottom of the screen: Home, the address in a round
  box, New tab, the tabs and the three-dot menu. While reading, the box shows the site's name and
  the rest of the address softer, with the site controls icon in front (tap it for the site's
  settings), in the website's own colour when it has one; an open red lock warns about sites that
  aren't secure. While you type, the box grows across the bar and suggests, in cards: the page you
  are on (share, copy, edit), your most visited sites, search suggestions, your open tabs,
  bookmarks and history, and a link you just copied. Hold the address for Paste and go, Copy,
  Share and Edit.
- **More room for the page**: the bar slides away and back with your finger as you scroll, a swipe
  on it can hide it, and full screen hides the phone's own bars too. When they come back for the
  keyboard, Swift glides out of their way and back, instead of jumping.
- **Address bar buttons**: Chrome's to start with, and up to 4 on either side of the address,
  arranged by dragging: profile, home, tabs, menu, new tab, reload, share, bookmark, VPN and Scan
  QR. The new tab page always shows the profile's button.
- **Search**: Google, DuckDuckGo, Bing, Startpage or a search engine of your own, with suggestions
  and its logo in the address bar.
- **New tab page** as Chrome's: the logo, a big search box (with voice search and QR codes) that
  slides into the address bar, AI Mode (Google's) and Incognito buttons, a VPN switch and an Ad
  blocker button, a card with one row of up to 15
  shortcuts you can arrange, what you left half-way, and the news, in the order you choose
  and over a soft gradient or a picture of your own, with a slider for how clear the picture is. The picture or gradient runs behind a see-through address bar, and the text and buttons on it take whichever colour reads.
  Colours can be taken from that picture. Once you scroll past the search box it moves up into the
  address bar, and an ↑ button brings you back to the top.
- **News** on the home page: headlines from Google News for your country as cards with their
  pictures, topics, more stories as you scroll, and news sites you add yourself. Hold a story to
  open it in a new or incognito tab, share it or hide that site. It's fetched at most once an hour,
  pictures load only as they come on screen, and it can be turned off.
- **Continue**: long videos and articles you left half-way, newest first, with how far
  you got. Hold a card to remove it.
- **Menu (⋮)** as Chrome's: it grows out of the three dots, with Back, Forward, Bookmark,
  Download and Refresh across the top, then Chrome's rows (New tab, New Incognito tab, History,
  Site controls, Downloads, Bookmarks, Recent tabs, Zoom, Share, Find in page, Translate, Reading
  mode, Desktop site), the **VPN** on or off (as the new tab page's button), **More tools** (Dark mode, Full screen, Save offline, Save as PDF, Hide an ad, the page's
  QR code, Scan a QR code, Playback speed, Sleep timer, Close all tabs and Quit) and Settings. On
  the new tab page it shows only what works there.
- **Default browser** (Settings → Browsing & tabs): make Swift the browser that opens your links.
  Apps that ask for it get **a small Swift window over them** for a link, with Open in Swift, and
  text you select in other apps has **Search with Swift**.
- **Long press** on a link, picture or video: what it is, the main actions as big buttons (new,
  background or incognito tab, share; for pictures open, save, share, copy) and the rest as rows.
  **Preview** shows a link's page in a sheet without opening a tab, and **Search this picture**
  looks a picture up with Google Lens (or Bing, when it is your search engine).
- **Selected text**: Search, Share and Listen next to Copy.
- **Reader view**: a clean version of an article, with your choice of font, line spacing and page
  colour (light, dark or sepia). It remembers where you stopped, and **Listen** reads the article
  aloud, marking the paragraph, also with the screen off.
- **Translate**: pages are translated on the phone itself, and nothing is sent anywhere. Each
  language downloads once (about 20 MB).
- **Site settings** for each site: desktop mode, sound that starts by itself, location,
  notifications, ad-blocking level, Lite mode, dark page, text size, always open in reader view, and
  clearing its cookies and data. **Site notifications**: a site asks first, and those you allow
  notify you while Swift is running (it has no push service, so a closed Swift gets nothing). **Dark pages on every site** (Settings → Look & screen) turns all sites dark at once; a site's
  own switch can keep it light.
- **History** by day, with search and Delete day. **Bookmarks** with folders, search, and import from
  and export to Chrome or Firefox. Removing things can be undone while its message shows.
- **Save offline** keeps a page with its pictures, to read without a connection: Downloads → Saved
  pages lists them, and they stay until you delete them. Without a connection, the offline page
  opens your saved copy, and has a small game. **Save pages ahead** (Settings → Speed, data &
  battery, off at first) saves your home page's sites and the top news on Wi-Fi; those go after 7
  days, or sooner when they take over 300 MB or the phone is nearly full.
- **Save as PDF**, **Add to Home screen**, **Scan QR codes**, **pull down to
  refresh**, **swipe from the edges** to go back and forward, **zoom** even on sites that turn it
  off, a text size for all sites or each one, and pages that load again by themselves when the
  connection comes back.
- On your home screen: app icon shortcuts (New tab, Incognito tab), a search widget in your
  colours, and quick settings tiles for New tab and Swift's VPN.

### Tabs

- A **grid with page previews** as Chrome's (a New tab button, a switch between tabs, tab groups
  and incognito tabs, a search box, the open tab's card in the accent colour), or a compact list.
  The open tab shrinks into its card and grows back when you pick one.
- **Groups**: drag a tab onto another to group them. Name them, give them a colour, and switch
  between a group's tabs from a strip by the address bar.
- **Pin** a tab (it comes first and stays when you close all), **mute** a tab playing sound, and
  **keep a tab loaded** so it's never unloaded to save memory.
- **Search** your tabs. Tabs not opened for a while wait under **Inactive tabs**.
- **Undo** a closed tab or group, or Close all tabs. **Recent tabs** (its own screen, like History) keeps the last
  50 closed tabs with their back history.
- Swipe sideways on the address bar to change tab. Hold the tab button for New tab, New incognito
  tab, Close this tab and Recent tabs.
- **How many tabs stay ready to open instantly** is your choice (1 to 10; to start with 2 on a
  2 GB phone, 4 on a 4 GB one, then 6 and 8). The others show their last picture straight away and
  load again when opened.
- **Profiles**: each has its own Google login, cookies, history, bookmarks and tabs, and shows
  the Google account signed in to it.
- **Incognito tabs**: no history, and cookies, site data and site settings changed in them go away
  when the last one closes.

### Ad blocking

- **uBlock Origin** is built in, with four levels (Off, Balanced, High, Extreme) for all sites or
  each site. From Balanced up it also blocks known fake login (phishing) sites.
- Swift's own **pop-up and redirect blocker** stops the "tap anywhere opens an ad" trick.
- **Tap to hide**: tap a leftover ad or banner to hide it on that site for good.
- **Cookie pop-ups** hidden on most sites.
- **Blocked this week**: how many ads and trackers were blocked on each of the last 7 days (counts
  only, never which sites).
- From the first page: after a restart, pages wait for the ad blocker (the browser shows at once,
  the page in Swift's colour until it loads), with Load now after 8 seconds.

### Videos and music on websites

- Keep playing in the background: in other tabs, other apps and with the screen off, even on sites
  that pause themselves when you leave them. One tab plays at a time.
- Notification and lock-screen controls with the picture, play and pause, skip, sleep timer and
  close. Headset and Bluetooth buttons work, and playing pauses when headphones are unplugged.
- In full screen, with nothing over the video: double-tap a side to skip (5 to 30 seconds, keep
  tapping to skip more), hold to play faster (1.5x to 3x), and swipe for volume and brightness,
  which is remembered.
- **Continue watching** where you left off, even after a reload.
- **Sleep timer**: stops after 15 to 90 minutes or at the end of the video, fading the sound out.
- Playback speed from 0.5x to 3x, remembered for each site. Sites get H.264 video, which the phone's hardware can play.
- **Picture-in-picture**: leave Swift while a video with sound plays and it carries on in a small
  window, filling it, with Pause and Play; closing the window pauses it. YouTube plays on there too.

### Downloads and torrents

- **Downloads** with pause and resume, progress on the menu button and in notifications, and a
  folder of your choice. Big ones can wait for Wi-Fi. Downloads cut off by closing Swift go on by
  themselves, and those that lose the connection or wait for Wi-Fi go on when it is back, also with
  Swift in the background. A notification says when one fails. A finished download opens
  in the app on your phone that is for it; a page Swift saved as PDF opens in a tab.
- **Sort downloads into folders** by kind: Videos, Music, Pictures, Documents and Apps.
- **Save videos from pages**, including HLS and DASH streams, choosing the quality with its size,
  as one MP4 when possible.
- **Torrents**: magnet links, .torrent files and "Open with Swift", with a panel of the files (junk
  unticked, a warning for Windows programs, a free space check). Speed limits, how
  many at once, Wi-Fi only, extra sources, and protected
  connections. They pause on low battery and while Swift's VPN is on.
### Privacy and security

- **Lock** (Settings → Privacy & security): incognito tabs when you leave Swift, or all of Swift,
  opened with your fingerprint, face or screen lock.
- **Secure connections**: each site's protected version when it has one.
- **Private site lookups**: your internet provider can't see which sites you visit (Cloudflare,
  Quad9 or Google).
- **Security status**: what is on, and what Swift has actually checked.
- **Safer browsing**: closes a common way browsers are attacked: websites run without the
  engine's fast script compilers.
- **Google Password Manager** saves and fills passwords through Android's autofill: your Google
  passwords, on all your devices; never in incognito tabs. Swift keeps no passwords itself.
  Passwords an older Swift saved move to Google in one step (Settings → Privacy & security →
  Move my passwords to Google), then can be deleted from Swift.
- **Saved addresses** (Settings → Passwords → Addresses): your name, phone, email and address,
  filled in on forms in any country. After you send a new address Swift offers to save it. Locked
  by Android, each profile its own, and never in incognito.
- **Export** bookmarks (Bookmarks → Export) as a file Chrome and Firefox can bring in.
- **Address bar safety**: it can't be faked by pages posing as a search engine, lookalike names
  show as they really are, and QR codes show where they lead first.
- **Delete browsing data** by time or by dates, seeing how much each thing takes. For the last
  hour, day or weeks, only the cookies sites set in that time go, as in Chrome, so older sign-ins
  stay. **Quit** can
  clear what you choose when you leave.
- Logs and problem reports name no addresses or files, and nothing is sent without you seeing it
  first.

### VPN

A free VPN for Swift only: change the country sites see you in, with free setup files from Proton
VPN. Only Swift's traffic goes through it; other apps keep their own connection.

- Add a location by downloading its file in Swift, or from a file or pasted text. Its key is
  locked by Android, and VPN files are never in backups.
- **Pause pages if the VPN drops**: pages wait instead of loading without it, and load by themselves
  when it reconnects.
- **Switch to another location** by itself when one stops working. **Test the locations** measures
  each one's real download speed and ping ("Fast · 12.3 Mbps · 84 ms"), and the fastest is used first.
- With no internet, or when none of the locations answers, it turns itself off and says why, so
  pages don't stay paused.
- It comes back by itself after an update or a restart, and can turn on every time Swift starts.
- Reminders before a free file stops working, and a quick settings tile; hold the VPN mark in the
  address bar to switch country.

### Look

- **The logo** is a globe with a fast orbit: in Swift in your accent colour, white on dark as the app icon.
- **Google Sans Flex** (one variable font) for all of Swift's own text, Android's and Material's parts too, and one icon style, Google's Material Symbols
  Rounded: outlined, filled when something is on.
- **As your phone is** (light or dark with Android's dark theme, the choice Swift starts with),
  light, dark, or dark at night (7 pm to 7 am), changing with a smooth fade. Sites that support
  dark mode follow it, and a dark page can be turned on for those that don't.
- **Colours**: your phone's own to start with, as in Chrome (its wallpaper colours on Android 12
  and later, Chrome's blue before); or 12 accent colours or your own, the main colour of each mode,
  ready-made mixes, and colours taken from your home page's picture.
- **Night light**: a warm layer over Swift, pages and videos too.
- **Start-up screen** in your colours, with the logo, when Swift opens on the home page; on a site
  the browser shows at once.
- Short, light animations (lists stretch softly at their ends) and a light vibration on long
  presses (which can be turned off).

### Speed on older phones

- **Lite mode** in five levels, for all sites and for each site (⋮ → Lite mode), each adding to
  the one before: **Off** (sites exactly as designed; where phones with 4 GB of memory or more
  start), **Low** (no frosted glass, less motion, lighter YouTube and TheFlixer; where other phones
  start), **Medium** (no animations, shadows, blur or filters), **High** (GIFs and sites' silent
  "GIF" videos play once, other videos start only when you touch them, fewer graphics layers, page
  animations at 30 frames a second) and **Extreme** (other sites' scripts blocked, page animations at
  15 frames a second and fewer page timers, GIFs, silent videos and moving drawings still until you
  touch them, and text shows at once while a site's font loads).
- **Battery saver**: below a level you choose, or with your phone's battery saver, Swift uses Lite
  mode Medium or higher, keeps only the open tab loaded and loads no pictures on mobile data.
- **Data saver**: on mobile data, pages load without pictures and nothing is fetched ahead of time.
  **Data used** shows each day.
- **Keep Swift running** (Settings → Speed, data & battery → Battery): asks Android to leave Swift
  running in the background so downloads and music carry on, and on Xiaomi, Redmi and POCO phones
  opens Autostart and the app's battery saver too.
- **Memory**: one engine process for all tabs (two on phones with more than 2 GB), decoded pictures capped at 48 MB. When memory
  runs low, tabs let go of their pages one at a time, the longest unused first, and in the background
  the last used ones are kept while there is room. On 2 GB phones only the open or playing tab and
  those you keep loaded stay then, and a minute after Swift goes to the background. Swift checks the phone's memory every 2 seconds and frees some (other pages,
  its own pictures, the engine's caches) before it runs out; on 2 GB phones a playing video keeps
  only itself and the open tab loaded, and a page frozen by its script is stopped. **Right now**
  shows free memory, Swift's own, loaded tabs and recent crashes.
- The cache stays under 100 MB (or 50 or 200, in Settings → Storage & data → Cache size), no
  single file over 10 MB, and Swift empties it by itself when the phone is low on space.
- Pages that stop responding offer Stop, and a crashed page loads again by itself once.

### Settings and backup

- **Settings** in plain words, laid out as Chrome's, in eleven topics that show what is set in each, with a search box
  that understands everyday words ("battery", "ads", "music") and marks the words you typed.
- **Back up and restore** settings, profiles, bookmarks, history, open tabs and groups, and site
  settings in one file. Sign-ins to sites and saved addresses can be
  added, locked with your backup password; passwords and the VPN are never in it.
- **Bring in from Chrome**: Chrome's bookmarks and history from Google Takeout's .zip (a file
  downloaded in Swift is offered at once). Its passwords stay in Google Password Manager.
- **Google backup**: Android's own backup to your Google account keeps a copy of all of this, with
  history, saved addresses and sign-ins, locked with a backup password only you know (with a hint
  you choose). It's off until you turn it on, and Swift on a new phone offers to restore it.
- **Storage**: what Swift keeps on the phone, part by part, the sites that stored data (clear each
  one) and clearing sites you haven't visited for 30 days.
- **Updates**: Swift checks at each start, offers a newer version in a window with what's new,
  and installs its own updates, signed by Swift.
- **Problem reports**: crashes and freezes with Swift's log of the last 3 days, shown to you before
  they are sent. When Android ran out of graphics memory, the report says so.

## Requirements

- Android 10 or newer on ARM phones: 32-bit (`phone` build) or 64-bit (`phone64` build), or x86_64
  for the Android emulator (`emu` build).

## Build

To build it you need:

- JDK 17 or newer
- Android SDK with platform 37.2
- A signing key in `keystore/` (not in git, see below)

```sh
./gradlew :app:assemblePhoneRelease     # 32-bit ARM APK (Swift-<version>.apk)
./gradlew :app:assemblePhone64Release   # 64-bit ARM APK (Swift-64bit-<version>.apk)
./gradlew :app:assembleEmuRelease       # x86_64 APK for the Android emulator
```

Outputs are in `app/build/outputs/apk/`.

The signing key isn't in git. Create `keystore/keystore.properties` like this:

```
storeFile=keystore/swift-release.jks
storePassword=...
keyAlias=swift
keyPassword=...
```

Keep the key safe. An update only installs over the existing app (keeping its data) if it's
signed with the same key.

## Project layout

| Path | What it is |
|---|---|
| `app/src/main/java/com/swiftbrowser/engine` | Gecko runtime and extension setup |
| `.../tabs` | Tabs, sessions and the GeckoView delegates (navigation, pop-up policy, crashes, permissions) |
| `.../adblock` | Ad-block levels, the uBlock Origin bridge and the pop-up/redirect policy |
| `.../media` | The bridge to the helper extension (video detection, speed), playback controls, read aloud |
| `.../download` | Download manager, HLS and DASH downloader, TS→MP4 remuxer, notification service |
| `.../torrent` | Torrents (libtorrent) |
| `.../vpn` | The VPN: WireGuard tunnel for Swift only, locations, encrypted setup files |
| `.../news` | The home page's news |
| `.../core` | Settings storage, the database, backups, logs and shared logic |
| `.../offline` | Saved pages: saving a page, the list, and saving pages ahead |
| `.../ui` | Activities, home page, tab grid, settings, bottom sheets and dialogs |
| `app/src/main/assets/extensions/ublock` | uBlock Origin 1.77.0, patched by `tools/update_ublock.py` |
| `app/src/main/assets/extensions/helper` | Small built-in extension used by the app |
| `tools/` | uBlock Origin update and patch script |
| `app/src/test` | Tests of the plain logic, run on the PC: `gradle :app:testEmuDebugUnitTest` |

To update uBlock Origin, run `python tools/update_ublock.py --version X.Y.Z`. It stops unless the
download matches the hash addons.mozilla.org publishes (`--skip-amo-check` to override). If
`tools/ublock-patch/swift-bridge.js` changes, also bump `UBO_BRIDGE_REV` in `Engine.kt`.

## Licences

Swift's own code is free software: you can share and change it under the **GNU General Public
License, version 3 or (at your option) any later version** (the `LICENSE` file). It has to be: it
includes a GPLv3 part (uBlock Origin).

The app lists every part with its licence and home page under About Swift → Open-source licences
(`ui/LicencesData.kt`). In short:

- GeckoView is MPL 2.0.
- uBlock Origin is GPLv3; the bundled copy is modified by adding `js/swift-bridge.js`, two
  permissions and one web-accessible page (its "page blocked" screen) to its manifest, and the
  storage and picker tweaks listed in `tools/update_ublock.py`.
- Apache 2.0: AndroidX and Media3, Material Components, Kotlin and kotlinx, the WireGuard tunnel
  library, ZXing and ZXing Android Embedded, Guava, SnakeYAML, Readability.
- MIT: libtorrent4j.
- Google Sans Flex (Swift's font) is under the SIL Open Font License, and Material Symbols (its
  icons) under Apache 2.0.
- Google Play services (brought in by GeckoView) is under the Android SDK licence.
