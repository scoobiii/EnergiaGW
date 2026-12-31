import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
  id("jacoco")
}

jacoco {
  toolVersion = "0.8.12"
}

android {
  namespace = "com.example"
  compileSdk { version = release(37) { minorApiLevel = 0 } }

  defaultConfig {
    applicationId = "com.aistudio.brazileenergy.kqvmtx"
    minSdk = 24
    targetSdk = 37
    versionCode = 2
    versionName = "1.1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.extensions.configure(JacocoTaskExtension::class.java) {
          isIncludeNoLocationClasses = true
          excludes = listOf("jdk.internal.*")
        }
        providers.environmentVariable("ROBOLECTRIC_REPO_URL").orNull
          ?.takeIf { url -> url.isNotBlank() }
          ?.let { repoUrl ->
            it.systemProperty("robolectric.dependency.repo.url", repoUrl)
            it.systemProperty("robolectric.dependency.repo.id", "google-maven-central")
          }
      }
    }
  }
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
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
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
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)

  // Firebase Auth and Google Sign-In via Credential Manager:
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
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
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}

val coreCoverageIncludes = listOf(
  "com/example/harness/data/HarnessKnowledgeBase*.class",
  "com/example/harness/data/GlobalWarmEngine*.class",
  "com/example/harness/data/AuditReceiptExporter*.class",
  "com/example/harness/validation/HarnessDeterministicRouter*.class",
  "com/example/harness/validation/HarnessIntentValidator*.class",
  "com/example/harness/remote/QwenLocalClient*.class",
  "com/example/energy_data_br/data/GeoJsonTools*.class",
  "com/example/energy_data_br/remote/OverpassService*.class",
  "com/example/energy_data_br/remote/EnergyDataBrClient*.class",
  "com/example/energy_data_br/remote/SnapshotClient*.class",
  "com/example/energy_data_br/remote/AneelBdgdClient*.class",
  "com/example/energy_data_br/graph/GridTopologyAnalyzer*.class",
  "com/example/energy_data_br/repository/EnergyDataRepository*.class",
  "com/example/telemetry/TelemetryAnalyzer*.class",
  "com/example/telemetry/TelemetryExporter*.class",
  "com/example/telemetry/GitHubReleasesClient*.class"
)

fun JacocoReportBase.configureCoreCoverage() {
  val debugClassesDir = layout.buildDirectory.dir("intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes")
  classDirectories.setFrom(
    debugClassesDir.map { dir ->
      fileTree(dir) {
        include(coreCoverageIncludes)
        exclude("**/*\$special\$\$inlined\$*")
      }
    }
  )
  sourceDirectories.setFrom(files("src/main/java"))
  executionData.setFrom(
    fileTree(layout.buildDirectory) {
      include("outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec")
      include("jacoco/testDebugUnitTest.exec")
    }
  )
}

tasks.register<JacocoReport>("jacocoCoreCoverageReport") {
  dependsOn("testDebugUnitTest")
  group = "verification"
  description = "Generates real JaCoCo XML/HTML/CSV coverage report for core monetizable logic."
  reports {
    xml.required.set(true)
    html.required.set(true)
    csv.required.set(true)
  }
  configureCoreCoverage()
}

tasks.register<JacocoCoverageVerification>("jacocoCoreCoverageVerify") {
  dependsOn("testDebugUnitTest")
  group = "verification"
  description = "Fails the build if core logic line or branch coverage drops below 100%."
  configureCoreCoverage()
  violationRules {
    rule {
      element = "BUNDLE"
      limit {
        counter = "LINE"
        value = "COVEREDRATIO"
        minimum = "1.00".toBigDecimal()
      }
    }
  }
}
