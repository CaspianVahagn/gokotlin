package gokotlin.driver

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** P-336: the Go of a main source file does not depend on the test sources: `gokt test` and `gokt build` give the same main files. */
class TestSourcesIndependenceTest {
    private val main = """
        fun shout(s: String): String {
            val strings = s.uppercase()
            val result = strings + "!"
            return result
        }

        fun main() {
            println(shout("a"))
        }
    """.trimIndent() + "\n"

    // top-level names of a test that are the names of Go packages that the main file imports or of a local of it
    private val test = """
        private fun strings(): Int = 1
        private fun result(): Int = 2
        private fun fmt(): Int = 3
    """.trimIndent() + "\n"

    private fun generated(dir: Path, withTests: Boolean, main: String = this.main, test: String = this.test): Map<String, String> {
        val src = Files.createDirectories(dir.resolve("src"))
        val m = Files.writeString(src.resolve("m.kt"), main)
        val t = Files.writeString(src.resolve("t.kt"), test)
        val out = Files.createDirectories(dir.resolve("out"))
        val r = if (withTests) Driver.compile(listOf(m, t), out, dir, testSources = setOf(t)) else Driver.compile(listOf(m), out, dir)
        assertEquals(0, r.exitCode, r.diagnostics.toString())
        return Files.list(out).use { files -> files.filter { it.fileName.toString().endsWith(".go") }.sorted().toList().associate { it.fileName.toString() to Files.readString(it) } }
    }

    @Test
    fun `a main file has the same Go under gokt test and gokt build`(@TempDir dir: Path) {
        val build = generated(dir.resolve("build"), withTests = false)
        val test = generated(dir.resolve("test"), withTests = true)
        assertTrue(build.isNotEmpty(), build.toString())
        for ((name, text) in build) assertEquals(text, test[name], "$name differs between the two modes")
        val main = build.values.first { "func Shout" in it }
        assertFalse(Regex("""strings\d""").containsMatchIn(main), main)
        // the test's own functions yield to the packages, in the test file only
        assertTrue(test.any { (n, t) -> n.endsWith("_test.go") && "func strings_()" in t }, test.toString())
    }

    // P-681: the receiver letters and a type parameter of the main code are top-level names of the test
    @Test
    fun `a top-level name of a test renames no receiver or type parameter of the main code`(@TempDir dir: Path) {
        val main = """
            open class Convex(val n: Int) {
                open fun hit(x: Int): Int = n + x
                override fun toString(): String = "Convex " + n
            }

            class Box<T>(val t: T) {
                fun get(): T = t
            }

            fun main() {
                println(Convex(1).hit(2))
                println(Box(3).get())
            }
        """.trimIndent() + "\n"
        val test = """
            private val c = 1
            private val b = 2
            private val T = 3

            private class Cube : Convex(c) {
                override fun hit(x: Int): Int = super.hit(x) + b + T
            }

            private fun cube(): Int = Cube().hit(c)
        """.trimIndent() + "\n"
        val build = generated(dir.resolve("build"), withTests = false, main = main, test = test)
        val tested = generated(dir.resolve("test"), withTests = true, main = main, test = test)
        for ((name, text) in build) assertEquals(text, tested[name], "$name differs between the two modes")
        assertTrue(build.values.any { "func (c *ConvexBase) Hit(" in it && "func (b *Box[T]) Get()" in it }, build.toString())
    }

    // ---- P-809: several packages, test fixtures; the names, constants and evaluation order of the main code

    /** The Go of [main] alone and with [tests] and [fixtures] (file name to text, one Go package per Kotlin package), by the path below `gen`. */
    private fun both(dir: Path, main: Map<String, String>, tests: Map<String, String>, fixtures: Map<String, String> = emptyMap()): Pair<Map<String, String>, Map<String, String>> {
        val src = Files.createDirectories(dir.resolve("src"))
        fun write(files: Map<String, String>): List<Path> = files.map { (name, text) -> Files.writeString(src.resolve(name), text.trimIndent() + "\n") }
        val m = write(main)
        val f = write(fixtures)
        val t = write(tests)
        fun generated(withTests: Boolean): Map<String, String> {
            val gen = Files.createDirectories(dir.resolve(if (withTests) "tested" else "built"))
            val packages = { k: String -> if (k == "app") PackageTarget("m/gen/cmd/app", "main", gen.resolve("cmd/app")) else PackageTarget("m/gen/$k", Driver.goPackageName(k), gen.resolve(k)) }
            val r = if (withTests) Driver.compile(m + f + t, gen, src, packages = packages, testSources = t.toSet(), fixtureSources = f.toSet()) else Driver.compile(m, gen, src, packages = packages)
            assertEquals(0, r.exitCode, r.diagnostics.toString())
            return Files.walk(gen).use { files -> files.filter { Files.isRegularFile(it) }.sorted().toList().associate { gen.relativize(it).toString() to Files.readString(it) } }
        }
        return generated(false) to generated(true)
    }

