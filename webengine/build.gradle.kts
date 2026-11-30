// The web build's sound engine, on its own thread (Nov 29, docs/WEB-CMP.md "Sound off the screen thread"): the same
// core/ engine, compiled for the browser on its own with no screens, so it can run in a worker. The page's engine
// only relays to it (core Wire.kt). Built with -Pmm.web: :webengine:compileProductionExecutableKotlinWasmJs.
plugins {
    id("org.jetbrains.kotlin.multiplatform")
}

kotlin {
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs {
        moduleName = "mmengine"
        browser()
        binaries.executable()
    }
    sourceSets {
        val wasmJsMain by getting {
            dependencies { implementation(project(":core")) }
        }
        all {
            languageSettings.optIn("kotlin.concurrent.atomics.ExperimentalAtomicApi")
            languageSettings.optIn("kotlin.time.ExperimentalTime")
        }
    }
}
