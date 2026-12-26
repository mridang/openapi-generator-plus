"""Integration tests for the Pet API endpoints."""

import datetime
import json

import pytest
from http.server import BaseHTTPRequestHandler
from typing import Any, Callable, Dict, List, Optional, cast
from pprint import pformat
from urllib.parse import unquote
from petstore_client.api.base_api import _ApiCall
from petstore_client.api.pet_api import (
    PetApiProtocol,
    GetExternalPetInfoServer,
    GetPetByIdServer,
    GetMultiServerPetInfoServerChannel,
    GetMultiServerPetInfoServerMirror,
    GetMultiServerPetInfoServerMirrorRegion,
    GetMultiServerPetInfoServerPrimary,
    GetMultiServerPetInfoServerRegional,
    GetMultiServerPetInfoServerRegionalRegion,
    GetStagingPetInfoServerEnvironment,
    GetStagingPetInfoServerStagingServer,
    GetStagingPetInfoServerVersion,
    PetApi,
)
from petstore_client.api.options.add_pet_label_form_options import (
    AddPetLabelFormOptions,
)
from petstore_client.api.options.add_pet_options import AddPetOptions
from petstore_client.api.options.attach_pet_files_options import AttachPetFilesOptions
from petstore_client.api.options.add_pet_photos_options import AddPetPhotosOptions
from petstore_client.api.options.delete_pet_options import DeletePetOptions
from petstore_client.api.options.find_pets_by_status_options import (
    FindPetsByStatusOptions,
)
from petstore_client.api.options.get_pet_by_id_options import GetPetByIdOptions
from petstore_client.api.options.get_pet_by_name_options import GetPetByNameOptions
from petstore_client.api.options.get_pet_by_note_options import GetPetByNoteOptions
from petstore_client.api.options.get_pet_photo_options import GetPetPhotoOptions
from petstore_client.api.options.get_pet_summary_options import GetPetSummaryOptions
from petstore_client.api.options.get_pet_tag_options import GetPetTagOptions
from petstore_client.api.options.set_pet_preferences_options import (
    SetPetPreferencesOptions,
)
from petstore_client.api.options.upload_pet_certificate_options import (
    UploadPetCertificateOptions,
)
from petstore_client.api.options.upload_pet_document_options import (
    UploadPetDocumentOptions,
)
from petstore_client.auth.bearer_authenticator import BearerAuthenticator
from petstore_client.auth.api_key_authenticator import ApiKeyAuthenticator
from petstore_client.auth.api_key_location import ApiKeyLocation
from petstore_client.api_client import ApiClient
from petstore_client.api_http_response import ApiHttpResponse, ResponseHeaders
from petstore_client.body_source import BodySource
from petstore_client.call_hook import CallInfo, CallObserver
from petstore_client.operation_metadata import OperationMetadata, SecurityRequirement
from petstore_client.configuration import Configuration
from petstore_client.default_api_client import DefaultApiClient
from petstore_client.api.store_api import StoreApi
from petstore_client.stream_options import StreamOptions
from petstore_client.transport_options import TransportOptions
from petstore_client.errors import ApiException
from petstore_client.errors.internal_server_error_exception import (
    InternalServerErrorException,
)
from petstore_client.errors.not_found_exception import NotFoundException
from petstore_client.errors.serialization_exception import SerializationException
from petstore_client.models.api_response import ApiResponse
from petstore_client.models.tag import Tag
from petstore_client.models.category import Category
from petstore_client.models.medication import Medication
from petstore_client.models.pet import Pet, PetDict, PetStatusEnum
from petstore_client.models.swatch import Swatch
from petstore_client.models.pet_criteria import PetCriteria
from petstore_client.models.pet_treatment import PetTreatment
from petstore_client.models.pet_passport import PetPassport
from petstore_client.models.photo_metadata import PhotoMetadata
from petstore_client.models.set_pet_avatar_thumbnail_request import (
    SetPetAvatarThumbnailRequest,
)


class _RecordingApiClient:
    """In-memory transport that records the outbound request."""

    def __init__(self) -> None:
        self.calls = 0
        self.headers: Dict[str, str] = {}
        self.body: Any = None
        self.url = ""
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
        self.calls += 1
        self.headers = headers
        self.body = body
        self.url = url
        return ApiHttpResponse(
            status_code=200,
            body=self.reply,
            headers=ResponseHeaders({"content-type": "application/json"}),
        )


async def _capture_get(
    mount: Any,
    call: Any,
    content_type: str = "application/json",
    reply: bytes = b'{"id":1,"name":"x","photoUrls":[]}',
    scheme_authenticators: Optional[Callable[[str], Dict[str, Any]]] = None,
) -> Dict[str, Any]:
    """Run ``call(api)`` against the shared test server and return the raw
    request target and headers the server received."""
    captured: Dict[str, Any] = {}

    class Handler(BaseHTTPRequestHandler):
        def do_GET(self) -> None:
            captured["path"] = self.path
            captured["headers"] = dict(self.headers.items())
            captured["header_lines"] = list(self.headers.items())
            self.send_response(200)
            self.send_header("Content-Type", content_type)
            self.end_headers()
            self.wfile.write(reply)

        def do_POST(self) -> None:
            length = int(self.headers.get("Content-Length", 0))
            captured["body"] = self.rfile.read(length).decode() if length else ""
            self.do_GET()

        def log_message(self, format: str, *args: object) -> None:
            pass

    base_url = mount(Handler)
    config = Configuration.builder().base_url(base_url).build()
    auth = (
        scheme_authenticators(base_url) if scheme_authenticators is not None else None
    )
    captured["result"] = await call(PetApi(config=config, scheme_authenticators=auth))
    return captured


