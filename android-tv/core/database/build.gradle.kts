import groovy.json.JsonOutput
import java.io.StringReader
import java.util.Properties

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val localBuildKeys = Properties().apply {
    val envFile = rootProject.layout.projectDirectory.file("../.env.local")
    val contents = providers.fileContents(envFile).asText.orElse("").get()
    load(StringReader(contents))
}

android {
    namespace = "com.lennylxx.iptv.tv.core.database"
    compileSdk = 36

    buildFeatures { buildConfig = true }

    defaultConfig {
        for (name in listOf("OMDB", "SUBDL", "ASSRT", "OPENSUBTITLES")) {
            val variable = "IPTV_${name}_API_KEY"
            val local = localBuildKeys.getProperty(variable, "").trim().removeSurrounding("'").removeSurrounding("\"")
            val key = providers.environmentVariable(variable).orElse(local).get().trim()
            buildConfigField("String", "${name}_API_KEY", JsonOutput.toJson(key))
        }
        minSdk = 24
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:domain"))
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.room.testing)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.turbine)
}
