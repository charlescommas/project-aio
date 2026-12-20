plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.aio.headunit"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.aio.headunit"
        minSdk = 21
        targetSdk = 22
        versionCode = 1
        versionName = "0.2.0"
        // Only English strings from libraries (the app itself is English); trims resources.arsc.
        resourceConfigurations += listOf("en")
    }

    buildTypes {
        release {
            // R8 shrinks the code and resources: this is what gets the APK well under the debug size.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with the standard debug key so the release APK installs directly (sideloading, not Play).
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    lint {
        // The tablet runs Android 5.1 (targetSdk 22 on purpose); Play-store style checks do not apply to a sideloaded app.
        checkReleaseBuilds = false
        abortOnError = false
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    val media3 = "1.5.0"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")

    implementation("com.google.guava:guava:33.3.1-android")

    // Offline vector map rendering (works on Android 4+)
    val mapsforge = "0.21.0"
    implementation("org.mapsforge:mapsforge-core:$mapsforge")
    implementation("org.mapsforge:mapsforge-map:$mapsforge")
    implementation("org.mapsforge:mapsforge-map-reader:$mapsforge")
    implementation("org.mapsforge:mapsforge-themes:$mapsforge")
    implementation("org.mapsforge:mapsforge-map-android:$mapsforge")
    implementation("com.caverock:androidsvg:1.4")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20231013") // android.jar only has stubs of org.json in unit tests
}
