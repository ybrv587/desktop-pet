# Add project specific ProGuard rules here.
-keepattributes *Annotation*
-keepattributes JavascriptInterface
-keepclassmembers class com.desktoppet.app.PetWebInterface {
    @android.webkit.JavascriptInterface <methods>;
}
