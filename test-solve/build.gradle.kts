kotlin {
    sourceSets {
        commonMain {
            dependencies {
                api(project(":solve"))
                api(project(":solve-spi"))
                api(libs.kotest.framework.engine)
                api(libs.kotest.assertions.core)
                implementation(libs.kotlinx.coroutines.core)
            }
        }
    }
}

// kotest brings xmlutil, whose core klib has the same unique name (core_commonMain) as this project's :core, so
// compiling the shared Native sources always warns about the duplicate: keep that one compilation's warnings non-fatal.
tasks
    .withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask<*>>()
    .matching { it.name == "compileNativeMainKotlinMetadata" }
    .configureEach { compilerOptions.allWarningsAsErrors.set(false) }
