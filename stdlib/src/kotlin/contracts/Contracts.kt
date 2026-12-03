package kotlin.contracts

/**
 * The contract DSL (P-13, Q138): only the declarations that the frontend reads. A `contract { returns() implies (value != null) }` in the first
 * statement of a function tells the compiler a fact about the arguments after the call (a smart cast). fir2ir drops the call, so nothing of it
 * reaches the backend. `callsInPlace` is not provided.
 */
public interface ContractBuilder {
    public fun returns(): Returns
    public fun returns(value: Any?): Returns
    public fun returnsNotNull(): ReturnsNotNull
}

public interface Effect

public interface ConditionalEffect : Effect

public interface SimpleEffect {
    public infix fun implies(booleanExpression: Boolean): ConditionalEffect
}

public interface Returns : SimpleEffect

public interface ReturnsNotNull : SimpleEffect

/** Declares the contract of the function it is the first statement of. */
public inline fun contract(builder: ContractBuilder.() -> Unit) {
}
