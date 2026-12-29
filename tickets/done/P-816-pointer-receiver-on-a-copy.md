# P-816 · A pointer-receiver method on a named Go slice changes a temporary copy

| Field | Value |
|---|---|
| Stage / WP | S9, after 0.21.0-alpha |
| Depends on | P-799 |
| Route | major |
| Spec | docs/dialect.md (defined map and slice types), Q163 |

## Goal
**Silently wrong.** The method changes the variable or property itself:

```kotlin
import go.go.scanner.ErrorList
import go.go.token.Position
class H { val list = ErrorList() }
fun main() {
    var n: ErrorList? = ErrorList()
    if (n != null) n.add(Position(), "x")
    println(n!!.len())        // 0, expected 1
    val h = H()
    with(h.list) { add(Position(), "a"); add(Position(), "b") }
    println(h.list.len())     // 0, expected 2
}
```

## Scope
- in: smart casts, `!!`, `?.`, the receiver of `with` / `apply` / `run` / `let`; `Buffers.writeTo` goes the same way
- in: other named non-struct types with pointer receivers (`slog.Level`)
- in: where only a copy can change (a parameter, an element, a call result), decide between a warning and the message that `add` of P-799 gives
- in: then `add` of P-799 works in the same places instead of being refused
- place: `GoPointerReceiverLowering`, the temporary for a receiver that is not addressable

## Acceptance criteria
- [x] The program above prints 1 and 2, normal and `--prod`
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-799 (2026-12-29). The smart-cast half is reproduced on the compiler before P-799.

## Completion note

2026-12-29.

**Cause.** `GoPointerReceiverLowering` moved every receiver that is no variable or field into a temporary, also the smart cast `n as T`, whose value lives in the box (`*n`); and the inliner's own temporary for the receiver of `with` / `let` is a variable, so the method changed that one.

**What changed.**
- `lower/GoValuePlaces.kt` (new): the *place* of a value of a defined non-struct Go type is a variable, a field, or what the box of a `T?` holds. Where the inliner made a temporary for a receiver, the place takes its reads (`h.List.Add(..)`); what it is reached through is evaluated once. `Replacements` keeps the copy where the body may assign the variable or property (Kotlin's receiver is the old value then). A box that is made from a place for a `?.` is its address (`&h.List`, attribute `boxedInPlace`).
- `lower/GoPointerReceiverLowering.kt`: one shape for `n!!` and the smart cast (`asPlace`, `boxRead`), the decision what is a copy, the messages.
- `ExpressionToStatementLowering.addressRead`, `Evaluation.AddressedValues`: the operand of such a call is the box, so it is read before an argument that assigns `n`, and the variable `n` is not addressed.
- `GoCalls`, `IrToGo`: `n.Add(..)` instead of `(*n).Add(..)`, `rt.NotNilPtr(n)` for the box of `n!!`, `rt.Append(n, x)`. `BaseReads.isOwnField` is the rule of `ClassCodegen.accessorMethods`, moved so that the lowering can ask it.

**Decision: a warning for Go methods, an error for `add`.** A Go method on a copy is a warning, because such code is often right (`f().unmarshalText(b)` only checks the text). No warning when the program goes on with the changed value (it is returned, stored or passed on) or when nobody else holds it. `add(x)` of a Go slice type stays an error on a copy: it has no other purpose.

**Also fixed by it:** a pointer-receiver method on a call result in a top-level initialiser, on a property of an open class, on a `lateinit` property and on the property of a value class was an internal error (`cannot call pointer method`).

**Not reached (a warning, or the error of `add`):** list and map elements, `lateinit` properties, properties of an open class read from outside of it, `T?` properties of a generic class (`rt.Opt`), `(a ?: b)` and `if` as a receiver of a non-null type, a value cast from `Any`.

**Tests.** Goldens `go_pointer_receiver_places` and `go_pointer_receiver_copies` (with `.warn`) are new; `go_slice_from_list_unsupported` lost the cases that work now; e2e `go_slice_types` has three lines more. No ADR.

**Verification** (final code): `goldenTest` 1218 passed, 0 failed, 0 skipped; `:compiler:backend:test` 53, `:compiler:driver:test` 345 (2 skipped), `:compiler:frontend-bridge:test` 92, 0 failures; `:stdlib:checkStdlib` green; `goldenProdTest` of the two new goldens and `e2eTest -Pcase=go_slice_types` passed; the program of this ticket prints 1 and 2, normal and `--prod`; `launcherSync` leaves `gokt/` as it is. Not run: the full `e2eTest`, `goldenProdTest`, `interopTest`, `launcherCheck`, the sample projects; no benchmark. The docs site is not changed (text in the report).
