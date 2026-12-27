import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.net.URI
import java.util.zip.ZipInputStream

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

// Авто-версия из CI: VERSION_NAME / VERSION_CODE приходят из GitHub Actions.
// Локально (без env) — fallback 1.0 / 1.
val envVersionName: String = System.getenv("VERSION_NAME")?.trim().orEmpty()
val envVersionCode: Int? = System.getenv("VERSION_CODE")?.trim()?.toIntOrNull()

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.vmergevpn.k7m9xp"
    minSdk = 24
    targetSdk = 36
    versionCode = envVersionCode ?: 1
    versionName = envVersionName.ifEmpty { "1.0" }

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    val envFile = rootProject.file(".env")
    val presenceFromEnvFile = if (envFile.exists()) {
      envFile.readLines(Charsets.UTF_8)
        .map { it.removePrefix("\uFEFF").trim() }
        .firstOrNull { it.startsWith("PRESENCE_API_URL=") }
        ?.substringAfter("PRESENCE_API_URL=")
        ?.trim()
        ?.trim('"')
        .orEmpty()
    } else {
      ""
    }
    val presenceApiUrl = (System.getenv("PRESENCE_API_URL")?.trim()?.trim('"') ?: "")
      .ifEmpty { presenceFromEnvFile }
      .ifEmpty { "https://v-merge-vpn-client.qazplmd-com.workers.dev" }
      .replace("\\", "\\\\")
      .replace("\"", "\\\"")
    buildConfigField("String", "PRESENCE_API_URL", "\"$presenceApiUrl\"")
  }

  signingConfigs {
    create("release") {
      val githubKeystore = System.getenv("KEYSTORE_FILE")
      val keystoreFile = if (githubKeystore != null) rootProject.file(githubKeystore) else null
      if (keystoreFile != null && keystoreFile.exists()) {
        storeFile = keystoreFile
        storePassword = System.getenv("KEYSTORE_PASSWORD")
        keyAlias = System.getenv("KEY_ALIAS")
        keyPassword = System.getenv("KEY_PASSWORD")
      } else {
        val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
        storeFile = rootProject.file(keystorePath)
        storePassword = System.getenv("STORE_PASSWORD") ?: System.getenv("KEYSTORE_PASSWORD")
        keyAlias = System.getenv("KEY_ALIAS") ?: "upload"
        keyPassword = System.getenv("KEY_PASSWORD")
      }
    }
    create("debugConfig") {
      storeFile = rootProject.file("debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
  ignoreList.add("PRESENCE_API_URL")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.okhttp)

  val libXrayVersion = "26.11.9"
  val localLibXrayAar = file("libs/libXray-$libXrayVersion.aar")
  val cachedLibXrayAar = rootProject.file(".gradle/libXray-cache/libXray-$libXrayVersion.aar")
  val libXrayAar = when {
    localLibXrayAar.exists() && localLibXrayAar.length() > 1_000_000L -> localLibXrayAar
    else -> {
      if (!cachedLibXrayAar.exists() || cachedLibXrayAar.length() <= 1_000_000L) {
        cachedLibXrayAar.parentFile.mkdirs()
        val tmpZip = File(cachedLibXrayAar.parentFile, "libXray-$libXrayVersion.zip.tmp")
        val tmpAar = File(cachedLibXrayAar.parentFile, "libXray-$libXrayVersion.aar.tmp")
        val url = "https://github.com/XTLS/libXray/releases/download/v$libXrayVersion/libXray-android.zip"
        URI(url).toURL().openStream().use { input ->
          tmpZip.outputStream().use { output -> input.copyTo(output) }
        }
        var extracted = false
        ZipInputStream(tmpZip.inputStream()).use { zis ->
          var entry = zis.nextEntry
          while (entry != null) {
            if (!entry.isDirectory && entry.name.endsWith(".aar")) {
              tmpAar.outputStream().use { output -> zis.copyTo(output) }
              extracted = true
              break
            }
            entry = zis.nextEntry
          }
        }
        tmpZip.delete()
        if (!extracted || tmpAar.length() <= 1_000_000L) {
          tmpAar.delete()
          error("Failed to download valid libXray-$libXrayVersion.aar from $url")
        }
        if (cachedLibXrayAar.exists()) cachedLibXrayAar.delete()
        tmpAar.renameTo(cachedLibXrayAar)
      }
      cachedLibXrayAar
    }
  }
  implementation(files(libXrayAar))
  implementation(libs.hevtunnel)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
}