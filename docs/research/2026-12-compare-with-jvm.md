# Generated programs compared with JVM Kotlin: the first report (P-797)

2026-12-29, compiler of commit db2429dd (0.22.0-alpha and P-814, P-787), seed 1, 1000 programs. How to run it: `docs/release.md`, "Comparison with JVM Kotlin".

## Result

| Outcome | Programs |
|---|---|
| compared (valid Kotlin) | 990 of 1000 |
| same output, normal and `--prod` | 911 |
| refused, and the dialect says so | 6 |
| refused without need | 39 |
| Go that does not compile | 30 |
| different output | 4 |
| internal error, endless compile, crash, hang, finding of `go vet` | 0 |

The programs have 236,683 lines. The 915 that ran on both sides have 4,575 cases and print 32,120 lines; 1,105 cases end with an exception, which is compared too.

**One difference is silently wrong**, and only in the kind of an exception. Everything else is loud: Go that does not compile, or a message of the compiler for a program that Kotlin accepts. In these 1000 there is no internal error, no endless program, no finding of `go vet`, no difference between the normal and the `--prod` build.

## Distinct differences

Ordered by severity. Each small program was run on both sides. "Programs" counts those of the 1000 with this cause (a program has the first cause that ends it).

| Cause (`tests/compare/causes.txt`) | Judgement | Programs | Small program | JVM | gokotlin |
|---|---|---|---|---|---|
| `empty-sublist` | silently wrong, minor: another exception | 4 | `listOf<Int>().subList(3, 1)` | `IndexOutOfBoundsException` | `IllegalArgumentException` (the same for a list with elements, `listOf(1).subList(5, 3)`; won't fix, 2026-12-30) |
| `unused-result` | invalid Go | 22 | `val x = listOf(1).fold(0) { a, b -> b }` without a read of `x`; the same for `reduce`, `mapOf(1 to 2).values.first()`, `firstNotNullOfOrNull`; `listOf(2).firstOrNull().let { println("q") }` | runs | `declared and not used: x` (`_t2`) |
| `dead-branch` | invalid Go | 1 | `val k = 5; var a = 1; if (run { a = 2; true }) println(a) else println(k)`; the same with the variable of a `for` | `2` | `declared and not used: k` (the branch that cannot run is left out) |
| `constant-max` | invalid Go | 2 | `val x: Long = maxOf(1L, -3L); println("x=${x}")` | `x=1` | `cannot use x (variable of type int) as int64 value in argument to strconv.FormatInt` |
| `constant-overflow` | invalid Go | 1 | `println(maxOf(Long.MAX_VALUE, Long.MAX_VALUE) shl 3)`; `maxOf(Long.MAX_VALUE, 5L) * 4L` | `-8`, `-4` | `constant 73786976294838206456 of type int64 overflows int64` |
| `constant-index` | invalid Go | 2 | `("" + 'b' + 0).substring(5)` | `IndexOutOfBoundsException` | `invalid argument: index 5 out of bounds [0:3]` |
| `elvis-condition` | invalid Go | 1 | `if (true.takeIf { e -> e } ?: run { x = 2; false }) println(x)`; the same as a branch of `when { }` | runs | `non-boolean condition in if statement` |
| `unused-when-subject` | invalid Go | 1 | `when (val r: Rs<Int> = mk()) { is Ok -> r.v.let { x -> 5 }; is Err -> r.m.let { y -> 6 } }` with a sealed `Rs` | `5` | `r declared and not used` |
| `sumof-literal` | refused without need | 35 | `listOf(1).sumOf { 2 }`, `listOf(1).sumOf { if (it > 0) 1 else 0 }` | `2`, `1` | `Overload resolution ambiguity between candidates: ...` (Int and Long); in a larger expression also `Unresolved reference 'rem'` |
| `discarded-let` | refused without need | 2 | `runCatching { 1 }.fold({ Op.A }, { Op.B }).let { 5 }`, `(if (c) Op.A else Op.B).let { 5 }` with an enum `Op` | `5` | `this expression as a statement has no Go translation` |
| `destruct-name` | refused without need | 2 | `mapOf(1 to 2).entries.fold(mapOf(3 to 4).mapValues { (a, b) -> a + b }) { acc, (k, v) -> acc.mapValues { (c, d) -> d + v } }` | `{3=9}` | `name '<destruct>' is not a valid Go identifier` |
| `documented.txt` | documented | 6 | `val (a, b) = p` for a `Pair` with a set of a data class, `xs + setOf(d)` | runs | the message of ADR-0024 |

One program of `unused-result` (`s1p0078`, `_t6` in a branch of a `when`) has the same message, but no small program written by hand shows it; `-Ponly=78 -PreduceFindings` gives the smallest one so far.

### The compiler does not end

Seed 2, 250 programs (246 valid: 215 the same, 1 refused as documented, 19 refused without need, 11 different; the same causes as above and the two marked "seed 2" below) needed nearly three times as long to compile. One program was the reason, and it came down to a line:

```kotlin
println(listOf<List<List<Int>?>?>(null).map { xs -> xs?.let { it.map { v -> v?.let { it.map { 1 } } } } })
```

kotlinc compiles it in the usual time; the compiler was stopped after 165 seconds (`xs?.let { }` in a lambda, one level less, compiles at once, and so does `xs?.map { }` in the place of `xs?.let { it.map { } }`). In the program the time is spent in `SelectValueLowering`, which visits nested blocks again and again. **Judgement: endless or exponential compile, the most severe of the loud ones, for code that people write.**

### Seen while the generator was made

These came from earlier versions of the rules or from seed 2, not from the 1000 programs above. `orEmpty` and `mapNotNull` were run again as small programs.

| Judgement | Small program | gokotlin |
|---|---|---|
| invalid Go | `val s: String? = "b"; s.orEmpty().padStart(3, 'x')`, `"b".orEmpty().drop(5)`: `orEmpty()` of a value that Kotlin knows to be a `String` | `cannot use s (variable of type *string) as string value in argument to strutil.PadStart` |
| invalid Go (seed 2, not made small) | `when (maxOf(-3L, 4000000000L)) { (listOf<Long>(10L).minOrNull() ?: 4000000000L) -> ... }`: `constant-max` in another place | `mismatched types int and int64` |
| refused without need (seed 2, not made small) | `run { s = s; (-4) as Any? } is String` in a lambda; as a program of its own it compiles | `String cannot be tested for or cast to at run time` |
| refused, not in the dialect | `listOf(1, 2).mapNotNull { null }` | ``a collection of `Nothing`, whose elements no code ever makes`` |
| crash of the Go compiler | one program of about 250 lines; it was not kept, the rules changed before it was looked at | `go build` ends with `panic: runtime error: invalid memory address`, in `cmd/compile/internal/ssagen.(*state).stmt` |

## Would it find a real bug?

The fix of P-814 (a view or range reads its `var` before the other arguments run) was taken out of `compiler/backend` in a copy of the compiler (`git show d2652511 -- compiler/`, reversed), and the same programs were run with it.

The first 250 programs find it twice (`s1p0040`, `s1p0213`, both builds); the unchanged compiler has no difference in them. The reduction gave this for `s1p0213`:

```kotlin
var error: Map<Int, Int> = mapOf(100 to 1)
error.let { element ->
    error = error.keys.fold(run {
        error = mapOf(3 to 1)
        mapOf(100 to 0)
    }) { index, y -> log("${y}")
        error }
}
```

The JVM logs `100`, the changed compiler `3`. An earlier version of the rules found nothing in 250 programs: it wrote a `var` too rarely between a read and the end of the same statement, and lambdas did not log what they got. Both are in the rules now.

## What the programs contain

From the table in `tests/runner/src/main/kotlin/gokotlin/tests/compare/Rules.kt`: 456 ways to write an expression or statement, and 29 kinds of declarations with 113 ways to use them. The weight is on what the changelog lines "silently wrong" of 0.18 to 0.22 were about:

- order of evaluation: a `var` is read and then written before the statement goes on (at every fourth place where that is possible), `t(n, x)` logs when `x` is computed, lambdas log their parameters;
- inlined collection functions, sequences, views (`withIndex`, `keys`, `values`, `entries`, `indices`), ranges, `for` loops with labels;
- `when` with and without a subject, smart casts, nullability, `?:`, `!!`; exceptions, `finally`, `runCatching`, a `return` out of all of them;
- data, value, enum and sealed classes, `equals` and `hashCode`, generic classes, delegation, `object`, open classes with an `init` that calls an open member, `inline`, `tailrec`, `vararg`, default arguments, local functions, captured variables;
- names that Go or the generated code use (`len`, `append`, `nil`, `range`, `string`, `type`, `error`), shadowed on purpose.

Not generated, because the dialect documents a difference: an `Int` beyond 32 bits (D1), strings beyond ASCII (D7), the order of a set or map with more than one element (D14; they are printed sorted), a read-only `List` that is still a `MutableList` behind it (snapshot), the text of an exception of the runtime, a lambda with effects where Kotlin does not promise the number of calls (`sortedBy`, `maxBy`), a changed collection while it is walked.

Not generated, a gap: coroutines, Go interop, several files or packages, `lateinit`, `lazy` and other delegated properties, unsigned and small integers, `Float`, `Regex`, formatting, nested, inner and local classes, extension receivers with `this@label`, context parameters, operators beyond `plus`, `times`, `get`, `iterator` and `compareTo`, `reified` beyond one function, two-dimensional arrays.

A program that is refused or is invalid Go hides whatever else is in it: 75 of the 990 (not the 4 with another output). Fixing `sumof-literal` and `unused-result` frees 57 of them.

## Time and memory

Two runs of the 1000 programs, with two other builds on the machine (load about 20 on 16 threads): 23 minutes each, 1.4 s for a program; an idle machine was not measured. The compiler took 657 s for the normal build (three compiles for each 250 programs, because refused programs are taken out) and 248 s for `--prod`, kotlinc 415 s, `go build` 53 s, the programs themselves 5 s. All processes together had at most 4.3 GB. Both runs had the same outcomes and signatures.
