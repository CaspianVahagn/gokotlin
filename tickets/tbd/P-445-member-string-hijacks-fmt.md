# P-445 · **Silently wrong.** A Kotlin member `fun string()` becomes Go `String()`, so `println(x)` / `"$x"` call it

| Field | Value |
|---|---|
| Stage / WP | S9 (hardening, sample-app findings: broker demos nats-gokt / gokt-mqqt, 2026-12-23) |
| Depends on | — |
| Route | major |
| Spec | docs/dialect.md (sections named below) |

## Goal
A Kotlin method that is not `toString()` never becomes the `fmt.Stringer` of its class.

## Scope
- in:
  - MQ-002 (major, silently wrong): `class Cursor(var pos: Int) { fun string(): String { pos++; return "s$pos" } }`; `println(c)` on JVM prints `Cursor@...` and leaves `pos` at 0; in gokotlin the exported Go name of `string()` is `String()`, `fmt` calls it, the output differs and the state changes. The same for other method names that Go treats specially (`Error() string`, `Format`, `GoString`, `MarshalJSON`/`UnmarshalJSON`, `MarshalText`, `Unwrap`, `Is`, `As`, `Len`/`Less`/`Swap` for `sort.Interface`?): decide which ones the exported naming (D22) must mangle when the Kotlin member is not an override of the matching Go interface method, write the list into dialect.md.
- out: deliberate implementations: an `override fun string()` of a bound Go interface, `toString()` (which already is `String()`).

## Acceptance criteria
- [ ] Golden case `member_named_string`: the MQ-002 repro prints what JVM Kotlin prints; a class that overrides the Go `fmt.Stringer` stays a Stringer.
- [ ] dialect.md naming section names the reserved Go method names and the mangled form.
- [ ] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [ ] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- Check genki / goktmark / eva / gokt-realword / the launcher for members named `string`, `error`, ... before choosing the mangled form (a breaking change is fine in alpha, Q932; release note).
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.
