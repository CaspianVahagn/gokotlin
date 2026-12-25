package kotlin.internal

/**
 * The type argument of the parameter must be one of the types that go into the call, as in Kotlin's stdlib: `x in listOfStrings` with an `Int` [x] is an error,
 * not a `contains` of `Any`. The frontend knows the annotation by its name.
 */
@Target(AnnotationTarget.TYPE_PARAMETER)
internal annotation class OnlyInputTypes
