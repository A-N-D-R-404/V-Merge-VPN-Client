import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.BufferedInputStream
import java.net.URI
import java.util.zip.GZIPInputStream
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
  packaging {
    jniLibs {
      // Required so libsingbox.so is extracted with +x permission to nativeLibraryDir on Android 10+.
      useLegacyPackaging = true
    }
  }
}

val singBoxVersion = "1.14.11"
val singBoxJniLibsDir = layout.buildDirectory.dir("generated/singboxJniLibs").get().asFile
val singBoxCacheDir = rootProject.file(".gradle/singbox-cache/$singBoxVersion")

abstract class PrepareSingBoxJniLibsTask : DefaultTask() {
  @get:Input
  abstract val version: Property<String>

  @get:Internal
  abstract val cacheDir: DirectoryProperty

  @get:OutputDirectory
  abstract val outputDir: DirectoryProperty

  private fun extractSingleBinaryFromTarGz(tarGzFile: File, targetName: String, destFile: File): Boolean {
    GZIPInputStream(BufferedInputStream(tarGzFile.inputStream())).use { gis ->
      val header = ByteArray(512)
      while (true) {
        var readTotal = 0
        while (readTotal < 512) {
          val n = gis.read(header, readTotal, 512 - readTotal)
          if (n <= 0) return false
          readTotal += n
        }
        if (header.all { it == 0.toByte() }) return false
        val rawName = String(header, 0, 100, Charsets.US_ASCII).substringBefore('\u0000').trim()
        val sizeRaw = String(header, 124, 12, Charsets.US_ASCII)
          .substringBefore('\u0000')
          .trim()
        val fileSize = if (sizeRaw.isEmpty()) 0L else sizeRaw.toLong(8)
        val typeFlag = header[156].toInt().toChar()
        val isRegular = typeFlag == '0' || typeFlag == '\u0000'
        val baseName = rawName.substringAfterLast('/')
        if (isRegular && baseName == targetName && fileSize > 1_000_000L) {
          destFile.parentFile.mkdirs()
          destFile.outputStream().use { out ->
            var remaining = fileSize
            val buf = ByteArray(64 * 1024)
            while (remaining > 0L) {
              val toRead = minOf(buf.size.toLong(), remaining).toInt()
              val n = gis.read(buf, 0, toRead)
              if (n <= 0) return false
              out.write(buf, 0, n)
              remaining -= n
            }
          }
          destFile.setExecutable(true, false)
          return true
        }
        val padded = ((fileSize + 511L) / 512L) * 512L
        var toSkip = padded
        val skipBuf = ByteArray(16 * 1024)
        while (toSkip > 0L) {
          val n = gis.read(skipBuf, 0, minOf(skipBuf.size.toLong(), toSkip).toInt())
          if (n <= 0) return false
          toSkip -= n
        }
      }
    }
  }

  @TaskAction
  fun execute() {
    val sbVer = version.get()
    val cacheRoot = cacheDir.get().asFile.apply { mkdirs() }
    val outRoot = outputDir.get().asFile.apply { mkdirs() }
    val abis = listOf(
      "arm64-v8a" to "android-arm64",
      "armeabi-v7a" to "android-arm",
      "x86_64" to "android-amd64"
    )
    abis.forEach { (androidAbi, releaseArch) ->
      val outSo = File(outRoot, "$androidAbi/libsingbox.so")
      if (outSo.exists() && outSo.length() > 1_000_000L) return@forEach
      val cachedSo = File(cacheRoot, "$androidAbi/libsingbox.so")
      if (!cachedSo.exists() || cachedSo.length() <= 1_000_000L) {
        val tmpTar = File(cacheRoot, "$releaseArch.tar.gz.tmp")
        val tmpSo = File(cacheRoot, "$androidAbi/libsingbox.so.tmp")
        val url = "https://github.com/SagerNet/sing-box/releases/download/v$sbVer/sing-box-$sbVer-$releaseArch.tar.gz"
        URI(url).toURL().openStream().use { input ->
          tmpTar.outputStream().use { output -> input.copyTo(output) }
        }
        val extracted = extractSingleBinaryFromTarGz(tmpTar, "sing-box", tmpSo)
        tmpTar.delete()
        if (!extracted || tmpSo.length() <= 1_000_000L) {
          tmpSo.delete()
          error("Failed to extract valid sing-box binary from $url")
        }
        cachedSo.parentFile.mkdirs()
        if (cachedSo.exists()) cachedSo.delete()
        if (!tmpSo.renameTo(cachedSo)) {
          tmpSo.copyTo(cachedSo, overwrite = true)
          tmpSo.delete()
        }
      }
      outSo.parentFile.mkdirs()
      cachedSo.copyTo(outSo, overwrite = true)
      outSo.setExecutable(true, false)
    }
  }
}

val prepareSingBoxJniLibs = tasks.register<PrepareSingBoxJniLibsTask>("prepareSingBoxJniLibs") {
  version.set(singBoxVersion)
  cacheDir.set(singBoxCacheDir)
  outputDir.set(singBoxJniLibsDir)
}
android.sourceSets.named("main") {
  jniLibs.directories.add(singBoxJniLibsDir.absolutePath)
}
tasks.named("preBuild") {
  dependsOn(prepareSingBoxJniLibs)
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