-keep class com.journeyapps.barcodescanner.** { *; }
-dontwarn com.google.zxing.**
# Readable crash reports: keep class/method names and line numbers (the code is still shrunk).
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
