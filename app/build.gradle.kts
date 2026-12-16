import java.io.StringReader
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.compose.compiler)
}

val releaseSigningFields =
    mapOf(
        "storeFile" to "RELEASE_STORE_FILE",
        "storePassword" to "RELEASE_STORE_PASSWORD",
        "keyAlias" to "RELEASE_KEY_ALIAS",
        "keyPassword" to "RELEASE_KEY_PASSWORD",
    )
val releaseSigningFile = rootProject.layout.projectDirectory.file("keystore.properties")
val releaseSigningProperties =
    providers.fileContents(releaseSigningFile)
        .asText
        .orNull
        ?.let { contents -> Properties().apply { load(StringReader(contents)) } }
val releaseSigningValues =
    releaseSigningFields.mapValues { (propertyName, environmentVariable) ->
        if (releaseSigningProperties != null) {
            releaseSigningProperties.getProperty(propertyName)
        } else {
            providers.environmentVariable(environmentVariable).orNull
        }
    }
val configureReleaseSigning = releaseSigningProperties != null || releaseSigningValues.values.any { it != null }

android {
    namespace = "app.n0ull140.localbiliplayer"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }

    defaultConfig {
        applicationId = "app.n0ull140.localbiliplayer"
        minSdk = 31
        targetSdk = 37
        versionCode = 6
        versionName = "1.4.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (configureReleaseSigning) {
            val missingFields = releaseSigningValues.filterValues { it.isNullOrEmpty() }.keys
            if (missingFields.isNotEmpty()) {
                val instructions =
                    if (releaseSigningProperties != null) {
                        "Set ${missingFields.joinToString()} in ${releaseSigningFile.asFile.name}."
                    } else {
                        val missingVariables = missingFields.map(releaseSigningFields::getValue)
                        "Set ${missingVariables.joinToString()} in the environment."
                    }
                throw GradleException("Incomplete Release signing configuration. $instructions")
            }

            create("release") {
                storeFile = rootProject.file(requireNotNull(releaseSigningValues.getValue("storeFile")))
                storePassword = releaseSigningValues.getValue("storePassword")
                keyAlias = releaseSigningValues.getValue("keyAlias")
                keyPassword = releaseSigningValues.getValue("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            if (configureReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
    lint {
        checkReleaseBuilds = true
        abortOnError = true
        // Media3 把不少稳定 API 也标了 @UnstableApi，逐层标注噪音大于价值；
        // 代码里仍在实际使用点用 @UnstableApi 显式标记。
        disable += "UnsafeOptInUsageError"
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.documentfile)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.coroutines.android)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}

tasks.check {
    dependsOn("ktlintCheck")
}
