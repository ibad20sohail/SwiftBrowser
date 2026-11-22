package com.swiftbrowser.ui

/**
 * 3.0: what Swift is made of, for About Swift → Open-source licences: each component in the app, its
 * licence as its own files name it, and its home page. NOTICE texts are the ones the components ship.
 */
internal object LicencesData {
    class Component(
        val name: String,
        val version: String,
        val licence: String,
        val licenceUrl: String,
        val home: String,
        val note: String? = null,
        val notice: String? = null,
    )

    val components: List<Component> = listOf(
        // 3.0.2: Swift itself, under the GPL as the GPLv3 parts it includes require (LICENSE in its repository).
        Component(
            name = "Swift",
            version = com.swiftbrowser.BuildConfig.VERSION_NAME,
            licence = "GNU General Public License v3.0 or later",
            licenceUrl = "https://www.gnu.org/licenses/gpl-3.0.html",
            home = "https://github.com/ibad20sohail/SwiftBrowser",
            note = "This browser's own code, whose source is on GitHub: you may share and change it under " +
                "the GPL. It has to be under the GPL, as it includes uBlock Origin, which is GPLv3.",
        ),
        Component(
            name = "GeckoView",
            version = "160.0.1",
            licence = "Mozilla Public License 2.0",
            licenceUrl = "https://www.mozilla.org/MPL/2.0/",
            home = "https://mozilla.github.io/geckoview/",
            note = "Firefox's engine. It includes code from many other projects, listed on the page " +
                "about:license. Parts used: geckoview-armeabi-v7a (geckoview-arm64-v8a in the 64-bit " +
                "Swift). Its video player is AndroidX Media3 (below). Source code of this release: " +
                "https://hg.mozilla.org/releases/mozilla-release/rev/b1145b0710192f716be5f59f5b2dfeed650d5294",
        ),
        Component(
            name = "uBlock Origin",
            version = "1.77.0",
            licence = "GNU General Public License v3.0",
            licenceUrl = "https://www.gnu.org/licenses/gpl-3.0.html",
            home = "https://github.com/gorhill/uBlock",
            note = "The ad blocker built into Swift, by Raymond Hill and contributors. Swift's copy is " +
                "modified, and its source code is in Swift's GitHub repository: " +
                "https://github.com/ibad20sohail/SwiftBrowser. It includes small libraries from other " +
                "projects (such as CodeMirror, CSSTree and js-beautify, MIT License), whose licences are " +
                "kept with them.",
        ),
        Component(
            name = "Readability",
            version = "",
            licence = "Apache License 2.0",
            licenceUrl = "https://www.apache.org/licenses/LICENSE-2.0.txt",
            home = "https://github.com/mozilla/readability",
            note = "Reader view: finds the article in a page. Mozilla's library, based on Arc90's " +
                "readability.js (Copyright (c) 2010 Arc90 Inc).",
        ),
        Component(
            name = "AndroidX libraries",
            version = "",
            licence = "Apache License 2.0",
            licenceUrl = "https://www.apache.org/licenses/LICENSE-2.0.txt",
            home = "https://developer.android.com/jetpack/androidx",
            note = "Google's Android support libraries (Jetpack). Parts used: activity 1.13.0; annotation " +
                "(annotation-jvm) 1.11.0 and annotation-experimental 1.6.0; appcompat and " +
                "appcompat-resources 1.8.0; arch core-common and core-runtime 2.2.0; cardview 1.0.0; " +
                "collection (collection-jvm) 1.7.0; concurrent-futures 1.2.0; constraintlayout 2.2.1 and " +
                "constraintlayout-core 1.1.1; coordinatorlayout 1.1.0; core and core-ktx 1.19.1; " +
                "core-viewtree 1.0.0; cursoradapter 1.0.0; customview 1.2.0; customview-poolingcontainer " +
                "1.0.0; drawerlayout 1.1.1; dynamicanimation 1.1.0; emoji2 and emoji2-views-helper " +
                "1.3.0; exifinterface 1.4.2; fragment 1.5.4; graphics-shapes (graphics-shapes-android) " +
                "1.0.1; interpolator 1.0.0; lifecycle 2.11.1 (lifecycle-common, lifecycle-common-jvm, " +
                "lifecycle-livedata, lifecycle-livedata-core, lifecycle-livedata-core-ktx, " +
                "lifecycle-process, lifecycle-runtime, lifecycle-runtime-android, lifecycle-viewmodel, " +
                "lifecycle-viewmodel-android, lifecycle-viewmodel-savedstate, " +
                "lifecycle-viewmodel-savedstate-android); loader 1.0.0; navigationevent " +
                "(navigationevent-android) 1.0.0; profileinstaller 1.4.0; recyclerview 1.4.0; " +
                "resourceinspection-annotation 1.0.1; runtime-annotation (runtime-annotation-android) " +
                "1.9.0; savedstate and savedstate-android 1.4.0; startup-runtime 1.1.1; tracing 1.2.0; " +
                "transition 1.5.0; vectordrawable and vectordrawable-animated 1.1.0; versionedparcelable " +
                "1.1.1; viewpager 1.0.0; viewpager2 1.1.0-beta02.",
        ),
        Component(
            name = "AndroidX Media3",
            version = "1.11.1",
            licence = "Apache License 2.0",
            licenceUrl = "https://www.apache.org/licenses/LICENSE-2.0.txt",
            home = "https://github.com/androidx/media",
            note = "The engine's video player, and the reader of DASH video streams' manifests (.mpd), for " +
                "saving them. Parts used: common, container, database, datasource, decoder, exoplayer, " +
                "exoplayer-dash, exoplayer-hls, extractor.",
        ),
        Component(
            name = "desugar_jdk_libs",
            version = "2.1.5",
            licence = "GNU General Public License v2.0 with the Classpath Exception",
            licenceUrl = "https://github.com/google/desugar_jdk_libs/blob/master/LICENSE",
            home = "https://github.com/google/desugar_jdk_libs",
            note = "A small part of OpenJDK's Java library (such as dates and times, which the VPN needs), " +
                "built into the app because the VPN's library asks for it.",
        ),
        Component(
            name = "Error Prone annotations",
            version = "2.15.0",
            licence = "Apache License 2.0",
            licenceUrl = "https://www.apache.org/licenses/LICENSE-2.0.txt",
            home = "https://errorprone.info",
            note = "Markers in the code of other libraries, such as Material Components.",
        ),
        Component(
            name = "Google Sans Flex",
            version = "5.000",
            licence = "SIL Open Font License 1.1",
            licenceUrl = "https://openfontlicense.org/open-font-license-official-text/",
            home = "https://github.com/googlefonts/googlesans-flex",
            note = "Swift's own font: one variable font made from it (regular to bold, the optical sizes for " +
                "small text to big titles, narrower widths), also used on Swift's own pages (reader view, " +
                "error pages), with the Latin and Vietnamese letters, punctuation and " +
                "common symbols. Copyright 2025 The Google Sans " +
                "Flex Project Authors. “Google”, “Google Sans” and “Google Sans Flex” are " +
                "trademarks of Google LLC; Swift isn't affiliated with or endorsed by Google.",
        ),
        Component(
            name = "Google Play services",
            version = "",
            licence = "Android Software Development Kit License",
            licenceUrl = "https://developer.android.com/studio/terms.html",
            home = "https://developers.google.com/android/guides/overview",
            note = "Google's own code, not open source. GeckoView uses it to sign in to sites with passkeys " +
                "and security keys. Parts used: play-services-fido 21.2.0, play-services-base 18.5.0, " +
                "play-services-basement 18.5.0 and play-services-tasks 18.2.0. They include open-source " +
                "parts that Google lists with them (such as Protocol Buffers, Guava, Tink, Dagger and " +
                "Kotlin), under the Apache License 2.0, BSD and MIT licences.",
        ),
        Component(
            name = "Guava",
            version = "33.3.1-android",
            licence = "Apache License 2.0",
            licenceUrl = "https://www.apache.org/licenses/LICENSE-2.0.txt",
            home = "https://github.com/google/guava",
            note = "Google's core libraries for Java, used by Media3. Parts used: guava 33.3.1-android " +
                "and failureaccess 1.0.2 (and listenablefuture, an empty placeholder).",
        ),
        Component(
            name = "JetBrains Java Annotations",
            version = "23.0.0",
            licence = "Apache License 2.0",
            licenceUrl = "https://www.apache.org/licenses/LICENSE-2.0.txt",
            home = "https://github.com/JetBrains/java-annotations",
            note = "Markers in the code of the Kotlin libraries.",
        ),
        Component(
            name = "JSpecify",
            version = "1.0.0",
            licence = "Apache License 2.0",
            licenceUrl = "https://www.apache.org/licenses/LICENSE-2.0.txt",
            home = "https://github.com/jspecify/jspecify",
            note = "Markers in the code of the AndroidX libraries.",
        ),
        Component(
            name = "Kotlin standard library",
            version = "2.4.21",
            licence = "Apache License 2.0",
            licenceUrl = "https://www.apache.org/licenses/LICENSE-2.0.txt",
            home = "https://kotlinlang.org/",
            note = "The basic library of Kotlin, the language Swift is written in. Parts used: kotlin-stdlib " +
                "2.2.21 and kotlin-stdlib-jdk7 1.9.0 (empty, kept for older libraries).",
        ),
        Component(
            name = "kotlinx.coroutines",
            version = "1.11.0",
            licence = "Apache License 2.0",
            licenceUrl = "https://www.apache.org/licenses/LICENSE-2.0.txt",
            home = "https://github.com/Kotlin/kotlinx.coroutines",
            note = "Runs Swift's work in the background without freezing the screen. Parts used: " +
                "kotlinx-coroutines-core, kotlinx-coroutines-core-jvm and kotlinx-coroutines-android.",
        ),
        Component(
            name = "kotlinx.serialization",
            version = "1.7.3",
            licence = "Apache License 2.0",
            licenceUrl = "https://www.apache.org/licenses/LICENSE-2.0.txt",
            home = "https://github.com/Kotlin/kotlinx.serialization",
            note = "Used by the AndroidX libraries. Parts used: kotlinx-serialization-core and " +
                "kotlinx-serialization-core-jvm.",
        ),
        Component(
            name = "libtorrent4j",
            version = "2.1.0-39",
            licence = "MIT License",
            licenceUrl = "https://github.com/aldenml/libtorrent4j/blob/master/LICENSE.md",
            home = "https://github.com/aldenml/libtorrent4j",
            note = "Torrents: libtorrent, the engine of qBittorrent and Deluge, for Java. Parts used: " +
                "libtorrent4j and its native library, libtorrent4j-android-arm (libtorrent4j-android-arm64 " +
                "in the 64-bit Swift). The native library " +
                "includes libtorrent 2.1.0 (BSD 3-Clause License, with a few small parts under the zlib " +
                "licence or in the public domain), Boost 1.90 (Boost Software License 1.0), OpenSSL 3.5.5 " +
                "(Apache License 2.0) and, for WebTorrent, libdatachannel and libjuice (Mozilla Public " +
                "License 2.0, source: https://github.com/paullouisageneau), usrsctp (BSD 3-Clause " +
                "License) and plog (MIT License).",
        ),
        Component(
            name = "Material Components for Android",
            version = "1.14.0",
            licence = "Apache License 2.0",
            licenceUrl = "https://www.apache.org/licenses/LICENSE-2.0.txt",
            home = "https://github.com/material-components/material-components-android",
            note = "Buttons, menus, sheets and other parts of Swift's screens.",
        ),
        Component(
            name = "Material Symbols",
            version = "2025",
            licence = "Apache License 2.0",
            licenceUrl = "https://www.apache.org/licenses/LICENSE-2.0.txt",
            home = "https://github.com/google/material-design-icons",
            note = "Swift's icons (3.0.4), in the Rounded style: outlined, and filled when something is on.",
        ),
        // 3.0.4: network folders.
        Component(
            name = "SnakeYAML",
            version = "2.2",
            licence = "Apache License 2.0",
            licenceUrl = "https://www.apache.org/licenses/LICENSE-2.0.txt",
            home = "https://bitbucket.org/snakeyaml/snakeyaml",
            note = "Reads YAML files; GeckoView uses it for its start-up settings.",
        ),
        Component(
            name = "WireGuard tunnel library",
            version = "1.0.20260102",
            licence = "Apache License 2.0",
            licenceUrl = "https://www.apache.org/licenses/LICENSE-2.0.txt",
            home = "https://www.wireguard.com/",
            note = "The VPN's engine. Its native part includes wireguard-go (MIT License), built with the Go " +
                "runtime and Go's x/crypto, x/net and x/sys libraries (BSD 3-Clause License), and the wg " +
                "and wg-quick tools from wireguard-tools (GNU General Public License v2.0, source: " +
                "https://git.zx2c4.com/wireguard-tools/).",
        ),
        Component(
            name = "ZXing",
            version = "3.5.4",
            licence = "Apache License 2.0",
            licenceUrl = "https://www.apache.org/licenses/LICENSE-2.0.txt",
            home = "https://github.com/zxing/zxing",
            note = "Reads QR codes (its core library).",
        ),
        Component(
            name = "ZXing Android Embedded",
            version = "4.3.0",
            licence = "Apache License 2.0",
            licenceUrl = "https://github.com/journeyapps/zxing-android-embedded/blob/master/COPYING",
            home = "https://github.com/journeyapps/zxing-android-embedded",
            note = "The camera screen for scanning QR codes.",
        ),
    )
}
