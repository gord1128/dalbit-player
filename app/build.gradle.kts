import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val nativeBuildRoot = rootProject.file(providers.gradleProperty("dalbitNativeBuildRoot").getOrElse(".native-build"))

// Optional release signing: a root keystore.properties (git-ignored) with storeFile,
// storePassword, keyAlias and keyPassword. If it is missing, incomplete, or points at a
// missing keystore, release builds are produced unsigned instead of failing.
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.isFile) keystorePropsFile.inputStream().use { load(it) }
}
val releaseSigningStore: File? = keystoreProps.getProperty("storeFile")
    ?.takeIf { it.isNotBlank() }
    ?.let { rootProject.file(it) }
    ?.takeIf { file -> file.isFile }
    ?.takeIf {
        listOf("storePassword", "keyAlias", "keyPassword")
            .all { key -> !keystoreProps.getProperty(key).isNullOrBlank() }
    }

val releaseUpdateFeed = "https://api.github.com/repos/gord1128/dalbit-player/releases/latest"

android {
    namespace = "app.dalbit.player"
    compileSdk = 37
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "app.dalbit.player"
        minSdk = 31
        targetSdk = 37
        versionCode = 6
        versionName = "0.1.5"

        buildConfigField("String", "UPDATE_FEED_URL", "\"$releaseUpdateFeed\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += "arm64-v8a"
        }

        externalNativeBuild {
            cmake {
                arguments += "-DDALBIT_MPV_ROOT=${nativeBuildRoot}/mpv-android/buildscripts/prefix/arm64"
            }
        }
    }

    signingConfigs {
        if (releaseSigningStore != null) {
            val store = releaseSigningStore
            create("release") {
                storeFile = store
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        // Debug installs beside the release app, so instrumented tests (which uninstall the
        // tested package afterwards) never wipe the everyday app's folders and history.
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // Local update tests point debug builds at a test feed: -PdalbitUpdateFeed=http://127.0.0.1:8099/latest
            val debugFeed = providers.gradleProperty("dalbitUpdateFeed").getOrElse(releaseUpdateFeed)
            buildConfigField("String", "UPDATE_FEED_URL", "\"${debugFeed.replace("\"", "\\\"")}\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseSigningStore != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            buildStagingDirectory = file("${nativeBuildRoot}/cxx")
        }
    }

    sourceSets {
        getByName("main").jniLibs.directories.add(
            "${nativeBuildRoot}/runtime-libs",
        )
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

layout.buildDirectory.set(
    file(providers.gradleProperty("dalbitBuildDir").getOrElse("build")),
)

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.08.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("io.github.kyant0:backdrop:2.0.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    implementation("com.hierynomus:smbj:0.13.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}
