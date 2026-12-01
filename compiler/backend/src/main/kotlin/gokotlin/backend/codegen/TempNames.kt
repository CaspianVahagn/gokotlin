package gokotlin.backend.codegen

/**
 * Allocator of the compiler temporaries `_t1`, `_t2`, ... of one Go function (DoD: temporaries are `_t<n>`).
 * One instance per function body, so names are deterministic and independent of the other functions of the file.
 */
class TempNames {
    private var counter = 0

    fun next(): String = "_t${++counter}"

    /** Number of temporaries handed out so far. */
    val count: Int get() = counter
}
