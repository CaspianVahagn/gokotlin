// Package tui is the shape of charm.land/bubbletea/v2 (package tea): the import path ends in `tui-go`, the package is called `tui` (P-103).
package tui

// Model is what a program shows.
type Model interface {
	View() string
}

// Render shows a model.
func Render(m Model) string { return "[" + m.View() + "]" }

// Banner is a Model.
type Banner struct{ Text string }

// NewBanner returns a banner.
func NewBanner(text string) *Banner { return &Banner{Text: text} }

// View implements Model.
func (b *Banner) View() string { return b.Text }

// Msg is a message (a struct here: a named empty interface is P-105).
type Msg struct{ Text string }

// NewMsg returns a message.
func NewMsg(text string) *Msg { return &Msg{Text: text} }

// Cmd is a defined func type, as tea.Cmd: a nil Cmd means "no command".
type Cmd func() *Msg

// Program is the shape of tea.Model: a method that returns a defined func type, and one that returns the program itself with a command.
type Program interface {
	Init() Cmd
	Update(msg *Msg) (Program, Cmd)
	Show() string
}

// Quit is a command function that returns a message that may be nil in Go's eyes (tea.Quit returns a Msg).
func Quit() *Msg { return &Msg{Text: "quit"} }

// Drive runs a program: Init, then each message through Update; every command that is not nil is called and its message is shown.
func Drive(p Program, msgs ...*Msg) string {
	out := ""
	run := func(c Cmd) {
		if c == nil {
			out += "<nil> "
			return
		}
		out += "cmd:" + c().Text + " "
	}
	run(p.Init())
	for _, m := range msgs {
		next, c := p.Update(m)
		p = next
		run(c)
	}
	return out + p.Show()
}
