# 07 · Test harness & minimal CLI

## Goal

One command verifies every golden, debug and e2e case locally; `gokt build|run` compiles a Kotlin project inside a Go module.

## Golden case flow (`./gradlew goldenTest`)

```mermaid
flowchart TD
  C([case.kt]) --> Comp[compile → out/case/*.go<br/>case.library: Driver.compileLibrary with its demand]
  Comp --> CE{compile error?}
  CE -->|yes, case.err exists| ErrCmp{diagnostics match case.err?}
  ErrCmp -->|yes| Pass([PASS])
  ErrCmp -->|no| FailE([FAIL diag diff])
  CE -->|yes, no case.err| FailC([FAIL compile])
  CE -->|no| WarnExp{case.warn exists?}
  WarnExp -->|yes| WarnCmp{warnings match case.warn?}
  WarnCmp -->|no| FailW([FAIL diag diff])
  WarnCmp -->|yes| Hdr
  WarnExp -->|no| Hdr{case.header exists?}
  Hdr -->|yes| HdrCmp{each header == Lib.kt.header, program analyses with the header?}
  HdrCmp -->|header differs, --update-golden| HdrUpd[overwrite Lib.kt.header] --> Fmt
  HdrCmp -->|header differs| FailHD([FAIL golden diff])
  HdrCmp -->|header missing or program errors| FailH([FAIL header])
  HdrCmp -->|yes, no case.packages| Fmt
  HdrCmp -->|yes, case.packages| HdrProg{program against the headers: Go == case Go or File.go.header, no library Go, demand == case.demand?}
  HdrProg -->|differs, --update-golden| HdrProgUpd[write File.go.header, case.demand] --> Fmt
  HdrProg -->|Go or demand differs| FailHD
  HdrProg -->|does not compile, library Go written, or File.go.header program fails vet / run / .out| FailH
  HdrProg -->|yes| Fmt
  Hdr -->|no| Fmt{gofmt -l empty?}
  Fmt -->|no| FailF([FAIL gofmt])
  Fmt -->|yes| Vet{go vet ok? with case.vet: fails with each line of case.vet?}
  Vet -->|no| FailV([FAIL vet])
  Vet -->|yes| Gold{case.go exists?}
  Gold -->|yes| Diff{output == case.go?}
  Diff -->|no, --update-golden| Upd[overwrite case.go] --> Run
  Diff -->|no| FailD([FAIL golden diff])
  Diff -->|yes| Run
  Gold -->|no| Run[go run]
  Diff -->|yes, case.library exists| PassL([PASS: a library does not run])
  Run --> PanicExp{case.panic exists?}
  PanicExp -->|yes| Trace{stderr trace contains case.kt:line from .panic?}
  Trace -->|yes| Out
  Trace -->|no| FailP([FAIL trace])
  PanicExp -->|no| Exit{exit 0?}
  Exit -->|no| FailR([FAIL runtime])
  Exit -->|yes| Out{stdout == case.out?}
  Out -->|yes| Pass
  Out -->|no| FailO([FAIL stdout diff])
```

Case files in `tests/golden/<case>/<case>.*` (S8-04: one directory per case, so that the IDE can analyse each case as its own module; the runner also accepts a loose `<case>.kt` next to its suffix files):

