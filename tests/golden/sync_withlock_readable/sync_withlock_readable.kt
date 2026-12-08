import go.sync.Mutex
import go.sync.RWMutex
import go.sync.WaitGroup
import gokotlin.concurrent.*

class Bank {
    private val mu = Mutex()
    private val audit = RWMutex()
    private var balance = 100

    // a value result
    fun current(): Int = mu.withLock { balance }

    // an early return from the block leaves the function and unlocks
    fun withdraw(amount: Int): Boolean {
        mu.withLock {
            if (amount > balance) return false
            balance -= amount
        }
        return true
    }

    // nested locks
    fun transferAudit(amount: Int): Int = audit.withLock {
        mu.withLock {
            balance += amount
            balance
        }
    }
}

fun main() {
    val bank = Bank()
    println(bank.current())
    println(bank.withdraw(30))
    println(bank.withdraw(500))
    println(bank.transferAudit(5))
    val wg = WaitGroup()
    for (i in 1..4) {
        wg.add(1)
        go {
            bank.transferAudit(1)
            wg.done()
        }
    }
    wg.wait()
    println(bank.current())
}
