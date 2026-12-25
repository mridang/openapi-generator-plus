"""Integration tests for the Store API endpoints."""

import datetime as dt
import pytest
import threading
from datetime import datetime, timezone
from urllib.parse import parse_qs, urlsplit
from http.server import HTTPServer, BaseHTTPRequestHandler
from typing import Any, Dict
from petstore_client.api_http_response import ApiHttpResponse, ResponseHeaders
from petstore_client.secret_string import SecretString
from petstore_client.api.options.create_account_options import CreateAccountOptions
from petstore_client.api.options.get_by_swatch_options import GetBySwatchOptions
from petstore_client.api.options.get_order_by_tracking_id_options import (
    GetOrderByTrackingIdOptions,
)
from petstore_client.api.options.get_memo_response_headers import GetMemoResponseHeaders
from petstore_client.api.options.get_memo404_response_headers import (
    GetMemo404ResponseHeaders,
)
from petstore_client.api.options.get_memo_server_response_headers import (
    GetMemoServerResponseHeaders,
)
from petstore_client.api.options.search_store_options import SearchStoreOptions
from petstore_client.api.store_api import StoreApi
from petstore_client.configuration import Configuration
from petstore_client.default_api_client import DefaultApiClient
from petstore_client.transport_options import TransportOptions
from petstore_client.errors import OpenAPIException
from petstore_client.errors import SerializationException
from petstore_client.errors.bad_gateway_exception import BadGatewayException
from petstore_client.errors.bad_request_exception import BadRequestException
from petstore_client.errors.client_exception import ClientException
from petstore_client.errors.conflict_exception import ConflictException
from petstore_client.errors.forbidden_exception import ForbiddenException
from petstore_client.errors.server_exception import ServerException
from petstore_client.errors.unauthorized_exception import UnauthorizedException
from petstore_client.errors.unprocessable_entity_exception import (
    UnprocessableEntityException,
)
from petstore_client.errors.internal_server_error_exception import (
    InternalServerErrorException,
)
from petstore_client.errors.not_found_exception import NotFoundException
from petstore_client.models.account import Account
from petstore_client.models.availability import Availability
from petstore_client.models.category import Category
from petstore_client.models.priority import Priority
from petstore_client.models.reservation import Reservation
from petstore_client.models.reservation_receipt import ReservationReceipt
from petstore_client.models.swatch import Swatch
from petstore_client.models.order import Order, OrderStatusEnum
from petstore_client.models.photo_metadata import PhotoMetadata
from petstore_client.models.photo_metadata_location import PhotoMetadataLocation


class TestStoreApi:
    """Test suite for StoreApi operations."""

    @pytest.fixture(autouse=True)
    def setup(self, api_base_url: Any) -> None:
        config = (
            Configuration.builder()
            .base_url(api_base_url)
            .default_header("Authorization", "Bearer test-token")
            .build()
        )
        self.api = StoreApi(config=config)

    @pytest.mark.bhv("operations102")
    async def test_getting_the_inventory_returns_the_counts_by_status(self) -> None:
        result = await self.api.get_inventory()

        assert isinstance(result, dict)

    @pytest.mark.bhv("misc013")
    async def test_an_operation_with_no_parameters_can_be_called_with_no_argument_and_returns_its_result(
        self,
    ) -> None:
        api, _ = _create_mock_server(200, "application/json", '{"available":3}')
        assert await api.get_inventory() == {"available": 3}

    @pytest.mark.bhv("operations117")
    async def test_placing_an_order_returns_the_placed_order(self) -> None:
        order = Order(
            id=1,
            petId=12345,
            quantity=1,
            shipDate=datetime.now(timezone.utc),
            status=OrderStatusEnum.PLACED,
            complete=False,
        )

        result = await self.api.place_order(order)

        assert result is not None
        assert result.id is not None

    @pytest.mark.bhv("operations126")
    async def test_place_order_without_an_argument_sends_no_body(self) -> None:
        client = _RecordingApiClient()
        api = StoreApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )
        await api.place_order_with_http_info()
        assert client.body is None
        assert "Content-Type" not in client.headers

    @pytest.mark.bhv("operations103")
    async def test_get_inventory_with_http_info_returns_the_full_result_with_its_status_code(
        self,
    ) -> None:
        result = await self.api.get_inventory_with_http_info()

        assert result is not None
        assert 200 <= result.status_code < 300
        assert result.data is not None

    @pytest.mark.bhv("operations119")
    async def test_place_order_with_http_info_returns_the_full_result_with_its_status_code(
        self,
    ) -> None:
        order = Order(
            id=1,
            petId=12345,
            quantity=1,
            shipDate=datetime.now(timezone.utc),
            status=OrderStatusEnum.PLACED,
            complete=False,
        )

        result = await self.api.place_order_with_http_info(order)

        assert result is not None
        assert 200 <= result.status_code < 300
        assert result.data is not None

    @pytest.mark.bhv("operations104")
    async def test_getting_an_order_by_id_returns_that_order(self) -> None:
        result = await self.api.get_order_by_id(1)

        assert result is not None
        assert result.id is not None

    @pytest.mark.bhv("operations105")
    async def test_get_order_by_id_with_http_info_returns_the_full_result_with_its_status_code(
        self,
    ) -> None:
        result = await self.api.get_order_by_id_with_http_info(1)

        assert result is not None
        assert 200 <= result.status_code < 300
        assert result.data is not None

    @pytest.mark.bhv("operations099")
    async def test_deleting_an_order_sends_the_delete_request(self) -> None:
        await self.api.delete_order(1)

        assert True

    @pytest.mark.bhv("operations131")
    async def test_a_request_with_no_body_sends_no_content_type_header(self) -> None:
        client = _RecordingApiClient()
        api = StoreApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )
        await api.delete_order_with_http_info(1)
        assert client.body is None
        assert "Content-Type" not in client.headers

    @pytest.mark.bhv("operations132")
    async def test_a_missing_required_options_object_or_body_names_the_first_required_field(
        self,
    ) -> None:
        api = StoreApi(
            config=Configuration.builder().base_url("http://localhost").build()
        )
        missing: Any = None
        with pytest.raises(
            ValueError,
            match="Missing the required parameter 'account' when calling StoreApi.create_account",
        ):
            await api.create_account(missing)


