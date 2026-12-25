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

  @tag bhv: "readme001"
  test "the README names the environment variable of every credential" do
    readme = File.read!("README.md")

    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_USERNAME`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_PASSWORD`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_ID`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_SECRET`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_REDIRECT_URI`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_ID`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_SECRET`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_HEADER_API_KEY`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_QUERY_API_KEY`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_API_KEY`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_USERNAME`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_PASSWORD`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_BROWSER_AUTH_CLIENT_ID`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_DEVICE_AUTH_CLIENT_ID`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_INTERNAL_API_KEY_API_KEY`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_ID`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_SECRET`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_USERNAME`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_PASSWORD`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_ID`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_SECRET`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_ID`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_SECRET`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_USERNAME`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_PASSWORD`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_ID`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_SECRET`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_REDIRECT_URI`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_SERVICE_TOKEN_TOKEN`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_SESSION_COOKIE_API_KEY`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_ID`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_SECRET`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_REDIRECT_URI`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_ID`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_SECRET`"
    assert readme =~ "`SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_REDIRECT_URI`"
  end

  @tag bhv: "metadata001"
  test "the README carries an API information section with the spec metadata" do
    assert File.read!("README.md") =~ "\n## API information\n"

    for name <- ["`offset`", "`page`", "`has_more`", "`next_url`"] do
      assert File.read!("README.md") =~ name
    end
  end

  @tag bhv: "metadata040"
  test "the Makefile has the target names that every SDK shares" do
    makefile = File.read!("Makefile")

    for target <- ~w(install build test lint format analyze docs clean) do
      assert makefile =~ "\n#{target}:"
    end
  end

  @tag bhv: "options044"
  test "the README names the builder setter that rejects a SOCKS proxy" do
    readme = File.read!("README.md")

    assert readme =~ "The `proxy:` option of `TransportOptions.new/1` accepts only"
    refute readme =~ "TransportOptions.proxy()"
  end

  @tag bhv: "skills002"
  test "the skills guide documents the retries in its configuration section" do
    skills = File.read!("SKILLS.md")

    assert skills =~ ~r/## Configuration.*### Retries.*max_retries/s

    for name <- ["`offset`", "`page`", "`has_more`", "`next_url`"] do
      assert skills =~ name
    end
  end

  # Every fence of a markdown file whose info string starts with the word elixir, as the
  # info string and the body; the bodies of other fences are skipped.
  defp elixir_fences(text) do
    ~r/^```(elixir(?: [^\n]*)?)\n(.*?)^```/ms
    |> Regex.scan(text)
    |> Enum.map(fn [_, info, body] -> {info, body} end)
  end

  @tag bhv: "examples001"
  test "a generated SDK ships a quickstart example that builds a client and calls one operation" do
    quickstart = File.read!("examples/quickstart.ex")

    assert quickstart =~ "PetstoreClient.Client.with_token(host, token)"
    assert quickstart =~ "PetstoreClient.Api.DocumentsApi.search_documents(client.documents)"
    assert quickstart =~ "PetstoreClient.Client.close(client)"
  end

  @tag bhv: "examples002"
  test "the quickstart reads the host and token from the environment and holds no literal credential" do
    quickstart = File.read!("examples/quickstart.ex")
    readme = File.read!("README.md")

    for name <- ["SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL", "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"] do
      assert quickstart =~ "System.fetch_env!(\"#{name}\")"
      assert readme =~ name
    end

    refute quickstart =~ "your-token"
  end

  @tag bhv: "examples003"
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

  @tag bhv: "examples004"
  test "every fence in the README and SKILLS tagged with the SDK language declares its kind" do
    for name <- ["README.md", "SKILLS.md"], {info, _} <- elixir_fences(File.read!(name)) do
      assert info in ["elixir file", "elixir statements"], "#{name}: #{info}"
    end
  end

  @tag bhv: "examples005"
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

  @tag bhv: "examples006"
  test "the SDK makefile has an examples target that builds every file under examples" do
    makefile = File.read!("Makefile")

    assert makefile =~ "\nexamples: install\n"
    assert makefile =~ "\nexamples-run: examples\n"
    assert makefile =~ "elixirc --warnings-as-errors"
  end

  @tag bhv: "examples007"
  test "the reference has every operation and a call of each one that is not deprecated" do
    operations = Regex.scan(~r/^\| `\w+` \| `[A-Z]+ /m, File.read!("README.md"))
    [_ | sections] = String.split(File.read!("REFERENCE.md"), "\n### ")

    assert length(sections) == length(operations)

    for section <- sections do
      assert String.contains?(section, "\n```elixir file\n") !=
               String.contains?(section, "\nDeprecated: ")
    end
  end
end
