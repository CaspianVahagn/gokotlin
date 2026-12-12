package gokotlin.intellij

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * S8-11, scripted and headless: each breakpoint kind, the step filter, the frames and the renderers against a real Delve and the program of
 * `tests/debug/debugger_tour/debugger_tour.kt` (line numbers below are lines of that file). The GUI is not involved; the translation and decision code is the plugin's own
 * ([BreakpointRequest], [GoktNames], [StepFilter], [GoktFrames], [GoktValues], [GoktExceptions]).
 */
class DebuggerTourTest {
    private fun tour(body: (TourFixture) -> Unit) { TourFixture.start().use { body(it) } }

    private fun TourFixture.lineKinds(): StepFilter {
        val lines = Files.readAllLines(Path.of(source))
        return StepFilter { _, line -> if (line in 1..lines.size) LineKinds.of(lines[line - 1]) else LineKind.CODE }
    }

    /** Installs the step filter as the plugin's debug process does. */
    private fun TourFixture.filterSteps() {
        val filter = lineKinds()
        val review = GoktStopReview(session)
        session.reviewer = DelveSession.Reviewer { stop, intent, start, returned ->
            if (stop.breakpointId != null) { if (review.acceptLineHit(stop, BreakpointScope.ANY)) null else if (intent == "continue") "continue" else intent }
            else if (intent == "step" || intent == "next" || intent == "stepOut") {
                when (val v = filter.review(intent, start, session.stack(stop.goroutineId, 256), returned)) { is StepVerdict.Issue -> v.command; else -> null }
            } else null
        }
    }

    private fun TourFixture.runTo(line: Int): DelveStop {
        session.createBreakpoint(source, line).get(30, TimeUnit.SECONDS)
        session.resume("continue")
        return nextStop()
    }

    private fun TourFixture.step(command: String): DelveStop { session.resume(command); return nextStop() }

    // ---- breakpoint kinds ------------------------------------------------------------------------------------------------------------------------

    @Test
    fun `a conditional breakpoint in Go syntax stops only when it is true`() = tour { t ->
        t.session.createBreakpoint(BreakpointRequest(file = t.source, line = 64, condition = GoktNames.translateExpression("i == 3"))).get(30, TimeUnit.SECONDS)
        t.session.resume("continue")
        val stop = t.nextStop()
        assertEquals(64, stop.line)
        assertEquals("3", t.session.eval(stop.goroutineId, 0, "i").value)
        // the loop ends without another stop at 64: the only hit was i == 3
        t.session.resume("continue")
        val next = t.nextEvent()
        assertTrue("the program ends (the uncaught exception of fail())", next is TourFixture.Event.Exited)
    }

    @Test
    fun `a hit count stops on the third hit`() = tour { t ->
        val hit = GoktNames.hitCondition("3")
        assertEquals("== 3", hit)
        t.session.createBreakpoint(BreakpointRequest(file = t.source, line = 65, hitCondition = hit)).get(30, TimeUnit.SECONDS)
        t.session.resume("continue")
        val stop = t.nextStop()
        assertEquals(65, stop.line)
        assertEquals("2", t.session.eval(stop.goroutineId, 0, "i").value) // hits at i = 0, 1, 2
    }

    @Test
    fun `a log expression is evaluated at the stop without a window`() = tour { t ->
        val stop = t.runTo(65)
        // what the process does for "evaluate and log": the Go expression, rendered as the variables view does
        val text = GoktValues.render(t.session.eval(stop.goroutineId, 0, GoktNames.translateExpression("i + counter.Total"), recurse = 3)).text
        assertEquals("0", text)
    }

    @Test
    fun `a method breakpoint on a member of an open class stops for the call on the subclass`() = tour { t ->
        val pattern = GoktNames.functionPattern("area", listOf("Shape", "Square"))
        val names = t.session.listFunctions(pattern).get(30, TimeUnit.SECONDS)
        assertEquals(listOf("main.(*ShapeBase).Area", "main.(*Square).Area"), names)
        names.forEach { t.session.createBreakpoint(BreakpointRequest(functionName = it)).get(30, TimeUnit.SECONDS) }
        t.session.resume("continue")
        val stop = t.nextStop()
        // `shape.describe()` runs ShapeBase.describe, whose `self.Area()` is the override of Square
        assertEquals("main.(*Square).Area", stop.function)
        val frames = t.userFrames(stop)
        assertEquals(listOf("Square.area", "Shape.describe", "main"), frames.map { GoktFrames.displayName(it.function) })
    }

