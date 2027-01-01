package gokotlin.intellij

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** S8-11: the pure logic of the debugger (names, step filter, renderers, exception matching, validation) on synthetic Delve data; no IDE, no Delve. */
class GoktLogicTest {
    private fun frame(function: String, file: String = "/p/Main.kt", line: Int = 1, index: Int = 0) = DelveFrame(index, file, line, function)
    private fun v(name: String, type: String, value: String = "", vararg children: DelveVariable, length: Long = -1, address: Long = 0) =
        DelveVariable(name, type, value, "", children.toList(), address, length)

    // ---- frame names (the rule of rt/throwable.go kotlinFunction) --------------------------------------------------------------------------------

    @Test
    fun `a closure frame is its enclosing function and frames that are not the program's have no Kotlin name`() {
        assertEquals("main.Guarded", GoktFrames.kotlinFunction("main.Guarded.func1"))
        assertEquals("main.Guarded", GoktFrames.kotlinFunction("main.Guarded.func1.2"))
        assertEquals("main.main", GoktFrames.kotlinFunction("main.main.func1.1"))
        assertNull(GoktFrames.kotlinFunction("runtime.gopanic"))
        assertNull(GoktFrames.kotlinFunction("${GoktExceptions.RT_PACKAGE}.Uncaught"))
        assertTrue(GoktFrames.isClosure("main.Guarded.func1"))
        assertFalse(GoktFrames.isClosure("main.Guarded"))
    }

    @Test
    fun `frame names are Kotlin names`() {
        assertEquals("guarded", GoktFrames.displayName("main.Guarded.func1"))
        assertEquals("main", GoktFrames.displayName("main.main"))
        assertEquals("Counter.add", GoktFrames.displayName("main.(*Counter).Add"))
        assertEquals("Shape.describe", GoktFrames.displayName("main.(*ShapeBase).Describe"))
        assertEquals("Square.<init>", GoktFrames.displayName("main.NewSquare"))
        assertEquals("Shape.<init>", GoktFrames.displayName("main.initShape"))
        assertEquals("rt.Uncaught", GoktFrames.displayName("${GoktExceptions.RT_PACKAGE}.Uncaught"))
    }

    @Test
    fun `the frames view collapses library frames and merges a closure with its function`() {
        val frames = listOf(
            frame("runtime.gopanic", "/go/panic.go", 800, 0), frame("main.Guarded.func1", line = 27, index = 1), frame("main.Guarded", line = 26, index = 2),
            frame("main.main", line = 68, index = 3), frame("runtime.main", "/go/proc.go", 302, 4),
        )
        assertEquals(listOf("main.Guarded.func1", "main.main"), GoktFrames.userFrames(frames).map { it.function })
        assertEquals(5, GoktFrames.userFrames(frames, showAll = true).size)
        // a throw site: the first user frame under the outermost gopanic
        assertEquals(27, GoktFrames.throwSite(frames)!!.line)
        val nested = listOf(frame("runtime.gopanic", "/go/panic.go"), frame("main.Guarded.func1.1", line = 26), frame("runtime.gopanic", "/go/panic.go"), frame("main.Inner", line = 2))
        assertEquals("main.Inner", GoktFrames.throwSite(nested)!!.function)
    }

    // ---- step filter -----------------------------------------------------------------------------------------------------------------------------

    private val kinds = mapOf(25 to LineKind.DECLARATION, 26 to LineKind.TRY, 8 to LineKind.CLASS_HEADER, 3 to LineKind.CLASS_HEADER)
    private val filter = StepFilter { _, line -> kinds[line] ?: LineKind.CODE }
    private fun verdict(intent: String, start: DelveFrame?, vararg stack: DelveFrame, returned: Boolean = false) = filter.review(intent, start, stack.toList(), returned).let { if (it is StepVerdict.Issue) it.command else "accept" }