class _RecordingApiClient:
    """In-memory transport that records the outbound request."""

    def __init__(self) -> None:
        self.headers: Dict[str, str] = {}
        self.body: Any = None
        self.reply = "{}"

    def send_request(
        self,
        method: str,
        url: str,
        headers: Dict[str, str],
        body: Any = None,
        no_redirect: bool = False,
        *,
        no_default_headers: bool = False,
    ) -> ApiHttpResponse:
        self.headers = headers
        self.body = body
        return ApiHttpResponse(
            status_code=200,
            body=self.reply,
            headers=ResponseHeaders({"content-type": "application/json"}),
        )


def _create_mock_server(
    status: int, content_type: str, body: str
) -> tuple[StoreApi, HTTPServer]:
    class Handler(BaseHTTPRequestHandler):
        def do_GET(self) -> None:
            self.send_response(status)
            self.send_header("Content-Type", content_type)
            self.end_headers()
            self.wfile.write(body.encode("utf-8"))

        def do_POST(self) -> None:
            self.do_GET()

        def do_DELETE(self) -> None:
            self.do_GET()

        def log_message(self, format: str, *args: object) -> None:
            pass

    server = HTTPServer(("127.0.0.1", 0), Handler)
    port = server.server_address[1]
    thread = threading.Thread(target=server.handle_request)
    thread.daemon = True
    thread.start()

    config = Configuration.builder().base_url(f"http://127.0.0.1:{port}").build()
    api = StoreApi(
        api_client=DefaultApiClient(TransportOptions.builder().max_retries(0).build()),
        config=config,
    )
    return api, server


class TestStoreApiSuccessBodies:
    """The success bodies of an operation that answers with a file or with JSON."""

    @pytest.mark.bhv("serialization861")
    async def test_a_binary_success_body_beside_a_json_one_is_the_bytes_member_of_the_union(
        self,
    ) -> None:
        for status in (200, 203):
            api, _ = _create_mock_server(status, "application/octet-stream", "shelf")
            assert (await api.export_shelves()).actual_instance == b"shelf"

        for status in (202, 203):
            api, _ = _create_mock_server(
                status,
                "application/json",
                '{"receiptCode":"R-1","expiresAt":"2030-01-01T00:00:00Z"}',
            )
            accepted = await api.export_shelves()
            assert getattr(accepted.actual_instance, "receipt_code") == "R-1"


