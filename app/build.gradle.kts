plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.avtojournal"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.avtojournal.app"
        minSdk = 26
        targetSdk = 36 // Google Play с 31.08.2026 берёт только 36+; ставится по-прежнему с Android 8 (minSdk)
        versionCode = 58
        versionName = "4.44.1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Ключ подписи (с 4.25.0, новый): в репозитории лежит ТОЛЬКО зашифрованный signing/release.p12.enc.
    // Сборка на GitHub расшифровывает его паролем из секрета SIGNING_PASSWORD (шаг «Ключ подписи» в build.yml).
    // Пароля нет (сборка у себя без секрета) — подписываем отладочным ключом: такой APK НЕ ставится поверх настоящего.
    // Старый ключ avtojournal.keystore удалён: он лежал открыто в публичном репозитории.
    val signPass = System.getenv("SIGNING_PASSWORD").orEmpty()
    val signFile = file("signing/release.p12")
    val hasReleaseKey = signPass.isNotEmpty() && signFile.exists()
    signingConfigs {
        create("personal") {
            if (hasReleaseKey) {
                storeFile = signFile
                storeType = "pkcs12"
                storePassword = signPass
                keyAlias = "avtojournal"
                keyPassword = signPass
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("personal") else signingConfigs.getByName("debug")
        }
        release {
            // сжатие: выкидываем неиспользуемый код и ресурсы (приложение ~в 2 раза легче).
            // Имена классов не переименовываем (-dontobfuscate) — отчёты об ошибках читаются как есть.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("personal") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    // Распознавание текста на фото (одометр, колонка, чек) — на телефоне, через сервисы Google Play
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    // карта: MapLibre (OpenGL ES) + бесплатные тайлы OpenFreeMap
    implementation("org.maplibre.gl:android-sdk-opengl:13.7.1")
    // тот же OkHttp, которым пользуется MapLibre: скачанные города отдаём карте из телефона (data/OfflineMaps.kt)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // ---- Тесты ----
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-intents:3.7.0") // «галерея» для робота
}
