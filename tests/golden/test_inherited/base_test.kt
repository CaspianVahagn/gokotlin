import kotlin.test.*

// P-711: an abstract class and an interface have no test of their own, their subclasses run these
abstract class StoreT {
    abstract val name: String

    @Test
    fun starts() {
        println("starts $name")
    }

    @Test
    open fun replaced() {
        println("replaced of StoreT: never")
    }

    @Test
    open fun again() {
        println("again of StoreT: never")
    }

    @Test
    abstract fun filled()

    fun helper() = 1
}

interface Closes {
    @Test
    fun closes() {
        println("closes")
    }
}
