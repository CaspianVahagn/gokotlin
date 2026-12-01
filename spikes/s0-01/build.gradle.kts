// Throwaway spike for ADR-0001. See README.md (kept as reference, not part of the product build).
plugins { application }

dependencies { implementation(rootProject.libs.kotlin.compiler) }

application { mainClass.set("gokotlin.spike.MainKt") }

tasks.named<JavaExec>("run") {
    workingDir = projectDir
    // stdlib sources + user sources are ONE module; there is no library argument at all.
    args = listOf("stdlib", "hello")
}

// Proof that inline functions declared in the stub stdlib reach the IR inliner.
tasks.register<JavaExec>("runInline") {
    group = "application"
    workingDir = projectDir
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("gokotlin.spike.MainKt")
    args = listOf("stdlib", "stdlib-inline", "inline-demo", "--inline")
}

// Where does Int constant folding happen? (S0-09 input)
tasks.register<JavaExec>("runFold") {
    group = "application"
    workingDir = projectDir
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("gokotlin.spike.MainKt")
    args = listOf("stdlib", "fold-demo")
}

// Smallest stdlib (greedy-minimised, see docs/research/s0-01-builtins.md) that still gets hello through fir2ir.
tasks.register<JavaExec>("runMin") {
    group = "application"
    workingDir = projectDir
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("gokotlin.spike.MainKt")
    args = listOf("stdlib-min", "hello")
}

// Platform-checker experiment: Go-specific constructs (here `external`) vs the Wasm-JS / Wasm-WASI checker sets.
for (target in listOf("Js", "Wasi")) {
    tasks.register<JavaExec>("runExternal$target") {
        group = "application"
        workingDir = projectDir
        classpath = sourceSets["main"].runtimeClasspath
        mainClass.set("gokotlin.spike.MainKt")
        args = listOf("stdlib", "external-demo") + if (target == "Wasi") listOf("--wasi") else emptyList()
        isIgnoreExitValue = true
    }
}

tasks.register<JavaExec>("runExternalNoPlatformCheckers") {
    group = "application"
    workingDir = projectDir
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("gokotlin.spike.MainKt")
    args = listOf("stdlib", "external-demo", "--no-platform-checkers")
    isIgnoreExitValue = true
}
