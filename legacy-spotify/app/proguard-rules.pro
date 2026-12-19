# Conscrypt names Android's own older TLS classes, which only some phones have.
-dontwarn com.android.org.conscrypt.SSLParametersImpl
-dontwarn org.apache.harmony.xnet.provider.jsse.SSLParametersImpl
# Its native code calls back into these by name.
-keep class org.conscrypt.** { *; }
