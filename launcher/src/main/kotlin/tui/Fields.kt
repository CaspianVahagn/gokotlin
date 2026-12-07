package gokotlin.tui

import go.charm.land.huh.v2.Accessor
import go.charm.land.huh.v2.Field
import go.charm.land.huh.v2.newConfirm
import go.charm.land.huh.v2.newInput
import go.charm.land.huh.v2.newMultiSelect
import go.charm.land.huh.v2.newNote
import go.charm.land.huh.v2.newOption
import go.charm.land.huh.v2.newSelect
import go.errors.new as errorsNew

/**
 * The answer of one field: [value] holds the default until the form ran and the typed (chosen, confirmed) value after it.
 * A field of a plain value writes into it directly (`Value(&answer.value)`, P-107); a select of any `T` (a class too) binds it as huh's `Accessor[T]` (P-115).
 */
class Answer<T>(
    /** The current value: the default before the form, the user's answer after it. */
    var value: T,
) : Accessor<T> {
    override fun get(): T = value

    override fun set(value: T) {
        this.value = value
    }
}

/** One entry of a form: a huh field for the full and accessible interface, and a line prompt for the plain one. Implementation detail of the builders. */
abstract class Item {
    /** The huh field of this entry. */
    abstract fun field(): Field

    /** Asks the entry as numbered / line prompts. */
    abstract fun ask(lines: Lines)

    /** Called after a huh form ran: moves what the field wrote into the answer (nothing for most entries). */
    open fun finish() {}
}

/** A text that is shown, not asked (huh `Note`). */
class NoteItem(private val title: String, private val body: String) : Item() {
    override fun field(): Field = newNote()!!.title(title)!!.description(body)!! // Q456

    override fun ask(lines: Lines) {
        lines.say(title)
        if (body.isNotEmpty()) lines.say(body)
    }
}

/** One option of a select: the [label] shown, the [value] the answer becomes. */
class Choice<T>(
    /** The text of the option. */
    val label: String,
    /** The answer when the option is chosen. */
    val value: T,
)

/** The options of a `select { }` block. */
class SelectBuilder<T> {
    /** The options in the order they were declared. */
    val choices = ArrayList<Choice<T>>()

    /** The index of the default option (the first one when none was marked; the last one when several were marked). */
    var defaultIndex = 0

    /** The indexes of every option marked `default = true`: the preselected ones of a multi-select. */
    val defaults = ArrayList<Int>()

    /** The most options a multi-select may have chosen; 0 for no limit. */
    var maxChosen = 0

    /** huh's filtering (the "/" key): wanted for long lists. */
    var filterable = false

    /** Adds the option [label] with the answer [value]; [default] makes it the preselected one. */
    fun option(label: String, value: T, default: Boolean = false) {
        if (default) {
            defaultIndex = choices.size
            defaults.add(choices.size)
        }
        choices.add(Choice(label, value))
    }

    /** The most options a multi-select may have chosen (0: no limit). */
    fun limit(n: Int) {
        maxChosen = n
    }

    /** Turns the filter of the list on (`/` to search): for the long lists of the palette. */
    fun filtering(on: Boolean = true) {
        filterable = on
    }
}

/**
 * The huh options of [builder]: one `Option<Choice<T>>` per choice, as a spread, any number of them (P-115). The value of the huh select is the [Choice] itself, a Kotlin class,
 * which is a pointer in Go and so `comparable` for every `T` (a generic Kotlin class has no `comparable` bound to give `Select[T]`).
 */
private fun <T> optionsOf(builder: SelectBuilder<T>): Array<go.charm.land.huh.v2.Option<Choice<T>>> {
    val options = ArrayList<go.charm.land.huh.v2.Option<Choice<T>>>()
    for (c in builder.choices) options.add(newOption(c.label, c))
    return options.toTypedArray()
}

