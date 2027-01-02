# Roadmap

gokt is in **alpha**. This page says what comes next, what "beta" will mean, and what has to happen before gokt leaves it. It gives an order, not dates, and plans can change.

```mermaid
flowchart LR
  a["Alpha: 0.23, 0.24"] --> t["Alpha: extended testing"]
  t --> b["Beta"]
  b --> s["1.0"]
```

## Alpha (now)

The language, the Go interop, the Gradle plugin and the IntelliJ support work and are tested. Breaking changes can come with any release; the [changelog](CHANGELOG.md) lists them.

| Release | Main content |
|---|---|
| 0.22.x | bug fixes, whenever they are needed |
| 0.23.0 | more of Kotlin 2.5: the remaining forms of value classes, constants computed at compile time, more of the standard library |
| 0.24.0 | the gokt compiler as a native binary, without a JDK, if the tests show that it works well; the Go type of a `ByteArray` in exported libraries becomes final |
| after 0.24.0 | extended testing: further features, a library for server-rendered web pages with Alpine.js, and two new [showcase](https://github.com/CaspianVahagn/gokotlin-showcase) projects of a kind gokt has not been used for yet |

The last stage is there to find bugs that the existing tests and programs do not reach.

## Beta

The beta starts after the extended testing, when

- no case is known in which a program silently gives a wrong result, other than the [documented differences](docs/dialect.md) from Kotlin on the JVM, and
- the exported Go API, the part of the generated code that other Go programs import, is stable.

During the beta:

- a breaking change to the language or to the exported Go API is announced with a deprecation first
- the internal shape of the generated Go can still change, for example to make it faster or easier to read
- bugs are still expected, above all in programs unlike those gokt was tested with

## Leaving the beta

gokt leaves the beta because of what other people experience with it, not because of a date. Two things are needed:

- **Adoption:** people outside this project use gokt for their own programs.
- **Reports from third parties:** these users report what works and what does not, and the serious problems they find are fixed.

Until then gokt stays in beta, even if its own tests find nothing more.

## How to help

Try gokt with a program of your own and [open an issue](https://github.com/CaspianVahagn/gokotlin/issues): for a bug, a missing feature, or a message that did not help. A short Kotlin example and the output of `gokt --version` are enough. Reports that everything worked are welcome too.
