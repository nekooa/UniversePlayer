import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

val lyricDocuments = providers.gradleProperty("lyricDocuments").orNull == "true"
val metadataLyrics = providers.gradleProperty("enableMetadataLyrics").map(String::toBooleanStrict).getOrElse(false)
val dwgLyrics = providers.gradleProperty("enableDwgLyrics").map(String::toBooleanStrict).getOrElse(false)
val includeMetadata = metadataLyrics || dwgLyrics
val lyricsAsr = providers.gradleProperty("lyricsAsr").map(String::toBooleanStrict).getOrElse(false)
val lyricsOcr = providers.gradleProperty("lyricsOcr").map(String::toBooleanStrict).getOrElse(false)
val lyricsVideo = providers.gradleProperty("lyricsVideo").map(String::toBooleanStrict).getOrElse(false)

android {
    namespace = "com.moriafly.universeplayer"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    ndkVersion = libs.versions.ndk.get()

    defaultConfig {
        applicationId = "com.moriafly.universeplayer"
        minSdk = 31
        targetSdk = 37
        versionCode = providers.gradleProperty("versionCode").orNull?.toIntOrNull() ?: 1
        versionName = providers.gradleProperty("versionName").orNull ?: "0.1.0"
        ndk.abiFilters.addAll(listOf("arm64-v8a", "x86_64"))
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // 仅当环境变量提供了 keystore 时才启用 release 签名，本地普通构建不受影响。
        val keystore = System.getenv("RELEASE_KEYSTORE_PATH")?.let(::File)?.takeIf { it.isFile }
        if (keystore != null) {
            create("release") {
                storeFile = keystore
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
        }
    }

    if (lyricDocuments) {
        sourceSets.getByName("main").kotlin.srcDir("src/lyricDocuments/kotlin")
        sourceSets.getByName("androidTest").kotlin.srcDir("src/lyricDocumentsTest/kotlin")
    } else {
        sourceSets.getByName("main").kotlin.srcDir("src/noLyricDocuments/kotlin")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures.compose = true
    buildFeatures.buildConfig = true
    defaultConfig.buildConfigField("boolean", "METADATA_LYRICS", includeMetadata.toString())
    defaultConfig.buildConfigField("boolean", "DWG_LYRICS", dwgLyrics.toString())
    sourceSets.getByName("main").kotlin.srcDir(
        if (includeMetadata) "src/metadata/kotlin" else "src/standard/kotlin",
    )
    sourceSets.getByName("androidTest").assets.srcDir("schemas")
    sourceSets.getByName("main").kotlin.srcDir(
        if (lyricsVideo) "src/lyricsVideo/kotlin" else "src/noLyricsVideo/kotlin",
    )
    if (lyricsAsr || lyricsOcr) {
        sourceSets.getByName("main").kotlin.srcDir("src/recognition/kotlin")
        sourceSets.getByName("androidTest").kotlin.srcDir("src/recognitionTest/kotlin")
    }
    if (lyricsOcr) {
        packaging.resources.merges += setOf("META-INF/LICENSE.txt", "META-INF/NOTICE.txt")
        sourceSets.getByName("main").kotlin.srcDir(
            if (lyricsVideo) "src/lyricsVideoOcr/kotlin" else "src/noLyricsVideoOcr/kotlin",
        )
    }
    for ((engine, enabled) in listOf("Asr" to lyricsAsr, "Ocr" to lyricsOcr)) {
        if (enabled) {
            sourceSets.getByName("main").apply {
                kotlin.srcDir("src/lyrics$engine/kotlin")
                res.srcDir("src/lyrics$engine/res")
            }
            sourceSets.getByName("androidTest").apply {
                kotlin.srcDir("src/lyrics${engine}Test/kotlin")
                assets.srcDir("src/lyrics${engine}Test/assets")
            }
        } else {
            sourceSets.getByName("main").kotlin.srcDir("src/noLyrics$engine/kotlin")
        }
    }
}

kotlin.compilerOptions.jvmTarget = JvmTarget.JVM_21

room {
    schemaDirectory("$projectDir/schemas")
}

val checkUiLayout by tasks.registering(Exec::class) {
    group = "verification"
    description = "Check Screen packages and Compose layout contracts. Supports --continuous."
    val script = rootProject.layout.projectDirectory.file("scripts/UiLayoutCheck.java")
    inputs.file(script)
    inputs.dir(layout.projectDirectory.dir("src/main/kotlin"))
    workingDir(rootProject.projectDir)
    executable = File(System.getProperty("java.home"), "bin/java").absolutePath
    args(script.asFile.absolutePath)
}

tasks.named("preBuild") { dependsOn(checkUiLayout) }
tasks.named("check") { dependsOn(checkUiLayout) }

dependencies {
    if (lyricsOcr) {
        implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
        implementation("org.apache.commons:commons-compress:1.28.0")
    }
    implementation(libs.accompanist.lyrics.ui)
    implementation(libs.accompanist.lyrics.core)
    implementation(libs.activity.compose)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.androidx.mediarouter)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.glasmio.scaffold)
    implementation(libs.glasmio.preference)
    implementation(libs.room.runtime)
    implementation(libs.taglib)
    if (lyricsAsr) implementation("com.alphacephei:vosk-android:0.3.75")
    ksp(libs.room.compiler)
    implementation(project(":player"))
    implementation(project(":lyrics"))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}

val lyricsArchives = providers.gradleProperty("lyricsArchives").map(String::toBooleanStrict).getOrElse(false)
android.sourceSets.getByName("main").kotlin.srcDir(
    if (lyricsArchives) "src/lyricsArchives/kotlin" else "src/noLyricsArchives/kotlin"
)

if (lyricsArchives) {
    android.packaging.resources.merges.addAll(listOf("META-INF/LICENSE.txt", "META-INF/NOTICE.txt"))
}

val lyricsInspection = providers.gradleProperty("lyricsInspection").map(String::toBooleanStrict).getOrElse(false)
android.sourceSets.getByName("main").kotlin.srcDir(
    if (lyricsInspection) "src/lyricsInspection/kotlin" else "src/noLyricsInspection/kotlin"
)

if (lyricsInspection && providers.gradleProperty("lyricsWim").map(String::toBooleanStrict).getOrElse(false)) {
    android.sourceSets.getByName("androidTest").kotlin.srcDir("src/lyricsWimTest/kotlin")
    android.sourceSets.getByName("androidTest").assets.srcDir("src/lyricsWimTest/assets")
}