/** A choice from a list (huh `Select`): the chosen [Choice] is written into an `Accessor` (P-115) and its value into [answer] when the form ended. */
class SelectItem<T>(
    private val title: String,
    private val description: String,
    private val builder: SelectBuilder<T>,
    private val answer: Answer<T>,
) : Item() {
    private val picked = Answer(builder.choices[builder.defaultIndex])

    override fun field(): Field {
        // Q456: every builder method returns X?, hence the !!
        val sel = newSelect<Choice<T>>()!!.title(title)!!.description(description)!!.options(*optionsOf(builder))!!.filtering(builder.filterable)!!
        return sel.accessor(picked)!!
    }

    override fun finish() {
        answer.value = picked.value.value
    }

    override fun ask(lines: Lines) {
        val labels = ArrayList<String>()
        for (c in builder.choices) labels.add(c.label)
        val i = lines.choose(title, labels, builder.defaultIndex)
        answer.value = builder.choices[i].value
    }
}

/** Several choices from a list (huh `MultiSelect`): the chosen [Choice]s are written into an `Accessor<List<Choice<T>>>`, their values into [answer] when the form ended. */
class MultiSelectItem<T>(
    private val title: String,
    private val description: String,
    private val builder: SelectBuilder<T>,
    private val answer: Answer<List<T>>,
) : Item() {
    private val picked = Answer<List<Choice<T>>>(preselected())

    private fun preselected(): List<Choice<T>> {
        val out = ArrayList<Choice<T>>()
        for (i in builder.defaults) out.add(builder.choices[i])
        return out
    }

    override fun field(): Field {
        var sel = newMultiSelect<Choice<T>>()!!.title(title)!!.description(description)!! // Q456
        sel = sel.options(*optionsOf(builder))!!
        sel = sel.filterable(builder.filterable)!!.limit(builder.maxChosen)!!
        return sel.accessor(picked)!!
    }

    override fun finish() {
        answer.value = valuesOf(picked.value)
    }

    private fun valuesOf(chosen: List<Choice<T>>): List<T> {
        val values = ArrayList<T>()
        for (c in chosen) values.add(c.value)
        return values
    }

    override fun ask(lines: Lines) {
        val values = ArrayList<T>()
        val labels = ArrayList<String>()
        for (c in builder.choices) labels.add(c.label)
        for (i in lines.chooseMany(title, labels, builder.defaults)) values.add(builder.choices[i].value)
        answer.value = values
    }
}

/** A yes / no question (huh `Confirm`). */
class ConfirmItem(private val title: String, private val description: String, private val answer: Answer<Boolean>) : Item() {
    override fun field(): Field = newConfirm()!!.title(title)!!.description(description)!!.value(answer.value)!! // Q456; Value(&answer.value), P-107

    override fun ask(lines: Lines) {
        answer.value = lines.yesNo(title, answer.value)
    }
}

/** The settings of an `input { }` block. */
class InputBuilder {
    /** The text shown in the empty field. */
    var placeholder = ""

    /** The characters shown as `•` instead of the typed ones. */
    var password = false

    /** The check of the typed text: a message when it is wrong, null when it is fine. */
    var check: ((String) -> String?)? = null

    /** Sets the check of the typed text: return the message that is shown next to the field, or null when the text is fine. */
    fun validate(check: (String) -> String?) {
        this.check = check
    }
}

/** Go's `errors.New(message)` as a value: the stub throws it as a `GoError`, which is what a validator has to return (Q461). */
private fun goError(message: String): GoError? {
    try {
        errorsNew(message)
    } catch (e: GoError) {
        return e
    }
    return null
}

/** A line of text (huh `Input`). */
class InputItem(
    private val title: String,
    private val description: String,
    private val builder: InputBuilder,
    private val answer: Answer<String>,
) : Item() {
    override fun field(): Field {
        val check = builder.check
        var input = newInput()!!.title(title)!!.description(description)!!.placeholder(builder.placeholder)!!.password(builder.password)!! // Q456
        if (check != null) {
            // Q461: a thrown exception in a validator is a panic of the form, not an error: the validator returns Go's errors.New(message) instead
            input = input.validate { s ->
                val message = check(s)
                if (message != null) goError(message) else null
            }!!
        }
        return input.value(answer.value)!! // Value(&answer.value), P-107
    }

    override fun ask(lines: Lines) {
        answer.value = lines.line(title, answer.value, builder.check)
    }
}
