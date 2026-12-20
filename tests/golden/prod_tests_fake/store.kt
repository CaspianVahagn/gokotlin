// P-401 (ADR-0057): a test build closes over the tests too. `Store` has one implementation in the main sources and a fake in the tests,
// so its calls stay interface calls in this (test) compile; `Clock` has one implementation in all of them and is closed.
interface Store {
    fun load(key: String): String
}

class FileStore : Store {
    override fun load(key: String): String = "file:$key"
}

interface Clock {
    fun now(): Int
}

class SystemClock : Clock {
    override fun now(): Int = 1
}

fun fetch(s: Store, c: Clock): String = s.load("k") + "@" + c.now()