class TestPetApi:
    """Test suite for PetApi operations."""

    @pytest.fixture(autouse=True)
    def setup(self, api_base_url: Any) -> None:
        config = (
            Configuration.builder()
            .base_url(api_base_url)
            .default_header("Authorization", "Bearer test-token")
            .build()
        )
        self.api = PetApi(config=config)

    @pytest.mark.bhv("operations022")
    async def test_adding_a_pet_sends_the_pet_and_returns_the_stored_pet(self) -> None:
        pet = Pet(
            id=12345,
            name="TestDog",
            photoUrls={"http://example.com/photo.jpg"},
            status=PetStatusEnum.AVAILABLE,
        )

        result = await self.api.add_pet(pet, AddPetOptions())

        assert result is not None
        assert result.name is not None

    @pytest.mark.bhv("operations039")
    async def test_finding_pets_by_status_returns_the_matching_pets(self) -> None:
        result = await self.api.find_pets_by_status(
            FindPetsByStatusOptions(status="available")
        )

        assert isinstance(result, list)
        assert len(result) > 0
        assert isinstance(result[0], Pet)

    @pytest.mark.bhv("operations041")
    async def test_find_pets_by_status_omitting_status_sends_no_status_key_in_query(
        self, mount: Any
    ) -> None:
        # Regression: `status` is an optional query parameter declared
        # allowEmptyValue:true. When the caller omits it (status left as None),
        # the SDK must NOT transmit a bare `status=` key — allowEmptyValue only
        # permits an empty value IF the client chooses to send the key, it does
        # not force the key onto the wire. Capture the outgoing request path and
        # assert the query string carries no `status=` at all.
        captured: Dict[str, str] = {}

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self) -> None:
                captured["path"] = self.path
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(b"[]")

            def log_message(self, format: str, *args: object) -> None:
                pass

        base_url = mount(Handler)

        config = Configuration.builder().base_url(base_url).build()
        api = PetApi(config=config)

        await api.find_pets_by_status(FindPetsByStatusOptions())

        assert "status=" not in captured.get("path", "")

    @pytest.mark.bhv("operations040")
    async def test_find_pets_by_status_explicit_empty_status_sends_status_key_in_query(
        self, mount: Any
    ) -> None:
        # Counterpart to the omission case: when the caller explicitly provides
        # an empty string for `status`, allowEmptyValue:true means the SDK must
        # send the key with an empty value, so `status=` is present on the wire.
        captured: Dict[str, str] = {}

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self) -> None:
                captured["path"] = self.path
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(b"[]")

            def log_message(self, format: str, *args: object) -> None:
                pass

        base_url = mount(Handler)

        config = Configuration.builder().base_url(base_url).build()
        api = PetApi(config=config)

        await api.find_pets_by_status(FindPetsByStatusOptions(status=""))

        assert "status=" in captured.get("path", "")

    @pytest.mark.bhv("operations047")
    async def test_getting_a_pet_by_id_returns_that_pet(self) -> None:
        result = await self.api.get_pet_by_id(1)

        assert result is not None
        assert result.id is not None
        assert result.name is not None

    @pytest.mark.bhv("operations087")
    async def test_updating_a_pet_sends_the_pet_and_returns_the_updated_pet(
        self,
    ) -> None:
        pet = Pet(
            id=1,
            name="UpdatedDog",
            photoUrls={"http://example.com/updated.jpg"},
            status=PetStatusEnum.PENDING,
        )

        result = await self.api.update_pet(1, pet)

        assert result is not None

    @pytest.mark.bhv("operations027")
    async def test_deleting_a_pet_sends_the_delete_request_and_returns_nothing(
        self,
    ) -> None:
        await self.api.delete_pet(1, DeletePetOptions())

        assert True

    @pytest.mark.bhv("operations070")
    async def test_setting_a_pet_avatar_uploads_the_avatar_bytes(self) -> None:
        await self.api.set_pet_avatar_jpeg(1, BodySource.of(b"\xff\xd8\xff"))

        assert True

    @pytest.mark.bhv("operations073")
    async def test_set_pet_avatar_streams_raw_bytes_with_declared_content_type(
        self, mount: Any
    ) -> None:
        # Regression: setPetAvatar declares a request body of type:string
        # format:binary with the declared Content-Type image/jpeg. The SDK must
        # put the RAW bytes on the wire unchanged — NOT a JSON int-array like
        # [255,216,...], NOT base64, NOT JSON-marshaled in any way — and must
        # send the declared Content-Type (image/jpeg), NOT override it to
        # application/octet-stream or application/json. Capture the outgoing
        # request body and Content-Type header and assert both.
        payload = b"\xff\xd8\xff\xe0"  # JPEG SOI marker
        captured: Dict[str, Any] = {}

        class Handler(BaseHTTPRequestHandler):
            def do_PUT(self) -> None:
                length = int(self.headers.get("Content-Length", 0))
                captured["body"] = self.rfile.read(length)
                captured["content_type"] = self.headers.get("Content-Type")
                self.send_response(200)
                self.end_headers()

            def log_message(self, format: str, *args: object) -> None:
                pass

        base_url = mount(Handler)

        config = Configuration.builder().base_url(base_url).build()
        api = PetApi(config=config)

        await api.set_pet_avatar_jpeg(1, BodySource.of(payload))

        assert captured.get("body") == payload
        assert captured.get("content_type") == "image/jpeg"

    @pytest.mark.bhv("operations150")
    async def test_set_pet_avatar_as_png_sends_the_image_png_variant(
        self, mount: Any
    ) -> None:
        # setPetAvatarPng is the image/png variant of setPetAvatar (D261): it takes the same raw
        # body source and sends the declared image/png Content-Type, not the plain method's JSON.
        payload = b"\x89PNG\r\n\x1a\n"  # PNG signature
        captured: Dict[str, Any] = {}

        class Handler(BaseHTTPRequestHandler):
            def do_PUT(self) -> None:
                length = int(self.headers.get("Content-Length", 0))
                captured["body"] = self.rfile.read(length)
                captured["content_type"] = self.headers.get("Content-Type")
                self.send_response(200)
                self.end_headers()

            def log_message(self, format: str, *args: object) -> None:
                pass

        base_url = mount(Handler)

        config = Configuration.builder().base_url(base_url).build()
        api = PetApi(config=config)

        await api.set_pet_avatar_png(1, BodySource.of(payload))

        assert captured.get("body") == payload
        assert captured.get("content_type") == "image/png"

    @pytest.mark.bhv("operations850")
    async def test_upload_pet_scan_sends_the_chosen_type_inside_the_declared_media_range(
        self, mount: Any
    ) -> None:
        # upload_pet_scan declares its request body under image/* and its
        # response under */* (D216): the caller picks the concrete type inside
        # the range, application/octet-stream is sent when it picks none, the
        # Accept header is the declared */*, the bytes go out and come back
        # verbatim, and a type outside the range or a range itself is refused.
        payload = b"RIFF"
        captured: List[Dict[str, Any]] = []

        class Handler(BaseHTTPRequestHandler):
            def do_PUT(self) -> None:
                length = int(self.headers.get("Content-Length", 0))
                captured.append(
                    {
                        "body": self.rfile.read(length),
                        "content_type": self.headers.get("Content-Type"),
                        "accept": self.headers.get("Accept"),
                    }
                )
                scan = b"processed-scan"
                self.send_response(200)
                self.send_header("Content-Type", "image/png")
                self.send_header("Content-Length", str(len(scan)))
                self.end_headers()
                self.wfile.write(scan)

            def log_message(self, format: str, *args: object) -> None:
                pass

        base_url = mount(Handler)

        api = PetApi(config=Configuration.builder().base_url(base_url).build())

        chosen = await api.upload_pet_scan(
            1, BodySource.of(payload), request_content_type="image/webp"
        )
        assert await chosen.read_all() == b"processed-scan"
        default = await api.upload_pet_scan(1, BodySource.of(payload))
        assert await default.read_all() == b"processed-scan"
        for refused in ("text/plain", "image/*"):
            with pytest.raises(ValueError) as excinfo:
                await api.upload_pet_scan(
                    1, BodySource.of(payload), request_content_type=refused
                )
            assert str(excinfo.value) == (
                f"Unsupported request content-type '{refused}' for upload_pet_scan; declared types are [image/*]"
            )

        assert [entry["content_type"] for entry in captured] == [
            "image/webp",
            "application/octet-stream",
        ]
        assert [entry["accept"] for entry in captured] == ["*/*", "*/*"]
        assert captured[0]["body"] == payload

    @pytest.mark.bhv("operations045")
    async def test_getting_a_pet_avatar_returns_the_avatar_bytes(self) -> None:
        result = await self.api.get_pet_avatar(1)

        assert result is not None
        result.close()

    @pytest.mark.bhv("streaming009")
    async def test_a_stream_exposes_the_status_and_the_lower_cased_response_headers(
        self,
    ) -> None:
        stream = await self.api.get_pet_avatar(1)
        async with stream:
            assert stream.status_code == 200
            assert "content-type" in stream.headers
            assert all(name == name.lower() for name in stream.headers)

        info = await self.api.get_pet_avatar_with_http_info(1)
        assert info.data is not None
        async with info.data as streamed:
            assert info.status_code == streamed.status_code
            assert {name: info.headers.get_all(name) for name in info.headers} == {
                name: streamed.headers.get_all(name) for name in streamed.headers
            }
            assert info.raw_body == ""

    @pytest.mark.bhv("operations046")
    async def test_getting_a_pet_avatar_thumbnail_returns_the_thumbnail_bytes(
        self,
    ) -> None:
        result = await self.api.get_pet_avatar_thumbnail(1)

        assert result is not None

    @pytest.mark.bhv("operations074")
    async def test_setting_a_pet_avatar_thumbnail_uploads_the_thumbnail_bytes(
        self,
    ) -> None:
        request = SetPetAvatarThumbnailRequest(actual_instance=b"\x89PNG")

        await self.api.set_pet_avatar_thumbnail(1, request)

        assert True

    @pytest.mark.bhv("operations090")
    async def test_uploading_a_pet_certificate_sends_the_certificate_and_returns_the_result(
        self,
    ) -> None:
        result = await self.api.upload_pet_certificate(
            1, UploadPetCertificateOptions(file=BodySource.of(b"cert-data"))
        )

        assert result is not None
        assert isinstance(result, ApiResponse)

    @pytest.mark.bhv("operations091")
    async def test_uploading_a_pet_document_sends_the_document_and_returns_the_result(
        self,
    ) -> None:
        result = await self.api.upload_pet_document(
            1,
            UploadPetDocumentOptions(
                file=BodySource.of(b"doc-data"),
                document_type="vaccination_record",
                notes="Annual checkup",
            ),
        )

        assert result is not None
        assert isinstance(result, ApiResponse)

    @pytest.mark.bhv("operations095")
    async def test_upload_pet_document_sends_primitive_fields_as_plain_text_parts(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.upload_pet_document(
                1,
                UploadPetDocumentOptions(
                    file=BodySource.of(b"doc-data"),
                    is_primary=True,
                    page_count=3,
                    taken_at=datetime.datetime(
                        2024, 1, 15, 10, 30, tzinfo=datetime.timezone.utc
                    ),
                    swatch=Swatch.RED,
                ),
            ),
            "application/json",
            b"{}",
        )
        body = captured["body"]
        for name, text in [
            ("isPrimary", "true"),
            ("pageCount", "3"),
            ("takenAt", "2024-01-15T10:30:00.000+00:00"),
            ("swatch", "red"),
        ]:
            assert f'name="{name}"\r\n\r\n{text}\r\n' in body

    @pytest.mark.parametrize(
        ("channel", "expected"),
        [
            (
                GetMultiServerPetInfoServerChannel.A_B,
                "https://eu.mirror.example.com/a&b/v1",
            ),
            (
                GetMultiServerPetInfoServerChannel.IT_S,
                "https://eu.mirror.example.com/it's/v1",
            ),
        ],
    )
    @pytest.mark.bhv("operations084")
    def test_the_mirror_operation_server_resolves_reserved_characters_raw(
        self, channel: GetMultiServerPetInfoServerChannel, expected: str
    ) -> None:
        server = GetMultiServerPetInfoServerMirror(
            GetMultiServerPetInfoServerMirrorRegion.EU, channel
        )
        assert server.get_url() == expected

    @pytest.mark.bhv("operations060")
    async def test_get_pet_tag_uses_the_matrix_and_label_path_styles(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(mount, lambda api: api.get_pet_tag(7, "cute"))
        assert captured["path"].startswith("/pet/;petId=7/tag/.cute")

    @pytest.mark.bhv("operations165")
    async def test_a_path_parameter_is_written_using_the_serialization_style_the_operation_declares(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(mount, lambda api: api.get_pet_tag(9, "nice"))
        assert captured["path"].startswith("/pet/;petId=9/tag/.nice")

    @pytest.mark.bhv("operations044")
    async def test_find_pets_by_status_sends_the_deep_object_filter_as_bracketed_pairs(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.find_pets_by_status(
                FindPetsByStatusOptions(filter={"color": "red", "size": "xl"})
            ),
            "application/json",
            b"[]",
        )
        assert "filter%5Bcolor%5D=red&filter%5Bsize%5D=xl" in captured["path"]

    @pytest.mark.bhv("operations021")
    async def test_a_digit_leading_query_parameter_keeps_its_wire_name(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.find_pets_by_status(FindPetsByStatusOptions(n2nd_page=3)),
            "application/json",
            b"[]",
        )
        assert "2ndPage=3" in captured["path"]
        assert "n2nd" not in captured["path"]

    @pytest.mark.bhv("langpython267")
    async def test_add_pet_given_the_dict_form_sends_the_body_of_the_model_and_returns_a_model(
        self,
    ) -> None:
        sent = _RecordingApiClient()
        sent.reply = '{"id":1,"name":"rex","photoUrls":[]}'
        api = PetApi(api_client=sent, config=Configuration(base_url="http://localhost"))
        await api.add_pet(Pet(name="rex", photoUrls={"a"}, category=Category(id=1)))
        from_model = sent.body

        added = await api.add_pet(
            {"name": "rex", "photoUrls": ["a"], "category": {"id": 1}}
        )

        assert sent.body == from_model
        assert isinstance(added, Pet)

    @pytest.mark.bhv("langpython262")
    async def test_a_dict_that_does_not_fit_the_model_is_refused_before_anything_is_sent(
        self,
    ) -> None:
        client = _RecordingApiClient()
        api = PetApi(
            api_client=client, config=Configuration(base_url="http://localhost")
        )
        misspelled = cast(PetDict, {"nmae": "secret-value", "photoUrls": []})

        with pytest.raises(
            SerializationException, match="name: Field required"
        ) as refused:
            await api.add_pet(misspelled)

        assert "secret-value" not in str(refused.value)
        assert client.calls == 0

    @pytest.mark.bhv("langpython263")
    async def test_an_options_object_takes_the_dict_form_of_a_model_parameter(
        self,
    ) -> None:
        options = GetPetTagOptions(criteria={"breed": "lab", "min_age": 3})

        assert options.criteria == PetCriteria(breed="lab", min_age=3)

    @pytest.mark.bhv("misc083")
    async def test_a_raw_query_given_per_call_is_appended_after_the_encoded_parameters_exactly_as_written(
        self,
    ) -> None:
        client = _RecordingApiClient()
        client.reply = "[]"
        api = PetApi(
            api_client=client, config=Configuration(base_url="http://localhost")
        )

        await api.find_pets_by_status(
            FindPetsByStatusOptions(status="sold", raw_query="a=1&a=2&b=%20x%2B&c=%7E")
        )

        assert client.url.partition("?")[2] == "status=sold&a=1&a=2&b=%20x%2B&c=%7E"

    @pytest.mark.bhv("options970")
    async def test_the_default_query_parameters_are_added_to_every_request_after_the_parameters_of_the_call_and_before_its_raw_query(
        self,
    ) -> None:
        client = _RecordingApiClient()
        client.reply = "[]"
        config = (
            Configuration.builder()
            .base_url("http://localhost")
            .default_query_params(
                {
                    "tenant": "a b",
                    "version": 2,
                    "beta": True,
                    "tag": ["x", None, "y"],
                    "none": None,
                }
            )
            .build()
        )
        api = PetApi(api_client=client, config=config)

        await api.find_pets_by_status(
            FindPetsByStatusOptions(status="sold", raw_query="z=1")
        )
        assert (
            client.url.partition("?")[2]
            == "status=sold&tenant=a%20b&version=2&beta=true&tag=x&tag=y&z=1"
        )

        await api.find_pets_by_status()
        assert (
            client.url.partition("?")[2]
            == "tenant=a%20b&version=2&beta=true&tag=x&tag=y"
        )

    @pytest.mark.bhv("options971")
    async def test_a_default_query_parameter_is_left_out_when_the_call_sends_the_same_name_as_a_parameter_or_in_its_raw_query(
        self,
    ) -> None:
        client = _RecordingApiClient()
        client.reply = "[]"
        config = Configuration(
            base_url="http://localhost",
            default_query_params={"status": "pending", "tenant": "one"},
        )
        api = PetApi(api_client=client, config=config)

        await api.find_pets_by_status(
            FindPetsByStatusOptions(status="sold", raw_query="tenant=two")
        )

        assert client.url.partition("?")[2] == "status=sold&tenant=two"

    @pytest.mark.parametrize("raw_query", ["a b", "a#b", "%zz", "caf\u00e9"])
    @pytest.mark.bhv("options800")
    async def test_a_raw_query_holding_a_character_that_is_not_allowed_in_a_url_query_or_an_incomplete_percent_encoding_is_refused_before_any_request_with_the_canonical_message(
        self, raw_query: str
    ) -> None:
        client = _RecordingApiClient()
        client.reply = "[]"
        api = PetApi(
            api_client=client, config=Configuration(base_url="http://localhost")
        )

        with pytest.raises(ValueError) as refused:
            await api.find_pets_by_status(FindPetsByStatusOptions(raw_query=raw_query))

        assert str(refused.value) == (
            "Invalid raw query: must hold only URL query characters and complete percent-encodings"
        )
        assert client.calls == 0

    @pytest.mark.bhv("options801")
    async def test_a_raw_query_on_a_call_with_no_query_parameters_starts_the_query_and_an_empty_one_adds_nothing(
        self,
    ) -> None:
        client = _RecordingApiClient()
        client.reply = "[]"
        api = PetApi(
            api_client=client, config=Configuration(base_url="http://localhost")
        )

        await api.find_pets_by_status(FindPetsByStatusOptions(raw_query="a=1"))
        assert client.url.partition("?")[2] == "a=1"

        await api.find_pets_by_status(
            FindPetsByStatusOptions(status="sold", raw_query="")
        )
        assert client.url.partition("?")[2] == "status=sold"

    @pytest.mark.bhv("options802")
    async def test_a_raw_body_on_a_call_with_a_json_object_body_is_merged_after_the_documented_properties_in_the_order_of_the_map_and_a_key_named_like_a_documented_property_replaces_its_value_in_place(
        self,
    ) -> None:
        client = _RecordingApiClient()
        client.reply = '{"id":1,"name":"x","photoUrls":[]}'
        api = PetApi(
            api_client=client, config=Configuration(base_url="http://localhost")
        )
        pet = Pet(id=1, name="Rex", photoUrls={"a"})

        await api.add_pet(pet)
        plain_text = client.body
        await api.add_pet(
            pet,
            AddPetOptions(
                raw_body={"zeta": 1, "name": "Max", "alpha": {"b": 2, "a": 1}}
            ),
        )

        assert list(json.loads(client.body)) == [
            *json.loads(plain_text),
            "zeta",
            "alpha",
        ]
        assert (
            client.body
            == plain_text[:-1].replace('"name":"Rex"', '"name":"Max"')
            + ',"zeta":1,"alpha":{"b":2,"a":1}}'
        )

    @pytest.mark.bhv("options803")
    async def test_a_raw_body_on_a_call_with_no_request_body_is_the_whole_json_body_with_the_content_type_application_json_and_an_empty_raw_body_adds_nothing_and_creates_no_body(
        self,
    ) -> None:
        client = _RecordingApiClient()
        client.reply = "[]"
        api = PetApi(
            api_client=client, config=Configuration(base_url="http://localhost")
        )

        await api.find_pets_by_status(
            FindPetsByStatusOptions(raw_body={"b": 1, "a": "x"})
        )
        assert client.body == '{"b":1,"a":"x"}'
        assert {name.lower(): value for name, value in client.headers.items()}[
            "content-type"
        ] == "application/json"

        await api.find_pets_by_status(FindPetsByStatusOptions(raw_body={}))
        assert client.body is None
        assert "content-type" not in {name.lower() for name in client.headers}

        await api.find_pets_by_status(FindPetsByStatusOptions(raw_body=None))
        assert client.body is None

    @pytest.mark.bhv("options804")
    async def test_a_raw_body_on_a_call_whose_request_body_is_not_a_json_object_is_refused_before_any_request_with_the_canonical_message(
        self,
    ) -> None:
        client = _RecordingApiClient()
        api = PetApi(
            api_client=client, config=Configuration(base_url="http://localhost")
        )
        message = "rawBody can only be added to a JSON object body"

        with pytest.raises(ValueError) as multipart:
            await api.attach_pet_files(
                1, AttachPetFilesOptions(file=BodySource.of(b"x"), raw_body={"a": 1})
            )
        with pytest.raises(ValueError) as form:
            await api.add_pet_label_form(
                1, AddPetLabelFormOptions(label="x", raw_body={"a": 1})
            )
        with pytest.raises(ValueError) as array:
            await api._invoke_api_for_result(
                _ApiCall(
                    "POST",
                    "/x",
                    {},
                    {},
                    [1, 2],
                    ["application/json"],
                    "application/json",
                    request_options=AddPetOptions(raw_body={"a": 1}),
                )
            )
        with pytest.raises(ValueError) as scalar:
            await api._invoke_api_for_result(
                _ApiCall(
                    "POST",
                    "/x",
                    {},
                    {},
                    "text",
                    ["application/json"],
                    "application/json",
                    request_options=AddPetOptions(raw_body={"a": 1}),
                )
            )

        assert [str(error.value) for error in (multipart, form, array, scalar)] == [
            message
        ] * 4
        assert client.calls == 0

    @pytest.mark.bhv("options805")
    async def test_a_raw_body_value_of_null_is_sent_as_json_null_nested_maps_and_lists_keep_their_shape_and_a_raw_body_given_to_one_call_does_not_change_the_next_call_of_the_client(
        self,
    ) -> None:
        client = _RecordingApiClient()
        client.reply = "[]"
        api = PetApi(
            api_client=client, config=Configuration(base_url="http://localhost")
        )
        options = FindPetsByStatusOptions(
            raw_body={"gone": None, "m": {"z": [1, {"y": None}], "a": True}}
        )

        await api.find_pets_by_status(options)
        assert client.body == '{"gone":null,"m":{"z":[1,{"y":null}],"a":true}}'

        await api.find_pets_by_status()
        assert client.body is None
        await api.find_pets_by_status(options)
        assert client.body == '{"gone":null,"m":{"z":[1,{"y":null}],"a":true}}'

    @pytest.mark.bhv("operations023")
    async def test_adding_pet_photos_sends_the_photos_and_returns_the_pet(self) -> None:
        metadata = PhotoMetadata(caption="Test photo", isPrimary=True)

        result = await self.api.add_pet_photos(
            1, AddPetPhotosOptions(files=[BodySource.of(b"photo1")], metadata=metadata)
        )

        assert result is not None
        assert isinstance(result, list)

    @pytest.mark.bhv("misc004")
    def test_calling_an_operation_with_required_fields_and_no_options_object_names_the_first_missing_field(
        self,
    ) -> None:
        with pytest.raises(TypeError, match="options"):
            cast(Any, self.api).get_pet_summary(7, datetime.date(2024, 1, 5))

    @pytest.mark.bhv("misc007")
    async def test_a_missing_required_path_parameter_and_options_object_are_named_and_nothing_is_sent(
        self,
    ) -> None:
        class _Capturing(ApiClient):
            captured_url = ""

            def send_request(
                self,
                method: str,
                url: str,
                headers: dict,
                body: Any = None,
                no_redirect: bool = False,
                *,
                no_default_headers: bool = False,
            ) -> ApiHttpResponse:
                self.captured_url = url
                return ApiHttpResponse(
                    status_code=200,
                    body="{}",
                    headers=ResponseHeaders({"content-type": "application/json"}),
                )

        client = _Capturing()
        api = PetApi(
            api_client=client, config=Configuration(base_url="http://localhost")
        )

        with pytest.raises(ValueError, match="Missing the required parameter 'asOf'"):
            await api.get_pet_summary(
                7, cast(Any, None), GetPetSummaryOptions(session="s")
            )
        assert client.captured_url == ""

    @pytest.mark.bhv("misc009")
    async def test_an_operation_called_without_an_options_object_sends_none_of_the_per_call_headers(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(mount, lambda api: api.get_pet_by_id(1))
        assert not any(name.lower() == "x-per-call" for name in captured["headers"])

    @pytest.mark.bhv("misc010")
    def test_an_operation_whose_options_have_required_fields_refuses_a_call_that_omits_the_options(
        self,
    ) -> None:
        # Parity with the other 11 SDKs: when an operation's Options object has
        # required fields, the options argument is required (no default). Omitting
        # it must raise TypeError at call time, not silently pass None through.
        with pytest.raises(TypeError):
            cast(Any, self.api).add_pet_photos(1)

    @pytest.mark.bhv("operations035")
    async def test_downloading_a_pet_document_returns_the_document_stream(self) -> None:
        result = await self.api.download_pet_document(1, 1)

        assert result is not None
        result.close()

    @pytest.mark.bhv("operations055")
    async def test_getting_a_pet_photo_returns_the_photo_bytes(self) -> None:
        result = await self.api.get_pet_photo(1, 1)

        assert result is not None
        result.close()

    @pytest.mark.bhv("operations501")
    async def test_a_per_call_accept_header_replaces_the_declared_response_media_types_on_the_wire(
        self, mount: Any
    ) -> None:
        async def call(api: PetApi) -> None:
            stream = await api.get_pet_photo(
                1, 1, GetPetPhotoOptions(headers={"Accept": "image/png"})
            )
            stream.close()

        captured = await _capture_get(
            mount, call, content_type="image/png", reply=b"png"
        )

        assert [
            value
            for name, value in captured["header_lines"]
            if name.lower() == "accept"
        ] == ["image/png"]

    @pytest.mark.bhv("operations502")
    async def test_a_method_named_for_a_non_primary_media_type_sends_only_that_type_in_accept(
        self, mount: Any
    ) -> None:
        async def call(api: PetApi) -> None:
            stream = await api.get_pet_photo_jpeg(1, 1)
            stream.close()

        captured = await _capture_get(
            mount, call, content_type="image/jpeg", reply=b"jpg"
        )

        assert [
            value
            for name, value in captured["header_lines"]
            if name.lower() == "accept"
        ] == ["image/jpeg"]

    @pytest.mark.bhv("operations503")
    async def test_a_call_without_a_per_call_accept_sends_every_declared_media_type_in_order(
        self, mount: Any
    ) -> None:
        async def call(api: PetApi) -> None:
            stream = await api.get_pet_photo(1, 1)
            stream.close()

        captured = await _capture_get(
            mount, call, content_type="image/jpeg", reply=b"jpg"
        )

        assert [
            value
            for name, value in captured["header_lines"]
            if name.lower() == "accept"
        ] == ["image/jpeg, image/png, application/json"]

    @pytest.mark.bhv("operations053")
    async def test_getting_a_pet_passport_returns_the_passport_with_its_fields(
        self,
    ) -> None:
        result = await self.api.get_pet_passport(1)

        assert result is not None
        assert isinstance(result, PetPassport)

    @pytest.mark.bhv("operations151")
    async def test_a_passport_in_a_second_media_type_with_the_same_schema_decodes_to_the_same_model(
        self, mount: Any
    ) -> None:
        # D261: application/json and application/vnd.petstore.passport+json share one schema, so
        # the one method decodes the body whichever Content-Type the server sends.
        body = b'{"thumbnail": "dGVzdC10aHVtYm5haWw="}'

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self) -> None:
                self.send_response(200)
                self.send_header(
                    "Content-Type", "application/vnd.petstore.passport+json"
                )
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def log_message(self, format: str, *args: object) -> None:
                pass

        base_url = mount(Handler)

        config = Configuration.builder().base_url(base_url).build()
        result = await PetApi(config=config).get_pet_passport(1)

        assert isinstance(result, PetPassport)

    @pytest.mark.bhv("operations058")
    async def test_getting_a_pet_tag_returns_the_tag(self) -> None:
        result = await self.api.get_pet_tag(
            5, "cute", GetPetTagOptions(colors=["blue", "black"], sizes=["S", "M"])
        )

        assert result is not None

    @pytest.mark.bhv("operations068")
    async def test_get_pet_tag_serializes_optional_array_query_params_as_styled_values(
        self, mount: Any
    ) -> None:
        # WAVE D OPTIONAL-ARRAY-PARAM: getPetTag declares two OPTIONAL array query
        # parameters, `colors` (style pipeDelimited, explode false) and `sizes`
        # (style spaceDelimited, explode false). When set to multiple values the
        # SDK must encode each as the declared OAS style — `colors=blue|black`
        # and `sizes=S M` — NOT a language debug representation of the list such
        # as Python's repr `['blue', 'black']` (which would reach the wire as
        # `colors=%5B%27blue%27%2C+%27black%27%5D`). Capture the outbound request
        # path and assert the styled forms are present and no list-repr blob is.
        captured: Dict[str, str] = {}

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self) -> None:
                captured["path"] = self.path
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(b'{"id":1,"name":"x","photoUrls":[]}')

            def log_message(self, format: str, *args: object) -> None:
                pass

        base_url = mount(Handler)

        config = Configuration.builder().base_url(base_url).build()
        api = PetApi(config=config)

        await api.get_pet_tag(
            5, "cute", GetPetTagOptions(colors=["blue", "black"], sizes=["S", "M"])
        )

        path = captured.get("path", "")
        # The raw query string, percent-decoded so the pipe separator is literal.
        # A space in a query component is percent-encoded as %20 (RFC 3986), so
        # unquote turns the spaceDelimited value back into 'S M'.
        decoded = unquote(path)
        # colors is pipeDelimited (explode false): one key, values joined by '|'.
        assert "colors=blue|black" in decoded, (
            f"expected pipeDelimited colors=blue|black, got: {decoded}"
        )
        # sizes is spaceDelimited (explode false): one key, values joined by a
        # space, percent-encoded as %20.
        assert "sizes=S%20M" in path, (
            f"expected spaceDelimited sizes=S%20M, got: {path}"
        )
        # Hard guard: the Python list-repr debug blob must never reach the wire,
        # in either its encoded form or its decoded form.
        assert "%5B" not in path and "[" not in decoded, (
            f"list-repr blob leaked into query string: {path}"
        )
        assert "'blue'" not in decoded and "&#39;blue&#39;" not in path, (
            f"list-repr blob leaked into query string: {path}"
        )

    @pytest.mark.parametrize(
        ("revision", "expected"),
        [
            ("v1.0/beta:rc1#frag", "revision=v1.0/beta:rc1%23frag"),
            ("v1.0/beta:rc1[x]'y", "revision=v1.0/beta:rc1%5Bx%5D'y"),
        ],
    )
    @pytest.mark.bhv("operations066")
    async def test_an_allow_reserved_tag_value_keeps_reserved_characters_and_percent_encodes_the_hash_sign(
        self, revision: str, expected: str, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.get_pet_tag(5, "cute", GetPetTagOptions(revision=revision)),
        )
        assert expected in captured["path"]

    @pytest.mark.parametrize(
        ("raw", "query", "header"),
        [
            (b"hi", "fingerprint=aGk%3D", "aGk="),
            (b"\xfb\xff", "fingerprint=%2B%2F8%3D", "+/8="),
        ],
    )
    @pytest.mark.bhv("operations059")
    async def test_get_pet_tag_sends_byte_parameters_as_standard_padded_base64(
        self, raw: bytes, query: str, header: str, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.get_pet_tag(
                5, "cute", GetPetTagOptions(fingerprint=raw, x_fingerprint=raw)
            ),
        )
        assert query in captured["path"]
        sent = {name.lower(): value for name, value in captured["headers"].items()}
        assert sent["x-fingerprint"] == header

    @pytest.mark.bhv("operations057")
    async def test_a_call_sends_the_matrix_date_segment_the_session_cookie_and_the_date_array(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.get_pet_summary(
                7,
                datetime.date(2024, 1, 5),
                GetPetSummaryOptions(
                    session="abc",
                    days=[datetime.date(2024, 1, 1), datetime.date(2024, 2, 2)],
                ),
            ),
            "text/plain",
            b"done",
        )
        assert "/summary/;asOf=2024-01-05" in captured["path"]
        assert "days=2024-01-01&days=2024-02-02" in captured["path"]
        sent = {name.lower(): value for name, value in captured["headers"].items()}
        assert sent["cookie"] == "session=abc"
        assert sent["accept"] == "text/plain"
        assert captured["result"] == "done"

    @pytest.mark.bhv("misc008")
    async def test_a_supplied_required_cookie_parameter_is_sent_in_the_cookie_header(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.get_pet_summary(
                7, datetime.date(2024, 1, 5), GetPetSummaryOptions(session="abc")
            ),
            "text/plain",
            b"done",
        )
        sent = {name.lower(): value for name, value in captured["headers"].items()}
        assert sent["cookie"] == "session=abc"

    @pytest.mark.bhv("operations056")
    async def test_get_pet_summary_refuses_an_empty_required_cookie_before_sending(
        self,
    ) -> None:
        api = PetApi(
            config=Configuration.builder().base_url("http://localhost").build()
        )
        with pytest.raises(
            ValueError,
            match="Missing the required parameter 'session' when calling PetApi.get_pet_summary",
        ):
            await api.get_pet_summary(
                7, datetime.date(2024, 1, 5), GetPetSummaryOptions(session="")
            )

    @pytest.mark.bhv("operations050")
    async def test_get_pet_by_name_refuses_an_empty_required_header_before_sending(
        self,
    ) -> None:
        api = PetApi(
            config=Configuration.builder().base_url("http://localhost").build()
        )
        with pytest.raises(
            ValueError,
            match="Missing the required parameter 'X-Correlation-Id' when calling PetApi.get_pet_by_name",
        ):
            await api.get_pet_by_name(
                "Fido", GetPetByNameOptions(category="c", x_correlation_id="")
            )

    @pytest.mark.bhv("operations067")
    async def test_get_pet_tag_sends_object_valued_query_and_header_parameters_in_their_styles(
        self, mount: Any
    ) -> None:
        criteria = PetCriteria(breed="lab", min_age=3)
        captured = await _capture_get(
            mount,
            lambda api: api.get_pet_tag(
                5,
                "cute",
                GetPetTagOptions(
                    criteria=criteria,
                    criteria_csv=criteria,
                    criteria_deep=criteria,
                    x_criteria=criteria,
                ),
            ),
        )
        path = captured["path"]
        assert "breed=lab&min_age=3" in path
        assert "criteriaCsv=breed%2Clab%2Cmin_age%2C3" in path
        assert "criteriaDeep%5Bbreed%5D=lab&criteriaDeep%5Bmin_age%5D=3" in path
        sent = {name.lower(): value for name, value in captured["headers"].items()}
        assert sent["x-criteria"] == "breed,lab,min_age,3"

    @pytest.mark.bhv("langpython238")
    async def test_an_empty_object_in_a_non_exploded_form_query_is_sent_as_an_empty_value(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.get_pet_tag(
                5, "cute", GetPetTagOptions(criteria_csv=PetCriteria())
            ),
        )
        assert "criteriaCsv=" in captured["path"]
        assert "criteriaCsv=b" not in captured["path"]

    @pytest.mark.bhv("operations024")
    async def test_add_pet_treatment_sends_the_chosen_any_of_variant_as_the_body(
        self, mount: Any
    ) -> None:
        import json

        treatment = PetTreatment(Medication(drugName="Amoxicillin", dosage="5mg"))
        captured = await _capture_get(
            mount,
            lambda api: api.add_pet_treatment(7, treatment),
            "application/json",
            b'{"drugName":"Amoxicillin"}',
        )
        assert captured["path"] == "/pet/7/treatment"
        assert json.loads(captured["body"]) == {
            "drugName": "Amoxicillin",
            "dosage": "5mg",
        }
        sent = {name.lower(): value for name, value in captured["headers"].items()}
        assert sent["content-type"] == "application/json"
        result = captured["result"]
        assert isinstance(result, PetTreatment)
        assert isinstance(result.actual_instance, Medication)

    @pytest.mark.parametrize("name", [".", ".."])
    @pytest.mark.bhv("operations051")
    async def test_get_pet_by_name_rejects_a_dot_segment_before_dispatch(
        self, name: str
    ) -> None:
        client = _RecordingApiClient()
        api = PetApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )
        with pytest.raises(
            ValueError, match=r"Path parameter 'name' must not be '\.' or '\.\.'"
        ):
            await api.get_pet_by_name(
                name, GetPetByNameOptions(category="c", x_correlation_id="r")
            )
        assert client.calls == 0

    @pytest.mark.bhv("operations064")
    async def test_get_pet_by_name_keeps_a_name_that_only_contains_dots(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.get_pet_by_name(
                "a..b", GetPetByNameOptions(category="c", x_correlation_id="r")
            ),
        )
        assert captured["path"].startswith("/pet/byName/a..b?")

    @pytest.mark.bhv("operations077")
    async def test_set_pet_avatar_thumbnail_still_sends_a_byte_body_as_a_base64_json_string(
        self,
    ) -> None:
        client = _RecordingApiClient()
        api = PetApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )
        await api.set_pet_avatar_thumbnail(
            1, SetPetAvatarThumbnailRequest(actual_instance=b"\x89PNG")
        )
        assert client.body == '"iVBORw=="'

    @pytest.mark.bhv("operations075")
    async def test_a_date_time_form_field_is_serialised_in_its_canonical_form(
        self,
    ) -> None:
        client = _RecordingApiClient()
        api = PetApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )
        await api.set_pet_preferences(
            1,
            SetPetPreferencesOptions(
                nickname="a b",
                reminder=datetime.datetime(
                    2024, 1, 15, 10, 30, tzinfo=datetime.timezone.utc
                ),
            ),
        )
        body = str(client.body)
        assert "reminder=2024-01-15T10%3A30%3A00.000%2B00%3A00" in body
        assert "%20" not in body

    @pytest.mark.bhv("operations156")
    async def test_an_operation_sends_its_form_encoded_body_fields_in_the_order_the_specification_declares_them(
        self,
    ) -> None:
        from urllib.parse import parse_qsl

        client = _RecordingApiClient()
        api = PetApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )
        await api.set_pet_preferences(
            1,
            SetPetPreferencesOptions(
                nickname="rex",
                tags=["a"],
                note="n",
                renewal_date=datetime.date(2024, 1, 15),
                reminder=datetime.datetime(
                    2024, 1, 15, 10, 30, tzinfo=datetime.timezone.utc
                ),
            ),
        )
        keys = [key for key, _ in parse_qsl(str(client.body))]

        assert list(dict.fromkeys(keys)) == [
            "nickname",
            "tags",
            "note",
            "renewalDate",
            "reminder",
        ]

    @pytest.mark.bhv("serializationwire055")
    async def test_a_space_in_a_form_value_encodes_as_plus(self) -> None:
        client = _RecordingApiClient()
        api = PetApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )
        await api.set_pet_preferences(
            1, SetPetPreferencesOptions(nickname="good boy", note="very fast")
        )
        body = str(client.body)
        assert "nickname=good+boy" in body
        assert "note=very+fast" in body
        assert "%20" not in body

    @pytest.mark.bhv("operations061")
    async def test_get_external_pet_info_uses_the_per_operation_server(
        self, api_base_url: Any
    ) -> None:
        # The operation's own server wins over the client's base URL: the
        # client points at a host that never resolves, the per-operation server at the mock.
        class MockServer(GetExternalPetInfoServer):
            def get_url(self) -> str:
                return api_base_url

        config = (
            Configuration.builder()
            .base_url("http://api.invalid")
            .default_header("Authorization", "Bearer test-token")
            .build()
        )
        api = PetApi(config=config)

        result = await api.get_external_pet_info(1, server=MockServer())

        assert result is not None

    @pytest.mark.bhv("operations019")
    async def test_a_date_only_form_field_serializes_as_yyyy_mm_dd(self) -> None:
        client = _RecordingApiClient()
        api = PetApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )
        await api.set_pet_preferences(
            1,
            SetPetPreferencesOptions(
                nickname="Rex", renewal_date=datetime.date(2024, 1, 1)
            ),
        )
        body = str(client.body)
        assert "renewalDate=2024-01-01" in body
        assert "T13" not in body
        assert "%3A" not in body

    @pytest.mark.bhv("operations028")
    async def test_delete_pet_cookie_param_with_a_character_outside_cookie_octet_fails_before_sending(
        self,
    ) -> None:
        client = _RecordingApiClient()
        api = PetApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )
        with pytest.raises(ValueError, match="cookie-octet"):
            await api.delete_pet(1, DeletePetOptions(api_key="a b"))
        assert client.calls == 0

    @pytest.mark.bhv("operations029")
    async def test_delete_pet_cookie_param_with_crlf_fails_closed(self) -> None:
        client = _RecordingApiClient()
        api = PetApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )
        with pytest.raises(ValueError, match="cookie-octet"):
            await api.delete_pet(1, DeletePetOptions(api_key="abc\r\nInjected: yes"))
        assert client.calls == 0

    @pytest.mark.bhv("operations030")
    async def test_delete_pet_sends_a_legal_cookie_value_raw(self) -> None:
        client = _RecordingApiClient()
        api = PetApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )
        await api.delete_pet(1, DeletePetOptions(api_key="session-abc123"))
        assert client.headers.get("Cookie") == "api_key=session-abc123"

    @pytest.mark.bhv("operations032")
    def test_deprecated_operations_parameters_and_models_carry_the_deprecation_marker(
        self,
    ) -> None:
        import inspect

        assert ".. deprecated::" in (inspect.getdoc(PetApi.find_pets_by_status) or "")
        assert ".. deprecated::" in (Tag.__doc__ or "")
        assert Pet.model_fields["status"].deprecated is not None
        assert "deprecated" in inspect.getsource(FindPetsByStatusOptions)

    @pytest.mark.bhv("operations901")
    def test_the_deprecation_marker_carries_the_reason_the_replacement_and_the_removal_date(
        self,
    ) -> None:
        assert (
            "This operation is deprecated. Listing by status moved to the paged catalog."
            " Use list_pet_catalog instead. Deprecated since version 2.1 (2026-01-15)."
            " It will be removed on 2027-01-31."
        ) in str(PetApi.find_pets_by_status.__doc__)

    @pytest.mark.bhv("operations902")
    def test_the_documentation_of_a_pre_release_operation_says_so(self) -> None:
        assert (
            "Pre-release (beta): this operation can change or be removed without notice."
            in str(PetApi.get_pet_passport.__doc__)
        )

    @pytest.mark.bhv("operations033")
    def test_deprecation_markers_sit_on_every_variant_of_a_deprecated_operation(
        self,
    ) -> None:
        import inspect

        for method in (
            PetApi.find_pets_by_status,
            PetApi.find_pets_by_status_with_http_info,
        ):
            assert ".. deprecated::" in (inspect.getdoc(method) or ""), method.__name__

    @pytest.mark.bhv("operations043")
    async def test_a_date_format_path_parameter_serializes_as_yyyy_mm_dd(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.find_pets_born_on(datetime.date(2024, 1, 5)),
            "application/json",
            b"[]",
        )
        assert "/pet/born-on/2024-01-05" in captured["path"]
        assert "%3A" not in captured["path"]

    @pytest.mark.bhv("operations052")
    async def test_get_pet_by_name_raises_when_required_path_param_is_empty(
        self,
    ) -> None:
        api = PetApi(
            config=Configuration.builder().base_url("http://localhost").build()
        )
        with pytest.raises(
            ValueError,
            match="Missing the required parameter 'name' when calling PetApi.get_pet_by_name",
        ):
            await api.get_pet_by_name(
                "", GetPetByNameOptions(category="c", x_correlation_id="r")
            )

    @pytest.mark.bhv("operations062")
    async def test_get_pet_avatar_thumbnail_decodes_a_json_string_literal_as_base64_bytes(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.get_pet_avatar_thumbnail(1),
            "application/json",
            b'"iVBORw=="',
        )
        assert captured["result"] == b"\x89PNG"

    @pytest.mark.bhv("operations063")
    async def test_get_pet_avatar_thumbnail_rejects_malformed_base64_with_a_serialization_error(
        self, mount: Any
    ) -> None:
        with pytest.raises(SerializationException):
            await _capture_get(
                mount,
                lambda api: api.get_pet_avatar_thumbnail(1),
                "application/json",
                b'"!!not*base64??"',
            )

    @pytest.mark.bhv("operations065")
    async def test_get_pet_by_name_sends_the_required_query_param_on_the_wire(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.get_pet_by_name(
                "Fido", GetPetByNameOptions(category="c", x_correlation_id="r")
            ),
        )
        assert "category=c" in captured["path"]

    @pytest.mark.bhv("operations157")
    async def test_a_null_required_nullable_query_parameter_is_sent_as_the_key_with_an_empty_value(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.get_pet_by_note(GetPetByNoteOptions(note=None, rank=3)),
        )
        assert captured["path"].endswith("?note=&rank=3")

    @pytest.mark.bhv("operations158")
    async def test_every_null_required_nullable_query_parameter_is_sent_as_an_empty_value_in_declaration_order(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.get_pet_by_note(GetPetByNoteOptions(note=None, rank=None)),
        )
        assert captured["path"].endswith("?note=&rank=")

    @pytest.mark.bhv("operations159")
    async def test_a_non_null_required_nullable_query_parameter_is_sent_with_its_value(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.get_pet_by_note(GetPetByNoteOptions(note="a b", rank=3)),
        )
        assert captured["path"].endswith("?note=a%20b&rank=3")

    @pytest.mark.bhv("operations125")
    async def test_a_null_required_query_parameter_raises_the_languages_argument_error_naming_the_parameter(
        self,
    ) -> None:
        api = PetApi(
            config=Configuration.builder().base_url("http://localhost").build()
        )
        with pytest.raises(
            ValueError,
            match="Missing the required parameter 'category' when calling PetApi.get_pet_by_name",
        ):
            await api.get_pet_by_name(
                "Fido",
                GetPetByNameOptions(category=cast(Any, None), x_correlation_id="r"),
            )

    @pytest.mark.bhv("operations069")
    async def test_date_format_query_and_header_parameters_serialize_as_yyyy_mm_dd(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount,
            lambda api: api.find_pets_by_status(
                FindPetsByStatusOptions(
                    born_after=datetime.date(2024, 1, 5),
                    report_date=datetime.date(2024, 2, 6),
                )
            ),
            "application/json",
            b"[]",
        )
        assert "bornAfter=2024-01-05" in captured["path"]
        sent = {name.lower(): value for name, value in captured["headers"].items()}
        assert sent["report-date"] == "2024-02-06"

    @pytest.mark.bhv("operations083")
    async def test_the_generated_staging_server_variant_resolves_its_variables_into_the_request_url(
        self,
    ) -> None:
        client = _RecordingApiClient()
        client.reply = '{"id":1,"name":"x","photoUrls":[]}'
        api = PetApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )
        await api.get_staging_pet_info(
            1,
            GetStagingPetInfoServerStagingServer(
                GetStagingPetInfoServerEnvironment.STAGING,
                GetStagingPetInfoServerVersion.V2,
            ),
        )
        assert client.url == "https://staging.example.com/api/v2/pet/1/staging"

    @pytest.mark.bhv("operations085")
    async def test_the_multi_server_operation_offers_a_fixed_and_a_templated_server(
        self,
    ) -> None:
        client = _RecordingApiClient()
        client.reply = '{"id":1,"name":"x","photoUrls":[]}'
        api = PetApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )
        await api.get_multi_server_pet_info(1, GetMultiServerPetInfoServerPrimary())
        assert client.url == "https://primary.example.com/v1/pet/1/multi"
        await api.get_multi_server_pet_info(
            1,
            GetMultiServerPetInfoServerRegional(
                GetMultiServerPetInfoServerRegionalRegion.EU
            ),
        )
        assert client.url == "https://eu.example.com/v1/pet/1/multi"

    @pytest.mark.bhv("operations092")
    async def test_upload_pet_document_octet_stream_selection_sends_raw_bytes_not_multipart(
        self,
    ) -> None:
        client = _RecordingApiClient()
        api = PetApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )
        file_bytes = b"\x00\x01PDF\xff"
        await api.upload_pet_document_octet(1, BodySource.of(file_bytes))
        assert isinstance(client.body, BodySource)
        assert b"".join(client.body.open()) == file_bytes
        assert client.headers.get("Content-Type") == "application/octet-stream"

    @pytest.mark.bhv("operations094")
    async def test_upload_pet_document_default_selection_still_sends_a_multipart_body(
        self,
    ) -> None:
        client = _RecordingApiClient()
        api = PetApi(
            api_client=client,
            config=Configuration.builder().base_url("http://localhost").build(),
        )
        await api.upload_pet_document(
            1,
            UploadPetDocumentOptions(
                file=BodySource.of(b"doc-data"), document_type="x", notes="y"
            ),
        )
        # The request layer leaves Content-Type unset for multipart/form-data and hands the
        # transport the form parts as a dict; the transport stamps the boundary-bearing header.
        assert "Content-Type" not in client.headers
        assert isinstance(client.body, dict)
        assert "file" in client.body

    @pytest.mark.bhv("misc003")
    async def test_an_operation_whose_parameters_are_all_optional_runs_with_no_arguments_and_sends_none(
        self, mount: Any
    ) -> None:
        captured = await _capture_get(
            mount, lambda api: api.find_pets_by_status(), reply=b"[]"
        )

        assert isinstance(captured["result"], list)
        assert "status" not in captured["path"]

    @pytest.mark.bhv("misc012")
    async def test_a_call_whose_required_argument_is_null_raises_an_argument_error_naming_it_and_nothing_is_sent(
        self,
    ) -> None:
        with pytest.raises(ValueError, match="pet"):
            await self.api.add_pet(None)  # type: ignore[arg-type]


