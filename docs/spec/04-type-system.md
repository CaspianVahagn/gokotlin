# 04 · Type system (S3)

## Goal

Kotlin classes, interfaces, objects, enums, sealed hierarchies and generics map to Go structs, interfaces and type parameters with Kotlin semantics preserved.

## Type mapping decision

```mermaid
flowchart TD
  T([Kotlin type]) --> Prim{primitive D1-D6?}
  Prim -->|yes| Nul1{nullable?}
  Nul1 -->|no| GoPrim[int, int64, float64, bool, rune ...]
  Nul1 -->|yes| PtrPrim["*int ..."]
  Prim -->|no| Str{String?}
  Str -->|yes| Nul2{nullable?}
  Nul2 -->|no| GoStr[string]
  Nul2 -->|yes| PtrStr["*string"]
  Str -->|no| Coll{List / Map / Set?}
  Coll -->|yes| GoColl["[]T, map[K]V, map[T]struct{}"]
  Coll -->|no| Iface{interface or sealed or open class?}
  Iface -->|yes| GoIface[Go interface value, nil = null]
  Iface -->|no| VC{value class?}
  VC -->|yes| VCN{several properties?}
  VCN -->|"no, property a Go scalar, String, enum, collection ..."| Named["named type: type UserId string"]
  VCN -->|"no, property an interface, class or nullable (P-327)"| Struct1["struct of one field: type Html struct { w_ BufWriter }"]
  VCN -->|"yes (P-347, ADR-0055)"| StructN["struct value: type Segment struct { Start, Stop int }, value receivers, []Segment"]
  Named & Struct1 & StructN --> VCNul{nullable?}
  VCNul -->|no| VCVal[the value, copied like an int]
  VCNul -->|"yes (D12; rt.Opt[T] for several properties after P-348)"| VCBox["the box *Segment, nil = null"]
  VC -->|no| Enum{enum?}
  Enum -->|yes| EnumT["type Color int"]
  Enum -->|no| Fn{function type?}
  Fn -->|yes| GoFunc["func(A) R"]
  Fn -->|no| Ptr["*Struct, nil = null"]
```

## Final class (S3-01)

```kotlin
class Point(val x: Int, var y: Int) { fun len() = x + y }
```

```mermaid
classDiagram
  class Point {
    <<Go struct>>
    +X int
    +Y int
    +Len() int
  }
  class NewPoint {
    <<Go func>>
    NewPoint(x int, y int) *Point
  }
  NewPoint ..> Point : returns
```

- `init` blocks + property initialisers run in declaration order inside the constructor func
- custom getter/setter → `X()` / `SetX(v)` methods, backing field `x` unexported (`x_` when a member of the struct, of a struct it embeds or of a same-package subclass has the Go name `x`, P-410)
- `private`/`internal` → unexported (D22); internal constructor name `newPoint`

## Inheritance (S3-06, ADR-0002 candidate)

```mermaid
classDiagram
  class Shape_vt {
    <<Go interface: virtual method set>>
    Area() float64
    Describe() string
  }
  class ShapeBase {
    <<Go struct: open class Shape>>
    self Shape_vt
    name string
    Describe() string
  }
  class Circle {
    <<Go struct>>
    ShapeBase
    r float64
    Area() float64
  }
  Circle *-- ShapeBase : embeds
  ShapeBase --> Shape_vt : self
  Circle ..|> Shape_vt
```

```mermaid
sequenceDiagram
  participant C as caller
  participant Ci as *Circle
  participant B as ShapeBase.Describe
  C->>Ci: Describe()
  Ci->>B: promoted method
  B->>Ci: self.Area()  (virtual)
  Ci-->>B: area
  B-->>C: string
```

- `self` set by the most-derived constructor before any `init` block runs
- `super.f()` → `x.ShapeBase.F()` (static call)
- final classes: no `self`, no `_vt` interface (zero overhead)
- ADR-0002 must decide: interface name convention, how `is Shape` is checked, abstract members

## Sealed + `when` (S3-07)

```mermaid
flowchart LR
  Sealed["sealed interface Expr"] --> I["type Expr interface { isExpr() }"]
  Num["data class Num(val v: Int): Expr"] --> NumS["type Num struct{V int}; func (*Num) isExpr() {}"]
  When["when (e) { is Num -> … }"] --> TS["switch e := e.(type) { case *Num: … default: panic(unreachable) }"]
```

## Objects, enums (S3-03, S3-04)

| Kotlin | Go |
|---|---|
| `object Config` | `var Config = &config{}` + `sync.Once` when it has a non-const init |
| `companion object` members | package-level funcs/vars prefixed `<Class>` (`PointOrigin`) |
| `enum class Color(val rgb: Int) { RED(1) … }` | `type Color int`, `const (ColorRed Color = iota …)`, `var colorRgb = [...]int{…}`, `func (c Color) Rgb() int` |
| `Color.entries` | `[]Color{ColorRed, …}` package var |
| `Color.valueOf(s)` / `.name` / `.ordinal` | lookup table / `int(c)` |

## Generics (S3-13, ADR-0003)

```mermaid
flowchart TD
  G([generic declaration]) --> Bound{bounds expressible as Go constraint?}
  Bound -->|yes, no star projection or variance use-site| GoTP["Go type parameter [T any] / [T Comparable]"]
  Bound -->|no| Erase[erase to any + type assertions at use]
  GoTP --> Method{generic method on class?}
  Method -->|yes| Free["package func Box_map[T, R any](b *Box[T], …) (Go has no generic methods)"]
  Method -->|no| Keep[keep as func/type param]
```

## Equality & toString (S3-12, D20)

| Kotlin | Go |
|---|---|
| `a == b` primitives/strings | `a == b` |
| `a == b` class with `equals` | `rt.Equals(a, b)` → nil-safe `a.Equals(b)` |
| `a === b` | pointer `==` |
| `"$obj"` / `toString()` | `obj.String()` (`fmt.Stringer`) |
| data class | generated `Equals`, `HashCode`, `String` (`Point(x=1, y=2)`), `Copy` |

## Constraints

- class reference = `*T`; struct copy never implicit
- generated method sets stay minimal: no `String()` unless `toString` is declared or class is `data`
- `is`/`as` on final class → `x.(*T)`; on interface → `x.(I)`; `as?` → comma-ok form
- `!!` → `rt.NPE()` panic when nil (S3-09)
