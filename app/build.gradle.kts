import com.android.build.api.variant.ApplicationVariantBuilder
import com.android.build.api.variant.HasUnitTestBuilder
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
  alias(libs.plugins.ksp)
  alias(libs.plugins.detekt)
  alias(libs.plugins.ktlint)
}

// Release signing is configured from keystore.properties (gitignored) or environment variables.
// Contributors without either still get an unsigned release build.
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties =
  Properties().apply {
    if (keystorePropertiesFile.exists()) {
      keystorePropertiesFile.inputStream().use { load(it) }
    }
  }

fun signingValue(environmentVariable: String, property: String): String? =
  System.getenv(environmentVariable)?.takeIf { it.isNotBlank() }
    ?: keystoreProperties.getProperty(property)?.takeIf { it.isNotBlank() }

val releaseStoreFile = signingValue("ISA_EYE_KEYSTORE_FILE", "storeFile")
val releaseStorePassword = signingValue("ISA_EYE_KEYSTORE_PASSWORD", "storePassword")
val releaseKeyAlias = signingValue("ISA_EYE_KEY_ALIAS", "keyAlias")
val releaseKeyPassword = signingValue("ISA_EYE_KEY_PASSWORD", "keyPassword")
val hasReleaseSigning =
  listOf(releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword)
    .all { it != null }

fun buildConfigString(value: String): String =
  "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

// Public Play licensing key, supplied at build time like the signing values. It is public, but it
// is deliberately kept out of the F-Droid variant; only the GPE build gets the BuildConfig field.
val playLicensingPublicKey =
  (
    providers.environmentVariable("ISA_EYE_PLAY_LICENSING_PUBLIC_KEY").orNull
      ?: providers.gradleProperty("ISA_EYE_PLAY_LICENSING_PUBLIC_KEY").orNull
      ?: keystoreProperties.getProperty("playLicensingPublicKey")
      ?: ""
  )
    .replace("-----BEGIN PUBLIC KEY-----", "")
    .replace("-----END PUBLIC KEY-----", "")
    .filterNot { it.isWhitespace() }

android {
    namespace = "me.dylmye.isa"
    compileSdk = 37
    compileSdkMinor = 1
    defaultConfig {
        applicationId = "me.dylmye.isa"
        minSdk = 24
        targetSdk = 37
        versionCode = 22
        versionName = "2.4.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["applicationName"] = ".IsaEyeApplication"
    }

    // Two distribution channels share the app module. GPE is the Play build with the full_access
    // purchase; F-Droid is built without the Billing client and without the account limit.
    flavorDimensions += "distribution"
    productFlavors {
        create("gpe") {
            dimension = "distribution"
            manifestPlaceholders["applicationName"] = ".GpeIsaEyeApplication"
            buildConfigField(
                "String",
                "PLAY_LICENSING_PUBLIC_KEY",
                buildConfigString(playLicensingPublicKey),
            )
        }
        create("fdroid") {
            dimension = "distribution"
            manifestPlaceholders["applicationName"] = ".FdroidIsaEyeApplication"
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            // Install a debug build beside the release app. The launcher label is overridden in
            // src/debug/res/values/strings.xml.
            applicationIdSuffix = ".debug"
            // Coverage for the local unit tests. The instrumented tests are compile-only here, so
            // there is nothing to instrument for those.
            enableUnitTestCoverage = true
        }
    }

    testCoverage {
        // Pinned rather than left to AGP's default, so the agent and the reporting tool agree and a
        // report can be reproduced.
        jacocoVersion = libs.versions.jacoco.get()
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
      compose = true
      aidl = false
      buildConfig = true
      shaders = false
    }

    packaging {
      resources {
        excludes += "/META-INF/{AL2.0,LGPL2.1}"
      }
      // The SQLCipher libraries ship prebuilt. A machine with an NDK installed has AGP strip them,
      // while one without ships them untouched, so the same source would produce different bytes.
      // Keeping the symbols unconditionally makes the artifact independent of the build host.
      jniLibs {
        keepDebugSymbols += "**/*.so"
      }
    }

    // Compose Preview Screenshot Testing. The suite renders previews from `src/screenshotTest`
    // host-side with layoutlib, so no device is needed.
    testOptions {
      // AGP 9.5's Compose Preview runfiles need compiled resources for the screenshot suite.
      unitTests.isIncludeAndroidResources = true
      screenshotTests {
        create("screenshotTest") {
          engineVersion = libs.versions.screenshot.get()
          targetVariants.add("gpeDebug")
          dependencies {
            implementation(libs.screenshot.validation.api)
          }
        }
      }
    }
}