    /** [both], with the files of the main sources the same; returns the files of the build with the tests. */
    private fun same(dir: Path, main: Map<String, String>, tests: Map<String, String>, fixtures: Map<String, String> = emptyMap()): Map<String, String> {
        val (built, tested) = both(dir, main, tests, fixtures)
        for ((name, text) in built) assertEquals(text, tested[name], "$name differs between the two modes")
        return tested
    }

    @Test
    fun `a constant of a test does not make the main code print the value of its own`(@TempDir dir: Path) {
        val main = mapOf("Scan.kt" to """
            package scan

            private const val MiB = 1024L * 1024L

            fun cache(n: Long): Long = n * MiB
        """)
        val go = same(dir, main, mapOf("ScanTest.kt" to "package scan\n\nprivate const val MiB = 1024L * 1024L\n\nfun size(): Long = cache(2L) + MiB"))
        assertTrue("n * miB" in go.getValue("scan/Scan.go"), go.toString())
        same(dir.resolve("fixture"), main, emptyMap(), mapOf("Kit.kt" to "package kit\n\nconst val MiB = 1024L * 1024L"))
        // a constant of a library that has the name and value of one of a test
        same(dir.resolve("library"), mapOf("Circle.kt" to "package circle\n\nimport kotlin.math.PI\n\nfun area(r: Double): Double = PI * r * r"), mapOf("CircleTest.kt" to "package circle\n\nconst val PI = 3.141592653589793\n\nfun one(): Double = area(1.0) / PI"))
    }

    @Test
    fun `a main source that reads a constant of a fixture is an error`(@TempDir dir: Path) {
        val m = Files.writeString(dir.resolve("Main.kt"), "package lib\n\nfun limit(): Int = LIMIT\n\nfun more(): Int = 1 + lib.LIMIT\n")
        val f = Files.writeString(dir.resolve("Fixtures.kt"), "package lib\n\nconst val LIMIT = 3\n")
        val r = Driver.compile(listOf(m, f), Files.createDirectories(dir.resolve("out")), dir, fixtureSources = setOf(f))
        assertTrue(r.exitCode != 0, r.diagnostics.toString())
        for (place in listOf("3:20", "5:27")) assertTrue(r.diagnostics.any { "Main.kt:$place: error: 'LIMIT' is declared in the test fixtures of lib" in it }, "$place: ${r.diagnostics}")
    }

