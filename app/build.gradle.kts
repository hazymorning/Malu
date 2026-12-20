import org.jetbrains.kotlin.gradle.dsl.JvmTarget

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
        targetSdk = 36
        versionCode = 204
        versionName = "0.2.3"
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

    bundle {
        language {
            enableSplit = false
        }
    }

    lint {
        abortOnError = true
        warningsAsErrors = true
        error += setOf("MissingTranslation", "ExtraTranslation", "HardcodedText", "SetTextI18n", "ComposeHardcodedText")
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

tasks.register<Exec>("jsTest") {
    description = "Runs the page tests in Node (jsdom and Chromium)."
    group = "verification"
    workingDir = file("src/test/js")
    commandLine("sh", "-c", "npm ci --ignore-scripts --no-audit --no-fund --silent && node --test")
}

tasks.withType<Test>().configureEach {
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
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.okhttp.tls)
}
