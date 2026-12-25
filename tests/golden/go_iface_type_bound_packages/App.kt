package app

import go.bytes.newBufferString
import go.io.Reader
import lib.Source
import lib.pipe

fun <T : Reader> wrap(t: T): Source<T> = Source(t)

fun main() { println(wrap(newBufferString("text")).text()); println(pipe(newBufferString("ab"), "cd")) }
