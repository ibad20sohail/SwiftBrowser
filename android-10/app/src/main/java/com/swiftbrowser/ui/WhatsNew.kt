package com.swiftbrowser.ui

import android.annotation.SuppressLint
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.swiftbrowser.BuildConfig
import com.swiftbrowser.R
import com.swiftbrowser.SwiftApp
import kotlin.math.abs

/**
 * What Swift says when it starts (2.0): on the very first start a few welcome cards, and after an
 * update, once, what is new in this version. Nothing otherwise.
 */
object WhatsNew {
    /** A point of what's new; [version] is the versionCode it came in (2.9.1: an update shows only what is newer than the version before). */
    private class Item(val icon: Int, val title: String, val text: String, val version: Int = 19)

    private val NEW = listOf(
        // 3.4.0 again, in place of the first one (versionCode 49).
        Item(R.drawable.ic_tab, "Tabs stay loaded", "On phones with more than 2 GB of memory, tabs keep their pages when you leave Swift, and only the longest unused ones go when memory runs low. Settings says how many pages are loaded, and up to how many.", version = 49),
        Item(R.drawable.ic_search, "Faster search suggestions", "Google's suggestions come at every letter while you type, instead of after you stop.", version = 49),
        // 3.4.0 (versionCode 48).
        Item(R.drawable.ic_offline, "Read pages offline", "⋮ → More tools → Save offline keeps the page itself, with its pictures. Find your pages in Downloads → Saved pages; Swift never deletes them by itself. Save as PDF is its own row now.", version = 48),
        Item(R.drawable.ic_wifi, "No internet?", "When a page can't load and you have a copy, the offline page opens it with one tap. There's a small game to pass the time too.", version = 48),
        Item(R.drawable.ic_news, "Save pages ahead", "Swift can save your home page's sites and the top news on Wi-Fi, to read later without a connection. Turn it on in Settings → Speed, data & battery. Each page is deleted after 7 days.", version = 48),
        // 3.3.1 (versionCode 47).
        Item(R.drawable.ic_fullscreen, "YouTube in the small window", "YouTube keeps playing in the small window when you leave Swift. Its picture no longer freezes.", version = 47),
        Item(R.drawable.ic_tab, "No more flashes", "Opening and leaving the tab grid, opening a new tab from it and starting Swift on a website no longer flash. The page shows in place, already drawn.", version = 47),
        Item(R.drawable.ic_speed, "Faster pages", "Pages can look up and connect to what they need ahead of time again (not with Data saver), Back is instant for more pages, and sites that work like apps open sooner the next time.", version = 47),
        Item(R.drawable.ic_download, "Clearer notifications", "With several downloads, the notification shows the one that is downloading and how many are waiting. Notifications show Swift's new logo.", version = 47),
        // 3.3.0 (versionCode 46).
        Item(R.drawable.ic_vpn, "VPN in the menu", "Turn the VPN on or off from the ⋮ menu too. It always shows the same as the button on the new tab page.", version = 46),
        Item(R.drawable.ic_history, "Stay signed in", "Deleting the last hour, day or week deletes only the cookies sites set in that time, as Chrome does, so you stay signed in to Gmail and other sites you signed in to before.", version = 46),
        Item(R.drawable.ic_tab, "No flash between tabs", "A tab you go back to shows its page in place, without a dark flash or a jump, and a new tab no longer changes its news while you look.", version = 46),
        Item(R.drawable.ic_fullscreen, "Small video window", "A video playing when you leave Swift keeps playing in the small window, and its Play button starts it again.", version = 46),
        // 3.2.8 (versionCode 45).
        Item(R.drawable.ic_fullscreen, "Nothing over your videos", "The \"is full screen\" message is gone, and other messages wait until you leave full screen. Turned sideways, the video uses the whole screen.", version = 45),
        Item(R.drawable.ic_speed, "Videos remember", "Playback speed is kept for each site, and full screen starts as bright as you last made it. Choose how far a double tap skips and how fast holding plays in Settings → Videos & music.", version = 45),
        Item(R.drawable.ic_download, "Downloads that finish", "A poor connection no longer makes long downloads give up, those waiting for a connection or Wi-Fi go on with Swift in the background, and you're told when one fails.", version = 45),
        Item(R.drawable.ic_search, "Better suggestions", "Type words in any order to find a page, hold one from your history to remove it, and Find in page keeps your last search.", version = 45),
        Item(R.drawable.ic_news, "News stays where you were", "Back from a story returns to it, and the list no longer jumps while you read.", version = 45),
        // 3.2.5 (versionCode 42).
        Item(R.drawable.ic_shield, "Safer", "Pop-ups can't show another site's address, fake login sites are blocked at Balanced, and a location you allowed once isn't kept. Pages can't open other apps without a tap.", version = 42),
        Item(R.drawable.ic_key, "Passwords by Google", "Swift saves and fills passwords only through Google Password Manager. If you had passwords saved in Swift, Settings → Privacy & security moves them to Google.", version = 42),
        Item(R.drawable.ic_vpn, "Buttons that say more", "The VPN button shows the country you're in, and Ad blocker how many it blocked this week.", version = 42),
        Item(R.drawable.ic_speed, "Quicker start", "The ad blocker is ready sooner, so your first page opens sooner. News on the new tab page stays readable without a connection.", version = 42),
        Item(R.drawable.ic_palette, "Livelier", "Buttons give a little as you press them, the menu's rows fade in one after another, and long pages have a button back to the top.", version = 42),
        Item(R.drawable.ic_storage, "A weekly tidy-up", "Once a week Swift clears its own leftover files and tells you if it starts using much more space.", version = 42),
        // 3.2.4 (versionCode 41).
        Item(R.drawable.ic_search, "Suggestions as you type", "Search suggestions stay while you type and change as you go, instead of disappearing at every letter.", version = 41),
        Item(R.drawable.ic_history, "A tab's history from the menu", "Hold ← or → at the top of the ⋮ menu to see the pages before or after, and go straight to one.", version = 41),
        Item(R.drawable.ic_pin, "Pinned tabs at the top", "Pinned tabs sit in a strip at the top of the tab grid, always in reach. Tab groups show their colour.", version = 41),
        Item(R.drawable.ic_share, "More in the share panel", "Sharing a page offers Copy link, QR code and Open in incognito in Android's share panel (Android 14 and later).", version = 41),
        Item(R.drawable.ic_download, "Long downloads keep going", "On Android 14 and later, big downloads run as Android's own long transfers, so the phone is less likely to stop them.", version = 41),
        Item(R.drawable.ic_check, "Smaller things", "A light tick when a switch changes, text that fits at the largest text sizes, and a reminder that incognito screenshots stay in your Gallery.", version = 41),
        // 3.2.3 (versionCode 40).
        Item(R.drawable.ic_vpn, "VPN and Ad blocker on the new tab page", "Two buttons under AI Mode and Incognito: the VPN turns on at its fastest location with one tap, and Ad blocker opens its levels. Ad blocking starts at Balanced.", version = 40),
        Item(R.drawable.ic_more, "An even shorter menu", "The ⋮ menu has only what you use on a page; on the new tab page, only what works there. Lite mode is in Settings → Speed, data & battery, and Delete browsing data in History. Desktop site switches without closing the menu.", version = 40),
        Item(R.drawable.ic_history, "Recent tabs on their own screen", "Recent tabs opens like History and Downloads, with search.", version = 40),
        Item(R.drawable.ic_tab, "Tabs", "Closing your last tab leaves the tab grid empty instead of opening a new tab. Sideways, the tab grid shows more tabs in a row.", version = 40),
        Item(R.drawable.ic_palette, "A calmer look", "The new logo everywhere, one style of icons, messages that stand out from the page, thinner progress lines, softer letter shortcuts, choices that wrap instead of running off the screen, and Settings that keeps your place.", version = 40),
        // 3.2.2 (versionCode 39).
        Item(R.drawable.ic_ai_mode, "AI Mode on the new tab page", "The button under the search box opens Google's AI Mode, as Chrome's does. Bookmarks are in the ⋮ menu.", version = 39),
        Item(R.drawable.ic_more, "A shorter menu", "The ⋮ menu keeps what you use most. Dark mode, Full screen, Save offline, QR codes, Sleep timer and Quit are under More tools.", version = 39),
        Item(R.drawable.ic_palette, "Your phone's colours", "Swift now takes its colours from your phone, as Chrome does; colours chosen in an older Swift made it look grey. To choose your own again: Settings → Look & screen.", version = 39),
        Item(R.drawable.ic_tab, "Tabs open at once", "The tab button opens your tabs without a pause. Holding a tab opens its menu right at the tab.", version = 39),
        Item(R.drawable.ic_picture_in_picture, "Buttons on the small window", "A video in picture-in-picture has play and pause, and next and previous when the site offers them.", version = 39),
        Item(R.drawable.ic_check, "Smaller fixes", "A new app icon. Downloads asks about notifications at your first download, not when you open it. Small menus open where you tapped, and \"Delete browsing data\" has one name everywhere.", version = 39),
        // 3.2.1 (versionCode 38).
        Item(R.drawable.ic_palette, "Looks and moves like Chrome", "The address bar, the menu (now the three dots), the tab grid, the new tab page, Settings, History, Bookmarks and Downloads are laid out as Chrome's and move as Chrome's do, in your phone's own colours (Android 12 and later).", version = 38),
        Item(R.drawable.ic_dark, "Follows your phone's dark theme", "Swift is light or dark as your phone is. To choose yourself: Settings → Look & screen → Theme.", version = 38),
        Item(R.drawable.ic_lock, "Lock with your fingerprint", "Lock incognito tabs, saved passwords or all of Swift with your fingerprint or screen lock (Settings → Privacy & security → Lock).", version = 38),
        Item(R.drawable.ic_picture_in_picture, "Picture-in-picture", "A playing video carries on in a small window when you leave Swift (Settings → Videos & music).", version = 38),
        Item(R.drawable.ic_notifications, "Site notifications", "A site can ask to notify you, and does while Swift is running. Each site's choice is in its Site controls.", version = 38),
        Item(R.drawable.ic_open_new, "Links from other apps", "Apps that ask for it open links in a small Swift window over them, with \"Open in Swift\". Text you select in other apps has \"Search with Swift\".", version = 38),
        Item(R.drawable.ic_globe, "Default browser", "Make Swift the browser that opens your links: Settings → Browsing & tabs → Default browser.", version = 38),
        Item(R.drawable.ic_memory, "More tabs stay loaded", "Phones with more memory keep more tabs ready (4 on a 4 GB phone), so going back to a tab doesn't load it again.", version = 38),
        Item(R.drawable.ic_battery, "Keeps running in the background", "Settings → Speed, data & battery → Battery asks Android to leave Swift running, so downloads and music carry on. On Xiaomi phones it also opens Autostart and the battery saver.", version = 38),
        // Swift for Android 10 (its first version: its versionCode must be 36 or more for these to show after an update).
        Item(R.drawable.ic_palette, "A new logo", "Swift's logo is a globe with an orbit around it: in your accent colour in Swift, white on dark as the app icon.", version = 36),
        Item(R.drawable.ic_key, "Google Password Manager", "Swift can save and fill your passwords with Google Password Manager on your phone (Settings → Privacy & security → Passwords), and move the passwords saved in Swift there. Never in incognito.", version = 36),
        Item(R.drawable.ic_shield, "The newest Firefox engine", "Swift runs on Firefox 160, with its newest security fixes, and blocks ads with uBlock Origin 1.77.", version = 36),
        Item(R.drawable.ic_phone, "Made for Android 10 and later", "Swift uses the whole screen up to its edges, and its colours can come from your wallpaper. Files you download open in your phone's own apps. With Android's swipe navigation, swiping from the screen's edges is Android's back.", version = 36),
        Item(R.drawable.ic_memory, "Long videos without crashes", "Swift now checks the phone's memory every 2 seconds and frees some before it runs out, which used to close Swift during long videos. While a video plays, other tabs let go of their pages, and a page frozen by its script is stopped.", version = 35),
        Item(R.drawable.ic_tab, "Straight to your site", "Opening Swift on a site shows the browser at once instead of a loading screen. The page loads as soon as the ad blocker is ready, and after 8 seconds you can load it at once.", version = 35),
        Item(R.drawable.ic_lite, "Lighter High and Extreme", "Lite mode's High lets page animations run at 30 frames a second; Extreme at 15, with fewer page timers, and blocks other sites' scripts. A site that breaks: set it lower in the Lite sheet.", version = 35),
        Item(R.drawable.ic_vpn, "Real VPN speeds", "Testing the VPN's locations measures each one's download speed and ping, and the fastest is used first.", version = 35),
        Item(R.drawable.ic_refresh, "Smoother loading", "The loading line, downloads and Swift's other bars have rounded ends. Pulling a page down to reload shows Swift's moving shape.", version = 34),
        Item(R.drawable.ic_tab, "A bar at the bottom", "With the address bar at the bottom, it rides up with the keyboard instead of jumping, and the tab grid's buttons are at the bottom too. In full screen, Android's bars go as soon as the keyboard does.", version = 34),
        Item(R.drawable.ic_reopen, "Undo instead of questions", "Clearing recently closed tabs and resetting the address bar buttons happen at once, with Undo. Undo in History, Downloads and Bookmarks works for as long as its message shows. \"Bookmarked\" has an Edit button.", version = 34),
        Item(R.drawable.ic_palette, "Swift's colours all the way", "Android's own bottom bar and Swift's card in the recent apps screen take Swift's colours. Settings keeps your place when you come back from a topic.", version = 34),
        Item(R.drawable.ic_phone, "Newer phones", "Back swipes show where they lead (Android 14 and later), Android's own start screen looks like Swift's, so starting is one smooth step (Android 12 and later), and Android's own \"Copied\" isn't said twice (Android 13 and later).", version = 34),
        Item(R.drawable.ic_visibility, "Preview a link", "Hold a link and choose Preview: its page opens in a sheet over yours, without a new tab. Open in new tab keeps it.", version = 33),
        Item(R.drawable.ic_search, "Search a picture", "Hold a picture on a page and choose Search this picture to find where else it is and what it shows (Google Lens, or Bing's if Bing is your search engine).", version = 33),
        Item(R.drawable.ic_dark, "Dark pages on every site", "Settings → Look & screen → Dark pages on every site turns every site dark, not only the ones you chose; a site's own settings can keep it light.", version = 33),
        Item(R.drawable.ic_home, "Home page gradients", "The see-through address bar now lets the home page's colour gradients through too, not only your own picture.", version = 33),
        Item(R.drawable.ic_key, "Strong passwords", "On sign-up forms Swift offers a strong password, fills it in and saves it with the site.", version = 33),
        Item(R.drawable.ic_person, "Saved addresses", "Swift fills in your name, phone and address on forms, in any country. Settings → Passwords → Addresses.", version = 33),
        Item(R.drawable.ic_upload, "Export bookmarks and passwords", "Bookmarks → Export and Saved passwords → Export make files that Chrome and Firefox can bring in.", version = 33),
        Item(R.drawable.ic_fullscreen, "Full screen, smoothly", "When your phone's bars come back in full screen (for the keyboard), Swift glides out of their way, and back when they go, instead of jumping.", version = 33),
        Item(R.drawable.ic_tab, "No grey page in new tabs", "A link opened in a new tab keeps Swift's own colour until the site has drawn, instead of showing a grey page first.", version = 33),
        Item(R.drawable.ic_download, "Bring in from Chrome", "Chrome's bookmarks and history come in from Google Takeout's .zip, and its passwords from Google Password Manager's export. Settings → Storage & data → Bring in from Chrome; a file downloaded in Swift is offered at once.", version = 33),
        Item(R.drawable.ic_settings, "Simpler Settings", "Website colours in the address bar are always on; incognito pages may show in screenshots; torrents don't wait for the charger or the night; the VPN always moves to another location when one stops working; full-screen videos turn only with your phone's auto-rotate; \"Reset the menu\" is gone.", version = 33),
        Item(R.drawable.ic_image, "Pictures load softly", "News, Downloads and Continue pictures pulse gently while they load.", version = 33),
        Item(R.drawable.ic_play, "Longer videos, fewer restarts", "The ad blocker's list updates wait until Swift has been out of sight for a minute (not while you use another of Swift's screens), and background tabs let go of their pages as soon as memory runs low.", version = 33),
        Item(R.drawable.ic_dark, "Dark and light, smoothly", "Switching between dark and light (or to new colours) fades from the old colours to the new ones, and the page waits until it is drawn again.", version = 32),
        Item(R.drawable.ic_menu, "The menu stays open", "Ad blocker, Lite, Text size and the menu's other sheets open over it, and you're back in the menu when you close them.", version = 32),
        Item(R.drawable.ic_play, "Smooth movement", "Full-screen video fades through black instead of jumping, and the home page stays until the site you open from it has something to show.", version = 32),
        Item(R.drawable.ic_search, "Search marks your words", "Settings marks the words you searched for, as History and Downloads do.", version = 32),
        Item(R.drawable.ic_delete, "Cancel keeps the sheet", "Closed tabs' \"Clear this list\" and Site settings' \"Clear cookies and data\" no longer close their sheet when you tap Cancel.", version = 32),
        Item(R.drawable.ic_lite, "Lite mode High and Extreme", "A site's GIFs that are really silent videos (Reddit, X, Giphy and others) now play once at High and stay still at Extreme until you touch one; before, one tap on the page let them loop for ever. A preview you hold or swipe on plays at both levels, and at Extreme moving drawings stand still too.", version = 31),
        Item(R.drawable.ic_update, "Updates when Swift starts", "When a newer Swift is out, a window tells you as Swift starts, with what's new, and comes back at each start until you update.", version = 31),
        Item(R.drawable.ic_settings, "Simpler Settings", "Each switch says in one sentence what it does, on or off. \"Bar follows your finger\", \"Arrange the menu\" (hold a button in the menu instead) and \"Back up every week\" are gone, and Clear browsing data is only in Storage & data.", version = 31),
        Item(R.drawable.ic_tab, "New tabs", "After closing a tab, a new tab no longer shows another tab's picture while its page loads.", version = 31),
        Item(R.drawable.ic_key, "Back up to your Google account", "Swift can keep your bookmarks, history, open tabs, settings, saved passwords and sign-ins in your Google account, locked with a backup password only you know, and bring them back on a new phone. Turn it on in Settings → Storage & data.", version = 30),
        Item(R.drawable.ic_home, "Home page", "Scroll the home page and the search bar comes up in the address bar; a small button takes you back to the top. The drag handle on long pages is gone.", version = 30),
        Item(R.drawable.ic_lite, "Site menus in Lite mode", "At Lite mode Medium and higher, menus on sites like apple.com no longer get stuck: animations stay off, and sites now learn that they have ended.", version = 30),
        Item(R.drawable.ic_report, "Clearer problem reports", "After a crash, the report shows only that run's errors (not old ones again), how much graphics memory Swift used, and the sites with their own Lite level. When Swift ran out of graphics memory, it says so.", version = 30),
        Item(R.drawable.ic_lite, "Lite mode in 5 levels", "Lite mode now has levels like the ad blocker: Off, Low, Medium, High and Extreme, for all sites and for each site, from Lite in the ⋮ menu. The button shows the level. \"Show sites as designed\" is Lite mode Off.", version = 29),
        Item(R.drawable.ic_storage, "A cache that stays small", "Swift's cache stays under 100 MB (it could grow to 200 MB in a few hours). Choose 50, 100 or 200 MB in Settings → Storage & data.", version = 29),
        Item(R.drawable.ic_delete, "Clearing data", "Clearing data from all time no longer closes Swift, and it says how much space was freed.", version = 29),
        Item(R.drawable.ic_vpn, "VPN turns itself off", "With no internet, or when none of your locations answers, the VPN turns itself off and says why, instead of holding pages back.", version = 29),
        Item(R.drawable.ic_shield, "Ad blocker button", "The Ad blocker button in the ⋮ menu lights up while ads are blocked on the site.", version = 29),
        Item(R.drawable.ic_settings, "Between the phone's bars", "On Android 15 and later the address bar no longer sits under the clock and battery, and pages no longer run under the navigation bar.", version = 28),
        Item(R.drawable.ic_image, "Pictures on big sites", "On sharper screens, pictures on big sites like apple.com no longer stay empty: Swift gives pictures room in proportion to the screen.", version = 28),
        Item(R.drawable.ic_swap, "Links to other apps", "Phone numbers, messages, the Play Store and links to apps open their app again on Android 11 and later, instead of \"No app on your phone can open this link\".", version = 28),
        Item(R.drawable.ic_folder, "Downloads in your Download folder", "On Android 11 and later, downloads go to your Download folder (Download/Swift) as on older phones, where your gallery and other apps see them. Before, they stayed inside Swift.", version = 28),
        Item(R.drawable.ic_tab, "Quick settings tiles", "The New tab and Swift VPN tiles in your phone's quick settings open Swift again on Android 14 and later.", version = 28),
        Item(R.drawable.ic_download, "Download notifications", "On Android 13 and later Swift asks once, at your first download, to show its notifications: progress and \"Downloaded\". Downloads Android stops after 6 hours in the background go on when you open Swift.", version = 28),
        Item(R.drawable.ic_speed, "A start that says what it's doing", "When Swift has something to load, its start screen stays with a loader and says what's happening: the browser, the ad blocker, the VPN, then your page. No more blurry picture or blank flash.", version = 27),
        Item(R.drawable.ic_news, "News with pictures", "News stories on the home page now come with their pictures, as cards. With Data saver on mobile data they stay text only.", version = 27),
        Item(R.drawable.ic_tune, "Settings in plain words", "Every setting now says what it does for you, and each is where you'd look for it. Videos & music and Downloads have their own topics, and nothing is folded away under Advanced.", version = 27),
        Item(R.drawable.ic_palette, "One calm look", "The same cards, bars, margins, icons and spacing on every screen, clearer cards and softer pictures in the dark look, rounded site icons, and small drawings on empty screens.", version = 27),
        Item(R.drawable.ic_image, "How clear your home picture is", "Settings → Home & news → Background of the home page has a slider, from soft to the picture exactly as it is. The picture now runs behind the address bar too, and the text and buttons on it pick the colour that reads.", version = 27),
        Item(R.drawable.ic_speed, "Everything moves the same way", "Buttons, dialogs, sheets, lists and screens now respond with the same short, light motion. Dialogs and sheets open twice as fast, and Downloads has been tidied up to match.", version = 27),
        Item(R.drawable.ic_storage, "More room for the web cache", "Swift no longer limits its web cache to 20 MB, so sites you visit often load faster. It's still emptied by itself when your phone is almost full.", version = 27),
        Item(R.drawable.ic_pin, "Pin, mute and list your tabs", "Hold a tab to pin it: pinned tabs come first and stay open when you close all. A tab playing sound has a speaker to mute it, also in the ⋮ menu. The button next to search shows your tabs as a compact list.", version = 26),
        Item(R.drawable.ic_tab, "A group's tabs by the address bar", "On a tab in a group, its other tabs sit in a strip by the address bar: tap one to switch, + opens another in the group (Settings → Browsing & tabs).", version = 26),
        Item(R.drawable.ic_image, "Your home page, your way", "Settings → Home & news → Background: a soft colour gradient or a picture of your own behind the home page.", version = 26),
        Item(R.drawable.ic_font, "Swift's own font and icons", "Swift's text is in Google Sans Flex, Google's new font, and its icons in one rounded style: outlined, filled when something is on.", version = 26),
        Item(R.drawable.ic_palette, "Colours from your picture", "Look & screen → Colours → From your picture: Swift's colours made from your home page's picture or your phone's wallpaper.", version = 26),
        Item(R.drawable.ic_bar_colour, "Sites colour the address bar", "A site's own colour fills the address bar (you can turn it off in Look & screen).", version = 26),
        Item(R.drawable.ic_settings, "Rounded groups, big titles", "Settings, History, Bookmarks and Downloads show their rows in rounded groups, under a big title that moves up as you scroll.", version = 26),
        Item(R.drawable.ic_tune, "A fresher look", "Bolder headings, buttons that change shape as you press them, menus and panels on springs, a new loading shape, a sepia page in reader view (Aa) and a home-screen widget in your colours.", version = 26),
        Item(R.drawable.ic_tab, "Tabs", "Double-tap the tab button to go back to the tab you were on before. Tab pictures stay inside their cards, and a tab without a picture shows its site's icon. Long pages get a handle at the right edge to move through them fast.", version = 25),
        Item(R.drawable.ic_palette, "Look and feel", "Messages come in your colours, switches slide, buttons spring and tick when pressed, holding an icon shows its name, and the phone's bars no longer flash as Settings opens in full screen.", version = 25),
        Item(R.drawable.ic_download, "Downloads", "A ring round the menu button shows how far downloads have come, finished videos show a picture, and website videos say how long is left.", version = 25),
        Item(R.drawable.ic_tab, "Tabs stay loaded in Settings", "Opening Settings no longer unloads your other tabs: Swift waits until you have left Swift for a minute. Right now (Settings → Speed & memory) says when tabs were last unloaded, and why.", version = 24),
        Item(R.drawable.ic_movie, "More website videos", "Videos sent as DASH, which many video sites use, are found on pages and download as one MP4 with sound, in your phone's language when there is a choice. A stream's download no longer jumps to half way once its sound is in.", version = 24),
        Item(R.drawable.ic_swap, "Home page order", "Continue now comes first, under the search box. Settings → Home & news → Order of the home page puts the parts in the order you like; nothing is left out.", version = 24),
        Item(R.drawable.ic_info, "Swift's licence", "Swift's own code is under the GNU GPL, version 3 or later, as About → Open-source licences now says.", version = 24),
        Item(R.drawable.ic_incognito, "Incognito leaves nothing behind", "Site settings changed in an incognito tab (desktop site, text size, ad blocking and more) now last only until you close your incognito tabs. Before, they were saved and went into backups.", version = 23),
        Item(R.drawable.ic_tab, "Keep a tab loaded", "Hold a tab in the tab grid and choose Keep loaded: Swift won't unload it to save memory. A lower number of tabs kept loaded now applies at once.", version = 23),
        Item(R.drawable.ic_shield, "Memory and security at a glance", "Settings → Speed & memory → Right now shows free memory, Swift's own and its loaded tabs. Privacy & security → Security status shows what is on, and what Swift has checked.", version = 23),
        Item(R.drawable.ic_download, "Backups say what they did", "Restoring a backup says exactly what it added. A backup made by a newer Swift is refused instead of half read.", version = 23),
        Item(R.drawable.ic_palette, "A softer look", "A softer accent in the dark look, a lighter home page and new Continue cards.", version = 23),
        Item(R.drawable.ic_tab, "Lighter pop-ups and tabs", "Links that open a new tab load once, not twice: the hidden copy that kept using memory is gone, and sign-in pop-ups work again. A tab you used for a long time stays loaded when you switch away.", version = 22),
        Item(R.drawable.ic_shield, "Ads blocked from the first page", "After a restart, pages wait for the ad blocker (or tap Load now). If a page loaded before it was ready, Swift offers to reload it.", version = 22),
        Item(R.drawable.ic_lock, "Safer browsing", "Pages can't fake Google in the address bar, long addresses show their real ending, QR codes show where they lead first, and a page can't trap you with endless messages. Incognito and saved passwords stay out of screenshots.", version = 22),
        Item(R.drawable.ic_vpn, "VPN, backups and settings", "If the VPN was on, it comes back by itself after a restart, with pages waiting. Settings search finds what you type, and About lists the open-source parts.", version = 22),
        Item(R.drawable.ic_person, "Your Google account on each profile", "The profiles list, the profile button and the home page show the Google account signed in to each profile, with its name and photo. Swift sees it on Google's own pages, never in incognito.", version = 22),
        Item(R.drawable.ic_torrent, "Torrents", "Tap a magnet link or open a .torrent file, choose its files (junk is left unticked) and it downloads in Downloads. Torrents pause while Swift's VPN is on and stop sharing once they are done.", version = 21),
        Item(R.drawable.ic_download, "Downloads", "Filters for videos, torrents and other files, Pause all in the notification, and downloads keep going with the screen off.", version = 21),
        Item(R.drawable.ic_check, "Smaller fixes", "Panels scroll back up without closing, and a new choice: sorting downloads into folders."),
    )

