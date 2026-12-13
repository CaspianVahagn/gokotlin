# P-302 · `::class.simpleName` (class literal and instance), promised by D19, does not resolve

| Field | Value |
|---|---|
| Stage / WP | found 2026-12-13 while verifying multi-dollar strings (owner: "gaps may be fixed as well") |
| Depends on | — |
| Route | scout (major if it needs FIR/IR work beyond the existing `x::class.simpleName`) |
| Spec | gokotlin-implementation-plan.md §2 D19 (reflection: `::class.simpleName` and `is` only) |

## Goal
`Product::class.simpleName` (a class literal, not an instance) is the constant `"Product"`, like `x::class.simpleName`.

## Scope
- in: today both forms fail: `Product::class.simpleName` (`Unresolved reference 'simpleName' on receiver of type 'KClass<Product>'`) and the instance form `p::class.simpleName` (`KClass<out Product>`); no golden uses `simpleName`, so D19 was never verified. D19 promises `::class.simpleName`. Find why the instance form resolves and the class-literal form does not (stdlib `KClass` stub? a FIR extension only on `x::class`?) and make both work; also `qualifiedName` if D19 allows (decide, document)
- in: `T::class.simpleName` for a reified `T` (constant after inlining) if the same mechanism covers it
- out: other reflection (D19)

## Acceptance criteria
- [x] golden `class_literal_simple_name`: class, data class, object, nested class, a Go struct type, reified `T`; Go is a string constant
- [x] `docs/dialect.md` D19 text, docs site `reference/not-supported`
- [x] Definition of Done (CLAUDE.md) satisfied

## Completion note
- Date: 2026-12-13
- Summary: `KClass` in `stdlib/src/kotlin/Reflect.kt` gets `val simpleName: String` (non-null on purpose: every supported form has a name, and a Go string constant needs no box; Kotlin's `String?` is null for anonymous objects only, which are a diagnostic). `IrToGo.classSimpleName` (called from `call`) turns `<get-simpleName>` on an `IrClassReference` (class literal, reified `T` after inlining) into the string constant of the class's simple name (nested: inner name only; object, data class, enum, interface, Go struct, primitives alike), and on an `IrGetClass` (`x::class`) when `x` is a variable of a final static type. `readsOf` ignores the variable under `x::class.simpleName`, so `_ = x` follows its declaration. Open/abstract/sealed/interface/`Any` receivers, a non-variable receiver (`f()::class`) and anonymous objects are `GoktDiagnostic`s. Goldens `class_literal_simple_name`, `class_literal_simple_name_errors`. `docs/dialect.md` D19 (table and not-supported list).
- Deviations: `qualifiedName` not added (D19 names `simpleName` only). Docs site `reference/not-supported` not touched (the tree copy excludes `../gokotlinDocs`); left to the sentinel.
- Findings: Q738 .. Q740 in `docs/open-questions.md`.
- Verification: `goldenTest -Pcase=class_literal_simple_name`, `class_literal_simple_name_errors`, `reified_casts`, `is_type_unrelated`, `inline_reified` -> pass; `:stdlib:checkStdlib` -> pass.
