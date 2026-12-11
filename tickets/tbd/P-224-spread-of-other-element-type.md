# P-224 · A spread of an array whose Go element type differs from the vararg element type is Go that does not compile (found in P-221)

| Field | Value |
|---|---|
| Stage / WP | genki findings wave (found in P-221, Q570) |
| Depends on | P-221 |
| Route | major |
| Spec | `IrToGo.callArgs` (spread alone: `f(arr...)`), `GoCalls.arguments` (spread into a Go variadic); docs/dialect.md (S1-06 `vararg`, ADR-0021 widening) |

## Goal
A spread `*arr` of an `Array<Int?>` (a `[]*int`) into a `vararg xs: Any?` (`...any`), or of another array whose Go element type differs from the variadic's, is a converted
slice (or a diagnostic), not Go that `go vet` rejects.

## Scope
- in: `fun vaN(vararg xs: Any?)`, `val arr = arrayOf<Int?>(n)`, `vaN(*arr)` is `VaN(slices.Clone(arr)...)`: `cannot use slices.Clone(arr) (value of type []*int) as []any
  value in argument to VaN`; `fmt.Sprint(*arr)` (`import go.fmt.sprint`) the same. Verified 2026-12-11 (scratch golden, P-221). Probably the same for `*arrayOf(Circle(1))`
  into `vararg xs: Shape` (`[]*Circle` as `...Shape`, unverified).
- out: elements without a spread (P-221: each is converted to the element type); a spread mixed with elements (already `append([]any{...}, arr...)`, which has the same
  hole for the spread part).

## Deliverables
- `compiler/backend` (a spread whose Go slice type differs from the variadic's: an element-wise copy as `listWiden` / `rt.Widen` does, with `rt.AnyOrNil` for a box
  into `any`, or a diagnostic); golden case (output)

## Acceptance criteria
- [ ] `vaN(*arr)` of `arrayOf<Int?>(3, null)` prints Kotlin's result (`int null` with a `takeAnyN` body), `sprint(*arr)` prints `3 <nil>`
- [ ] Definition of Done (CLAUDE.md) satisfied

## Notes
Not silently wrong (`go vet` fails, the build stops). After the 0.6.0-alpha release (batch freeze).

<!-- On completion: append the section below, then `git mv` the file to tickets/done/ and tick it in tickets/README.md -->
## Completion note
- Date:
- Summary: what was built, where
- Deviations from ticket/spec (+ ADR link):
- Findings / open questions added to docs/open-questions.md: Q…
- Verification: commands run + result
