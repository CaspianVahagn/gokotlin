// Command gokt-api writes and checks api.txt, the exported Go surface of a gokotlin library.
package main

import (
	"os"

	"github.com/CaspianVahagn/gokotlin/bind/internal/api"
)

func main() {
	os.Exit(api.Run(os.Args[1:], os.Environ(), os.Stdout, os.Stderr))
}
