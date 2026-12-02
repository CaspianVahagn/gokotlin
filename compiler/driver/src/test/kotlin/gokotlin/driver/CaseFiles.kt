package gokotlin.driver

import java.nio.file.Path

/** Source file of a golden or debug case in the per-case layout (S8-04): `tests/<kind>/<case>/<case>.kt`. */
internal fun caseSource(kind: String, case: String): Path =
    Path.of("../..").toAbsolutePath().normalize().resolve("tests/$kind/$case/$case.kt")
