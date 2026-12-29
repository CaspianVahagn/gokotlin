package gokotlin.tests.compare

/**
 * What the generated programs are made of (P-797). A line of [RULES] is `flags Type = text`: a way to write an expression of the type (`Stmt`: a statement). In the text
 *
 * - `` `T` `` is a place for any expression of the type T; `` `!T` `` one without effects and exceptions (used where the order or the number of calls is not Kotlin's promise),
 *   `` `Ref T` `` a visible variable, `` `Var T` `` one that can be assigned, `` `Val T` `` one that cannot; `` `Block` `` some statements, `` `Show` `` prints a variable, `` `R` `` the value of a `return`;
 * - `@T` declares a variable (`@!T`: one that can be assigned) for the text behind the next `->` or `{`, up to its `}`; `@@T` one for the statements that follow; `@name=T` has that name;
 * - `~T~` is the type as Kotlin source; `^T` prints nothing: from here the variable of the last `` `Val ..` `` is smart-cast to T; `#` is a number of its own for each use of the rule; `;` starts a new line (`;;` with a semicolon);
 * - `{` opens a scope, `%{` a lambda that is not inlined (no `return` out of it), `{:T` the body of a function with the result T.
 *
 * Type variables: `A B D` any type, `E` one that is no collection, `N` one that is not nullable, `K` one that can be a map key here, `C` one that has an order, `S` one whose text has no set or map (their order is
 * not Kotlin's, D14), `H` one whose hash is defined, each also with a number (`K1`); `X Y` in the rules of a declaration, where the others are those of the declaration.
 *
 * Types that Kotlin does not have: `Tiny` (an `Int` from -9 to 9), `One` and `OneMap` (a `Set` and a `Map` of at most one element, so that their order is known), `MList MSet MMap` (the
 * mutable ones), `Seq` (`Sequence`), `Iter` (`Iterable`), `Arr`, `IntArr`, `F<A, B>` (`(A) -> B`), `P<A>` (`() -> A`), `Range`, `Any` (`Any?`).
 *
 * Flags: `new` a literal of the type (used where a program must end), `effect` it does something, `throws` it may throw, `mut` it changes a collection (never while one is walked: the JVM
 * throws a `ConcurrentModificationException` there), `ret` it needs a function to return from, `loop` a loop around it, `top` it can stand outside of a function too, `big` / `huge` the `Int` may be large, `times` the size is a product, `sub` Kotlin infers a subtype unless the text around says more; a number: how often it is chosen.
 *
 * What the dialect documents as different is not written here: an `Int` beyond 32 bits (D1, [Node.bound]), a string beyond ASCII (D7), the order of a set or map (D14: printed sorted, walked
 * with effects only as `One` and `OneMap`), a `MutableList` kept as a `List` (a snapshot here: `toList()`), the text of an exception of the runtime ([Program.PROLOGUE] prints its kind), a
 * lambda with effects in `sortedBy` and the like (`!C`).
 */
