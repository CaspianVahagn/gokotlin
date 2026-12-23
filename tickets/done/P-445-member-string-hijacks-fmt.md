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
- [x] Golden case `member_named_string`: the MQ-002 repro prints what JVM Kotlin prints; a class that overrides the Go `fmt.Stringer` stays a Stringer.
- [x] dialect.md naming section names the reserved Go method names and the mangled form.
- [x] The repro of every finding listed above compiles (or gets the documented diagnostic) and behaves as JVM Kotlin; golden cases added; `./gradlew goldenTest` green; generated Go gofmt- and vet-clean; Definition of Done (CLAUDE.md) satisfied.
- [x] The workaround sites in the demo project (`// NG-NNN` / `// MQ-NNN`) are listed in the completion note, so they can be removed after the release.

## Notes
- Check genki / goktmark / eva / gokt-realword / the launcher for members named `string`, `error`, ... before choosing the mangled form (a breaking change is fine in alpha, Q932; release note).
Findings with full repro (Example / Actual / Desired outcome / Suggestion): nats-gokt `~/development/gokotlin/nats-gokt/docs/gokotlin-findings.md`, gokt-mqqt `~/development/gokotlin/gokt-mqqt/docs/gokotlin-findings.md`.

## Completion note
2026-12-23.

- Rule (`GoNameRules.pickedUpByGo`, applied by `GoNaming.nameMembers`): a member whose Go name **and exact Go signature** make it a method that Go looks up at run time gets the suffix `_`: `String() string`, `GoString() string`, `Error() string` (fmt), `HashCode() int`, `Equals(any) bool` (rt), `As(any) bool` (errors), `MarshalText` / `MarshalBinary` / `UnmarshalText` / `UnmarshalBinary` / `AppendText` / `AppendBinary` (encoders; only a `@Throws` member over `List<UByte>` can have these). `_` is the form of the exception members (`Kind_`) and of the P-345 twins (`Write_`).
  - Signature must match, since Go ignores a method of another one: `fun string(key: String)`, `fun error(message: String)`, `len()` keep their names (launcher `JsonObject.string(key)`, genki `PluginLog.error(message)`, goktmark `len()` are such members, so no sample project changes its Go for them). A result of a type parameter counts (`Box<String>.string()`).
  - `String` / `HashCode` / `Equals` of an open class or an interface yield whatever the signature is (a subclass may have `toString`); in an exception class or a class that implements Go's `error` also `Is` / `As` / `Unwrap` (go vet).
  - `Format`, `MarshalJSON`, `UnmarshalJSON` were already mangled (P-336). `Len` / `Less` / `Swap` stay: nothing looks for `sort.Interface` in a value.
  - `@GoName("String")` and an override of the Go interface keep the method.
- Found on the way and fixed, same cause: `toString` / `hashCode` / `equals` took part in the overload and clash rules, so `data class Tag(val string: String)`, `fun string()` next to `toString()`, `fun equals(o: Key)` next to the override and `fun string()` of an enum ended in Go that does not type-check. The library's methods keep their names now, the other member yields.
- A member that implements a Go interface with its very signature and a Kotlin interface whose member is mangled (`class Tag : Show, Stringer`) keeps the Kotlin name (`String_`) and gets a wrapper `String()` (`GoNaming.needsGoWrapper`), also through an open class (`self`) and when only the subclass adds the Kotlin interface.
- Deviations: the P-445 rule needs no ADR (D22 naming, documented in dialect.md "Method names that Go looks for"). Breaking, in the CHANGELOG.
- Tests: goldens `member_named_string` (output equal to JVM Kotlin 2.4.21), `member_named_string_stringer`; `ExportNamingTest` (2 new).
- Verification: `./gradlew goldenTest`: 713 passed, 0 failed, 0 skipped (no existing golden changed); `:compiler:driver:test --tests '*ExportNamingTest'` pass. The full gate is pending at the sentinel.
- Demo workaround sites: `gokt-mqqt/src/main/kotlin/mqqt/codec/Bytes.kt:79` (MQ-002).
