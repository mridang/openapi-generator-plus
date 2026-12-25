defmodule PetstoreClient.HeaderSelectorTest do
  use ExUnit.Case, async: true

  @tag bhv: "langelixir100"
  test "the helper modules are hidden from the documentation" do
    for module <- [
          PetstoreClient.HeaderSelector,
          PetstoreClient.ValueSerializer,
          PetstoreClient.EventStream
        ] do
      assert {:docs_v1, _, _, _, :hidden, _, _} = Code.fetch_docs(module)
    end
  end

  describe "json_mime?/1" do
    @tag bhv: "headers019"
    test "returns true for application json" do
      assert PetstoreClient.HeaderSelector.json_mime?("application/json") == true
    end

    @tag bhv: "headers020"
    test "returns true for application json with a charset" do
      assert PetstoreClient.HeaderSelector.json_mime?("application/json; charset=UTF-8") == true
    end

    @tag bhv: "headers021"
    test "returns true for APPLICATION JSON in any case" do
      assert PetstoreClient.HeaderSelector.json_mime?("APPLICATION/JSON") == true
    end

    @tag bhv: "headers022"
    test "returns true for vendor JSON types" do
      assert PetstoreClient.HeaderSelector.json_mime?("application/vnd.api+json") == true
      assert PetstoreClient.HeaderSelector.json_mime?("application/vnd.company+json") == true
      assert PetstoreClient.HeaderSelector.json_mime?("application/hal+json") == true
    end

    @tag bhv: "headers016"
    test "returns false for text html" do
      assert PetstoreClient.HeaderSelector.json_mime?("text/html") == false
    end

    @tag bhv: "headers013"
    test "returns false for application xml" do
      assert PetstoreClient.HeaderSelector.json_mime?("application/xml") == false
    end

    @tag bhv: "headers015"
    test "returns false for null" do
      assert PetstoreClient.HeaderSelector.json_mime?(nil) == false
    end

    @tag bhv: "headers014"
    test "returns false for empty string" do
      assert PetstoreClient.HeaderSelector.json_mime?("") == false
    end

    @tag bhv: "langelixir088"
    test "the header selector reports false for a plain text media type" do
      assert PetstoreClient.HeaderSelector.json_mime?("text/plain") == false
    end

    @tag bhv: "headers012"
    test "returns false for application octet stream" do
      assert PetstoreClient.HeaderSelector.json_mime?("application/octet-stream") == false
    end
  end

  describe "select_headers/3" do
    @tag bhv: "headers024"
    test "sets Accept header when accepts provided" do
      headers =
        PetstoreClient.HeaderSelector.select_headers(
          ["application/json"],
          "application/json",
          false
        )

      assert headers["Accept"] == "application/json"
    end

    @tag bhv: "headers004"
    test "does not set Accept header for empty accepts" do
      headers = PetstoreClient.HeaderSelector.select_headers([], "application/json", false)
      assert headers["Accept"] == nil
      refute Map.has_key?(headers, "Accept")
    end

    @tag bhv: "headers027"
    test "returns empty string for empty accept array" do
      headers = PetstoreClient.HeaderSelector.select_headers([], "application/json", false)
      assert headers == %{"Content-Type" => "application/json"}
    end

    @tag bhv: "headers005"
    test "does not set Accept header for null accepts" do
      headers = PetstoreClient.HeaderSelector.select_headers(nil, "application/json", false)
      refute Map.has_key?(headers, "Accept")
    end

    @tag bhv: "headers006"
    test "does not set Accept header when all entries are blank" do
      headers = PetstoreClient.HeaderSelector.select_headers(["", nil], "application/json", false)
      refute Map.has_key?(headers, "Accept")
    end

    @tag bhv: "headers029"
    test "the Accept header is empty when every entry is blank" do
      headers =
        PetstoreClient.HeaderSelector.select_headers(["  ", "\t", ""], "application/json", false)

      assert headers == %{"Content-Type" => "application/json"}
    end

    @tag bhv: "headers025"
    test "sets Content-Type header when not multipart" do
      headers =
        PetstoreClient.HeaderSelector.select_headers(
          ["application/json"],
          "application/json",
          false
        )

      assert headers["Content-Type"] == "application/json"
    end

    @tag bhv: "headers007"
    test "does not set Content-Type header when multipart" do
      headers =
        PetstoreClient.HeaderSelector.select_headers(
          ["application/json"],
          "application/json",
          true
        )

      assert headers["Content-Type"] == nil
    end

    @tag bhv: "headers001"
    test "defaults Content-Type to application json when empty" do
      headers = PetstoreClient.HeaderSelector.select_headers(["application/json"], "", false)
      assert headers["Content-Type"] == "application/json"
    end

    @tag bhv: "headers002"
    test "the Content-Type defaults to application/json when none is given" do
      headers = PetstoreClient.HeaderSelector.select_headers(["application/json"], nil, false)
      assert headers["Content-Type"] == "application/json"
    end

    @tag bhv: "headers017"
    test "returns single accept as is" do
      headers =
        PetstoreClient.HeaderSelector.select_headers(
          ["application/json"],
          "application/json",
          false
        )

      assert headers["Accept"] == "application/json"
    end

    @tag bhv: "headers023"
    test "a single accept value is used as the Accept header" do
      headers =
        PetstoreClient.HeaderSelector.select_headers(
          ["application/json"],
          "application/json",
          false
        )

      assert headers == %{"Accept" => "application/json", "Content-Type" => "application/json"}
    end

    @tag bhv: "headers018"
    test "returns single non JSON accept as is" do
      headers =
        PetstoreClient.HeaderSelector.select_headers(["text/html"], "application/json", false)

      assert headers["Accept"] == "text/html"
    end

    @tag bhv: "headers011"
    test "joins media types in declaration order with a comma" do
      headers =
        PetstoreClient.HeaderSelector.select_headers(
          ["image/jpeg", "image/png", "application/json"],
          "application/json",
          false
        )

      assert headers["Accept"] == "image/jpeg, image/png, application/json"
    end

    @tag bhv: "headers003"
    test "does not reorder or prioritize JSON types" do
      headers =
        PetstoreClient.HeaderSelector.select_headers(
          ["text/html", "application/json"],
          "application/json",
          false
        )

      assert headers["Accept"] == "text/html, application/json"
    end

    @tag bhv: "headers026"
    test "should join non JSON types in declaration order" do
      headers =
        PetstoreClient.HeaderSelector.select_headers(
          ["text/html", "text/plain"],
          "application/json",
          false
        )

      assert headers["Accept"] == "text/html, text/plain"
    end

    @tag bhv: "headers010"
    test "filters out empty entries" do
      headers =
        PetstoreClient.HeaderSelector.select_headers(
          ["", "image/png", nil, "application/json"],
          "application/json",
          false
        )

      assert headers["Accept"] == "image/png, application/json"
    end

    @tag bhv: "headers008"
    test "drops whitespace only entries" do
      headers =
        PetstoreClient.HeaderSelector.select_headers(
          ["   ", "application/json"],
          "application/json",
          false
        )

      assert headers["Accept"] == "application/json"
    end

    @tag bhv: "headers009"
    test "filters out empty and blank entries" do
      headers =
        PetstoreClient.HeaderSelector.select_headers(
          ["application/json"],
          "application/json",
          false
        )

      assert headers["Accept"] == "application/json"
    end
  end

  describe "Accept header weights" do
    @tag bhv: "headers032"
    test "the Accept header lists media types without quality weights" do
      headers =
        PetstoreClient.HeaderSelector.select_headers(
          ["application/json", "application/xml"],
          "application/json",
          false
        )

      assert headers["Accept"] == "application/json, application/xml"
      refute headers["Accept"] =~ "q="
    end
  end
end
