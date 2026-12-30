# Verification

Commands need the toolchain: `mise exec -- ./gradlew ...`. Never `./gradlew --stop`: the daemons are shared with the owner's IDE and other trees.

## Compare with JVM Kotlin

```bash
mise exec -- ./gradlew -q :cli:installDist            # after every compiler, stdlib or rt change
.claude/skills/gokotlin-compiler-engineer/scripts/compare-jvm.sh path/to/file.kt [tree]
```

It runs the file on the JVM, as a normal build and with `--prod`, and prints `SAME`, `SAME-PROD` or the differences, plus `gofmt` and `go vet` findings. The generated Go stays in the printed work directory: read it.

- The file has any name, `fun main()` in the default package and imports nothing from `go.*` or `gokotlin.*` (the JVM has none). Interop is tested with an e2e or golden case.
- Print labels with the values, so that a difference names its line. Sort what comes from a map or a set.
- Test a refused form in a file of its own: one error hides the rest.
- `SAME` of a program that prints nothing interesting proves nothing. Print `== null`, the type tests and the element count, too.

## Goldens

```bash
mise exec -- ./gradlew goldenTest -Pcase=<name>                 # exactly one case, the exact name
mise exec -- ./gradlew goldenTest -Pcase=<name> -PupdateGolden  # writes .go; then read the diff
mise exec -- ./gradlew goldenProdTest -Pcase=<name>
```

- A case is `tests/golden/<case>/<case>.kt` with `.out` and `.go`, or `.err` for a refused program. Other suffixes: `docs/spec/07-test-harness-and-cli.md`.
- `.out` comes from the JVM run, never from the Go run.
- `-PupdateGolden` writes `.go` only. It accepts wrong code without a word: the diff is the review.
- Also run the existing cases near your change: `grep -l` over `tests/golden/*/*.kt` for the construct. For many cases start the runner once: its directories may be given with `--golden`, so link the cases into a temporary directory (`main` of `gokotlin.tests.GoldenRunnerKt`, arguments as in the root `build.gradle.kts`).
- Choose the related cases by their content, never by their names, and take the union of:
  1. every spelling of the construct in the `.kt`, also those that make it without naming it (for arrays `Array<`, `arrayOf`, `vararg`; for `T` = `Unit` also `<Unit>`),
  2. the cases that name the tickets of the code around your change: if you add a branch to a shared function (`convertGo`, `exprAs`, `differ`), read its callers, and `grep -l` the ids in their KDoc (`P-696`) over the `.kt` files,
  3. every case whose `.go` the batch has changed so far.

  The 412 cases of P-784 were picked by words in the case name (`array`, `vararg`, `generic`, `nullable`, `map`), which left out 49 of the 130 with `arrayOf` and 46 of the 96 with `vararg`; both regressions were in those.
- An error of a lowering stops the pipeline before code generation reports its own: do not mix both kinds in one `_unsupported` case.
- Checks that prove nothing: old XML in `build/test-results` after a Gradle start that failed; a sample project compared against its committed `gen/` without deleting it first; "worked before" that was not run on the unchanged compiler.
- A `.header` case compiles all sources as one program; only a `.library` case runs in library mode. A rule that treats libraries differently fails there with a `go vet` error that no build has: test it in `HeaderLibraryRoundTripTest`.
- `--update-golden` writes `.go`, `.header` and `.demand`, never `.err`: copy the messages of a run and read them.
- Generated probes share a prelude, and one line of it can decide the result: `class E : D<Unit> by DU()` hid 14 programs (P-784). Leave out what a probe does not need.
- Compare many small programs with the JVM in one compile: each in a package of its own, one `K2JVMCompiler` call, `main` by reflection. A JVM for each program takes the machine from the other lanes.
- For regressions in refusals compare the sets of refused functions of the old and the new compiler; a Go type check stops after 10 errors.
- Save the generated Go of a probe before the first edit and diff it afterwards: the output can be the same while the Go of working programs changed.
- The full suites are run by the sentinel after a batch, not by you.
- For a matrix (type pairs times uses) generate small functions and compare them with the JVM in one program. In P-778 this found function values, sequences and `q.sumOf { }`, which hand-written examples had missed.
- `pgrep -f` in a wait loop matches the loop itself.

## Unit and Go tests

- `:compiler:backend:test :compiler:driver:test :compiler:frontend-bridge:test :stdlib:checkStdlib` in **one** Gradle call; `:stdlib:checkStdlibExt` if `stdlib/ext` changed; `launcherSync` if the Go of the launcher changes.
- `(cd rt && gofmt -l . && go vet ./... && go test ./...)`, the same in `bind`.
- Do not rebuild the jars while a test run of the same tree is going: it fails with `NoClassDefFoundError` or `NoSuchMethodError`, which is not your bug.
- Repeat a check only when its inputs changed.

## Memory and parallel work

The machine has 31 GB, and parallel test runs have crashed it. Prefix heavy commands with `scripts/heavy.sh`, which queues them over all trees by free memory:

```bash
H=.claude/skills/gokotlin-compiler-engineer/scripts/heavy.sh
$H mise exec -- ./gradlew :compiler:backend:test :compiler:driver:test
PROBE=1 $H mise exec -- ./gradlew -q :cli:installDist     # compiling and up to 5 cases
```

- `compare-jvm.sh` queues itself. Do not nest or poll the queue; waiting is normal.
- One Gradle call at a time per tree. Go tests and reading can go on beside it.
- Put work files in `/mnt/volume1/agent-scratchpad/<ticket-or-task>/`, never in `/var/tmp` or `/tmp` (`/tmp` is memory). Delete the folder when the ticket is done, after checking it for unpushed work.
- Start background commands with `</dev/null` and a `timeout`, and end only processes that you started, by their id.
- The shell is zsh: quote globs (`--include='*.kt'`), an unmatched one stops the command.

## Performance

If the change adds work at run time, write a small Go or Kotlin benchmark and compare the old and the new compiler in the order A B B A. Numbers from a loaded machine are only a hint; say so in the report.