def _create_mock_server(
    serve: Any, status: int, content_type: str, body: str
) -> PetApi:
    class Handler(BaseHTTPRequestHandler):
        def do_GET(self) -> None:
            self.send_response(status)
            self.send_header("Content-Type", content_type)
            self.end_headers()
            self.wfile.write(body.encode("utf-8"))

        def do_POST(self) -> None:
            # Read the request body first: replying with it unread lets the
            # close reset the connection before the client reads the response.
            length = int(self.headers.get("Content-Length", 0))
            if length:
                self.rfile.read(length)
            self.send_response(status)
            self.send_header("Content-Type", content_type)
            self.end_headers()
            self.wfile.write(body.encode("utf-8"))

        def log_message(self, format: str, *args: object) -> None:
            pass

    base_url = serve(Handler)

    config = Configuration.builder().base_url(base_url).build()
    api = PetApi(
        api_client=DefaultApiClient(TransportOptions.builder().max_retries(0).build()),
        config=config,
    )
    return api


class TestPetApiErrorHandling:
    """Test suite for PetApi error handling."""

    @pytest.mark.bhv("operations037")
    async def test_error_handling_returns_a_not_found_error_for_a_missing_pet(
        self, mount: Any
    ) -> None:
        api = _create_mock_server(
            mount, 404, "application/json", '{"message":"Pet not found"}'
        )
        with pytest.raises(NotFoundException):
            await api.get_pet_by_id(99999)

    @pytest.mark.bhv("operations038")
    async def test_error_handling_raises_the_server_error_for_a_failing_pet_call(
        self, mount: Any
    ) -> None:
        api = _create_mock_server(
            mount, 500, "application/json", '{"message":"Internal server error"}'
        )
        with pytest.raises(InternalServerErrorException):
            await api.get_pet_by_id(1)

    @pytest.mark.bhv("operations036")
    async def test_an_empty_body_on_an_operation_that_returns_a_value_raises_an_api_error(
        self, mount: Any
    ) -> None:
        # A body-returning operation that gets a 200 with an empty/undecodable
        # body must raise the SDK's typed ApiException, not return None or
        # crash under -O (the convenience method contract).
        from petstore_client.errors import ApiException

        api = _create_mock_server(mount, 200, "application/json", "")
        with pytest.raises(ApiException) as exc_info:
            await api.get_pet_by_id(1)
        assert "Expected a response body for get_pet_by_id but received none" in str(
            exc_info.value.message or ""
        )

    @pytest.mark.bhv("operations049")
    async def test_get_pet_by_name_empty_required_string_query_param_raises(
        self,
    ) -> None:
        # Parity with go/rust/swift/elixir: a required STRING parameter must
        # reject the empty string the same way it rejects None, so the caller
        # gets a clear error instead of silently sending an empty value.
        api = PetApi(
            config=Configuration.builder().base_url("http://localhost").build()
        )
        with pytest.raises(
            ValueError,
            match="Missing the required parameter 'category' when calling PetApi.get_pet_by_name",
        ):
            await api.get_pet_by_name(
                "Fido", GetPetByNameOptions(category="", x_correlation_id="r")
            )

    @pytest.mark.bhv("operations164")
    async def test_a_call_with_a_missing_or_null_required_parameter_raises_an_argument_error_and_sends_nothing(
        self,
    ) -> None:
        class _Capturing(ApiClient):
            captured_url = ""

            def send_request(
                self,
                method: str,
                url: str,
                headers: dict,
                body: Any = None,
                no_redirect: bool = False,
                *,
                no_default_headers: bool = False,
            ) -> ApiHttpResponse:
                self.captured_url = url
                return ApiHttpResponse(
                    status_code=200,
                    body="{}",
                    headers=ResponseHeaders({"content-type": "application/json"}),
                )

        client = _Capturing()
        api = PetApi(
            api_client=client, config=Configuration(base_url="http://localhost")
        )

        with pytest.raises(
            ValueError, match="Missing the required parameter 'category'"
        ):
            await api.get_pet_by_name(
                "Fido",
                GetPetByNameOptions(category=cast(Any, None), x_correlation_id="r"),
            )
        assert client.captured_url == ""

    @pytest.mark.bhv("operations034")
    async def test_downloading_a_binary_mock_returns_the_bytes(
        self, mount: Any
    ) -> None:
        api = _create_mock_server(
            mount, 200, "application/octet-stream", "FAKE_BINARY_DATA"
        )
        result = await api.get_pet_avatar(1)
        assert await result.read_all() == b"FAKE_BINARY_DATA"

    @pytest.mark.bhv("serialization860")
    @pytest.mark.parametrize("body", ['"dGVzdA=="', "[1,2,3]", "5", "true", "null"])
    async def test_a_binary_result_keeps_the_bytes_of_a_json_body_and_only_a_json_string_is_decoded_as_base64(
        self, body: str, mount: Any
    ) -> None:
        api = _create_mock_server(mount, 200, "application/json", body)
        streamed = await api.get_pet_avatar(1)
        assert await streamed.read_all() == body.encode()

        api = _create_mock_server(mount, 200, "application/json", body)
        assert await api.get_pet_avatar_thumbnail(1) == (
            b"test" if body.startswith('"') else body.encode()
        )

    @pytest.mark.bhv("operations089")
    async def test_uploading_a_multipart_mock_sends_the_parts_and_returns_the_result(
        self, mount: Any
    ) -> None:
        api = _create_mock_server(
            mount, 200, "application/json", '{"code":200,"type":"","message":"success"}'
        )
        result = await api.upload_pet_certificate(
            1, UploadPetCertificateOptions(file=BodySource.of(b"fake-cert-data"))
        )
        assert result.code == 200
        assert result.message == "success"

    @pytest.mark.bhv("operations900")
    async def test_a_multipart_file_part_is_streamed_from_a_single_use_source(
        self, mount: Any
    ) -> None:
        import io

        received: Dict[str, bytes] = {}

        class Handler(BaseHTTPRequestHandler):
            def do_POST(self) -> None:
                length = int(self.headers.get("Content-Length", 0))
                received["body"] = self.rfile.read(length)
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(b'{"code":200,"type":"","message":"success"}')

            def log_message(self, format: str, *args: object) -> None:
                pass

        payload = b"0123456789abcdef" * (3 * 1024 * 1024 // 16)
        base_url = mount(Handler)
        api = PetApi(
            api_client=DefaultApiClient(
                TransportOptions.builder().max_retries(0).build()
            ),
            config=Configuration(base_url=base_url),
        )
        await api.attach_pet_files(
            1,
            AttachPetFilesOptions(
                file=BodySource.once(io.BytesIO(payload), len(payload)), caption="hello"
            ),
        )
        assert payload in received["body"]
        assert b"\r\n\r\nhello\r\n" in received["body"]

    @pytest.mark.bhv("auth045")
    async def test_an_operations_scheme_credential_replaces_the_default_authorization_header(
        self, mount: Any
    ) -> None:
        # add_pet accepts the petStoreBearer scheme. The default header carries
        # one token; the credential the API holds for that scheme carries a
        # different one and must win on the wire.
        captured: Dict[str, str] = {}

        class Handler(BaseHTTPRequestHandler):
            def do_POST(self) -> None:
                self.rfile.read(int(self.headers.get("Content-Length", 0)))
                for key, value in self.headers.items():
                    captured[key] = value
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(b'{"id":1,"name":"x","photoUrls":[]}')

            def log_message(self, format: str, *args: object) -> None:
                pass

        base_url = mount(Handler)
        config = (
            Configuration.builder()
            .base_url(base_url)
            .default_header("Authorization", "Bearer default-token")
            .build()
        )
        scheme_auth = BearerAuthenticator(base_url, "scheme-token")
        api = PetApi(
            config=config, scheme_authenticators={"petStoreBearer": scheme_auth}
        )

        pet = Pet(id=1, name="SchemeDog", photoUrls={"http://example.com/p.jpg"})
        await api.add_pet(pet)

        assert captured.get("Authorization") == "Bearer scheme-token"

    @pytest.mark.bhv("auth043")
    async def test_each_operation_sends_only_the_credential_of_the_scheme_it_names(
        self, mount: Any
    ) -> None:
        # WAVE A1 AUTH-APPLIED: a configured apiKey authenticator must actually
        # reach the wire on a secured operation. add_pet accepts the apiKeyHeader
        # scheme (X-API-Key). Construct an ApiKeyAuthenticator, hand it over as
        # the credential of that scheme, issue the request, and assert the outbound request
        # carried the X-API-Key header — the regression guard for the Elixir bug
        # where a configured authenticator was silently dropped.
        captured: Dict[str, str] = {}

        class Handler(BaseHTTPRequestHandler):
            def do_POST(self) -> None:
                self.rfile.read(int(self.headers.get("Content-Length", 0)))
                for key, value in self.headers.items():
                    captured[key] = value
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(b'{"id":1,"name":"x","photoUrls":[]}')

            def log_message(self, format: str, *args: object) -> None:
                pass

        base_url = mount(Handler)
        config = Configuration.builder().base_url(base_url).build()
        api_key_auth = ApiKeyAuthenticator(
            host=base_url,
            key_param_name="X-API-Key",
            api_key="secret-api-key",
            location=ApiKeyLocation.HEADER,
        )

        api = PetApi(
            config=config, scheme_authenticators={"apiKeyHeader": api_key_auth}
        )

        pet = Pet(id=4, name="ApiKeyDog", photoUrls={"http://example.com/k.jpg"})
        await api.add_pet(pet)

        assert captured.get("X-API-Key") == "secret-api-key"

    @pytest.mark.bhv("operations078")
    async def test_add_pet_uses_the_client_credentials_when_no_scheme_credential_is_held(
        self, mount: Any
    ) -> None:
        # Regression: when no authenticator is supplied, the base client falls
        # back to the credentials configured on the Configuration object.
        captured: Dict[str, str] = {}

        class Handler(BaseHTTPRequestHandler):
            def do_POST(self) -> None:
                self.rfile.read(int(self.headers.get("Content-Length", 0)))
                for key, value in self.headers.items():
                    captured[key] = value
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(b'{"id":1,"name":"x","photoUrls":[]}')

            def log_message(self, format: str, *args: object) -> None:
                pass

        base_url = mount(Handler)
        config = (
            Configuration.builder()
            .base_url(base_url)
            .default_header("Authorization", "Bearer config-default-token")
            .build()
        )
        api = PetApi(config=config)

        pet = Pet(id=3, name="NoAuthDog", photoUrls={"http://example.com/n.jpg"})
        await api.add_pet(pet)

        assert captured.get("Authorization") == "Bearer config-default-token"

    @pytest.mark.bhv("operations079")
    async def test_add_pet_uses_the_credential_of_the_scheme_the_spec_requires(
        self, mount: Any
    ) -> None:
        pet = Pet(id=1, name="BearerDog", photoUrls={"http://example.com/b.jpg"})
        captured = await _capture_get(
            mount,
            lambda api: api.add_pet(pet),
            scheme_authenticators=lambda host: {
                "petStoreBearer": BearerAuthenticator(host, "bearer-token")
            },
        )
        sent = {name.lower(): value for name, value in captured["headers"].items()}
        assert sent.get("authorization") == "Bearer bearer-token"

    @pytest.mark.bhv("operations080")
    async def test_add_pet_uses_the_first_declared_scheme_the_client_holds_a_credential_for(
        self, mount: Any
    ) -> None:
        pet = Pet(id=1, name="FirstSchemeDog", photoUrls={"http://example.com/f.jpg"})
        captured = await _capture_get(
            mount,
            lambda api: api.add_pet(pet),
            scheme_authenticators=lambda host: {
                "petStoreBearer": BearerAuthenticator(host, "bearer-token"),
                "apiKeyHeader": ApiKeyAuthenticator(
                    host=host,
                    key_param_name="X-API-Key",
                    api_key="key-token",
                    location=ApiKeyLocation.HEADER,
                ),
            },
        )
        sent = {name.lower(): value for name, value in captured["headers"].items()}
        assert sent.get("x-api-key") == "key-token"
        assert "authorization" not in sent

    @pytest.mark.bhv("operations020")
    async def test_a_credential_held_for_a_scheme_the_operation_does_not_name_is_never_sent(
        self, mount: Any
    ) -> None:
        pet = Pet(id=1, name="UnnamedSchemeDog", photoUrls={"http://example.com/u.jpg"})
        captured = await _capture_get(
            mount,
            lambda api: api.add_pet(pet),
            scheme_authenticators=lambda host: {
                "adminBasic": ApiKeyAuthenticator(
                    host=host,
                    key_param_name="X-API-Key",
                    api_key="unused-key",
                    location=ApiKeyLocation.HEADER,
                ),
            },
        )
        sent = {name.lower(): value for name, value in captured["headers"].items()}
        assert "x-api-key" not in sent
        assert "authorization" not in sent

    @pytest.mark.bhv("operations081")
    async def test_adding_a_pet_with_a_client_level_authenticator_sends_its_credential(
        self, mount: Any
    ) -> None:
        captured: Dict[str, str] = {}

        class Handler(BaseHTTPRequestHandler):
            def do_POST(self) -> None:
                self.rfile.read(int(self.headers.get("Content-Length", 0)))
                for key, value in self.headers.items():
                    captured[key.lower()] = value
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(b'{"id":1,"name":"x","photoUrls":[]}')

            def log_message(self, format: str, *args: object) -> None:
                pass

        base_url = mount(Handler)
        config = Configuration.builder().base_url(base_url).build()
        api = PetApi(
            config=config,
            authenticator=BearerAuthenticator(base_url, "configured-token"),
        )

        pet = Pet(id=1, name="ConfiguredDog", photoUrls={"http://example.com/c.jpg"})
        await api.add_pet(pet)

        assert captured.get("authorization") == "Bearer configured-token"

    @pytest.mark.parametrize(
        "module, name",
        [
            ("get_pet_by_id_options", "GetPetByIdOptions"),
            ("add_pet_options", "AddPetOptions"),
            ("delete_pet_options", "DeletePetOptions"),
        ],
    )
    @pytest.mark.bhv("operations086")
    def test_unsecured_operation_options_has_no_auth_field(
        self, module: str, name: str
    ) -> None:
        # F857: the credential is set per security scheme on the client, so an
        # Options class (which always exists, for the per-call timeout, headers
        # and retry budget) has no `auth` field, secured operation or not.
        import dataclasses
        import importlib

        options = getattr(
            importlib.import_module("petstore_client.api.options." + module), name
        )
        names = {field.name for field in dataclasses.fields(options)}
        assert "auth" not in names
        assert {"timeout", "headers", "max_retries"} <= names

    @pytest.mark.bhv("operations082")
    def test_no_operation_options_object_offers_a_per_call_authenticator(self) -> None:
        import inspect

        settings = "The per-call timeout, retry count, headers, raw query, raw body, omitted headers, request URL and retry decision."
        parameters = (
            "The query, header, form and cookie parameters,"
            " and the per-call timeout, retry count, headers, raw query, raw body, omitted headers, request URL and retry decision."
        )
        methods = [
            (PetApi.add_pet, settings),
            (PetApi.add_pet_with_http_info, settings),
            (PetApi.delete_pet, parameters),
            (PetApi.delete_pet_with_http_info, parameters),
            (PetApi.get_pet_by_name, parameters),
            (PetApi.get_pet_by_name_with_http_info, parameters),
        ]
        for method, expected in methods:
            doc = inspect.getdoc(method)
            assert doc is not None
            lines = [
                line.strip()
                for line in doc.splitlines()
                if line.strip().startswith(":param options:")
            ]
            assert lines == [":param options: " + expected], method.__name__

    @pytest.mark.parametrize(
        "method", [PetApi.get_pet_summary, PetApi.get_pet_summary_with_http_info]
    )
    @pytest.mark.bhv("langpython001")
    def test_operation_prose_reaches_the_docstring_verbatim(self, method: Any) -> None:
        import inspect

        doc = inspect.getdoc(method)
        assert doc is not None
        lines = doc.splitlines()
        assert (
            "Returns '''plain''' text for /pets/#{id} and <b> & \"c\" it's done"
            in lines
        )

    @pytest.mark.parametrize(
        "method", [PetApi.get_pet_summary, PetApi.get_pet_summary_with_http_info]
    )
    @pytest.mark.bhv("langpython002")
    def test_path_parameter_doc_carries_the_required_label(self, method: Any) -> None:
        import inspect

        doc = inspect.getdoc(method)
        assert doc is not None
        lines = [line for line in doc.splitlines() if line.startswith(":param as_of:")]
        assert lines == [
            ":param as_of: Summary date, sent as a matrix-style path segment (required)"
        ]

    @pytest.mark.bhv("auth046")
    async def test_an_operation_that_inherits_document_level_security_sends_the_clients_authenticator(
        self, mount: Any
    ) -> None:
        # INHERITED GLOBAL SECURITY: get_pet_by_id declares no security of its
        # own, so it inherits the global requirement. This generator strips the
        # inherited auth methods off such an operation, so the api method passes
        # None (not the no-auth sentinel) and base_api falls back to the
        # client-level authenticator. The configured client credential MUST reach
        # the wire — the regression that silently dropped auth on every
        # inherited-security operation. (The security:[] suppression counterpart
        # lives in the getInventory test in test_base_api.py.)
        captured: Dict[str, str] = {}
        captured_path: List[str] = []

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self) -> None:
                for key, value in self.headers.items():
                    captured[key] = value
                captured_path.append(self.path)
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(b'{"id":1,"name":"x","photoUrls":[]}')

            def log_message(self, format: str, *args: object) -> None:
                pass

        base_url = mount(Handler)
        config = Configuration.builder().base_url(base_url).build()
        # A client-level api-key-in-query authenticator: because get_pet_by_id
        # inherits the global requirement, this credential MUST be applied and
        # appear on the outbound request's query string.
        client_auth = ApiKeyAuthenticator(
            host=base_url,
            key_param_name="api_key",
            api_key="secret-client-key",
            location=ApiKeyLocation.QUERY,
        )
        api = PetApi(config=config, authenticator=client_auth)

        await api.get_pet_by_id(1)

        assert any("api_key=secret-client-key" in p for p in captured_path), (
            f"inherited-security op must apply the client api-key query param, got: {captured_path}"
        )

    @pytest.mark.bhv("operations026")
    async def test_an_operation_no_scheme_credential_matches_uses_the_client_level_authenticator(
        self, mount: Any
    ) -> None:
        # WAVE A1 GUARD (no over-suppression): add_pet IS secured. With a
        # client-level authenticator configured and no per-call override, the
        # credential must STILL reach the wire. This proves the no-auth sentinel
        # only suppresses `security: []` operations, not secured ones.
        captured: Dict[str, str] = {}

        class Handler(BaseHTTPRequestHandler):
            def do_POST(self) -> None:
                self.rfile.read(int(self.headers.get("Content-Length", 0)))
                for key, value in self.headers.items():
                    captured[key] = value
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(b'{"id":1,"name":"x","photoUrls":[]}')

            def log_message(self, format: str, *args: object) -> None:
                pass

        base_url = mount(Handler)
        config = Configuration.builder().base_url(base_url).build()
        client_auth = BearerAuthenticator(base_url, "client-level-token")
        api = PetApi(config=config, authenticator=client_auth)

        pet = Pet(id=5, name="SecuredDog", photoUrls={"http://example.com/s.jpg"})
        await api.add_pet(pet)

        assert captured.get("Authorization") == "Bearer client-level-token", (
            f"secured op must still apply the client credential, got: {captured}"
        )

    @pytest.mark.bhv("misc005")
    async def test_a_list_operation_that_receives_a_bare_json_null_body_raises_an_api_error(
        self, mount: Any
    ) -> None:
        api = _create_mock_server(mount, 200, "application/json", "null")
        with pytest.raises(ApiException):
            await api.find_pets_by_status(FindPetsByStatusOptions(status="available"))

    @pytest.mark.bhv("misc014")
    async def test_a_success_response_with_a_literal_null_body_for_an_operation_that_must_return_one_raises_an_error(
        self, mount: Any
    ) -> None:
        api = _create_mock_server(mount, 200, "application/json", "null")
        with pytest.raises(ApiException):
            await api.get_pet_by_id(1)

    @pytest.mark.bhv("misc019")
    async def test_a_request_target_shown_in_an_error_is_reduced_to_its_path_without_query_or_fragment(
        self, own_server: Any
    ) -> None:
        api = _create_mock_server(
            own_server, 404, "application/json", '{"message":"Pet not found"}'
        )
        with pytest.raises(NotFoundException) as exc_info:
            await api.get_pet_by_id(99999)
        assert exc_info.value.request_path == "/pet/99999"

    @pytest.mark.bhv("misc024")
    async def test_a_transport_failure_keeps_the_underlying_transport_error_reachable_as_its_cause(
        self, refused_url: Any
    ) -> None:
        from petstore_client.errors.network_exception import NetworkException

        config = Configuration.builder().base_url(refused_url).build()
        api = PetApi(
            api_client=DefaultApiClient(
                TransportOptions.builder().max_retries(0).build()
            ),
            config=config,
        )
        with pytest.raises(NetworkException) as exc_info:
            await api.get_pet_by_id(1)
        assert exc_info.value.__cause__ is not None

    @pytest.mark.bhv("misc027")
    async def test_a_transport_failure_with_no_response_becomes_a_timeout_or_network_error_with_its_cause(
        self, refused_url: Any
    ) -> None:
        from petstore_client.errors.network_exception import NetworkException
        from petstore_client.errors.network_timeout_exception import (
            NetworkTimeoutException,
        )

        config = Configuration.builder().base_url(refused_url).build()
        api = PetApi(
            api_client=DefaultApiClient(
                TransportOptions.builder().max_retries(0).build()
            ),
            config=config,
        )
        with pytest.raises((NetworkException, NetworkTimeoutException)):
            await api.get_pet_by_id(1)


