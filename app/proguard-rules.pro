# Sayfadaki JavaScript'in çağırdığı köprü yöntemleri
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
# Çökme raporlarında okunabilir satır numaraları
-keepattributes SourceFile,LineNumberTable
