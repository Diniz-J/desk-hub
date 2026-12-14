import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.paparazzi)
}

// Credenciais do Spotify ficam fora do versionamento: lidas do local.properties
// (gitignored) ou da variavel de ambiente SPOTIFY_CLIENT_ID em CI. O Client ID
// nao e secreto (identificador publico do fluxo PKCE), mas tambem nao e
// hardcoded. Ausente, o build segue com string vazia e a integracao fica
// desconectada ate ser configurado.
val spotifyClientId: String = run {
    val props = Properties()
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { props.load(it) }
    props.getProperty("SPOTIFY_CLIENT_ID") ?: System.getenv("SPOTIFY_CLIENT_ID") ?: ""
}

android {
    namespace = "com.deskhub.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.deskhub.app"
        // minSdk 28 (Android 9): exigido pelo MediaPipe Text Embedder (cache
        // semantico on-device). O alvo e o Galaxy Tab A7 Lite (Android 11/API 30),
        // entao subir de 26 para 28 nao perde nenhum device real do projeto.
        minSdk = 28
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Config do OAuth do Spotify exposta ao codigo via BuildConfig. O
        // redirect usa um custom scheme registrado no AndroidManifest.
        buildConfigField("String", "SPOTIFY_CLIENT_ID", "\"$spotifyClientId\"")
        buildConfigField("String", "SPOTIFY_REDIRECT_URI", "\"deskhub://spotify-callback\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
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
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.foundation)

    // Persistence
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)

    // Background work (sincronizacao do Calendar)
    implementation(libs.androidx.work.runtime.ktx)

    // Networking (clima via Open-Meteo)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)

    // Autorizacao de escopos do Google Calendar (Google Identity Services)
    implementation(libs.play.services.auth)

    // Spotify: capa do album (Coil) e tokens cifrados (Security Crypto)
    implementation(libs.coil.compose)
    implementation(libs.androidx.security.crypto)

    // Wake word on-device (Vosk). JNA precisa vir como aar para empacotar as .so
    // nativas; sem o classifier @aar o Android pega so o jar e quebra em runtime.
    implementation(libs.vosk.android)
    implementation("${libs.jna.get().module}:${libs.jna.get().version}@aar")

    // Embedding de texto on-device (cache semantico): MediaPipe Text Embedder.
    implementation(libs.mediapipe.tasks.text)

    testImplementation(libs.junit)
    // Servidor HTTP local para exercitar interceptors/authenticator do Spotify
    testImplementation(libs.okhttp.mockwebserver)
    // Tempo virtual para os testes de poll/debounce do ViewModel
    testImplementation(libs.kotlinx.coroutines.test)

    debugImplementation(libs.androidx.compose.ui.tooling)
}
