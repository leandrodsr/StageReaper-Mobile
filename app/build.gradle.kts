import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.net.URI
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val appVersionName: String = providers.gradleProperty("stagereaper.versionName").get()
val appVersionCode: Int = appVersionName.split(".").let { p ->
    require(Regex("(0|[1-9][0-9]*)(\\.(0|[1-9][0-9]?)){1,2}").matches(appVersionName)) {
        "stagereaper.versionName deve ser X.Y ou X.Y.Z, com Y e Z de 0 a 99 (ex.: 7.9 ou 7.8.1)"
    }
    p[0].toInt() * 10000 + p[1].toInt() * 100 + (p.getOrNull(2)?.toInt() ?: 0)
}

android {
    namespace = "com.stagereaper.console"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.stagereaper.console"
        minSdk = 29
        targetSdk = 36
        // v6.1: versão única em gradle.properties (stagereaper.versionName), lida também pelo workflow de Release.
        // Regra: X.0 só para marcos finais aprovados; rodadas de correção usam .1, .2, .3…
        // versionCode = maior×10000 + menor×100 + patch (7.8.1 → 70801, 7.9 → 70900, 8.0 → 80000): sempre crescente.
        // Até a V7.8 era maior×100 + menor (7.8 → 708); a fórmula nova fica acima de todos os códigos já publicados.
        versionName = appVersionName
        versionCode = appVersionCode
        // v6.2: Token de leitura dos Releases (segredo RELEASE_READ_TOKEN no CI). Vazio em builds locais; o Token
        // manual do Perfil sempre tem prioridade (StudioReleaseToken).
        val releaseToken = (System.getenv("RELEASE_READ_TOKEN") ?: "").trim().replace("\\", "").replace("\"", "")
        buildConfigField("String", "GITHUB_RELEASE_TOKEN", "\"$releaseToken\"")

        // v7.0: todos os aparelhos-alvo (Galaxy S25 e afins) são 64-bit
        ndk {
            abiFilters += listOf("arm64-v8a")
        }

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
            // v7.0 (7.5.2): R8 + encolhimento de recursos no release; regras em proguard-rules.pro (JNI, ONNX Runtime,
            // alphaTab). O APK publicado continua sendo o debug até o release minificado ser validado no aparelho.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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


    buildFeatures {
        compose = true
        prefab = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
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
            // v7.4: modelo Basic Pitch (Spotify, Apache-2.0, 230 KB) baixado no build — 0 bytes no repositório
            assets.srcDir(layout.buildDirectory.dir("generated/studio-model-assets"))
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        // v7.0 (7.5): zero avisos do Kotlin é regra — qualquer aviso novo quebra o build
        allWarningsAsErrors.set(true)
        // A API Kotlin do alphaTab é marcada com estes opt-ins (transpilada do TypeScript)
        optIn.addAll(
            "kotlin.ExperimentalUnsignedTypes",
            "kotlin.contracts.ExperimentalContracts"
        )
    }
}

