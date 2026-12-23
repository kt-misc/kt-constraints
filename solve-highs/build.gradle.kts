import java.security.MessageDigest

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

// Tests load KT_CONSTRAINTS_HIGHS_LIBRARY when set; otherwise provisionHighsNative downloads the pinned HiGHS 1.16 C
// library for this host (with its runtime libraries) from JuliaBinaryWrappers, checking every archive's SHA-256.
val highsVersion = "1.16.0"
val hostOs = System.getProperty("os.name").lowercase()
val hostArm = System.getProperty("os.arch").let { it == "aarch64" || it == "arm64" }
val jll = "https://github.com/JuliaBinaryWrappers"
val highsArchive = "$jll/HiGHS_jll.jl/releases/download/HiGHS-v$highsVersion%2B0/HiGHS.v$highsVersion"
val lbtArchive = "$jll/libblastrampoline_jll.jl/releases/download/libblastrampoline-v5.16.0%2B0/libblastrampoline.v5.16.0"
val zlibArchive = "$jll/Zlib_jll.jl/releases/download/Zlib-v1.3.1%2B2/Zlib.v1.3.1"

/** A host's Native target, its HiGHS library inside the provisioned directory, and the archives (URL to SHA-256). */
data class HighsHost(
    val target: String,
    val library: String,
    val archives: Map<String, String>,
)

val highsHost: HighsHost? =
    when {
        hostOs.startsWith("linux") && !hostArm ->
            HighsHost(
                "linuxX64",
                "lib/libhighs.so.$highsVersion",
                mapOf(
                    "$highsArchive.x86_64-linux-gnu-cxx11.tar.gz" to "16a80d17da67c885718898d07b44157877aa738d10c09a59c89228c12fe65beb",
                    "$lbtArchive.x86_64-linux-gnu.tar.gz" to "57e60364c2314ad2d3676a49f1b6d16569964048d34d7f0288a5ffd54dfce22c",
                ),
            )
        hostOs.startsWith("mac") && hostArm ->
            HighsHost(
                "macosArm64",
                "lib/libhighs.dylib",
                mapOf(
                    "$highsArchive.aarch64-apple-darwin.tar.gz" to "3ade8c40b789c43bcd514c57ca2dc4fed9226483048553f239452b715064b50f",
                    "$lbtArchive.aarch64-apple-darwin.tar.gz" to "f7e337908a2f054db2e2ec0478deefd096b44c3fad1601d78821bb68783fa001",
                    // macOS resolves libhighs' zlib through @rpath, so it must sit beside it.
                    "$zlibArchive.aarch64-apple-darwin.tar.gz" to "c0c8d05315e8948e6fba4854d5e7e96e2da21db5e0cefcf8140abe03ade8db41",
                ),
            )
        hostOs.startsWith("windows") && !hostArm ->
            HighsHost(
                "mingwX64",
                "bin/libhighs.dll",
                mapOf(
                    "$highsArchive.x86_64-w64-mingw32-cxx11.tar.gz" to "ce641ac599029d3aaa76adee84229f8f7805b7785a883a1eb892105f5c6ce586",
                    "$lbtArchive.x86_64-w64-mingw32.tar.gz" to "e7f941a0d8e923e54a54ede5fc7b64e1174e0684e2092790dfa5c1a74889d5d1",
                    "$zlibArchive.x86_64-w64-mingw32.tar.gz" to "31c68c3f818e56e3341f0cf99da24bab5ea5eebf58270b38c4371e930afafcd2",
                    // libstdc++, libgcc_s and libwinpthread, which libhighs.dll imports from beside it.
                    "$jll/CompilerSupportLibraries_jll.jl/releases/download/CompilerSupportLibraries-v1.5.7%2B0/" +
                        "CompilerSupportLibraries.v1.5.7.x86_64-w64-mingw32-libgfortran5.tar.gz" to
                        "ae97a9cd4dcb1856e286e98c1c40c1c7e024436980908ee5c0466daffc3452cb",
                ),
            )
        else -> null
    }

highsHost?.let { host ->
    val provisioned = layout.buildDirectory.dir("highs-native/${host.target}")
    val provisionHighsNative =
        tasks.register("provisionHighsNative") {
            description = "Downloads and verifies the pinned HiGHS C library and its runtime libraries for this host."
            inputs.property("archives", host.archives)
            outputs.dir(provisioned)
            doLast {
                val directory = provisioned.get().asFile.apply { deleteRecursively() }
                directory.mkdirs()
                host.archives.forEach { (url, sha256) ->
                    val bytes = uri(url).toURL().readBytes()
                    val actual =
                        MessageDigest
                            .getInstance("SHA-256")
                            .digest(bytes)
                            .joinToString("") { "%02x".format(it) }
                    check(actual == sha256) { "Checksum mismatch for $url: $actual" }
                    val archive = temporaryDir.resolve(url.substringAfterLast('/')).apply { writeBytes(bytes) }
                    // The system tar keeps the archives' shared-library symlinks, which Gradle's tarTree does not.
                    val tar = ProcessBuilder("tar", "-xzf", archive.absolutePath, "-C", directory.absolutePath).inheritIO().start()
                    check(tar.waitFor() == 0) { "tar could not extract $archive" }
                }
            }
        }
    val library = provisioned.map { it.file(host.library).asFile.absolutePath }
    // Read by :solve-auto, whose AutoBackend tests run the same HiGHS routes.
    extra["highsTarget"] = host.target
    extra["highsLibrary"] = library
    val configured = !System.getenv("KT_CONSTRAINTS_HIGHS_LIBRARY").isNullOrEmpty()
    tasks
        .matching { it.name == "${host.target}Test" || it.name == "jvmTest" }
        .configureEach {
            if (!configured) {
                dependsOn(provisionHighsNative)
                when (this) {
                    is org.gradle.api.tasks.testing.Test -> environment("KT_CONSTRAINTS_HIGHS_LIBRARY", library.get())
                    is org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest ->
                        environment("KT_CONSTRAINTS_HIGHS_LIBRARY", library.get())
                }
            }
        }
    tasks
        .withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeTest>()
        .matching { it.name == "${host.target}Test" }
        .configureEach {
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
    inputs.property("highsLibrary", providers.environmentVariable("KT_CONSTRAINTS_HIGHS_LIBRARY").orElse("provisioned-$highsVersion"))
    testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
}
