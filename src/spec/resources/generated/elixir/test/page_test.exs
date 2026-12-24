defmodule PetstoreClient.PageTest do
  use ExUnit.Case, async: true

  @tag bhv: "langelixir117"
  test "the text form of a page shows the count of its items and the status and nothing of the data" do
    result = %PetstoreClient.ApiResult{
      status_code: 200,
      data: ["secret-item", "other-item"],
      raw_body: ~s(["secret-item","other-item"])
    }

    page = %PetstoreClient.Page{
      items: ["secret-item", "other-item"],
      next_cursor: "c2",
      result: result
    }

    assert inspect(page) == "#PetstoreClient.Page<items: 2, status_code: 200>"
  end
end
