package lib

// P-198f: an unconstrained file of a library with @file:GoBuild files; it names what every variant declares
fun describe(): String = "mode=" + mode() + " limit=" + limit()

inline fun twiceMode(): String = mode() + mode()
