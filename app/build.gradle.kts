plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val generatedLegalAssets = layout.buildDirectory.dir("generated/legalAssets")
val syncLegalNotices by tasks.registering(Copy::class) {
    from(rootProject.file("LICENSE"), rootProject.file("NOTICE"), rootProject.file("THIRD_PARTY_NOTICES.md"))
    into(generatedLegalAssets.map { it.dir("legal") })
}

// Release signing comes from CI secrets (see .github/workflows/release.yml).
// Unset outside CI: debug builds are unaffected, release builds fail loudly.
val releaseKeystoreFile = System.getenv("KEYSTORE_FILE")?.let { file(it) }

// Detect the keystore format from its content (JKS magic vs PKCS12 ASN.1),
// so JKS and .p12 keystores both work without extra configuration.
val releaseKeystoreType: String? = releaseKeystoreFile?.takeIf { it.exists() }?.let { ks ->
    val header = ks.inputStream().use { it.readNBytes(4) }
    if (header.size == 4 && header[0] == 0xFE.toByte() && header[1] == 0xED.toByte() &&
        header[2] == 0xFE.toByte() && header[3] == 0xED.toByte()
    ) "JKS" else "PKCS12"
}

android {
    namespace = "com.huimaotech.rednotenotifyevo"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.huimaotech.rednotenotifyevo"
        minSdk = 26
        targetSdk = 35
        versionCode = 14
        versionName = "1.0.13"
    }

    signingConfigs {
        create("release") {
            storeFile = releaseKeystoreFile
            storeType = releaseKeystoreType
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = System.getenv("KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("release")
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

    sourceSets["main"].assets.srcDir(generatedLegalAssets)
}

tasks.named("preBuild").configure {
    dependsOn(syncLegalNotices)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    val composeBom = platform("androidx.compose:compose-bom:2026.05.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.car.app:app:1.7.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.navigation3:navigation3-runtime:1.0.0")
    implementation("androidx.navigation3:navigation3-ui:1.0.0")
    implementation("androidx.compose.material3:material3-adaptive-navigation-suite")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigationevent:navigationevent:1.2.0")
    implementation("androidx.navigationevent:navigationevent-compose:1.2.0")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    implementation("com.squareup.okhttp3:okhttp:5.3.2")
    ksp("androidx.room:room-compiler:2.8.5")
    testImplementation("com.squareup.okhttp3:mockwebserver3:5.3.2")
    testImplementation("com.squareup.okhttp3:okhttp-tls:5.3.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
