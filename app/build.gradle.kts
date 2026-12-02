import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val keystoreProperties = Properties().apply {
    val propsFile = rootProject.file("keystore.properties")
    if (propsFile.isFile) {
        val text = propsFile.readText(Charsets.UTF_8).removePrefix("\uFEFF")
        text.reader().use { load(it) }
    }
}

fun resolveSigningValue(propertyKey: String, envKey: String): String? {
    val fromProps = keystoreProperties.getProperty(propertyKey)?.trim()
    if (!fromProps.isNullOrEmpty()) return fromProps
    val fromEnv = System.getenv(envKey)?.trim()
    return fromEnv?.takeIf { it.isNotEmpty() }
}

android {
    namespace = "ua.knyhochyt.reader"
    compileSdk = 35

    defaultConfig {
        applicationId = "ua.knyhochyt.reader"
        minSdk = 26
        targetSdk = 35
        versionCode = libs.versions.appVersionCode.get().toInt()
        versionName = libs.versions.appVersionName.get()

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val storeFilePath = resolveSigningValue("storeFile", "KEYSTORE_FILE")
            if (storeFilePath != null) {
                val moduleRelative = file(storeFilePath)
                val rootRelative = rootProject.file(storeFilePath)
                storeFile = if (moduleRelative.exists()) moduleRelative else rootRelative
            }
            storePassword = resolveSigningValue("storePassword", "KEYSTORE_PASSWORD")
            keyAlias = resolveSigningValue("keyAlias", "KEY_ALIAS")
            keyPassword = resolveSigningValue("keyPassword", "KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.documentfile)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.coil.compose)

    testImplementation(libs.junit)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// Automatically export assembled APKs to <projectRoot>/apk/
val exportApkDir = rootProject.layout.projectDirectory.dir("apk")
val exportedReleaseApkName = "knyhochyt-${libs.versions.appVersionName.get()}.apk"
val exportedMigrationDebugApkName = "knyhochyt-${libs.versions.appVersionName.get()}-migration-debug.apk"

val exportDebugApk = tasks.register<Copy>("exportDebugApk") {
    from(layout.buildDirectory.dir("outputs/apk/debug"))
    include("*.apk")
    into(exportApkDir)
    rename { exportedMigrationDebugApkName }
    doFirst {
        exportApkDir.asFile.mkdirs()
    }
}

val exportReleaseApk = tasks.register<Copy>("exportReleaseApk") {
    from(layout.buildDirectory.dir("outputs/apk/release"))
    include("*.apk")
    into(exportApkDir)
    rename { exportedReleaseApkName }
    doFirst {
        exportApkDir.asFile.mkdirs()
    }
}

tasks.matching { it.name == "assembleDebug" }.configureEach {
    finalizedBy(exportDebugApk)
}

tasks.matching { it.name == "assembleRelease" }.configureEach {
    finalizedBy(exportReleaseApk)
}
