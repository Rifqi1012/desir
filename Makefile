.PHONY: build doctor bindings install run logs test lint

build doctor bindings install run logs test lint:
	@sh ./scripts/cli.sh "$@"
