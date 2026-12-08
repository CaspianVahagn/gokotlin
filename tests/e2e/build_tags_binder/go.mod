module example.com/build_tags_binder

go 1.26

require (
	example.com/tagged v0.0.0
	github.com/CaspianVahagn/gokotlin/rt v0.0.0
)

replace example.com/tagged => ./tagged

replace github.com/CaspianVahagn/gokotlin/rt => ../../../rt
