// P-703: a hook of a superclass runs for the tests of the subclass: @BeforeTest of the superclass first, @AfterTest of the superclass last (as JUnit 5)
import kotlin.test.*

interface Traced {
    @BeforeTest
    fun trace() {
        println("before Traced")
    }
}

abstract class MiddleT : BaseT() {
    @BeforeTest
    fun setUpMiddle() {
        log.add("middle")
        println("before MiddleT")
    }

    @AfterTest
    fun tearDownMiddle() {
        println("after MiddleT")
    }
}

class SubT : MiddleT(), Traced {
    @AfterTest
    fun tearDown() {
        println("after SubT")
    }

    @BeforeTest
    fun setUp() {
        log.add("sub")
        println("before SubT")
    }

    // still a hook, of SubT
    @BeforeTest
    override fun again() {
        println("again SubT")
    }

    // no hook any more
    override fun replaced() {
        println("never printed")
    }

    @Test
    fun passes() {
        println("test of SubT")
        assertEquals(listOf("base", "middle", "sub"), log)
        assertEquals(4, half(8))
    }

    @Test
    fun fails() {
        assertEquals(5, half(8))
    }
}
