rootProject.name = "gokotlin"

pluginManagement {
    // the gokotlin Gradle plugin (S8-06), a standalone build: the repository's IDE modules apply it (build.gradle.kts, IDE section)
    includeBuild("gradle-plugin")
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    // downloads the JDK 25 toolchain (Foojay API) when none is installed: JitPack runs Gradle on JDK 17 and its image has no JDK 25 (Q222)
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        // Kotlin dev/bootstrap artifacts, only if S0-01 pins a non-release build
        // maven("https://redirector.kotlinlang.org/maven/kotlin-dependencies")
    }
}

include(
    ":compiler:frontend-bridge", // ONLY module allowed to touch org.jetbrains.kotlin internals
    ":compiler:goast",           // Go AST model + printer, no Kotlin compiler deps
    ":compiler:backend",         // gokotlin IR lowerings + IR -> Go AST
    ":compiler:driver",          // wires frontend-bridge + backend, writes .go files
    ":stdlib",                   // gokotlin stdlib (Kotlin sources, stdlib-compilation mode)
    ":cli",                      // `gokt` command
    ":tests:runner",             // golden / debug / e2e test runner
)

// IDE-only analysis modules (S8-03, ADR-0010): one per dialect root, project directory = the real directory so that IntelliJ sees the sources
// as that module's content. They add no work to `build`: see gradle/ide.gradle.kts.
// Which ones (owner 2026-12-12: ~515 modules, one per golden case, made the IDE sync slow, memory-hungry and noisy): the Gradle property `gokotlin.ideModules`,
// a comma list of `apps` (tests/e2e + tests/cli, the default), `golden`, `debug`, `golden/<glob>`, `debug/<glob>` (e.g. `apps,golden/try_*`), `all` or `none`.
// Set it in ~/.gradle/gradle.properties or with -P; sync Gradle afterwards.
val ideSelection = (providers.gradleProperty("gokotlin.ideModules").orNull ?: "apps").split(',').map { it.trim() }.filter { it.isNotEmpty() }
    .flatMap { if (it == "all") listOf("apps", "golden", "debug") else listOf(it) }.filter { it != "none" }
fun ideCaseWanted(kind: String, name: String): Boolean = ideSelection.any { sel ->
    sel == kind || (sel.startsWith("$kind/") && java.nio.file.FileSystems.getDefault().getPathMatcher("glob:" + sel.removePrefix("$kind/")).matches(java.nio.file.Path.of(name)))
}
val ideModules = linkedMapOf<String, java.io.File>()
if ("apps" in ideSelection) listOf("tests/e2e", "tests/cli").forEach { root ->
    file(root).listFiles()?.sortedBy { it.name }?.filter { it.resolve("go.mod").isFile && it.resolve("src/main/kotlin").isDirectory }
        ?.forEach { ideModules["ide-${root.substringAfterLast('/')}-${it.name}"] = it }
}
// one module per golden / debug case (S8-04, ADR-0010): the cases all live in the default package, so a module that held several of them would report redeclarations
listOf("golden", "debug").forEach { kind ->
    file("tests/$kind").listFiles()?.sortedBy { it.name }?.filter { d -> d.name != "build" && d.isDirectory && d.listFiles { f -> f.extension == "kt" }.orEmpty().isNotEmpty() }
        ?.filter { ideCaseWanted(kind, it.name) }
        ?.forEach { ideModules["ide-$kind-${it.name}"] = it }
}
ideModules.forEach { (name, dir) -> include(":$name"); project(":$name").projectDir = dir }
gradle.extra["gokt.ideModules"] = ideModules.keys.toList()
