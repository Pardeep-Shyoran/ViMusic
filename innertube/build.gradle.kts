import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.kotlin.coroutines)
    api(libs.kotlin.serialization.json)
    api(libs.okhttp)
    implementation(libs.okhttp.brotli)
    implementation(libs.newpipe.extractor)
    implementation(libs.newpipe.nanojson)
    implementation(libs.re2j)
    implementation(libs.rhino)
    implementation(libs.slf4j)
    implementation(libs.log4j)

    testImplementation(libs.junit)
}
