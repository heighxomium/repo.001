import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.Certificate
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
}

// Release workflows pass both properties explicitly. Keep the existing environment
// names for the legacy source workflow; properties take precedence as a pair.
val releaseVersionNameProperty = providers.gradleProperty("releaseVersionName").orNull
val releaseVersionCodeProperty = providers.gradleProperty("releaseVersionCode").orNull
val hasReleaseVersionProperties = releaseVersionNameProperty != null || releaseVersionCodeProperty != null
val releaseVersionNameValue = if (hasReleaseVersionProperties) releaseVersionNameProperty
  else providers.environmentVariable("APP_VERSION").orNull
val releaseVersionCodeValue = if (hasReleaseVersionProperties) releaseVersionCodeProperty
  else providers.environmentVariable("APP_VERSION_CODE").orNull
require((releaseVersionNameValue == null) == (releaseVersionCodeValue == null)) {
  "Supply both releaseVersionName/releaseVersionCode properties or both APP_VERSION/APP_VERSION_CODE variables"
}
val releaseVersionName = releaseVersionNameValue ?: "1.0.0"
require(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}").matches(releaseVersionName)) {
  "Release version name must be 1-128 ASCII letters, digits, dots, underscores or hyphens, starting with a letter or digit"
}
val releaseVersionCode = if (releaseVersionCodeValue == null) 1 else {
  require(Regex("[1-9][0-9]{0,9}").matches(releaseVersionCodeValue)) {
    "Release version code must be a positive decimal integer without leading zeros"
  }
  releaseVersionCodeValue.toIntOrNull()?.takeIf { it in 1..2_100_000_000 }
    ?: error("Release version code must be between 1 and 2100000000")
}

