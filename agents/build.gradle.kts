plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.intuition.shenzhenpdf.agents"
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
    // Libraries only this module uses: full coordinates here, not in the shared catalog.
    implementation("org.nanohttpd:nanohttpd:2.3.1")          // local MCP server (USB / Wi-Fi)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")     // relay WebSocket
    implementation("io.github.java-diff-utils:java-diff-utils:4.15") // version_compare
    implementation(libs.androidx.activity.compose)            // permission request from the settings page
    implementation(libs.androidx.lifecycle.process)           // is the app on screen (approval notification)
}
