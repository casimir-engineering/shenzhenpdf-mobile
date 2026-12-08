plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// -PidSuffix=<name> installs side by side: com.intuition.shenzhenpdf.<name>, labelled "ShenzhenPDF <name>".
val idSuffix: String = providers.gradleProperty("idSuffix").orNull?.trim().orEmpty()
// -PwithoutFriends leaves Shenzhen Friends out (test builds on shared devices: installing it creates an identity).
val withoutFriends: Boolean = providers.gradleProperty("withoutFriends").isPresent
require(idSuffix.matches(Regex("[a-z0-9_]*"))) { "idSuffix must be lower-case letters, digits or _: $idSuffix" }

android {
    namespace = "com.intuition.shenzhenpdf"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.intuition.shenzhenpdf" + (if (idSuffix.isEmpty()) "" else ".$idSuffix")
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = providers.gradleProperty("szpdfVersionCode").get().toInt()
        versionName = providers.gradleProperty("szpdfVersionName").get()
        manifestPlaceholders["appLabel"] = "ShenzhenPDF" + (if (idSuffix.isEmpty()) "" else " $idSuffix")
        buildConfigField("String", "ID_SUFFIX", "\"$idSuffix\"")
        ndk { abiFilters += "arm64-v8a" }
    }

    // Every build is signed with this Mac's debug key, the key SZ Cast and SZ Tunnel use, so the updater can
    // install a release over a debug build and the other way round.
    signingConfigs {
        create("sz") {
            storeFile = file(System.getProperty("user.home") + "/.android/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("sz")
        }
        release {
            signingConfig = signingConfigs.getByName("sz")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
    packaging {
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "DebugProbesKt.bin", "kotlin-tooling-metadata.json")
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core"))
    implementation(project(":updates"))
    // Feature modules: found at run time through their manifest meta-data, never named in :app code.
    implementation(project(":pdf"))
    implementation(project(":markdown"))
    implementation(project(":annotate"))
    implementation(project(":review"))
    if (!withoutFriends) implementation(project(":friends"))
    implementation(project(":agents"))

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.compose.ui.tooling.preview)

    // Libraries only the app uses go here with full coordinates.
    debugImplementation(libs.compose.ui.tooling)
}
