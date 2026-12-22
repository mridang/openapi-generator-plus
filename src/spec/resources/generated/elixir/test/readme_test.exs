defmodule PetstoreClient.ReadmeTest do
  use ExUnit.Case, async: true

  @tag bhv: "mocking009"
  test "the README has a Testing your code section that names the interfaces and shows a fake" do
    readme = File.read!("README.md")
    [_, rest] = String.split(readme, "### Testing your code", parts: 2)
    [section | _] = String.split(rest, "\n### ", parts: 2)

    assert section =~ "PetstoreClient.Api.AdoptionsApiBehaviour"
    assert section =~ "PetstoreClient.ClientBehaviour"
    assert section =~ "@behaviour"
  end

  @tag bhv: "metadata001"
  test "the README carries an API information section with the spec metadata" do
    assert File.read!("README.md") =~ "\n## API information\n"

    for name <- ["`offset`", "`page`", "`has_more`", "`next_url`"] do
      assert File.read!("README.md") =~ name
    end
  end

  # Every fence of a markdown file whose info string starts with the word elixir, as the
  # info string and the body; the bodies of other fences are skipped.
  defp elixir_fences(text) do
    ~r/^```(elixir(?: [^\n]*)?)\n(.*?)^```/ms
    |> Regex.scan(text)
    |> Enum.map(fn [_, info, body] -> {info, body} end)
  end

  @tag bhv: "langswift086"
  test "a generated SDK ships a quickstart example that builds a client and calls one operation" do
    quickstart = File.read!("examples/quickstart.ex")

    assert quickstart =~ "PetstoreClient.Client.with_token(host, token)"
    assert quickstart =~ "PetstoreClient.Api.DocumentsApi.search_documents(client.documents)"
    assert quickstart =~ "PetstoreClient.Client.close(client)"
  end

  @tag bhv: "langswift087"
  test "the quickstart reads the host and token from the environment and holds no literal credential" do
    quickstart = File.read!("examples/quickstart.ex")
    readme = File.read!("README.md")

    for name <- ["SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL", "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"] do
      assert quickstart =~ "System.fetch_env!(\"#{name}\")"
      assert readme =~ name
    end

    refute quickstart =~ "your-token"
  end

  @tag bhv: "langswift088"
  test "the README usage fence and the quickstart hold the same statements line for line" do
    quickstart = File.read!("examples/quickstart.ex")
    [_, rest] = String.split(File.read!("README.md"), "\n## Usage\n", parts: 2)
    [section | _] = String.split(rest, "\n## ", parts: 2)
    [{_, body} | _] = elixir_fences(section)

    lines = body |> String.split("\n") |> Enum.map(&String.trim/1) |> Enum.reject(&(&1 == ""))

    Enum.reduce(lines, 0, fn line, position ->
      {found, length} =
        :binary.match(quickstart, line, scope: {position, byte_size(quickstart) - position})

      found + length
    end)
  end

  @tag bhv: "langswift089"
  test "every fence in the README and SKILLS tagged with the SDK language declares its kind" do
    for name <- ["README.md", "SKILLS.md"], {info, _} <- elixir_fences(File.read!(name)) do
      assert info in ["elixir file", "elixir statements"], "#{name}: #{info}"
    end
  end

  @tag bhv: "langswift090"
  test "no fence tagged with the SDK language holds a placeholder line" do
    for name <- ["README.md", "SKILLS.md"],
        {_, body} <- elixir_fences(File.read!(name)),
        line <- String.split(body, "\n") do
      trimmed = String.trim(line)

      refute trimmed in ["...", "# ..."], "#{name}: #{line}"

      refute String.starts_with?(trimmed, "<") and String.ends_with?(trimmed, ">"),
             "#{name}: #{line}"

      refute line =~ ~r/(?<!\()%[\w.]*Models\.\w+\{\}(?! =)/, "#{name}: #{line}"
    end
  end

  @tag bhv: "langswift091"
  test "the SDK Makefile has an examples target that builds every file under examples" do
    makefile = File.read!("Makefile")

    assert makefile =~ "\nexamples: install\n"
    assert makefile =~ "\nexamples-run: examples\n"
    assert makefile =~ "elixirc --warnings-as-errors"
  end
end