class _Unavailable:
    """A local server that answers 503 to every request and counts them."""

    def __init__(self) -> None:
        self.hits = 0
        owner = self

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self) -> None:
                owner.hits += 1
                self.rfile.read(int(self.headers.get("Content-Length") or 0))
                self.send_response(503)
                self.send_header("Retry-After", "0")
                self.send_header("Content-Length", "0")
                self.end_headers()

            do_POST = do_GET

            def log_message(self, format: str, *args: object) -> None:
                pass

        self._server = HTTPServer(("127.0.0.1", 0), Handler)
        self.url = f"http://127.0.0.1:{self._server.server_address[1]}"
        threading.Thread(target=self._server.serve_forever, daemon=True).start()

    def __enter__(self) -> "_Unavailable":
        return self

    def __exit__(self, *exc: object) -> None:
        self._server.shutdown()
        self._server.server_close()


class TestStoreApiRetries:
    @pytest.mark.bhv("retries976")
    async def test_an_operation_whose_document_turns_retries_off_is_sent_once_whatever_max_retries_and_should_retry_say(
        self,
    ) -> None:
        with _Unavailable() as server:
            store = StoreApi(
                api_client=DefaultApiClient(), config=Configuration(base_url=server.url)
            )

            with pytest.raises(ServerException):
                await store.create_account(
                    Account(username="u", password=SecretString("p")),
                    CreateAccountOptions(
                        max_retries=3, should_retry=lambda retry, by_default: True
                    ),
                )

        assert server.hits == 1

    @pytest.mark.bhv("retries977")
    async def test_the_should_retry_of_the_per_call_options_decides_for_that_call_only(
        self,
    ) -> None:
        with _Unavailable() as server:
            store = StoreApi(
                api_client=DefaultApiClient(), config=Configuration(base_url=server.url)
            )

            with pytest.raises(ServerException):
                await store.get_by_swatch(
                    Swatch.BLUE,
                    GetBySwatchOptions(should_retry=lambda retry, by_default: False),
                )
            assert server.hits == 1
            with pytest.raises(ServerException):
                await store.get_by_swatch(Swatch.BLUE)
            assert server.hits == 4


class TestStoreApiErrorHandling:
    """Test suite for StoreApi error handling."""

    @pytest.mark.bhv("operations106")
    async def test_getting_an_order_that_is_not_found_raises_the_not_found_error(
        self,
    ) -> None:
        api, server = _create_mock_server(
            404, "application/json", '{"message":"Order not found"}'
        )
        with pytest.raises(NotFoundException):
            await api.get_order_by_id(99999)

    @pytest.mark.bhv("operations118")
    async def test_placing_an_order_that_fails_with_a_server_error_raises_the_server_error(
        self,
    ) -> None:
        api, server = _create_mock_server(
            500, "application/json", '{"message":"Internal server error"}'
        )
        order = Order(
            id=1, petId=12345, quantity=1, status=OrderStatusEnum.PLACED, complete=False
        )
        with pytest.raises(InternalServerErrorException):
            await api.place_order(order)

    @pytest.mark.bhv("operations100")
    async def test_deleting_an_order_that_is_not_found_raises_the_not_found_error(
        self,
    ) -> None:
        api, server = _create_mock_server(
            404, "application/json", '{"message":"Order not found"}'
        )
        with pytest.raises(NotFoundException):
            await api.delete_order(99999)

    @pytest.mark.parametrize(
        ("status", "error_class"),
        [
            (400, BadRequestException),
            (401, UnauthorizedException),
            (403, ForbiddenException),
            (409, ConflictException),
            (418, ClientException),
            (422, UnprocessableEntityException),
            (502, BadGatewayException),
        ],
    )
    @pytest.mark.bhv("operations110")
    async def test_get_order_by_id_picks_the_status_specific_error_class_for_each_typed_status_route(
        self, status: int, error_class: type
    ) -> None:
        api, _ = _create_mock_server(
            status, "application/json", '{"message":"refused"}'
        )
        with pytest.raises(OpenAPIException) as exc_info:
            await api.get_order_by_id(1)
        assert type(exc_info.value) is error_class

    @pytest.mark.parametrize(
        ("status", "error_class"),
        [
            (400, BadRequestException),
            (403, ForbiddenException),
            (404, NotFoundException),
            (409, ConflictException),
            (418, ClientException),
            (500, InternalServerErrorException),
            (507, ServerException),
        ],
    )
    @pytest.mark.bhv("operations138")
    async def test_an_error_response_is_thrown_as_the_exception_class_for_its_status_through_the_typed_routes(
        self, status: int, error_class: type
    ) -> None:
        api, _ = _create_mock_server(
            status, "application/json", '{"message":"refused"}'
        )
        with pytest.raises(OpenAPIException) as exc_info:
            await api.delete_order(1)
        assert type(exc_info.value) is error_class

    @pytest.mark.bhv("operations127")
    async def test_a_malformed_2xx_body_fails_with_a_serialization_error_instead_of_returning_the_raw_string(
        self,
    ) -> None:
        api, _ = _create_mock_server(200, "application/json", '{"id":1,"name":')
        with pytest.raises(SerializationException):
            await api.get_order_by_id(1)

    @pytest.mark.bhv("operations130")
    async def test_a_malformed_2xx_json_body_propagates_the_deserialization_error(
        self,
    ) -> None:
        api, _ = _create_mock_server(200, "application/json", "{ not json")
        with pytest.raises(SerializationException):
            await api.get_inventory()

    @pytest.mark.bhv("operations136")
    async def test_a_bare_json_null_body_from_a_model_operation_raises_an_api_error_naming_the_operation(
        self,
    ) -> None:
        from petstore_client.errors import ApiException

        api, _ = _create_mock_server(200, "application/json", "null")
        with pytest.raises(ApiException) as exc_info:
            await api.get_order_by_id(1)
        assert "Expected a response body for get_order_by_id but received none" in str(
            exc_info.value.message or ""
        )

    @pytest.mark.bhv("misc006")
    async def test_a_bare_null_body_through_the_with_http_info_variant_has_no_data_and_keeps_the_raw_body(
        self,
    ) -> None:
        api, _ = _create_mock_server(200, "application/json", "null")
        result = await api.get_order_by_id_with_http_info(1)
        assert result.data is None
        assert result.raw_body == "null"


