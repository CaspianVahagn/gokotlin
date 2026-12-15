module example.com/go_iface_nil_claims

go 1.26

require (
	example.com/claims v0.0.0
	github.com/CaspianVahagn/gokotlin/rt v0.0.0
)

replace example.com/claims => ./claims

replace github.com/CaspianVahagn/gokotlin/rt => ../../../rt
