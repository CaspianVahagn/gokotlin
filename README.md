# gokotlin

A Kotlin dialect compiled to idiomatic Go source. The compiler runs on the JVM at build time only; `go build` does the rest. The output is plain Go with `//line` directives, so panics and the debugger point at the `.kt` files.

Status: 0.1.0 POC (pipeline, core language, type system and exceptions, calling Go libraries). Not in the POC: exporting Kotlin as Go packages, coroutines, Gradle/IDE plugins, published artifacts. See [Unsupported in 0.1.0](docs/dialect.md#unsupported-in-010) and the post-POC tickets in [tickets/README.md](tickets/README.md).

```mermaid
flowchart LR
  kt[".kt sources"] --> c["gokotlin compiler (JVM)"]
  gb["gokt-bind (Go package API)"] --> c
  c --> go["gen/*.go + //line"]
  go --> gobuild["go build / go run"]
```

## Prerequisites

| Tool | Version | Notes |
|---|---|---|
| [mise](https://mise.jdx.dev) | any recent | installs the pinned JDK (`mise.toml`: Temurin 25) |
| Go | 1.26 or newer (tested: 1.26, 1.27; ADR-0034) | with `gofmt`; used for `rt/`, `bind/` and the generated code |
| Delve | 1.27.x, optional | only for the debug tests and `gokt debug` |

Details: [docs/dev-setup.md](docs/dev-setup.md).

## Build

```bash
git clone <repository-url> gokotlin && cd gokotlin
mise install                                   # Temurin 25
mise exec -- ./gradlew build :cli:installDist  # compile + unit tests, then the gokt command
```

### Install `gokt` (needs only Go 1.26 or newer)

```bash
curl -fsSL https://raw.githubusercontent.com/CaspianVahagn/gokotlin/master/install.sh | sh   # Linux/macOS: the release binary, checksum-verified, into ~/.local/bin
# or
go install github.com/CaspianVahagn/gokotlin/gokt@latest      # latest = newest tag, pre-releases included until a final release exists; or a binary of the GitHub release; from a checkout: go install ./gokt
gokt init demo && cd demo && gokt run                          # the first build fetches Temurin 25 (if no JDK 25 is found), the compiler jars and gokt-bind into ~/.gokt
```

`gokt` is a Go binary written in gokotlin (`launcher/`); `gokt init`, `clean`, `doctor` and `--version` run without a JVM, `build`, `run`, `test`, `bind` and `debug` start the compiler on a JDK 25 that it finds (`GOKT_JAVA_HOME`, `JAVA_HOME`, `PATH`) or downloads, with the compiler of the version your `build.gradle.kts` pins. `gokt doctor` shows what it found. Details: [docs/release.md](docs/release.md#the-native-launcher-p-51), [ADR-0033](docs/adr/0033-native-gokt-launcher.md).

### From a checkout (development)

The JVM CLI is `cli/build/install/gokt/bin/gokt-jvm`. Put it on `PATH` or call it by path. It starts a JVM, so `java` (JDK 25) must be found: use a shell with mise activated, or set `JAVA_HOME` once:

```bash
export JAVA_HOME=$(mise -C /path/to/gokotlin where java)
```

## Hello with `gokt run`

A project is a Go module with the Kotlin sources under `src/main/kotlin`. The generated code imports the runtime module `github.com/CaspianVahagn/gokotlin/rt`. It is not published yet, so `go.mod` points a `replace` at the `rt/` directory of your checkout.

```bash
mkdir -p ~/hello/src/main/kotlin && cd ~/hello
cat > go.mod <<'EOF'
module example.com/hello

go 1.26

require github.com/CaspianVahagn/gokotlin/rt v0.0.0

replace github.com/CaspianVahagn/gokotlin/rt => /path/to/gokotlin/rt
EOF
cat > src/main/kotlin/Main.kt <<'EOF'
fun main() {
    val names = listOf("go", "kotlin")
    for (n in names) println("hello, $n")
}
EOF
/path/to/gokotlin/cli/build/install/gokt/bin/gokt-jvm run   # or the native launcher: GOKT_JVM_HOME=/path/to/gokotlin/cli/build/install/gokt gokt run
```

Output:

```
hello, go
hello, kotlin
```

`gokt build` only writes `gen/` (add it to `.gitignore`); `gokt run` builds and runs `go run ./gen/cmd/<name>`. A project with Gradle and IntelliJ support in one step:

```bash
gokt init ~/hello2 --local-rt /path/to/gokotlin/rt     # until the first release: depends on the checkout; without --local-rt: published artifacts (docs/release.md)
cd ~/hello2 && ./gradlew goktRun                      # HELLO, GOKOTLIN
```

The scaffold applies the gokotlin Gradle plugin ([docs/ide.md](docs/ide.md#your-own-project-the-gradle-plugin-s8-06-adr-0026)); releasing: [docs/release.md](docs/release.md). Reference: [`gokt build` / `gokt run`](docs/dialect.md#gokt-build--gokt-run-s8-01). Ready-made projects: `tests/cli/hello`, `tests/cli/multi_package`.

## Calling a Go library

Go packages are imported as `import go.<import path>`; `gokt` binds the package (`gokt-bind`), writes Kotlin stubs and generates the calls. Go `error` results become exceptions, multiple results become tuples.

```kotlin
import go.strings.*

fun main() {
    println(toUpper("hello gokt"))   // strings.ToUpper
    println(repeat("ab", 3))         // strings.Repeat
}
```

A Go module from `go.mod` works the same way (`import go.github.com.google.uuid.*`, see `tests/e2e/third_party`). A Kotlin class can implement a Go interface (`tests/e2e/io_writer`). Details: [Using Go libraries](docs/dialect.md#stage-s5--using-go-libraries). Bindings need the Go modules to be reachable (module cache or network); `GOPROXY=off` stays offline.

## Tests

```bash
mise exec -- ./gradlew build           # compile + JVM unit tests
mise exec -- ./gradlew goldenTest      # golden + debug cases; -Pcase=<name> for one, -PupdateGolden to rewrite .go
mise exec -- ./gradlew e2eTest         # tests/e2e apps via gokt build + go test
mise exec -- ./gradlew check           # build + goldenTest
mise exec -- ./gradlew :stdlib:checkStdlib :cli:test
(cd rt && gofmt -l . && go vet ./... && go test -race ./...)
(cd bind && go vet ./... && go test ./...)
```

Debug tests need Delve (`go install github.com/go-delve/delve/cmd/dlv@latest`); without it they are skipped with a message.

## Documentation

| Doc | Content |
|---|---|
| [docs/dialect.md](docs/dialect.md) | what the dialect supports, with the Go it produces |
| [docs/debugging.md](docs/debugging.md) | `//line` mapping, Delve, `gokt debug` |
| [docs/ide.md](docs/ide.md) | IntelliJ setup for `.kt` files that use Go packages |
| [docs/dev-setup.md](docs/dev-setup.md) | toolchain and commands |
| [docs/open-questions.md](docs/open-questions.md) | findings with a disposition each |
| [docs/adr/](docs/adr) | design decisions |
| [tickets/README.md](tickets/README.md) | ticket index, post-POC work |
| [gokotlin-implementation-plan.md](gokotlin-implementation-plan.md) | master plan, dialect rules D1-D22 |

## Release

Publishing (Maven Central, Gradle Plugin Portal, `rt`/`bind` module tags, `gokt` binaries) is v0.2 work (S8-10) and will get its own `docs/release.md`. The POC release is a git tag only.

Tag the 0.1.0 POC after every check is green on a clean tree:

```bash
mise exec -- ./gradlew check :stdlib:checkStdlib :cli:test e2eTest
(cd rt && gofmt -l . && go vet ./... && go test -race ./...)
(cd bind && go vet ./... && go test ./...)
git status --short                       # must print nothing
git tag -a v0.1.0-poc -m "gokotlin 0.1.0 POC"
git push origin v0.1.0-poc               # when a remote exists
```

R-01 prepared these steps; the tag itself is created by the maintainer.

## License

gokotlin is licensed under the [Apache License 2.0](LICENSE), the same license as Kotlin. This covers the compiler, the CLI, the Gradle and IntelliJ plugins, the stdlib, `rt`, `bind` and the native `gokt` launcher; the Go modules `rt/`, `bind/` and `gokt/` each carry a copy of `LICENSE`.

The Go code that gokotlin generates from your Kotlin sources is yours: it is not covered by gokotlin's license. A binary built from it links the `rt` module and so includes Apache-2.0 code; there is no `NOTICE` file, so the only obligation is to ship the license text, which Go license tools collect from the module.
