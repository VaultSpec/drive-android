# kotlinx.serialization: keep generated serializers
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class com.vaultspec.drive.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class com.vaultspec.drive.** { kotlinx.serialization.KSerializer serializer(...); }

# The account library and the Drive core: JNA and the generated bindings are reached by reflection
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class me.vaultspec.account.** { *; }
-keep class me.vaultspec.drive.core.** { *; }
-dontwarn java.awt.**