class TestPetApiWithHttpInfo:
    """Test suite for PetApi with_http_info methods."""

    @pytest.fixture(autouse=True)
    def setup(self, api_base_url: Any) -> None:
        config = (
            Configuration.builder()
            .base_url(api_base_url)
            .default_header("Authorization", "Bearer test-token")
            .build()
        )
        self.api = PetApi(config=config)

    @pytest.mark.bhv("operations048")
    async def test_get_pet_by_id_with_http_info_returns_the_full_result_with_its_status_code(
        self,
    ) -> None:
        result = await self.api.get_pet_by_id_with_http_info(1)

        assert result is not None
        assert result.status_code == 200
        assert result.data is not None
        assert result.raw_body is not None

    @pytest.mark.bhv("operations025")
    async def test_add_pet_with_http_info_returns_the_full_result_with_its_status_code(
        self,
    ) -> None:
        pet = Pet(
            id=99,
            name="HttpInfoDog",
            photoUrls={"http://example.com/photo.jpg"},
            status=PetStatusEnum.AVAILABLE,
        )

        result = await self.api.add_pet_with_http_info(pet, AddPetOptions())

        assert result is not None
        assert 200 <= result.status_code < 300
        assert result.data is not None

    @pytest.mark.bhv("operations088")
    async def test_update_pet_with_http_info_returns_the_full_result_with_its_status_code(
        self,
    ) -> None:
        pet = Pet(
            id=1,
            name="UpdatedDog",
            photoUrls={"http://example.com/updated.jpg"},
            status=PetStatusEnum.PENDING,
        )

        result = await self.api.update_pet_with_http_info(1, pet)

        assert result is not None
        assert 200 <= result.status_code < 300

    @pytest.mark.bhv("operations031")
    async def test_delete_pet_with_http_info_returns_the_full_result_with_its_status_code(
        self,
    ) -> None:
        result = await self.api.delete_pet_with_http_info(1, DeletePetOptions())

        assert result is not None
        assert 200 <= result.status_code < 300

    @pytest.mark.bhv("operations042")
    async def test_find_pets_by_status_with_http_info_returns_the_full_result_with_its_status_code(
        self,
    ) -> None:
        result = await self.api.find_pets_by_status_with_http_info(
            FindPetsByStatusOptions(status="available")
        )

        assert result is not None
        assert result.status_code == 200

    @pytest.mark.bhv("operations054")
    async def test_get_pet_passport_with_http_info_returns_the_full_result_with_its_status_code(
        self,
    ) -> None:
        result = await self.api.get_pet_passport_with_http_info(1)

        assert result is not None
        assert result.status_code == 200
        assert result.data is not None


