import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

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

/*
 * Boox (Onyx) pen SDK, for low-latency ink on Boox e-ink tablets; only ever called on Onyx devices (BooxInk.kt).
 * Its AARs declare an app label, backup flag and permissions (Wi-Fi, Bluetooth, overlay, storage...) the pen does not
 * need, and two of them carry the same libc++_shared.so; as published they break the app's manifest merge and
 * packaging. So they are repacked here without those, and their own dependencies are declared below.
 */
val onyx: Configuration by configurations.creating {
    isCanBeConsumed = false
    exclude(group = "pub.devrel", module = "easypermissions") // only on JCenter, not used by the pen
    exclude(group = "com.tencent", module = "mmkv") // only on JCenter at that version; from Maven Central below
}

abstract class RepackOnyx : DefaultTask() {
    @get:InputFiles abstract val aars: ConfigurableFileCollection
    @get:OutputDirectory abstract val outDir: DirectoryProperty

    @TaskAction
    fun run() {
        val out = outDir.get().asFile
        out.listFiles()?.forEach { it.delete() }
        for (aar in aars.files.filter { it.name.startsWith("onyxsdk-") && it.name.endsWith(".aar") }) {
            ZipFile(aar).use { zin ->
                ZipOutputStream(File(out, aar.name).outputStream()).use { zout ->
                    for (e in zin.entries()) {
                        // pennative carries the libc++_shared.so the pen needs; drop the pen's copy.
                        if (aar.name.startsWith("onyxsdk-pen-") && e.name.endsWith("libc++_shared.so")) continue
                        var bytes = zin.getInputStream(e).readBytes()
                        if (e.name == "AndroidManifest.xml") {
                            bytes = String(bytes)
                                .replace(Regex("<uses-permission[^>]*/>"), "")
                                .replace(Regex("<uses-library[^>]*/>"), "")
                                .replace(Regex("android:(label|allowBackup)=\"[^\"]*\""), "")
                                .toByteArray()
                        }
                        zout.putNextEntry(ZipEntry(e.name))
                        zout.write(bytes)
                        zout.closeEntry()
                    }
                }
            }
        }
    }
}

val repackOnyx = tasks.register<RepackOnyx>("repackOnyx") {
    aars.from(onyx)
    outDir.set(layout.buildDirectory.dir("onyx"))
}

dependencies {
    implementation(project(":core"))
    implementation(project(":pdf"))
    implementation(libs.androidx.activity.compose)

    onyx("com.onyx.android.sdk:onyxsdk-pen:1.5.9")
    implementation(fileTree(layout.buildDirectory.dir("onyx")) { include("*.aar"); builtBy(repackOnyx) })
    // What the Onyx AARs depend on (from their POMs).
    implementation("com.alibaba.fastjson2:fastjson2:2.0.48.android8")
    implementation("com.squareup.retrofit2:retrofit:2.1.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.10.0")
    implementation("commons-io:commons-io:2.13.0")
    implementation("org.apache.commons:commons-text:1.4")
    implementation("commons-codec:commons-codec:1.13")
    implementation("io.reactivex.rxjava2:rxjava:2.1.13")
    implementation("io.reactivex.rxjava2:rxandroid:2.1.0")
    implementation("androidx.dynamicanimation:dynamicanimation:1.1.0-alpha03")
    implementation("org.greenrobot:eventbus:3.0.0")
    implementation("net.lingala.zip4j:zip4j:2.11.5")
    implementation("de.ruedigermoeller:fst:2.56")
    implementation("joda-time:joda-time:2.10.14")
    implementation("com.fasterxml.uuid:java-uuid-generator:4.1.0")
    implementation("androidx.databinding:databinding-runtime:8.8.0")
    implementation("androidx.databinding:databinding-adapters:8.8.0")
    implementation("androidx.databinding:databinding-ktx:8.8.0")
    implementation("com.tencent:mmkv:1.3.9")
    // The Onyx SDK reaches hidden Android APIs; this allows it on Android 9+ (called on Onyx devices only).
    implementation("org.lsposed.hiddenapibypass:hiddenapibypass:4.3")
}
