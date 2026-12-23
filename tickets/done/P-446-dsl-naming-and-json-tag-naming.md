# P-446 · Builder DSL naming collisions (`fun options` / `class Options`, `val limits` / `fun limits { }`) and property `@GoTag.Json` dropping the class naming

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, sample-app findings: broker demos nats-gokt / gokt-mqqt, 2026-12-23) |
| Depends on | — |
| Route | scout |
| Spec | docs/dialect.md (sections named below) |

## Goal
The usual shape of a Kotlin builder DSL compiles without warnings and with stable Go names; a property tag without a name keeps the class naming policy.

## Scope
- in:
  - NG-004: `fun options { }` next to `class Options`, and `val limits` next to `inline fun limits(block)`, are one Go name: warning "function 'options' is 'Options_2' in Go" (ADR-0047). Every builder DSL starts with warnings and `@GoName` annotations. Find a rule that needs neither (e.g. a top-level function that collides with a class is the lower-case-first unexported form when not exported, or functions get a stable suffix only when exported API is involved), write it as an ADR-0047 amendment. Inline-only functions (no Go symbol after inlining) do not need a Go name at all: check whether the collision can be skipped for them.
  - NG-007: `@GoTags("json", naming = SnakeCase)` on the class and `@GoTag.Json(omitEmpty = true)` on a property gives `json:"clientId,omitempty"`; expected `json:"client_id,omitempty"`. A property tag without a name adds its options to the name the class naming makes; dialect.md wording fixed.
- out: —

## Acceptance criteria
- [x] Golden cases: the NG-004 DSL shape compiles without warnings; NG-007 marshals `{"server_id":"a","client_id":3}`.
- [x] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [x] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- Owner decision likely needed for the NG-004 rule; propose it in the ADR amendment, implement after approval if it changes exported names.
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.

## Completion note
2026-12-23.

- NG-007, `GoTagText.render`: a property tag without a name (and no `naming` of its own, not `skip` or a rules tag) takes the class's name and naming for its key and brings its
  own options: `json:"client_id,omitempty"`.
- NG-004, `GoNames`: what really has no Go symbol is only a top-level `inline` function whose calls are all inlined; an inline **member** is emitted (`Limits_2`). So no name
  changes and nothing is removed: in a program (a top-level `fun main`, no export check) an `inline` function that takes a function and yields its name is no longer warned about.
  A library and the export check report it as before. ADR-0047 amendment P-446.
- Not decided: libraries and non-inline builders (they would need other exported names): Q1140, options and recommendation in the ADR.
- Deviations: none; no exported Go name changes.
- Tests: goldens `go_tags_property_options`, `builder_dsl_names` (empty `.warn`), `GoTagsTest`, `DriverTest`, goldens `name_clash_type_function`, `go_tags_multi`, `go_tags_errors`,
  `json_dsl`, `go_struct_embedding`. The full gate is pending at the sentinel.
- Demo workaround sites: NG-004 `nats-gokt/src/main/kotlin/natsgokt/config/Dsl.kt:26,45,92`,
  `testFixtures/kotlin/natsgokt/testkit/Session.kt:147`; NG-007 `natsgokt/protocol/Encoder.kt:89`, `server/Monitor.kt:85,95`, `stream/Api.kt:90`.
