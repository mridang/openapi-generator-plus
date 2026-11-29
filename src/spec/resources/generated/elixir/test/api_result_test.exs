defmodule PetstoreClient.ApiResultTest do
  use ExUnit.Case, async: true

  alias PetstoreClient.ApiResult

  describe "ApiResult struct" do
    test "bhv results 003 exposes status Code data raw Body and headers" do
      result = %ApiResult{
        status_code: 200,
        data: %{"id" => 1},
        raw_body: ~s({"id":1}),
        headers: %{"content-type" => "application/json"}
      }

      assert result.status_code == 200
      assert result.data == %{"id" => 1}
      assert result.raw_body == ~s({"id":1})
      assert result.headers == %{"content-type" => "application/json"}
    end

    test "bhv results 007 a result returns the payload raw body and response headers together exactly as supplied" do
      result = %ApiResult{
        status_code: 200,
        data: %{"id" => 1},
        raw_body: ~s({"id":1}),
        headers: %{"x-id" => "1"}
      }

      assert {result.data, result.raw_body, result.headers} ==
               {%{"id" => 1}, ~s({"id":1}), %{"x-id" => "1"}}
    end

    test "bhv results 004 an API result exposes the deserialized data" do
      result = %ApiResult{status_code: 200, data: %{"id" => 1}}

      assert result.data == %{"id" => 1}
    end

    test "bhv results 005 a result exposes the raw response body" do
      result = %ApiResult{status_code: 200, raw_body: ~s({"id":1})}

      assert result.raw_body == ~s({"id":1})
    end

    test "bhv results 002 exposes headers" do
      result = %ApiResult{status_code: 200, headers: %{"content-type" => "application/json"}}

      assert result.headers == %{"content-type" => "application/json"}
      assert Map.get(result.headers, "content-type") == "application/json"
    end

    test "bhv results 001 allows nil data for empty responses" do
      result = %ApiResult{status_code: 204}

      assert result.status_code == 204
      assert result.data == nil
      assert result.raw_body == ""
    end

    test "bhv langelixir 057 the headers of a result default to an empty map" do
      result = %ApiResult{status_code: 200}

      assert result.headers == %{}
    end
  end

  describe "headers" do
    test "bhv results 006 the headers of an API result are a read only copy taken when the result is built" do
      source = %{"x-request-id" => "1"}
      result = %ApiResult{status_code: 200, headers: source}

      _changed = Map.put(source, "x-request-id", "2")

      assert result.headers == %{"x-request-id" => "1"}
    end
  end
end
