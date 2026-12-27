# Keep JSch reflection-loaded crypto/compression classes
-keep class com.jcraft.jsch.** { *; }
-dontwarn org.ietf.jgss.**
-dontwarn org.newsclub.net.unix.**
