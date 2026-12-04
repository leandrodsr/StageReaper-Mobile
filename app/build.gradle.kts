plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.stagereaper.console"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.stagereaper.console"
        minSdk = 29
        targetSdk = 34
        versionCode = 3
        versionName = "1.2"

        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17 -O3"
                arguments += "-DANDROID_STL=c++_shared"
            }
        }
    }

    signingConfigs {
        create("release") {
            val ksPath = System.getenv("KEYSTORE_PATH")
            if (!ksPath.isNullOrBlank() && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("debug") {
            val releaseSign = signingConfigs.findByName("release")
            if (releaseSign?.storeFile != null) {
                signingConfig = releaseSign
            }
        }
        getByName("release") {
            isMinifyEnabled = false
            val releaseSign = signingConfigs.findByName("release")
            if (releaseSign?.storeFile != null) {
                signingConfig = releaseSign
            }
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
        prefab = true
        buildConfig = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.8"
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // Manual Oficial offline: o MANUAL_STAGEREAPER.md da raiz do repositório entra nos assets do APK
    sourceSets {
        getByName("main") {
            assets.srcDir(layout.buildDirectory.dir("generated/manual-assets"))
        }
    }
}

// Fonte única do manual: copia a cópia da raiz para os assets a cada build (sem duplicar o arquivo no repo)
val copyManualAsset = tasks.register<Copy>("copyManualAsset") {
    from(rootProject.file("MANUAL_STAGEREAPER.md"))
    into(layout.buildDirectory.dir("generated/manual-assets"))
}
tasks.named("preBuild") {
    dependsOn(copyManualAsset)
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation(platform("androidx.compose:compose-bom:2024.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.media:media:1.7.0")
    implementation("com.google.oboe:oboe:1.8.1")

    // CameraX para gravação de vídeo sincronizada com o áudio da mesa (XR12 / Momix)
    val cameraxVersion = "1.3.4"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-video:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")
}
