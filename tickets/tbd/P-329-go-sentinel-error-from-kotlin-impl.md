# P-329 · A Kotlin implementation of a Go interface method returns Go sentinel errors (`io.EOF`) as themselves (MK-18)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, index P-324) |
| Depends on | P-314 |
| Route | major (interop codegen) |
| Spec | docs/dialect.md#calling-go-s5-07, ADR-0038 (P-287 / P-314 amendments) |

## Goal
`override fun read(p: ByteArray): Int` of a Kotlin `io.Reader` can end the stream: a thrown `GoError(io.EOF)` reaches Go as `io.EOF` itself, so `io.Copy` / `io.ReadAll` stop cleanly.

## Scope
- in: `rt.Try` (method adapters for Go interfaces with an `error` result) unwraps a thrown `GoError` to its Go error, as `rt.CaughtValue` does for lambdas since P-314; `errors.Is(err, io.EOF)` holds in Go.
- out: a nicer Kotlin spelling for "end of stream" (note an idea, do not build it).

## Acceptance criteria
- [ ] golden or interop test: a Kotlin `io.Reader` over a string, `io.ReadAll(r)` returns the text and no error; the same through `bufio.Scanner`.
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Source: goktmark README "gokotlin findings" (`../../gokotlin/goktmark/README.md`), sites by `grep -rn "MK-nn" src/` there. When fixed: remove the goktmark workaround at every `MK-nn` site, set the README row to `fixed in <version>/P-329, workaround removed`, re-run goktmark `scripts/parity.sh` (must stay 0 diffs).