| Suffix | Meaning | Required |
|---|---|---|
| `.kt` | input | yes |
| `.out` | expected stdout | yes unless `.err` |
| `.go` | expected generated Go | optional |
| `.panic` | expected `file.kt:line` substring in panic trace | optional |
| `.err` | expected gokotlin/frontend diagnostics | optional (negative case) |
| `.warn` | expected warnings of a case that compiles, all of them in report order (P-293); without it the warnings are not compared | optional |
| `.vet` | `go vet` must fail and report each line (a substring) of it; for Go that is wrong on purpose and that a compiler warning names (P-293, golden `slog_pair_warning`) | optional |
| `.escape` | what `go build -gcflags=-m` (Go's inlining and escape analysis) must print for the case's package, one substring per line; `!text`: must not print it; `#` lines are comments. Checked after the `.go` comparison, before the run, FAIL kind `escape` (P-331, goldens `notnull_slice_no_box`, `inline_pair_destructure`, `inline_pair_escape`) | optional |
| `.race` | marker (content ignored): the case runs with `go run -race` (goroutine cases, S5-06) | optional |
| `.export` | marker (content ignored): the case is compiled in export mode (an exported overload or a numbered exported name is an error, P-37, ADR-0030 #3); the same source without it builds with the mangled names | optional |
| `.packages` | marker (content ignored): the case is a multi-package project (S8-02, P-41): each Kotlin package of its `.kt` files is a Go package `goldencase/<package path>`, the package of the file with `fun main` is the program; expected `.go` files sit next to the sources by file name, vet runs on `./...` | optional |
| `.header` | the library sources (file names, one per line, `#` comments) whose library header (ADR-0045, P-198b) the compile also writes: each header must equal `<file>.header` next to its source (`Lib.kt.header`, not a `.kt` file so that neither the case nor its IDE module compiles it; `--update-golden` writes it), and the case's other sources must analyse without errors with the headers as stub sources in place of the listed files (FAIL kind `header`). The case's Go is the same as without it (goldens `header_library`, `header_cuts`). With `.packages` (P-198c) the other sources are also compiled against the headers (into `_header_program/`): each Go file must be byte-identical to the case's, or to `<File>.go.header`, a documented difference (ADR-0045, "Amended in P-198c"), in which case that program with the library's Go must pass gofmt, go vet and print `.out` too; no Go is written for the headers; the program's demand on the library (`LibraryDemand`) must equal `<case>.demand`, one line `library <kind> <key>` per helper (absent when empty). `--update-golden` writes, rewrites or deletes `.go.header` and `.demand` (goldens `header_consumer`, `header_consumer_classes`, `header_consumer_differences`) | optional |
| `.library` | the case is a library compiled alone in library mode (`Driver.compileLibrary`, ADR-0045 "Amended in P-198d"); the file is its demand, one `<kind> <key>` per line (`keyStructs lib.Point`, `erasedInterfaces lib.Box`, `inlineReferences lib.Twice`, `defaultHelpers lib.Greet.greeting`, `companionStarts lib.L`, `#` comments; no line: the empty demand). The header of every source is compared with `<file>.header` as in a `.header` case (no program analysis); the work module is `gokt-library.invalid`, the import placeholder, so gofmt and `go vet ./...` check the files as written; the `.go` files are compared; nothing runs (goldens `library_mode_empty`, `library_mode_demand`, `library_mode_demand_unknown` with `.err`) | optional |

Multi-file cases: the same directory with several `.kt` files. Diagnostics and `//line` paths are relative to the case directory (`args.kt:3:5: error: ...`). Debug cases (`tests/debug/<case>/`) additionally hold their `*.dlv` scripts.

## Debug cases (`tests/debug/`)

```mermaid
sequenceDiagram
  participant R as runner
  participant G as go build -gcflags=all=-N -l
  participant Dlv as dlv (headless / script)
  R->>G: build case binary
  R->>Dlv: dlv exec bin --init case.dlv
  Dlv-->>R: transcript
  R->>R: assert lines in case.dlv.expect appear in order
```

- runner skips debug cases with a clear SKIP when `dlv` is not on PATH (never silent pass)

## `gokt build` / `gokt run` (S8-01, S8-02)

```mermaid
sequenceDiagram
  actor U as User
  participant C as gokt
  participant D as Driver
  participant Go as go toolchain
  U->>C: gokt run
  C->>C: find go.mod (cwd upwards)
  C->>C: sources = src/main/kotlin/**/*.kt
  C->>D: compile(sources, outDir = gen/, modulePath)
  alt failure
    D-->>C: diagnostics
    C-->>U: print, exit 1
  else ok
    D-->>C: written files
    C->>Go: go run ./gen/cmd/<main>
    Go-->>U: program output
  end
```

Project convention (no config file in POC):

```
myapp/
  go.mod                 module example.com/myapp; require gokotlin/rt, third-party libs
  src/main/kotlin/…      Kotlin package a.b → Go package <module>/gen/a/b
  src/test/kotlin/…      Kotlin tests (P-45): `gokt test` writes them as `_test.go` files of their packages
  src/testFixtures/kotlin/…  test fixtures (P-296, ADR-0052): helpers for the tests of several packages; ordinary Go files of the same Go package, written by `gokt test` only
  gen/                   generated, committed or ignored by user choice
```

Packages (S8-02): each Kotlin package is a Go package, `a.b` in `gen/a/b` (import path `<module>/gen/a/b`, package clause `b`). The program is the Kotlin package of the one file that declares `fun main`; it is `package main` in `gen/cmd/<last segment>`. Rules:

- a reference to another package is `qualifier.Name` plus an import of the file (alias on a clash, `ImportRegistry`); each Go package has its own scope for name resolution (a `greet` in two Kotlin packages is `Greet` in two Go packages);
- `public` is exported (D22); `internal` is exported as soon as the project has more than one Kotlin package (Go knows only the package boundary; a single-package build is unchanged); `private` stays unexported;
- two files with `fun main`, in the same or in different packages, are an error that lists both; a file without `package` is only allowed in the program's package;
- the program's package cannot be used by another package (Go cannot import `main`), and packages must not use each other in a cycle (Go forbids import cycles): both are diagnostics, nothing is generated;
- limit: a class of one package cannot extend an open class, or implement an interface with default method bodies, of another package (diagnostic; its base struct and default functions are unexported);
- test fixtures (P-296, ADR-0052): `src/testFixtures/kotlin/q/Fixtures.kt` (`package q`) is `gen/q/Fixtures.go` in a test build (`gokt test`, `gokt build --tests`) and absent from `gokt build`, `gokt run` and `gokt export`; the tests of every package use it, a main source that uses it is a diagnostic (`TestBoundary`);
- output is sorted by package and file and byte-identical between runs.

## Constraints

- runner prints a summary table: case · stage · PASS/FAIL/SKIP
- runner exit code non-zero on any FAIL
- single-case run: `./gradlew goldenTest -Pcase=<case>`
- a full run is split over processes (P-690), since the frontend compiles one case at a time per process; `-PgoldenJobs=<n>` sets their number. A case without a result is a FAIL
- `./gradlew e2eTest`: each `tests/e2e/<app>/` is a Go module + Kotlin sources; runner calls `gokt build` then `go test ./...` in it (S5-10); a project with `src/testFixtures/kotlin` (P-296, `tests/e2e/test_fixtures`) is built with the tests, and after `go test` passed, `gokt build` without them must leave no fixture file in `gen/` and `go tool nm` of the program must show no fixture symbol
- `./gradlew interopTest`: each `tests/interop/<lib>/` is the same layout (Kotlin library, `go.mod`, a Go `_test.go` that imports `<module>/gen/<pkg>`), built in export mode (`--export-check`), built a second time and compared byte for byte, then `go test -race ./...` (P-37); part of `check`
  - A project with a committed `api.txt` (P-43) is also checked with `gokt api-check --strict` after the build; every `api-negative/<variant>/` replaces Kotlin files (`src/main/kotlin/...`) of a copy, and its `api-check` must exit 1 and print exactly the `-` / `+` lines of `<variant>/expected.diff` (a file `additive` in the variant: exit 0 without `--strict`, exit 1 with it).
  - A project with `export.out` (P-44; the relative path of a committed export tree) must have that tree up to date (`gokt export --check`), two exports must be byte-identical, every `.go` file must start with the generated-code comment and import no `gen/` path, `--no-line` must remove every `//line`, and the tree must be gofmt- and vet-clean.
  - A project **without** `src/` is a pure Go module (`tests/interop/consumer`): `gofmt`, `go vet` and `go test -race ./...` run with `JAVA_HOME` unset and no `java` on `PATH`; the step fails when a JDK tool is still reachable (`JdkFree`).
- `-race` flag per case via a `<case>.race` marker file (S5-05, S5-06)
