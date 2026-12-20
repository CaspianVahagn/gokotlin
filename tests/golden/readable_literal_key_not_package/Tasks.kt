package tasks

// P-410 (Q607): the key of a struct literal (`&ByPriority{tasks: tasks}`) is a field name, not a use of the package name `tasks`: the parameter keeps its
// Kotlin name, as it does in any other package

class Task(val title: String, val priority: Int)

class ByPriority(private val tasks: MutableList<Task>) {
    fun top(): Task = tasks.maxBy { it.priority }
    fun add(task: Task) { tasks.add(task) }
}

// a map literal's key is an expression, here the parameter itself (`map[string]int{tasks: 1}`)
fun counts(tasks: String): Map<String, Int> = mapOf(tasks to tasks.length)
