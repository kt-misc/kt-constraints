kotlin {
    sourceSets {
        commonMain {
            dependencies {
                api(project(":solve-spi"))
                api(project(":model"))
                implementation(project(":solve-linear"))
                implementation(libs.kotlinx.coroutines.core)
            }
        }
        commonTest {
            dependencies { implementation(project(":test-solve")) }
        }
        jvmMain {
            dependencies {
                implementation(libs.jna)
                implementation(libs.ortools.java)
            }
        }
        jsMain {
            dependencies { implementation(npm("highs", libs.versions.highsJs.get())) }
        }
    }
    // src/nativeInterop/cinterop/highs.def loads the HiGHS C API at run time, so no target links against it.
    targets.withType<org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget>().configureEach {
        compilations.getByName("main").cinterops.create("highs")
    }
}

// Native tests load KT_CONSTRAINTS_HIGHS_LIBRARY when set (CI: HiGHS 1.16), else OR-Tools' bundled HiGHS 1.12 C library,
// whose QP solver cannot be interrupted.
val hostOs = System.getProperty("os.name").lowercase()
val hostArm = System.getProperty("os.arch").let { it == "aarch64" || it == "arm64" }
val highsNativeHost: Triple<String, String, String>? =
    when {
        hostOs.startsWith("linux") && !hostArm -> Triple("linuxX64", "linux-x86-64", "libhighs.so.1")
        hostOs.startsWith("mac") && hostArm -> Triple("macosArm64", "darwin-aarch64", "libhighs.1.dylib")
        hostOs.startsWith("windows") && !hostArm -> Triple("mingwX64", "win32-x86-64", "highs.dll")
        else -> null
    }

highsNativeHost?.let { (target, directory, library) ->
    val highsNativeRuntime =
        configurations.create("highsNativeRuntime") {
            isCanBeConsumed = false
            isTransitive = false
        }
    dependencies {
        highsNativeRuntime("com.google.ortools:ortools-$directory:${libs.versions.ortools.get()}")
    }
    val extracted = layout.buildDirectory.dir("highs-native/$target")
    val extractHighsNative =
        tasks.register<Sync>("extractHighsNative") {
            description = "Extracts the pinned HiGHS C library and its sibling libraries for native tests on this host."
            from({ zipTree(highsNativeRuntime.singleFile) }) {
                include("ortools-$directory/*")
                eachFile { path = name }
            }
            includeEmptyDirs = false
            into(extracted)
        }
    tasks
        .withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest>()
        .matching { it.name == "${target}Test" }
        .configureEach {
            if (System.getenv("KT_CONSTRAINTS_HIGHS_LIBRARY").isNullOrEmpty()) {
                dependsOn(extractHighsNative)
                environment(
                    "KT_CONSTRAINTS_HIGHS_LIBRARY",
                    extracted
                        .get()
                        .file(library)
                        .asFile.absolutePath,
                )
            }
            doLast {
                val report =
                    layout.buildDirectory
                        .file("test-results/$name/TEST-$name.io.github.gciatto.ktconstraints.solve.highs.HighsNativeSpec.xml")
                        .get()
                        .asFile
                check(report.isFile && report.readText().contains("highs-native/a-zero-budget-is-a-timeout")) {
                    "The HiGHS C API contract did not execute in $name; inspect library loading failures"
                }
            }
        }
}

// Selecting another C library must rerun the contracts, even when the Kotlin sources have not changed.
tasks.named<org.gradle.api.tasks.testing.Test>("jvmTest") {
    inputs.property("highsLibrary", providers.environmentVariable("KT_CONSTRAINTS_HIGHS_LIBRARY").orElse("ortools-bundled"))
    testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
}
