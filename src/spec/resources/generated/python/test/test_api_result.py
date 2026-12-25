from typing import Any, cast
import pytest

from petstore_client.api_http_response import ResponseHeaders
from petstore_client.api_result import ApiResult


class TestApiResult:
    @pytest.mark.bhv("results003")
    def test_exposes_status_code_data_raw_body_and_headers(self) -> None:
        result = ApiResult(
            status_code=200,
            data={"id": 1},
            raw_body='{"id": 1}',
            headers=ResponseHeaders({"Content-Type": "application/json"}),
        )

        assert result.status_code == 200
        assert result.data == {"id": 1}
        assert result.raw_body == '{"id": 1}'
        assert result.headers.get("Content-Type") == "application/json"

    @pytest.mark.bhv("results007")
    def test_a_result_returns_the_payload_raw_body_and_response_headers_together_exactly_as_supplied(
        self,
    ) -> None:
        result = ApiResult(
            status_code=200,
            data={"id": 1},
            raw_body='{"id": 1}',
            headers=ResponseHeaders({"Content-Type": "application/json"}),
        )

        assert (result.data, result.raw_body, result.headers.get("Content-Type")) == (
            {"id": 1},
            '{"id": 1}',
            "application/json",
        )

    @pytest.mark.bhv("results004")
    def test_an_api_result_exposes_the_deserialized_data(self) -> None:
        result = ApiResult(
            status_code=200, data={"id": 2}, raw_body="", headers=ResponseHeaders()
        )

        assert result.data == {"id": 2}

    @pytest.mark.bhv("results005")
    def test_a_result_exposes_the_raw_response_body(self) -> None:
        result: ApiResult[None] = ApiResult(
            status_code=200, data=None, raw_body='{"id": 2}', headers=ResponseHeaders()
        )

        assert result.raw_body == '{"id": 2}'

    @pytest.mark.bhv("results001")
    def test_an_api_result_allows_null_data_for_an_empty_response(self) -> None:
        # A 204 No Content carries no deserialized payload, but raw_body is
        # always populated (an empty string when the server sent no body).
        result: ApiResult[None] = ApiResult(
            status_code=204, data=None, raw_body="", headers=ResponseHeaders()
        )

        assert result.status_code == 204
        assert result.data is None
        assert result.raw_body == ""
        assert len(result.headers) == 0

    @pytest.mark.bhv("results002")
    def test_an_api_result_exposes_the_response_headers_it_was_built_with(self) -> None:
        result: ApiResult[None] = ApiResult(
            status_code=200,
            data=None,
            raw_body="",
            headers=ResponseHeaders([("Content-Type", "application/json")]),
        )

        assert result.headers.get("content-type") == "application/json"
        with pytest.raises(TypeError):
            cast(Any, result.headers)["X-New"] = "1"

    @pytest.mark.bhv("langpython008")
    def test_is_frozen(self) -> None:
        # ApiResult is an immutable @dataclass(frozen=True); attribute
        # assignment must raise.
        result: ApiResult[None] = ApiResult(
            status_code=200, data=None, raw_body="", headers=ResponseHeaders()
        )

        with pytest.raises(Exception):
            cast(Any, result).status_code = 500


class TestApiResultHeadersAreReadOnly:
    @pytest.mark.bhv("results006")
    def test_the_headers_of_an_api_result_are_a_read_only_copy_taken_when_the_result_is_built(
        self,
    ) -> None:
        result: ApiResult[None] = ApiResult(
            status_code=200,
            data=None,
            raw_body="",
            headers=ResponseHeaders([("Content-Type", "application/json")]),
        )

        with pytest.raises(TypeError):
            cast(Any, result.headers)["X-Other"] = "x"