android {
  namespace = "com.mlbb.plus"
  // AGP 9's minor-level form: coil 3.7.0 / core-ktx 1.20.0 / Compose 2026.12.00 AARs
  // declare minCompileSdk 37.1 in their metadata, which plain `compileSdk = 37` (= 37.0)
  // fails at checkDebugAarMetadata. Compile-only: min/targetSdk below are untouched.
  compileSdk {
    version = release(37) {
      minorApiLevel = 1
    }
  }

  // Native integrity sentinel (libsentinel.so, support/docs/main/hardening.md §5). Pinned so CI
  // and local builds produce the same binary; Android Studio fetches both components
  // automatically on first sync.
  ndkVersion = "27.2.12479018"

  externalNativeBuild {
    cmake {
      path = file("src/main/cpp/CMakeLists.txt")
      version = "3.22.1"
    }
  }

  defaultConfig {
    applicationId = "com.mlbb.plus"
    minSdk = 29
    // targetSdk stays on the stable API 36 line while compileSdk rides one ahead (37.1)
    // for forward-compatible builds. Lint's "not targeting the latest version of Android"
    // advisory on this value is accepted deliberately (documented in the todo appendix,
    // "do not re-flag" list); moving targetSdk needs its own device-verification pass.
    targetSdk = 36
    versionCode = releaseVersionCode
    versionName = releaseVersionName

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

  // Release hardening: the runtime integrity lane needs to know which public test key the
  // committed keystore carries, so a test-signed release cannot report itself as verified.
  // The constant is derived at configuration time from app/keystore/mlbb-test-release.jks
  // (no secret: the password is public). See support/docs/main/hardening.md.
  // This reads a tracked file at configuration time. The keystore changes only when the
  // test key itself is rotated, which also changes every output that embeds the constant.
  val testKeySha256 = testKeyFingerprint(file("keystore/mlbb-test-release.jks"), testStorePassword)

  // Pin the certificate this release is expected to be installed under, so a re-signed copy
  // can be told apart from the real build. The fingerprint is public (it ships inside every
  // APK as a constant), and EXPECTED_CERT_SHA256 lets CI pass the right one without editing
  // this file. Note the value is the *installed* certificate: your own key when you sign
  // standalone, the Play app-signing certificate when Play App Signing is used. Unset means
  // "UNPINNED" and the Security card makes no claim about the signer -- see
  // support/docs/main/hardening.md §1.
  //
  // The same pin reaches the native sentinel (app/src/main/cpp/sentinel.cpp; §5). The
  // salt changes with every release so the pin's obfuscated bytes differ per build and a
  // binary patch written against one version does not carry over to the next. Each build
  // type passes the COMPLETE define list (no reliance on AGP argument merging), and the
  // only difference is the application id the process must run under.
  val sentinelPin = System.getenv("EXPECTED_CERT_SHA256")?.trim()?.takeIf { it.isNotBlank() } ?: "UNPINNED"
  val sentinelSalt = (
    (defaultConfig.versionName ?: "0").hashCode().toUInt() * 2654435761u +
      (defaultConfig.versionCode ?: 0).toUInt()
  ).toString()
  fun sentinelArgs(appPackage: String): List<String> = listOf(
    "-DSENTINEL_PIN_HEX=${if (sentinelPin == "UNPINNED") "" else sentinelPin}",
    // The committed test certificate is the report-only tier at every layer:
    // SignerKind.resolve never refuses it, so the sentinel must not either.
    "-DSENTINEL_TEST_KEY_HEX=$testKeySha256",
    "-DSENTINEL_HAS_PIN=${if (sentinelPin == "UNPINNED") 0 else 1}",
    "-DSENTINEL_SALT=$sentinelSalt",
    "-DSENTINEL_APP_PACKAGE=$appPackage"
  )

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      isDebuggable = false
      buildConfigField("boolean", "ALLOW_BUNDLED_DATASET_FALLBACK", "false")
      externalNativeBuild {
        cmake {
          arguments += sentinelArgs("com.mlbb.plus")
        }
      }
      // Universal release: one APK carries both ARM ABIs, so arm64 flagships and 32-bit
      // armv7 phones install the same artifact (the hardening gate requires the sentinel
      // under lib/arm64-v8a/ and lib/armeabi-v7a/). x86 / x86_64 stay debug-only, where
      // every ABI is kept so emulators still run.
      ndk {
        abiFilters += listOf("arm64-v8a", "armeabi-v7a")
      }
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      isMinifyEnabled = false
      isShrinkResources = false
      buildConfigField("boolean", "ALLOW_BUNDLED_DATASET_FALLBACK", "true")
      applicationIdSuffix = ".debug"
      versionNameSuffix = "-debug"
      externalNativeBuild {
        cmake {
          arguments += sentinelArgs("com.mlbb.plus.debug")
        }
      }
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

  defaultConfig {
    buildConfigField("String", "INTERNAL_TEST_CERT_SHA256", "\"$testKeySha256\"")
    buildConfigField("String", "EXPECTED_CERT_SHA256", "\"$sentinelPin\"")
    // Private dataset delivery (support/docs/temp/history.md#archive-private-dataset-contract §6). The base URL is a
    // fixed HTTPS project origin, never caller-supplied, and no credential is embedded: the
    // client only ever sends the signed-in user's own access token. Override with
    // -PdatasetApiBase=... only for a separate staging project.
    val datasetApiBase = (findProperty("datasetApiBase") as String?)?.takeIf { it.isNotBlank() }
      ?: "https://gtevquouqrbubcimpnmn.supabase.co/functions/v1/dataset-delivery"
    buildConfigField("String", "DATASET_API_BASE", "\"$datasetApiBase\"")
    // The Auth API needs the project's *publishable* client key. That key is public by design
    // (it ships inside every Supabase client and grants nothing on its own: Row Level Security
    // and the access-approval table decide). The service-role/secret key must never appear here,
    // and nothing in this app reads it. Override with -PdatasetPublishableKey=... for staging.
    val datasetPublishableKey = (findProperty("datasetPublishableKey") as String?)
      ?.takeIf { it.isNotBlank() }
      ?: "sb_publishable_SEwCGgolyYpFoS_jZmzsQw_mS2SH53K"
    buildConfigField("String", "SUPABASE_ANON_KEY", "\"$datasetPublishableKey\"")
    // Google sign-in (support/docs/main/screens.md): Credential Manager needs the OAuth client the
    // ID token is minted for, and Supabase verifies that same audience server-side, so this is the
    // **web** client id -- not the Android one, which only binds the Google Cloud project to the
    // package and signing certificate. Public by design (it ships in every web client and grants
    // nothing alone), and overridable for a separate staging project.
    val googleWebClientId = (findProperty("googleWebClientId") as String?)?.takeIf { it.isNotBlank() }
      ?: "665371464704-2cnhplmuifteigrmbm7hgouml22to6jr.apps.googleusercontent.com"
    buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$googleWebClientId\"")
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }

  lint {
    // Errors are non-fatal *for now*, but they are no longer invisible: the report is
    // written to app/build/reports/lint-results-debug.html (+ .xml/.txt) so a CI run and a
    // local :app:lintDebug both surface the exact finding list.
    //
    // This block previously used checkReleaseBuilds = false, which skipped the release
    // variant entirely — precisely the variant whose R8 shrinking can break things. Release
    // lint now runs; it reports without blocking while the baseline is being burned down.
    abortOnError = false
    checkReleaseBuilds = true
    checkDependencies = true
    htmlReport = true
    textReport = true
    xmlReport = true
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

  // Confidential dataset policy (support/docs/main/hardening.md): keep app/src/main/assets intact
  // in Git for validation, publishing, and JVM tests, route full assets only to debug/unit-test
  // builds, and feed release APK/AAB builds through prepareReleaseAssets (zero JSON records).
  sourceSets {
    getByName("main").assets.directories.clear()
    getByName("debug").assets.directories.add("src/main/assets")
  }
}

composeCompiler {
  stabilityConfigurationFiles.add(
    layout.projectDirectory.file("compose_compiler_config.conf")
  )
}

val prepareReleaseAssets = tasks.register<PrepareReleaseAssetsTask>("prepareReleaseAssets") {
  sourceDir.set(layout.projectDirectory.dir("src/main/assets"))
}

androidComponents {
  onVariants(selector().withBuildType("release")) { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(
      prepareReleaseAssets,
      PrepareReleaseAssetsTask::outputDir
    )
  }
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.fragment)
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

  // Runtime hardening lane (support/docs/main/hardening.md): root indication for the Settings
  // security card. Apache-2.0; ships arm64-v8a plus the other three ABIs, like the app's
  // other dependencies (the release APK keeps arm64-v8a and armeabi-v7a).
  implementation(libs.rootbeer)

  // Google sign-in. Credential Manager is the platform API; the Play Services auth artifact is the
  // provider that draws the account chooser (it ships its own consumer ProGuard rule, so
  // `app/proguard-rules.pro` needs no entry), and `googleid` parses the returned ID token.
  // No Google Sign-In SDK: the token is exchanged for a session by the Auth client, not by Google.
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services.auth)
  implementation(libs.googleid)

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
// Explicit imports + short names: inside a .kts script the bare name `java` can resolve
// to the project's java extension, so qualified spellings of the JDK packages fail with
// "Unresolved reference". Every Java-interop call is also explicit (getEncoded(), typed
// lambda parameters) because the Kotlin DSL script compiler is stricter about synthetic
// property access and lambda inference than regular .kt sources.
fun testKeyFingerprint(keystore: File, password: String): String {
  if (!keystore.isFile) return ""
  return runCatching {
    val store = KeyStore.getInstance(keystore, password.toCharArray())
    val alias: String? = store.aliases().toList().firstOrNull { candidate -> store.isKeyEntry(candidate) }
    val certificate: Certificate? =
      if (alias == null) null else store.getCertificate(alias)
    val encoded: ByteArray? = certificate?.getEncoded()
    if (encoded == null) {
      ""
    } else {
      MessageDigest.getInstance("SHA-256")
        .digest(encoded)
        .joinToString("") { byte: Byte -> "%02X".format(byte) }
    }
  }.getOrDefault("")
}

