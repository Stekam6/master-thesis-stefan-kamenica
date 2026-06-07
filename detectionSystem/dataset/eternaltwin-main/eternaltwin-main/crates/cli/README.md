# `eternaltwin_cli`

## Usage

The `eternaltwin` CLI support multiple commands and can be used in different ways:
- `cargo run  --bin eternaltwin -- <command> <options>`
- `cargo eternaltwin <command> <options>`

Run `cargo eternaltwin --help` to print out the help and discover the available commands.

You can learn more about a specific command with `cargo eternaltwin <command> --help`

## Deprecated commands

Most commands that used `etwin_cli` are deprecated. Such as:
- `cargo run --package etwin_cli --bin etwin_cli -- hordes`
- `cargo run --package etwin_cli --bin etwin_cli -- dinoparc`
- `cargo run --package etwin_cli --bin etwin_cli -- dinorpg`
- `cargo run --package etwin_cli --bin etwin_cli -- twinoid`
Or also:
- `cargo eternaltwin dinoparc`
- `cargo eternaltwin dinorpg`
- `cargo eternaltwin twinoid`
