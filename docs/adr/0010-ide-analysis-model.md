# 0010 · IDE analysis model: Gradle-imported modules with `stdlib/src` as the only stdlib

## Status

Accepted (Gradle-side evidence complete; the IntelliJ GUI check is pending user verification, see `docs/ide.md`)

## Date

2026-12-02

## Context

S8-03: a gokotlin `.kt` file opened in IntelliJ had no highlighting, unresolved imports and no run entry. The dialect sources (`stdlib/src`, `tests/golden`, `tests/debug`, `tests/e2e/*`, `tests/cli/*`) were in no Gradle source set; the stdlib declares `package kotlin` (ADR-0001, stdlib-compilation mode) and would clash with the JVM stdlib; the `go.*` stubs (ADR-0009) exist only after `gokt build`. Question of the spike: can the bundled Kotlin plugin (K2) analyse a plain Gradle module whose only stdlib is `stdlib/src`, without a custom IntelliJ plugin?

## Decision

1. **One analysis-only Gradle module per dialect root**, declared in `settings.gradle.kts` (`:ide-e2e-<name>`, `:ide-cli-<name>`, and per case `:ide-golden-<case>`, `:ide-debug-<case>` since S8-04) with `projectDir` = the real directory (so the IDE shows the files as that module's content), plus the existing `:stdlib` (kotlin plugin applied, source root `stdlib/src`). Configuration lives in the "IDE analysis modules" section of the root `build.gradle.kts`.
2. **Source roots of a project module:** `src/main/kotlin`, the generated stubs (`<project>/build/gokt/bindings`, golden/debug: `build/gokt/ide/<module>/bindings`), and `stdlib/src` (a shared source root, also the content of `:stdlib`). A project dependency on `:stdlib` was not used: it would need the stdlib to be compiled to classes for the Gradle probe, which the JVM backend cannot do.
3. **Compiler arguments** mirror `Session.kt` (ADR-0001): `-Xstdlib-compilation -Xallow-kotlin-package -Xdont-warn-on-error-suppression -no-stdlib -no-reflect -no-jdk` (and, since S8-04, `-XXLanguage:+FullValueClasses`: a `value class` without `@JvmInline` is the dialect's, S3-14; and, since P-514 (Kotlin 2.5), `-XXLanguage:-IntrinsicConstEvaluation`, else the `-PideProbe` analysis accepts a `const val` that gokt refuses, and so would an IDE whose compiler has 2.5's constant evaluation; IntelliJ 2026.2 reports it either way), and no `kotlin-stdlib` on the compile/runtime classpaths. The IDE reads these from the Gradle model (the arguments of `compileKotlin`).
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
| `:ide-golden`, `:ide-debug` (S8-03 layout: one module per directory) | **not isolated**: every case is in the default package, so declarations clash across files (`Redeclaration`, `Conflicting overloads`, 895 errors in the probe). Replaced by per-case modules, see the S8-04 amendment |

What the probe showed that is not obvious:

- With the JDK on the classpath K2 maps `kotlin.String` / `CharSequence` to `java.lang` types and reports errors in `String.kt` and `Aggregates.kt`; `-no-jdk` removes them.
- The JVM checkers (not run by the bridge) flag `external class`, `external val` and, for `ranges/Ranges.kt`, `iterator()` hiding `Iterable.iterator()`; the `@file:Suppress` lists above handle both. K2 honours error suppression when `-Xdont-warn-on-error-suppression` is set.

## Not verified

The IntelliJ editor itself: the probe uses the Gradle plugin's K2 run, the IDE uses the same frontend with the arguments imported from the Gradle model. The open risks, each checked by the manual steps of `docs/ide.md`: the IDE adds the project JDK to the module regardless of `-no-jdk` (then `String.kt` shows errors, the user files do not); the IDE ignores a flag. If the IDE cannot resolve `kotlin.*` from sources, the fallback of the ticket is a generated "IDE stdlib" jar of the declarations, then a plugin (a separate ticket).

## Consequences

- `./gradlew build` / `check` unchanged in outcome; the IDE modules appear as SKIPPED tasks.
- Golden and debug cases are analysed per case since S8-04 (amendment below).
- Stub regeneration is manual (`ideStubs`, then Gradle sync); automatic regeneration needs a sync trigger (`org.jetbrains.gradle.plugin.idea-ext` task triggers) or a plugin.
- `docs/ide.md` is the user-facing description; `docs/dialect.md` is unchanged (no language behaviour changed).

## Alternatives rejected

- **Everything in one module.** `main` and the classes of the 140 golden cases clash; the stubs of different projects clash.
- **Project dependency `:ide-x -> :stdlib`.** The stdlib cannot be compiled by the JVM backend, and the probe needs the compile.
- **A generated "IDE stdlib" jar.** Kept as the fallback; it hides the sources (go-to-declaration would open a stub, not `stdlib/src`).
- **A custom IntelliJ plugin.** Out of scope unless the GUI check fails.

## Amendment (S8-04): one module per golden / debug case

Problem: `tests/golden` (140 cases) and `tests/debug` (3) are all in the default package; one module over a directory reports `Redeclaration` / `Conflicting overloads` across cases.

Options considered:

- **(b) generated per-case modules without moving files** (a `kotlin.srcDir(...)` with `include("<case>.kt")`, or a generated directory with symlinks). Gradle-side an include filter works (the Kotlin Gradle plugin compiles only the matching file), but the IDE side does not need to: IntelliJ associates a file with a module by **content root**, and the Gradle model only carries the filter as `ExternalSourceDirectorySet.patterns`, which is not a per-file ownership (140 modules with the same content root `tests/golden`; which one a file belongs to is then arbitrary). A symlink directory per case has its own content root, but the file the user opens (`tests/golden/args.kt`) is a different virtual file than `build/ide-golden/args/args.kt` and belongs to no module. Neither can be verified without the GUI, and the symlink variant is wrong by construction, so it was not built.
- **(a) one directory per case (chosen).** `git mv tests/golden/<case>.* tests/golden/<case>/` (424 files renamed, history kept; the same for `tests/debug`, whose `break.dlv` scripts moved next to `fib.kt`). The golden runner already knew directory cases (`Case.discover`: a directory with `.kt` files, `<name>.<suffix>` next to them); the only change is that diagnostics and `//line` paths are relative to the case directory (`Driver.compile(root = case.dir)`), so every expected `.go` and `.err` stays byte-identical. `-Pcase=<name>`, the case names and `goldenTest` are unchanged.
- (c) an IntelliJ plugin with per-file modules: not needed.

Decision: `settings.gradle.kts` includes `:ide-golden-<case>` / `:ide-debug-<case>` with `projectDir` = the case directory; the old `:ide-golden` / `:ide-debug` are gone. The source roots of a case module are the case directory, the shared stubs directory of its kind (`build/gokt/ide/ide-golden/bindings`: the `go.*` stubs of every case, written by one `gokt stubs --sources tests/golden` run, `ideStubsGolden` / `ideStubsDebug`) and `stdlib/src`. Compiler arguments and the analysis-only rule are unchanged.

Evidence:

| Check | Result |
|---|---|
| `./gradlew -PideProbe --continue :ide-golden-go_iface_writer:compileKotlin :ide-golden-args:compileKotlin` | 0 `e: file:` lines (only the expected JVM backend failure `Class kotlin/ranges/ClosedRange is not found`) |
| the same after appending `val brokenProbe: Int = "x"` to `tests/golden/args/args.kt` | `e: file:///…/tests/golden/args/args.kt:35:22 Initializer type mismatch: expected 'Int', actual 'String'` (the file is really analysed; the change was reverted) |
| `./gradlew goldenTest` after the move | 143 passed, 0 failed, no `.go` golden changed |
| all 143 case modules probed (`--max-workers=3 -Pkotlin.daemon.jvmargs=-Xmx4g`, 1 m 21 s; with default workers the Kotlin daemon runs out of heap) | 7 `e: file:` lines in 5 cases: 3 `value_class*` cases (fixed by `-XXLanguage:+FullValueClasses`, re-probed: 0) and the two negative cases `go_iface_missing` (`Class 'Half' is not abstract ...`) and `sealed_missing` (`'when' expression must be exhaustive`), whose `.err` files expect exactly such errors |
| `./gradlew help --no-configuration-cache`, warm daemon, before: 14 IDE modules | configuring projects 0.065 s, total 0.5 s |
| the same after: 157 IDE modules | configuring projects 0.42-0.48 s, total about 1.0 s (the first run after a settings change: 1.4 s) |

Not verified: the IntelliJ editor opening `tests/golden/go_iface_writer/go_iface_writer.kt` and `tests/golden/args/args.kt` side by side without red code (manual steps in `docs/ide.md`, pending user verification), and the time a Gradle sync of 157 modules takes in the IDE (configuration time above is a lower bound).

## Amendment (S8-13): the module SDK, see ADR-0014

The IDE ignores `-no-jdk` and analyses against the module SDK, which maps `kotlin.String` / collections to `java.*`. The probe honours `-no-jdk` and cannot see these errors (it was only reproduced by removing the argument). The gokotlin plugin clears the module SDK of the analysis modules (ADR-0014); the probe stays the check for everything else.