// Fonte única do manual: copia a cópia da raiz para os assets a cada build (sem duplicar o arquivo no repo)
val copyManualAsset = tasks.register<Copy>("copyManualAsset") {
    from(rootProject.file("MANUAL_STAGEREAPER.md"))
    into(layout.buildDirectory.dir("generated/manual-assets"))
}
// v7.4: Basic Pitch (ICASSP 2022, ONNX) de um commit fixo do repositório oficial, conferido por SHA-256
val basicPitchCommit = "fa5997af0a8210982619003269994a1be25eddf3"
val basicPitchSha256 = "2c3c1d144bfa61ad236e92e169c13535c880469a12a047d4e73451f2c059a0ec"
val basicPitchOut = layout.buildDirectory.file("generated/studio-model-assets/models/basic_pitch_nmp.onnx")
val fetchBasicPitchModel = tasks.register("fetchBasicPitchModel") {
    outputs.file(basicPitchOut)
    doLast {
        val target = basicPitchOut.get().asFile
        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        if (target.isFile && sha256(target.readBytes()) == basicPitchSha256) return@doLast
        val url = "https://raw.githubusercontent.com/spotify/basic-pitch/$basicPitchCommit/basic_pitch/saved_models/icassp_2022/nmp.onnx"
        // v7.8a-2: o GitHub às vezes devolve HTTP 503; tenta 3 vezes (espera 2 s e 4 s) antes de derrubar o build
        val attempts = 3
        var bytes = ByteArray(0)
        for (attempt in 1..attempts) {
            try {
                bytes = URI(url).toURL().openConnection().apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                }.getInputStream().use { it.readBytes() }
                break
            } catch (e: java.io.IOException) {
                if (attempt == attempts) throw e
                logger.warn("Basic Pitch: tentativa $attempt de $attempts falhou (${e.message}); tentando de novo")
                Thread.sleep(2_000L * attempt)
            }
        }
        check(sha256(bytes) == basicPitchSha256) { "Basic Pitch: SHA-256 não confere ($url)" }
        target.parentFile.mkdirs()
        target.writeBytes(bytes)
    }
}
tasks.named("preBuild") {
    dependsOn(copyManualAsset)
    dependsOn(fetchBasicPitchModel)
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation(platform("androidx.compose:compose-bom:2024.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.media:media:1.7.0")
    // v7.8b-4: 1.8.1 → 1.9.3, a primeira com liboboe.so em páginas de 16 KB
    implementation("com.google.oboe:oboe:1.9.3")

    // v7.0 Estúdio: partitura/tablatura (MPL-2.0). Só desenha e recebe a posição do motor Oboe (modo External Media).
    // v7.4: 1.6.3 → 1.8.4 (última estável compilada com Kotlin 2.2 — a 1.9.0 exige Kotlin 2.4/AGP 9, migração à parte).
    // A 1.8 corrigiu na origem a corrida do cursor (internalCursorUpdateBeat) que o ScoreRenderGate contorna.
    implementation("net.alphatab:alphaTab:1.8.4")
    // O alphaTab 1.8.4 traz androidx.core 1.17; ele só usa `androidx.core.view.children` (antigo), então o core fica na
    // 1.16.0 — a mesma que o alphaTab 1.6.3 trazia. v7.8b-4: o compileSdk 36 já aceitaria a 1.17, mas subir não é preciso.
    constraints {
        implementation("androidx.core:core:1.16.0") { version { strictly("1.16.0") } }
        implementation("androidx.core:core-ktx:1.16.0") { version { strictly("1.16.0") } }
        // v7.8b-4: só a parte nativa do alphaSkia, 3.4.135 → 3.5.147, que traz a libalphaskiajni.so em páginas de 16 KB. As classes
        // Java e as funções JNI são as mesmas; o alphaTab continua na 1.8.4. Apagar quando o alphaTab trouxer a 3.5 ou mais nova.
        implementation("net.alphatab:alphaSkia-android:3.5.147") { version { strictly("3.5.147") } }
    }
    testImplementation("junit:junit:4.13.2")
    // v6.6: org.json real nos testes JVM (o android.jar só tem stubs) — cadeia da transcrição lê o .beatmap
    testImplementation("org.json:json:20240303")

    // v7.4 Estúdio: ONNX Runtime (MIT) — Basic Pitch embutido + separador neural opcional (XNNPACK/NNAPI)
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")

    // CameraX para gravação de vídeo sincronizada com o áudio da mesa (XR12 / Momix)
    // v7.8b-4: 1.3.4 → 1.4.2; a libimage_processing_util_jni.so só vem em páginas de 16 KB a partir da 1.4
    val cameraxVersion = "1.4.2"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-video:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")
}

// v6.6: números da cadeia da transcrição × gabaritos (TranscriptionChainTest) no log do CI
tasks.withType<Test>().configureEach {
    testLogging {
        showStandardStreams = true
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