    private class Card(val icon: Int, val title: String, val text: String)

    private val WELCOME = listOf(
        Card(R.drawable.ic_shield, "Ads blocked on every site", "Swift's ad blocker stops ads, pop-ups and trackers. Choose how strict it is with the Ad blocker button on the new tab page."),
        Card(R.drawable.ic_headphones, "Music and videos keep playing", "They go on when you switch tabs, open another app or turn the screen off. Set a sleep timer from the notification."),
        Card(R.drawable.ic_lite, "Smooth on your phone", "If sites feel slow, raise Lite mode in Settings → Speed, data & battery (for one site, in its Site controls): Medium or higher scrolls the smoothest."),
    )

    /** At start: the welcome on a new install, what's new after an update. */
    /** 3.0.9: whether something was shown (then a newer Swift waits for the next start). */
    fun showOnStart(a: MainActivity): Boolean {
        val prefs = SwiftApp.prefs
        val seen = prefs.seenVersion
        prefs.seenVersion = BuildConfig.VERSION_CODE
        val info = try {
            a.packageManager.getPackageInfo(a.packageName, 0)
        } catch (_: Exception) {
            null
        }
        val newInstall = seen == 0 && info != null && info.firstInstallTime == info.lastUpdateTime
        return when {
            newInstall && !prefs.welcomeDone -> {
                welcome(a)
                true
            }
            // Never recorded (an update from 1.8 or older), or an older version than this one.
            !newInstall && seen < BuildConfig.VERSION_CODE -> {
                whatsNew(a, seen)
                true
            }
            else -> false
        }
    }

