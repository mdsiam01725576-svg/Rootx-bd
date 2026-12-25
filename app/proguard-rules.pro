# Hardening & Obfuscation Rules for ROOTX BD release builds
-repackageclasses 'o'
-allowaccessmodification
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# Strip debug, info, verbose, and warning logs from release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
}

# Keep @Keep annotated Firestore/serialization models only; fully obfuscate security & auth logic
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class com.example.hardware.** { *; }
