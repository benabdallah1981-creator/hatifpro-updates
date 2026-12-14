plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing: set HP_KEYSTORE (path), HP_KEYSTORE_PASSWORD, HP_KEY_ALIAS, HP_KEY_PASSWORD.
// Without them the release APK is signed with the debug key (fine for testing, not for updates).
val ksPath: String? = System.getenv("HP_KEYSTORE")

android {
    namespace = "com.hatifpro.companion"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.hatifpro.companion"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("HP_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("HP_VERSION_NAME") ?: "1.0.0"
    }

    signingConfigs {
        if (ksPath != null && file(ksPath).exists()) {
            create("release") {
                storeFile = file(ksPath)
                storePassword = System.getenv("HP_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("HP_KEY_ALIAS")
                keyPassword = System.getenv("HP_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    // Robolectric (screen pictures) reads the app's resources.
    testOptions { unitTests { isIncludeAndroidResources = true } }
}

// Screen pictures (ScreensTest) only run when asked: ./gradlew testDebugUnitTest -Pscreens
tasks.withType<Test>().configureEach {
    if (!project.hasProperty("screens")) exclude("**/ScreensTest*")
    else systemProperty("screens.dir", layout.buildDirectory.dir("screens").get().asFile.absolutePath)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.04.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.6")

    testImplementation("junit:junit:4.13.2")
    testImplementation(composeBom)
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
