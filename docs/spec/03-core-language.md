# 03 · Core language lowerings (S1, S2)

## Goal

Kotlin expressions, functions, lambdas and inline stdlib become plain, readable Go with no helper calls left behind.

## Expression → statement (S1-02)

```mermaid
flowchart TD
  E([IR expression]) --> Kind{kind}
  Kind -->|pure Go expression| Direct[emit expr]
  Kind -->|if / when / try / block used as value| Need{used as value?}
  Need -->|no| Stmt[emit as statement]
  Need -->|yes| Tmp["var _tN T before current stmt"]
  Tmp --> Branches[each branch assigns _tN]
  Branches --> Use[replace expr with _tN]
  Kind -->|Nothing-typed branch| NoAssign[branch ends in panic / return, no assign]
  NoAssign --> Use
```

Example target:

```go
var _t1 string
if x > 0 {
	_t1 = "pos"
} else {
	_t1 = "neg"
}
s := _t1
```

## `when` (S1-03)

```mermaid
flowchart TD
  W([when]) --> Subj{has subject?}
  Subj -->|no| IfChain[if / else if chain]
  Subj -->|yes| Consts{all branches constant equality?}
  Consts -->|yes| Switch["switch subj { case a, b: }"]
  Consts -->|no| TypeOnly{all branches is-checks?}
  TypeOnly -->|yes| TSwitch["switch v := subj.(type)"]
  TypeOnly -->|no| Mixed["_tS := subj; if/else chain"]
```

## Loops & ranges (S1-04)

| Kotlin | Go |
|---|---|
| `for (i in a..b)` | `for i := a; i <= b; i++` |
| `for (i in a until b)` / `a..<b` | `for i := a; i < b; i++` |
| `for (i in b downTo a step s)` | `for i := b; i >= a; i -= s` |
| `repeat(n) { }` | `for _t := 0; _t < n; _t++` |
| `for (x in list)` | `for _, x := range list` |
| `for ((i, x) in list.withIndex())` | `for i, x := range list` |
| `for (i in list.indices)` | `for i := 0; i < len(list); i++` (length read once) |
| `for ((k, v) in map)` / `for (k in map.keys)` / `for (v in map.values)` | `for k, v := range m` / `for k := range m` / `for _, v := range m` (order unspecified, D14) |
| `for (x in set)` / `for (c in string)` | `for x := range s` / `for _, c := range str` (code points) |
| `break@outer` / `continue@outer` | Go labels `outer:` |

- range bound evaluated once (temporary if not a constant or local)

## Functions & lambdas (S1-06 … S1-09)

```mermaid
flowchart TD
  Call([call site]) --> Inline{callee inline?}
  Inline -->|yes| Inl[IR inliner: body substituted, labeled return → goto/break or assignment]
  Inline -->|no| Defaults{missing args with defaults?}
  Defaults -->|yes| Fill[evaluate defaults at call site in declaration order]
  Defaults -->|no| Var{vararg?}
  Fill --> Var
  Var -->|spread *arr| Spread["f(arr...)"]
  Var -->|elements| Pack["f(a, b, c)"]
  Var -->|no| Plain["f(args)"]
```

- named args → positional, evaluation order preserved via temporaries when reordered
- local `fun` → `name := func(...) {...}` (recursive: `var name func(...); name = func...`)
- lambdas → Go func literals; captured `var` captured by reference natively
- function types `(A) -> R` → `func(A) R`; `() -> Unit` → `func()`
- `return@label` in non-inline lambda → `return` in the func literal

## Inline-first stdlib (S2)

```mermaid
flowchart LR
  K["list.filter { it > 0 }.map { it * 2 }"] --> Gate{"every lambda passes<br/>the effect gate?"}
  Gate -- yes --> Fuse[CollectionChainFusion: one loop]
  Fuse --> One["result := make([]int, 0, len(list))<br/>for _, it := range list { if it > 0 { result = append(result, it*2) } }"]
  Gate -- no --> Inl[inline filter, map]
  Inl --> Loops["result := []int{}<br/>for _, it := range list { if it > 0 { result = append(result, it) } }<br/>result_1 := make([]int, 0, len(result))<br/>for _, it := range result { result_1 = append(result_1, it*2) }"]
```

- chains of stdlib transforms whose lambdas have no effect and cannot throw are one loop per segment, terminals make no list ([ADR-0044](../adr/0044-collection-chain-fusion.md), P-142); a lambda that fails the gate keeps one loop per stage (Kotlin's eager order)

- stdlib body written in Kotlin with `inline`; Go mapping via `@GoIntrinsic("strings.ToUpper")` only when better; the template language and the import handling are in `stdlib/README.md#goIntrinsic`
- acceptance for every S2 ticket: output contains no call to the inlined stdlib function

## Collections (D13–D15)

```mermaid
classDiagram
  class List~T~ {
    <<Go slice of T>>
    +size() len
    +get(i) index
  }
  class MutableList~T~ {
    <<pointer to slice, bare slice if private>>
    +add(x) append
  }
  class Map~K,V~ {
    <<Go map K to V>>
  }
  class Set~T~ {
    <<Go map T to empty struct>>
  }
  List <|-- MutableList
```

- `MutableList.add` on a `[]T` re-assigns the list variable, so a callee's `add` would be lost: a `MutableList` **is** `*[]T` wherever more than one holder can see it (parameters, results, properties, closure parameters, collection elements, a local that is aliased); a local that is only used by its own function stays a bare `[]T` (decided by [ADR-0004](../adr/0004-mutablelist-representation.md), which settles open question Q4)
- a `MutableList` given where a `List` is expected is dereferenced (`f(*xs)`): the read-only view is the slice at that moment
- `Map` / `MutableMap` and `Set` / `MutableSet` are Go reference types and need no pointer; keys are primitives and `String` only (Q11)
- list members are `@GoIntrinsic` templates written for the slice (`$0 = append($0, $1)`); `for` over a collection is a Go `range` loop (`ForLoopsLowering`), see [loops](#loops--ranges-s1-04)

## Constraints

- no closure allocation for inlined lambdas
- integer `/` and `%` follow Go (truncated), identical to Kotlin for signed types
- `Int` arithmetic is 64-bit (D1); S0-09 verifies frontend folding
