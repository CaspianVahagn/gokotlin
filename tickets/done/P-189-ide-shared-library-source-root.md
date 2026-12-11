# P-189 · IDE: a `path:` library inside the same Gradle build is a module dependency, not a second source root

| Field | Value |
|---|---|
| Stage / WP | S8 tooling (owner report 2026-12-11, genki) |
| Depends on | P-145 (library sources as IDE roots), P-169 / P-170 (workspaces) |
| Route | major |
| Spec | docs/adr/0045-gokotlin-library-dependency.md, `gradle-plugin/src/main/kotlin/gokotlin/gradle/GokotlinPlugin.kt` (source set wiring) |

## Goal
In a Gradle build that contains both a gokotlin library and a project depending on it via `dependencies: - path:`, IntelliJ shows no false "Conflicting overloads" in the library's files.

## Background
genki (`/home/caspian/development/gokotlin/genki`): the root project is the library (`src/main/kotlin`), `app/` is the program with `dependencies: - path: ..`, and `examples/hello/.genki` is another project of the build. After a Gradle sync every `class` / `fun` in the library is red, for example `openStore` in `src/main/kotlin/genki/sentinel/store/Store.kt:52`: "conflicting overloads", and the declaration it conflicts with is itself. Classes show "Redeclaration", for example `data class User` in `src/main/kotlin/genki/sentinel/store/Repos.kt:7`, which is declared only once in all of genki.

Cause (to confirm): `GokotlinPlugin` lines ~102-116 add each `path:` library's source dir (and the entries of `build/gokt/dependencies.txt`) to the consumer's `main` Kotlin source set. When that dir is also the `main` source root of another project in the same build, two IntelliJ modules own one source root, and the Kotlin plugin sees every file twice.

