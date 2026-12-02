import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val uploadStoreFile = providers.environmentVariable("POSA_RELEASE_STORE_FILE")
val uploadStorePassword = providers.environmentVariable("POSA_RELEASE_STORE_PASSWORD")
val uploadKeyAlias = providers.environmentVariable("POSA_RELEASE_KEY_ALIAS")
val uploadKeyPassword = providers.environmentVariable("POSA_RELEASE_KEY_PASSWORD")
val hasUploadKey = listOf(uploadStoreFile, uploadStorePassword, uploadKeyAlias, uploadKeyPassword)
    .all { !it.orNull.isNullOrBlank() }

android {
    namespace = "ai.unplugged.posa"
    compileSdk = 36

    defaultConfig {
        applicationId = "ai.unplugged.posa"
        minSdk = 31
        targetSdk = 36
        versionCode = 8
        versionName = "0.1.0-preview.2"
    }

    signingConfigs {
        if (hasUploadKey) {
            create("upload") {
                storeFile = rootProject.file(uploadStoreFile.get())
                storePassword = uploadStorePassword.get()
                keyAlias = uploadKeyAlias.get()
                keyPassword = uploadKeyPassword.get()
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            signingConfig = signingConfigs.findByName("upload")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    sourceSets.getByName("main").java.srcDir("src/main/posa")
    sourceSets.getByName("test").resources.srcDir("src/main/assets")
}

kotlin {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    doFirst {
        check(hasUploadKey) {
            "Release signing requires POSA_RELEASE_STORE_FILE, POSA_RELEASE_STORE_PASSWORD, " +
                "POSA_RELEASE_KEY_ALIAS and POSA_RELEASE_KEY_PASSWORD."
        }
    }
}

val verifyPublicSample by tasks.registering(Exec::class) {
    workingDir(rootDir)
    commandLine("python3", "scripts/verify_sample.py")
    inputs.files(
        rootProject.file("scripts/verify_sample.py"),
        rootProject.file("release/public-sample.json"),
        rootProject.file("benchmark/offline-source.json"),
        rootProject.file("benchmark/offline-keyword.json"),
        file("src/main/res/values/strings.xml"),
    )
    inputs.dir("src/main/assets")
}
tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(verifyPublicSample)
}