class _FakePetApi:
    """A hand-written fake of the group: it fakes one operation and records the call."""

    def __init__(self, fail_with: Optional[Exception] = None) -> None:
        self.calls: List[tuple[Any, ...]] = []
        self._fail_with = fail_with

    async def get_pet_by_id(
        self,
        pet_id: int,
        server: Optional[GetPetByIdServer] = None,
        options: Optional[GetPetByIdOptions] = None,
    ) -> Pet:
        self.calls.append((pet_id, server, options))
        if self._fail_with is not None:
            raise self._fail_with
        return Pet(name="fake", photoUrls=set())


async def _look_up(group: PetApiProtocol, pet_id: int) -> Pet:
    """Code under test: it takes the group protocol, never the generated class."""
    return await group.get_pet_by_id(pet_id)


def _as_protocol(fake: _FakePetApi) -> PetApiProtocol:
    """A fake has only the operation it fakes, so it is cast where the protocol is expected."""
    return cast(PetApiProtocol, fake)


async def _classify(call: Callable[[], Any]) -> str:
    try:
        await call()
    except NotFoundException:
        return "not found"
    except ApiException:
        return "api error"
    return "none"


class TestPetApiMocking:
    """A fake of the group stands in for the real class."""

    @pytest.fixture(autouse=True)
    def setup(self, api_base_url: Any) -> None:
        config = (
            Configuration.builder()
            .base_url(api_base_url)
            .default_header("Authorization", "Bearer test-token")
            .build()
        )
        self.api = PetApi(config=config)

    @pytest.mark.bhv("mocking003")
    async def test_a_hand_written_fake_of_a_group_is_accepted_wherever_the_group_interface_is(
        self,
    ) -> None:
        fake = _FakePetApi()

        pet = await _look_up(_as_protocol(fake), 42)

        assert pet.name == "fake"
        assert [call[0] for call in fake.calls] == [42]

    @pytest.mark.bhv("mocking004")
    async def test_a_fake_raises_the_sdk_typed_error_from_an_operation_as_the_real_client_does(
        self, mount: Any
    ) -> None:
        fake = _FakePetApi(NotFoundException(message="missing"))
        real = _create_mock_server(
            mount, 404, "application/json", '{"message":"Pet not found"}'
        )

        from_fake = await _classify(lambda: _look_up(_as_protocol(fake), 1))
        from_real = await _classify(lambda: _look_up(real, 1))

        assert from_fake == "not found"
        assert from_fake == from_real
        with pytest.raises(ApiException):
            await _look_up(_as_protocol(fake), 1)

    @pytest.mark.bhv("mocking005")
    async def test_an_operation_called_through_the_interface_sends_the_same_request_and_returns_the_same_result(
        self,
    ) -> None:
        via_protocol: PetApiProtocol = self.api

        direct = await self.api.get_pet_by_id_with_http_info(1)
        through = await via_protocol.get_pet_by_id_with_http_info(1)

        assert through.status_code == direct.status_code
        assert through.raw_body == direct.raw_body
        assert through.data == direct.data

    @pytest.mark.bhv("mocking006")
    async def test_calling_an_operation_without_per_call_options_reaches_the_fake_with_the_options_absent(
        self,
    ) -> None:
        fake = _FakePetApi()

        await _look_up(_as_protocol(fake), 7)

        assert fake.calls == [(7, None, None)]


