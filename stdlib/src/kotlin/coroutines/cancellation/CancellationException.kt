package kotlin.coroutines.cancellation

// The name that Kotlin code written for multiplatform imports (P-135, Q261): the same class as `kotlinx.coroutines.CancellationException`. The rest of
// `kotlin.coroutines` (`Continuation`, `CoroutineContext` elements) is not part of the dialect (ADR-0029).
public typealias CancellationException = kotlinx.coroutines.CancellationException
