plugins {
    kotlin("jvm")
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    jvmToolchain(libs.versions.jvm.get().toInt())
}

dependencies {
    implementation(libs.kotlin.coroutines)
    api(libs.kotlin.serialization.json)
    api(libs.okhttp)
    implementation(libs.okhttp.brotli)

    testImplementation(libs.junit)
}