    @Test
    fun `step filter - into rt or the library is a step out, out of main is the end`() {
        val start = frame("main.main", line = 52)
        assertEquals("stepOut", verdict("step", start, frame("fmt.Println", "/go/print.go", 10), frame("main.main", line = 52, index = 1)))
        assertEquals("stepOut", verdict("step", start, frame("${GoktExceptions.RT_PACKAGE}.ForEach", "/rt/x.go", 4), frame("main.main", line = 52, index = 1)))
        assertEquals("continue", verdict("next", start, frame("runtime.main", "/go/proc.go", 302), frame("runtime.goexit", "/go/asm.s", 1)))
        // a callback of the library that returns into it: out again
        assertEquals("stepOut", verdict("stepOut", frame("main.main.func1", line = 5), frame("${GoktExceptions.RT_PACKAGE}.ForEach", "/rt/x.go", 4), frame("main.main", line = 9, index = 1)))
    }

    @Test
    fun `step filter - the rt builders of a coroutine are glue, a step into one goes on to the body`() {
        val rt = GoktExceptions.RT_PACKAGE
        val start = frame("main.main", line = 12)
        val caller = frame("main.main.func1", line = 12, index = 1)
        // runBlocking, launch, async, coroutineScope, withTimeout, flow and produce: Step Into continues inside the builder instead of stepping out of it
        for (builder in listOf("$rt.RunBlockingUnit", "$rt.RunBlocking[go.shape.int]", "$rt.(*Scope).Launch", "$rt.Async[go.shape.string]", "$rt.CoroutineScope", "$rt.WithTimeoutUnit", "$rt.NewFlow[go.shape.int]", "$rt.Produce[go.shape.int]", "$rt.RunBlockingUnit.func1")) {
            assertTrue(builder, GoktFrames.isCoroutineBuilder(builder))
            assertEquals(builder, "step", verdict("step", start, frame(builder, "/rt/scope.go", 40), caller))
        }
        // the body of the launched coroutine is user code: a stop there is accepted
        assertEquals("accept", verdict("step", start, frame("main.main.func1.1", line = 13), frame("$rt.(*Scope).Launch.func1", "/rt/scope.go", 50, 1), frame("runtime.goexit", "/go/asm.s", 1, 2)))
        // Step Over and Out are not changed, and the other rt functions stay library code
        assertEquals("stepOut", verdict("next", start, frame("$rt.RunBlockingUnit", "/rt/scope.go", 40), caller))
        assertEquals("stepOut", verdict("step", start, frame("$rt.JoinAll", "/rt/scope.go", 90), caller))
        assertFalse(GoktFrames.isCoroutineBuilder("$rt.JoinAll"))
        assertFalse(GoktFrames.isCoroutineBuilder("main.Launch"))
    }

    @Test
    fun `the synthetic ctx of a suspend frame is hidden and the scope of a coroutine lambda is this`() {
        val ctx = v("ctx", "context.Context", "", v("data", "*context.cancelCtx"))
        // a suspend function: ctx is not a variable of the Kotlin code
        assertEquals(listOf("n", "total"), GoktValues.frameVariables("main.Fetch", listOf(ctx, v("n", "int", "3")), listOf(v("total", "int", "5"))).map { it.first })
        // a suspend method: the receiver is still `this`, ctx is the second argument
        assertEquals(listOf("this", "n"), GoktValues.frameVariables("main.(*Worker).Run", listOf(v("w", "*main.Worker", "1"), ctx, v("n", "int", "3")), emptyList()).map { it.first })
        // a coroutine lambda: ctx and the scope receiver `_this1` (the receiver of `launch { }`)
        val scope = v("_this1", "*${GoktExceptions.RT_PACKAGE}.Scope", "824")
        assertEquals(listOf("this", "x"), GoktValues.frameVariables("main.main.func1", listOf(ctx, scope), listOf(v("x", "int", "1"))).map { it.first })
        // the rule is the name and the type: a user's variable called ctx of another type stays
        assertEquals(listOf("ctx"), GoktValues.frameVariables("main.Use", listOf(v("ctx", "int", "1")), emptyList()).map { it.first })
        // the package path of the type may be a vendored or module path
        assertTrue(GoktValues.isCoroutineContext(v("ctx", "context.Context")))
    }