class TestStoreApiNestedContainer:
    """nested-container-deserialize: an operation returning array-of-map-of-model
    must decode the leaves into typed Category instances, not raw dicts."""

    @pytest.mark.bhv("operations101")
    async def test_get_grouped_categories_deserializes_nested_leaves_to_typed_models(
        self,
    ) -> None:
        body = '[{"a":{"id":1,"name":"Dogs"}},{"b":{"id":2,"name":"Cats"}}]'
        api, server = _create_mock_server(200, "application/json", body)

        result = await api.get_grouped_categories()

        assert isinstance(result[0]["a"], Category)
        assert result[0]["a"].id == 1
        assert result[0]["a"].name == "Dogs"


def _recording_server(
    reply: str, content_type: str = "application/json"
) -> tuple[StoreApi, dict[str, Any]]:
    seen: dict[str, Any] = {}

    class Handler(BaseHTTPRequestHandler):
        def _answer(self) -> None:
            length = int(self.headers.get("Content-Length", 0))
            seen["method"] = self.command
            seen["path"] = self.path
            seen["headers"] = {
                name.lower(): value for name, value in self.headers.items()
            }
            seen["body"] = self.rfile.read(length).decode() if length else ""
            self.send_response(200)
            self.send_header("Content-Type", content_type)
            self.end_headers()
            self.wfile.write(reply.encode("utf-8"))

        def do_GET(self) -> None:
            self._answer()

        def do_POST(self) -> None:
            self._answer()

        def log_message(self, format: str, *args: object) -> None:
            pass

    server = HTTPServer(("127.0.0.1", 0), Handler)
    port = server.server_address[1]
    thread = threading.Thread(target=server.handle_request)
    thread.daemon = True
    thread.start()
    config = Configuration.builder().base_url(f"http://127.0.0.1:{port}").build()
    return StoreApi(config=config), seen