class TestProtocolDocumentation:
    @pytest.mark.bhv("langpython237")
    def test_a_deprecated_operation_is_marked_on_the_protocol_as_on_the_class(
        self,
    ) -> None:
        protocol = PetApiProtocol.find_pets_by_status
        assert "This operation is deprecated." in str(
            PetApi.find_pets_by_status.__doc__
        )
        assert "This operation is deprecated." in str(protocol.__doc__)
        assert "This operation is deprecated." not in str(
            PetApiProtocol.add_pet.__doc__
        )


class _SeenPetRequest:
    """One request that a :class:`_PetRecorder` saw."""

    def __init__(self, line: str, headers: Dict[str, str], body: str) -> None:
        self.line = line
        self.headers = headers
        self.body = body


class _PetRecorder:
    """A local server that answers every request with a pet, after the statuses it is given, and keeps the requests."""

    def __init__(self, serve: Any, statuses: List[int]) -> None:
        self.seen: List[_SeenPetRequest] = []
        owner = self

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self) -> None:
                body = self.rfile.read(
                    int(self.headers.get("Content-Length") or 0)
                ).decode("utf-8")
                headers = {name.lower(): value for name, value in self.headers.items()}
                owner.seen.append(
                    _SeenPetRequest(f"{self.command} {self.path}", headers, body)
                )
                reply = b'{"id":7,"name":"rex","photoUrls":[]}'
                self.send_response(statuses.pop(0) if statuses else 200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(reply)))
                self.send_header("Retry-After-Ms", "0")
                self.end_headers()
                self.wfile.write(reply)

            do_POST = do_GET

            def log_message(self, format: str, *args: object) -> None:
                pass

        self.url = serve(Handler)

    def values(self, name: str) -> List[str]:
        """The value of one header in every request that carried it."""
        return [
            request.headers[name.lower()]
            for request in self.seen
            if name.lower() in request.headers
        ]