    @Test
    fun `step filter - the wrapper stops of a try are skipped, the body is not`() {
        val start = frame("main.main", line = 68)
        val main = frame("main.main", line = 68, index = 2)
        // the entry of the closure, its deferred handler, the exit: closure frames at the line of their caller
        assertEquals("step", verdict("step", start, frame("main.Guarded.func1", line = 26), frame("main.Guarded", line = 26, index = 1), main))
        assertEquals("step", verdict("step", start, frame("main.Guarded.func1.1", line = 26), frame("runtime.deferreturn", "/go/panic.go", 668, 1), frame("main.Guarded.func1", line = 26, index = 2), frame("main.Guarded", line = 26, index = 3), main))
        // the body line of the try is a stop
        assertEquals("accept", verdict("step", start, frame("main.Guarded.func1", line = 27), frame("main.Guarded", line = 26, index = 1), main))
    }

    @Test
    fun `step filter - function header, try line and the constructor glue are skipped`() {
        val start = frame("main.main", line = 68)
        assertEquals("step", verdict("step", start, frame("main.Guarded", line = 25), frame("main.main", line = 68, index = 1)))
        assertEquals("step", verdict("step", start, frame("main.Guarded", line = 26), frame("main.main", line = 68, index = 1)))
        val ctor = frame("main.main", line = 51)
        assertEquals("step", verdict("step", ctor, frame("main.NewSquare", line = 8), frame("main.main", line = 51, index = 1)))
        assertEquals("step", verdict("step", ctor, frame("main.initShape", line = 3), frame("main.NewSquare", line = 8, index = 1), frame("main.main", line = 51, index = 2)))
        // the brace of the generated function is mapped to the line after the class header: still the constructor
        assertEquals("step", verdict("step", ctor, frame("main.initShape", line = 4), frame("main.NewSquare", line = 8, index = 1), frame("main.main", line = 51, index = 2)))
        // an ordinary function is not constructor glue even on a header-looking line number
        assertEquals("accept", verdict("step", frame("main.main", line = 10), frame("main.Describe", line = 5), frame("main.main", line = 10, index = 1)))
    }

    @Test
    fun `step filter - step out of a function literal leaves the Kotlin function, the same line twice is one stop`() {
        val body = frame("main.Guarded.func1", line = 28)
        assertEquals("stepOut", verdict("stepOut", body, frame("main.Guarded", line = 26), frame("main.main", line = 68, index = 1)))
        assertEquals("accept", verdict("stepOut", body, frame("main.main", line = 68)))
        // back in the function after the closure, on the line the step began on
        assertEquals("next", verdict("next", body, frame("main.Guarded", line = 28), frame("main.main", line = 68, index = 1)))
        // a step into a library function and out again is in the middle of the line it began on: go on stepping
        val start = DelveFrame(0, "/p/Main.kt", 52, "main.main", depth = 1)
        assertEquals("step", verdict("step", start, frame("main.main", line = 52), returned = true))
        // another statement of the same line in the same frame (the inlined runCatching, a `for` on one line)
        assertEquals("next", verdict("next", start, frame("main.main", line = 52)))
        assertEquals("accept", verdict("next", start, frame("main.main", line = 53)))
    }

