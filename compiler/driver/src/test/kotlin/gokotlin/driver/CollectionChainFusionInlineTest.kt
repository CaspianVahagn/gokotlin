package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * P-143 (I1-I5): calling the program's own `inline` function in a collection chain gives one fused loop. One program is compiled to Go in-process and run; each test
 * looks at the Go of one function (exactly one `for` per fused segment, at most one list made, no call of the inline function left) and at the value it printed,
 * which is Kotlin's (the expected values were checked against the same program compiled without the fusion pass). The negative cases keep one loop per stage and
 * Kotlin's order of the effects.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CollectionChainFusionInlineTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize() // test working dir is compiler/driver

    private val source = """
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

        inline fun two1(o: Order): Boolean = two2(o)
        inline fun two2(o: Order): Boolean = o.paid
        inline fun lvl1(o: Order): Boolean = lvl2(o)
        inline fun lvl2(o: Order): Boolean = lvl3(o)
        inline fun lvl3(o: Order): Boolean = o.total > 100
        inline fun deep1(o: Order): Boolean = deep2(o)
        inline fun deep2(o: Order): Boolean = deep3(o)
        inline fun deep3(o: Order): Boolean = deep4(o)
        inline fun deep4(o: Order): Boolean = o.total > 100

        fun inFilter(orders: List<Order>): List<String> = orders.filter { isVip(it) }.map { it.customer }
        fun inMap(orders: List<Order>): List<String> = orders.filter { it.paid }.map { label(it) }
        fun inBoth(orders: List<Order>): List<String> = orders.filter { isVip(it) }.map { label(it) }
        fun inSumOf(orders: List<Order>): Int = orders.filter { it.paid }.sumOf { price(it) }
        fun inAny(orders: List<Order>): Boolean = orders.map { it.total }.any { atLeast(it, 1000) }
        fun inCount(orders: List<Order>): Int = orders.filter { it.paid }.count { isVip(it) }
        fun inFirst(orders: List<Order>): Int = orders.filter { it.paid }.map { it.total }.first { atLeast(it, 500) }
        fun twoLevels(orders: List<Order>): List<Int> = orders.filter { two1(it) }.map { it.id }
        fun threeLevels(orders: List<Order>): List<Int> = orders.filter { lvl1(it) }.map { it.id }
        fun fourLevels(orders: List<Order>): List<Int> = orders.filter { deep1(it) }.map { it.id }
        fun extension(orders: List<Order>): List<Int> = orders.filter { it.vip() }.map { it.id }
        fun member(orders: List<Order>): List<Int> = orders.filter { it.isLarge() }.map { it.id }
        fun generic(orders: List<Order>): List<String> = orders.map { it.customer }.filter { atLeast(it, "b") }
        fun defaultArg(orders: List<Order>): List<Int> = orders.filter { over(it) }.map { it.id }
        fun namedArg(orders: List<Order>): List<Int> = orders.filter { over(limit = 600, o = it) }.map { it.id }
        fun extGetter(orders: List<Order>): List<Int> = orders.filter { it.big }.map { it.id }
        fun memberGetter(orders: List<Order>): List<Int> = orders.filter { it.paid }.map { it.cents }
        fun localVals(orders: List<Order>): List<Int> = orders.filter { it.paid }.map { weighted(it) }

        inline fun paidNames(orders: List<Order>): List<String> = orders.filter { it.paid }.map { it.customer }
        fun usePaid(orders: List<Order>): List<String> = paidNames(orders)
        fun usePaidToo(orders: List<Order>): Int = paidNames(orders).size

        inline fun <T, R> List<T>.selectThen(p: (T) -> Boolean, f: (T) -> R): List<R> = filter { p(it) }.map { f(it) }
        fun selected(orders: List<Order>): List<String> = orders.selectThen({ it.paid }, { it.customer })
        fun selectedIds(orders: List<Order>): List<Int> = orders.selectThen({ isVip(it) }) { o -> o.id }
        fun selectedLogged(orders: List<Order>): List<String> = orders.selectThen({ println("check ${'$'}{it.id}"); it.paid }, { it.customer })

        inline fun <T> List<T>.keep(p: (T) -> Boolean): List<T> {
            val r = mutableListOf<T>()
            for (x in this) if (p(x)) r.add(x)
            return r
        }
        fun keptNames(orders: List<Order>): List<String> = orders.keep { it.paid }.map { it.customer }

        inline fun loud(o: Order): Boolean { println("loud ${'$'}{o.id}"); return o.paid }
        inline fun noteLength(o: Order): Int = o.note!!.length
        inline fun perPart(o: Order, parts: Int): Int = o.total / parts
        fun check(o: Order): Boolean = o.total > 100
        inline fun viaCheck(o: Order): Boolean = check(o)
        var seen = 0
        inline fun counted(o: Order): Boolean { seen++; return o.paid }
        fun again(o: Order, n: Int): Boolean = if (n == 0) o.paid else rec(o, n - 1)
        inline fun rec(o: Order, n: Int): Boolean = again(o, n)

        fun printing(orders: List<Order>): List<String> = orders.filter { loud(it) }.map { println("map ${'$'}{it.id}"); it.customer }
        fun throwing(orders: List<Order>): List<Int> = orders.filter { it.id > 1 }.map { noteLength(it) }
        fun dividing(orders: List<Order>, parts: Int): List<Int> = orders.filter { it.paid }.map { perPart(it, parts) }
        fun nonInline(orders: List<Order>): List<Int> = orders.filter { viaCheck(it) }.map { it.id }
        fun writing(orders: List<Order>): List<Int> = orders.filter { counted(it) }.map { seen }
        fun recursive(orders: List<Order>): List<Int> = orders.filter { rec(it, 2) }.map { it.id }

        fun main() {
            val o = listOf(Order(1, "ann", 120, true, "a"), Order(2, "bob", 1500, false, null), Order(3, "cy", 700, true, "ccc"), Order(4, "dan", 950, true, "dd"))
            println("inFilter=" + inFilter(o)); println("inMap=" + inMap(o)); println("inBoth=" + inBoth(o)); println("inSumOf=" + inSumOf(o))
            println("inAny=" + inAny(o)); println("inCount=" + inCount(o)); println("inFirst=" + inFirst(o))
            println("twoLevels=" + twoLevels(o)); println("threeLevels=" + threeLevels(o)); println("fourLevels=" + fourLevels(o))
            println("extension=" + extension(o)); println("member=" + member(o)); println("generic=" + generic(o))
            println("defaultArg=" + defaultArg(o)); println("namedArg=" + namedArg(o)); println("extGetter=" + extGetter(o)); println("memberGetter=" + memberGetter(o))
            println("localVals=" + localVals(o)); println("usePaid=" + usePaid(o)); println("usePaidToo=" + usePaidToo(o.take(2)))
            println("selected=" + selected(o)); println("selectedIds=" + selectedIds(o)); println("selectedLogged=" + selectedLogged(o)); println("keptNames=" + keptNames(o))
            println("printing=" + printing(o)); println("dividing=" + dividing(o, 2)); println("nonInline=" + nonInline(o)); println("writing=" + writing(o))
            println("recursive=" + recursive(o))
            try { println(throwing(o)) } catch (e: NullPointerException) { println("throwing=npe") }
            try { println(dividing(o, 0)) } catch (e: ArithmeticException) { println("dividing0=" + e.message) }
        }
    """.trimIndent() + "\n"

    private lateinit var go: String
    private lateinit var stdout: List<String>

    @BeforeAll
    fun compileAndRun(@TempDir dir: Path) {
        val src = dir.resolve("src").also { Files.createDirectories(it) }.resolve("t.kt")
        Files.writeString(src, source)
        val out = dir.resolve("out")
        val r = Driver.compile(listOf(src), out, dir)
        assertTrue(r.ok, r.diagnostics.toString())
        go = Files.readAllLines(out.resolve("t.go")).filterNot { it.startsWith("//line") }.joinToString("\n")
        Files.writeString(out.resolve("go.mod"), "module t\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        val pb = ProcessBuilder("go", "run", ".").directory(out.toFile()).redirectErrorStream(true)
        pb.environment()["GOWORK"] = "off"; pb.environment()["GOFLAGS"] = "-mod=mod"
        val p = pb.start()
        val text = p.inputStream.readBytes().toString(Charsets.UTF_8)
        assertTrue(p.waitFor(120, TimeUnit.SECONDS), "go run timed out")
        assertEquals(0, p.exitValue(), text)
        stdout = text.lines()
    }

    private fun body(fn: String): String = go.substringAfter("\nfunc $fn(").substringBefore("\n}\n").also { assertTrue(it.length < go.length, "no func $fn") }

    private fun loops(fn: String): Int = Regex("\\bfor\\b").findAll(body(fn)).count()

    private fun printed(name: String): String = stdout.single { it.startsWith("$name=") }.substringAfter("=")

    /** [fn] is one loop that makes at most one list ([lists]) and calls none of [inlined] (case-insensitive: `isVip`, `Order_getBig`), and Kotlin's value was printed. */
    private fun fused(fn: String, value: String, vararg inlined: String, lists: Int = 1) {
        val b = body(fn)
        assertEquals(1, loops(fn), b)
        assertTrue(Regex(":= make\\(|:= \\[][^\\s{]*\\{}").findAll(b).count() <= lists, "an intermediate list:\n$b")
        for (f in inlined) assertFalse(b.lowercase().contains(f.lowercase() + "("), "$f is still called:\n$b")
        assertEquals(value, printed(fn.replaceFirstChar { it.lowercase() }))
    }

    private fun twoLoops(fn: String) = assertEquals(2, loops(fn), body(fn))

    @Test fun `inline function in filter`() = fused("InFilter", "[bob, dan]", "isVip")
    @Test fun `inline function in map`() = fused("InMap", "[ANN, CY, DAN]", "label")
    @Test fun `inline function in both stages`() = fused("InBoth", "[BOB, DAN]", "isVip", "label")
    @Test fun `inline function in sumOf`() = fused("InSumOf", "3540", "price", lists = 0)
    @Test fun `inline function in any`() = fused("InAny", "true", "atLeast", lists = 0)
    @Test fun `inline function in count`() = fused("InCount", "1", "isVip", lists = 0)
    @Test fun `inline function in first`() = fused("InFirst", "700", "atLeast", lists = 0)
    @Test fun `inline function calling an inline function`() = fused("TwoLevels", "[1, 3, 4]", "two1", "two2")
    @Test fun `three levels of inline functions, the depth limit`() = fused("ThreeLevels", "[1, 2, 3, 4]", "lvl1", "lvl2", "lvl3")

    @Test
    fun `four levels of inline functions stay two loops`() {
        twoLoops("FourLevels")
        assertEquals("[1, 2, 3, 4]", printed("fourLevels"))
    }

    @Test fun `inline extension function`() = fused("Extension", "[2, 4]", "vip")
    @Test fun `inline member function of the element class`() = fused("Member", "[2, 3, 4]", "isLarge")
    @Test fun `inline generic function`() = fused("Generic", "[bob, cy, dan]", "atLeast")
    @Test fun `inline function with a default argument`() = fused("DefaultArg", "[1, 2, 3, 4]", "over")
    @Test fun `inline function with named arguments`() = fused("NamedArg", "[2, 3, 4]", "over")
    @Test fun `inline extension getter`() = fused("ExtGetter", "[2, 3, 4]", "getBig")
    @Test fun `inline member getter`() = fused("MemberGetter", "[12000, 70000, 95000]", "getCents")
    @Test fun `inline function with local vals before its value`() = fused("LocalVals", "[130, 710, 960]", "weighted")

    @Test
    fun `a chain inside an inline function with fixed lambdas is fused where it is called, with the loop variable it`() {
        fused("UsePaid", "[ann, cy, dan]", "paidNames")
        fused("UsePaidToo", "1", "paidNames")
        for (fn in listOf("UsePaid", "UsePaidToo")) assertTrue(Regex("for _, it := range").containsMatchIn(body(fn)), body(fn))
    }

    @Test
    fun `a chain inside an inline function over the caller's pure lambdas is fused per call site`() {
        fused("Selected", "[ann, cy, dan]", "selectThen")
        fused("SelectedIds", "[2, 4]", "selectThen", "isVip")
        assertTrue(Regex("for _, it := range").containsMatchIn(body("Selected")), body("Selected"))
    }

    @Test
    fun `an argument lambda with an effect keeps two loops`() {
        twoLoops("SelectedLogged")
        val at = stdout.indexOf("check 1")
        assertEquals(listOf("check 1", "check 2", "check 3", "check 4", "selectedLogged=[ann, cy, dan]"), stdout.subList(at, at + 5))
    }

    @Test
    fun `an inline function as a stage is no stage (I5)`() {
        twoLoops("KeptNames")
        assertEquals("[ann, cy, dan]", printed("keptNames"))
    }

    @Test
    fun `an inline function that prints keeps Kotlin's order`() {
        twoLoops("Printing")
        val at = stdout.indexOf("loud 1")
        assertEquals(listOf("loud 1", "loud 2", "loud 3", "loud 4", "map 1", "map 3", "map 4", "printing=[ann, cy, dan]"), stdout.subList(at, at + 8))
    }

    @Test
    fun `an inline function that may throw is not fused`() {
        twoLoops("Throwing")
        twoLoops("Dividing")
        assertEquals("throwing=npe", stdout.single { it.startsWith("throwing=") })
        assertEquals("[60, 350, 475]", printed("dividing"))
        assertEquals("/ by zero", printed("dividing0"))
    }

    @Test
    fun `an inline function that calls a non-inline function is not fused`() {
        twoLoops("NonInline")
        assertEquals("[1, 2, 3, 4]", printed("nonInline"))
    }

    @Test
    fun `an inline function that writes an outer var is not fused`() {
        twoLoops("Writing")
        assertEquals("[4, 4, 4]", printed("writing")) // every filter runs before the first map
    }

    @Test
    fun `an inline function recursive through a non-inline function is not fused`() {
        twoLoops("Recursive")
        assertEquals("[1, 3, 4]", printed("recursive"))
    }
}
