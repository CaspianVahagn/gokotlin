package kotlin.test

/**
 * `kotlin.test` (P-45, ADR-0031): the annotations of a Kotlin test. A file that has a `@Test` function is compiled to a `_test.go` file of the Go
 * package of the code under test, and every `@Test` function becomes a `func TestX(t *testing.T)` that `go test` runs. There is no class to look
 * at: the backend reads the annotations by their names.
 */

/** Marks a function without parameters as a test: a top-level function or a member of a class with a constructor without parameters (one instance per test). */
@Target(AnnotationTarget.FUNCTION)
public annotation class Test

/** Marks a function that runs before each test of its class (before each top-level test of its file, for a top-level function). */
@Target(AnnotationTarget.FUNCTION)
public annotation class BeforeTest

/** Marks a function that runs after each test of its class, also when the test failed. */
@Target(AnnotationTarget.FUNCTION)
public annotation class AfterTest

/** A test (or every test of a class) that is not run: `go test` reports it as skipped. */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
public annotation class Ignore
