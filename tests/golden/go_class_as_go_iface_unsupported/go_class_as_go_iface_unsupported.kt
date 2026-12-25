// P-540 (ADR-0066): a cast of a Go class to a Go interface that it does not satisfy is an error that names the method, as in Go
import go.bytes.newBufferString
import go.encoding.TextUnmarshaler
import go.io.Seeker
import go.log.slog.LevelInfo

fun main() {
    val b = newBufferString("a")
    val s = b as Seeker
    println(b as? Seeker)
    println(LevelInfo as TextUnmarshaler)
}
