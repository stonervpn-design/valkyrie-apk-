plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.chaquo.python")
}

android {
    namespace = "com.valkyrie.companion"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.valkyrie.companion"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "2.1"
        vectorDrawables { useSupportLibrary = true }
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    ndkVersion = "26.1.10909125"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        create("valkyrie") {
            // Release signing credentials are NOT stored in the repo. Supply them via Gradle
            // properties (e.g. in ~/.gradle/gradle.properties, outside the project tree) or
            // environment variables:
            //   valkyrieStoreFile     / VALKYRIE_STORE_FILE      (path to the .keystore)
            //   valkyrieStorePassword / VALKYRIE_STORE_PASSWORD
            //   valkyrieKeyAlias      / VALKYRIE_KEY_ALIAS
            //   valkyrieKeyPassword   / VALKYRIE_KEY_PASSWORD
            // With none set, only the debug-signed `personal`/`debug` builds work; `release`
            // signing is skipped.
            fun cred(prop: String, env: String): String? =
                (findProperty(prop) as String?) ?: System.getenv(env)
            cred("valkyrieStoreFile", "VALKYRIE_STORE_FILE")?.let { storeFile = file(it) }
            cred("valkyrieStorePassword", "VALKYRIE_STORE_PASSWORD")?.let { storePassword = it }
            cred("valkyrieKeyAlias", "VALKYRIE_KEY_ALIAS")?.let { keyAlias = it }
            cred("valkyrieKeyPassword", "VALKYRIE_KEY_PASSWORD")?.let { keyPassword = it }
        }
    }
    buildTypes {
        getByName("debug") {
            // Personal build: Hue (and any other private-only tiles) are compiled in.
            buildConfigField("boolean", "PRIVATE_BUILD", "true")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("valkyrie")
            // Distributed build: private-only tiles are hidden.
            buildConfigField("boolean", "PRIVATE_BUILD", "false")
        }
        // Optimized build for the owner's own device: fully R8-minified + resource-shrunk + signed
        // (fast, small, no debuggable overhead) but PRIVATE_BUILD stays true so the private-only
        // tiles (Hue, car tools) are kept. Keep rules live in proguard-rules.pro.
        create("personal") {
            initWith(getByName("release"))
            isMinifyEnabled = true
            isShrinkResources = true
            // Sign with the debug identity so this optimized build installs *over* the existing
            // sideloaded app (same signature → `adb install -r`, no uninstall / data loss). The
            // configured `valkyrie` release keystore isn't present on this machine.
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("boolean", "PRIVATE_BUILD", "true")
            matchingFallbacks += listOf("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
    lint { checkReleaseBuilds = false; abortOnError = false }
}

chaquopy {
    defaultConfig {
        // yt-dlp requires Python >= 3.11, so the embedded runtime is 3.12 (not the prior
        // 3.10). The 3.12 Chaquopy runtime downloads from Maven; the Gradle JVM is pointed
        // at the Windows cert store (systemProp.javax.net.ssl.trustStoreType=Windows-ROOT
        // in gradle.properties) so that download isn't blocked by the proxy cert the JDK
        // otherwise distrusts. yt-dlp itself stays VENDORED under src/main/python/yt_dlp.
        version = "3.12"
        // buildPython is the host Python (>=3.11) Chaquopy runs at build time. Resolve it so the
        // project isn't pinned to one machine: -PvalkyrieBuildPython=... or $VALKYRIE_BUILD_PYTHON
        // override the default. The default is this dev box's radioconda; another machine just sets
        // one of the two (or relies on Chaquopy's own PATH auto-detect by passing an empty value).
        val buildPy = (findProperty("valkyrieBuildPython") as String?)
            ?: System.getenv("VALKYRIE_BUILD_PYTHON")
            ?: "C:/Users/stone/radioconda/python.exe"
        buildPython(buildPy)
        pip { }
    }
    sourceSets {
        getByName("main") { srcDir("src/main/python") }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Vendored test jars (this machine's JDK cacerts can't validate the Google/Maven TLS
    // chain for gradle, though curl can — so unit-test deps are local files + --offline).
    testImplementation(files("libs/junit-4.13.2.jar", "libs/hamcrest-core-1.3.jar", "libs/json-20231013.jar"))
}