// AGP 9.5 creates Compose Preview runfiles for every variant. Release unit tests are off by
// default, which makes those runfiles fail even though the screenshot suite only targets debug.
androidComponents {
  beforeVariants(selector().withBuildType("release")) { variant ->
    (variant as HasUnitTestBuilder).enableUnitTest = true
  }

  // AGP adds a "Dependency metadata" block to the APK signing block. Its payload is encrypted, so
  // F-Droid cannot audit it and rejects any APK that carries it. The data is only used by Play, so
  // the GPE flavor keeps AGP's default and only the F-Droid APK is stripped.
  beforeVariants(selector().withFlavor("distribution" to "fdroid").withBuildType("release")) { variant ->
    (variant as ApplicationVariantBuilder).dependenciesInfo.apply {
      includeInApk = false
      includeInBundle = false
    }
  }
}

kotlin {
    // Compile with whatever JDK runs Gradle instead of requesting a JDK 17 toolchain: F-Droid's
    // scanner rejects the foojay resolver, and its builder only ships the current JDK. The bytecode
    // target stays at 17 to match compileOptions above and the released binary.
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

composeCompiler {
    // R8 derives extra synthetic methods from the Compose source-info mapping, and the mapping's
    // ordering depends on how the plugin and R8 processed their inputs. Two machines therefore
    // produce different dex bytes for the same commit, which breaks F-Droid's binary comparison.
    // The mapping only sharpens Compose frames in deobfuscated stack traces, so drop it.
    includeComposeMappingFile = false
}

// The screenshot suite renders every preview in one JVM and keeps the images alive until they are
// written, so the 512 MB a test worker gets by default runs out long before the suite does. At a
// couple of hundred previews 2 GB is already marginal, so this leaves room for the suite to grow.
tasks.withType<Test>().configureEach {
  maxHeapSize = "3g"
}

detekt {
  buildUponDefaultConfig.set(true)
  config.setFrom(rootProject.file("config/detekt/detekt.yml"))
  parallel.set(true)
}

// Generated Material Symbols vectors are not hand-authored; leave them out of analysis.
tasks.withType<dev.detekt.gradle.Detekt>().configureEach {
  exclude("**/ui/icons/**")
}

ktlint {
  // Pinned to the ktlint version bundled by detekt's `ktlint` rule set (2.0.0-alpha.6)
  // so the standalone checks and detekt agree.
  version.set("1.8.0")
  filter {
    exclude("**/ui/icons/**")
  }
}

ksp {
  // Export Room schemas so migrations can be diffed/tested.
  arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.documentfile)
  implementation(libs.androidx.core.splashscreen)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Play Billing is deliberately flavour-specific. The F-Droid build must not resolve or package
  // it, so this cannot be an `implementation` dependency.
  "gpeImplementation"(libs.androidx.billing)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)

  // Material 3 XML theme (DayNight window background); the UI itself is Compose Material 3.
  implementation(libs.material)

  // Adaptive
  implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
  implementation(libs.androidx.compose.material3.adaptive.navigation3)

  // Charts
  implementation(libs.vico.compose.m3)

  // Home screen widgets. Glance renders RemoteViews from Compose-like code and needs no Play
  // Services, so it stays compatible with an F-Droid build.
  implementation(libs.androidx.glance.appwidget)
  implementation(libs.androidx.glance.material3)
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
  androidTestImplementation(libs.kotlinx.coroutines.test)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)
  implementation(libs.kotlinx.serialization.json)

  // Room (SQLite persistence) + SQLCipher encryption at rest
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.room.ktx)
  implementation(libs.sqlcipher.android)
  ksp(libs.androidx.room.compiler)

  // Background reminder checks. WorkManager schedules through the platform JobScheduler and has no
  // Play Services dependency, so it stays compatible with an F-Droid build.
  implementation(libs.androidx.work.runtime.ktx)

  // Images
  implementation(libs.coil.compose)
  implementation(libs.coil.network.okhttp)
  implementation(libs.coil.svg)

  // Static analysis
  detektPlugins(libs.detekt.rules.ktlint.wrapper)
}
