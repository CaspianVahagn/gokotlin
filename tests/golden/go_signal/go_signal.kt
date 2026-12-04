import go.os.Signal
import go.os.getpid
import go.os.interrupt
import go.os.findProcess
import go.os.signal.notify
import go.os.signal.stop
import go.syscall.SIGTERM

// P-66: syscall.Signal is an os.Signal (its method set satisfies the interface, which syscall cannot name), so it is passed where one is expected
fun main() {
    val signals = Chan<Signal?>(1)
    notify(signals, interrupt, SIGTERM)
    findProcess(getpid())!!.signal(SIGTERM)
    val got = signals.receive()!!
    println("got " + got.string())
    val asOs: Signal = SIGTERM
    println(asOs.string() + " " + interrupt!!.string())
    stop(signals)
}
