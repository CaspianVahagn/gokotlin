// P-284: a @Test function may declare one parameter `t: T` (go.testing.T): the Go test's *testing.T, passed on by the generated TestX wrapper; hooks and @Ignore are unchanged
import go.testing.T
import kotlin.test.*

// a helper: `t.helper()` makes Go report a failure at the caller's line
fun expectDouble(t: T, n: Int, want: Int) {
    t.helper()
    assertEquals(want, double(n))
}

@BeforeTest
fun fileSetUp() {
    println("file before")
}

@Test
fun withT(t: T) {
    val dir = t.tempDir()
    t.cleanup { println("cleanup ran") }
    expectDouble(t, 4, 8)
    println("temp dir set: ${dir != ""}")
}

// any name: the Go function keeps it, the wrapper passes its own `t`
@Test
fun otherName(tt: T) {
    tt.log("logged")
    tt.run("sub") { st -> st.log("in a plain t.Run") }
}

@Test
fun failsInHelper(t: T) {
    expectDouble(t, 2, 5)
}

@Test
fun withoutT() {
    println("a test without t")
}

// a class whose receiver would be `t`: the method's `t` stays the parameter
class TimerTest {
    private var ticks = 0

    @BeforeTest
    fun setUp() {
        ticks = 1
    }

    @AfterTest
    fun tearDown() {
        println("after, ticks = $ticks")
    }

    @Test
    fun ticks(t: T) {
        ticks++
        t.logf("ticks = %d", ticks)
        assertEquals(2, ticks)
    }

    @Ignore
    @Test
    fun skipped(t: T) {
        t.fatal("an ignored test does not run")
    }
}

object SharedTest {
    @Test
    fun inObject(t: T) {
        t.log("object test")
    }
}
