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
- [ ] golden + run: a Go function calls a Kotlin lambda with a `time.Time` and a user struct by value
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Workaround today: a sleeping lambda command (`{ sleep(d); Msg }`). Needed by P-109 for `tick` / `every`.

## Completion note
- Date:
- Summary:
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md:
- Verification:
