# kotlin-compiler-go as a replacement for the JVM front end (2026-12-30)

Question: can <https://github.com/barteo/kotlin-compiler-go> (`kc`) replace `kotlin-compiler-embeddable` in gokt? Read at commit `afd904e2`. Code and public metadata only; nothing was built or run.

**Result: no. Watch it; its parser could serve a formatter or linter in the native launcher.**

| Point | Finding |
|---|---|
| What it is | own implementation in Go of the Kotlin 2.5.0 checker and a generator of JVM class files, about 250,000 lines; only the parser `psi` is a translation of JetBrains code |
| Output | JVM class files, straight from its syntax tree. No Kotlin IR, no FIR. 149 of the 160 files of `compiler/backend` (56,919 of 59,211 lines) import the Kotlin IR API |
| Platform | basic types and collections are JVM types in the checker, `Int` has 32 bits. gokt declares `kotlin.*` in its own source and has a 64-bit `Int` |
| Public Go API | `psi` and `analysis`; checker and typed tree are `internal/` |
| Tests (its own files, not reproduced) | 7,335 JetBrains box tests and 10,926 diagnostics tests pass, 1,087 skipped; issue #554 lists wrong output found with real applications |
| Cost of a replacement | about 67,600 lines of `backend`, `frontend-bridge`, `driver` and `goast` again in Go, an IR and an inliner, and a fork of its checker for a platform without the JVM |
| Agreement with IntelliJ | none: the IDE uses the JetBrains front end |
| Licence, health | Apache 2.0; two months old, very active, 453 of about 550 commits by one author |

As a process that hands a tree to the JVM backend it brings nothing: the JVM stays.

**What would change the answer:** a stable public typed tree with all type arguments and casts, a platform without JVM types, more than one maintainer, and a failed native-image route (below).

## The other way to a gokt without a JVM

JetBrains publishes an experimental GraalVM native image of `kotlinc` (KT-87693; archives for Linux x86_64, macOS arm64 and Windows x86_64 with 2.5.0) and works on one of the compiler daemon (KT-91319, KT-82373). ADR-0033 and Q27 say that the compiler does not support this; that is out of date. The published program is a command line and cannot run the gokt backend, so gokt needs an image of its own: ticket P-852. Known hurdles: the embeddable jar has no native-image metadata (KT-86355), one build per platform, the G1 collector (KT-90902) and profile-guided optimisation (KT-90906) only with Oracle GraalVM.
