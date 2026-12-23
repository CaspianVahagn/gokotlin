# P-443 · `add` to a Go slice field of funcs or of struct values: the lambda adapter and the dereference are missing

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, sample-app findings: broker demos nats-gokt / gokt-mqqt, 2026-12-23) |
| Depends on | P-442 |
| Route | major |
| Spec | docs/dialect.md (sections named below) |

## Goal
A `MutableList` view of a Go slice field accepts elements the same way a parameter of that type does.

## Scope
- in:
  - MQ-016 (major): `cfg.onPublishReceived.add { _ -> Pair(true, null) }` on a Go `[]func(PublishReceived) (bool, error)` field generates `append` of a Kotlin-shaped func (`func(*paho.PublishReceived) *rt.Pair[bool, rt.GoError]`): internal error at the Go type check. The adapter used for a func parameter (`c.addOnPublishReceived { }` works) applies to slice elements too.
  - MQ-017 (major): `s.subscriptions.add(o)` on `[]SubscribeOptions` (struct values) appends the pointer, which Go rejects. Dereference as the whole-list assignment does (`rt.DerefAll`). Check `set(i, v)`, `addAll`, `add(i, v)` and the read side (`get` of a struct value returns an addressable copy, as documented) as well.
- out: changing how struct values are held in Kotlin (ADR-0055, Q790 won't fix).

## Acceptance criteria
- [ ] Golden cases: `add`, `add(i, v)`, `set`, `addAll` on Go slice fields of func types (with struct parameters and `(T, error)` results) and of struct values; the generated Go is what a Go developer writes (`append(s.Subscriptions, *o)`).
- [ ] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [ ] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- Both were found wiring paho.golang (MQTT 5 client) from Kotlin; the demo uses the method forms as workarounds.
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.
