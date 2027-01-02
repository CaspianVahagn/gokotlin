# P-887 · A member of a companion starts the class before its arguments

| Field | Value |
|---|---|
| Stage / WP | S9, 0.22.x (proposed) |
| Depends on | P-884, P-886 |
| Route | major |
| Spec | docs/dialect.md (Objects and companions), ADR-0017 |

## Goal
A call of a companion function, and a write to a companion property, starts the class before its arguments are evaluated, as on the JVM.

## Scope
- in: **silently wrong order**, ordinary classes: `class E { companion object { init { println("START E") }; fun g(n: Int) = n } }` with `println(E.g(log("a")))` prints `a`, `START E`; the JVM prints `START E`, `a`. The same for `E.v = log("a")`
- in: `K.g(E.A)` with `class K { companion object { init { println("START K") }; fun g(e: E) = e.ordinal } }` and an enum `E` with a companion that prints: the JVM starts `K`, then `E`; gokt `E`, then `K`
- out: enum classes and value classes (P-886 has the order right: `EntryStarts.receiver` puts the trigger in front), constructor calls (P-884)

## Acceptance criteria
- [x] Each program in a golden, compared with JVM Kotlin, normal and `--prod`; a call whose arguments have no effect keeps its Go
- [x] Definition of Done (CLAUDE.md) satisfied

## Notes
- Found by P-886 (2027-01-01), older than that work (0.22.7-alpha too). The Go function of the member starts the class, after the arguments.
- An `object` has the right order already (`O.g(log("a"))`, probed): its accessor is the receiver.

## Completion note
- Date: 2027-01-02
- Summary: the pass `ConstructorStarts` (P-884) also puts the start of the class (`eClassInit.Run(initECompanion)`, `lib.StartECompanion()`) in front of a call of a companion's member, where the program can tell: an argument or a default writes, prints or may fail, or reads what the start writes. No start in the class itself and its subclasses, and none when the arguments begin with a use of the companion (`E.v += f()`). The JVM has one order for all of them (probed): `@JvmStatic`, `@JvmField`, private members used by a nested class, `in`, a `try`, a loop or a `suspend` call among the arguments change nothing, unlike `new`. The companion of an interface is included.
- The question is asked more closely than for constructors (`memberStartIsSeen`): functions of the program are looked into for what may fail, loops of inlined library functions write nothing but their own list, and a start that only fills a table shows nothing. So `E.g(xs.map { it + 1 })`, `E.g(p.copy(x = 4).x)` and `Crc.update(c, bytes[i])` keep their Go.
- A read in front of the call is ordered against the start (`show(counter, E.g(1))`): `Effects` counts the start as part of the call.
- Named arguments in another order than the parameters were refused for a companion (fir2ir keeps the receiver in a temporary). The new pass `CompanionReceivers` removes the temporary and leaves the start in its place.
- The default argument of a companion function of an enum class or a value class comes after the start too (P-886 looked at the arguments only).
- `rt.ClassInit.Run` is split, so that Go inlines the check. Measured with `for (i in xs.indices) s += E.decode(xs[i])`, whose companion prints, so that a start stands in front of each call: 3.1 s before, 1.55 s now (loaded machine, order A B B A, three rounds).
- After the review (2027-01-02): **no pass keeps a companion in a temporary.** A companion has no Go type, and `DefaultArgsLowering` put the receiver into one as soon as an argument held statements, which the start of this ticket made more frequent: `Fn.g(Fn.g(f(), 1))` with a default that has an effect was refused (0.22.8 compiled it, and refused the same with a `try`, an `if` or `?: return` as the argument). `companionOperand` (`LowerUtil.kt`) is the one rule now: the start of the class stands where the temporary would, and the operand names the companion, for `DefaultArgsLowering`, `ConstructorStarts`, `ExpressionToStatementLowering`, `IntrinsicLowering` and `WiderElementLowering` (`m.put(k, E)` and `xs.set(i, E)` used as values). `CompanionReceivers` covers every temporary that fir2ir makes of a companion, not only the one of reordered arguments (safe call, indexed assignment, `++`, destructuring), and `ReturnableBlocks` also the copies that nested inlined calls have of it. `Effects` counts a companion behind its start as nothing, so single-use temporaries still go. Checked with a generated table of 33 forms of call times 23 kinds of argument (759 calls; each also with the companion of an enum class, a value class, an interface, from another class's companion, another package, and with `suspend` members): 0.22.8 refuses 311 of the 759, this compiler none, and all print what the JVM prints, normal and `--prod`.
- Deviations from ticket/spec (+ ADR link): ADR-0017, amendment P-887. The docs site (Definition of Done 5) is left to the coordinator.
- Findings / open questions added to docs/open-questions.md: none. New tickets: P-892 (an interface with a default method starts with the first object of an implementing class), P-893 (`@JvmStatic` in an `object`: arguments first on the JVM), P-894 (a constructor call whose argument fails inside a function of the program), P-895 (a companion as a value of its interface ignores its own `toString`).
- Goldens: `companion_member_start_arguments`, `_named`, `_writes`, `_places`, `_receivers`, `_throws`, `_failing_arguments`, `_suspend`, `_harmless`, `_library` (another package, and against the header); after the review `_defaults`, `_overloads`, `_temporaries`, more cases in `_library`, and the refused `@GoOverloads` on a companion function in `export_defaults_unsupported`.
- Verification: `compare-jvm.sh`, normal and `--prod`: the nine single-file goldens and about 150 more calls the same, but for P-892, P-893 and P-894. Goldens through the runner, chosen by content (companions, objects, start order, initialisers, headers, libraries, named and default arguments): 313 normal pass, `--prod` 302 pass and 11 skipped (export cases and library mode have none). `:compiler:backend:test :compiler:driver:test :compiler:frontend-bridge:test`: 591 tests pass. `go vet`, `go test` in `rt` pass. `launcherSync` changes nothing in `gokt/`. After the review, on the final state: 353 goldens chosen the same way pass, `--prod` 341 pass and 12 skipped; only goldens of this ticket changed their Go (fewer temporaries in `_named`, `_suspend` and `_library`). `:compiler:backend:test :compiler:driver:test` pass, `launcherSync` changes nothing. Not run: the full `goldenTest` and `goldenProdTest`, `check`, `e2eTest`, `releaseDryRun`, the sample projects.
