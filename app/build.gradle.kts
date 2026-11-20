// Unica fuente del numero de version: la lee `defaultConfig` y tambien el nombre
// del APK, asi no pueden separarse.
val nombreVersion = "0.1.1"

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

kotlin {
    jvmToolchain(17)
}

android {
    namespace = "cl.automarca.buk"
    compileSdk = 35

    defaultConfig {
        applicationId = "cl.automarca.buk"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = nombreVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

// Renombra el APK de cada variante a buk-auto-marca-<buildType>-<versionName>.apk
// en lugar del app-<buildType>.apk que AGP genera por defecto.
//
// La version va en el nombre porque el APK viaja solo: descargado, adjunto en un
// chat, o guardado en Descargas hace una semana junto a otros tres. Sin ella hay
// que instalarlo para saber cual es — y `versionName` solo se mueve entre
// releases, asi que durante las pruebas de una misma version el nombre sigue
// repitiendose (ver la nota del README sobre eso).
//
// `outputFileName` es API publica de `VariantOutput` desde AGP 9, asi que no hace
// falta castear a VariantOutputImpl.
androidComponents {
    onVariants { variant ->
        variant.outputs.forEach { output ->
            output.outputFileName.set(
                "buk-auto-marca-${variant.buildType ?: variant.name}-$nombreVersion.apk",
            )
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.kotlinx.coroutines.core)
    ksp(libs.androidx.room.compiler)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.room.testing)
}