    /** P-827: functions, properties, constants and classes, in the package of the main source and in another one. */
    @Test
    fun `a use of a test declaration from a main source or a fixture and of a fixture from a main source is an error`(@TempDir dir: Path) {
        fun declarations(pkg: String) = "package $pkg\n\nfun helper(): Int = 4\nval shared = 1\nvar level = 1\nconst val LIMIT = 3\nconst val MARK = 'x'\nclass Fake(val n: Int) { companion object { const val MAX = 9; fun twice(n: Int) = 2 * n } }\nobject Kit { const val NAME = \"kit\"; fun go() {} }\ntypealias Fakes = List<Fake>\n"
        val uses = listOf("println(helper())" to "helper", "println(shared)" to "shared", "level = 2" to "level", "println(LIMIT + 1)" to "LIMIT", "println(MARK)" to "MARK", "println(Fake(1).n)" to "Fake",
            "println(Fake.MAX)" to "Fake.MAX", "println(Kit.NAME)" to "Kit.NAME", "Kit.go()" to "Kit.go", "val f: () -> Int = ::helper" to "helper", "val xs: List<Fake> = listOf()" to "Fake", "val any: Any = 1; println(any is Fake)" to "Fake", "println(\"a\" + LIMIT)" to "LIMIT", "println(Fake.twice(1))" to "Fake.twice")
        for (pkg in listOf("lib", "kit")) for ((user, declarer) in listOf("main" to "tests", "main" to "fixtures", "fixtures" to "tests")) {
            val src = Files.createDirectories(dir.resolve("$pkg-$user-$declarer"))
            val main = Files.writeString(src.resolve("Lib.kt"), "package lib\n\n" + (if (pkg == "lib") "" else "import kit.*\n") + "fun main() {\n" + uses.joinToString("") { "    run { ${it.first} }\n" } + "}\n\nconst val MORE = LIMIT + 1\n")
            val t = Files.writeString(src.resolve("Helpers.kt"), declarations(pkg))
            val packages = { k: String -> PackageTarget("m/gen/$k", if (k == "lib") "main" else k, src.resolve("gen/$k")) }
            val r = Driver.compile(listOf(main, t), src.resolve("gen"), src, packages = packages, testSources = if (declarer == "tests") setOf(t) else emptySet(),
                fixtureSources = if (user == "fixtures") setOf(main) else if (declarer == "fixtures") setOf(t) else emptySet())
            assertTrue(r.exitCode != 0 && r.internalError == null, r.diagnostics.toString())
            val where = when {
                user == "fixtures" -> "is declared in the tests of $pkg; a test fixture is an ordinary Go file"
                declarer == "fixtures" -> "is declared in the test fixtures of $pkg (src/testFixtures/kotlin), which only `gokt test` builds; main sources cannot use it"
                else -> "is declared in the tests of $pkg, which only `gokt test` builds; main sources cannot use it"
            }
            val first = if (pkg == "lib") 4 else 5
            assertTrue(r.diagnostics.any { it.startsWith("Lib.kt:${first + uses.size + 2}:18: error: 'LIMIT' $where") }, r.diagnostics.joinToString("\n"))
            assertEquals(r.diagnostics.distinct(), r.diagnostics)
            for ((i, use) in uses.withIndex()) assertTrue(r.diagnostics.any { it.startsWith("Lib.kt:${first + i}:") && "error: '${use.second}' $where" in it }, "${use.first}: ${r.diagnostics.joinToString("\n")}")
        }
    }

    @Test
    fun `a top-level property of a test renames no local of the main code`(@TempDir dir: Path) {
        val main = mapOf(
            "World.kt" to "package world\n\nclass Material(var density: Double = 1.0)\n\nfun each(n: Int, f: (Int) -> Double): Double = f(n)",
            "Main.kt" to """
                package app

                import world.Material
                import world.each

                val arena = each(1) { i -> val wood = Material(0.4); each(i) { j -> j * wood.density + i } }

                fun main() {
                    val wood = Material(0.6)
                    println(each(2) { i -> i * wood.density })
                }
            """,
        )
        val tests = "private val wood = Material()\nprivate var pine = Material(2.0)\n\nfun weight(): Double = wood.density + pine.density"
        val go = same(dir, main, mapOf("WorldTest.kt" to "package world\n\n$tests"))
        assertTrue("wood := world.NewMaterial(0.6)" in go.getValue("cmd/app/Main.go"), go.toString())
        assertTrue("wood := world.NewMaterial(0.4)" in go.getValue("cmd/app/Main.go"), go.toString())
        same(dir.resolve("object"), main, mapOf("WorldTest.kt" to "package world\n\nprivate fun one(): Int = 1\nprivate object wood { val n = one() }\nprivate enum class i { a }\n\nfun weight() { println(wood.n); println(i.a) }"))
        same(dir.resolve("fixture"), main, emptyMap(), mapOf("Kit.kt" to "package kit\n\nimport world.Material\n\n$tests"))
    }

    @Test
    fun `a call in a test does not change where the main code evaluates its operands`(@TempDir dir: Path) {
        val main = mapOf(
            "Codes.kt" to """
                package codec

                enum class Qos { AtMostOnce, AtLeastOnce;
                    companion object { fun of(code: Int): Qos? = if (code in 0..1) entries[code] else null }
                }

                class Request(val filter: String, val qos: Qos, val more: Int = 0, val last: Int = 0)
            """,
            "Store.kt" to """
                package store

                import codec.Qos
                import codec.Request

                fun load(code: Int, fill: (() -> Unit) -> Unit): Request {
                    var filter = ""
                    fill { filter = "a" }
                    return Request(filter, Qos.of(code) ?: Qos.AtMostOnce, 1, 2)
                }
            """,
        )
        val kit = "package kit\n\nimport codec.Qos\nimport codec.Request\n\nfun qosOf(code: Int): Qos = Qos.of(code) ?: throw IllegalArgumentException()\n\nfun request(f: String, code: Int): Request = Request(f, qosOf(code), last = 1)"
        same(dir, main, emptyMap(), mapOf("Kit.kt" to kit))
        same(dir.resolve("test"), main, mapOf("Kit.kt" to kit))
    }

