plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.hazymorning.malu.design"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        warningsAsErrors = true
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

kotlin.compilerOptions.allWarningsAsErrors = true

dependencies {
    api(platform(libs.compose.bom))
    api(libs.compose.ui.unit)
}
