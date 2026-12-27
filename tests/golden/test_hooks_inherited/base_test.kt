import kotlin.test.*

// hooks of a superclass in another file than the test classes
open class BaseT {
    protected var log = ArrayList<String>()

    @BeforeTest
    fun setUpBase() {
        log.add("base")
        println("before BaseT")
    }

    @BeforeTest
    open fun again() {
        println("again BaseT")
    }

    @BeforeTest
    open fun replaced() {
        println("replaced BaseT: never for SubT")
    }

    @AfterTest
    fun tearDownBase() {
        println("after BaseT $log")
    }

    @Test
    fun own() {
        println("test of BaseT")
        assertEquals(listOf("base"), log)
    }
}