    @Test
    fun `where a name of a test and one of the main code clash the test gives way`(@TempDir dir: Path) {
        val main = mapOf("Lib.kt" to """
            package lib

            private fun limit(): Int = 3
            fun show(n: Int): String = "n" + n
            private fun point(): Int = limit()
            fun newNode(): Int = point()
            private val build = 4
            fun total(): Int = build + newNode()
            fun options(block: (Int) -> Unit) { block(1) }
        """)
        val test = """
            package lib

            private val limit = 4
            private fun show(s: String): String = s + show(limit)
            private class point(val x: Int)
            class Node(val n: Int)
            private fun build(): Int = point(1).x + Node(2).n
            private class Options(val n: Int)
            fun all(): String = show("a") + build() + Options(1).n
        """
        val go = same(dir, main, mapOf("LibTest.kt" to test))
        val main1 = go.getValue("lib/Lib.go")
        assertTrue("func limit() int" in main1 && "func Show(n int) string" in main1 && "func point() int" in main1 && "func NewNode() int" in main1 && "func Options(" in main1, main1)
        same(dir.resolve("fixture"), main, emptyMap(), mapOf("Fixture.kt" to test))
        // the warning is at the test and does not speak of the rank by kind
        val src = dir.resolve("src")
        val t = src.resolve("LibTest.kt")
        val warnings = Driver.compile(listOf(src.resolve("Lib.kt"), t), Files.createDirectories(dir.resolve("again")), src, testSources = setOf(t)).diagnostics.filter { "`limit_2`" in it }
        assertTrue("LibTest.kt:3:" in warnings.single(), warnings.toString())
        assertTrue("(a name of the tests gives way to one of the code they test)" in warnings.single(), warnings.toString())
    }

    @Test
    fun `the packages that only tests have or import rename nothing in the main code`(@TempDir dir: Path) {
        val main = mapOf(
            "Lib.kt" to "package lib\n\nprivate val kit = 1\n\nfun f(testkit: Int): Int = testkit + kit",
            "Main.kt" to "package app\n\nimport lib.f\n\nfun main() {\n    val testkit = 2\n    println(f(testkit))\n}",
        )
        same(dir, main, mapOf("LibTest.kt" to "package lib\n\nimport testkit.two\n\nfun three(): Int = f(two())"), mapOf("Kit.kt" to "package testkit\n\nfun two(): Int = 2"))
    }

    @Test
    fun `a package that only tests have does not export what is internal`(@TempDir dir: Path) {
        val main = mapOf("Lib.kt" to """
            package lib

            interface Named { val name: String; fun hello(): String = "hello " + name }
            fun interface Check { fun ok(n: Int): Boolean }
            object None : Named { override val name = "none" }
            open class Shape(val n: Int) { protected open fun area(): Int = n; internal fun twice(): Int = area() * 2 }
            internal fun secret(): Int = Shape(1).twice()
            fun run(c: Check): Boolean = c.ok(secret())
            interface Plain { val size: Int }
        """)
        val go = same(dir, main, mapOf("LibTest.kt" to "package lib\n\nimport kit.two\n\nfun three(): Int = two() + secret()"), mapOf("Kit.kt" to "package kit\n\ninternal class Two(val n: Int)\n\nfun two(): Int = Two(2).n"))
        same(dir.resolve("user"), main, mapOf("UseTest.kt" to "package use\n\nimport lib.*\n\nprivate class Two(val n: Int) : Plain { override val size get() = n }\n\nfun three(): Int = Shape(2).n + Two(1).size + None.name.length"))
        assertTrue("func secret() int" in go.getValue("lib/Lib.go"), go.toString())
        // such a package that uses what is internal needs the export
        val needs = both(dir.resolve("needs"), main, mapOf("UseTest.kt" to "package use\n\nimport lib.secret\n\nfun three(): Int = secret()")).second
        assertTrue("func Secret() int" in needs.getValue("lib/Lib.go") && "lib.Secret()" in needs.getValue("use/UseTest_test.go"), needs.toString())
    }

