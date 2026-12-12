# P-253 · Binding and stub generation in the native `gokt`; stubs written once per cache key

| Field | Value |
|---|---|
| Stage / WP | compiler runtime and memory: move into gokt (owner 2026-12-12) |
| Depends on | P-252a |
| Route | major |
| Spec | docs/research/2026-12-compiler-cost-and-bootstrap.md (bind = 14 % of a genki build on a cache hit); ADR-0036 (bind cache key); P-173, P-183, P-188 (stub writing rules); `driver/` `BindRunner`, `BindingCache`, `GoBindings`, `stubgen/` (1.7 k lines), `frontend/SourceNames` |

## Goal
`go list`, `gokt-bind`, the binding cache and the Kotlin stub generation run in the native `gokt`; the generated stubs are kept per binding-cache key and the compiler JVM reads finished stub files instead of rebuilding them from JSON on every build.

## Scope
- in: port `BindRunner`, `BindingCache`, `GoBindings` and `stubgen` (JSON -> Kotlin stubs, `NameMapper`, `TypeMapper`, `NonNullSymbols`) to `launcher/`; stubs stored in the shared cache next to the binding JSON, written only when the key changes (P-188: unchanged files are not rewritten); the import scan that decides which Go packages to bind done with a real Kotlin lexer in the launcher (no regex over Kotlin source).
- in: the request of P-252 carries the stub directories; the JVM no longer runs `go list` or `gokt-bind` for a build.
- out: pruning the stubs (P-255).