class TestStoreApiFixtureOperations:
    """Operations whose only purpose is to pin the generated return type and
    request body: the reply is served by a local listener."""

    @pytest.mark.bhv("operations124")
    async def test_get_order_by_tracking_id_puts_the_lowercase_uuid_in_the_path(
        self,
    ) -> None:
        import uuid

        api, seen = _recording_server('{"id":1}')

        await api.get_order_by_tracking_id(
            uuid.UUID("E621E1F8-C36C-495A-93FC-0C247A3E6E5F"),
            GetOrderByTrackingIdOptions(
                session_id=uuid.UUID("1B9D6BCD-BBFD-4B2D-9B5D-AB8DFBBD4BED"),
                since=datetime(2026, 1, 1, tzinfo=timezone.utc),
            ),
        )

        assert (
            urlsplit(seen["path"]).path
            == "/store/order/by-tracking/e621e1f8-c36c-495a-93fc-0c247a3e6e5f"
        )

    @pytest.mark.bhv("operations098")
    async def test_create_account_sends_the_write_only_password_and_decodes_the_read_only_id(
        self,
    ) -> None:
        import json

        api, seen = _recording_server('{"id":7,"username":"u"}')

        account = await api.create_account(
            Account(username="u", password=SecretString("p"))
        )

        assert seen["method"] == "POST"
        assert seen["path"] == "/store/account"
        assert seen["headers"]["content-type"] == "application/json"
        assert json.loads(seen["body"]) == {"username": "u", "password": "p"}
        assert account.id == 7

    @pytest.mark.bhv("operations129")
    async def test_a_200_response_from_reserve_stock_decodes_as_the_existing_reservation(
        self,
    ) -> None:
        api, _ = _recording_server('{"reservationId":31,"quantity":4}')

        result = await api.reserve_stock()

        assert isinstance(result.actual_instance, Reservation)
        assert result.actual_instance.reservation_id == 31

    @pytest.mark.bhv("operations154")
    async def test_a_response_body_is_checked_only_against_the_schema_of_its_own_status_code(
        self,
    ) -> None:
        api, _ = _create_mock_server(
            201, "application/json", '{"reservationId":31,"quantity":4}'
        )

        with pytest.raises(SerializationException):
            await api.reserve_stock()

    @pytest.mark.bhv("operations148")
    async def test_an_operation_uses_the_first_scheme_of_its_security_requirement_that_the_client_holds(
        self,
    ) -> None:
        from petstore_client.auth.basic_authenticator import BasicAuthenticator
        from petstore_client.auth.bearer_authenticator import BearerAuthenticator

        bearer = BearerAuthenticator("http://localhost", "tok")
        basic = BasicAuthenticator("http://localhost", "user", "pa" + "ss")
        config = Configuration.builder().base_url("http://localhost").build()
        client = _RecordingApiClient()

        only_bearer = StoreApi(
            api_client=client,
            config=config,
            scheme_authenticators={"petStoreBearer": bearer},
        )
        await only_bearer.delete_order(1)
        assert client.headers["Authorization"] == "Bearer tok"

        both = StoreApi(
            api_client=client,
            config=config,
            scheme_authenticators={"petStoreBearer": bearer, "petStoreBasic": basic},
        )
        await both.delete_order(1)
        assert client.headers["Authorization"].startswith("Basic ")

    @pytest.mark.bhv("operations153")
    async def test_an_operation_with_no_chosen_server_is_sent_to_the_client_base_url(
        self,
    ) -> None:
        api, seen = _recording_server('{"id":1}')

        await api.get_order_by_id(1)

        assert seen["path"] == "/store/order/1"

    @pytest.mark.bhv("operations113")
    async def test_get_swatch_decodes_a_bare_enum(self) -> None:
        api, _ = _recording_server('"green"')

        assert await api.get_swatch() == Swatch.GREEN

    @pytest.mark.bhv("operations114")
    async def test_get_swatch_groups_decodes_enum_leaves_into_swatch(self) -> None:
        api, _ = _recording_server('[{"a":"red"},{"b":"blue"}]')

        assert await api.get_swatch_groups() == [{"a": Swatch.RED}, {"b": Swatch.BLUE}]

    @pytest.mark.bhv("operations115")
    async def test_get_timestamp_groups_decodes_date_time_leaves_into_date(
        self,
    ) -> None:
        api, _ = _recording_server('[{"at":"2024-01-02T03:04:05.000+00:00"}]')

        result = await api.get_timestamp_groups()

        assert result[0]["at"] == datetime(2024, 1, 2, 3, 4, 5, tzinfo=timezone.utc)

    @pytest.mark.bhv("operations108")
    async def test_get_department_decodes_the_mutually_recursive_models(self) -> None:
        body = '{"name":"d","lead":{"name":"e","department":{"name":"d2"}}}'
        api, _ = _recording_server(body)

        department = await api.get_department()

        assert department.lead is not None
        assert department.lead.name == "e"
        assert department.lead.department is not None
        assert department.lead.department.name == "d2"

    @pytest.mark.bhv("operations116")
    async def test_get_tree_decodes_the_self_recursive_model(self) -> None:
        api, _ = _recording_server(
            '{"value":"a","child":{"value":"b","child":{"value":"c"}}}'
        )

        tree = await api.get_tree()

        assert tree.child is not None
        assert tree.child.child is not None
        assert tree.child.child.value == "c"

    @pytest.mark.bhv("operations123")
    async def test_get_defaults_applies_the_schema_defaults_to_missing_fields(
        self,
    ) -> None:
        from decimal import Decimal

        api, _ = _recording_server("{}")

        defaults = await api.get_defaults()

        assert defaults.retries == 3
        assert defaults.label == "untitled"
        assert defaults.ratio == Decimal("1.5")
        assert defaults.scale == 0.25
        assert defaults.weight == 2.0
        assert defaults.ceiling == 9000000000

    @pytest.mark.bhv("operations112")
    async def test_get_stock_item_decodes_the_int_enum_and_the_nested_arrays(
        self,
    ) -> None:
        api, _ = _recording_server('{"priority":2,"matrix":[[1,2],[3]]}')

        item = await api.get_stock_item()

        assert item.priority == Priority.NUMBER_2
        assert item.availability == Availability.ON_HOLD
        assert item.matrix == [[1, 2], [3]]

    @pytest.mark.bhv("operations109")
    async def test_get_matrix_decodes_an_array_of_integer_arrays(self) -> None:
        api, _ = _recording_server("[[1,2],[3]]")

        result = await api.get_matrix()

        assert result == [[1, 2], [3]]
        assert all(isinstance(number, int) for row in result for number in row)

    @pytest.mark.bhv("operations120")
    async def test_reserve_stock_decodes_a_201_body_as_the_new_receipt(self) -> None:
        api, _ = _create_mock_server(
            201,
            "application/json",
            '{"receiptCode":"R-1","expiresAt":"2030-01-01T00:00:00Z"}',
        )

        result = await api.reserve_stock()

        assert isinstance(result.actual_instance, ReservationReceipt)
        assert result.actual_instance.receipt_code == "R-1"

    @pytest.mark.bhv("misc114")
    async def test_a_success_response_is_decoded_by_the_decoder_for_the_status_code_actually_received(
        self,
    ) -> None:
        api, _ = _create_mock_server(
            201,
            "application/json",
            '{"receiptCode":"R-1","expiresAt":"2030-01-01T00:00:00Z"}',
        )

        result = await api.reserve_stock()

        assert isinstance(result.actual_instance, ReservationReceipt)
        assert result.actual_instance.receipt_code == "R-1"

    @pytest.mark.bhv("misc048")
    async def test_a_success_status_no_declared_response_names_decodes_as_the_operations_union_return_type(
        self,
    ) -> None:
        api, _ = _create_mock_server(
            202, "application/json", '{"reservationId":7,"quantity":2}'
        )

        result = await api.reserve_stock()

        assert isinstance(result.actual_instance, Reservation)
        assert result.actual_instance.reservation_id == 7

    @pytest.mark.bhv("operations122")
    async def test_get_by_swatch_sends_the_enum_wire_value_in_the_path_query_and_header(
        self,
    ) -> None:
        api, seen = _recording_server('{"id":1,"name":"echo"}')

        await api.get_by_swatch(
            Swatch.RED,
            GetBySwatchOptions(query_swatch=Swatch.GREEN, preferred_swatch=Swatch.BLUE),
        )

        url = urlsplit(seen["path"])
        assert url.path == "/store/by-swatch/red"
        assert parse_qs(url.query)["querySwatch"] == ["green"]
        assert seen["headers"]["preferred-swatch"] == "blue"


