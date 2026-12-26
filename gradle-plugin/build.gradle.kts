import java.util.Properties

plugins {
    `java-gradle-plugin`
    `maven-publish`
    alias(libs.plugins.kotlin.jvm)
}

// The release version as the Maven version (docs/release.md): VERSION (JitPack: the tag) > -Pgokt.version > gokt.version of the repository's gradle.properties, as it is (ADR-0037,
// P-95: `X.Y.Z`, no `v`; the Go tags `rt/vX.Y.Z` are `v` + it, derived by the plugin's goModuleVersionOf).
val goktVersion: String = System.getenv("VERSION")?.takeIf { it.isNotBlank() } ?: providers.gradleProperty("gokt.version").orNull
    ?: Properties().also { p -> file("../gradle.properties").inputStream().use(p::load) }.getProperty("gokt.version")

// the JitPack coordinates (T22, ADR-0022 amendment): com.github.CaspianVahagn.gokotlin:gradle-plugin:X.Y.Z
group = "com.github.CaspianVahagn.gokotlin"
version = goktVersion

// built with the repository's JDK, but loadable by a Gradle that runs on JDK 17+: the plugin then says that gokt needs JDK 25 (GoktCommandTask) instead of failing to resolve
kotlin { jvmToolchain(libs.versions.jdk.get().toInt()); compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }

// LocalReplaces.kt: the digest of the local `replace` targets of go.mod is one function for the CLI (build digest, binding cache) and for the task inputs of this plugin (P-04, P-48);
// the plugin cannot depend on the driver (the toolchain is only a run-time classpath), so the one source directory is compiled into both
sourceSets.main { kotlin.srcDir("../compiler/driver/src/shared/kotlin") }

dependencies {
    // the plugin applies the Kotlin Gradle plugin itself, at the pinned version (it fails when another one is loaded); no compiler internals
    implementation(libs.kotlin.gradle.plugin)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.launcher)
}

gradlePlugin {
    plugins {
        create("gokotlin") {
            id = "io.github.caspianvahagn.gokotlin"
            implementationClass = "gokotlin.gradle.GokotlinPlugin"
            displayName = "gokotlin"
            description = "Kotlin dialect compiled to Go: IDE analysis model and the goktStubs, goktBuild, goktRun tasks"
        }
    }
}

tasks.processResources {
    val pinned = libs.versions.kotlin.get()
    val v = goktVersion
    inputs.property("version", v)
    inputs.property("kotlin", pinned)
    filesMatching("gokotlin-plugin.properties") { expand("version" to v, "kotlin" to pinned) }
}

publishing {
    publications.withType<MavenPublication>().configureEach {
        pom {
            name = "gokotlin Gradle plugin"
            description = "Kotlin dialect compiled to Go: IDE analysis model and the goktStubs, goktBuild, goktRun tasks"
            url = "https://github.com/CaspianVahagn/gokotlin"
            licenses { license { name = "The Apache License, Version 2.0"; url = "https://www.apache.org/licenses/LICENSE-2.0.txt"; distribution = "repo" } }
            scm { url = "https://github.com/CaspianVahagn/gokotlin"; connection = "scm:git:https://github.com/CaspianVahagn/gokotlin.git" }
        }
    }
}

tasks.test {
    useJUnitPlatform()
    // TestKit starts nested builds: they need the installed gokt (`./gradlew :cli:installDist` at the repository root) and the Go toolchain
    systemProperty("gokt.repoRoot", rootDir.parentFile.absolutePath)
    systemProperty("gokt.pluginDir", rootDir.absolutePath)
    // P-250: the nested builds create no start-up cache in ~/.gokt/aot (the one test of the cache sets its own GOKT_HOME and turns it on)
    environment("GOKT_AOT", "off")
    inputs.dir(file("src/main"))
    // the nested builds run the installed compiler and `rt`: without these inputs the tests counted as up to date after a change of the compiler
    inputs.files(fileTree("../cli/build/install/gokt"), fileTree("../rt") { include("**/*.go", "go.mod") }).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.dir(file("../tests/main-detection")) // the corpus of ProgramFileTest (P-206)
    testLogging { events("passed", "skipped", "failed"); showStandardStreams = false }
}
