plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
}

android {
  namespace = "com.mlbb.plus"
  compileSdk = 37

  defaultConfig {
    applicationId = "com.mlbb.plus"
    minSdk = 29
    targetSdk = 36
    versionCode = 1
    versionName = "1.0.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    vectorDrawables {
      useSupportLibrary = true
    }
  }

  // Release signing. A real upload key can be supplied through KEYSTORE_PATH, STORE_PASSWORD,
  // KEY_PASSWORD and (optionally) KEY_ALIAS, for example from CI secrets. Without them the
  // release is signed with the committed TEST key in app/keystore/. Its password is public
  // on purpose, so a test-signed APK is for testing and sideloading only. Never publish it.
  // Debug builds keep AGP's auto-generated debug key.
  val uploadKeystorePath: String? = System.getenv("KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
  val testStorePassword = "mlbb-test"
  val testKeyAlias = "mlbb-test"
  signingConfigs {
    create("release") {
      if (uploadKeystorePath != null) {
        storeFile = file(uploadKeystorePath)
        storePassword = System.getenv("STORE_PASSWORD")
        keyAlias = System.getenv("KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "upload"
        keyPassword = System.getenv("KEY_PASSWORD")
      } else {
        storeFile = file("keystore/mlbb-test-release.jks")
        storePassword = testStorePassword
        keyAlias = testKeyAlias
        keyPassword = testStorePassword
      }
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      isDebuggable = false
      // Native code for 64-bit ARM only (about 90 MB smaller than four ABIs). Debug builds keep
      // every ABI so x86 emulators still run them. Add armeabi-v7a here if 32-bit phones matter.
      ndk {
        abiFilters += listOf("arm64-v8a")
      }
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      isMinifyEnabled = false
      isShrinkResources = false
      applicationIdSuffix = ".debug"
      versionNameSuffix = "-debug"
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
    buildConfig = true
  }

  // Release hardening: the runtime integrity lane needs to know which public test key the
  // committed keystore carries, so a test-signed release cannot report itself as verified.
  // The constant is derived at configuration time from app/keystore/mlbb-test-release.jks
  // (no secret: the password is public). See docs/main/hardening.md.
  // This reads a tracked file at configuration time. The keystore changes only when the
  // test key itself is rotated, which also changes every output that embeds the constant.
  val testKeySha256 = testKeyFingerprint(file("keystore/mlbb-test-release.jks"), testStorePassword)
  // Pin the certificate this release is expected to be installed under, so a re-signed copy
  // can be told apart from the real build. The fingerprint is public (it ships inside every
  // APK as a constant), and EXPECTED_CERT_SHA256 lets CI pass the right one without editing
  // this file. Note the value is the *installed* certificate: your own key when you sign
  // standalone, the Play app-signing certificate when Play App Signing is used. Unset means
  // "UNPINNED" and the Security card makes no claim about the signer -- see
  // docs/main/hardening.md §1.
  val expectedCertSha256 = System.getenv("EXPECTED_CERT_SHA256")?.trim()?.takeIf { it.isNotBlank() } ?: "UNPINNED"
  defaultConfig {
    buildConfigField("String", "INTERNAL_TEST_CERT_SHA256", "\"$testKeySha256\"")
    buildConfigField("String", "EXPECTED_CERT_SHA256", "\"$expectedCertSha256\"")
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }

  lint {
    // Non-fatal on purpose for now: lint findings are reported in the CI artifacts but do
    // not block merges. Flip abortOnError once the baseline is clean (see docs/temp/review-2026-11-27.md).
    abortOnError = false
    checkReleaseBuilds = false
  }

  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      isReturnDefaultValues = true
    }
  }

  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.savedstate)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.kotlinx.serialization.json)

  implementation(platform(libs.compose.bom))
  implementation(libs.compose.ui)
  implementation(libs.compose.ui.graphics)
  implementation(libs.compose.foundation)
  implementation(libs.compose.material3)
  implementation(libs.compose.ui.tooling.preview)
  debugImplementation(libs.compose.ui.tooling)

  // Icons: Tabler Icons (~6k ImageVectors, MIT) via the Tabler Icons KMP library.
  // Used through the AppIcons registry / AppIcon composable in ui/icons.
  implementation(libs.tabler.icons.kmp)

  implementation(libs.coil.compose)

  // Runtime hardening lane (docs/main/hardening.md): root indication for the Settings
  // security card. Apache-2.0; ships arm64-v8a plus the other three ABIs, like the app's
  // other dependencies (the release APK keeps arm64-v8a only).
  implementation(libs.rootbeer)

  testImplementation(libs.junit)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  // Compose layout tests (JVM, Robolectric): measure the overlay card's real width and height.
  testImplementation(platform(libs.compose.bom))
  testImplementation(libs.compose.ui.test.junit4)
  debugImplementation(libs.compose.ui.test.manifest)
}

/**
 * SHA-256 (upper-case hex) of a keystore's signing certificate, or "" when the file is
 * missing or unreadable. Used only to embed a fingerprint of the committed TEST key in
 * BuildConfig, so the runtime integrity card can tell a test-signed release apart from
 * one signed with the real upload key. It reads a public certificate, not a secret.
 */
// java.io.File is spelled out because Gradle Kotlin DSL auto-imports org.gradle.api.* only.
fun testKeyFingerprint(keystore: java.io.File, password: String): String {
  if (!keystore.isFile) return ""
  return runCatching {
    val store = java.security.KeyStore.getInstance(keystore, password.toCharArray())
    val alias = store.aliases().toList().firstOrNull { store.isKeyEntry(it) }
    val certificate = alias?.let(store::getCertificate)
    certificate?.let {
      java.security.MessageDigest.getInstance("SHA-256")
        .digest(it.encoded)
        .joinToString("") { byte -> "%02X".format(byte) }
    }.orEmpty()
  }.getOrDefault("")
}