    @Test
    fun `a method breakpoint on a top-level function finds its Go name and an overload mangled one`() = tour { t ->
        assertEquals(listOf("main.Guarded"), t.session.listFunctions(GoktNames.functionPattern("guarded")).get(30, TimeUnit.SECONDS))
        assertEquals(listOf("main.(*Counter).Add"), t.session.listFunctions(GoktNames.functionPattern("add", listOf("Counter"))).get(30, TimeUnit.SECONDS))
        // a closure of the function is not the function
        assertFalse(t.session.listFunctions(GoktNames.functionPattern("guarded")).get(30, TimeUnit.SECONDS).any { it.contains(".func") })
        t.session.createBreakpoint(BreakpointRequest(functionName = "main.Guarded")).get(30, TimeUnit.SECONDS)
        t.session.resume("continue")
        assertEquals("main.Guarded", t.nextStop().function)
    }

    @Test
    fun `an exception breakpoint stops at the throw line, once per exception, and filters by class`() = tour { t ->
        val id = t.session.createBreakpoint(BreakpointRequest(functionName = GoktExceptions.THROWN_FUNCTION, condition = GoktExceptions.THROWN_CONDITION)).get(30, TimeUnit.SECONDS)
        val dedupe = GoktExceptions.Dedupe()
        fun nextMatching(filter: String): DelveStop {
            while (true) {
                t.session.resume("continue")
                val stop = t.nextStop()
                assertEquals(id, stop.breakpointId)
                val value = t.session.eval(stop.goroutineId, 0, GoktExceptions.THROWN_VALUE, recurse = 12)
                val chain = GoktExceptions.chain(value)
                if (GoktExceptions.matches(filter, chain) && dedupe.first(stop.goroutineId, GoktExceptions.objectAddress(value))) return stop
            }
        }
        val first = nextMatching("IllegalStateException")
        val frames = t.session.stack(first.goroutineId)
        val site = GoktFrames.throwSite(frames)!!
        assertEquals(27, site.line) // `throw IllegalStateException("too big")` of guarded(3)
        assertEquals("guarded", GoktFrames.displayName(site.function))
        val value = t.session.eval(first.goroutineId, 0, GoktExceptions.THROWN_VALUE, recurse = 12)
        assertEquals(listOf("IllegalStateException", "RuntimeException", "Exception", "Throwable"), GoktExceptions.chain(value))
        // the second throw is guarded(5) inside runCatching; the program's IllegalArgumentException of fail() is not an IllegalStateException
        val second = nextMatching("IllegalStateException")
        assertEquals(27, GoktFrames.throwSite(t.session.stack(second.goroutineId))!!.line)
        // any class: the next stop is the throw of fail()
        val any = nextMatching("")
        assertEquals(47, GoktFrames.throwSite(t.session.stack(any.goroutineId))!!.line)
    }

    @Test
    fun `uncaught only stops in rt Uncaught and shows the throw line of the exception that reaches main`() = tour { t ->
        val id = t.session.createBreakpoint(BreakpointRequest(functionName = GoktExceptions.UNCAUGHT_FUNCTION, condition = GoktExceptions.UNCAUGHT_CONDITION)).get(30, TimeUnit.SECONDS)
        t.session.resume("continue")
        // the two caught IllegalStateExceptions did not stop; the uncaught IllegalArgumentException of fail() does
        val stop = t.nextStop()
        assertEquals(id, stop.breakpointId)
        val frames = t.session.stack(stop.goroutineId)
        assertEquals(47, GoktFrames.throwSite(frames)!!.line)
        val value = t.session.eval(stop.goroutineId, 0, GoktExceptions.UNCAUGHT_VALUE, recurse = 12)
        assertEquals("IllegalArgumentException", GoktExceptions.chain(value).first())
        assertFalse(GoktExceptions.matches("IllegalStateException", GoktExceptions.chain(value)))
        assertTrue(GoktExceptions.matches("RuntimeException", GoktExceptions.chain(value)))
    }

