plugins {
    id("io.github.caspianvahagn.gokotlin")
}

// the Kotlin Gradle plugin resolves its build tools from here; a published toolchain would come from a repository too (docs/ide.md)
repositories { mavenCentral() }

// development against a checkout: an installed distribution and the bind module (a user project from published artifacts configures nothing)
gokotlin {
    goktHome = file("@GOKT_HOME@")
    bindDir = file("@BIND_DIR@")
}
