// The stdlib is plain Kotlin source (ADR-0001). `:compiler:frontend-bridge` packages stdlib/src as resources;
// there is no artifact to build here, only the verification entry point.
plugins { base }

tasks.register("checkStdlib") {
    group = "verification"
    description = "Analyses the stdlib alone through the frontend bridge, zero errors required"
    dependsOn(":compiler:frontend-bridge:checkStdlib")
}
tasks.named("check") { dependsOn("checkStdlib") }

tasks.register("checkStdlibExt") {
    group = "verification"
    description = "Analyses every extension of stdlib/ext with the binding stubs of its Go packages (P-98), zero errors required"
    dependsOn(":compiler:driver:checkStdlibExt")
}
tasks.named("check") { dependsOn("checkStdlibExt") }
