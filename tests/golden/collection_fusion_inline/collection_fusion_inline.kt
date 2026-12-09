// P-143 (I1-I5): the program's own inline functions in collection chains. A call of an inline function / getter in a lambda is judged as its inlined body
// (I1, I2, three levels deep at most); a chain inside an inline function is fused where it is called, over the caller's lambdas too (I3, I4); an
// inline function used as a stage is no stage (I5). Bodies with an effect, a possible throw, a non-inline call or a write keep one loop per stage.

data class Order(val id: Int, val customer: String, val total: Int, val paid: Boolean, val note: String?) {
    inline fun isLarge(): Boolean = total > 500
    val cents: Int inline get() = total * 100
}

inline fun isVip(o: Order): Boolean = o.total > 900
inline fun label(o: Order): String = o.customer.uppercase()
inline fun price(o: Order): Int = o.total * 2
inline fun Order.vip(): Boolean = total > 900
inline fun <T : Comparable<T>> atLeast(x: T, min: T): Boolean = x >= min
inline fun over(o: Order, limit: Int = 100): Boolean = o.total > limit
inline fun weighted(o: Order): Int {
    val base = o.total
    val bonus = if (o.paid) 10 else 0
    return base + bonus
}
val Order.big: Boolean inline get() = total > 500

// levels
inline fun lvl1(o: Order): Boolean = lvl2(o)
inline fun lvl2(o: Order): Boolean = lvl3(o)
inline fun lvl3(o: Order): Boolean = o.total > 100
inline fun deep1(o: Order): Boolean = deep2(o)
inline fun deep2(o: Order): Boolean = deep3(o)
inline fun deep3(o: Order): Boolean = deep4(o)
inline fun deep4(o: Order): Boolean = o.total > 100
inline fun two1(o: Order): Boolean = two2(o)
inline fun two2(o: Order): Boolean = o.paid

fun inFilter(orders: List<Order>): List<String> = orders.filter { isVip(it) }.map { it.customer }
fun inMap(orders: List<Order>): List<String> = orders.filter { it.paid }.map { label(it) }
fun inBoth(orders: List<Order>): List<String> = orders.filter { isVip(it) }.map { label(it) }
fun inSumOf(orders: List<Order>): Int = orders.filter { it.paid }.sumOf { price(it) }
fun inAny(orders: List<Order>): Boolean = orders.map { it }.any { isVip(it) }
fun inCount(orders: List<Order>): Int = orders.filter { it.paid }.count { isVip(it) }
fun inFirst(orders: List<Order>): Order = orders.filter { it.paid }.first { over(it) }
fun twoLevels(orders: List<Order>): List<Int> = orders.filter { two1(it) }.map { it.id }
fun threeLevels(orders: List<Order>): List<Int> = orders.filter { lvl1(it) }.map { it.id }
fun fourLevels(orders: List<Order>): List<Int> = orders.filter { deep1(it) }.map { it.id }
fun extension(orders: List<Order>): List<Int> = orders.filter { it.vip() }.map { it.id }
fun member(orders: List<Order>): List<Int> = orders.filter { it.isLarge() }.map { it.id }
fun generic(orders: List<Order>): List<Int> = orders.map { it.total }.filter { atLeast(it, 500) }
fun genericString(orders: List<Order>): List<String> = orders.map { it.customer }.filter { atLeast(it, "b") }
fun defaultArg(orders: List<Order>): List<Int> = orders.filter { over(it) }.map { it.id }
fun namedArg(orders: List<Order>): List<Int> = orders.filter { over(limit = 600, o = it) }.map { it.id }
fun extGetter(orders: List<Order>): List<Int> = orders.filter { it.big }.map { it.id }
fun memberGetter(orders: List<Order>): List<Int> = orders.filter { it.paid }.map { it.cents }
fun localVals(orders: List<Order>): List<Int> = orders.filter { it.paid }.map { weighted(it) }

