package gokotlin.driver

import gokotlin.backend.LibraryDemand
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.TreeSet

/**
 * P-198c with P-198d (ADR-0045 B'): the two halves agree. The program's demand, computed against the header of the sources' compile, is served by the library compiled
 * alone ([Driver.compileLibrary]); the program compiled against the header that library mode writes asks for the same demand, finds every name (the helpers', and the
 * facts `gofilled` and `array` from library mode's own analyses), and its Go builds, vets and runs with the library's Go.
 */
class HeaderLibraryRoundTripTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize() // test working dir is compiler/driver

    private fun write(dir: Path, name: String, text: String): Path = dir.resolve(name).also { Files.createDirectories(it.parent); Files.writeString(it, text) }

    private val lib = """
        package lib

        data class Point(val x: Int, val y: Int)

        // a class whose list property library mode guards (rule 7): the header says `gofilled`, the program guards its reads too
        class Doc(val items: List<String>)

        fun makeDoc(): Doc = Doc(listOf("a"))

        // a Go array (ADR-0056) that the program reads through inlined bodies: the header says `array=4`
        @PublishedApi
        internal val TABLE = IntArray(4)

        inline fun lookup(i: Int): Int = TABLE[i] + TABLE.size

        inline fun all(): List<Int> = TABLE.toList()

        @Suppress("NOTHING_TO_INLINE")
        inline fun twice(x: Int): Int = x * 2

        class Scale(val k: Int) {
            @Suppress("NOTHING_TO_INLINE")
            inline fun scaled(x: Int): Int = x * k
        }

        // a generic class that only the program star-projects (P-391, Q912): library mode makes `BoxAny` because the demand asks for it
        class Box<T>(val v: T) {
            fun get(): T = v
        }

        private val defaultGreeting = "hello"

        fun greet(name: String, greeting: String = defaultGreeting): String = greeting + ", " + name

        private val defaultOwner = "nobody"

        class Cart(val owner: String = defaultOwner) {
            private val defaultQty = 1

            fun add(item: String, qty: Int = defaultQty): Int = qty + item.length
        }
    """.trimIndent() + "\n"

    private val app = """
        package app

        import lib.*

        fun show(x: Any): String = if (x is Box<*>) "box " + x.get() else "no box"

        fun main() {
            val m = mapOf(Point(1, 2) to "a")
            println(m[Point(1, 2)])
            val f = ::twice
            val s = Scale(3)
            val g = s::scaled
            println(f(3) + g(2) + lookup(1))
            println(all())
            println(greet("x"))
            val c = Cart()
            println(c.add("a") + c.owner.length)
            var held: List<String>? = makeDoc().items
            println(if (held == null) "none" else "some")
            val boxes: List<Box<*>> = listOf(Box(1), Box("b"))
            println(boxes.map { it.v }.toString() + " " + show(Box(2)) + " " + show(3))
        }
    """.trimIndent() + "\n"

    private val prefix = Driver.LIBRARY_IMPORT_PREFIX

    @Test
    fun `the demand against a header is served by library mode, whose header the program compiles and links against`(@TempDir dir: Path) {
        val libSrc = write(dir, "lib/Lib.kt", lib)
        val appSrc = write(dir, "app/App.kt", app)

        // A, with the library's header: the program's demand is computed against that header
        val a = Driver.compile(listOf(appSrc, libSrc), dir.resolve("a"), dir, linePaths = LinePaths.NONE, packages = { k ->
            if (k == "app") PackageTarget("m", "main", dir.resolve("a")) else PackageTarget("m/" + k, k, dir.resolve("a/$k"))
        }, header = HeaderRequest(listOf(libSrc), dir, dir.resolve("headerA")))
        assertEquals(0, a.exitCode, a.diagnostics.joinToString("\n"))
        fun programAgainst(header: Path, out: Path): CompileResult = Driver.compile(listOf(appSrc), out, dir, linePaths = LinePaths.NONE, packages = { k ->
            if (k == "app") PackageTarget("$prefix/app", "main", out.resolve("app")) else PackageTarget("$prefix/$k", k, out.resolve(k))
        }, libraryHeaders = mapOf(header to "lib"))
        val first = programAgainst(dir.resolve("headerA/lib/Lib.kt"), dir.resolve("h"))
        assertEquals(0, first.exitCode, first.diagnostics.joinToString("\n"))
        val demand = first.demands.getValue("lib")
        assertEquals(
            LibraryDemand(
                keyStructs = TreeSet(listOf("lib.Point")),
                erasedInterfaces = TreeSet(listOf("lib.Box")),
                inlineReferences = TreeSet(listOf("lib.Scale_Scaled", "lib.Twice")),
                defaultHelpers = TreeSet(listOf("lib.Cart_Add.qty", "lib.Greet.greeting", "lib.NewCart.owner")),
            ),
            demand,
        )

        // (a) library mode serves every key of the demand
        val out = dir.resolve("b")
        val library = Driver.compileLibrary(listOf(libSrc), out, dir, demand, headerDir = dir.resolve("headerB"), linePaths = LinePaths.NONE)
        assertEquals(0, library.exitCode, library.diagnostics.joinToString("\n"))

        // (b) its header names what the demand uses, and carries library mode's facts
        val headerB = Files.readString(dir.resolve("headerB/lib/Lib.kt"))
        for (role in listOf("\"type=Point\", \"key=PointKey\"", "\"func=Twice\"", "\"method=Scaled\"", "\"default.greeting=GreetDefaultGreeting\"", "\"default.owner=NewCartDefaultOwner\"", "\"default.qty=Cart_addDefaultQty\"", "\"gofilled=Doc\"", "\"array=4\"", "\"type=Box\", \"erased=BoxAny\"")) {
            assertTrue(role in headerB, "$role missing:\n$headerB")
        }

        // the program against library mode's header: the same demand (a fixed point), every name found, the facts applied
        val second = programAgainst(dir.resolve("headerB/lib/Lib.kt"), out)
        assertEquals(0, second.exitCode, second.diagnostics.joinToString("\n"))
        assertEquals(demand, second.demands.getValue("lib"))
        val appGo = Files.readString(out.resolve("app/App.go"))
        assertTrue("held := rt.OrEmpty(lib.MakeDoc().Items)" in appGo, appGo) // gofilled: guarded as the library guards its own reads (rule 7)
        assertTrue("lib.TABLE[:]" in appGo, appGo) // array=4: the slice over the library's array where a slice is meant
        assertTrue("x.(lib.BoxAny)" in appGo && "[]lib.BoxAny{" in appGo, appGo) // erased=BoxAny: the program's star projection names the library's erased interface

        // the two halves link: one Go module of the library's Go and the program's Go vets and runs
        Files.writeString(out.resolve("go.mod"), "module $prefix\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        fun go(vararg args: String): String {
            val pb = ProcessBuilder("go", *args).directory(out.toFile()).redirectErrorStream(true)
            pb.environment()["GOWORK"] = "off"; pb.environment()["GOFLAGS"] = "-mod=mod"
            val p = pb.start()
            val text = p.inputStream.readBytes().toString(Charsets.UTF_8)
            assertEquals(0, p.waitFor(), "go ${args.joinToString(" ")}:\n$text")
            return text
        }
        go("vet", "./...")
        assertEquals("a\n16\n[0, 0, 0, 0]\nhello, x\n8\nsome\n[1, b] box 2 no box\n", go("run", "./app"))
    }
    /**
     * P-198e (sentinel check from P-198c / P-198d): an `inline fun` of a companion has the header role `func`, and [gokotlin.backend.LibraryMode] makes Go on demand only for
     * top-level inline functions. A companion's functions get their Go function always (under A and in library mode, with an empty demand too), so a demand that names one
     * (the scan counts the call of `Registry.make` although the inliner replaced it) needs nothing more. A reference to a companion function is that Go function, under A and
     * against the header alike (P-661).
     */
    @Test
    fun `an inline function of a companion always has its Go in library mode, and a reference to it is that function as under A`(@TempDir dir: Path) {
        val libSrc = write(dir, "lib/Lib.kt", "package lib\n\nclass Registry {\n    companion object {\n        @Suppress(\"NOTHING_TO_INLINE\")\n        inline fun make(x: Int): Int = x + 100\n    }\n}\n")
        val refSrc = write(dir, "ref/App.kt", "package app\n\nimport lib.Registry.Companion.make\n\nfun main() {\n    val h = ::make\n    println(h(2))\n}\n")
        val callSrc = write(dir, "call/App.kt", "package app\n\nimport lib.Registry\n\nfun main() {\n    println(Registry.make(1))\n}\n")
        fun targets(out: Path): (String) -> PackageTarget = { k -> if (k == "app") PackageTarget("$prefix/app", "main", out.resolve("app")) else PackageTarget("$prefix/$k", k, out.resolve(k)) }
        val a = Driver.compile(listOf(refSrc, libSrc), dir.resolve("a"), dir, linePaths = LinePaths.NONE, packages = targets(dir.resolve("a")))
        assertEquals(0, a.exitCode, a.diagnostics.joinToString("\n"))
        val app = Files.readString(dir.resolve("a/app/App.go"))
        assertTrue("h := lib.RegistryMake" in app, app)

        val out = dir.resolve("b")
        val library = Driver.compileLibrary(listOf(libSrc), out, dir, headerDir = dir.resolve("header"), linePaths = LinePaths.NONE)
        assertEquals(0, library.exitCode, library.diagnostics.joinToString("\n"))
        assertTrue("func RegistryMake(x int) int" in Files.readString(out.resolve("lib/Lib.go")), "an empty demand: the companion's inline function has its Go")
        val header = dir.resolve("header/lib/Lib.kt")
        val ref = Driver.compile(listOf(refSrc), dir.resolve("r"), dir, linePaths = LinePaths.NONE, packages = targets(dir.resolve("r")), libraryHeaders = mapOf(header to "lib"))
        assertEquals(0, ref.exitCode, ref.diagnostics.joinToString("\n"))
        assertEquals(app, Files.readString(dir.resolve("r/app/App.go")), "the same Go against the header")

        val call = Driver.compile(listOf(callSrc), out, dir, linePaths = LinePaths.NONE, packages = targets(out), libraryHeaders = mapOf(header to "lib"))
        assertEquals(0, call.exitCode, call.diagnostics.joinToString("\n"))
        val demand = call.demands["lib"] ?: LibraryDemand()
        // whatever the demand names, library mode serves it without a new function: the same Go as with the empty demand
        val again = Driver.compileLibrary(listOf(libSrc), dir.resolve("b2"), dir, demand, linePaths = LinePaths.NONE)
        assertEquals(0, again.exitCode, again.diagnostics.joinToString("\n"))
        assertEquals(Files.readString(out.resolve("lib/Lib.go")), Files.readString(dir.resolve("b2/lib/Lib.go")))
        Files.writeString(out.resolve("go.mod"), "module $prefix\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        val pb = ProcessBuilder("go", "run", "./app").directory(out.toFile()).redirectErrorStream(true)
        pb.environment()["GOWORK"] = "off"; pb.environment()["GOFLAGS"] = "-mod=mod"
        val p = pb.start()
        val text = p.inputStream.readBytes().toString(Charsets.UTF_8)
        assertEquals(0, p.waitFor(), text)
        assertEquals("101\n", text)
    }
    /** P-784: a program knows whether its own interface is ever used as a type, but a library does not: the library's overrides have one signature, compiled alone, with the program, and read from its header. */
    @Test
    fun `an override of a library's interface has the same Go signature in every compile, one of an interface that the program never uses as a type keeps Kotlin's`(@TempDir dir: Path) {
        val libSrc = write(dir, "lib/Lib.kt", """
            package lib

            // P-784: a library does not know who uses `Hooks` as a type, so its overrides take `func() struct{}`; the program's own interface that is never a type leaves Kotlin's types
            interface Hooks<T> { fun named(fs: Array<() -> T>) }
            class Log : Hooks<Unit> { override fun named(fs: Array<() -> Unit>) { for (f in fs) f() } }
        """.trimIndent() + "\n")
        val appSrc = write(dir, "app/App.kt", """
            package app

            import lib.Hooks
            import lib.Log

            interface Own<T> { fun named(fs: Array<() -> T>) }
            class OwnLog : Own<Unit> { override fun named(fs: Array<() -> Unit>) { for (f in fs) f() } }
            class AppLog : Hooks<Unit> { override fun named(fs: Array<() -> Unit>) { println(fs.size) } }

            fun main() {
                val a = arrayOf({ println("own") })
                OwnLog().named(a)
                Log().named(arrayOf({ println("library") }))
                AppLog().named(arrayOf({ println("app") }))
            }
        """.trimIndent() + "\n")
        fun targets(out: Path): (String) -> PackageTarget = { k -> if (k == "app") PackageTarget("$prefix/app", "main", out.resolve("app")) else PackageTarget("$prefix/$k", k, out.resolve(k)) }
        fun signatures(file: Path) = Files.readAllLines(file).filter { "Named(fs" in it && it.startsWith("func") }
        val marked = listOf("func (l *Log) Named(fs []func() struct{}) {")
        val program = listOf("func (o *OwnLog) Named(fs []func()) {", "func (a *AppLog) Named(fs []func() struct{}) {")
        for (prod in listOf(false, true)) {
            val out = dir.resolve("together-$prod")
            val a = Driver.compile(listOf(appSrc, libSrc), out, dir, linePaths = LinePaths.NONE, packages = targets(out), libraryFiles = mapOf(libSrc to "lib"), closedWorld = prod)
            assertEquals(0, a.exitCode, a.diagnostics.joinToString("\n"))
            assertEquals(marked, signatures(out.resolve("lib/Lib.go")))
            assertEquals(program, signatures(out.resolve("app/App.go")))
        }
        val out = dir.resolve("b")
        val library = Driver.compileLibrary(listOf(libSrc), out, dir, headerDir = dir.resolve("header"), linePaths = LinePaths.NONE)
        assertEquals(0, library.exitCode, library.diagnostics.joinToString("\n"))
        assertEquals(marked, signatures(out.resolve("lib/Lib.go")))
        val b = Driver.compile(listOf(appSrc), out, dir, linePaths = LinePaths.NONE, packages = targets(out), libraryHeaders = mapOf(dir.resolve("header/lib/Lib.kt") to "lib"))
        assertEquals(0, b.exitCode, b.diagnostics.joinToString("\n"))
        assertEquals(program, signatures(out.resolve("app/App.go")))
        Files.writeString(out.resolve("go.mod"), "module $prefix\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        val pb = ProcessBuilder("go", "run", "./app").directory(out.toFile()).redirectErrorStream(true)
        pb.environment()["GOWORK"] = "off"; pb.environment()["GOFLAGS"] = "-mod=mod"
        val p = pb.start()
        val text = p.inputStream.readBytes().toString(Charsets.UTF_8)
        assertEquals(0, p.waitFor(), text)
        assertEquals("own\nlibrary\n1\n", text)
    }

    /** P-811, P-828, P-837: `==` of entries, a `Comparable<T>` property and a comparison of two unrelated types, in a library that is read from its header. */
    @Test
    fun `entries, Comparable properties and an inlined comparison work across the border of a library`(@TempDir dir: Path) {
        val libSrc = write(dir, "lib/Lib.kt", """
            package lib

            data class Cmp<T>(val c: Comparable<T>, val e: Map.Entry<Int, T>)
            fun <K, V> same(a: Map.Entry<K, V>?, b: Map.Entry<K, V>?): Boolean = a == b
            fun <T> hash(c: Comparable<T>): Int = c.hashCode()
            inline fun eq(x: Any?, y: Any?): Boolean = x == y
        """.trimIndent() + "\n")
        val appSrc = write(dir, "app/App.kt", """
            package app

            import lib.Cmp
            import lib.eq
            import lib.hash
            import lib.same

            fun entry(n: Int): Map.Entry<Int, Int> = mapOf(1 to n).entries.first()

            fun main() {
                val c: Comparable<Int> = 5
                val x = Cmp(c, entry(5))
                println(x)
                println(x == Cmp(5, entry(5)))
                println(x.copy(e = entry(6)) == x)
                println(x.hashCode() == Cmp(5, entry(5)).hashCode())
                println(same(entry(1), entry(1)))
                println(same(entry(1), null))
                println(hash(c))
                println(eq(entry(1), 7))
                println(eq(entry(1), entry(1)))
                println(eq(1 to 2, entry(1)))
            }
        """.trimIndent() + "\n")
        assertEquals("Cmp(c=5, e=1=5)\ntrue\nfalse\ntrue\ntrue\nfalse\n5\nfalse\ntrue\nfalse\n", runWithLibrary(dir, libSrc, appSrc))
    }

    /** P-854, P-855, P-856: null of a list beside an `Any?`, a pair in the initializer of a property and `compareTo` of a `Comparable<T>`, in a library that is read from its header. */
    @Test
    fun `null lists, initializers with a pair and comparisons work across the border of a library`(@TempDir dir: Path) {
        val libSrc = write(dir, "lib/Lib.kt", """
            package lib

            interface Shape : Comparable<Shape> { val area: Int }
            open class Base(val n: Int) : Comparable<Base> { override fun compareTo(other: Base): Int = n - other.n }
            fun one(): Int = 1
            val pair: Pair<Int, String>? = if (one() == 1) one() to "a" else null
            val none: Pair<Int, String>? = if (one() == 2) one() to "a" else null
            fun <T> order(c: Comparable<T>, t: T): Int = c.compareTo(t)
            fun <T : Comparable<T>> larger(a: T, b: T): T = if (a > b) a else b
            fun same(a: Any?, l: List<Int>?): Boolean = a == l
            fun <T> identical(t: T, a: Any?): Boolean = t === a
            inline fun less(a: Shape, b: Shape): Boolean = a < b
        """.trimIndent() + "\n")
        val appSrc = write(dir, "app/App.kt", """
            package app

            import lib.Base
            import lib.Shape
            import lib.identical
            import lib.larger
            import lib.less
            import lib.none
            import lib.order
            import lib.pair
            import lib.same

            class Square(val side: Int) : Shape {
                override val area: Int get() = side * side
                override fun compareTo(other: Shape): Int = area - other.area
            }
            class Derived(n: Int) : Base(n)

            fun main() {
                val l: List<Int>? = null
                println(same(null, l))
                println(same(listOf<Int>(), l))
                println(identical(l, null))
                println(pair)
                println(none)
                println(order(3, 5))
                val s: Shape = Square(2)
                println(s < Square(3))
                println(less(s, Square(1)))
                println(larger(Derived(1), Derived(2)).n)
            }
        """.trimIndent() + "\n")
        assertEquals("true\nfalse\ntrue\n(1, a)\nnull\n-1\ntrue\nfalse\n2\n", runWithLibrary(dir, libSrc, appSrc))
    }

    /** P-864, P-865, P-867: a value class that holds null, nullable value classes with several properties in a companion and an enum, references to inherited members and a failed `Result`. */
    @Test
    fun `value classes that hold null, their places in a companion and an enum, and inherited members work across the border of a library`(@TempDir dir: Path) {
        val libSrc = write(dir, "lib/Lib.kt", """
            package lib

            value class Ids(val xs: List<Int>?)
            value class Point(val x: Int, val y: String)
            interface Placed { val p: Point? }
            enum class Level(override val p: Point?, val q: Point?) : Placed { LOW(Point(1, "l"), null), HIGH(null, Point(2, "h")) }
            enum class Kind { A { override val p: Point? = Point(3, "a") }, B { override val p: Point? = null }; abstract val p: Point? }
            fun make(x: Int): Point? = if (x > 0) Point(x, "m") else null
            class Holder { companion object { val some: Point? = make(1); val none: Point? = make(0); var last: Point? = make(4) } }
            fun <T> isNull(t: T): Boolean = t == null
            class Loud(val log: MutableList<Int>) : Exception("x") {
                override fun equals(other: Any?): Boolean { log.add(1); return true }
                override fun hashCode(): Int = 1
            }
        """.trimIndent() + "\n")
        val appSrc = write(dir, "app/App.kt", """
            package app

            import lib.Holder
            import lib.Ids
            import lib.Kind
            import lib.Level
            import lib.Loud
            import lib.Placed
            import lib.Point
            import lib.isNull

            enum class Own(override val p: Point?) : Placed { X(Point(5, "x")), Y(null) }

            fun main() {
                println(isNull(Ids(null)))
                println(listOf<Any?>(Ids(null), null))
                val f = Level.LOW::compareTo
                println(f(Level.HIGH))
                for (l in Level.entries) println("${'$'}{l.p} ${'$'}{l.q?.x} ${'$'}{(l as Placed).p == null}")
                for (k in Kind.entries) println("${'$'}{k.p}")
                for (o in Own.entries) println("${'$'}{o.p} ${'$'}{(o as Placed).p?.y}")
                Holder.last = Holder.none
                println("${'$'}{Holder.some} ${'$'}{Holder.none} ${'$'}{Holder.last == null}")
                val log = mutableListOf(0)
                val a: Result<Int> = Result.failure(Loud(log))
                val b: Result<Int> = Result.failure(Loud(log))
                println("${'$'}log ${'$'}{if (a == b) { val n = log.size; n } else 0} ${'$'}log")
            }
        """.trimIndent() + "\n")
        assertEquals("false\n[Ids(xs=null), null]\n-1\nPoint(x=1, y=l) null false\nnull 2 true\nPoint(x=3, y=a)\nnull\nPoint(x=5, y=x) x\nnull null\nPoint(x=1, y=m) null true\n[0] 2 [0, 1]\n",
            runWithLibrary(dir, libSrc, appSrc))
    }

    /** P-871: the header holds a `by lazy` of a companion as an accessor; spreads in the body of an inline function are written in the program. */
    @Test
    fun `lazy properties of a companion, spreads in literals and value class keys work across the border of a library`(@TempDir dir: Path) {
        val libSrc = write(dir, "lib/Lib.kt", """
            package lib

            data class Point(val x: Int, val y: String)
            value class Ids(val xs: List<Int>?)
            interface Named { val name: String }

            class Plain {
                companion object : Named {
                    override val name by lazy { println("name"); "plain" }
                    val origin: Point? by lazy { Point(0, name) }
                    private val hidden by lazy { 41 }
                    fun shown() = hidden + 1
                }
            }
            class Loud {
                companion object {
                    init { println("init") }
                    val table by lazy { println("table"); mapOf("a" to ::half) }
                    fun half(n: Int): Int = if (n > 9) table.size else n / 2
                }
            }
            enum class Level(val code: Int) { LOW(1), HIGH(9); companion object { val byCode by lazy { entries.associateBy { it.code } } } }

            inline fun <T> listed(vararg xs: T): List<T> = listOf(*xs)
            inline fun <T> counted(vararg xs: T): Int = setOf(*xs).size
            inline fun <K, V> mapped(vararg ps: Pair<K, V>): Map<K, V> = mapOf(*ps)
            fun ids(): Set<Ids> = setOf(Ids(null), Ids(listOf(1)), Ids(null))
        """.trimIndent() + "\n")
        val appSrc = write(dir, "app/Main.kt", """
            package app

            import lib.*

            fun main() {
                println("start")
                println(Plain.name)
                println((Plain as Named).name)
                println(Plain.origin)
                println(Plain.shown())
                println(Loud.half(4))
                println(Loud.half(10))
                println(Loud.table.getValue("a")(8))
                println(Level.byCode[9])
                println(listed(1, 2))
                println(counted("a", "b", "a"))
                println(mapped("a" to 1, "a" to 2))
                println(ids().size)
                println(Ids(listOf(1)) in ids())
            }
        """.trimIndent() + "\n")
        assertEquals("start\nname\nplain\nplain\nPoint(x=0, y=plain)\n42\ninit\n2\ntable\n1\n4\nHIGH\n[1, 2]\n2\n{a=2}\n2\ntrue\n", runWithLibrary(dir, libSrc, appSrc))
    }

    /** P-880: a class of the program starts the companion of its superclass in a library first, also a private one and one behind a class without a companion; the library makes the functions for it. */
    @Test
    fun `the companion of a superclass in a library starts before that of the subclass`(@TempDir dir: Path) {
        val libSrc = write(dir, "lib/Lib.kt", """
            package lib

            interface Named { val name: String }
            open class Base { companion object { init { println("Base") } } }
            abstract class Middle : Base()
            open class Hidden<T>(val v: T) { private companion object : Named { override val name = print("Hidden"); val helper = object : Named { val more = 1; override val name = "helper" }; private fun print(s: String): String { println(s); return s } }; fun name() = name }
            open class Quiet { private companion object { val xs = listOf(1); private val point = object { val x = 1 } }; fun xs() = xs.map { it * point.x } }
        """.trimIndent() + "\n")
        val appSrc = write(dir, "app/App.kt", """
            package app

            import lib.Hidden
            import lib.Middle
            import lib.Quiet

            fun log(s: String): String { println(s); return s }
            class Sub : Middle() { companion object { val xs = listOf("xs") } }
            class OfHidden : Hidden<String>(log("argument"))
            class OfQuiet : Quiet() { companion object { val ys = listOf(2) } }

            fun main() {
                println(Sub.xs)
                println(OfHidden().name())
                println(OfQuiet.ys + OfQuiet().xs())
            }
        """.trimIndent() + "\n")
        val demand = LibraryDemand(companionStarts = TreeSet(listOf("lib.Base", "lib.Hidden")))
        assertEquals("Base\n[xs]\nHidden\nargument\nHidden\n[2, 1]\n", runWithLibrary(dir, libSrc, appSrc, demand))
        assertTrue("var OfQuietYs = " in Files.readString(dir.resolve("b/app/App.go")), "nothing starts with Quiet")
    }

    /** P-886: a read of an entry of a library's enum, and a value of its value class, start the companion, also a private one; an enum whose start nobody can tell asks the library for nothing. */
    @Test
    fun `the companion of an enum and of a value class of a library starts at the first use`(@TempDir dir: Path) {
        val libSrc = write(dir, "lib/Lib.kt", """
            package lib

            enum class Level { LOW, HIGH; private companion object { init { println("Level") } } }
            enum class Code(val code: Int) { X(1), Y(2); companion object { private val byCode = entries.associateBy { it.code }; fun of(code: Int) = byCode[code] } }
            value class Id(val n: Int) { companion object { init { println("Id") } } }
        """.trimIndent() + "\n")
        val appSrc = write(dir, "app/App.kt", """
            package app

            import lib.Code
            import lib.Id
            import lib.Level

            fun log(s: String): Int { println(s); return s.length }
            fun show(a: Int, l: Level, c: Code) = println("${'$'}a ${'$'}l ${'$'}c")

            fun main() {
                show(log("argument"), Level.HIGH, Code.X)
                println(Code.of(2))
                println(Id(log("id")).n)
            }
        """.trimIndent() + "\n")
        val demand = LibraryDemand(companionStarts = TreeSet(listOf("lib.Id", "lib.Level")))
        // (a value class without @JvmInline starts before the arguments)
        assertEquals("argument\nLevel\n8 HIGH X\nY\nId\nid\n2\n", runWithLibrary(dir, libSrc, appSrc, demand))
    }

    /** Compiles [libSrc] as a library, [appSrc] against its header, and runs the program. */
    private fun runWithLibrary(dir: Path, libSrc: Path, appSrc: Path, demand: LibraryDemand = LibraryDemand()): String {
        val out = dir.resolve("b")
        val library = Driver.compileLibrary(listOf(libSrc), out, dir, demand, headerDir = dir.resolve("header"), linePaths = LinePaths.NONE)
        assertEquals(0, library.exitCode, library.diagnostics.joinToString("\n"))
        fun target(k: String) = if (k == "app") PackageTarget("$prefix/app", "main", out.resolve("app")) else PackageTarget("$prefix/$k", k, out.resolve(k))
        val b = Driver.compile(listOf(appSrc), out, dir, linePaths = LinePaths.NONE, packages = ::target, libraryHeaders = mapOf(dir.resolve("header/lib/Lib.kt") to "lib"))
        assertEquals(0, b.exitCode, b.diagnostics.joinToString("\n"))
        Files.writeString(out.resolve("go.mod"), "module $prefix\n\ngo 1.26\n\nrequire github.com/CaspianVahagn/gokotlin/rt v0.0.0\n\nreplace github.com/CaspianVahagn/gokotlin/rt => ${repo.resolve("rt")}\n")
        fun run(vararg command: String): String {
            val pb = ProcessBuilder(*command).directory(out.toFile()).redirectErrorStream(true)
            pb.environment()["GOWORK"] = "off"; pb.environment()["GOFLAGS"] = "-mod=mod"
            val p = pb.start()
            val text = p.inputStream.readBytes().toString(Charsets.UTF_8)
            assertEquals(0, p.waitFor(), text)
            return text
        }
        run("go", "build", "-o", "program", "./app")
        return run(out.resolve("program").toString())
    }
}
