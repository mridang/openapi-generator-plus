defmodule PetstoreClient.PaginatorTest do
  use ExUnit.Case, async: true
  alias __MODULE__.CountingAuthenticator
  alias PetstoreClient.RawServer

  defmodule CountingAuthenticator do
    use PetstoreClient.Auth.BaseAuthenticator

    defstruct [:counter]

    @impl true
    def host(%__MODULE__{}), do: "http://retry.invalid"

    @impl true
    def auth_headers(%__MODULE__{counter: counter}) do
      count = Agent.get_and_update(counter, fn n -> {n + 1, n + 1} end)
      %{"X-Attempt" => "n#{count}"}
    end
  end

  defp request_headers(head) do
    head
    |> String.split("\r\n")
    |> Enum.drop(1)
    |> Enum.take_while(&(&1 != ""))
    |> Map.new(fn line ->
      [name, value] = String.split(line, ":", parts: 2)
      {String.downcase(name), String.trim(value)}
    end)
  end

  defp parsed_request(head) do
    [line | _] = String.split(head, "\r\n")
    [_method, target, _version] = String.split(line, " ")
    uri = URI.parse(target)
    %{path: uri.path, query: URI.decode_query(uri.query || ""), headers: request_headers(head)}
  end

  defp ok(body, headers \\ []), do: {200, body, headers, 0}
  defp reply(status, body, headers \\ [], delay \\ 0), do: {status, body, headers, delay}

  # A server whose answer depends on the request and on how many it has had. `handler` gets the
  # parsed request and the number of the request, and returns `ok/2` or `reply/4`. A reply with a
  # delay waits for it, and tells the test when the client dropped the connection instead.
  defp paged_server(handler) do
    RawServer.start(fn server, socket, hit, head ->
      {status, body, headers, delay} = handler.(parsed_request(head), hit)

      if delay > 0 and match?({:error, :closed}, :gen_tcp.recv(socket, 0, delay)) do
        send(server.owner, :client_gone)
      else
        lines =
          ["Content-Type: application/json", "Content-Length: #{byte_size(body)}"]
          |> Enum.concat(headers)
          |> Enum.map_join("", &(&1 <> "\r\n"))

        :gen_tcp.send(
          socket,
          "HTTP/1.1 #{status} Test\r\n" <> lines <> "Connection: close\r\n\r\n" <> body
        )
      end
    end)
  end

  defp seen(server), do: server |> RawServer.heads() |> Enum.map(&parsed_request/1)
  defp seen_param(server, name), do: server |> seen() |> Enum.map(& &1.query[name])

  defp pet_json(name), do: ~s({"id":1,"name":"#{name}","photoUrls":[]})

  defp catalog_body(page, size, pages) do
    items = Enum.map_join(0..(size - 1)//1, ",", fn index -> pet_json("p#{page}-#{index}") end)
    next = if page + 1 < pages, do: ~s(,"next_cursor":"c#{page + 1}"), else: ""
    ~s({"items":[#{items}]#{next}})
  end

  defp catalog_page(request) do
    case request.query["cursor"] do
      nil -> 0
      "c" <> number -> String.to_integer(number)
    end
  end

  defp catalog_server(pages, size) do
    paged_server(fn request, _hit -> ok(catalog_body(catalog_page(request), size, pages)) end)
  end

  # A feed page: one pet and a Link header that names the next page, or none on the last.
  defp feed_server(pages) do
    paged_server(fn request, _hit ->
      index = String.to_integer(request.query["page"] || "0")
      host = request.headers["host"]

      link =
        if index + 1 < pages,
          do: ["Link: <http://#{host}/pet/feed?page=#{index + 1}&secret=s3>; rel=\"next\""],
          else: []

      ok("[" <> pet_json("f#{index}") <> "]", link)
    end)
  end

  defp pet_api(
         server,
         transport \\ [max_retries: 0],
         default_headers \\ %{},
         authenticator \\ nil
       ) do
    config =
      PetstoreClient.Configuration.new(
        base_url: RawServer.url(server, ""),
        default_headers: default_headers
      )

    client = PetstoreClient.DefaultApiClient.new(PetstoreClient.TransportOptions.new(transport))
    PetstoreClient.Api.PetApi.new(client, config, authenticator)
  end

  # Reads a paginator to its end or to its first error: the names delivered, and the error or nil.
  defp read_names(paginator) do
    {:ok, agent} = Agent.start_link(fn -> [] end)

    error =
      try do
        Enum.each(paginator, fn pet -> Agent.update(agent, &[pet.name | &1]) end)
        nil
      rescue
        error -> error
      end

    {Agent.get(agent, &Enum.reverse/1), error}
  end

  defp names_of(paginator) do
    {names, nil} = read_names(paginator)
    names
  end

  # Five pets in total, p0 to p4. The offset and page servers answer pages of two; the page server
  # sets has_more on every page, so only an empty page ends it.
  defp pet_range(from, to),
    do: Enum.map_join(from..(to - 1)//1, ",", fn index -> pet_json("p#{index}") end)

  defp offset_server do
    paged_server(fn request, _hit ->
      from = min(String.to_integer(request.query["offset"] || "0"), 5)
      ok(~s({"items":[#{pet_range(from, min(from + 2, 5))}]}))
    end)
  end

  defp page_number_server do
    paged_server(fn request, _hit ->
      from = min((String.to_integer(request.query["page"] || "1") - 1) * 2, 5)
      ok(~s({"items":[#{pet_range(from, min(from + 2, 5))}],"has_more":true}))
    end)
  end

  defp after_server do
    paged_server(fn request, _hit ->
      from =
        case request.query["starting_after"] do
          nil -> 0
          "p" <> number -> String.to_integer(number) + 1
        end

      to = min(from + 2, 5)
      ok(~s({"data":[#{pet_range(from, to)}],"has_more":#{to < 5},"last_id":"p#{to - 1}"}))
    end)
  end

  # Three pets, one to a page, each page with the URL of the next one in its body.
  defp next_url_server(pages) do
    paged_server(fn request, _hit ->
      index = String.to_integer(request.query["p"] || "0")
      host = request.headers["host"]

      next =
        if index + 1 < pages,
          do: ~s(,"next_url":"http://#{host}/pet/next?p=#{index + 1}"),
          else: ""

      ok(~s({"items":[#{pet_json("f#{index}")}]#{next}}))
    end)
  end

  defp wait_until(condition, tries \\ 250) do
    cond do
      condition.() ->
        :ok

      tries == 0 ->
        flunk("the condition was not met in time")

      true ->
        Process.sleep(20)
        wait_until(condition, tries - 1)
    end
  end

  @tag bhv: "pagination001"
  test "a paged operation reads no page until the first item or page is requested" do
    server = catalog_server(2, 2)
    paginator = server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_catalog_pages()

    assert %PetstoreClient.Paginator{} = paginator
    assert RawServer.hits(server) == 0, "the function sends nothing"

    _items = PetstoreClient.Paginator.items(paginator)
    _pages = PetstoreClient.Paginator.pages(paginator)
    assert RawServer.hits(server) == 0, "getting a view sends nothing"

    assert [%{name: "p0-0"}] = Enum.take(paginator, 1)
    assert RawServer.hits(server) == 1, "the first read sends the first request"
  end

  @tag bhv: "pagination002"
  test "a token cursor operation yields every item of every page in order sending each next cursor" do
    server = catalog_server(3, 2)

    assert names_of(server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_catalog_pages()) ==
             ["p0-0", "p0-1", "p1-0", "p1-1", "p2-0", "p2-1"]

    assert seen_param(server, "cursor") == [nil, "c1", "c2"]
  end

  @tag bhv: "pagination003"
  test "the next request is sent only when the consumer asks for more items" do
    server = catalog_server(3, 2)
    paginator = server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_catalog_pages()

    delivered =
      paginator
      |> PetstoreClient.Paginator.items()
      |> Enum.map(fn pet -> {pet.name, RawServer.hits(server)} end)

    assert delivered == [
             {"p0-0", 1},
             {"p0-1", 1},
             {"p1-0", 2},
             {"p1-1", 2},
             {"p2-0", 3},
             {"p2-1", 3}
           ]
  end

  @tag bhv: "pagination004"
  test "an offset and limit operation advances the offset by the items received and ends on an empty page" do
    server = offset_server()

    assert names_of(server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_offsets_pages()) ==
             ["p0", "p1", "p2", "p3", "p4"]

    assert seen_param(server, "offset") == [nil, "2", "4", "5"]
  end

  @tag bhv: "pagination005"
  test "a page number operation starts at the supplied page and increments it" do
    server = page_number_server()

    assert names_of(
             server
             |> pet_api()
             |> PetstoreClient.Api.PetApi.list_pet_page_numbers_pages()
           ) == ["p0", "p1", "p2", "p3", "p4"]

    assert seen_param(server, "page") == [nil, "2", "3", "4"]
  end

  @tag bhv: "pagination006"
  test "an id cursor operation ends when has more is false" do
    server = after_server()

    assert names_of(server |> pet_api() |> PetstoreClient.Api.PetApi.list_pets_after_pages()) == [
             "p0",
             "p1",
             "p2",
             "p3",
             "p4"
           ]

    assert seen_param(server, "starting_after") == [nil, "p1", "p3"]
    assert RawServer.hits(server) == 3
  end

  @tag bhv: "pagination007"
  test "a Link header operation follows rel next and ends when it is absent" do
    server = feed_server(3)

    assert names_of(server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_feed_pages()) == [
             "f0",
             "f1",
             "f2"
           ]

    assert seen_param(server, "page") == [nil, "1", "2"]
    assert server |> seen() |> Enum.at(2) |> Map.get(:path) == "/pet/feed"
  end

  @tag bhv: "pagination008"
  test "a Link next URL on another origin is refused and no credentials are sent to it" do
    elsewhere = paged_server(fn _request, _hit -> ok("[" <> pet_json("stolen") <> "]") end)

    origin =
      paged_server(fn _request, _hit ->
        ok("[" <> pet_json("f0") <> "]", [
          "Link: <#{RawServer.url(elsewhere, "/pet/feed?page=1")}>; rel=\"next\""
        ])
      end)

    api = pet_api(origin, [max_retries: 0], %{"Authorization" => "Bearer secret"})
    {names, error} = api |> PetstoreClient.Api.PetApi.list_pet_feed_pages() |> read_names()

    assert names == ["f0"], "the page before the foreign link is delivered"
    assert %PetstoreClient.Errors.PaginationException{} = error
    refute error.message =~ "page=1", "the message holds no query"
    assert [first] = seen(origin)
    assert PetstoreClient.ResponseHeaders.get(first.headers, "authorization") == "Bearer secret"
    assert RawServer.hits(elsewhere) == 0, "nothing was sent to the other origin"
  end

  @tag bhv: "pagination009"
  test "an empty page with a next cursor continues and an absent null or empty cursor ends iteration" do
    for ending <- ["", ~s(,"next_cursor":null), ~s(,"next_cursor":"")] do
      server =
        paged_server(fn request, _hit ->
          if request.query["cursor"] == nil,
            do: ok(~s({"items":[],"next_cursor":"c1"})),
            else: ok(~s({"items":[#{pet_json("only")}]#{ending}}))
        end)

      assert names_of(server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_catalog_pages()) ==
               ["only"],
             ending

      assert RawServer.hits(server) == 2, "the empty page continued and the end ended: #{ending}"
    end
  end

  @tag bhv: "pagination010"
  test "pages yield one page per response with its items status headers body and next cursor" do
    server =
      paged_server(fn request, _hit ->
        page = catalog_page(request)
        ok(catalog_body(page, 2, 2), ["X-Page: #{page}"])
      end)

    [first, second] =
      server
      |> pet_api()
      |> PetstoreClient.Api.PetApi.list_pet_catalog_pages()
      |> PetstoreClient.Paginator.pages()
      |> Enum.to_list()

    assert Enum.map(first.items, & &1.name) == ["p0-0", "p0-1"]
    assert first.result.status_code == 200
    assert PetstoreClient.ResponseHeaders.get(first.result.headers, "x-page") == "0"
    assert PetstoreClient.ResponseHeaders.get(second.result.headers, "x-page") == "1"
    assert %PetstoreClient.Models.PetCatalogPage{} = first.result.data
    assert first.next_cursor == "c1"
    assert second.next_cursor == nil
  end

  @tag bhv: "pagination011"
  test "the cursor passed to the paged method is the starting position and the first request sends it" do
    server = catalog_server(3, 1)

    paginator =
      server
      |> pet_api()
      |> PetstoreClient.Api.PetApi.list_pet_catalog_pages(
        %PetstoreClient.Api.Options.ListPetCatalogOptions{cursor: "c1"}
      )

    assert names_of(paginator) == ["p1-0", "p2-0"]
    assert hd(seen_param(server, "cursor")) == "c1"
  end

  @tag bhv: "pagination012"
  test "resuming with the next cursor of a page continues with the following page" do
    server = catalog_server(3, 1)
    api = pet_api(server)

    [first | _rest] =
      api
      |> PetstoreClient.Api.PetApi.list_pet_catalog_pages()
      |> PetstoreClient.Paginator.pages()
      |> Enum.take(1)

    assert first.next_cursor == "c1"

    assert names_of(
             PetstoreClient.Api.PetApi.list_pet_catalog_pages(
               api,
               %PetstoreClient.Api.Options.ListPetCatalogOptions{cursor: first.next_cursor}
             )
           ) == ["p1-0", "p2-0"]
  end

  @tag bhv: "pagination013"
  test "every other parameter including the page size is repeated unchanged on each page request" do
    server = catalog_server(3, 1)

    options = %PetstoreClient.Api.Options.ListPetCatalogOptions{
      limit: 1,
      headers: %{"X-Keep" => "yes"}
    }

    names_of(server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_catalog_pages(options))

    requests = seen(server)
    assert length(requests) == 3

    for request <- requests do
      assert request.query["limit"] == "1"
      assert request.headers["x-keep"] == "yes"
    end

    assert seen_param(server, "cursor") == [nil, "c1", "c2"]
  end

  @tag bhv: "pagination014"
  test "a repeated cursor or an offset that does not advance raises a pagination error not a loop" do
    server =
      paged_server(fn _request, hit ->
        ok(~s({"items":[#{pet_json("p#{hit}")}],"next_cursor":"c1"}))
      end)

    {names, error} =
      server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_catalog_pages() |> read_names()

    assert names == ["p1", "p2"], "the page that repeated the cursor is still delivered"
    assert %PetstoreClient.Errors.PaginationException{request_path: "/pet/catalog"} = error
    assert RawServer.hits(server) == 2, "nothing was asked for after the repeat"
  end

  @tag bhv: "pagination015"
  test "an error on a later page is raised after the earlier items are delivered and ends iteration" do
    server =
      paged_server(fn request, _hit ->
        if request.query["cursor"] == nil, do: ok(catalog_body(0, 2, 3)), else: reply(404, "{}")
      end)

    {names, error} =
      server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_catalog_pages() |> read_names()

    assert names == ["p0-0", "p0-1"]
    assert %PetstoreClient.Errors.NotFoundException{status_code: 404} = error
    assert RawServer.hits(server) == 2
  end

  @tag bhv: "pagination016"
  test "a 503 on the second page is retried under the retry rules and iteration continues" do
    server =
      paged_server(fn request, hit ->
        if hit == 2,
          do: reply(503, "{}", ["Retry-After: 0"]),
          else: ok(catalog_body(catalog_page(request), 1, 2))
      end)

    assert names_of(
             server
             |> pet_api(max_retries: 2)
             |> PetstoreClient.Api.PetApi.list_pet_catalog_pages()
           ) == ["p0-0", "p1-0"]

    assert seen_param(server, "cursor") == [nil, "c1", "c1"]
  end

  @tag bhv: "pagination017"
  test "the per call timeout headers and retry count apply to each page request" do
    server =
      paged_server(fn request, hit ->
        if rem(hit, 2) == 1,
          do: reply(503, "{}", ["Retry-After: 0"]),
          else: ok(catalog_body(catalog_page(request), 1, 2))
      end)

    options = %PetstoreClient.Api.Options.ListPetCatalogOptions{
      max_retries: 1,
      headers: %{"X-Trace" => "t1"}
    }

    names_of(server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_catalog_pages(options))

    requests = seen(server)
    assert length(requests) == 4, "each page was tried twice: one try and one retry"
    assert Enum.all?(requests, &(&1.headers["x-trace"] == "t1"))

    slow =
      paged_server(fn request, _hit ->
        if request.query["cursor"] == nil,
          do: ok(catalog_body(0, 1, 2)),
          else: reply(200, catalog_body(1, 1, 2), [], 1500)
      end)

    {names, error} =
      slow
      |> pet_api()
      |> PetstoreClient.Api.PetApi.list_pet_catalog_pages(
        %PetstoreClient.Api.Options.ListPetCatalogOptions{timeout: 300}
      )
      |> read_names()

    assert names == ["p0-0"], "the first page answers within its own budget"
    assert %PetstoreClient.Errors.NetworkTimeoutException{} = error
  end

  @tag bhv: "pagination018"
  test "stopping early sends no further request and leaves nothing to close" do
    server = catalog_server(3, 2)
    api = pet_api(server)

    assert [%{name: "p0-0"}] =
             api |> PetstoreClient.Api.PetApi.list_pet_catalog_pages() |> Enum.take(1)

    assert RawServer.hits(server) == 1

    assert [_one, _two] =
             api |> PetstoreClient.Api.PetApi.list_pet_catalog_pages() |> Enum.take(2)

    assert RawServer.hits(server) == 2, "taking two items read exactly one more page"

    refute function_exported?(PetstoreClient.Paginator, :close, 1)
  end

  @tag bhv: "pagination019"
  test "cancelling mid iteration aborts the in flight page request and is not a timeout" do
    server =
      paged_server(fn request, _hit ->
        if request.query["cursor"] == nil,
          do: ok(catalog_body(0, 1, 2)),
          else: reply(200, catalog_body(1, 1, 2), [], 8000)
      end)

    api = pet_api(server, max_retries: 0, timeout: 20_000)

    task =
      Task.async(fn ->
        api |> PetstoreClient.Api.PetApi.list_pet_catalog_pages() |> Enum.to_list()
      end)

    wait_until(fn -> RawServer.hits(server) == 2 end)

    assert Task.shutdown(task, :brutal_kill) == nil,
           "the cancelled iteration stopped without a result or an error"

    assert_receive :client_gone, 5_000
  end

  @tag bhv: "pagination020"
  test "iterating a second time starts again from the starting position" do
    server = catalog_server(2, 2)
    paginator = server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_catalog_pages()

    first = names_of(paginator)
    second = names_of(paginator)

    assert first == second
    assert RawServer.hits(server) == 4, "the second loop read both pages again"
    assert seen_param(server, "cursor") == [nil, "c1", nil, "c1"]
  end

  @tag bhv: "pagination021"
  test "a page that does not decode fails with a serialization error after the earlier items" do
    server =
      paged_server(fn _request, hit ->
        if hit == 1,
          do: ok(catalog_body(0, 1, 2)),
          else: ok(~s({"items":[{"id":"not a number","name":"x","photoUrls":[]}]}))
      end)

    {names, error} =
      server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_catalog_pages() |> read_names()

    assert names == ["p0-0"]
    assert %PetstoreClient.Errors.SerializationException{} = error
  end

  @tag bhv: "pagination022"
  test "a refreshed credential is used for the next page" do
    server = catalog_server(3, 1)
    {:ok, counter} = Agent.start_link(fn -> 0 end)
    authenticator = %CountingAuthenticator{counter: counter}

    names_of(
      server
      |> pet_api([max_retries: 0], %{}, authenticator)
      |> PetstoreClient.Api.PetApi.list_pet_catalog_pages()
    )

    attempts = server |> seen() |> Enum.map(fn request -> request.headers["x-attempt"] end)
    assert length(attempts) == 3
    assert attempts == Enum.uniq(attempts), "each page request rebuilt its authentication headers"
    assert hd(attempts) == "n1"
  end

  @tag bhv: "pagination023"
  test "an error from a Link driven page request carries the path without the query" do
    server =
      paged_server(fn request, _hit ->
        if request.query["page"] != nil,
          do: reply(500, "{}"),
          else:
            ok("[" <> pet_json("f0") <> "]", ["Link: </pet/feed?page=1&secret=s3>; rel=\"next\""])
      end)

    {names, error} =
      server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_feed_pages() |> read_names()

    assert names == ["f0"]
    assert %PetstoreClient.Errors.InternalServerErrorException{status_code: 500} = error
    assert error.request_path == "/pet/feed"
    refute Exception.message(error) =~ "s3"
  end

  defp pages_functions(module) do
    {:module, ^module} = Code.ensure_loaded(module)
    functions = module.__info__(:functions)

    {functions,
     functions
     |> Enum.map(&elem(&1, 0))
     |> Enum.uniq()
     |> Enum.filter(&String.ends_with?(Atom.to_string(&1), "_pages"))
     |> Enum.sort()}
  end

  @tag bhv: "pagination024"
  test "an operation with two candidate cursors, two array properties, a non-GET method or several 2xx bodies gets no paged method" do
    {functions, paged} = pages_functions(PetstoreClient.Api.PetApi)

    assert paged == [
             :list_pet_catalog_pages,
             :list_pet_events_pages,
             :list_pet_feed_pages,
             :list_pet_next_url_pages,
             :list_pet_notes_pages,
             :list_pet_offsets_pages,
             :list_pet_page_numbers_pages,
             :list_pets_after_pages,
             :search_pets_by_owner_pages
           ]

    assert Keyword.has_key?(functions, :list_pet_matches),
           "the ambiguous operation keeps its plain function"
  end

  @tag bhv: "pagination025"
  test "a paged method has the same parameters in the same order as the base method" do
    {functions, paged} = pages_functions(PetstoreClient.Api.PetApi)

    for pages <- paged, {^pages, arity} <- functions do
      base = pages |> Atom.to_string() |> String.replace_suffix("_pages", "") |> String.to_atom()
      assert {base, arity} in functions, "no #{base}/#{arity} beside #{pages}/#{arity}"
    end

    server = catalog_server(1, 1)

    assert {:ok, %PetstoreClient.Models.PetCatalogPage{}} =
             server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_catalog()
  end

  @tag bhv: "pagination026"
  test "the generator option overrides inference and can switch an operation or the feature off" do
    {functions, paged} = pages_functions(PetstoreClient.Api.PetApi)

    assert :list_pet_events_pages in paged, "an operation the option names is paged"
    refute :list_pet_archive_pages in paged, "an operation the option sets to none is not"
    assert Keyword.has_key?(functions, :list_pet_archive), "its plain function remains"
  end

  @tag bhv: "pagination027"
  test "headers and options given to the paged method are sent on every page request" do
    server = feed_server(3)

    options = %PetstoreClient.Api.Options.ListPetFeedOptions{
      limit: 1,
      headers: %{"X-Keep" => "yes"}
    }

    names_of(server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_feed_pages(options))

    requests = seen(server)
    assert length(requests) == 3
    assert Enum.all?(requests, &(&1.headers["x-keep"] == "yes"))
    assert hd(requests).query["limit"] == "1", "the first page carries the page size"
  end

  @tag bhv: "pagination028"
  test "the next pages cursor comes from the accepted response never from a retried attempt" do
    server =
      paged_server(fn request, hit ->
        if hit == 1,
          do: reply(503, ~s({"items":[],"next_cursor":"WRONG"}), ["Retry-After: 0"]),
          else: ok(catalog_body(if(request.query["cursor"] == nil, do: 0, else: 1), 1, 2))
      end)

    assert names_of(
             server
             |> pet_api(max_retries: 2)
             |> PetstoreClient.Api.PetApi.list_pet_catalog_pages()
           ) == ["p0-0", "p1-0"]

    assert seen_param(server, "cursor") == [nil, nil, "c1"]
  end

  @tag bhv: "pagination029"
  test "a next URL in the body is followed and a next URL on another origin is refused" do
    server = next_url_server(3)

    assert names_of(server |> pet_api() |> PetstoreClient.Api.PetApi.list_pet_next_url_pages()) ==
             ["f0", "f1", "f2"]

    assert seen_param(server, "p") == [nil, "1", "2"]

    elsewhere = paged_server(fn _request, _hit -> ok(~s({"items":[#{pet_json("stolen")}]})) end)

    origin =
      paged_server(fn _request, _hit ->
        ok(
          ~s({"items":[#{pet_json("f0")}],"next_url":"#{RawServer.url(elsewhere, "/pet/next?p=1")}"})
        )
      end)

    api = pet_api(origin, [max_retries: 0], %{"Authorization" => "Bearer secret"})

    assert {["f0"], error} =
             api |> PetstoreClient.Api.PetApi.list_pet_next_url_pages() |> read_names()

    assert %PetstoreClient.Errors.PaginationException{} = error
    refute Exception.message(error) =~ "p=1", "the message holds no query"
    assert RawServer.hits(elsewhere) == 0, "nothing was sent to the other origin"
  end

  @tag bhv: "pagination030"
  test "a vendor extension on an operation is read as a hint and the override option wins over it" do
    {_functions, paged} = pages_functions(PetstoreClient.Api.PetApi)

    assert :list_pet_notes_pages in paged,
           "the operation whose names are no known cursor is paged by its hint"
  end

  @tag bhv: "pagination031"
  test "a repeated cursor failure is a pagination error and is not a network error or an API error" do
    server = paged_server(fn _request, _hit -> ok(~s({"items":[],"next_cursor":"c1"})) end)

    {[], error} =
      server
      |> pet_api()
      |> PetstoreClient.Api.PetApi.list_pet_catalog_pages(
        %PetstoreClient.Api.Options.ListPetCatalogOptions{cursor: "c1"}
      )
      |> read_names()

    assert %PetstoreClient.Errors.PaginationException{} = error
    refute PetstoreClient.Errors.NetworkException.network_error?(error)
    refute PetstoreClient.Errors.ApiException.api_error?(error)
    assert PetstoreClient.Errors.OpenAPIException.open_api_error?(error)
    assert PetstoreClient.Errors.PaginationException in PetstoreClient.errors()
  end

  @tag bhv: "pagination032"
  test "an operation that is streamed is never also given a paged method" do
    {functions, paged} = pages_functions(PetstoreClient.Api.StoreApi)

    assert paged == []
    assert Keyword.has_key?(functions, :export_orders_stream)
  end

  @tag bhv: "pagination033"
  test "a Link header on several lines is read whole and a rel next on the second line is followed" do
    test_pid = self()

    fetch = fn url ->
      send(test_pid, {:asked, url})

      links =
        if is_nil(url),
          do: %{"link" => [~s(</items?page=0>; rel="prev"), ~s(</items?page=2>; rel="next")]},
          else: %{}

      {:ok,
       %PetstoreClient.ApiResult{
         status_code: 200,
         data: [url || "first"],
         headers: PetstoreClient.ResponseHeaders.new(links)
       }}
    end

    pages = PetstoreClient.Paginator.of_link("http://localhost/items", fetch, & &1, "/items")

    assert pages |> PetstoreClient.Paginator.items() |> Enum.to_list() == [
             "first",
             "http://localhost/items?page=2"
           ]
  end

  @tag bhv: "pagination034"
  test "an empty or blank next URL in the body ends the list after one request" do
    for next <- ["", "  "] do
      test_pid = self()

      fetch = fn url ->
        send(test_pid, {:asked, url})
        {:ok, %PetstoreClient.ApiResult{status_code: 200, data: ["i0"]}}
      end

      pages =
        PetstoreClient.Paginator.of_next_url(
          "http://localhost/items",
          fetch,
          & &1,
          fn _body -> next end,
          "/items"
        )

      assert pages |> PetstoreClient.Paginator.items() |> Enum.to_list() == ["i0"]
      assert_received {:asked, nil}
      refute_received {:asked, _}
    end
  end

  @tag bhv: "pagination035"
  test "white space around a next link is trimmed, line breaks included" do
    test_pid = self()

    fetch = fn url ->
      send(test_pid, {:asked, url})
      {:ok, %PetstoreClient.ApiResult{status_code: 200, data: [url || "first"]}}
    end

    next = fn body -> if body == ["first"], do: " \r\n/items?page=2\n ", else: nil end

    pages =
      PetstoreClient.Paginator.of_next_url("http://localhost/items", fetch, & &1, next, "/items")

    assert pages |> PetstoreClient.Paginator.items() |> Enum.to_list() ==
             ["first", "http://localhost/items?page=2"]
  end

  @tag bhv: "langelixir115"
  test "the first rel parameter of a link names its relations even when it is empty" do
    fetch = fn url ->
      links =
        if is_nil(url), do: %{"link" => [~s(</items?page=2>; rel=""; rel="next")]}, else: %{}

      {:ok,
       %PetstoreClient.ApiResult{
         status_code: 200,
         data: [url || "first"],
         headers: PetstoreClient.ResponseHeaders.new(links)
       }}
    end

    pages = PetstoreClient.Paginator.of_link("http://localhost/items", fetch, & &1, "/items")

    assert pages |> PetstoreClient.Paginator.items() |> Enum.to_list() == ["first"]
  end

  @tag bhv: "langelixir116"
  test "the relations of a link are split on any white space" do
    fetch = fn url ->
      links =
        if is_nil(url), do: %{"link" => [~s(</items?page=2>; rel="prev\r\nnext")]}, else: %{}

      {:ok,
       %PetstoreClient.ApiResult{
         status_code: 200,
         data: [url || "first"],
         headers: PetstoreClient.ResponseHeaders.new(links)
       }}
    end

    pages = PetstoreClient.Paginator.of_link("http://localhost/items", fetch, & &1, "/items")

    assert pages |> PetstoreClient.Paginator.items() |> Enum.to_list() ==
             ["first", "http://localhost/items?page=2"]
  end
end
