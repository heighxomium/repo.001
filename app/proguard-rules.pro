# MLBB Plus - ProGuard/R8 rules.
# The default android-optimize rules + AndroidX/Compose consumer rules cover most of this.
# Entry points are kept via the manifest automatically; these are explicit for safety.

-keep class com.mlbb.plus.ui.MainActivity { *; }
-keep class com.mlbb.plus.ui.WidgetOverlayService { *; }

# ui/widgets needs no keep. Nothing in the package is reached reflectively -- no Class.forName,
# no Parcelable, no @Serializable -- and its entry points (JetOverlay, OverlayLifecycleOwner) are
# called from WidgetOverlayService, which is kept above, so R8 traces them from that root. The
# blanket `-keep com.mlbb.plus.ui.widgets.** { *; }` this file used to carry therefore bought
# nothing and cost renaming plus member shrinking across the whole overlay package.
# Proof is a release build: the `build` and `release` stages run assembleRelease and
# hardening_lanes, which requires R8 renaming evidence in the mapping (support/docs/main/hardening.md §6).

# Navigation Compose @Serializable routes (used via hasRoute / toRoute under R8 minification).
-keep,includedescriptorclasses class com.mlbb.plus.ui.navigation.** { *; }
-keepclassmembers class com.mlbb.plus.ui.navigation.** {
    *** Companion;
}
-keep class com.mlbb.plus.ui.navigation.**$*serializer { *; }
-dontwarn org.tukaani.xz.**
-dontwarn org.brotli.dec.**
-dontwarn com.github.luben.zstd.**
-dontwarn org.objectweb.asm.**
-dontwarn javax.inject.**
-dontwarn org.osgi.**

-keep class kotlin.Metadata { *; }
-keepattributes Signature
-dontwarn kotlin.**

# ---------------------------------------------------------------------------
# Logging (support/docs/main/hardening.md §1)
# ---------------------------------------------------------------------------

# Verbose and debug log calls are deleted from a release build, together with the messages they
# would have built. `Diag` also guards them with `BuildConfig.DEBUG`, so a release APK has two
# independent reasons not to pay for `Diag.data.d { "..." }`.
#
# Informational, warning and error calls are deliberately KEPT: they are what a player's bug report
# is made of, and the download log they feed is a product feature rather than a debugging aid.
# Deleting them would make the diagnostic worse in exchange for nothing measurable.
-assumenosideeffects class android.util.Log {
    public static *** v(...);
    public static *** d(...);
}

# ---------------------------------------------------------------------------
# Release hardening (support/docs/main/hardening.md)
# ---------------------------------------------------------------------------

# RootBeer reaches its native library from Java, and the JNI symbols are named
# Java_com_scottyab_rootbeer_RootBeerNative_<method>. Renaming either the class or the
# native methods breaks System.loadLibrary + JNI resolution in a release build.
-keep class com.scottyab.rootbeer.RootBeerNative { *; }
-keepclasseswithmembernames class com.scottyab.rootbeer.** {
    native <methods>;
}

# Security diagnostics are addressed by name in unit tests (Robolectric) and read the
# build-time test-key fingerprint; keep the seams stable but let R8 rename internals.
-keep class com.mlbb.plus.security.IntegrityConfig { *; }
