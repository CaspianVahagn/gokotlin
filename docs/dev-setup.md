# Developer setup

gokotlin is a Kotlin compiler that runs on the JVM at build time and emits Go source. Developing it needs a JDK for the compiler, the Gradle wrapper, and Go for the runtime and binding modules.

## Prerequisites

| Tool | Version | Used for | Install |
|---|---|---|---|
| mise | latest | Pins the toolchain in `mise.toml` | your package manager, or the official mise install script |
| Temurin JDK | 25 (`temurin-25.0.5+8.0.LTS`) | Compiling and testing the JVM modules | `mise install` |
| Gradle | 9.5.0 | Only to regenerate the wrapper (`gradle wrapper`); builds use `./gradlew` | `mise install` |
| Go | 1.26 or newer (tested: 1.26 and 1.27, ADR-0034) | `rt/`, `bind/`, and running generated code | official Go release or your package manager |
| gofmt | ships with Go | Formatting generated Go | included with Go |
| Delve | 1.27.x (optional) | Debug tests (`tests/debug`) | `go install github.com/go-delve/delve/cmd/dlv@latest` |

The Kotlin compiler (`kotlin-compiler-embeddable`) and the Gradle Kotlin plugin are pinned to 2.5.0 in `gradle/libs.versions.toml`. Kotlin Gradle Plugin 2.5.0 fully supports Gradle 8.14 to 9.8.1 ([compatibility table](https://kotlinlang.org/docs/gradle-configure-project.html)). The wrapper is 9.5.0, the version that the repository is tested with.

## Setup

```bash
git clone https://github.com/CaspianVahagn/gokotlin.git && cd gokotlin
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
mise exec -- scripts/bench-build.sh   # build benchmark (P-04): gin_sqlite cold / warm / no-op / one edit, hello world; median of 3 (needs :cli:installDist)
mise exec -- scripts/bench-gradle-worker.sh   # edit-build loop of the Gradle plugin (P-49): ./gradlew goktBuild with the compiler daemon (`gokt serve`, P-254) and with a JVM per compile (needs :cli:installDist)
```

Two programs answer to `gokt` (P-51, [ADR-0033](adr/0033-native-gokt-launcher.md)): the **native launcher** (`go install ./gokt`, a Go binary written in gokotlin from `launcher/`; it needs no JVM for `init`, `clean`, `doctor`, `--version`, `--help`, and fetches a JDK 25 and the compiler jars for the rest) and the **JVM CLI** (`./gradlew :cli:installDist`, then `cli/build/install/gokt/bin/gokt-jvm`; the script that the launcher starts, and the one the checkout's tests, the Gradle plugin tests and the IntelliJ plugin use). In a checkout, point the launcher at the JVM CLI you just built: `GOKT_JVM_HOME=$PWD/cli/build/install/gokt gokt build` (it also finds the checkout's `bind/`). Both print the same `--help`:

```bash
./gradlew launcherSync   # regenerate gokt/ (the committed generated Go) and the two generated Kotlin files of launcher/ after changing launcher/ or cli/.../CommandTable.kt
./gradlew launcherCheck  # the gate: gokt/ is up to date, go vet, launcher tests, launcher = JVM CLI (init, build, run, bind, clean, signals), downloads from a local mirror
(cd gokt && go vet ./... && go build -o /dev/null ./...)   # go build ./... in gokt/ would leave a binary there
```

The launcher's setup UI is the DSL `gokotlin.tui` (`launcher/src/main/kotlin/tui/`, README there) over `charm.land/huh/v2` (P-102a, ADR-0040). Its Go is generated into `gokt/tui/`, its modules and `go.sum` are in `launcher/go.mod` and `gokt/go.mod`, and `launcherCheck` enforces a 15 MB stripped size. Manual check of every widget (select with a Kotlin class and with a `String`, multi-select, confirm, input with a validator, note, spinner, progress line):

```bash
go build -o /tmp/gokt ./gokt && /tmp/gokt tui-demo        # on a terminal; GOKT_THEME=light for a light terminal, NO_COLOR=1 for no colours
/tmp/gokt --plain tui-demo                                  # numbered line prompts
/tmp/gokt --yes tui-demo </dev/null                          # defaults, no prompt, plain lines
/tmp/gokt --accessible tui-demo                              # huh accessible mode (line prompts, no cursor movement)
```

Headless tests (`launcher/src/test/kotlin/TuiTest.kt`) run the real huh fields in accessible mode over an `io.Pipe` with one line per write: huh makes a new `bufio.Scanner` per prompt, so a reader that returns all lines at once answers only the first prompt (Q463).

`gokt` (either one):

```
gokt init [dir] [--module <path>] [--name <app>] [--force] [--local-rt <checkout>/rt]   create a project
gokt build [--debug] [--no-cache] [--bind-transitive=<0|1>]   Kotlin to Go below gen/; nothing happens when no input changed
gokt run [--no-cache] [--bind-transitive=<0|1>] [-- args...]  build, then go run
gokt debug [--listen host:port] [--break File.kt:line]... [-- args...]   debug build and headless Delve
gokt bind  [--sources <dir>... --work <dir>]    write the Go binding stubs (alias: stubs)
gokt bind  --out <dir>                          the stubs and the stdlib sources to a directory outside the project, nothing into it (P-682)
gokt test [--no-cache] [--bind-transitive=<0|1>] [-- go test flags and packages...]  build with src/test/kotlin (kotlin.test, _test.go), then go test ./... (or the packages after --)
gokt clean [--all]                              remove gen/ and build/gokt (--all: also gokt-bind and the binding cache)
gokt --version | --help | <command> --help
settings: gokt.yaml next to go.mod (source, bind.transitive, bind.extra): the CLI and the Gradle tasks read the same file; flag > GOKT_BIND_TRANSITIVE > gokt.yaml > default
exit codes: 0 ok, 1 project or compile error, 2 usage or internal error (run, debug: the program's exit code)
```

Commands that are not implemented yet (`goldenTest`, `e2eTest`, `irDump`) are introduced by later tickets in `tickets/README.md`.

The same gate runs on the owner's Woodpecker CI (linux/arm64) on every push to `master`, and the slow checks nightly: see [docs/ci.md](ci.md) (P-05, ADR-0022). The pipeline files are `.woodpecker/gate.yaml` and `.woodpecker/nightly.yaml`.

## Using a checkout in your own project

```bash
mise exec -- ./gradlew :cli:installDist          # the JVM CLI: cli/build/install/gokt/bin/gokt-jvm
export JAVA_HOME=$(mise -C /path/to/gokotlin where java)
gokt-jvm init ~/hello --local-rt /path/to/gokotlin/rt   # go.mod replaces rt with the checkout's rt/; runs the checkout's native gokt (build/gokt-native, P-252d)
cd ~/hello && /path/to/gokotlin/cli/build/install/gokt/bin/gokt-jvm run
GOKT_JVM_HOME=/path/to/gokotlin/cli/build/install/gokt gokt run   # the same with the native launcher
```

Ready-made projects: `tests/cli/hello`, `tests/cli/multi_package`, the apps in `tests/e2e`. Debug tests need Delve; without it they are skipped with a message.

## Project documents

| Doc | Content |
|---|---|
| [CLAUDE.md](../CLAUDE.md) | layout, conventions, Definition of Done, ticket workflow |
| [gokotlin-implementation-plan.md](../gokotlin-implementation-plan.md) | master plan, dialect rules D1-D22 |
| [spec/00-decisions.md](spec/00-decisions.md) | locked decisions (stack, versions, scope) |
| [adr/](adr) | architecture decision records |
| [open-questions.md](open-questions.md) | findings, each with a disposition |
| [../tickets/README.md](../tickets/README.md) | ticket index |
| [release.md](release.md) | how a release is published (JitPack, Go proxy, GitHub Release) |
| [ci.md](ci.md) | Woodpecker CI |