// I4: a chain with fixed lambdas inside an inline function, called from two functions
inline fun paidNames(orders: List<Order>): List<String> = orders.filter { it.paid }.map { it.customer }
fun usePaid(orders: List<Order>): List<String> = paidNames(orders)
fun usePaidTwice(orders: List<Order>, more: List<Order>): List<String> = paidNames(orders) + paidNames(more)

// I3: a chain over the caller's lambdas
inline fun <T, R> List<T>.selectThen(p: (T) -> Boolean, f: (T) -> R): List<R> = filter { p(it) }.map { f(it) }
fun selected(orders: List<Order>): List<String> = orders.selectThen({ it.paid }, { it.customer })
fun selectedIds(orders: List<Order>): List<Int> = orders.selectThen({ isVip(it) }) { o -> o.id }
fun selectedLogged(orders: List<Order>): List<String> = orders.selectThen({ println("check ${it.id}"); it.paid }, { println("name ${it.id}"); it.customer })

// I5: an inline function as a stage stays two loops
inline fun <T> List<T>.keep(p: (T) -> Boolean): List<T> {
    val r = mutableListOf<T>()
    for (x in this) if (p(x)) r.add(x)
    return r
}
fun keptNames(orders: List<Order>): List<String> = orders.keep { it.paid }.map { it.customer }

// negatives
inline fun loud(o: Order): Boolean { println("loud ${o.id}"); return o.paid }
inline fun noteLength(o: Order): Int = o.note!!.length
inline fun perPart(o: Order, parts: Int): Int = o.total / parts
fun check(o: Order): Boolean = o.total > 100
inline fun viaCheck(o: Order): Boolean = check(o)
var seen = 0
inline fun counted(o: Order): Boolean { seen++; return o.paid }
fun again(o: Order, n: Int): Boolean = if (n == 0) o.paid else rec(o, n - 1)
inline fun rec(o: Order, n: Int): Boolean = again(o, n)

fun printing(orders: List<Order>): List<String> = orders.filter { loud(it) }.map { println("map ${it.id}"); it.customer }
fun throwing(orders: List<Order>): List<Int> = orders.filter { it.paid }.map { noteLength(it) }
fun dividing(orders: List<Order>, parts: Int): List<Int> = orders.filter { it.paid }.map { perPart(it, parts) }
fun nonInline(orders: List<Order>): List<Int> = orders.filter { viaCheck(it) }.map { it.id }
fun writing(orders: List<Order>): List<Int> = orders.filter { counted(it) }.map { seen }
fun recursive(orders: List<Order>): List<Int> = orders.filter { rec(it, 2) }.map { it.id }

fun main() {
    val o = listOf(Order(1, "ann", 120, true, "a"), Order(2, "bob", 1500, false, null), Order(3, "cy", 700, true, "ccc"), Order(4, "dan", 950, true, "dd"))
    println(inFilter(o)); println(inMap(o)); println(inBoth(o)); println(inSumOf(o)); println(inAny(o)); println(inCount(o)); println(inFirst(o).id)
    println(twoLevels(o)); println(threeLevels(o)); println(fourLevels(o)); println(extension(o)); println(member(o)); println(generic(o)); println(genericString(o))
    println(defaultArg(o)); println(namedArg(o)); println(extGetter(o)); println(memberGetter(o)); println(localVals(o))
    println(usePaid(o)); println(usePaidTwice(o, o.take(1))); println(selected(o)); println(selectedIds(o)); println(selectedLogged(o)); println(keptNames(o))
    println(printing(o)); println(throwing(o)); println(dividing(o, 2)); println(nonInline(o)); println(writing(o)); println(recursive(o))
    try { println(dividing(o, 0)) } catch (e: ArithmeticException) { println("divide: ${e.message}") }
    try { println(o.filter { it.id > 1 }.map { noteLength(it) }) } catch (e: NullPointerException) { println("npe") }
}