internal val RULES = $$"""
effect 3 A = t(#, `A`)
effect A = run { log("#"); `A` }
effect A = run { `Stmt`; `A` }
effect 6 A = run { `Var B` = `B`; `A` }
effect 3 A = run { `Var A` = `A`; `A` }
A = if (`Boolean`) `A` else `A`
A = if (`Boolean`) { `Stmt`; `A` } else { `A` }
A = when { `Boolean` -> `A`; `Boolean` -> `A`; else -> `A` }
A = when (`Int`) { 0, 1 -> `A`; in 2..5 -> `A`; else -> `A` }
A = when (val @K = `K`) { `K` -> `A`; `K`, `K` -> `A`; else -> `A` }
A = when (`Val Any`) { is Int -> { ^Int `A` }; is String -> { ^String `A` }; null -> `A`; else -> `A` }
A = if (`Val N?` != null) { ^N `A` } else { `A` }
A = if (`Val N?` == null) `A` else { ^N `A` }
A = try { `A` } catch (@Oops: Oops) { `A` }
A = try { `A` } catch (@Exception: Exception) { `A` } finally { `Stmt` }
A = try { `Stmt`; `A` } finally { `Stmt` }
A = runCatching { `A` }.getOrElse { `A` }
A = runCatching { `A` }.fold({ @A -> `B` }, { `B` }).let { `A` }
throws A = if (`Boolean`) `A` else throw Oops("#")
ret A = if (`Boolean`) `A` else return `R`
ret A = run { if (`Boolean`) return `R`; `A` }
ret N = `N?` ?: return `R`
loop N = `N?` ?: continue
loop A = if (`Boolean`) `A` else break
throws N = `N?` ?: throw Oops("#")
N = `N?` ?: `N`
throws N = `N?`!!
throws N = requireNotNull(`N?`)
A = `B`.let { @B -> `A` }
A = `N?`?.let { @N -> `A` } ?: `A`
A = `A`.also { @A -> `Stmt` }
A = `List<B>`.fold(`A`) { @A, @B -> `A` }
A = `List<B>`.foldRight(`A`) { @B, @A -> `A` }
A = `List<B>`.foldIndexed(`A`) { @Tiny, @A, @B -> `A` }
A = `List<B>`.withIndex().fold(`A`) { @A, (@Tiny, @B) -> `A` }
A = `One<K>`.withIndex().fold(`A`) { @A, (_, @K) -> `A` }
A = `One<K>`.fold(`A`) { @A, @K -> `A` }
A = `OneMap<K, B>`.values.fold(`A`) { @A, @B -> `A` }
A = `OneMap<K, B>`.keys.fold(`A`) { @A, @K -> `A` }
A = `OneMap<K, B>`.entries.fold(`A`) { @A, (@K, @B) -> `A` }
A = `Ref MList<B>`.fold(`A`) { @A, @B -> `A` }
A = `Seq<B>`.fold(`A`) { @A, @B -> `A` }
A = `Range`.fold(`A`) { @A, @Tiny -> `A` }
A = `Iter<B>`.fold(`A`) { @A, @B -> `A` }
throws A = `List<A>`.reduce { @A, @A -> `A` }
throws A = `List<A>`.first()
throws A = `List<A>`.last { @A -> `Boolean` }
throws A = `List<A>`.first { @A -> `Boolean` }
throws A = `List<A>`.single()
throws A = `List<A>`[`Tiny`]
throws A = `Ref MList<A>`[`Tiny`]
throws A = `Seq<A>`.first()
throws K = `One<K>`.first()
throws A = `OneMap<K, A>`.values.first()
throws A = `Map<K, A>`.getValue(`K`)
A = `List<A>`.getOrElse(`Tiny`) { @Tiny -> `A` }
A = `Pair<A, B>`.first
A = `Pair<B, A>`.second
A = `Pair<A, B>`.let { (@A, @B) -> `A` }
A = with(`List<B>`) { `A` }
effect throws A = `Ref F<B, A>`(`B`)
effect throws A = `Ref P<A>`()
mut throws A = `Ref MList<A>`.removeAt(`Tiny`)
mut throws A = `Ref MList<A>`.removeLast()
mut N = `Ref MMap<K, N>`.getOrPut(`K`) { `N` }
N = `Map<K, N>`.getOrDefault(`K`, `N`)
N = `Map<K, N>`.getOrElse(`K`) { `N` }
N = `Map<K, N>`[`K`] ?: `N`
K = `K`.takeIf { @K -> `Boolean` } ?: `K`
throws C = `List<C>`.max()
throws C = maxOf(`C`, `C`)
C = `List<C>`.minOrNull() ?: `C`

sub N? = `N`
A? = `A?`?.takeIf { @A -> `Boolean` }
A? = `B`.let { @B -> `A?` }
A? = `List<A>`.firstOrNull()
A? = `List<A>`.lastOrNull { @A -> `Boolean` }
A? = `List<A>`.find { @A -> `Boolean` }
A? = `List<A>`.getOrNull(`Tiny`)
A? = `List<B>`.firstNotNullOfOrNull { @B -> `A?` }
A? = `List<A>`.maxByOrNull { @A -> `!C` }
A? = `List<A>`.reduceOrNull { @A, @A -> `A` }
A? = `Seq<A>`.firstOrNull { @A -> `Boolean` }
A? = `Map<K, A>`[`K`]
A? = `B?`?.let { @B -> `A` }
A? = `B?`?.let { @B -> `A?` }
A? = runCatching { `A` }.getOrNull()
A? = `List<A>`.singleOrNull()
mut A? = `Ref MList<A>`.removeFirstOrNull()
mut A? = `Ref MMap<K, A>`.put(`K`, `A`)
mut A? = `Ref MMap<K, A>`.remove(`K`)
C? = `List<C>`.maxOrNull()
C? = `List<B>`.maxOfOrNull { @B -> `C` }

sub Any = `S`
sub Any = `S?`
new Any = `Int` as Any?
new Any = `String` as Any?

Int = `Tiny`
Int = `List<A>`.size
Int = `Set<K>`.size
Int = `Map<K, B>`.size
Int = `Ref MList<A>`.size
Int = `List<A>`.count { @A -> `Boolean` }
Int = `Set<K>`.count { @K -> `!Boolean` }
Int = `Map<K, B>`.count { (@K, @B) -> `!Boolean` }
Int = `List<A>`.indexOf(`A`)
Int = `List<A>`.lastIndexOf(`A`)
Int = `List<A>`.indexOfFirst { @A -> `Boolean` }
Int = `List<A>`.lastIndex
big Int = `List<Int>`.sum()
big Int = `List<A>`.sumOf { @A -> `Int` }
big Int = `Set<K>`.sumOf { @K -> `!Int` }
big Int = `Map<K, Int>`.values.sum()
big Int = `Seq<Int>`.sum()
big Int = `IntArr`.sum()
big Int = `Range`.sumOf { @Tiny -> `Int` }
Int = `IntArr`.size
Int = `String`.length
Int = `String`.indexOf(`String`)
Int = `String`.count { @Char -> `Boolean` }
throws Int = `String`.take(4).toInt()
Int = `String`.take(4).toIntOrNull() ?: `Int`
Int = `C`.compareTo(`C`).coerceIn(-1, 1)
huge Int = `H`.hashCode()
Int = `Char`.code
Int = `Char` - `Char`
Int = (`Long` % 1000).toInt()
Int = (`Double`).coerceIn(-99.0, 99.0).toInt()
Int = maxOf(`Int`, `Int`)
Int = minOf(`Int`, `Int`, `Int`)
Int = `Int`.coerceIn(0, 9)
Int = `Int`.coerceAtLeast(`Int`)
Int = -`Int`
throws Int = `Int` / `Int`
throws Int = `Int` % `Int`
throws Int = `Int`.floorDiv(`Tiny`)
throws Int = `Int`.mod(`Tiny`)
effect 3 Int = `Var Int`++
effect 3 Int = ++`Var Int`
effect Int = `Var Int`--
Int = if (`Val Any` is Int) { ^Int `Int` } else { `Int` }

Long = `Long` + `Long`
Long = `Long` - `Int`
Long = `Long` * `Long`
throws Long = `Long` / `Long`
Long = `Int`.toLong()
Long = `List<Long>`.sum()
Long = `List<A>`.sumOf { @A -> `Long` }
Long = `Long` xor (`Long` shl 3)
Long = `Long` shr 2
Long = maxOf(`Long`, `Long`)
Long = -`Long`

Double = `Double` + `Double`
Double = `Double` * `Double`
Double = `Double` - `Int`
Double = `Double` / `Double`
Double = `Int`.toDouble()
Double = `List<Double>`.sum()
Double = `List<Int>`.average()
Double = -`Double`
Double = maxOf(`Double`, `Double`)

Char = 'a' + `Tiny`.coerceAtLeast(0)
Char = `Char`.uppercaseChar()
throws Char = `String`.first()
throws Char = `String`[`Tiny`]
Char = `String`.lastOrNull() ?: `Char`

3 Boolean = `A` == `A`
Boolean = `A` != `A`
Boolean = `N?` == `N?`
Boolean = `N?` == null
Boolean = `N?` != null
Boolean = `C` < `C`
Boolean = `C` >= `C`
Boolean = `Double` == `Double`
Boolean = `Boolean` && `Boolean`
Boolean = `Boolean` || `Boolean`
Boolean = !`Boolean`
Boolean = `Boolean` xor `Boolean`
Boolean = `List<A>`.isEmpty()
Boolean = `A` in `List<A>`
Boolean = `K` in `Set<K>`
Boolean = `K` !in `Map<K, A>`
Boolean = `B` in `OneMap<K, B>`.values
Boolean = `Int` in `Tiny`..`Tiny`
Boolean = `C` in `C`..`C`
Boolean = `List<A>`.any { @A -> `Boolean` }
Boolean = `List<A>`.all { @A -> `Boolean` }
Boolean = `List<A>`.none { @A -> `Boolean` }
Boolean = `Set<K>`.any { @K -> `!Boolean` }
Boolean = `Set<K>`.containsAll(`List<K>`)
Boolean = `Seq<A>`.any { @A -> `Boolean` }
Boolean = `List<A>`.containsAll(`List<A>`)
Boolean = `List<A>` == `Ref MList<A>`
Boolean = `Val N?` != null && run { ^N `Boolean` }
Boolean = `Val N?` == null || run { ^N `Boolean` }
Boolean = `String`.startsWith(`String`)
Boolean = `String` in `String`
Boolean = `Any` == `Any`
Boolean = `Any` is String
Boolean = `H`.hashCode() == `H`.hashCode()
mut Boolean = `Ref MList<A>`.add(`A`)
mut Boolean = `Ref MList<A>`.remove(`A`)
mut Boolean = `Ref MList<A>`.removeAll { @A -> `!Boolean` }
mut Boolean = `Ref MSet<K>`.add(`K`)
mut Boolean = `Ref MSet<K>`.remove(`K`)

String = "${`S`} ${`S1`}"
String = "${`S`}${`S1`}${`S2`}"
String = `String` + `S`
String = "" + `Char` + `Int`
String = `S`.toString()
String = "${`Ref MList<S>`} ${`S1`}"
String = `List<S>`.joinToString(",")
String = `List<A>`.joinToString("-", "<", ">") %{ @A -> `String` }
String = `One<K>`.joinToString()
String = "${`Set<K>`.size}${`One<K1>`}"
String = `Range`.joinToString("") %{ @Tiny -> `String` }
String = `String`.uppercase()
String = `String`.reversed()
String = `String`.trim()
String = `String`.take(`Tiny`.coerceAtLeast(0))
throws String = `String`.drop(`Tiny`)
throws String = `String`.substring(`Tiny`)
String = `String`.replace(`Char`, `Char`)
String = `String`.substringAfter(`String`)
String = `String`.padStart(`Tiny`.coerceAtLeast(0), `Char`)
String = `String`.filter { @Char -> `Boolean` }
String = `String`.ifEmpty { `String` }
String = `String?`.orEmpty()
String = buildString { `Block`; append(`S`); append(`S1`) }
String = if (`Val Any` is String) { ^String `String` } else { `String` }

new List<A> = listOf<~A~>()
new List<A> = listOf<~A~>(`A`)
new List<A> = listOf<~A~>(`A`, `A`)
new List<A> = listOf(`A`, `A`, `A`)
List<A> = List(`Tiny`.coerceAtLeast(0)) { @Tiny -> `A` }
List<A> = buildList<~A~> { add(`A`); if (`Boolean`) add(`A`); addAll(`List<A>`) }
List<E> = `List<E>` + `E`
List<E> = `List<E>` + `List<E>`
List<E> = `List<E>` - `E`
List<K> = `List<K>` - `List<K>`.toSet()
3 List<A> = `List<B>`.map { @B -> `A` }
List<A> = `List<B>`.mapIndexed { @Tiny, @B -> `A` }
List<A> = `List<B>`.mapNotNull { @B -> `A?` }
List<N> = `List<N?>`.filterNotNull()
times List<A> = `List<B>`.flatMap { @B -> `List<A>` }
times List<A> = `List<List<A>>`.flatten()
List<A> = `List<A>`.filter { @A -> `Boolean` }
List<A> = `List<A>`.filterNot { @A -> `Boolean` }
List<A> = `List<A>`.filterIndexed { @Tiny, @A -> `Boolean` }
List<A> = `List<A>`.takeWhile { @A -> `Boolean` }
List<A> = `List<A>`.dropWhile { @A -> `Boolean` }
throws List<A> = `List<A>`.take(`Tiny`)
throws List<A> = `List<A>`.drop(`Tiny`)
List<A> = `List<A>`.takeLast(2)
List<A> = `List<A>`.dropLast(1)
throws List<A> = `List<A>`.subList(`Tiny`, `Tiny`)
List<A> = `List<A>`.reversed()
List<K> = `List<K>`.distinct()
List<A> = `List<A>`.distinctBy { @A -> `K` }
List<A> = `List<A>`.onEach { @A -> `Stmt` }
List<A> = `List<A>`.ifEmpty { `List<A>` }
List<A> = `List<A>`.sortedBy { @A -> `!C` }
List<A> = `List<A>`.sortedWith(compareBy(%{ @A -> `!C` }, %{ @A -> `!C1` }))
List<A> = `List<A>`.sortedByDescending { @A -> `!C` }
List<C> = `List<C>`.sorted()
List<C> = `List<C>`.sortedDescending()
List<Int> = `Set<Int>`.sorted()
List<String> = `Set<String>`.sorted()
List<K> = `One<K>`.toList()
List<A> = `One<K>`.map { @K -> `A` }
List<A> = `OneMap<K, B>`.map { (@K, @B) -> `A` }
List<A> = `OneMap<K, A>`.values.toList()
List<A> = `One<K>`.withIndex().map { (@Tiny, @K) -> `A` }
List<A> = `List<B>`.withIndex().map { (@Tiny, @B) -> `A` }
List<A> = `List<A>`.runningReduce { @A, @A -> `A` }
List<A> = `List<B>`.runningFold(`A`) { @A, @B -> `A` }
List<A> = `List<B>`.zip(`List<D>`) { @B, @D -> `A` }
List<A> = `List<B>`.zipWithNext { @B, @B -> `A` }
List<A> = `Range`.zip(`List<B>`) { @Tiny, @B -> `A` }
List<A> = `Range`.map { @Tiny -> `A` }
List<A> = `Seq<A>`.toList()
List<A> = `Iter<B>`.map { @B -> `A` }
List<A> = `Iter<A>`.toList()
List<A> = `Ref MList<A>`.toList()
List<A> = `Ref MList<A>`.filter { @A -> `Boolean` }
List<A> = `Ref MList<B>`.map { @B -> `A` }
List<E> = `Ref MList<E>` + `E`
List<A> = `Arr<A>`.toList()
List<A> = `Arr<B>`.map { @B -> `A` }
List<A> = `List<A>`.partition { @A -> `Boolean` }.second
List<A> = `List<A>`.groupBy { @A -> `K` }[`K`] ?: `List<A>`
List<Pair<A, B>> = `List<A>`.zip(`List<B>`)
List<Pair<A, A>> = `List<A>`.zipWithNext()
List<List<A>> = `List<A>`.chunked(2)
List<List<A>> = `List<A>`.windowed(2)
List<Char> = `String`.toList()
List<String> = `String`.split(`Char`)
List<String> = `String`.chunked(2)
List<A> = `String`.map { @Char -> `A` }
List<Int> = `IntArr`.toList()
List<Int> = `IntArr`.map { @Int -> `Int` }

new Set<K> = setOf<~K~>(`K`, `K`)
new Set<K> = emptySet<~K~>()
Set<K> = `One<K>`
Set<K> = `List<K>`.toSet()
Set<K> = `Set<K>` + `K`
Set<K> = `Set<K>` + `Set<K>`
Set<K> = `Set<K>` - `K`
Set<K> = `Set<K>` intersect `Set<K>`
Set<K> = `List<K>` union `Set<K>`
Set<K> = `Set<K1>`.map { @K1 -> `!K` }.toSet()
Set<K> = `Map<K, B>`.keys
Set<K> = `Ref MSet<K>`.toSet()
Set<K> = `Set<K>`.filter { @K -> `!Boolean` }.toSet()

new One<K> = setOf(`K`)
One<K> = `One<K>`.filter { @K -> `Boolean` }.toSet()
One<K> = `One<K1>`.map { @K1 -> `K` }.toSet()
One<K> = `OneMap<K, B>`.keys

new Map<K, B> = mapOf<~K~, ~B~>(`K` to `B`, `K` to `B`)
new Map<K, B> = emptyMap<~K~, ~B~>()
Map<K, B> = `OneMap<K, B>`
Map<K, B> = `Map<K, B>` + (`K` to `B`)
Map<K, B> = `Map<K, B>` + `Map<K, B>`
Map<K, B> = `Map<K, B>` - `K`
Map<K, B> = `List<A>`.associate { @A -> `K` to `B` }
Map<K, B> = `List<K>`.associateWith { @K -> `B` }
Map<K, A> = `List<A>`.associateBy { @A -> `K` }
Map<K, List<A>> = `List<A>`.groupBy { @A -> `K` }
Map<K, B> = `Map<K, A>`.mapValues { (@K, @A) -> `!B` }
Map<K, B> = `Map<K, B>`.filter { (@K, @B) -> `!Boolean` }
Map<K, B> = `Map<K, B>`.filterValues { @B -> `!Boolean` }
Map<K, B> = `List<Pair<K, B>>`.toMap()
Map<K, B> = `Ref MMap<K, B>`.toMap()

new OneMap<K, B> = mapOf(`K` to `B`)
OneMap<K, B> = `OneMap<K, A>`.mapValues { (@K, @A) -> `B` }
OneMap<K, B> = `OneMap<K, B>`.filterKeys { @K -> `Boolean` }

new Pair<A, B> = Pair<~A~, ~B~>(`A`, `B`)
new Pair<A, B> = `A` to `B`
Pair<A, B> = `Pair<A, B>`.copy(second = `B`)
Pair<A, B> = `Pair<B, A>`.let { (@B, @A) -> `A` to `B` }
Pair<List<A>, List<A>> = `List<A>`.partition { @A -> `Boolean` }
Pair<List<A>, List<B>> = `List<Pair<A, B>>`.unzip()

new F<A, B> = %{ @A: ~A~ -> `B` }
new P<A> = %{ `A` }

new Seq<A> = sequenceOf<~A~>(`A`, `A`)
Seq<A> = `List<A>`.asSequence()
Seq<A> = `Seq<B>`.map %{ @B -> `A` }
Seq<A> = `Seq<A>`.filter %{ @A -> `Boolean` }
Seq<A> = `Seq<B>`.mapNotNull %{ @B -> `A?` }
Seq<A> = `Seq<A>`.take(2)
Seq<A> = `Seq<A>`.drop(1)
Seq<A> = `Seq<A>`.onEach %{ @A -> `Stmt` }
Seq<A> = `Seq<A>`.takeWhile %{ @A -> `Boolean` }
Seq<E> = `Seq<E>` + `E`
Seq<Int> = generateSequence(1) %{ @Int -> `Int` }.take(3)
Seq<A> = sequence %{ yield(`A`); `Stmt`; yieldAll(`List<A>`) }

new Iter<A> = `List<A>`
Iter<K> = `One<K>`
Iter<A> = `Ref MList<A>`

new Arr<A> = arrayOf<~A~>(`A`, `A`)
new IntArr = intArrayOf(`Int`, `Int`)
IntArr = IntArray(3) { @Tiny -> `Int` }
IntArr = `IntArr`.copyOf()
IntArr = `IntArr` + `Int`

new Range = 1..`Tiny`
Range = `Tiny`..`Tiny`
Range = `Tiny` until `Tiny`
Range = `Tiny` downTo `Tiny`
Range = (`Tiny`..`Tiny` step 2)
Range = `List<A>`.indices
Range = `Ref MList<A>`.indices
Range = (`Tiny`..`Tiny`).reversed()

6 Stmt = val @@A: ~A~ = `A`
5 Stmt = val @@N = `N`
5 Stmt = var @@!A: ~A~ = `A`
2 Stmt = var @@!Tiny: Int = `Tiny`
Stmt = val @@Tiny: Int = `Tiny`
Stmt = val @@Any: Any? = `Any`
Stmt = val @@MList<A> = mutableListOf<~A~>(`A`, `A`)
Stmt = val @@MList<A> = `List<A>`.toMutableList()
Stmt = val @@MMap<K, A> = mutableMapOf<~K~, ~A~>(`K` to `A`)
Stmt = val @@MSet<K> = mutableSetOf<~K~>(`K`)
Stmt = val @@F<A, B> = %{ @A: ~A~ -> `Block`; `B` }
Stmt = val @@P<A>: () -> ~A~ = %{ `A` }
Stmt = val @@Seq<A> = `Seq<A>`
Stmt = val @@Iter<A>: Iterable<~A~> = `Iter<A>`
Stmt = val @@IntArr = `IntArr`
Stmt = val @@Arr<A> = `Arr<A>`
Stmt = val (@@A, @@B) = `Pair<A, B>`
top Stmt = fun @@F<A, B>(@A: ~A~): ~B~ {:B `Block`; return `B` }
top Stmt = fun @@F<A, B>(@A: ~A~): ~B~ {:B if (`Boolean`) return `B`; `Stmt`; return `B` }
top Stmt = fun @@P<A>(): ~A~ {:A `Block`; return `A` }
top Stmt = fun @@F<A, B>(@A: ~A~): ~B~ {:B for (@Tiny in `Range`) { `Block`; if (`Boolean`) return `B` }; return `B` }
effect 12 Stmt = `Var A` = `A`
effect 4 Stmt = `Var Tiny` = `Tiny`
effect Stmt = `Var Int` += `Tiny`
effect Stmt = `Var List<E>` += `E`
effect Stmt = `Var Set<K>` += `K`
effect Stmt = `Var Map<K, A>` += `K` to `A`
mut Stmt = `Ref MList<A>`.add(`A`)
mut Stmt = `Ref MList<E>` += `E`
mut throws Stmt = `Ref MList<A>`.add(`Tiny`, `A`)
mut throws Stmt = `Ref MList<A>`[`Tiny`] = `A`
mut Stmt = `Ref MList<A>`.clear()
mut Stmt = `Ref MList<C>`.sort()
mut Stmt = `Ref MList<A>`.reverse()
mut Stmt = `Ref MList<A>`.retainAll { @A -> `!Boolean` }
mut Stmt = `Ref MMap<K, A>`[`K`] = `A`
mut Stmt = `Ref MSet<K>` += `K`
mut Stmt = `Ref MSet<K>`.removeAll(`Set<K>`)
mut throws Stmt = `Ref IntArr`[`Tiny`] = `Int`
mut throws Stmt = `Ref IntArr`[`Tiny`] += `Tiny`
mut throws Stmt = `Ref Arr<A>`[`Tiny`] = `A`
mut Stmt = if (`Ref MList<A>`.size < 9) `List<A>`.forEach { @A -> `Stmt` }
Stmt = if (`Boolean`) { `Block` }
Stmt = if (`Boolean`) { `Block` } else { `Block` }
Stmt = if (`Val N?` != null) { ^N `Block` } else { `Block` }
Stmt = when (`Val Any`) { is Int -> { ^Int `Block` }; is String -> { ^String `Block` }; is Long -> { `Block` }; else -> { `Block` } }
Stmt = when (`K`) { `K` -> { `Block` }; `K` -> { `Block` }; else -> { `Block` } }
Stmt = for (@A in `List<A>`) { `Block` }
Stmt = for ((@Tiny, @A) in `List<A>`.withIndex()) { `Block` }
Stmt = for ((@Tiny, @K) in `One<K>`.withIndex()) { `Block` }
Stmt = for ((@K, @B) in `OneMap<K, B>`) { `Block` }
2 Stmt = for (@Tiny in `Range`) { `Block` }
Stmt = for (@K in `One<K>`) { `Block` }
Stmt = for (@A in `Seq<A>`) { `Block` }
Stmt = for (@A in `Iter<A>`) { `Block` }
Stmt = for (@Char in `String`) { `Block` }
Stmt = for (@Int in `IntArr`) { `Block` }
Stmt = l#@ for (@Tiny in `Range`) { for (@A in `List<A>`) { `Block`; if (`Boolean`) continue@l#; if (`Boolean`) break@l# } }
Stmt = `List<A>`.forEach { @A -> `Block` }
Stmt = `List<A>`.forEachIndexed { @Tiny, @A -> `Block` }
Stmt = `List<A>`.forEach { @A -> `Block`; if (`Boolean`) return@forEach; `Block` }
Stmt = `OneMap<K, B>`.forEach { (@K, @B) -> `Block` }
Stmt = `Range`.forEach { @Tiny -> `Block` }
Stmt = `Seq<A>`.forEach { @A -> `Block` }
Stmt = repeat(`Tiny`.coerceAtLeast(0)) { @Tiny -> `Block` }
Stmt = var n#: Int = `Tiny`; while (n# > 0 && `Boolean`) { n#--; `Block` }
Stmt = var n#: Int = `Tiny`; do { n#--; `Block` } while (n# > 0)
Stmt = try { `Block` } catch (@Oops: Oops) { `Block` } finally { `Block` }
Stmt = try { `Block` } catch (@IllegalArgumentException: IllegalArgumentException) { `Block` } catch (@RuntimeException: RuntimeException) { `Block` }
Stmt = try { `Block` } finally { `Stmt` }
Stmt = run { `Block` }
Stmt = `A`.let { @A -> `Block` }
Stmt = `N?`?.let { @N -> `Block` }
Stmt = `A`.also { @A -> `Block` }.let { @A -> `Stmt` }
effect Stmt = log("${`S`}")
6 Stmt = `Show`
effect 2 Stmt = `Ref P<A>`()
effect 2 Stmt = `Ref F<A, B>`(`A`)
throws Stmt = if (`Boolean`) throw Oops("#")
throws Stmt = require(`Boolean`) { "#" }
ret Stmt = if (`Boolean`) return `R`
ret Stmt = if (`Boolean`) { `Block`; return `R` }
loop Stmt = if (`Boolean`) continue
loop Stmt = if (`Boolean`) break
"""