    @Test
    fun `run to cursor is a breakpoint that is removed again`() = tour { t ->
        val id = t.session.createBreakpoint(t.source, 67).get(30, TimeUnit.SECONDS)
        t.session.resume("continue")
        assertEquals(67, t.nextStop().line)
        t.session.clearBreakpoint(id).get(30, TimeUnit.SECONDS)
        t.session.createBreakpoint(t.source, 69).get(30, TimeUnit.SECONDS).let { tmp ->
            t.session.resume("continue")
            assertEquals(69, t.nextStop().line)
            t.session.clearBreakpoint(tmp).get(30, TimeUnit.SECONDS)
        }
    }

    @Test
    fun `a breakpoint on a comment line is refused with a reason and the next line with code`() = tour { t ->
        val error = try { t.session.createBreakpoint(t.source, 1).get(30, TimeUnit.SECONDS); null } catch (e: Exception) { (e.cause ?: e).message.orEmpty() }
        assertNotNull("Delve takes no breakpoint on a comment", error)
        assertTrue(error, BreakpointValidation.isNoStatement(error!!))
        val reason = BreakpointValidation.reason(error, 1, 4)
        assertTrue(reason, reason.contains("line 1") && reason.contains("next line with code is 4"))
    }

    // ---- step filter ---------------------------------------------------------------------------------------------------------------------------

    @Test
    fun `step into a function with a try never stops in rt or in a closure frame`() = tour { t ->
        t.filterSteps()
        t.runTo(68) // println(guarded(1))
        val seen = ArrayList<DelveStop>()
        var firstFrames: List<String> = emptyList()
        repeat(6) {
            val s = t.step("step")
            seen += s
            if (it == 0) firstFrames = t.userFrames(s).map { f -> GoktFrames.displayName(f.function) }
            assertTrue("a .kt frame: ${s.file}", GoktFrames.isUserFile(s.file.orEmpty()))
            assertFalse("not rt: ${s.function}", s.function.orEmpty().contains("/rt."))
            // the wrapper stops of the try (entry of the closure, its exit, the deferred handler) are all at the try line 26 in a closure frame
            assertFalse("no wrapper stop: ${s.function}:${s.line}", GoktFrames.isClosure(s.function.orEmpty()) && s.line == 26)
            assertTrue("no stop at the try line or the declaration: ${s.function}:${s.line}", s.line != 25 && s.line != 26 || !s.function.orEmpty().startsWith("main.Guarded"))
        }
        // the first stop is the body of the try (27), not the declaration (25) and not the try line (26)
        assertEquals(listOf(27, 28), seen.take(2).map { it.line })
        assertEquals("guarded", GoktFrames.displayName(seen[0].function.orEmpty()))
        // the frames view names the Kotlin function once, whatever the closure
        assertEquals(listOf("guarded", "main"), firstFrames)
    }

    @Test
    fun `step over runCatching and step out of a try body stay on kotlin lines`() = tour { t ->
        t.filterSteps()
        t.runTo(70)
        val over = t.step("next")
        assertEquals(71, over.line)
        assertTrue(GoktFrames.isUserFile(over.file.orEmpty()))
    }

    @Test
    fun `step out of a try body leaves the Kotlin function, not the closure`() = tour { t ->
        t.filterSteps()
        val id = t.session.createBreakpoint(t.source, 28).get(30, TimeUnit.SECONDS)
        t.session.resume("continue")
        val inBody = t.nextStop()
        // P-246: the try ends `guarded`, so its body is the function's own code (the catch handler is the deferred closure)
        assertEquals("main.Guarded", inBody.function)
        t.session.clearBreakpoint(id).get(30, TimeUnit.SECONDS)
        val out = t.step("stepOut")
        assertEquals("main.main", out.function)
        assertEquals(68, out.line)
    }

    @Test
    fun `step into a constructor skips the initBase chain and step into a library function is a step over`() = tour { t ->
        t.filterSteps()
        t.runTo(51) // val shape: Shape = Square(3)
        val seen = ArrayList<String>()
        // the glue of NewSquare / initShape is mapped to the class headers (8, 3) and the closing brace after them: none of it is a stop, the next line is
        val next = t.step("step")
        assertEquals("main.main:52", "${next.function}:${next.line}")
        // line 52 `println(shape.describe())` steps into describe (a user function), not into fmt.Println
        val into = t.step("step")
        assertEquals("main.(*ShapeBase).Describe", into.function)
        seen += "${into.function}:${into.line}"
        val out = t.step("stepOut")
        assertEquals("main.main", out.function)
        // the rest of line 52 (fmt.Println) is library code: stepped over, the next stop is line 53
        val after = t.step("step")
        assertEquals(53, after.line)
    }

