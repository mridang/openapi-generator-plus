defmodule PetstoreClient.ApiResultTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.ApiResult

  describe "ApiResult struct" do
    @tag bhv: "results003"
    test "exposes status Code data raw Body and headers" do
      result = %ApiResult{
        status_code: 200,
        data: %{"id" => 1},
        raw_body: ~s({"id":1}),
        headers: PetstoreClient.ResponseHeaders.new(%{"content-type" => "application/json"})
      }

      assert result.status_code == 200
      assert result.data == %{"id" => 1}
      assert result.raw_body == ~s({"id":1})

      assert PetstoreClient.ResponseHeaders.get(result.headers, "content-type") ==
               "application/json"
    end

    @tag bhv: "results007"
    test "a result returns the payload raw body and response headers together exactly as supplied" do
      result = %ApiResult{
        status_code: 200,
        data: %{"id" => 1},
        raw_body: ~s({"id":1}),
        headers: PetstoreClient.ResponseHeaders.new(%{"x-id" => "1"})
      }

      assert {result.data, result.raw_body, result.headers} ==
               {%{"id" => 1}, ~s({"id":1}), PetstoreClient.ResponseHeaders.new(%{"x-id" => "1"})}
    end

    @tag bhv: "results004"
    test "an API result exposes the deserialized data" do
      result = %ApiResult{status_code: 200, data: %{"id" => 1}}

      assert result.data == %{"id" => 1}
    end

    @tag bhv: "results005"
    test "a result exposes the raw response body" do
      result = %ApiResult{status_code: 200, raw_body: ~s({"id":1})}

      assert result.raw_body == ~s({"id":1})
    end

    @tag bhv: "results002"
    test "an API result exposes the response headers it was built with" do
      result = %ApiResult{
        status_code: 200,
        headers: PetstoreClient.ResponseHeaders.new(%{"content-type" => "application/json"})
      }

      assert PetstoreClient.ResponseHeaders.get(result.headers, "content-type") ==
               "application/json"
    end

    @tag bhv: "results001"
    test "an API result allows null data for an empty response" do
      result = %ApiResult{status_code: 204}

      assert result.status_code == 204
      assert result.data == nil
      assert result.raw_body == ""
    end

    @tag bhv: "langelixir057"
    test "the headers of a result default to an empty map" do
      result = %ApiResult{status_code: 200}

      assert result.headers == PetstoreClient.ResponseHeaders.new(%{})
    end
  end

  describe "headers" do
    @tag bhv: "results006"
    test "the headers of an API result are a read only copy taken when the result is built" do
      source = %{"x-request-id" => "1"}
      result = %ApiResult{status_code: 200, headers: PetstoreClient.ResponseHeaders.new(source)}

      _changed = Map.put(source, "x-request-id", "2")

      assert PetstoreClient.ResponseHeaders.get(result.headers, "x-request-id") == "1"
    end
  end
end
