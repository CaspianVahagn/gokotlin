package gokotlin

/**
 * A test file of the external test package of its Kotlin package (P-453): `@file:GoExternalTest` on a file of `src/test/kotlin` of `package a` writes it as
 * `package a_test`, which imports `a` like any other package and so may also use a test fixture that imports `a`. In Kotlin the file stays in package `a`; Go gives
 * it only what `a` exports, so a use of an `internal` declaration that is not exported, or of an unexported helper of the tests of `a`, is an error.
 */
@Target(AnnotationTarget.FILE)
public annotation class GoExternalTest
