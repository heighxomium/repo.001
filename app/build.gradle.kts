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
      // 64-bit ARM only. Debug builds keep every ABI so x86 emulators still run them. Add
      // armeabi-v7a here if 32-bit phones matter.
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

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }

  lint {
    // Non-fatal on purpose for now: lint findings are reported in the CI artifacts but do
    // not block merges. Flip abortOnError once the baseline is clean.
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
  // Game-data updates: the periodic check that refreshes the catalogue, the patch
  // notes and the role guides from the public repository.
  implementation(libs.androidx.work.runtime)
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
