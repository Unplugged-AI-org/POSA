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

val onnxRuntime = "com.microsoft.onnxruntime:onnxruntime-android:1.22.0"
val runtimeArchive by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}
val semanticAssets = layout.buildDirectory.dir("generated/assets/semantic")
val prepareSemanticAssets by tasks.registering(Exec::class) {
    workingDir(rootDir)
    commandLine("python3", "scripts/prepare_semantic_assets.py", "--output", semanticAssets.get().asFile)
    if (gradle.startParameter.isOffline) args("--offline")
    inputs.files(
        rootProject.file("scripts/prepare_semantic_assets.py"),
        rootProject.file("release/public-sample.json"),
        rootProject.file("benchmark/retrieval/indexes/snowflake.npz.json"),
        file("src/main/assets/cards/field-guide.json"),
    )
    outputs.dir(semanticAssets)
}
val mapAssets = layout.buildDirectory.dir("generated/assets/map")
val prepareMapAsset by tasks.registering(Exec::class) {
    workingDir(rootDir)
    commandLine("python3", "scripts/prepare_map_asset.py", "--output", mapAssets.get().asFile)
    if (gradle.startParameter.isOffline) args("--offline")
    inputs.files(
        rootProject.file("scripts/prepare_map_asset.py"),
        rootProject.file("scripts/prepare_semantic_assets.py"),
        rootProject.file("release/public-sample.json"),
        file("src/main/assets/maps/pennsylvania.sha256"),
    )
    outputs.dir(mapAssets)
}

android {
    namespace = "ai.unplugged.posa"
    compileSdk = 36

    defaultConfig {
        applicationId = "ai.unplugged.posa"
        minSdk = 30
        targetSdk = 36
        versionCode = 32
        versionName = "0.1.0-preview.24"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
    sourceSets.getByName("main").assets.srcDir(semanticAssets)
    sourceSets.getByName("main").assets.srcDir(mapAssets)
    sourceSets.getByName("test").resources.srcDir("src/main/assets")
    androidResources.noCompress += listOf("onnx", "f32", "map")
    // These prebuilt Maven binaries are already stripped. Preserve the release checksums.
    packaging.jniLibs.keepDebugSymbols += "**/libonnxruntime*.so"
}

kotlin {
    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
}

dependencies {
    implementation(onnxRuntime)
    val mapsforgeVersion = "0.25.0"
    implementation("org.mapsforge:mapsforge-map-android:$mapsforgeVersion")
    implementation("org.mapsforge:mapsforge-map-reader:$mapsforgeVersion")
    implementation("org.mapsforge:mapsforge-themes:$mapsforgeVersion")
    add(runtimeArchive.name, "$onnxRuntime@aar")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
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
    dependsOn(prepareSemanticAssets, prepareMapAsset)
    workingDir(rootDir)
    commandLine(
        "python3", "scripts/verify_sample.py",
        "--generated-assets", semanticAssets.get().asFile,
        "--generated-assets", mapAssets.get().asFile,
    )
    inputs.dir(semanticAssets)
    inputs.dir(mapAssets)
    inputs.files(runtimeArchive)
    doFirst { args("--runtime-aar", runtimeArchive.singleFile) }
    inputs.files(
        rootProject.file("scripts/verify_sample.py"),
        rootProject.file("release/public-sample.json"),
        rootProject.file("benchmark/offline-source.json"),
        rootProject.file("benchmark/offline-keyword.json"),
        file("src/main/res/values/strings.xml"),
    )
    inputs.dir("src/main/assets")
}
// Packaging and lint read the generated assets. Local JVM tests use only fixtures
// in src/main/assets, so avoid fetching the model and map during preBuild.
tasks.matching {
    (it.name.startsWith("merge") && it.name.endsWith("Assets")) || it.name.contains("lint", ignoreCase = true)
}.configureEach {
    dependsOn(verifyPublicSample)
}
