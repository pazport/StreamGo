# Release builds are optimised (R8) so the interface runs smoothly on slower TV sticks.
# The app's own classes are kept whole: kotlinx.serialization models, activities and
# receivers named in the manifest, and anything reached by name stay safe.
-keep class app.flixgoplxy.** { *; }
# Names stay as they are (only unused code is removed and the rest optimised), so nothing
# looked up by name in a library can break.
-dontobfuscate
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, SourceFile, LineNumberTable

# mpv: its native library calls back into these classes by name.
-keep class is.xyz.mpv.** { *; }
-keep class dev.jdtech.mpv.** { *; }

# kotlinx.serialization
-keepclassmembers class **$$serializer { *; }
-keepclasseswithmembers class * { kotlinx.serialization.KSerializer serializer(...); }

# Optional dependencies some libraries mention but don't need here.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
