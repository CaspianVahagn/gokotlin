# P-347 · Value classes with several properties are Go struct values (ADR-0055 phase 1, MK-04)

| Field | Value |
|---|---|
| Stage / WP | post-POC (goktmark findings, P-332 follow-up) |
| Depends on | P-332 (ADR-0055 accepted by the owner) |
| Route | major (frontend-bridge + backend codegen) |
| Spec | ADR-0055 §1 (phase 1), docs/dialect.md "Value classes (S3-14)", spec 04 type mapping, P-327 (one-field struct form), ADR-0024 (key-struct equality) |
| Release | 0.10.x (additive: such a class is an error today) |

## Goal
`value class Segment(val start: Int, val stop: Int, val padding: Int = 0)` compiles to `type Segment struct { Start, Stop, Padding int }` with value
receivers, `NewSegment(...) Segment`, `[]Segment` for its lists, and `Segment?` as the box `*Segment`.

## Scope
- in:
  - `Session.kt`: `LanguageFeature.FullValueClasses` enabled (as in the IDE arguments, ADR-0010 / ADR-0026; `docs/release.md` step 3 list stays equal); `ValueClassGuard` removed (fir2ir now has a representation).
  - Backend: the origin `GENERATED_FULL_VALUE_CLASS_MEMBER` treated like `GENERATED_INLINE_CLASS_MEMBER` / `GENERATED_DATA_CLASS_MEMBER` (`DataClassLowering.kt:53`, `WhenLowering`, `FusionGate`, `MapKeys`, `IrToGo` equals lookups): with the feature on, every single-property value class is a full value class, and its generated members must keep their `//line` (spike: only those `//line` lines differ in `value_class`, `value_class_over_interface`, `nullable_value_class_into_iface`, `value_class_require`).
  - `ClassCodegen.declareValue` / `valueProblem`: the struct form of P-327 with N fields; field names and accessors as for a final class; constructor `NewX(...) X` (literal when no `init` block); default arguments; `init` / `require` on the local value.
  - `TypeMapper`: the value class with several properties maps to the named struct value; `X?` is the box `*X` (`boxedElem`, D12); elements, type arguments, map values.
  - Every site that assumes one property (`TypeMapper.valueField`, `isStructValueClass`, the ~40 `isValueClass` / `isValue` uses): enumerate and decide per site (field read, conversion, box, `rt.BoxValue`, `is` / `as` / `as?` targets, `toString` / templates calling `String()` directly, `rt.Equals` / `rt.HashCode` / `rt.ToString` through the value's methods).
  - `==`: Go `==` only when every field compares as Kotlin's `equals` (ADR-0024's key-struct rule, recursively through nested value classes); otherwise `a.Equals(b)`; nullable: the existing `rt.EqPtrEquals` / `rt.EqValEquals`.
  - Map keys / set elements: a Go key when Go `==` is `equals`, else hashed (ADR-0043).
  - Diagnostics at the declaration (FIR accepts these with the feature on): `abstract` / `sealed value class`, a value class with a superclass, a generic value class (existing message), a secondary constructor (existing message). A nullable property of the class's own type is allowed (a `*X` field).
- out: `T?` as `rt.Opt[T]` (P-348); `Pair` results (P-349); Go structs by value (P-350); `copy` / `componentN` (do not exist in Kotlin's full value classes; name-based destructuring needs Kotlin's `NameBasedDestructuring`, Q813).

## Acceptance criteria
- [ ] goldens: `value_class_multi_field` (members, defaults, `init` + `require`, `List` / `MutableList` / `Array` / `Map` of it, generic function over it, interface it implements, `==` both ways, map key, `is` / `as` from `Any`, `println` / template, `Segment?` with `?.` / `?:` / `!!` / smart cast), `value_class_multi_field_unsupported` (abstract, sealed, generic, secondary constructor, superclass), `value_class_unsupported` updated (the multi-field case compiles now: move it into the new golden), the four single-property value-class goldens unchanged including `//line`.
- [ ] `.escape` file for `value_class_multi_field` (P-331's mechanism): no `&Segment{...} escapes` for the list and member cases; the box of `Segment?` documented where it escapes.
- [ ] Equivalence: the golden's `.out` checked by hand against Kotlin semantics (the `toString` format of fir2ir's generated member, `equals` of a `Double` field with `NaN` / `-0.0`).
- [ ] `docs/dialect.md` (value classes: several properties, the costs: copies, interface conversion, the box of `X?`, no `copy` / `componentN`), spec 04 diagram, docs site (`guide/` value classes), ADR-0055 linked; CHANGELOG won't-fix rows for ADR-0055's rejected alternatives (`@GoStruct`, Pair as a struct value).
- [ ] goktmark (sentinel, after the release): `SingleLineValue`, `Segment` (and `SegmentList` replaced by `ArrayList<Segment>`) as value classes; **not `Block` before P-348** (its `lastOpenedBlock(): Block?` boxes 3812 times per `_data.md`); MK-04 sites (`grep -rn "MK-04" src/`) cleaned where the value class covers them; `scripts/parity.sh` 0 diffs; allocs/op of `_data.md` / README `-gfm` measured (ADR-0055 estimate ~14.97k / ~7.59k).
- [ ] Definition of Done (CLAUDE.md) satisfied.

## Notes
Evidence and the hand-written target Go: `docs/research/2026-12-p332-struct-values/after/shapes.go`. The spike patch (two lines in `Session.kt`) is in ADR-0055's appendix.
Watch: Go `==` on a struct with an interface field panics on an uncomparable dynamic type (never emit it there); a `for (s in xs)` copies (fine: immutable);
an `init` block that reads `this` before all fields are set (Kotlin allows reading constructor properties only).