    @Test
    fun `step filter - the line kinds come from the source text`() {
        assertEquals(LineKind.DECLARATION, LineKinds.of("fun guarded(n: Int): Int {"))
        assertEquals(LineKind.DECLARATION, LineKinds.of("    private inline fun <T> run(f: () -> T): T {"))
        assertEquals(LineKind.CODE, LineKinds.of("fun outer(n: Int): Int = inner(n)"))
        assertEquals(LineKind.TRY, LineKinds.of("    try {"))
        assertEquals(LineKind.CLASS_HEADER, LineKinds.of("class Square(val side: Int) : Shape(\"square\") {"))
        assertEquals(LineKind.CLASS_HEADER, LineKinds.of("open class Shape(val name: String) {"))
        assertEquals(LineKind.CODE, LineKinds.of("    val x = try { 1 } catch (e: Exception) { 2 }"))
    }

    // ---- names -----------------------------------------------------------------------------------------------------------------------------------

    @Test
    fun `Go names of Kotlin locals`() {
        assertEquals("type_", GoktNames.local("type"))
        assertEquals("len_", GoktNames.local("len"))
        assertEquals("_t1_", GoktNames.local("_t1"))
        assertEquals("x", GoktNames.local("x"))
        assertEquals("c", GoktNames.receiverOf("Counter"))
        assertEquals("s", GoktNames.receiverOf("Shape"))
    }

    @Test
    fun `a Go-syntax condition is passed through, Kotlin names are mapped`() {
        assertEquals("x > 3 && y != nil", GoktNames.translateExpression("x > 3 && y != null"))
        assertEquals("c.Total == 4", GoktNames.translateExpression("this.Total == 4", "c"))
        assertEquals("type_ == 1", GoktNames.translateExpression("type == 1"))
        assertEquals("len(xs) > 2", GoktNames.translateExpression("len(xs) > 2"))
        assertEquals("len_ > 2", GoktNames.translateExpression("len > 2"))
        assertEquals("s == \"this null\"", GoktNames.translateExpression("s == \"this null\""))
        assertEquals("a.type", GoktNames.translateExpression("a.type")) // a selection is left alone
    }

    @Test
    fun `an expression that looks like Kotlin gets the hint`() {
        assertNotNull(GoktNames.kotlinSyntaxHint("a?.b"))
        assertNotNull(GoktNames.kotlinSyntaxHint("xs.size > 2"))
        assertNotNull(GoktNames.kotlinSyntaxHint("x is Int"))
        assertNotNull(GoktNames.kotlinSyntaxHint("\"\$name\""))
        assertNull(GoktNames.kotlinSyntaxHint("len(xs) > 2 && c.Total == 4"))
    }

    @Test
    fun `hit counts are Delve hit conditions`() {
        assertNull(GoktNames.hitCondition(""))
        assertEquals("== 3", GoktNames.hitCondition("3"))
        assertEquals(">= 3", GoktNames.hitCondition(">= 3"))
        assertEquals("% 2", GoktNames.hitCondition("%2"))
        try { GoktNames.hitCondition("three"); throw AssertionError("no error") } catch (e: IllegalArgumentException) { assertTrue(e.message, e.message!!.contains("three")) }
    }

    @Test
    fun `method breakpoints resolve to the Go names of top-level functions and of members of a class and its subclasses`() {
        val top = GoktNames.functionPattern("guarded")
        assertTrue(GoktNames.matches(top, "main.Guarded"))
        assertTrue(GoktNames.matches(top, "main.guarded"))                 // private / internal
        assertTrue(GoktNames.matches(top, "main.Guarded_Int"))             // overload mangling
        assertTrue(GoktNames.matches(top, "main.Guarded_2"))               // a clash
        assertFalse(GoktNames.matches(top, "main.Guarded.func1"))          // not its closure
        assertFalse(GoktNames.matches(top, "main.GuardedMore"))
        assertFalse(GoktNames.matches(top, "main.(*Counter).Guarded"))
        val member = GoktNames.functionPattern("describe", listOf("Shape", "Square"))
        assertTrue(GoktNames.matches(member, "main.(*ShapeBase).Describe"))   // the struct of an open class (ADR-0002)
        assertTrue(GoktNames.matches(member, "main.(*Square).Describe"))
        assertTrue(GoktNames.matches(member, "main.(*SquareBase).describe"))
        assertFalse(GoktNames.matches(member, "main.(*Counter).Describe"))
        assertFalse(GoktNames.matches(member, "main.(*Square).Describe.func1"))
    }