    // ---- frames and variables -------------------------------------------------------------------------------------------------------------------

    @Test
    fun `the variables view shows this, Kotlin names, null for a nil box, list elements, a lazy value, enums and no temporaries`() = tour { t ->
        val stop = t.runTo(72)
        val (args, locals) = t.session.frameVariables(stop.goroutineId, 0, recurse = 4)
        val shown = GoktValues.frameVariables(stop.function.orEmpty(), args, locals).associate { it.first to GoktValues.render(it.second) }
        assertFalse(shown.keys.toString(), shown.keys.any { it.startsWith("_t") })
        assertEquals("null", shown.getValue("absent").text)
        assertEquals("7", shown.getValue("present").text)
        assertEquals("[4, 6]", shown.getValue("doubled").text)
        assertEquals(listOf("0", "1"), shown.getValue("doubled").children.map { it.name })
        assertEquals("(\"a\", 1)", shown.getValue("pair").text)
        assertEquals("Point(x=1, y=2)", shown.getValue("point").text)
        assertEquals("5", shown.getValue("i").text)
        assertEquals("Success(-1)", shown.getValue("r").text)
        // an open class through its interface shows the subclass fields, without `self`
        val shape = shown.getValue("shape")
        assertEquals("Square", shape.text.substringBefore('('))
        assertEquals(listOf("name", "side"), shape.children.map { it.name })
        assertEquals(listOf("\"square\"", "3"), shape.children.map { GoktValues.render(it.value).text })
        // the lazy property of a counter is shown by its value, the field has its Kotlin name
        val counter = shown.getValue("counter")
        assertEquals(listOf("label", "total"), counter.children.map { it.name })
        assertEquals("\"counter\"", GoktValues.render(counter.children[0].value).text)
        // the enum entry name is in the generated table
        assertEquals("GREEN", t.session.eval(stop.goroutineId, 0, "colorNames[1]").value)
        assertEquals(1, GoktValues.enumParts(args.plus(locals).first { it.name == "color" })?.second)
    }

    @Test
    fun `this is the receiver of a method and its fields have Kotlin names`() = tour { t ->
        val stop = t.runTo(16) // total = total + n in Counter.add
        val (args, locals) = t.session.frameVariables(stop.goroutineId, 0, recurse = 4)
        val shown = GoktValues.frameVariables(stop.function.orEmpty(), args, locals).associate { it.first to it.second }
        assertEquals(listOf("this", "n"), shown.keys.toList())
        assertEquals(listOf("label", "total"), GoktValues.render(shown.getValue("this")).children.map { it.name })
        assertEquals("Counter.add", GoktFrames.displayName(stop.function.orEmpty()))
    }

    @Test
    fun `an exception value is rendered with its class and message`() = tour { t ->
        t.session.createBreakpoint(BreakpointRequest(functionName = GoktExceptions.THROWN_FUNCTION, condition = GoktExceptions.THROWN_CONDITION)).get(30, TimeUnit.SECONDS)
        t.session.resume("continue")
        val stop = t.nextStop()
        val value = t.session.eval(stop.goroutineId, 0, GoktExceptions.THROWN_VALUE, recurse = 12)
        assertEquals("IllegalStateException: too big", GoktValues.render(value).text)
    }

    @Test
    fun `goroutines list and a Kotlin-looking expression gets the Go syntax hint`() = tour { t ->
        val stop = t.runTo(72)
        assertTrue(t.session.goroutines().any { it.id == stop.goroutineId })
        val expression = "present?.plus(1)"
        assertNotNull(GoktNames.kotlinSyntaxHint(expression))
        val failed = try { t.session.eval(stop.goroutineId, 0, GoktNames.translateExpression(expression)); false } catch (e: Exception) { true }
        assertTrue("Delve rejects Kotlin syntax", failed)
    }
}
