defmodule PetstoreClient.MixProject do
  use Mix.Project

  def project do
    [
      app: :petstore_client,
      version: "2.4.1",
      elixir: "~> 1.17",
      start_permanent: Mix.env() == :prod,
      deps: deps(),
      package: package(),
      docs: docs(),
      source_url: "https://example.com/acme/petstore-client",
      homepage_url: "https://example.com/petstore",
      test_coverage: [tool: ExCoveralls],
      dialyzer: [
        plt_add_apps: [:mix, :ex_unit],
        plt_core_path: "_build/#{Mix.env()}",
        flags: [
          :error_handling,
          :extra_return,
          :missing_return,
          :underspecs,
          :unknown,
          :unmatched_returns
        ]
      ]
    ]
  end

  # Mix 1.19 moved `:preferred_cli_env` out of `def project` and into the
  # `def cli` callback; declaring it in `def project` is now a hard error.
  def cli do
    [
      preferred_envs: [
        coveralls: :test,
        "coveralls.detail": :test,
        "coveralls.post": :test,
        "coveralls.html": :test
      ]
    ]
  end

  defp package do
    [
      description:
        "A simplified Pet Store API for integration testing. Covers pets & owners, <admin> notes, \"quoted\" text, it's $USD and \#{x}. # A line that starts with a hash mark, which a comment reads as a marker. A line that closes *_/ early, and one that holds \"\"\" triple quotes.",
      licenses: ["Apache-2.0"],
      maintainers: ["Ada Lovelace", "Grace Hopper"],
      links: %{
        "Repository" => "https://example.com/acme/petstore-client",
        "Homepage" => "https://example.com/petstore",
        "Documentation" => "https://example.com/petstore/docs",
        "Issues" => "https://example.com/acme/petstore-client/issues"
      }
    ]
  end

  defp docs do
    [
      output: ".out/docs"
    ]
  end

  def application do
    [
      extra_applications: [:logger, :crypto]
    ]
  end

  defp deps do
    [
      {:req, "~> 0.5"},
      {:jason, "~> 1.4"},
      {:decimal, "~> 3.2"},
      {:brotli, "~> 0.3", only: :prod, optional: true},
      {:mime, "~> 2.0"},
      {:excoveralls, "~> 0.18", only: :test},
      {:junit_formatter, "~> 3.4", only: :test},
      {:credo, "~> 1.7", only: [:dev, :test], runtime: false},
      {:dialyxir, "~> 1.4", only: [:dev, :test], runtime: false},
      {:ex_doc, "~> 0.34", only: :dev, runtime: false},
      # The D220 round trip in test/object_serializer_test.exs draws its values from it.
      {:stream_data, "~> 1.1", only: :test},
      {:testcontainers, "~> 1.12", only: :test},
      # `fs` is a transitive dep of `testcontainers` (used only by the
      # `mix testcontainers.run`/`.test` helper task that we don't call).
      # On boot Mix auto-starts every runtime dep; `fs`'s OTP app callback
      # spawns an `inotifywait` port driver and logs `backend port not
      # found: :inotifywait` when the binary isn't installed (the stock
      # `elixir:1.19` Docker image doesn't ship `inotify-tools`).
      # `runtime: false` keeps the dep compiled (so `testcontainers`
      # links cleanly) but skips the OTP start — no inotifywait, no
      # warning, no apt-install. `override: true` is required because
      # `testcontainers` declares `fs` itself.
      {:fs, "~> 8.6", only: :test, override: true, runtime: false},
      # The trace-context tests start the OpenTelemetry SDK themselves, with
      # a processor that exports finished spans to the test process.
      {:opentelemetry_api, "~> 1.4", only: :test},
      {:opentelemetry, "~> 1.5", only: :test, runtime: false},
      # The call hook recipe test records metrics through the experimental
      # metrics API and its SDK, which it starts itself.
      {:opentelemetry_api_experimental, "~> 0.5", only: :test},
      {:opentelemetry_experimental, "~> 0.5", only: :test, runtime: false}
    ]
  end
end
