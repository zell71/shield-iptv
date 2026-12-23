# Project-specific R8 rules.

# BouncyCastle (used for Argon2id) refers to Java classes that Android doesn't have; they're never used here.
-dontwarn javax.naming.**
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.bouncycastle.mail.**

# kotlinx.serialization: keep the generated serializers for the app's @Serializable classes.
-keepclassmembers @kotlinx.serialization.Serializable class io.github.zell71.shieldiptv.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.github.zell71.shieldiptv.**$$serializer { *; }

# Strip any leftover android.util.Log calls from release builds.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
}
