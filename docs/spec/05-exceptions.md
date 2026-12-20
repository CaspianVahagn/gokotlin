# 05 · Exceptions (S4)

## Goal

`throw`/`try`/`catch`/`finally` behave like Kotlin, are implemented with `panic`/`recover`, and stack traces point at `.kt` lines.

## Hierarchy (`rt` + stdlib)

```mermaid
classDiagram
  class error { <<Go interface>> Error() string }
  class Throwable {
    <<rt.Throwable struct>>
    +Message *string
    +Cause *Throwable
    +Kind string
    +Stack []uintptr
    +Error() string
    +Unwrap() error
  }
  class Exception
  class RuntimeException
  class IllegalArgumentException
  class IllegalStateException
  class NullPointerException
  class IndexOutOfBoundsException
  class ArithmeticException
  class ClassCastException
  class GoError {
    +Err error
    +Unwrap() error
  }
  error <|.. Throwable
  Throwable <|-- Exception
  Exception <|-- RuntimeException
  RuntimeException <|-- IllegalArgumentException
  RuntimeException <|-- IllegalStateException
  RuntimeException <|-- NullPointerException
  RuntimeException <|-- IndexOutOfBoundsException
  RuntimeException <|-- ArithmeticException
  RuntimeException <|-- ClassCastException
  Exception <|-- GoError
```

- the Kotlin stdlib declares these classes; codegen of user subclasses uses the S3-06 inheritance scheme
- `catch (e: X)` = "is X" check on the recovered value (S3-08)

## `try` lowering

```mermaid
flowchart TD
  T([try block]) --> Wrap["func() { defer handler; body }()"]
  Wrap --> Run[run body]
  Run --> P{panicked?}
  P -->|no| Fin
  P -->|yes| Conv[rt.ToThrowable: convert recovered value]
  Conv --> Match{matches a catch clause in order?}
  Match -->|yes| Catch[run catch body]
  Match -->|no| Repanic[mark rethrow]
  Catch --> P2{catch panicked?}
  P2 -->|yes| Repanic
  P2 -->|no| Fin
  Repanic --> Fin[run finally]
  Fin --> R{rethrow pending?}
  R -->|yes| Panic([panic original value])
  R -->|no| Res([result value via _tN, or non-local return flag])
```

- `return`/`break`/`continue` inside `try` crosses a func literal: lowered to flag + value temporaries checked after the call
- `try` as expression → `_tN` assigned in body / catch (S1-02)

## Go runtime panic conversion (S4-03)

```mermaid
flowchart LR
  R[recovered value] --> K{type}
  K -->|*rt.Throwable| Same[as is]
  K -->|runtime.Error index out of range| IOOBE[IndexOutOfBoundsException]
  K -->|runtime.Error nil pointer| NPE[NullPointerException]
  K -->|runtime.Error divide by zero| AE[ArithmeticException]
  K -->|runtime.Error interface conversion of a nil interface, P-401| NPE
  K -->|runtime.Error interface conversion| CCE[ClassCastException]
  K -->|error| GE[GoError]
  K -->|other| RE[RuntimeException with fmt.Sprint value]
```

## Constraints

- stack captured at `Throwable` construction (`runtime.Callers`), printed with `.kt` file:line thanks to `//line`
- uncaught exception output: `Exception in thread "main" <Kind>: <message>` + frames, exit code 2 (Go panic default)
- `use {}` → `defer` close, close errors suppressed onto primary exception
- `Result<T>` is a stdlib class, `runCatching` inline
