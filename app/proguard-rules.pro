# MLBB Plus - ProGuard/R8 rules.
# The default android-optimize rules + AndroidX/Compose consumer rules cover most of this.
# Entry points are kept via the manifest automatically; these are explicit for safety.

-keep class com.mlbb.plus.ui.MainActivity { *; }
-keep class com.mlbb.plus.ui.WidgetOverlayService { *; }

# JetOverlay / OverlayLifecycleOwner are created from a Service, not referenced from the manifest.
-keep class com.mlbb.plus.ui.widgets.** { *; }

# Navigation Compose @Serializable routes (used via hasRoute / toRoute under R8 minification).
-keep,includedescriptorclasses class com.mlbb.plus.ui.navigation.** { *; }
-keepclassmembers class com.mlbb.plus.ui.navigation.** {
    *** Companion;
}
-keep class com.mlbb.plus.ui.navigation.**$*serializer { *; }

# Native methods keep their names, so JNI bindings resolve after shrinking.
-keepclasseswithmembernames class * { native <methods>; }

-dontwarn javax.inject.**
-dontwarn org.osgi.**

-keep class kotlin.Metadata { *; }
-keepattributes Signature
-dontwarn kotlin.**
