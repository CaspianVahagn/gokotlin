# CI (Woodpecker, linux/arm64)

The owner's CI is Woodpecker on a Raspberry Pi (ADR-0022, P-05). It runs the local gate on every push to `master` and the slow checks nightly. The pipeline files are `.woodpecker/gate.yaml`, `.woodpecker/nightly.yaml` and `.woodpecker/matrix.yaml`; `.woodpecker/toolchain.sh` is the toolchain bootstrap they share. No GitHub Actions.

| What | When | File | Steps |
|---|---|---|---|
| The gate | every push to `master`, and a manual run | `gate.yaml` | toolchain, gofmt, rt, bind, build, goldens, e2e-modules, e2e (with interop), launcher |
| Nightly | cron job `nightly` | `nightly.yaml` | toolchain, cli-install, gradle-plugin, release-dry-run |
| Go version matrix | cron job `nightly` (the same job starts it) | `matrix.yaml` | per `GO_VERSION` (1.26.11, 1.27.2): toolchain, gofmt, rt, bind, goldens, e2e-modules, e2e (P-50, ADR-0034) |
| Release | **manual**, from the owner's machine (`docs/release.md`) | none | see "Releases" below |
| IntelliJ plugin tests | **local only** | none | owner decision 3; the IDE download is several GB and its GUI checks are manual (`docs/ide.md`) |

## Runner

