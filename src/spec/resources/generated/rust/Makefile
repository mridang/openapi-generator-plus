.PHONY: all install build test lint format analyze audit docs clean examples examples-run

all: build

install:
	cargo fetch

format:
	cargo fmt

lint:
	cargo fmt -- --check
	cargo clippy --all-targets --all-features -- -D warnings

analyze:
	cargo clippy --all-targets --all-features -- -D warnings

audit:
	cargo deny check

build:
	cargo build

test:
	cargo llvm-cov nextest --all-features --cobertura --output-path .out/coverage.xml --profile ci

docs:
	RUSTDOCFLAGS="-D warnings" cargo doc --no-deps --target-dir .out/cargo-doc
	rm -rf .out/docs
	cp -r .out/cargo-doc/doc .out/docs

clean:
	cargo clean

# Builds every program under examples/ as a cargo example target.
examples:
	cargo build --examples

examples-run: examples
	SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL="$(API_BASE_URL)" SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN=placeholder cargo run --example quickstart
