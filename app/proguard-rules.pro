# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.

# Gson reads the generic element types of persisted collections at runtime.
-keepattributes Signature
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# app_process (root) and Shizuku instantiate these privileged entry points by name.
-keep class com.rbn.qtsettings.platform.privileged.PrivilegedServer {
    public static void main(java.lang.String[]);
}
-keep class com.rbn.qtsettings.platform.privileged.PrivilegedUserService {
    public <init>();
}