- **One Raspberry Pi 4 with 8 GB, one runner.** Woodpecker polls GitHub: there are no webhooks, no fork pull request builds and no secrets. Set `WOODPECKER_MAX_WORKFLOWS=1` on the agent so that one pipeline runs at a time (the agent setting, not the pipeline file).
- **Caps** are flags of every Gradle call, so local builds keep the settings of `gradle.properties`: `-Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.daemon.jvmargs=-Xmx2g --max-workers=2`. The Gradle daemon's heap is verified (the daemon runs with `-Xmx2g`); the Kotlin® daemon's heap is passed the same way but its process was not observed, since every compile came from the cache.
- **Image**: `golang:1.27.2-bookworm` (linux/arm64 variant; it has Go, gofmt, gcc for `go test -race` and curl). The toolchain comes from `mise.toml` through `mise install`: Temurin 25 and Gradle 9.5.0. mise is pinned in `.woodpecker/toolchain.sh` (`MISE_VERSION`, installed from mise.run once per cache volume). Delve is pinned in the goldens step (`dlv@v1.27.2`, installed with the image's Go).
- **Steps run in order in one workspace.** A failing step stops the pipeline and its name says which part of the gate broke.

### Cache volumes

Woodpecker mounts host directories (the repository must be **trusted** in the Woodpecker settings, otherwise the pipeline refuses the volumes). Create them once on the Pi:

```sh
sudo mkdir -p /var/lib/woodpecker-cache/{gradle,go-mod,go-build,mise-data,mise-bin}
```

| Host directory | Container path | Holds | Why |
|---|---|---|---|
| `gradle` | `/root/.gradle` | the Gradle wrapper distribution, dependency caches, the build cache (`org.gradle.caching=true`) | the build step restores compiled and tested outputs from the build cache on a warm volume |
| `go-mod` | `/go/pkg/mod` | Go module cache (e2e dependencies, `bind`, `go install` of Delve) | e2e runs are `GOPROXY=off`; the e2e-modules step fills this cache with network first |
| `go-build` | `/root/.cache/go-build` | Go build cache | `rt`, `bind` and the generated programs compile warm |
| `mise-data` | `/root/.local/share/mise` | the installed JDK and Gradle | the 53 s cold install (see the timings) happens once |
| `mise-bin` | `/root/.local/bin` | the mise binary | the bootstrap installs mise only when this copy is missing or has another version |

Disk: the Gradle home of the owner's workstation is ~10 GB. Watch the Pi's disk; `gradle` is the big one.

### Secrets

None. The repository contains no credential, and the pipeline needs none: the JVM artifacts come from JitPack only at release time, which is manual (decision 4 b). If a release step is ever added, `GH_TOKEN` (`contents: write`) is the only secret, and it lives in the Woodpecker secrets, never in the repository.

## The gate, step by step

| Step | Command | Fails when | Local reference |
|---|---|---|---|
| toolchain | `. ./.woodpecker/toolchain.sh` (mise, `mise install`), `mise exec -- java -version`, `go version` | the toolchain does not install | 0.1 s warm; 53 s cold (x86_64) |
| gofmt | `test -z "$(gofmt -l rt bind)"` | any Go file of `rt` or `bind` is not gofmt-clean (`gofmt -l` prints nothing when clean; the test makes printed names fail) | 0 s |
| rt | `cd rt && go vet ./... && go test -race ./...` | vet or a test of the runtime fails (race needs gcc, in the image) | 4.4 s cold, 0.5 s warm |
| bind | `cd bind && go vet ./... && go test ./...` | vet or a test of the binding tool fails | 3.2 s cold, 0.5 s warm |
| build | `./gradlew <caps> build -x goldenTest -x interopTest -x launcherCheck` | a compile or a JVM unit test fails; `:cli:test`, `:stdlib:checkStdlib` and the frontend-bridge checks are in this step | 206 s (13 tasks from the cache); 9.4 s (20 from the cache, warm) |
| goldens | `go install github.com/go-delve/delve/cmd/dlv@v1.27.2`, `./gradlew <caps> goldenTest` with `GOKT_STRICT_SKIP=1` | a golden differs, a case fails to compile, gofmt or vet, or a debug case (Delve) fails; a SKIP fails too | 157 s; 169 s warm (261 cases: 261 passed, 0 skipped) |
| e2e-modules | `go mod download` in each `tests/e2e/*` and `tests/interop/*` project | the network or a module is missing; this step is the only one with network | 1.3 s with the module cache warm (cold: download time, not measured) |
| e2e | `./gradlew <caps> e2eTest interopTest` with `GOKT_STRICT_SKIP=1` | a project fails to build or to test; a project whose Go module is not cached FAILS (strict), it is not skipped | 59 s (8 e2e projects, 1 interop project: all passed) |
| launcher | `./gradlew <caps> launcherCheck` | `gokt/` is stale, the launcher's tests, the JVM comparison or the download checks fail | 79 s; 86 s warm |

**Why `build` excludes three tasks.** `./gradlew build` already runs `goldenTest`, `interopTest` and `launcherCheck` (through `:tests:runner:check`) and the JVM tests (checked with `--dry-run`). The gate runs each of them once, in its own step, so a failure names the part. A change of the wiring in `build.gradle.kts` must keep the exclusions in step (`gate.yaml` says so too).

**Strict SKIP.** An e2e project whose Go module is not in the cache, and a debug case without `dlv`, are SKIPs locally (reported with the reason, never counted as passed). In CI the SKIP is a FAIL (`tests/runner` `StrictSkip`): an empty module cache or a missing Delve cannot hide a broken pipeline. The switch is `GOKT_STRICT_SKIP=1|0|true|false`; without it, `CI` set to anything but empty, `0` or `false` turns it on. Woodpecker sets `CI`, and the golden and e2e steps set `GOKT_STRICT_SKIP=1` explicitly. The strict conversion applies to the command-line entries only, so `runAll` keeps reporting SKIP for tests.

## The nightly pipeline

Create the cron job in the Woodpecker repository settings: name **`nightly`**, a schedule of your choice (for example `0 2 * * *`). The pipeline file does not create it, and until the job exists the nightly file never runs.

| Step | Command | Fails when | Local reference |
|---|---|---|---|
| toolchain | as above | | 0.1 s |
| cli-install | `./gradlew <caps> :cli:installDist` | the installed `gokt` does not build | 2.1 s |
| gradle-plugin | `./gradlew -p gradle-plugin <caps> check` | the standalone plugin build or its 16 TestKit tests fail (the root `check` does not run it) | 284 s |
| release-dry-run | `./gradlew <caps> releaseDryRun` | publishing, the temporary Go proxy, the `gokt init` scaffold or its run fails (ADR-0028; no credentials, nothing published) | 48.5 s (prints `HELLO, GOKOTLIN` from both paths) |

## Releases (manual)

Releases stay manual (owner decision 4, option b): `docs/release.md` describes the steps; the owner runs `scripts/github-release.sh` and the JitPack pre-warm from the owner's machine. Why:
- the release needs `GH_TOKEN` with `contents: write`; keeping that token off the runner means a compromised pipeline cannot publish;
- during the alpha, JitPack needs no token, and the Maven Central, Plugin Portal and Marketplace tokens are not needed (ADR-0028);
- the first real tag is still unverified (Q222), so a release step on the runner would be an untested tool-chain path.

`release.yaml` does not exist. Revisit with S8-16 (the move to Maven Central and the Plugin Portal), when the release can be automated.

## Local reference timings

Measured on the development workstation (x86_64, 16 threads, 31 GB RAM, Temurin 25.0.5, the local Go `go1.27.2-X:nodwarf5`, a fresh workspace from `git archive HEAD` with the pipeline's commands run by `sh -e` under `CI=woodpecker`). The Pi 4 is several times slower; **no Pi number exists yet**. Expect the first Pi run to be much longer than the warm rerun below.

| Step | First pass (cold Gradle build cache) | Rerun (fresh workspace, warm caches) |
|---|---|---|
| toolchain | 0.1 s | 0.2 s |
| gofmt | 0.0 s | 0.1 s |
| rt | 4.4 s | 0.5 s |
| bind | 3.2 s | 0.5 s |
| build | 206.1 s (13 of 40 tasks from the cache) | 9.4 s (20 of 40 from the cache) |
| goldens | 157.1 s | 168.8 s |
| e2e-modules | 1.3 s | 0.1 s |
| e2e (+ interop) | 59.4 s | 59.0 s |
| launcher | 79.1 s | 86.1 s |
| **gate total** | 510.7 s (the first pass ran in two parts: the steps up to build in 213.8 s, then the rest in 296.9 s, after the Delve path was fixed) | **324.6 s (5.4 min)** |

The first pass's goldens, e2e-modules, e2e and launcher steps ran as a second invocation with the same workspace, so their times are from that invocation. A cold pipeline on the Pi will be longer than either column.

Cold mise install (Temurin 25 and Gradle 9.5.0 downloaded, scratch data directory): 53.0 s.

Nightly: cli-install 2.1 s, gradle-plugin 284.2 s (16 tests, 0 failed), release-dry-run 48.5 s, total 334.9 s.

Cache hit rate on the Pi: not measured; the first real run records it (the Gradle summary line of the build step: `N executed, M from cache`).

If a push run on the Pi exceeds about 30 min, move the goldens or the launcher check to nightly (owner decision 1).

## Known differences and open points

- The local Go is a custom build (`go1.27.2-X:nodwarf5`, Q9: no effect on the goldens); CI uses the official `golang:1.27.2` image (the gate) and the images of the matrix.
- Debug goldens (Delve) on linux/arm64 are untested (ADR-0022 expects `//line` differences). Recorded as Q392.
- The mise installer is `curl | sh` from mise.run, pinned by version but not checksummed (Q397).
- Gradle's Kotlin® daemon heap flag is passed but its process was not observed (see Runner).

## Re-running

- A whole pipeline: the Woodpecker UI's "restart" or "run pipeline" (manual event).
- A single step locally, in a clean checkout, with the same commands:
  ```sh
  CI=woodpecker GOKT_STRICT_SKIP=1 sh -e -c '. ./.woodpecker/toolchain.sh && mise exec -- ./gradlew -Dorg.gradle.jvmargs=-Xmx2g -Pkotlin.daemon.jvmargs=-Xmx2g --max-workers=2 goldenTest'
  ```
  The golang image has Go and gofmt on `PATH`; the local `go` and the Delve in `$(go env GOPATH)/bin` do the same job.

## Go version matrix (P-50, ADR-0034)

Supported: Go 1.26 or newer; tested: the two newest minors, latest patch each, no tip and no release candidates. `matrix.yaml` runs one workflow per entry of `GO_VERSION` with `GOTOOLCHAIN=local` (an older `go` would otherwise download the newest toolchain and test it twice). The `go` line of every module is `go 1.26`. The first step asserts that `go env GOVERSION` is the requested version.

- **Binding goldens** are one set per minor: `bind/testdata/go1.26/`, `bind/testdata/go1.27/`. `go test ./...` in `bind` reads the set of the running Go and fails with the list of supported minors on any other.
- **A Go release** (patch: nothing to do, the goldens record only major.minor, and the doc text of standard library packages is compared only for presence, since patch releases edit doc comments, e.g. go1.27.5 for `encoding/json.Marshal`; API data and the pinned `github.com/google/uuid` golden stay exact): update the `GO_VERSION` list and the image tag in `gate.yaml`. **A new minor**: install it, `cd bind && go test ./internal/app -update` creates `testdata/go1.<minor>/` after you add the minor to `supportedMinors` (`bind/internal/app/app_test.go`); review the diff of the standard library API; drop the oldest minor (directory, `supportedMinors`, `GoVersionCheck.MIN_MINOR`, the `go` lines, docs) when the range moves.
- **Updating one set** after a change of `bind`: run `cd bind && go test ./internal/app -update` once with each supported toolchain (`GOTOOLCHAIN=local PATH=<go1.26 bin>:$PATH`) and review both diffs.
- **Local reproduction** (no Pi needed): unpack the official archive of the other minor into an empty directory, put its `bin` first on `PATH`, set `GOTOOLCHAIN=local`, and run the commands of the matrix steps (`cd rt && go vet ./... && go test -race ./...`, `cd bind && go vet ./... && go test ./...`, `./gradlew goldenTest`, `./gradlew e2eTest interopTest`).
- Not run on the Pi yet (Q421): the owner's first nightly records the arm64 timing.
- Out of scope: Delve per version (the debug goldens run in the gate, with the newest minor).