    @Test
    fun `the class and its subclasses of a method breakpoint`() {
        val declared = mapOf("Shape" to emptyList(), "Square" to listOf("Shape"), "Cube" to listOf("Square"), "Counter" to emptyList(), "Other" to listOf("Counter"))
        assertEquals(listOf("Shape", "Cube", "Square").sorted(), GoktPsiNames.withSubclasses("Shape", declared).sorted())
        assertEquals(listOf("Counter", "Other"), GoktPsiNames.withSubclasses("Counter", declared).sorted())
    }

    // ---- breakpoint validation -------------------------------------------------------------------------------------------------------------------

    @Test
    fun `Delve's refusal becomes a reason`() {
        val delve = "could not find statement at /p/src/main/kotlin/Main.kt:5, please use a line with a statement"
        assertTrue(BreakpointValidation.isNoStatement(delve))
        val reason = BreakpointValidation.reason(delve, 5, 6)
        assertTrue(reason, reason.startsWith("No Go code is generated for line 5") && reason.endsWith("The next line with code is 6."))
        assertTrue(BreakpointValidation.reason(delve, 5, null).endsWith("inlined)."))
        assertEquals("boom", BreakpointValidation.reason("boom", 5, null))
        assertTrue(BreakpointValidation.INLINED.contains("call site"))
    }

    // ---- value renderers -------------------------------------------------------------------------------------------------------------------------

    @Test
    fun `a nil box is null, a box is its value, temporaries are hidden, the receiver is this`() {
        assertEquals("null", GoktValues.render(v("absent", "*int", "0", v("", "int"))).text)
        assertEquals("7", GoktValues.render(v("present", "*int", "824634", v("", "int", "7"))).text)
        assertEquals("\"hi\"", GoktValues.render(v("s", "*string", "824634", v("", "string", "hi"))).text)
        val shown = GoktValues.frameVariables("main.(*Counter).Add", listOf(v("c", "*main.Counter", "1"), v("n", "int", "3")), listOf(v("_t1", "int"), v("total", "int", "5"), v("type_", "int", "1")))
        assertEquals(listOf("this", "n", "total", "type"), shown.map { it.first })
        assertEquals(listOf("n"), GoktValues.frameVariables("main.Add", listOf(v("n", "int", "3")), emptyList()).map { it.first })
    }

    @Test
    fun `a lazy is its value or not initialized`() {
        fun lazy(done: String, type: String) = v("label_", "*${GoktExceptions.RT_PACKAGE}.Lazy[string]", "9", v("", "${GoktExceptions.RT_PACKAGE}.Lazy[string]", "",
            v("mu", "sync.Mutex"), v("unsynchronized", "bool", "false"), v("init", "func() string"), v("value", "string", if (done == "true" || done == "1") "counter" else ""), v("done", type, done)))
        assertEquals("\"counter\"", GoktValues.render(lazy("1", "uint32")).text)
        assertEquals("not initialized", GoktValues.render(lazy("0", "uint32")).text)
        // rt before 0.22.6
        assertEquals("\"counter\"", GoktValues.render(lazy("true", "bool")).text)
        assertEquals("not initialized", GoktValues.render(lazy("false", "bool")).text)
    }