    @Test
    fun `what tests have is not listed in the marks file`(@TempDir dir: Path) {
        val main = mapOf("Lib.kt" to "package lib\n\ninternal fun secret(): Int = 1", "Main.kt" to "package app\n\nimport lib.secret\n\nfun main() { println(secret()) }")
        val go = same(dir, main, mapOf("LibTest.kt" to "package lib\n\ninternal val TESTDATA = secret()"), mapOf("Kit.kt" to "package kit\n\ninternal fun hidden(): Int = 1\nopen class Fake"))
        assertTrue("internal lib Secret" in go.getValue(Driver.MARKS_FILE), go.toString())
    }

    /** What the kdoc of `SourceLayers` leaves to the main file: a helper that only a test needs is added, nothing else changes. */
    @Test
    fun `a helper that only a test needs is added to the main file`(@TempDir dir: Path) {
        val main = mapOf("Lib.kt" to """
            package lib

            data class Point(val x: Int, val y: Int)
            class Box<T>(val t: T)
            private val hello = "hello"
            fun greet(name: String, greeting: String = hello): String = greeting + name
            class PointKey(val n: Int)
            fun one(): Int = PointKey(1).n + Point(1, 2).x + Box(1).t
        """)
        val (built, tested) = both(dir, main, mapOf("UseTest.kt" to """
            package use

            import lib.*

            fun keys(): Int = setOf(Point(1, 2)).size
            fun isBox(x: Any): Boolean = x is Box<*>
            fun hi(): String = greet("b")
        """))
        val lines = built.getValue("lib/Lib.go").lines()
        val withTests = tested.getValue("lib/Lib.go").lines()
        assertTrue("type PointKey_2 struct {" in withTests && "type BoxAny interface {" in withTests && "func GreetDefaultGreeting() string {" in withTests, withTests.toString())
        val rest = withTests.iterator()
        for (l in lines) assertTrue(rest.asSequence().any { it == l }, "$l is gone or moved")
    }

    /** P-826: the same for the accessor of a private declaration, which `gokt api-dump` shows as internal when the main code needs it. */
    @Test
    fun `an accessor for an inlined body that only a test needs is added to the main file`(@TempDir dir: Path) {
        val main = mapOf("Lib.kt" to """
            package lib

            private fun make(): Int = 5
            internal fun secret(): Int = make()
            internal inline fun v(f: (Int) -> Unit) { f(make()) }
            fun local() { v { println(it) } }
        """)
        val use = "package use\n\nimport lib.v\n\nfun three(): Int { var s = 0; v { s += it }; return s }"
        val (built, tested) = both(dir, main, mapOf("UseTest.kt" to use))
        val lines = built.getValue("lib/Lib.go").lines()
        val withTests = tested.getValue("lib/Lib.go").lines()
        assertTrue("func MakeForInline() int {" in withTests && lines.none { "ForInline" in it }, withTests.toString())
        assertTrue("func secret() int {" in withTests, "the test needs no internal name: $withTests")
        val rest = withTests.iterator()
        for (l in lines) assertTrue(rest.asSequence().any { it == l }, "$l is gone or moved")
        val shipped = both(dir.resolve("main"), main + ("Use.kt" to use), emptyMap()).first
        assertTrue("internal lib MakeForInline" in shipped.getValue(Driver.MARKS_FILE), shipped.toString())
    }

    /** The main code stays correct in the test build: a class of the test that keeps its array gets one of its own. */
    @Test
    fun `a test class that keeps a vararg array makes the main code copy it`(@TempDir dir: Path) {
        val main = mapOf("Lib.kt" to """
            package lib

            interface Sink { fun put(vararg xs: Int) }
            class Count : Sink { var n = 0; override fun put(vararg xs: Int) { n += xs.size } }
            fun fill(s: Sink, xs: IntArray) { s.put(*xs) }
        """, "Main.kt" to "package app\n\nimport lib.*\n\nfun main() { val c = Count(); fill(c, intArrayOf(1)); println(c.n) }")
        val (built, tested) = both(dir, main, mapOf("LibTest.kt" to "package lib\n\nprivate class Keep : Sink { var kept = IntArray(0); override fun put(vararg xs: Int) { kept = xs } }\n\nfun kept() { fill(Keep(), intArrayOf(1)) }"))
        assertTrue("s.Put(xs...)" in built.getValue("lib/Lib.go"), built.toString())
        assertTrue("s.Put(slices.Clone(xs)...)" in tested.getValue("lib/Lib.go"), tested.toString())
    }
}
