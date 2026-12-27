# Sayfadaki JavaScript'in çağırdığı köprü yöntemleri
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
# Çökme raporlarında okunabilir satır numaraları
-keepattributes SourceFile,LineNumberTable
# WireGuard: yerel kod bu sınıflara adlarıyla erişir
-keep class com.wireguard.android.backend.** { *; }
-dontwarn javax.annotation.**
