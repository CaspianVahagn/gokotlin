# 0015 · Nested classes are lifted to the file level, named by their outer chain

## Status

Accepted (P-15).

## Date

2026-12-02

## Context

`sealed class Lookup { class Found(...) : Lookup() }` is the idiomatic Kotlin shape, but a class declared in a class was `unsupported` (Q184). Go has no nested types.

## Decision

1. **Lowering, not a codegen special case.** `NestedClassLowering` (right after the inliner) moves every nested class, interface, object and enum of a class, interface or object to the declarations of its file, directly behind its outer class (depth first, source order: deterministic). Every later pass and the codegen then see file-level classes; sealed exhaustiveness, type switches, `toString`, enums and objects need no change. The outer class is kept in a weak identity map (`NestedClasses`) because `GoNaming` needs it. The stdlib files (`kotlin.*`) are not touched (`Map.Entry` must stay nested for the type mapper).
2. **Go name = the Kotlin names of the outer chain, each capitalised, concatenated**: `Lookup.Found` is `LookupFound`, `NewLookupFound`, marker `isLookupFound`; exported iff the nested class is (D22); a nested object follows ADR-0013 (`shapeUnit`, value `ShapeUnit`, `ShapeUnitType` when exported in a multi-package project). Rejected: `Lookup_Found` (Go lint style, and `_` already separates the extension and lifted-member names `Box_map`, which would make `Box_map` ambiguous).
3. **Uniqueness.** A top-level declaration never changes its Go name because a nested class exists. A nested class whose joined name equals a top-level class name (`class BoxItem` next to `Box.Item`) or an earlier nested one gets `_2`, `_3`, ... (`BoxItem_2`, `NewBoxItem_2`, decided in `GoNaming.collectEntries` before the usual resolution); its constructors are therefore not overload-mangled.
4. `toString` of a data class and `Kind` of an exception keep the simple Kotlin name.
5. **Out of scope, still diagnostics:** `inner` classes (`.kt:line:col: unsupported: inner class X`), a class nested in a companion object, `object X : SealedClass()` (P-16).

## Consequences

Golden cases `nested_class`, `nested_sealed`, `nested_collision`, `classes_unsupported` (inner); e2e `gin_sqlite` uses `sealed class Lookup` with nested subclasses across three packages. Nested types are visible to the whole Go package, like private top-level ones (Kotlin `private` nested classes are unexported names, which is the same visibility Go can express).