## Acceptance criteria
- [x] stubs byte-identical to the JVM `stubgen` for every e2e app, the goldens with Go imports, the launcher and genki (cross-check test while both exist; then the JVM `stubgen` is removed or kept only for `gokt-jvm` standalone, decided in the completion note)
- [x] a warm-cache genki build spends no JVM time in binding (JFR or timing in the completion note; was 14 %)
- [ ] `check`, `e2eTest`, `interopTest`, `-p gradle-plugin check`, `launcherCheck`, bind tests green
- [ ] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-12
- Summary: for a compile request, the native `gokt` binds the Go packages and writes the Kotlin stubs. The JVM compiles with the stub files the request names and runs no Go tool for the binding.
  - **Launcher** (`launcher/src/main/kotlin`, about 3.7 k lines):
    - `SourceScan.kt`: a Kotlin lexer (nested comments, plain, raw and `$$` strings with `$name` / `${...}` templates, backticks, shebang, BOM) plus the token rules of `SourceNames`. It finds the import directives (alias, `.*`), the qualified `go.*` / `gokotlin.*` names of the code (receiver types of `fun` / `val` / `var` without the declared name), and the `@file:` annotations with their string arguments, with UTF-16 columns. No regex over Kotlin.
    - `Binding.kt` (`GoBinder`): ports `GoBindings` (request, `go list` resolution with the batched probe, `@GoBlankImport` checks, `stubsFor` with the implements / transitive / `bind.extra` passes and their messages), `BindingCache` (the same plain and closure keys, the binder's SHA-256, the go.mod-rewrite case, atomic publish), `BindRunner` and `OutputFiles` (write-if-changed, prune). Extension sources come from `gokotlin-ext/` of the toolchain's jar.
    - `StubModel.kt`, `StubTypes.kt`, `StubGen.kt`: port `stubgen` (bind JSON model, `NameMapper`, `TypeMapper`, `NonNullSymbols`, `PackageStub`, `StubGenerator`). Where the dialect differs from the JVM, the JVM's semantics are written out: UTF-16 order (`compareTo`), `\uXXXX` surrogate pairs, `Character.isLetter` for supplementary characters, Java's `\s` and ASCII-only case folding in the doc regexes, `lowercase()` of `İ` and a final `Σ`, 32-bit constant ranges.
    - Stub sets (new): the stubs of one set of bind JSON entries are generated once into `<cache>/stubs/<key>/` (files, `files.txt`, the `bind.nonNull` warnings to repeat on a hit; tmp dir + rename). The key is the entries, `bind.nonNull` and the generator (`GOKT_VERSION` + SHA-256 of the `gokt` binary). A build copies the set into `build/gokt/bindings` or `build/gokt/compile-stubs`, writing only changed files (P-188).
    - `NativeBind.kt`: `Gokt.compile`'s binding part (P-173 compile stubs vs IDE set, the IDE set after the compile, the messages). `NativeBuild.kt` calls it before the request; `CompileRequest.kt` writes `"stubs"`.
    - `BindCommands.kt`: the hidden `gokt source-names` and `gokt bind-stubs` for the cross-check.
  - **JVM**: `CompileRequest.stubs` (optional). `CompileMain` skips `GoBindings` when it is present; `Gokt.compile(..., givenStubs)`.
- Request format: **not bumped**. `"stubs"` is an optional member. A toolchain that does not know it ignores it and binds itself, which is correct but slower. The launcher sends it only to a toolchain of its own version, because the stubs follow that compiler's stdlib annotations and that version's gokt-bind JSON.
- JVM stubgen: **kept for the command line** (`gokt-jvm`, the Gradle plugin, the e2e runner, the goldens, `gokt bind` / `gokt stubs`) until P-252c moves those callers to requests; then `GoBindings`, `BindingCache`, `BindRunner` and `stubgen` go (`SourceNames` stays for `SourceFacts`). `cli/.../NativeBindingTest.kt` holds the two together until then.
- Deviations:
  - The binding runs before the JVM's parse-based layout checks (Q633).
  - Native binding is limited to the toolchain of the launcher's own version (ADR-0033 "Implemented: P-253").
  - `gokt bind` / `gokt sync` still go to the JVM as argv (Q623, P-252c).
  - Not pruned (P-255 on hold): the IDE set in `build/gokt/bindings` stays complete; only where and how often stubs are generated changed.
  - Stand-ins for dialect gaps, each naming its ticket: P-258 (stdlib), P-259 (generated Go that does not compile).
- Findings: Q630 (stdlib gaps, ticket P-258), Q631 (codegen bugs, ticket P-259), Q632 (no eviction of stub sets), Q633 (order of errors; same-version only), Q634 (two implementations until P-252c, known Unicode-level edges), Q635 (the warm `go list` calls remain, about 1.1 s on genki).
- ADRs: ADR-0033 "Implemented: P-253", ADR-0036 P-253 amendment. `docs/dialect.md` (`gokt build`, `build/gokt` layout). Docs-site texts are in the major report; `../gokotlinDocs` was not edited.
- Timing (genki app, warm caches, `build --no-cache`; machine shared with another agent's gates):
  - JFR stage shares of the compiler JVM. Native request path: no bind stage (0 samples; frontend 72 %, IrToGo 10.5 %, lowerings 6.5 %). `gokt-jvm` on the same project: bind 13.7 % (145 cpu + 49 native-wait samples).
  - Wall time, median of 3: native 17.8 s, `gokt-jvm` 19.1 s.
  - The native warm binding alone (`gokt bind-stubs`, 102 stub files from the stub-set cache) takes 1.1 s, nearly all of it `go list` (probe 0.6 s, `go list std` 0.2 s).

- Verification (targeted; the full gate `check` and `-p gradle-plugin check` is the sentinel's: the plugin and `gokt-jvm` keep the command-line binding, unchanged here):
  - `./gradlew :cli:installDist launcherSync launcherCheck`: green, all 5 steps. `gokt/` regenerated (7 new files); launcher unit tests include the new `BindingTest` (9 cases); step 4's build / run / clean through the launcher match the JVM CLI.
  - `./gradlew :cli:test :compiler:driver:test`: green (cli 160 tests, driver 274 + 1 skipped). New: `NativeBindingTest` (3 cases), `CompileMainTest` "a request that names the stubs compiles with them and binds nothing".
    - Source names: identical for all 1018 Kotlin files of the checkout plus 12 hard cases.
    - Stubs: byte-identical, same file lists and same messages for 24 e2e apps, the launcher, and every golden case that names a Go package (two cases fail to bind on both sides alike). After each native bind the JVM found every cache entry (no `bind cache miss`).
  - `./gradlew e2eTest interopTest`: 24 and 9 passed. `(cd bind && go vet ./... && go test ./...)`: ok. `./gradlew goldenTest`: 482 passed.
  - Genki (copies of `~/.cache/gokt-bench/genki` in /tmp, rt replaced by the checkout's). `gokt-jvm build` against the native `gokt build` for the root and `app`:
    - `build/gokt/bindings` (104 files) and `build/gokt/compile-stubs` (102 files) are byte-identical.
    - `gen/` is identical, after replacing the copy's directory name in the absolute `//line` paths of the library sources.
  - `tests/e2e/http_server` built by the native `gokt`: `gen/` and `build/gokt/bindings` are identical to `gokt-jvm build`'s. A `--no-cache` rebuild hits every binding cache entry and the stub set.