@pytest.fixture
def recorded_pets(mount: Any) -> Callable[..., _PetRecorder]:
    return lambda *statuses: _PetRecorder(mount, list(statuses))


class _CountingHook:
    """A call hook that counts the calls it sees."""

    def __init__(self) -> None:
        self.started = 0

    def start(self, info: CallInfo, headers: Dict[str, str]) -> Optional[CallObserver]:
        self.started += 1
        return None


def _controlled_api(
    server: _PetRecorder,
    defaults: Optional[Dict[str, str]] = None,
    hook: Optional[_CountingHook] = None,
) -> PetApi:
    """A pet API with a bearer credential, a default header in the transport and the given ones in the configuration."""
    transport = TransportOptions.builder().default_header("X-Transport", "t").build()
    return PetApi(
        api_client=DefaultApiClient(transport),
        config=Configuration(
            base_url=server.url + "/v1", default_headers=defaults or {}, call_hook=hook
        ),
        authenticator=BearerAuthenticator(server.url, "t0"),
    )


class TestPetApiRequestControls:
    """The per-call controls of a request, the built request and the unread response, over a real local server."""

    @pytest.mark.bhv("options960")
    async def test_a_default_header_named_in_omit_headers_is_left_out_of_that_call_and_its_retries_and_the_next_call_sends_it_again(
        self, recorded_pets: Any
    ) -> None:
        server = recorded_pets(503)
        api = _controlled_api(server, {"X-Config": "c", "X-Kept": "k"})

        await api.get_pet_by_id(
            7,
            options=GetPetByIdOptions(
                omit_headers=["x-CONFIG", "x-transport", "X-Unknown"]
            ),
        )
        assert len(server.seen) == 2
        assert server.values("X-Config") == []
        assert server.values("X-Transport") == []
        assert server.values("X-Kept") == ["k", "k"]

        await api.get_pet_by_id(7)
        assert server.values("X-Config") == ["c"]
        assert server.values("X-Transport") == ["t"]

        stream = await api.get_pet_by_id_with_streaming_response(
            7, options=GetPetByIdOptions(omit_headers=["x-transport"])
        )
        stream.close()
        assert server.values("X-Transport") == ["t"]

        with pytest.raises(
            ValueError, match="Invalid omit headers: must be a list of header names"
        ):
            GetPetByIdOptions(omit_headers="X-Config")

        # A transport of the caller's own takes no such argument and keeps its own default headers.
        own = _RecordingApiClient()
        own.reply = '{"id":1,"name":"x","photoUrls":[]}'
        config = Configuration(
            base_url="http://localhost",
            default_headers={"X-Config": "c", "X-Kept": "k"},
        )
        await PetApi(api_client=own, config=config).get_pet_by_id(
            7, options=GetPetByIdOptions(omit_headers=["X-Config"])
        )
        assert ("X-Config" in own.headers, own.headers["X-Kept"]) == (False, "k")

    @pytest.mark.bhv("options961")
    async def test_omit_headers_keeps_a_header_of_the_call_itself_and_the_credential(
        self, recorded_pets: Any
    ) -> None:
        server = recorded_pets()
        api = _controlled_api(server, {"X-Config": "c", "Authorization": "default"})

        await api.get_pet_by_id(
            7,
            options=GetPetByIdOptions(
                headers={"X-Config": "mine"},
                omit_headers=["X-Config", "Authorization", "Accept", "User-Agent"],
            ),
        )

        sent = server.seen[0].headers
        assert sent["x-config"] == "mine"
        assert sent["authorization"] == "Bearer t0"
        assert sent["accept"] and sent["user-agent"]

    @pytest.mark.bhv("options962")
    async def test_a_call_with_a_request_url_is_sent_there_and_returns_the_typed_model(
        self, recorded_pets: Any
    ) -> None:
        server = recorded_pets()
        api = _controlled_api(server)

        pet = await api.get_pet_by_id(
            1,
            options=GetPetByIdOptions(
                request_url=server.url + "/saved/link?token=a%2Fb#top",
                raw_query="extra=1",
            ),
        )
        assert pet.name == "rex"
        assert server.seen[0].line == "GET /saved/link?token=a%2Fb&extra=1"
        assert server.seen[0].headers["authorization"] == "Bearer t0", (
            "the origin is that of the base URL"
        )

        await api.add_pet(
            Pet(name="tom", photoUrls=set()),
            AddPetOptions(request_url=server.url + "/saved"),
        )
        assert server.seen[1].line == "POST /saved"
        assert '"name":"tom"' in server.seen[1].body

    @pytest.mark.bhv("options963")
    async def test_a_call_with_a_request_url_on_another_origin_goes_out_without_the_credential(
        self, own_server: Any
    ) -> None:
        home = _PetRecorder(own_server, [])
        other = _PetRecorder(own_server, [])
        await _controlled_api(home).get_pet_by_id(
            7, options=GetPetByIdOptions(request_url=other.url + "/pet/7")
        )
        assert len(other.seen) == 1
        assert other.values("Authorization") == []
        assert other.values("X-Transport") == ["t"], (
            "the default headers go wherever the call goes"
        )

        with_user = home.url.replace("http://", "http://user:pass@") + "/pet/7"
        await _controlled_api(home).get_pet_by_id(
            7, options=GetPetByIdOptions(request_url=with_user)
        )
        assert len(home.seen) == 1
        assert not any(
            value.startswith("Bearer ") for value in home.values("Authorization")
        )

        backslash = await _controlled_api(home).get_pet_by_id_as_request(
            7,
            options=GetPetByIdOptions(request_url=home.url + "\\@other.example/pet/7"),
        )
        assert "Authorization" not in backslash.headers

    @pytest.mark.parametrize(
        "text",
        [
            "",
            "/pet/7",
            "pet/7",
            "ftp://example.test/a",
            "https://",
            "//example.test/a",
            "http://a:b/",
            "http://a/\r\nb",
        ],
    )
    @pytest.mark.bhv("options964")
    async def test_a_request_url_that_is_not_an_absolute_http_url_is_refused_before_any_request(
        self, recorded_pets: Any, text: str
    ) -> None:
        server = recorded_pets()
        api = _controlled_api(server)
        with pytest.raises(ValueError) as refused:
            await api.get_pet_by_id(7, options=GetPetByIdOptions(request_url=text))
        assert str(refused.value) == "requestUrl must be an absolute http or https URL"
        assert server.seen == []

    @pytest.mark.bhv("operations960")
    async def test_a_file_part_takes_its_filename_and_media_type_from_its_body_source(
        self, recorded_pets: Any
    ) -> None:
        source = BodySource.of(b"data")
        cases = {
            "neither": (source, "file", "application/octet-stream"),
            "a filename": (
                source.with_filename("invoice.pdf"),
                "invoice.pdf",
                "application/pdf",
            ),
            "both": (
                source.with_filename("scan.bin").with_content_type("image/x-scan"),
                "scan.bin",
                "image/x-scan",
            ),
            "a media type": (
                source.with_content_type("image/x-scan"),
                "file",
                "image/x-scan",
            ),
            "empty values": (
                source.with_filename("").with_content_type(""),
                "file",
                "application/octet-stream",
            ),
        }
        for name, (file, filename, media_type) in cases.items():
            server = recorded_pets()
            await _controlled_api(server).attach_pet_files_with_http_info(
                1, AttachPetFilesOptions(file=file)
            )
            assert f'; filename="{filename}"' in server.seen[0].body, name
            assert f"Content-Type: {media_type}\r\n" in server.seen[0].body, name
        assert (source.filename, source.content_type) == (None, None), (
            "the first source is unchanged"
        )
        named = source.with_filename("invoice.pdf")
        assert (named.filename, named.content_type, named.length) == (
            "invoice.pdf",
            None,
            4,
        )

    @pytest.mark.parametrize("bad", ["a\rb", "a\nb", "a\x00b"])
    @pytest.mark.bhv("operations961")
    async def test_a_filename_or_a_media_type_with_a_line_break_or_nul_is_refused_before_any_request(
        self, recorded_pets: Any, bad: str
    ) -> None:
        server = recorded_pets()
        api = _controlled_api(server)
        source = BodySource.of(b"data")
        for file in (source.with_filename(bad), source.with_content_type(bad)):
            with pytest.raises(
                ValueError, match="must not contain CR, LF, or NUL characters"
            ):
                await api.attach_pet_files(1, AttachPetFilesOptions(file=file))
        assert server.seen == []

    @pytest.mark.bhv("operations962")
    async def test_the_as_request_method_returns_the_request_of_the_call_and_sends_nothing(
        self, recorded_pets: Any
    ) -> None:
        server = recorded_pets()
        hook = _CountingHook()
        api = _controlled_api(server, {"X-Config": "c"}, hook)
        pet = Pet(name="tom", photoUrls=set())

        built = await api.add_pet_as_request(pet)
        assert server.seen == []
        assert hook.started == 0
        assert (built.method, built.url) == ("POST", server.url + "/v1/pet")
        assert (built.headers["Authorization"], built.headers["X-Config"]) == (
            "Bearer t0",
            "c",
        )
        assert isinstance(built.body, bytes)

        # The transport makes the same request of it as the operation does.
        with DefaultApiClient() as client:
            client.send_request(built.method, built.url, built.headers, built.body)
            files = await api.attach_pet_files_as_request(
                1, AttachPetFilesOptions(file=BodySource.of(b"data"))
            )
            assert isinstance(files.body, BodySource)
            client.send_request(files.method, files.url, files.headers, files.body)
        await api.add_pet(pet)
        by_transport, upload, by_operation = server.seen
        assert by_transport.line == by_operation.line
        assert by_transport.body == by_operation.body != ""
        assert (
            by_transport.headers["content-type"] == by_operation.headers["content-type"]
        )
        boundary = files.headers["Content-Type"].partition("boundary=")[2]
        assert boundary and upload.body.endswith(f"data\r\n--{boundary}--\r\n")

        assert (await api.get_pet_by_id_as_request(7)).body is None
        # An event stream has the headers its first request goes out with.
        events = await StoreApi().watch_notices_stream_as_request(
            stream_options=StreamOptions(last_event_id="e7")
        )
        assert (events.headers["Accept"], events.headers["Last-Event-ID"]) == (
            "text/event-stream",
            "e7",
        )
        assert events.headers["Cache-Control"] == "no-cache"
        with pytest.raises(ValueError):
            await api.add_pet_as_request(cast(Pet, None))

    @pytest.mark.bhv("operations963")
    async def test_the_printed_form_of_a_built_request_shows_no_query_no_header_and_no_body(
        self, recorded_pets: Any
    ) -> None:
        server = recorded_pets()
        built = await _controlled_api(server).add_pet_as_request(
            Pet(name="tom", photoUrls=set()), AddPetOptions(raw_query="key=secret")
        )
        assert built.url.endswith("?key=secret")
        for text in (repr(built), str(built), f"{built}", pformat(built)):
            assert text == f"BuiltRequest(method=POST, url={server.url}/v1/pet)"

    @pytest.mark.bhv("streaming960")
    async def test_the_with_streaming_response_method_returns_when_the_headers_arrive_with_the_body_unread(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            connection.head(
                200,
                "Content-Type: application/json",
                "X-Rate: 9",
                "Transfer-Encoding: chunked",
            )
            connection.chunk('{"id":7,')
            # The rest of the body is written only once the call has returned.
            if connection.hold():
                connection.chunk('"name":"rex","photoUrls":[]}')
                connection.end()

        server = raw_server(script)
        api = PetApi(config=Configuration(base_url=server.base_url))
        async with await api.get_pet_by_id_with_streaming_response(7) as stream:
            server.release.set()
            assert stream.status_code == 200
            assert stream.headers.get("X-Rate") == "9"
            assert await stream.read_all() == b'{"id":7,"name":"rex","photoUrls":[]}'

    @pytest.mark.bhv("streaming961")
    async def test_the_with_streaming_response_method_raises_the_typed_error_of_a_status_outside_2xx(
        self, recorded_pets: Any
    ) -> None:
        server = recorded_pets(404)
        with pytest.raises(NotFoundException) as missing:
            await _controlled_api(server).get_pet_by_id_with_streaming_response(7)
        assert missing.value.status_code == 404
        assert len(server.seen) == 1


async def _find_pets_by_status_info() -> CallInfo:
    """What a call hook is told of find_pets_by_status, whose reply the transport makes up."""
    told: List[CallInfo] = []

    class Hook:
        def start(self, info: CallInfo, headers: Dict[str, str]) -> None:
            told.append(info)

    client = _RecordingApiClient()
    client.reply = "[]"
    config = Configuration(base_url="http://localhost", call_hook=Hook())
    await PetApi(api_client=client, config=config).find_pets_by_status()
    return told[0]


class TestOperationMetadata:
    @pytest.mark.bhv("opmeta001")
    async def test_the_call_hook_is_told_the_tags_summary_deprecation_security_and_extensions_of_the_operation(
        self,
    ) -> None:
        info = await _find_pets_by_status_info()

        assert info.operation_id == "findPetsByStatus"
        assert list(info.tags) == ["pet", "adoptions"]
        assert info.summary == "Finds Pets by status"
        assert info.deprecated is True
        assert [list(alternative) for alternative in info.security] == [
            [SecurityRequirement("petStoreBasic")],
            [SecurityRequirement("petStoreBearer")],
        ]
        assert list(info.extensions) == [
            "x-speakeasy-deprecation-message",
            "x-speakeasy-deprecation-replacement",
            "x-ms-deprecation",
        ]
        assert (
            info.extensions["x-ms-deprecation"]
            == '{"version":"2.1","date":"2026-01-15","removalDate":"2027-01-31"}'
        )

    @pytest.mark.bhv("opmeta002")
    async def test_the_annotation_of_an_operation_method_holds_what_the_call_hook_is_told(
        self,
    ) -> None:
        info = await _find_pets_by_status_info()
        metadata: OperationMetadata = getattr(
            PetApi.find_pets_by_status, "__operation__"
        )

        assert metadata.operation_id == info.operation_id
        assert metadata.method == info.method
        assert metadata.url_template == info.url_template
        assert metadata.tags == info.tags
        assert metadata.summary == info.summary
        assert metadata.deprecated == info.deprecated
        assert metadata.security == info.security
        assert metadata.extensions == info.extensions

    @pytest.mark.bhv("opmeta003")
    async def test_a_call_hook_refuses_an_operation_by_its_tag_and_nothing_is_sent(
        self,
    ) -> None:
        refusal = RuntimeError("refused")

        class Hook:
            def start(self, info: CallInfo, headers: Dict[str, str]) -> None:
                if "adoptions" in info.tags:
                    raise refusal

        client = _RecordingApiClient()
        config = Configuration(base_url="http://localhost", call_hook=Hook())

        with pytest.raises(RuntimeError) as raised:
            await PetApi(api_client=client, config=config).find_pets_by_status()

        assert raised.value is refusal
        assert client.calls == 0
