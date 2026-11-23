# GeckoView ships its own consumer rules inside the AAR.
# Keep line numbers so crash logs from the phone are readable.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# snakeyaml (a GeckoView dependency) references java.beans, which Android doesn't have.
# GeckoView only uses it for its debug config file, so these classes are never needed.
-dontwarn java.beans.**

# SnakeYAML names its loggers after its own package (TypeDescription: getPackage().getName()).
# AGP 9's R8 moves renamed classes into the top package, where Android has no Package for
# them: the engine crashed at start reading Swift's start-up config. Its classes keep their names.
-keepnames class org.yaml.snakeyaml.**

# GeckoView's native code (libxul) looks up its Java classes and members through JNI at
# startup. Swift for Android 10: GeckoView's own rules (in its AAR, as Firefox ships with) keep
# exactly those (@WrapForJNI, @JNITarget, @ReflectionTarget, @WebRTCJNITarget, the
# org.mozilla.geckoview API); keeping every class of org.mozilla and org.webrtc whole, as Swift
# did, kept about 0.5 MB of code nothing uses.
-dontwarn org.mozilla.**

# 2.9.2, torrents (libtorrent4j). Its native library calls back into the generated SWIG classes
# (and looks them up by name), so they keep their names and members.
-keep class org.libtorrent4j.swig.** { *; }
-dontwarn org.libtorrent4j.**