def _capture_server() -> tuple[StoreApi, dict[str, Any]]:
    seen: dict[str, Any] = {}

    class Handler(BaseHTTPRequestHandler):
        def do_GET(self) -> None:
            seen["path"] = self.path
            seen["x_filter"] = self.headers.get("X-Filter")
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.end_headers()
            self.wfile.write(b"[]")

        def log_message(self, format: str, *args: object) -> None:
            pass

    server = HTTPServer(("127.0.0.1", 0), Handler)
    port = server.server_address[1]
    thread = threading.Thread(target=server.handle_request)
    thread.daemon = True
    thread.start()
    config = Configuration.builder().base_url(f"http://127.0.0.1:{port}").build()
    return StoreApi(config=config), seen


class TestStoreApiContentParameters:
    """A `content: application/json` parameter goes through the SDK's own
    object serializer in every location."""

    @pytest.mark.bhv("operations155")
    async def test_an_operation_sends_its_query_parameters_in_the_order_the_specification_declares_them(
        self,
    ) -> None:
        api, seen = _recording_server("[]")

        await api.search_store(SearchStoreOptions(labels={"red"}, at=dt.time(10, 30)))

        assert list(parse_qs(urlsplit(seen["path"]).query).keys()) == ["labels", "at"]

    @pytest.mark.bhv("operations097")
    async def test_content_json_query_param_is_the_object_serializer_output(
        self,
    ) -> None:
        api, seen = _capture_server()
        photo = PhotoMetadata(
            caption="a<b>&c",
            takenAt=datetime(2024, 1, 2, 3, 4, 5, tzinfo=timezone.utc),
            location=PhotoMetadataLocation(lat=1.5),
        )

        await api.search_store(SearchStoreOptions(q=photo))

        query = parse_qs(urlsplit(seen["path"]).query)
        assert query["q"] == [
            '{"caption":"a<b>&c","takenAt":"2024-01-02T03:04:05.000+00:00","location":{"lat":1.5}}'
        ]

    @pytest.mark.bhv("operations121")
    async def test_search_store_sends_the_content_header_x_filter_as_the_object_serializer_json(
        self,
    ) -> None:
        api, seen = _capture_server()

        await api.search_store(SearchStoreOptions(x_filter={"k": "v"}))

        assert seen["x_filter"] == '{"k":"v"}'

    @pytest.mark.bhv("serialization009")
    async def test_a_value_that_cannot_be_serialized_raises_the_serialization_error_before_any_output_is_produced(
        self,
    ) -> None:
        api, seen = _capture_server()

        with pytest.raises(SerializationException):
            await api.search_store(SearchStoreOptions(x_filter={"k": float("nan")}))  # type: ignore[dict-item]

        assert seen == {}

    @pytest.mark.bhv("operations139")
    async def test_a_time_query_parameter_keeps_its_fractional_seconds_when_non_zero(
        self,
    ) -> None:
        api, seen = _capture_server()

        await api.search_store(SearchStoreOptions(at=dt.time(10, 30, 0, 123456)))

        assert parse_qs(urlsplit(seen["path"]).query)["at"] == ["10:30:00.123"]

    @pytest.mark.bhv("operations107")
    async def test_get_by_swatch_omits_the_optional_query_parameter_and_header_when_they_are_not_set(
        self,
    ) -> None:
        api, seen = _capture_server()

        await api.search_store(SearchStoreOptions(at=dt.time(10, 30, 0)))

        assert parse_qs(urlsplit(seen["path"]).query)["at"] == ["10:30:00"]

    @pytest.mark.bhv("operations128")
    async def test_a_content_query_parameter_that_cannot_be_serialized_raises_a_serialization_error_sending_nothing(
        self,
    ) -> None:
        api, seen = _capture_server()
        photo = PhotoMetadata(location=PhotoMetadataLocation(lat=float("nan")))

        with pytest.raises(SerializationException):
            await api.search_store(SearchStoreOptions(q=photo))

        assert seen == {}


