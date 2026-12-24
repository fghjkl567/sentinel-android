buildscript {
    // Constrain the Android plugin's build classpath only. Do not add these libraries to the APK.
    dependencies {
        constraints {
            classpath("com.google.guava:guava:33.8.0-jre")
            classpath("com.google.protobuf:protobuf-java:3.25.9")
            classpath("com.google.crypto.tink:tink:1.15.0")
            classpath("com.google.protobuf:protobuf-java-util:3.25.9")
            classpath("commons-io:commons-io:2.20.0")
            classpath("org.apache.commons:commons-compress:1.28.0")
            classpath("org.bitbucket.b_c:jose4j:0.9.6")
            classpath("org.jdom:jdom2:2.0.6.1")
            for (artifact in listOf("bcprov", "bcpkix", "bcutil")) {
                classpath("org.bouncycastle:$artifact-jdk18on:1.87")
            }
        }
        // Kotlin 2.4 class files require a newer D8/R8 than the one bundled with AGP 8.7.
        classpath("com.android.tools:r8:9.1.57")
        classpath(platform("io.netty:netty-bom:4.1.142.Final"))
    }
}

plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("com.google.devtools.ksp") version "2.3.6" apply false
}
