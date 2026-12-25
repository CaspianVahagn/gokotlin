package rt

import "strconv"

// The argument checks of the stdlib (P-484, ADR-0059): an argument outside Kotlin's contract throws the exception Kotlin throws, with its message.
// The compiler writes no call for an argument that is a constant inside the contract.

// CheckElementCount is the check of take / drop / takeLast / dropLast of a list or array.
func CheckElementCount(n int) {
	if n < 0 {
		illegalArgument("Requested element count " + strconv.Itoa(n) + " is less than zero.")
	}
}

// CheckCharCount is CheckElementCount for a String.
func CheckCharCount(n int) {
	if n < 0 {
		illegalArgument("Requested character count " + strconv.Itoa(n) + " is less than zero.")
	}
}

// CheckRepeatCount is the check of String.repeat.
func CheckRepeatCount(n int) {
	if n < 0 {
		illegalArgument("Count 'n' must be non-negative, but was " + strconv.Itoa(n) + ".")
	}
}

// CheckChunkSize is the check of chunked: the size is at least 1.
func CheckChunkSize(size int) {
	if size <= 0 {
		illegalArgument("size " + strconv.Itoa(size) + " must be greater than zero.")
	}
}

// CheckWindowSize is the check of windowed(size).
func CheckWindowSize(size int) {
	if size <= 0 {
		illegalArgument("Both size " + strconv.Itoa(size) + " and step 1 must be greater than zero.")
	}
}

// CheckWindowSizeStep is the check of windowed(size, step).
func CheckWindowSizeStep(size, step int) {
	if size > 0 && step > 0 {
		return
	}
	if size != step {
		illegalArgument("Both size " + strconv.Itoa(size) + " and step " + strconv.Itoa(step) + " must be greater than zero.")
	}
	illegalArgument("size " + strconv.Itoa(size) + " must be greater than zero.")
}

// CheckSearchRange is the check of the bounds of binarySearch.
func CheckSearchRange(from, to, size int) {
	var message string
	switch {
	case from > to:
		illegalArgument("fromIndex (" + strconv.Itoa(from) + ") is greater than toIndex (" + strconv.Itoa(to) + ").")
	case from < 0:
		message = "fromIndex (" + strconv.Itoa(from) + ") is less than zero."
	case to > size:
		message = "toIndex (" + strconv.Itoa(to) + ") is greater than size (" + strconv.Itoa(size) + ")."
	default:
		return
	}
	panic(NewIndexOutOfBoundsException(&message, nil))
}

// CheckCapacity is the check of the capacity of ArrayList(n), List(n) { } and MutableList(n) { }.
func CheckCapacity(n int) {
	if n < 0 {
		illegalArgument("Illegal Capacity: " + strconv.Itoa(n))
	}
}

// CheckInitialCapacity is the check of HashSet(n) and HashMap(n).
func CheckInitialCapacity(n int) {
	if n < 0 {
		illegalArgument("Illegal initial capacity: " + strconv.Itoa(n))
	}
}

// CheckSubList is the check of List.subList: bounds in the wrong order. A bound outside the list is left to the Go slice expression
// (IndexOutOfBoundsException), which Kotlin also tests first.
func CheckSubList(from, to int) {
	if from > to && from >= 0 {
		illegalArgument("fromIndex(" + strconv.Itoa(from) + ") > toIndex(" + strconv.Itoa(to) + ")")
	}
}

// CheckCopyRange is the check of Array.copyOfRange: bounds in the wrong order.
func CheckCopyRange(from, to int) {
	if from > to {
		illegalArgument(strconv.Itoa(from) + " > " + strconv.Itoa(to))
	}
}

// CheckDecodeRange is the check of ByteArray.decodeToString(startIndex, endIndex): bounds in the wrong order.
func CheckDecodeRange(from, to int) {
	if from > to && from >= 0 {
		illegalArgument("startIndex: " + strconv.Itoa(from) + " > endIndex: " + strconv.Itoa(to))
	}
}

// CheckFill is the check of Array.fill(element, fromIndex, toIndex) on an array of size elements: the whole range is tested before the first element is written.
func CheckFill(from, to, size int) {
	switch {
	case from > to:
		illegalArgument("fromIndex(" + strconv.Itoa(from) + ") > toIndex(" + strconv.Itoa(to) + ")")
	case from < 0:
		panic(NewIndexOutOfBoundsException(Ptr("Array index out of range: "+strconv.Itoa(from)), nil))
	case to > size:
		panic(NewIndexOutOfBoundsException(Ptr("Array index out of range: "+strconv.Itoa(to)), nil))
	}
}

func illegalArgument(message string) {
	panic(NewIllegalArgumentException(Ptr(message), nil))
}
