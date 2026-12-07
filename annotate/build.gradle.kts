plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.intuition.shenzhenpdf.annotate"
    compileSdk = libs.versions.compileSdk.get().toInt()
    defaultConfig { minSdk = libs.versions.minSdk.get().toInt() }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":core"))
    implementation(project(":pdf"))
    implementation(libs.androidx.activity.compose)
    // Boox (Onyx) pen SDK for low-latency ink on Boox e-ink tablets; only ever called on Onyx devices (BooxInk).
    // Two of its dependencies were only ever on JCenter: the permission helper is not needed for the pen, and MMKV
    // comes from Maven Central instead.
    implementation("com.onyx.android.sdk:onyxsdk-pen:1.5.9") {
        exclude(group = "pub.devrel", module = "easypermissions")
        exclude(group = "com.tencent", module = "mmkv")
    }
    implementation("com.onyx.android.sdk:onyxsdk-device:1.3.7")
    implementation("com.tencent:mmkv:1.3.9")
    // The Onyx SDK reaches hidden Android APIs; this allows it on Android 9+ (called on Onyx devices only).
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:4.3")
}
