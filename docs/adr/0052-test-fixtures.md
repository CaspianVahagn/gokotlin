# 0052 · Test fixtures: `src/testFixtures/kotlin`, ordinary Go files that only a test build has

## Status

Accepted

## Date

2026-12-13

## Context

P-296 (GK-029, Q505). A Kotlin test is a `_test.go` file (ADR-0031), which Go compiles into the tests of its own package only. A helper that the tests of several packages share (`const val TEST_IMAGE`, a fake, a fixture builder) cannot live in a test source: P-159 turned the use from another package into a diagnostic. Putting the helper into `src/main/kotlin` made it a production declaration (the program links it, the exported library API carries it, and its test-only dependencies leak into the production compile). The owner decided on 2026-12-13 (reversing "diagnostic only", 2026-12-10) for a source set like Gradle's `java-test-fixtures`: `src/testFixtures/kotlin`, seen by `gokt test`, the Gradle plugin and the IDE, not built by `gokt build`.

Constraints: a fixture of Kotlin package `q` must be usable from the tests of `q` and of `r` with the Kotlin package kept (`import q.FakeClock`, no rename); `internal` declarations of `q` must stay usable from its fixtures (as they are from its tests); the output stays readable Go; `go vet ./...` and `go test ./...` of `gen/` work without extra flags.

## Decision

1. **A fixture file is an ordinary Go file of the package its Kotlin package maps to.** `src/testFixtures/kotlin/q/Fixtures.kt` becomes `gen/q/Fixtures.go` (not `_test.go`), in Go package `q` next to `q`'s main files. The tests of `q` and of `r` import `q` as always and see the fixtures like any exported declaration; `internal` of `q` is visible to the fixture because it is the same Go package. The Kotlin package, the Go package and every name are the ones the file would have in `src/main/kotlin`; nothing is renamed or moved.
2. **Only a test build has them.** `gokt test` and `gokt build --tests` list the files of `src/testFixtures/kotlin` in the compile request (optional member `fixtures`, the format is not bumped) and the driver compiles them with the project; `gokt build` does not list them, so they are neither analysed, generated nor linked, and `gen/` is pruned to the files of that build: after `gokt test`, a `gokt build` removes `gen/q/Fixtures.go` again, and the program built from it has no symbol of a fixture (checked by `go tool nm` in the e2e case `test_fixtures`). The directory is a convention like `src/main/resources`, no `gokt.yaml` key (the key `test` still names the tests).
3. **Visibility is checked by the compiler, not by Go.** `TestBoundary` (P-159) gets the fixture files: a use of a fixture declaration from a file that is neither a test nor a fixture is an error at the use (`'TEST_IMAGE' is declared in the test fixtures of q (src/testFixtures/kotlin), which only gokt test builds; main sources cannot use it: move the declaration to src/main/kotlin, or use it from a test`), and a fixture that uses a declaration of a test source is one too (a non-test Go file does not see a `_test.go` file, not even of its own package): `move the declaration to src/testFixtures/kotlin`. The P-159 message about a test declaration used from another package names the same fix. Fixtures see each other, the main sources and `kotlin.test`.
4. **Four consumers agree on the directory.** The native launcher (`Resolve.kt`: `fixtureSources`, part of `appSources`, `compiledSources`, the digest of a no-op build, the binder: the `go.*` imports of fixtures are bound for the IDE also in a build without the tests, through `uncompiledTests`), the JVM compile (`CompileRequest.fixtures`, `ProjectLayout.fixtureSources`, `Driver.compile(fixtureSources)`), the Gradle plugin (a source root next to `src/test/kotlin`, input of `goktTest` and `goktStubs`) and the IDE setup (`docs/ide.md`: the Gradle plugin's source root is what IntelliJ reads) use `src/testFixtures/kotlin`.

## Amendment (P-307, GK-115, owner 2026-12-13): fixtures of `path:` dependencies

Decision 2 is widened (option A, as Gradle's `testFixtures(project(..))`): `gokt test` and `gokt build --tests` also list the `src/testFixtures/kotlin` files of every `path:` dependency of the project's `gokt.yaml` in the compile request. They are part of that library's sources (`Resolve.kt` `ResolvedLibrary.sources`, so the digest of a no-op build and the binder see them) and of the request's `fixtures` member (`ResolvedProject.allFixtureSources`), so decisions 1 and 3 apply unchanged: an ordinary Go file in the library's Go package (`gen/shop/dsl/CartFixtures.go`, `internal` of the library visible), usable from the project's tests, an error from a main source, absent from a build without the tests (`gen/` is pruned). `ProjectLayout.of` keeps a library's fixture file out of the project's own sources. Not widened: `module:` dependencies (the fixtures of a module are not part of what a build takes from it) and libraries that are only required by another library (a `path:` entry is honoured only in the project that is built, ADR-0045 #3). Consumers (decision 4): launcher `Resolve.kt` / `CompileRequest.kt`, `ProjectLayout.of`, the Gradle plugin (source roots and inputs of `goktTest` / `goktStubs` for each `path:` library; a library that is a Gradle project of the build has the root as its own), `docs/ide.md`.

## Consequences

- A package that has only fixtures and tests still builds in `gokt test`; the Go package exists in `gen/` only during the test build.
- While `gen/` holds a test build, a plain `go build ./gen/...` compiles the fixtures too. `gen/` is generated output, and every `gokt build` / `gokt run` regenerates and prunes it; nobody ships it. The exported library tree of `gokt export` (a build without the tests) has no fixture.
- In a build without the tests, a main source that names a fixture gets the frontend's `unresolved reference` (the fixture is not analysed), not the message of item 3; `gokt test` gives the message. The same holds for a main source that uses a test declaration of its own package (Q505). The IDE, which analyses the fixtures with the sources, does not flag the use at all; the next `gokt test` or `gokt build` does.
- A fixture is compiled with the project, so its Go imports (`import go.*`) are bound like the tests' and its API names follow the normal naming rules (exported = capitalised, D22).

## Rejected

- **Go package `q/testfixtures`** (Go's `testutil` convention, one package per Kotlin package): the Kotlin package of the fixture would differ from the package of its code (`q.testfixtures`), so it could not see `internal` of `q` (a different Go package) and the import in the tests would read `import q.testfixtures.FakeClock`; names would depend on where a file lives.
- **A build tag (`//go:build gokttest`, `gokt test -tags gokttest`)**: it keeps the package, and a plain `go build ./gen/...` would be safe even with stale files, but `go vet ./...` and `go test ./...` of `gen/` would need the tag (an IDE, `gopls` and every manual `go test` must be told), and every generated fixture would carry a constraint line. Generating the fixtures only in a test build already keeps them out of a production build.
- **An annotation `@TestShared`** that moves a declaration into such a package: the declaration is away from where it is written, and the IDE has no way to know what it moves.
- **Keeping only the diagnostic** (P-159): the helper then lives in the main sources and leaks into production.
- **Compiling the fixtures in every build and only not writing them**: a production build would analyse test-only code (and need its Go bindings), slowing it and failing it for a fixture error; the reward is the nicer message of item 3 in a build without the tests, recorded as a consequence instead.
