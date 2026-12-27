# CaptureMain is started by name through app_process, so its name must survive shrinking.
-keep class io.github.exulansis404.callrecorder.capture.CaptureMain { *; }
-keep class io.github.exulansis404.callrecorder.capture.** { *; }

# The ADB library and its TLS provider use reflection internally.
-keep class io.github.muntashirakon.adb.** { *; }
-keep class org.conscrypt.** { *; }
-keep class sun.security.** { *; }
-dontwarn org.conscrypt.**
-dontwarn sun.security.**
-dontwarn org.bouncycastle.**
-dontwarn javax.annotation.**
