# P-110 · Go func parameters whose own parameter is a struct by value (`tea.Tick(d, func(time.Time) Msg)`)

| Field | Value |
|---|---|
| Stage / WP | post-POC, found by the P-102 spike (Q449) |
| Depends on | S5-07 |
| Route | scout |
| Spec | ADR-0009; same family as Q441 (`time.Time` by value) |

## Goal
A Kotlin lambda can be passed where a Go function takes `func(time.Time) T`.

## Scope
- in: conversion of a Kotlin lambda to a Go func type with a struct (value) parameter (`unsupported: call of the Go Tick: a parameter type that has no conversion to Kotlin yet`); golden with `time.AfterFunc`-like and `Tick`-like local Go functions
- out: `time.After` channel (Q441)

## Acceptance criteria
- [x] e2e (local Go module, run) `go_callback_structs`: a Go function calls a Kotlin lambda with a `time.Time` and a user struct by value
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
Workaround today: a sleeping lambda command (`{ sleep(d); Msg }`). Needed by P-109 for `tick` / `every`.

## Completion note
- Date: 2026-12-07
- Summary: the `fn:` token of a Go function type (TypeMapper.funcConv) accepts `val` (struct by value) for parameters and results. `funcWrapper` (lambda to Go func) passes `&p0` to the lambda and returns `*result`; `funcReader` (Go func value read as a lambda) passes `*p0` and returns `rt.Ptr(f(...))`; `funcResults` knows `val`. Dialect page and docs site updated.
- Deviations from ticket/spec (+ ADR link): a e2e project instead of a golden (the Go side is a local module; the std-only golden pattern cannot hold a callback with a struct parameter without a local Go function). No ADR.
- Findings / open questions added to docs/open-questions.md: none; Q449 resolved.
- Verification: `./gradlew :cli:installDist`, `e2eTest -Pcase=go_callback_structs` PASS, `check` BUILD SUCCESSFUL (321 golden/debug passed, launcherCheck ok, gokt/ unchanged), `e2eTest` 15 passed.