    @Test
    fun `pairs, lists, maps and results`() {
        val pair = v("pair", "*${GoktExceptions.RT_PACKAGE}.Pair[string,int]", "9", v("", "${GoktExceptions.RT_PACKAGE}.Pair[string,int]", "", v("First", "string", "a"), v("Second", "int", "1")))
        assertEquals("(\"a\", 1)", GoktValues.render(pair).text)
        val triple = v("t", "*${GoktExceptions.RT_PACKAGE}.Triple[int,int,int]", "9", v("", "x", "", v("First", "int", "1"), v("Second", "int", "2"), v("Third", "int", "3")))
        assertEquals("(1, 2, 3)", GoktValues.render(triple).text)
        val list = v("xs", "[]int", "", v("", "int", "1"), v("", "int", "2"), v("", "int", "3"), length = 3)
        val rendered = GoktValues.render(list)
        assertEquals("[1, 2, 3]", rendered.text)
        assertEquals(listOf("0", "1", "2"), rendered.children.map { it.name })
        // a MutableList that is shared is a pointer to the slice (ADR-0004)
        assertEquals("[1, 2, 3]", GoktValues.render(v("xs", "*[]int", "9", list)).text)
        assertEquals("[0, 1, 2, 3, 4, 5, 6, 7, ... (20 elements)]", GoktValues.render(v("big", "[]int", "", *Array(8) { v("", "int", "$it") }, length = 20)).text)
        val map = v("m", "map[string]int", "", v("", "string", "a"), v("", "int", "1"), v("", "string", "b"), v("", "int", "2"))
        assertEquals("{\"a\"=1, \"b\"=2}", GoktValues.render(map).text)
        val ok = v("r", "*${GoktExceptions.RT_PACKAGE}.Result[int]", "9", v("", "x", "", v("value", "int", "-1"), v("err", "${GoktExceptions.RT_PACKAGE}.Throwable", "", v("", "void"))))
        assertEquals("Success(-1)", GoktValues.render(ok).text)
    }

    @Test
    fun `enums, data classes and open classes`() {
        val color = v("color", "main.Color", "ColorGreen (1)")
        assertEquals(1, GoktValues.enumParts(color)!!.second)
        assertEquals("Green", GoktValues.enumParts(color)!!.first)
        assertEquals("Color.GREEN", GoktValues.render(color).text)
        val point = v("p", "*main.Point", "9", v("", "main.Point", "", v("X", "int", "1"), v("Y", "int", "2")))
        assertEquals("Point(x=1, y=2)", GoktValues.render(point).text)
        // an open class value is an interface holding the subclass: the subclass fields are shown, the embedded Base flattened, `self` hidden
        val square = v("", "main.Square", "", v("ShapeBase", "main.ShapeBase", "", v("self", "main.Shape", "", v("data", "*main.Square", "9")), v("name_", "string", "square")), v("Side", "int", "3"))
        val shape = v("shape", "main.Shape", "", v("data", "*main.Square", "9", square))
        val r = GoktValues.render(shape)
        assertEquals(listOf("name", "side"), r.children.map { it.name })
        assertEquals("Square(name=\"square\", side=3)", r.text)
        assertEquals("null", GoktValues.render(v("x", "main.Shape", "", v("", "void"))).text)
    }