class _MethodRecordingApiClient:
    """In-memory transport that records the method and URL of every request."""

    def __init__(self) -> None:
        self.methods: list[str] = []
        self.urls: list[str] = []

    def send_request(
        self,
        method: str,
        url: str,
        headers: Dict[str, str],
        body: Any = None,
        no_redirect: bool = False,
        *,
        no_default_headers: bool = False,
    ) -> ApiHttpResponse:
        self.methods.append(method)
        self.urls.append(url)
        if method in ("GET", "PATCH"):
            return ApiHttpResponse(
                status_code=200,
                body='{"memoId":"m1"}',
                headers=ResponseHeaders({"content-type": "application/json"}),
            )
        return ApiHttpResponse(
            status_code=200 if method == "HEAD" else 204,
            body="",
            headers=ResponseHeaders({}),
        )


class TestStoreApiMemoOperations:
    """The memo operations pick their own server and HTTP method."""

    @pytest.mark.bhv("servers031")
    async def test_an_operation_under_a_path_item_with_its_own_servers_is_sent_to_a_server_chosen_from_them(
        self,
    ) -> None:
        from petstore_client.api.store_api import GetMemoServerMemos

        client = _MethodRecordingApiClient()
        api = StoreApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )

        memo = await api.get_memo("m1", GetMemoServerMemos())

        assert memo.memo_id == "m1"
        assert len(client.urls) == 1
        assert client.urls[0].startswith("https://memos.example.com/v1/store/memos/m1")

    @pytest.mark.bhv("operations166")
    async def test_a_patch_head_options_or_trace_operation_is_sent_with_its_own_http_method(
        self,
    ) -> None:
        from petstore_client.models.memo import Memo

        client = _MethodRecordingApiClient()
        api = StoreApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )

        await api.patch_memo("m1", Memo(memoId="m1"))
        await api.head_memo("m1")
        await api.options_memo("m1")
        await api.trace_memo("m1")

        assert client.methods == ["PATCH", "HEAD", "OPTIONS", "TRACE"]


