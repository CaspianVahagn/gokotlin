# 0033 · A native `gokt` launcher written in gokotlin

## Status

Accepted (owner 2026-12-03: every recommendation below; scheduled after P-03)

## Date

2026-12-03

## Context

`gokt` today is a JVM application (`cli/`, `gokotlin.cli.MainKt`, `applicationName = "gokt"`). A user needs JDK 25 and Go 1.27 on `PATH`, plus either the GitHub Release zip or a checkout (docs/release.md). The Gradle plugin calls the same main class through `javaexec` (`gradle-plugin/.../Tasks.kt`, ADR-0026).

The compiler can never run as Go: it is the embedded Kotlin compiler (FIR, Fir2Ir, `kotlin-compiler-embeddable`, about 60 MB of JVM classes; ADR-0001). A GraalVM native image of it is not practical: it relies on reflection, service loading and the IntelliJ core environment (Q27).

The commands that do not compile anything (`init`, `clean`, `--version`, a toolchain check) need no JVM. They could be a Go binary written in gokotlin itself. That binary would be:

- easy to install: Go is the one prerequisite a gokotlin user already has;
- able to provision the JVM side (JDK 25, the compiler jars of the project's version) the way the Gradle wrapper or rustup do;
- a dogfooding proof: a real program on `os`, `os/exec`, `net/http`, `archive/zip`, `crypto/sha256` and `path/filepath`, not a demo.

## Proposal

```mermaid
flowchart LR
  user --> gokt["gokt (Go binary, written in gokotlin)"]
  gokt -->|init, doctor, clean, version, setup| local["files, go, network"]
  gokt -->|download, verify, cache| home["~/.gokt: JDK 25, compiler jars per version"]
  gokt -->|build, run, bind, debug| jvm["java -cp ... gokotlin.cli.MainKt (today's CLI, unchanged)"]
  plugin["Gradle plugin"] -->|javaexec, as today| jvm
  gokt -->|JAVA_HOME for| gradlew["./gradlew (IDE model, goktRun)"]
```

- **Front end (Go):** owns the command table of P-03. It runs `init`, `doctor`, `clean`, `--version` and `setup` itself. It delegates `build`, `run`, `bind` / `stubs` and `debug` to the JVM CLI with the same arguments and exit code.
- **Back end (JVM):** today's `cli/` main class, unchanged and still the plugin's entry point. The front end resolves it as Maven artifacts (`com.github.CaspianVahagn.gokotlin:cli:<v>` and its runtime classpath from the POMs) from JitPack, or from a local `--maven-local` / checkout install for development.
- **Bootstrapping:** the front end is compiled by the JVM compiler at release time, like any gokotlin program. At runtime nothing compiles the front end, so there is no cycle. A broken front end never blocks the compiler: `java -cp … gokotlin.cli.MainKt` and the Gradle plugin keep working.
- **Version selection:** inside a project, use the gokotlin version the project pins (decision 2). Outside one, use the front end's own version. Lockstep (T24) holds: front end `vX.Y.Z` and back end `vX.Y.Z` are one release.

## Decisions (owner 2026-12-03)

The **Recommendation** column is the decision for #1 to #6. For #2, P-03 decision 1 chose `gokt.yaml` for settings; the gokotlin version stays the plugin version in `build.gradle.kts` (a), so it is not written twice.

| # | Question | Options | Recommendation + reason |
|---|---|---|---|
| 1 | Installation | (a) `go install github.com/CaspianVahagn/gokotlin/gokt@vX.Y.Z`: a new subdirectory module `gokt/` with the **generated Go committed** and tag `gokt/vX.Y.Z`; (b) prebuilt binaries per OS and architecture on the GitHub Release only; (c) both | (c): `go install` is the "anyone can install it" path and the Go proxy already serves `rt` and `bind`; release binaries serve users without a Go toolchain set up for installs. (a) is a deliberate exception to "never commit generated code" (CLAUDE.md), limited to this one module and guarded by a gate check that regenerating gives byte-identical files (DoD 6) |
| 2 | Where the project's gokotlin version is read from | (a) the plugin version in `build.gradle.kts` (text match on `id("io.github.caspianvahagn.gokotlin") version "…"`); (b) the config home of P-03 decision 1; (c) a small `.gokt-version` file written by `gokt init` | (b) if P-03 picks a file, else (a) with (c) as override; tied to P-03 decision 1 |
| 3 | JDK 25 | (a) require it on `PATH` / `JAVA_HOME`; (b) use a found JDK 25, else download Temurin 25 (Adoptium API, checksum verified) into `~/.gokt/jdk`; (c) always use its own download | (b) with `--no-download` (CI, offline) and `GOKT_JAVA_HOME` as override |
| 4 | How `build` reaches the compiler | (a) directly `java -cp <cached jars> gokotlin.cli.MainKt`; (b) always through `./gradlew` | (a): fast, no Gradle start. Gradle stays the IDE model and the `goktRun` path (ADR-0026). The warm compiler of ADR-0032 / P-49 would later sit behind the front end |
| 5 | Name clash: the JVM distribution's script is also called `gokt` | (a) rename the JVM start script to `gokt-jvm` (the main class stays); (b) keep both named `gokt`, the GitHub Release ships only the native one | (a): one name, one meaning; the Gradle plugin and the IntelliJ plugin call the main class, not the script |
| 6 | Where the front-end sources live | (a) `launcher/` as a gokotlin project in the repository (its own `build.gradle.kts` using the plugin by included build), generated output in `gokt/`; (b) a separate repository | (a): lockstep and one gate |

## Consequences

- A new Go module `gokt/` and tag `gokt/vX.Y.Z` in the release order (docs/release.md), after `rt/` and `bind/` and before `vX.Y.Z`, because the front end requires `rt` at the same version.
- The gate gains: build the front end, check that the committed `gokt/` is up to date, and run an e2e test of the front end (`gokt init` + `gokt build` against `--maven-local`, the same mechanism as `scripts/release-dry-run.sh`).
- `gokt init` no longer needs a JVM. `build`, `run`, `bind` and `debug` still need one, but the user no longer installs it.
- Gaps in the dialect found while writing the front end become their own tickets. The front end does not wait for them: it uses a Go library through the bindings where Kotlin cannot yet express something.

## Alternatives rejected

- **GraalVM native image of the whole CLI:** the Kotlin compiler does not support it (reflection, `ServiceLoader`, IntelliJ core); a huge binary and a fragile build per Kotlin upgrade.
- **Front end in hand-written Go:** works, but loses the dogfooding and puts a second language into the user-facing tool; gokotlin compiles to readable Go anyway.
- **Shell script wrapper (like `gradlew`):** no Windows story, no checksum verification without extra tools, no dogfooding.

## Amendment 2026-12-04 (P-51, implemented)

Decisions 1 to 6 are implemented as accepted. What the implementation settled, and the one place where it chose another option than the text above suggests:

**The compiler jars come from a classpath manifest, not from POMs.** The Context said "resolve `cli` and its runtime classpath from the JitPack POMs". The ticket left the choice to the research step; it is a manifest:

| Option | Why not / why |
|---|---|
| A small Maven resolver (POMs, scopes, parents, properties, BOMs) | `kotlin-compiler-embeddable` and its dependencies come from Maven Central with parent POMs and `dependencyManagement`; a resolver that is right for them is a project of its own, and it must agree with what Gradle resolved for `installDist` (the compiler is tested with that classpath only). The repositories give a sha1 per file, not sha256 |
| A fat jar of `cli` | 60 MB of Kotlin compiler would be published again under our coordinates, shaded and not the classpath that is tested |
| **A manifest `cli-<v>-classpath.txt`, published next to the cli jar** | one text file generated by `:cli:classpathManifest` from the resolved `runtimeClasspath` (the same files as `lib/` of `installDist`, in the same order): `<repo> <group> <artifact> <version> <sha256>`, `repo` being `jitpack` or `central`. The launcher fetches the one file, then each jar from its repository, checks the sha256 before the jar is placed, and caches the set in `~/.gokt/jars/<version>` |

The cost is one more publication artifact (classifier `classpath`, type `txt`) in the root build's publishing block (`build.gradle.kts`, `:cli` only) and a trust anchor: whoever serves the manifest (JitPack, or `GOKT_MAVEN_URL`) chooses the hashes, as whoever serves the jars chooses the jars. The launcher does not look at the `.sha1` files of the repositories (Q351). The scripts `scripts/launcher-mirror.go` and `scripts/check-launcher.sh` build and serve a mirror of exactly these files, so the gate and the dry run download nothing from the network.

**Other details fixed by the implementation**

- `--no-download` is the one option of the launcher itself and comes *before* the command (`gokt --no-download build`), so that every command's arguments reach the JVM CLI unchanged; `GOKT_NO_DOWNLOAD=1` is the same. The JDK checksum is the `.sha256.txt` that Temurin publishes next to the release asset; the Adoptium API URL is followed one hop (its `Location` is the GitHub asset). `GOKT_JDK_URL` names another archive (its checksum is `<url>.sha256.txt`).
- The JVM start script is `gokt-jvm` and the install directory and zip keep the name `gokt` (`distributionBaseName`), so the Gradle plugin's `goktHome`, the release asset name and the IntelliJ plugin's lookup (`cli/build/install/gokt/bin/gokt-jvm`) change in one word. `gokotlin.cli.MainKt` is unchanged; the Gradle plugin's javaexec and the warm worker do not call the script.
- `gokt-bind`: the JVM script bakes `-Dgokt.bindDir=<checkout>/bind`; the launcher starts the JVM with `-cp`, so it sets `GOKT_BIND` to a `bind` binary installed by `go install …/bind@<version>` into `~/.gokt/bind/<version>/bin` (the route of the Gradle plugin), or `GOKT_BIND_DIR` to the checkout's `bind/` when `GOKT_JVM_HOME` is an `installDist` of a checkout. A caller's `GOKT_BIND` / `GOKT_BIND_DIR` always wins.
- The gate (`./gradlew launcherCheck`, part of `check`) compares the launcher with the JVM CLI (init: the same files, text and file modes; build, run, bind, clean: the same `gen/`, output and exit codes), tests signal forwarding with a fake JDK, and tests the download path (no JDK on the machine, checksum failures, a second run that downloads nothing) against a local mirror.
- The generated Go is committed once, in `gokt/` (with `launcher/src/main/kotlin/Build.kt` and the resources `launcher/src/main/resources/init/`, which `scripts/launcher-gen.go` writes; the embedded files are in `gokt/init/`, ADR-0041); `gokt/go.mod` requires `rt` at the release version, and `go.work` lists `./gokt` so a checkout resolves it locally (Q357).
- The launcher is the first real program of the dialect (Go packages `os`, `os/exec`, `os/signal`, `net/http`, `archive/tar`, `archive/zip`, `compress/gzip`, `crypto/sha256`, `encoding/base64`, `encoding/hex`, `regexp`, `path/filepath`, `runtime`; `kotlin.test`; `kotlinx.coroutines` for the parallel jar downloads). The gaps it found are P-60 to P-68.

## Amendment (P-85, 2026-12-05)

- The manifest is published as `cli-<v>-classpath.jar` with the single entry `classpath.txt` (same format). JitPack serves jars, POMs and `.module` files only: the `.txt` of v0.2.0-alpha.3 was built and published to its mavenLocal but not served, so every native `gokt build` failed with HTTP 404. The launcher downloads the jar and unpacks it with `extractZip`; `launcher-mirror` and the release dry run use the same jar, and `scripts/jitpack-prewarm.sh` fails when JitPack does not serve it.
- The JVM start script no longer bakes `-Dgokt.bindDir=<checkout>/bind` (the release zip carried the build machine's path and failed to bind elsewhere). When the caller sets neither `GOKT_BIND` nor `GOKT_BIND_DIR`, `gokt-jvm` uses the checkout's `bind/` if it runs from `<checkout>/cli/build/install/gokt`, else `go install …/bind@<version>` into `$GOKT_HOME/bind/<version>/bin`, the directory the launcher uses (`BindSetup`).

## Amendment (P-251, 2026-12-12): the launcher owns the no-op decision

- `gokt build` with no changed input is decided by the native `gokt`, without a JVM. It computes the build digest of `cli/.../BuildDigest.kt` (P-04, `FORMAT` 5) with the same definition (`launcher/src/main/kotlin/NoopBuild.kt`, the `gokt.yaml` reader `GoktYaml.kt` is a port of `ProjectConfig`), compares it and the digest of `gen/` with `build/gokt/last-build`, and on a match prints the JVM's lines (`gokt: project <root>` when the project is not the working directory or with `--verbose`, the go.work warning of P-239, `gokt: gen/ is up to date ...`) and exits 0. A no-op build takes about 8 ms on a hello project and 17 ms on genki, against 0.2 to 0.3 s for the JVM.
- The JVM still writes the record after every successful build; the toolchain part is computed from the jars the launcher would start the JVM with (`GOKT_JVM_HOME/lib`, else `~/.gokt/jars/<version>/classpath.txt`) and the gokt and Kotlin versions of this launcher, so jars of another version never match.
- Any doubt hands the build to the JVM as before: `--no-cache`, `--debug` (it compiles a debug binary after the build), an option or value the launcher does not know, no record, a record of another format, an unreadable file, a `module:` dependency (its version is resolved with `go mod download`), compiler jars that are not downloaded yet, `go env GOVERSION` failing, a file name the two sides might order or spell differently (not UTF-8, code points from U+E000), Windows. A false "up to date" is the outcome that must never happen; a needless JVM start only costs time.
- `gokt run` and `gokt test` keep starting the JVM: after a skipped compile they run `go build` / `go test` with the program target and the test arguments of the JVM CLI, which P-252 moves into the launcher together with the rest of the project resolution. Until then the digest exists twice, held together by `cli/.../NativeDigestTest.kt` (the parts on both sides for the e2e apps, a workspace with a `path:` dependency and a library at the root of a workspace; every input that changes the JVM digest starts the JVM; a no-op build with a failing fake `java` on `PATH`, `JAVA_HOME` and `GOKT_JAVA_HOME`) and by `launcherCheck` (a record the real JVM wrote, from the checkout's jars and from downloaded ones, is decided without a JVM).
## Amendment (P-250, 2026-12-12): JVM options and the start-up cache of the delegated compiler

- **Options.** A delegated command starts `java <options> -cp <jars> gokotlin.cli.MainKt <argv>`. The options are the ones of a one-shot compiler JVM (`ONE_SHOT_OPTIONS` in `launcher/src/main/kotlin/Aot.kt`, the same list as `CompilerJvm.ONE_SHOT` of the JVM side; `docs/dialect.md` "JVM settings and the start-up cache" has the table of every starter), then the start-up cache, then `GOKT_JVM_OPTS` of the user (split at white space; a `-Xmx` there wins). Before P-250 the JVM got its defaults: a heap limit of a quarter of the RAM and G1.
- **Start-up cache.** A JDK 25 AOT cache (JEP 483/514/515) per JDK and toolchain: `$GOKT_HOME/aot/gokt-<key>.aot`, the key the first 16 hex digits of the SHA-256 of `<java path>\n<class path>` (the Gradle plugin computes the same key for its toolchain, the `gokt-jvm` script a `cksum` of the same text). The launcher passes `-Dgokt.aot.cache=<file>` always and, when the file exists, `-XX:AOTCache=<file> -Xlog:aot*=off,cds*=off -Dgokt.aot.used=true`. The launcher does not judge the file: the JVM does (it checks the JDK build and the size and time of every jar, and runs without a cache it refuses; it never fails on one, checked on JDK 25.0.5 for a missing, truncated, foreign-JDK and changed-jar cache), and the compiler JVM (`gokotlin.cli.AotCache`) creates a missing or refused cache in the background after a compiling command. `GOKT_AOT=off`, or `-Xshare`, `SharedArchiveFile`, `SharedClassListFile`, `DumpLoadedClassList` or an `AOT…` option in `GOKT_JVM_OPTS`, `JAVA_TOOL_OPTIONS` or `JDK_JAVA_OPTIONS` (with which the JVM would not start, or the user chose a cache) turns the cache off.
- **`gokt setup`** creates the cache in the foreground after the JDK, the jars and `gokt-bind` (`gokotlin.cli.AotTrainer`: a training build of a project bundled in the cli jar, no network, about 15 s and 100 MB; its output goes to `<file>.log`), so the first build starts from it. A toolchain from before P-250 has no trainer: setup says that no cache was created and still succeeds. The toolchain download of a first build does not train in the foreground: that build runs without the cache and leaves the training to the background (the second build has it).
- The gate: `launcher/src/test/kotlin/AotTest.kt` (key, options, the switches), `scripts/check-launcher.sh` step 5 (the first build of a fresh `GOKT_HOME` creates the cache, the second starts from it, `gokt: start-up cache used` with `GOKT_VERBOSE=1`; steps 3 and 4 run with `GOKT_AOT=off` so that they create nothing in the real `~/.gokt`), and the release dry run (`gokt setup` creates the cache of the released toolchain, `gokt run` starts from it).


## Amendment (P-252, 2026-12-12): project resolution in the launcher. Status: **accepted (owner 2026-12-12)**

Goal of P-252: everything a build decides before it compiles (layout, `gokt.yaml`, dependencies, `go.mod` sync, Go package targets, test arguments, export packaging) is done once, in the native `gokt`, and the JVM gets a resolved compile request. This is the design that was written before any code. The owner decisions are recorded under "Decided"; the work is split into P-252a..d.

### What the code says today

| Caller of the JVM resolution | How | What it would need after P-252 |
|---|---|---|
| native `gokt build/run/test/debug/export/api-*` | `delegate`: `java -cp … gokotlin.cli.MainKt <argv>` | resolves itself and sends a request |
| Gradle plugin | warm worker (`WorkerProtocol`, argv `build`, `stubs`, `api-dump`, `api-check`, `export`) or `javaexec MainKt` (`run`, `debug`) | a request, and the ticket keeps the plugin on the JVM until P-254 |
| e2e runner | in process: `Gokt.build`, `Gokt.run`, `gokt export` / `api-check` through `Cli.execute` | a request |
| `gokt-jvm` script | docs, the release zip, the IntelliJ plugin's detection of a checkout's `cli/build/install/gokt/bin/gokt-jvm` | a request, or it stops being a user command |
| `cli` tests | about 90 in-process builds (`CliTest`, `DependenciesTest`, `ProgramNameTest`, `DebugTest`, `ExportTest`, ...) | a request |
| `goldenTest` | `bind --sources` (loose sources, no project) and the driver | not affected |

Three findings shape the design:

1. **Go package targets need the parse.** The target of a file (`gen/a/b` or `gen/cmd/<program>`), the Go package name of a library, and the layout checks (several `fun main`, a library with `fun main`, a Kotlin package in two of the project and its libraries, `import go.<library module>`, a file in the default package, two packages in one directory) all depend on each file's package, its `fun main`, and its `go.*` names. Since P-205 these come from the Kotlin parse (`SourceFacts`, cached by content in `SourceFactsCache`), not from the text. The launcher has no Kotlin parser, and the rule "tree, not text" excludes a scanner (`MainDeclaration.kt` is a token scanner the owner accepted for `gokt add` and the Gradle plugin only). So the **target rule and these checks stay in the JVM**. The request carries the rule's inputs (module path, `program:` of `gokt.yaml`, the `gen/` root or the export staging directory). The JVM's response carries the result back: the program target, the Go package name, and the package directories. The launcher keeps them in `build/gokt` next to `last-build`, so that `gokt run` after a skipped compile knows the program target without a JVM.
2. **The Gradle plugin reads `gokt.yaml` at configuration time** (`ProjectConfig`: `source`, the `path:` libraries as IDE source roots, P-189). That is the IDE model and cannot call a binary during configuration without `providers.exec`. It stays a second reader of the file, outside this ticket, as it was before P-251.
3. **Older toolchains have no request entry point.** The launcher uses the toolchain version that the project pins (decision 2 of this ADR). A launcher that only sends requests would make every project pinned to 0.6.x or older fail.

### Options: who resolves for the callers that start on the JVM

```mermaid
flowchart LR
  subgraph A["A (recommended): the native gokt is the only resolver"]
    n1["gokt build"] -->|"resolve, go.mod, request"| j1["JVM: CompileMain(request)"]
    j1 -->|response| n2["gokt: go.mod completion, digest, run / test / export tail"]
    p["plugin, gokt-jvm, e2e runner, cli tests"] -->|"gokt resolve (subprocess, ms)"| r["request file"]
    r --> j2["compile in process / warm worker"] -->|"gokt complete (subprocess)"| t["tail"]
  end
```

| Option | What | For | Against |
|---|---|---|---|
| **A** | Native `gokt` is the only resolver. Hidden commands `gokt resolve <command> [flags]`, which prints the request path or "up to date", and `gokt complete <request>`, which handles the `go.mod` completion, the digest record and the tail of `run` / `test` / `export` / `api-*` / `debug`. The JVM-side front ends (plugin worker and `javaexec`, `gokt-jvm`, e2e runner, cli tests) call them as subprocesses around an in-process compile of the request. Native `gokt build` does the three steps in one process with one JVM start | one implementation of every rule; the plugin's warm worker stays until P-254; `gokt-jvm` keeps working; e2e and cli tests keep compiling in process | **the JVM side needs the native binary.** Plugin: a task `goktNative` like `goktBind` (`go build` from the checkout's `gokt/`, else `go install github.com/CaspianVahagn/gokotlin/gokt@<version>`, available since tag `gokt/vX.Y.Z` is pushed before `vX.Y.Z`). `gokt-jvm`: the `BindSetup` route (checkout: `go build ./gokt`; else `go install` into `~/.gokt/bind/<version>/bin`). Repo tests: one Gradle task builds `build/gokt-native`. The `gokt` module pulls about 20 Go modules (charm), a slower first install than `gokt-bind` |
| B | The JVM keeps a minimal resolver for its standalone callers | no provisioning | two implementations of every rule again; fails "the JVM no longer reads `gokt.yaml` or walks the tree" |
| C | Pull P-254's plugin change forward: Gradle tasks call `gokt build`, which starts a one-shot JVM | one resolver, one call | the same provisioning, and Gradle builds lose the warm worker until `gokt serve` (hello 0.9 s → 3.5 to 6 s, genki 8 s → 13 to 19 s) |
| D | The resolution core as plain Kotlin on a file and process interface, compiled to Go for the launcher and to JVM bytecode for the plugin and CLI | one source | the JVM still walks the tree; the dialect and the JVM stdlib differ; a build setup of its own |

Recommendation: **A.** It is the brief's option (a). With P-254 the plugin's three calls become one `gokt build`.

### Request format (for A; the same for C)

`build/gokt/request.json`, written by the launcher, UTF-8 JSON, every path absolute and every list sorted, so that the same project gives the same bytes:

```json
{ "format": 1, "gokt": "0.7.0",
  "command": "compile",                      // "stubs" until P-253 moves binding
  "root": "...", "module": "example.com/app", "work": ".../build/gokt", "gen": ".../gen",
  "program": null,                           // `program:` of gokt.yaml
  "targets": "gen",                          // or {"export": ".../build/gokt/export"} (gokt export, P-44)
  "sources": [...], "tests": [...], "uncompiledTests": [...],
  "resources": ".../src/main/resources",
  "libraries": [{"name": "path: ../lib", "module": "...", "version": null, "dir": "...", "sourceDir": "...", "sources": [...], "resources": "..."}],
  "bind": {"transitive": true, "extra": [...], "nonNull": [...], "tags": [...], "cache": "...", "dir": "...gokt-bind or bind/ sources"},
  "linePaths": "relative", "exportCheck": false,
  "response": ".../build/gokt/response.json" }
```

The environment travels as it does today: the process environment for a one-shot JVM, the request environment of `WorkerProtocol` for the warm worker. The response is `{"format":1,"exit":0,"program":"gen/cmd/app"|null,"goPackage":"main","packages":[{"kotlin":"a.b","importPath":"…","dir":"…"}]}`, and the diagnostics go to stderr as they do today. The JVM entry point is `gokotlin.cli.CompileMain <request.json>`, plus a `WorkerProtocol` request with args `["compile-request", "<path>"]`, which needs no new framing and no new `VERSION`. It reads nothing but the request and the files the request lists.

Version skew, each case one line on stderr and exit 2:
- request `format` unknown to the JVM: `gokt: this toolchain (gokotlin X) reads compile requests of format N; the request is format M, written by gokt Y: use gokt X`;
- old launcher, new toolchain (argv `build` reaches `MainKt` without a resolver): `gokt: gokotlin X compiles requests of the native gokt; run gokt X (go install github.com/CaspianVahagn/gokotlin/gokt@X)`. Under A, `gokt-jvm` resolves through its own native binary instead;
- new launcher, old toolchain (no `CompileMain` in the jars). See decision 3.

### What moves and what stays (for A)

| Moves to `launcher/` (one implementation) | Stays in the JVM |
|---|---|
| `findRoot`, module line, source and test lists, `uncompiledTestFiles`; `Dependencies.resolve` (path and `module:`, MVS, `go mod download -json`), `loadPath` / `loadModule` checks; `syncGoMod`, `completeSums`, `completeGoMod`, `writeSourceRoots`; `resolveTags` / `resolveBindTransitive`, `bindCacheDir`, `goWorkHint`, `GoVersionCheck`; `BuildDigest` compute / store / forget (the launcher's `NoopBuild.kt` becomes the only digest, and `NativeDigestTest` is replaced by launcher tests); `fetchModules`, `run`, `test` with `GoTestArgs`; `Export` packaging (staging, `go.mod`, `api.txt` through `gokt-api`, `--check`); `ApiDump` orchestration; `Debugger` (`go build -N -l`, headless Delve) | `CompileMain`: source facts (parse), the target rule and the layout checks of finding 1, `blankImportProblems` and binding (`GoBindings`, stubs) until P-253, `Driver.compile`, pruning of `gen/`; `WorkerMain`; `gokt bind --sources` for the goldens |

### Decided (owner 2026-12-12)

1. **Option A.** The native `gokt` is the only resolver. The Gradle plugin provisions the native binary (a `goktNative` task: `go build` from a checkout's `gokt/`, else `go install github.com/CaspianVahagn/gokotlin/gokt@<version>`), `gokt-jvm` gets it by the `BindSetup` route, the repo tests build it once. The plugin keeps its warm worker until P-254.
2. **`gokt-jvm` stays a user command**; it resolves through its native `gokt`.
3. **Old toolchains get argv as today**: a toolchain older than request format 1 receives the old argv and resolves with its own released code; only a request-format mismatch fails, with one line naming both versions.
4. **Split into four tickets**: P-252a (request format, `CompileMain`, native build/run/test with the response and the digest), P-252b (export, api-*, debug in the launcher), P-252c (Gradle plugin, `gokt-jvm`, e2e runner and cli tests on requests), P-252d (the JVM's `init` / `add` / `move-root` / `clean` forward to the native `gokt` or are removed).
5. **Go package targets stay in the JVM** (finding of the design): the target of each file, the Go package name and the layout checks need the Kotlin parse (`SourceFacts`, P-205); the JVM returns them in the response and the launcher stores them.

<details><summary>The questions as asked</summary>

### To decide (owner)

1. **Do the Gradle plugin and `gokt-jvm` provision the native `gokt` binary now?** This is option A (`go install …/gokt@<version>`, or `go build` from a checkout, the way `gokt-bind` and `gokt-api` are provisioned today). The alternatives are C (the plugin calls `gokt` now and loses the warm worker until P-254) or B (rejected by the acceptance criteria).
2. **Does `gokt-jvm` stay a user command** (it resolves through its native binary), **or does it become internal** (requests only, with docs and the IntelliJ detection pointing at the native `gokt`)? Recommendation: it stays, so that the release zip, the IDE settings and the docs keep working.
3. **Old toolchain, new launcher.** The acceptance criterion asks for one clear failing line. Read literally, that breaks every project pinned to 0.6.x or older as soon as the user updates `gokt`. Recommendation: send argv as today to toolchains that predate request format 1; those jars resolve with their own released code, not a second copy of ours. Fail with one line only on a format mismatch.
4. **Scope.** `debug`, `api-dump` and `api-check` orchestrate too: they call `Gokt.build`. `gokt-jvm init/add/move-root/clean` read or write `gokt.yaml` and walk the tree, as copies of the launcher's commands, and `launcherCheck` compares the launcher's `init` with the JVM's. Read literally, "the JVM no longer reads `gokt.yaml`" covers all of them. Recommendation: split P-252 into (a) request format, `CompileMain` and the native `build` / `run` / `test` with the response and digest; (b) `export`, `api-*` and `debug` in the launcher; (c) the plugin, `gokt-jvm`, the e2e runner and the migration of the cli tests to requests; (d) the JVM's `init` / `add` / `move-root` / `clean` forward to the native `gokt`, or are removed. The research note puts the whole of step 2 at 2 to 4 weeks.

</details>

## Amendment (P-252d, 2026-12-12): `gokt-jvm init`, `add`, `clean` run the native `gokt`

Decided item 4 of the P-252 amendment, the part (d). Each command was forwarded, none removed: `gokt-jvm` stays a user command (decided item 2), and a command that only prints "use `gokt`" would break the documented `gokt-jvm init --local-rt` of a checkout for no gain.

| Command | Decision | Why |
|---|---|---|
| `init` (also `--workspace`) | forward | the launcher's port wrote the same files and lines (the gate compared them); one copy of the scaffold and its templates |
| `add` (also `--move-root`, P-174, which is an option of `add`, no command of its own) | forward | the same; the JVM copy read the parse to find `fun main`, the native one the token rule of `MainDeclaration` (the corpus `tests/main-detection` shows they agree on every file that compiles) |
| `clean` | forward | a port of the JVM's with the same lines; one less reader of the project layout in the JVM |

- `gokotlin.cli.NativeGokt` starts the native binary with the arguments (without `--verbose`, which is `GOKT_VERBOSE=1` in the environment as for every command), the working directory and the environment; stdout and stderr are the process' own when `gokt-jvm` runs on its own streams, else copied to the caller's (tests, the e2e runner); the exit code is the command's. `--help` of the three commands stays in the JVM (the same text, `LauncherTableTest`).
- The binary is the first of: `GOKT_NATIVE`; a `gokt-jvm` of `<checkout>/cli/build/install/gokt` builds the checkout's `gokt/` with `go build` into `<checkout>/build/gokt-native` (decided item 1's route for a checkout; the Gradle task `nativeGokt` builds the same file for the cli tests); `$GOKT_HOME/bind/<version>/bin/gokt`, where the Go tools of this release are installed and where decided item 1 has `gokt-jvm` install the native `gokt` (P-252c); `gokt` on `PATH`. None: one line naming `go install github.com/CaspianVahagn/gokotlin/gokt@<version>`, exit 1. The native process gets `GOKT_JVM_FORWARDED=<its path>`; a `gokt` that starts `gokt-jvm` again (a link or a wrapper) is refused with one line instead of starting itself forever.
- Removed from `cli/`: `Init.kt`, `Add.kt`, `MoveRoot.kt`, `Clean.kt`, `BuildFiles.kt`, `BuildFilesTest.kt`, the unit-level half of `MoveRootTest`, and the resources `init/` (templates, Gradle wrapper). The templates live in `launcher/src/main/resources/init/templates`, which is now their source (before: a copy that `scripts/launcher-gen.go` wrote from `cli/`); `launcher-gen.go` still copies the repository's Gradle wrapper next to them. `InitTest`, `AddTest`, `MoveRootTest` and the init / clean cases of `CliTest` stay: they run through `gokt-jvm` and so through the native binary, and they still build and run the scaffolds with the JVM compiler and Gradle.
- `launcherCheck` step 3 compared the launcher's `init` and `add` with the JVM's. It is a fixture now: `scripts/scaffold-fixture.sh` runs the same seven `init` variants, the two refusals and the `add` flow with the native `gokt`, and compares the exit codes, the output and the files (one line per file: executable bit, SHA-256 of the text with the work directory, the checkout and the release version replaced, or `repo` for the Gradle wrapper files that are the repository's bytes) with `launcher/testdata/scaffold.txt`; `--update` rewrites it after an intended change. The fixture was written by the `gokt/` of the commit before P-252d, which `launcherCheck` had found equal to the JVM's output.

### Implemented: P-252a (2026-12-12)

`gokt build`, `gokt run` and `gokt test` of a toolchain that reads compile requests go through the request; what the implementation settled or does differently from the design above:

- **How the launcher knows the toolchain reads requests.** The cli jar (`cli-<version>.jar` on the toolchain's class path) holds the resource `gokotlin/cli/compile-request-format` with the format it reads (`1`). The launcher opens the jar's zip directory before it starts a JVM (`toolchainRequestFormat`, launcher `CompileRequest.kt`): no resource is a toolchain from before P-252a, which gets its command line as before (decision 3, P-251's no-op decision included); another format is one line and exit 2, without a JVM: `gokt: gokotlin X reads compile requests of format N, this gokt (Y) writes format 1: use gokt X (go install github.com/CaspianVahagn/gokotlin/gokt@X)`. The JVM checks the format of the request too (the line of the design, exit 2).
- **Request.** As designed, with two differences: `bind.dir` is not in the request (the binder is found from the environment as for a command line: the launcher sets `GOKT_BIND` or `GOKT_BIND_DIR`, `bindEnvironment`), and the libraries are in resolution order (`path:` ones as `gokt.yaml` lists them, then the `module:` ones by module path), the order of the compile's sources; the file lists inside are sorted. One member per line, so that a request is readable in `build/gokt/request.json`.
- **Response and record.** The response is `{"format":1,"exit":0,"program":"gen/cmd/app","goPackage":"main","packages":[{"kotlin":...,"importPath":...,"dir":...}]}` in `build/gokt/response.json`, written for exit 0 and 1. The launcher keeps the program in its record of the build: `build/gokt/last-build` is `inputs <digest>`, `gen <digest of gen/>` and `program ./gen/cmd/app` (`program -` for a library); `gokt run` after a skipped compile builds and starts that program without a JVM. A record without a `program` line (written by the JVM's command line, which keeps its own digest until P-252c) is never taken as up to date by a request toolchain: that build compiles once more. The digest itself is unchanged (format 5, the parts of P-251; a `module:` dependency is now resolved by the launcher, its part is the resolved `module@version` as before).
- **What the JVM does for a request** (`gokotlin.cli.CompileMain <request.json>`, the worker request `["compile-request", "<path>"]`): the parse of the sources and the layout checks (`ProjectLayout.of`, finding 1), the binding and stubs, `Driver.compile`, `gen/` pruned or removed after a failure, the response. It reads no `gokt.yaml` and walks no project directory (`CompileMainTest`: a broken `gokt.yaml` next to the request changes nothing). The launcher does the rest, in `Gokt.build`'s order: project, `gokt: project <root>`, Go version, go.work hint, tags, digest and the no-op decision, `go.mod` / `go.sum` for the libraries, `build/gokt/dependencies.txt`, the request; after it the `go.mod` completion, the record, and `go build` + the program (`run`) or `go mod download` + `go test` with the arguments of `GoTestArgs` (`test`). One difference in order: the layout checks that need the parse (several `fun main`, the dependency boundary, the default package) now come after the project line, the Go version check, the go.work warning and the `go.mod` preparation of the libraries.
- **Still the JVM's command line until P-252b/c:** `build --debug` (it compiles a debug binary after the build), `debug`, `export`, `api-dump`, `api-check` (P-252b), and `bind` / `sync`. The JVM keeps its resolver (`ProjectLayout.load`, `Dependencies.resolve`, `BuildDigest`, its `GoTestArgs`) for the Gradle plugin, `gokt-jvm`, the e2e runner and the cli tests until P-252c; `cli/.../NativeRequestTest.kt` holds the two resolvers together (the request of the launcher's hidden `gokt build-request` against the JVM's layout for every e2e app, a workspace and genki's layout), and `NativeDigestTest` tests the launcher's digest alone. An old `gokt` with a new toolchain therefore still works through the command line; its one-line refusal arrives with P-252c, when the JVM stops resolving.

### Implemented: P-252b (2026-12-12)

`gokt export`, `gokt api-dump`, `gokt api-check`, `gokt build --debug` and `gokt debug` of a toolchain that reads compile requests are orchestrated by the native `gokt`; the JVM compiles a request. What the implementation settled:

- **Request format 1, extended, not bumped.** `"targets"` is `"gen"` or `{"export": "<staging directory>"}` (the design's shape), `"linePaths"` is `"relative"`, `"absolute"` (`debug`, `build --debug`) or `"none"` (`export --no-line`). The response gains `"toolchain"` and `"kotlin"`, the versions of the compiler that answered: `gokt export` writes them into the tree's `go.mod` (the `rt` requirement) and README, as the command line did, so a `gokt` of another version in front of the toolchain (`GOKT_JVM_HOME`) gives the same tree. For an export the response's `program` is the hidden directory of the program's package in the stage (`build/gokt/export/.program`), which the launcher removes, and the packages carry their export targets. No release reads format 1 yet (P-252a is unreleased), so the extension is not a new format; a toolchain of P-252a refuses an export request in one line (`the targets … are not ones this toolchain writes`).
- **What the JVM does for an export request** (`CompileMain`, `Export.compile`): the parse and the layout checks, the binding and the stubs, `Driver.compile` in export mode into the stage with `.gokt-marks` there. The packaging moved to `launcher/src/main/kotlin/NativeExport.kt`: the staging directory and the `--out` check against it, the `go.mod` preparation of the libraries, the list of packages, `go.mod` (the project's `go` directive and requirements, `rt` at the toolchain's version), `go.sum`, `api.txt` through `gokt-api` (with the project's `rt` replace while it runs), the README, and the comparison with `--out` (`--check`, or the files written, the stale ones removed, empty directories pruned, a repository's README, licence and `.git` left alone).
- **`api-dump` / `api-check`** (`NativeApi.kt`): without `--dir` a build through the request with `--export-check`, then `gokt-api` on `gen/`; with `--dir` only `gokt-api`, no JVM. `gokt-api` is found as on the JVM: `GOKT_API`, the sibling of `GOKT_BIND`, else built from `GOKT_BIND_DIR` (the launcher's binder environment, `bindEnvironment`).
- **`debug` / `build --debug`** (`NativeDebug.kt`): the build through the request with absolute `//line` paths (the digest's `debug` part, so a debug build with nothing to do skips the compile), `go build -gcflags=all=-N -l`, and for `debug` the headless Delve, the `--break` breakpoints through Delve's JSON-RPC API (the reply read with the launcher's JSON reader), the attach lines and the wait. Differences from the JVM: an interrupt or a termination request reaches Delve, which ends the program, and `gokt debug` returns Delve's exit code (the JVM ended with 130 and left Delve to the terminal's own signal; a Delve that is killed by a signal is 130, as for `run`, Q622); without `--break` no connection to Delve is opened (a connection closed at once makes Delve print a line about another user).
- **Still the JVM's command line until P-252c:** `Export.run`, `ApiDump.run` and `Debugger` stay for the Gradle plugin, `gokt-jvm`, the e2e runner (`interopTest` exports and checks through `Cli.execute`) and the cli tests; their compile step is shared with the request (`Export.compile`, `Gokt.stubsFor`). `cli/.../NativeCommandsTest.kt` holds the two orchestrations together (export, its refusals and `--check`, `api-*` with and without `--dir`, `build --debug`, `debug` with Delve), and `launcherCheck` step 4 compares them on a scaffold.

### Implemented: P-253 (2026-12-12): binding and stubs in the launcher

The "Stays in the JVM" column above loses `blankImportProblems` and binding: for a compile request the native `gokt` binds the Go packages and writes their stubs, and the JVM compiles with the files it is given.

- **Ports** (`launcher/src/main/kotlin`): `SourceScan.kt` is a Kotlin lexer (nested comments, raw and template strings with `${...}` code, backticks, shebang, BOM) and the token rules of `SourceNames`: the `go.*` / `gokotlin.*` names of the imports and of the code, the `@file:` annotations with their string arguments, UTF-16 columns. `Binding.kt` ports `GoBindings` (request, the `go list` resolution, `@GoBlankImport` checks, `stubsFor` with the implemented, transitive and `bind.extra` passes), `BindingCache` (the same keys, ADR-0036 and P-183, so the JVM and the launcher share entries) and `BindRunner`; `StubModel.kt`, `StubTypes.kt` and `StubGen.kt` port `stubgen` (bind JSON, `NameMapper`, `TypeMapper`, `NonNullSymbols`, `PackageStub`, `StubGenerator`), with the JVM's string semantics where the dialect differs (UTF-16 order, `\uXXXX` surrogate pairs, `Character.isLetter`, Java's `\s` and ASCII-only case folding in the doc regexes, `lowercase()` of `İ` and a final `Σ`). `NativeBind.kt` is `Gokt.compile`'s part: the compile stubs in `build/gokt/bindings`, or in `build/gokt/compile-stubs` when the uncompiled tests bind more (P-173, P-188), and the IDE's set (sources and tests) after the compile.
- **Stub sets** (new): the stubs of a set of bind JSON entries are generated once and kept in the binding cache as `<cache>/stubs/<key>/` (the files, `files.txt`, the `bind.nonNull` warnings to repeat on a hit), stored through a temporary directory and a rename. The key is the entries (each already a content key), `bind.nonNull` and the generator (`GOKT_VERSION` and the SHA-256 of the running `gokt`). A build copies the set into its directory, writing only files whose bytes changed and removing stale ones (P-188).
- **Request.** One optional member, `"stubs": [<absolute paths>]`: the Go stubs (sorted), then the extension sources. **No new format**: a toolchain that does not know the member ignores it and binds itself, as before. `CompileMain` with `stubs` runs no `GoBindings` (`Gokt.compile(..., givenStubs)`); without it, it binds as in P-252a. The launcher sends `stubs` only for a toolchain of its own version (`version == GOKT_VERSION`): the stubs are written for the stdlib annotations of their compiler, and the bind JSON for the `gokt-bind` of that version. The extension sources come from the toolchain's jars (`gokotlin-ext/` of `frontend-bridge-<version>.jar`).
- **Order.** The binding now runs before the JVM's parse-based layout checks: a project with a binding error and a layout error shows the binding error.
- **Kept in the JVM until P-252c:** `SourceNames`, `GoBindings`, `BindingCache`, `BindRunner` and `stubgen` for the command line (`gokt-jvm`, the Gradle plugin, the e2e runner, the goldens, `gokt bind`, `gokt stubs`). `cli/.../NativeBindingTest.kt` holds the two together: the names of every Kotlin file of the checkout and a set of hard cases, and byte-identical stubs (and the same messages, and the JVM finding the launcher's cache entries) for every e2e app, the launcher and every golden case that names a Go package. When P-252c moves those callers to requests, the JVM's binder and stub generator go (`SourceNames` stays: `SourceFacts` uses it).

### Implemented: P-252c (2026-12-12): every front end runs the native `gokt`

Decided item 1 (option A) for the callers that start on the JVM: the Gradle plugin, `gokt-jvm`, the e2e runner and the cli tests. The native `gokt` is now the only resolver; the JVM reads nothing but compile requests.

**Mechanism: a compile callback, not `gokt resolve` / `gokt complete`.** The table above sketched two hidden subprocess calls around an in-process compile. Implemented instead: the JVM front end starts the native `gokt` with the whole command, and the native `gokt` calls back for each compile. Same decision (one resolver, the warm worker stays), fewer moving parts: the native `gokt` keeps its state (resolution, binding, the no-op decision, the record, the `go.mod` completion) in one process, it runs the tails it already has (`go run` on the terminal, `go test` with the P-239 rule, Delve, the export packaging), and the output keeps its order.

```mermaid
sequenceDiagram
  participant F as JVM front end (gokt-jvm, plugin task, e2e runner, cli test)
  participant N as native gokt --plain <command>
  F->>F: CompileServer on 127.0.0.1:<port>, random token
  F->>N: start, env GOKT_COMPILE_SERVER / _TOKEN / _TOOLCHAIN / _CLASSPATH
  N->>N: resolve, bind, digest (nothing to do: no callback)
  N->>F: connect, "gokt-compile 1 <token> <request.json>"
  F->>F: CompileMain(request): in process, warm worker or one-shot JVM
  F-->>N: frames "out <n>" / "err <n>" (the compiler's output), then "exit <code>"
  N->>N: response.json, record, go.mod completion, tail (run / test / debug / export)
  N-->>F: exit code
```

- **Protocol 1.** One line `gokt-compile 1 <token> <absolute request path>\n`; the server answers with frames `out <n>\n<bytes>` and `err <n>\n<bytes>`, which the native `gokt` writes to its own stdout / stderr, and ends with `exit <code>\n`. A wrong token closes the connection without an answer; another protocol number gets one `err` frame and `exit 2`. The server listens on the loopback interface only, one connection at a time per request. The native `gokt` removes the four variables from its environment at start, so `go`, the program and Delve do not see them. Server: `compiler/driver/src/shared/.../CompileServer.kt` (JDK 17 API, compiled into the plugin too); client: `launcher/.../CompileServer.kt`.
- **Toolchain.** In server mode the toolchain is the front end's (`GOKT_COMPILE_TOOLCHAIN` is its version, `GOKT_COMPILE_CLASSPATH` its jars, which the native `gokt` reads the request format and the extension sources from and fingerprints for the digest), not the version a project pins: the front end already chose its compiler. A front end whose request format differs from the native `gokt`'s is refused with one line and exit 2.
- **Request format: not bumped.** No new member. Export requests now carry the optional `"stubs"` (P-253) as build requests do; a toolchain that does not know it ignores it.
- **Front ends.** `gokt-jvm`: every command but `help` / `version` runs the native `gokt` (`init` / `add` / `clean` without a server, P-252d), the compile in its own JVM. Gradle plugin: the new task `goktNative` provides the binary (`go build ./gokt` from a checkout, the parent of `gokt.bindDir` that has `gokt/go.mod` and `go.work`; else `go install github.com/CaspianVahagn/gokotlin/gokt@<version>`, first from the module cache (`GOPROXY=file://<GOMODCACHE>/cache/download`: `GOPROXY=off` refuses the deprecation lookup of `go install m@v` even for a cached module, Q636), then through the proxy; `GOKT_NATIVE` names a binary instead) into `build/gokt/bin/gokt`; every command task runs it and compiles in the warm worker (`["compile-request", <path>]`), else in a JVM of its own (`gokotlin.cli.CompileMain <path>`). `goktStubs` runs `gokt bind` (no compile), `goktTest` runs `gokt test` (the plugin's own `go test` without `-tags` is gone). The e2e runner and the cli tests run `Cli.execute` in process with the checkout's native `gokt` (`GOKT_NATIVE`, task `nativeGokt`) and the installed distribution as the toolchain (`-Dgokt.toolchain`).
- **Where `gokt-jvm` finds the native `gokt`** (`NativeGokt.locate`): `GOKT_NATIVE`; a checkout's build into `<checkout>/build/gokt-native`; `$GOKT_HOME/bind/<version>/bin/gokt`; `gokt` on `PATH` only when `gokt --version` names this version (Q619); else `go install …/gokt@<version>` into `$GOKT_HOME/bind/<version>/bin`, from the module cache first (as the plugin). A `gokt` from before P-252c that a new `gokt-jvm` finds would not know the server variables; the version check rules that out.
- **Native commands added:** `gokt bind` (`stubs`) binds and writes the stubs itself when the toolchain is its own version and reads requests (else the toolchain's command line, decided item 3), with `--sources <dir> --work <dir>` for loose sources (the repository's IDE modules of the golden and debug cases); `gokt sync` without a Gradle build runs the native `bind` and `build` (Q623).
- **Removed from `cli/`:** `ProjectLayout.load` / `findRoot`, `Dependencies.resolve` and the `go.mod` sync and completion (`Dependencies.kt` is now `Library.kt` with the boundary checks), `BuildDigest`, `GoTestArgs`, `GoVersionCheck`, `Gokt.build` / `run` / `test` / `stubs` / `fetchModules`, `Export.run` and its packaging (`Export.compile` stays), `ApiDump`, `Debugger` / `DelveClient`, the JVM's `bind` / `stubs` / `debug` command branches; the tests that held the two resolvers and orchestrations together (`NativeRequestTest`, `NativeCommandsTest` of the cli, `GoTestArgsTest`, `GoVersionCheckTest`); their unit cases moved to the launcher's tests where they were not there yet.
- **Kept in the JVM (deviation, P-260):** `GoBindings`, `BindingCache`, `BindRunner` and `stubgen` stay in `compiler/driver`: `CompileMain` binds itself for a request without `"stubs"` (written by a native `gokt` of another version), the golden runner binds its loose cases with them, and about ten driver test suites compile with Go stubs through `GoBindings`. Removing them means moving those tests and the goldens onto native stubs and deciding what a request without stubs gets; that is P-260. `NativeBindingTest` keeps the two binders together until then. `SourceNames` stays (`SourceFacts`). Done: "Implemented: P-260" below.

### Implemented: P-260 (2026-12-12): one binder and one stub generator, a request without stubs is refused

The binder and the stub generator exist once, in the native `gokt` (`launcher/src/main/kotlin/Binding.kt`, `StubModel.kt`, `StubTypes.kt`, `StubGen.kt`). The JVM toolchain binds nothing.

- **Removed from `compiler/driver`:** `GoBindings`, `BindingCache`, `BindRunner` and the `stubgen` package (`BindModel`, `NameMapper`, `TypeMapper`, `NonNullSymbols`, `PackageStub`, `StubGenerator`). The request reader `stubgen.Json` is `gokotlin.cli.Json` (with `JsonException`); `NameMapper.sanitize` is `Dependencies.sanitize` in `cli/.../Library.kt`, its only JVM user. `SourceNames` stays (`SourceFacts`). **Removed from `cli`:** the binding path of `Gokt.compile` and `Export.compile` (both take the request's stubs), `Gokt.stubsFor`, `bindingsOf`, `testStubsAfterBuild`, `defaultBindDir`, `ProjectLayout.bindNonNull` / `uncompiledTestFiles`. `CompileMain`'s own JVM no longer provides a `gokt-bind` (`BindSetup`).
- **A request without `"stubs"` (the decision of the ticket).** Two options were open: (a) the toolchain refuses it in one line that names both versions; (b) the native `gokt` always sends stubs and the request format says which stub generator version they need. **Chosen: (a).** The stubs carry the annotations of their compiler's stdlib and the bind JSON of the `gokt-bind` of their version (P-253). Under (b) a stub format number would have to be bumped by hand for every generator change that a compiler reads differently, and a number that was not bumped gives Go that compiles but is wrong; under (a) no stub ever meets a compiler of another version. It is also what P-253 and `gokt bind` already did: stubs only for the toolchain of the same version, `gokt bind` with another one refused in one line.
  - JVM (`CompileMain`, also through the warm worker): `gokt: the compile request <file> (gokt Y) names no Go binding stubs: this toolchain (gokotlin X) compiles with the stubs of the native gokt of its own version and binds nothing itself: use gokt X (go install github.com/CaspianVahagn/gokotlin/gokt@X)`, exit 2, no response, nothing compiled or bound (as for a request of another format). Test: `CompileMainTest` "a request without stubs is refused in one line that names both versions, and nothing is compiled or bound (P-260)".
  - Native `gokt`: a toolchain of another version that reads compile requests is refused where the binder is made (`projectBinder`): after the no-op decision, so a build with nothing to do still ends without a JVM, and before any JVM starts: `gokt: this gokt (Y) writes the stubs of gokotlin Y, the compiler is gokotlin X: use gokt X (go install …/gokt@X)`, exit 2. `api-dump --dir` / `api-check --dir` compile nothing and are not affected; a toolchain from before P-252a still gets its command line (decided item 3).
  - Consequence: a project that pins another version of a toolchain that reads compile requests (none is released yet) needs the native `gokt` of that version. If pinning across versions becomes common, option (b) can be added later as a stub format in the cli jar next to the request format (Q660).
  - **Request format: not bumped.** `"stubs"` stays an optional member of format 1 in its syntax (the hidden `gokt build-request`, which only shows the resolution, leaves it out); a toolchain of P-252a to P-252c that gets a request without it still binds itself.
- **Tests on the native stubs.** The Gradle test tasks of `:compiler:driver` (also `checkStdlibExt`, `leakTest`) and `goldenTest` get the checkout's native `gokt` (task `nativeGokt`) as `GOKT_NATIVE`.
  - The driver suites that compile with Go stubs (`GoCallsTest`, `LineCoverageTest`, `CollectionChainFusionTest`, `StdlibExtCheckTest`, `WarmCompileBench`) take them from its hidden `gokt bind-stubs` (test helper `NativeStubs`: a scratch module with an empty `go.mod`, the checkout's `bind/`, the extension sources of the test class path); the stub generator tests (`StubGeneratorTest`, 78 cases, `StubFrontendTest`) run the native generator through the new hidden `gokt stub-gen --out <dir> [--non-null a,b] <bind.json>...` (the generator alone: no `go list`, no `gokt-bind`, no cache).
  - The tests of the binder itself are launcher tests now: `launcher/src/test/kotlin/BinderTest.kt` (the packages of the sources, `@GoBlankImport`, the batched name resolution with its `go list` count, closure keys, the binding cache with a fake `gokt-bind`) and three generator cases in `BindingTest`.
  - The golden runner binds each case with `gokt bind-stubs` (`tests/runner/.../NativeBind.kt`, one case at a time, the same `<work>/_bindings` layout); the golden `.go` files are unchanged.
  - `cli/.../NativeBindingTest.kt` is `NativeSourceScanTest.kt`: only the half that holds the launcher's lexer and the JVM's `SourceNames` together stays, the stub half went with the second binder.

## Amendment (P-254, 2026-12-12): the native `gokt` owns the compiler daemon; the Gradle plugin's compile server goes

The native `gokt` starts and talks to the compiler daemon of `gokt serve` (one per user and toolchain; the decision and its rules are in ADR-0032, amendment "P-254"). What changes for the launcher and its front ends:

- **`compileViaJvm`** (launcher `CompileRequest.kt`) first offers the request to the daemon (`Serve.kt`, `compileViaDaemon`); the one-shot `java ... gokotlin.cli.CompileMain <request>` of P-252a is the fallback for a compile the daemon cannot take. The request file, its format and the response are unchanged: **request format 1, not bumped.** The daemon is a new JVM entry point, `gokotlin.cli.ServeMain`; it runs the same `CompileMain.run` for each request. Its exchange (unix socket, token, `compile <identity> <format> <request>`, frames `out` / `err` / `exit`, `queued` / `start` / `go`, `retry`, `refuse`, `status`, `stop`) is versioned on its own (protocol 1, `ServeMain.PROTOCOL`), and the daemon refuses a request of another request format or toolchain identity, which then compiles in a JVM of its own.
- **Gradle plugin:** a task no longer opens a `CompileServer`; it runs the native `gokt` with `GOKT_COMPILE_TOOLCHAIN` and `GOKT_COMPILE_CLASSPATH` (its toolchain, as before) and **without** `GOKT_COMPILE_SERVER` / `GOKT_COMPILE_TOKEN`. The native `gokt` reads such a front end as "compile with these jars" (`CompileServer.fromEnvironment`: the toolchain pair without the server pair is valid now; a server without its token, or the reverse, is still refused), and compiles in the daemon of those jars. The plugin also passes `GOKT_JAVA_HOME` (the JDK 25 Gradle runs on, unless the user set one) and maps `gokotlin.worker=false` to `GOKT_SERVE=off` and `gokotlin.worker.maxHeap` / `.idleMinutes` / `.restartAfter` to `GOKT_SERVE_HEAP` / `_IDLE_MINUTES` / `_RESTART_AFTER`. `WarmCompilers`, `WorkerMain`, `WorkerSlots` and `WorkerProtocol` are removed; so are `gokotlin.worker.maxProcesses` and `gokotlin.worker.slotDir`.
- **`gokt-jvm` keeps its `CompileServer`** (decided here): `gokt-jvm` is a JVM already, and the native `gokt` hands it its compiles as in P-252c. Sending them to the daemon would keep a second JVM alive next to the idle `gokt-jvm` for every command and would make the e2e runner and the cli tests (which embed `Cli.execute`) start daemons; `gokt-jvm` is the fallback front end for a machine without the native `gokt`, where a cold compile is the expected cost. The e2e runner and the cli tests therefore still compile in their own JVM; the daemon has its own tests (`cli` `ServeTest`, the plugin's TestKit tests, `launcherCheck` steps 4 and 5).
- **New native command** `gokt serve [--status | --stop]` (command table, `native = true`).
