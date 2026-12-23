plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// أرقام AdMob: تُكتب في gradle.properties، وإن بقيت فارغة تعمل الإعلانات التجريبية
val admobAppId: String = (project.findProperty("ADMOB_APP_ID") as String?).orEmpty()
    .ifBlank { "ca-app-pub-3940256099942544~3347511713" }
val admobBanner: String = (project.findProperty("ADMOB_BANNER") as String?).orEmpty()
val admobInterstitial: String = (project.findProperty("ADMOB_INTERSTITIAL") as String?).orEmpty()

android {
    namespace = "com.almaateeq.mukabbira"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.almaateeq.mukabbira"
        minSdk = 26
        targetSdk = 36
        versionCode = 7
        versionName = "1.6"
        manifestPlaceholders["admobAppId"] = admobAppId
        buildConfigField("String", "ADMOB_BANNER", "\"$admobBanner\"")
        buildConfigField("String", "ADMOB_INTERSTITIAL", "\"$admobInterstitial\"")
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        // مفتاح ثابت لملفات APK التي تُثبَّت يدويًا فقط (ليس مفتاح الرفع إلى Google Play)
        create("sideload") {
            storeFile = file("sideload.jks")
            storePassword = "mukabbira-sideload"
            keyAlias = "sideload"
            keyPassword = "mukabbira-sideload"
        }
    }

    buildTypes {
        release {
            // حماية الكود بتشويش R8 وتصغيره
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("sideload")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("com.google.android.gms:play-services-ads:23.6.0")
    implementation("com.google.android.ump:user-messaging-platform:3.1.0")
    // التحديث داخل التطبيق: المرن والإجباري
    implementation("com.google.android.play:app-update:2.1.0")
    implementation("com.google.android.play:review:2.0.2")
    // إصدارات أحدث تحلّ محل androidx.activity 1.0.0 وandroidx.fragment 1.1.0 القديمة التي نبّه عليها Play Console
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
}