class TestGetMemoResponseHeaders:
    """The typed response headers of get_memo read the raw response header map."""

    @pytest.mark.bhv("headers501")
    def test_typed_response_headers_read_each_declared_header_in_its_type_leaving_absent_ones_empty(
        self,
    ) -> None:
        headers = GetMemoResponseHeaders.from_headers(
            ResponseHeaders({"x-revision": "7", "X-LABELS": "a, b"})
        )

        assert headers.x_revision == 7
        assert headers.x_labels == ["a", "b"]
        assert headers.x_archived is None

    @pytest.mark.bhv("headers502")
    def test_a_response_header_that_does_not_parse_as_its_declared_type_raises_a_serialization_error(
        self,
    ) -> None:
        with pytest.raises(SerializationException) as excinfo:
            GetMemoResponseHeaders.from_headers(
                ResponseHeaders({"x-revision": "seven"})
            )

        assert (
            excinfo.value.message
            == "Response header 'X-Revision' is not a valid integer: 'seven'"
        )

        with pytest.raises(SerializationException) as too_wide:
            GetMemoResponseHeaders.from_headers(
                ResponseHeaders({"x-revision": "3000000000"})
            )

        assert (
            too_wide.value.message
            == "Response header 'X-Revision' is not a valid integer: '3000000000'"
        )

    @pytest.mark.bhv("headers800")
    def test_a_date_time_response_header_is_read_into_the_date_time_type(self) -> None:
        headers = GetMemoResponseHeaders.from_headers(
            ResponseHeaders({"x-expires-at": "2024-05-06T07:08:09.123+02:00"})
        )

        assert headers.x_expires_at is not None
        assert round(headers.x_expires_at.timestamp() * 1000) == 1714972089123

    @pytest.mark.bhv("headers801")
    def test_a_date_time_response_header_that_is_not_rfc3339_raises_a_serialization_error(
        self,
    ) -> None:
        with pytest.raises(SerializationException) as excinfo:
            GetMemoResponseHeaders.from_headers(
                ResponseHeaders({"x-expires-at": "soon"})
            )

        assert (
            excinfo.value.message
            == "Response header 'X-Expires-At' is not a valid date-time: 'soon'"
        )

    @pytest.mark.bhv("headers802")
    def test_a_header_declared_on_a_404_response_is_read_in_its_declared_type_whatever_the_case_of_its_name_and_an_absent_one_stays_empty(
        self,
    ) -> None:
        headers = GetMemo404ResponseHeaders.from_headers(
            ResponseHeaders({"x-request-id": "r1", "RETRY-AFTER": "7"})
        )

        assert headers.x_request_id == "r1"
        assert headers.retry_after == 7

        absent = GetMemo404ResponseHeaders.from_headers(ResponseHeaders({}))

        assert absent.x_request_id is None
        assert absent.retry_after is None

    @pytest.mark.bhv("headers803")
    def test_a_header_declared_on_a_5_xx_response_is_read_in_its_declared_type_and_an_absent_one_stays_empty(
        self,
    ) -> None:
        headers = GetMemoServerResponseHeaders.from_headers(
            ResponseHeaders({"x-trace-id": "t1"})
        )

        assert headers.x_trace_id == "t1"

        absent = GetMemoServerResponseHeaders.from_headers(ResponseHeaders({}))

        assert absent.x_trace_id is None


class TestStoreApiBuiltRequests:
    @pytest.mark.bhv("operations962")
    async def test_the_built_request_of_an_event_stream_has_the_headers_that_every_event_stream_sends(
        self,
    ) -> None:
        api = StoreApi(config=Configuration(base_url="http://localhost"))
        stream = await api.follow_orders_stream_as_request()
        assert stream.headers["Accept"] == "text/event-stream"
        assert (stream.headers["Cache-Control"], stream.headers["Accept-Encoding"]) == (
            "no-cache",
            "identity",
        )
        plain = await api.follow_orders_as_request()
        assert "Cache-Control" not in plain.headers
