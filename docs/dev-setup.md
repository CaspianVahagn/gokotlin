# Developer setup

gokotlin is a Kotlin compiler that runs on the JVM at build time and emits Go source. Developing it needs a JDK for the compiler, the Gradle wrapper, and Go for the runtime and binding modules.

## Prerequisites

| Tool | Version | Used for | Install |
|---|---|---|---|
| mise | latest | Pins the toolchain in `mise.toml` | your package manager, or the official mise install script |
| Temurin JDK | 25 (`temurin-25.0.5+8.0.LTS`) | Compiling and testing the JVM modules | `mise install` |
| Gradle | 9.5.0 | Only to regenerate the wrapper (`gradle wrapper`); builds use `./gradlew` | `mise install` |
| Go | 1.27.x | `rt/`, `bind/`, and running generated code | official Go release or your package manager |
| gofmt | ships with Go | Formatting generated Go | included with Go |
| Delve | 1.27.x (optional) | Debug tests (`tests/debug`) | `go install github.com/go-delve/delve/cmd/dlv@latest` |

The Kotlin compiler (`kotlin-compiler-embeddable`) and the Gradle Kotlin plugin are pinned to 2.4.21 in `gradle/libs.versions.toml`. Gradle 9.5.0 is the newest Gradle version that Kotlin Gradle Plugin 2.4.21 supports, so do not upgrade the wrapper past it.

## Setup

```bash
cd gokotlin
mise install                 # installs Temurin 25 and Gradle 9.5.0 from mise.toml
mise exec -- java -version   # should report 25
```

Run JVM commands through mise, or from a shell where mise is activated:

```bash
mise exec -- ./gradlew build
```

## Commands

```bash
./gradlew build                 # compile + unit tests (JVM side)
./gradlew goldenTest            # all golden + debug cases; -Pcase=<name> for one, -PupdateGolden to rewrite .go
./gradlew e2eTest               # tests/e2e apps via gokt build + go test
./gradlew check                 # build + goldenTest
./gradlew :compiler:driver:irDump -Pfiles=path/to/x.kt   # IR dump for debugging
(cd rt && go vet ./... && go test ./...)
(cd bind && go vet ./... && go test ./...)
```

Commands that are not implemented yet (`goldenTest`, `e2eTest`, `irDump`) are introduced by later tickets in `tickets/README.md`.
