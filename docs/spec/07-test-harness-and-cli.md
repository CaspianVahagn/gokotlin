# 07 · Test harness & minimal CLI

## Goal

One command verifies every golden, debug and e2e case locally; `gokt build|run` compiles a Kotlin project inside a Go module.

## Golden case flow (`./gradlew goldenTest`)

```mermaid
flowchart TD
  C([case.kt]) --> Comp[compile → out/case/*.go]
  Comp --> CE{compile error?}
  CE -->|yes, case.err exists| ErrCmp{diagnostics match case.err?}
  ErrCmp -->|yes| Pass([PASS])
  ErrCmp -->|no| FailE([FAIL diag diff])
  CE -->|yes, no case.err| FailC([FAIL compile])
  CE -->|no| Fmt{gofmt -l empty?}
  Fmt -->|no| FailF([FAIL gofmt])
  Fmt -->|yes| Vet{go vet ok?}
  Vet -->|no| FailV([FAIL vet])
  Vet -->|yes| Gold{case.go exists?}
  Gold -->|yes| Diff{output == case.go?}
  Diff -->|no, --update-golden| Upd[overwrite case.go] --> Run
  Diff -->|no| FailD([FAIL golden diff])
  Diff -->|yes| Run
  Gold -->|no| Run[go run]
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

Case files in `tests/golden/<case>.*`:

| Suffix | Meaning | Required |
|---|---|---|
| `.kt` | input | yes |
| `.out` | expected stdout | yes unless `.err` |
| `.go` | expected generated Go | optional |
| `.panic` | expected `file.kt:line` substring in panic trace | optional |
| `.err` | expected gokotlin/frontend diagnostics | optional (negative case) |
| `.race` | marker (content ignored): the case runs with `go run -race` (goroutine cases, S5-06) | optional |

Multi-file cases: directory `tests/golden/<case>/` with the same suffix files at its root.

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

## `gokt build` / `gokt run` (S8-01 lite)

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
  gen/                   generated, committed or ignored by user choice
```

## Constraints

- runner prints a summary table: case · stage · PASS/FAIL/SKIP
- runner exit code non-zero on any FAIL
- single-case run: `./gradlew goldenTest -Pcase=<case>`
- `./gradlew e2eTest`: each `tests/e2e/<app>/` is a Go module + Kotlin sources; runner calls `gokt build` then `go test ./...` in it (S5-10)
- `-race` flag per case via a `<case>.race` marker file (S5-05, S5-06)
