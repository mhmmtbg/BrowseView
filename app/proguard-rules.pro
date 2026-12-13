# Sayfadaki JavaScript'in çağırdığı köprü yöntemleri
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
# WorkManager işçisi yansıma ile oluşturulur
-keep class com.mhmmtbg.browseview.adblock.FilterUpdateWorker { <init>(...); }
# Çökme raporlarında okunabilir satır numaraları
-keepattributes SourceFile,LineNumberTable
