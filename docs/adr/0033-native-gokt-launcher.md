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
