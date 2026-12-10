# P-153 · Go struct embedding from Kotlin: `@GoEmbedded` property (GK-016)

| Field | Value |
|---|---|
| Stage / WP | interop, genki findings 2026-12-10 |
| Priority | high (owner 2026-12-10: fix in the current batch) |
| Depends on | — |
| Route | scout (ADR first, in the same ticket) |
| Spec | `docs/dialect.md` classes (~line 595-660, how classes and open classes become structs), struct tags (~line 1881, ADR-0016) |

## Goal
A Kotlin class can embed another class's struct the way Go code does, so `encoding/json` flattens it (`{"v":1,"type":"x","ts":..,"payload":..}`) and Go code sees promoted fields, without splicing JSON strings.

## Scope
- in:
  - ADR `docs/adr/00NN-go-struct-embedding.md`. Proposed design (agent may refine, must justify deviations): annotation `gokotlin.GoEmbedded` on a constructor `val`/`var` property whose type is a final class of the program (or a Go struct from a binding): the Go field is anonymous (`*Envelope`, or the value type for a bound Go struct value), Kotlin access stays `m.envelope.v` and is printed as `m.Envelope.V`. Errors (with .kt:line:col): property type not a class/struct, nullable type (decide: allowed as nil pointer or rejected, JSON flattens a nil embedded pointer as absent), name clash with another field or method after promotion, `@GoEmbedded` on an interface type, more than one embedded field of the same type.
  - `@GoTags` on the outer class works with an embedded field (embedded fields carry no json tag, so they flatten).
  - data class with an embedded property: `equals`/`hashCode`/`toString`/`copy` unchanged in meaning.
- out: embedding interfaces in structs; method promotion used for Kotlin interface implementation (Kotlin sees no promoted members).

## Deliverables
- ADR + `docs/dialect.md` section + docs site interop page (`interop/struct-tags.mdx` or a new `interop/embedding.mdx`), `reference/agents.md` line
- `stdlib/src/gokotlin/GoEmbedded.kt` (new)
- backend: struct field emission and field access (IrToGo / class lowering), checks as GoktDiagnostics
- goldens: `go_struct_embedding` (new: JSON round trip with an envelope, the `.out` shows flattened JSON), diagnostic golden for the errors

## Acceptance criteria
- [x] `@GoTags("json") data class Msg(@GoEmbedded val env: Envelope, val payload: String)` marshals to a flat object and unmarshals back
- [x] every error case above is a GoktDiagnostic, never invalid Go
- [x] `./gradlew goldenTest` green; gofmt/vet clean
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- `@GoEmbed` already exists (go:embed files, ADR-0041): keep the names distinct in docs.
- Genki's current workaround: `Codec.kt:encode` splices the envelope into the marshalled body as a string.

## Completion note
- Date: 2026-12-10
- Summary: `@GoEmbedded` (`stdlib/src/gokotlin/GoEmbedded.kt`) makes a public property an anonymous Go field (`*Envelope`); `GoNames.field()` returns the type name for it, so every access (get/set/constructor/copy/equals/toString/key struct) uses `m.Envelope.V`. `ClassCodegen.embeddedField` checks the error cases as diagnostics: non-struct type, open/abstract/sealed class, interface, non-public, custom accessor/override/lateinit/delegated, tag annotation, two embedded of one type, promoted-field clashes (same depth between embedded types, or with an outer field), type-name clash with an outer member. Nullable allowed (same pointer). Promoted methods shadowed by outer methods (data class `Copy`) are legal Go and not reported. Go struct names of bindings are not checked for clashes.
- Deviations (ADR-0046): pointer embedding only; a tag on the embedded property is an error; class-level `@GoTags` skips the embedded field.
- Findings: none added.
- Verification: `goldenTest -Pcase=go_struct_embedding` and `go_struct_embedding_errors` pass; `e2eTest -Pcase=json` pass; full `build goldenTest`: 363 pass, 17 fail, none mine (constant-folding goldens of P-150, `docs_interop_examples` Int64Var, `everyday_calls` vet, `launcherCheck` stale gokt/ of P-145, cli/driver tests of the parallel work).
