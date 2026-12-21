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

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.vmergevpn.k7m9xp"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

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

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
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
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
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

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
  ignoreList.add("PRESENCE_API_URL")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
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
  // implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  // implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  // implementation(libs.libxray) // Replaced with official XTLS/libXray v26.11.9 AAR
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
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