## Scope
- in: when a `path:` (or `dependencies.txt`) source root lies inside another project of the same Gradle build that applies the gokotlin plugin, the consumer gets a project dependency on that project (IDE module dependency) instead of the source root; roots outside the build (Go module cache, a library outside the build) stay source roots as today. Keep `goktBuild` inputs (`dependencySources`) unchanged. `-PideProbe` (`compileKotlin` with zero `e: file:` lines) must keep working for the consumer: decide how the probe sees the library (e.g. the library's classes dir, or a probe-only srcDir) and note it in the ADR-0045 amendment.
- in: reproduce first. A TestKit workspace fixture (library root + app with `path: ..`) whose IDE model (`idea` / tooling model, or the resolved source sets) shows the library root in exactly one project; record the genki reproduction in the completion note.
- out: IntelliJ plugin changes, unless the fix cannot be made in the Gradle model (then say why in the note).

## Acceptance criteria
- [x] TestKit test: in a build with library + consumer, no directory is a Kotlin source root of two projects; the consumer depends on the library project
- [x] `-PideProbe compileKotlin` of the consumer reports zero `e: file:` lines and still reports a real error
- [x] A library from the Go module cache, or a `path:` library outside the build, is still a source root of the consumer
- [ ] genki: after a Gradle sync, `Store.kt` shows no "Conflicting overloads" and `Repos.kt` no "Redeclaration" (owner check, describe the steps in the note)
- [x] Definition of Done (CLAUDE.md); `docs/ide.md` and the docs site libraries / multi-program pages updated if the IDE behaviour described there changes

## Completion note
- Date: 2026-12-11
- Reproduction: a TestKit fixture with genki's layout (`gokt init shop`, the root's `Main.kt` replaced by a library file `shop/store/Store.kt` with `data class User` and `fun openStore(path: String)`, `gokt add app app --uses .`, so `app/gokt.yaml` lists `path: ..`) read before the fix: `src/main/kotlin` of the root was a Kotlin source root of `:` and of `:app` (`sharedRoots() == {…/shop/src/main/kotlin=[:, :app]}`), with `app/build/gokt/dependencies.txt` naming the same directory, as in genki. genki itself was not touched or built.
- Summary: `GokotlinPlugin` (`libraryProjects`, new top-level function): a `path:` library whose directory is the project directory of another project of the build that applies the gokotlin plugin, has no `path:` entries of its own and whose source directory is the library's `source`, is a project dependency (`implementation(project(<path>))`, added in `afterEvaluate`) of the consumer instead of a source root; the library project is evaluated first (`evaluationDependsOn`), so a root program with a library below it (P-170) decides the same way. The source-root provider drops these roots, also when `build/gokt/dependencies.txt` lists them. Libraries outside the build (beside it, Go module cache) stay source roots. `dependencySources` (goktBuild / goktStubs inputs) are unchanged. `-PideProbe` adds no project dependency and keeps the library sources as a probe-only source root (the library's `compileKotlin` produces no usable JVM classes; ADR-0045 amendment P-189). An invalid `gokt.yaml` gives no project dependencies and fails where it did before.
- Why the module dependency resolves in the IDE: the consumer module then also sees the library module's copies of the stdlib and `go.*` stubs; K2 finds classes in the own module first and treats equal top-level functions of two modules as one candidate (`ConeEquivalentCallConflictResolver`, checked in the 2.4.21 sources: only declarations of one module are never equivalent). The library's `internal` declarations are now red in the app, as gokt reports them.
- Tests (`GokotlinPluginTest`): new "a path library that is a project of the build is a module dependency of its consumer, not a second source root, and the probe still sees it (P-189)": `:app:goktRun` prints `store:ada`; the IDE model (an init script that registers an `ideModel` task per project printing the `main` Kotlin srcDirs and the resolved `compileClasspath` components) has no shared root, `:app` depends on `:`, no `kotlin-stdlib`; `:app:assemble :app:goktBuild` has `:app:compileKotlin` SKIPPED, a second run is UP-TO-DATE and reuses the configuration cache; `-PideProbe --continue :compileKotlin :app:compileKotlin` gives zero `e: file:` lines, and one (`app/src/main/kotlin/Main.kt:`, type mismatch) after a wrong use of `openStore`. Added IDE-model checks: P-169 (`:app-a`, `:app-b` depend on `:core`, no shared root), P-170 (root program and `:app1` depend on `:core`: the evaluation-order case), P-145 (a library outside the build is still a source root, no project dependency).
- Deviations from ticket/spec (+ ADR link): none in behaviour; choice for the probe recorded in the ADR-0045 amendment "Amended in P-189". Q511 resolved.
- Docs: `docs/ide.md`, `docs/dialect.md` (one sentence), ADR-0045; docs site `start/ide`, `start/libraries`, `start/multi-program`, `start/project-layout`, `decisions/tooling`; `pnpm run publish` ran.
- Findings / open questions added to docs/open-questions.md: Q529 (a library outside the build used by two projects of the build is still a root of both; the consumer module sees the library's tests), Q530 (IntelliJ itself is the owner's check). Q511 set to resolved.
- Owner check in genki (needs a plugin with P-189: the next release, or temporarily `includeBuild("<gokotlin checkout>/gradle-plugin")` in genki's `pluginManagement` with `gokotlin { goktHome = file("<checkout>/cli/build/install/gokt"); bindDir = file("<checkout>/bind") }` after `./gradlew :cli:installDist` in the checkout; revert afterwards):
  1. In genki: `./gradlew goktSync`, then in IntelliJ "Reload All Gradle Projects" (the gokotlin IntelliJ plugin runs `goktSync` itself).
  2. Optional, without the IDE: `./gradlew :app:dependencies --configuration compileClasspath` lists `project :`; `app/build/gokt/dependencies.txt` still names `genki/src/main/kotlin` (expected: that file is gokt's list, the plugin no longer turns that entry into a root of `app`).
  3. Project Structure, Modules: `genki.app.main` has a module dependency on `genki.main`, and its Sources tab no longer lists `genki/src/main/kotlin`.
  4. Open `src/main/kotlin/genki/sentinel/store/Store.kt:52` (`openStore`): no "Conflicting overloads"; `Repos.kt:7` (`data class User`): no "Redeclaration". In `app/`, a use of `openStore` / `User` resolves and Go to declaration opens the root's file.
- Verification (2026-12-11, targeted per owner instruction; the sentinel runs the full gate): `./gradlew :cli:installDist` PASS; `./gradlew -p gradle-plugin test --tests '*P-189*'` before the fix FAIL (shared root, the reproduction above), after it PASS; `./gradlew -p gradle-plugin test --tests '*P-189*' --tests '*P-145*' --tests '*P-169*' --tests '*P-170*' --tests '*P-173*' --tests '*IDE model*'` 8/8 PASS (P-189, P-145, P-169, both P-170, P-173, the IDE-model probe, P-45 by the filter).
