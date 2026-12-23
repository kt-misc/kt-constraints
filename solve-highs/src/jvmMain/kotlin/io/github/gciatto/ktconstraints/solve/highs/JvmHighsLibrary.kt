package io.github.gciatto.ktconstraints.solve.highs

import com.google.ortools.Loader
import com.sun.jna.FunctionMapper
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Platform
import java.net.JarURLConnection
import java.nio.file.Files
import java.nio.file.Path

/** Process-wide loading of one C library, with OR-Tools' runtime resources as the default. */
internal object JvmHighsLibrary {
    private const val RTLD_LAZY = 0x1
    private const val RTLD_LOCAL_MACOS = 0x4 // Zero on Linux.

    /** RTLD_LAZY | RTLD_LOCAL: keeps this library's symbols from interposing on OR-Tools' own HiGHS. */
    private val LOCAL_OPEN_FLAGS = if (Platform.isMac()) RTLD_LAZY or RTLD_LOCAL_MACOS else RTLD_LAZY

    private const val BUNDLED = "ortools-bundled"

    private var loadedPath: String? = null
    private var library: HighsCapi? = null

    val defaultPath: String
        get() = System.getenv("KT_CONSTRAINTS_HIGHS_LIBRARY")?.takeIf { it.isNotEmpty() } ?: BUNDLED

    val api: HighsCapi get() = checkNotNull(library) { "HiGHS has not been loaded" }

    /** Returns an availability reason, including extraction and linkage failures, without throwing. */
    @Synchronized
    fun load(path: String): String? {
        val loaded = loadedPath
        return when {
            loaded == path -> null
            // macOS merges C++ weak symbols across libraries, so a second HiGHS would run parts of OR-Tools' own.
            Platform.isMac() && path != BUNDLED ->
                "On macOS, HiGHS cannot be loaded from $path beside OR-Tools' own; use OR-Tools' bundled HiGHS"
            loaded != null -> "HiGHS is already loaded from $loaded; one library per process"
            else ->
                runCatching {
                    // OR-Tools' JNI library needs its own libhighs (same soname, other ABI): bind it before ours.
                    Loader.loadNativeLibraries()
                    val resolved = if (path == BUNDLED) bundled() else path
                    // On Windows, JNA passes open flags to LoadLibraryEx, where 0x1 is DONT_RESOLVE_DLL_REFERENCES.
                    val options =
                        mapOf(Library.OPTION_FUNCTION_MAPPER to FunctionMapper { _, method -> "Highs_${method.name}" }) +
                            if (Platform.isWindows()) emptyMap() else mapOf(Library.OPTION_OPEN_FLAGS to LOCAL_OPEN_FLAGS)
                    val symbols = NativeLibrary.getInstance(resolved, options)
                    HighsCapi::class.java.declaredMethods.forEach { symbols.getFunction("Highs_${it.name}") }
                    val api = Native.load(resolved, HighsCapi::class.java, options)
                    api.version()
                    library = api
                    loadedPath = path
                }.exceptionOrNull()?.let { "Cannot load HiGHS from $path: ${it.message}" }
        }
    }

    fun version(): String = api.version()

    /** Extract siblings too: the native loader resolves dependent libraries beside libhighs. */
    private fun bundled(): String {
        val prefix = Platform.RESOURCE_PREFIX
        val name =
            when (prefix) {
                "linux-x86-64" -> "libhighs.so.1"
                "darwin-aarch64" -> "libhighs.1.dylib"
                "win32-x86-64" -> "highs.dll"
                else -> error("OR-Tools does not bundle HiGHS for $prefix")
            }
        val directory = "ortools-$prefix/"
        val resource =
            checkNotNull(javaClass.classLoader.getResource(directory + name)) {
                "OR-Tools runtime resource $directory$name is missing"
            }
        if (resource.protocol == "file") return Path.of(resource.toURI()).toString()
        val connection = (resource.openConnection() as JarURLConnection).apply { useCaches = false }
        val target =
            Files
                .createTempDirectory("kt-constraints-highs-")
                .toFile()
                .apply { deleteOnExit() }
                .toPath()
        connection.jarFile.use { jar ->
            jar.entries().asSequence().filter { !it.isDirectory && it.name.startsWith(directory) }.forEach { entry ->
                val relative = entry.name.removePrefix(directory)
                check('/' !in relative && '\\' !in relative) { "Unexpected nested OR-Tools runtime resource: ${entry.name}" }
                val output = target.resolve(relative)
                jar.getInputStream(entry).use { Files.copy(it, output) }
                output.toFile().deleteOnExit()
            }
        }
        return target.resolve(name).toString()
    }
}
