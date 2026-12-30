plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.hazymorning.malu"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // Differs from the namespace on purpose, so that the app installs as an update over existing installs.
        applicationId = "io.github.hazymorning.zuhause"
        minSdk = 29
        // From 37 on, Android 17 lets the app into the home's own network only with a permission it does not ask for yet.
        targetSdk = 36
        versionName = "0.5.0"
        // It follows the name, 50000 for 0.5.0, as Android takes only a higher number for an update.
        versionCode = versionName!!.split('.').fold(0) { code, part -> code * 1_000 + part.toInt() } * 10
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    androidResources {
        generateLocaleConfig = true
    }

    lint {
        abortOnError = true
        warningsAsErrors = true
        error += setOf("MissingTranslation", "ExtraTranslation", "HardcodedText", "SetTextI18n", "ComposeHardcodedText")
        // New versions come when they are wanted, and the app never ships as a bundle.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi", "AppBundleLocaleChanges")
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
}

kotlin.compilerOptions.allWarningsAsErrors = true

tasks.register<Exec>("jsTest") {
    description = "Runs the page tests in Node (jsdom and Chromium)."
    group = "verification"
    workingDir = file("src/test/js")
    commandLine("sh", "-c", "npm ci --ignore-scripts --no-audit --no-fund --silent && node --test")
}

tasks.withType<Test>().configureEach {
    // Robolectric fetches the Android it runs on by itself. Maven Central turns busy build machines down, Google's copy of it does not.
    systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
    inputs.file(rootProject.file("testing/home-assistant/start.sh"))
        .withPropertyName("homeAssistant")
        .withPathSensitivity(PathSensitivity.NONE)
    inputs.property("homeAssistantUrl", providers.environmentVariable("HA_URL").orElse(""))
}

tasks.named("check") { dependsOn(":designCheck") }

dependencies {
    implementation(project(":design"))
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.webkit)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    lintChecks(project(":lint-rules"))

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.compose.ui.test)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
}
