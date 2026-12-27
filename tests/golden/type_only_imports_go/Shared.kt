package shared

import gokotlin.sync.WaitGroup

// P-713: the Go package of a type that a file only names, for a type that only gokotlin has
class Job(val done: WaitGroup, val n: Int)
fun groupOf(j: Job): WaitGroup = j.done
