import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.kapt")
}

val releaseSigningFile = rootProject.file("keystore.properties")
val releaseSigning = Properties().apply {
    if (releaseSigningFile.isFile) releaseSigningFile.inputStream().use { load(it) }
}
if (gradle.startParameter.taskNames.any { it.contains("release", ignoreCase = true) } && !releaseSigningFile.isFile) {
    throw GradleException("Configure local keystore.properties before building a release")
}

android {
    namespace = "com.chinesepoetry.tv"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.chinesepoetry.tv"
        minSdk = 23
        targetSdk = 35
        versionCode = 5
        versionName = "0.1.4"
    }
    signingConfigs {
        if (releaseSigningFile.isFile) create("appRelease") {
            storeFile = rootProject.file(releaseSigning.getProperty("storeFile"))
            storePassword = releaseSigning.getProperty("storePassword")
            keyAlias = releaseSigning.getProperty("keyAlias")
            keyPassword = releaseSigning.getProperty("keyPassword")
        }
    }
    buildTypes {
        debug { signingConfigs.findByName("appRelease")?.let { signingConfig = it } }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.findByName("appRelease")
        }
    }
    buildFeatures { viewBinding = true; buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = true }
}

kapt { arguments { arg("room.schemaLocation", "$projectDir/schemas") } }

dependencies {
    implementation("androidx.constraintlayout:constraintlayout:2.2.0")
    implementation("com.github.bumptech.glide:glide:4.16.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.leanback:leanback-grid:1.0.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-savedstate:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.liulishuo.okdownload:okdownload:1.0.7")
    implementation("com.liulishuo.okdownload:okhttp:1.0.7")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}

val prepareContent by tasks.registering(Exec::class) {
    group = "content"
    description = "Build and validate the bundled content database from JSON"
    workingDir(rootProject.projectDir)
    environment("PYTHONIOENCODING", "utf-8")
    commandLine(providers.gradleProperty("pythonExecutable").orElse("python").get(), "tools/build_content_database.py")
    inputs.files(rootProject.fileTree("data/source") { include("*.json") })
    inputs.files(rootProject.file("data/schema.sql"), rootProject.file("tools/build_content_database.py"), rootProject.file("tools/game_content.py"), rootProject.file("tools/flying_content.py"))
    inputs.files(fileTree("schemas") { include("**/*.json") })
    outputs.files(file("src/main/assets/content/poetry.db"), file("src/main/assets/content/poetry.json"),
        rootProject.file("data/generated/content-report.json"), rootProject.file("data/generated/authors.json"),
        rootProject.file("data/generated/practice.json"),rootProject.file("data/generated/flying-levels-report.json"))
    outputs.dir(file("src/main/assets/content/flying"))
}
tasks.named("preBuild") { dependsOn(prepareContent) }