    @Test
    fun `an exception is its class, message and cause`() {
        fun throwable(cls: String, message: String?, cause: DelveVariable? = null) = v("e", "*${GoktExceptions.RT_PACKAGE}.${cls}Base", "9", v("", "${GoktExceptions.RT_PACKAGE}.${cls}Base", "",
            v("RuntimeExceptionBase", "${GoktExceptions.RT_PACKAGE}.RuntimeExceptionBase", "", v("ExceptionBase", "${GoktExceptions.RT_PACKAGE}.ExceptionBase", "",
                v("ThrowableBase", "${GoktExceptions.RT_PACKAGE}.ThrowableBase", "",
                    v("self", "${GoktExceptions.RT_PACKAGE}.Throwable", "", v("", "void")),
                    if (message == null) v("message", "*string", "0", v("", "string")) else v("message", "*string", "9", v("", "string", message)),
                    cause ?: v("cause", "${GoktExceptions.RT_PACKAGE}.Throwable", "", v("", "void")))))))
        assertEquals("IllegalStateException: too big", GoktValues.render(throwable("IllegalStateException", "too big")).text)
        assertEquals("IllegalStateException", GoktValues.render(throwable("IllegalStateException", null)).text)
        val withCause = GoktValues.render(throwable("IllegalStateException", "outer", v("cause", "*${GoktExceptions.RT_PACKAGE}.IllegalArgumentExceptionBase", "9", v("", "${GoktExceptions.RT_PACKAGE}.IllegalArgumentExceptionBase", "",
            v("RuntimeExceptionBase", "${GoktExceptions.RT_PACKAGE}.RuntimeExceptionBase", "", v("ExceptionBase", "x", "", v("ThrowableBase", "${GoktExceptions.RT_PACKAGE}.ThrowableBase", "",
                v("message", "*string", "9", v("", "string", "inner")))))))))
        assertEquals("IllegalStateException: outer (caused by IllegalArgumentException: inner)", withCause.text)
    }

    @Test
    fun `Kotlin type names`() {
        assertEquals("Int?", GoktValues.kotlinType("*int"))
        assertEquals("List<Int>", GoktValues.kotlinType("[]int"))
        assertEquals("MutableList<String>", GoktValues.kotlinType("*[]string"))
        assertEquals("Counter", GoktValues.kotlinType("*main.Counter"))
        assertEquals("Pair<String, Int>", GoktValues.kotlinType("*${GoktExceptions.RT_PACKAGE}.Pair[string,int]"))
    }

    // ---- exceptions ------------------------------------------------------------------------------------------------------------------------------

    @Test
    fun `an exception breakpoint filters by the class chain, once per object`() {
        val tb = v("ThrowableBase", "${GoktExceptions.RT_PACKAGE}.ThrowableBase", "")
        val eb = v("ExceptionBase", "${GoktExceptions.RT_PACKAGE}.ExceptionBase", "", tb)
        val rb = v("RuntimeExceptionBase", "${GoktExceptions.RT_PACKAGE}.RuntimeExceptionBase", "", eb)
        val ise = v("", "${GoktExceptions.RT_PACKAGE}.IllegalStateExceptionBase", "", rb)
        val arg = v("p.arg", "interface {}", "", v("data", "*${GoktExceptions.RT_PACKAGE}.IllegalStateExceptionBase", "9", ise))
        val chain = GoktExceptions.chain(arg)
        assertEquals(listOf("IllegalStateException", "RuntimeException", "Exception", "Throwable"), chain)
        assertTrue(GoktExceptions.matches("", chain))
        assertTrue(GoktExceptions.matches("IllegalStateException", chain))
        assertTrue(GoktExceptions.matches("kotlin.RuntimeException", chain))
        assertTrue(GoktExceptions.matches("Throwable", chain))
        assertFalse(GoktExceptions.matches("IllegalArgumentException", chain))
        // a user class that extends one
        val my = v("", "main.MyError", "", v("RuntimeExceptionBase", "${GoktExceptions.RT_PACKAGE}.RuntimeExceptionBase", "", eb))
        assertEquals(listOf("MyError", "RuntimeException", "Exception", "Throwable"), GoktExceptions.chain(v("p.arg", "interface {}", "", v("data", "*main.MyError", "9", my))))
        val dedupe = GoktExceptions.Dedupe()
        assertTrue(dedupe.first(1, 0xc000L))
        assertFalse(dedupe.first(1, 0xc000L)) // the re-panic of the same exception by a catch that does not match
        assertTrue(dedupe.first(1, 0xd000L))
        assertTrue(dedupe.first(2, 0xd000L))
    }
}

/** The pure part of GoktPsi without the IDE classes. */
private object GoktPsiNames {
    fun withSubclasses(owner: String, declared: Map<String, List<String>>) = GoktPsi.withSubclasses(owner, declared)
}
