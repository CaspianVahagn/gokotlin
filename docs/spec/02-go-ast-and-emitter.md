# 02 · Go AST, printer, `//line`

## Goal

A typed Kotlin model of Go syntax that prints gofmt-clean source with `//line` directives mapping back to `.kt` positions.

## Model

```mermaid
classDiagram
  class GoNode {
    <<sealed>>
    +SourcePos? pos
  }
  class SourcePos {
    +String file
    +int line
    +int col
  }
  class GoFile {
    +String pkg
    +List~GoImport~ imports
    +List~GoDecl~ decls
  }
  class GoImport { +String path; +String? alias }
  class GoDecl { <<sealed>> }
  class FuncDecl { +Receiver? recv; +String name; +List~TypeParam~ tparams; +Signature sig; +Block body }
  class TypeDecl { +String name; +List~TypeParam~ tparams; +GoType type }
  class VarDecl { +String name; +GoType? type; +GoExpr? init }
  class ConstDecl { +String name; +GoExpr value; +bool iota }
  class GoStmt { <<sealed>> }
  class GoExpr { <<sealed>> }
  class GoType { <<sealed>> }

  GoNode <|-- GoFile
  GoNode <|-- GoDecl
  GoNode <|-- GoStmt
  GoNode <|-- GoExpr
  GoNode <|-- GoType
  GoDecl <|-- FuncDecl
  GoDecl <|-- TypeDecl
  GoDecl <|-- VarDecl
  GoDecl <|-- ConstDecl
  GoNode --> SourcePos
  GoFile *-- GoImport
  GoFile *-- GoDecl
```

Statement / expression / type node kinds (one sealed subclass each):

| Kind | Nodes |
|---|---|
| GoStmt | `Block`, `ExprStmt`, `Assign(=,:=,op=)`, `IncDec`, `VarStmt`, `If`, `For(init;cond;post)`, `ForRange`, `Switch`, `TypeSwitch`, `Select`, `Return`, `Break(label)`, `Continue(label)`, `Labeled`, `Go`, `Defer`, `Send`, `Goto` |
| GoExpr | `Ident`, `BasicLit`, `CompositeLit`, `FuncLit`, `Call`, `Selector`, `Index`, `Slice`, `TypeAssert`, `Unary`, `Binary`, `Paren`, `Star`, `KeyValue`, `Conversion` |
| GoType | `Named(pkg?, name, targs)`, `Pointer`, `Slice`, `Array`, `Map`, `Chan(dir)`, `Func`, `Struct`, `Interface`, `Any` |

## `//line` emission

```mermaid
flowchart TD
  S([print statement]) --> HasPos{stmt.pos != null?}
  HasPos -->|no| Print[print stmt]
  HasPos -->|yes| Same{pos.file,line == implied pos?}
  Same -->|yes| Print
  Same -->|no| Col{at line start?}
  Col -->|yes| Emit["emit //line file.kt:line:col on own line"]
  Col -->|no| Inline["emit /*line file.kt:line:col*/ before expr"]
  Emit --> Remember[last = pos]
  Inline --> Remember
  Remember --> Print
  Print --> Done([next])
```

- implied pos = last directive advanced by one line per printed newline (Q34); comparing with the last *emitted* directive would mis-map e.g. `return` on the same Kotlin line as its `if`
- `LineDirectivePolicy` returns `file:line:col`; the printer decides own-line vs inline `/*line …*/`
- path in `//line` is relative to the .go file's directory by default (goldens stay machine-independent); `gokt compile --line-paths=absolute` for IDE source listing (Q3, measured in S0-07)
- synthetic nodes (temporaries, generated helpers) inherit the pos of the Kotlin expression they came from
- a function's first `//line` precedes `func`, so Delve stack frames show the `.kt` name

## Imports

```mermaid
flowchart LR
  Gen[codegen references pkg path] --> Reg[ImportRegistry per file]
  Reg --> Clash{name clash?}
  Clash -->|no| Plain["import \"fmt\""]
  Clash -->|yes| Alias["import fmt2 \"other/fmt\""]
  Plain --> Sort[sorted, std first, then others]
  Alias --> Sort
```

## Constraints

- driver always pipes printer output through `gofmt`; gofmt must not reorder lines (would break `//line` placement), so the printer emits gofmt-stable layout and S0-04 unit tests assert `print(x) == gofmt(print(x))`
- no unused imports, no unused variables (Go compile errors)
- deterministic iteration order everywhere (no `HashMap` iteration in emitters)
