import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

val signingProps = Properties().apply {
  val propsFile = rootProject.file("keystore.properties")
  if (propsFile.isFile) {
    propsFile.inputStream().use { load(it) }
  }
}

fun signingValue(propKey: String, envKey: String): String? =
  System.getenv(envKey)?.takeIf { it.isNotBlank() }
    ?: signingProps.getProperty(propKey)?.takeIf { it.isNotBlank() }

android {
  namespace = "org.lemonn.android"
  compileSdk = 36
  defaultConfig {
    applicationId = "org.lemonn.android"
    minSdk = 26
    targetSdk = 36
    versionCode = 16
    versionName = "1.1.0"
    resValue("string", "admob_app_id", "ca-app-pub-9000030037020415~3420321782")
    ndk {
      // Universal for all real Android phones (64-bit arm64-v8a + legacy 32-bit armeabi-v7a).
      // Drops emulator-only x86/x86_64 binaries to slash download size & prevent browser failures.
      abiFilters += listOf("arm64-v8a", "armeabi-v7a")
    }
  }

  signingConfigs {
    val storePath = signingValue("storeFile", "LEMONN_KEYSTORE_PATH")
    val storePass = signingValue("storePassword", "LEMONN_KEYSTORE_PASSWORD")
    val keyAliasVal = signingValue("keyAlias", "LEMONN_KEY_ALIAS")
    val keyPass = signingValue("keyPassword", "LEMONN_KEY_PASSWORD")
    if (storePath != null && storePass != null && keyAliasVal != null && keyPass != null) {
      create("release") {
        storeFile = file(storePath)
        storePassword = storePass
        keyAlias = keyAliasVal
        keyPassword = keyPass
        enableV1Signing = true
        enableV2Signing = true
        enableV3Signing = true
      }
    }
  }

  buildTypes {
    debug {
      // Always use Google's official test banner ID in debug builds to protect your AdMob account.
      resValue("string", "admob_banner_unit_id", "ca-app-pub-3940256099942544/6300978111")
    }
    release {
      resValue("string", "admob_banner_unit_id", "ca-app-pub-9000030037020415/2838225675")
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfigs.findByName("release")?.let { signingConfig = it }
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    resValues = true
    aidl = false
    buildConfig = false
    shaders = false
  }

  packaging {
    jniLibs {
      // Compress native .so libraries inside the APK so downloads are ~3-4x smaller & faster.
      useLegacyPackaging = true
    }
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  compilerOptions {
    jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
  }
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)

  // Stage 3: Bundled on-device ML Kit models (no network download)
  implementation(libs.mlkit.barcode.scanning)
  implementation(libs.mlkit.text.recognition)
  implementation(libs.mlkit.segmentation.selfie)

  // Stage 4: On-device Audio/Video conversion via Media3 Transformer
  implementation(libs.androidx.media3.common)
  implementation(libs.androidx.media3.effect)
  implementation(libs.androidx.media3.transformer)

  // Google AdMob ads (conversions remain 100% on-device)
  implementation(libs.play.services.ads)

  // Offline QR generation & AES-256 encrypted ZIP archives
  implementation(libs.zxing.core)
  implementation(libs.zip4j)
}
