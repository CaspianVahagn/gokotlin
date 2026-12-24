package testkit

import codec.Frame
import codec.encode

fun sampleFrame(body: String = "hello"): Frame = Frame(7, body)

fun wireFrame(body: String): String = encode(sampleFrame(body))
