rootProject.name = "gokotlin"

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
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
    ":spikes:s0-01",             // throwaway frontend spike (ADR-0001)
)