@CacheableTask
abstract class PrepareReleaseAssetsTask : DefaultTask() {
  @get:InputDirectory
  @get:PathSensitive(PathSensitivity.RELATIVE)
  abstract val sourceDir: DirectoryProperty

  @get:OutputDirectory
  abstract val outputDir: DirectoryProperty

  @TaskAction
  fun run() {
    val src: File = sourceDir.get().asFile
    val out: File = outputDir.get().asFile
    out.deleteRecursively()
    out.mkdirs()

    val manifestLines = mutableListOf<String>()
    val files = src.walkTopDown()
      .filter { file: File -> file.isFile }
      .sortedBy { file: File -> file.relativeTo(src).invariantSeparatorsPath }
      .toList()

    files.forEach { file: File ->
      val rel = file.relativeTo(src).invariantSeparatorsPath
      // Exclude all structured dataset JSON records and the committed full manifest;
      // regenerate integrity/bundled.sha256 below for the remaining packaged assets only.
      if (rel == "integrity/bundled.sha256" || rel.endsWith(".json", ignoreCase = true)) {
        return@forEach
      }
      val bytes = file.readBytes()
      val dest = File(out, rel)
      dest.parentFile?.mkdirs()
      dest.writeBytes(bytes)
      val sha256 = MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { byte: Byte -> "%02X".format(byte) }
      manifestLines.add("$sha256  $rel")
    }

    val manifest = File(out, "integrity/bundled.sha256")
    manifest.parentFile?.mkdirs()
    manifest.writeText(
      buildString {
        append("# sha256  path - non-dataset packaged assets (JSON datasets delivered privately)\n")
        manifestLines.forEach { line: String -> append(line).append('\n') }
      },
      Charsets.UTF_8
    )
  }
}
