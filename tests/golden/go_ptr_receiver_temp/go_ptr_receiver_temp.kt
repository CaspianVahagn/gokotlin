import go.log.slog.*

// UnmarshalText of slog.Level has a pointer receiver; a call result is not addressable in Go, so the receiver goes through a temporary (Q163)
fun current(): Level = LevelWarn

fun main() {
    println(current().string())
    current().unmarshalText("ERROR".encodeToByteArray().asList())
    var l = LevelInfo
    l.unmarshalText("DEBUG".encodeToByteArray().asList())
    println(l.string())
}
