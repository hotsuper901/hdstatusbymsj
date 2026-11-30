# Add project specific ProGuard rules here.
# Minification is currently disabled; rules below apply once R8 is enabled.

# Media3 (Transformer + Effects) ships its own consumer rules.
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
