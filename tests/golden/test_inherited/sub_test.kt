import kotlin.test.*

// the classes of this file declare one test or none: it is a `_test.go` file for the tests they inherit
open class MemoryT : StoreT() {
    override val name get() = "memory"

    // not annotated: no test any more
    override fun replaced() {
        println("never")
    }

    @Test
    override fun again() {
        println("again of MemoryT")
    }

    override fun filled() {
        println("never: the override has no annotation")
    }
}

class CachedT : MemoryT(), Closes {
    @BeforeTest
    fun setUp() {
        println("before CachedT")
    }
}

class OnlyInheritsT : Closes
