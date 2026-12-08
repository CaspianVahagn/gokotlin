# P-131 · Binder gaps: untyped constants, ctx.err(), time.After, iterator conversions, open classes as Go interface implementations

| Field | Value |
|---|---|
| Stage / WP | post-POC, open-questions triage 2026-12-08 |
| Depends on | — |
| Route | scout |
| Spec | docs/open-questions.md (Q429, Q440, Q441, Q418, Q164, Q201), CLAUDE.md Definition of Done |

## Goal
Go APIs that are awkward or unusable through the stubs today become natural to call.

## Scope
- in: an untyped Go constant gets the type of the field / parameter it is commonly used with or is usable there without `.toUShort()`-style conversions (Q429: `tls.VersionTLS13` into `MinVersion uint16`); `ctx.err()` usable as a nullable value instead of a throwing call (Q440, stub rule ADR-0009); `time.After` / channels of struct values bound (Q441); `iter.Seq` of elements that need a conversion (Q418); an open class implementing a Go interface (Q164); a Kotlin-built value of an aliased named Go type converted in nested positions (Q201)
- out: per-function annotations from Go docs

## Acceptance criteria
- [x] e2e or golden per item, using the real stdlib packages named (`crypto/tls`, `context`, `time`, `iter`)
- [x] ADR-0009 amended where a stub rule changes; `docs/dialect.md` § Go binding stubs + docs site `interop/` updated
- [x] each listed Q row set to `resolved (P-131)`, `drop` with the documented reason, or split into a follow-up ticket
- [x] Definition of Done (CLAUDE.md) satisfied

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date: 2026-12-08
- Summary: Q429: `gokt-bind` (`walk.constUses`) types an untyped integer constant by the sized integer type its own package converts it to (`tls.VersionTLS13` is `UShort`); Q440: a parameterless `Err() error` is `GoError?` (stub rule in `PackageStub.signature`, no throwing call, no `errResult` twin); Q418: `iter.Seq` of structs by value / of `[]byte` converts per element (tokens `seqvals` / `seqbytes`, `rt.SeqPtrs` / `SeqDerefs` / `SeqInt8s` / `SeqBytes`, stub TypeMapper + GoCalls); binding cache revision 10. E2E `go_binder_gaps` (crypto/tls, context, bytes.SplitSeq, reflect.Value.Seq), `walk_test.go`, `StubGeneratorTest`, `rt/seq_test.go`; goldens `concurrent_context`, `concurrent_select` moved to the value idiom and `http_dsl`, `http_dsl_server` re-blessed (`MinVersion = 772`).
- Deviations from ticket/spec (+ ADR link): Q441 (`time.After` / channel of struct values) and Q201 (aliased named type in nested positions) are split into P-137: a conversion of a channel needs a bridge goroutine that leaks for channels that never close, and the alias needs the conversion at element level; Q164 was already resolved by P-46 (golden `go_iface_open`), its remaining diagnostics are inherent to Go method sets and are dropped with the reason in the Q row. ADR-0009 amended (P-131 section).
- Findings / open questions added to docs/open-questions.md: none new; Q429, Q440, Q418, Q164 resolved, Q441, Q201 split to P-137.
- Verification: `(cd bind && go vet ./... && go test ./...)` pass; `(cd rt && go vet ./... && go test ./...)` pass; `./gradlew goldenTest` 350 passed; `./gradlew e2eTest` 20 passed (incl. go_binder_gaps); `:compiler:driver:test --tests '*StubGeneratorTest*'` pass.
