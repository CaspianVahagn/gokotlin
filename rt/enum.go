package rt

// EnumOrdinal is the ordinal of the entry called name in names, the entry names of the enum class [class] by ordinal: the lookup of
// `valueOf`. A name that no entry has panics with IllegalArgumentException("No enum constant Class.NAME"), as in Kotlin.
func EnumOrdinal(names []string, name, class string) int {
	for i, n := range names {
		if n == name {
			return i
		}
	}
	panic(NewIllegalArgumentException(Ptr("No enum constant "+class+"."+name), nil))
}
