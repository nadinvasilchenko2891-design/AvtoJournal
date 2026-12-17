# АвтоЖурнал: правила сжатия (R8).
# Ничего не переименовываем: стек ошибок в отчётах остаётся читаемым, а имена enum,
# сохранённые в базе и в копиях (например RecordType.SERVICE), не ломаются.
-dontobfuscate

# enum хранятся в базе по имени — сохраняем все константы и valueOf
-keep enum com.avtojournal.** { *; }

# kotlinx-serialization: сгенерированные сериализаторы и companion-объекты
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keepclassmembers class com.avtojournal.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.avtojournal.**$$serializer { *; }
-keepclasseswithmembers class com.avtojournal.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# классы, которые система создаёт по имени из манифеста/WorkManager
-keep class * extends androidx.work.ListenableWorker { <init>(...); }
-keep class * extends android.appwidget.AppWidgetProvider { *; }

# MapLibre / ML Kit тянут необязательные зависимости
-dontwarn org.maplibre.**
-dontwarn com.google.android.gms.**
-dontwarn javax.annotation.**
-dontwarn org.slf4j.**