    /** What's new in this version, as a sheet of short points. */
    fun whatsNew(a: MainActivity, seen: Int = 0) {
        val items = NEW.filter { it.version > seen }.ifEmpty { NEW }
        val col = Sheets.column(a)
        col.addView(LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dp(a, 24), Ui.dp(a, 8), Ui.dp(a, 24), Ui.dp(a, 12))
            addView(android.widget.ImageView(a).apply { setImageDrawable(Ui.logo(a)) }, LinearLayout.LayoutParams(Ui.dp(a, 56), Ui.dp(a, 56)))
            addView(Ui.text(a, Ui.Type.HEADLINE, "What's new in Swift ${BuildConfig.VERSION_NAME}").apply {
                gravity = Gravity.CENTER
                setPadding(0, Ui.dp(a, 12), 0, 0)
            })
        })
        for (item in items) {
            col.addView(LinearLayout(a).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(Ui.dp(a, 24), Ui.dp(a, 10), Ui.dp(a, 24), Ui.dp(a, 10))
                // Neutral: up to 55 of them, and the words are what to read.
                addView(Ui.iconBadge(a, item.icon, 40, tint = Ui.text(a), fill = Ui.color(a, R.color.surface_alt)), LinearLayout.LayoutParams(Ui.dp(a, 40), Ui.dp(a, 40)).apply { marginEnd = Ui.dp(a, 16) })
                addView(LinearLayout(a).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(Ui.text(a, Ui.Type.SUBTITLE, item.title))
                    addView(Ui.text(a, Ui.Type.BODY_SECONDARY, item.text).apply { setPadding(0, Ui.dp(a, 2), 0, 0) })
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            })
        }
        lateinit var dialog: com.google.android.material.bottomsheet.BottomSheetDialog
        dialog = Sheets.sheet(a, col, footer = Sheets.wideButton(a, "Got it") { dialog.dismiss() })
        dialog.showImmersive()
    }

    /** The first start: three short cards over the browser, swiped or stepped through. */
    @SuppressLint("ClickableViewAccessibility")
    fun welcome(a: MainActivity) {
        val root = a.findViewById<FrameLayout>(R.id.root) ?: return
        var index = 0
        val overlay = FrameLayout(a).apply {
            setBackgroundColor(Ui.color(a, R.color.page_bg))
            elevation = Ui.dpf(a, 30f)
            isClickable = true
            isFocusable = true
        }
        val box = MaxWidthLayout(a).apply { maxWidthDp = 440 }
        val column = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dp(a, 32), Ui.dp(a, 24), Ui.dp(a, 32), Ui.dp(a, 32))
        }
        val card = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val icon = Ui.iconBadge(a, WELCOME[0].icon, 140, tint = Ui.accent(a))
        val title = Ui.text(a, Ui.Type.HEADLINE, "").apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(a, 40), 0, 0)
        }
        val text = Ui.text(a, Ui.Type.BODY, "", Ui.textSecondary(a)).apply {
            gravity = Gravity.CENTER
            setPadding(0, Ui.dp(a, 12), 0, 0)
        }
        card.addView(icon)
        card.addView(title)
        card.addView(text)
        val dots = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val dotColours = IntArray(WELCOME.size) { Ui.color(a, R.color.outline) }
        repeat(WELCOME.size) { i ->
            dots.addView(View(a).apply { background = Ui.circle(dotColours[i]) }, LinearLayout.LayoutParams(Ui.dp(a, 8), Ui.dp(a, 8)).apply { setMargins(Ui.dp(a, 4), 0, Ui.dp(a, 4), 0) })
        }
        val skip = TextView(a).apply {
            this.text = "Skip"
            Ui.style(this, Ui.Type.LABEL, Ui.textSecondary(a))
            gravity = Gravity.CENTER
            setPadding(Ui.dp(a, 20), 0, Ui.dp(a, 20), 0)
            background = Ui.ripple(a, null, 24)
        }
        // Wide enough for its longest words, so it doesn't jump when they change.
        val next = MaterialButton(a).apply { minWidth = Ui.dp(a, 140) }
        val buttons = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(skip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(a, 52)))
            addView(View(a), LinearLayout.LayoutParams(0, 1, 1f))
            addView(next, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(a, 52)))
        }
        column.addView(View(a), LinearLayout.LayoutParams(1, 0, 1f))
        column.addView(card)
        column.addView(View(a), LinearLayout.LayoutParams(1, 0, 1f))
        column.addView(dots, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = Ui.dp(a, 24) })
        column.addView(buttons)
        // 3.0: it scrolls when taller than the screen (a turned phone cut off Next and Skip); when it
        // fits, it fills the screen as before, the card in the middle.
        val scroller = android.widget.ScrollView(a).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        box.addView(scroller, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        overlay.addView(box, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        fun bind(animate: Int) {
            val c = WELCOME[index]
            val set = {
                icon.setImageDrawable(Ui.icon(a, c.icon, Ui.accent(a)))
                title.text = c.title
                text.text = c.text
                card.contentDescription = "${c.title}. ${c.text}"
            }
            if (animate == 0) {
                set()
            } else {
                Motion.pageOut(card) {
                    set()
                    Motion.pageIn(card, if (animate > 0) Motion.FORWARD else Motion.BACK)
                }
            }
            for (i in 0 until dots.childCount) {
                val colour = if (i == index) Ui.accent(a) else Ui.color(a, R.color.outline)
                val from = dotColours[i]
                if (from == colour) continue
                dotColours[i] = colour
                val dot = dots.getChildAt(i).background as android.graphics.drawable.GradientDrawable
                if (animate == 0) {
                    dot.setColor(colour)
                } else {
                    android.animation.ValueAnimator.ofArgb(from, colour).apply {
                        duration = Motion.SHORT
                        interpolator = Motion.standard
                        addUpdateListener { dot.setColor(it.animatedValue as Int) }
                        start()
                    }
                }
            }
            val last = index == WELCOME.size - 1
            next.text = if (last) "Start browsing" else "Next"
            when {
                animate == 0 -> skip.visibility = if (last) View.INVISIBLE else View.VISIBLE
                last -> if (skip.visibility == View.VISIBLE) Motion.fadeOut(skip, toDy = 0, gone = false)
                // Also when it was on its way out.
                skip.visibility != View.VISIBLE || skip.alpha < 1f -> Motion.fadeIn(skip, fromDy = 0, duration = Motion.SHORT)
            }
        }

        var back: androidx.activity.OnBackPressedCallback? = null

        fun finish() {
            SwiftApp.prefs.welcomeDone = true
            back?.remove()
            Motion.fadeOut(overlay, toDy = 0, duration = Motion.NORMAL) { root.removeView(overlay) }
        }

        fun go(step: Int) {
            val target = index + step
            if (target >= WELCOME.size) {
                finish()
                return
            }
            if (target < 0) return
            index = target
            bind(step)
        }

        // Back steps back through the cards, then closes them (rather than leaving Swift).
        back = object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (index > 0) go(-1) else finish()
            }
        }.also { a.onBackPressedDispatcher.addCallback(a, it) }
        next.setOnClickListener { go(1) }
        skip.setOnClickListener { finish() }
        // A sideways swipe moves between the cards too.
        val swipes = GestureDetector(a, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (abs(vx) < abs(vy) || abs(vx) < 400) return false
                go(if (vx < 0) 1 else -1)
                return true
            }
        })
        overlay.setOnTouchListener { _, ev -> swipes.onTouchEvent(ev) }
        // The scrolling box takes the touches on the card now: it hears the sideways swipes too, and
        // still scrolls.
        scroller.setOnTouchListener { _, ev ->
            swipes.onTouchEvent(ev)
            false
        }
        bind(0)
        root.addView(overlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        Motion.fadeIn(card, fromDy = 24, duration = Motion.LONG)
    }
}
