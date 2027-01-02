import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Firebase (anında bildirim): app/google-services.json varsa etkinleşir; yoksa derleme yine çalışır.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

// İmza: proje kökünde keystore.properties varsa release otomatik imzalanır (örnek: keystore.properties.example)
val keystoreFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply { if (keystoreFile.exists()) keystoreFile.inputStream().use { load(it) } }

android {
    namespace = "com.selcukyus.adaymemur"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.selcukyus.adaymemur"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "1.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Yayın ayarları — boş bırakılan özellik uygulamada görünmez
        buildConfigField("String", "SITE_URL", "\"https://sinekvalesii.github.io/adaymemur\"")
        // İlan verisi: 15 dakikada bir güncellenen site
        buildConfigField("String", "DATA_URL", "\"https://adaymemur.com.tr\"")
        buildConfigField("String", "SUPABASE_URL", "\"https://hnoomaavdayjrhthohnj.supabase.co\"")
        buildConfigField("String", "SUPABASE_KEY", "\"sb_publishable_YOrBA_yuUG0-2ggXPZ8EVQ_7MxM3tme\"")
        buildConfigField("String", "DESTEK_EPOSTA", "\"selcukyuss@gmail.com\"")
        buildConfigField("String", "ADMOB_BANNER_ID", "\"\"")
        buildConfigField("int", "ERKEN_ERISIM_DK", "60")
        buildConfigField("int", "UCRETSIZ_KAYIT_LIMITI", "10")
        // AdMob uygulama kimliği: şimdilik Google'ın resmî TEST kimliği (reklam birimi boşken reklam çıkmaz)
        // AdMob uygulama kimliği: gradle.properties içinde ADMOB_APP_ID=ca-app-pub-...~... ; yoksa Google test kimliği
        manifestPlaceholders["admobAppId"] = (project.findProperty("ADMOB_APP_ID") as String?) ?: "ca-app-pub-4294846689001509~1860286583"
    }

    signingConfigs {
        if (keystoreFile.exists()) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystoreFile.exists()) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        abortOnError = false
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    val composeBom = platform("androidx.compose:compose-bom:2025.05.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.navigation:navigation-compose:2.9.0")
    implementation("androidx.work:work-runtime-ktx:2.10.2")
    implementation("androidx.browser:browser:1.8.0")
    implementation("androidx.core:core-splashscreen:1.0.1")

    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("io.coil-kt.coil3:coil-compose:3.2.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.2.0")

    implementation("com.android.billingclient:billing-ktx:8.0.0")
    implementation("com.google.android.gms:play-services-ads:24.4.0")
    implementation("com.google.android.ump:user-messaging-platform:3.2.0")
    implementation("com.google.android.play:review-ktx:2.0.2")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation(platform("com.google.firebase:firebase-bom:34.2.0"))
    implementation("com.google.firebase:firebase-messaging")
}
