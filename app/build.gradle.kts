plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.tideclock.messmachine"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.shotgunstudio.messmachine"   // Nov 24 2026: the permanent store ID (the code keeps its com.tideclock package)
        minSdk = 26
        targetSdk = 36
        // CI passes the run number so every build installs over the last one
        // MM_BUILD_NUMBER / MM_BUILD_SHA: the cmp branch's big test pins both, so its screens can be compared run to run
        fun env(vararg names: String) = names.firstNotNullOfOrNull { n -> System.getenv(n)?.takeIf { it.isNotBlank() } }
        versionCode = (env("MM_BUILD_NUMBER", "GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1." + (env("MM_BUILD_NUMBER", "GITHUB_RUN_NUMBER") ?: "0")
        buildConfigField("String", "GIT_SHA", "\"" + (env("MM_BUILD_SHA", "GITHUB_SHA") ?: "local").take(7) + "\"")
        // accounts (docs/ACCOUNTS-API.md s5): empty by default, and then the app shows no account feature at all
        fun cloudSetting(env: String, prop: String): String =
            (System.getenv(env)?.takeIf { it.isNotBlank() } ?: (project.findProperty(prop) as String?) ?: "").trim()
        buildConfigField("String", "CLOUD_URL", "\"" + cloudSetting("MM_CLOUD_URL", "mm.cloudUrl") + "\"")
        buildConfigField("String", "CLOUD_KEY", "\"" + cloudSetting("MM_CLOUD_KEY", "mm.cloudKey") + "\"")
        buildConfigField("String", "SITE_HOST", "\"" + cloudSetting("MM_SITE_HOST", "mm.siteHost") + "\"")
        // Dec 8: Mess Machine EXP, the experimental build (branch exp, release exp): its own app beside the real one,
        // so Tyler can play test work in progress. MM_EXP=1 at build time.
        val exp = System.getenv("MM_EXP") == "1"
        if (exp) { applicationIdSuffix = ".exp"; versionNameSuffix = "-exp" }
        buildConfigField("boolean", "EXP", exp.toString())
        manifestPlaceholders["appLabel"] = if (exp) "Mess Machine EXP" else "@string/app_name"
        manifestPlaceholders["siteHost"] = cloudSetting("MM_SITE_HOST", "mm.siteHost").ifEmpty { "unset.invalid" }
        // Nov 21 (L4): the AAudio output is a small C library; phones (arm) and the phone test's emulator (x86_64)
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    externalNativeBuild {
        cmake { path = file("src/main/cpp/CMakeLists.txt") }
    }
    // use the newest NDK the build machine already has, so CI never waits on a download
    (System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT"))?.let { File(it, "ndk").listFiles() }
        ?.map { it.name }?.filter { n -> n.firstOrNull()?.isDigit() == true }
        ?.maxByOrNull { n -> n.split('.').map { it.toLongOrNull() ?: 0L }.fold(0L) { a, b -> a * 100000L + b } }
        ?.let { ndkVersion = it }

    signingConfigs {
        // One fixed key in the repo, so a new build installs over the old one without losing your messes.
        // Fine for sideloading to your own phone. Swap in a private key before any store release.
        create("tide") {
            storeFile = file("messmachine-sideload.jks")
            storePassword = "messmachine"
            keyAlias = "messmachine"
            keyPassword = "messmachine"
        }
        // Dec 19 (MM-P72A): the Google Play build is signed with a private upload key that never sits in the repo.
        // CI writes it from the MM_UPLOAD_KEYSTORE_B64 and MM_UPLOAD_KEYSTORE_PASSWORD secrets and passes its path here.
        // Without it the play build type stays unsigned (and CI makes no bundle).
        val upload = System.getenv("MM_UPLOAD_STORE_FILE")?.takeIf { it.isNotBlank() }?.let { file(it) }?.takeIf { it.exists() }
        if (upload != null) create("upload") {
            storeFile = upload
            storePassword = System.getenv("MM_UPLOAD_STORE_PASSWORD").orEmpty()
            keyAlias = System.getenv("MM_UPLOAD_KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "upload"
            keyPassword = System.getenv("MM_UPLOAD_KEY_PASSWORD")?.takeIf { it.isNotBlank() } ?: System.getenv("MM_UPLOAD_STORE_PASSWORD").orEmpty()
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("tide")
            buildConfigField("boolean", "PLAY", "false")
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("tide")
            buildConfigField("boolean", "PLAY", "false")
        }
        // Dec 19 (MM-P72A): the Google Play build (./gradlew bundlePlay). The same app as release, but: no self-updater
        // and no install permissions (src/play/AndroidManifest.xml), tester notes and crash reports go to Tyler's Hubbub
        // instead of GitHub, and it is signed with the private upload key above. Tyler's sideload build is untouched.
        create("play") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            signingConfig = signingConfigs.findByName("upload")
            buildConfigField("boolean", "PLAY", "true")
        }
    }

    // MM-ST2 (Dec 27): the part splitter (onnxruntime) is in the sideload builds only; the Play build gets the stand-in in
    // src/play, so the store download does not grow
    sourceSets {
        getByName("debug").java.srcDir("src/split/java")
        getByName("release").java.srcDir("src/split/java")
    }
    // onnxruntime only for 64-bit ARM phones (every current phone, Tyler's S23+ too): its 32-bit ARM and x86_64 copies
    // added about 36 MB to the sideload APK for phones and the test emulator that never run the splitter
    packaging {
        jniLibs.excludes += listOf("lib/armeabi-v7a/libonnxruntime*.so", "lib/x86_64/libonnxruntime*.so", "lib/x86/libonnxruntime*.so")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    androidResources {
        // FLAC is already packed (MM-8); storing it as is lets the app read it faster
        noCompress += listOf("wav", "flac")
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxHeapSize = "3g"
                // each test class in its own JVM: a crash in one (the random run) cannot leave Compose broken for the other
                it.forkEvery = 1
                // MM-P200 (Dec 23, Tyler: cut test time with parallel jobs): two test JVMs at once on CI (the runner has 4
                // cores and 16 GB: two 3 GB test JVMs beside the Gradle and Kotlin daemons, 3 GB each, still leave room).
                // Gradle hands the classes to the two JVMs in turn, in name order, so BigTest, BigTest2Play and BigTest3Menus
                // sit side by side (a digit sorts before any letter, so no other class lands between them): BigTest and
                // BigTest3Menus share one JVM, BigTest2Play gets the other, whatever comes before or after them.
                // Here one at a time (2 CPUs, 7 GB); MM_TEST_FORKS sets it either way.
                it.maxParallelForks = System.getenv("MM_TEST_FORKS")?.toIntOrNull() ?: (if (System.getenv("CI") == "true") 2 else 1)
                // DESIGN_CHECK=report makes the design check (BT-5) report without failing
                it.environment("DESIGN_CHECK", System.getenv("DESIGN_CHECK") ?: "")
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.testLogging { events("passed", "failed", "skipped"); showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
            }
        }
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

composeCompiler {
    // Every screen takes the one AppState. With strong skipping, a screen whose only input is that
    // same object skips its redraw after a change to the mess (note #6: pads kept showing the old sound).
    @Suppress("DEPRECATION")
    enableStrongSkippingMode.set(false)
}

// Nov 24 (CMP step 1): Compose Multiplatform 1.7.0 asks for Android Compose 1.7.1. Hold every Compose library at the
// 1.7.0 the app was tested on (BOM 2024.09.00), so the shared module changes nothing on the phone. Material 3 has
// its own numbers and is left alone.
configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group.startsWith("androidx.compose.") && requested.group != "androidx.compose.material3" &&
            requested.version?.startsWith("1.7.") == true) useVersion("1.7.0")
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":ui"))
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")
    // accounts, Slice C: only for the live websocket to the server (SupabaseApi); everything else is HttpURLConnection
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // installs the Baseline Profile (MM-4) when the APK is sideloaded, not only from the Play Store
    implementation("androidx.profileinstaller:profileinstaller:1.3.1")
    // MM-ST2: runs the part splitter's network (the model itself is a one-time download); sideload builds only
    debugImplementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
    releaseImplementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")

    // the big test: every screen run on the JVM with real drawing, plus screenshots
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.09.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
