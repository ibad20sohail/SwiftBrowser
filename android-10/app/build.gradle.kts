import java.util.Properties

plugins {
    // Kotlin is built in since AGP 9.
    id("com.android.application")
}

// Signing key lives outside version control. Keep keystore/ safe: updates must be
// signed with the same key or Android refuses to install them over the old app.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.swiftbrowser"
    // 37.2: what GeckoView 160 is built against (Android 17's second update of its APIs).
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.swiftbrowser.app"
        // Android 10 and newer (Swift for Android 7 is in ../android-7).
        minSdk = 29
        // 36: every screen is laid out behind Android's bars (EdgeToEdge).
        targetSdk = 36
        versionCode = 38
        versionName = "3.2.1"
    }

    flavorDimensions += "abi"
    productFlavors {
        // Phones that run only 32-bit ARM apps, released as Swift-<version>.apk.
        create("phone") {
            dimension = "abi"
            ndk { abiFilters += listOf("armeabi-v7a") }
        }
        // 3.0.6: newer phones, released as Swift-64bit-<version>.apk. Android 14 and later warn that a
        // 32-bit-only app "isn't compatible with the latest version of Android", and phones with only
        // 64-bit support can't install one at all. The same app, the same engine, 64-bit.
        create("phone64") {
            dimension = "abi"
            ndk { abiFilters += listOf("arm64-v8a") }
        }
        // Same app for the x86_64 Android emulator on the PC, used for testing.
        create("emu") {
            dimension = "abi"
            ndk { abiFilters += listOf("x86_64") }
        }
    }

    signingConfigs {
        create("release") {
            if (!keystoreProps.isEmpty) {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Swift for Android 10: no desugaring. Android 10 has the newer Java classes (java.time) the
        // WireGuard library uses, and the library doesn't ask for it.
    }

    buildFeatures {
        buildConfig = true
    }

    androidResources {
        // The default pattern drops folders starting with "_", which removes uBlock Origin's
        // _locales folder and makes GeckoView reject the extension.
        ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:.*:!CVS:!thumbs.db:!picasa.ini:!*~"
        // Swift for Android 10: the engine's omni.ja uncompressed, as Firefox has it: the engine reads it
        // straight from the APK instead of unpacking parts of it into each of its processes' memory.
        noCompress += "ja"
        // Swift is in English: the libraries' own texts in other languages stay out.
        localeFilters += "en"
    }

    packaging {
        jniLibs {
            // Keep the engine's native libraries uncompressed in the APK so Android loads them
            // straight from it instead of unpacking a second copy: the APK file is larger, but the
            // installed app takes about 60 MB less space on the phone.
            useLegacyPackaging = false
            // Only used to analyse crash dumps for Mozilla's crash reporter, which Swift doesn't use;
            // Swift for Android 10: so is libcrashtools (6 MB), which nothing in the engine loads.
            excludes += "**/libminidump_analyzer.so"
            excludes += "**/libcrashtools.so"
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

// Configurations for one flavour + build type combination must be declared before use.
val emuDebugImplementation: Configuration = configurations.maybeCreate("emuDebugImplementation")

/**
 * Swift for Android 10: libtorrent's native library (14-16 MB) is kept compressed in the APK, as the
 * asset torrent/libtorrent4j.bin (a .so would be stored uncompressed), not among the native libraries (stored uncompressed, see packaging):
 * the APK is about 9 MB smaller. Swift unpacks it the first time torrents are used (TorrentLib).
 * By flavour: libtorrent4j's artifact for it, and the ABI folder the library is in.
 */
val torrentNative = mapOf("phone" to ("arm" to "armeabi-v7a"), "phone64" to ("arm64" to "arm64-v8a"), "emu" to ("x86_64" to "x86_64"))
for (flavor in torrentNative.keys) {
    configurations.maybeCreate("torrentLib${flavor.replaceFirstChar { it.uppercase() }}").apply {
        isCanBeConsumed = false
        isTransitive = false
    }
}

abstract class TorrentLibAsset : DefaultTask() {
    @get:InputFiles
    abstract val jars: ConfigurableFileCollection

    @get:Input
    abstract val abi: Property<String>

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @get:javax.inject.Inject
    abstract val files: FileSystemOperations

    @get:javax.inject.Inject
    abstract val archives: ArchiveOperations

    @TaskAction
    fun copy() {
        val folder = abi.get()
        val jarFiles = jars.files
        files.sync {
            into(output)
            includeEmptyDirs = false
            for (jar in jarFiles) {
                from(archives.zipTree(jar)) {
                    include("lib/$folder/libtorrent4j.so")
                    eachFile { path = "torrent/libtorrent4j.bin" }
                }
            }
        }
    }
}

androidComponents {
    onVariants { variant ->
        val flavor = variant.flavorName ?: return@onVariants
        val native = torrentNative[flavor] ?: return@onVariants
        val task = tasks.register<TorrentLibAsset>("torrentLibAsset${variant.name.replaceFirstChar { it.uppercase() }}") {
            jars.from(configurations.named("torrentLib${flavor.replaceFirstChar { it.uppercase() }}"))
            abi.set(native.second)
        }
        variant.sources.assets?.addGeneratedSourceDirectory(task, TorrentLibAsset::output)
    }
}

dependencies {
    // Firefox engine, kept up to date with Firefox (Swift for Android 7 stays on 143, its last).
    val geckoview = "160.0.20261116130455"
    "phoneImplementation"("org.mozilla.geckoview:geckoview-armeabi-v7a:$geckoview")
    "phone64Implementation"("org.mozilla.geckoview:geckoview-arm64-v8a:$geckoview")
    "emuImplementation"("org.mozilla.geckoview:geckoview-x86_64:$geckoview")

    implementation("androidx.core:core:1.19.1")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.activity:activity:1.13.0")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.lifecycle:lifecycle-runtime:2.11.1")
    // 3.2.1: links other apps open in a small browser of Swift's over them (Custom Tabs): the
    // service and the names apps speak to it with.
    implementation("androidx.browser:browser:1.9.0")
    implementation("com.google.android.material:material:1.14.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    // The VPN (2.1): the official WireGuard tunnel (Apache-2.0), for Proton VPN's free servers.
    implementation("com.wireguard.android:tunnel:1.0.20260102")
    // 2.2: scanning QR codes with the camera (ZXing).
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    // Its QR reader, newer than the 3.4.1 it comes with.
    implementation("com.google.zxing:core:3.5.4")
    // 3.0.2: DASH streams (.mpd) found on pages and saved as one MP4: Media3's DASH manifest reader
    // (Apache-2.0); only that part of it is used (Dash.kt), the rest is left out of the APK.
    implementation("androidx.media3:media3-exoplayer-dash:1.11.1")
    // 2.9.2: torrents (Torrents) with libtorrent, the C++ engine of qBittorrent and Deluge, through
    // libtorrent4j (MIT). The native part comes per ABI, like the flavors. (Swift for Android 7 stays on
    // 2.1.0-38: from 2.1.0-39 on the native library is built for Android 9.)
    val libtorrent4j = "2.1.0-39"
    implementation("org.libtorrent4j:libtorrent4j:$libtorrent4j")
    // Swift for Android 10: its native library goes in as a compressed asset (see TorrentLibAsset below).
    for ((flavor, native) in torrentNative) "torrentLib${flavor.replaceFirstChar { it.uppercase() }}"("org.libtorrent4j:libtorrent4j-android-${native.first}:$libtorrent4j")
    // 3.0: the home page picture's EXIF (its turn), read the same way on every Android version.
    implementation("androidx.exifinterface:exifinterface:1.4.2")

    // 3.0: tests of the plain logic (addresses, file names, backups) that run on the PC.
    testImplementation("junit:junit:4.13.2")

    // Reports leaked screens and objects in test builds on the PC emulator only.
    emuDebugImplementation("com.squareup.leakcanary:leakcanary-android:2.14")
}
