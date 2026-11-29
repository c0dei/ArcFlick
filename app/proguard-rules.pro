# Keep Mozc JNI bridge class and all native/JNI methods intact for libmozc.so
-keep class com.google.android.apps.inputmethod.libs.mozc.session.MozcJni {
    *;
}

# Keep ArcFlick IME service and entry points
-keep class com.arcflick.ime.ime.ArcFlickImeService { *; }
-keep class com.arcflick.ime.MainActivity { *; }
