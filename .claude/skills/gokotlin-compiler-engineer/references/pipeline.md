# Where things happen

```mermaid
flowchart LR
  K[.kt + stdlib source] --> F[frontend-bridge: FIR, IR, own checks]
  F --> P[backend/Phases.kt: ordered lowerings]
  P --> N[codegen/GoNames: all Go names]
  N --> G[IrToGo + codegen/*: Go AST]
  G --> T[codegen/GoTidy: last touches]
  T --> W[goast printer, gofmt, Go type check]
```

The Go type check at the end (ADR-0058) turns Go that would not compile into `internal error`.

## Stages

- **`Phases.kt`** holds the pass list and, in its KDoc, why each pass stands where it does. Read the entries around yours. A new pass gets its reason there.
- Landmarks in the list: passes that must see the calls as the user wrote them stand before `InlinePhase(userOnly = true)`; `CollectionChainFusion` sits between the two inline phases; `InlinePhase()` brings in the stdlib bodies; `ReturnableBlocks` flattens inlined blocks; `ExpressionToStatementLowering` makes statements and temporaries and must stay last but for the few passes behind it.
- `RangeValueLowering` and `InlinedConstantConditions` run twice, with different arguments. A change must be right in both runs.
- Stdlib functions are Kotlin source and mostly `inline`, so after `InlinePhase()` a call like `xs.map { }` no longer exists: there is a block with an accumulator and a loop. What you want to recognise as a call must be handled before.

## Which file

| Question | Place |
|---|---|
| Go type of a Kotlin type | `TypeMapper.map` (null: no Go type), `typeArgument`, `isOpt`, `hasNil`, `isErased` |
| convert a Go value from one Kotlin type to a wider one | `IrToGo.convertGo`; part of a tuple `widenPart`; list copies `widenListFn`; functions `funcAdapter` |
| what Kotlin type the Go value really has | `IrToGo.goValueType` (looks through upcasts that emit nothing) |
| may this read or call move, or be done twice | `lower/Evaluation.kt`: `Effects`, `CalleeEffects`, `isStableField`, `neverChanges`, `isAddressed` |
| small IR builders and tests | `lower/LowerUtil.kt`: `IrKit`, `isPlainRead`, `cannotComplete`, `orderedOperands`, `fq()` |
| generic declarations and type arguments | `codegen/Generics.kt`, `StdlibBounds.kt`, `ErasedClasses.kt`; map keys `MapKeys.kt`, `HashedCollections.kt` |
| type tests and casts | `codegen/GoClassCasts.kt`, `GuaranteedCasts.kt`, `InterfaceSites.kt`; ADR-0005 |
| calls of Go libraries | `codegen/GoCalls.kt`, `GoNilReads.kt`, `GoStubs.kt` |
| `try` without a closure | `codegen/TryShapes.kt`; ADR-0006, ADR-0008 |
| intrinsics | `@GoIntrinsic` in `stdlib/src`, `codegen/IntrinsicCodegen.kt`, `lower/IntrinsicLowering.kt` |
| names, clashes, exported names | `codegen/GoNames.kt`; decided once from the lowered IR |
| `--prod` closed world | `ClosedWorld.kt`; ADR-0057 |
| precompiled libraries | `LibraryMode.kt`, `LibraryDemand.kt`, `HeaderDeclarations.kt`, `frontend/LibraryHeader.kt`; ADR-0045 |

`IrToGo.kt` has about 9,900 lines: search by function name, never read it through. New logic goes into a file in `codegen/` or `lower/`, with a small hook in `IrToGo.kt`; several tickets run in parallel, and this file is where they collide.

## Representation in short

| Kotlin | Go | Consequence |
|---|---|---|
| final class | `*C` | a nil `*C` stored in an interface is not nil: use `rt.IfaceOrNil`, `rt.AnyOrNil` |
| interface, open class | Go interface | the Go interface may not name `T`; then instantiations are indistinguishable |
| `Int?`, `Double?` ... | pointer box, or `rt.Opt[T]` for `T?` | a box is not its value: `Any?` needs the value |
| `List<T>` / `MutableList<T>` | `[]T` / `*[]T` | `[]Sq` is no `[]Shape`: a wider element type is a copy |
| nullable collection | nil slice or map | null and empty must stay apart, also inside `Any` |
| `Map<K, V>`, `Set<T>` | Go map; `linkedMapOf` is an ordered type of `rt` | iteration order is random; data-class keys are key structs |
| `Map.Entry` | value struct `rt.Entry` | an entry is a copy; `m.entries` is `rt.EntrySet` |
| `Pair`, `Triple` | `*rt.Pair[A, B]` | invariant in Go, widening rebuilds it |
| generic class `C<T>` | `*C[T]` | `*Box[*Sq]` is no `*Box[Shape]` |
| range | none; bounds | a range value lives only in a local `val`, or at the call |
| exception | value in a panic; `GoError` wraps a Go `error` | text and `Error()` differ from `toString()` |

The details are in `docs/dialect.md` and ADR-0004, 0019, 0021, 0024, 0055, 0060.
