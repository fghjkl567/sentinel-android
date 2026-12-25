plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.sentinel.android.legacy"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.sentinel.android.legacy"
        // Lowest Android API supported cleanly by AGP 8.7.3 + pure Framework Views + :core:model.
        minSdk = 14
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-legacy"
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core:model"))
    testImplementation("junit:junit:4.13.2")
}
