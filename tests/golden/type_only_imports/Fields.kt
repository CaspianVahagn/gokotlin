package holders

import kotlinx.coroutines.sync.Mutex

// P-713: a file that names a type only, in a field, a parameter, a result or a function type, imports the Go package of the type
class Page(val text: StringBuilder, val title: String)
class Guarded(val lock: Mutex, var n: Int)
