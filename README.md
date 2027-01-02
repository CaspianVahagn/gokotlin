# gokt

gokt is a compiler and Gradle plugin that turns Kotlin® source code into readable Go and native binaries. It supports a large part of Kotlin, with some documented differences to fit Go.

Documentation: [caspianvahagn.github.io/gokotlin](https://caspianvahagn.github.io/gokotlin/)

## It is regular Kotlin

gokt is not a new language. It is Kotlin with a different compile target, as Kotlin/JVM and Kotlin/Native are.

- **No new keywords, no new syntax.** Sources are normal `.kt` files.
- **The Kotlin compiler itself** parses and type-checks them. gokt embeds the unmodified Kotlin 2.5 compiler and takes over after that, to write Go.
- **No special highlighting.** Every editor that knows Kotlin shows gokt code correctly.

What belongs to Go is a library: a DSL made of normal Kotlin features, such as lambdas with receiver, extension functions and annotations. This `select` is a function call, and it becomes a Go `select`:

```kotlin
import gokotlin.concurrent.*

fun nextItem(orders: Chan<Order>): String = select {
    onReceive(orders) { it.item }
    onAfter(1.seconds) { "no order" }
}
```

```go
func NextItem(orders chan *Order) string {
	select {
	case it := <-orders:
		return it.Item
	case <-time.After(time.Second * 1):
		return "no order"
	}
}
```

| In the code | What it is in Kotlin |
|---|---|
| `import go.net.http.*` | a normal import; gokt writes Kotlin declarations for the Go package |
| `go { }`, `defer { }` | functions with a lambda |
| `select { }`, `group { }` | functions that take a lambda with receiver |
| `Chan<T>` | a generic class |
| `@GoTag.Json` | an annotation |

What differs from Kotlin on the JVM is how some things behave, above all data types: `Int` has 64 bits, and a `String` is UTF-8. See [gokt at a glance](#gokt-at-a-glance).

## Why Go?

Kotlin has long been more than a JVM language. Kotlin/Native compiles it to native binaries and works with the Objective-C and Swift ecosystem on Apple platforms. If that works for Swift, why not for Go?

The two languages fit well together, most of all in concurrency. Kotlin has coroutines and Go has goroutines: both are light enough to start by the thousands, both communicate through channels, and both wait on several channels with `select`. In gokt they meet directly: `launch` starts a goroutine, and a `Channel` is a Go channel.

Beyond that, each side brings what the other lacks. Go contributes fast builds, a single static binary, simple cross-compilation and a large ecosystem for servers and command line tools. Kotlin contributes null safety, data classes, sealed types and a concise collection API.

## What you get

- **Go at run time.** A static binary with no JVM: the example below builds to 2.9 MB (1.9 MB stripped) and runs in a few milliseconds. Goroutines, the Go garbage collector, cross-compilation and `go test` work as usual.
- **Fast builds.** The compiler only runs when a Kotlin source changed, and the Gradle plugin keeps it warm between builds. Go compiles the rest.
- **The Go ecosystem.** Any Go package can be imported (`import go.strings.toUpper`, `import go.github.com.google.uuid.newString`). Go `error` results become exceptions and multiple results become tuples. A Kotlin library can also be exported as a plain Go module for Go users.
- **The Kotlin you know.** Data classes, null safety, extension functions, lambdas, `when`, collection operations and string templates.
- **Kotlin tooling.** Projects are Gradle projects, so IntelliJ IDEA highlights, completes and navigates the Kotlin code, including the Go packages it uses. `//line` directives make panics and the Delve debugger point at the `.kt` lines.

```mermaid
flowchart LR
  kt[".kt sources"] --> c["gokt compiler"]
  pkgs["Go packages you import"] --> c
  c --> gen["gen/*.go"]
  gen --> bin["go build: native binary"]
```

## Install

Needs Go 1.26 or newer on `PATH`. A JDK 25 is only needed at build time; `gokt` downloads one if none is found.

```bash
# Linux and macOS: the release binary, checksum-verified, into ~/.local/bin
curl -fsSL https://raw.githubusercontent.com/CaspianVahagn/gokotlin/master/install.sh | sh

# or with Go
go install github.com/CaspianVahagn/gokotlin/gokt@latest
```

- A specific version: `curl -fsSL .../install.sh | sh -s -- v0.4.0-alpha`
- Another directory: `GOKT_INSTALL_DIR=/usr/local/bin`
- Windows: download `gokt-<version>-windows-amd64.exe` from the [releases](https://github.com/CaspianVahagn/gokotlin/releases), or use `go install`.
- `gokt doctor` shows what was found (Go, JDK, compiler, Delve).

## Usage

```bash
gokt init demo
cd demo
gokt run          # HELLO, GOKT
```

The first build downloads JDK 25 (when none is installed), the compiler and `gokt-bind` into `~/.gokt`; later builds start straight away.

A project is a Go module with the Kotlin sources in `src/main/kotlin`:

```
demo/
  go.mod                  Go module, requires the gokt runtime rt
  gokt.yaml               project settings
  build.gradle.kts        Gradle and IntelliJ support (optional for gokt)
  src/main/kotlin/Main.kt
  gen/                    generated Go (do not edit, do not commit)
```

With a JDK 25 installed, the same project also builds with Gradle: `./gradlew goktRun`. IntelliJ setup: [docs/ide.md](docs/ide.md).

## Example

`src/main/kotlin/Main.kt`:

```kotlin
import go.strings.toUpper

data class User(val name: String, val langs: List<String>)

fun greet(u: User): String =
    "Hello, ${u.name}! You write ${u.langs.joinToString(" and ")}."

fun main() {
    val users = listOf(User("Ada", listOf("Kotlin", "Go")), User("Rob", listOf("Go")))
    users.filter { "Kotlin" in it.langs }
        .forEach { println(toUpper(greet(it))) }
}
```

`gokt run` prints `HELLO, ADA! YOU WRITE KOTLIN AND GO.` The generated `gen/cmd/demo/Main.go`, shortened:

```go
type User struct {
	Name  string
	Langs []string
}

func NewUser(name string, langs []string) *User {
	return &User{Name: name, Langs: langs}
}

// String, Equals, HashCode and Copy of the data class are generated as well

func main() {
	defer rt.Uncaught()
	users := []*User{NewUser("Ada", []string{"Kotlin", "Go"}), NewUser("Rob", []string{"Go"})}
	var _t1 []*User
	{
		result := []*User{}
		for _, it := range users {
			if slices.Contains(it.Langs, "Kotlin") {
				result = append(result, it)
			}
		}
		_t1 = result
	}
	for _, it := range _t1 {
		fmt.Println(strings.ToUpper(Greet(it)))
	}
}
```

Collection operations are inlined into loops, and Go packages are called directly.

## Showcase

[gokotlin-showcase](https://github.com/CaspianVahagn/gokotlin-showcase) has nine programs written in gokt, together with the Go that comes out of them. Five are ports of Go programs and are compared with the original, also with the same acceptance data:

| Port | Original | Kotlin lines, of the original | Speed, of the original |
|---|---|---:|---:|
| [goktmark](https://github.com/CaspianVahagn/gokotlin-showcase/tree/main/goktmark), Markdown | [goldmark](https://github.com/yuin/goldmark) | 78 % | 0.80 to 0.91 |
| [gokt-1brc](https://github.com/CaspianVahagn/gokotlin-showcase/tree/main/gokt-1brc), One Billion Row Challenge | [go-1brc](https://github.com/benhoyt/go-1brc) | 70 % | 0.59 to 1.26 |
| [gokt-realworld](https://github.com/CaspianVahagn/gokotlin-showcase/tree/main/gokt-realworld), JSON web service | [realworld.go](https://github.com/raeperd/realworld.go) | 52 % | 0.88 to 1.36 |
| [gokt-mqqt](https://github.com/CaspianVahagn/gokotlin-showcase/tree/main/gokt-mqqt), MQTT broker | [mochi-mqtt](https://github.com/mochi-mqtt/server) | about 49 % | 0.53 to 1.66 |
| [nats-gokt](https://github.com/CaspianVahagn/gokotlin-showcase/tree/main/nats-gokt), NATS server, core protocol | [nats-server](https://github.com/nats-io/nats-server) | about 45 % for the shared features | 0.78 to 2.55 |

Speed 1.0 is as fast as the original; the ranges cover all measured workloads, with typical machine noise. mochi-mqtt and nats-server do more than the ports, which explains a part of the differences. The others have no original: [eva-absolute-monitor](https://github.com/CaspianVahagn/gokotlin-showcase/tree/main/eva-absolute-monitor) (system monitor and disk explorer), [gokt-physics](https://github.com/CaspianVahagn/gokotlin-showcase/tree/main/gokt-physics) (2D physics engine and a game), [3d-transform](https://github.com/CaspianVahagn/gokotlin-showcase/tree/main/3d-transform) and [ray-trace](https://github.com/CaspianVahagn/gokotlin-showcase/tree/main/ray-trace).

Known tradeoffs: a class is a pointer in Go, so values in maps and lists can cost an allocation each; a list in a field is one more pointer step; hand-tuned loops stay faster by hand; the generated Go is usually a little longer than hand-written Go. All numbers are in the [README of the showcase](https://github.com/CaspianVahagn/gokotlin-showcase#readme).

## gokt at a glance

The language is Kotlin; where Kotlin and Go behave differently, Go wins. The most visible rules:

| Kotlin | Go | Note |
|---|---|---|
| `Int`, `Long` | `int`, `int64` | `Int` is 64-bit |
| `String` | `string` | UTF-8; `length` is the byte length |
| `List<T>`, `MutableList<T>` | `[]T`, `*[]T` | |
| `Map<K, V>` | `map[K]V` | iteration order is not insertion order |
| `class` | `struct` used as `*T` | data classes get `Equals`, `HashCode`, `String`, `Copy` |
| `T?` | pointer or interface, `nil` | |
| exceptions | `panic` / `recover` | Go `error` results throw, `try` catches them |
| `suspend`, `launch`, `async`, `Channel` | goroutines, Go channels | cancellation through `context.Context` |
| `public` / `internal`, `private` | exported (capitalised) / unexported | |
| `import go.<path>.<name>` | a Go package | `import go.net.http.*` |

Not supported: reflection beyond `::class.simpleName` and `is`, `java.*` and JVM-only APIs, `kotlinx.*` libraries.

Full reference with the Go each construct produces: [docs/dialect.md](docs/dialect.md).

## Commands

| Command | Does |
|---|---|
| `gokt init [dir]` | create a project: `go.mod`, Gradle build, hello world |
| `gokt build` | compile `src/main/kotlin` to Go below `gen/`; skipped when nothing changed |
| `gokt run [-- args]` | build, then run |
| `gokt test` | build with `src/test/kotlin` (`kotlin.test`), then `go test ./...` |
| `gokt debug` | build with absolute `//line` paths and start Delve ([docs/debugging.md](docs/debugging.md)) |
| `gokt bind` | write the Kotlin stubs of the imported Go packages (what the IDE reads) |
| `gokt export --out <dir>` | write a Kotlin library as a Go module that Go users `go get` without a JDK |
| `gokt api-dump`, `gokt api-check` | record and check the exported Go API in `api.txt` |
| `gokt clean` | remove `gen/` and `build/gokt` |
| `gokt doctor` | check Go, JDK, compiler cache, Delve and network |

`gokt <command> --help` lists the options. Gradle tasks: `goktBuild`, `goktRun`, `goktTest`, `goktDebug`, `goktSync`, `goktStubs`, `goktExport`.

## Status

Alpha: the language, the Go interop, coroutines, export to Go, the Gradle plugin and the IntelliJ support work, and are covered by tests. Breaking changes can come with any alpha release. The [roadmap](ROADMAP.md) says what comes next and what beta will mean. Known limits are listed in [docs/dialect.md](docs/dialect.md). Bugs and ideas: [GitHub issues](https://github.com/CaspianVahagn/gokotlin/issues).

## About the project

gokt is an independent open source project, developed without funding or commercial interest, and it is meant to be used. It covers the whole way from source to binary: the compiler, a command line tool, Gradle and IntelliJ plugins, and debugging with Delve. Design decisions are written down with their reasons, every release is compared with Kotlin on the JVM, and [nine larger programs](https://github.com/CaspianVahagn/gokotlin-showcase) are built and tested with it.

It is also a study in agentic development: how far one developer can take a toolchain of this size together with coding agents.

gokt is not affiliated with or endorsed by the Kotlin Foundation or JetBrains.

## Documentation

| Doc | Content |
|---|---|
| [docs/dialect.md](docs/dialect.md) | the language reference, with the generated Go |
| [ROADMAP.md](ROADMAP.md) | the next releases, the beta and when it ends |
| [docs/ide.md](docs/ide.md) | IntelliJ IDEA and the Gradle plugin |
| [docs/debugging.md](docs/debugging.md) | `//line` mapping, Delve, `gokt debug` |
| [docs/dev-setup.md](docs/dev-setup.md) | working on gokt itself: build from source, tests, project documents |

## License

[Apache License 2.0](LICENSE), the same license as Kotlin. The Go code that gokt generates from your sources is yours and not covered by it. A binary built from it links the `rt` runtime module, so ship the license text with it (Go license tools pick it up from the module).
