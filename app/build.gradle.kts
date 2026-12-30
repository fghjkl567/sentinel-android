import org.gradle.testing.jacoco.plugins.JacocoTaskExtension
import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification
import org.gradle.testing.jacoco.tasks.JacocoReport
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

plugins {
    jacoco
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val offlineBuild = providers.gradleProperty("sentinel.offline")
    .map { it.equals("true", ignoreCase = true) }
    .getOrElse(false)

android {
    testOptions.unitTests.isIncludeAndroidResources = true
    sourceSets.getByName("androidTest").java.srcDir("src/deviceTest/java")
    if (offlineBuild) {
        listOf("debug", "release").forEach { variant ->
            sourceSets.getByName(variant).manifest.srcFile("src/offline/AndroidManifest.xml")
        }
    }
    namespace = "dev.sentinel.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.sentinel.android"
        minSdk = 23
        targetSdk = 35
        versionCode = 10
        versionName = "0.2.8"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("boolean", "OFFLINE_ONLY", offlineBuild.toString())
    }

    signingConfigs {
        create("release") {
            val storePath = providers.environmentVariable("ANDROID_KEYSTORE_PATH").orNull
            if (storePath != null) storeFile = file(storePath)
            storePassword = providers.environmentVariable("ANDROID_KEYSTORE_PASSWORD").orNull
            keyAlias = providers.environmentVariable("ANDROID_KEY_ALIAS").orNull
            keyPassword = providers.environmentVariable("ANDROID_KEY_PASSWORD").orNull
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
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
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("com.squareup.retrofit2:retrofit:3.0.0")
    implementation("com.squareup.retrofit2:converter-gson:3.0.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("io.mockk:mockk:1.14.13")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.robolectric:robolectric:4.14.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}

// Robolectric 4.14.1 uses the Android 14 runtime and the Android 15 resource SDK.
// Separate configurations keep Gradle from resolving both to the newer version.
val sdkJars = listOf("14-robolectric-10818077-i7", "15-robolectric-12650502-i7").map { version ->
    configurations.detachedConfiguration(
        dependencies.create("org.robolectric:android-all-instrumented:$version")
    ).apply { isTransitive = false }
}
val sdkDir = layout.buildDirectory.dir("robolectric-sdks")
val prepareRobolectric by tasks.registering(Sync::class) {
    from(sdkJars)
    into(sdkDir)
}
tasks.withType<Test>().configureEach {
    dependsOn(prepareRobolectric)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", sdkDir.get().asFile.absolutePath)
}

jacoco { toolVersion = "0.8.13" }

val coverageClasses = listOf(
    "VaultMigrationCoordinator", "VaultKeyManager", "EncryptedVaultStore",
    "VaultDestructionMarker", "VaultDestructionMarkerKt",
    "PinEncryptedVaultStore", "AppLockStore", "DuressPinPolicy", "Pbkdf2HmacSha256"
)
val coveragePatterns = coverageClasses.flatMap { name ->
    listOf("dev/sentinel/android/$name.class", "dev/sentinel/android/$name\$*.class")
}
val criticalClasses = fileTree(layout.buildDirectory.dir("tmp/kotlin-classes/debug")) {
    include(coveragePatterns)
}
val debugExec = layout.buildDirectory.file("outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec")
val coverageXml = layout.buildDirectory.file("reports/jacoco/debug/coverage.xml")

tasks.withType<Test>().configureEach {
    if (name == "testDebugUnitTest") {
        dependsOn(":core:model:test")
        extensions.configure<JacocoTaskExtension> {
            isIncludeNoLocationClasses = true
            excludes = listOf("jdk.internal.*")
            includes = listOf("dev.sentinel.android.*")
            destinationFile = debugExec.get().asFile
        }
        maxParallelForks = 1
        maxHeapSize = "2g"
    }
}

val requireCoverageData = tasks.register("requireCoverageData") {
    dependsOn("testDebugUnitTest")
    val data = debugExec
    doLast {
        check(data.get().asFile.length() > 0L) { "Missing JaCoCo execution data: ${data.get().asFile}" }
    }
}

val reportDebugCoverage = tasks.register<JacocoReport>("jacocoTestReport") {
    dependsOn(requireCoverageData)
    executionData(debugExec)
    classDirectories.setFrom(criticalClasses)
    sourceDirectories.setFrom("src/main/java")
    reports {
        xml.required.set(true)
        xml.outputLocation.set(coverageXml)
        html.required.set(true)
        html.outputLocation.set(layout.buildDirectory.dir("reports/jacoco/debug/html"))
    }
    doFirst {
        val names = criticalClasses.files.map { it.nameWithoutExtension }.toSet()
        check(names.containsAll(coverageClasses)) { "Missing coverage classes: ${coverageClasses - names}" }
    }
    doLast {
        val xml = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        }.newDocumentBuilder().parse(coverageXml.get().asFile)
        fun percent(node: Element, type: String): String {
            val children = node.childNodes
            for (index in 0 until children.length) {
                val counter = children.item(index) as? Element ?: continue
                if (counter.tagName != "counter" || counter.getAttribute("type") != type) continue
                val hit = counter.getAttribute("covered").toInt()
                val total = hit + counter.getAttribute("missed").toInt()
                return if (total == 0) "n/a" else String.format(Locale.ROOT, "%.1f%%", hit * 100.0 / total)
            }
            return "n/a"
        }
        fun row(name: String, node: Element) {
            logger.lifecycle(String.format("%-30s %9s %9s", name, percent(node, "LINE"), percent(node, "BRANCH")))
        }
        logger.lifecycle(String.format("%-30s %9s %9s", "Source", "Lines", "Branches"))
        val sources = xml.getElementsByTagName("sourcefile")
        for (index in 0 until sources.length) {
            val node = sources.item(index) as Element
            row(node.getAttribute("name"), node)
        }
        row("Total", xml.documentElement)
    }
}

val verifyDebugCoverage = tasks.register<JacocoCoverageVerification>("jacocoTestCoverageVerification") {
    dependsOn(reportDebugCoverage)
    executionData(debugExec)
    classDirectories.setFrom(criticalClasses)
    sourceDirectories.setFrom("src/main/java")
    violationRules {
        rule {
            element = "BUNDLE"
            for (metric in listOf("LINE", "BRANCH")) {
                limit {
                    counter = metric
                    value = "COVEREDRATIO"
                    minimum = "0.80".toBigDecimal()
                }
            }
        }
    }
}

tasks.matching { it.name == "lintDebug" }.configureEach { mustRunAfter(verifyDebugCoverage) }
tasks.register("fastCheck") {
    group = "verification"
    description = "Run JVM tests, coverage report and verification, then Android lint."
    dependsOn(verifyDebugCoverage, "lintDebug")
}