/**
 * The declarations of a program, one per block: its text, then the rules it brings, indented. `§` is the number of the declaration, `%1` `%2` are names of members (words that Go or Kotlin
 * use themselves among them). `type D§` makes it a type of the program: `key` if it can be the key of a map, `order` if it can be compared, `hash` if its hash is defined.
 */
internal val DECLARATIONS = $$"""
data class Da§(val %1: ~K~, val %2: ~K1~)
  type Da§ key
  new Da§ = Da§(`K`, `K1`)
  K = `Da§`.%1
  K1 = `Da§`.%2
  Da§ = `Da§`.copy(`K`)
  Da§ = `Da§`.copy(%2 = `K1`)
  X = `Da§`.let { (@K, @K1) -> `X` }
  Stmt = val (@@K, @@K1) = `Da§`

data class Mu§(var %1: ~S~, val %2: ~S1~ = `!S1`)
  type Mu§
  new Mu§ = Mu§(`S`, `S1`)
  new Mu§ = Mu§(`S`)
  Mu§ = Mu§(%2 = `S1`, %1 = `S`)
  S = `Mu§`.%1
  S1 = `Mu§`.%2
  Mu§ = `Mu§`.copy(%2 = `S1`)
  effect Stmt = `Val Mu§`.%1 = `S`
  effect Stmt = `Mu§`.%1 = `S`
  effect Mu§ = `Mu§`.apply { this.%1 = `S` }
  effect X = with(`Mu§`) { this.%1 = `S`; `X` }

data class Pt§(val %1: Int, val %2: Int) : Comparable<Pt§> { operator fun plus(other: Pt§) = Pt§((%1 + other.%1) % 1000, %2); operator fun times(n: Int) = Pt§((%1 * n) % 1000, (%2 * n) % 1000); operator fun get(i: Int) = if (i == 0) %1 else %2; override fun compareTo(other: Pt§) = if (%1 != other.%1) %1.compareTo(other.%1) else %2.compareTo(other.%2) }
  type Pt§ key order hash
  new Pt§ = Pt§(`Int`, `Int`)
  Pt§ = `Pt§` + `Pt§`
  Pt§ = `Pt§` * `Int`
  Int = `Pt§`[`Int`]
  Int = `Pt§`.%2
  effect Stmt = `Var Pt§` += `Pt§`

class Qe§(val %1: Int, var %2: ~S~) { override fun equals(other: Any?) = other is Qe§ && other.%1 == %1; override fun hashCode() = %1; override fun toString() = "Q$%1/$%2" }
  type Qe§ hash
  new Qe§ = Qe§(`Int`, `S`)
  Int = `Qe§`.%1
  S = `Qe§`.%2
  effect Stmt = `Qe§`.%2 = `S`

class Us§(val %1: Int) { var %2 = 0; private val seen = mutableListOf<Int>(); init { %2 = %1 * 2 }; fun next(): Int { %2 += 1; seen.add(%2); return %2 }; val total: Int get() = seen.size + %1; override fun toString() = "U($%1, $%2, $seen)" }
  type Us§
  new Us§ = Us§(`Tiny`)
  effect Int = `Us§`.next()
  effect Int = `Us§`.%2++
  Int = `Us§`.total
  Int = `Val Us§`.total + `Val Us§`.%1

enum class En§ { RED, GREEN, Blue }
  type En§ key order
  new En§ = En§.RED
  new En§ = En§.Blue
  throws En§ = En§.entries[`Tiny`]
  throws En§ = En§.valueOf(`String`)
  Int = `En§`.ordinal
  String = `En§`.name
  X = when (`En§`) { En§.RED -> `X`; En§.GREEN, En§.Blue -> `X` }
  X = when (`En§`) { En§.GREEN -> `X`; else -> `X` }
  Stmt = for (@En§ in En§.entries) { `Block` }

enum class Op§(val code: Int) { ADD(1) { override fun run(x: Int) = x + code }, NEG(-1) { override fun run(x: Int) = -x };; abstract fun run(x: Int): Int; val twice: Int get() = run(run(code)) }
  type Op§ key order
  new Op§ = Op§.ADD
  new Op§ = Op§.NEG
  Int = `Op§`.run(`Tiny`)
  Int = `Op§`.twice
  Int = `Op§`.code

@JvmInline value class Id§(val %1: ~K~) { val shown: String get() = "<$%1>"; override fun toString() = shown }
  type Id§ key
  new Id§ = Id§(`K`)
  K = `Id§`.%1
  String = `Id§`.shown

sealed interface Sh§ { val size: Int; fun area(x: Int): Int = x + size }; data class Sq§(val side: Int) : Sh§ { override val size: Int get() = side }; class Dot§(val %1: ~S~) : Sh§ { override val size = 1; override fun area(x: Int) = x; override fun toString() = "Dot($%1)" }; data object No§ : Sh§ { override val size = 0 }
  type Sh§
  type Sq§ key hash
  new sub Sh§ = Sq§(`Tiny`)
  new sub Sh§ = Dot§(`S`)
  new sub Sh§ = No§
  new Sq§ = Sq§(`Tiny`)
  sub Sh§ = `Sq§`
  Tiny = `Sq§`.side
  Int = `Sh§`.size
  Int = `Sh§`.area(`Int`)
  X = when (val q#: Sh§ = `Sh§`) { is Sq§ -> `X`; is Dot§ -> `X`; No§ -> `X` }
  X = when (`Val Sh§`) { is Sq§ -> { ^Sq§ `X` }; is Dot§, No§ -> `X` }
  X = if (`Val Sh§` is Sq§) { ^Sq§ `X` } else { `X` }
  Boolean = `Sh§` is Dot§
  Sq§? = `Sh§` as? Sq§
  throws Sq§ = `Sh§` as Sq§
  sub List<Sh§> = `List<Sq§>`
  List<Sq§> = `List<Sh§>`.filterIsInstance<Sq§>()

sealed class Rs§<out T>; data class Ok§<T>(val v: T) : Rs§<T>(); data class Err§(val m: String) : Rs§<Nothing>()
  type Rs§<X>
  new sub Rs§<X> = Ok§(`X`)
  new sub Rs§<X> = Err§(`String`)
  Y = when (val r#: ~Rs§<X>~ = `Rs§<X>`) { is Ok§ -> r#.v.let { @X -> `Y` }; is Err§ -> r#.m.let { @String -> `Y` } }
  Boolean = `Rs§<X>` is Ok§
  Rs§<X> = when (val r#: ~Rs§<Y>~ = `Rs§<Y>`) { is Ok§ -> Ok§(r#.v.let { @Y -> `X` }); is Err§ -> r# }

data class Bx§<T>(val v: T) { fun <R> map(f: (T) -> R): Bx§<R> = Bx§(f(v)); fun get(): T = v; fun or(other: T?): T = other ?: v }
  type Bx§<X>
  new Bx§<X> = Bx§<~X~>(`X`)
  X = `Bx§<X>`.v
  X = `Bx§<X>`.get()
  X = `Bx§<X>`.or(`X`)
  Bx§<X> = `Bx§<Y>`.map %{ @Y -> `X` }
  Boolean = `Bx§<X>` == `Bx§<X>`

class Gn§<T>(var %1: T, val init: T) { val old = mutableListOf<T>(); fun set(given: T): T { old.add(%1); %1 = given; return given }; fun swap(f: (T) -> T) = apply { set(f(%1)) }; override fun toString() = "G($%1 $old)" }
  type Gn§<S>
  new Gn§<X> = Gn§<~X~>(`X`, `X`)
  X = `Gn§<X>`.%1
  effect X = `Gn§<X>`.set(`X`)
  effect Gn§<X> = `Gn§<X>`.swap %{ @X -> `X` }
  X = `Gn§<X>`.old.lastOrNull() ?: `X`

open class Wo§(val %1: Int) { init { log("W$%1") }; open val tag: String = "w"; open fun f(x: Int): Int = x + %1; fun g(x: Int) = f(x) + 1; override fun toString() = "$tag:$%1" }; class Vo§(val more: Int) : Wo§(more + 1) { init { log("V$tag") }; override val tag: String get() = "v$more"; override fun f(x: Int): Int = super.f(x) - more }
  type Wo§
  effect sub Wo§ = Vo§(`Tiny`)
  effect new Wo§ = Wo§(`Tiny`)
  effect new sub Wo§ = Vo§(`Tiny`)
  Int = `Wo§`.f(`Int`)
  Int = `Wo§`.g(`Int`)
  String = `Wo§`.tag
  X = `Wo§`.let { @Wo§ -> `X` }

interface Lr§ { fun read(): ~S~; fun twice() = listOf(read(), read()) }; class Lx§(val %1: ~S~) : Lr§ { var n = 0; override fun read(): ~S~ { n++; log("r$n"); return %1 }; override fun toString() = "Lx$n" }; class Ly§(val l: Lr§) : Lr§ by l { override fun toString() = "Ly" }
  type Lr§
  new sub Lr§ = Lx§(`S`)
  new sub Lr§ = Ly§(Lx§(`S`))
  effect sub Lr§ = object : Lr§ { override fun read(): ~S~ {:S `Stmt`; return `S` }; override fun toString() = "object" }
  effect throws S = `Lr§`.read()
  effect throws List<S> = `Lr§`.twice()

object Ob§ { var %1: Int = 1; var kept: ~S~ = `!S`; fun next(): Int { %1 = (%1 + 3) % 100; return %1 }; fun keep(x: ~S~): ~S~ { val old = kept; kept = x; return old } }
  effect Int = Ob§.next()
  effect S = Ob§.keep(`S`)
  S = Ob§.kept
  effect Stmt = Ob§.kept = `S`

fun interface Cb§ { fun call(x: ~A~): ~B~ }; fun use§(c: Cb§, x: ~A~): ~B~ { log("use"); return c.call(x) }
  effect throws B = use§(Cb§ %{ @A -> `B` }, `A`)
  effect throws B = use§(%{ @A -> `B` }, `A`)

inline fun <T, U> T.pipe§(f: (T) -> U): U { log("pipe"); return f(this) }
  effect X = `Y`.pipe§ { @Y -> `X` }

inline fun twice§(@start=A: ~A~, f: (~A~) -> ~A~): ~A~ {:A `Block`; return f(f(start)) }
  effect throws A = twice§(`A`) { @A -> `A` }

inline fun each§(xs: Iterable<~A~>, stop: (~A~) -> Boolean): Int {:Int var n = 0; for (x in xs) { if (stop(x)) return n; n++ }; return -1 }
  effect Int = each§(`Iter<A>`) { @A -> `Boolean` }

fun <T : Comparable<T>> top§(xs: List<T>): T? { var best: T? = null; for (x in xs) if (best == null || x > best) best = x; return best }
  C? = top§(`List<C>`)

fun <T> late§(a: T, b: () -> T, c: T? = null): T = if (c == null) b() else if (c == a) a else c
  effect throws X = late§(`X`, %{ `X` })
  effect throws X = late§<~X~>(`X`, %{ `X` }, `X?`)

inline fun <reified T> only§(xs: List<Any?>): List<T> = xs.filterIsInstance<T>()
  List<X> = only§<~X~>(listOf<Any?>(`Int`, `String`, `Long`, `Boolean`))

fun args§(@A: ~A~, @B: ~B~ = `!B`, vararg ns: Int): String {:String `Block`; return "${ns.sum()} ${ns.size}" }
  effect throws String = args§(`A`, `B`, `Int`, *`IntArr`)
  effect throws String = args§(`A`)

tailrec fun gcd§(a: Int, b: Int): Int = if (b == 0) a else gcd§(b, a % b)
  Int = gcd§(`Int`, `Int`)

fun down§(n: Int): List<~E~> = if (n <= 0) emptyList() else down§(n - 1) + `!E`
  List<E> = down§(`Tiny`)

fun <T> List<T>.second§(): T = this[1]; val <T> List<T>.half§: List<T> get() = take(size / 2)
  throws X = `List<X>`.second§()
  List<X> = `List<X>`.half§

class It§(val n: Int) : Iterable<Int> { override fun iterator() = object : Iterator<Int> { var at = 0; override fun hasNext() = at < n; override fun next() = at++ } }
  Iter<Int> = It§(`Tiny`)

var @@!A: ~A~ = `!A`

var @@!Int: Int = `!Int`

"""
