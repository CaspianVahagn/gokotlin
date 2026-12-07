import go.sync.Mutex
import go.sync.Once
import go.sync.RWMutex
import go.sync.WaitGroup
import gokotlin.concurrent.*

// P-99: locks with a block, the atomics under short names, sync.WaitGroup.Go and sync.Once, run under -race

class Counter {
    private val mu = Mutex()
    private var n = 0

    fun inc() = mu.withLock { n++ }

    fun get(): Int = mu.withLock { n }
}

class Registry {
    private val mu = RWMutex()
    private val names = mutableMapOf<String, Int>()

    fun put(name: String, v: Int) = mu.withLock { names[name] = v }

    fun find(name: String): Int? = mu.withRLock { names[name] }
}

fun main() {
    val counter = Counter()
    val registry = Registry()
    val hits = AtomicLong()
    val bytes = AtomicLong()
    val closed = AtomicBoolean()
    val init = Once()
    var initialised = 0

    val wg = WaitGroup()
    for (i in 1..50) {
        wg.go {
            counter.inc()
            hits.add(1L)
            bytes.add(10L)
            registry.put("k${i % 5}", i)
            init.doOnce { initialised++ }
        }
    }
    wg.wait()
    closed.store(true)
    println("counter=${counter.get()} hits=${hits.load()} bytes=${bytes.load()} closed=${closed.load()} initialised=$initialised")
    println("keys=${registry.find("k0") != null} missing=${registry.find("zz")}")

    // the lock is released when the block throws
    val mu = Mutex()
    try {
        mu.withLock { throw IllegalStateException("inside") }
    } catch (e: IllegalStateException) {
        println("caught ${e.message}, locked again: ${mu.tryLock()}")
    }
}
