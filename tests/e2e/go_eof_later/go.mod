module example.com/go_eof_later

go 1.26

require (
	example.com/shop v0.0.0
	github.com/CaspianVahagn/gokotlin/rt v0.0.0
)

replace example.com/shop => ./shop

replace github.com/CaspianVahagn/gokotlin/rt => ../../../rt
