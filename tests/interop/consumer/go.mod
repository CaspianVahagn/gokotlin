module example.com/consumer

go 1.26

require (
	example.com/lib v0.0.0
	github.com/CaspianVahagn/gokotlin/rt v0.17.0-alpha
)

// the library is the committed tree that `gokt export` wrote (../consumer_lib is its Kotlin source); rt is the checkout, as every interop case
replace example.com/lib => ./lib

replace github.com/CaspianVahagn/gokotlin/rt => ../../../rt
