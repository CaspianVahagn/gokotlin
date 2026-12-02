# 0010 · IDE analysis model: Gradle-imported modules with `stdlib/src` as the only stdlib

## Status

Accepted (Gradle-side evidence complete; the IntelliJ GUI check is pending user verification, see `docs/ide.md`)

## Date

2026-12-02

## Context

S8-03: a gokotlin `.kt` file opened in IntelliJ had no highlighting, unresolved imports and no run entry. The dialect sources (`stdlib/src`, `tests/golden`, `tests/debug`, `tests/e2e/*`, `tests/cli/*`) were in no Gradle source set; the stdlib declares `package kotlin` (ADR-0001, stdlib-compilation mode) and would clash with the JVM stdlib; the `go.*` stubs (ADR-0009) exist only after `gokt build`. Question of the spike: can the bundled Kotlin plugin (K2) analyse a plain Gradle module whose only stdlib is `stdlib/src`, without a custom IntelliJ plugin?

## Decision

1. **One analysis-only Gradle module per dialect root**, declared in `settings.gradle.kts` (`:ide-e2e-<name>`, `:ide-cli-<name>`, `:ide-golden`, `:ide-debug`) with `projectDir` = the real directory (so the IDE shows the files as that module's content), plus the existing `:stdlib` (kotlin plugin applied, source root `stdlib/src`). Configuration lives in the "IDE analysis modules" section of the root `build.gradle.kts`.
2. **Source roots of a project module:** `src/main/kotlin`, the generated stubs (`<project>/build/gokt/bindings`, golden/debug: `build/gokt/ide/<module>/bindings`), and `stdlib/src` (a shared source root, also the content of `:stdlib`). A project dependency on `:stdlib` was not used: it would need the stdlib to be compiled to classes for the Gradle probe, which the JVM backend cannot do.
3. **Compiler arguments** mirror `Session.kt` (ADR-0001): `-Xstdlib-compilation -Xallow-kotlin-package -Xdont-warn-on-error-suppression -no-stdlib -no-reflect -no-jdk`, and no `kotlin-stdlib` on the compile/runtime classpaths. The IDE reads these from the Gradle model (the arguments of `compileKotlin`).
4. **Analysis-only:** `compile*`, `jar` and `process*` tasks of these modules are disabled unless `-PideProbe` is given; `build` / `check` list them as SKIPPED and do no work. No frontend-bridge code changed.
5. **Stubs:** `gokt stubs` (CLI) writes the stubs without compiling (project mode: the project's imports; `--sources <dir>... --work <dir>`: loose sources such as the golden cases, offline module); `./gradlew ideStubs` runs it for every module. The stubs carry `@file:Suppress("WRONG_MODIFIER_TARGET", "NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED", "ABSTRACT_MEMBER_NOT_IMPLEMENTED", "REDECLARATION")` because a JVM-platform analysis flags `external class` / `external val`, and a Go struct that embeds interfaces; the bridge runs no platform checkers and is unaffected.
6. **Run:** shared `.run/*.run.xml` Gradle configurations (`goktRun`, `goldenTest -Pcase=`, `e2eTest`, `ideStubs`); `goktRun` is a Gradle `Exec` of the installed `gokt`.

## Evidence (spike)

Probe = the Kotlin Gradle plugin compiling a module with exactly these arguments (`./gradlew -PideProbe :ide-...:compileKotlin`); the K2 frontend runs first and reports every diagnostic, the JVM backend then fails (`Class kotlin/ranges/ClosedRange is not found`) which is expected and ignored.

| Module | Result |
|---|---|
| `:stdlib` (all of `stdlib/src`) | 0 frontend errors (after `VIRTUAL_MEMBER_HIDDEN` was added to the `@file:Suppress` of `ranges/Ranges.kt`) |
| `:ide-e2e-io_writer`, `http_server`, `json`, `third_party`, `:ide-cli-hello` | 0 frontend errors, `fprintf`, `Writer`, `Builder`, `toByteArray`, `uppercase`, `println` resolve (to the stubs / `stdlib/src`) |
| `:ide-cli-broken`, and a type error put into `io_writer/Main.kt` | the error is reported at its line (`Initializer type mismatch: expected 'Int', actual 'String'`) |
| `:ide-golden`, `:ide-debug` | **not isolated**: every case is in the default package, so declarations clash across files (`Redeclaration`, `Conflicting overloads`, 895 errors in the probe). The stubs and `stdlib/src` are clean |

What the probe showed that is not obvious:

- With the JDK on the classpath K2 maps `kotlin.String` / `CharSequence` to `java.lang` types and reports errors in `String.kt` and `Aggregates.kt`; `-no-jdk` removes them.
- The JVM checkers (not run by the bridge) flag `external class`, `external val` and, for `ranges/Ranges.kt`, `iterator()` hiding `Iterable.iterator()`; the `@file:Suppress` lists above handle both. K2 honours error suppression when `-Xdont-warn-on-error-suppression` is set.

## Not verified

The IntelliJ editor itself: the probe uses the Gradle plugin's K2 run, the IDE uses the same frontend with the arguments imported from the Gradle model. The open risks, each checked by the manual steps of `docs/ide.md`: the IDE adds the project JDK to the module regardless of `-no-jdk` (then `String.kt` shows errors, the user files do not); the IDE ignores a flag. If the IDE cannot resolve `kotlin.*` from sources, the fallback of the ticket is a generated "IDE stdlib" jar of the declarations, then a plugin (a separate ticket).

## Consequences

- `./gradlew build` / `check` unchanged in outcome; the IDE modules appear as SKIPPED tasks.
- The golden and debug directories cannot be analysed per case (default package, one module): follow-up S8-04. Meanwhile a case is edited as a project (`tests/e2e/<name>`), the stub files and the real golden runner are the check.
- Stub regeneration is manual (`ideStubs`, then Gradle sync); automatic regeneration needs a sync trigger (`org.jetbrains.gradle.plugin.idea-ext` task triggers) or a plugin.
- `docs/ide.md` is the user-facing description; `docs/dialect.md` is unchanged (no language behaviour changed).

## Alternatives rejected

- **Everything in one module.** `main` and the classes of the 140 golden cases clash; the stubs of different projects clash.
- **Project dependency `:ide-x -> :stdlib`.** The stdlib cannot be compiled by the JVM backend, and the probe needs the compile.
- **A generated "IDE stdlib" jar.** Kept as the fallback; it hides the sources (go-to-declaration would open a stub, not `stdlib/src`).
- **A custom IntelliJ plugin.** Out of scope unless the GUI check fails.
