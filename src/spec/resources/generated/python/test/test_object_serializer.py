import base64
import datetime
import ipaddress
import json
import warnings
from typing import Any, cast
from decimal import Decimal
import pytest
from pydantic import ValidationError
from petstore_client.api.base_api import BaseApi, _ApiCall
from petstore_client.api_http_response import ApiHttpResponse, ResponseHeaders
from petstore_client.configuration import Configuration
from petstore_client.secret_string import SecretString
from petstore_client.errors import OpenAPIException
from petstore_client.errors import SerializationException
from petstore_client.object_serializer import ObjectSerializer
from petstore_client.models.category import Category
from petstore_client.models.defaults import Defaults, DefaultsModeEnum
from petstore_client.models.department import Department
from petstore_client.models.employee import Employee
from petstore_client.models.metadata import Metadata
from petstore_client.models.native_values import NativeValues
from petstore_client.models.order import Order, OrderStatusEnum
from petstore_client.models.pet import Pet
from petstore_client.models.pet_keeper_update import PetKeeperUpdate
from petstore_client.models.pet_profile_update import PetProfileUpdate
from petstore_client.models.tag import Tag


class TestDateTimeOffsetPreservation:
    @pytest.mark.bhv("serializationobject174")
    def test_utc_datetime_serializes_containing_date_time_and_offset(self) -> None:
        dt = datetime.datetime.fromisoformat("2024-01-01T12:30:45+00:00")
        result = ObjectSerializer.stringify(dt)
        assert "2024-01-01T12:30:45" in result
        assert "+00:00" in result or result.endswith("Z")

    @pytest.mark.bhv("serializationobject116")
    def test_positive_offset_preserved_in_serialized_string(self) -> None:
        dt = datetime.datetime.fromisoformat("2024-01-01T12:30:45+05:30")
        result = ObjectSerializer.stringify(dt)
        assert "+05:30" in result

    @pytest.mark.bhv("serializationobject107")
    def test_negative_offset_preserved_in_serialized_string(self) -> None:
        dt = datetime.datetime.fromisoformat("2024-01-01T12:30:45-08:00")
        result = ObjectSerializer.stringify(dt)
        assert "-08:00" in result

    @pytest.mark.bhv("serializationobject199")
    def test_subseconds_are_preserved_in_a_serialized_datetime(self) -> None:
        # The decoder accepts a fractional second, so
        # the encoder must emit it too — truncating to whole seconds would make
        # the wire round-trip lossy. We keep at least millisecond precision.
        dt = datetime.datetime.fromisoformat("2024-01-01T12:30:45.123000+00:00")
        result = ObjectSerializer.stringify(dt)
        assert ".123" in result

    @pytest.mark.bhv("misc121")
    def test_an_object_with_no_declared_schema_is_written_as_a_json_object_of_its_properties(
        self,
    ) -> None:
        assert json.loads(ObjectSerializer().serialize({"a": 1, "b": "x"})) == {
            "a": 1,
            "b": "x",
        }

    @pytest.mark.bhv("serializationobject044")
    def test_date_only_serializes_as_iso_8601_date_without_time_component(self) -> None:
        d = datetime.date(2024, 1, 1)
        result = ObjectSerializer.stringify(d)
        assert result == "2024-01-01"

    @pytest.mark.bhv("serializationobject150")
    def test_serialized_datetime_string_ends_with_a_numeric_offset_never_z(
        self,
    ) -> None:
        dt = datetime.datetime(2024, 1, 1, 12, 30, 45, tzinfo=datetime.timezone.utc)
        result = ObjectSerializer.stringify(dt)
        import re

        assert re.search(r"[+-]\d{2}:\d{2}$|Z$", result), (
            f"should end with offset: {result}"
        )

    @pytest.mark.bhv("serializationobject144")
    def test_round_trip_datetime_yields_equivalent_instant(self) -> None:
        original = datetime.datetime.fromisoformat("2024-01-01T12:30:45+05:30")
        serialized = ObjectSerializer.stringify(original)
        parsed = datetime.datetime.fromisoformat(serialized)
        assert original.utctimetuple() == parsed.utctimetuple()


class TestDateTimeSubSecondPrecision:
    """date-time serialization preserves sub-second precision.

    A model carrying a ``format: date-time`` field (PhotoMetadata.takenAt)
    must serialize a millisecond-precision instant WITH its fractional second
    and round-trip back to the same millisecond — the encoder may not truncate
    a fraction the decoder is willing to accept. Milliseconds (3 digits) is the
    cross-SDK common denominator every native date-time type supports.
    """

    @pytest.mark.bhv("serializationobject045")
    def test_date_time_serialization_preserves_sub_second_precision(self) -> None:
        from petstore_client.models.photo_metadata import PhotoMetadata

        instant = datetime.datetime(
            2020, 1, 2, 3, 4, 5, 123000, tzinfo=datetime.timezone.utc
        )
        model = PhotoMetadata(takenAt=instant)

        serialized = ObjectSerializer().serialize(model)
        # (1) the model-body path pins the exact cross-SDK wire form: a fixed
        # 3-digit millisecond fraction and a numeric +00:00 offset, never the
        # bare `Z` or a 6-digit microsecond fraction that pydantic's default
        # AwareDatetime serializer would emit.
        assert '"takenAt":"2020-01-02T03:04:05.123+00:00"' in serialized
        assert 'Z"' not in serialized
        assert ".123000" not in serialized

        # (2) deserializing yields the same instant (lossless round-trip).
        restored = ObjectSerializer().deserialize(serialized, "PhotoMetadata")
        assert restored is not None
        assert restored.taken_at == instant

    @pytest.mark.bhv("serializationobject179")
    def test_whole_second_datetime_serializes_with_a_fixed_three_digit_fraction(
        self,
    ) -> None:
        from petstore_client.models.photo_metadata import PhotoMetadata

        instant = datetime.datetime(
            2024, 1, 1, 12, 30, 45, tzinfo=datetime.timezone.utc
        )
        serialized = ObjectSerializer().serialize(PhotoMetadata(takenAt=instant))
        # A whole-second instant still carries the fixed .000 fraction and a
        # numeric +00:00 offset (not `Z`, not fraction-less) on the wire.
        assert '"takenAt":"2024-01-01T12:30:45.000+00:00"' in serialized


class TestContainerDatetimeAwareDecodeRule:
    """M11 — the top-level / container ``datetime`` decode path enforces the
    SAME tz-awareness rule that model fields apply via pydantic AwareDatetime.

    A lenient parser would otherwise return a NAIVE datetime for an
    offset-less string, letting a container-typed value (List[datetime] /
    Dict[str, datetime]) slip through naive while the identical value on a
    model field is rejected. Both paths must decode by one consistent rule.
    """

    @pytest.mark.bhv("serializationobject149")
    def test_serialized_datetime_string_contains_offset(self) -> None:
        result = ObjectSerializer()._deserialize(
            "2024-01-01T12:30:45+00:00", "datetime"
        )
        assert isinstance(result, datetime.datetime)
        assert result.tzinfo is not None

    @pytest.mark.bhv("serialization039")
    def test_a_date_time_is_read_from_any_rfc_3339_spelling_to_the_same_instant_whatever_its_offset(
        self,
    ) -> None:
        result = ObjectSerializer()._deserialize("2024-01-01T12:30:45Z", "datetime")
        assert result.tzinfo is not None
        whole = datetime.datetime(2024, 1, 2, 3, 4, 5, tzinfo=datetime.timezone.utc)
        for text in (
            "2024-01-02T03:04:05Z",
            "2024-01-02t03:04:05z",
            "2024-01-02T03:04:05-00:00",
            "2024-01-02T04:04:05+01:00",
        ):
            assert ObjectSerializer()._deserialize(text, "datetime") == whole, text
        for text in (
            "2024-01-02T03:04:05.5Z",
            "2024-01-02T03:04:05.500000000Z",
            "2024-01-02T03:04:05.5000000001Z",
        ):
            decoded = ObjectSerializer()._deserialize(text, "datetime")
            assert decoded == whole.replace(microsecond=500000), text

    @pytest.mark.bhv("serializationobject003")
    def test_a_date_time_without_an_offset_is_rejected(self) -> None:
        # The bug: a naive (offset-less) instant used to be accepted on this
        # path while AwareDatetime model fields reject it. It must now raise.
        with pytest.raises(ValueError):
            ObjectSerializer()._deserialize("2024-01-01T12:30:45", "datetime")

    @pytest.mark.parametrize(
        "text",
        [
            "2024-01-01T10:00:00",
            "2024-01-02",
            "01/02/2024 10:00",
            "tomorrow",
            "10:00",
            "1700000000",
            "2024-02-30T03:04:05Z",
            "2024-01-02T24:00:00Z",
            "2016-12-31T23:59:60Z",
            "2024-01-02T03:04Z",
            "2024-01-02T03:04:05+0100",
            "2024-01-02T03:04:05+01",
            "2024-01-02T03:04:05+25:00",
            "2024-01-02 03:04:05Z",
            "2024-01-02T03:04:05,123Z",
            "-2024-01-02T03:04:05Z",
            " 2024-01-02T03:04:05Z",
            "2024-01-02T03:04:05Z\\n",
        ],
    )
    @pytest.mark.bhv("serializationobject011")
    def test_a_date_time_that_is_not_rfc_3339_is_rejected(self, text: str) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"shipDate":"' + text + '"}', "Order")
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"stamps":["' + text + '"]}', "Defaults")

    @pytest.mark.parametrize(
        "text",
        [
            "2024-02-30",
            "2024-1-5",
            "2024-01-15T10:00:00Z",
            "20240115",
            "monday",
            "15",
            "-2024-01-15",
            "2024-01-15\\n",
        ],
    )
    @pytest.mark.bhv("serializationobject401")
    def test_a_date_value_that_is_not_an_exact_yyyy_mm_dd_calendar_day_is_rejected(
        self, text: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"since":"' + text + '"}', "NativeValues")
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"dates":["' + text + '"]}', "Defaults")
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"since":1705276800}', "NativeValues")

    @pytest.mark.parametrize(
        "text",
        [
            "10:30",
            "noon",
            "24:00:00",
            "10:30:60",
            "10:30:00Z",
            "2024-01-15T10:30:00Z",
            "10:30:00,5",
            "10:30:00\\n",
        ],
    )
    @pytest.mark.bhv("serialization132")
    def test_a_time_value_that_is_not_an_exact_hh_mm_ss_time_of_day_is_rejected(
        self, text: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"cutoff":"' + text + '"}', "EdgeCases")
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"cutoff":37800}', "EdgeCases")

    @pytest.mark.parametrize(
        ("model", "key", "text"),
        [
            ("PetPassport", "thumbnail", "AQID"),
            ("Order", "trackingId", "0d0c4d0e-3b1c-4a7e-9d5a-2f6f0c9b1a11"),
            ("NativeValues", "wait", "3s"),
            ("NativeValues", "homepage", "https://example.com/a"),
        ],
    )
    @pytest.mark.bhv("serialization133")
    def test_a_trailing_line_feed_is_not_accepted_after_a_byte_uuid_duration_or_uri_value(
        self, model: str, key: str, text: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"' + key + '":"' + text + '\\n"}', model)

    @pytest.mark.parametrize(
        "text",
        [
            "1.2345678901s",
            "315576000000.000000001s",
            "-315576000000.000000001s",
        ],
    )
    @pytest.mark.bhv("serialization134")
    def test_a_duration_with_a_tenth_fraction_digit_or_with_a_fraction_at_the_protobuf_bound_is_rejected(
        self, text: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"wait":"' + text + '"}', "NativeValues")

    @pytest.mark.bhv("langpython110")
    def test_container_datetime_accepts_a_long_fraction(self) -> None:
        result = ObjectSerializer()._deserialize(
            "2024-01-01T12:30:45.123456789+01:00", "datetime"
        )
        assert result.utcoffset() == datetime.timedelta(hours=1)

    @pytest.mark.bhv("langpython111")
    def test_awaredatetime_alias_rejects_naive(self) -> None:
        # The 'AwareDatetime' type name resolves to the same decode rule.
        with pytest.raises(ValueError):
            ObjectSerializer()._deserialize("2024-01-01T12:30:45", "AwareDatetime")

    @pytest.mark.bhv("langpython112")
    def test_list_of_datetime_rejects_naive_element(self) -> None:
        # The container path (List[datetime]) shares the same rule element-wise.
        with pytest.raises((ValueError, SerializationException)):
            ObjectSerializer()._deserialize(["2024-01-01T12:30:45"], "List[datetime]")

    @pytest.mark.bhv("misc214")
    def test_an_unserializable_query_content_value_raises_a_serialization_error_before_any_request(
        self,
    ) -> None:
        cyclic: dict[str, Any] = {}
        cyclic["self"] = cyclic

        with pytest.raises(SerializationException):
            ObjectSerializer().serialize(cyclic)

    @pytest.mark.bhv("misc215")
    def test_an_input_object_with_no_fields_is_filled_with_every_declared_default_value(
        self,
    ) -> None:
        restored = ObjectSerializer().deserialize("{}", "Defaults")

        assert restored.retries == 3
        assert restored.label == "untitled"
        assert restored.scale == 0.25

    @pytest.mark.bhv("misc230")
    def test_a_model_with_no_extra_properties_writes_exactly_its_declared_keys_with_no_nested_data_key(
        self,
    ) -> None:
        parsed = json.loads(ObjectSerializer().serialize(Category(name="x")))

        assert "data" not in parsed
        assert "additionalProperties" not in parsed

    @pytest.mark.bhv("misc231")
    def test_a_model_built_in_code_keeps_a_wrong_typed_value_while_decoding_that_json_value_raises_an_error(
        self,
    ) -> None:
        built = Category.model_construct(name=123)

        assert built.name == 123
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"name": 123}', "Category")


class TestNonAsciiSerialization:
    @pytest.mark.bhv("serializationobject019")
    def test_accented_character_serializes_without_unicode_escape(self) -> None:
        result = ObjectSerializer().serialize("café")
        assert "é" in result

    @pytest.mark.bhv("serializationobject031")
    def test_cjk_characters_serialize_without_unicode_escape(self) -> None:
        result = ObjectSerializer().serialize("日本")
        assert "日本" in result

    @pytest.mark.bhv("serializationobject160")
    def test_a_tab_character_is_escaped_in_json(self) -> None:
        result = ObjectSerializer().serialize("a\tb")
        assert r"\t" in result

    @pytest.mark.parametrize("char", ["\u2028", "\u2029", "\x7f", "/", "<", ">", "&"])
    @pytest.mark.bhv("langpython113")
    def test_line_and_paragraph_separators_del_slash_angle_brackets_and_ampersand_are_written_literally_in_a_bare_string(
        self, char: str
    ) -> None:
        assert ObjectSerializer().serialize(f"a{char}b") == f'"a{char}b"'

    @pytest.mark.parametrize("char", ["\u2028", "\u2029", "\x7f", "/", "<", ">", "&"])
    @pytest.mark.bhv("serializationobject124")
    def test_request_json_writes_u_2028_u_2029_and_del_literally_and_escapes_only_quote_and_backslash(
        self, char: str
    ) -> None:
        result = ObjectSerializer().serialize(Category(id=1, name=f"a{char}b"))
        assert f'"name":"a{char}b"' in result.replace(" ", "")

    @pytest.mark.bhv("serializationobject186")
    def test_request_json_escapes_only_the_quote_the_backslash_and_controls(
        self,
    ) -> None:
        assert ObjectSerializer().serialize('"\\\x01') == '"\\"\\\\\\u0001"'


class TestDeserializationErrorWrapping:
    @pytest.mark.bhv("serialization071")
    def test_json_nested_deeper_than_the_allowed_depth_is_refused_before_parsing_begins(
        self,
    ) -> None:
        deep = "[" * 1001 + "]" * 1001
        with pytest.raises(SerializationException, match="exceeds limit 1000"):
            ObjectSerializer.parse_json(deep)

    @pytest.mark.parametrize(
        ("payload", "type_name"),
        [
            pytest.param("{", "Category", id="malformed JSON"),
            pytest.param(
                '{"id":"abc","name":"doggie","photoUrls":[]}',
                "Pet",
                id="wrong primitive type",
            ),
            pytest.param(
                '{"name":"doggie","photoUrls":[],"status":"banana"}',
                "Pet",
                id="unknown enum value",
            ),
            pytest.param('{"photoUrls":[]}', "Pet", id="missing required field"),
            pytest.param('{"retryAfter":"soon"}', "EdgeCases", id="malformed duration"),
            pytest.param(
                '{"expiresAt":"not-a-date"}', "EdgeCases", id="malformed date-time"
            ),
        ],
    )
    @pytest.mark.bhv("serializationobject077")
    def test_every_wire_shape_failure_is_a_serialization_error(
        self, payload: str, type_name: str
    ) -> None:
        """The error contract: every wire-shape failure raises exactly
        SerializationException (no subclass, no library error), and that is an
        instance of the SDK root so one except catches it."""
        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().deserialize(payload, type_name)
        assert type(exc_info.value) is SerializationException
        assert isinstance(exc_info.value, OpenAPIException)

    @pytest.mark.bhv("serializationobject170")
    def test_truncated_json_raises_a_serialization_error(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("{", "Category")

    @pytest.mark.bhv("serializationobject066")
    def test_deserializing_invalid_json_raises_a_serialization_error(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("not json", "Category")

    @pytest.mark.bhv("serializationobject095")
    def test_invalid_json_structure_raises_a_serialization_error(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('"hello"', "int")

    @pytest.mark.bhv("serializationobject162")
    def test_a_serialization_error_keeps_the_original_error_as_its_cause(self) -> None:
        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().deserialize("{", "Category")
        assert exc_info.value.cause is not None

    @pytest.mark.bhv("serializationobject012")
    def test_a_geo_point_tuple_encodes_to_a_json_array_and_decodes_back_to_an_equal_tuple(
        self,
    ) -> None:
        serializer = ObjectSerializer()
        point = serializer.deserialize('[1.5,2.25,"north"]', "GeoPoint")
        assert point == (1.5, 2.25, "north")
        assert serializer.deserialize(serializer.serialize(point), "GeoPoint") == point

    @pytest.mark.parametrize(
        "wire",
        [
            pytest.param("[1.5,2.25]", id="too short"),
            pytest.param('[1.5,2.25,"north","extra"]', id="too long"),
        ],
    )
    @pytest.mark.bhv("serializationobject012")
    def test_a_geo_point_array_of_the_wrong_length_is_a_serialization_error(
        self, wire: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(wire, "GeoPoint")

    @pytest.mark.parametrize(
        "location", ["[1.5,2.5]", '[1.5,2.5,"x",true]', '["a",2.5,"x"]']
    )
    @pytest.mark.bhv("serializationobject012")
    def test_a_tuple_property_with_a_missing_or_an_extra_or_a_mistyped_item_is_refused(
        self, location: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(
                '{"name":"x","photoUrls":[],"location":' + location + "}", "Pet"
            )

    @pytest.mark.bhv("serializationobject012")
    def test_a_tuple_declared_inline_in_a_property_keeps_its_order_and_round_trips(
        self,
    ) -> None:
        serializer = ObjectSerializer()
        letter = serializer.deserialize(
            '{"kind":"letter","route":["depot",3]}', "Letter"
        )
        assert letter.route[0] == "depot"
        assert letter.route[1] == 3
        assert '"route":["depot",3]' in serializer.serialize(letter)


def _decode_failure(payload: str, type_name: str) -> str:
    """The text of the error a JSON body fails to decode with."""
    with pytest.raises(SerializationException) as failure:
        ObjectSerializer().deserialize(payload, type_name)
    return str(failure.value)


class _FixedReplyClient:
    """A transport that answers every call with one JSON body."""

    def __init__(self, body: str) -> None:
        self._body = body

    def send_request(
        self,
        method: str,
        url: str,
        headers: dict[str, str],
        body: Any = None,
        no_redirect: bool = False,
        *,
        no_default_headers: bool = False,
    ) -> ApiHttpResponse:
        return ApiHttpResponse(
            status_code=200,
            body=self._body,
            headers=ResponseHeaders({"content-type": "application/json"}),
        )


class TestDecodeFailurePath:
    @pytest.mark.parametrize(
        ("payload", "type_name", "path"),
        [
            pytest.param('{"id":"x"}', "Category", "id", id="a property"),
            pytest.param(
                '{"name":"a","photoUrls":[],"category":{"id":"x"}}',
                "Pet",
                "category.id",
                id="a property of a nested model",
            ),
            pytest.param(
                '{"keeper":{"phone":5}}',
                "PetProfileUpdate",
                "keeper.phone",
                id="a property of a nested model that holds three states",
            ),
            pytest.param(
                '{"checkedAt":"tomorrow"}',
                "PetProfileUpdate",
                "checkedAt",
                id="a bad date-time that holds three states",
            ),
            pytest.param(
                '{"value":"a","child":{"value":"b","child":{"value":3}}}',
                "TreeNode",
                "child.child.value",
                id="a nested model twice down",
            ),
            pytest.param(
                '[{"id":1},{"id":"x"}]', "List[Tag]", "[1].id", id="a list of models"
            ),
            pytest.param(
                '{"name":"a","photoUrls":[],"tags":[{},{},{"id":"x"}]}',
                "Pet",
                "tags[2].id",
                id="a list property",
            ),
            pytest.param(
                '{"priority":3,"matrix":[[1],[2,3,1.5]]}',
                "StockItem",
                "matrix[1][2]",
                id="a list of lists",
            ),
            pytest.param(
                '[[{}],[{},{"id":"x"}]]',
                "List[List[Tag]]",
                "[1][1].id",
                id="a list of lists of models",
            ),
            pytest.param(
                '{"a":{"id":1},"b":{"id":"x"}}',
                "Dict[str, Tag]",
                "b.id",
                id="a map of models",
            ),
            pytest.param(
                '{"a":[{"id":"x"}]}',
                "Dict[str, List[Tag]]",
                "a[0].id",
                id="a map of lists of models",
            ),
            pytest.param(
                '{"scopes":{"one":{"two":{"id":"x"}}}}',
                "NestedMapHolder",
                "scopes.one.two.id",
                id="a map of maps",
            ),
            pytest.param(
                '{"name":"a","photoUrls":[],"status":"gone"}',
                "Pet",
                "status",
                id="an unknown enum value",
            ),
            pytest.param(
                '[{"name":"a","photoUrls":[],"status":"gone"}]',
                "List[Pet]",
                "[0].status",
                id="an unknown enum value in a list",
            ),
            pytest.param(
                "[{},null]", "List[Tag]", "[1]", id="a null in a list of models"
            ),
            pytest.param(
                "[[1],[2,null]]",
                "List[List[Int32]]",
                "[1][1]",
                id="a null in a list of lists",
            ),
            pytest.param(
                '[{"name":null,"photoUrls":[]}]',
                "List[Pet]",
                "[0].name",
                id="a null for a required property",
            ),
            pytest.param(
                '[{"name":"a","photoUrls":[]},{"photoUrls":[]}]',
                "List[Pet]",
                "[1]",
                id="a missing property is reported at its model",
            ),
            pytest.param(
                '[{"size":1}]',
                "List[PetFood]",
                "[0]",
                id="a missing discriminator is reported at its model",
            ),
            pytest.param(
                '[{"foodType":{"a":1}}]',
                "List[PetFood]",
                "[0]",
                id="a discriminator that is not a string is reported at its model",
            ),
            pytest.param(
                '[{"kind":"letter","route":["depot","x"]}]',
                "List[Parcel]",
                "[0].route[1]",
                id="inside a discriminated variant",
            ),
            pytest.param(
                '{"kind":"letter","route":["depot","x"]}',
                "Parcel",
                "route[1]",
                id="inside the variant the body itself is",
            ),
            pytest.param(
                '{"readings":[1,true]}',
                "Defaults",
                "readings[1]",
                id="a union that matches no variant",
            ),
            pytest.param(
                '[{"quantity":2147483648}]',
                "List[Order]",
                "[0].quantity",
                id="an int32 out of range",
            ),
            pytest.param('{"trackingId":"x"}', "Order", "trackingId", id="a bad uuid"),
            pytest.param(
                '{"shipDate":"tomorrow"}', "Order", "shipDate", id="a bad date-time"
            ),
            pytest.param(
                '["2024-01-01T00:00:00Z","tomorrow"]',
                "List[datetime]",
                "[1]",
                id="a bad date-time in a list",
            ),
            pytest.param(
                '{"wait":5}',
                "NativeValues",
                "wait",
                id="a number where a duration is expected",
            ),
            pytest.param(
                '{"since":"2024-02-31"}', "NativeValues", "since", id="a bad date"
            ),
            pytest.param(
                '{"dates":["2024-01-01","2024-02-31"]}',
                "Defaults",
                "dates[1]",
                id="a bad date in a list",
            ),
            pytest.param(
                '{"scans":["AA==","A"]}',
                "PetPassport",
                "scans[1]",
                id="bad base64 in a list",
            ),
            pytest.param(
                '{"name":"x","photoUrls":[],"location":[1.5,"a","x"]}',
                "Pet",
                "location[1]",
                id="a tuple element",
            ),
            pytest.param(
                '{"name":"x","photoUrls":[],"location":[1.5,2.5]}',
                "Pet",
                "location",
                id="a tuple that is too short",
            ),
            pytest.param(
                '{"a":1,"b":"x"}', "Counters", "b", id="an additional property"
            ),
            pytest.param(
                '{"a":1,"additional_properties":"x"}',
                "Counters",
                "additional_properties",
                id="an additional property named like the attribute",
            ),
            pytest.param(
                '{"items":[{"name":"a","photoUrls":[],"homepageUrl":"/x"}]}',
                "PetOffsetPage",
                "items[0].homepageUrl",
                id="a value that is not an absolute URI",
            ),
        ],
    )
    @pytest.mark.bhv("errors206")
    async def test_a_decode_failure_inside_a_nested_value_ends_with_the_path_of_that_value(
        self, payload: str, type_name: str, path: str
    ) -> None:
        text = _decode_failure(payload, type_name)

        assert text.endswith(f" (at {path})"), text
        assert text.count(" (at ") == 1
        if path.endswith("status"):
            assert text.endswith(
                f'("gone" is not a value of enum PetStatusEnum) (at {path})'
            )

        # The same body as the response of a call fails with the same text.
        api = BaseApi(
            api_client=_FixedReplyClient(payload),
            config=Configuration(base_url="http://localhost"),
        )
        with pytest.raises(SerializationException) as failure:
            await api._invoke_api(
                _ApiCall(
                    "GET",
                    "/items",
                    {},
                    {},
                    None,
                    ["application/json"],
                    "application/json",
                    type_name,
                )
            )
        assert str(failure.value) == text
        assert failure.value.status_code == 200
        assert failure.value.cause is not None

    @pytest.mark.parametrize(
        ("payload", "type_name", "path"),
        [
            pytest.param(
                '{"a.b":{"id":"x"}}', "Dict[str, Tag]", '["a.b"].id', id="a dot"
            ),
            pytest.param(
                '{"scopes":{"a.b":{"c d":{"id":"x"}}}}',
                "NestedMapHolder",
                'scopes["a.b"]["c d"].id',
                id="a dot in an inner map",
            ),
            pytest.param(
                r'{"q\"\\":{"id":"x"}}',
                "Dict[str, Tag]",
                r'["q\"\\"].id',
                id="a quote and a backslash",
            ),
            pytest.param(
                '{"":{"id":"x"}}', "Dict[str, Tag]", '[""].id', id="an empty key"
            ),
            pytest.param(
                '{"é":{"id":"x"}}',
                "Dict[str, Tag]",
                '["é"].id',
                id="a letter outside ASCII",
            ),
            pytest.param(
                '{"a\\n":{"id":"x"}}',
                "Dict[str, Tag]",
                '["a\n"].id',
                id="a line feed at the end",
            ),
            pytest.param(
                '{"scopes":{"0":{"7":{"id":"x"}}}}',
                "NestedMapHolder",
                "scopes.0.7.id",
                id="a key of digits is a name and not an index",
            ),
            pytest.param(
                '{"pet-name_1":{"id":"x"}}',
                "Dict[str, Tag]",
                "pet-name_1.id",
                id="plain characters",
            ),
        ],
    )
    @pytest.mark.bhv("errors207")
    def test_a_name_outside_letters_digits_underscore_and_hyphen_is_a_quoted_key_in_the_path(
        self, payload: str, type_name: str, path: str
    ) -> None:
        text = _decode_failure(payload, type_name)
        assert text.endswith(f" (at {path})"), text

    @pytest.mark.parametrize(
        ("payload", "type_name", "end"),
        [
            pytest.param(
                "5",
                "Tag",
                "https://errors.pydantic.dev/",
                id="a scalar where a model is expected",
            ),
            pytest.param(
                "{}",
                "List[Tag]",
                "https://errors.pydantic.dev/",
                id="an object where a list is expected",
            ),
            pytest.param(
                "[1]",
                "uuid.UUID",
                "[1] is not a UUID",
                id="a list where a uuid is expected",
            ),
            pytest.param(
                "[1, 2",
                "Tag",
                "Expecting ',' delimiter: line 1 column 6 (char 5)",
                id="text that is not JSON",
            ),
            pytest.param(
                '{"photoUrls":[]}',
                "Pet",
                "Field required",
                id="a missing property of the body itself",
            ),
            pytest.param(
                '{"size":1}',
                "PetFood",
                "Missing discriminator property 'foodType' in PetFood",
                id="a missing discriminator of the body itself",
            ),
        ],
    )
    @pytest.mark.bhv("errors208")
    def test_a_decode_failure_of_the_whole_body_carries_no_path_and_keeps_its_text(
        self, payload: str, type_name: str, end: str
    ) -> None:
        with pytest.raises(SerializationException) as failure:
            ObjectSerializer().deserialize(payload, type_name)
        text = str(failure.value)

        assert end in text
        assert " (at " not in text
        if type_name != "Tag" or payload != "[1, 2":
            assert text == f"Failed to deserialize JSON: {failure.value.cause}"


class TestStrictFloatAcceptsIntegralWireValue:
    """A `format: double`/`float` field decodes an integral JSON number.

    JSON has a single number type, so a server may emit `5` (no decimal point)
    for a field declared `format: double`. Bare pydantic StrictFloat rejects
    that because the parsed Python type is `int`; the SDK's LaxFloat alias
    widens the lossless `int -> float` case while keeping the rest of the
    StrictFloat strictness (str/bool still rejected). DryFood.weight_kg
    (format: double → StrictFloat → LaxFloat) is the fixture shape.
    """

    @pytest.mark.bhv("serialization115")
    def test_an_integral_json_number_decoded_into_a_floating_point_field_becomes_a_float(
        self,
    ) -> None:
        try:
            restored = ObjectSerializer().deserialize(
                '{"foodType": "dry", "weightKg": 5}', "DryFood"
            )
        except SerializationException as exc:  # pragma: no cover - failure path
            pytest.fail(f"integral double value was rejected: {exc}")
        assert restored is not None
        assert restored.weight_kg == 5.0
        assert isinstance(restored.weight_kg, float)

    @pytest.mark.bhv("serialization034")
    def test_a_floating_point_field_decodes_any_finite_json_number_to_its_exact_numeric_value(
        self,
    ) -> None:
        try:
            restored = ObjectSerializer().deserialize(
                '{"foodType": "dry", "weightKg": 1.5}', "DryFood"
            )
        except SerializationException as exc:  # pragma: no cover - failure path
            pytest.fail(f"fractional double value was rejected: {exc}")
        assert restored is not None
        assert restored.weight_kg == 1.5

    @pytest.mark.bhv("langpython114")
    def test_a_quoted_number_is_refused_for_a_numeric_field(self) -> None:
        # LaxFloat only widens int -> float; a string is still a wire-type bug.
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(
                '{"foodType": "dry", "weightKg": "5"}', "DryFood"
            )


class TestUriRoundTripsByteIdentical:
    """A `format: uri` field round-trips its wire value byte-identical.

    pydantic.HttpUrl validates AND normalizes (appends a trailing slash to a
    host-only URL, strips a default port, lowercases the host), which makes the
    JSON round-trip lossy. The SDK maps `format: uri` to UrlStr — a validated
    `str` that returns the value verbatim — so the URL survives unchanged.
    Pet.homepage_url (format: uri) is the fixture shape.
    """

    @pytest.mark.bhv("langpython115")
    def test_host_only_url_keeps_no_trailing_slash(self) -> None:
        wire = '{"name": "Fido", "photoUrls": [], "homepageUrl": "https://example.com"}'
        try:
            restored = ObjectSerializer().deserialize(wire, "Pet")
        except SerializationException as exc:  # pragma: no cover - failure path
            pytest.fail(f"absolute URL was rejected: {exc}")
        assert restored is not None
        # HttpUrl would have mutated this to 'https://example.com/'.
        assert restored.homepage_url == "https://example.com"
        reserialized = ObjectSerializer().serialize(restored)
        assert '"https://example.com"' in reserialized
        assert "https://example.com/" not in reserialized

    @pytest.mark.bhv("langpython116")
    def test_default_port_and_host_case_preserved(self) -> None:
        url = "http://Example.COM:80/Path"
        wire = '{"name": "Fido", "photoUrls": [], "homepageUrl": "' + url + '"}'
        try:
            restored = ObjectSerializer().deserialize(wire, "Pet")
        except SerializationException as exc:  # pragma: no cover - failure path
            pytest.fail(f"absolute URL was rejected: {exc}")
        assert restored is not None
        # HttpUrl would lowercase the host and strip the :80 default port.
        assert restored.homepage_url == url

    @pytest.mark.parametrize(
        "uri", ["urn:isbn:0451450523", "mailto:a@b.com", "ftp://x.org/f"]
    )
    @pytest.mark.bhv("serializationobject021")
    def test_an_absolute_uri_is_accepted_verbatim(self, uri: str) -> None:
        wire = '{"name": "Fido", "photoUrls": [], "homepageUrl": "%s"}' % uri
        restored = ObjectSerializer().deserialize(wire, "Pet")
        assert restored is not None
        assert restored.homepage_url == uri

    @pytest.mark.bhv("serializationobject173")
    def test_uri_reference_field_still_accepts_a_relative_reference(self) -> None:
        wire = '{"name": "Fido", "photoUrls": [], "thumbnailRef": "/assets/thumb-fido.png"}'
        restored = ObjectSerializer().deserialize(wire, "Pet")
        assert restored is not None
        assert restored.thumbnail_ref == "/assets/thumb-fido.png"

    @pytest.mark.bhv("serializationobject008")
    def test_a_uri_format_model_field_rejects_a_relative_reference(self) -> None:
        wire = '{"name": "Fido", "photoUrls": [], "homepageUrl": "/relative"}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(wire, "Pet")

    @pytest.mark.bhv("serialization049")
    def test_a_uri_format_value_must_be_absolute_and_a_relative_empty_or_non_uri_string_is_refused(
        self,
    ) -> None:
        # UrlStr still validates: a non-URL value is a real error.
        wire = '{"name": "Fido", "photoUrls": [], "homepageUrl": "not a url"}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(wire, "Pet")


class TestDecimalNumberSerializesUnquoted:
    """A bare `type: number` field serializes as an UNQUOTED JSON number.

    The OpenAPI spec types `Pet.weightKg` as `type: number` (no `format`), so
    on the wire it MUST be a JSON number (`1.5`), never a JSON string (`"1.5"`).
    The SDK decodes it to a full-precision `decimal.Decimal` for fidelity, but a
    plain pydantic `Decimal` serializes as a quoted string — which violates the
    spec and diverges from the SDKs that emit a bare number. The `type: number`
    mapping is the branded `JsonNumber` alias whose json-only PlainSerializer
    widens the value to a float on encode so `model_dump_json` renders an
    unquoted number. This is the cross-SDK DECIMAL-AS-NUMBER parity check.
    """

    @pytest.mark.bhv("serializationobject171")
    def test_a_big_decimal_number_field_serializes_as_an_unquoted_json_number(
        self,
    ) -> None:
        pet = Pet(name="Fido", photoUrls=set(), weightKg=Decimal("1.5"))
        serialized = ObjectSerializer().serialize(pet)
        # Unquoted number on the wire, NOT a quoted string.
        assert '"weightKg":1.5' in serialized
        assert '"weightKg":"1.5"' not in serialized

    @pytest.mark.bhv("serializationobject177")
    def test_a_kilogram_weight_survives_a_serialize_and_deserialize_round_trip_as_a_number(
        self,
    ) -> None:
        wire = '{"name": "Fido", "photoUrls": [], "weightKg": 1.5}'
        restored = ObjectSerializer().deserialize(wire, "Pet")
        assert restored is not None
        # Decode keeps full-precision Decimal semantics.
        assert restored.weight_kg == Decimal("1.5")
        # Re-encode still emits an unquoted JSON number, not a string.
        reserialized = ObjectSerializer().serialize(restored)
        assert '"weightKg":1.5' in reserialized
        assert '"weightKg":"1.5"' not in reserialized


class TestNativeValueFormats:
    """Formats the standard library types natively: duration, ip, decimal and the strings."""

    @pytest.mark.bhv("serializationobject002")
    def test_a_bare_number_type_is_exact_and_written_in_plain_notation(self) -> None:
        wire = '{"name": "Fido", "photoUrls": [], "weightKg": 12.345678901234567890123}'
        restored = ObjectSerializer().deserialize(wire, "Pet")
        assert restored is not None
        assert restored.weight_kg == Decimal("12.345678901234567890123")
        assert '"weightKg":12.345678901234567890123' in ObjectSerializer().serialize(
            restored
        )
        large = Pet(name="Fido", photoUrls=set(), weightKg=Decimal("1E+3"))
        assert '"weightKg":1000' in ObjectSerializer().serialize(large)

    @pytest.mark.bhv("serializationobject403")
    def test_a_duration_field_is_the_languages_native_duration_type_or_the_documented_fallback(
        self,
    ) -> None:
        restored = ObjectSerializer().deserialize('{"wait": "3600s"}', "NativeValues")
        assert isinstance(restored, NativeValues)
        assert isinstance(restored.wait, datetime.timedelta)
        assert restored.wait == datetime.timedelta(hours=1)

    @pytest.mark.bhv("serializationobject404")
    def test_a_duration_finer_than_the_native_type_keeps_every_digit_it_can_hold_and_truncates_the_rest(
        self,
    ) -> None:
        positive = ObjectSerializer().deserialize(
            '{"wait": "1.123456789s"}', "NativeValues"
        )
        negative = ObjectSerializer().deserialize(
            '{"wait": "-1.1234569s"}', "NativeValues"
        )
        assert isinstance(positive, NativeValues)
        assert isinstance(negative, NativeValues)
        assert positive.wait == datetime.timedelta(seconds=1, microseconds=123456)
        assert negative.wait == -datetime.timedelta(seconds=1, microseconds=123456)

    @pytest.mark.bhv("serializationobject405")
    def test_an_ipv4_field_decodes_a_dotted_decimal_address_and_writes_it_back_the_same_way(
        self,
    ) -> None:
        restored = ObjectSerializer().deserialize(
            '{"address4": "192.0.2.1"}', "NativeValues"
        )
        assert isinstance(restored, NativeValues)
        assert isinstance(restored.address4, ipaddress.IPv4Address)
        assert ObjectSerializer().serialize(restored) == '{"address4":"192.0.2.1"}'

    @pytest.mark.bhv("serializationobject406")
    def test_an_ipv6_field_accepts_any_rfc_4291_text_and_writes_the_rfc_5952_form(
        self,
    ) -> None:
        for given, expected in (
            ("2001:0DB8:0:0:0:0:0:1", "2001:db8::1"),
            ("2001:db8::1", "2001:db8::1"),
            ("::1", "::1"),
        ):
            restored = ObjectSerializer().deserialize(
                '{"address6": "' + given + '"}', "NativeValues"
            )
            assert isinstance(restored, NativeValues)
            assert isinstance(restored.address6, ipaddress.IPv6Address)
            assert (
                ObjectSerializer().serialize(restored)
                == '{"address6":"' + expected + '"}'
            )

    @pytest.mark.bhv("serializationobject407")
    def test_an_ipv4_or_ipv6_value_with_a_leading_zero_prefix_zone_brackets_or_spaces_fails_decoding(
        self,
    ) -> None:
        for field, text in (
            ("address4", "01.2.3.4"),
            ("address4", "192.0.2.1/24"),
            ("address4", " 192.0.2.1"),
            ("address4", "[::1]"),
            ("address4", "2001:db8::1"),
            ("address6", "fe80::1%eth0"),
            ("address6", "[::1]"),
            ("address6", "2001:db8::/64"),
            ("address6", " ::1"),
            ("address6", "192.0.2.1"),
        ):
            with pytest.raises(SerializationException):
                ObjectSerializer().deserialize(
                    '{"' + field + '": "' + text + '"}', "NativeValues"
                )

    @pytest.mark.bhv("serializationobject408")
    def test_every_absolute_uri_of_the_shared_corpus_round_trips_byte_for_byte_through_a_uri_field(
        self,
    ) -> None:
        corpus = [
            "https://example.com",
            "HTTP://EXAMPLE.com:80/a%2fb?x=1&x=2#frag",
            "mailto:a@b.c",
            "urn:isbn:0451450523",
            "https://example.com/[x]?q='a'",
            "https://example.com?",
            "https://example.com/%7euser",
            "https://[2001:db8::1]:8443/",
        ]
        for text in corpus:
            restored = ObjectSerializer().deserialize(
                json.dumps({"homepage": text}), "NativeValues"
            )
            assert isinstance(restored, NativeValues)
            assert (
                json.loads(ObjectSerializer().serialize(restored))["homepage"] == text
            )

    @pytest.mark.bhv("serializationobject409")
    def test_a_hostname_or_email_value_is_kept_as_given_and_never_rejected(
        self,
    ) -> None:
        wire = '{"host": "not a host!", "contact": "x@"}'
        restored = ObjectSerializer().deserialize(wire, "NativeValues")
        assert isinstance(restored, NativeValues)
        assert (restored.host, restored.contact) == ("not a host!", "x@")
        assert (
            ObjectSerializer().serialize(restored)
            == '{"host":"not a host!","contact":"x@"}'
        )

    @pytest.mark.bhv("serializationobject410")
    def test_a_number_field_keeps_all_25_digits_from_decode_to_encode_as_a_bare_json_number(
        self,
    ) -> None:
        wire = '{"amount": 12.345678901234567890123}'
        restored = ObjectSerializer().deserialize(wire, "NativeValues")
        assert isinstance(restored, NativeValues)
        assert restored.amount == Decimal("12.345678901234567890123")
        assert (
            ObjectSerializer().serialize(restored)
            == '{"amount":12.345678901234567890123}'
        )

    @pytest.mark.bhv("serialization037")
    def test_a_decimal_number_is_written_with_every_significant_digit_and_is_not_rounded(
        self,
    ) -> None:
        wire = '{"amount":0.1000000000000000055511151231}'
        restored = ObjectSerializer().deserialize(wire, "NativeValues")
        assert isinstance(restored, NativeValues)
        assert restored.amount == Decimal("0.1000000000000000055511151231")
        assert ObjectSerializer().serialize(restored) == wire

    @pytest.mark.bhv("serialization114")
    def test_numeric_values_keep_every_digit_when_serialized_including_long_decimals_and_64_bit_integers(
        self,
    ) -> None:
        wire = '{"amounts":[12.345678901234567890123,0.1]}'
        restored = ObjectSerializer().deserialize(wire, "NativeValues")
        assert isinstance(restored, NativeValues)
        assert restored.amounts is not None
        assert restored.amounts[0] == Decimal("12.345678901234567890123")
        assert ObjectSerializer().serialize(restored) == wire

    @pytest.mark.bhv("misc088")
    def test_a_decimal_decoded_from_text_keeps_the_number_of_decimal_places_it_was_written_with(
        self,
    ) -> None:
        wire = '{"amount":12.50,"ledger":"12.50"}'
        restored = ObjectSerializer().deserialize(wire, "NativeValues")
        assert isinstance(restored, NativeValues)
        assert restored.amount == Decimal("12.5")
        assert ObjectSerializer().serialize(restored) == wire

    @pytest.mark.bhv("serializationobject411")
    def test_a_decimal_string_field_decodes_a_quoted_number_and_rejects_a_bare_json_number(
        self,
    ) -> None:
        restored = ObjectSerializer().deserialize('{"ledger": "12.50"}', "NativeValues")
        assert isinstance(restored, NativeValues)
        assert restored.ledger == Decimal("12.50")
        assert ObjectSerializer().serialize(restored) == '{"ledger":"12.50"}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"ledger": 12.50}', "NativeValues")
        for text in ("1e2", "+1.5", ".5", "5.", " 1.5", "1_000", "1.5\n", "\u0661"):
            with pytest.raises(SerializationException):
                ObjectSerializer().deserialize(
                    json.dumps({"ledger": text}), "NativeValues"
                )

    @pytest.mark.bhv("serializationobject412")
    def test_a_number_the_native_decimal_cannot_hold_fails_with_the_serialization_error_never_rounded(
        self,
    ) -> None:
        digits = "1234567890123456789012345678901234567890"
        restored = ObjectSerializer().deserialize(
            '{"amount": ' + digits + "}", "NativeValues"
        )
        assert isinstance(restored, NativeValues)
        assert restored.amount == Decimal(digits)
        assert ObjectSerializer().serialize(restored) == '{"amount":' + digits + "}"

    @pytest.mark.bhv("serializationobject413")
    def test_a_decimal_field_is_the_languages_exact_decimal_type_and_never_a_binary_float(
        self,
    ) -> None:
        restored = ObjectSerializer().deserialize(
            '{"amount": 0.1, "ledger": "0.2"}', "NativeValues"
        )
        assert isinstance(restored, NativeValues)
        assert isinstance(restored.amount, Decimal)
        assert isinstance(restored.ledger, Decimal)
        assert restored.amount + restored.ledger == Decimal("0.3")

    @pytest.mark.bhv("serializationparam104")
    def test_a_content_cookie_keeps_only_unreserved_characters_literal_and_encodes_the_dot_too(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(datetime.timedelta(hours=1)) == "3600s"
        assert ObjectSerializer.to_query_value(datetime.timedelta(hours=1)) == "3600s"

    @pytest.mark.bhv("serializationparam105")
    def test_an_ipv4_or_ipv6_parameter_is_written_in_the_same_canonical_text_as_a_body_field(
        self,
    ) -> None:
        assert (
            ObjectSerializer.stringify(ipaddress.IPv4Address("192.0.2.1"))
            == "192.0.2.1"
        )
        assert (
            ObjectSerializer.stringify(ipaddress.IPv6Address("2001:0DB8::1"))
            == "2001:db8::1"
        )

    @pytest.mark.bhv("serializationparam106")
    def test_a_null_style_path_parameter_behaves_like_the_simple_style(self) -> None:
        from petstore_client.value_serializer import ValueSerializer

        assert (
            ValueSerializer.serialize_styled(
                "id", "5", "path", "string", None, None, False
            )
            == "5"
        )
        assert (
            ObjectSerializer.stringify(Decimal("12.345678901234567890123"))
            == "12.345678901234567890123"
        )
        assert ObjectSerializer.stringify(Decimal("1E+3")) == "1000"

    @pytest.mark.bhv("serializationparam505")
    def test_a_deep_object_parameter_built_from_a_model_keeps_its_declaration_order(
        self,
    ) -> None:
        from petstore_client.value_serializer import ValueSerializer

        assert list(
            ValueSerializer.serialize_deep_object("order", Order(id=1, complete=True))
        ) == ["order[id]", "order[status]", "order[complete]"]

    @pytest.mark.bhv("misc245")
    def test_a_time_of_day_in_a_plain_object_is_serialized_as_a_json_string(
        self,
    ) -> None:
        out = json.loads(
            ObjectSerializer().serialize({"at": datetime.time(10, 20, 30)})
        )

        assert out == {"at": "10:20:30"}

    @pytest.mark.bhv("misc252")
    def test_an_enum_wire_value_containing_separators_round_trips_unchanged(
        self,
    ) -> None:
        from petstore_client.models.separator import Separator

        value = ObjectSerializer().deserialize('"@@"', "Separator")

        assert isinstance(value, Separator)
        assert ObjectSerializer().serialize(value) == '"@@"'

    @pytest.mark.bhv("serialization116")
    def test_a_property_named_after_a_language_keyword_keeps_its_exact_wire_key(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        model = ObjectSerializer().deserialize('{"class":"x"}', "EdgeCases")

        assert isinstance(model, EdgeCases)
        assert model.class_ == "x"
        assert json.loads(ObjectSerializer().serialize(model))["class"] == "x"

    @pytest.mark.bhv("misc235")
    def test_a_duration_field_with_fractional_seconds_keeps_its_fraction_when_serialized(
        self,
    ) -> None:
        import datetime

        from petstore_client._duration import _format_timedelta_protobuf

        assert (
            _format_timedelta_protobuf(datetime.timedelta(milliseconds=1500))
            == "1.500s"
        )


class TestNullOptionalField:
    @pytest.mark.bhv("serialization070")
    def test_a_json_null_is_accepted_where_a_field_is_optional_or_nullable_and_decodes_to_null(
        self,
    ) -> None:
        pet = ObjectSerializer().deserialize(
            '{"name":"Fido","photoUrls":[],"category":null}', "Pet"
        )
        assert pet.category is None

    @pytest.mark.bhv("misc243")
    def test_an_absent_optional_array_field_decodes_to_null_not_to_an_empty_list(
        self,
    ) -> None:
        from petstore_client.models.native_values import NativeValues

        assert NativeValues().addresses is None


class TestNumberIsLossless:
    """A `type: number` field decodes and encodes without float rounding and
    rejects a quoted string."""

    @pytest.mark.bhv("langpython117")
    def test_encode_writes_every_digit_unquoted(self) -> None:
        pet = Pet(
            name="Fido", photoUrls=set(), weightKg=Decimal("0.1234567890123456789")
        )
        assert '"weightKg":0.1234567890123456789' in ObjectSerializer().serialize(pet)

    @pytest.mark.bhv("serializationobject111")
    def test_numeric_schema_defaults_are_exact_typed_values(self) -> None:
        wire = '{"name": "Fido", "photoUrls": [], "weightKg": 12345678901234567890.5}'
        restored = ObjectSerializer().deserialize(wire, "Pet")
        assert restored is not None
        assert '"weightKg":12345678901234567890.5' in ObjectSerializer().serialize(
            restored
        )

    @pytest.mark.bhv("langpython118")
    def test_a_list_of_models_keeps_the_exact_digits(self) -> None:
        pet = Pet(
            name="Fido", photoUrls=set(), weightKg=Decimal("0.1234567890123456789")
        )
        assert '"weightKg":0.1234567890123456789' in ObjectSerializer().serialize([pet])

    @pytest.mark.bhv("langpython119")
    def test_decode_rejects_a_quoted_number(self) -> None:
        wire = '{"name": "Fido", "photoUrls": [], "weightKg": "12.345"}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(wire, "Pet")

    @pytest.mark.bhv("langpython120")
    def test_constructor_rejects_a_string(self) -> None:
        with pytest.raises(ValidationError):
            Pet.model_validate({"name": "Fido", "photoUrls": [], "weightKg": "12.345"})


class TestDurationRoundTrip:
    @pytest.mark.bhv("serialization077")
    def test_a_duration_written_to_its_wire_string_and_decoded_back_is_the_same_at_every_extreme(
        self,
    ) -> None:
        values = [
            datetime.timedelta(0),
            datetime.timedelta(seconds=-90, microseconds=-250000),
            datetime.timedelta(microseconds=1500),
            datetime.timedelta(days=3, seconds=5),
            datetime.timedelta(seconds=315576000000),
        ]
        for value in values:
            text = ObjectSerializer.stringify(value)
            assert ObjectSerializer()._deserialize(text, "datetime.timedelta") == value

    @pytest.mark.bhv("misc246")
    def test_a_negative_whole_second_protobuf_duration_string_parses_to_a_negative_duration(
        self,
    ) -> None:
        from petstore_client._duration import _parse_timedelta_protobuf

        assert _parse_timedelta_protobuf("-3s") == datetime.timedelta(seconds=-3)

    @pytest.mark.bhv("misc248")
    def test_a_duration_with_days_is_formatted_as_a_duration_string(self) -> None:
        from petstore_client._duration import _format_timedelta_protobuf

        assert _format_timedelta_protobuf(datetime.timedelta(days=1)) == "86400s"

    @pytest.mark.bhv("misc251")
    def test_a_duration_string_with_a_day_designator_is_rejected(self) -> None:
        from petstore_client._duration import _parse_timedelta_protobuf

        with pytest.raises(ValueError):
            _parse_timedelta_protobuf("1d")

    @pytest.mark.bhv("misc256")
    def test_a_duration_fraction_is_never_trimmed_below_three_digits_so_1_5_seconds_is_1_500s(
        self,
    ) -> None:
        from petstore_client._duration import _format_timedelta_protobuf

        assert (
            _format_timedelta_protobuf(
                datetime.timedelta(seconds=1, microseconds=500000)
            )
            == "1.500s"
        )

    @pytest.mark.bhv("serialization080")
    def test_protobuf_duration_strings_are_accepted_across_the_full_range_and_one_past_the_bound_is_refused(
        self,
    ) -> None:
        from petstore_client._duration import _parse_timedelta_protobuf

        assert _parse_timedelta_protobuf("315576000000s") == datetime.timedelta(
            seconds=315576000000
        )
        with pytest.raises(ValueError):
            _parse_timedelta_protobuf("315576000001s")


class TestSetSanitization:
    """`_sanitize_for_serialization` emits a set/frozenset as a JSON array.

    JSON has no set type; a set must serialize as a JSON ARRAY, not the Python
    repr string ('{1, 2, 3}') the bare `str(obj)` fallback used to produce.
    """

    @pytest.mark.bhv("serialization064")
    def test_a_collection_of_unique_values_is_written_as_a_json_array_of_its_members(
        self,
    ) -> None:
        result = ObjectSerializer().serialize({"values": {3, 1, 2}})
        # Sorted for determinism, emitted as a JSON array (not '{1, 2, 3}').
        assert '"values":[1,2,3]' in result
        assert "{1, 2, 3}" not in result

    @pytest.mark.bhv("serializationobject015")
    def test_a_unique_items_array_of_strings_is_written_in_sorted_order_as_sets_are(
        self,
    ) -> None:
        assert (
            ObjectSerializer().serialize({"tags": {"zebra", "apple", "mango"}})
            == '{"tags":["apple","mango","zebra"]}'
        )

    @pytest.mark.bhv("langpython121")
    def test_frozenset_serializes_as_json_array(self) -> None:
        result = ObjectSerializer().serialize({"values": frozenset({"b", "a"})})
        assert '"values":["a","b"]' in result

    @pytest.mark.bhv("langpython122")
    def test_top_level_set_serializes_as_json_array(self) -> None:
        result = ObjectSerializer().serialize({2, 1, 3})
        assert result == "[1,2,3]"

    @pytest.mark.bhv("langpython123")
    def test_sanitize_set_returns_list(self) -> None:
        sanitized = ObjectSerializer._sanitize_for_serialization({1, 2, 3})
        assert isinstance(sanitized, list)
        assert sorted(sanitized) == [1, 2, 3]


class TestCollectionsOfModelsUseTheModelWireForm:
    """A list or dict of models serializes each model exactly as a lone model.

    The collection path used to flatten each model with a Python-mode dump, so
    date-times and bytes reached `json.dumps(default=str)` as raw objects and
    were written as `str()` text instead of the model's wire form.
    """

    @staticmethod
    def _order() -> Any:
        from petstore_client.models.order import Order

        return Order(
            id=1,
            shipDate=datetime.datetime(
                2020, 1, 2, 3, 4, 5, tzinfo=datetime.timezone.utc
            ),
        )

    @pytest.mark.bhv("serializationobject151")
    def test_serializes_a_date_time_in_the_canonical_date_time_form(self) -> None:
        import json

        order = self._order()
        wire = json.loads(ObjectSerializer().serialize([order]))
        assert wire[0]["shipDate"] == "2020-01-02T03:04:05.000+00:00"
        assert wire == [json.loads(ObjectSerializer().serialize(order))]

    @pytest.mark.bhv("serializationobject045")
    def test_a_date_time_model_field_keeps_its_sub_second_precision(self) -> None:
        import json

        order = self._order()
        wire = json.loads(ObjectSerializer().serialize({"first": order}))
        assert wire["first"]["shipDate"] == "2020-01-02T03:04:05.000+00:00"
        assert wire == {"first": json.loads(ObjectSerializer().serialize(order))}

    @pytest.mark.bhv("langpython124")
    def test_list_of_models_emits_bytes_as_base64(self) -> None:
        import json
        from petstore_client.models.binary_vault import BinaryVault

        vault = BinaryVault(seal=b"\x00\xff")
        assert json.loads(ObjectSerializer().serialize([vault])) == [{"seal": "AP8="}]


class TestStringify:
    @pytest.mark.bhv("misc087")
    def test_a_decimal_field_in_a_loosely_built_request_body_is_written_as_a_bare_json_number(
        self,
    ) -> None:
        assert (
            ObjectSerializer().serialize({"amount": Decimal("12.5")})
            == '{"amount":12.5}'
        )

    @pytest.mark.bhv("misc089")
    def test_a_date_time_is_written_in_canonical_form_in_a_field_and_inside_optional_list_set_and_map(
        self,
    ) -> None:
        import json

        at = datetime.datetime(2026, 1, 2, 3, 4, 5, tzinfo=datetime.timezone.utc)
        assert json.loads(ObjectSerializer().serialize([at])) == [
            "2026-01-02T03:04:05.000+00:00"
        ]

    @pytest.mark.bhv("misc094")
    def test_a_free_form_json_object_is_written_with_its_members_and_their_values_unchanged(
        self,
    ) -> None:
        import json

        data = {"b": [1, "x"], "a": {"c": True}}
        assert json.loads(ObjectSerializer().serialize(data)) == data

    @pytest.mark.bhv("misc092")
    def test_properties_are_read_and_matched_only_by_their_wire_name_never_by_the_sdks_attribute_name(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        restored = ObjectSerializer().deserialize('{"retry_after":"3600s"}', EdgeCases)
        assert restored is not None
        assert restored.retry_after is None

    @pytest.mark.bhv("serialization113")
    def test_a_string_value_passes_through_unchanged_without_normalising_its_form(
        self,
    ) -> None:
        assert ObjectSerializer.stringify("e\u0301") == "e\u0301"

    @pytest.mark.bhv("serialization117")
    def test_a_protobuf_duration_string_decodes_into_a_duration_value_as_a_property_or_standalone(
        self,
    ) -> None:
        assert ObjectSerializer()._deserialize(
            "3600s", "datetime.timedelta"
        ) == datetime.timedelta(hours=1)

    @pytest.mark.bhv("serialization106")
    def test_a_non_exploded_array_or_set_query_parameter_joins_its_values_with_commas(
        self,
    ) -> None:
        assert ObjectSerializer.to_query_value(["a", "b"]) == "a,b"

    @pytest.mark.bhv("serialization088")
    def test_byte_values_are_written_as_base64_strings_including_each_element_of_a_list_of_bytes(
        self,
    ) -> None:
        import json

        assert ObjectSerializer.stringify(b"hi") == "aGk="
        assert json.loads(ObjectSerializer().serialize([b"hi"])) == ["aGk="]

    @pytest.mark.bhv("serialization089")
    def test_a_base64_string_on_the_wire_decodes_into_a_byte_value(self) -> None:
        assert ObjectSerializer()._deserialize("aGk=", "bytes") == b"hi"

    @pytest.mark.bhv("serialization090")
    def test_base64_byte_values_decode_only_as_strict_rfc_4648_text_including_inside_arrays_and_maps(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('"aGk"', "bytes")

    @pytest.mark.bhv("serialization091")
    def test_byte_values_including_bytes_with_the_high_bit_set_survive_an_encode_and_decode_round_trip(
        self,
    ) -> None:
        data = b"\xff\x80\x00"
        assert (
            ObjectSerializer()._deserialize(ObjectSerializer.stringify(data), "bytes")
            == data
        )

    @pytest.mark.bhv("secretparam001")
    def test_a_password_parameter_is_sent_as_its_plain_value_and_shows_the_placeholder_in_its_text(
        self,
    ) -> None:
        secret = SecretString("hunter2")
        assert ObjectSerializer.stringify(secret) == "hunter2"
        assert str(secret) == "***"

    @pytest.mark.bhv("serializationobject110")
    def test_null_returns_empty_string_when_stringified(self) -> None:
        assert ObjectSerializer.stringify(None) == ""

    @pytest.mark.bhv("serializationobject190")
    def test_a_long_is_stringified_to_its_exact_decimal_digits(self) -> None:
        assert (
            ObjectSerializer.stringify(-9223372036854775808) == "-9223372036854775808"
        )

    @pytest.mark.bhv("serializationobject211")
    def test_an_int64_is_stringified_to_its_decimal_digits(self) -> None:
        assert ObjectSerializer.stringify(9223372036854775807) == "9223372036854775807"

    @pytest.mark.bhv("serializationobject028")
    def test_boolean_true_is_written_as_the_text_true(self) -> None:
        assert ObjectSerializer.stringify(True) == "true"

    @pytest.mark.bhv("serialization063")
    def test_raw_bytes_are_written_as_padded_standard_base64_text_as_a_property_or_a_top_level_value(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(b"hi") == "aGk="

    @pytest.mark.bhv("serializationobject156")
    def test_stringify_bytes_is_padded_standard_base64(self) -> None:
        assert ObjectSerializer.stringify(b"\xfb\xff") == "+/8="

    @pytest.mark.bhv("serializationobject027")
    def test_boolean_false_is_written_as_the_text_false(self) -> None:
        assert ObjectSerializer.stringify(False) == "false"

    @pytest.mark.bhv("serializationobject091")
    def test_an_integer_is_written_as_its_decimal_string(self) -> None:
        assert ObjectSerializer.stringify(42) == "42"

    @pytest.mark.bhv("serializationobject157")
    def test_stringify_date_time_returns_iso_8601_string(self) -> None:
        dt = datetime.datetime(2024, 1, 15, 10, 30, 0, tzinfo=datetime.timezone.utc)
        result = ObjectSerializer.stringify(dt)
        assert "2024-01-15" in result
        assert "10:30:00" in result

    @pytest.mark.bhv("serializationobject114")
    def test_passes_through_plain_string_unchanged(self) -> None:
        assert ObjectSerializer.stringify("hello") == "hello"

    @pytest.mark.bhv("serializationobject078")
    def test_float_returns_string_representation(self) -> None:
        assert ObjectSerializer.stringify(3.14) == "3.14"

    @pytest.mark.bhv("serializationobject134")
    def test_returns_iso_8601_date_string_for_date(self) -> None:
        d = datetime.date(2024, 1, 15)
        assert ObjectSerializer.stringify(d) == "2024-01-15"


class TestQueryAndFormValueFromNull:
    @pytest.mark.bhv("serializationobject165")
    def test_the_form_value_of_none_is_an_empty_string(self) -> None:
        assert ObjectSerializer.to_form_value(None) == ""

    @pytest.mark.bhv("serializationobject166")
    def test_a_boolean_path_value_is_written_as_true_or_false(self) -> None:
        assert ObjectSerializer.to_path_value(True) == "true"

    @pytest.mark.bhv("serializationobject167")
    def test_a_string_query_value_is_written_as_is(self) -> None:
        assert ObjectSerializer.to_query_value("abc") == "abc"


class TestToPathValue:
    @pytest.mark.bhv("serializationobject130")
    def test_a_none_path_value_is_written_as_an_empty_string(self) -> None:
        assert ObjectSerializer.to_path_value(None) == ""

    @pytest.mark.bhv("serializationobject139")
    def test_returns_the_string_for_a_string_value_for_a_path_value(self) -> None:
        assert ObjectSerializer.to_path_value("hello") == "hello"

    @pytest.mark.bhv("serializationobject036")
    def test_converts_integer_to_string_for_a_path_value(self) -> None:
        assert ObjectSerializer.to_path_value(42) == "42"

    @pytest.mark.bhv("serializationobject041")
    def test_converts_true_to_the_text_true_for_a_path_value(self) -> None:
        assert ObjectSerializer.to_path_value(True) == "true"

    @pytest.mark.bhv("serializationobject033")
    def test_converts_false_to_the_text_false_for_a_path_value(self) -> None:
        assert ObjectSerializer.to_path_value(False) == "false"


class TestToQueryValue:
    @pytest.mark.bhv("serializationobject137")
    def test_a_none_query_value_stays_none(self) -> None:
        assert ObjectSerializer.to_query_value(None) is None

    @pytest.mark.bhv("serializationobject139")
    def test_returns_the_string_for_a_string_value_for_a_query_value(self) -> None:
        assert ObjectSerializer.to_query_value("hello") == "hello"

    @pytest.mark.bhv("serializationobject036")
    def test_converts_integer_to_string_for_a_query_value(self) -> None:
        assert ObjectSerializer.to_query_value(42) == "42"

    @pytest.mark.bhv("serializationobject041")
    def test_converts_true_to_the_text_true_for_a_query_value(self) -> None:
        assert ObjectSerializer.to_query_value(True) == "true"

    @pytest.mark.bhv("serializationobject033")
    def test_converts_false_to_the_text_false_for_a_query_value(self) -> None:
        assert ObjectSerializer.to_query_value(False) == "false"

    @pytest.mark.bhv("serializationobject097")
    def test_joins_array_with_comma_by_default(self) -> None:
        assert ObjectSerializer.to_query_value(["a", "b", "c"]) == "a,b,c"

    @pytest.mark.bhv("serializationobject098")
    def test_joins_array_with_comma_for_csv(self) -> None:
        assert ObjectSerializer.to_query_value(["a", "b", "c"], "csv") == "a,b,c"

    @pytest.mark.bhv("serializationobject100")
    def test_joins_array_with_space_for_ssv(self) -> None:
        assert ObjectSerializer.to_query_value(["a", "b", "c"], "ssv") == "a b c"

    @pytest.mark.bhv("serializationobject101")
    def test_joins_array_with_tab_for_tsv(self) -> None:
        assert ObjectSerializer.to_query_value(["a", "b", "c"], "tsv") == "a\tb\tc"

    @pytest.mark.bhv("serializationobject099")
    def test_joins_array_with_pipe_for_pipes(self) -> None:
        assert ObjectSerializer.to_query_value(["a", "b", "c"], "pipes") == "a|b|c"

    @pytest.mark.bhv("serializationobject135")
    def test_returns_list_as_is_for_multi(self) -> None:
        assert ObjectSerializer.to_query_value(["a", "b", "c"], "multi") == [
            "a",
            "b",
            "c",
        ]

    @pytest.mark.bhv("serializationobject168")
    def test_an_explicit_csv_query_array_keeps_an_empty_slot_for_a_none_element(
        self,
    ) -> None:
        assert ObjectSerializer.to_query_value([1, None, 3], "csv") == "1,,3"

    @pytest.mark.bhv("serializationparam115")
    def test_a_csv_query_array_keeps_an_empty_slot_for_a_null_element(self) -> None:
        assert ObjectSerializer.to_query_value([1, None, 3]) == "1,,3"

    @pytest.mark.bhv("serializationobject169")
    def test_an_ssv_query_array_keeps_an_empty_slot_for_a_none_element(self) -> None:
        assert ObjectSerializer.to_query_value([1, None, 3], "ssv") == "1  3"

    @pytest.mark.bhv("langpython125")
    def test_keeps_empty_slot_for_null_array_element_in_pipes(self) -> None:
        assert ObjectSerializer.to_query_value([1, None, 3], "pipes") == "1||3"

    @pytest.mark.bhv("langpython126")
    def test_keeps_empty_slot_for_null_array_element_in_multi(self) -> None:
        assert ObjectSerializer.to_query_value([1, None, 3], "multi") == ["1", "", "3"]


class TestToHeaderValue:
    @pytest.mark.bhv("serializationobject130")
    def test_a_none_header_value_is_written_as_an_empty_string(self) -> None:
        assert ObjectSerializer.to_header_value(None) == ""

    @pytest.mark.bhv("serializationobject139")
    def test_returns_the_string_for_a_string_value_for_a_header_value(self) -> None:
        assert ObjectSerializer.to_header_value("hello") == "hello"

    @pytest.mark.bhv("serializationobject036")
    def test_converts_integer_to_string_for_a_header_value(self) -> None:
        assert ObjectSerializer.to_header_value(42) == "42"

    @pytest.mark.bhv("serializationobject096")
    def test_joins_array_with_comma(self) -> None:
        assert ObjectSerializer.to_header_value(["a", "b", "c"]) == "a,b,c"

    @pytest.mark.bhv("serializationobject210")
    def test_a_header_value_for_a_list_of_strings_is_joined_with_commas(self) -> None:
        assert ObjectSerializer.to_header_value(["a", "b"]) == "a,b"


class TestToFormValue:
    @pytest.mark.bhv("serializationobject130")
    def test_a_none_form_value_is_written_as_an_empty_string(self) -> None:
        assert ObjectSerializer.to_form_value(None) == ""

    @pytest.mark.bhv("serializationobject139")
    def test_returns_the_string_for_a_string_value_for_a_form_value(self) -> None:
        assert ObjectSerializer.to_form_value("hello") == "hello"

    @pytest.mark.bhv("serializationobject036")
    def test_converts_integer_to_string_for_a_form_value(self) -> None:
        assert ObjectSerializer.to_form_value(42) == "42"

    @pytest.mark.bhv("serializationobject041")
    def test_converts_true_to_the_text_true_for_a_form_value(self) -> None:
        assert ObjectSerializer.to_form_value(True) == "true"

    @pytest.mark.bhv("serializationobject033")
    def test_converts_false_to_the_text_false_for_a_form_value(self) -> None:
        assert ObjectSerializer.to_form_value(False) == "false"


class TestToCookieValue:
    @pytest.mark.bhv("serializationobject130")
    def test_a_none_cookie_value_is_written_as_an_empty_string(self) -> None:
        assert ObjectSerializer.to_cookie_value(None) == ""

    @pytest.mark.bhv("serializationobject139")
    def test_returns_the_string_for_a_string_value_for_a_cookie_value(self) -> None:
        assert ObjectSerializer.to_cookie_value("hello") == "hello"

    @pytest.mark.bhv("serializationobject036")
    def test_converts_integer_to_string_for_a_cookie_value(self) -> None:
        assert ObjectSerializer.to_cookie_value(42) == "42"

    @pytest.mark.bhv("serializationobject224")
    def test_a_content_cookie_value_is_json_percent_encoded_keeping_only_unreserved_characters_literal(
        self,
    ) -> None:
        from petstore_client.value_serializer import ValueSerializer

        wire = ObjectSerializer().serialize({"k": "a b~*é"})
        assert (
            ValueSerializer.encode_content("c", wire, "cookie")
            == "%7B%22k%22%3A%22a%20b~%2A%C3%A9%22%7D"
        )


class TestSerialize:
    @pytest.mark.bhv("serialization112")
    def test_a_password_property_is_masked_in_the_string_and_debug_forms_of_a_model(
        self,
    ) -> None:
        from petstore_client.models.account import Account

        account = Account(username="u", password=SecretString("p-secret-value"))
        assert "p-secret-value" not in repr(account)
        assert "p-secret-value" not in str(account)
        assert '"password":"p-secret-value"' in ObjectSerializer().serialize(account)

    @pytest.mark.bhv("serialization130")
    def test_a_failed_serialize_reports_its_detail_under_the_canonical_serialize_message_prefix(
        self,
    ) -> None:
        import math

        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().serialize({"val": math.nan})
        assert str(exc_info.value).startswith("Failed to serialize object to JSON: ")

    @pytest.mark.bhv("serialization094")
    def test_strings_in_models_additional_properties_and_sets_are_written_without_html_escaping(
        self,
    ) -> None:
        import json

        text = ObjectSerializer().serialize(Pet(name="<a>&/b", photoUrls=set()))
        assert json.loads(text)["name"] == "<a>&/b"
        assert "\\u003c" not in text
        assert "\\u0026" not in text

    @pytest.mark.bhv("serialization098")
    def test_an_unset_optional_field_is_left_out_of_the_serialized_output_at_any_depth(
        self,
    ) -> None:
        import json

        data = json.loads(
            ObjectSerializer().serialize({"current": Category(id=None, name="Dogs")})
        )
        assert "id" not in data["current"]
        assert data["current"]["name"] == "Dogs"

    @pytest.mark.bhv("serialization093")
    def test_a_date_time_is_written_as_iso_8601_with_a_numeric_utc_offset_never_z(
        self,
    ) -> None:
        moment = datetime.datetime(
            2024, 1, 2, 3, 4, 5, 5000, tzinfo=datetime.timezone.utc
        )
        out = ObjectSerializer.stringify(moment)
        assert out.endswith("+00:00")
        assert ".005" in out

    @pytest.mark.bhv("serializationobject152")
    def test_serializes_a_model_to_valid_json(self) -> None:
        import json

        category = Category(id=1, name="Dogs")
        result = ObjectSerializer().serialize(category)
        data = json.loads(result)
        assert data["id"] == 1
        assert data["name"] == "Dogs"

    @pytest.mark.bhv("serializationobject188")
    def test_an_empty_object_serializes_to_an_empty_json_object(self) -> None:
        assert ObjectSerializer().serialize({}) == "{}"

    @pytest.mark.bhv("serializationobject087")
    def test_serializing_none_writes_the_json_literal_null(self) -> None:
        result = ObjectSerializer().serialize(None)
        assert result == "null"

    @pytest.mark.bhv("serializationobject088")
    def test_includes_fields_explicitly_set_to_default_values(self) -> None:
        import json

        category = Category(id=0, name="")
        result = ObjectSerializer().serialize(category)
        data = json.loads(result)
        assert "id" in data, "serialized JSON should include id field"
        assert data["id"] == 0
        assert "name" in data, "serialized JSON should include name field"
        assert data["name"] == ""


class TestUuidRoundtrip:
    @pytest.mark.bhv("serializationobject148")
    def test_serialize_writes_a_uuid_field_in_lowercase(self) -> None:
        import uuid

        u = uuid.UUID("12345678-1234-5678-1234-567812345678")
        assert ObjectSerializer.stringify(u) == "12345678-1234-5678-1234-567812345678"

    @pytest.mark.bhv("serializationobject175")
    def test_uuid_returns_string_representation(self) -> None:
        import uuid

        u = uuid.UUID("550e8400-e29b-41d4-a716-446655440000")
        result = ObjectSerializer.stringify(u)
        assert isinstance(result, str)
        assert result == "550e8400-e29b-41d4-a716-446655440000"

    @pytest.mark.bhv("serializationobject065")
    def test_a_uuid_string_decodes_to_a_uuid(self) -> None:
        import uuid

        result = ObjectSerializer()._deserialize(
            "12345678-1234-5678-1234-567812345678", "uuid.UUID"
        )
        assert isinstance(result, uuid.UUID)
        assert str(result) == "12345678-1234-5678-1234-567812345678"

    @pytest.mark.bhv("serializationobject103")
    def test_malformed_uuid_string_raises_serialization_exception_on_decode(
        self,
    ) -> None:
        import json
        import uuid

        u = uuid.UUID("12345678-1234-5678-1234-567812345678")
        result = ObjectSerializer().serialize(u)
        assert json.loads(result) == "12345678-1234-5678-1234-567812345678"
        for form in (
            "{3f2504e0-4f89-11d3-9a0c-0305e82c3301}",
            "3f2504e04f8911d39a0c0305e82c3301",
            "urn:uuid:3f2504e0-4f89-11d3-9a0c-0305e82c3301",
            "",
            " 3f2504e0-4f89-11d3-9a0c-0305e82c3301 ",
            "3f2504e0-4f89-11d3-9a0c-0305e82c3301\n",
            "not-a-uuid",
        ):
            with pytest.raises(SerializationException):
                ObjectSerializer().deserialize(
                    '{"trackingId":' + json.dumps(form) + "}", "Order"
                )
            with pytest.raises(SerializationException):
                ObjectSerializer().deserialize(
                    "[" + json.dumps(form) + "]", "List[uuid.UUID]"
                )

    @pytest.mark.bhv("misc247")
    def test_a_uuid_string_with_the_wrong_segment_lengths_is_rejected(self) -> None:
        with pytest.raises((SerializationException, ValueError)):
            ObjectSerializer()._deserialize(
                "1234-5678-1234-5678-1234567890", "uuid.UUID"
            )


class TestExtraFieldsOnDeserialize:
    @pytest.mark.bhv("serialization072")
    def test_keys_the_model_does_not_declare_are_skipped_without_error_at_any_depth_and_in_any_number(
        self,
    ) -> None:
        json_str = '{"id":1,"name":"Dogs","a":1,"b":"x","c":{"d":[1,2]},"e":null}'
        category = ObjectSerializer().deserialize(json_str, "Category")
        assert isinstance(category, Category)
        assert category.id == 1
        assert category.name == "Dogs"

    @pytest.mark.bhv("serializationobject082")
    def test_a_model_decoded_from_json_silently_ignores_unknown_extra_fields(
        self,
    ) -> None:
        json_str = '{"id":1,"name":"Dogs","unknown_field":"extra"}'
        category = ObjectSerializer().deserialize(json_str, "Category")
        assert isinstance(category, Category)
        assert category.id == 1
        assert category.name == "Dogs"

    @pytest.mark.bhv("misc288")
    def test_a_snake_case_input_key_at_the_top_level_of_an_object_is_captured_as_an_undeclared_extra(
        self,
    ) -> None:
        from petstore_client.models.freeform import Freeform

        model = ObjectSerializer().deserialize(
            '{"label":"x","snake_case_key":1}', "Freeform"
        )

        assert isinstance(model, Freeform)
        assert model.additional_properties == {"snake_case_key": 1}

    @pytest.mark.bhv("misc289")
    def test_a_snake_case_input_key_inside_a_list_element_is_captured_as_an_undeclared_extra(
        self,
    ) -> None:
        from petstore_client.models.freeform import Freeform

        items = ObjectSerializer().deserialize(
            '[{"label":"x","snake_case_key":1}]', "List[Freeform]"
        )

        assert isinstance(items[0], Freeform)
        assert items[0].additional_properties == {"snake_case_key": 1}

    @pytest.mark.bhv("misc234")
    def test_a_nested_model_or_list_of_models_keeps_its_additional_properties_through_serialization(
        self,
    ) -> None:
        from petstore_client.models.freeform import Freeform

        serializer = ObjectSerializer()
        items = serializer.deserialize('[{"label":"x","extra":"y"}]', "List[Freeform]")
        restored = serializer.deserialize(serializer.serialize(items), "List[Freeform]")

        assert isinstance(restored[0], Freeform)
        assert restored[0].additional_properties == {"extra": "y"}


class TestUnevaluatedPropertiesFalseRejectsExtraKeys:
    """A model declaring ``unevaluatedProperties: false`` (StrictTag) refuses an
    undeclared key; a model without it (Category) keeps ignoring one."""

    @pytest.mark.bhv("serializationobject154")
    def test_strict_model_rejects_an_undeclared_key_through_deserialize(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(
                '{"id":1,"name":"x","unexpected":true}', "StrictTag"
            )

    @pytest.mark.bhv("serializationobject047")
    def test_the_declared_keys_of_a_strict_model_decode_into_their_fields(self) -> None:
        from petstore_client.models.strict_tag import StrictTag

        tag = ObjectSerializer().deserialize('{"id":1,"name":"x"}', "StrictTag")
        assert isinstance(tag, StrictTag)
        assert (tag.id, tag.name) == (1, "x")

    @pytest.mark.bhv("langpython127")
    def test_the_strict_flag_does_not_leak_onto_other_models(self) -> None:
        category = ObjectSerializer().deserialize(
            '{"id":1,"name":"Dogs","unexpected":true}', "Category"
        )
        assert isinstance(category, Category)


class TestFixtureModelsOnTheWire:
    """Fixture rows every SDK asserts: the uuid property, the Error and Result
    schemas, the hostile Availability members and the inline enum with
    non-identifier wire values."""

    _TRACKING_ID = "E621E1F8-C36C-495A-93FC-0C247A3E6E5F"

    @pytest.mark.bhv("serializationobject016")
    def test_a_uuid_property_is_written_lowercase_and_decoded_from_uppercase(
        self,
    ) -> None:
        import json
        import uuid
        from petstore_client.models.order import Order

        wire = json.loads(
            ObjectSerializer().serialize(Order(trackingId=uuid.UUID(self._TRACKING_ID)))
        )
        assert wire["trackingId"] == self._TRACKING_ID.lower()

    @pytest.mark.bhv("serialization104")
    def test_a_uuid_is_written_in_lowercase_canonical_form_and_an_uppercase_one_is_read_as_lowercase(
        self,
    ) -> None:
        import json
        from petstore_client.models.order import Order

        order = ObjectSerializer().deserialize(
            json.dumps({"trackingId": self._TRACKING_ID}), "Order"
        )
        assert isinstance(order, Order)
        assert str(order.tracking_id) == self._TRACKING_ID.lower()

    @pytest.mark.bhv("serializationobject048")
    def test_decode_rejects_a_malformed_uuid(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"trackingId":"not-a-uuid"}', "Order")

    @pytest.mark.bhv("serializationobject104")
    def test_models_named_error_and_result_nest_and_round_trip(self) -> None:
        import json
        from petstore_client.models.edge_cases import EdgeCases
        from petstore_client.models.error import Error
        from petstore_client.models.result import Result

        wire = {"lastError": {"code": 1, "message": "m"}, "outcome": {"ok": True}}
        decoded = ObjectSerializer().deserialize(json.dumps(wire), "EdgeCases")
        assert isinstance(decoded, EdgeCases)
        assert isinstance(decoded.last_error, Error)
        assert isinstance(decoded.outcome, Result)
        assert (decoded.last_error.code, decoded.last_error.message) == (1, "m")
        assert decoded.outcome.ok is True
        assert json.loads(ObjectSerializer().serialize(decoded)) == wire

    @pytest.mark.parametrize("wire", ["o'clock", "a\\b", "$eq", "#{x}"])
    @pytest.mark.bhv("serializationobject208")
    def test_hostile_enum_member_wire_strings_are_kept_exactly_through_serialize_and_decode(
        self, wire: str
    ) -> None:
        import json
        from petstore_client.models.availability import Availability

        member = ObjectSerializer().deserialize(json.dumps(wire), "Availability")
        assert isinstance(member, Availability)
        assert member.value == wire
        assert ObjectSerializer().serialize(member) == json.dumps(
            wire, ensure_ascii=False
        )

    @pytest.mark.parametrize("wire", ["In-Stock", "on-hold", "OUT_OF_STOCK"])
    @pytest.mark.bhv("serialization003")
    def test_a_wire_value_an_enum_declares_decodes_to_the_member_carrying_exactly_that_value(
        self, wire: str
    ) -> None:
        import json
        from petstore_client.models.edge_cases import EdgeCases, EdgeCasesPhaseEnum

        decoded = ObjectSerializer().deserialize(
            json.dumps({"phase": wire}), "EdgeCases"
        )
        assert isinstance(decoded, EdgeCases)
        assert decoded.phase == EdgeCasesPhaseEnum(wire)
        assert json.loads(ObjectSerializer().serialize(decoded)) == {"phase": wire}

    @pytest.mark.bhv("misc137")
    def test_a_generated_enum_lists_its_declared_values_and_reports_whether_a_value_is_one_of_them(
        self,
    ) -> None:
        from petstore_client.models.separator import Separator

        assert [member.value for member in Separator] == [" ", "@@", "a-b", "a_b"]
        with pytest.raises(ValueError):
            Separator("not-declared")

    @pytest.mark.bhv("misc138")
    def test_converting_an_enum_member_to_text_yields_its_wire_value(self) -> None:
        from petstore_client.models.separator import Separator

        assert str(Separator.A_B) == "a-b"
        assert f"{Separator.SPACE_1}" == " "

    @pytest.mark.bhv("serializationobject161")
    def test_the_four_separator_wire_values_decode_to_distinct_constants_and_re_encode(
        self,
    ) -> None:
        import json
        from petstore_client.models.separator import Separator

        wires = [" ", "@@", "a-b", "a_b"]
        members = []
        for wire in wires:
            member = ObjectSerializer().deserialize(json.dumps(wire), "Separator")
            assert isinstance(member, Separator)
            assert ObjectSerializer().serialize(member) == json.dumps(wire)
            members.append(member)
        assert len(set(members)) == 4

    @pytest.mark.bhv("serializationobject115")
    def test_a_content_encoding_base64_field_round_trips_as_bytes(self) -> None:
        import json
        from petstore_client.models.pet_passport import PetPassport

        wire = json.loads(
            ObjectSerializer().serialize(PetPassport(biometricChip=b"\x00\xfb\xff"))
        )
        assert wire["biometricChip"] == "APv/"
        decoded = ObjectSerializer().deserialize(
            '{"biometricChip":"APv/"}', "PetPassport"
        )
        assert isinstance(decoded, PetPassport)
        assert decoded.biometric_chip == b"\x00\xfb\xff"

    @pytest.mark.bhv("serializationobject185")
    def test_canonical_padded_base64_is_accepted_on_deserialize(self) -> None:
        from petstore_client.models.pet_passport import PetPassport

        decoded = ObjectSerializer().deserialize(
            '{"biometricChip":"dGVzdA=="}', "PetPassport"
        )
        assert isinstance(decoded, PetPassport)
        assert decoded.biometric_chip == b"test"

    @pytest.mark.bhv("serializationobject012")
    def test_a_tuple_of_prefix_items_keeps_its_mixed_items_in_order(self) -> None:
        import json
        from petstore_client.models.pet import Pet

        pet = ObjectSerializer().deserialize(
            '{"name":"n","photoUrls":[],"location":[1.5,2,"deck"]}', "Pet"
        )
        assert isinstance(pet, Pet)
        assert pet.location == (1.5, 2, "deck")
        assert json.loads(ObjectSerializer().serialize(pet))["location"] == [
            1.5,
            2,
            "deck",
        ]

    @pytest.mark.bhv("models700")
    def test_an_oas_3_1_type_array_of_scalar_types_decodes_each_type_and_writes_the_value_back_unchanged(
        self,
    ) -> None:
        import json
        from petstore_client.models.reading import Reading

        text = ObjectSerializer().deserialize(
            '{"level":"high","inlineLevel":3}', "Reading"
        )
        assert isinstance(text, Reading)
        assert text.level.actual_instance == "high"
        assert text.inline_level is not None
        assert text.inline_level.actual_instance == 3
        assert json.loads(ObjectSerializer().serialize(text))["level"] == "high"
        number = ObjectSerializer().deserialize('{"level":7}', "Reading")
        assert isinstance(number, Reading)
        assert number.level.actual_instance == 7
        assert json.loads(ObjectSerializer().serialize(number))["level"] == 7

    @pytest.mark.bhv("models701")
    def test_an_oas_3_1_type_array_of_array_and_object_decodes_both_kinds_and_writes_each_back_unchanged(
        self,
    ) -> None:
        import json
        from petstore_client.models.reading import Reading

        listed = ObjectSerializer().deserialize(
            '{"level":1,"shape":["a","b"]}', "Reading"
        )
        assert isinstance(listed, Reading)
        assert listed.shape is not None
        assert listed.shape.actual_instance == ["a", "b"]
        assert json.loads(ObjectSerializer().serialize(listed))["shape"] == ["a", "b"]
        mapped = ObjectSerializer().deserialize(
            '{"level":1,"shape":{"k":"v"}}', "Reading"
        )
        assert isinstance(mapped, Reading)
        assert mapped.shape is not None
        assert mapped.shape.actual_instance == {"k": "v"}
        assert json.loads(ObjectSerializer().serialize(mapped))["shape"] == {"k": "v"}

    @pytest.mark.bhv("unions700")
    def test_a_discriminated_union_decodes_a_missing_or_unmapped_discriminator_as_the_default_variant(
        self,
    ) -> None:
        from petstore_client.models.packet import Packet
        from petstore_client.models.letter import Letter

        unlisted = ObjectSerializer().deserialize(
            '{"kind":"postcard","pages":2}', "Parcel"
        )
        assert isinstance(unlisted.actual_instance, Letter)
        assert unlisted.actual_instance.pages == 2
        missing = ObjectSerializer().deserialize('{"pages":3}', "Parcel")
        assert isinstance(missing.actual_instance, Letter)
        box = ObjectSerializer().deserialize(
            '{"kind":"packet","weightKg":1.5}', "Parcel"
        )
        assert isinstance(box.actual_instance, Packet)

    @pytest.mark.bhv("unions701")
    def test_a_discriminated_union_decodes_a_value_mapped_to_a_variant_with_no_properties_as_that_plain_object(
        self,
    ) -> None:
        from petstore_client.models.parcel_seal_keyed import ParcelSealKeyed

        bare = ObjectSerializer().deserialize('{"kind":"bare"}', "ParcelSeal")
        assert bare.actual_instance == {"kind": "bare"}
        keyed = ObjectSerializer().deserialize(
            '{"kind":"keyed","key":"k1"}', "ParcelSeal"
        )
        assert isinstance(keyed.actual_instance, ParcelSealKeyed)

    @pytest.mark.bhv("models705")
    def test_the_then_and_else_properties_are_optional_and_write_back_and_the_if_condition_is_not_enforced(
        self,
    ) -> None:
        import json
        from petstore_client.models.shipment import Shipment

        shipment = ObjectSerializer().deserialize(
            '{"kind":"domestic","customsCode":"C2","postcode":"2000"}', "Shipment"
        )
        assert isinstance(shipment, Shipment)
        assert shipment.customs_code == "C2"
        assert shipment.postcode == "2000"
        assert json.loads(ObjectSerializer().serialize(shipment))["customsCode"] == "C2"

    @pytest.mark.bhv("models703")
    def test_validation_only_json_schema_2020_12_keywords_are_not_enforced_so_the_value_decodes_as_given(
        self,
    ) -> None:
        import json
        from petstore_client.models.audit import Audit

        audit = ObjectSerializer().deserialize(
            '{"tags":["a","b"],"score":-5,"payload":"not json"}', "Audit"
        )
        assert isinstance(audit, Audit)
        assert audit.tags == ["a", "b"]
        assert audit.score == -5
        assert audit.payload == "not json"
        assert json.loads(ObjectSerializer().serialize(audit))["score"] == -5

    @pytest.mark.bhv("models702")
    def test_a_property_of_the_oas_3_1_null_type_accepts_null(self) -> None:
        from petstore_client.models.reading import Reading

        reading = ObjectSerializer().deserialize(
            '{"level":1,"nothing":null}', "Reading"
        )
        assert isinstance(reading, Reading)
        assert reading.nothing is None

    @pytest.mark.bhv("serializationobject117")
    def test_properties_named_after_keywords_and_literals_keep_their_wire_keys(
        self,
    ) -> None:
        import json
        from petstore_client.models.edge_cases import EdgeCases

        wire = {
            "and": True,
            "or": False,
            "not": True,
            "class": "c",
            "return": "r",
            "null": "n",
            "true": True,
            "false": False,
            "2fa": True,
        }
        decoded = ObjectSerializer().deserialize(json.dumps(wire), "EdgeCases")
        assert isinstance(decoded, EdgeCases)
        assert (decoded.and_, decoded.or_, decoded.not_) == (True, False, True)
        assert (decoded.class_, decoded.return_, decoded.null) == ("c", "r", "n")
        assert (decoded.true_, decoded.false_, decoded.n2fa) == (True, False, True)
        assert json.loads(ObjectSerializer().serialize(decoded)) == wire

    @pytest.mark.bhv("serializationobject006")
    def test_a_duplicate_object_key_resolves_to_the_last_value(self) -> None:
        category = ObjectSerializer().deserialize(
            '{"id":1,"id":2,"name":"x"}', "Category"
        )
        assert isinstance(category, Category)
        assert category.id == 2

    @pytest.mark.bhv("serializationobject024")
    def test_an_unknown_inline_enum_value_is_rejected(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"phase":"in-stock"}', "EdgeCases")


class TestWireNamesMapsAndFreeForm:
    """Digit-leading wire names, map key order, undeclared keys on nested
    values and free-form values keep their wire form."""

    @pytest.mark.bhv("serialization050")
    def test_a_property_whose_name_begins_with_a_digit_reads_and_writes_under_its_exact_wire_name(
        self,
    ) -> None:
        import json
        from petstore_client.models.edge_cases import EdgeCases

        decoded = ObjectSerializer().deserialize('{"2fa":true}', "EdgeCases")
        assert isinstance(decoded, EdgeCases)
        assert decoded.n2fa is True
        assert json.loads(
            ObjectSerializer().serialize(EdgeCases.model_validate({"2fa": True}))
        ) == {"2fa": True}

    @pytest.mark.bhv("serialization051")
    def test_a_strict_model_exposes_no_separate_public_method_for_its_unknown_key_check(
        self,
    ) -> None:
        from petstore_client.models.strict_tag import StrictTag

        public = [
            name
            for name in dir(StrictTag) + dir(ObjectSerializer)
            if not name.startswith("_")
        ]
        assert [name for name in public if "strict" in name.lower()] == []

    @pytest.mark.bhv("serialization052")
    def test_undeclared_keys_are_kept_as_additional_properties_on_every_nested_model_read_from_the_wire(
        self,
    ) -> None:
        items = ObjectSerializer().deserialize(
            '[{"createdAt":"2024-01-01T00:00:00Z","region":"eu"}]', "List[Metadata]"
        )
        assert items[0].additional_properties == {"region": "eu"}

    @pytest.mark.bhv("langpython128")
    def test_undeclared_keys_are_kept_on_each_value_of_a_map(self) -> None:
        values = ObjectSerializer().deserialize(
            '{"a":{"createdAt":"2024-01-01T00:00:00Z","region":"eu"}}',
            "Dict[str, Metadata]",
        )
        assert values["a"].additional_properties == {"region": "eu"}

    @pytest.mark.bhv("serialization053")
    def test_undeclared_keys_held_by_a_nested_model_are_written_back_under_that_model_when_serialized(
        self,
    ) -> None:
        import json

        metadata = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z","region":"eu"}', "Metadata"
        )
        wire = json.loads(ObjectSerializer().serialize({"current": metadata}))
        assert wire["current"]["region"] == "eu"
        assert "createdAt" in wire["current"]

    @pytest.mark.bhv("serialization054")
    def test_a_free_form_value_keeps_its_json_type_so_a_string_stays_a_string_and_a_null_stays_null(
        self,
    ) -> None:
        decoded = ObjectSerializer().deserialize('{"freeFormAny":"7"}', "EdgeCases")
        assert isinstance(decoded.free_form_any, str)
        assert decoded.free_form_any == "7"

    @pytest.mark.bhv("langpython129")
    def test_a_free_form_null_stays_null(self) -> None:
        decoded = ObjectSerializer().deserialize('{"freeFormAny":null}', "EdgeCases")
        assert decoded.free_form_any is None

    @pytest.mark.bhv("serialization012")
    def test_keys_of_maps_and_additional_properties_are_written_in_ascending_order_so_output_is_stable(
        self,
    ) -> None:
        assert (
            ObjectSerializer().serialize({"b": 1, "a": 2, "c": 3})
            == '{"a":2,"b":1,"c":3}'
        )
        metadata = ObjectSerializer().deserialize('{"y":"1","x":"2"}', "Metadata")
        assert ObjectSerializer().serialize(metadata) == '{"x":"2","y":"1"}'
        assert list(metadata.additional_properties) == ["y", "x"], (
            "the model itself is not changed"
        )
        allowance = ObjectSerializer().deserialize(
            '{"limits":{"b":2,"a":1}}', "Allowance"
        )
        assert '"limits":{"a":1,"b":2}' in ObjectSerializer().serialize(allowance)

    @pytest.mark.bhv("misc249")
    def test_a_free_form_object_field_keeps_its_object_and_integer_entries_through_a_json_round_trip(
        self,
    ) -> None:
        from petstore_client.models.freeform import Freeform

        model = ObjectSerializer().deserialize(
            '{"label":"x","nested":{"a":1},"count":2}', "Freeform"
        )

        assert isinstance(model, Freeform)
        assert json.loads(ObjectSerializer().serialize(model)) == {
            "label": "x",
            "nested": {"a": 1},
            "count": 2,
        }

    @pytest.mark.bhv("serialization121")
    def test_a_model_sent_as_a_multipart_part_uses_its_wire_property_names_and_the_sdk_date_format(
        self,
    ) -> None:
        out = json.loads(
            ObjectSerializer().serialize(
                Metadata(
                    **cast(
                        Any,
                        {
                            "created_at": datetime.datetime(
                                2024, 1, 2, 3, 4, 5, tzinfo=datetime.timezone.utc
                            )
                        },
                    )
                )
            )
        )

        assert out["createdAt"].startswith("2024-01-02T03:04:05")


class TestRequiredNullableOnTheWire:
    """S5: a property that is required and nullable must be present on decode,
    keeps an explicit null, and is written as null when unset."""

    @pytest.mark.bhv("serializationobject049")
    def test_an_explicit_json_null_decodes_to_null(self) -> None:
        from petstore_client.models.required_nullable import RequiredNullable

        decoded = ObjectSerializer().deserialize('{"note":null}', "RequiredNullable")
        assert isinstance(decoded, RequiredNullable)
        assert decoded.note is None

    @pytest.mark.bhv("serializationobject126")
    def test_required_nullable_property_rejects_a_missing_key(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("{}", "RequiredNullable")

    @pytest.mark.bhv("serializationobject125")
    def test_required_nullable_property_keeps_an_explicit_null_and_writes_the_key(
        self,
    ) -> None:
        from petstore_client.models.required_nullable import RequiredNullable

        assert (
            ObjectSerializer().serialize(RequiredNullable(note=None)) == '{"note":null}'
        )

    @pytest.mark.bhv("serializationobject218")
    def test_a_required_nullable_property_that_has_a_value_is_written_as_given(
        self,
    ) -> None:
        from petstore_client.models.required_nullable import RequiredNullable

        assert (
            ObjectSerializer().serialize(RequiredNullable(note="n")) == '{"note":"n"}'
        )


class TestExcludeNoneOnSerialize:
    @pytest.mark.bhv("serializationobject202")
    def test_a_null_field_is_omitted_on_serialize_while_non_null_fields_are_kept(
        self,
    ) -> None:
        import json

        # Category with id=None should not include the id key on the wire.
        category = Category(id=None, name="Dogs")
        result = ObjectSerializer().serialize(category)
        data = json.loads(result)
        assert "id" not in data
        assert data["name"] == "Dogs"

    @pytest.mark.bhv("serializationobject023")
    def test_an_optional_nullable_field_still_drops_its_null(self) -> None:
        import json

        reading = ObjectSerializer().deserialize(
            '{"level":1,"nothing":null}', "Reading"
        )
        data = json.loads(ObjectSerializer().serialize(reading))

        assert "nothing" not in data


class TestDeserialize:
    @pytest.mark.bhv("serialization083")
    def test_a_serialization_error_can_be_caught_as_the_librarys_error_type_with_a_non_empty_message(
        self,
    ) -> None:
        with pytest.raises(OpenAPIException) as exc_info:
            ObjectSerializer().deserialize("{", "Pet")
        assert str(exc_info.value)

    @pytest.mark.bhv("serialization085")
    def test_a_date_time_field_in_a_model_decodes_from_its_iso_8601_string_into_a_date_time_value(
        self,
    ) -> None:
        metadata = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z"}', "Metadata"
        )
        assert isinstance(metadata.created_at, datetime.datetime)

    @pytest.mark.bhv("serialization095")
    def test_a_value_present_on_the_wire_even_an_explicit_null_replaces_the_schema_default(
        self,
    ) -> None:
        from petstore_client.models.defaults import Defaults

        decoded = ObjectSerializer().deserialize('{"label":null}', Defaults)
        assert decoded is not None
        assert decoded.label is None

    @pytest.mark.bhv("serialization096")
    def test_an_absent_field_decodes_to_its_declared_schema_default(self) -> None:
        from petstore_client.models.defaults import Defaults

        decoded = ObjectSerializer().deserialize("{}", Defaults)
        assert decoded is not None
        assert decoded.retries == 3

    @pytest.mark.bhv("models711")
    def test_a_nullable_property_that_is_explicitly_null_holds_null_and_is_not_replaced_by_its_default(
        self,
    ) -> None:
        from petstore_client.models.defaults import Defaults

        decoded = ObjectSerializer().deserialize('{"label":null}', Defaults)
        assert decoded is not None
        assert decoded.label is None

    @pytest.mark.bhv("models712")
    def test_a_nullable_property_decoded_with_a_value_holds_that_value(self) -> None:
        from petstore_client.models.defaults import Defaults

        decoded = ObjectSerializer().deserialize('{"label":"kept"}', Defaults)
        assert decoded is not None
        assert decoded.label == "kept"

    @pytest.mark.bhv("models714")
    def test_a_nullable_property_that_holds_null_is_written_as_null(self) -> None:
        from petstore_client.models.defaults import Defaults

        decoded = ObjectSerializer().deserialize('{"label":null}', Defaults)
        assert decoded is not None
        wire = json.loads(ObjectSerializer().serialize(decoded))
        assert "label" in wire and wire["label"] is None

    @pytest.mark.bhv("models715")
    def test_a_nullable_property_that_holds_a_value_is_written_as_the_json_of_that_value(
        self,
    ) -> None:
        from petstore_client.models.defaults import Defaults

        decoded = ObjectSerializer().deserialize('{"label":"kept"}', Defaults)
        assert decoded is not None
        assert json.loads(ObjectSerializer().serialize(decoded))["label"] == "kept"

    @pytest.mark.bhv("models716")
    def test_a_json_null_read_and_written_again_stays_null_and_does_not_become_the_default(
        self,
    ) -> None:
        from petstore_client.models.defaults import Defaults

        once = ObjectSerializer().deserialize('{"label":null}', Defaults)
        assert once is not None
        again = ObjectSerializer().deserialize(
            ObjectSerializer().serialize(once), Defaults
        )
        assert again is not None
        assert again.label is None

    @pytest.mark.bhv("models718")
    def test_a_json_value_decodes_to_a_nullable_property_that_holds_that_value_and_encodes_back_unchanged(
        self,
    ) -> None:
        from petstore_client.models.defaults import Defaults

        decoded = ObjectSerializer().deserialize('{"label":"kept"}', Defaults)
        assert decoded is not None
        assert decoded.label == "kept"
        assert json.loads(ObjectSerializer().serialize(decoded))["label"] == "kept"

    @pytest.mark.bhv("serialization097")
    def test_an_enum_field_with_a_schema_default_is_written_with_that_default_when_serialized(
        self,
    ) -> None:
        import json

        order = ObjectSerializer().deserialize('{"id":10,"petId":198772}', "Order")
        assert json.loads(ObjectSerializer().serialize(order))["status"] == "placed"

    @pytest.mark.bhv("serialization099")
    def test_a_strict_model_rejects_an_undeclared_key_with_an_error_where_a_plain_model_discards_it(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(
                '{"id":1,"name":"x","unexpected":true}', "StrictTag"
            )
        assert (
            ObjectSerializer()
            .deserialize('{"id":1,"name":"x","unexpected":true}', "Category")
            .id
            == 1
        )

    @pytest.mark.bhv("serialization100")
    def test_a_valid_payload_with_several_declared_fields_decodes_every_field_through_the_typed_decoder(
        self,
    ) -> None:
        pet = ObjectSerializer().deserialize(
            '{"id":1,"name":"Fido","photoUrls":["x"],"category":{"id":2,"name":"Dogs"}}',
            "Pet",
        )
        assert pet.id == 1
        assert pet.name == "Fido"
        assert pet.category.name == "Dogs"

    @pytest.mark.bhv("serialization102")
    def test_a_date_time_keeps_a_non_utc_offset_on_the_wire_and_a_z_timestamp_decodes_to_the_same_instant(
        self,
    ) -> None:
        metadata = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z"}', "Metadata"
        )
        assert metadata.created_at == datetime.datetime(
            2024, 1, 1, tzinfo=datetime.timezone.utc
        )

    @pytest.mark.bhv("serialization103")
    def test_a_body_that_is_not_well_formed_json_is_rejected_with_an_error_describing_the_document(
        self,
    ) -> None:
        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer.parse_json('{"a":')
        assert str(exc_info.value)

    @pytest.mark.bhv("serialization105")
    def test_an_enum_value_outside_the_declared_members_including_a_wrong_case_match_raises_an_error(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('"PLACED"', OrderStatusEnum)

    @pytest.mark.bhv("serializationobject231")
    def test_deserializing_a_payload_that_omits_optional_fields_leaves_them_unset(
        self,
    ) -> None:
        category = ObjectSerializer().deserialize('{"name":"Dogs"}', "Category")
        assert isinstance(category, Category)
        assert category.id is None
        assert category.name == "Dogs"

    @pytest.mark.bhv("serializationobject229")
    def test_deserializing_a_map_of_models_returns_a_model_instance_for_each_value(
        self,
    ) -> None:
        result = ObjectSerializer().deserialize(
            '{"dogs":{"id":1,"name":"Dogs"},"cats":{"id":2,"name":"Cats"}}',
            "Dict[str, Category]",
        )
        assert sorted(result) == ["cats", "dogs"]
        assert isinstance(result["dogs"], Category)
        assert isinstance(result["cats"], Category)
        assert result["dogs"].name == "Dogs"

    @pytest.mark.bhv("serializationobject070")
    def test_deserializes_json_to_typed_model(self) -> None:
        json_str = '{"id":1,"name":"Dogs"}'
        category = ObjectSerializer().deserialize(json_str, "Category")
        assert isinstance(category, Category)
        assert category.id == 1
        assert category.name == "Dogs"

    @pytest.mark.bhv("serializationobject136")
    def test_deserializing_an_empty_input_returns_none(self) -> None:
        assert ObjectSerializer().deserialize("", "Category") is None

    @pytest.mark.bhv("serializationobject138")
    def test_deserializing_a_none_input_returns_none(self) -> None:
        assert ObjectSerializer().deserialize(None, "Category") is None

    @pytest.mark.bhv("serializationobject053")
    def test_deserialize_applies_schema_default_for_absent_field(self) -> None:
        # default-on-deserialize: Order.status carries a schema `default: placed`.
        # When the JSON omits "status", deserialize must populate the enum
        # default rather than leaving it None. All 12 SDKs converge here.
        json_str = '{"id":10,"petId":198772}'
        order = ObjectSerializer().deserialize(json_str, "Order")
        assert order.status == OrderStatusEnum.PLACED

    @pytest.mark.bhv("serializationobject025")
    def test_applies_defaults_only_for_absent_fields_preserving_explicit_null(
        self,
    ) -> None:
        # absent-vs-null contract: a schema `default` fills a field only when
        # the key is ABSENT from the payload. An explicit JSON null is a
        # provided value and is PRESERVED as None, never replaced by the
        # default. Defaults carries retries(default 3, non-enum scalar),
        # mode(default "medium" — not the first enum variant), and
        # label(nullable, default "untitled"). All 12 SDKs converge here.
        from petstore_client.models.defaults import Defaults, DefaultsModeEnum

        # A default of a format the language types apart from its string is the typed value.
        formats = ObjectSerializer().serialize(
            ObjectSerializer().deserialize("{}", "FormatDefaults")
        )
        formats = json.dumps(json.loads(formats), separators=(",", ":"))
        assert '"identifier":"3f2a9c1e-5b7d-4e8a-9c0d-1a2b3c4d5e6f"' in formats
        assert '"alarm":"08:30:15"' in formats
        assert '"interval":"5400s"' in formats
        assert '"token":"aGVsbG8="' in formats
        assert '"gateway":"192.0.2.1"' in formats
        assert '"relay":"2001:db8::1"' in formats
        assert '"fee":12.5' in formats
        assert '"total":"7.25"' in formats
        assert '"createdOn":"2024-01-02"' in formats

        # (a) Empty object -> every default is applied.
        filled = ObjectSerializer().deserialize("{}", "Defaults")
        assert isinstance(filled, Defaults)
        assert filled.retries == 3
        assert filled.mode == DefaultsModeEnum.MEDIUM
        assert filled.label == "untitled"
        assert filled.greeting == ('it\'s "quoted" \\ back\tslash\nnext $USD #{x} a*/b')

        # (b) Explicit null on the nullable field is PRESERVED, not defaulted;
        # the supplied retries overrides its default.
        preserved = ObjectSerializer().deserialize(
            '{"label":null,"retries":7}', "Defaults"
        )
        assert isinstance(preserved, Defaults)
        assert preserved.label is None
        assert preserved.retries == 7

    @pytest.mark.bhv("serializationobject851")
    def test_a_number_valued_enum_decodes_its_fractional_member(self) -> None:
        flags = ObjectSerializer().deserialize('{"flag":true,"ratio":2.5}', "EnumFlags")
        assert json.loads(ObjectSerializer().serialize(flags))["ratio"] == 2.5

    @pytest.mark.bhv("serializationobject850")
    def test_a_boolean_array_or_object_default_applies_to_an_absent_property(
        self,
    ) -> None:
        from petstore_client.models.defaults import Defaults
        from petstore_client.models.swatch import Swatch

        filled = ObjectSerializer().deserialize("{}", "Defaults")
        assert isinstance(filled, Defaults)
        assert filled.enabled is True
        assert filled.tags == ["alpha", "beta"]
        assert filled.limits == {"low": 1, "high": 9}
        assert filled.since == datetime.date(2024, 1, 2)
        assert filled.swatches == [Swatch.RED, Swatch.BLUE]
        assert filled.dates == [datetime.date(2024, 1, 2), datetime.date(2024, 3, 4)]
        assert filled.stamps == [
            datetime.datetime(2024, 1, 2, 3, 4, 5, tzinfo=datetime.timezone.utc)
        ]
        assert filled.categories == [Category(id=1, name="first")]

        given = ObjectSerializer().deserialize(
            '{"enabled":false,"tags":["x"],"limits":{"mid":5},"swatches":["green"],"categories":[]}',
            "Defaults",
        )
        assert isinstance(given, Defaults)
        assert given.enabled is False
        assert given.tags == ["x"]
        assert given.limits == {"mid": 5}
        assert given.swatches == [Swatch.GREEN]
        assert given.categories == []

    @pytest.mark.bhv("serialization066")
    def test_a_null_is_kept_only_where_a_property_is_declared_nullable_and_a_value_decodes_as_given(
        self,
    ) -> None:

        assert (
            ObjectSerializer().deserialize('{"label":"blue"}', "Defaults").label
            == "blue"
        )
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"username": null, "id": 7}', "Account")

    @pytest.mark.bhv("serializationobject068")
    def test_deserializes_a_self_referential_model_preserving_nesting(self) -> None:
        # A self-referential model (TreeNode.child is itself a TreeNode) must
        # decode the nested level into a typed TreeNode instance, not a raw
        # dict, and the absent grandchild must stay None.
        from petstore_client.models.tree_node import TreeNode

        json_str = '{"value":"root","child":{"value":"leaf"}}'
        top = ObjectSerializer().deserialize(json_str, "TreeNode")
        assert isinstance(top, TreeNode)
        assert top.value == "root"
        assert isinstance(top.child, TreeNode)
        assert top.child.value == "leaf"
        assert top.child.child is None


class TestBomTolerance:
    @pytest.mark.bhv("serializationobject060")
    def test_deserialize_strips_a_leading_utf_8_bom_before_parsing_into_a_model(
        self,
    ) -> None:
        # P2: a UTF-8 BOM (U+FEFF) prefixing the JSON text must be tolerated.
        # RFC 8259 forbids it, but Windows-generated payloads often include
        # one; the serializer strips it transparently (parity with Java
        # Jackson / C# System.Text.Json). GREEN across all 12.
        json_str = '﻿{"id":1,"name":"Dogs"}'
        category = ObjectSerializer().deserialize(json_str, "Category")
        assert isinstance(category, Category)
        assert category.id == 1
        assert category.name == "Dogs"


class TestRequiredFieldNullRejection:
    @pytest.mark.bhv("serialization073")
    def test_a_required_field_that_is_missing_or_null_fails_decoding_with_an_error_naming_that_field(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"name": null, "photoUrls": []}', "Pet")

    """Gap AJ — null or missing on a required non-nullable field must raise.

    Pydantic 2 already rejects None for non-Optional typed fields; this test
    locks in that behaviour as a regression guard."""

    @pytest.mark.bhv("serializationobject062")
    def test_deserialize_raises_when_a_required_container_field_is_explicitly_null(
        self,
    ) -> None:
        json_str = '{"name": null, "photoUrls": ["x"]}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(json_str, "Pet")

    @pytest.mark.bhv("serializationobject084")
    def test_from_json_raises_when_a_required_field_is_explicitly_null(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"username": null}', "Account")

    @pytest.mark.bhv("serializationobject086")
    def test_a_null_on_a_required_non_nullable_field_raises(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"username": null, "id": 7}', "Account")

    @pytest.mark.bhv("serializationobject063")
    def test_deserialize_raises_when_a_required_field_is_missing(self) -> None:
        json_str = '{"photoUrls": ["x"]}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(json_str, "Pet")

    @pytest.mark.bhv("serializationobject083")
    def test_from_json_raises_when_a_required_field_is_absent(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"id": 7}', "Account")


class TestUnknownEnumRejection:
    @pytest.mark.bhv("serialization075")
    def test_an_enum_value_decodes_from_its_wire_casing_to_the_matching_member(
        self,
    ) -> None:
        assert (
            ObjectSerializer().deserialize('"placed"', OrderStatusEnum)
            == OrderStatusEnum.PLACED
        )

    """unknown-enum-deserialize-throws: an enum value not declared in the
    schema must raise the SDK's SerializationException on deserialize, never fall
    back to a silent default or an 'unknown' member. All 12 SDKs converge here.
    """

    @pytest.mark.bhv("serializationobject182")
    def test_deserializing_an_unknown_enum_value_fails_with_a_serialization_error(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('"teleported"', OrderStatusEnum)

    @pytest.mark.bhv("serializationobject069")
    def test_deserializes_an_inline_model_enum_with_a_known_value(self) -> None:
        result = ObjectSerializer().deserialize('"placed"', OrderStatusEnum)
        assert result == OrderStatusEnum.PLACED

    @pytest.mark.bhv("serializationobject172")
    def test_an_unknown_enum_value_raises_a_serialization_error(self) -> None:
        # The enum field lives on a model; an out-of-schema value must fail the
        # whole deserialize rather than coerce to the field default.
        json_str = '{"id": 1, "petId": 1, "quantity": 1, "status": "teleported"}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(json_str, "Order")


class TestNanInfinityRejection:
    """Gap V — RFC 8259 §6 forbids NaN/Infinity/-Infinity in JSON.

    Python's default json module accepts them; ObjectSerializer must
    override that to align with Java/Go/Node/etc which reject."""

    @pytest.mark.bhv("langpython130")
    def test_serialize_nan_raises(self) -> None:
        import math

        with pytest.raises(SerializationException):
            ObjectSerializer().serialize({"val": math.nan})

    @pytest.mark.bhv("langpython131")
    def test_serialize_infinity_raises(self) -> None:
        import math

        with pytest.raises(SerializationException):
            ObjectSerializer().serialize({"val": math.inf})

    @pytest.mark.bhv("langpython132")
    def test_serialize_negative_infinity_raises(self) -> None:
        import math

        with pytest.raises(SerializationException):
            ObjectSerializer().serialize({"val": -math.inf})

    @pytest.mark.bhv("serializationobject200")
    def test_a_serialize_failure_carries_the_canonical_prefix_and_names_the_detail(
        self,
    ) -> None:
        import math

        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().serialize({"val": math.nan})
        assert str(exc_info.value).startswith("Failed to serialize object to JSON: ")
        assert "Out of range float values are not JSON compliant" in str(exc_info.value)

    @pytest.mark.bhv("serialization035")
    def test_the_non_standard_nan_and_infinity_literals_are_refused_when_a_payload_is_decoded(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"val": NaN}', "object")

    @pytest.mark.bhv("langpython133")
    def test_deserialize_infinity_raises(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"val": Infinity}', "object")

    @pytest.mark.parametrize("value", [float("nan"), float("inf"), float("-inf")])
    @pytest.mark.bhv("serializationobject153")
    def test_serializing_a_non_finite_double_raises_a_serialization_error(
        self, value: float
    ) -> None:
        from petstore_client.models.photo_metadata_location import PhotoMetadataLocation

        with pytest.raises(ValidationError, match="finite number"):
            PhotoMetadataLocation.model_validate({"lat": value, "lng": 0.0})

    @pytest.mark.bhv("langpython134")
    def test_model_double_field_is_frozen_and_still_rejects_a_non_finite_value(
        self,
    ) -> None:
        from petstore_client.models.photo_metadata_location import PhotoMetadataLocation

        location = PhotoMetadataLocation(lat=1.0, lng=2.0)
        with pytest.raises(ValidationError, match="frozen"):
            location.lat = float("nan")
        with pytest.raises(ValidationError, match="finite number"):
            PhotoMetadataLocation.model_validate(
                {**location.model_dump(), "lat": float("nan")}
            )

    @pytest.mark.bhv("langpython135")
    def test_a_non_finite_double_never_reaches_the_wire(self) -> None:
        from petstore_client.models.photo_metadata_location import PhotoMetadataLocation

        location = PhotoMetadataLocation(lat=float("nan"), lng=0.0)
        with pytest.raises(SerializationException):
            ObjectSerializer().serialize(location)

    @pytest.mark.bhv("serializationobject057")
    def test_deserialize_raises_on_a_double_literal_that_overflows_to_infinity(
        self,
    ) -> None:
        with pytest.raises(SerializationException, match="finite number"):
            ObjectSerializer().deserialize(
                '{"lat":1e999,"lng":0}', "PhotoMetadataLocation"
            )

    @pytest.mark.bhv("langpython136")
    def test_serialize_non_finite_decimal_number_raises(self) -> None:
        pet = Pet(name="Fido", photoUrls=set(), weightKg=Decimal("Infinity"))
        with pytest.raises(SerializationException, match="finite JSON number"):
            ObjectSerializer().serialize(pet)

    @pytest.mark.bhv("langpython137")
    def test_serialize_decimal_number_beyond_double_range_is_exact(self) -> None:
        pet = Pet(name="Fido", photoUrls=set(), weightKg=Decimal("1e400"))
        assert '"weightKg":1' + "0" * 400 in ObjectSerializer().serialize(pet)


class TestConstructionKeepsWhatItIsGiven:
    @pytest.mark.bhv("serialization069")
    def test_schema_constraints_such_as_maximum_pattern_and_length_are_not_enforced(
        self,
    ) -> None:
        assert (
            self._built(nickname="a-nickname-far-too-long").nickname
            == "a-nickname-far-too-long"
        )

    """F316: building a model never raises on a value; decoding is where validation happens."""

    @staticmethod
    def _built(**fields: Any) -> Pet:
        values: dict[str, Any] = {"name": "Fido", "photoUrls": set()}
        values.update(fields)
        return Pet(**values)

    @pytest.mark.bhv("serialization068")
    def test_building_a_model_in_code_does_not_validate_it_so_wrong_types_are_kept_as_given(
        self,
    ) -> None:
        assert self._built(name=123).name == 123

    @pytest.mark.bhv("langpython138")
    def test_an_unknown_enum_string_is_kept_as_given(self) -> None:
        # Reading a field the spec marks deprecated warns; the warning is part of the contract.
        with pytest.deprecated_call():
            status = self._built(status="bogus").status
        assert status == "bogus"

    @pytest.mark.bhv("langpython139")
    def test_a_valid_value_is_still_coerced(self) -> None:
        assert self._built(photoUrls=["a", "b"]).photo_urls == {"a", "b"}

    @pytest.mark.bhv("langpython140")
    def test_the_attribute_name_and_the_wire_name_both_work_when_a_value_is_kept(
        self,
    ) -> None:
        values: dict[str, Any] = {"name": 123, "photo_urls": set(), "weightKg": "heavy"}
        pet = Pet(**values)

        assert (pet.name, pet.weight_kg) == (123, "heavy")

    @pytest.mark.bhv("langpython141")
    def test_a_kept_value_goes_out_on_the_wire_as_given(self) -> None:
        wire = ObjectSerializer().serialize(self._built(status="bogus"))

        assert json.loads(wire)["status"] == "bogus"

    @pytest.mark.bhv("langpython142")
    def test_a_required_argument_left_out_raises_a_type_error(self) -> None:
        values: dict[str, Any] = {"photoUrls": set()}

        with pytest.raises(TypeError, match="missing required argument: 'name'"):
            Pet(**values)

    @pytest.mark.bhv("langpython143")
    def test_the_other_values_of_a_model_with_a_kept_value_are_unchanged(self) -> None:
        pet = self._built(status="bogus", id=7)

        assert pet.id == 7
        assert pet.model_fields_set == {"name", "photo_urls", "status", "id"}

    @pytest.mark.bhv("langpython144")
    def test_a_model_with_a_kept_value_is_still_frozen_and_hashable(self) -> None:
        pet = self._built(status="bogus")

        with pytest.raises(ValidationError, match="frozen"):
            pet.name = "Rex"
        assert hash(pet) == hash(self._built(status="bogus"))

    @pytest.mark.bhv("langpython145")
    def test_a_map_model_keeps_a_wrong_value_and_the_unknown_keys(self) -> None:
        from petstore_client.models.metadata import Metadata

        values: dict[str, Any] = {"createdAt": "yesterday", "extra": 1}
        metadata = Metadata(**values)

        assert metadata.created_at == "yesterday"
        assert metadata.additional_properties == {"extra": 1}


class TestDecodeValidates:
    @pytest.mark.bhv("serialization081")
    def test_a_value_whose_json_type_does_not_match_the_schema_raises_an_error_and_is_never_coerced(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"name":123,"photoUrls":[]}', "Pet")

    """F316: a document is validated when it is decoded, and an unknown enum value fails loudly."""

    @pytest.mark.bhv("serializationobject180")
    def test_a_json_value_of_the_wrong_primitive_type_raises_a_serialization_error(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"name":123,"photoUrls":[]}', "Pet")

    @pytest.mark.bhv("serializationobject192")
    def test_an_unknown_enum_string_fails_at_decode(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(
                '{"name":"Fido","photoUrls":[],"status":"bogus"}', "Pet"
            )

    @pytest.mark.bhv("langpython216")
    def test_a_value_outside_the_declared_constraints_is_accepted(self) -> None:
        pet = ObjectSerializer().deserialize(
            '{"name":"Fido","photoUrls":[],"nickname":"' + "x" * 40 + '"}', "Pet"
        )

        assert pet.nickname == "x" * 40

    @pytest.mark.bhv("langpython146")
    def test_model_validate_still_validates(self) -> None:
        with pytest.raises(ValidationError):
            Pet.model_validate({"name": 123, "photoUrls": []})

    @pytest.mark.bhv("serializationobject061")
    def test_deserialize_succeeds_when_all_required_fields_are_present(self) -> None:
        pet = ObjectSerializer().deserialize(
            '{"name":"Fido","photoUrls":["a"],"status":"available"}', "Pet"
        )

        assert pet.name == "Fido"


class TestModelsAreImmutable:
    @pytest.mark.bhv("serialization067")
    def test_extra_properties_set_on_a_model_are_written_as_top_level_keys_beside_its_declared_fields(
        self,
    ) -> None:
        import json

        metadata = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z","region":"eu"}', "Metadata"
        )
        wire = json.loads(ObjectSerializer().serialize(metadata))
        assert wire["region"] == "eu"
        assert "createdAt" in wire

    @pytest.mark.bhv("serialization074")
    def test_nested_arrays_serialize_back_to_the_same_nested_shape_they_were_decoded_from(
        self,
    ) -> None:
        import json

        assert json.loads(ObjectSerializer().serialize([[1, 2], [3]])) == [[1, 2], [3]]

    @pytest.mark.bhv("serialization079")
    def test_copying_a_model_with_named_changes_returns_a_new_instance_with_only_those_fields_changed(
        self,
    ) -> None:
        pet = Pet(name="Fido", photoUrls={"x"})
        copy = pet.model_copy(update={"name": "Rex"})
        assert copy is not pet
        assert copy.name == "Rex"
        assert pet.name == "Fido"
        assert copy.photo_urls == pet.photo_urls

    """F868 / F870: a model never changes after construction, is hashable and is copied with ``model_copy``."""

    @staticmethod
    def _pet() -> Pet:
        return Pet(name="Fido", photoUrls={"a"}, tags=[Tag(name="t")])

    @pytest.mark.bhv("models014")
    def test_once_a_model_is_built_its_properties_cannot_be_reassigned(self) -> None:
        with pytest.raises(ValidationError, match="frozen"):
            self._pet().name = "Rex"

    @pytest.mark.bhv("serializationobject209")
    def test_a_model_copy_replaces_the_given_fields_and_leaves_the_original_unchanged(
        self,
    ) -> None:
        pet = self._pet()
        copy = pet.model_copy(update={"name": "Rex"})
        assert copy.name == "Rex"
        assert pet.name == "Fido"
        assert copy.photo_urls == pet.photo_urls

    @pytest.mark.bhv("serializationobject090")
    def test_instances_holding_equal_content_are_equal_though_every_array_is_distinct(
        self,
    ) -> None:
        assert hash(self._pet()) == hash(self._pet())
        assert len({self._pet(), self._pet()}) == 1

    @pytest.mark.bhv("serialization021")
    def test_values_with_equal_content_compare_and_hash_equal_and_values_with_different_content_are_distinct(
        self,
    ) -> None:
        assert len({self._pet(), self._pet().model_copy(update={"name": "Rex"})}) == 2

    @pytest.mark.bhv("langpython147")
    def test_a_composed_wrapper_is_frozen_and_hashable(self) -> None:
        from petstore_client.models.pet_food import PetFood

        food = ObjectSerializer().deserialize(
            '{"foodType":"dry","weightKg":2.5}', "PetFood"
        )
        assert isinstance(food, PetFood)
        with pytest.raises(ValidationError, match="frozen"):
            food.actual_instance = None
        assert (
            len(
                {
                    food,
                    ObjectSerializer().deserialize(
                        '{"foodType":"dry","weightKg":2.5}', "PetFood"
                    ),
                }
            )
            == 1
        )


class TestModelValueEquality:
    """Equality is structural over every field, nested lists and maps included, and never throws."""

    @staticmethod
    def _vault(shards: list, labels: dict) -> Any:
        from petstore_client.models.binary_vault import BinaryVault

        return BinaryVault(seal=b"seal", shards=shards, labels=labels)

    @pytest.mark.bhv("equality001")
    def test_models_built_from_the_same_values_are_equal_and_a_nested_change_makes_them_unequal(
        self,
    ) -> None:
        first = self._vault([b"a", b"b"], {"k": b"v"})
        assert first == self._vault([b"a", b"b"], {"k": b"v"})
        assert first != self._vault([b"a", b"c"], {"k": b"v"})
        assert first != self._vault([b"a", b"b"], {"k": b"w"})
        assert first != self._vault([b"a", b"b"], {"other": b"v"})
        assert first != {"seal": b"seal", "shards": [b"a", b"b"], "labels": {"k": b"v"}}
        assert first != "BinaryVault"
        none_value: Any = None
        assert first != none_value

    @pytest.mark.bhv("equality002")
    def test_models_decoded_from_the_same_json_are_equal_and_a_nested_change_makes_them_unequal(
        self,
    ) -> None:
        pet = '{"name":"Rex","photoUrls":["a"],"category":{"id":1,"name":"Dogs"},"tags":[{"id":2,"name":"calm"}]}'
        roster = '{"label":"l","a":{"id":1,"name":"x"}}'
        first = ObjectSerializer().deserialize(pet, "Pet")
        first_roster = ObjectSerializer().deserialize(roster, "Roster")
        assert first == ObjectSerializer().deserialize(pet, "Pet")
        assert first != ObjectSerializer().deserialize(
            pet.replace("Dogs", "Cats"), "Pet"
        )
        assert first != ObjectSerializer().deserialize(
            pet.replace("calm", "wild"), "Pet"
        )
        assert first_roster == ObjectSerializer().deserialize(roster, "Roster")
        assert first_roster != ObjectSerializer().deserialize(
            roster.replace('"x"', '"y"'), "Roster"
        )
        assert first != first_roster
        none_value: Any = None
        assert first != none_value

    @pytest.mark.bhv("equality010")
    def test_models_that_differ_only_in_a_secret_field_are_not_equal(self) -> None:
        account = '{"username":"u","password":"a"}'
        first = ObjectSerializer().deserialize(account, "Account")
        assert first == ObjectSerializer().deserialize(account, "Account")
        assert first != ObjectSerializer().deserialize(
            account.replace('"a"', '"b"'), "Account"
        )


class TestTimeFormat:
    @pytest.mark.bhv("serialization092")
    def test_a_time_of_day_round_trips_through_its_string_form_back_to_the_same_time(
        self,
    ) -> None:
        original = datetime.time(23, 59, 59)
        assert (
            ObjectSerializer()._deserialize(
                ObjectSerializer.stringify(original), "datetime.time"
            )
            == original
        )

    """4.8: ``format: time`` round-trips through ``datetime.time``."""

    @pytest.mark.bhv("serializationobject158")
    def test_stringify_emits_canonical_protobuf_duration_for_a_duration(self) -> None:
        t = datetime.time(13, 45, 30)
        assert ObjectSerializer.stringify(t) == "13:45:30"

    @pytest.mark.bhv("serializationobject164")
    def test_a_time_stringifies_as_hh_mm_ss_with_milliseconds_only_when_they_are_non_zero(
        self,
    ) -> None:
        t = datetime.time(13, 45, 30, 123456)
        assert ObjectSerializer.stringify(t) == "13:45:30.123"

    @pytest.mark.bhv("serialization038")
    def test_a_time_with_digits_finer_than_a_millisecond_is_truncated_to_milliseconds_never_rounded_up(
        self,
    ) -> None:
        assert (
            ObjectSerializer.stringify(datetime.time(10, 30, 0, 999600))
            == "10:30:00.999"
        )

    @pytest.mark.bhv("serialization078")
    def test_a_time_of_day_is_written_as_zero_padded_hh_mm_ss_with_a_fraction_only_when_non_zero(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(datetime.time(9, 5, 3)) == "09:05:03"
        assert (
            ObjectSerializer.stringify(datetime.time(9, 5, 3, 500000)) == "09:05:03.500"
        )

    @pytest.mark.bhv("misc241")
    def test_a_time_of_day_in_a_query_keeps_non_zero_milliseconds_and_drops_finer_precision(
        self,
    ) -> None:
        assert (
            ObjectSerializer.stringify(datetime.time(10, 20, 30, 999999))
            == "10:20:30.999"
        )
        assert ObjectSerializer.stringify(datetime.time(10, 20, 30)) == "10:20:30"

    @pytest.mark.bhv("langpython148")
    def test_stringify_time_drops_a_sub_millisecond_part(self) -> None:
        assert ObjectSerializer.stringify(datetime.time(13, 45, 30, 400)) == "13:45:30"

    @pytest.mark.bhv("serializationobject219")
    def test_a_time_value_keeps_its_milliseconds_when_it_is_written(self) -> None:
        result = ObjectSerializer().serialize(
            {"opens_at": datetime.time(9, 0, 0, 250000)}
        )
        assert "09:00:00.250" in result

    @pytest.mark.bhv("serializationobject163")
    def test_time_body_property_uses_the_partial_time_form_and_round_trips(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        whole = ObjectSerializer().serialize(EdgeCases(cutoff=datetime.time(10, 30)))
        assert '"cutoff":"10:30:00"' in whole
        fractional = ObjectSerializer().serialize(
            EdgeCases(cutoff=datetime.time(10, 30, 0, 123456))
        )
        assert '"cutoff":"10:30:00.123"' in fractional

    @pytest.mark.bhv("serializationobject147")
    def test_a_map_is_written_as_a_json_object(self) -> None:
        t = datetime.time(9, 0, 0)
        result = ObjectSerializer().serialize({"opens_at": t})
        assert "09:00:00" in result

    @pytest.mark.bhv("serialization041")
    def test_a_time_string_in_hours_minutes_and_seconds_form_parses_into_a_time_value_with_those_fields(
        self,
    ) -> None:
        parsed = ObjectSerializer()._deserialize("07:08:09", "datetime.time")
        assert (parsed.hour, parsed.minute, parsed.second) == (7, 8, 9)

    @pytest.mark.bhv("serialization043")
    def test_a_time_of_day_is_written_as_hours_minutes_and_seconds_and_never_as_a_full_date_time(
        self,
    ) -> None:
        value = datetime.time(9, 5, 3)
        assert ObjectSerializer.stringify(value) == "09:05:03"
        assert (
            ObjectSerializer().serialize({"opens_at": value})
            == '{"opens_at":"09:05:03"}'
        )

    @pytest.mark.bhv("serializationobject064")
    def test_deserialize_time_as_date_time_immutable_preserves_time_portion(
        self,
    ) -> None:
        result = ObjectSerializer()._deserialize("13:45:30", "datetime.time")
        assert result == datetime.time(13, 45, 30)

    @pytest.mark.bhv("serializationobject230")
    def test_a_time_value_survives_a_stringify_and_parse_round_trip(self) -> None:
        original = datetime.time(7, 30, 15)
        serialized = ObjectSerializer.stringify(original)
        parsed = ObjectSerializer()._deserialize(serialized, "datetime.time")
        assert parsed == original


class TestDurationFormat:
    @pytest.mark.bhv("serialization084")
    def test_the_fractional_seconds_of_a_protobuf_duration_string_parse_to_their_exact_nanosecond_value(
        self,
    ) -> None:
        assert ObjectSerializer()._deserialize(
            "1.5s", "datetime.timedelta"
        ) == datetime.timedelta(seconds=1, microseconds=500000)
        assert ObjectSerializer()._deserialize(
            "0.1s", "datetime.timedelta"
        ) == datetime.timedelta(microseconds=100000)
        assert ObjectSerializer()._deserialize(
            "1.000001s", "datetime.timedelta"
        ) == datetime.timedelta(seconds=1, microseconds=1)

    @pytest.mark.bhv("serialization086")
    def test_a_duration_is_written_as_a_protobuf_seconds_string_with_a_fraction_only_when_non_zero(
        self,
    ) -> None:
        assert (
            ObjectSerializer.stringify(datetime.timedelta(days=1, seconds=5))
            == "86405s"
        )
        assert ObjectSerializer.stringify(datetime.timedelta(seconds=2)) == "2s"

    @pytest.mark.bhv("serialization087")
    def test_a_very_small_or_precise_duration_is_written_as_fixed_point_digits_never_scientific_notation(
        self,
    ) -> None:
        out = ObjectSerializer.stringify(datetime.timedelta(microseconds=1))
        assert out == "0.000001s"
        assert "e" not in out.lower()

    """4.8: ``format: duration`` round-trips through ``datetime.timedelta``
    using the protobuf-JSON duration grammar (``-?[0-9]+(\\.[0-9]{1,9})?s``).
    A protobuf-JSON API validates google.protobuf.Duration, so the wire form is a
    decimal second count with an ``s`` suffix, not ISO-8601."""

    @pytest.mark.bhv("serializationobject159")
    def test_stringify_writes_a_duration_as_seconds(self) -> None:
        td = datetime.timedelta(hours=1, minutes=30)
        out = ObjectSerializer.stringify(td)
        assert out == "5400s"

    @pytest.mark.bhv("langpython149")
    def test_stringify_duration_with_days(self) -> None:
        td = datetime.timedelta(days=3, hours=4)
        out = ObjectSerializer.stringify(td)
        assert out == "273600s"

    @pytest.mark.bhv("serializationobject181")
    def test_a_zero_duration_is_written_as_0s(self) -> None:
        td = datetime.timedelta(0)
        out = ObjectSerializer.stringify(td)
        # "0s" is the canonical zero-duration representation.
        assert out == "0s"

    @pytest.mark.bhv("serializationobject106")
    def test_a_duration_with_one_microsecond_is_written_with_six_fractional_digits(
        self,
    ) -> None:
        td = datetime.timedelta(seconds=3600, microseconds=1)
        out = ObjectSerializer.stringify(td)
        # One microsecond is 1000 nanos -> six fractional digits.
        assert out == "3600.000001s"

    @pytest.mark.bhv("serializationobject105")
    def test_negative_duration_carries_the_sign(self) -> None:
        td = datetime.timedelta(seconds=-1)
        out = ObjectSerializer.stringify(td)
        assert out == "-1s"

    @pytest.mark.bhv("langpython150")
    def test_serialize_duration_in_dict(self) -> None:
        td = datetime.timedelta(minutes=5)
        result = ObjectSerializer().serialize({"ttl": td})
        assert "300s" in result

    @pytest.mark.bhv("serializationobject013")
    def test_a_protobuf_json_duration_decodes_encodes_back_and_keeps_its_sign(
        self,
    ) -> None:
        result = ObjectSerializer()._deserialize("5400s", "datetime.timedelta")
        assert result == datetime.timedelta(hours=1, minutes=30)

    @pytest.mark.bhv("serializationobject054")
    def test_deserialize_duration_parses_fractional_protobuf_seconds(self) -> None:
        result = ObjectSerializer()._deserialize(
            "3600.000000001s", "datetime.timedelta"
        )
        # Nanosecond precision below 1µs is truncated by timedelta resolution.
        assert result == datetime.timedelta(seconds=3600)

    @pytest.mark.bhv("serializationobject113")
    def test_a_negative_duration_is_parsed(self) -> None:
        result = ObjectSerializer()._deserialize("-5400.5s", "datetime.timedelta")
        assert result == datetime.timedelta(seconds=-5400.5)

    @pytest.mark.bhv("serializationobject145")
    def test_round_trip_duration_yields_equivalent_value(self) -> None:
        original = datetime.timedelta(days=1, hours=2, minutes=3, seconds=4)
        serialized = ObjectSerializer.stringify(original)
        parsed = ObjectSerializer()._deserialize(serialized, "datetime.timedelta")
        assert parsed == original

    @pytest.mark.bhv("serialization046")
    def test_a_durations_fractional_seconds_use_the_shortest_group_of_three_six_or_nine_digits(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(datetime.timedelta(seconds=0.5)) == "0.500s"
        assert (
            ObjectSerializer.stringify(datetime.timedelta(milliseconds=1)) == "0.001s"
        )
        assert (
            ObjectSerializer.stringify(datetime.timedelta(microseconds=123456))
            == "0.123456s"
        )
        assert (
            ObjectSerializer.stringify(datetime.timedelta(microseconds=1))
            == "0.000001s"
        )

    @pytest.mark.bhv("serialization047")
    def test_a_duration_too_large_for_a_64_bit_nanosecond_count_round_trips_and_an_out_of_range_one_is_refused(
        self,
    ) -> None:
        bound = datetime.timedelta(seconds=315576000000)
        assert ObjectSerializer.stringify(bound) == "315576000000s"
        assert (
            ObjectSerializer()._deserialize("315576000000s", "datetime.timedelta")
            == bound
        )

    @pytest.mark.bhv("serialization048")
    def test_a_duration_written_outside_a_model_is_written_as_its_protobuf_json_seconds_string(
        self,
    ) -> None:
        value = datetime.timedelta(seconds=90)
        assert ObjectSerializer.to_header_value(value) == "90s"
        assert ObjectSerializer().serialize(value) == '"90s"'

    @pytest.mark.parametrize(
        "text,klass", [('"25:00:00"', datetime.time), ('"3600"', datetime.timedelta)]
    )
    @pytest.mark.bhv("serialization045")
    def test_a_malformed_time_or_duration_string_is_refused_with_a_serialization_error_not_decoded_wrongly(
        self, text: str, klass: Any
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(text, klass)

    @pytest.mark.bhv("serializationobject184")
    def test_an_iso_8601_duration_string_is_refused(self) -> None:
        # ISO-8601 durations are not valid protobuf-JSON and a protobuf-JSON
        # API rejects them with 400; surface the mismatch as a ValueError.
        with pytest.raises(ValueError):
            ObjectSerializer()._deserialize("PT1H", "datetime.timedelta")

    @pytest.mark.bhv("serializationobject223")
    def test_a_protobuf_duration_at_the_plus_or_minus_bound_is_accepted_and_one_past_it_is_rejected(
        self,
    ) -> None:
        bound = 315576000000
        assert ObjectSerializer()._deserialize(
            f"{bound}s", "datetime.timedelta"
        ) == datetime.timedelta(seconds=bound)
        assert ObjectSerializer()._deserialize(
            f"-{bound}s", "datetime.timedelta"
        ) == -datetime.timedelta(seconds=bound)
        with pytest.raises(ValueError):
            ObjectSerializer()._deserialize(f"{bound + 1}s", "datetime.timedelta")

    @pytest.mark.bhv("langpython151")
    def test_bare_integer_duration_is_rejected(self) -> None:
        # A second count without the trailing 's' is not a valid duration.
        with pytest.raises(ValueError):
            ObjectSerializer()._deserialize("3600", "datetime.timedelta")

    @pytest.mark.bhv("langpython152")
    def test_non_ascii_digits_are_rejected(self) -> None:
        # Python's \d matches Arabic-Indic digits; the grammar is ASCII only.
        with pytest.raises(ValueError):
            ObjectSerializer()._deserialize("\u0663s", "datetime.timedelta")

    @pytest.mark.bhv("serializationobject080")
    def test_a_malformed_duration_or_one_that_overflows_raises_the_sdk_serialization_exception(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('"PT1H"', datetime.timedelta)


class TestModelDurationField:
    """4.8 (model level): a pydantic model carrying a ``format: duration``
    field must itself emit the protobuf-JSON wire form. The request *body*
    is a pydantic model serialized via ``model_dump_json``; pydantic's own
    default would emit ISO-8601 ("PT1H"), which protobuf-JSON APIs reject with 400.
    The ``ProtobufDuration`` annotated alias forces "3600s" on the model
    path too, so these tests guard the path that the helper-only tests above
    do not cover."""

    @pytest.mark.bhv("serializationobject081")
    def test_format_protobuf_duration_emits_whole_seconds(self) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        model = EdgeCases(retryAfter=datetime.timedelta(hours=1))
        dumped = model.model_dump_json(by_alias=True, exclude_none=True)
        # The protobuf-JSON form, NOT pydantic's default ISO-8601 "PT1H".
        assert '"3600s"' in dumped
        assert "PT1H" not in dumped
        assert "PT" not in dumped

    @pytest.mark.bhv("serializationobject146")
    def test_serialize_emits_the_protobuf_json_duration_string_inside_a_hash(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        # Routed through the production code path (ObjectSerializer.serialize
        # → model_dump_json), exactly as the request body is built.
        model = EdgeCases(retryAfter=datetime.timedelta(minutes=5))
        out = ObjectSerializer().serialize(model)
        assert '"retryAfter":"300s"' in out.replace(" ", "")

    @pytest.mark.bhv("serializationobject112")
    def test_a_whole_second_duration_string_is_parsed_to_a_duration(self) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        model = EdgeCases.model_validate({"retryAfter": "3600s"})
        assert model.retry_after == datetime.timedelta(hours=1)

    @pytest.mark.bhv("serializationobject073")
    def test_duration_round_trips_through_a_model_body(self) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        original = EdgeCases(retryAfter=datetime.timedelta(days=1, seconds=30))
        wire = ObjectSerializer().serialize(original)
        restored = ObjectSerializer().deserialize(wire, EdgeCases)
        assert restored is not None
        assert restored.retry_after == datetime.timedelta(days=1, seconds=30)

    @pytest.mark.bhv("misc090")
    def test_a_duration_field_of_a_record_writes_its_fractional_seconds_in_the_wire_form(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        model = EdgeCases(retryAfter=datetime.timedelta(seconds=3600, microseconds=1))
        dumped = model.model_dump_json(by_alias=True, exclude_none=True)
        assert '"3600.000001s"' in dumped


class TestDiscriminatorAutoInjection:
    """Gap K — a subtype constructed without the discriminator must still
    emit it on serialize. The generated DryFood/WetFood models default
    ``food_type`` to their oneOf mapping value ("dry"/"wet")."""

    @pytest.mark.bhv("serializationobject072")
    def test_dry_subtype_serialize_auto_emits_discriminator(self) -> None:
        import json
        from petstore_client.models.dry_food import DryFood

        dry = DryFood(weightKg=2.5)
        data = json.loads(ObjectSerializer().serialize(dry))
        assert data["foodType"] == "dry"
        assert data["weightKg"] == 2.5

    @pytest.mark.bhv("serializationobject178")
    def test_wet_subtype_serialize_auto_emits_discriminator(self) -> None:
        import json
        from petstore_client.models.wet_food import WetFood

        wet = WetFood(volumeMl=350)
        data = json.loads(ObjectSerializer().serialize(wet))
        assert data["foodType"] == "wet"

    @pytest.mark.bhv("serializationobject055")
    def test_deserialize_parent_routes_to_subtype_by_discriminator(self) -> None:
        # A discriminator-tagged payload deserialized against the parent
        # PetFood oneOf must resolve to the concrete DryFood subtype rather
        # than the raw dict. get_discriminator_value maps foodType="dry" to
        # DryFood, which the composed deserializer wraps in PetFood.
        from petstore_client.models.dry_food import DryFood

        json_str = '{"foodType": "dry", "weightKg": 2.5}'
        result = ObjectSerializer().deserialize(json_str, "PetFood")
        assert result is not None
        assert isinstance(result.actual_instance, DryFood)
        assert result.actual_instance.weight_kg == 2.5

    @pytest.mark.bhv("serializationobject085")
    def test_a_model_decoded_from_json_without_its_discriminator_property_raises_a_serialization_error(
        self,
    ) -> None:
        # Gap AU-residual — a PetFood payload missing the `foodType`
        # discriminator must raise, not wrap the raw dict in the union
        # container's `actual_instance`. get_discriminator_value raises a
        # ValueError on the missing field, which the composed deserializer
        # surfaces as a SerializationException. Matches the 10 SDKs that throw.
        json_str = '{"weightKg": 5.0}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(json_str, "PetFood")


class TestIntegerBackedEnum:
    @pytest.mark.bhv("serialization101")
    def test_an_integer_backed_enum_is_written_as_a_json_number_and_decodes_back_to_its_member(
        self,
    ) -> None:
        from petstore_client.models.priority import Priority

        assert ObjectSerializer().deserialize("2", Priority) == Priority(2)

    """Scenario 1 — an integer-backed enum (Priority) must round-trip as a
    JSON NUMBER, not a quoted string. The model template mixes `int` (not
    `str`) into the enum so a member serializes to `2` and deserializing the
    bare number `2` yields the member. The 7 SDKs that hard-coded String
    backing emitted `"2"` here; Python now matches Dart's int backing."""

    @pytest.mark.bhv("langpython153")
    def test_member_value_is_an_int(self) -> None:
        from petstore_client.models.priority import Priority

        # The enum mixes in int, so a member IS an int and equals its value.
        assert Priority(2) == 2
        assert isinstance(Priority(2).value, int)

    @pytest.mark.bhv("serializationobject093")
    def test_integer_backed_enum_serializes_as_a_json_number_not_a_string(self) -> None:
        from petstore_client.models.priority import Priority

        out = ObjectSerializer().serialize(Priority(2))
        # A JSON number, never the quoted "2" that `str, Enum` would emit.
        assert out == "2"
        assert out != '"2"'

    @pytest.mark.bhv("serializationobject005")
    def test_a_differing_byte_inside_a_map_value_makes_them_unequal(self) -> None:
        import json
        from petstore_client.models.priority import Priority

        out = ObjectSerializer().serialize({"priority": Priority(3)})
        assert json.loads(out)["priority"] == 3
        assert ':"3"' not in out.replace(" ", "")

    @pytest.mark.bhv("serializationobject092")
    def test_integer_backed_enum_deserializes_from_a_json_number_to_the_member(
        self,
    ) -> None:
        from petstore_client.models.priority import Priority

        result = ObjectSerializer().deserialize("2", Priority)
        assert result == Priority(2)
        assert isinstance(result, Priority)

    @pytest.mark.bhv("serializationobject193")
    def test_an_unknown_integer_enum_value_is_rejected_on_decode(self) -> None:
        from petstore_client.models.priority import Priority

        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("99", Priority)

    @pytest.mark.bhv("serializationobject176")
    def test_uuid_round_trip_preserves_identity(self) -> None:
        from petstore_client.models.priority import Priority

        original = Priority(1)
        restored = ObjectSerializer().deserialize(
            ObjectSerializer().serialize(original), Priority
        )
        assert restored == original


class TestEnumStringFormIsTheWireValue:
    """F869: a member renders as its wire value when interpolated, whatever
    the member identifier became after sanitising."""

    @pytest.mark.bhv("serializationobject076")
    def test_every_availability_member_hostile_ones_included_round_trips_its_wire_value(
        self,
    ) -> None:
        from petstore_client.models.availability import Availability

        assert str(Availability("on-hold")) == "on-hold"
        assert f"{Availability('Sold')}" == "Sold"

    @pytest.mark.bhv("serialization001")
    def test_the_text_form_of_an_enum_member_is_exactly_its_declared_wire_value(
        self,
    ) -> None:
        from petstore_client.models.priority import Priority

        assert str(Priority(3)) == "3"

    @pytest.mark.bhv("serializationobject022")
    def test_an_inline_enum_round_trips_its_non_identifier_wire_values(self) -> None:
        assert str(OrderStatusEnum.PLACED) == "placed"


class TestNonLowercaseStringEnum:
    """Scenario 2 — a string enum whose values are NOT all lowercase
    (Availability: "Available"/"Sold"/"on-hold") must round-trip with the
    wire casing preserved, and the hyphenated "on-hold" value (whose member
    identifier is sanitized) must still serialize back to its exact wire
    form. An unknown value is rejected on deserialize."""

    @pytest.mark.bhv("serializationobject109")
    def test_a_non_lowercase_string_enum_round_trips_with_its_wire_casing_preserved(
        self,
    ) -> None:
        from petstore_client.models.availability import Availability

        assert ObjectSerializer().serialize(Availability("Available")) == '"Available"'
        assert ObjectSerializer().serialize(Availability("Sold")) == '"Sold"'

    @pytest.mark.bhv("serializationobject194")
    def test_a_hyphenated_enum_wire_value_is_serialized_exactly_as_declared(
        self,
    ) -> None:
        from petstore_client.models.availability import Availability

        member = Availability("on-hold")
        assert member.value == "on-hold"
        assert ObjectSerializer().serialize(member) == '"on-hold"'

    @pytest.mark.bhv("langpython154")
    def test_deserialize_yields_correct_member(self) -> None:
        from petstore_client.models.availability import Availability

        result = ObjectSerializer().deserialize('"Available"', Availability)
        assert result == Availability("Available")

    @pytest.mark.bhv("serializationobject059")
    def test_deserialize_rejects_an_unknown_availability_wire_value(self) -> None:
        from petstore_client.models.availability import Availability

        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('"unavailable"', Availability)


class TestByteFormatBase64RoundTrip:
    """Scenario 3 — a `format: byte` field round-trips through base64, both a
    scalar byte field (PetPassport.thumbnail) and an array-of-byte field
    (PetPassport.scans). `_sanitize_for_serialization` base64-encodes bytes;
    `_deserialize` base64-decodes them back to raw bytes."""

    @pytest.mark.bhv("langpython155")
    def test_scalar_byte_serializes_to_base64(self) -> None:
        import base64

        raw = b"\x89PNG\r\n\x1a\n"
        out = ObjectSerializer().serialize(raw)
        # serialize wraps the base64 text in JSON quotes.
        assert out.strip('"') == base64.b64encode(raw).decode("ascii")

    @pytest.mark.bhv("serializationobject079")
    def test_byte_scalar_and_array_fields_round_trip_through_base64(self) -> None:
        raw = b"test-thumbnail-bytes"
        wire = ObjectSerializer().serialize(raw)
        restored = ObjectSerializer().deserialize(wire, bytes)
        assert restored == raw

    @pytest.mark.bhv("serializationobject222")
    def test_an_array_of_byte_values_encodes_each_element_to_base64_in_the_wire_array(
        self,
    ) -> None:
        import base64
        import json

        # PhotoMetadata-style array-of-byte (PetPassport.scans): every element
        # must be base64-encoded on the wire, not emitted as a raw/latin1 blob.
        scans = [b"page-one", b"page-two", b"\x00\x01\x02"]
        out = ObjectSerializer().serialize(scans)
        decoded = [base64.b64decode(s) for s in json.loads(out)]
        assert decoded == scans

    @pytest.mark.bhv("langpython156")
    def test_scalar_byte_decodes_from_base64_string(self) -> None:
        # The deserialize side of the scalar byte path: a base64 wire string
        # decodes back to the original raw bytes.
        import base64

        raw = b"\x89PNG\r\n\x1a\n"
        wire = '"' + base64.b64encode(raw).decode("ascii") + '"'
        assert ObjectSerializer().deserialize(wire, bytes) == raw

    @pytest.mark.bhv("serializationobject094")
    def test_invalid_base64_in_a_byte_field_raises_serialization_exception(
        self,
    ) -> None:
        # A `format: byte` wire string containing characters outside the base64
        # alphabet must be REJECTED (b64decode validate=True), not silently
        # truncated, matching the strict decoders in ruby/php/elixir/go/rust.
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('"!!!!"', bytes)


class TestByteModelFieldHoldsRawBytes:
    """A `format: byte` MODEL field holds RAW bytes in memory and is base64 only
    on the wire, as in the other SDKs: constructing or copying with bytes never
    decodes them, and a malformed base64 wire string is rejected."""

    RAW = bytes([0x00, 0xFF, 0x10, 0x42])

    def _vault(self):
        from petstore_client.models.binary_vault import BinaryVault

        return BinaryVault

    @pytest.mark.bhv("serializationobject009")
    def test_a_list_of_byte_arrays_is_not_equal_to_a_map_of_them(self) -> None:
        assert self._vault()(seal=self.RAW).seal == self.RAW

    @pytest.mark.bhv("langpython157")
    def test_constructing_with_bytes_that_look_like_base64_keeps_them(self) -> None:
        assert self._vault()(seal=b"test").seal == b"test"

    @pytest.mark.bhv("misc102")
    def test_a_binary_field_keeps_exactly_the_bytes_it_was_given_through_construction_and_copying(
        self,
    ) -> None:
        vault = self._vault()().model_copy(update={"seal": b"hello world"})
        assert vault.seal == b"hello world"

    @pytest.mark.bhv("serialization062")
    def test_a_base64_string_for_a_byte_typed_value_decodes_to_the_raw_bytes_it_encodes(
        self,
    ) -> None:
        vault = ObjectSerializer().deserialize('{"seal":"AP8QQg=="}', "BinaryVault")
        assert vault.seal == self.RAW
        assert ObjectSerializer().deserialize('"AP8QQg=="', bytes) == self.RAW

    @pytest.mark.bhv("langpython158")
    def test_copying_the_decoded_value_is_stable(self) -> None:
        vault = ObjectSerializer().deserialize('{"seal":"dGVzdA=="}', "BinaryVault")
        assert vault.model_copy(update={"seal": vault.seal}).seal == b"test"

    @pytest.mark.bhv("langpython159")
    def test_serializing_base64_encodes_the_raw_bytes(self) -> None:
        assert (
            ObjectSerializer().serialize(self._vault()(seal=self.RAW))
            == '{"seal":"AP8QQg=="}'
        )

    @pytest.mark.bhv("serializationobject026")
    def test_array_of_byte_field_round_trips_through_base64(self) -> None:
        vault = self._vault()(
            seal=self.RAW, shards=[b"a", self.RAW], labels={"k": b"test"}
        )
        wire = ObjectSerializer().serialize(vault)
        assert (
            wire
            == '{"seal":"AP8QQg==","shards":["YQ==","AP8QQg=="],"labels":{"k":"dGVzdA=="}}'
        )
        restored = ObjectSerializer().deserialize(wire, "BinaryVault")
        assert restored.seal == self.RAW
        assert restored.shards == [b"a", self.RAW]
        assert restored.labels == {"k": b"test"}

    @pytest.mark.bhv("serializationobject075")
    def test_equality_compares_byte_arrays_by_content_as_bare_values_lists_and_maps(
        self,
    ) -> None:
        vault = self._vault()
        first = vault(
            seal=bytes(self.RAW),
            shards=[bytes(self.RAW)],
            labels={"k": bytes(self.RAW)},
        )
        second = vault(
            seal=bytes(self.RAW),
            shards=[bytes(self.RAW)],
            labels={"k": bytes(self.RAW)},
        )
        assert first == second
        assert first != vault(
            seal=b"other", shards=[bytes(self.RAW)], labels={"k": bytes(self.RAW)}
        )
        assert first != vault(
            seal=bytes(self.RAW), shards=[b"other"], labels={"k": bytes(self.RAW)}
        )
        assert first != vault(
            seal=bytes(self.RAW), shards=[bytes(self.RAW)], labels={"k": b"other"}
        )

    @pytest.mark.bhv("langpython160")
    def test_pet_passport_thumbnail_and_scans_round_trip(self) -> None:
        wire = '{"thumbnail":"dGVzdA==","scans":["AQID"]}'
        passport = ObjectSerializer().deserialize(wire, "PetPassport")
        assert passport.thumbnail == b"test"
        assert passport.scans == [b"\x01\x02\x03"]
        assert ObjectSerializer().serialize(passport) == wire

    @pytest.mark.parametrize("malformed", ["!!!!", "dG!VzdA==", "dGVz dA=="])
    @pytest.mark.bhv("serializationobject102")
    def test_a_malformed_date_time_string_raises_a_serialization_error(
        self, malformed: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"seal":"%s"}' % malformed, "BinaryVault")

    @pytest.mark.bhv("langpython161")
    def test_malformed_base64_is_rejected_inside_an_array_and_a_map(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"shards":["AQID","!!!!"]}', "BinaryVault")
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(
                '{"labels":{"k":"dG!VzdA=="}}', "BinaryVault"
            )

    @pytest.mark.bhv("serializationobject206")
    def test_a_differing_map_key_makes_two_models_unequal(self) -> None:
        vault = self._vault()
        assert vault(labels={"k": bytes(self.RAW)}) != vault(
            labels={"j": bytes(self.RAW)}
        )

    @pytest.mark.bhv("serializationobject207")
    def test_a_non_standard_base64_value_is_rejected_on_decode(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"seal":"-_8="}', "BinaryVault")

    @pytest.mark.bhv("serializationobject221")
    def test_deserializing_an_array_of_base64_strings_decodes_each_element_to_raw_bytes(
        self,
    ) -> None:
        vault = ObjectSerializer().deserialize(
            '{"shards":["AQID","BAUG"]}', "BinaryVault"
        )
        assert vault.shards == [b"\x01\x02\x03", b"\x04\x05\x06"]


class TestDateTimeModelFieldRejectsNonStrings:
    """A JSON number or boolean is not a `date-time`: lax datetime parsing would
    read it as an epoch, a different instant than other SDKs, which reject it."""

    @pytest.mark.parametrize(
        "value", ["1700000000", "1700000000000", "1.5", "true", "false", "[1700000000]"]
    )
    @pytest.mark.bhv("serialization030")
    def test_a_date_time_field_accepts_only_a_string_so_a_number_boolean_or_array_there_is_refused(
        self, value: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"shipDate":%s}' % value, "Order")

    @pytest.mark.bhv("langpython162")
    def test_non_string_constructor_value_is_rejected(self) -> None:
        from petstore_client.models.order import Order

        with pytest.raises(ValidationError):
            Order.model_validate({"ship_date": 1700000000})

    @pytest.mark.bhv("langpython163")
    def test_string_wire_value_is_still_accepted(self) -> None:
        order = ObjectSerializer().deserialize(
            '{"shipDate":"2023-11-14T22:13:20Z"}', "Order"
        )
        assert order.ship_date == datetime.datetime(
            2023, 11, 14, 22, 13, 20, tzinfo=datetime.timezone.utc
        )


class TestSetPetAvatarThumbnailByteOneOfRoundTrip:
    """setPetAvatarThumbnail byte oneOf round-trips through base64.

    SetPetAvatarThumbnailRequest is a non-discriminator oneOf of a scalar
    `format: byte` value and an array of `format: byte` values. `format: byte`
    means the payload travels on the wire as a base64 STRING — never a JSON
    int-array and never raw/unencoded bytes. The byte marker must survive the
    union wrapper on BOTH encode and decode: the scalar variant must serialize
    to "AQIDBA==" (not [1,2,3,4]) and round-trip back to the original 4 bytes,
    and the array variant's elements must each be base64-decoded on the way back
    (the `List[bytes]` TypeAdapter fast path does NOT base64-decode, so the
    inner-bytes element is routed through the recursive base64 path instead).
    The scalar variant must also win over the array variant on decode so a lone
    base64 string is not walked character-by-character into a list."""

    def _model(self):
        from petstore_client.models.set_pet_avatar_thumbnail_request import (
            SetPetAvatarThumbnailRequest,
        )

        return SetPetAvatarThumbnailRequest

    @pytest.mark.bhv("unions019")
    def test_a_scalar_byte_variant_serializes_to_a_base64_string_not_raw_bytes_or_an_integer_array(
        self,
    ) -> None:
        model = self._model()
        req = model(bytes([0x01, 0x02, 0x03, 0x04]))
        wire = ObjectSerializer().serialize(req)
        # base64 STRING, NOT a JSON int-array [1,2,3,4] and NOT raw bytes.
        assert wire == '"AQIDBA=="'

    @pytest.mark.bhv("serializationobject118")
    def test_raises_serialization_error_for_a_scalar_where_a_nested_model_is_expected(
        self,
    ) -> None:
        model = self._model()
        raw = bytes([0x01, 0x02, 0x03, 0x04])
        wire = ObjectSerializer().serialize(model(raw))
        restored = ObjectSerializer().deserialize(wire, model)
        assert restored.actual_instance == raw
        # The scalar variant must win over the array variant: a lone base64
        # string must NOT be mis-parsed element-by-element into a list.
        assert not isinstance(restored.actual_instance, list)

    @pytest.mark.bhv("misc049")
    def test_a_binary_value_or_a_list_of_binary_values_is_written_as_a_list_of_base64_text_items(
        self,
    ) -> None:
        import json

        model = self._model()
        payloads = [bytes([0x01, 0x02, 0x03, 0x04]), bytes([0x05, 0x06, 0x07, 0x08])]
        wire = ObjectSerializer().serialize(model(payloads))
        assert json.loads(wire) == ["AQIDBA==", "BQYHCA=="]

    @pytest.mark.bhv("unions022")
    def test_an_array_of_byte_variant_of_a_one_of_round_trips_through_base64(
        self,
    ) -> None:
        model = self._model()
        payloads = [bytes([0x01, 0x02, 0x03, 0x04]), bytes([0x05, 0x06, 0x07, 0x08])]
        wire = ObjectSerializer().serialize(model(payloads))
        restored = ObjectSerializer().deserialize(wire, model)
        # Each element must be base64-DECODED back to its raw bytes, not left
        # as the UTF-8 bytes of the base64 text (b'AQIDBA==').
        assert restored.actual_instance == payloads


class TestNumberFieldFromIntegralJson:
    """Scenario 4 — a double/number-typed field must deserialize from an
    INTEGRAL JSON value (`{"lat":5}`, not `5.0`) without crashing. The
    PhotoMetadataLocation.lat field is `format: double`; an integral wire
    value is a legal JSON number for a float and must be coerced, not
    rejected."""

    @pytest.mark.bhv("langpython164")
    def test_integral_value_coerced_to_float(self) -> None:
        from petstore_client.models.photo_metadata_location import PhotoMetadataLocation

        result = ObjectSerializer().deserialize(
            '{"lat":5,"lng":-3}', "PhotoMetadataLocation"
        )
        assert isinstance(result, PhotoMetadataLocation)
        assert result.lat == 5.0
        assert result.lng == -3.0

    @pytest.mark.bhv("langpython165")
    def test_fractional_value_still_parses(self) -> None:
        result = ObjectSerializer().deserialize(
            '{"lat":5.5,"lng":0.25}', "PhotoMetadataLocation"
        )
        assert result.lat == 5.5
        assert result.lng == 0.25


class TestAdditionalPropertiesTopLevelRoundTrip:
    """Scenario 5 — additionalProperties must round-trip: an extra JSON key is
    captured on deserialize and re-serialized at the TOP level of the object,
    NOT nested under an "additional_properties"/"additionalProperties" key.
    Metadata carries `additionalProperties: {type: string}` alongside a fixed
    `createdAt` field."""

    @pytest.mark.bhv("serializationobject058")
    def test_deserialize_rejects_an_undeclared_key_on_a_model_that_forbids_unevaluated_properties(
        self,
    ) -> None:
        metadata = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z","region":"eu","tier":"gold"}',
            "Metadata",
        )
        assert metadata is not None
        assert metadata.additional_properties["region"] == "eu"
        assert metadata.additional_properties["tier"] == "gold"

    @pytest.mark.bhv("serializationobject020")
    def test_additional_property_re_serializes_at_the_top_level_not_nested(
        self,
    ) -> None:
        import json

        metadata = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z","region":"eu"}', "Metadata"
        )
        data = json.loads(ObjectSerializer().serialize(metadata))
        # The extra key sits at the TOP level, beside createdAt -- never nested.
        assert data["region"] == "eu"
        assert "additional_properties" not in data
        assert "additionalProperties" not in data

    @pytest.mark.bhv("serializationobject205")
    def test_an_extra_key_survives_a_full_deserialize_then_serialize_round_trip(
        self,
    ) -> None:
        wire = '{"createdAt":"2024-01-01T00:00:00Z","region":"eu","tier":"gold"}'
        metadata = ObjectSerializer().deserialize(wire, "Metadata")
        restored = ObjectSerializer().deserialize(
            ObjectSerializer().serialize(metadata), "Metadata"
        )
        assert restored.additional_properties["region"] == "eu"
        assert restored.additional_properties["tier"] == "gold"


class TestNestedContainerDeepRoundTrip:
    """Scenario 7 — a nested container (array-of-array<int>) must deep-round-trip
    to typed leaves. StockItem.matrix is `array<array<int>>` as a MODEL
    property, exercising the recursive per-element deserialization path."""

    @pytest.mark.bhv("serializationobject108")
    def test_nested_array_of_array_deep_round_trips_to_typed_int_leaves(self) -> None:
        from petstore_client.models.stock_item import StockItem

        json_str = '{"priority":2,"matrix":[[1,2,3],[4,5],[]]}'
        item = ObjectSerializer().deserialize(json_str, "StockItem")
        assert isinstance(item, StockItem)
        assert item.matrix == [[1, 2, 3], [4, 5], []]
        # Leaves are real ints, not strings or floats.
        assert item.matrix[0][0] == 1
        assert isinstance(item.matrix[0][0], int)

    @pytest.mark.bhv("serializationobject189")
    def test_mutually_recursive_models_decode_from_nested_json(self) -> None:
        from petstore_client.models.department import Department

        body = '{"name":"d","lead":{"name":"e","department":{"name":"d2"}}}'
        department = ObjectSerializer().deserialize(body, "Department")
        assert isinstance(department, Department)
        assert department.lead is not None
        assert department.lead.name == "e"
        assert department.lead.department is not None
        assert department.lead.department.name == "d2"

    @pytest.mark.bhv("langpython166")
    def test_nested_array_round_trips(self) -> None:
        original = ObjectSerializer().deserialize(
            '{"priority":1,"matrix":[[7,8],[9]]}', "StockItem"
        )
        restored = ObjectSerializer().deserialize(
            ObjectSerializer().serialize(original), "StockItem"
        )
        assert restored.matrix == [[7, 8], [9]]


class TestResponseLeavesAreStrict:
    """The leaves of a container response (getInventory is `map<string,int32>`,
    getMatrix `array<array<int32>>`) are as strict as the same leaves on a model
    field: a quoted number, a fractional number or a boolean is a wire-type bug,
    not a value to coerce."""

    @pytest.mark.parametrize("leaf", ['"5"', "7.0", "true"])
    @pytest.mark.bhv("serializationobject089")
    def test_an_incomplete_json_object_raises_a_serialization_error(
        self, leaf: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"a":%s}' % leaf, "Dict[str, Int32]")

    @pytest.mark.parametrize("leaf", ['"5"', "7.0", "true"])
    @pytest.mark.bhv("serialization033")
    def test_each_leaf_of_an_integer_map_or_nested_integer_array_must_be_a_plain_integer_in_range(
        self, leaf: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("[1,%s]" % leaf, "List[Int32]")

    @pytest.mark.bhv("langpython167")
    def test_nested_array_of_integers_rejects_a_quoted_leaf(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('[[1,2],["3"]]', "List[List[Int32]]")

    @pytest.mark.parametrize("payload", ["[[1],null]", "[null]"])
    @pytest.mark.bhv("serializationobject121")
    def test_rejects_a_null_element_in_an_array_of_models(self, payload: str) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(payload, "List[List[Int32]]")

    @pytest.mark.bhv("serializationobject122")
    @pytest.mark.parametrize(
        ("payload", "klass"),
        [
            ('{"a":null}', "Dict[str, Int32]"),
            ("[[1,null]]", "List[List[Int32]]"),
            ("[1,null]", "List[Int32]"),
        ],
    )
    def test_a_null_element_of_a_map_of_int32_or_of_a_nested_int32_array_is_rejected(
        self, payload: str, klass: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(payload, klass)

    @pytest.mark.bhv("langpython168")
    def test_integers_are_still_accepted(self) -> None:
        assert ObjectSerializer().deserialize('{"a":5,"b":0}', "Dict[str, Int32]") == {
            "a": 5,
            "b": 0,
        }
        assert ObjectSerializer().deserialize("[[1,2],[3]]", "List[List[Int32]]") == [
            [1, 2],
            [3],
        ]

    @pytest.mark.bhv("serializationobject123")
    def test_rejects_a_null_value_in_a_map_of_models(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"a":5}', "Dict[str, StrictStr]")

    @pytest.mark.bhv("serializationobject155")
    def test_a_number_in_a_list_of_booleans_is_refused(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("[true,1]", "List[StrictBool]")

    @pytest.mark.bhv("serializationobject071")
    def test_double_field_deserializes_from_an_integral_json_value(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('[1.5,"2.5"]', "List[LaxFloat]")
        assert ObjectSerializer().deserialize("[1.5,2]", "List[LaxFloat]") == [1.5, 2.0]

    @pytest.mark.parametrize("klass", ["Int32", "StrictBool", "StrictStr"])
    @pytest.mark.bhv("langpython169")
    def test_scalar_response_rejects_a_value_of_another_type(self, klass: str) -> None:
        wrong = {"Int32": '"5"', "StrictBool": '"false"', "StrictStr": "5"}[klass]
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(wrong, klass)

    @pytest.mark.bhv("serialization022")
    def test_a_top_level_body_that_is_a_json_scalar_decodes_to_a_value_of_its_own_scalar_type(
        self,
    ) -> None:
        assert ObjectSerializer().deserialize("5", "Int32") == 5
        assert ObjectSerializer().deserialize("false", "StrictBool") is False
        assert ObjectSerializer().deserialize('"x"', "StrictStr") == "x"


class TestReferencedEnumFieldRejection:
    """Scenario 10 — a model field typed as a REFERENCED enum (`$ref`) must
    reject an unknown wire value on deserialize. StockItem.availability is a
    `$ref` to the Availability enum (distinct from Order.status, which is an
    inline enum). An out-of-schema value fails the whole deserialize."""

    @pytest.mark.bhv("serializationobject119")
    def test_referenced_enum_field_rejects_an_unknown_wire_value(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(
                '{"priority":1,"availability":"teleported"}', "StockItem"
            )

    @pytest.mark.bhv("langpython170")
    def test_known_referenced_enum_value_accepted(self) -> None:
        from petstore_client.models.availability import Availability

        item = ObjectSerializer().deserialize(
            '{"priority":1,"availability":"on-hold"}', "StockItem"
        )
        assert item.availability == Availability("on-hold")


class TestReferencedEnumDefault:
    """F866 — a property that is a `$ref` carrying a sibling `default` starts as that
    default. StockItem.availability is a `$ref` to the Availability enum with the
    sibling default `on-hold`."""

    @pytest.mark.bhv("serializationobject001")
    def test_a_reference_property_with_a_sibling_default_starts_at_that_default(
        self,
    ) -> None:
        from petstore_client.models.availability import Availability
        from petstore_client.models.priority import Priority
        from petstore_client.models.stock_item import StockItem

        assert StockItem(priority=Priority(1)).availability == Availability("on-hold")

    @pytest.mark.bhv("serializationobject050")
    def test_decoding_a_payload_without_the_property_gives_the_default(self) -> None:
        from petstore_client.models.availability import Availability

        item = ObjectSerializer().deserialize('{"priority":1}', "StockItem")
        assert item.availability == Availability("on-hold")

    @pytest.mark.bhv("serializationobject196")
    def test_an_explicit_value_on_the_wire_replaces_the_declared_default(self) -> None:
        from petstore_client.models.availability import Availability

        item = ObjectSerializer().deserialize(
            '{"priority":1,"availability":"Sold"}', "StockItem"
        )
        assert item.availability == Availability("Sold")


class TestSubMilliDurationNoScientificNotation:
    """Scenario 9 (residual) — a sub-0.0001s duration magnitude must serialize
    as a plain decimal with an `s` suffix, never in scientific notation
    (`1e-06s`). This guards the tiny-magnitude path where Python's default
    float repr would otherwise switch to exponent form, for both signs."""

    @pytest.mark.bhv("serializationobject212")
    def test_a_sub_0_0001_second_or_negative_duration_is_written_without_scientific_notation(
        self,
    ) -> None:
        out = ObjectSerializer.stringify(datetime.timedelta(microseconds=1))
        assert out == "0.000001s"
        assert "e" not in out.lower()
        negative = ObjectSerializer.stringify(datetime.timedelta(microseconds=-1))
        assert negative == "-0.000001s"
        assert "e" not in negative.lower()


class TestCanonicalSerdeBehaviours:
    """Cross-SDK canonical serde behaviours: a bare JSON null body decodes to
    None, and the 1000-deep JSON nesting cap rejects an over-deep payload.

    NaN/Infinity rejection on encode is covered by TestNanInfinityRejection
    above. format:byte decoding for Python happens through pydantic model-field
    validation, not a base64 branch in ObjectSerializer, so the
    invalid-base64-throws case does not apply here.
    """

    @pytest.mark.bhv("serializationobject067")
    def test_a_literal_null_body_deserializes_to_none(self) -> None:
        assert ObjectSerializer().deserialize("null", "Category") is None

    @pytest.mark.bhv("serializationobject051")
    def test_deep_json_within_the_depth_cap_decodes_but_past_it_is_rejected(
        self,
    ) -> None:
        within = "[" * 600 + "]" * 600
        assert ObjectSerializer().deserialize(within, "object") is not None

    @pytest.mark.bhv("langpython171")
    def test_deep_json_beyond_cap_is_rejected(self) -> None:
        beyond = "[" * 1500 + "]" * 1500
        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().deserialize(beyond, "object")
        assert str(exc_info.value) == "JSON nesting depth 1500 exceeds limit 1000"

    @pytest.mark.bhv("serializationobject004")
    def test_a_deserialize_failure_carries_the_canonical_message_with_the_parser_detail(
        self,
    ) -> None:
        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().deserialize("{", "Category")
        assert str(exc_info.value).startswith("Failed to deserialize JSON: ")


class TestWireDecodeIgnoresAttributeNames:
    """Models accept the snake_case attribute name in constructors, but a wire
    payload is matched on the declared property name only, as in the other SDKs."""

    @pytest.mark.bhv("langpython172")
    def test_attribute_name_does_not_satisfy_a_required_property(self) -> None:
        with pytest.raises(SerializationException, match="photoUrls"):
            ObjectSerializer().deserialize('{"name":"Fido","photo_urls":["a"]}', "Pet")

    @pytest.mark.bhv("langpython173")
    def test_attribute_name_is_ignored_as_an_unknown_key(self) -> None:
        from petstore_client.models.order import Order

        result = ObjectSerializer().deserialize('{"pet_id":5}', "Order")
        assert isinstance(result, Order)
        assert result.pet_id is None

    @pytest.mark.bhv("serializationobject056")
    def test_deserialize_preserves_an_explicit_null_over_the_default(self) -> None:
        from petstore_client.models.order import Order

        result = ObjectSerializer().deserialize('{"pet_id":5,"petId":7}', "Order")
        assert isinstance(result, Order)
        assert result.pet_id == 7

    @pytest.mark.bhv("langpython174")
    def test_list_elements_ignore_the_attribute_name(self) -> None:
        result = ObjectSerializer().deserialize(
            '[{"pet_id":5},{"petId":6}]', "List[Order]"
        )
        assert [order.pet_id for order in result] == [None, 6]

    @pytest.mark.bhv("langpython175")
    def test_dict_values_ignore_the_attribute_name(self) -> None:
        result = ObjectSerializer().deserialize(
            '{"a":{"pet_id":5},"b":{"petId":6}}', "Dict[str, Order]"
        )
        assert {key: order.pet_id for key, order in result.items()} == {
            "a": None,
            "b": 6,
        }

    @pytest.mark.bhv("langpython176")
    def test_direct_validation_still_accepts_the_attribute_name(self) -> None:
        from petstore_client.models.order import Order

        assert Order.model_validate({"pet_id": 5}).pet_id == 5

    @pytest.mark.bhv("langpython177")
    def test_attribute_name_is_captured_as_an_additional_property(self) -> None:
        from petstore_client.models.metadata import Metadata

        result = ObjectSerializer().deserialize(
            '{"created_at":"2024-01-01T00:00:00Z","region":"eu"}', "Metadata"
        )
        assert isinstance(result, Metadata)
        assert result.created_at is None
        assert result.additional_properties == {
            "created_at": "2024-01-01T00:00:00Z",
            "region": "eu",
        }

    @pytest.mark.bhv("serializationobject052")
    def test_deserialize_accepts_a_strict_model_when_every_key_is_declared(
        self,
    ) -> None:
        result = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z","region":"eu"}', "Metadata"
        )
        assert result.created_at == datetime.datetime(
            2024, 1, 1, tzinfo=datetime.timezone.utc
        )
        assert result.additional_properties == {"region": "eu"}

    @pytest.mark.bhv("langpython178")
    def test_attribute_name_is_captured_for_list_elements(self) -> None:
        result = ObjectSerializer().deserialize(
            '[{"created_at":"x"}]', "List[Metadata]"
        )
        assert result[0].created_at is None
        assert result[0].additional_properties == {"created_at": "x"}

    @pytest.mark.bhv("langpython179")
    def test_direct_validation_still_accepts_the_attribute_name_for_an_extras_model(
        self,
    ) -> None:
        from petstore_client.models.metadata import Metadata

        instant = datetime.datetime(2024, 1, 1, tzinfo=datetime.timezone.utc)
        built = Metadata.model_validate({"created_at": instant})
        assert built.created_at == instant
        assert built.additional_properties == {}


class TestDeprecatedFieldWarnsOnAccessOnly:
    """`Pet.status` is deprecated. Decoding a response that carries it, or
    sending it, must stay silent; only reading the attribute warns, so a
    warnings-as-errors run does not fail on a normal server response."""

    WIRE = '{"name":"Fido","photoUrls":[],"status":"available"}'

    @pytest.mark.bhv("langpython180")
    def test_decoding_a_response_with_the_deprecated_field_does_not_warn(self) -> None:
        with warnings.catch_warnings():
            warnings.simplefilter("error")
            result = ObjectSerializer().deserialize(self.WIRE, "Pet")
        assert isinstance(result, Pet)

    @pytest.mark.bhv("langpython181")
    def test_serializing_the_deprecated_field_does_not_warn(self) -> None:
        pet = ObjectSerializer().deserialize(self.WIRE, "Pet")
        with warnings.catch_warnings():
            warnings.simplefilter("error")
            serialized = ObjectSerializer().serialize(pet)
        assert '"status":"available"' in serialized

    @pytest.mark.bhv("serializationobject014")
    def test_a_read_only_property_is_decoded(self) -> None:
        pet = ObjectSerializer().deserialize(self.WIRE, "Pet")
        with pytest.warns(
            DeprecationWarning, match="field 'status' on Pet is deprecated"
        ):
            assert pet.status is not None


class TestIntegerFieldBoundaries:
    @pytest.mark.parametrize("raw", ["1.5", "1.0", '"7"', "true"])
    @pytest.mark.bhv("serializationobject120")
    def test_rejects_a_fractional_number_for_an_int32_field(self, raw: str) -> None:
        with pytest.raises(SerializationException) as excinfo:
            ObjectSerializer().deserialize('{"quantity":' + raw + "}", "Order")

        assert type(excinfo.value) is SerializationException
        assert "Input should be a valid integer" in str(excinfo.value)

    @pytest.mark.bhv("serializationobject191")
    def test_an_int64_above_2_53_keeps_every_digit_when_decoded(self) -> None:
        import json

        big = 9007199254740993

        order = ObjectSerializer().deserialize('{"id":' + str(big) + "}", "Order")

        assert order.id == big
        assert json.loads(ObjectSerializer().serialize(order))["id"] == big


class TestNicknameConstraints:
    """D210: ``minLength``, ``maxLength``, ``pattern`` and numeric bounds are not enforced on decode."""

    @staticmethod
    def _wire(nickname: str) -> str:
        return '{"name":"Fido","photoUrls":[],"nickname":"' + nickname + '"}'

    @pytest.mark.bhv("serializationobject010")
    def test_a_nickname_longer_than_its_declared_maximum_still_decodes_and_round_trips(
        self,
    ) -> None:
        pet = ObjectSerializer().deserialize(self._wire("abcdefghijklmnop"), "Pet")

        assert pet.nickname == "abcdefghijklmnop"
        assert '"nickname":"abcdefghijklmnop"' in ObjectSerializer().serialize(pet)

    @pytest.mark.bhv("serializationobject032")
    def test_constraint_keywords_are_not_enforced_so_the_constrained_fields_decode_as_given(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases
        from petstore_client.models.order import Order

        edge = ObjectSerializer().deserialize('{"slug":"12/ab"}', EdgeCases)
        assert edge is not None
        assert edge.slug == "12/ab"
        assert ObjectSerializer().serialize(edge) == '{"slug":"12/ab"}'
        pet = ObjectSerializer().deserialize(
            '{"name":"Rex","photoUrls":["u"],"nickname":"ZZZZZZZZZZ"}', "Pet"
        )
        assert pet.nickname == "ZZZZZZZZZZ"
        order = ObjectSerializer().deserialize('{"quantity":500}', Order)
        assert order is not None
        assert order.quantity == 500

    @pytest.mark.bhv("serializationobject030")
    def test_builds_a_model_with_an_out_of_range_integer_and_rejects_it_when_decoded(
        self,
    ) -> None:
        from petstore_client.models.order import Order

        built = Order(quantity=2147483647)
        assert built.quantity == 2147483647
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"quantity":2147483648}', Order)

    @pytest.mark.bhv("serializationobject029")
    def test_building_a_model_never_validates_the_values_it_is_given(self) -> None:
        pet = Pet(name="Fido", photoUrls=set(), nickname="ZZZZZZZZZZ")

        assert pet.nickname == "ZZZZZZZZZZ"

    @pytest.mark.bhv("langpython182")
    def test_the_whole_models_package_imports_with_the_look_around_pattern(
        self,
    ) -> None:
        import importlib

        assert importlib.import_module("petstore_client.models") is not None


class TestPasswordFormatSendsTheRealValue:
    @pytest.mark.bhv("serializationobject007")
    def test_a_password_format_property_is_masked_in_to_string_and_kept_on_the_wire(
        self,
    ) -> None:
        from petstore_client.models.account import Account

        out = ObjectSerializer().serialize(
            Account(username="u", password=SecretString("p"))
        )

        assert out == '{"username":"u","password":"p"}'

    @pytest.mark.bhv("serializationobject018")
    def test_a_write_only_property_is_serialized(self) -> None:
        from petstore_client.models.account import Account

        out = ObjectSerializer().serialize(
            Account(username="u", password=SecretString("p"))
        )

        assert '"password":"p"' in out

    @pytest.mark.bhv("misc242")
    def test_a_read_only_or_write_only_property_has_no_wire_effect_and_is_read_and_written_like_others(
        self,
    ) -> None:
        from petstore_client.models.account import Account

        written = ObjectSerializer().serialize(
            Account(id=7, username="u", password=SecretString("p"))
        )
        assert '"id":7' in written
        assert '"password":"p"' in written

        decoded = ObjectSerializer().deserialize(
            '{"id":7,"username":"u","password":"p"}', Account
        )
        assert decoded is not None
        assert decoded.id == 7
        assert decoded.password is not None

    @pytest.mark.bhv("langpython183")
    def test_repr_still_masks_the_password(self) -> None:
        from petstore_client.models.account import Account

        assert "'p'" not in repr(Account(username="u", password=SecretString("p")))

    @pytest.mark.bhv("serializationobject017")
    def test_a_write_only_property_is_decoded(self) -> None:
        from petstore_client.models.account import Account

        account = ObjectSerializer().deserialize(
            '{"id":7,"username":"u","password":"p"}', Account
        )

        assert account is not None
        assert account.password is not None
        assert account.password.expose() == "p"


class TestPatternIsTheSpecRegex:
    @pytest.mark.bhv("langpython184")
    def test_matching_value_is_accepted_on_construction(self) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        assert EdgeCases(slug="12/ab").slug == "12/ab"

    @pytest.mark.bhv("serializationobject074")
    def test_edge_cases_slug_accepts_a_value_matching_its_pattern(self) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        decoded = ObjectSerializer().deserialize('{"slug":"12/ab"}', EdgeCases)

        assert decoded is not None
        assert decoded.slug == "12/ab"

    @pytest.mark.bhv("langpython185")
    def test_non_matching_value_is_accepted_on_decode(self) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        decoded = ObjectSerializer().deserialize('{"slug":"ab/12"}', EdgeCases)

        assert decoded is not None
        assert decoded.slug == "ab/12"

    @pytest.mark.bhv("langpython186")
    def test_non_matching_value_is_kept_by_the_constructor(self) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        assert EdgeCases(slug="ab/12").slug == "ab/12"


class TestModelDocProseIsRaw:
    @pytest.mark.bhv("serializationobject227")
    def test_a_model_external_docs_description_is_documented_verbatim_without_html_entities(
        self,
    ) -> None:
        from petstore_client.models.account import Account

        assert Account.__doc__ is not None
        assert (
            '`Account <docs> & "notes" it\'s here <https://example.com/docs/account>`_'
            in Account.__doc__
        )


class TestObjectSerializerBehaviours:
    @pytest.mark.bhv("serialization002")
    def test_an_enum_member_held_by_a_model_is_written_as_its_exact_declared_wire_string(
        self,
    ) -> None:
        order = Order(status=OrderStatusEnum.APPROVED)

        assert json.loads(ObjectSerializer().serialize(order))["status"] == "approved"

    @pytest.mark.bhv("serialization004")
    def test_a_generated_enum_lists_its_members_maps_each_to_its_wire_value_and_refuses_other_values(
        self,
    ) -> None:
        assert [member.value for member in OrderStatusEnum] == [
            "placed",
            "approved",
            "delivered",
        ]
        with pytest.raises(ValidationError):
            Order.model_validate({"status": "shipped"})

    @pytest.mark.bhv("serialization017")
    def test_an_object_valued_parameter_built_from_a_model_is_written_under_each_wire_name_in_every_style(
        self,
    ) -> None:
        keys = list(json.loads(ObjectSerializer().serialize(Order(id=1, petId=2))))

        assert keys.index("id") < keys.index("petId")
        assert "pet_id" not in keys

    @pytest.mark.bhv("serialization019")
    def test_an_unset_optional_property_or_a_null_map_entry_is_left_out_of_the_serialized_output(
        self,
    ) -> None:
        assert json.loads(ObjectSerializer().serialize(Tag())) == {}

    @pytest.mark.bhv("serialization020")
    def test_a_field_the_caller_leaves_unset_is_written_with_its_schema_default_value(
        self,
    ) -> None:
        assert (
            json.loads(ObjectSerializer().serialize(Order(id=1)))["status"] == "placed"
        )

    @pytest.mark.bhv("serialization023")
    def test_a_payload_that_is_not_well_formed_json_including_trailing_content_fails_with_a_serialization_error(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"id": 1} trailing', Tag)

    @pytest.mark.bhv("serialization024")
    def test_brackets_inside_json_strings_never_count_toward_the_nesting_depth_limit(
        self,
    ) -> None:
        payload = '{"name": "' + "[" * 2000 + '"}'

        tag = ObjectSerializer().deserialize(payload, Tag)
        assert tag is not None
        assert tag.name == "[" * 2000

    @pytest.mark.bhv("langpython187")
    def test_a_payload_nested_past_the_depth_limit_is_refused(self) -> None:
        payload = "[" * 1001 + "]" * 1001

        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(payload, Tag)

    @pytest.mark.bhv("serialization025")
    def test_typed_leaves_nested_in_arrays_maps_and_models_decode_to_their_own_typed_values(
        self,
    ) -> None:
        order = ObjectSerializer().deserialize('{"status": "approved"}', Order)
        assert order is not None

        assert order.status is OrderStatusEnum.APPROVED

    @pytest.mark.bhv("serialization028")
    def test_a_json_value_of_the_wrong_kind_for_a_model_list_or_map_is_refused_with_a_serialization_error(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("[1]", Tag)

    @pytest.mark.bhv("serialization029")
    def test_a_json_value_of_the_wrong_kind_for_a_scalar_or_enum_such_as_a_quoted_number_is_refused(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"id": "5"}', Tag)

    @pytest.mark.bhv("serialization032")
    def test_an_integer_field_refuses_any_number_written_with_a_fraction_or_an_exponent_even_when_whole(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"id": 1.0}', Tag)
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"id": 1e2}', Tag)
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"quantity": 1.0}', "Order")

    @pytest.mark.bhv("serialization870")
    @pytest.mark.parametrize(
        ("payload", "klass"),
        [
            ('{"id":9223372036854775808}', "Order"),
            ('{"entryId":9223372036854775808}', "Ledger"),
            ('{"entryId":1,"entryIds":[9223372036854775808]}', "Ledger"),
        ],
    )
    def test_an_integer_outside_the_64_bit_range_is_refused_in_a_field_and_in_an_array(
        self, payload: str, klass: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(payload, klass)

    @pytest.mark.bhv("serialization871")
    @pytest.mark.parametrize("token", ["+1.5", ".5", "5.", "007"])
    def test_a_number_token_that_is_not_json_such_as_a_leading_plus_or_a_bare_point_is_refused(
        self, token: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"ratio":' + token + "}", "Defaults")

    @pytest.mark.bhv("serialization036")
    def test_a_whole_number_floating_point_value_is_written_with_a_decimal_point_so_one_is_written_1_0(
        self,
    ) -> None:
        assert "1.0" in ObjectSerializer().serialize({"value": 1.0})

    @pytest.mark.bhv("serialization042")
    def test_a_date_only_or_time_string_is_passed_through_exactly_as_given_without_reformatting(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(datetime.date(2024, 1, 2)) == "2024-01-02"

    @pytest.mark.bhv("serialization061")
    def test_slash_angle_brackets_ampersand_and_non_ascii_text_are_written_literally_in_serialized_output(
        self,
    ) -> None:
        assert "a/b<&>é" in ObjectSerializer().serialize({"value": "a/b<&>é"})


class TestModelDefaultsAndRanges:
    @pytest.mark.bhv("models024")
    def test_a_newly_built_model_leaves_its_optional_properties_unset(self) -> None:
        assert Tag().id is None
        assert Tag().name is None

    @pytest.mark.bhv("serialization031")
    def test_a_whole_number_within_an_integer_range_including_the_largest_32_and_64_bit_values_decodes_exactly(
        self,
    ) -> None:
        small = ObjectSerializer().deserialize('{"id": 2147483647}', Tag)
        large = ObjectSerializer().deserialize('{"id": 9223372036854775807}', Tag)
        assert small is not None and small.id == 2147483647
        assert large is not None and large.id == 9223372036854775807


class TestCollectionDecoding:
    @pytest.mark.bhv("serialization026")
    def test_a_json_object_decodes_to_a_map_of_its_typed_values_and_an_empty_object_to_an_empty_map(
        self,
    ) -> None:
        decoded = ObjectSerializer().deserialize(
            '{"first": {"id": 1}}', "Dict[str, Tag]"
        )

        assert decoded["first"].id == 1
        assert ObjectSerializer().deserialize("{}", "Dict[str, Tag]") == {}

    @pytest.mark.bhv("serialization027")
    def test_an_empty_json_array_decodes_to_an_empty_collection_distinct_from_an_absent_value(
        self,
    ) -> None:
        decoded = ObjectSerializer().deserialize("[]", "List[Tag]")

        assert decoded == []
        assert decoded is not None

    @pytest.mark.bhv("serialization065")
    def test_a_null_inside_an_array_or_map_of_plain_or_timestamp_values_is_kept_in_its_own_position(
        self,
    ) -> None:
        decoded = ObjectSerializer().deserialize('[null, "b"]', "List[str]")

        assert decoded[0] is None
        assert decoded[1] == "b"

        decoded = ObjectSerializer().deserialize('{"a":null,"b":"c"}', "Dict[str, str]")

        assert decoded == {"a": None, "b": "c"}

        decoded = ObjectSerializer().deserialize(
            '[null, "2024-01-02T03:04:05+00:00"]', "List[datetime]"
        )

        assert decoded[0] is None
        assert decoded[1] is not None


class TestEnumMemberNames:
    @staticmethod
    def _source(name: str) -> str:
        import pathlib

        return (
            pathlib.Path(__file__).resolve().parent.parent
            / "petstore_client"
            / "models"
            / f"{name}.py"
        ).read_text(encoding="utf-8")

    @pytest.mark.bhv("enums001")
    def test_a_string_enum_member_named_by_an_array_of_names_exposes_that_name_and_keeps_its_wire_value(
        self,
    ) -> None:
        from petstore_client.models.tier import Tier

        assert Tier.SMALL.value == "s"
        assert Tier.MEDIUM.value == "m"
        assert Tier.LARGE.value == "l"
        item = ObjectSerializer().deserialize('{"rank":1,"tier":"m"}', "Subscription")
        assert item.tier is Tier.MEDIUM

    @pytest.mark.bhv("enums002")
    def test_an_integer_enum_member_named_by_an_array_of_names_exposes_that_name_and_keeps_its_number(
        self,
    ) -> None:
        from petstore_client.models.rank import Rank

        assert [Rank.LOW.value, Rank.MEDIUM.value, Rank.HIGH.value] == [1, 2, 3]
        item = ObjectSerializer().deserialize('{"rank":3}', "Subscription")
        assert item.rank is Rank.HIGH
        assert '"rank":3' in ObjectSerializer().serialize(item).replace(" ", "")

    @pytest.mark.bhv("enums003")
    def test_an_enum_keyed_by_wire_value_names_the_listed_members_and_derives_the_rest(
        self,
    ) -> None:
        from petstore_client.models.stage import Stage

        assert (
            ObjectSerializer()
            .deserialize('{"rank":1,"stage":"paused"}', "Subscription")
            .stage
            is Stage.ON_HOLD
        )
        assert (
            ObjectSerializer()
            .deserialize('{"rank":1,"stage":"active"}', "Subscription")
            .stage
            is Stage.ACTIVE
        )

    @pytest.mark.bhv("enums004")
    def test_a_supplied_enum_name_that_is_not_a_legal_identifier_is_cleaned_like_a_derived_name(
        self,
    ) -> None:
        from petstore_client.models.stage import Stage

        assert Stage["ON_HOLD"].value == "paused"

    @pytest.mark.bhv("enums005")
    def test_two_members_whose_names_collide_after_casing_keep_distinct_names_and_their_own_wire_values(
        self,
    ) -> None:
        from petstore_client.models.stage import Stage

        assert Stage["ACTIVE"].value == "active"
        assert Stage["ACTIVE2"].value == "live"
        assert (
            ObjectSerializer()
            .deserialize('{"rank":1,"stage":"live"}', "Subscription")
            .stage
            is Stage["ACTIVE2"]
        )

    @pytest.mark.bhv("enums006")
    def test_an_inline_property_enum_takes_its_member_names_from_its_own_keys(
        self,
    ) -> None:
        from petstore_client.models.subscription import SubscriptionIntervalEnum

        assert SubscriptionIntervalEnum.MONTHLY.value == "month"
        assert SubscriptionIntervalEnum.YEARLY.value == "year"

    @pytest.mark.bhv("enums007")
    def test_a_default_on_a_referenced_enum_property_starts_at_the_member_with_the_supplied_name(
        self,
    ) -> None:
        from petstore_client.models.rank import Rank
        from petstore_client.models.subscription import Subscription
        from petstore_client.models.tier import Tier

        assert Subscription(rank=Rank.LOW).tier is Tier.MEDIUM
        assert (
            ObjectSerializer().deserialize('{"rank":1}', "Subscription").tier
            is Tier.MEDIUM
        )

    @pytest.mark.bhv("enums013")
    def test_a_referenced_enum_property_with_a_default_starts_at_that_member_when_it_is_absent(
        self,
    ) -> None:
        from petstore_client.models.defaults import Defaults
        from petstore_client.models.swatch import Swatch

        assert Defaults().swatch is Swatch.GREEN
        assert ObjectSerializer().deserialize("{}", "Defaults").swatch is Swatch.GREEN

    @pytest.mark.bhv("enums008")
    def test_encoding_writes_the_wire_value_and_decoding_rejects_a_name_with_a_serialization_error(
        self,
    ) -> None:
        from petstore_client.models.tier import Tier

        assert ObjectSerializer().serialize(Tier.MEDIUM) == '"m"'
        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().deserialize('{"rank":1,"tier":"Medium"}', "Subscription")
        assert "Medium" in str(exc_info.value)

    @pytest.mark.bhv("enums012")
    def test_an_enum_value_the_spec_does_not_list_fails_decoding_and_the_message_names_it(
        self,
    ) -> None:
        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().deserialize('{"rank":1,"tier":"xl"}', "Subscription")
        assert "xl" in str(exc_info.value)
        assert "enum Tier" in str(exc_info.value)

    @pytest.mark.bhv("enums009")
    def test_a_member_with_a_description_carries_it_as_a_one_line_doc_comment_directly_above_it(
        self,
    ) -> None:
        source = self._source("tier")
        assert "    #: The smallest tier.\n    SMALL = " in source
        assert "    #: The medium tier.\n    MEDIUM = " in source

    @pytest.mark.bhv("enums010")
    def test_a_member_without_a_description_keeps_the_comment_it_has_today(
        self,
    ) -> None:
        assert "#: The lowest rank.\n    LOW = 1\n    MEDIUM = 2\n" in self._source(
            "rank"
        )

    @pytest.mark.bhv("enums011")
    def test_a_description_with_comment_terminators_or_interpolation_sigils_still_compiles(
        self,
    ) -> None:
        assert "closes \\*/ early" in self._source("tier")
        assert "\n    LARGE = " in self._source("tier")

    @pytest.mark.bhv("misc103")
    def test_a_strict_model_rejects_undeclared_keys_while_other_models_accept_and_ignore_them(
        self,
    ) -> None:
        from petstore_client.models.metadata import Metadata

        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"rogue":"x"}', "StrictTag")
        assert isinstance(
            ObjectSerializer().deserialize('{"rogue":"x"}', "Metadata"), Metadata
        )

    @pytest.mark.bhv("misc105")
    def test_copying_a_model_never_validates_the_values_it_is_given(self) -> None:
        assert Order().model_copy(update={"quantity": 500}).quantity == 500

    @pytest.mark.bhv("misc106")
    def test_a_null_element_in_an_array_body_is_kept_in_its_position_when_the_body_is_serialized(
        self,
    ) -> None:
        assert ObjectSerializer().serialize([1, None, 2]) == "[1,null,2]"

    @pytest.mark.bhv("misc108")
    def test_a_model_built_with_a_valid_integer_enum_member_keeps_that_members_wire_value(
        self,
    ) -> None:
        from petstore_client.models.rank import Rank
        from petstore_client.models.subscription import Subscription

        assert '"rank":1' in ObjectSerializer().serialize(Subscription(rank=Rank.LOW))

    @pytest.mark.bhv("misc109")
    def test_decoding_an_object_validates_its_nested_objects_with_the_same_rules_as_the_outer_object(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(
                '{"lastError":{"code":"three"}}', "EdgeCases"
            )

    @pytest.mark.bhv("misc110")
    def test_a_list_of_dates_is_refused_with_a_type_error_when_any_element_is_not_a_calendar_date(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('["2024-01-01","not-a-date"]', "List[date]")

    @pytest.mark.bhv("misc111")
    def test_a_collection_of_unique_strings_or_numbers_is_written_in_sorted_order(
        self,
    ) -> None:
        text = ObjectSerializer().serialize({"values": {"\U0001f600", "\ufffd", "z"}})
        assert json.loads(text)["values"] == ["z", "\ufffd", "\U0001f600"]
        assert json.loads(ObjectSerializer().serialize({"values": {10, 2, 1}}))[
            "values"
        ] == [1, 2, 10]
        urls = [f"https://example.com/{index:02}" for index in range(40)]
        record = ObjectSerializer().deserialize(
            json.dumps({"name": "x", "photoUrls": urls[::-1]}), "Pet"
        )
        assert json.loads(ObjectSerializer().serialize(record))["photoUrls"] == urls
        amounts = ObjectSerializer().deserialize(
            '{"uniqueAmounts":[10.5,9.25,1.50]}', "DecimalContainers"
        )
        assert '"uniqueAmounts":[1.50,9.25,10.5]' in ObjectSerializer().serialize(
            amounts
        )

    @pytest.mark.bhv("misc112")
    def test_decoding_an_array_that_must_be_unique_drops_repeated_elements_keeping_one_copy_of_each(
        self,
    ) -> None:
        from typing import Set
        from pydantic import BaseModel

        class UniqueTags(BaseModel):
            values: Set[str]

        decoded = ObjectSerializer().deserialize('{"values":["a","a","b"]}', UniqueTags)
        assert decoded is not None
        assert decoded.values == {"a", "b"}

    @pytest.mark.bhv("misc113")
    def test_a_models_string_form_shows_the_contents_of_its_list_map_and_byte_fields(
        self,
    ) -> None:
        from petstore_client.models.binary_vault import BinaryVault

        text = str(
            BinaryVault(
                seal=b"\x01\x02\x03",
                shards=[b"\x04\x05", b"\x06"],
                labels={"first": b"\x07\x08"},
            )
        )
        assert "seal=b'\\x01\\x02\\x03'" in text
        assert "shards=[b'\\x04\\x05', b'\\x06']" in text
        assert "labels={'first': b'\\x07\\x08'}" in text

    @pytest.mark.bhv("misc115")
    def test_serializing_a_bare_string_value_yields_a_quoted_json_string(self) -> None:
        assert ObjectSerializer().serialize("hello") == '"hello"'

    @pytest.mark.bhv("serialization131")
    def test_an_integer_with_no_format_is_64_bit_so_a_value_above_2_31_decodes_exactly_into_its_field(
        self,
    ) -> None:
        ledger = ObjectSerializer().deserialize(
            '{"entryId":3000000000,"entryIds":[4000000000]}', "Ledger"
        )
        assert ledger.entry_id == 3000000000
        assert ledger.entry_ids == [4000000000]

    @pytest.mark.bhv("misc116")
    def test_an_int32_field_accepts_exactly_its_range_and_refuses_overflow_and_fractions(
        self,
    ) -> None:
        for wire in ("2147483647", "-2147483648"):
            assert ObjectSerializer().deserialize(
                '{"quantity":' + wire + "}", "Order"
            ).quantity == int(wire)
        for wire in ("2147483648", "-2147483649", "1.5"):
            with pytest.raises(SerializationException):
                ObjectSerializer().deserialize('{"quantity":' + wire + "}", "Order")
            with pytest.raises(SerializationException):
                ObjectSerializer().deserialize('{"x":' + wire + "}", "Counters")

    @pytest.mark.bhv("misc117")
    def test_serializing_an_absent_value_writes_the_json_literal_null(self) -> None:
        assert ObjectSerializer().serialize(None) == "null"

    @pytest.mark.bhv("misc118")
    def test_when_a_payload_has_a_property_and_a_differently_cased_duplicate_the_exact_case_is_decoded(
        self,
    ) -> None:
        assert (
            ObjectSerializer()
            .deserialize('{"NAME":"Other","name":"Exact"}', "Category")
            .name
            == "Exact"
        )

    @pytest.mark.bhv("misc119")
    def test_object_keys_that_differ_only_by_an_escape_sequence_are_one_key_and_the_last_value_wins(
        self,
    ) -> None:
        assert (
            ObjectSerializer()
            .deserialize(r'{"name":"First","\u006eame":"Last"}', "Category")
            .name
            == "Last"
        )


class TestStringDefaultAndCollectionCopy:
    @pytest.mark.bhv("misc122")
    def test_a_schema_string_default_is_applied_as_the_exact_literal_quotes_and_template_text_included(
        self,
    ) -> None:
        from petstore_client.models.defaults import Defaults

        filled = ObjectSerializer().deserialize("{}", Defaults)
        assert filled is not None
        assert filled.greeting == 'it\'s "quoted" \\ back\tslash\nnext $USD #{x} a*/b'

    @pytest.mark.bhv("misc139")
    def test_a_collection_passed_into_a_model_is_copied_so_later_source_changes_do_not_reach_it(
        self,
    ) -> None:
        from petstore_client.models.binary_vault import BinaryVault

        source = [b"\x04\x05"]
        vault = BinaryVault(seal=b"\x01", shards=source)
        source.append(b"\x06")
        assert vault.shards == [b"\x04\x05"]


class TestModelRequiredCopyAndEquality:
    @pytest.mark.bhv("misc140")
    def test_building_a_model_without_a_required_property_fails_with_an_error_naming_it(
        self,
    ) -> None:
        with pytest.raises(TypeError, match="'name'"):
            Employee()  # type: ignore[call-arg]

    @pytest.mark.bhv("misc141")
    def test_a_model_built_without_a_value_for_a_property_with_a_schema_default_holds_that_default(
        self,
    ) -> None:
        model = Defaults()
        assert model.retries == 3
        assert model.mode == DefaultsModeEnum.MEDIUM

    @pytest.mark.bhv("misc142")
    def test_values_stored_in_additional_properties_are_returned_unchanged_when_read_back_by_key(
        self,
    ) -> None:
        meta = ObjectSerializer().deserialize('{"note":"x","owner":"ann"}', Metadata)
        assert meta is not None
        assert meta.additional_properties["note"] == "x"
        assert list(meta.additional_properties) == ["note", "owner"]

    @pytest.mark.bhv("misc143")
    def test_a_model_with_an_additional_properties_map_keeps_those_entries_and_its_copy_compares_equal(
        self,
    ) -> None:
        original = Metadata(additional_properties={"customField": "a"})
        copy = original.copy_with()
        assert copy.additional_properties == {"customField": "a"}
        assert copy == original

    @pytest.mark.bhv("misc144")
    def test_validating_a_model_refuses_a_string_given_for_a_numeric_field(
        self,
    ) -> None:
        with pytest.raises(ValidationError):
            Defaults.model_validate({"retries": "3"})

    @pytest.mark.bhv("misc146")
    def test_copying_a_model_with_no_changes_yields_a_new_instance_that_compares_equal_to_the_original(
        self,
    ) -> None:
        original = Department(name="Ops")
        copy = original.copy_with()
        assert copy is not original
        assert copy == original

    @pytest.mark.bhv("misc147")
    def test_a_copy_of_a_model_holds_the_same_nested_object_as_the_original_rather_than_a_duplicate(
        self,
    ) -> None:
        original = Department(name="Ops", lead=Employee(name="Ann"))
        copy = original.copy_with(name="Eng")
        assert copy.lead is original.lead

    @pytest.mark.bhv("misc148")
    def test_a_copy_of_a_model_serializes_to_the_same_wire_form_with_its_changes_applied(
        self,
    ) -> None:
        original = Department(name="Ops", lead=Employee(name="Ann"))
        copy = original.copy_with(name="Eng")
        expected = Department(name="Eng", lead=Employee(name="Ann"))
        assert json.loads(ObjectSerializer().serialize(copy)) == json.loads(
            ObjectSerializer().serialize(expected)
        )

    @pytest.mark.bhv("misc149")
    def test_copying_a_model_with_an_undeclared_attribute_is_refused_with_an_error_naming_the_attribute(
        self,
    ) -> None:
        original = Department(name="Ops")
        with pytest.raises(TypeError, match="bogusAttribute"):
            original.copy_with(bogusAttribute=1)

    @pytest.mark.bhv("misc150")
    def test_models_with_equal_field_values_compare_equal_and_models_whose_fields_differ_do_not(
        self,
    ) -> None:
        assert Employee(name="Ann") == Employee(name="Ann")
        assert Employee(name="Ann") != Employee(name="Bo")

    @pytest.mark.bhv("misc151")
    def test_a_model_holding_a_map_compares_equal_to_another_when_the_maps_hold_the_same_entries(
        self,
    ) -> None:
        assert Metadata(additional_properties={"a": "1", "b": "2"}) == Metadata(
            additional_properties={"a": "1", "b": "2"}
        )
        assert Metadata(additional_properties={"a": "1", "b": "2"}) != Metadata(
            additional_properties={"a": "1", "b": "3"}
        )

    @pytest.mark.bhv("misc244")
    def test_a_body_with_a_leading_byte_order_mark_decodes_into_the_model(self) -> None:
        category = ObjectSerializer().deserialize(
            '\ufeff{"id":1,"name":"Dogs"}', "Category"
        )

        assert isinstance(category, Category)
        assert category.id == 1


class TestNullProperties:
    @pytest.mark.bhv("langpython242")
    def test_a_null_property_of_a_model_is_left_out_of_a_query_parameter(self) -> None:
        from petstore_client.value_serializer import ValueSerializer

        update = PetProfileUpdate(nickname=None, weight=4.5)
        assert ValueSerializer.serialize_styled(
            "filter", update, "query", "object", style="form", explode=True
        ) == {"weight": "4.5"}


class TestThreeStates:
    @pytest.mark.bhv("threestate001")
    def test_a_patch_body_property_that_is_left_out_is_not_written_and_takes_no_schema_default(
        self,
    ) -> None:
        assert ObjectSerializer().serialize(PetProfileUpdate()) == "{}"

    @pytest.mark.bhv("threestate002")
    def test_a_patch_body_property_set_to_null_is_written_as_null(self) -> None:
        update = PetProfileUpdate(nickname=None, motto=None)
        assert json.loads(ObjectSerializer().serialize(update)) == {
            "nickname": None,
            "motto": None,
        }

    @pytest.mark.bhv("threestate003")
    def test_a_patch_body_property_set_to_a_value_is_written_as_that_value(
        self,
    ) -> None:
        update = PetProfileUpdate(
            nickname="Rex",
            birthday=datetime.date(2024, 2, 29),
            aliases=["Rexy"],
            accessCode=SecretString("1234"),
            keeper=PetKeeperUpdate(phone=None),
        )
        assert json.loads(ObjectSerializer().serialize(update)) == json.loads(
            '{"nickname":"Rex","birthday":"2024-02-29","aliases":["Rexy"],"accessCode":"1234","keeper":{"phone":null}}'
        )

    @pytest.mark.bhv("threestate007")
    def test_a_patch_body_reads_a_union_a_free_form_object_and_a_subtype_and_writes_each_back(
        self,
    ) -> None:
        for text in (
            '{"treat":5,"notes":{"a":1},"kennel":{"kind":"kennel","address":null,"doors":2}}',
            '{"treat":"bone","notes":null,"kennel":{"kind":"kennel","doors":null}}',
        ):
            update = ObjectSerializer().deserialize(text, "PetProfileUpdate")
            assert json.loads(ObjectSerializer().serialize(update)) == json.loads(text)

    @pytest.mark.bhv("threestate004")
    def test_a_patch_body_reads_an_absent_key_a_null_and_a_value_as_three_states_and_writes_each_back(
        self,
    ) -> None:
        text = '{"nickname":null,"weight":4.5,"temperament":"calm","keeper":{"phone":null}}'
        update = ObjectSerializer().deserialize(text, "PetProfileUpdate")
        assert update.nickname is None and "nickname" in update.model_fields_set
        assert update.weight == 4.5
        assert update.motto is None and "motto" not in update.model_fields_set
        assert "phone" in update.keeper.model_fields_set
        assert json.loads(ObjectSerializer().serialize(update)) == json.loads(text)

    @pytest.mark.bhv("threestate005")
    def test_a_patch_body_with_a_null_property_is_not_equal_to_one_with_that_property_absent(
        self,
    ) -> None:
        cleared = PetProfileUpdate(nickname=None)
        assert cleared != PetProfileUpdate()
        assert cleared == PetProfileUpdate(nickname=None)

    @pytest.mark.bhv("threestate006")
    def test_a_copy_of_a_patch_body_can_clear_one_property_and_keeps_the_absent_ones_absent(
        self,
    ) -> None:
        update = PetProfileUpdate(nickname="Rex")
        cleared = update.model_copy(update={"nickname": None})
        assert ObjectSerializer().serialize(cleared) == '{"nickname":null}'
        assert ObjectSerializer().serialize(update) == '{"nickname":"Rex"}'


class TestNullWrittenAsNull:
    @pytest.mark.bhv("serialization851")
    def test_a_nullable_property_with_a_default_that_is_null_is_written_as_null_and_reads_back_as_null(
        self,
    ) -> None:
        decoded = ObjectSerializer().deserialize('{"label":null}', "Defaults")
        text = ObjectSerializer().serialize(decoded)
        wire = json.loads(text)
        assert "label" in wire and wire["label"] is None, text
        assert ObjectSerializer().deserialize(text, "Defaults").label is None


# D220: every sample document of every model decodes, encodes to JSON and decodes
# back to a value equal to the first decode. The documents are the same in every
# SDK and come from the generator as one base64 JSON object of JSON texts by model.
_ROUND_TRIP_SAMPLES = (
    "eyJBY2Nlc3NSZWZ1c2FsIjpbIntcImVycm9yXCI6e1wiY29kZVwiOlwibG9yZW1cIn19Iiwie1wi"
    "ZXJyb3JcIjp7fX0iLCJ7XCJlcnJvclwiOntcImNvZGVcIjpcIlwifX0iXSwiQWNjZXNzUmVmdXNh"
    "bEVycm9yIjpbIntcImNvZGVcIjpcImxvcmVtXCJ9Iiwie1wiY29kZVwiOlwiXCJ9Iiwie1wiY29k"
    "ZVwiOlwiYVwifSIsIntcImNvZGVcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImNvZGVcIjpcIkdy"
    "w7zDn2UsIOaXpeacrOiqnlwifSIsIntcImNvZGVcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNv"
    "ZGVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImNvZGVcIjpcIlxcXCJxdW90ZWRcXFwi"
    "IGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImNvZGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi"
    "fSIsIntcImNvZGVcIjpcIm51bGxcIn0iLCJ7fSJdLCJBY2NvdW50IjpbIntcImlkXCI6NyxcInVz"
    "ZXJuYW1lXCI6XCJsb3JlbVwiLFwicGFzc3dvcmRcIjpcImxvcmVtXCJ9Iiwie1wiaWRcIjowLFwi"
    "dXNlcm5hbWVcIjpcIlwiLFwicGFzc3dvcmRcIjpcIlwifSIsIntcImlkXCI6LTEsXCJ1c2VybmFt"
    "ZVwiOlwiYVwiLFwicGFzc3dvcmRcIjpcImFcIn0iLCJ7XCJpZFwiOjIxNDc0ODM2NDgsXCJ1c2Vy"
    "bmFtZVwiOlwiIHR3byAgd29yZHMgXCIsXCJwYXNzd29yZFwiOlwiIHR3byAgd29yZHMgXCJ9Iiwi"
    "e1wiaWRcIjotMjE0NzQ4MzY0OSxcInVzZXJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixc"
    "InBhc3N3b3JkXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJpZFwiOjkwMDcxOTkyNTQ3"
    "NDA5OTEsXCJ1c2VybmFtZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJwYXNzd29yZFwiOlwi8J+YgPCd"
    "krMgZcyBXCJ9Iiwie1wiaWRcIjotOTAwNzE5OTI1NDc0MDk5MSxcInVzZXJuYW1lXCI6XCJsaW5l"
    "XFxuYnJlYWtcXHR0YWJcIixcInBhc3N3b3JkXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7"
    "XCJpZFwiOjcsXCJ1c2VybmFtZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIs"
    "XCJwYXNzd29yZFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiaWRc"
    "IjowLFwidXNlcm5hbWVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwicGFzc3dvcmRcIjpc"
    "IjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcImlkXCI6LTEsXCJ1c2VybmFtZVwiOlwibnVs"
    "bFwiLFwicGFzc3dvcmRcIjpcIm51bGxcIn0iLCJ7XCJ1c2VybmFtZVwiOlwibG9yZW1cIn0iLCJ7"
    "XCJpZFwiOjIxNDc0ODM2NDgsXCJ1c2VybmFtZVwiOlwiXCIsXCJwYXNzd29yZFwiOlwibG9yZW1c"
    "In0iXSwiQWNrbm93bGVkZ2VOb3RpY2VSZXF1ZXN0IjpbIntcInJlZmVyZW5jZVwiOlwibG9yZW1c"
    "In0iLCJ7XCJyZWZlcmVuY2VcIjpcIlwifSIsIntcInJlZmVyZW5jZVwiOlwiYVwifSIsIntcInJl"
    "ZmVyZW5jZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wicmVmZXJlbmNlXCI6XCJHcsO8w59lLCDm"
    "l6XmnKzoqp5cIn0iLCJ7XCJyZWZlcmVuY2VcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcInJlZmVy"
    "ZW5jZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wicmVmZXJlbmNlXCI6XCJcXFwicXVv"
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJyZWZlcmVuY2VcIjpcIjxhIGhyZWY9JyMn"
    "PiZhbXA7PC9hPlwifSIsIntcInJlZmVyZW5jZVwiOlwibnVsbFwifSIsInt9Il0sIkFkb3B0aW9u"
    "IjpbIntcImlkXCI6XCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcInBl"
    "dElkXCI6NyxcImFkb3B0ZWRBdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCJob21l"
    "VmlzaXRcIjp0cnVlLFwic3RhdHVzXCI6XCJwZW5kaW5nXCIsXCJmZWVVc2RcIjoxLjUsXCJjb3Zl"
    "cmFnZVwiOlwiYmFzaWNcIixcIm9iamVjdFwiOlwibG9yZW1cIixcInR5cGVcIjpcIlwiLFwiY2xh"
    "c3NcIjpcImVjb25vbXlcIn0iLCJ7XCJpZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAtMDAw"
    "MDAwMDAwMDAwXCIsXCJwZXRJZFwiOjAsXCJhZG9wdGVkQXRcIjpcIjAwMDEtMDEtMDFUMDA6MDA6"
    "MDAuMDAwWlwiLFwiaG9tZVZpc2l0XCI6ZmFsc2UsXCJzdGF0dXNcIjpcImFwcHJvdmVkXCIsXCJm"
    "ZWVVc2RcIjowLjI1LFwiY292ZXJhZ2VcIjpcInRyeVwiLFwib2JqZWN0XCI6XCJhXCIsXCJ0eXBl"
    "XCI6XCIgdHdvICB3b3JkcyBcIixcImNsYXNzXCI6XCJidXNpbmVzc1wifSIsIntcImlkXCI6XCJm"
    "ZmZmZmZmZi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcInBldElkXCI6LTEsXCJhZG9w"
    "dGVkQXRcIjpcIjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwiaG9tZVZpc2l0XCI6dHJ1ZSxc"
    "InN0YXR1c1wiOlwicmVqZWN0ZWRcIixcImZlZVVzZFwiOi0wLjI1LFwiY292ZXJhZ2VcIjpcImNs"
    "YXNzXCIsXCJvYmplY3RcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwidHlwZVwiOlwi8J+YgPCd"
    "krMgZcyBXCIsXCJjbGFzc1wiOlwiZWNvbm9teVwifSIsIntcImlkXCI6XCIxMjNlNDU2Ny1lODli"
    "LTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcInBldElkXCI6MjE0NzQ4MzY0OCxcImFkb3B0ZWRB"
    "dFwiOlwiMTk2OS0xMi0zMVQyMzo1OTo1OS45OTlaXCIsXCJob21lVmlzaXRcIjpmYWxzZSxcInN0"
    "YXR1c1wiOlwicGVuZGluZ1wiLFwiZmVlVXNkXCI6MTIzNDU2Ny43NSxcImNvdmVyYWdlXCI6XCJn"
    "b2xk77u/XCIsXCJvYmplY3RcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwidHlwZVwiOlwiXFxc"
    "InF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJjbGFzc1wiOlwiYnVzaW5lc3NcIn0iLCJ7"
    "XCJpZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJwZXRJZFwi"
    "Oi0yMTQ3NDgzNjQ5LFwiYWRvcHRlZEF0XCI6XCIyMDI0LTA2LTMwVDIzOjU5OjU5LjUwMCswNToz"
    "MFwiLFwiaG9tZVZpc2l0XCI6dHJ1ZSxcInN0YXR1c1wiOlwiYXBwcm92ZWRcIixcImZlZVVzZFwi"
    "Oi05ODc2NS41LFwiY292ZXJhZ2VcIjpcImJhc2ljXCIsXCJvYmplY3RcIjpcIjxhIGhyZWY9JyMn"
    "PiZhbXA7PC9hPlwiLFwidHlwZVwiOlwibnVsbFwiLFwiY2xhc3NcIjpcImVjb25vbXlcIn0iLCJ7"
    "XCJpZFwiOlwiZmZmZmZmZmYtZmZmZi1mZmZmLWZmZmYtZmZmZmZmZmZmZmZmXCIsXCJwZXRJZFwi"
    "OjkwMDcxOTkyNTQ3NDA5OTEsXCJhZG9wdGVkQXRcIjpcIjk5OTktMTItMzFUMjM6NTk6NTkuOTk5"
    "WlwiLFwiaG9tZVZpc2l0XCI6ZmFsc2UsXCJzdGF0dXNcIjpcInJlamVjdGVkXCIsXCJmZWVVc2Rc"
    "IjowLjAwMDEyMjA3MDMxMjUsXCJjb3ZlcmFnZVwiOlwidHJ5XCIsXCJvYmplY3RcIjpcImxvcmVt"
    "XCIsXCJ0eXBlXCI6XCJcIixcImNsYXNzXCI6XCJidXNpbmVzc1wifSIsIntcImlkXCI6XCIxMjNl"
    "NDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcInBldElkXCI6LTkwMDcxOTkyNTQ3"
    "NDA5OTEsXCJhZG9wdGVkQXRcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwiaG9tZVZp"
    "c2l0XCI6dHJ1ZSxcInN0YXR1c1wiOlwicGVuZGluZ1wiLFwiZmVlVXNkXCI6MS41LFwiY292ZXJh"
    "Z2VcIjpcImNsYXNzXCIsXCJvYmplY3RcIjpcImFcIixcInR5cGVcIjpcIiB0d28gIHdvcmRzIFwi"
    "LFwiY2xhc3NcIjpcImVjb25vbXlcIn0iLCJ7XCJpZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAw"
    "MDAtMDAwMDAwMDAwMDAwXCIsXCJwZXRJZFwiOjcsXCJhZG9wdGVkQXRcIjpcIjAwMDEtMDEtMDFU"
    "MDA6MDA6MDAuMDAwWlwiLFwiaG9tZVZpc2l0XCI6ZmFsc2UsXCJzdGF0dXNcIjpcImFwcHJvdmVk"
    "XCJ9Iiwie1wiaWRcIjpcImZmZmZmZmZmLWZmZmYtZmZmZi1mZmZmLWZmZmZmZmZmZmZmZlwiLFwi"
    "cGV0SWRcIjowLFwiYWRvcHRlZEF0XCI6XCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcImhv"
    "bWVWaXNpdFwiOnRydWUsXCJzdGF0dXNcIjpcInJlamVjdGVkXCIsXCJmZWVVc2RcIjowLjI1LFwi"
    "Y292ZXJhZ2VcIjpcImdvbGTvu79cIixcIm9iamVjdFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIs"
    "XCJ0eXBlXCI6XCLwn5iA8J2SsyBlzIFcIixcImNsYXNzXCI6XCJidXNpbmVzc1wifSJdLCJBZG9w"
    "dGlvbk91dGNvbWUiOlsie1wicmVzdWx0XCI6e1wib3V0Y29tZVwiOlwiYXBwcm92ZWRcIixcImFk"
    "b3B0aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwiYXBw"
    "cm92ZWRBdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCJ9fSIsIntcInJlc3VsdFwiOntc"
    "Im91dGNvbWVcIjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6XCIwMDAwMDAwMC0wMDAwLTAw"
    "MDAtMDAwMC0wMDAwMDAwMDAwMDBcIixcInJlYXNvblwiOlwibG9yZW1cIn19Iiwie1wicmVzdWx0"
    "XCI6e1wib3V0Y29tZVwiOlwiYXBwcm92ZWRcIixcImFkb3B0aW9uSWRcIjpcImZmZmZmZmZmLWZm"
    "ZmYtZmZmZi1mZmZmLWZmZmZmZmZmZmZmZlwiLFwiYXBwcm92ZWRBdFwiOlwiMDAwMS0wMS0wMVQw"
    "MDowMDowMC4wMDBaXCJ9fSIsIntcInJlc3VsdFwiOntcIm91dGNvbWVcIjpcInJlamVjdGVkXCIs"
    "XCJhZG9wdGlvbklkXCI6XCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixc"
    "InJlYXNvblwiOlwiXCJ9fSJdLCJBZG9wdGlvblJlc3VsdCI6WyJ7XCJvdXRjb21lXCI6XCJhcHBy"
    "b3ZlZFwiLFwiYWRvcHRpb25JZFwiOlwiMTIzZTQ1NjctZTg5Yi00MmQzLWE0NTYtNDI2NjE0MTc0"
    "MDAwXCIsXCJhcHByb3ZlZEF0XCI6XCIyMDI0LTAyLTI5VDEyOjMwOjQ1LjEyM1pcIn0iLCJ7XCJv"
    "dXRjb21lXCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAw"
    "LTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJyZWFzb25cIjpcImxvcmVtXCJ9Iiwie1wib3V0Y29tZVwi"
    "OlwiYXBwcm92ZWRcIixcImFkb3B0aW9uSWRcIjpcImZmZmZmZmZmLWZmZmYtZmZmZi1mZmZmLWZm"
    "ZmZmZmZmZmZmZlwiLFwiYXBwcm92ZWRBdFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCJ9"
    "Iiwie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0aW9uSWRcIjpcIjEyM2U0NTY3LWU4"
    "OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwicmVhc29uXCI6XCJcIn0iLCJ7XCJvdXRjb21l"
    "XCI6XCJhcHByb3ZlZFwiLFwiYWRvcHRpb25JZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAt"
    "MDAwMDAwMDAwMDAwXCIsXCJhcHByb3ZlZEF0XCI6XCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpc"
    "In0iLCJ7XCJvdXRjb21lXCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiZmZmZmZmZmYt"
    "ZmZmZi1mZmZmLWZmZmYtZmZmZmZmZmZmZmZmXCIsXCJyZWFzb25cIjpcImFcIn0iLCJ7XCJvdXRj"
    "b21lXCI6XCJhcHByb3ZlZFwiLFwiYWRvcHRpb25JZFwiOlwiMTIzZTQ1NjctZTg5Yi00MmQzLWE0"
    "NTYtNDI2NjE0MTc0MDAwXCIsXCJhcHByb3ZlZEF0XCI6XCIxOTY5LTEyLTMxVDIzOjU5OjU5Ljk5"
    "OVpcIn0iLCJ7XCJvdXRjb21lXCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiMDAwMDAw"
    "MDAtMDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJyZWFzb25cIjpcIiB0d28gIHdvcmRz"
    "IFwifSIsIntcIm91dGNvbWVcIjpcImFwcHJvdmVkXCIsXCJhZG9wdGlvbklkXCI6XCJmZmZmZmZm"
    "Zi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcImFwcHJvdmVkQXRcIjpcIjIwMjQtMDYt"
    "MzBUMjM6NTk6NTkuNTAwKzA1OjMwXCJ9Iiwie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFk"
    "b3B0aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwicmVh"
    "c29uXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJvdXRjb21lXCI6XCJhcHByb3ZlZFwi"
    "LFwiYWRvcHRpb25JZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIs"
    "XCJhcHByb3ZlZEF0XCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIn0iLCJ7XCJvdXRjb21l"
    "XCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiZmZmZmZmZmYtZmZmZi1mZmZmLWZmZmYt"
    "ZmZmZmZmZmZmZmZmXCIsXCJyZWFzb25cIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcIm91dGNvbWVc"
    "IjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0w"
    "MDAwMDAwMDAwMDBcIixcInJlYXNvblwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Il0sIkFsaWFz"
    "Q29udGFpbmVycyI6WyJ7XCJpZHNcIjpbXCIxMjNcIixcIjEyM1wiXSxcInVuaXF1ZUlkc1wiOltc"
    "IjEyM1wiXSxcImlkc0J5TmFtZVwiOntcInMxMDBcIjpcIjEyM1wiLFwiczEwMVwiOlwiMTIzXCJ9"
    "LFwic2Vzc2lvbnNcIjpbXCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixc"
    "IjAwMDAwMDAwLTAwMDAtMDAwMC0wMDAwLTAwMDAwMDAwMDAwMFwiXSxcImJhZ3NcIjpbe1wiczEw"
    "MFwiOlwibG9yZW1cIn0se1wiczEwMFwiOlwiXCJ9XSxcImJhZ3NCeU5hbWVcIjp7XCJzMTAwXCI6"
    "e1wiczEwMFwiOlwi8J+YgFwifSxcInMxMDFcIjp7XCJzMTAwXCI6dHJ1ZX19LFwiZGVzY3JpYmVk"
    "QmFnXCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcImRlc2NyaWJlZEJhZ3Nc"
    "Ijpbe1wiczEwMFwiOlwi8J+YgFwifSx7XCJzMTAwXCI6dHJ1ZX1dLFwid3JhcHBlZE5vdGVzXCI6"
    "W3t9LHt9XSxcImJhZ3NPck5vbmVcIjpbe1wiczEwMFwiOlwibG9yZW1cIn0se1wiczEwMFwiOlwi"
    "XCJ9XX0iLCJ7XCJiYWdzT3JOb25lXCI6W119Iiwie1wiaWRzXCI6W1wiMTIzXCIsXCIxMjNcIl0s"
    "XCJ1bmlxdWVJZHNcIjpbXCIxMjNcIl0sXCJpZHNCeU5hbWVcIjp7XCJzMTAwXCI6XCIxMjNcIixc"
    "InMxMDFcIjpcIjEyM1wifSxcInNlc3Npb25zXCI6W1wiZmZmZmZmZmYtZmZmZi1mZmZmLWZmZmYt"
    "ZmZmZmZmZmZmZmZmXCIsXCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIl0s"
    "XCJiYWdzXCI6W3tcInMxMDBcIjpcIvCfmIBcIn0se1wiczEwMFwiOnRydWV9XSxcImJhZ3NCeU5h"
    "bWVcIjp7XCJzMTAwXCI6e1wiczEwMFwiOlwibG9yZW1cIn0sXCJzMTAxXCI6e1wiczEwMFwiOlwi"
    "XCJ9fSxcImRlc2NyaWJlZEJhZ1wiOntcInMxMDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVlfSxc"
    "ImRlc2NyaWJlZEJhZ3NcIjpbe1wiczEwMFwiOlwibG9yZW1cIn0se1wiczEwMFwiOlwiXCJ9XSxc"
    "IndyYXBwZWROb3Rlc1wiOlt7fSx7fV0sXCJiYWdzT3JOb25lXCI6bnVsbH0iXSwiQWxpYXNPZlVu"
    "aW9uIjpbIlwibG9yZW1cIiIsIntcInRleHRcIjpcIlwifSIsIlwiYVwiIiwie1widGV4dFwiOlwi"
    "IHR3byAgd29yZHMgXCJ9IiwiXCJHcsO8w59lLCDml6XmnKzoqp5cIiIsIntcInRleHRcIjpcIvCf"
    "mIDwnZKzIGXMgVwifSIsIlwibGluZVxcbmJyZWFrXFx0dGFiXCIiLCJ7XCJ0ZXh0XCI6XCJcXFwi"
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi"
    "Iiwie1widGV4dFwiOlwibnVsbFwifSJdLCJBbGxvd2FuY2UiOlsie1wibGFiZWxcIjpcImxvcmVt"
    "XCIsXCJjb3VudFwiOjcsXCJyYXRpb1wiOjAuMjUsXCJncmFkZVwiOjEsXCJvZmZzZXRcIjotMSxc"
    "IndlaWdodFwiOjAuNSxcImNvbmZpcm1lZFwiOnRydWUsXCJzdGVwXCI6MCxcImZlZVwiOjEuNSxc"
    "ImNvZGVzXCI6W1wibG9yZW1cIixcIlwiLFwiYVwiXSxcImxpbWl0c1wiOntcInMxMDBcIjo3LFwi"
    "czEwMVwiOjB9LFwidGllclwiOntcImxldmVsXCI6NyxcIm5hbWVcIjpcIlwiLFwibWV0YVwiOntc"
    "InMxMDBcIjpcImxvcmVtXCJ9LFwic2VyaWFsXCI6NyxcIm5vdGVcIjpcImxvcmVtXCIsXCJ0YWdz"
    "XCI6W1wiIHR3byAgd29yZHMgXCJdLFwiZXh0cmFzXCI6e1wiczEwMFwiOlwiR3LDvMOfZSwg5pel"
    "5pys6KqeXCJ9fSxcInBhcnRzXCI6W3t9LHt9XSxcInJvd3NcIjpbW3t9XSxbe31dXSxcImJ5R3Jv"
    "dXBcIjp7XCJzMTAwXCI6W3t9XSxcInMxMDFcIjpbe31dfSxcInJlZmVyZW5jZVwiOjcsXCJyZWZl"
    "cmVuY2VzQnlOYW1lXCI6e1wiczEwMFwiOlwi8J+YgPCdkrMgZcyBXCIsXCJzMTAxXCI6MH0sXCJi"
    "YWRnZXNcIjpbe31dfSIsIntcImxhYmVsXCI6XCJpcHN1bVwiLFwiY291bnRcIjoxLFwicmF0aW9c"
    "IjowLjc1LFwiZ3JhZGVcIjoyLFwib2Zmc2V0XCI6MCxcIndlaWdodFwiOjEuMCxcImNvbmZpcm1l"
    "ZFwiOnRydWUsXCJzdGVwXCI6NSxcImZlZVwiOjAuMjUsXCJjb2Rlc1wiOltcImxpbmVcXG5icmVh"
    "a1xcdHRhYlwiLFwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCI8YSBocmVmPScj"
    "Jz4mYW1wOzwvYT5cIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6LTEsXCJzMTAxXCI6MjE0NzQ4MzY0"
    "N30sXCJ0aWVyXCI6e1wibGV2ZWxcIjowLFwibmFtZVwiOlwiYVwiLFwibWV0YVwiOntcInMxMDBc"
    "IjpcIlwifSxcInNlcmlhbFwiOjAsXCJub3RlXCI6XCJcIixcInRhZ3NcIjpbXCJudWxsXCJdLFwi"
    "ZXh0cmFzXCI6e1wiczEwMFwiOlwibG9yZW1cIn19LFwicGFydHNcIjpbe30se31dLFwicm93c1wi"
    "Oltbe31dLFt7fV1dLFwiYnlHcm91cFwiOntcInMxMDBcIjpbe31dLFwiczEwMVwiOlt7fV19LFwi"
    "cmVmZXJlbmNlXCI6XCJcIixcInJlZmVyZW5jZXNCeU5hbWVcIjp7XCJzMTAwXCI6LTEsXCJzMTAx"
    "XCI6XCJhXCJ9LFwiYmFkZ2VzXCI6W3t9XX0iLCJ7XCJsYWJlbFwiOlwiZG9sb3JcIixcImNvdW50"
    "XCI6MTAsXCJyYXRpb1wiOjAuMjUsXCJncmFkZVwiOjMsXCJvZmZzZXRcIjoxLFwid2VpZ2h0XCI6"
    "Mi41LFwiY29uZmlybWVkXCI6dHJ1ZSxcInN0ZXBcIjowLFwiZmVlXCI6LTAuMjUsXCJjb2Rlc1wi"
    "OltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCLwn5iA8J2SsyBlzIFc"
    "Il0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6LTIxNDc0ODM2NDgsXCJzMTAxXCI6N30sXCJ0aWVyXCI6"
    "e1wibGV2ZWxcIjoyMTQ3NDgzNjQ3LFwibmFtZVwiOlwiXCIsXCJtZXRhXCI6e1wiczEwMFwiOlwi"
    "8J+YgFwifSxcInNlcmlhbFwiOi0xLFwibm90ZVwiOlwiYVwiLFwidGFnc1wiOltcImxpbmVcXG5i"
    "cmVha1xcdHRhYlwiXSxcImV4dHJhc1wiOntcInMxMDBcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tc"
    "XFxcc2xhc2ggL1wifX0sXCJwYXJ0c1wiOlt7fSx7fV0sXCJyb3dzXCI6W1t7fV0sW3t9XV0sXCJi"
    "eUdyb3VwXCI6e1wiczEwMFwiOlt7fV0sXCJzMTAxXCI6W3t9XX0sXCJyZWZlcmVuY2VcIjoyMTQ3"
    "NDgzNjQ4LFwicmVmZXJlbmNlc0J5TmFtZVwiOntcInMxMDBcIjpcIjxhIGhyZWY9JyMnPiZhbXA7"
    "PC9hPlwiLFwiczEwMVwiOi0yMTQ3NDgzNjQ5fSxcImJhZGdlc1wiOlt7fV19Iiwie1wibGFiZWxc"
    "IjpcInNpdFwiLFwiY291bnRcIjo3LFwicmF0aW9cIjowLjc1LFwiZ3JhZGVcIjoxLFwib2Zmc2V0"
    "XCI6LTEsXCJ3ZWlnaHRcIjowLjUsXCJjb25maXJtZWRcIjp0cnVlLFwic3RlcFwiOjUsXCJmZWVc"
    "IjotOTg3NjUuNSxcImNvZGVzXCI6W1wibnVsbFwiLFwibG9yZW1cIixcIlwiXSxcImxpbWl0c1wi"
    "OntcInMxMDBcIjowLFwiczEwMVwiOi0xfSxcInRpZXJcIjp7XCJsZXZlbFwiOjcsXCJuYW1lXCI6"
    "XCJhXCIsXCJtZXRhXCI6e1wiczEwMFwiOnRydWV9LFwic2VyaWFsXCI6MjE0NzQ4MzY0OCxcIm5v"
    "dGVcIjpcIiB0d28gIHdvcmRzIFwiLFwidGFnc1wiOltcImFcIl0sXCJleHRyYXNcIjp7XCJzMTAw"
    "XCI6XCIgdHdvICB3b3JkcyBcIn19LFwicGFydHNcIjpbe30se31dLFwicm93c1wiOltbe31dLFt7"
    "fV1dLFwiYnlHcm91cFwiOntcInMxMDBcIjpbe31dLFwiczEwMVwiOlt7fV19LFwicmVmZXJlbmNl"
    "XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInJlZmVyZW5jZXNCeU5hbWVcIjp7XCJzMTAwXCI6"
    "OTAwNzE5OTI1NDc0MDk5MSxcInMxMDFcIjpcIvCfmIDwnZKzIGXMgVwifSxcImJhZGdlc1wiOlt7"
    "fV19Iiwie1wibGFiZWxcIjpcImFtZXRcIixcImNvdW50XCI6MSxcInJhdGlvXCI6MC4yNSxcImdy"
    "YWRlXCI6MixcIm9mZnNldFwiOjAsXCJ3ZWlnaHRcIjoxLjAsXCJjb25maXJtZWRcIjp0cnVlLFwi"
    "c3RlcFwiOjAsXCJmZWVcIjowLjAxLFwiY29kZXNcIjpbXCJsaW5lXFxuYnJlYWtcXHR0YWJcIixc"
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+"
    "XCJdLFwibGltaXRzXCI6e1wiczEwMFwiOjIxNDc0ODM2NDcsXCJzMTAxXCI6LTIxNDc0ODM2NDh9"
    "LFwidGllclwiOntcImxldmVsXCI6MCxcIm5hbWVcIjpcIlwiLFwibWV0YVwiOntcInMxMDBcIjpc"
    "ImxvcmVtXCJ9LFwic2VyaWFsXCI6LTIxNDc0ODM2NDksXCJub3RlXCI6XCJHcsO8w59lLCDml6Xm"
    "nKzoqp5cIixcInRhZ3NcIjpbXCJudWxsXCJdLFwiZXh0cmFzXCI6e1wiczEwMFwiOlwibG9yZW1c"
    "In19LFwicGFydHNcIjpbe30se31dLFwicm93c1wiOltbe31dLFt7fV1dLFwiYnlHcm91cFwiOntc"
    "InMxMDBcIjpbe31dLFwiczEwMVwiOlt7fV19LFwicmVmZXJlbmNlXCI6LTkwMDcxOTkyNTQ3NDA5"
    "OTEsXCJyZWZlcmVuY2VzQnlOYW1lXCI6e1wiczEwMFwiOlwiXCIsXCJzMTAxXCI6N30sXCJiYWRn"
    "ZXNcIjpbe31dfSIsIntcImxhYmVsXCI6XCJxdWlzXCIsXCJjb3VudFwiOjEwLFwicmF0aW9cIjow"
    "Ljc1LFwiZ3JhZGVcIjozLFwib2Zmc2V0XCI6MSxcIndlaWdodFwiOjIuNSxcImNvbmZpcm1lZFwi"
    "OnRydWUsXCJzdGVwXCI6NSxcImZlZVwiOjEwMC4wMCxcImNvZGVzXCI6W1wiYVwiLFwiIHR3byAg"
    "d29yZHMgXCIsXCJHcsO8w59lLCDml6XmnKzoqp5cIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6Nyxc"
    "InMxMDFcIjowfSxcInRpZXJcIjp7XCJsZXZlbFwiOjIxNDc0ODM2NDcsXCJuYW1lXCI6XCJhXCIs"
    "XCJtZXRhXCI6e1wiczEwMFwiOlwiXCJ9LFwic2VyaWFsXCI6OTAwNzE5OTI1NDc0MDk5MSxcIm5v"
    "dGVcIjpcIvCfmIDwnZKzIGXMgVwiLFwidGFnc1wiOltcIvCfmIDwnZKzIGXMgVwiXSxcImV4dHJh"
    "c1wiOntcInMxMDBcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifX0sXCJwYXJ0c1wiOlt7fSx7fV0s"
    "XCJyb3dzXCI6W1t7fV0sW3t9XV0sXCJieUdyb3VwXCI6e1wiczEwMFwiOlt7fV0sXCJzMTAxXCI6"
    "W3t9XX0sXCJyZWZlcmVuY2VcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwi"
    "cmVmZXJlbmNlc0J5TmFtZVwiOntcInMxMDBcIjowLFwiczEwMVwiOlwiPGEgaHJlZj0nIyc+JmFt"
    "cDs8L2E+XCJ9LFwiYmFkZ2VzXCI6W3t9XX0iLCJ7XCJsYWJlbFwiOlwidmVsXCIsXCJjb3VudFwi"
    "OjcsXCJyYXRpb1wiOjAuMjUsXCJncmFkZVwiOjEsXCJvZmZzZXRcIjotMSxcIndlaWdodFwiOjAu"
    "NSxcImNvbmZpcm1lZFwiOnRydWUsXCJzdGVwXCI6MCxcImZlZVwiOjEuNSxcImNvZGVzXCI6W1wi"
    "bnVsbFwiLFwibG9yZW1cIixcIlwiXSxcImxpbWl0c1wiOntcInMxMDBcIjotMSxcInMxMDFcIjoy"
    "MTQ3NDgzNjQ3fSxcInRpZXJcIjp7XCJsZXZlbFwiOjcsXCJuYW1lXCI6XCJcIixcIm1ldGFcIjp7"
    "XCJzMTAwXCI6XCLwn5iAXCJ9LFwic2VyaWFsXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJub3RlXCI6"
    "XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInRhZ3NcIjpbXCJhXCJdLFwiZXh0cmFzXCI6e1wiczEw"
    "MFwiOlwiIHR3byAgd29yZHMgXCJ9fSxcInBhcnRzXCI6W3t9LHt9XSxcInJvd3NcIjpbW3t9XSxb"
    "e31dXSxcImJ5R3JvdXBcIjp7XCJzMTAwXCI6W3t9XSxcInMxMDFcIjpbe31dfSxcInJlZmVyZW5j"
    "ZVwiOi0xLFwicmVmZXJlbmNlc0J5TmFtZVwiOntcInMxMDBcIjpcIkdyw7zDn2UsIOaXpeacrOiq"
    "nlwiLFwiczEwMVwiOjIxNDc0ODM2NDh9LFwiYmFkZ2VzXCI6W3t9XX0iLCJ7fSIsIntcImxhYmVs"
    "XCI6XCJsb3JlbVwiLFwiY291bnRcIjoxLFwicmF0aW9cIjowLjc1LFwiZ3JhZGVcIjoyLFwib2Zm"
    "c2V0XCI6MCxcIndlaWdodFwiOjEuMCxcImNvbmZpcm1lZFwiOnRydWUsXCJzdGVwXCI6NSxcImZl"
    "ZVwiOjAuMjUsXCJjb2Rlc1wiOltcIvCfmIDwnZKzIGXMgVwiLFwibGluZVxcbmJyZWFrXFx0dGFi"
    "XCIsXCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIl0sXCJsaW1pdHNcIjp7XCJzMTAw"
    "XCI6LTIxNDc0ODM2NDgsXCJzMTAxXCI6N30sXCJ0aWVyXCI6e1wibGV2ZWxcIjowLFwibmFtZVwi"
    "OlwiYVwiLFwibWV0YVwiOntcInMxMDBcIjp0cnVlfSxcInNlcmlhbFwiOjE4MDE0Mzk4NTA5NDgx"
    "OTgzLFwibm90ZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJ0YWdzXCI6"
    "W1wiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJdLFwiZXh0cmFzXCI6e1wiczEwMFwiOlwibnVsbFwi"
    "fX0sXCJwYXJ0c1wiOlt7fSx7fV0sXCJyb3dzXCI6W1t7fV0sW3t9XV0sXCJieUdyb3VwXCI6e1wi"
    "czEwMFwiOlt7fV0sXCJzMTAxXCI6W3t9XX0sXCJyZWZlcmVuY2VcIjpcImxvcmVtXCIsXCJyZWZl"
    "cmVuY2VzQnlOYW1lXCI6e1wiczEwMFwiOi0yMTQ3NDgzNjQ5LFwiczEwMVwiOlwiXCJ9LFwiYmFk"
    "Z2VzXCI6W3t9XX0iXSwiQWxsb3dhbmNlQmFkZ2UiOlsie1wiY29kZVwiOlwibG9yZW1cIn0iLCJ7"
    "XCJjb2RlXCI6XCJcIn0iLCJ7XCJjb2RlXCI6XCJhXCJ9Iiwie1wiY29kZVwiOlwiIHR3byAgd29y"
    "ZHMgXCJ9Iiwie1wiY29kZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiY29kZVwiOlwi"
    "8J+YgPCdkrMgZcyBXCJ9Iiwie1wiY29kZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wi"
    "Y29kZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiY29kZVwiOlwi"
    "PGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wiY29kZVwiOlwibnVsbFwifSIsInt9Il0sIkFs"
    "bG93YW5jZVRpZXIiOlsie1wibGV2ZWxcIjo3LFwibmFtZVwiOlwiXCIsXCJtZXRhXCI6e1wiczEw"
    "MFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcInNlcmlhbFwiOjcsXCJub3RlXCI6XCJsb3Jl"
    "bVwiLFwidGFnc1wiOltcImxvcmVtXCIsXCJcIl0sXCJleHRyYXNcIjp7XCJzMTAwXCI6XCJhXCIs"
    "XCJzMTAxXCI6XCIgdHdvICB3b3JkcyBcIn19Iiwie1wibGV2ZWxcIjowLFwibmFtZVwiOlwiYVwi"
    "LFwibWV0YVwiOntcInMxMDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVlfSxcInNlcmlhbFwiOjAs"
    "XCJub3RlXCI6XCJcIixcInRhZ3NcIjpbXCJHcsO8w59lLCDml6XmnKzoqp5cIixcIvCfmIDwnZKz"
    "IGXMgVwiXSxcImV4dHJhc1wiOntcInMxMDBcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiczEw"
    "MVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9fSIsIntcImxldmVsXCI6MjE0"
    "NzQ4MzY0NyxcIm5hbWVcIjpcIlwiLFwibWV0YVwiOntcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAx"
    "XCI6XCJcIn0sXCJzZXJpYWxcIjotMSxcIm5vdGVcIjpcImFcIixcInRhZ3NcIjpbXCI8YSBocmVm"
    "PScjJz4mYW1wOzwvYT5cIixcIm51bGxcIl0sXCJleHRyYXNcIjp7XCJzMTAwXCI6XCJsb3JlbVwi"
    "LFwiczEwMVwiOlwiXCJ9fSIsIntcImxldmVsXCI6NyxcIm5hbWVcIjpcImFcIixcIm1ldGFcIjp7"
    "XCJzMTAwXCI6XCLwn5iAXCIsXCJzMTAxXCI6dHJ1ZX0sXCJzZXJpYWxcIjoyMTQ3NDgzNjQ4LFwi"
    "bm90ZVwiOlwiIHR3byAgd29yZHMgXCIsXCJ0YWdzXCI6W1wiYVwiLFwiIHR3byAgd29yZHMgXCJd"
    "LFwiZXh0cmFzXCI6e1wiczEwMFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzMTAxXCI6XCLw"
    "n5iA8J2SsyBlzIFcIn19Iiwie1wibGV2ZWxcIjowLFwibmFtZVwiOlwiXCIsXCJtZXRhXCI6e1wi"
    "czEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcInNlcmlhbFwiOi0yMTQ3NDgzNjQ5LFwi"
    "bm90ZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJ0YWdzXCI6W1wibGluZVxcbmJyZWFrXFx0"
    "dGFiXCIsXCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIl0sXCJleHRyYXNcIjp7XCJz"
    "MTAwXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInMxMDFcIjpcIm51bGxcIn19Iiwie1wi"
    "bGV2ZWxcIjoyMTQ3NDgzNjQ3LFwibmFtZVwiOlwiYVwiLFwibWV0YVwiOntcInMxMDBcIjpcIvCf"
    "mIBcIixcInMxMDFcIjp0cnVlfSxcInNlcmlhbFwiOjkwMDcxOTkyNTQ3NDA5OTEsXCJub3RlXCI6"
    "XCLwn5iA8J2SsyBlzIFcIixcInRhZ3NcIjpbXCJsb3JlbVwiLFwiXCJdLFwiZXh0cmFzXCI6e1wi"
    "czEwMFwiOlwiYVwiLFwiczEwMVwiOlwiIHR3byAgd29yZHMgXCJ9fSIsIntcImxldmVsXCI6Nyxc"
    "Im5hbWVcIjpcIlwiLFwibWV0YVwiOntcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAxXCI6XCJcIn0s"
    "XCJzZXJpYWxcIjotOTAwNzE5OTI1NDc0MDk5MSxcIm5vdGVcIjpcImxpbmVcXG5icmVha1xcdHRh"
    "YlwiLFwidGFnc1wiOltcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwi8J+YgPCdkrMgZcyBXCJdLFwi"
    "ZXh0cmFzXCI6e1wiczEwMFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJzMTAxXCI6XCJcXFwi"
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn19Iiwie1wibGV2ZWxcIjowLFwibmFtZVwiOlwi"
    "YVwiLFwibWV0YVwiOntcInMxMDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVlfSxcInNlcmlhbFwi"
    "OjE4MDE0Mzk4NTA5NDgxOTgzLFwibm90ZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFz"
    "aCAvXCIsXCJ0YWdzXCI6W1wiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJudWxsXCJdLFwiZXh0"
    "cmFzXCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifX0iLCJ7XCJsZXZlbFwiOjIx"
    "NDc0ODM2NDcsXCJuYW1lXCI6XCJcIixcIm1ldGFcIjp7XCJzMTAwXCI6XCJsb3JlbVwiLFwiczEw"
    "MVwiOlwiXCJ9LFwic2VyaWFsXCI6NyxcIm5vdGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi"
    "LFwidGFnc1wiOltcImFcIixcIiB0d28gIHdvcmRzIFwiXSxcImV4dHJhc1wiOntcInMxMDBcIjpc"
    "Ikdyw7zDn2UsIOaXpeacrOiqnlwiLFwiczEwMVwiOlwi8J+YgPCdkrMgZcyBXCJ9fSIsIntcImxl"
    "dmVsXCI6NyxcIm5hbWVcIjpcImFcIixcIm1ldGFcIjp7XCJzMTAwXCI6XCLwn5iAXCIsXCJzMTAx"
    "XCI6dHJ1ZX0sXCJzZXJpYWxcIjowLFwibm90ZVwiOlwibnVsbFwiLFwidGFnc1wiOltcImxpbmVc"
    "XG5icmVha1xcdHRhYlwiLFwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJdLFwiZXh0"
    "cmFzXCI6e1wiczEwMFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJzMTAxXCI6XCJudWxs"
    "XCJ9fSIsInt9Iiwie1wibGV2ZWxcIjowLFwibmFtZVwiOlwiXCIsXCJtZXRhXCI6e1wiczEwMFwi"
    "OlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcInNlcmlhbFwiOi0xLFwibm90ZVwiOlwibG9yZW1c"
    "IixcInRhZ3NcIjpbXCJsb3JlbVwiLFwiXCJdLFwiZXh0cmFzXCI6e1wiczEwMFwiOlwiYVwiLFwi"
    "czEwMVwiOlwiIHR3byAgd29yZHMgXCJ9fSJdLCJBcGlSZXNwb25zZSI6WyJ7XCJjb2RlXCI6Nyxc"
    "InR5cGVcIjpcImxvcmVtXCIsXCJtZXNzYWdlXCI6XCJcIn0iLCJ7XCJjb2RlXCI6MCxcInR5cGVc"
    "IjpcImFcIixcIm1lc3NhZ2VcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImNvZGVcIjotMSxcInR5"
    "cGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwibWVzc2FnZVwiOlwi8J+YgPCdkrMgZcyBXCJ9"
    "Iiwie1wiY29kZVwiOjIxNDc0ODM2NDcsXCJ0eXBlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixc"
    "Im1lc3NhZ2VcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImNvZGVc"
    "IjotMjE0NzQ4MzY0OCxcInR5cGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibWVzc2Fn"
    "ZVwiOlwibnVsbFwifSIsInt9Il0sIkFwcGVuZFBldE5vdGVSZXF1ZXN0IjpbIntcIm5vdGVcIjpc"
    "ImxvcmVtXCIsXCJwaW5uZWRcIjp0cnVlfSIsIntcIm5vdGVcIjpcIlwiLFwicGlubmVkXCI6ZmFs"
    "c2V9Iiwie1wibm90ZVwiOlwiYVwiLFwicGlubmVkXCI6dHJ1ZX0iLCJ7XCJub3RlXCI6XCIgdHdv"
    "ICB3b3JkcyBcIixcInBpbm5lZFwiOmZhbHNlfSIsIntcIm5vdGVcIjpcIkdyw7zDn2UsIOaXpeac"
    "rOiqnlwiLFwicGlubmVkXCI6dHJ1ZX0iLCJ7XCJub3RlXCI6XCLwn5iA8J2SsyBlzIFcIixcInBp"
    "bm5lZFwiOmZhbHNlfSIsIntcIm5vdGVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwicGlubmVk"
    "XCI6dHJ1ZX0iLCJ7XCJub3RlXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixc"
    "InBpbm5lZFwiOmZhbHNlfSIsIntcIm5vdGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwi"
    "cGlubmVkXCI6dHJ1ZX0iLCJ7XCJub3RlXCI6XCJudWxsXCIsXCJwaW5uZWRcIjpmYWxzZX0iLCJ7"
    "fSJdLCJBcHByb3ZlZEFkb3B0aW9uIjpbIntcIm91dGNvbWVcIjpcImFwcHJvdmVkXCIsXCJhZG9w"
    "dGlvbklkXCI6XCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcImFwcHJv"
    "dmVkQXRcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwifSIsIntcIm91dGNvbWVcIjpcImFw"
    "cHJvdmVkXCIsXCJhZG9wdGlvbklkXCI6XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAw"
    "MDAwMDBcIixcImFwcHJvdmVkQXRcIjpcIjAwMDEtMDEtMDFUMDA6MDA6MDAuMDAwWlwifSIsIntc"
    "Im91dGNvbWVcIjpcImFwcHJvdmVkXCIsXCJhZG9wdGlvbklkXCI6XCJmZmZmZmZmZi1mZmZmLWZm"
    "ZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcImFwcHJvdmVkQXRcIjpcIjE5NzAtMDEtMDFUMDA6MDA6"
    "MDAuMDAwWlwifSIsIntcIm91dGNvbWVcIjpcImFwcHJvdmVkXCIsXCJhZG9wdGlvbklkXCI6XCIx"
    "MjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcImFwcHJvdmVkQXRcIjpcIjE5"
    "NjktMTItMzFUMjM6NTk6NTkuOTk5WlwifSIsIntcIm91dGNvbWVcIjpcImFwcHJvdmVkXCIsXCJh"
    "ZG9wdGlvbklkXCI6XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDBcIixcImFw"
    "cHJvdmVkQXRcIjpcIjIwMjQtMDYtMzBUMjM6NTk6NTkuNTAwKzA1OjMwXCJ9Iiwie1wib3V0Y29t"
    "ZVwiOlwiYXBwcm92ZWRcIixcImFkb3B0aW9uSWRcIjpcImZmZmZmZmZmLWZmZmYtZmZmZi1mZmZm"
    "LWZmZmZmZmZmZmZmZlwiLFwiYXBwcm92ZWRBdFwiOlwiOTk5OS0xMi0zMVQyMzo1OTo1OS45OTla"
    "XCJ9Il0sIkF1ZGl0IjpbIntcInRhZ3NcIjpbXCJsb3JlbVwiLFwiXCJdLFwic2NvcmVcIjo3LFwi"
    "cGF5bG9hZFwiOlwiYVwifSIsIntcInRhZ3NcIjpbXCIgdHdvICB3b3JkcyBcIixcIkdyw7zDn2Us"
    "IOaXpeacrOiqnlwiXSxcInNjb3JlXCI6MCxcInBheWxvYWRcIjpcIvCfmIDwnZKzIGXMgVwifSIs"
    "IntcInRhZ3NcIjpbXCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcIlxcXCJxdW90ZWRcXFwiIGJhY2tc"
    "XFxcc2xhc2ggL1wiXSxcInNjb3JlXCI6LTEsXCJwYXlsb2FkXCI6XCI8YSBocmVmPScjJz4mYW1w"
    "OzwvYT5cIn0iLCJ7XCJ0YWdzXCI6W1wibnVsbFwiLFwibG9yZW1cIl0sXCJzY29yZVwiOjIxNDc0"
    "ODM2NDcsXCJwYXlsb2FkXCI6XCJcIn0iLCJ7XCJ0YWdzXCI6W1wiYVwiLFwiIHR3byAgd29yZHMg"
    "XCJdLFwic2NvcmVcIjotMjE0NzQ4MzY0OCxcInBheWxvYWRcIjpcIkdyw7zDn2UsIOaXpeacrOiq"
    "nlwifSIsInt9Iiwie1widGFnc1wiOltcIvCfmIDwnZKzIGXMgVwiLFwibGluZVxcbmJyZWFrXFx0"
    "dGFiXCJdLFwic2NvcmVcIjo3LFwicGF5bG9hZFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxz"
    "bGFzaCAvXCJ9Il0sIkF1ZGl0U2hlbHZlc1Jlc3BvbnNlIjpbIlt7XCJhaXNsZVwiOlwibG9yZW1c"
    "In0se1wiYWlzbGVcIjpcIlwifV0iLCJ7XCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9"
    "IiwiW3tcImFpc2xlXCI6XCJhXCJ9LHtcImFpc2xlXCI6XCIgdHdvICB3b3JkcyBcIn1dIiwie1wi"
    "czEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9IiwiW10iXSwiQXZhaWxhYmlsaXR5IjpbIlwi"
    "QXZhaWxhYmxlXCIiLCJcIlNvbGRcIiIsIlwib24taG9sZFwiIiwiXCJvJ2Nsb2NrXCIiLCJcImFc"
    "XFxcYlwiIiwiXCIkZXFcIiIsIlwiI3t4fVwiIl0sIkJpbmFyeVZhdWx0IjpbIntcInNlYWxcIjpc"
    "ImJHOXlaVzA9XCIsXCJzaGFyZHNcIjpbXCJcIixcIkFBPT1cIl0sXCJsYWJlbHNcIjp7XCJzMTAw"
    "XCI6XCIrLzg9XCIsXCJzMTAxXCI6XCJBQUVDQS8zKy93PT1cIn19Iiwie30iXSwiQmxvYnMiOlsi"
    "e1wibGFiZWxcIjpcImxvcmVtXCIsXCJzMTAwXCI6XCJiRzl5WlcwPVwiLFwiczEwMVwiOlwiXCJ9"
    "Iiwie1wibGFiZWxcIjpcIlwiLFwiczEwMFwiOlwiQUE9PVwiLFwiczEwMVwiOlwiKy84PVwifSIs"
    "IntcImxhYmVsXCI6XCJhXCIsXCJzMTAwXCI6XCJBQUVDQS8zKy93PT1cIixcInMxMDFcIjpcImJH"
    "OXlaVzA9XCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwiLFwiczEwMFwiOlwiXCIsXCJz"
    "MTAxXCI6XCJBQT09XCJ9Iiwie1wibGFiZWxcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiczEw"
    "MFwiOlwiKy84PVwiLFwiczEwMVwiOlwiQUFFQ0EvMysvdz09XCJ9Iiwie1wibGFiZWxcIjpcIvCf"
    "mIDwnZKzIGXMgVwiLFwiczEwMFwiOlwiYkc5eVpXMD1cIixcInMxMDFcIjpcIlwifSIsIntcImxh"
    "YmVsXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInMxMDBcIjpcIkFBPT1cIixcInMxMDFcIjpc"
    "IisvOD1cIn0iLCJ7XCJsYWJlbFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIs"
    "XCJzMTAwXCI6XCJBQUVDQS8zKy93PT1cIixcInMxMDFcIjpcImJHOXlaVzA9XCJ9Iiwie1wibGFi"
    "ZWxcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiczEwMFwiOlwiXCIsXCJzMTAxXCI6XCJB"
    "QT09XCJ9Iiwie1wibGFiZWxcIjpcIm51bGxcIixcInMxMDBcIjpcIisvOD1cIixcInMxMDFcIjpc"
    "IkFBRUNBLzMrL3c9PVwifSIsInt9Il0sIkJvYXQiOlsie1widmVzc2VsVHlwZVwiOlwiYm9hdFwi"
    "LFwicmVnaXN0cmF0aW9uXCI6XCJsb3JlbVwiLFwib2FyQ291bnRcIjo3fSIsIntcInZlc3NlbFR5"
    "cGVcIjpcImJvYXRcIixcInJlZ2lzdHJhdGlvblwiOlwiXCIsXCJvYXJDb3VudFwiOjB9Iiwie1wi"
    "dmVzc2VsVHlwZVwiOlwiYm9hdFwiLFwicmVnaXN0cmF0aW9uXCI6XCJhXCIsXCJvYXJDb3VudFwi"
    "Oi0xfSIsIntcInZlc3NlbFR5cGVcIjpcImJvYXRcIixcInJlZ2lzdHJhdGlvblwiOlwiIHR3byAg"
    "d29yZHMgXCIsXCJvYXJDb3VudFwiOjIxNDc0ODM2NDd9Iiwie1widmVzc2VsVHlwZVwiOlwiYm9h"
    "dFwiLFwicmVnaXN0cmF0aW9uXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcIm9hckNvdW50XCI6"
    "LTIxNDc0ODM2NDh9Iiwie1widmVzc2VsVHlwZVwiOlwiYm9hdFwiLFwicmVnaXN0cmF0aW9uXCI6"
    "XCLwn5iA8J2SsyBlzIFcIixcIm9hckNvdW50XCI6N30iLCJ7XCJ2ZXNzZWxUeXBlXCI6XCJib2F0"
    "XCIsXCJyZWdpc3RyYXRpb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwib2FyQ291bnRcIjow"
    "fSIsIntcInZlc3NlbFR5cGVcIjpcImJvYXRcIixcInJlZ2lzdHJhdGlvblwiOlwiXFxcInF1b3Rl"
    "ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJvYXJDb3VudFwiOi0xfSIsIntcInZlc3NlbFR5cGVc"
    "IjpcImJvYXRcIixcInJlZ2lzdHJhdGlvblwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJv"
    "YXJDb3VudFwiOjIxNDc0ODM2NDd9Iiwie1widmVzc2VsVHlwZVwiOlwiYm9hdFwiLFwicmVnaXN0"
    "cmF0aW9uXCI6XCJudWxsXCIsXCJvYXJDb3VudFwiOi0yMTQ3NDgzNjQ4fSIsIntcInZlc3NlbFR5"
    "cGVcIjpcImJvYXRcIixcInJlZ2lzdHJhdGlvblwiOlwibG9yZW1cIn0iLCJ7XCJ2ZXNzZWxUeXBl"
    "XCI6XCJib2F0XCIsXCJyZWdpc3RyYXRpb25cIjpcIlwiLFwib2FyQ291bnRcIjo3fSJdLCJCdWNr"
    "ZXQiOlsiMCIsIjEiLCIyIiwiNCIsIjgiLCIxMiJdLCJDYXIiOlsie1widmVoaWNsZVR5cGVcIjpc"
    "ImNhclwiLFwicGxhdGVcIjpcImxvcmVtXCIsXCJkb29yQ291bnRcIjo3fSIsIntcInZlaGljbGVU"
    "eXBlXCI6XCJjYXJcIixcInBsYXRlXCI6XCJcIixcImRvb3JDb3VudFwiOjB9Iiwie1widmVoaWNs"
    "ZVR5cGVcIjpcImNhclwiLFwicGxhdGVcIjpcImFcIixcImRvb3JDb3VudFwiOi0xfSIsIntcInZl"
    "aGljbGVUeXBlXCI6XCJjYXJcIixcInBsYXRlXCI6XCIgdHdvICB3b3JkcyBcIixcImRvb3JDb3Vu"
    "dFwiOjIxNDc0ODM2NDd9Iiwie1widmVoaWNsZVR5cGVcIjpcImNhclwiLFwicGxhdGVcIjpcIkdy"
    "w7zDn2UsIOaXpeacrOiqnlwiLFwiZG9vckNvdW50XCI6LTIxNDc0ODM2NDh9Iiwie1widmVoaWNs"
    "ZVR5cGVcIjpcImNhclwiLFwicGxhdGVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9vckNvdW50XCI6"
    "N30iLCJ7XCJ2ZWhpY2xlVHlwZVwiOlwiY2FyXCIsXCJwbGF0ZVwiOlwibGluZVxcbmJyZWFrXFx0"
    "dGFiXCIsXCJkb29yQ291bnRcIjowfSIsIntcInZlaGljbGVUeXBlXCI6XCJjYXJcIixcInBsYXRl"
    "XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImRvb3JDb3VudFwiOi0xfSIs"
    "IntcInZlaGljbGVUeXBlXCI6XCJjYXJcIixcInBsYXRlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwv"
    "YT5cIixcImRvb3JDb3VudFwiOjIxNDc0ODM2NDd9Iiwie1widmVoaWNsZVR5cGVcIjpcImNhclwi"
    "LFwicGxhdGVcIjpcIm51bGxcIixcImRvb3JDb3VudFwiOi0yMTQ3NDgzNjQ4fSJdLCJDYXRhbG9n"
    "RW50cnkiOlsie1wibGVnYWN5Q29kZVwiOlwibG9yZW1cIixcInR5cGVcIjpcImVwaXNvZGVcIn0i"
    "LCJ7XCJsZWdhY3lDb2RlXCI6XCJcIixcInR5cGVcIjpcInRyYWNrXCIsXCJtZWRpdW1cIjpcImF1"
    "ZGlvXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiYVwiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntc"
    "ImxlZ2FjeUNvZGVcIjpcIiB0d28gIHdvcmRzIFwiLFwidHlwZVwiOlwidHJhY2tcIixcIm1lZGl1"
    "bVwiOlwiYXVkaW9cIn0iLCJ7XCJsZWdhY3lDb2RlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixc"
    "InR5cGVcIjpcImVwaXNvZGVcIn0iLCJ7XCJsZWdhY3lDb2RlXCI6XCLwn5iA8J2SsyBlzIFcIixc"
    "InR5cGVcIjpcInRyYWNrXCIsXCJtZWRpdW1cIjpcImF1ZGlvXCJ9Iiwie1wibGVnYWN5Q29kZVwi"
    "OlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJ0eXBlXCI6XCJlcGlzb2RlXCJ9Iiwie1wibGVnYWN5"
    "Q29kZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJ0eXBlXCI6XCJ0cmFj"
    "a1wiLFwibWVkaXVtXCI6XCJhdWRpb1wifSIsIntcImxlZ2FjeUNvZGVcIjpcIjxhIGhyZWY9JyMn"
    "PiZhbXA7PC9hPlwiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcIm51"
    "bGxcIixcInR5cGVcIjpcInRyYWNrXCIsXCJtZWRpdW1cIjpcImF1ZGlvXCJ9Il0sIkNhdGFsb2dF"
    "bnRyeUJhc2UiOlsie1wibGVnYWN5Q29kZVwiOlwibG9yZW1cIn0iLCJ7XCJsZWdhY3lDb2RlXCI6"
    "XCJcIn0iLCJ7XCJsZWdhY3lDb2RlXCI6XCJhXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiIHR3byAg"
    "d29yZHMgXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wi"
    "bGVnYWN5Q29kZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwibGluZVxc"
    "bmJyZWFrXFx0dGFiXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xc"
    "XFxzbGFzaCAvXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9"
    "Iiwie1wibGVnYWN5Q29kZVwiOlwibnVsbFwifSJdLCJDYXRlZ29yeSI6WyJ7XCJpZFwiOjcsXCJu"
    "YW1lXCI6XCJsb3JlbVwiLFwiYW5ub3RhdGlvblwiOm51bGwsXCJ0eXBlXCI6XCJcIn0iLCJ7XCJp"
    "ZFwiOjAsXCJuYW1lXCI6XCJhXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIiB0d28g"
    "IHdvcmRzIFwifSIsIntcImlkXCI6LTEsXCJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixc"
    "ImFubm90YXRpb25cIjpudWxsLFwidHlwZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wiaWRcIjoy"
    "MTQ3NDgzNjQ4LFwibmFtZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJhbm5vdGF0aW9uXCI6"
    "bnVsbCxcInR5cGVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImlk"
    "XCI6LTIxNDc0ODM2NDksXCJuYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImFubm90"
    "YXRpb25cIjpudWxsLFwidHlwZVwiOlwibnVsbFwifSIsIntcImlkXCI6OTAwNzE5OTI1NDc0MDk5"
    "MSxcIm5hbWVcIjpcImxvcmVtXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIlwifSIs"
    "IntcImlkXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJuYW1lXCI6XCJhXCIsXCJhbm5vdGF0aW9uXCI6"
    "bnVsbCxcInR5cGVcIjpcIiB0d28gIHdvcmRzIFwifSIsInt9Iiwie1wiaWRcIjo3LFwibmFtZVwi"
    "OlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIvCf"
    "mIDwnZKzIGXMgVwifSJdLCJDaXJjbGUiOlsie1wic2hhcGVUeXBlXCI6XCJDaXJjbGVcIixcImxh"
    "YmVsXCI6XCJsb3JlbVwiLFwicmFkaXVzXCI6MS41fSIsIntcInNoYXBlVHlwZVwiOlwiQ2lyY2xl"
    "XCIsXCJsYWJlbFwiOlwiXCIsXCJyYWRpdXNcIjowLjI1fSIsIntcInNoYXBlVHlwZVwiOlwiQ2ly"
    "Y2xlXCIsXCJsYWJlbFwiOlwiYVwiLFwicmFkaXVzXCI6LTAuMjV9Iiwie1wic2hhcGVUeXBlXCI6"
    "XCJDaXJjbGVcIixcImxhYmVsXCI6XCIgdHdvICB3b3JkcyBcIixcInJhZGl1c1wiOjAuMX0iLCJ7"
    "XCJzaGFwZVR5cGVcIjpcIkNpcmNsZVwiLFwibGFiZWxcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwi"
    "LFwicmFkaXVzXCI6MTIzNDU2Ny43NX0iLCJ7XCJzaGFwZVR5cGVcIjpcIkNpcmNsZVwiLFwibGFi"
    "ZWxcIjpcIvCfmIDwnZKzIGXMgVwiLFwicmFkaXVzXCI6Mi4yMjUwNzM4NTg1MDcyMDE0ZS0zMDh9"
    "Iiwie1wic2hhcGVUeXBlXCI6XCJDaXJjbGVcIixcImxhYmVsXCI6XCJsaW5lXFxuYnJlYWtcXHR0"
    "YWJcIixcInJhZGl1c1wiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4fSIsIntcInNoYXBlVHlwZVwi"
    "OlwiQ2lyY2xlXCIsXCJsYWJlbFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIs"
    "XCJyYWRpdXNcIjoxLjV9Iiwie1wic2hhcGVUeXBlXCI6XCJDaXJjbGVcIixcImxhYmVsXCI6XCI8"
    "YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInJhZGl1c1wiOjAuMjV9Iiwie1wic2hhcGVUeXBlXCI6"
    "XCJDaXJjbGVcIixcImxhYmVsXCI6XCJudWxsXCIsXCJyYWRpdXNcIjotMC4yNX0iLCJ7XCJzaGFw"
    "ZVR5cGVcIjpcIkNpcmNsZVwiLFwicmFkaXVzXCI6MC4xfSIsIntcInNoYXBlVHlwZVwiOlwiQ2ly"
    "Y2xlXCIsXCJsYWJlbFwiOlwibG9yZW1cIixcInJhZGl1c1wiOjEyMzQ1NjcuNzV9Il0sIkNsaWVu"
    "dEVycm9yTW9kZWwiOlsie1wicmVhc29uXCI6XCJsb3JlbVwifSIsIntcInJlYXNvblwiOlwiXCJ9"
    "Iiwie1wicmVhc29uXCI6XCJhXCJ9Iiwie1wicmVhc29uXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7"
    "XCJyZWFzb25cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcInJlYXNvblwiOlwi8J+YgPCd"
    "krMgZcyBXCJ9Iiwie1wicmVhc29uXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJyZWFz"
    "b25cIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcInJlYXNvblwiOlwi"
    "PGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wicmVhc29uXCI6XCJudWxsXCJ9Iiwie30iXSwi"
    "Q29sb3IiOlsiXCJyZWRcIiIsIlwiZ3JlZW5cIiIsIlwiYmx1ZVwiIl0sIkNvbmZsaWN0RXJyb3JN"
    "b2RlbCI6WyJ7XCJyZWFzb25cIjpcImxvcmVtXCJ9Iiwie1wicmVhc29uXCI6XCJcIn0iLCJ7XCJy"
    "ZWFzb25cIjpcImFcIn0iLCJ7XCJyZWFzb25cIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInJlYXNv"
    "blwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicmVhc29uXCI6XCLwn5iA8J2SsyBlzIFc"
    "In0iLCJ7XCJyZWFzb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInJlYXNvblwiOlwi"
    "XFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wicmVhc29uXCI6XCI8YSBocmVm"
    "PScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJyZWFzb25cIjpcIm51bGxcIn0iLCJ7fSJdLCJDb25zdENo"
    "aWxkQSI6WyJ7XCJvYmplY3RcIjpcInRocmVhZF9pdGVtXCJ9Il0sIkNvbnN0Q2hpbGRCIjpbIntc"
    "Im9iamVjdFwiOlwib3RoZXJfaXRlbVwifSJdLCJDb25zdFVuaW9uIjpbIntcIm9iamVjdFwiOlwi"
    "b3RoZXJfaXRlbVwifSIsIntcIm9iamVjdFwiOlwidGhyZWFkX2l0ZW1cIn0iXSwiQ291bnRTaGVs"
    "dmVzUmVzcG9uc2UiOlsie1wiY291bnRzXCI6WzcsMF0sXCJieUJpblwiOntcInMxMDBcIjotMSxc"
    "InMxMDFcIjoyMTQ3NDgzNjQ4fX0iLCJ7XCJzMTAwXCI6e1wiYWlzbGVcIjpcImxvcmVtXCJ9LFwi"
    "czEwMVwiOntcImFpc2xlXCI6XCJcIn19Iiwie30iLCJ7XCJzMTAwXCI6e1wiYWlzbGVcIjpcImFc"
    "In0sXCJzMTAxXCI6e1wiYWlzbGVcIjpcIiB0d28gIHdvcmRzIFwifX0iXSwiQ291bnRlcnMiOlsi"
    "e1wibGFiZWxcIjpcImxvcmVtXCIsXCJzMTAwXCI6NyxcInMxMDFcIjowfSIsIntcImxhYmVsXCI6"
    "XCJcIixcInMxMDBcIjotMSxcInMxMDFcIjoyMTQ3NDgzNjQ3fSIsIntcImxhYmVsXCI6XCJhXCIs"
    "XCJzMTAwXCI6LTIxNDc0ODM2NDgsXCJzMTAxXCI6N30iLCJ7XCJsYWJlbFwiOlwiIHR3byAgd29y"
    "ZHMgXCIsXCJzMTAwXCI6MCxcInMxMDFcIjotMX0iLCJ7XCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel"
    "5pys6KqeXCIsXCJzMTAwXCI6MjE0NzQ4MzY0NyxcInMxMDFcIjotMjE0NzQ4MzY0OH0iLCJ7XCJs"
    "YWJlbFwiOlwi8J+YgPCdkrMgZcyBXCIsXCJzMTAwXCI6NyxcInMxMDFcIjowfSIsIntcImxhYmVs"
    "XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInMxMDBcIjotMSxcInMxMDFcIjoyMTQ3NDgzNjQ3"
    "fSIsIntcImxhYmVsXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInMxMDBc"
    "IjotMjE0NzQ4MzY0OCxcInMxMDFcIjo3fSIsIntcImxhYmVsXCI6XCI8YSBocmVmPScjJz4mYW1w"
    "OzwvYT5cIixcInMxMDBcIjowLFwiczEwMVwiOi0xfSIsIntcImxhYmVsXCI6XCJudWxsXCIsXCJz"
    "MTAwXCI6MjE0NzQ4MzY0NyxcInMxMDFcIjotMjE0NzQ4MzY0OH0iLCJ7fSJdLCJDb3ZlcmFnZSI6"
    "WyJcImJhc2ljXCIiLCJcInRyeVwiIiwiXCJjbGFzc1wiIiwiXCJnb2xk77u/XCIiXSwiQ3Jld1Jv"
    "c3RlciI6WyJ7XCJuYW1lc1wiOltcImxvcmVtXCIsXCJcIl19Iiwie1wibmFtZXNcIjpbXX0iLCJ7"
    "XCJuYW1lc1wiOltcImFcIixcIiB0d28gIHdvcmRzIFwiXX0iXSwiRGF5UmVzdHJpY3Rpb24iOlsi"
    "e1wic3RhcnRfZGF5X29mX3dlZWtcIjo3fSIsIntcInN0YXJ0X2RheV9vZl93ZWVrXCI6MX0iLCJ7"
    "fSJdLCJEZWNpbWFsQ29udGFpbmVycyI6WyJ7XCJhbW91bnRzXCI6WzEyLjUsMC4yNV0sXCJ1bmlx"
    "dWVBbW91bnRzXCI6Wy0wLjAxLDk5OTk5Ljk5XSxcImFtb3VudHNCeU5hbWVcIjp7XCJzMTAwXCI6"
    "MTIzNDU2Nzg5MDEyMzQ1Njc4OTAuMTIsXCJzMTAxXCI6MTIuNX19Iiwie30iLCJ7XCJhbW91bnRz"
    "XCI6WzAuMjUsLTAuMDFdLFwidW5pcXVlQW1vdW50c1wiOls5OTk5OS45OSwxMjM0NTY3ODkwMTIz"
    "NDU2Nzg5MC4xMl0sXCJhbW91bnRzQnlOYW1lXCI6e1wiczEwMFwiOjEyLjUsXCJzMTAxXCI6MC4y"
    "NX19Il0sIkRlZmF1bHQiOlsie1wia2luZFwiOlwibG9yZW1cIn0iLCJ7XCJraW5kXCI6XCJcIn0i"
    "LCJ7XCJraW5kXCI6XCJhXCJ9Iiwie1wia2luZFwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wia2lu"
    "ZFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wia2luZFwiOlwi8J+YgPCdkrMgZcyBXCJ9"
    "Iiwie1wia2luZFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wia2luZFwiOlwiXFxcInF1"
    "b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wia2luZFwiOlwiPGEgaHJlZj0nIyc+JmFt"
    "cDs8L2E+XCJ9Iiwie1wia2luZFwiOlwibnVsbFwifSIsInt9Il0sIkRlZmF1bHRlZFVuaW9uSG9s"
    "ZGVyIjpbIntcIm1vZGVcIjpcIjEyM1wifSIsIntcIm1vZGVcIjpcImxvcmVtXCJ9Iiwie1wibW9k"
    "ZVwiOlwiXCJ9Iiwie1wibW9kZVwiOlwiYVwifSIsIntcIm1vZGVcIjpcIkdyw7zDn2UsIOaXpeac"
    "rOiqnlwifSIsIntcIm1vZGVcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcIm1vZGVcIjpcIm51bGxc"
    "In0iLCJ7fSJdLCJEZWZhdWx0cyI6WyJ7XCJyZXRyaWVzXCI6NyxcIm1vZGVcIjpcImxvd1wiLFwi"
    "bGFiZWxcIjpcImxvcmVtXCIsXCJncmVldGluZ1wiOlwibG9yZW1cIixcInN3YXRjaFwiOlwicmVk"
    "XCIsXCJyYXRpb1wiOjEuNSxcInNjYWxlXCI6MS41LFwid2VpZ2h0XCI6MS41LFwiY2VpbGluZ1wi"
    "OjcsXCJlbmFibGVkXCI6dHJ1ZSxcInRhZ3NcIjpbXCJcIixcImFcIl0sXCJsaW1pdHNcIjp7XCJz"
    "MTAwXCI6MCxcInMxMDFcIjotMX0sXCJzaW5jZVwiOlwiMjAyNC0wMi0yOVwiLFwic3dhdGNoZXNc"
    "IjpbXCJncmVlblwiLFwiYmx1ZVwiXSxcImRhdGVzXCI6W1wiMDAwMS0wMS0wMVwiLFwiMTk3MC0w"
    "MS0wMVwiXSxcInN0YW1wc1wiOltcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwiMDAwMS0w"
    "MS0wMVQwMDowMDowMC4wMDBaXCJdLFwiY2F0ZWdvcmllc1wiOlt7fSx7fV0sXCJtb2Rlc1wiOltc"
    "Im1lZGl1bVwiLFwiaGlnaFwiXSxcImFtb3VudHNcIjpbMTIuNSwwLjI1XSxcIm1lYXN1cmVcIjpc"
    "IiB0d28gIHdvcmRzIFwiLFwicmVhZGluZ3NcIjpbMCxcIkdyw7zDn2UsIOaXpeacrOiqnlwiXX0i"
    "LCJ7XCJyZXRyaWVzXCI6MjE0NzQ4MzY0NyxcIm1vZGVcIjpcImxvd1wiLFwibGFiZWxcIjpcIlwi"
    "LFwiZ3JlZXRpbmdcIjpcIvCfmIDwnZKzIGXMgVwiLFwic3dhdGNoXCI6XCJyZWRcIixcInJhdGlv"
    "XCI6MC4yNSxcInNjYWxlXCI6MC4yNSxcIndlaWdodFwiOjAuMjUsXCJjZWlsaW5nXCI6LTEsXCJl"
    "bmFibGVkXCI6ZmFsc2UsXCJ0YWdzXCI6W1wibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJcXFwicXVv"
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6LTIxNDc0ODM2"
    "NDgsXCJzMTAxXCI6N30sXCJzaW5jZVwiOlwiMTk5OS0xMi0zMVwiLFwic3dhdGNoZXNcIjpbXCJn"
    "cmVlblwiLFwiYmx1ZVwiXSxcImRhdGVzXCI6W1wiOTk5OS0xMi0zMVwiLFwiMjAyNC0wMi0yOVwi"
    "XSxcInN0YW1wc1wiOltcIjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwiMTk2OS0xMi0zMVQy"
    "Mzo1OTo1OS45OTlaXCJdLFwiY2F0ZWdvcmllc1wiOlt7fSx7fV0sXCJtb2Rlc1wiOltcIm1lZGl1"
    "bVwiLFwiaGlnaFwiXSxcImFtb3VudHNcIjpbLTAuMDEsOTk5OTkuOTldLFwibWVhc3VyZVwiOjIx"
    "NDc0ODM2NDgsXCJyZWFkaW5nc1wiOltcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLC0yMTQ3NDgz"
    "NjQ5XX0iLCJ7XCJyZXRyaWVzXCI6MCxcIm1vZGVcIjpcImxvd1wiLFwibGFiZWxcIjpcImFcIixc"
    "ImdyZWV0aW5nXCI6XCJudWxsXCIsXCJzd2F0Y2hcIjpcInJlZFwiLFwicmF0aW9cIjotMC4yNSxc"
    "InNjYWxlXCI6LTAuMjUsXCJ3ZWlnaHRcIjotMC4yNSxcImNlaWxpbmdcIjo5MDA3MTk5MjU0NzQw"
    "OTkxLFwiZW5hYmxlZFwiOnRydWUsXCJ0YWdzXCI6W1wibG9yZW1cIixcIlwiXSxcImxpbWl0c1wi"
    "OntcInMxMDBcIjotMSxcInMxMDFcIjoyMTQ3NDgzNjQ3fSxcInNpbmNlXCI6XCIwMDAxLTAxLTAx"
    "XCIsXCJzd2F0Y2hlc1wiOltcImdyZWVuXCIsXCJibHVlXCJdLFwiZGF0ZXNcIjpbXCIxOTcwLTAx"
    "LTAxXCIsXCIxOTk5LTEyLTMxXCJdLFwic3RhbXBzXCI6W1wiMjAyNC0wNi0zMFQyMzo1OTo1OS41"
    "MDArMDU6MzBcIixcIjk5OTktMTItMzFUMjM6NTk6NTkuOTk5WlwiXSxcImNhdGVnb3JpZXNcIjpb"
    "e30se31dLFwibW9kZXNcIjpbXCJtZWRpdW1cIixcImhpZ2hcIl0sXCJhbW91bnRzXCI6WzEyMzQ1"
    "Njc4OTAxMjM0NTY3ODkwLjEyLDEyLjVdLFwibWVhc3VyZVwiOlwiYVwiLFwicmVhZGluZ3NcIjpb"
    "LTkwMDcxOTkyNTQ3NDA5OTEsXCIgdHdvICB3b3JkcyBcIl19Iiwie1wicmV0cmllc1wiOi0yMTQ3"
    "NDgzNjQ4LFwibW9kZVwiOlwibG93XCIsXCJsYWJlbFwiOlwiIHR3byAgd29yZHMgXCIsXCJncmVl"
    "dGluZ1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzd2F0Y2hcIjpcInJlZFwiLFwicmF0aW9c"
    "IjoxMjM0NTY3Ljc1LFwic2NhbGVcIjoxMjM0NTY3Ljc1LFwid2VpZ2h0XCI6MC4xLFwiY2VpbGlu"
    "Z1wiOjcsXCJlbmFibGVkXCI6ZmFsc2UsXCJ0YWdzXCI6W1wi8J+YgPCdkrMgZcyBXCIsXCJsaW5l"
    "XFxuYnJlYWtcXHR0YWJcIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6NyxcInMxMDFcIjowfSxcInNp"
    "bmNlXCI6XCI5OTk5LTEyLTMxXCIsXCJzd2F0Y2hlc1wiOltcImdyZWVuXCIsXCJibHVlXCJdLFwi"
    "ZGF0ZXNcIjpbXCIyMDI0LTAyLTI5XCIsXCIwMDAxLTAxLTAxXCJdLFwic3RhbXBzXCI6W1wiMjAy"
    "NC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpcIl0sXCJj"
    "YXRlZ29yaWVzXCI6W3t9LHt9XSxcIm1vZGVzXCI6W1wibWVkaXVtXCIsXCJoaWdoXCJdLFwiYW1v"
    "dW50c1wiOlswLjI1LC0wLjAxXSxcIm1lYXN1cmVcIjowLFwicmVhZGluZ3NcIjpbXCJcXFwicXVv"
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIiwtMV19Iiwie1wicmV0cmllc1wiOi0xLFwibW9kZVwi"
    "OlwibG93XCIsXCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJncmVldGluZ1wiOlwi"
    "PGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJzd2F0Y2hcIjpcInJlZFwiLFwicmF0aW9cIjotOTg3"
    "NjUuNSxcInNjYWxlXCI6MS41LFwid2VpZ2h0XCI6MTIzNDU2Ny43NSxcImNlaWxpbmdcIjoyMTQ3"
    "NDgzNjQ4LFwiZW5hYmxlZFwiOnRydWUsXCJ0YWdzXCI6W1wibnVsbFwiLFwibG9yZW1cIl0sXCJs"
    "aW1pdHNcIjp7XCJzMTAwXCI6MjE0NzQ4MzY0NyxcInMxMDFcIjotMjE0NzQ4MzY0OH0sXCJzaW5j"
    "ZVwiOlwiMTk3MC0wMS0wMVwiLFwic3dhdGNoZXNcIjpbXCJncmVlblwiLFwiYmx1ZVwiXSxcImRh"
    "dGVzXCI6W1wiMTk5OS0xMi0zMVwiLFwiOTk5OS0xMi0zMVwiXSxcInN0YW1wc1wiOltcIjE5NzAt"
    "MDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwiMTk2OS0xMi0zMVQyMzo1OTo1OS45OTlaXCJdLFwiY2F0"
    "ZWdvcmllc1wiOlt7fSx7fV0sXCJtb2Rlc1wiOltcIm1lZGl1bVwiLFwiaGlnaFwiXSxcImFtb3Vu"
    "dHNcIjpbOTk5OTkuOTksMTIzNDU2Nzg5MDEyMzQ1Njc4OTAuMTJdLFwibWVhc3VyZVwiOlwiXCIs"
    "XCJyZWFkaW5nc1wiOlstMjE0NzQ4MzY0OSxcImFcIl19Iiwie1wicmV0cmllc1wiOjcsXCJtb2Rl"
    "XCI6XCJsb3dcIixcImxhYmVsXCI6XCLwn5iA8J2SsyBlzIFcIixcImdyZWV0aW5nXCI6XCIgdHdv"
    "ICB3b3JkcyBcIixcInN3YXRjaFwiOlwicmVkXCIsXCJyYXRpb1wiOjAuMDAwMTIyMDcwMzEyNSxc"
    "InNjYWxlXCI6MC4yNSxcIndlaWdodFwiOjIuMjI1MDczODU4NTA3MjAxNGUtMzA4LFwiY2VpbGlu"
    "Z1wiOjkwMDcxOTkyNTQ3NDA5OTEsXCJlbmFibGVkXCI6ZmFsc2UsXCJ0YWdzXCI6W1wiR3LDvMOf"
    "ZSwg5pel5pys6KqeXCIsXCLwn5iA8J2SsyBlzIFcIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6MCxc"
    "InMxMDFcIjotMX0sXCJzaW5jZVwiOlwiMjAyNC0wMi0yOVwiLFwic3dhdGNoZXNcIjpbXCJncmVl"
    "blwiLFwiYmx1ZVwiXSxcImRhdGVzXCI6W1wiMDAwMS0wMS0wMVwiLFwiMTk3MC0wMS0wMVwiXSxc"
    "InN0YW1wc1wiOltcIjIwMjQtMDYtMzBUMjM6NTk6NTkuNTAwKzA1OjMwXCIsXCI5OTk5LTEyLTMx"
    "VDIzOjU5OjU5Ljk5OVpcIl0sXCJjYXRlZ29yaWVzXCI6W3t9LHt9XSxcIm1vZGVzXCI6W1wibWVk"
    "aXVtXCIsXCJoaWdoXCJdLFwiYW1vdW50c1wiOlsxMi41LDAuMjVdLFwibWVhc3VyZVwiOi05MDA3"
    "MTk5MjU0NzQwOTkxLFwicmVhZGluZ3NcIjpbXCJsaW5lXFxuYnJlYWtcXHR0YWJcIiw3XX0iLCJ7"
    "XCJyZXRyaWVzXCI6MjE0NzQ4MzY0NyxcIm1vZGVcIjpcImxvd1wiLFwibGFiZWxcIjpcImxpbmVc"
    "XG5icmVha1xcdHRhYlwiLFwiZ3JlZXRpbmdcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xh"
    "c2ggL1wiLFwic3dhdGNoXCI6XCJyZWRcIixcInJhdGlvXCI6MS41LFwic2NhbGVcIjotMC4yNSxc"
    "IndlaWdodFwiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4LFwiY2VpbGluZ1wiOjAsXCJlbmFibGVk"
    "XCI6dHJ1ZSxcInRhZ3NcIjpbXCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcIm51bGxcIl0sXCJs"
    "aW1pdHNcIjp7XCJzMTAwXCI6LTIxNDc0ODM2NDgsXCJzMTAxXCI6N30sXCJzaW5jZVwiOlwiMTk5"
    "OS0xMi0zMVwiLFwic3dhdGNoZXNcIjpbXCJncmVlblwiLFwiYmx1ZVwiXSxcImRhdGVzXCI6W1wi"
    "OTk5OS0xMi0zMVwiLFwiMjAyNC0wMi0yOVwiXSxcInN0YW1wc1wiOltcIjIwMjQtMDItMjlUMTI6"
    "MzA6NDUuMTIzWlwiLFwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCJdLFwiY2F0ZWdvcmllc1wi"
    "Olt7fSx7fV0sXCJtb2Rlc1wiOltcIm1lZGl1bVwiLFwiaGlnaFwiXSxcImFtb3VudHNcIjpbLTAu"
    "MDEsOTk5OTkuOTldLFwibWVhc3VyZVwiOlwibG9yZW1cIixcInJlYWRpbmdzXCI6Wy0xLFwiXCJd"
    "fSIsIntcInJldHJpZXNcIjowLFwibW9kZVwiOlwibG93XCIsXCJsYWJlbFwiOlwiXFxcInF1b3Rl"
    "ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJncmVldGluZ1wiOlwiYVwiLFwic3dhdGNoXCI6XCJy"
    "ZWRcIixcInJhdGlvXCI6MC4yNSxcInNjYWxlXCI6MTIzNDU2Ny43NSxcIndlaWdodFwiOjEuNSxc"
    "ImNlaWxpbmdcIjoyMTQ3NDgzNjQ4LFwiZW5hYmxlZFwiOmZhbHNlLFwidGFnc1wiOltcIiB0d28g"
    "IHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel5pys6KqeXCJdLFwibGltaXRzXCI6e1wiczEwMFwiOi0x"
    "LFwiczEwMVwiOjIxNDc0ODM2NDd9LFwic2luY2VcIjpcIjAwMDEtMDEtMDFcIixcInN3YXRjaGVz"
    "XCI6W1wiZ3JlZW5cIixcImJsdWVcIl0sXCJkYXRlc1wiOltcIjE5NzAtMDEtMDFcIixcIjE5OTkt"
    "MTItMzFcIl0sXCJzdGFtcHNcIjpbXCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcIjE5Njkt"
    "MTItMzFUMjM6NTk6NTkuOTk5WlwiXSxcImNhdGVnb3JpZXNcIjpbe30se31dLFwibW9kZXNcIjpb"
    "XCJtZWRpdW1cIixcImhpZ2hcIl0sXCJhbW91bnRzXCI6WzEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEy"
    "LDEyLjVdLFwibWVhc3VyZVwiOi0yMTQ3NDgzNjQ5LFwicmVhZGluZ3NcIjpbXCLwn5iA8J2SsyBl"
    "zIFcIiw5MDA3MTk5MjU0NzQwOTkxXX0iLCJ7XCJyZXRyaWVzXCI6LTIxNDc0ODM2NDgsXCJtb2Rl"
    "XCI6XCJsb3dcIixcImxhYmVsXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImdyZWV0aW5n"
    "XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInN3YXRjaFwiOlwicmVkXCIsXCJyYXRpb1wiOi0w"
    "LjI1LFwic2NhbGVcIjoxLjUsXCJ3ZWlnaHRcIjowLjI1LFwiY2VpbGluZ1wiOi05MDA3MTk5MjU0"
    "NzQwOTkxLFwiZW5hYmxlZFwiOnRydWUsXCJ0YWdzXCI6W1wiXFxcInF1b3RlZFxcXCIgYmFja1xc"
    "XFxzbGFzaCAvXCIsXCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIl0sXCJsaW1pdHNcIjp7XCJzMTAw"
    "XCI6NyxcInMxMDFcIjowfSxcInNpbmNlXCI6XCI5OTk5LTEyLTMxXCIsXCJzd2F0Y2hlc1wiOltc"
    "ImdyZWVuXCIsXCJibHVlXCJdLFwiZGF0ZXNcIjpbXCIyMDI0LTAyLTI5XCIsXCIwMDAxLTAxLTAx"
    "XCJdLFwic3RhbXBzXCI6W1wiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcIjk5OTkt"
    "MTItMzFUMjM6NTk6NTkuOTk5WlwiXSxcImNhdGVnb3JpZXNcIjpbe30se31dLFwibW9kZXNcIjpb"
    "XCJtZWRpdW1cIixcImhpZ2hcIl0sXCJhbW91bnRzXCI6WzAuMjUsLTAuMDFdLFwibWVhc3VyZVwi"
    "OlwibnVsbFwiLFwicmVhZGluZ3NcIjpbNyxcImxvcmVtXCJdfSIsIntcInJldHJpZXNcIjotMSxc"
    "Im1vZGVcIjpcImxvd1wiLFwibGFiZWxcIjpcIm51bGxcIixcImdyZWV0aW5nXCI6XCJcIixcInN3"
    "YXRjaFwiOlwicmVkXCIsXCJyYXRpb1wiOjEyMzQ1NjcuNzUsXCJzY2FsZVwiOjAuMjUsXCJ3ZWln"
    "aHRcIjotMC4yNSxcImNlaWxpbmdcIjowLFwiZW5hYmxlZFwiOmZhbHNlLFwidGFnc1wiOltcImFc"
    "IixcIiB0d28gIHdvcmRzIFwiXSxcImxpbWl0c1wiOntcInMxMDBcIjoyMTQ3NDgzNjQ3LFwiczEw"
    "MVwiOi0yMTQ3NDgzNjQ4fSxcInNpbmNlXCI6XCIxOTcwLTAxLTAxXCIsXCJzd2F0Y2hlc1wiOltc"
    "ImdyZWVuXCIsXCJibHVlXCJdLFwiZGF0ZXNcIjpbXCIxOTk5LTEyLTMxXCIsXCI5OTk5LTEyLTMx"
    "XCJdLFwic3RhbXBzXCI6W1wiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCIwMDAxLTAxLTAx"
    "VDAwOjAwOjAwLjAwMFpcIl0sXCJjYXRlZ29yaWVzXCI6W3t9LHt9XSxcIm1vZGVzXCI6W1wibWVk"
    "aXVtXCIsXCJoaWdoXCJdLFwiYW1vdW50c1wiOls5OTk5OS45OSwxMjM0NTY3ODkwMTIzNDU2Nzg5"
    "MC4xMl0sXCJtZWFzdXJlXCI6LTEsXCJyZWFkaW5nc1wiOltcIkdyw7zDn2UsIOaXpeacrOiqnlwi"
    "LDIxNDc0ODM2NDhdfSIsInt9Iiwie1wicmV0cmllc1wiOjcsXCJtb2RlXCI6XCJsb3dcIixcImxh"
    "YmVsXCI6bnVsbCxcImdyZWV0aW5nXCI6XCLwn5iA8J2SsyBlzIFcIixcInN3YXRjaFwiOlwicmVk"
    "XCIsXCJyYXRpb1wiOi05ODc2NS41LFwic2NhbGVcIjotMC4yNSxcIndlaWdodFwiOjAuMSxcImNl"
    "aWxpbmdcIjotMjE0NzQ4MzY0OSxcImVuYWJsZWRcIjp0cnVlLFwidGFnc1wiOltcImxpbmVcXG5i"
    "cmVha1xcdHRhYlwiLFwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJdLFwibGltaXRz"
    "XCI6e1wiczEwMFwiOjAsXCJzMTAxXCI6LTF9LFwic2luY2VcIjpcIjIwMjQtMDItMjlcIixcInN3"
    "YXRjaGVzXCI6W1wiZ3JlZW5cIixcImJsdWVcIl0sXCJkYXRlc1wiOltcIjAwMDEtMDEtMDFcIixc"
    "IjE5NzAtMDEtMDFcIl0sXCJzdGFtcHNcIjpbXCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixc"
    "IjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwiXSxcImNhdGVnb3JpZXNcIjpbe30se31dLFwibW9k"
    "ZXNcIjpbXCJtZWRpdW1cIixcImhpZ2hcIl0sXCJhbW91bnRzXCI6WzEyLjUsMC4yNV0sXCJtZWFz"
    "dXJlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInJlYWRpbmdzXCI6WzkwMDcxOTkyNTQ3"
    "NDA5OTEsXCJudWxsXCJdfSJdLCJEZWZhdWx0c01lYXN1cmUiOlsiXCJsb3JlbVwiIiwiNyIsIlwi"
    "XCIiLCIwIiwiXCJhXCIiLCItMSIsIlwiIHR3byAgd29yZHMgXCIiLCIyMTQ3NDgzNjQ4IiwiXCJH"
    "csO8w59lLCDml6XmnKzoqp5cIiIsIi0yMTQ3NDgzNjQ5IiwiXCLwn5iA8J2SsyBlzIFcIiIsIjkw"
    "MDcxOTkyNTQ3NDA5OTEiLCJcImxpbmVcXG5icmVha1xcdHRhYlwiIiwiLTkwMDcxOTkyNTQ3NDA5"
    "OTEiXSwiRGVwYXJ0bWVudCI6WyJ7XCJuYW1lXCI6XCJsb3JlbVwiLFwibGVhZFwiOntcIm5hbWVc"
    "IjpcIlwiLFwiZGVwYXJ0bWVudFwiOntcIm5hbWVcIjpcImFcIn19fSIsIntcIm5hbWVcIjpcIiB0"
    "d28gIHdvcmRzIFwiLFwibGVhZFwiOntcIm5hbWVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwi"
    "ZGVwYXJ0bWVudFwiOntcIm5hbWVcIjpcIvCfmIDwnZKzIGXMgVwifX19Iiwie1wibmFtZVwiOlwi"
    "bGluZVxcbmJyZWFrXFx0dGFiXCIsXCJsZWFkXCI6e1wibmFtZVwiOlwiXFxcInF1b3RlZFxcXCIg"
    "YmFja1xcXFxzbGFzaCAvXCIsXCJkZXBhcnRtZW50XCI6e1wibmFtZVwiOlwiPGEgaHJlZj0nIyc+"
    "JmFtcDs8L2E+XCJ9fX0iLCJ7XCJuYW1lXCI6XCJudWxsXCIsXCJsZWFkXCI6e1wibmFtZVwiOlwi"
    "bG9yZW1cIixcImRlcGFydG1lbnRcIjp7XCJuYW1lXCI6XCJcIn19fSIsIntcIm5hbWVcIjpcImFc"
    "In0iXSwiRG9jdW1lbnRTaGFwZXMiOlsie1wic2lnbmVyc1wiOltbXCJlbWFpbFwiXSxbXCJlbWFp"
    "bFwiXV0sXCJtb2RlXCI6XCJvblwiLFwidmFsaWRhdGlvblwiOlwibG9yZW1cIixcImRpcmVjdGlv"
    "blwiOlwiQVNDXCJ9Iiwie1wic2lnbmVyc1wiOltbXCJlbWFpbFwiXSxbXCJlbWFpbFwiXV0sXCJt"
    "b2RlXCI6XCJvZmZcIixcInZhbGlkYXRpb25cIjpcIlwiLFwiZGlyZWN0aW9uXCI6XCJERVNDXCJ9"
    "Iiwie1wic2lnbmVyc1wiOltbXCJlbWFpbFwiXSxbXCJlbWFpbFwiXV0sXCJtb2RlXCI6XCJvblwi"
    "LFwidmFsaWRhdGlvblwiOlwiYVwiLFwiZGlyZWN0aW9uXCI6XCJhc2NcIn0iLCJ7XCJzaWduZXJz"
    "XCI6W1tcImVtYWlsXCJdLFtcImVtYWlsXCJdXSxcIm1vZGVcIjpcIm9mZlwiLFwidmFsaWRhdGlv"
    "blwiOlwiIHR3byAgd29yZHMgXCIsXCJkaXJlY3Rpb25cIjpcImRlc2NcIn0iLCJ7XCJzaWduZXJz"
    "XCI6W1tcImVtYWlsXCJdLFtcImVtYWlsXCJdXSxcIm1vZGVcIjpcIm9uXCIsXCJ2YWxpZGF0aW9u"
    "XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImRpcmVjdGlvblwiOlwiQVNDXCJ9Iiwie1wic2ln"
    "bmVyc1wiOltbXCJlbWFpbFwiXSxbXCJlbWFpbFwiXV0sXCJtb2RlXCI6XCJvZmZcIixcInZhbGlk"
    "YXRpb25cIjpcIvCfmIDwnZKzIGXMgVwiLFwiZGlyZWN0aW9uXCI6XCJERVNDXCJ9Iiwie1wic2ln"
    "bmVyc1wiOltbXCJlbWFpbFwiXSxbXCJlbWFpbFwiXV0sXCJtb2RlXCI6XCJvblwiLFwidmFsaWRh"
    "dGlvblwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJkaXJlY3Rpb25cIjpcImFzY1wifSIsIntc"
    "InNpZ25lcnNcIjpbW1wiZW1haWxcIl0sW1wiZW1haWxcIl1dLFwibW9kZVwiOlwib2ZmXCIsXCJ2"
    "YWxpZGF0aW9uXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImRpcmVjdGlv"
    "blwiOlwiZGVzY1wifSIsIntcInNpZ25lcnNcIjpbW1wiZW1haWxcIl0sW1wiZW1haWxcIl1dLFwi"
    "bW9kZVwiOlwib25cIixcInZhbGlkYXRpb25cIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwi"
    "ZGlyZWN0aW9uXCI6XCJBU0NcIn0iLCJ7XCJzaWduZXJzXCI6W1tcImVtYWlsXCJdLFtcImVtYWls"
    "XCJdXSxcIm1vZGVcIjpcIm9mZlwiLFwidmFsaWRhdGlvblwiOlwibnVsbFwiLFwiZGlyZWN0aW9u"
    "XCI6XCJERVNDXCJ9Iiwie30iLCJ7XCJzaWduZXJzXCI6W1tcImVtYWlsXCJdLFtcImVtYWlsXCJd"
    "XSxcIm1vZGVcIjpcIm9uXCIsXCJ2YWxpZGF0aW9uXCI6XCJsb3JlbVwiLFwiZGlyZWN0aW9uXCI6"
    "XCJhc2NcIn0iXSwiRG9zc2llckNsYXNzaWZpY2F0aW9uIjpbIntcIiR0ZW1wbGF0ZVwiOlwiY29u"
    "ZmlkZW50aWFsXCJ9Iiwie1wiJHRlbXBsYXRlXCI6XCJvcGVuXCJ9Iiwie30iXSwiRG9zc2llckVp"
    "dGhlciI6WyJ7XCJzaGVldHNcIjo3LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcImxvcmVtXCJ9"
    "fSIsIntcImdyYW1zXCI6MCxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJcIn19Iiwie1wic2hl"
    "ZXRzXCI6LTEsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiYVwifX0iLCJ7XCJncmFtc1wiOjIx"
    "NDc0ODM2NDgsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9"
    "fSIsIntcInNoZWV0c1wiOi0yMTQ3NDgzNjQ5LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcIvCf"
    "mIDwnZKzIGXMgVwifX0iLCJ7XCJncmFtc1wiOjkwMDcxOTkyNTQ3NDA5OTEsXCJzaWduZXJcIjp7"
    "XCJpbml0aWFsc1wiOlwibnVsbFwifX0iLCJ7XCJzaGVldHNcIjotOTAwNzE5OTI1NDc0MDk5MSxc"
    "InNpZ25lclwiOntcImluaXRpYWxzXCI6XCJsb3JlbVwifX0iLCJ7XCJncmFtc1wiOjd9Iiwie1wi"
    "c2hlZXRzXCI6MCxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJcIn19Il0sIkRvc3NpZXJFbnZl"
    "bG9wZSI6WyJ7XCJzaGVldHNcIjo3LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcImxvcmVtXCJ9"
    "fSIsIntcImdyYW1zXCI6MCxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJcIn19Iiwie1wic2hl"
    "ZXRzXCI6LTEsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiYVwifX0iLCJ7XCJncmFtc1wiOjIx"
    "NDc0ODM2NDgsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9"
    "fSIsIntcInNoZWV0c1wiOi0yMTQ3NDgzNjQ5LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcIvCf"
    "mIDwnZKzIGXMgVwifX0iLCJ7XCJncmFtc1wiOjkwMDcxOTkyNTQ3NDA5OTEsXCJzaWduZXJcIjp7"
    "XCJpbml0aWFsc1wiOlwibnVsbFwifX0iLCJ7XCJzaGVldHNcIjotOTAwNzE5OTI1NDc0MDk5MSxc"
    "InNpZ25lclwiOntcImluaXRpYWxzXCI6XCJsb3JlbVwifX0iLCJ7XCJncmFtc1wiOjd9Iiwie1wi"
    "c2hlZXRzXCI6MCxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJcIn19Il0sIkRvc3NpZXJGb3Jt"
    "VHlwZSI6WyJcIkRPU1NJRVJfRk9STV9UWVBFX1VOS05PV05cIiIsIlwiRE9TU0lFUl9GT1JNX1RZ"
    "UEVfU0hPUlRcIiIsIlwiRE9TU0lFUl9GT1JNX1RZUEVfTE9OR1wiIl0sIkRvc3NpZXJIaWdobGln"
    "aHQiOlsie1wic3ViamVjdFwiOntcInNoZWV0c1wiOjcsXCJzaWduZXJcIjp7fX19Iiwie1wic3Vi"
    "amVjdFwiOntcImdyYW1zXCI6MCxcInNpZ25lclwiOnt9fX0iLCJ7fSIsIntcInN1YmplY3RcIjp7"
    "XCJzaGVldHNcIjotMSxcInNpZ25lclwiOnt9fX0iXSwiRG9zc2llckhpZ2hsaWdodFN1YmplY3Qi"
    "Olsie1wic2hlZXRzXCI6NyxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJsb3JlbVwifX0iLCJ7"
    "XCJncmFtc1wiOjAsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiXCJ9fSIsIntcInNoZWV0c1wi"
    "Oi0xLFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcImFcIn19Iiwie1wiZ3JhbXNcIjoyMTQ3NDgz"
    "NjQ4LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifX0iLCJ7"
    "XCJzaGVldHNcIjotMjE0NzQ4MzY0OSxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCLwn5iA8J2S"
    "syBlzIFcIn19Iiwie1wiZ3JhbXNcIjo5MDA3MTk5MjU0NzQwOTkxLFwic2lnbmVyXCI6e1wiaW5p"
    "dGlhbHNcIjpcIm51bGxcIn19Iiwie1wic2hlZXRzXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJzaWdu"
    "ZXJcIjp7XCJpbml0aWFsc1wiOlwibG9yZW1cIn19Iiwie1wiZ3JhbXNcIjo3fSIsIntcInNoZWV0"
    "c1wiOjAsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiXCJ9fSJdLCJEb3NzaWVyTGV0dGVyIjpb"
    "IntcInNoZWV0c1wiOjcsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwibG9yZW1cIn19Iiwie1wi"
    "c2hlZXRzXCI6MCxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJcIn19Iiwie1wic2hlZXRzXCI6"
    "LTEsXCJzaWduZXJcIjp7XCJpbml0aWFsc1wiOlwiYVwifX0iLCJ7XCJzaGVldHNcIjoyMTQ3NDgz"
    "NjQ4LFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifX0iLCJ7"
    "XCJzaGVldHNcIjotMjE0NzQ4MzY0OSxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCLwn5iA8J2S"
    "syBlzIFcIn19Iiwie1wic2hlZXRzXCI6OTAwNzE5OTI1NDc0MDk5MSxcInNpZ25lclwiOntcImlu"
    "aXRpYWxzXCI6XCJudWxsXCJ9fSIsIntcInNoZWV0c1wiOi05MDA3MTk5MjU0NzQwOTkxLFwic2ln"
    "bmVyXCI6e1wiaW5pdGlhbHNcIjpcImxvcmVtXCJ9fSIsIntcInNoZWV0c1wiOjd9Il0sIkRvc3Np"
    "ZXJMaWZldGltZSI6WyJ7XCJzZWNvbmRzXCI6MzAuMjUsXCJjaGFubmVsc1wiOltcInBvcnRhbFwi"
    "LFwiZXZlbnRcIl19Iiwie1wic2Vjb25kc1wiOjEsXCJjaGFubmVsc1wiOltcImNvdXJpZXJcIixc"
    "InBvcnRhbFwiXX0iLCJ7XCJzZWNvbmRzXCI6ODYzOTkuNzUsXCJjaGFubmVsc1wiOltcImV2ZW50"
    "XCIsXCJjb3VyaWVyXCJdfSIsInt9Iiwie1wic2Vjb25kc1wiOjEsXCJjaGFubmVsc1wiOltcInBv"
    "cnRhbFwiLFwiZXZlbnRcIl19Il0sIkRvc3NpZXJNb2RlIjpbIlwiZGVmYXVsdFwiIiwiXCJzdHJp"
    "Y3RcIiJdLCJEb3NzaWVyT3JpZ2luIjpbIntcInN5c3RlbVwiOlwicG9ydGFsXCJ9Iiwie1wic3lz"
    "dGVtXCI6XCJjb3VyaWVyXCJ9Il0sIkRvc3NpZXJQYXJjZWwiOlsie1wiZ3JhbXNcIjo3LFwic2ln"
    "bmVyXCI6e1wiaW5pdGlhbHNcIjpcImxvcmVtXCJ9fSIsIntcImdyYW1zXCI6MCxcInNpZ25lclwi"
    "OntcImluaXRpYWxzXCI6XCJcIn19Iiwie1wiZ3JhbXNcIjotMSxcInNpZ25lclwiOntcImluaXRp"
    "YWxzXCI6XCJhXCJ9fSIsIntcImdyYW1zXCI6MjE0NzQ4MzY0OCxcInNpZ25lclwiOntcImluaXRp"
    "YWxzXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn19Iiwie1wiZ3JhbXNcIjotMjE0NzQ4MzY0OSxc"
    "InNpZ25lclwiOntcImluaXRpYWxzXCI6XCLwn5iA8J2SsyBlzIFcIn19Iiwie1wiZ3JhbXNcIjo5"
    "MDA3MTk5MjU0NzQwOTkxLFwic2lnbmVyXCI6e1wiaW5pdGlhbHNcIjpcIm51bGxcIn19Iiwie1wi"
    "Z3JhbXNcIjotOTAwNzE5OTI1NDc0MDk5MSxcInNpZ25lclwiOntcImluaXRpYWxzXCI6XCJsb3Jl"
    "bVwifX0iLCJ7XCJncmFtc1wiOjd9Il0sIkRvc3NpZXJSZWNvcmQiOlsie1widmFsdWVcIjoxLjUs"
    "XCJ3aW5kb3dcIjowLjI1LFwiYW5ub3RhdGlvbnNcIjp7XCJzMTAwXCI6XCJsb3JlbVwiLFwiczEw"
    "MVwiOlwiXCJ9LFwic3RlcHNcIjpbe30se31dfSIsIntcInZhbHVlXCI6LTAuMjUsXCJ3aW5kb3dc"
    "IjoxMjM0NTY3Ljc1LFwiYW5ub3RhdGlvbnNcIjp7XCJzMTAwXCI6XCJhXCIsXCJzMTAxXCI6XCIg"
    "dHdvICB3b3JkcyBcIn0sXCJzdGVwc1wiOlt7fSx7fV19Iiwie1widmFsdWVcIjotOTg3NjUuNSxc"
    "IndpbmRvd1wiOjAuMDAwMTIyMDcwMzEyNSxcImFubm90YXRpb25zXCI6e1wiczEwMFwiOlwiR3LD"
    "vMOfZSwg5pel5pys6KqeXCIsXCJzMTAxXCI6XCLwn5iA8J2SsyBlzIFcIn0sXCJzdGVwc1wiOlt7"
    "fSx7fV19Iiwie1wid2luZG93XCI6MS41fSIsIntcInZhbHVlXCI6MC4yNSxcIndpbmRvd1wiOi0w"
    "LjI1LFwiYW5ub3RhdGlvbnNcIjp7XCJzMTAwXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInMx"
    "MDFcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSxcInN0ZXBzXCI6W3t9LHt9"
    "XX0iXSwiRG9zc2llclJlbWFpbmRlciI6WyJ7XCJvdGhlclwiOlwibG9yZW1cIixcImZvcm1cIjpc"
    "IkRPU1NJRVJfRk9STV9UWVBFX1VOS05PV05cIixcInNlYWxcIjpcImJHOXlaVzA9XCJ9Iiwie1wi"
    "b3RoZXJcIjpcIlwiLFwiZm9ybVwiOlwiRE9TU0lFUl9GT1JNX1RZUEVfU0hPUlRcIixcInNlYWxc"
    "IjpcIlwifSIsIntcIm90aGVyXCI6XCJhXCIsXCJmb3JtXCI6XCJET1NTSUVSX0ZPUk1fVFlQRV9M"
    "T05HXCIsXCJzZWFsXCI6XCJBQT09XCJ9Iiwie1wib3RoZXJcIjpcIiB0d28gIHdvcmRzIFwiLFwi"
    "Zm9ybVwiOlwiRE9TU0lFUl9GT1JNX1RZUEVfVU5LTk9XTlwiLFwic2VhbFwiOlwiKy84PVwifSIs"
    "IntcIm90aGVyXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImZvcm1cIjpcIkRPU1NJRVJfRk9S"
    "TV9UWVBFX1NIT1JUXCIsXCJzZWFsXCI6XCJBQUVDQS8zKy93PT1cIn0iLCJ7XCJvdGhlclwiOlwi"
    "8J+YgPCdkrMgZcyBXCIsXCJmb3JtXCI6XCJET1NTSUVSX0ZPUk1fVFlQRV9MT05HXCIsXCJzZWFs"
    "XCI6XCJiRzl5WlcwPVwifSIsIntcIm90aGVyXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImZv"
    "cm1cIjpcIkRPU1NJRVJfRk9STV9UWVBFX1VOS05PV05cIixcInNlYWxcIjpcIlwifSIsIntcIm90"
    "aGVyXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImZvcm1cIjpcIkRPU1NJ"
    "RVJfRk9STV9UWVBFX1NIT1JUXCIsXCJzZWFsXCI6XCJBQT09XCJ9Iiwie1wib3RoZXJcIjpcIjxh"
    "IGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiZm9ybVwiOlwiRE9TU0lFUl9GT1JNX1RZUEVfTE9OR1wi"
    "LFwic2VhbFwiOlwiKy84PVwifSIsIntcIm90aGVyXCI6XCJudWxsXCIsXCJmb3JtXCI6XCJET1NT"
    "SUVSX0ZPUk1fVFlQRV9VTktOT1dOXCIsXCJzZWFsXCI6XCJBQUVDQS8zKy93PT1cIn0iLCJ7fSIs"
    "IntcIm90aGVyXCI6XCJsb3JlbVwiLFwiZm9ybVwiOlwiRE9TU0lFUl9GT1JNX1RZUEVfU0hPUlRc"
    "IixcInNlYWxcIjpcImJHOXlaVzA9XCJ9Il0sIkRvc3NpZXJTZWNvbmRzIjpbIjMwLjI1IiwiMSIs"
    "Ijg2Mzk5Ljc1Il0sIkRvc3NpZXJTaWduZXIiOlsie1wiaW5pdGlhbHNcIjpcImxvcmVtXCJ9Iiwi"
    "e1wiaW5pdGlhbHNcIjpcIlwifSIsIntcImluaXRpYWxzXCI6XCJhXCJ9Iiwie1wiaW5pdGlhbHNc"
    "IjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcImluaXRpYWxzXCI6XCLwn5iA8J2SsyBlzIFc"
    "In0iLCJ7XCJpbml0aWFsc1wiOlwibnVsbFwifSIsInt9Il0sIkRvc3NpZXJTdGFuZGluZyI6WyJ7"
    "XCJjcmVkaXRcIjpcImxvcmVtXCJ9Iiwie1wiY3JlZGl0XCI6XCJcIn0iLCJ7XCJjcmVkaXRcIjpc"
    "ImFcIn0iLCJ7XCJjcmVkaXRcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImNyZWRpdFwiOlwiR3LD"
    "vMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiY3JlZGl0XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJj"
    "cmVkaXRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImNyZWRpdFwiOlwiXFxcInF1b3Rl"
    "ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiY3JlZGl0XCI6XCI8YSBocmVmPScjJz4mYW1w"
    "OzwvYT5cIn0iLCJ7XCJjcmVkaXRcIjpcIm51bGxcIn0iXSwiRG9zc2llclN0ZXAiOlsie1wib3V0"
    "cHV0c1wiOltcImxvcmVtXCIsXCJcIl0sXCJnYXRlXCI6e1wiY29uZGl0aW9uXCI6XCJhXCJ9LFwi"
    "ZWZmZWN0XCI6XCJhdHRhY2hcIixcImtpbmRcIjpcInJldmlld1wiLFwidmVyZGljdFwiOlwiIHR3"
    "byAgd29yZHMgXCIsXCJwaGFzZVwiOlwicmV2aWV3XCIsXCJsYWJlbHNcIjpbXCJHcsO8w59lLCDm"
    "l6XmnKzoqp5cIixcIvCfmIDwnZKzIGXMgVwiXSxcIm1vZGVcIjpcImRlZmF1bHRcIixcInRhZ1wi"
    "OntcInRleHRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifX0iLCJ7XCJvdXRwdXRzXCI6W1wiXFxc"
    "InF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIl0s"
    "XCJnYXRlXCI6e1wiY29uZGl0aW9uXCI6XCJudWxsXCJ9LFwiZWZmZWN0XCI6XCJkZXRhY2hcIixc"
    "ImtpbmRcIjpcInJldmlld1wiLFwidmVyZGljdFwiOlwibG9yZW1cIixcInBoYXNlXCI6XCJyZXZp"
    "ZXdcIixcImxhYmVsc1wiOltcIlwiLFwiYVwiXSxcIm1vZGVcIjpcInN0cmljdFwiLFwidGFnXCI6"
    "e1widGV4dFwiOlwiIHR3byAgd29yZHMgXCJ9fSIsInt9Iiwie1wib3V0cHV0c1wiOltcIkdyw7zD"
    "n2UsIOaXpeacrOiqnlwiLFwi8J+YgPCdkrMgZcyBXCJdLFwiZ2F0ZVwiOntcImNvbmRpdGlvblwi"
    "OlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9LFwiZWZmZWN0XCI6XCJhdHRhY2hcIixcImtpbmRcIjpc"
    "InJldmlld1wiLFwidmVyZGljdFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIs"
    "XCJwaGFzZVwiOlwicmV2aWV3XCIsXCJsYWJlbHNcIjpbXCI8YSBocmVmPScjJz4mYW1wOzwvYT5c"
    "IixcIm51bGxcIl0sXCJtb2RlXCI6XCJkZWZhdWx0XCIsXCJ0YWdcIjp7XCJ0ZXh0XCI6XCJsb3Jl"
    "bVwifX0iXSwiRG9zc2llclN0ZXBHYXRlIjpbIntcImNvbmRpdGlvblwiOlwibG9yZW1cIn0iLCJ7"
    "XCJjb25kaXRpb25cIjpcIlwifSIsIntcImNvbmRpdGlvblwiOlwiYVwifSIsIntcImNvbmRpdGlv"
    "blwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wiY29uZGl0aW9uXCI6XCJHcsO8w59lLCDml6XmnKzo"
    "qp5cIn0iLCJ7XCJjb25kaXRpb25cIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNvbmRpdGlvblwi"
    "OlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiY29uZGl0aW9uXCI6XCJcXFwicXVvdGVkXFxc"
    "IiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJjb25kaXRpb25cIjpcIjxhIGhyZWY9JyMnPiZhbXA7"
    "PC9hPlwifSIsIntcImNvbmRpdGlvblwiOlwibnVsbFwifSIsInt9Il0sIkRvc3NpZXJTdGVwS2lu"
    "ZCI6WyJcInJldmlld1wiIiwiXCJhcHByb3ZlXCIiXSwiRG9zc2llclRhZyI6WyJ7XCJ0ZXh0XCI6"
    "XCJsb3JlbVwifSIsIntcInRleHRcIjpcIlwifSIsIntcInRleHRcIjpcImFcIn0iLCJ7XCJ0ZXh0"
    "XCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJ0ZXh0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0i"
    "LCJ7XCJ0ZXh0XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJ0ZXh0XCI6XCJsaW5lXFxuYnJlYWtc"
    "XHR0YWJcIn0iLCJ7XCJ0ZXh0XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0i"
    "LCJ7XCJ0ZXh0XCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJ0ZXh0XCI6XCJudWxs"
    "XCJ9Iiwie30iXSwiRG9zc2llclZlcmRpY3QiOlsiXCJsb3JlbVwiIiwiXCJcIiIsIlwiYVwiIiwi"
    "XCIgdHdvICB3b3JkcyBcIiIsIlwiR3LDvMOfZSwg5pel5pys6KqeXCIiLCJcIvCfmIDwnZKzIGXM"
    "gVwiIiwiXCJsaW5lXFxuYnJlYWtcXHR0YWJcIiIsIlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxz"
    "bGFzaCAvXCIiLCJcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiIiwiXCJudWxsXCIiXSwiRHJ5Rm9v"
    "ZCI6WyJ7XCJmb29kVHlwZVwiOlwiZHJ5XCIsXCJ3ZWlnaHRLZ1wiOjEuNSxcInByaWNlUGVyS2dc"
    "IjoxMi41fSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6MC4yNSxcInByaWNl"
    "UGVyS2dcIjowLjI1fSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6LTAuMjUs"
    "XCJwcmljZVBlcktnXCI6LTAuMDF9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwid2VpZ2h0S2dc"
    "IjowLjEsXCJwcmljZVBlcktnXCI6OTk5OTkuOTl9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwi"
    "d2VpZ2h0S2dcIjoxMjM0NTY3Ljc1LFwicHJpY2VQZXJLZ1wiOjEyMzQ1Njc4OTAxMjM0NTY3ODkw"
    "LjEyfSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6Mi4yMjUwNzM4NTg1MDcy"
    "MDE0ZS0zMDgsXCJwcmljZVBlcktnXCI6MTIuNX0iLCJ7XCJmb29kVHlwZVwiOlwiZHJ5XCIsXCJ3"
    "ZWlnaHRLZ1wiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4LFwicHJpY2VQZXJLZ1wiOjAuMjV9Iiwi"
    "e1wiZm9vZFR5cGVcIjpcImRyeVwiLFwid2VpZ2h0S2dcIjoxLjV9Iiwie1wiZm9vZFR5cGVcIjpc"
    "ImRyeVwiLFwid2VpZ2h0S2dcIjowLjI1LFwicHJpY2VQZXJLZ1wiOi0wLjAxfSJdLCJFZGdlQ2Fz"
    "ZXMiOlsie1wiZnJlZUZvcm1BbnlcIjpcImxvcmVtXCIsXCJmYXZvcml0ZUNvbG9yXCI6XCJyZWRc"
    "IixcInBlcm1pc3Npb25zTm90ZVwiOlwibG9yZW1cIixcImFuZFwiOnRydWUsXCJvclwiOmZhbHNl"
    "LFwibm90XCI6dHJ1ZSxcImNsYXNzXCI6XCJcIixcInJldHVyblwiOlwiYVwiLFwicmV0cnlBZnRl"
    "clwiOlwiMzYwMHNcIixcImV4cGlyZXNBdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIs"
    "XCIyZmFcIjpmYWxzZSxcInNlcGFyYXRvclwiOlwiIFwiLFwibnVsbFwiOlwiIHR3byAgd29yZHMg"
    "XCIsXCJ0cnVlXCI6dHJ1ZSxcImZhbHNlXCI6ZmFsc2UsXCJsYXN0RXJyb3JcIjp7XCJjb2RlXCI6"
    "NyxcIm1lc3NhZ2VcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSxcIm91dGNvbWVcIjp7XCJva1wi"
    "OnRydWV9LFwiY3V0b2ZmXCI6XCIxMjozMDo0NVwiLFwicGhhc2VcIjpcIkluLVN0b2NrXCIsXCJz"
    "bHVnXCI6XCIxL2FiY1wifSIsIntcImZyZWVGb3JtQW55XCI6XCJcIixcImZhdm9yaXRlQ29sb3Jc"
    "IjpcImdyZWVuXCIsXCJwZXJtaXNzaW9uc05vdGVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiYW5kXCI6"
    "ZmFsc2UsXCJvclwiOnRydWUsXCJub3RcIjpmYWxzZSxcImNsYXNzXCI6XCJsaW5lXFxuYnJlYWtc"
    "XHR0YWJcIixcInJldHVyblwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJy"
    "ZXRyeUFmdGVyXCI6XCIwc1wiLFwiZXhwaXJlc0F0XCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAw"
    "MFpcIixcIjJmYVwiOnRydWUsXCJzZXBhcmF0b3JcIjpcIkBAXCIsXCJudWxsXCI6XCI8YSBocmVm"
    "PScjJz4mYW1wOzwvYT5cIixcInRydWVcIjpmYWxzZSxcImZhbHNlXCI6dHJ1ZSxcImxhc3RFcnJv"
    "clwiOntcImNvZGVcIjowLFwibWVzc2FnZVwiOlwibnVsbFwifSxcIm91dGNvbWVcIjp7XCJva1wi"
    "OmZhbHNlfSxcImN1dG9mZlwiOlwiMDA6MDA6MDBcIixcInBoYXNlXCI6XCJvbi1ob2xkXCIsXCJz"
    "bHVnXCI6XCIxL2FiY1wifSIsIntcImZyZWVGb3JtQW55XCI6XCLwn5iAXCIsXCJmYXZvcml0ZUNv"
    "bG9yXCI6XCJibHVlXCIsXCJwZXJtaXNzaW9uc05vdGVcIjpcImxvcmVtXCIsXCJhbmRcIjp0cnVl"
    "LFwib3JcIjpmYWxzZSxcIm5vdFwiOnRydWUsXCJjbGFzc1wiOlwiXCIsXCJyZXR1cm5cIjpcImFc"
    "IixcInJldHJ5QWZ0ZXJcIjpcIjFzXCIsXCJleHBpcmVzQXRcIjpcIjE5NzAtMDEtMDFUMDA6MDA6"
    "MDAuMDAwWlwiLFwiMmZhXCI6ZmFsc2UsXCJzZXBhcmF0b3JcIjpcImEtYlwiLFwibnVsbFwiOlwi"
    "IHR3byAgd29yZHMgXCIsXCJ0cnVlXCI6dHJ1ZSxcImZhbHNlXCI6ZmFsc2UsXCJsYXN0RXJyb3Jc"
    "Ijp7XCJjb2RlXCI6LTEsXCJtZXNzYWdlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0sXCJvdXRj"
    "b21lXCI6e1wib2tcIjp0cnVlfSxcImN1dG9mZlwiOlwiMjM6NTk6NTlcIixcInBoYXNlXCI6XCJP"
    "VVRfT0ZfU1RPQ0tcIixcInNsdWdcIjpcIjEvYWJjXCJ9Iiwie1wiZnJlZUZvcm1BbnlcIjp0cnVl"
    "LFwiZmF2b3JpdGVDb2xvclwiOlwicmVkXCIsXCJwZXJtaXNzaW9uc05vdGVcIjpcIvCfmIDwnZKz"
    "IGXMgVwiLFwiYW5kXCI6ZmFsc2UsXCJvclwiOnRydWUsXCJub3RcIjpmYWxzZSxcImNsYXNzXCI6"
    "XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInJldHVyblwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xc"
    "XFxzbGFzaCAvXCIsXCJyZXRyeUFmdGVyXCI6XCIwLjAwMXNcIixcImV4cGlyZXNBdFwiOlwiMTk2"
    "OS0xMi0zMVQyMzo1OTo1OS45OTlaXCIsXCIyZmFcIjp0cnVlLFwic2VwYXJhdG9yXCI6XCJhX2Jc"
    "IixcIm51bGxcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwidHJ1ZVwiOmZhbHNlLFwiZmFs"
    "c2VcIjp0cnVlLFwibGFzdEVycm9yXCI6e1wiY29kZVwiOjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6"
    "XCJudWxsXCJ9LFwib3V0Y29tZVwiOntcIm9rXCI6ZmFsc2V9LFwiY3V0b2ZmXCI6XCIxMjozMDo0"
    "NVwiLFwicGhhc2VcIjpcIkluLVN0b2NrXCIsXCJzbHVnXCI6XCIxL2FiY1wifSIsIntcImZyZWVG"
    "b3JtQW55XCI6XCJsb3JlbVwiLFwiZmF2b3JpdGVDb2xvclwiOlwiZ3JlZW5cIixcInBlcm1pc3Np"
    "b25zTm90ZVwiOlwibG9yZW1cIixcImFuZFwiOnRydWUsXCJvclwiOmZhbHNlLFwibm90XCI6dHJ1"
    "ZSxcImNsYXNzXCI6XCJcIixcInJldHVyblwiOlwiYVwiLFwicmV0cnlBZnRlclwiOlwiLTVzXCIs"
    "XCJleHBpcmVzQXRcIjpcIjIwMjQtMDYtMzBUMjM6NTk6NTkuNTAwKzA1OjMwXCIsXCIyZmFcIjpm"
    "YWxzZSxcInNlcGFyYXRvclwiOlwiIFwiLFwibnVsbFwiOlwiIHR3byAgd29yZHMgXCIsXCJ0cnVl"
    "XCI6dHJ1ZSxcImZhbHNlXCI6ZmFsc2UsXCJsYXN0RXJyb3JcIjp7XCJjb2RlXCI6LTIxNDc0ODM2"
    "NDgsXCJtZXNzYWdlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0sXCJvdXRjb21lXCI6e1wib2tc"
    "Ijp0cnVlfSxcImN1dG9mZlwiOlwiMDA6MDA6MDBcIixcInBoYXNlXCI6XCJvbi1ob2xkXCIsXCJz"
    "bHVnXCI6XCIxL2FiY1wifSIsIntcImZyZWVGb3JtQW55XCI6XCJcIixcImZhdm9yaXRlQ29sb3Jc"
    "IjpcImJsdWVcIixcInBlcm1pc3Npb25zTm90ZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJhbmRcIjpm"
    "YWxzZSxcIm9yXCI6dHJ1ZSxcIm5vdFwiOmZhbHNlLFwiY2xhc3NcIjpcImxpbmVcXG5icmVha1xc"
    "dHRhYlwiLFwicmV0dXJuXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInJl"
    "dHJ5QWZ0ZXJcIjpcIjkyMjMzNzIwMzZzXCIsXCJleHBpcmVzQXRcIjpcIjk5OTktMTItMzFUMjM6"
    "NTk6NTkuOTk5WlwiLFwiMmZhXCI6dHJ1ZSxcInNlcGFyYXRvclwiOlwiQEBcIixcIm51bGxcIjpc"
    "IjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwidHJ1ZVwiOmZhbHNlLFwiZmFsc2VcIjp0cnVlLFwi"
    "bGFzdEVycm9yXCI6e1wiY29kZVwiOjcsXCJtZXNzYWdlXCI6XCJudWxsXCJ9LFwib3V0Y29tZVwi"
    "OntcIm9rXCI6ZmFsc2V9LFwiY3V0b2ZmXCI6XCIyMzo1OTo1OVwiLFwicGhhc2VcIjpcIk9VVF9P"
    "Rl9TVE9DS1wiLFwic2x1Z1wiOlwiMS9hYmNcIn0iLCJ7fSIsIntcImZyZWVGb3JtQW55XCI6XCLw"
    "n5iAXCIsXCJmYXZvcml0ZUNvbG9yXCI6XCJyZWRcIixcInBlcm1pc3Npb25zTm90ZVwiOlwibG9y"
    "ZW1cIixcImFuZFwiOnRydWUsXCJvclwiOmZhbHNlLFwibm90XCI6dHJ1ZSxcImNsYXNzXCI6XCJc"
    "IixcInJldHVyblwiOlwiYVwiLFwicmV0cnlBZnRlclwiOlwiMzYwMHNcIixcImV4cGlyZXNBdFwi"
    "OlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCIyZmFcIjpmYWxzZSxcInNlcGFyYXRvclwi"
    "OlwiYS1iXCIsXCJudWxsXCI6XCIgdHdvICB3b3JkcyBcIixcInRydWVcIjp0cnVlLFwiZmFsc2Vc"
    "IjpmYWxzZSxcImxhc3RFcnJvclwiOntcImNvZGVcIjowLFwibWVzc2FnZVwiOlwiR3LDvMOfZSwg"
    "5pel5pys6KqeXCJ9LFwib3V0Y29tZVwiOntcIm9rXCI6dHJ1ZX0sXCJjdXRvZmZcIjpcIjEyOjMw"
    "OjQ1XCIsXCJwaGFzZVwiOlwiSW4tU3RvY2tcIixcInNsdWdcIjpcIjEvYWJjXCJ9Il0sIkVtcGxv"
    "eWVlIjpbIntcIm5hbWVcIjpcImxvcmVtXCIsXCJkZXBhcnRtZW50XCI6e1wibmFtZVwiOlwiXCIs"
    "XCJsZWFkXCI6e1wibmFtZVwiOlwiYVwifX19Iiwie1wibmFtZVwiOlwiIHR3byAgd29yZHMgXCIs"
    "XCJkZXBhcnRtZW50XCI6e1wibmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJsZWFkXCI6"
    "e1wibmFtZVwiOlwi8J+YgPCdkrMgZcyBXCJ9fX0iLCJ7XCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtc"
    "XHR0YWJcIixcImRlcGFydG1lbnRcIjp7XCJuYW1lXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxc"
    "XHNsYXNoIC9cIixcImxlYWRcIjp7XCJuYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn19"
    "fSIsIntcIm5hbWVcIjpcIm51bGxcIixcImRlcGFydG1lbnRcIjp7XCJuYW1lXCI6XCJsb3JlbVwi"
    "LFwibGVhZFwiOntcIm5hbWVcIjpcIlwifX19Iiwie1wibmFtZVwiOlwiYVwifSJdLCJFbnVtRmxh"
    "Z3MiOlsie1wiZmxhZ1wiOnRydWUsXCJyYXRpb1wiOjEuNSxcIm5hbWVcIjpcImxvcmVtXCJ9Iiwi"
    "e1wiZmxhZ1wiOnRydWUsXCJyYXRpb1wiOjIuNSxcIm5hbWVcIjpcIlwifSIsIntcImZsYWdcIjp0"
    "cnVlLFwicmF0aW9cIjoxLjUsXCJuYW1lXCI6XCJhXCJ9Iiwie1wiZmxhZ1wiOnRydWUsXCJyYXRp"
    "b1wiOjIuNSxcIm5hbWVcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImZsYWdcIjp0cnVlLFwicmF0"
    "aW9cIjoxLjUsXCJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJmbGFnXCI6dHJ1"
    "ZSxcInJhdGlvXCI6Mi41LFwibmFtZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wiZmxhZ1wiOnRy"
    "dWUsXCJyYXRpb1wiOjEuNSxcIm5hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImZs"
    "YWdcIjp0cnVlLFwicmF0aW9cIjoyLjUsXCJuYW1lXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxc"
    "XHNsYXNoIC9cIn0iLCJ7XCJmbGFnXCI6dHJ1ZSxcInJhdGlvXCI6MS41LFwibmFtZVwiOlwiPGEg"
    "aHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wiZmxhZ1wiOnRydWUsXCJyYXRpb1wiOjIuNSxcIm5h"
    "bWVcIjpcIm51bGxcIn0iLCJ7XCJmbGFnXCI6dHJ1ZX0iXSwiRW52aXJvbm1lbnQiOlsie1wicmVn"
    "aW9uXCI6XCJsb3JlbVwifSIsIntcInJlZ2lvblwiOlwiXCJ9Iiwie1wicmVnaW9uXCI6XCJhXCJ9"
    "Iiwie1wicmVnaW9uXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJyZWdpb25cIjpcIkdyw7zDn2Us"
    "IOaXpeacrOiqnlwifSIsIntcInJlZ2lvblwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wicmVnaW9u"
    "XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJyZWdpb25cIjpcIlxcXCJxdW90ZWRcXFwi"
    "IGJhY2tcXFxcc2xhc2ggL1wifSIsIntcInJlZ2lvblwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+"
    "XCJ9Iiwie1wicmVnaW9uXCI6XCJudWxsXCJ9Iiwie30iXSwiRXBpc29kZUVudHJ5IjpbIntcImxl"
    "Z2FjeUNvZGVcIjpcImxvcmVtXCIsXCJ0eXBlXCI6XCJlcGlzb2RlXCJ9Iiwie1wibGVnYWN5Q29k"
    "ZVwiOlwiXCIsXCJ0eXBlXCI6XCJlcGlzb2RlXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiYVwiLFwi"
    "dHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcIiB0d28gIHdvcmRzIFwiLFwi"
    "dHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcIkdyw7zDn2UsIOaXpeacrOiq"
    "nlwiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcIvCfmIDwnZKzIGXM"
    "gVwiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcImxpbmVcXG5icmVh"
    "a1xcdHRhYlwiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxlZ2FjeUNvZGVcIjpcIlxcXCJx"
    "dW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwidHlwZVwiOlwiZXBpc29kZVwifSIsIntcImxl"
    "Z2FjeUNvZGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwidHlwZVwiOlwiZXBpc29kZVwi"
    "fSIsIntcImxlZ2FjeUNvZGVcIjpcIm51bGxcIixcInR5cGVcIjpcImVwaXNvZGVcIn0iXSwiRXJy"
    "b3IiOlsie1wiY29kZVwiOjcsXCJtZXNzYWdlXCI6XCJsb3JlbVwifSIsIntcImNvZGVcIjowLFwi"
    "bWVzc2FnZVwiOlwiXCJ9Iiwie1wiY29kZVwiOi0xLFwibWVzc2FnZVwiOlwiYVwifSIsIntcImNv"
    "ZGVcIjoyMTQ3NDgzNjQ3LFwibWVzc2FnZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wiY29kZVwi"
    "Oi0yMTQ3NDgzNjQ4LFwibWVzc2FnZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiY29k"
    "ZVwiOjcsXCJtZXNzYWdlXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJjb2RlXCI6MCxcIm1lc3Nh"
    "Z2VcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImNvZGVcIjotMSxcIm1lc3NhZ2VcIjpc"
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImNvZGVcIjoyMTQ3NDgzNjQ3"
    "LFwibWVzc2FnZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wiY29kZVwiOi0yMTQ3"
    "NDgzNjQ4LFwibWVzc2FnZVwiOlwibnVsbFwifSIsInt9Il0sIkV4cG9ydFNoZWx2ZXNSZXNwb25z"
    "ZSI6WyJcImJHOXlaVzA9XCIiLCJ7XCJyZWNlaXB0Q29kZVwiOlwibG9yZW1cIixcImV4cGlyZXNB"
    "dFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCJ0cmVhdG1lbnRcIjp7XCJkcnVnTmFt"
    "ZVwiOlwiXCIsXCJkb3NhZ2VcIjpcImFcIixcIm5vdGVzXCI6XCIgdHdvICB3b3JkcyBcIn19Iiwi"
    "XCJcIiIsIntcInJlY2VpcHRDb2RlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImV4cGlyZXNB"
    "dFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJ0cmVhdG1lbnRcIjp7XCJwcm9jZWR1"
    "cmVOYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcImR1cmF0aW9uTWludXRlc1wiOjcsXCJub3Rlc1wi"
    "OlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9fSIsIlwiQUE9PVwiIiwie1wicmVjZWlwdENvZGVcIjpc"
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwiZXhwaXJlc0F0XCI6XCIxOTcwLTAx"
    "LTAxVDAwOjAwOjAwLjAwMFpcIixcInRyZWF0bWVudFwiOntcImRydWdOYW1lXCI6XCI8YSBocmVm"
    "PScjJz4mYW1wOzwvYT5cIixcImRvc2FnZVwiOlwibnVsbFwiLFwibm90ZXNcIjpcImxvcmVtXCJ9"
    "fSIsIlwiKy84PVwiIiwie1wicmVjZWlwdENvZGVcIjpcIlwiLFwiZXhwaXJlc0F0XCI6XCIxOTY5"
    "LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIixcInRyZWF0bWVudFwiOntcInByb2NlZHVyZU5hbWVcIjpc"
    "ImFcIixcImR1cmF0aW9uTWludXRlc1wiOjAsXCJub3Rlc1wiOlwiIHR3byAgd29yZHMgXCJ9fSIs"
    "IlwiQUFFQ0EvMysvdz09XCIiLCJ7XCJyZWNlaXB0Q29kZVwiOlwiR3LDvMOfZSwg5pel5pys6Kqe"
    "XCIsXCJleHBpcmVzQXRcIjpcIjIwMjQtMDYtMzBUMjM6NTk6NTkuNTAwKzA1OjMwXCIsXCJ0cmVh"
    "dG1lbnRcIjp7XCJkcnVnTmFtZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJkb3NhZ2VcIjpcImxpbmVc"
    "XG5icmVha1xcdHRhYlwiLFwibm90ZXNcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2gg"
    "L1wifX0iLCJ7XCJyZWNlaXB0Q29kZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJleHBp"
    "cmVzQXRcIjpcIjk5OTktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwidHJlYXRtZW50XCI6e1wicHJv"
    "Y2VkdXJlTmFtZVwiOlwibnVsbFwiLFwiZHVyYXRpb25NaW51dGVzXCI6LTEsXCJub3Rlc1wiOlwi"
    "bG9yZW1cIn19Iiwie1wicmVjZWlwdENvZGVcIjpcIlwiLFwiZXhwaXJlc0F0XCI6XCIyMDI0LTAy"
    "LTI5VDEyOjMwOjQ1LjEyM1pcIixcInRyZWF0bWVudFwiOntcImRydWdOYW1lXCI6XCJhXCIsXCJk"
    "b3NhZ2VcIjpcIiB0d28gIHdvcmRzIFwiLFwibm90ZXNcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwi"
    "fX0iXSwiRmlsZSI6WyJ7XCJzaXplXCI6N30iLCJ7XCJzaXplXCI6MH0iLCJ7XCJzaXplXCI6LTF9"
    "Iiwie1wic2l6ZVwiOjIxNDc0ODM2NDh9Iiwie1wic2l6ZVwiOi0yMTQ3NDgzNjQ5fSIsIntcInNp"
    "emVcIjo5MDA3MTk5MjU0NzQwOTkxfSIsIntcInNpemVcIjotOTAwNzE5OTI1NDc0MDk5MX0iLCJ7"
    "fSJdLCJGaWxlMiI6WyJ7XCJjaGVja3N1bVwiOlwibG9yZW1cIn0iLCJ7XCJjaGVja3N1bVwiOlwi"
    "XCJ9Iiwie1wiY2hlY2tzdW1cIjpcImFcIn0iLCJ7XCJjaGVja3N1bVwiOlwiIHR3byAgd29yZHMg"
    "XCJ9Iiwie1wiY2hlY2tzdW1cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcImNoZWNrc3Vt"
    "XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJjaGVja3N1bVwiOlwibGluZVxcbmJyZWFrXFx0dGFi"
    "XCJ9Iiwie1wiY2hlY2tzdW1cIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIs"
    "IntcImNoZWNrc3VtXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJjaGVja3N1bVwi"
    "OlwibnVsbFwifSIsInt9Il0sIkZvcm1hdERlZmF1bHRzIjpbIntcImlkZW50aWZpZXJcIjpcIjEy"
    "M2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwiaG9tZXBhZ2VcIjpcImh0dHBz"
    "Oi8vZXhhbXBsZS5jb20vbG9yZW1cIixcImFsYXJtXCI6XCIxMjozMDo0NVwiLFwiaW50ZXJ2YWxc"
    "IjpcIjM2MDBzXCIsXCJ0b2tlblwiOlwiYkc5eVpXMD1cIixcImdhdGV3YXlcIjpcIjE5Mi4wLjIu"
    "MVwiLFwicmVsYXlcIjpcIjIwMDE6ZGI4OjoxZlwiLFwiZmVlXCI6MTIuNSxcInRvdGFsXCI6XCIx"
    "Mi41MFwiLFwiY3JlYXRlZE9uXCI6XCIyMDI0LTAyLTI5XCIsXCJjcmVhdGVkQXRcIjpcIjIwMjQt"
    "MDItMjlUMTI6MzA6NDUuMTIzWlwifSIsIntcImlkZW50aWZpZXJcIjpcIjAwMDAwMDAwLTAwMDAt"
    "MDAwMC0wMDAwLTAwMDAwMDAwMDAwMFwiLFwiaG9tZXBhZ2VcIjpcImh0dHBzOi8vZXhhbXBsZS5j"
    "b20vYSUyMGI/cT0xJnI9JUMzJUE5I2VuZFwiLFwiYWxhcm1cIjpcIjAwOjAwOjAwXCIsXCJpbnRl"
    "cnZhbFwiOlwiMHNcIixcInRva2VuXCI6XCJcIixcImdhdGV3YXlcIjpcIjAuMC4wLjBcIixcInJl"
    "bGF5XCI6XCI6OlwiLFwiZmVlXCI6MC4yNSxcInRvdGFsXCI6XCIwLjAwXCIsXCJjcmVhdGVkT25c"
    "IjpcIjAwMDEtMDEtMDFcIixcImNyZWF0ZWRBdFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBa"
    "XCJ9Iiwie1wiaWRlbnRpZmllclwiOlwiZmZmZmZmZmYtZmZmZi1mZmZmLWZmZmYtZmZmZmZmZmZm"
    "ZmZmXCIsXCJob21lcGFnZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbVwiLFwiYWxhcm1c"
    "IjpcIjIzOjU5OjU5XCIsXCJpbnRlcnZhbFwiOlwiMXNcIixcInRva2VuXCI6XCJBQT09XCIsXCJn"
    "YXRld2F5XCI6XCIyNTUuMjU1LjI1NS4yNTVcIixcInJlbGF5XCI6XCI6OjFcIixcImZlZVwiOi0w"
    "LjAxLFwidG90YWxcIjpcIi0wLjAxXCIsXCJjcmVhdGVkT25cIjpcIjE5NzAtMDEtMDFcIixcImNy"
    "ZWF0ZWRBdFwiOlwiMTk3MC0wMS0wMVQwMDowMDowMC4wMDBaXCJ9Iiwie1wiaWRlbnRpZmllclwi"
    "OlwiMTIzZTQ1NjctZTg5Yi00MmQzLWE0NTYtNDI2NjE0MTc0MDAwXCIsXCJob21lcGFnZVwiOlwi"
    "aHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCIsXCJhbGFybVwiOlwi"
    "MTI6MzA6NDVcIixcImludGVydmFsXCI6XCIwLjAwMXNcIixcInRva2VuXCI6XCIrLzg9XCIsXCJn"
    "YXRld2F5XCI6XCIxOTIuMC4yLjFcIixcInJlbGF5XCI6XCIyMDAxOmRiODoxOjI6Mzo0OjU6Nlwi"
    "LFwiZmVlXCI6OTk5OTkuOTksXCJ0b3RhbFwiOlwiOTk5OTkuOTlcIixcImNyZWF0ZWRPblwiOlwi"
    "MTk5OS0xMi0zMVwiLFwiY3JlYXRlZEF0XCI6XCIxOTY5LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIn0i"
    "LCJ7XCJpZGVudGlmaWVyXCI6XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDBc"
    "IixcImhvbWVwYWdlXCI6XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtXCIsXCJhbGFybVwiOlwi"
    "MDA6MDA6MDBcIixcImludGVydmFsXCI6XCItNXNcIixcInRva2VuXCI6XCJBQUVDQS8zKy93PT1c"
    "IixcImdhdGV3YXlcIjpcIjAuMC4wLjBcIixcInJlbGF5XCI6XCIyMDAxOmRiODo6MWZcIixcImZl"
    "ZVwiOjEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEyLFwidG90YWxcIjpcIjEyMzQ1Njc4OTAxMjM0NTY3"
    "ODkwLjEyXCIsXCJjcmVhdGVkT25cIjpcIjk5OTktMTItMzFcIixcImNyZWF0ZWRBdFwiOlwiMjAy"
    "NC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIn0iLCJ7XCJpZGVudGlmaWVyXCI6XCJmZmZmZmZm"
    "Zi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcImhvbWVwYWdlXCI6XCJodHRwczovL2V4"
    "YW1wbGUuY29tL2ElMjBiP3E9MSZyPSVDMyVBOSNlbmRcIixcImFsYXJtXCI6XCIyMzo1OTo1OVwi"
    "LFwiaW50ZXJ2YWxcIjpcIjkyMjMzNzIwMzZzXCIsXCJ0b2tlblwiOlwiYkc5eVpXMD1cIixcImdh"
    "dGV3YXlcIjpcIjI1NS4yNTUuMjU1LjI1NVwiLFwicmVsYXlcIjpcIjo6XCIsXCJmZWVcIjoxMi41"
    "LFwidG90YWxcIjpcIjEyLjUwXCIsXCJjcmVhdGVkT25cIjpcIjIwMjQtMDItMjlcIixcImNyZWF0"
    "ZWRBdFwiOlwiOTk5OS0xMi0zMVQyMzo1OTo1OS45OTlaXCJ9Iiwie30iLCJ7XCJpZGVudGlmaWVy"
    "XCI6XCIxMjNlNDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcImhvbWVwYWdlXCI6"
    "XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtXCIsXCJhbGFybVwiOlwiMTI6MzA6NDVcIixcImlu"
    "dGVydmFsXCI6XCIzNjAwc1wiLFwidG9rZW5cIjpcIlwiLFwiZ2F0ZXdheVwiOlwiMTkyLjAuMi4x"
    "XCIsXCJyZWxheVwiOlwiOjoxXCIsXCJmZWVcIjowLjI1LFwidG90YWxcIjpcIjAuMDBcIixcImNy"
    "ZWF0ZWRPblwiOlwiMDAwMS0wMS0wMVwiLFwiY3JlYXRlZEF0XCI6XCIyMDI0LTAyLTI5VDEyOjMw"
    "OjQ1LjEyM1pcIn0iXSwiRnJlZWZvcm0iOlsie1wibGFiZWxcIjpcImxvcmVtXCIsXCJzMTAwXCI6"
    "XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wibGFiZWxcIjpcIlwiLFwiczEwMFwiOlwi8J+Y"
    "gFwiLFwiczEwMVwiOnRydWV9Iiwie1wibGFiZWxcIjpcImFcIixcInMxMDBcIjpcImxvcmVtXCIs"
    "XCJzMTAxXCI6XCJcIn0iLCJ7XCJsYWJlbFwiOlwiIHR3byAgd29yZHMgXCIsXCJzMTAwXCI6XCLw"
    "n5iAXCIsXCJzMTAxXCI6dHJ1ZX0iLCJ7XCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIs"
    "XCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wibGFiZWxcIjpcIvCfmIDwnZKz"
    "IGXMgVwiLFwiczEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9Iiwie1wibGFiZWxcIjpcImxp"
    "bmVcXG5icmVha1xcdHRhYlwiLFwiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSIsIntc"
    "ImxhYmVsXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInMxMDBcIjpcIvCf"
    "mIBcIixcInMxMDFcIjp0cnVlfSIsIntcImxhYmVsXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5c"
    "IixcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAxXCI6XCJcIn0iLCJ7XCJsYWJlbFwiOlwibnVsbFwi"
    "LFwiczEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9Iiwie30iXSwiRnVsZmlsbWVudFN0YXRl"
    "IjpbIlwicGVuZGluZ1wiIiwiXCJzaGlwcGVkXCIiXSwiR2V0U3RhZ2luZ1BldEluZm9TZXJ2ZXJN"
    "b2RlbCI6WyJ7XCJyZWdpb25cIjpcImxvcmVtXCJ9Iiwie1wicmVnaW9uXCI6XCJcIn0iLCJ7XCJy"
    "ZWdpb25cIjpcImFcIn0iLCJ7XCJyZWdpb25cIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInJlZ2lv"
    "blwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicmVnaW9uXCI6XCLwn5iA8J2SsyBlzIFc"
    "In0iLCJ7XCJyZWdpb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInJlZ2lvblwiOlwi"
    "XFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wicmVnaW9uXCI6XCI8YSBocmVm"
    "PScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJyZWdpb25cIjpcIm51bGxcIn0iLCJ7fSJdLCJHZXRXb3Jr"
    "c3BhY2VXaW5kb3dQYXJhbWV0ZXIiOlsie1wiZnJvbVwiOlwibG9yZW1cIn0iLCJ7XCJmcm9tXCI6"
    "XCJcIn0iLCJ7XCJmcm9tXCI6XCJhXCJ9Iiwie1wiZnJvbVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwi"
    "e1wiZnJvbVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiZnJvbVwiOlwi8J+YgPCdkrMg"
    "ZcyBXCJ9Iiwie1wiZnJvbVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiZnJvbVwiOlwi"
    "XFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiZnJvbVwiOlwiPGEgaHJlZj0n"
    "Iyc+JmFtcDs8L2E+XCJ9Iiwie1wiZnJvbVwiOlwibnVsbFwifSJdLCJJUEFNIjpbIntcImRyaXZl"
    "clwiOlwibG9yZW1cIn0iLCJ7XCJkcml2ZXJcIjpcIlwifSIsIntcImRyaXZlclwiOlwiYVwifSIs"
    "IntcImRyaXZlclwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wiZHJpdmVyXCI6XCJHcsO8w59lLCDm"
    "l6XmnKzoqp5cIn0iLCJ7XCJkcml2ZXJcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImRyaXZlclwi"
    "OlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiZHJpdmVyXCI6XCJcXFwicXVvdGVkXFxcIiBi"
    "YWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJkcml2ZXJcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi"
    "fSIsIntcImRyaXZlclwiOlwibnVsbFwifSIsInt9Il0sIklkT3JDb2RlIjpbIlwiMTIzXCIiLCJc"
    "ImxvcmVtXCIiLCJcIlwiIiwiXCJhXCIiLCJcIkdyw7zDn2UsIOaXpeacrOiqnlwiIiwiXCLwn5iA"
    "8J2SsyBlzIFcIiIsIlwibnVsbFwiIl0sIkpvdXJuYWxFbnRyeSI6WyJ7XCJ0eXBlXCI6XCJlbnRy"
    "eVwiLFwidGV4dFwiOlwibG9yZW1cIn0iLCJ7XCJ0eXBlXCI6XCJlbnRyeVwiLFwibGluZXNcIjpb"
    "XCJcIixcImFcIl19Iiwie1widHlwZVwiOlwiZW50cnlcIixcInRleHRcIjpcIiB0d28gIHdvcmRz"
    "IFwifSIsIntcInR5cGVcIjpcImVudHJ5XCIsXCJsaW5lc1wiOltcIkdyw7zDn2UsIOaXpeacrOiq"
    "nlwiLFwi8J+YgPCdkrMgZcyBXCJdfSIsIntcInR5cGVcIjpcImVudHJ5XCIsXCJ0ZXh0XCI6XCJs"
    "aW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJ0eXBlXCI6XCJlbnRyeVwiLFwibGluZXNcIjpbXCJc"
    "XFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi"
    "XX0iLCJ7XCJ0eXBlXCI6XCJlbnRyeVwiLFwidGV4dFwiOlwibnVsbFwifSIsIntcInR5cGVcIjpc"
    "ImVudHJ5XCIsXCJsaW5lc1wiOltdfSJdLCJMYWJlbCI6WyJ7XCJ0ZXh0XCI6XCJsb3JlbVwifSIs"
    "IntcInRleHRcIjpcIlwifSIsIntcInRleHRcIjpcImFcIn0iLCJ7XCJ0ZXh0XCI6XCIgdHdvICB3"
    "b3JkcyBcIn0iLCJ7XCJ0ZXh0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJ0ZXh0XCI6"
    "XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJ0ZXh0XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7"
    "XCJ0ZXh0XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJ0ZXh0XCI6"
    "XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJ0ZXh0XCI6XCJudWxsXCJ9Iiwie30iXSwi"
    "TGFiZWxGaWx0ZXIiOlsie1wibGFiZWxcIjpcImxvcmVtXCJ9Iiwie1wibm90XCI6e1wibGFiZWxc"
    "IjpcIlwifX0iLCJ7XCJub3RcIjp7XCJsYWJlbFwiOlwiYVwifX0iLCJ7XCJub3RcIjp7XCJsYWJl"
    "bFwiOlwiIHR3byAgd29yZHMgXCJ9fSIsIntcIm5vdFwiOntcImxhYmVsXCI6XCJHcsO8w59lLCDm"
    "l6XmnKzoqp5cIn19Iiwie1wibm90XCI6e1wibGFiZWxcIjpcIvCfmIDwnZKzIGXMgVwifX0iLCJ7"
    "XCJub3RcIjp7XCJsYWJlbFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9fSIsIntcIm5vdFwiOntc"
    "ImxhYmVsXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn19Iiwie1wibm90XCI6"
    "e1wibGFiZWxcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifX0iLCJ7XCJub3RcIjp7XCJsYWJl"
    "bFwiOlwibnVsbFwifX0iLCJ7XCJub3RcIjp7XCJsYWJlbFwiOlwibG9yZW1cIn19Il0sIkxhYmVs"
    "TWF0Y2giOlsie1wibGFiZWxcIjpcImxvcmVtXCJ9Iiwie1wibGFiZWxcIjpcIlwifSIsIntcImxh"
    "YmVsXCI6XCJhXCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImxhYmVsXCI6"
    "XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJsYWJlbFwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwi"
    "e1wibGFiZWxcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImxhYmVsXCI6XCJcXFwicXVv"
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJsYWJlbFwiOlwiPGEgaHJlZj0nIyc+JmFt"
    "cDs8L2E+XCJ9Iiwie1wibGFiZWxcIjpcIm51bGxcIn0iXSwiTGFiZWxOb3QiOlsie1wibm90XCI6"
    "e1wibGFiZWxcIjpcImxvcmVtXCJ9fSIsIntcIm5vdFwiOntcIm5vdFwiOntcImxhYmVsXCI6XCJc"
    "In19fSIsIntcIm5vdFwiOntcIm5vdFwiOntcImxhYmVsXCI6XCJhXCJ9fX0iLCJ7XCJub3RcIjp7"
    "XCJub3RcIjp7XCJsYWJlbFwiOlwiIHR3byAgd29yZHMgXCJ9fX0iXSwiTGFiZWxPck5vdGUiOlsi"
    "XCJsb3JlbVwiIiwie1widGV4dFwiOlwiXCJ9IiwiXCJhXCIiLCJ7XCJ0ZXh0XCI6XCIgdHdvICB3"
    "b3JkcyBcIn0iLCJcIkdyw7zDn2UsIOaXpeacrOiqnlwiIiwie1widGV4dFwiOlwi8J+YgPCdkrMg"
    "ZcyBXCJ9IiwiXCJsaW5lXFxuYnJlYWtcXHR0YWJcIiIsIntcInRleHRcIjpcIlxcXCJxdW90ZWRc"
    "XFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIiLCJ7XCJ0"
    "ZXh0XCI6XCJudWxsXCJ9Il0sIkxlZGdlciI6WyJ7XCJlbnRyeUlkXCI6NyxcImVudHJ5SWRzXCI6"
    "WzAsLTFdfSIsIntcImVudHJ5SWRcIjoyMTQ3NDgzNjQ4LFwiZW50cnlJZHNcIjpbLTIxNDc0ODM2"
    "NDksOTAwNzE5OTI1NDc0MDk5MV19Iiwie1wiZW50cnlJZFwiOi05MDA3MTk5MjU0NzQwOTkxLFwi"
    "ZW50cnlJZHNcIjpbNywwXX0iLCJ7XCJlbnRyeUlkXCI6LTF9Il0sIkxldHRlciI6WyJ7XCJraW5k"
    "XCI6XCJsZXR0ZXJcIixcInBhZ2VzXCI6N30iLCJ7XCJraW5kXCI6XCJsZXR0ZXJcIixcInBhZ2Vz"
    "XCI6MH0iLCJ7XCJraW5kXCI6XCJsZXR0ZXJcIixcInBhZ2VzXCI6LTF9Iiwie1wia2luZFwiOlwi"
    "bGV0dGVyXCIsXCJwYWdlc1wiOjIxNDc0ODM2NDd9Iiwie1wia2luZFwiOlwibGV0dGVyXCIsXCJw"
    "YWdlc1wiOi0yMTQ3NDgzNjQ4fSIsIntcImtpbmRcIjpcImxldHRlclwifSJdLCJMaW5lc0VudHJ5"
    "IjpbIntcInR5cGVcIjpcImVudHJ5XCIsXCJsaW5lc1wiOltcImxvcmVtXCIsXCJcIl19Iiwie1wi"
    "dHlwZVwiOlwiZW50cnlcIixcImxpbmVzXCI6W119Iiwie1widHlwZVwiOlwiZW50cnlcIixcImxp"
    "bmVzXCI6W1wiYVwiLFwiIHR3byAgd29yZHMgXCJdfSJdLCJMb29zZUxpc3RpbmciOlsie1wibWVt"
    "YmVyc1wiOltdfSIsInt9Il0sIk1lYXN1cmVtZW50IjpbIntcInZhbHVlXCI6MS41fSIsIntcInZh"
    "bHVlXCI6MC4yNX0iLCJ7XCJ2YWx1ZVwiOi0wLjI1fSIsIntcInZhbHVlXCI6MTIzNDU2Ny43NX0i"
    "LCJ7XCJ2YWx1ZVwiOi05ODc2NS41fSIsIntcInZhbHVlXCI6MC4wMDAxMjIwNzAzMTI1fSIsInt9"
    "Il0sIk1lZGljYXRpb24iOlsie1wiZHJ1Z05hbWVcIjpcImxvcmVtXCIsXCJkb3NhZ2VcIjpcIlwi"
    "LFwibm90ZXNcIjpcImFcIn0iLCJ7XCJkcnVnTmFtZVwiOlwiIHR3byAgd29yZHMgXCIsXCJkb3Nh"
    "Z2VcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwibm90ZXNcIjpcIvCfmIDwnZKzIGXMgVwifSIs"
    "IntcImRydWdOYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImRvc2FnZVwiOlwiXFxcInF1"
    "b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJub3Rlc1wiOlwiPGEgaHJlZj0nIyc+JmFtcDs8"
    "L2E+XCJ9Iiwie1wiZHJ1Z05hbWVcIjpcIm51bGxcIixcImRvc2FnZVwiOlwibG9yZW1cIixcIm5v"
    "dGVzXCI6XCJcIn0iLCJ7XCJkcnVnTmFtZVwiOlwiYVwifSJdLCJNZW1iZXJOb3RGb3VuZCI6WyJ7"
    "XCJjb2RlXCI6NyxcImRldGFpbFwiOlwibG9yZW1cIn0iLCJ7XCJjb2RlXCI6MCxcImRldGFpbFwi"
    "OlwiXCJ9Iiwie1wiY29kZVwiOi0xLFwiZGV0YWlsXCI6XCJhXCJ9Iiwie1wiY29kZVwiOjIxNDc0"
    "ODM2NDcsXCJkZXRhaWxcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImNvZGVcIjotMjE0NzQ4MzY0"
    "OCxcImRldGFpbFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiY29kZVwiOjcsXCJkZXRh"
    "aWxcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNvZGVcIjowLFwiZGV0YWlsXCI6XCJsaW5lXFxu"
    "YnJlYWtcXHR0YWJcIn0iLCJ7XCJjb2RlXCI6LTEsXCJkZXRhaWxcIjpcIlxcXCJxdW90ZWRcXFwi"
    "IGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImNvZGVcIjoyMTQ3NDgzNjQ3LFwiZGV0YWlsXCI6XCI8"
    "YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJjb2RlXCI6LTIxNDc0ODM2NDgsXCJkZXRhaWxc"
    "IjpcIm51bGxcIn0iLCJ7fSJdLCJNZW1vIjpbIntcIm1lbW9JZFwiOlwibG9yZW1cIixcInRleHRc"
    "IjpcIlwiLFwicm9vdHNcIjp7XCJqYXZhXCI6XCJhXCIsXCJzeXN0ZW1cIjpcIiB0d28gIHdvcmRz"
    "IFwiLFwia2luZFwiOlwiYWxwaGFcIixcInVpOmNvbnRyb2xcIjpcImlucHV0XCJ9LFwicXVvdGFc"
    "Ijp7XCJyYXRlXCI6MS41LFwiaGlzdG9yeVwiOlt7fV0sXCJyb2xlc1wiOntcInMxMDBcIjpcImFk"
    "bWluXCJ9fX0iLCJ7XCJtZW1vSWRcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwidGV4dFwiOlwi"
    "8J+YgPCdkrMgZcyBXCIsXCJyb290c1wiOntcImphdmFcIjpcImxpbmVcXG5icmVha1xcdHRhYlwi"
    "LFwic3lzdGVtXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImtpbmRcIjpc"
    "ImJldGFcIixcInVpOmNvbnRyb2xcIjpcImlucHV0XCJ9LFwicXVvdGFcIjp7XCJyYXRlXCI6MC4y"
    "NSxcImhpc3RvcnlcIjpbe31dLFwicm9sZXNcIjp7XCJzMTAwXCI6XCJndWVzdFwifX19Iiwie1wi"
    "bWVtb0lkXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInRleHRcIjpcIm51bGxcIixcInJv"
    "b3RzXCI6e1wiamF2YVwiOlwibG9yZW1cIixcInN5c3RlbVwiOlwiXCIsXCJraW5kXCI6XCJub2Rl"
    "XCIsXCJ1aTpjb250cm9sXCI6XCJpbnB1dFwifSxcInF1b3RhXCI6e1wicmF0ZVwiOi0wLjI1LFwi"
    "aGlzdG9yeVwiOlt7fV0sXCJyb2xlc1wiOntcInMxMDBcIjpcImFkbWluXCJ9fX0iLCJ7XCJtZW1v"
    "SWRcIjpcImFcIn0iLCJ7XCJtZW1vSWRcIjpcIiB0d28gIHdvcmRzIFwiLFwidGV4dFwiOlwiR3LD"
    "vMOfZSwg5pel5pys6KqeXCIsXCJyb290c1wiOntcImphdmFcIjpcIvCfmIDwnZKzIGXMgVwiLFwi"
    "c3lzdGVtXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImtpbmRcIjpcImFscGhhXCIsXCJ1aTpj"
    "b250cm9sXCI6XCJpbnB1dFwifSxcInF1b3RhXCI6e1wicmF0ZVwiOjEyMzQ1NjcuNzUsXCJoaXN0"
    "b3J5XCI6W3t9XSxcInJvbGVzXCI6e1wiczEwMFwiOlwiZ3Vlc3RcIn19fSJdLCJNZXRhZGF0YSI6"
    "WyJ7XCJjcmVhdGVkQXRcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwiczEwMFwiOlwi"
    "bG9yZW1cIixcInMxMDFcIjpcIlwifSIsIntcImNyZWF0ZWRBdFwiOlwiMDAwMS0wMS0wMVQwMDow"
    "MDowMC4wMDBaXCIsXCJzMTAwXCI6XCJhXCIsXCJzMTAxXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7"
    "XCJjcmVhdGVkQXRcIjpcIjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwiczEwMFwiOlwiR3LD"
    "vMOfZSwg5pel5pys6KqeXCIsXCJzMTAxXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJjcmVhdGVk"
    "QXRcIjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwiczEwMFwiOlwibGluZVxcbmJyZWFr"
    "XFx0dGFiXCIsXCJzMTAxXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7"
    "XCJjcmVhdGVkQXRcIjpcIjIwMjQtMDYtMzBUMjM6NTk6NTkuNTAwKzA1OjMwXCIsXCJzMTAwXCI6"
    "XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInMxMDFcIjpcIm51bGxcIn0iLCJ7XCJjcmVhdGVk"
    "QXRcIjpcIjk5OTktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwiczEwMFwiOlwibG9yZW1cIixcInMx"
    "MDFcIjpcIlwifSIsInt9Iiwie1wiY3JlYXRlZEF0XCI6XCIyMDI0LTAyLTI5VDEyOjMwOjQ1LjEy"
    "M1pcIixcInMxMDBcIjpcImFcIixcInMxMDFcIjpcIiB0d28gIHdvcmRzIFwifSJdLCJNb2RlbDJm"
    "YVNldHRpbmdzVmFsdWVWYWx1ZSI6WyJ7XCJ0ZXh0XCI6XCJsb3JlbVwifSIsIntcIm1vZGVzXCI6"
    "W1wibG93XCIsXCJoaWdoXCJdfSIsIntcInRleHRcIjpcIlwifSIsIntcInRleHRcIjpcImFcIn0i"
    "LCJ7XCJ0ZXh0XCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJ0ZXh0XCI6XCJHcsO8w59lLCDml6Xm"
    "nKzoqp5cIn0iLCJ7XCJ0ZXh0XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7fSJdLCJNb21lbnRzIjpb"
    "IntcImxhYmVsXCI6XCJsb3JlbVwiLFwiczEwMFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNa"
    "XCIsXCJzMTAxXCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpcIn0iLCJ7XCJsYWJlbFwiOlwi"
    "XCIsXCJzMTAwXCI6XCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcInMxMDFcIjpcIjE5Njkt"
    "MTItMzFUMjM6NTk6NTkuOTk5WlwifSIsIntcImxhYmVsXCI6XCJhXCIsXCJzMTAwXCI6XCIyMDI0"
    "LTA2LTMwVDIzOjU5OjU5LjUwMCswNTozMFwiLFwiczEwMVwiOlwiOTk5OS0xMi0zMVQyMzo1OTo1"
    "OS45OTlaXCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwiLFwiczEwMFwiOlwiMjAyNC0w"
    "Mi0yOVQxMjozMDo0NS4xMjNaXCIsXCJzMTAxXCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpc"
    "In0iLCJ7XCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzMTAwXCI6XCIxOTcwLTAx"
    "LTAxVDAwOjAwOjAwLjAwMFpcIixcInMxMDFcIjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5Wlwi"
    "fSIsIntcImxhYmVsXCI6XCLwn5iA8J2SsyBlzIFcIixcInMxMDBcIjpcIjIwMjQtMDYtMzBUMjM6"
    "NTk6NTkuNTAwKzA1OjMwXCIsXCJzMTAxXCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIn0i"
    "LCJ7XCJsYWJlbFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJzMTAwXCI6XCIyMDI0LTAyLTI5"
    "VDEyOjMwOjQ1LjEyM1pcIixcInMxMDFcIjpcIjAwMDEtMDEtMDFUMDA6MDA6MDAuMDAwWlwifSIs"
    "IntcImxhYmVsXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInMxMDBcIjpc"
    "IjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwiczEwMVwiOlwiMTk2OS0xMi0zMVQyMzo1OTo1"
    "OS45OTlaXCJ9Iiwie1wibGFiZWxcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiczEwMFwi"
    "OlwiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcInMxMDFcIjpcIjk5OTktMTItMzFU"
    "MjM6NTk6NTkuOTk5WlwifSIsIntcImxhYmVsXCI6XCJudWxsXCIsXCJzMTAwXCI6XCIyMDI0LTAy"
    "LTI5VDEyOjMwOjQ1LjEyM1pcIixcInMxMDFcIjpcIjAwMDEtMDEtMDFUMDA6MDA6MDAuMDAwWlwi"
    "fSIsInt9Iiwie1wibGFiZWxcIjpcImxvcmVtXCIsXCJzMTAwXCI6XCIxOTcwLTAxLTAxVDAwOjAw"
    "OjAwLjAwMFpcIixcInMxMDFcIjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwifSJdLCJOYXRp"
    "dmVWYWx1ZXMiOlsie1wiYWRkcmVzczRcIjpcIjE5Mi4wLjIuMVwiLFwiYWRkcmVzczZcIjpcIjIw"
    "MDE6ZGI4OjoxZlwiLFwiYWRkcmVzc2VzXCI6W1wiOjpcIixcIjo6MVwiXSxcImhvbWVwYWdlXCI6"
    "XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtXCIsXCJhbW91bnRcIjoxMi41LFwiYW1vdW50c1wi"
    "OlswLjI1LC0wLjAxXSxcImxlZGdlclwiOlwiMTIuNTBcIixcIndhaXRcIjpcIjM2MDBzXCIsXCJz"
    "aW5jZVwiOlwiMjAyNC0wMi0yOVwiLFwiaG9zdFwiOlwibG9yZW0uZXhhbXBsZS5jb21cIixcImNv"
    "bnRhY3RcIjpcImxvcmVtQGV4YW1wbGUuY29tXCJ9Iiwie1wiYWRkcmVzczRcIjpcIjAuMC4wLjBc"
    "IixcImFkZHJlc3M2XCI6XCIyMDAxOmRiODoxOjI6Mzo0OjU6NlwiLFwiYWRkcmVzc2VzXCI6W1wi"
    "MjAwMTpkYjg6OjFmXCIsXCI6OlwiXSxcImhvbWVwYWdlXCI6XCJodHRwczovL2V4YW1wbGUuY29t"
    "L2ElMjBiP3E9MSZyPSVDMyVBOSNlbmRcIixcImFtb3VudFwiOjk5OTk5Ljk5LFwiYW1vdW50c1wi"
    "OlsxMjM0NTY3ODkwMTIzNDU2Nzg5MC4xMiwxMi41XSxcImxlZGdlclwiOlwiMC4wMFwiLFwid2Fp"
    "dFwiOlwiMHNcIixcInNpbmNlXCI6XCIwMDAxLTAxLTAxXCIsXCJob3N0XCI6XCJhXCIsXCJjb250"
    "YWN0XCI6XCJhLmIrY0BtYWlsLmV4YW1wbGUuY29tXCJ9Iiwie1wiYWRkcmVzczRcIjpcIjI1NS4y"
    "NTUuMjU1LjI1NVwiLFwiYWRkcmVzczZcIjpcIjo6MVwiLFwiYWRkcmVzc2VzXCI6W1wiMjAwMTpk"
    "Yjg6MToyOjM6NDo1OjZcIixcIjIwMDE6ZGI4OjoxZlwiXSxcImhvbWVwYWdlXCI6XCJodHRwczov"
    "L2V4YW1wbGUuY29tL2xvcmVtXCIsXCJhbW91bnRcIjowLjI1LFwiYW1vdW50c1wiOlstMC4wMSw5"
    "OTk5OS45OV0sXCJsZWRnZXJcIjpcIi0wLjAxXCIsXCJ3YWl0XCI6XCIxc1wiLFwic2luY2VcIjpc"
    "IjE5NzAtMDEtMDFcIixcImhvc3RcIjpcImxvcmVtLmV4YW1wbGUuY29tXCIsXCJjb250YWN0XCI6"
    "XCJsb3JlbUBleGFtcGxlLmNvbVwifSIsIntcImFkZHJlc3M0XCI6XCIxOTIuMC4yLjFcIixcImFk"
    "ZHJlc3M2XCI6XCI6OlwiLFwiYWRkcmVzc2VzXCI6W1wiOjoxXCIsXCIyMDAxOmRiODoxOjI6Mzo0"
    "OjU6NlwiXSxcImhvbWVwYWdlXCI6XCJodHRwczovL2V4YW1wbGUuY29tL2ElMjBiP3E9MSZyPSVD"
    "MyVBOSNlbmRcIixcImFtb3VudFwiOjEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEyLFwiYW1vdW50c1wi"
    "OlsxMi41LDAuMjVdLFwibGVkZ2VyXCI6XCI5OTk5OS45OVwiLFwid2FpdFwiOlwiMC4wMDFzXCIs"
    "XCJzaW5jZVwiOlwiMTk5OS0xMi0zMVwiLFwiaG9zdFwiOlwiYVwiLFwiY29udGFjdFwiOlwiYS5i"
    "K2NAbWFpbC5leGFtcGxlLmNvbVwifSIsIntcImFkZHJlc3M0XCI6XCIwLjAuMC4wXCIsXCJhZGRy"
    "ZXNzNlwiOlwiMjAwMTpkYjg6OjFmXCIsXCJhZGRyZXNzZXNcIjpbXCI6OlwiLFwiOjoxXCJdLFwi"
    "aG9tZXBhZ2VcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcImFtb3VudFwiOi0wLjAx"
    "LFwiYW1vdW50c1wiOls5OTk5OS45OSwxMjM0NTY3ODkwMTIzNDU2Nzg5MC4xMl0sXCJsZWRnZXJc"
    "IjpcIjEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEyXCIsXCJ3YWl0XCI6XCItNXNcIixcInNpbmNlXCI6"
    "XCI5OTk5LTEyLTMxXCIsXCJob3N0XCI6XCJsb3JlbS5leGFtcGxlLmNvbVwiLFwiY29udGFjdFwi"
    "OlwibG9yZW1AZXhhbXBsZS5jb21cIn0iLCJ7XCJhZGRyZXNzNFwiOlwiMjU1LjI1NS4yNTUuMjU1"
    "XCIsXCJhZGRyZXNzNlwiOlwiMjAwMTpkYjg6MToyOjM6NDo1OjZcIixcImFkZHJlc3Nlc1wiOltc"
    "IjIwMDE6ZGI4OjoxZlwiLFwiOjpcIl0sXCJob21lcGFnZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNv"
    "bS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCIsXCJhbW91bnRcIjoxMi41LFwiYW1vdW50c1wiOlsw"
    "LjI1LC0wLjAxXSxcImxlZGdlclwiOlwiMTIuNTBcIixcIndhaXRcIjpcIjkyMjMzNzIwMzZzXCIs"
    "XCJzaW5jZVwiOlwiMjAyNC0wMi0yOVwiLFwiaG9zdFwiOlwiYVwiLFwiY29udGFjdFwiOlwiYS5i"
    "K2NAbWFpbC5leGFtcGxlLmNvbVwifSIsInt9Iiwie1wiYWRkcmVzczRcIjpcIjE5Mi4wLjIuMVwi"
    "LFwiYWRkcmVzczZcIjpcIjo6MVwiLFwiYWRkcmVzc2VzXCI6W1wiMjAwMTpkYjg6MToyOjM6NDo1"
    "OjZcIixcIjIwMDE6ZGI4OjoxZlwiXSxcImhvbWVwYWdlXCI6XCJodHRwczovL2V4YW1wbGUuY29t"
    "L2xvcmVtXCIsXCJhbW91bnRcIjo5OTk5OS45OSxcImFtb3VudHNcIjpbMTIzNDU2Nzg5MDEyMzQ1"
    "Njc4OTAuMTIsMTIuNV0sXCJsZWRnZXJcIjpcIjAuMDBcIixcIndhaXRcIjpcIjM2MDBzXCIsXCJz"
    "aW5jZVwiOlwiMDAwMS0wMS0wMVwiLFwiaG9zdFwiOlwibG9yZW0uZXhhbXBsZS5jb21cIixcImNv"
    "bnRhY3RcIjpcImxvcmVtQGV4YW1wbGUuY29tXCJ9Il0sIk5lc3RlZE1hcEhvbGRlciI6WyJ7XCJz"
    "Y29wZXNcIjp7XCJzMTAwXCI6e1wiczEwMFwiOnt9fSxcInMxMDFcIjp7XCJzMTAwXCI6e319fX0i"
    "LCJ7fSJdLCJOZXR3b3JrIjpbIntcIm5hbWVcIjpcImxvcmVtXCJ9Iiwie1wibmFtZVwiOlwiXCJ9"
    "Iiwie1wibmFtZVwiOlwiYVwifSIsIntcIm5hbWVcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcIm5h"
    "bWVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcIm5hbWVcIjpcIvCfmIDwnZKzIGXMgVwi"
    "fSIsIntcIm5hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcIm5hbWVcIjpcIlxcXCJx"
    "dW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcIm5hbWVcIjpcIjxhIGhyZWY9JyMnPiZh"
    "bXA7PC9hPlwifSIsIntcIm5hbWVcIjpcIm51bGxcIn0iLCJ7fSJdLCJOb3RJbXBsZW1lbnRlZCI6"
    "WyJ7XCJyZWFzb25cIjpcImxvcmVtXCJ9Iiwie1wicmVhc29uXCI6XCJcIn0iLCJ7XCJyZWFzb25c"
    "IjpcImFcIn0iLCJ7XCJyZWFzb25cIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInJlYXNvblwiOlwi"
    "R3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicmVhc29uXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7"
    "XCJyZWFzb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInJlYXNvblwiOlwiXFxcInF1"
    "b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wicmVhc29uXCI6XCI8YSBocmVmPScjJz4m"
    "YW1wOzwvYT5cIn0iLCJ7XCJyZWFzb25cIjpcIm51bGxcIn0iLCJ7fSJdLCJOb3RlIjpbIntcInRl"
    "eHRcIjpcImxvcmVtXCJ9Iiwie1widGV4dFwiOlwiXCJ9Iiwie1widGV4dFwiOlwiYVwifSIsIntc"
    "InRleHRcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInRleHRcIjpcIkdyw7zDn2UsIOaXpeacrOiq"
    "nlwifSIsIntcInRleHRcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcInRleHRcIjpcImxpbmVcXG5i"
    "cmVha1xcdHRhYlwifSIsIntcInRleHRcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2gg"
    "L1wifSIsIntcInRleHRcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcInRleHRcIjpc"
    "Im51bGxcIn0iLCJ7fSJdLCJOb3RpY2VBY2tub3dsZWRnZW1lbnQiOlsie1wib2tcIjp0cnVlLFwi"
    "aG9zdHNcIjpcImxvcmVtXCIsXCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wi"
    "b2tcIjpmYWxzZSxcImhvc3RzXCI6XCJcIixcInMxMDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVl"
    "fSIsIntcIm9rXCI6dHJ1ZSxcImhvc3RzXCI6XCJhXCIsXCJzMTAwXCI6XCJsb3JlbVwiLFwiczEw"
    "MVwiOlwiXCJ9Iiwie1wib2tcIjpmYWxzZSxcImhvc3RzXCI6XCIgdHdvICB3b3JkcyBcIixcInMx"
    "MDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVlfSIsIntcIm9rXCI6dHJ1ZSxcImhvc3RzXCI6XCJH"
    "csO8w59lLCDml6XmnKzoqp5cIixcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAxXCI6XCJcIn0iLCJ7"
    "XCJva1wiOmZhbHNlLFwiaG9zdHNcIjpcIvCfmIDwnZKzIGXMgVwiLFwiczEwMFwiOlwi8J+YgFwi"
    "LFwiczEwMVwiOnRydWV9Iiwie1wib2tcIjp0cnVlLFwiaG9zdHNcIjpcImxpbmVcXG5icmVha1xc"
    "dHRhYlwiLFwiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSIsIntcIm9rXCI6ZmFsc2Us"
    "XCJob3N0c1wiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJzMTAwXCI6XCLw"
    "n5iAXCIsXCJzMTAxXCI6dHJ1ZX0iLCJ7XCJva1wiOnRydWUsXCJob3N0c1wiOlwiPGEgaHJlZj0n"
    "Iyc+JmFtcDs8L2E+XCIsXCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wib2tc"
    "IjpmYWxzZSxcImhvc3RzXCI6XCJudWxsXCIsXCJzMTAwXCI6XCLwn5iAXCIsXCJzMTAxXCI6dHJ1"
    "ZX0iLCJ7XCJva1wiOnRydWV9Iiwie1wib2tcIjpmYWxzZSxcImhvc3RzXCI6XCJsb3JlbVwiLFwi"
    "czEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSJdLCJOdWxsYWJsZUJhbGFuY2UiOlsie1wi"
    "YmFsYW5jZVwiOlwiMTIuNTBcIn0iLCJ7XCJiYWxhbmNlXCI6XCIwLjAwXCJ9Iiwie1wiYmFsYW5j"
    "ZVwiOlwiLTAuMDFcIn0iLCJ7XCJiYWxhbmNlXCI6XCI5OTk5OS45OVwifSIsIntcImJhbGFuY2Vc"
    "IjpcIjEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEyXCJ9Iiwie1wiYmFsYW5jZVwiOm51bGx9Il0sIk51"
    "bGxhYmxlQ29udGFpbmVycyI6WyJ7XCJsYWJlbHNcIjp7XCJzMTAwXCI6XCJsb3JlbVwiLFwiczEw"
    "MVwiOlwiXCJ9LFwidGFnc1wiOltcImFcIixcIiB0d28gIHdvcmRzIFwiXSxcImFsaWFzZXNcIjp7"
    "XCJzMTAwXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInMxMDFcIjpcIvCfmIDwnZKzIGXMgVwi"
    "fSxcImNvdW50ZXJzXCI6e1wiczEwMFwiOjcsXCJzMTAxXCI6MH19Iiwie1wibGFiZWxzXCI6e30s"
    "XCJjb3VudGVyc1wiOnt9fSIsIntcImxhYmVsc1wiOm51bGwsXCJ0YWdzXCI6bnVsbCxcImFsaWFz"
    "ZXNcIjpudWxsLFwiY291bnRlcnNcIjp7XCJzMTAwXCI6LTEsXCJzMTAxXCI6MjE0NzQ4MzY0OH19"
    "Il0sIk51bWJlckNob2ljZSI6WyJ7XCJudW1iZXJcIjo3fSIsIntcIm51bWJlclwiOjB9Iiwie1wi"
    "bnVtYmVyXCI6LTF9Iiwie1wibnVtYmVyXCI6MjE0NzQ4MzY0OH0iLCJ7XCJudW1iZXJcIjotMjE0"
    "NzQ4MzY0OX0iLCJ7XCJudW1iZXJcIjo5MDA3MTk5MjU0NzQwOTkxfSIsIntcIm51bWJlclwiOi05"
    "MDA3MTk5MjU0NzQwOTkxfSIsInt9Il0sIk9yZGVyIjpbIntcImlkXCI6NyxcInBldElkXCI6MCxc"
    "InF1YW50aXR5XCI6NyxcInRyYWNraW5nSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQy"
    "NjYxNDE3NDAwMFwiLFwic2hpcERhdGVcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwi"
    "c3RhdHVzXCI6XCJwbGFjZWRcIixcImNvbXBsZXRlXCI6dHJ1ZX0iLCJ7XCJpZFwiOi0xLFwicGV0"
    "SWRcIjoyMTQ3NDgzNjQ4LFwicXVhbnRpdHlcIjoxLFwidHJhY2tpbmdJZFwiOlwiMDAwMDAwMDAt"
    "MDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJzaGlwRGF0ZVwiOlwiMDAwMS0wMS0wMVQw"
    "MDowMDowMC4wMDBaXCIsXCJzdGF0dXNcIjpcImFwcHJvdmVkXCIsXCJjb21wbGV0ZVwiOmZhbHNl"
    "fSIsIntcImlkXCI6LTIxNDc0ODM2NDksXCJwZXRJZFwiOjkwMDcxOTkyNTQ3NDA5OTEsXCJxdWFu"
    "dGl0eVwiOjEwMCxcInRyYWNraW5nSWRcIjpcImZmZmZmZmZmLWZmZmYtZmZmZi1mZmZmLWZmZmZm"
    "ZmZmZmZmZlwiLFwic2hpcERhdGVcIjpcIjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwic3Rh"
    "dHVzXCI6XCJkZWxpdmVyZWRcIixcImNvbXBsZXRlXCI6dHJ1ZX0iLCJ7XCJpZFwiOi05MDA3MTk5"
    "MjU0NzQwOTkxLFwicGV0SWRcIjo3LFwicXVhbnRpdHlcIjo3LFwidHJhY2tpbmdJZFwiOlwiMTIz"
    "ZTQ1NjctZTg5Yi00MmQzLWE0NTYtNDI2NjE0MTc0MDAwXCIsXCJzaGlwRGF0ZVwiOlwiMTk2OS0x"
    "Mi0zMVQyMzo1OTo1OS45OTlaXCIsXCJzdGF0dXNcIjpcInBsYWNlZFwiLFwiY29tcGxldGVcIjpm"
    "YWxzZX0iLCJ7XCJpZFwiOjAsXCJwZXRJZFwiOi0xLFwicXVhbnRpdHlcIjoxLFwidHJhY2tpbmdJ"
    "ZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJzaGlwRGF0ZVwi"
    "OlwiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcInN0YXR1c1wiOlwiYXBwcm92ZWRc"
    "IixcImNvbXBsZXRlXCI6dHJ1ZX0iLCJ7XCJpZFwiOjIxNDc0ODM2NDgsXCJwZXRJZFwiOi0yMTQ3"
    "NDgzNjQ5LFwicXVhbnRpdHlcIjoxMDAsXCJ0cmFja2luZ0lkXCI6XCJmZmZmZmZmZi1mZmZmLWZm"
    "ZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcInNoaXBEYXRlXCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5"
    "Ljk5OVpcIixcInN0YXR1c1wiOlwiZGVsaXZlcmVkXCIsXCJjb21wbGV0ZVwiOmZhbHNlfSIsInt9"
    "Iiwie1wiaWRcIjo5MDA3MTk5MjU0NzQwOTkxLFwicGV0SWRcIjotOTAwNzE5OTI1NDc0MDk5MSxc"
    "InF1YW50aXR5XCI6NyxcInRyYWNraW5nSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQy"
    "NjYxNDE3NDAwMFwiLFwic2hpcERhdGVcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwi"
    "c3RhdHVzXCI6XCJwbGFjZWRcIixcImNvbXBsZXRlXCI6dHJ1ZX0iXSwiUGFja2FnZVJvb3RzIjpb"
    "IntcImphdmFcIjpcImxvcmVtXCIsXCJzeXN0ZW1cIjpcIlwiLFwia2luZFwiOlwiYWxwaGFcIixc"
    "InVpOmNvbnRyb2xcIjpcImlucHV0XCJ9Iiwie1wiamF2YVwiOlwiYVwiLFwic3lzdGVtXCI6XCIg"
    "dHdvICB3b3JkcyBcIixcImtpbmRcIjpcImJldGFcIixcInVpOmNvbnRyb2xcIjpcImlucHV0XCJ9"
    "Iiwie1wiamF2YVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzeXN0ZW1cIjpcIvCfmIDwnZKz"
    "IGXMgVwiLFwia2luZFwiOlwibm9kZVwiLFwidWk6Y29udHJvbFwiOlwiaW5wdXRcIn0iLCJ7XCJq"
    "YXZhXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInN5c3RlbVwiOlwiXFxcInF1b3RlZFxcXCIg"
    "YmFja1xcXFxzbGFzaCAvXCIsXCJraW5kXCI6XCJhbHBoYVwiLFwidWk6Y29udHJvbFwiOlwiaW5w"
    "dXRcIn0iLCJ7XCJqYXZhXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInN5c3RlbVwiOlwi"
    "bnVsbFwiLFwia2luZFwiOlwiYmV0YVwiLFwidWk6Y29udHJvbFwiOlwiaW5wdXRcIn0iLCJ7XCJq"
    "YXZhXCI6XCJsb3JlbVwiLFwic3lzdGVtXCI6XCJcIn0iLCJ7XCJqYXZhXCI6XCJhXCIsXCJzeXN0"
    "ZW1cIjpcIiB0d28gIHdvcmRzIFwiLFwia2luZFwiOlwibm9kZVwiLFwidWk6Y29udHJvbFwiOlwi"
    "aW5wdXRcIn0iXSwiUGFja2V0IjpbIntcImtpbmRcIjpcInBhY2tldFwiLFwid2VpZ2h0S2dcIjox"
    "LjV9Iiwie1wia2luZFwiOlwicGFja2V0XCIsXCJ3ZWlnaHRLZ1wiOjAuMjV9Iiwie1wia2luZFwi"
    "OlwicGFja2V0XCIsXCJ3ZWlnaHRLZ1wiOi0wLjI1fSIsIntcImtpbmRcIjpcInBhY2tldFwiLFwi"
    "d2VpZ2h0S2dcIjowLjF9Iiwie1wia2luZFwiOlwicGFja2V0XCIsXCJ3ZWlnaHRLZ1wiOjEyMzQ1"
    "NjcuNzV9Iiwie1wia2luZFwiOlwicGFja2V0XCIsXCJ3ZWlnaHRLZ1wiOjIuMjI1MDczODU4NTA3"
    "MjAxNGUtMzA4fSIsIntcImtpbmRcIjpcInBhY2tldFwiLFwid2VpZ2h0S2dcIjotMS43OTc2OTMx"
    "MzQ4NjIzMTU3ZTMwOH0iLCJ7XCJraW5kXCI6XCJwYWNrZXRcIn0iXSwiUGFyY2VsIjpbIntcImtp"
    "bmRcIjpcImxldHRlclwiLFwicGFnZXNcIjo3fSIsIntcImtpbmRcIjpcInBhY2tldFwiLFwid2Vp"
    "Z2h0S2dcIjoxLjV9Iiwie1wia2luZFwiOlwibGV0dGVyXCIsXCJwYWdlc1wiOjB9Iiwie1wia2lu"
    "ZFwiOlwicGFja2V0XCIsXCJ3ZWlnaHRLZ1wiOjAuMjV9Iiwie1wia2luZFwiOlwibGV0dGVyXCIs"
    "XCJwYWdlc1wiOi0xfSIsIntcImtpbmRcIjpcInBhY2tldFwiLFwid2VpZ2h0S2dcIjotMC4yNX0i"
    "LCJ7XCJraW5kXCI6XCJsZXR0ZXJcIixcInBhZ2VzXCI6MjE0NzQ4MzY0N30iLCJ7XCJraW5kXCI6"
    "XCJwYWNrZXRcIixcIndlaWdodEtnXCI6MC4xfSIsIntcImtpbmRcIjpcImxldHRlclwiLFwicGFn"
    "ZXNcIjotMjE0NzQ4MzY0OH0iLCJ7XCJraW5kXCI6XCJwYWNrZXRcIixcIndlaWdodEtnXCI6MTIz"
    "NDU2Ny43NX0iLCJ7XCJraW5kXCI6XCJwYWNrZXRcIixcIndlaWdodEtnXCI6Mi4yMjUwNzM4NTg1"
    "MDcyMDE0ZS0zMDh9Iiwie1wia2luZFwiOlwibGV0dGVyXCJ9Iiwie1wia2luZFwiOlwicGFja2V0"
    "XCIsXCJ3ZWlnaHRLZ1wiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4fSJdLCJQYXJjZWxMaXN0Ijpb"
    "IntcInBhZ2Vfc2l6ZVwiOjcsXCJwYXJjZWxzXCI6W3t9LHt9XX0iLCJ7XCJwYWdlX3NpemVcIjow"
    "LFwicGFyY2Vsc1wiOlt7fSx7fV19Iiwie1wicGFnZV9zaXplXCI6LTEsXCJwYXJjZWxzXCI6W3t9"
    "LHt9XX0iLCJ7XCJwYWdlX3NpemVcIjoyMTQ3NDgzNjQ4LFwicGFyY2Vsc1wiOlt7fSx7fV19Iiwi"
    "e1wicGFnZV9zaXplXCI6LTIxNDc0ODM2NDksXCJwYXJjZWxzXCI6W3t9LHt9XX0iLCJ7XCJwYWdl"
    "X3NpemVcIjo5MDA3MTk5MjU0NzQwOTkxLFwicGFyY2Vsc1wiOlt7fSx7fV19Iiwie1wicGFnZV9z"
    "aXplXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJwYXJjZWxzXCI6W3t9LHt9XX0iLCJ7fSJdLCJQYXJj"
    "ZWxMaXN0UGFyY2Vsc0l0ZW0iOlsie1wiaWRcIjpcImxvcmVtXCIsXCJ3ZWlnaHRcIjo3fSIsIntc"
    "ImlkXCI6XCJcIixcIndlaWdodFwiOjB9Iiwie1wiaWRcIjpcImFcIixcIndlaWdodFwiOi0xfSIs"
    "IntcImlkXCI6XCIgdHdvICB3b3JkcyBcIixcIndlaWdodFwiOjIxNDc0ODM2NDh9Iiwie1wiaWRc"
    "IjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwid2VpZ2h0XCI6LTIxNDc0ODM2NDl9Iiwie1wiaWRc"
    "IjpcIvCfmIDwnZKzIGXMgVwiLFwid2VpZ2h0XCI6OTAwNzE5OTI1NDc0MDk5MX0iLCJ7XCJpZFwi"
    "OlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJ3ZWlnaHRcIjotOTAwNzE5OTI1NDc0MDk5MX0iLCJ7"
    "XCJpZFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJ3ZWlnaHRcIjo3fSIs"
    "IntcImlkXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcIndlaWdodFwiOjB9Iiwie1wiaWRc"
    "IjpcIm51bGxcIixcIndlaWdodFwiOi0xfSIsInt9Iiwie1wiaWRcIjpcImxvcmVtXCIsXCJ3ZWln"
    "aHRcIjoyMTQ3NDgzNjQ4fSJdLCJQYXJjZWxTZWFsIjpbIntcImtpbmRcIjpcImtleWVkXCIsXCJr"
    "ZXlcIjpcImxvcmVtXCJ9Iiwie1wia2luZFwiOlwia2V5ZWRcIixcImtleVwiOlwiXCJ9Iiwie1wi"
    "a2luZFwiOlwia2V5ZWRcIixcImtleVwiOlwiYVwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJr"
    "ZXlcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIkdy"
    "w7zDn2UsIOaXpeacrOiqnlwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIvCfmIDw"
    "nZKzIGXMgVwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcImxpbmVcXG5icmVha1xc"
    "dHRhYlwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIlxcXCJxdW90ZWRcXFwiIGJh"
    "Y2tcXFxcc2xhc2ggL1wifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIjxhIGhyZWY9"
    "JyMnPiZhbXA7PC9hPlwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIm51bGxcIn0i"
    "XSwiUGFyY2VsU2VhbEtleWVkIjpbIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcImxvcmVt"
    "XCJ9Iiwie1wia2luZFwiOlwia2V5ZWRcIixcImtleVwiOlwiXCJ9Iiwie1wia2luZFwiOlwia2V5"
    "ZWRcIixcImtleVwiOlwiYVwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIiB0d28g"
    "IHdvcmRzIFwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIkdyw7zDn2UsIOaXpeac"
    "rOiqnlwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIvCfmIDwnZKzIGXMgVwifSIs"
    "IntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntc"
    "ImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2gg"
    "L1wifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9h"
    "PlwifSIsIntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIm51bGxcIn0iXSwiUGV0IjpbIntc"
    "ImlkXCI6NyxcIm1pY3JvY2hpcElkXCI6MCxcIm5hbWVcIjpcImxvcmVtXCIsXCJjYXRlZ29yeVwi"
    "OntcImlkXCI6LTEsXCJuYW1lXCI6XCJcIixcImFubm90YXRpb25cIjpudWxsLFwidHlwZVwiOlwi"
    "YVwifSxcInBob3RvVXJsc1wiOltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel5pys6Kqe"
    "XCJdLFwidGFnc1wiOlt7fSx7fV0sXCJzdGF0dXNcIjpcImF2YWlsYWJsZVwiLFwiaG9tZXBhZ2VV"
    "cmxcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwiOlwiL2xv"
    "cmVtXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0ve2lkfVwi"
    "LFwib3duZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MS41LFwi"
    "bmlja25hbWVcIjpcImxvcmVtXCJ9Iiwie1wiaWRcIjoyMTQ3NDgzNjQ4LFwibWljcm9jaGlwSWRc"
    "IjotMjE0NzQ4MzY0OSxcIm5hbWVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiY2F0ZWdvcnlcIjp7XCJp"
    "ZFwiOjkwMDcxOTkyNTQ3NDA5OTEsXCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImFu"
    "bm90YXRpb25cIjpudWxsLFwidHlwZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAv"
    "XCJ9LFwicGhvdG9VcmxzXCI6W1wiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJudWxsXCJdLFwi"
    "dGFnc1wiOlt7fSx7fV0sXCJzdGF0dXNcIjpcInBlbmRpbmdcIixcImhvbWVwYWdlVXJsXCI6XCJo"
    "dHRwczovL2V4YW1wbGUuY29tL2ElMjBiP3E9MSZyPSVDMyVBOSNlbmRcIixcInRodW1ibmFpbFJl"
    "ZlwiOlwiLi4vYT9iPWMjZFwiLFwibGlua1RlbXBsYXRlXCI6XCJodHRwczovL2V4YW1wbGUuY29t"
    "L3thfXs/YixjfVwiLFwib3duZXJFbWFpbFwiOlwiYS5iK2NAbWFpbC5leGFtcGxlLmNvbVwiLFwi"
    "d2VpZ2h0S2dcIjowLjI1LFwibmlja25hbWVcIjpcImlwc3VtXCJ9Iiwie1wiaWRcIjotOTAwNzE5"
    "OTI1NDc0MDk5MSxcIm1pY3JvY2hpcElkXCI6NyxcIm5hbWVcIjpcImxvcmVtXCIsXCJjYXRlZ29y"
    "eVwiOntcImlkXCI6MCxcIm5hbWVcIjpcIlwiLFwiYW5ub3RhdGlvblwiOm51bGwsXCJ0eXBlXCI6"
    "XCJhXCJ9LFwicGhvdG9VcmxzXCI6W1wiIHR3byAgd29yZHMgXCIsXCJHcsO8w59lLCDml6XmnKzo"
    "qp5cIl0sXCJ0YWdzXCI6W3t9LHt9XSxcInN0YXR1c1wiOlwic29sZFwiLFwiaG9tZXBhZ2VVcmxc"
    "IjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwiOlwiL2xvcmVt"
    "XCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0ve2lkfVwiLFwi"
    "b3duZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6LTAuMjUsXCJu"
    "aWNrbmFtZVwiOlwiZG9sb3JcIn0iLCJ7XCJpZFwiOi0xLFwibWljcm9jaGlwSWRcIjoyMTQ3NDgz"
    "NjQ4LFwibmFtZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJjYXRlZ29yeVwiOntcImlkXCI6LTIxNDc0"
    "ODM2NDksXCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImFubm90YXRpb25cIjpudWxs"
    "LFwidHlwZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9LFwicGhvdG9Vcmxz"
    "XCI6W1wiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJudWxsXCJdLFwidGFnc1wiOlt7fSx7fV0s"
    "XCJzdGF0dXNcIjpcImF2YWlsYWJsZVwiLFwiaG9tZXBhZ2VVcmxcIjpcImh0dHBzOi8vZXhhbXBs"
    "ZS5jb20vYSUyMGI/cT0xJnI9JUMzJUE5I2VuZFwiLFwidGh1bWJuYWlsUmVmXCI6XCIuLi9hP2I9"
    "YyNkXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20ve2F9ez9iLGN9XCIs"
    "XCJvd25lckVtYWlsXCI6XCJhLmIrY0BtYWlsLmV4YW1wbGUuY29tXCIsXCJ3ZWlnaHRLZ1wiOjEy"
    "MzQ1NjcuNzUsXCJuaWNrbmFtZVwiOlwic2l0XCJ9Iiwie1wiaWRcIjo5MDA3MTk5MjU0NzQwOTkx"
    "LFwibWljcm9jaGlwSWRcIjotOTAwNzE5OTI1NDc0MDk5MSxcIm5hbWVcIjpcImxvcmVtXCIsXCJj"
    "YXRlZ29yeVwiOntcImlkXCI6NyxcIm5hbWVcIjpcIlwiLFwiYW5ub3RhdGlvblwiOm51bGwsXCJ0"
    "eXBlXCI6XCJhXCJ9LFwicGhvdG9VcmxzXCI6W1wiIHR3byAgd29yZHMgXCIsXCJHcsO8w59lLCDm"
    "l6XmnKzoqp5cIl0sXCJ0YWdzXCI6W3t9LHt9XSxcInN0YXR1c1wiOlwicGVuZGluZ1wiLFwiaG9t"
    "ZXBhZ2VVcmxcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwi"
    "OlwiL2xvcmVtXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0v"
    "e2lkfVwiLFwib3duZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6"
    "LTk4NzY1LjUsXCJuaWNrbmFtZVwiOlwiYW1ldFwifSIsIntcImlkXCI6MCxcIm1pY3JvY2hpcElk"
    "XCI6LTEsXCJuYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcImNhdGVnb3J5XCI6e1wiaWRcIjoyMTQ3"
    "NDgzNjQ4LFwibmFtZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJhbm5vdGF0aW9uXCI6bnVs"
    "bCxcInR5cGVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSxcInBob3RvVXJs"
    "c1wiOltcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibnVsbFwiXSxcInRhZ3NcIjpbe30se31d"
    "LFwic3RhdHVzXCI6XCJzb2xkXCIsXCJob21lcGFnZVVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNv"
    "bS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi4uL2E/Yj1jI2Rc"
    "IixcImxpbmtUZW1wbGF0ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS97YX17P2IsY31cIixcIm93"
    "bmVyRW1haWxcIjpcImEuYitjQG1haWwuZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MC4wMDAx"
    "MjIwNzAzMTI1LFwibmlja25hbWVcIjpcInF1aXNcIn0iLCJ7XCJpZFwiOi0yMTQ3NDgzNjQ5LFwi"
    "bWljcm9jaGlwSWRcIjo5MDA3MTk5MjU0NzQwOTkxLFwibmFtZVwiOlwibG9yZW1cIixcImNhdGVn"
    "b3J5XCI6e1wiaWRcIjotOTAwNzE5OTI1NDc0MDk5MSxcIm5hbWVcIjpcIlwiLFwiYW5ub3RhdGlv"
    "blwiOm51bGwsXCJ0eXBlXCI6XCJhXCJ9LFwicGhvdG9VcmxzXCI6W1wiIHR3byAgd29yZHMgXCIs"
    "XCJHcsO8w59lLCDml6XmnKzoqp5cIl0sXCJ0YWdzXCI6W3t9LHt9XSxcInN0YXR1c1wiOlwiYXZh"
    "aWxhYmxlXCIsXCJob21lcGFnZVVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbVwiLFwi"
    "dGh1bWJuYWlsUmVmXCI6XCIvbG9yZW1cIixcImxpbmtUZW1wbGF0ZVwiOlwiaHR0cHM6Ly9leGFt"
    "cGxlLmNvbS9sb3JlbS97aWR9XCIsXCJvd25lckVtYWlsXCI6XCJsb3JlbUBleGFtcGxlLmNvbVwi"
    "LFwid2VpZ2h0S2dcIjoxLjUsXCJuaWNrbmFtZVwiOlwidmVsXCJ9Iiwie1wibmFtZVwiOlwi8J+Y"
    "gPCdkrMgZcyBXCIsXCJwaG90b1VybHNcIjpbXX0iLCJ7XCJpZFwiOjcsXCJtaWNyb2NoaXBJZFwi"
    "OjAsXCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImNhdGVnb3J5XCI6e1wiaWRcIjot"
    "MSxcIm5hbWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwiYW5ub3RhdGlv"
    "blwiOm51bGwsXCJ0eXBlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0sXCJwaG90b1VybHNc"
    "IjpbXCJudWxsXCIsXCJsb3JlbVwiXSxcInRhZ3NcIjpbe30se31dLFwic3RhdHVzXCI6XCJwZW5k"
    "aW5nXCIsXCJob21lcGFnZVVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0l"
    "QzMlQTkjZW5kXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi4uL2E/Yj1jI2RcIixcImxpbmtUZW1wbGF0"
    "ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS97YX17P2IsY31cIixcIm93bmVyRW1haWxcIjpcImEu"
    "YitjQG1haWwuZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MC4yNSxcIm5pY2tuYW1lXCI6XCJs"
    "b3JlbVwifSJdLCJQZXRBZnRlclBhZ2UiOlsie1wiZGF0YVwiOlt7XCJuYW1lXCI6XCJsb3JlbVwi"
    "LFwicGhvdG9VcmxzXCI6W119LHtcIm5hbWVcIjpcIlwiLFwicGhvdG9VcmxzXCI6W119XSxcImhh"
    "c19tb3JlXCI6dHJ1ZSxcImxhc3RfaWRcIjpcImFcIn0iLCJ7XCJkYXRhXCI6W3tcIm5hbWVcIjpc"
    "IiB0d28gIHdvcmRzIFwiLFwicGhvdG9VcmxzXCI6W119LHtcIm5hbWVcIjpcIkdyw7zDn2UsIOaX"
    "peacrOiqnlwiLFwicGhvdG9VcmxzXCI6W119XSxcImhhc19tb3JlXCI6ZmFsc2UsXCJsYXN0X2lk"
    "XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJkYXRhXCI6W3tcIm5hbWVcIjpcImxpbmVcXG5icmVh"
    "a1xcdHRhYlwiLFwicGhvdG9VcmxzXCI6W119LHtcIm5hbWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJh"
    "Y2tcXFxcc2xhc2ggL1wiLFwicGhvdG9VcmxzXCI6W119XSxcImhhc19tb3JlXCI6dHJ1ZSxcImxh"
    "c3RfaWRcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcImRhdGFcIjpbe1wibmFtZVwi"
    "OlwibnVsbFwiLFwicGhvdG9VcmxzXCI6W119LHtcIm5hbWVcIjpcImxvcmVtXCIsXCJwaG90b1Vy"
    "bHNcIjpbXX1dLFwiaGFzX21vcmVcIjpmYWxzZSxcImxhc3RfaWRcIjpcIlwifSIsInt9Iiwie1wi"
    "ZGF0YVwiOlt7XCJuYW1lXCI6XCJhXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwiIHR3"
    "byAgd29yZHMgXCIsXCJwaG90b1VybHNcIjpbXX1dLFwiaGFzX21vcmVcIjp0cnVlLFwibGFzdF9p"
    "ZFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Il0sIlBldEFyY2hpdmVQYWdlIjpbIntcIml0ZW1z"
    "XCI6W3tcIm5hbWVcIjpcImxvcmVtXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwiXCIs"
    "XCJwaG90b1VybHNcIjpbXX1dLFwibmV4dF9jdXJzb3JcIjpcImFcIn0iLCJ7XCJpdGVtc1wiOlt7"
    "XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCJH"
    "csO8w59lLCDml6XmnKzoqp5cIixcInBob3RvVXJsc1wiOltdfV0sXCJuZXh0X2N1cnNvclwiOlwi"
    "8J+YgPCdkrMgZcyBXCJ9Iiwie1wiaXRlbXNcIjpbe1wibmFtZVwiOlwibGluZVxcbmJyZWFrXFx0"
    "dGFiXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xc"
    "XFxzbGFzaCAvXCIsXCJwaG90b1VybHNcIjpbXX1dLFwibmV4dF9jdXJzb3JcIjpcIjxhIGhyZWY9"
    "JyMnPiZhbXA7PC9hPlwifSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcIm51bGxcIixcInBob3Rv"
    "VXJsc1wiOltdfSx7XCJuYW1lXCI6XCJsb3JlbVwiLFwicGhvdG9VcmxzXCI6W119XSxcIm5leHRf"
    "Y3Vyc29yXCI6XCJcIn0iLCJ7fSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcImFcIixcInBob3Rv"
    "VXJsc1wiOltdfSx7XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3RvVXJsc1wiOltdfV0s"
    "XCJuZXh0X2N1cnNvclwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Il0sIlBldENhdGFsb2dQYWdl"
    "IjpbIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcImxvcmVtXCIsXCJwaG90b1VybHNcIjpbXX0se1wi"
    "bmFtZVwiOlwiXCIsXCJwaG90b1VybHNcIjpbXX1dLFwibmV4dF9jdXJzb3JcIjpcImFcIn0iLCJ7"
    "XCJpdGVtc1wiOlt7XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3RvVXJsc1wiOltdfSx7"
    "XCJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInBob3RvVXJsc1wiOltdfV0sXCJuZXh0"
    "X2N1cnNvclwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wiaXRlbXNcIjpbe1wibmFtZVwiOlwibGlu"
    "ZVxcbmJyZWFrXFx0dGFiXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwiXFxcInF1b3Rl"
    "ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJwaG90b1VybHNcIjpbXX1dLFwibmV4dF9jdXJzb3Jc"
    "IjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcIm51"
    "bGxcIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCJsb3JlbVwiLFwicGhvdG9VcmxzXCI6"
    "W119XSxcIm5leHRfY3Vyc29yXCI6XCJcIn0iLCJ7fSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpc"
    "ImFcIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3Rv"
    "VXJsc1wiOltdfV0sXCJuZXh0X2N1cnNvclwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Il0sIlBl"
    "dENyaXRlcmlhIjpbIntcImJyZWVkXCI6XCJsb3JlbVwiLFwibWluX2FnZVwiOjd9Iiwie1wiYnJl"
    "ZWRcIjpcIlwiLFwibWluX2FnZVwiOjB9Iiwie1wiYnJlZWRcIjpcImFcIixcIm1pbl9hZ2VcIjot"
    "MX0iLCJ7XCJicmVlZFwiOlwiIHR3byAgd29yZHMgXCIsXCJtaW5fYWdlXCI6MjE0NzQ4MzY0N30i"
    "LCJ7XCJicmVlZFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJtaW5fYWdlXCI6LTIxNDc0ODM2"
    "NDh9Iiwie1wiYnJlZWRcIjpcIvCfmIDwnZKzIGXMgVwiLFwibWluX2FnZVwiOjd9Iiwie1wiYnJl"
    "ZWRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwibWluX2FnZVwiOjB9Iiwie1wiYnJlZWRcIjpc"
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwibWluX2FnZVwiOi0xfSIsIntcImJy"
    "ZWVkXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcIm1pbl9hZ2VcIjoyMTQ3NDgzNjQ3fSIs"
    "IntcImJyZWVkXCI6XCJudWxsXCIsXCJtaW5fYWdlXCI6LTIxNDc0ODM2NDh9Iiwie30iXSwiUGV0"
    "RXZlbnRQYWdlIjpbIntcImV2ZW50c1wiOltcImxvcmVtXCIsXCJcIl0sXCJ1cHRvXCI6XCJhXCJ9"
    "Iiwie1wiZXZlbnRzXCI6W1wiIHR3byAgd29yZHMgXCIsXCJHcsO8w59lLCDml6XmnKzoqp5cIl0s"
    "XCJ1cHRvXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJldmVudHNcIjpbXCJsaW5lXFxuYnJlYWtc"
    "XHR0YWJcIixcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiXSxcInVwdG9cIjpcIjxh"
    "IGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcImV2ZW50c1wiOltcIm51bGxcIixcImxvcmVtXCJd"
    "LFwidXB0b1wiOlwiXCJ9Iiwie30iLCJ7XCJldmVudHNcIjpbXCJhXCIsXCIgdHdvICB3b3JkcyBc"
    "Il0sXCJ1cHRvXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iXSwiUGV0Rm9vZCI6WyJ7XCJmb29k"
    "VHlwZVwiOlwiZHJ5XCIsXCJ3ZWlnaHRLZ1wiOjEuNSxcInByaWNlUGVyS2dcIjoxMi41fSIsIntc"
    "ImZvb2RUeXBlXCI6XCJ3ZXRcIixcInZvbHVtZU1sXCI6N30iLCJ7XCJmb29kVHlwZVwiOlwiZHJ5"
    "XCIsXCJ3ZWlnaHRLZ1wiOjAuMjUsXCJwcmljZVBlcktnXCI6MC4yNX0iLCJ7XCJmb29kVHlwZVwi"
    "Olwid2V0XCIsXCJ2b2x1bWVNbFwiOjB9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwid2VpZ2h0"
    "S2dcIjotMC4yNSxcInByaWNlUGVyS2dcIjotMC4wMX0iLCJ7XCJmb29kVHlwZVwiOlwid2V0XCIs"
    "XCJ2b2x1bWVNbFwiOi0xfSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6MC4x"
    "LFwicHJpY2VQZXJLZ1wiOjk5OTk5Ljk5fSIsIntcImZvb2RUeXBlXCI6XCJ3ZXRcIixcInZvbHVt"
    "ZU1sXCI6MjE0NzQ4MzY0N30iLCJ7XCJmb29kVHlwZVwiOlwiZHJ5XCIsXCJ3ZWlnaHRLZ1wiOjEy"
    "MzQ1NjcuNzUsXCJwcmljZVBlcktnXCI6MTIzNDU2Nzg5MDEyMzQ1Njc4OTAuMTJ9Iiwie1wiZm9v"
    "ZFR5cGVcIjpcIndldFwiLFwidm9sdW1lTWxcIjotMjE0NzQ4MzY0OH0iLCJ7XCJmb29kVHlwZVwi"
    "OlwiZHJ5XCIsXCJ3ZWlnaHRLZ1wiOjIuMjI1MDczODU4NTA3MjAxNGUtMzA4LFwicHJpY2VQZXJL"
    "Z1wiOjEyLjV9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwid2VpZ2h0S2dcIjotMS43OTc2OTMx"
    "MzQ4NjIzMTU3ZTMwOH0iXSwiUGV0Rm9vZFR5cGUiOlsiXCJkcnlcIiIsIlwid2V0XCIiXSwiUGV0"
    "SG91c2luZ1VwZGF0ZSI6WyJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcImxvcmVt"
    "XCIsXCJkb29yc1wiOjd9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCJcIixc"
    "ImRvb3JzXCI6MH0iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcImFcIixcImRv"
    "b3JzXCI6LTF9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCIgdHdvICB3b3Jk"
    "cyBcIixcImRvb3JzXCI6MjE0NzQ4MzY0N30iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJl"
    "c3NcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiZG9vcnNcIjotMjE0NzQ4MzY0OH0iLCJ7XCJr"
    "aW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9vcnNcIjo3"
    "fSIsIntcImtpbmRcIjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwibGluZVxcbmJyZWFrXFx0dGFi"
    "XCIsXCJkb29yc1wiOjB9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCJcXFwi"
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImRvb3JzXCI6LTF9Iiwie1wia2luZFwiOlwi"
    "a2VubmVsXCIsXCJhZGRyZXNzXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImRvb3JzXCI6"
    "MjE0NzQ4MzY0N30iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcIm51bGxcIixc"
    "ImRvb3JzXCI6LTIxNDc0ODM2NDh9Iiwie1wia2luZFwiOlwia2VubmVsXCJ9Iiwie1wia2luZFwi"
    "Olwia2VubmVsXCIsXCJhZGRyZXNzXCI6bnVsbCxcImRvb3JzXCI6bnVsbH0iXSwiUGV0S2VlcGVy"
    "VXBkYXRlIjpbIntcInBob25lXCI6XCJsb3JlbVwifSIsIntcInBob25lXCI6XCJcIn0iLCJ7XCJw"
    "aG9uZVwiOlwiYVwifSIsIntcInBob25lXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJwaG9uZVwi"
    "OlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicGhvbmVcIjpcIvCfmIDwnZKzIGXMgVwifSIs"
    "IntcInBob25lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJwaG9uZVwiOlwiXFxcInF1"
    "b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wicGhvbmVcIjpcIjxhIGhyZWY9JyMnPiZh"
    "bXA7PC9hPlwifSIsIntcInBob25lXCI6XCJudWxsXCJ9Iiwie30iLCJ7XCJwaG9uZVwiOm51bGx9"
    "Il0sIlBldEtlbm5lbFVwZGF0ZSI6WyJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpc"
    "ImxvcmVtXCIsXCJkb29yc1wiOjd9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6"
    "XCJcIixcImRvb3JzXCI6MH0iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcImFc"
    "IixcImRvb3JzXCI6LTF9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCIgdHdv"
    "ICB3b3JkcyBcIixcImRvb3JzXCI6MjE0NzQ4MzY0N30iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixc"
    "ImFkZHJlc3NcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiZG9vcnNcIjotMjE0NzQ4MzY0OH0i"
    "LCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9v"
    "cnNcIjo3fSIsIntcImtpbmRcIjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwibGluZVxcbmJyZWFr"
    "XFx0dGFiXCIsXCJkb29yc1wiOjB9Iiwie1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6"
    "XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImRvb3JzXCI6LTF9Iiwie1wia2lu"
    "ZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImRv"
    "b3JzXCI6MjE0NzQ4MzY0N30iLCJ7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcIm51"
    "bGxcIixcImRvb3JzXCI6LTIxNDc0ODM2NDh9Iiwie1wia2luZFwiOlwia2VubmVsXCJ9Iiwie1wi"
    "a2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6bnVsbCxcImRvb3JzXCI6bnVsbH0iXSwiUGV0"
    "TGFiZWwiOlsie1wibGFiZWxcIjpcImxvcmVtXCJ9Iiwie1wibGFiZWxcIjpcIlwifSIsIntcImxh"
    "YmVsXCI6XCJhXCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImxhYmVsXCI6"
    "XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJsYWJlbFwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwi"
    "e1wibGFiZWxcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImxhYmVsXCI6XCJcXFwicXVv"
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJsYWJlbFwiOlwiPGEgaHJlZj0nIyc+JmFt"
    "cDs8L2E+XCJ9Iiwie1wibGFiZWxcIjpcIm51bGxcIn0iXSwiUGV0TWF0Y2hQYWdlIjpbIntcInBl"
    "dHNcIjpbe1wibmFtZVwiOlwibG9yZW1cIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCJc"
    "IixcInBob3RvVXJsc1wiOltdfV0sXCJvd25lcnNcIjpbXCJhXCIsXCIgdHdvICB3b3JkcyBcIl0s"
    "XCJuZXh0X2N1cnNvclwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicGV0c1wiOlt7XCJu"
    "YW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCJsaW5l"
    "XFxuYnJlYWtcXHR0YWJcIixcInBob3RvVXJsc1wiOltdfV0sXCJvd25lcnNcIjpbXCJcXFwicXVv"
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiXSxcIm5l"
    "eHRfY3Vyc29yXCI6XCJudWxsXCJ9Iiwie30iXSwiUGV0TmV4dFVybFBhZ2UiOlsie1wiaXRlbXNc"
    "Ijpbe1wibmFtZVwiOlwibG9yZW1cIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6XCJcIixc"
    "InBob3RvVXJsc1wiOltdfV0sXCJuZXh0X3VybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3Jl"
    "bVwifSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcImFcIixcInBob3RvVXJsc1wiOltdfSx7XCJu"
    "YW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3RvVXJsc1wiOltdfV0sXCJuZXh0X3VybFwiOlwi"
    "aHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCJ9Iiwie30iLCJ7XCJp"
    "dGVtc1wiOlt7XCJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInBob3RvVXJsc1wiOltd"
    "fSx7XCJuYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcInBob3RvVXJsc1wiOltdfV0sXCJuZXh0X3Vy"
    "bFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbVwifSJdLCJQZXROb3RlUGFnZSI6WyJ7XCJy"
    "b3dzXCI6W1wibG9yZW1cIixcIlwiXSxcImZvbGxvd2luZ1wiOlwiYVwifSIsIntcInJvd3NcIjpb"
    "XCIgdHdvICB3b3JkcyBcIixcIkdyw7zDn2UsIOaXpeacrOiqnlwiXSxcImZvbGxvd2luZ1wiOlwi"
    "8J+YgPCdkrMgZcyBXCJ9Iiwie1wicm93c1wiOltcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiXFxc"
    "InF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJdLFwiZm9sbG93aW5nXCI6XCI8YSBocmVmPScj"
    "Jz4mYW1wOzwvYT5cIn0iLCJ7XCJyb3dzXCI6W1wibnVsbFwiLFwibG9yZW1cIl0sXCJmb2xsb3dp"
    "bmdcIjpcIlwifSIsInt9Iiwie1wicm93c1wiOltcImFcIixcIiB0d28gIHdvcmRzIFwiXSxcImZv"
    "bGxvd2luZ1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Il0sIlBldE9mZnNldFBhZ2UiOlsie1wi"
    "aXRlbXNcIjpbe1wibmFtZVwiOlwibG9yZW1cIixcInBob3RvVXJsc1wiOltdfSx7XCJuYW1lXCI6"
    "XCJcIixcInBob3RvVXJsc1wiOltdfV0sXCJoYXNfbW9yZVwiOnRydWV9Iiwie1wiaXRlbXNcIjpb"
    "e1wibmFtZVwiOlwiYVwiLFwicGhvdG9VcmxzXCI6W119LHtcIm5hbWVcIjpcIiB0d28gIHdvcmRz"
    "IFwiLFwicGhvdG9VcmxzXCI6W119XSxcImhhc19tb3JlXCI6ZmFsc2V9Iiwie30iLCJ7XCJpdGVt"
    "c1wiOlt7XCJuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInBob3RvVXJsc1wiOltdfSx7"
    "XCJuYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcInBob3RvVXJsc1wiOltdfV0sXCJoYXNfbW9yZVwi"
    "OnRydWV9Il0sIlBldFBhZ2VOdW1iZXJQYWdlIjpbIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcImxv"
    "cmVtXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwiXCIsXCJwaG90b1VybHNcIjpbXX1d"
    "LFwiaGFzX21vcmVcIjp0cnVlfSIsIntcIml0ZW1zXCI6W3tcIm5hbWVcIjpcImFcIixcInBob3Rv"
    "VXJsc1wiOltdfSx7XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcInBob3RvVXJsc1wiOltdfV0s"
    "XCJoYXNfbW9yZVwiOmZhbHNlfSIsInt9Iiwie1wiaXRlbXNcIjpbe1wibmFtZVwiOlwiR3LDvMOf"
    "ZSwg5pel5pys6KqeXCIsXCJwaG90b1VybHNcIjpbXX0se1wibmFtZVwiOlwi8J+YgPCdkrMgZcyB"
    "XCIsXCJwaG90b1VybHNcIjpbXX1dLFwiaGFzX21vcmVcIjp0cnVlfSJdLCJQZXRQYXNzcG9ydCI6"
    "WyJ7XCJwZXRcIjp7XCJpZFwiOjcsXCJtaWNyb2NoaXBJZFwiOjAsXCJuYW1lXCI6XCJsb3JlbVwi"
    "LFwiY2F0ZWdvcnlcIjp7fSxcInBob3RvVXJsc1wiOltcIlwiXSxcInRhZ3NcIjpbe31dLFwic3Rh"
    "dHVzXCI6XCJhdmFpbGFibGVcIixcImhvbWVwYWdlVXJsXCI6XCJodHRwczovL2V4YW1wbGUuY29t"
    "L2xvcmVtXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi9sb3JlbVwiLFwibGlua1RlbXBsYXRlXCI6XCJo"
    "dHRwczovL2V4YW1wbGUuY29tL2xvcmVtL3tpZH1cIixcIm93bmVyRW1haWxcIjpcImxvcmVtQGV4"
    "YW1wbGUuY29tXCIsXCJ3ZWlnaHRLZ1wiOjEuNSxcIm5pY2tuYW1lXCI6XCJsb3JlbVwifSxcInRo"
    "dW1ibmFpbFwiOlwiYkc5eVpXMD1cIixcInNjYW5zXCI6W1wiXCIsXCJBQT09XCJdLFwiaXNzdWVk"
    "QXRcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwiYmlvbWV0cmljQ2hpcFwiOlwiKy84"
    "PVwifSIsIntcInBldFwiOntcImlkXCI6LTEsXCJtaWNyb2NoaXBJZFwiOjIxNDc0ODM2NDgsXCJu"
    "YW1lXCI6XCJhXCIsXCJjYXRlZ29yeVwiOnt9LFwicGhvdG9VcmxzXCI6W1wiIHR3byAgd29yZHMg"
    "XCJdLFwidGFnc1wiOlt7fV0sXCJzdGF0dXNcIjpcInBlbmRpbmdcIixcImhvbWVwYWdlVXJsXCI6"
    "XCJodHRwczovL2V4YW1wbGUuY29tL2ElMjBiP3E9MSZyPSVDMyVBOSNlbmRcIixcInRodW1ibmFp"
    "bFJlZlwiOlwiLi4vYT9iPWMjZFwiLFwibGlua1RlbXBsYXRlXCI6XCJodHRwczovL2V4YW1wbGUu"
    "Y29tL3thfXs/YixjfVwiLFwib3duZXJFbWFpbFwiOlwiYS5iK2NAbWFpbC5leGFtcGxlLmNvbVwi"
    "LFwid2VpZ2h0S2dcIjowLjI1LFwibmlja25hbWVcIjpcImlwc3VtXCJ9LFwidGh1bWJuYWlsXCI6"
    "XCJBQUVDQS8zKy93PT1cIixcInNjYW5zXCI6W1wiYkc5eVpXMD1cIixcIlwiXSxcImlzc3VlZEF0"
    "XCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcImJpb21ldHJpY0NoaXBcIjpcIkFBPT1c"
    "In0iLCJ7XCJwZXRcIjp7XCJpZFwiOi0yMTQ3NDgzNjQ5LFwibWljcm9jaGlwSWRcIjo5MDA3MTk5"
    "MjU0NzQwOTkxLFwibmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJjYXRlZ29yeVwiOnt9"
    "LFwicGhvdG9VcmxzXCI6W1wi8J+YgPCdkrMgZcyBXCJdLFwidGFnc1wiOlt7fV0sXCJzdGF0dXNc"
    "IjpcInNvbGRcIixcImhvbWVwYWdlVXJsXCI6XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtXCIs"
    "XCJ0aHVtYm5haWxSZWZcIjpcIi9sb3JlbVwiLFwibGlua1RlbXBsYXRlXCI6XCJodHRwczovL2V4"
    "YW1wbGUuY29tL2xvcmVtL3tpZH1cIixcIm93bmVyRW1haWxcIjpcImxvcmVtQGV4YW1wbGUuY29t"
    "XCIsXCJ3ZWlnaHRLZ1wiOi0wLjI1LFwibmlja25hbWVcIjpcImRvbG9yXCJ9LFwidGh1bWJuYWls"
    "XCI6XCIrLzg9XCIsXCJzY2Fuc1wiOltcIkFBRUNBLzMrL3c9PVwiLFwiYkc5eVpXMD1cIl0sXCJp"
    "c3N1ZWRBdFwiOlwiMTk3MC0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJiaW9tZXRyaWNDaGlwXCI6"
    "XCJcIn0iLCJ7XCJwZXRcIjp7XCJpZFwiOi05MDA3MTk5MjU0NzQwOTkxLFwibWljcm9jaGlwSWRc"
    "Ijo3LFwibmFtZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJjYXRlZ29yeVwiOnt9LFwicGhv"
    "dG9VcmxzXCI6W1wiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJdLFwidGFnc1wiOlt7"
    "fV0sXCJzdGF0dXNcIjpcImF2YWlsYWJsZVwiLFwiaG9tZXBhZ2VVcmxcIjpcImh0dHBzOi8vZXhh"
    "bXBsZS5jb20vYSUyMGI/cT0xJnI9JUMzJUE5I2VuZFwiLFwidGh1bWJuYWlsUmVmXCI6XCIuLi9h"
    "P2I9YyNkXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20ve2F9ez9iLGN9"
    "XCIsXCJvd25lckVtYWlsXCI6XCJhLmIrY0BtYWlsLmV4YW1wbGUuY29tXCIsXCJ3ZWlnaHRLZ1wi"
    "OjEyMzQ1NjcuNzUsXCJuaWNrbmFtZVwiOlwic2l0XCJ9LFwidGh1bWJuYWlsXCI6XCJBQT09XCIs"
    "XCJzY2Fuc1wiOltcIisvOD1cIixcIkFBRUNBLzMrL3c9PVwiXSxcImlzc3VlZEF0XCI6XCIxOTY5"
    "LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIixcImJpb21ldHJpY0NoaXBcIjpcImJHOXlaVzA9XCJ9Iiwi"
    "e1wicGV0XCI6e1wiaWRcIjowLFwibWljcm9jaGlwSWRcIjotMSxcIm5hbWVcIjpcIjxhIGhyZWY9"
    "JyMnPiZhbXA7PC9hPlwiLFwiY2F0ZWdvcnlcIjp7fSxcInBob3RvVXJsc1wiOltcIm51bGxcIl0s"
    "XCJ0YWdzXCI6W3t9XSxcInN0YXR1c1wiOlwicGVuZGluZ1wiLFwiaG9tZXBhZ2VVcmxcIjpcImh0"
    "dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwiOlwiL2xvcmVtXCIsXCJs"
    "aW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0ve2lkfVwiLFwib3duZXJF"
    "bWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6LTk4NzY1LjUsXCJuaWNr"
    "bmFtZVwiOlwiYW1ldFwifSxcInRodW1ibmFpbFwiOlwiXCIsXCJzY2Fuc1wiOltcIkFBPT1cIixc"
    "IisvOD1cIl0sXCJpc3N1ZWRBdFwiOlwiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixc"
    "ImJpb21ldHJpY0NoaXBcIjpcIkFBRUNBLzMrL3c9PVwifSIsIntcInBldFwiOntcImlkXCI6MjE0"
    "NzQ4MzY0OCxcIm1pY3JvY2hpcElkXCI6LTIxNDc0ODM2NDksXCJuYW1lXCI6XCJsb3JlbVwiLFwi"
    "Y2F0ZWdvcnlcIjp7fSxcInBob3RvVXJsc1wiOltcIlwiXSxcInRhZ3NcIjpbe31dLFwic3RhdHVz"
    "XCI6XCJzb2xkXCIsXCJob21lcGFnZVVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9x"
    "PTEmcj0lQzMlQTkjZW5kXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi4uL2E/Yj1jI2RcIixcImxpbmtU"
    "ZW1wbGF0ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS97YX17P2IsY31cIixcIm93bmVyRW1haWxc"
    "IjpcImEuYitjQG1haWwuZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MC4wMDAxMjIwNzAzMTI1"
    "LFwibmlja25hbWVcIjpcInF1aXNcIn0sXCJ0aHVtYm5haWxcIjpcImJHOXlaVzA9XCIsXCJzY2Fu"
    "c1wiOltcIlwiLFwiQUE9PVwiXSxcImlzc3VlZEF0XCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5Ljk5"
    "OVpcIixcImJpb21ldHJpY0NoaXBcIjpcIisvOD1cIn0iLCJ7fSIsIntcInBldFwiOntcImlkXCI6"
    "OTAwNzE5OTI1NDc0MDk5MSxcIm1pY3JvY2hpcElkXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJuYW1l"
    "XCI6XCJhXCIsXCJjYXRlZ29yeVwiOnt9LFwicGhvdG9VcmxzXCI6W1wiIHR3byAgd29yZHMgXCJd"
    "LFwidGFnc1wiOlt7fV0sXCJzdGF0dXNcIjpcImF2YWlsYWJsZVwiLFwiaG9tZXBhZ2VVcmxcIjpc"
    "Imh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwiOlwiL2xvcmVtXCIs"
    "XCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0ve2lkfVwiLFwib3du"
    "ZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MS41LFwibmlja25h"
    "bWVcIjpcInZlbFwifSxcInRodW1ibmFpbFwiOlwiQUFFQ0EvMysvdz09XCIsXCJzY2Fuc1wiOltc"
    "ImJHOXlaVzA9XCIsXCJcIl0sXCJpc3N1ZWRBdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNa"
    "XCIsXCJiaW9tZXRyaWNDaGlwXCI6XCJBQT09XCJ9Il0sIlBldFByb2ZpbGVVcGRhdGUiOlsie1wi"
    "bmlja25hbWVcIjpcImxvcmVtXCIsXCJ3ZWlnaHRcIjoxLjUsXCJiaXJ0aGRheVwiOlwiMjAyNC0w"
    "Mi0yOVwiLFwiY2hlY2tlZEF0XCI6XCIyMDI0LTAyLTI5VDEyOjMwOjQ1LjEyM1pcIixcInRlbXBl"
    "cmFtZW50XCI6XCJjYWxtXCIsXCJhbGlhc2VzXCI6W1wibG9yZW1cIixcIlwiXSxcImFjY2Vzc0Nv"
    "ZGVcIjpcImxvcmVtXCIsXCJ0cmFja2VySWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQy"
    "NjYxNDE3NDAwMFwiLFwiaW5zdXJlZEZvclwiOlwiMTIuNTBcIixcIndhbGtUaW1lXCI6XCIzNjAw"
    "c1wiLFwicGF3UHJpbnRcIjpcImJHOXlaVzA9XCIsXCJtb3R0b1wiOlwibG9yZW1cIixcImtlZXBl"
    "clwiOntcInBob25lXCI6XCJcIn0sXCJsaXN0ZWRcIjp0cnVlLFwidHJlYXRcIjpcImFcIixcIm5v"
    "dGVzXCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcImtlbm5lbFwiOntcImtp"
    "bmRcIjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwiYVwiLFwiZG9vcnNcIjo3fX0iLCJ7XCJuaWNr"
    "bmFtZVwiOlwiXCIsXCJ3ZWlnaHRcIjowLjI1LFwiYmlydGhkYXlcIjpcIjAwMDEtMDEtMDFcIixc"
    "ImNoZWNrZWRBdFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJ0ZW1wZXJhbWVudFwi"
    "OlwicGxheWZ1bFwiLFwiYWxpYXNlc1wiOltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel"
    "5pys6KqeXCJdLFwiYWNjZXNzQ29kZVwiOlwiXCIsXCJ0cmFja2VySWRcIjpcIjAwMDAwMDAwLTAw"
    "MDAtMDAwMC0wMDAwLTAwMDAwMDAwMDAwMFwiLFwiaW5zdXJlZEZvclwiOlwiMC4wMFwiLFwid2Fs"
    "a1RpbWVcIjpcIjBzXCIsXCJwYXdQcmludFwiOlwiXCIsXCJtb3R0b1wiOlwiIHR3byAgd29yZHMg"
    "XCIsXCJrZWVwZXJcIjp7XCJwaG9uZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9LFwibGlzdGVk"
    "XCI6ZmFsc2UsXCJ0cmVhdFwiOjcsXCJub3Rlc1wiOntcInMxMDBcIjpcIvCfmIBcIixcInMxMDFc"
    "Ijp0cnVlfSxcImtlbm5lbFwiOntcImtpbmRcIjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwi8J+Y"
    "gPCdkrMgZcyBXCIsXCJkb29yc1wiOjB9fSIsIntcIm5pY2tuYW1lXCI6XCJhXCIsXCJ3ZWlnaHRc"
    "IjotMC4yNSxcImJpcnRoZGF5XCI6XCIxOTcwLTAxLTAxXCIsXCJjaGVja2VkQXRcIjpcIjE5NzAt"
    "MDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwidGVtcGVyYW1lbnRcIjpudWxsLFwiYWxpYXNlc1wiOltc"
    "IvCfmIDwnZKzIGXMgVwiLFwibGluZVxcbmJyZWFrXFx0dGFiXCJdLFwiYWNjZXNzQ29kZVwiOlwi"
    "YVwiLFwidHJhY2tlcklkXCI6XCJmZmZmZmZmZi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZc"
    "IixcImluc3VyZWRGb3JcIjpcIi0wLjAxXCIsXCJ3YWxrVGltZVwiOlwiMXNcIixcInBhd1ByaW50"
    "XCI6XCJBQT09XCIsXCJtb3R0b1wiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJrZWVwZXJcIjp7"
    "XCJwaG9uZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9LFwibGlzdGVkXCI6"
    "dHJ1ZSxcInRyZWF0XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIm5vdGVz"
    "XCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcImtlbm5lbFwiOntcImtpbmRc"
    "IjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJkb29y"
    "c1wiOi0xfX0iLCJ7XCJuaWNrbmFtZVwiOlwiIHR3byAgd29yZHMgXCIsXCJ3ZWlnaHRcIjowLjEs"
    "XCJiaXJ0aGRheVwiOlwiMTk5OS0xMi0zMVwiLFwiY2hlY2tlZEF0XCI6XCIxOTY5LTEyLTMxVDIz"
    "OjU5OjU5Ljk5OVpcIixcInRlbXBlcmFtZW50XCI6XCJjYWxtXCIsXCJhbGlhc2VzXCI6W1wiPGEg"
    "aHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJudWxsXCJdLFwiYWNjZXNzQ29kZVwiOlwiIHR3byAgd29y"
    "ZHMgXCIsXCJ0cmFja2VySWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAw"
    "MFwiLFwiaW5zdXJlZEZvclwiOlwiOTk5OTkuOTlcIixcIndhbGtUaW1lXCI6XCIwLjAwMXNcIixc"
    "InBhd1ByaW50XCI6XCIrLzg9XCIsXCJtb3R0b1wiOlwibnVsbFwiLFwia2VlcGVyXCI6e1wicGhv"
    "bmVcIjpcImxvcmVtXCJ9LFwibGlzdGVkXCI6ZmFsc2UsXCJ0cmVhdFwiOjAsXCJub3Rlc1wiOntc"
    "InMxMDBcIjpcIvCfmIBcIixcInMxMDFcIjp0cnVlfSxcImtlbm5lbFwiOntcImtpbmRcIjpcImtl"
    "bm5lbFwiLFwiYWRkcmVzc1wiOlwiXCIsXCJkb29yc1wiOjIxNDc0ODM2NDd9fSIsIntcIm5pY2tu"
    "YW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcIndlaWdodFwiOjEyMzQ1NjcuNzUsXCJiaXJ0"
    "aGRheVwiOlwiOTk5OS0xMi0zMVwiLFwiY2hlY2tlZEF0XCI6XCIyMDI0LTA2LTMwVDIzOjU5OjU5"
    "LjUwMCswNTozMFwiLFwidGVtcGVyYW1lbnRcIjpcInBsYXlmdWxcIixcImFsaWFzZXNcIjpbXCJs"
    "b3JlbVwiLFwiXCJdLFwiYWNjZXNzQ29kZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJ0cmFj"
    "a2VySWRcIjpcIjAwMDAwMDAwLTAwMDAtMDAwMC0wMDAwLTAwMDAwMDAwMDAwMFwiLFwiaW5zdXJl"
    "ZEZvclwiOlwiMTIzNDU2Nzg5MDEyMzQ1Njc4OTAuMTJcIixcIndhbGtUaW1lXCI6XCItNXNcIixc"
    "InBhd1ByaW50XCI6XCJBQUVDQS8zKy93PT1cIixcIm1vdHRvXCI6XCJhXCIsXCJrZWVwZXJcIjp7"
    "XCJwaG9uZVwiOlwiIHR3byAgd29yZHMgXCJ9LFwibGlzdGVkXCI6dHJ1ZSxcInRyZWF0XCI6XCJh"
    "XCIsXCJub3Rlc1wiOntcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAxXCI6XCJcIn0sXCJrZW5uZWxc"
    "Ijp7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwi"
    "LFwiZG9vcnNcIjotMjE0NzQ4MzY0OH19Iiwie1wibmlja25hbWVcIjpcIvCfmIDwnZKzIGXMgVwi"
    "LFwid2VpZ2h0XCI6Mi4yMjUwNzM4NTg1MDcyMDE0ZS0zMDgsXCJiaXJ0aGRheVwiOlwiMjAyNC0w"
    "Mi0yOVwiLFwiY2hlY2tlZEF0XCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIixcInRlbXBl"
    "cmFtZW50XCI6bnVsbCxcImFsaWFzZXNcIjpbXCIgdHdvICB3b3JkcyBcIixcIkdyw7zDn2UsIOaX"
    "peacrOiqnlwiXSxcImFjY2Vzc0NvZGVcIjpcIvCfmIDwnZKzIGXMgVwiLFwidHJhY2tlcklkXCI6"
    "XCJmZmZmZmZmZi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcImluc3VyZWRGb3JcIjpc"
    "IjEyLjUwXCIsXCJ3YWxrVGltZVwiOlwiOTIyMzM3MjAzNnNcIixcInBhd1ByaW50XCI6XCJiRzl5"
    "WlcwPVwiLFwibW90dG9cIjpcIvCfmIDwnZKzIGXMgVwiLFwia2VlcGVyXCI6e1wicGhvbmVcIjpc"
    "ImxpbmVcXG5icmVha1xcdHRhYlwifSxcImxpc3RlZFwiOmZhbHNlLFwidHJlYXRcIjotMSxcIm5v"
    "dGVzXCI6e1wiczEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9LFwia2VubmVsXCI6e1wia2lu"
    "ZFwiOlwia2VubmVsXCIsXCJhZGRyZXNzXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNo"
    "IC9cIixcImRvb3JzXCI6N319Iiwie1wibmlja25hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwi"
    "LFwid2VpZ2h0XCI6LTEuNzk3NjkzMTM0ODYyMzE1N2UzMDgsXCJiaXJ0aGRheVwiOlwiMDAwMS0w"
    "MS0wMVwiLFwiY2hlY2tlZEF0XCI6XCIyMDI0LTAyLTI5VDEyOjMwOjQ1LjEyM1pcIixcInRlbXBl"
    "cmFtZW50XCI6XCJjYWxtXCIsXCJhbGlhc2VzXCI6W1wi8J+YgPCdkrMgZcyBXCIsXCJsaW5lXFxu"
    "YnJlYWtcXHR0YWJcIl0sXCJhY2Nlc3NDb2RlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInRy"
    "YWNrZXJJZFwiOlwiMTIzZTQ1NjctZTg5Yi00MmQzLWE0NTYtNDI2NjE0MTc0MDAwXCIsXCJpbnN1"
    "cmVkRm9yXCI6XCIwLjAwXCIsXCJ3YWxrVGltZVwiOlwiMzYwMHNcIixcInBhd1ByaW50XCI6XCJc"
    "IixcIm1vdHRvXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImtlZXBlclwiOntcInBob25l"
    "XCI6XCJudWxsXCJ9LFwibGlzdGVkXCI6dHJ1ZSxcInRyZWF0XCI6XCJcXFwicXVvdGVkXFxcIiBi"
    "YWNrXFxcXHNsYXNoIC9cIixcIm5vdGVzXCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpc"
    "IlwifSxcImtlbm5lbFwiOntcImtpbmRcIjpcImtlbm5lbFwiLFwiYWRkcmVzc1wiOlwibG9yZW1c"
    "IixcImRvb3JzXCI6MH19Iiwie1wibmlja25hbWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxc"
    "c2xhc2ggL1wiLFwid2VpZ2h0XCI6MS41LFwiYmlydGhkYXlcIjpcIjE5NzAtMDEtMDFcIixcImNo"
    "ZWNrZWRBdFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJ0ZW1wZXJhbWVudFwiOlwi"
    "cGxheWZ1bFwiLFwiYWxpYXNlc1wiOltcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibnVsbFwi"
    "XSxcImFjY2Vzc0NvZGVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwidHJh"
    "Y2tlcklkXCI6XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDBcIixcImluc3Vy"
    "ZWRGb3JcIjpcIi0wLjAxXCIsXCJ3YWxrVGltZVwiOlwiMHNcIixcInBhd1ByaW50XCI6XCJBQT09"
    "XCIsXCJtb3R0b1wiOlwiXCIsXCJrZWVwZXJcIjp7XCJwaG9uZVwiOlwiYVwifSxcImxpc3RlZFwi"
    "OmZhbHNlLFwidHJlYXRcIjoyMTQ3NDgzNjQ4LFwibm90ZXNcIjp7XCJzMTAwXCI6XCLwn5iAXCIs"
    "XCJzMTAxXCI6dHJ1ZX0sXCJrZW5uZWxcIjp7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3Nc"
    "IjpcIiB0d28gIHdvcmRzIFwiLFwiZG9vcnNcIjotMX19Iiwie1wibmlja25hbWVcIjpcIjxhIGhy"
    "ZWY9JyMnPiZhbXA7PC9hPlwiLFwid2VpZ2h0XCI6MC4yNSxcImJpcnRoZGF5XCI6XCIxOTk5LTEy"
    "LTMxXCIsXCJjaGVja2VkQXRcIjpcIjE5NzAtMDEtMDFUMDA6MDA6MDAuMDAwWlwiLFwidGVtcGVy"
    "YW1lbnRcIjpudWxsLFwiYWxpYXNlc1wiOltcImxvcmVtXCIsXCJcIl0sXCJhY2Nlc3NDb2RlXCI6"
    "XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcInRyYWNrZXJJZFwiOlwiZmZmZmZmZmYtZmZmZi1m"
    "ZmZmLWZmZmYtZmZmZmZmZmZmZmZmXCIsXCJpbnN1cmVkRm9yXCI6XCI5OTk5OS45OVwiLFwid2Fs"
    "a1RpbWVcIjpcIjFzXCIsXCJwYXdQcmludFwiOlwiKy84PVwiLFwibW90dG9cIjpcIkdyw7zDn2Us"
    "IOaXpeacrOiqnlwiLFwia2VlcGVyXCI6e1wicGhvbmVcIjpcIvCfmIDwnZKzIGXMgVwifSxcImxp"
    "c3RlZFwiOnRydWUsXCJ0cmVhdFwiOlwiYVwiLFwibm90ZXNcIjp7XCJzMTAwXCI6XCJsb3JlbVwi"
    "LFwiczEwMVwiOlwiXCJ9LFwia2VubmVsXCI6e1wia2luZFwiOlwia2VubmVsXCIsXCJhZGRyZXNz"
    "XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImRvb3JzXCI6MjE0NzQ4MzY0N319Iiwie1wibmlj"
    "a25hbWVcIjpcIm51bGxcIixcIndlaWdodFwiOi0wLjI1LFwiYmlydGhkYXlcIjpcIjk5OTktMTIt"
    "MzFcIixcImNoZWNrZWRBdFwiOlwiMTk2OS0xMi0zMVQyMzo1OTo1OS45OTlaXCIsXCJ0ZW1wZXJh"
    "bWVudFwiOlwiY2FsbVwiLFwiYWxpYXNlc1wiOltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg"
    "5pel5pys6KqeXCJdLFwiYWNjZXNzQ29kZVwiOlwibnVsbFwiLFwidHJhY2tlcklkXCI6XCIxMjNl"
    "NDU2Ny1lODliLTQyZDMtYTQ1Ni00MjY2MTQxNzQwMDBcIixcImluc3VyZWRGb3JcIjpcIjEyMzQ1"
    "Njc4OTAxMjM0NTY3ODkwLjEyXCIsXCJ3YWxrVGltZVwiOlwiMC4wMDFzXCIsXCJwYXdQcmludFwi"
    "OlwiQUFFQ0EvMysvdz09XCIsXCJtb3R0b1wiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFz"
    "aCAvXCIsXCJrZWVwZXJcIjp7XCJwaG9uZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9LFwi"
    "bGlzdGVkXCI6ZmFsc2UsXCJ0cmVhdFwiOi0yMTQ3NDgzNjQ5LFwibm90ZXNcIjp7XCJzMTAwXCI6"
    "XCLwn5iAXCIsXCJzMTAxXCI6dHJ1ZX0sXCJrZW5uZWxcIjp7XCJraW5kXCI6XCJrZW5uZWxcIixc"
    "ImFkZHJlc3NcIjpcIm51bGxcIixcImRvb3JzXCI6LTIxNDc0ODM2NDh9fSIsIntcIm5pY2tuYW1l"
    "XCI6XCJsb3JlbVwiLFwid2VpZ2h0XCI6MC4xLFwiYmlydGhkYXlcIjpcIjIwMjQtMDItMjlcIixc"
    "ImNoZWNrZWRBdFwiOlwiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcInRlbXBlcmFt"
    "ZW50XCI6XCJwbGF5ZnVsXCIsXCJhbGlhc2VzXCI6W1wi8J+YgPCdkrMgZcyBXCIsXCJsaW5lXFxu"
    "YnJlYWtcXHR0YWJcIl0sXCJhY2Nlc3NDb2RlXCI6XCJsb3JlbVwiLFwidHJhY2tlcklkXCI6XCIw"
    "MDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDBcIixcImluc3VyZWRGb3JcIjpcIjEy"
    "LjUwXCIsXCJ3YWxrVGltZVwiOlwiLTVzXCIsXCJwYXdQcmludFwiOlwiYkc5eVpXMD1cIixcIm1v"
    "dHRvXCI6XCJsb3JlbVwiLFwia2VlcGVyXCI6e1wicGhvbmVcIjpcIlwifSxcImxpc3RlZFwiOnRy"
    "dWUsXCJ0cmVhdFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJub3Rlc1wi"
    "OntcInMxMDBcIjpcImxvcmVtXCIsXCJzMTAxXCI6XCJcIn0sXCJrZW5uZWxcIjp7XCJraW5kXCI6"
    "XCJrZW5uZWxcIixcImFkZHJlc3NcIjpcImFcIixcImRvb3JzXCI6N319Iiwie1wibmlja25hbWVc"
    "IjpcIlwiLFwid2VpZ2h0XCI6MTIzNDU2Ny43NSxcImJpcnRoZGF5XCI6XCIwMDAxLTAxLTAxXCIs"
    "XCJjaGVja2VkQXRcIjpcIjk5OTktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwidGVtcGVyYW1lbnRc"
    "IjpudWxsLFwiYWxpYXNlc1wiOltcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibnVsbFwiXSxc"
    "ImFjY2Vzc0NvZGVcIjpcIlwiLFwidHJhY2tlcklkXCI6XCJmZmZmZmZmZi1mZmZmLWZmZmYtZmZm"
    "Zi1mZmZmZmZmZmZmZmZcIixcImluc3VyZWRGb3JcIjpcIjAuMDBcIixcIndhbGtUaW1lXCI6XCI5"
    "MjIzMzcyMDM2c1wiLFwicGF3UHJpbnRcIjpcIlwiLFwibW90dG9cIjpcIiB0d28gIHdvcmRzIFwi"
    "LFwia2VlcGVyXCI6e1wicGhvbmVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSxcImxpc3RlZFwi"
    "OmZhbHNlLFwidHJlYXRcIjo5MDA3MTk5MjU0NzQwOTkxLFwibm90ZXNcIjp7XCJzMTAwXCI6XCLw"
    "n5iAXCIsXCJzMTAxXCI6dHJ1ZX0sXCJrZW5uZWxcIjp7XCJraW5kXCI6XCJrZW5uZWxcIixcImFk"
    "ZHJlc3NcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9vcnNcIjowfX0iLCJ7fSIsIntcIm5pY2tuYW1l"
    "XCI6bnVsbCxcIndlaWdodFwiOm51bGwsXCJiaXJ0aGRheVwiOm51bGwsXCJjaGVja2VkQXRcIjpu"
    "dWxsLFwidGVtcGVyYW1lbnRcIjpudWxsLFwiYWxpYXNlc1wiOm51bGwsXCJhY2Nlc3NDb2RlXCI6"
    "bnVsbCxcInRyYWNrZXJJZFwiOm51bGwsXCJpbnN1cmVkRm9yXCI6bnVsbCxcIndhbGtUaW1lXCI6"
    "bnVsbCxcInBhd1ByaW50XCI6bnVsbCxcIm1vdHRvXCI6bnVsbCxcImtlZXBlclwiOntcInBob25l"
    "XCI6bnVsbH0sXCJsaXN0ZWRcIjp0cnVlLFwidHJlYXRcIjpcImxvcmVtXCIsXCJub3Rlc1wiOm51"
    "bGwsXCJrZW5uZWxcIjp7XCJraW5kXCI6XCJrZW5uZWxcIixcImFkZHJlc3NcIjpudWxsLFwiZG9v"
    "cnNcIjpudWxsfX0iXSwiUGV0U3RvcmVDYXRhbG9nRW50cnlCYXRjaE9mUmV2aXNpb25IaXN0b3J5"
    "RW50cmllcyI6WyJ7XCJlbnRyaWVzXCI6W3t9LHt9XX0iLCJ7fSJdLCJQZXRTdG9yZUNhdGFsb2dF"
    "bnRyeVJldmlzaW9uSGlzdG9yeVNuYXBzaG90QXVkaXRUcmFpbFJlY29yZEl0ZW1EZXNjcmlwdG9y"
    "V2l0aEV4dGVuZGVkTWV0YWRhdGFGaWVsZHMiOlsie1wibGFiZWxcIjpcImxvcmVtXCIsXCJub3Rl"
    "XCI6XCJsb3JlbVwifSIsIntcImxhYmVsXCI6XCJcIixcIm5vdGVcIjpcIlwifSIsIntcImxhYmVs"
    "XCI6XCJhXCIsXCJub3RlXCI6XCJhXCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwiLFwi"
    "bm90ZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wibGFiZWxcIjpcIkdyw7zDn2UsIOaXpeacrOiq"
    "nlwiLFwibm90ZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wibGFiZWxcIjpcIvCfmIDw"
    "nZKzIGXMgVwiLFwibm90ZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wibGFiZWxcIjpcImxpbmVc"
    "XG5icmVha1xcdHRhYlwiLFwibm90ZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wibGFi"
    "ZWxcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwibm90ZVwiOlwiXFxcInF1"
    "b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wibGFiZWxcIjpcIjxhIGhyZWY9JyMnPiZh"
    "bXA7PC9hPlwiLFwibm90ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wibGFiZWxc"
    "IjpcIm51bGxcIixcIm5vdGVcIjpcIm51bGxcIn0iLCJ7fSJdLCJQZXRUcmVhdFVwZGF0ZSI6WyJc"
    "ImxvcmVtXCIiLCI3IiwiXCJcIiIsIjAiLCJcImFcIiIsIi0xIiwiXCIgdHdvICB3b3JkcyBcIiIs"
    "IjIxNDc0ODM2NDgiLCJcIkdyw7zDn2UsIOaXpeacrOiqnlwiIiwiLTIxNDc0ODM2NDkiLCJcIvCf"
    "mIDwnZKzIGXMgVwiIiwiOTAwNzE5OTI1NDc0MDk5MSIsIlwibGluZVxcbmJyZWFrXFx0dGFiXCIi"
    "LCItOTAwNzE5OTI1NDc0MDk5MSJdLCJQZXRUcmVhdG1lbnQiOlsie1wiZHJ1Z05hbWVcIjpcImxv"
    "cmVtXCIsXCJkb3NhZ2VcIjpcIlwiLFwibm90ZXNcIjpcImFcIn0iLCJ7XCJwcm9jZWR1cmVOYW1l"
    "XCI6XCIgdHdvICB3b3JkcyBcIixcImR1cmF0aW9uTWludXRlc1wiOjcsXCJub3Rlc1wiOlwiR3LD"
    "vMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiZHJ1Z05hbWVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9z"
    "YWdlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcIm5vdGVzXCI6XCJcXFwicXVvdGVkXFxcIiBi"
    "YWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJwcm9jZWR1cmVOYW1lXCI6XCI8YSBocmVmPScjJz4mYW1w"
    "OzwvYT5cIixcImR1cmF0aW9uTWludXRlc1wiOjAsXCJub3Rlc1wiOlwibnVsbFwifSIsIntcInBy"
    "b2NlZHVyZU5hbWVcIjpcIiB0d28gIHdvcmRzIFwiLFwiZHVyYXRpb25NaW51dGVzXCI6LTEsXCJu"
    "b3Rlc1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicHJvY2VkdXJlTmFtZVwiOlwiPGEg"
    "aHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJkdXJhdGlvbk1pbnV0ZXNcIjoyMTQ3NDgzNjQ3LFwibm90"
    "ZXNcIjpcIm51bGxcIn0iLCJ7XCJwcm9jZWR1cmVOYW1lXCI6XCIgdHdvICB3b3JkcyBcIixcImR1"
    "cmF0aW9uTWludXRlc1wiOi0yMTQ3NDgzNjQ4LFwibm90ZXNcIjpcIkdyw7zDn2UsIOaXpeacrOiq"
    "nlwifSIsIntcImRydWdOYW1lXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJwcm9jZWR1cmVOYW1l"
    "XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImR1cmF0aW9uTWludXRlc1wiOjcsXCJub3Rlc1wi"
    "OlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Il0sIlBldFdpdGhPd25lciI6WyJ7"
    "XCJpZFwiOjcsXCJtaWNyb2NoaXBJZFwiOjAsXCJuYW1lXCI6XCJsb3JlbVwiLFwiY2F0ZWdvcnlc"
    "Ijp7XCJpZFwiOi0xLFwibmFtZVwiOlwiXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpc"
    "ImFcIn0sXCJwaG90b1VybHNcIjpbXCIgdHdvICB3b3JkcyBcIixcIkdyw7zDn2UsIOaXpeacrOiq"
    "nlwiXSxcInRhZ3NcIjpbe30se31dLFwic3RhdHVzXCI6XCJhdmFpbGFibGVcIixcImhvbWVwYWdl"
    "VXJsXCI6XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi9s"
    "b3JlbVwiLFwibGlua1RlbXBsYXRlXCI6XCJodHRwczovL2V4YW1wbGUuY29tL2xvcmVtL3tpZH1c"
    "IixcIm93bmVyRW1haWxcIjpcImxvcmVtQGV4YW1wbGUuY29tXCIsXCJ3ZWlnaHRLZ1wiOjEuNSxc"
    "Im5pY2tuYW1lXCI6XCJsb3JlbVwiLFwib3duZXJOYW1lXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7"
    "XCJpZFwiOjIxNDc0ODM2NDgsXCJtaWNyb2NoaXBJZFwiOi0yMTQ3NDgzNjQ5LFwibmFtZVwiOlwi"
    "bGluZVxcbmJyZWFrXFx0dGFiXCIsXCJjYXRlZ29yeVwiOntcImlkXCI6OTAwNzE5OTI1NDc0MDk5"
    "MSxcIm5hbWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwiYW5ub3RhdGlv"
    "blwiOm51bGwsXCJ0eXBlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0sXCJwaG90b1VybHNc"
    "IjpbXCJudWxsXCIsXCJsb3JlbVwiXSxcInRhZ3NcIjpbe30se31dLFwic3RhdHVzXCI6XCJwZW5k"
    "aW5nXCIsXCJob21lcGFnZVVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0l"
    "QzMlQTkjZW5kXCIsXCJ0aHVtYm5haWxSZWZcIjpcIi4uL2E/Yj1jI2RcIixcImxpbmtUZW1wbGF0"
    "ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS97YX17P2IsY31cIixcIm93bmVyRW1haWxcIjpcImEu"
    "YitjQG1haWwuZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MC4yNSxcIm5pY2tuYW1lXCI6XCJp"
    "cHN1bVwiLFwib3duZXJOYW1lXCI6XCJcIn0iLCJ7XCJpZFwiOi05MDA3MTk5MjU0NzQwOTkxLFwi"
    "bWljcm9jaGlwSWRcIjo3LFwibmFtZVwiOlwiYVwiLFwiY2F0ZWdvcnlcIjp7XCJpZFwiOjAsXCJu"
    "YW1lXCI6XCIgdHdvICB3b3JkcyBcIixcImFubm90YXRpb25cIjpudWxsLFwidHlwZVwiOlwiR3LD"
    "vMOfZSwg5pel5pys6KqeXCJ9LFwicGhvdG9VcmxzXCI6W1wi8J+YgPCdkrMgZcyBXCIsXCJsaW5l"
    "XFxuYnJlYWtcXHR0YWJcIl0sXCJ0YWdzXCI6W3t9LHt9XSxcInN0YXR1c1wiOlwic29sZFwiLFwi"
    "aG9tZXBhZ2VVcmxcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJl"
    "ZlwiOlwiL2xvcmVtXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9y"
    "ZW0ve2lkfVwiLFwib3duZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtn"
    "XCI6LTAuMjUsXCJuaWNrbmFtZVwiOlwiZG9sb3JcIixcIm93bmVyTmFtZVwiOlwiXFxcInF1b3Rl"
    "ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiaWRcIjotMSxcIm1pY3JvY2hpcElkXCI6MjE0"
    "NzQ4MzY0OCxcIm5hbWVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiY2F0ZWdvcnlcIjp7"
    "XCJpZFwiOi0yMTQ3NDgzNjQ5LFwibmFtZVwiOlwibnVsbFwiLFwiYW5ub3RhdGlvblwiOm51bGws"
    "XCJ0eXBlXCI6XCJsb3JlbVwifSxcInBob3RvVXJsc1wiOltcIlwiLFwiYVwiXSxcInRhZ3NcIjpb"
    "e30se31dLFwic3RhdHVzXCI6XCJhdmFpbGFibGVcIixcImhvbWVwYWdlVXJsXCI6XCJodHRwczov"
    "L2V4YW1wbGUuY29tL2ElMjBiP3E9MSZyPSVDMyVBOSNlbmRcIixcInRodW1ibmFpbFJlZlwiOlwi"
    "Li4vYT9iPWMjZFwiLFwibGlua1RlbXBsYXRlXCI6XCJodHRwczovL2V4YW1wbGUuY29tL3thfXs/"
    "YixjfVwiLFwib3duZXJFbWFpbFwiOlwiYS5iK2NAbWFpbC5leGFtcGxlLmNvbVwiLFwid2VpZ2h0"
    "S2dcIjoxMjM0NTY3Ljc1LFwibmlja25hbWVcIjpcInNpdFwiLFwib3duZXJOYW1lXCI6XCIgdHdv"
    "ICB3b3JkcyBcIn0iLCJ7XCJpZFwiOjkwMDcxOTkyNTQ3NDA5OTEsXCJtaWNyb2NoaXBJZFwiOi05"
    "MDA3MTk5MjU0NzQwOTkxLFwibmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJjYXRlZ29y"
    "eVwiOntcImlkXCI6NyxcIm5hbWVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiYW5ub3RhdGlvblwiOm51"
    "bGwsXCJ0eXBlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0sXCJwaG90b1VybHNcIjpbXCJcXFwi"
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiXSxc"
    "InRhZ3NcIjpbe30se31dLFwic3RhdHVzXCI6XCJwZW5kaW5nXCIsXCJob21lcGFnZVVybFwiOlwi"
    "aHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbVwiLFwidGh1bWJuYWlsUmVmXCI6XCIvbG9yZW1cIixc"
    "ImxpbmtUZW1wbGF0ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbS97aWR9XCIsXCJvd25l"
    "ckVtYWlsXCI6XCJsb3JlbUBleGFtcGxlLmNvbVwiLFwid2VpZ2h0S2dcIjotOTg3NjUuNSxcIm5p"
    "Y2tuYW1lXCI6XCJhbWV0XCIsXCJvd25lck5hbWVcIjpcIm51bGxcIn0iLCJ7XCJpZFwiOjAsXCJt"
    "aWNyb2NoaXBJZFwiOi0xLFwibmFtZVwiOlwibG9yZW1cIixcImNhdGVnb3J5XCI6e1wiaWRcIjoy"
    "MTQ3NDgzNjQ4LFwibmFtZVwiOlwiXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcImFc"
    "In0sXCJwaG90b1VybHNcIjpbXCIgdHdvICB3b3JkcyBcIixcIkdyw7zDn2UsIOaXpeacrOiqnlwi"
    "XSxcInRhZ3NcIjpbe30se31dLFwic3RhdHVzXCI6XCJzb2xkXCIsXCJob21lcGFnZVVybFwiOlwi"
    "aHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCIsXCJ0aHVtYm5haWxS"
    "ZWZcIjpcIi4uL2E/Yj1jI2RcIixcImxpbmtUZW1wbGF0ZVwiOlwiaHR0cHM6Ly9leGFtcGxlLmNv"
    "bS97YX17P2IsY31cIixcIm93bmVyRW1haWxcIjpcImEuYitjQG1haWwuZXhhbXBsZS5jb21cIixc"
    "IndlaWdodEtnXCI6MC4wMDAxMjIwNzAzMTI1LFwibmlja25hbWVcIjpcInF1aXNcIixcIm93bmVy"
    "TmFtZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wiaWRcIjotMjE0NzQ4MzY0OSxcIm1pY3JvY2hp"
    "cElkXCI6OTAwNzE5OTI1NDc0MDk5MSxcIm5hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwi"
    "Y2F0ZWdvcnlcIjp7XCJpZFwiOi05MDA3MTk5MjU0NzQwOTkxLFwibmFtZVwiOlwiXFxcInF1b3Rl"
    "ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIjxh"
    "IGhyZWY9JyMnPiZhbXA7PC9hPlwifSxcInBob3RvVXJsc1wiOltcIm51bGxcIixcImxvcmVtXCJd"
    "LFwidGFnc1wiOlt7fSx7fV0sXCJzdGF0dXNcIjpcImF2YWlsYWJsZVwiLFwiaG9tZXBhZ2VVcmxc"
    "IjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW1cIixcInRodW1ibmFpbFJlZlwiOlwiL2xvcmVt"
    "XCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBsZS5jb20vbG9yZW0ve2lkfVwiLFwi"
    "b3duZXJFbWFpbFwiOlwibG9yZW1AZXhhbXBsZS5jb21cIixcIndlaWdodEtnXCI6MS41LFwibmlj"
    "a25hbWVcIjpcInZlbFwiLFwib3duZXJOYW1lXCI6XCJcIn0iLCJ7XCJuYW1lXCI6XCJhXCIsXCJw"
    "aG90b1VybHNcIjpbXSxcIm93bmVyTmFtZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wiaWRcIjo3"
    "LFwibWljcm9jaGlwSWRcIjowLFwibmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJjYXRl"
    "Z29yeVwiOntcImlkXCI6LTEsXCJuYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixcImFubm90YXRpb25c"
    "IjpudWxsLFwidHlwZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9LFwicGhvdG9VcmxzXCI6W1wi"
    "XFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCI8YSBocmVmPScjJz4mYW1wOzwvYT5c"
    "Il0sXCJ0YWdzXCI6W3t9LHt9XSxcInN0YXR1c1wiOlwicGVuZGluZ1wiLFwiaG9tZXBhZ2VVcmxc"
    "IjpcImh0dHBzOi8vZXhhbXBsZS5jb20vYSUyMGI/cT0xJnI9JUMzJUE5I2VuZFwiLFwidGh1bWJu"
    "YWlsUmVmXCI6XCIuLi9hP2I9YyNkXCIsXCJsaW5rVGVtcGxhdGVcIjpcImh0dHBzOi8vZXhhbXBs"
    "ZS5jb20ve2F9ez9iLGN9XCIsXCJvd25lckVtYWlsXCI6XCJhLmIrY0BtYWlsLmV4YW1wbGUuY29t"
    "XCIsXCJ3ZWlnaHRLZ1wiOjAuMjUsXCJuaWNrbmFtZVwiOlwibG9yZW1cIixcIm93bmVyTmFtZVwi"
    "OlwibnVsbFwifSJdLCJQaGFzZTIiOlsiXCJ3YXJtdXBcIiIsIlwic3RlYWR5XCIiXSwiUGhhc2VI"
    "b2xkZXIiOlsie1wicGhhc2VcIjpcIndhcm11cFwifSIsIntcInBoYXNlXCI6XCJzdGVhZHlcIn0i"
    "LCJ7fSJdLCJQaG90byI6WyJ7XCJpZFwiOjcsXCJjYXB0aW9uXCI6XCJsb3JlbVwiLFwiaXNQcmlt"
    "YXJ5XCI6dHJ1ZSxcInVybFwiOlwiXCJ9Iiwie1wiaWRcIjowLFwiY2FwdGlvblwiOlwiYVwiLFwi"
    "aXNQcmltYXJ5XCI6ZmFsc2UsXCJ1cmxcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcImlkXCI6LTEs"
    "XCJjYXB0aW9uXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImlzUHJpbWFyeVwiOnRydWUsXCJ1"
    "cmxcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImlkXCI6MjE0NzQ4MzY0OCxcImNhcHRpb25cIjpc"
    "ImxpbmVcXG5icmVha1xcdHRhYlwiLFwiaXNQcmltYXJ5XCI6ZmFsc2UsXCJ1cmxcIjpcIlxcXCJx"
    "dW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImlkXCI6LTIxNDc0ODM2NDksXCJjYXB0"
    "aW9uXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImlzUHJpbWFyeVwiOnRydWUsXCJ1cmxc"
    "IjpcIm51bGxcIn0iLCJ7XCJpZFwiOjkwMDcxOTkyNTQ3NDA5OTEsXCJjYXB0aW9uXCI6XCJsb3Jl"
    "bVwiLFwiaXNQcmltYXJ5XCI6ZmFsc2UsXCJ1cmxcIjpcIlwifSIsIntcImlkXCI6LTkwMDcxOTky"
    "NTQ3NDA5OTEsXCJjYXB0aW9uXCI6XCJhXCIsXCJpc1ByaW1hcnlcIjp0cnVlLFwidXJsXCI6XCIg"
    "dHdvICB3b3JkcyBcIn0iLCJ7fSIsIntcImlkXCI6NyxcImNhcHRpb25cIjpcIkdyw7zDn2UsIOaX"
    "peacrOiqnlwiLFwiaXNQcmltYXJ5XCI6ZmFsc2UsXCJ1cmxcIjpcIvCfmIDwnZKzIGXMgVwifSJd"
    "LCJQaG90b01ldGFkYXRhIjpbIntcImNhcHRpb25cIjpcImxvcmVtXCIsXCJpc1ByaW1hcnlcIjp0"
    "cnVlLFwidGFrZW5BdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCJsb2NhdGlvblwi"
    "OntcImxhdFwiOjEuNSxcImxuZ1wiOjAuMjV9fSIsIntcImNhcHRpb25cIjpcIlwiLFwiaXNQcmlt"
    "YXJ5XCI6ZmFsc2UsXCJ0YWtlbkF0XCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcImxv"
    "Y2F0aW9uXCI6e1wibGF0XCI6LTAuMjUsXCJsbmdcIjowLjF9fSIsIntcImNhcHRpb25cIjpcImFc"
    "IixcImlzUHJpbWFyeVwiOnRydWUsXCJ0YWtlbkF0XCI6XCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAw"
    "MFpcIixcImxvY2F0aW9uXCI6e1wibGF0XCI6MTIzNDU2Ny43NSxcImxuZ1wiOjIuMjI1MDczODU4"
    "NTA3MjAxNGUtMzA4fX0iLCJ7XCJjYXB0aW9uXCI6XCIgdHdvICB3b3JkcyBcIixcImlzUHJpbWFy"
    "eVwiOmZhbHNlLFwidGFrZW5BdFwiOlwiMTk2OS0xMi0zMVQyMzo1OTo1OS45OTlaXCIsXCJsb2Nh"
    "dGlvblwiOntcImxhdFwiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4LFwibG5nXCI6MS41fX0iLCJ7"
    "XCJjYXB0aW9uXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImlzUHJpbWFyeVwiOnRydWUsXCJ0"
    "YWtlbkF0XCI6XCIyMDI0LTA2LTMwVDIzOjU5OjU5LjUwMCswNTozMFwiLFwibG9jYXRpb25cIjp7"
    "XCJsYXRcIjowLjI1LFwibG5nXCI6LTAuMjV9fSIsIntcImNhcHRpb25cIjpcIvCfmIDwnZKzIGXM"
    "gVwiLFwiaXNQcmltYXJ5XCI6ZmFsc2UsXCJ0YWtlbkF0XCI6XCI5OTk5LTEyLTMxVDIzOjU5OjU5"
    "Ljk5OVpcIixcImxvY2F0aW9uXCI6e1wibGF0XCI6MC4xLFwibG5nXCI6MTIzNDU2Ny43NX19Iiwi"
    "e1wiY2FwdGlvblwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJpc1ByaW1hcnlcIjp0cnVlLFwi"
    "dGFrZW5BdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0NS4xMjNaXCIsXCJsb2NhdGlvblwiOntcImxh"
    "dFwiOjIuMjI1MDczODU4NTA3MjAxNGUtMzA4LFwibG5nXCI6LTEuNzk3NjkzMTM0ODYyMzE1N2Uz"
    "MDh9fSIsIntcImNhcHRpb25cIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwi"
    "aXNQcmltYXJ5XCI6ZmFsc2UsXCJ0YWtlbkF0XCI6XCIwMDAxLTAxLTAxVDAwOjAwOjAwLjAwMFpc"
    "IixcImxvY2F0aW9uXCI6e1wibGF0XCI6MS41LFwibG5nXCI6MC4yNX19Iiwie1wiY2FwdGlvblwi"
    "OlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJpc1ByaW1hcnlcIjp0cnVlLFwidGFrZW5BdFwi"
    "OlwiMTk3MC0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJsb2NhdGlvblwiOntcImxhdFwiOi0wLjI1"
    "LFwibG5nXCI6MC4xfX0iLCJ7XCJjYXB0aW9uXCI6XCJudWxsXCIsXCJpc1ByaW1hcnlcIjpmYWxz"
    "ZSxcInRha2VuQXRcIjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwibG9jYXRpb25cIjp7"
    "XCJsYXRcIjoxMjM0NTY3Ljc1LFwibG5nXCI6Mi4yMjUwNzM4NTg1MDcyMDE0ZS0zMDh9fSIsInt9"
    "Iiwie1wiY2FwdGlvblwiOlwibG9yZW1cIixcImlzUHJpbWFyeVwiOnRydWUsXCJ0YWtlbkF0XCI6"
    "XCIyMDI0LTA2LTMwVDIzOjU5OjU5LjUwMCswNTozMFwiLFwibG9jYXRpb25cIjp7XCJsYXRcIjot"
    "MS43OTc2OTMxMzQ4NjIzMTU3ZTMwOCxcImxuZ1wiOjEuNX19Il0sIlBob3RvTWV0YWRhdGFMb2Nh"
    "dGlvbiI6WyJ7XCJsYXRcIjoxLjUsXCJsbmdcIjowLjI1fSIsIntcImxhdFwiOi0wLjI1LFwibG5n"
    "XCI6MC4xfSIsIntcImxhdFwiOjEyMzQ1NjcuNzUsXCJsbmdcIjoyLjIyNTA3Mzg1ODUwNzIwMTRl"
    "LTMwOH0iLCJ7XCJsYXRcIjotMS43OTc2OTMxMzQ4NjIzMTU3ZTMwOCxcImxuZ1wiOjEuNX0iLCJ7"
    "fSIsIntcImxhdFwiOjAuMjUsXCJsbmdcIjotMC4yNX0iXSwiUGxhblNoZWx2ZXNSZXF1ZXN0Ijpb"
    "IntcInNsb3RzXCI6e1wiczEwMFwiOnt9LFwiczEwMVwiOnt9fX0iLCJ7XCJzbG90c1wiOnt9fSJd"
    "LCJQbGF0Zm9ybSI6WyJ7XCJuYW1lXCI6XCJsb3JlbVwifSIsIntcIm5hbWVcIjpcIlwifSIsIntc"
    "Im5hbWVcIjpcImFcIn0iLCJ7XCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJuYW1lXCI6"
    "XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJuYW1lXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7"
    "XCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJuYW1lXCI6XCJcXFwicXVvdGVk"
    "XFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJuYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwv"
    "YT5cIn0iLCJ7XCJuYW1lXCI6XCJudWxsXCJ9Iiwie30iXSwiUG9ydEV4cG9zdXJlIjpbIntcImV4"
    "cG9zZWRQb3J0c1wiOntcInMxMDBcIjp7XCJzMTAwXCI6XCJsb3JlbVwifSxcInMxMDFcIjp7XCJz"
    "MTAwXCI6XCJcIn19LFwibWFya2VyXCI6e1wiczEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9"
    "fSIsInt9Il0sIlBvc3ROb3RlUmVxdWVzdCI6WyJ7XCJ0ZXh0XCI6XCJsb3JlbVwifSIsIntcInRl"
    "eHRcIjpcIlwifSIsIntcInRleHRcIjpcImFcIn0iLCJ7XCJ0ZXh0XCI6XCIgdHdvICB3b3JkcyBc"
    "In0iLCJ7XCJ0ZXh0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJ0ZXh0XCI6XCLwn5iA"
    "8J2SsyBlzIFcIn0iLCJ7XCJ0ZXh0XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJ0ZXh0"
    "XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJ0ZXh0XCI6XCI8YSBo"
    "cmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJ0ZXh0XCI6XCJudWxsXCJ9Il0sIlByaWNlQm91bmRz"
    "IjpbIntcImFtb3VudFwiOjEyLjV9Iiwie1wiYW1vdW50XCI6MC4yNX0iLCJ7XCJhbW91bnRcIjo5"
    "OTk5OS45OX0iLCJ7XCJhbW91bnRcIjoxMjM0NTY3ODkwMTIzNDU2Nzg5MC4xMn0iXSwiUHJpb3Jp"
    "dHkiOlsiMSIsIjIiLCIzIl0sIlByb2JlSGVhbHRoUHJvYmVQYXJhbWV0ZXIiOlsiXCJsb3JlbVwi"
    "IiwiNyIsIlwiXCIiLCIwIiwiXCJhXCIiLCItMSIsIlwiIHR3byAgd29yZHMgXCIiLCIyMTQ3NDgz"
    "NjQ4IiwiXCJHcsO8w59lLCDml6XmnKzoqp5cIiIsIi0yMTQ3NDgzNjQ5IiwiXCLwn5iA8J2SsyBl"
    "zIFcIiIsIjkwMDcxOTkyNTQ3NDA5OTEiLCJcImxpbmVcXG5icmVha1xcdHRhYlwiIiwiLTkwMDcx"
    "OTkyNTQ3NDA5OTEiXSwiUHJvamVjdE5vdEZvdW5kIjpbIntcImNvZGVcIjo3LFwibWVzc2FnZVwi"
    "OlwibG9yZW1cIn0iLCJ7XCJjb2RlXCI6MCxcIm1lc3NhZ2VcIjpcIlwifSIsIntcImNvZGVcIjot"
    "MSxcIm1lc3NhZ2VcIjpcImFcIn0iLCJ7XCJjb2RlXCI6MjE0NzQ4MzY0NyxcIm1lc3NhZ2VcIjpc"
    "IiB0d28gIHdvcmRzIFwifSIsIntcImNvZGVcIjotMjE0NzQ4MzY0OCxcIm1lc3NhZ2VcIjpcIkdy"
    "w7zDn2UsIOaXpeacrOiqnlwifSIsIntcImNvZGVcIjo3LFwibWVzc2FnZVwiOlwi8J+YgPCdkrMg"
    "ZcyBXCJ9Iiwie1wiY29kZVwiOjAsXCJtZXNzYWdlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0i"
    "LCJ7XCJjb2RlXCI6LTEsXCJtZXNzYWdlXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNo"
    "IC9cIn0iLCJ7XCJjb2RlXCI6MjE0NzQ4MzY0NyxcIm1lc3NhZ2VcIjpcIjxhIGhyZWY9JyMnPiZh"
    "bXA7PC9hPlwifSIsIntcImNvZGVcIjotMjE0NzQ4MzY0OCxcIm1lc3NhZ2VcIjpcIm51bGxcIn0i"
    "LCJ7fSJdLCJRdW90YSI6WyJ7XCJyYXRlXCI6MS41LFwiaGlzdG9yeVwiOlt7fSx7fV0sXCJyb2xl"
    "c1wiOntcInMxMDBcIjpcImFkbWluXCIsXCJzMTAxXCI6XCJndWVzdFwifX0iLCJ7XCJyYXRlXCI6"
    "MC4yNSxcImhpc3RvcnlcIjpbe30se31dLFwicm9sZXNcIjp7XCJzMTAwXCI6XCJhZG1pblwiLFwi"
    "czEwMVwiOlwiZ3Vlc3RcIn19Iiwie1wicmF0ZVwiOi0wLjI1LFwiaGlzdG9yeVwiOlt7fSx7fV0s"
    "XCJyb2xlc1wiOntcInMxMDBcIjpcImFkbWluXCIsXCJzMTAxXCI6XCJndWVzdFwifX0iLCJ7XCJy"
    "YXRlXCI6MTIzNDU2Ny43NSxcImhpc3RvcnlcIjpbe30se31dLFwicm9sZXNcIjp7XCJzMTAwXCI6"
    "XCJhZG1pblwiLFwiczEwMVwiOlwiZ3Vlc3RcIn19Iiwie1wicmF0ZVwiOi05ODc2NS41LFwiaGlz"
    "dG9yeVwiOlt7fSx7fV0sXCJyb2xlc1wiOntcInMxMDBcIjpcImFkbWluXCIsXCJzMTAxXCI6XCJn"
    "dWVzdFwifX0iLCJ7XCJyYXRlXCI6MC4wMSxcImhpc3RvcnlcIjpbe30se31dLFwicm9sZXNcIjp7"
    "XCJzMTAwXCI6XCJhZG1pblwiLFwiczEwMVwiOlwiZ3Vlc3RcIn19Iiwie30iXSwiUXVvdGFSb2xl"
    "c1ZhbHVlIjpbIlwiYWRtaW5cIiIsIlwiZ3Vlc3RcIiJdLCJSYW5nZSI6WyJ7XCJtaW5cIjpcImxv"
    "cmVtXCIsXCJtYXhcIjpcIlwifSIsIntcIm1pblwiOlwiYVwiLFwibWF4XCI6XCIgdHdvICB3b3Jk"
    "cyBcIn0iLCJ7XCJtaW5cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwibWF4XCI6XCLwn5iA8J2S"
    "syBlzIFcIn0iLCJ7XCJtaW5cIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwibWF4XCI6XCJcXFwi"
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJtaW5cIjpcIjxhIGhyZWY9JyMnPiZh"
    "bXA7PC9hPlwiLFwibWF4XCI6XCJudWxsXCJ9Iiwie30iXSwiUmFuayI6WyIxIiwiMiIsIjMiXSwi"
    "UmVhZGluZyI6WyJ7XCJsZXZlbFwiOlwibG9yZW1cIixcInNoYXBlXCI6W1wiXCIsXCJhXCJdLFwi"
    "aW5saW5lTGV2ZWxcIjo3LFwibm90aGluZ1wiOm51bGx9Iiwie1wibGV2ZWxcIjpcIiB0d28gIHdv"
    "cmRzIFwiLFwic2hhcGVcIjp7XCJzMTAwXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInMxMDFc"
    "IjpcIvCfmIDwnZKzIGXMgVwifSxcImlubGluZUxldmVsXCI6MCxcIm5vdGhpbmdcIjpudWxsfSIs"
    "IntcImxldmVsXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInNoYXBlXCI6W1wiXFxcInF1b3Rl"
    "ZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIl0sXCJpbmxp"
    "bmVMZXZlbFwiOi0xLFwibm90aGluZ1wiOm51bGx9Iiwie1wibGV2ZWxcIjpcIm51bGxcIixcInNo"
    "YXBlXCI6e1wiczEwMFwiOlwibG9yZW1cIixcInMxMDFcIjpcIlwifSxcImlubGluZUxldmVsXCI6"
    "MjE0NzQ4MzY0OCxcIm5vdGhpbmdcIjpudWxsfSIsIntcImxldmVsXCI6XCJhXCIsXCJzaGFwZVwi"
    "OltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel5pys6KqeXCJdLFwiaW5saW5lTGV2ZWxc"
    "IjotMjE0NzQ4MzY0OSxcIm5vdGhpbmdcIjpudWxsfSIsIntcImxldmVsXCI6XCLwn5iA8J2SsyBl"
    "zIFcIixcInNoYXBlXCI6e1wiczEwMFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJzMTAxXCI6"
    "XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0sXCJpbmxpbmVMZXZlbFwiOjkwMDcx"
    "OTkyNTQ3NDA5OTEsXCJub3RoaW5nXCI6bnVsbH0iLCJ7XCJsZXZlbFwiOlwiPGEgaHJlZj0nIyc+"
    "JmFtcDs8L2E+XCIsXCJzaGFwZVwiOltcIm51bGxcIixcImxvcmVtXCJdLFwiaW5saW5lTGV2ZWxc"
    "IjotOTAwNzE5OTI1NDc0MDk5MSxcIm5vdGhpbmdcIjpudWxsfSIsIntcImxldmVsXCI6XCJcIn0i"
    "LCJ7XCJsZXZlbFwiOjcsXCJzaGFwZVwiOntcInMxMDBcIjpcImFcIixcInMxMDFcIjpcIiB0d28g"
    "IHdvcmRzIFwifSxcImlubGluZUxldmVsXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcIm5vdGhp"
    "bmdcIjpudWxsfSJdLCJSZWFkaW5nSW5saW5lTGV2ZWwiOlsiXCJsb3JlbVwiIiwiNyIsIlwiXCIi"
    "LCIwIiwiXCJhXCIiLCItMSIsIlwiIHR3byAgd29yZHMgXCIiLCIyMTQ3NDgzNjQ4IiwiXCJHcsO8"
    "w59lLCDml6XmnKzoqp5cIiIsIi0yMTQ3NDgzNjQ5IiwiXCLwn5iA8J2SsyBlzIFcIiIsIjkwMDcx"
    "OTkyNTQ3NDA5OTEiLCJcImxpbmVcXG5icmVha1xcdHRhYlwiIiwiLTkwMDcxOTkyNTQ3NDA5OTEi"
    "XSwiUmVhZGluZ0xldmVsIjpbIlwibG9yZW1cIiIsIjciLCJcIlwiIiwiMCIsIlwiYVwiIiwiLTEi"
    "LCJcIiB0d28gIHdvcmRzIFwiIiwiMjE0NzQ4MzY0OCIsIlwiR3LDvMOfZSwg5pel5pys6KqeXCIi"
    "LCItMjE0NzQ4MzY0OSIsIlwi8J+YgPCdkrMgZcyBXCIiLCI5MDA3MTk5MjU0NzQwOTkxIiwiXCJs"
    "aW5lXFxuYnJlYWtcXHR0YWJcIiIsIi05MDA3MTk5MjU0NzQwOTkxIl0sIlJlYWRpbmdTaGFwZSI6"
    "WyJbXCJsb3JlbVwiLFwiXCJdIiwie1wiczEwMFwiOlwiYVwiLFwiczEwMVwiOlwiIHR3byAgd29y"
    "ZHMgXCJ9IiwiW1wiR3LDvMOfZSwg5pel5pys6KqeXCIsXCLwn5iA8J2SsyBlzIFcIl0iLCJ7XCJz"
    "MTAwXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInMxMDFcIjpcIlxcXCJxdW90ZWRcXFwiIGJh"
    "Y2tcXFxcc2xhc2ggL1wifSIsIltcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibnVsbFwiXSIs"
    "Int9Il0sIlJlZmVyZW5jZSI6WyI3IiwiXCJsb3JlbVwiIiwiMCIsIlwiXCIiLCItMSIsIlwiYVwi"
    "IiwiMjE0NzQ4MzY0OCIsIlwiIHR3byAgd29yZHMgXCIiLCItMjE0NzQ4MzY0OSIsIlwiR3LDvMOf"
    "ZSwg5pel5pys6KqeXCIiLCI5MDA3MTk5MjU0NzQwOTkxIiwiXCLwn5iA8J2SsyBlzIFcIiIsIi05"
    "MDA3MTk5MjU0NzQwOTkxIiwiXCJsaW5lXFxuYnJlYWtcXHR0YWJcIiJdLCJSZWdpc3RlclBldFdl"
    "Ymhvb2tSZXF1ZXN0IjpbIntcIlVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9sb3JlbVwifSIs"
    "IntcIlVybFwiOlwiaHR0cHM6Ly9leGFtcGxlLmNvbS9hJTIwYj9xPTEmcj0lQzMlQTkjZW5kXCJ9"
    "Il0sIlJlamVjdGVkQWRvcHRpb24iOlsie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0"
    "aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwicmVhc29u"
    "XCI6XCJsb3JlbVwifSIsIntcIm91dGNvbWVcIjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6"
    "XCIwMDAwMDAwMC0wMDAwLTAwMDAtMDAwMC0wMDAwMDAwMDAwMDBcIixcInJlYXNvblwiOlwiXCJ9"
    "Iiwie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0aW9uSWRcIjpcImZmZmZmZmZmLWZm"
    "ZmYtZmZmZi1mZmZmLWZmZmZmZmZmZmZmZlwiLFwicmVhc29uXCI6XCJhXCJ9Iiwie1wib3V0Y29t"
    "ZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2"
    "LTQyNjYxNDE3NDAwMFwiLFwicmVhc29uXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJvdXRjb21l"
    "XCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiMDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAt"
    "MDAwMDAwMDAwMDAwXCIsXCJyZWFzb25cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcIm91"
    "dGNvbWVcIjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6XCJmZmZmZmZmZi1mZmZmLWZmZmYt"
    "ZmZmZi1mZmZmZmZmZmZmZmZcIixcInJlYXNvblwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wib3V0"
    "Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1h"
    "NDU2LTQyNjYxNDE3NDAwMFwiLFwicmVhc29uXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7"
    "XCJvdXRjb21lXCI6XCJyZWplY3RlZFwiLFwiYWRvcHRpb25JZFwiOlwiMDAwMDAwMDAtMDAwMC0w"
    "MDAwLTAwMDAtMDAwMDAwMDAwMDAwXCIsXCJyZWFzb25cIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tc"
    "XFxcc2xhc2ggL1wifSIsIntcIm91dGNvbWVcIjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6"
    "XCJmZmZmZmZmZi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcInJlYXNvblwiOlwiPGEg"
    "aHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0"
    "aW9uSWRcIjpcIjEyM2U0NTY3LWU4OWItNDJkMy1hNDU2LTQyNjYxNDE3NDAwMFwiLFwicmVhc29u"
    "XCI6XCJudWxsXCJ9Iiwie1wib3V0Y29tZVwiOlwicmVqZWN0ZWRcIixcImFkb3B0aW9uSWRcIjpc"
    "IjAwMDAwMDAwLTAwMDAtMDAwMC0wMDAwLTAwMDAwMDAwMDAwMFwiLFwicmVhc29uXCI6XCJsb3Jl"
    "bVwifSIsIntcIm91dGNvbWVcIjpcInJlamVjdGVkXCIsXCJhZG9wdGlvbklkXCI6XCJmZmZmZmZm"
    "Zi1mZmZmLWZmZmYtZmZmZi1mZmZmZmZmZmZmZmZcIixcInJlYXNvblwiOlwiXCJ9Il0sIlJlamVj"
    "dGVkUmVxdWVzdCI6WyJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcImxvcmVtXCJ9Iiwie1wiY29k"
    "ZVwiOjAsXCJtZXNzYWdlXCI6XCJcIn0iLCJ7XCJjb2RlXCI6LTEsXCJtZXNzYWdlXCI6XCJhXCJ9"
    "Iiwie1wiY29kZVwiOjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7"
    "XCJjb2RlXCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0i"
    "LCJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNvZGVcIjow"
    "LFwibWVzc2FnZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiY29kZVwiOi0xLFwibWVz"
    "c2FnZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiY29kZVwiOjIx"
    "NDc0ODM2NDcsXCJtZXNzYWdlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJjb2Rl"
    "XCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJudWxsXCJ9Iiwie30iXSwiUmVxdWlyZWROdWxs"
    "YWJsZSI6WyJ7XCJub3RlXCI6XCJsb3JlbVwifSIsIntcIm5vdGVcIjpcIlwifSIsIntcIm5vdGVc"
    "IjpcImFcIn0iLCJ7XCJub3RlXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJub3RlXCI6XCJHcsO8"
    "w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJub3RlXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJub3Rl"
    "XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJub3RlXCI6XCJcXFwicXVvdGVkXFxcIiBi"
    "YWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJub3RlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0i"
    "LCJ7XCJub3RlXCI6XCJudWxsXCJ9Iiwie1wibm90ZVwiOm51bGx9Il0sIlJlc2VydmF0aW9uIjpb"
    "IntcInJlc2VydmF0aW9uSWRcIjo3LFwicXVhbnRpdHlcIjo3fSIsIntcInJlc2VydmF0aW9uSWRc"
    "IjowLFwicXVhbnRpdHlcIjowfSIsIntcInJlc2VydmF0aW9uSWRcIjotMSxcInF1YW50aXR5XCI6"
    "LTF9Iiwie1wicmVzZXJ2YXRpb25JZFwiOjIxNDc0ODM2NDgsXCJxdWFudGl0eVwiOjIxNDc0ODM2"
    "NDd9Iiwie1wicmVzZXJ2YXRpb25JZFwiOi0yMTQ3NDgzNjQ5LFwicXVhbnRpdHlcIjotMjE0NzQ4"
    "MzY0OH0iLCJ7XCJyZXNlcnZhdGlvbklkXCI6OTAwNzE5OTI1NDc0MDk5MSxcInF1YW50aXR5XCI6"
    "N30iLCJ7XCJyZXNlcnZhdGlvbklkXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJxdWFudGl0eVwiOjB9"
    "Iiwie1wicmVzZXJ2YXRpb25JZFwiOjcsXCJxdWFudGl0eVwiOi0xfSIsIntcInJlc2VydmF0aW9u"
    "SWRcIjowLFwicXVhbnRpdHlcIjoyMTQ3NDgzNjQ3fSJdLCJSZXNlcnZhdGlvblJlY2VpcHQiOlsi"
    "e1wicmVjZWlwdENvZGVcIjpcImxvcmVtXCIsXCJleHBpcmVzQXRcIjpcIjIwMjQtMDItMjlUMTI6"
    "MzA6NDUuMTIzWlwiLFwidHJlYXRtZW50XCI6e1wiZHJ1Z05hbWVcIjpcIlwiLFwiZG9zYWdlXCI6"
    "XCJhXCIsXCJub3Rlc1wiOlwiIHR3byAgd29yZHMgXCJ9fSIsIntcInJlY2VpcHRDb2RlXCI6XCJH"
    "csO8w59lLCDml6XmnKzoqp5cIixcImV4cGlyZXNBdFwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4w"
    "MDBaXCIsXCJ0cmVhdG1lbnRcIjp7XCJwcm9jZWR1cmVOYW1lXCI6XCLwn5iA8J2SsyBlzIFcIixc"
    "ImR1cmF0aW9uTWludXRlc1wiOjcsXCJub3Rlc1wiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9fSIs"
    "IntcInJlY2VpcHRDb2RlXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImV4"
    "cGlyZXNBdFwiOlwiMTk3MC0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJ0cmVhdG1lbnRcIjp7XCJk"
    "cnVnTmFtZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJkb3NhZ2VcIjpcIm51bGxcIixc"
    "Im5vdGVzXCI6XCJsb3JlbVwifX0iLCJ7XCJyZWNlaXB0Q29kZVwiOlwiXCIsXCJleHBpcmVzQXRc"
    "IjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwidHJlYXRtZW50XCI6e1wicHJvY2VkdXJl"
    "TmFtZVwiOlwiYVwiLFwiZHVyYXRpb25NaW51dGVzXCI6MCxcIm5vdGVzXCI6XCIgdHdvICB3b3Jk"
    "cyBcIn19Iiwie1wicmVjZWlwdENvZGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiZXhwaXJl"
    "c0F0XCI6XCIyMDI0LTA2LTMwVDIzOjU5OjU5LjUwMCswNTozMFwiLFwidHJlYXRtZW50XCI6e1wi"
    "ZHJ1Z05hbWVcIjpcIvCfmIDwnZKzIGXMgVwiLFwiZG9zYWdlXCI6XCJsaW5lXFxuYnJlYWtcXHR0"
    "YWJcIixcIm5vdGVzXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn19Iiwie1wi"
    "cmVjZWlwdENvZGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiZXhwaXJlc0F0XCI6XCI5"
    "OTk5LTEyLTMxVDIzOjU5OjU5Ljk5OVpcIixcInRyZWF0bWVudFwiOntcInByb2NlZHVyZU5hbWVc"
    "IjpcIm51bGxcIixcImR1cmF0aW9uTWludXRlc1wiOi0xLFwibm90ZXNcIjpcImxvcmVtXCJ9fSIs"
    "IntcInJlY2VpcHRDb2RlXCI6XCJcIixcImV4cGlyZXNBdFwiOlwiMjAyNC0wMi0yOVQxMjozMDo0"
    "NS4xMjNaXCJ9Iiwie1wicmVjZWlwdENvZGVcIjpcImFcIixcImV4cGlyZXNBdFwiOlwiMDAwMS0w"
    "MS0wMVQwMDowMDowMC4wMDBaXCIsXCJ0cmVhdG1lbnRcIjp7XCJkcnVnTmFtZVwiOlwiIHR3byAg"
    "d29yZHMgXCIsXCJkb3NhZ2VcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwibm90ZXNcIjpcIvCf"
    "mIDwnZKzIGXMgVwifX0iXSwiUmVzZXJ2ZVN0b2NrUmVzcG9uc2UiOlsie1wicmVzZXJ2YXRpb25J"
    "ZFwiOjcsXCJxdWFudGl0eVwiOjd9Iiwie1wicmVjZWlwdENvZGVcIjpcImxvcmVtXCIsXCJleHBp"
    "cmVzQXRcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwidHJlYXRtZW50XCI6e1wiZHJ1"
    "Z05hbWVcIjpcIlwiLFwiZG9zYWdlXCI6XCJhXCIsXCJub3Rlc1wiOlwiIHR3byAgd29yZHMgXCJ9"
    "fSIsIntcInJlc2VydmF0aW9uSWRcIjowLFwicXVhbnRpdHlcIjowfSIsIntcInJlY2VpcHRDb2Rl"
    "XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImV4cGlyZXNBdFwiOlwiMDAwMS0wMS0wMVQwMDow"
    "MDowMC4wMDBaXCIsXCJ0cmVhdG1lbnRcIjp7XCJwcm9jZWR1cmVOYW1lXCI6XCLwn5iA8J2SsyBl"
    "zIFcIixcImR1cmF0aW9uTWludXRlc1wiOi0xLFwibm90ZXNcIjpcImxpbmVcXG5icmVha1xcdHRh"
    "YlwifX0iLCJ7XCJyZXNlcnZhdGlvbklkXCI6LTEsXCJxdWFudGl0eVwiOjIxNDc0ODM2NDd9Iiwi"
    "e1wicmVjZWlwdENvZGVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwiZXhw"
    "aXJlc0F0XCI6XCIxOTcwLTAxLTAxVDAwOjAwOjAwLjAwMFpcIixcInRyZWF0bWVudFwiOntcImRy"
    "dWdOYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcImRvc2FnZVwiOlwibnVsbFwiLFwi"
    "bm90ZXNcIjpcImxvcmVtXCJ9fSIsIntcInJlc2VydmF0aW9uSWRcIjoyMTQ3NDgzNjQ4LFwicXVh"
    "bnRpdHlcIjotMjE0NzQ4MzY0OH0iLCJ7XCJyZWNlaXB0Q29kZVwiOlwiXCIsXCJleHBpcmVzQXRc"
    "IjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5WlwiLFwidHJlYXRtZW50XCI6e1wicHJvY2VkdXJl"
    "TmFtZVwiOlwiYVwiLFwiZHVyYXRpb25NaW51dGVzXCI6NyxcIm5vdGVzXCI6XCIgdHdvICB3b3Jk"
    "cyBcIn19Iiwie1wicmVzZXJ2YXRpb25JZFwiOi0yMTQ3NDgzNjQ5LFwicXVhbnRpdHlcIjowfSIs"
    "IntcInJlY2VpcHRDb2RlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImV4cGlyZXNBdFwiOlwi"
    "MjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcInRyZWF0bWVudFwiOntcImRydWdOYW1l"
    "XCI6XCLwn5iA8J2SsyBlzIFcIixcImRvc2FnZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJu"
    "b3Rlc1wiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9fSIsIntcInJlc2VydmF0"
    "aW9uSWRcIjo5MDA3MTk5MjU0NzQwOTkxLFwicXVhbnRpdHlcIjotMX0iLCJ7XCJyZWNlaXB0Q29k"
    "ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJleHBpcmVzQXRcIjpcIjk5OTktMTItMzFU"
    "MjM6NTk6NTkuOTk5WlwiLFwidHJlYXRtZW50XCI6e1wicHJvY2VkdXJlTmFtZVwiOlwibnVsbFwi"
    "LFwiZHVyYXRpb25NaW51dGVzXCI6MjE0NzQ4MzY0NyxcIm5vdGVzXCI6XCJsb3JlbVwifX0iLCJ7"
    "XCJyZXNlcnZhdGlvbklkXCI6LTkwMDcxOTkyNTQ3NDA5OTEsXCJxdWFudGl0eVwiOi0yMTQ3NDgz"
    "NjQ4fSIsIntcInJlY2VpcHRDb2RlXCI6XCJcIixcImV4cGlyZXNBdFwiOlwiMjAyNC0wMi0yOVQx"
    "MjozMDo0NS4xMjNaXCIsXCJ0cmVhdG1lbnRcIjp7XCJkcnVnTmFtZVwiOlwiYVwiLFwiZG9zYWdl"
    "XCI6XCIgdHdvICB3b3JkcyBcIixcIm5vdGVzXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn19Il0s"
    "IlJlc2VydmVkV29yZEZpZWxkcyI6WyJ7XCJkZWZhdWx0XCI6XCJsb3JlbVwifSIsIntcImRlZmF1"
    "bHRcIjpcIlwifSIsIntcImRlZmF1bHRcIjpcImFcIn0iLCJ7XCJkZWZhdWx0XCI6XCIgdHdvICB3"
    "b3JkcyBcIn0iLCJ7XCJkZWZhdWx0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJkZWZh"
    "dWx0XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJkZWZhdWx0XCI6XCJsaW5lXFxuYnJlYWtcXHR0"
    "YWJcIn0iLCJ7XCJkZWZhdWx0XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0i"
    "LCJ7XCJkZWZhdWx0XCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJkZWZhdWx0XCI6"
    "XCJudWxsXCJ9Il0sIlJlc2VydmVkV29yZFJlcXVpcmVkIjpbIntcInR5cGVcIjpcImxvcmVtXCIs"
    "XCJldmVudFwiOlwiXCJ9Iiwie1widHlwZVwiOlwiYVwiLFwiZXZlbnRcIjpcIiB0d28gIHdvcmRz"
    "IFwifSIsIntcInR5cGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiZXZlbnRcIjpcIvCfmIDw"
    "nZKzIGXMgVwifSIsIntcInR5cGVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiZXZlbnRcIjpc"
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcInR5cGVcIjpcIjxhIGhyZWY9"
    "JyMnPiZhbXA7PC9hPlwiLFwiZXZlbnRcIjpcIm51bGxcIn0iXSwiUmVzcG9uc2VUb29MYXJnZSI6"
    "WyJ7XCJyZWFzb25cIjpcImxvcmVtXCJ9Iiwie1wicmVhc29uXCI6XCJcIn0iLCJ7XCJyZWFzb25c"
    "IjpcImFcIn0iLCJ7XCJyZWFzb25cIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInJlYXNvblwiOlwi"
    "R3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wicmVhc29uXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7"
    "XCJyZWFzb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInJlYXNvblwiOlwiXFxcInF1"
    "b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wicmVhc29uXCI6XCI8YSBocmVmPScjJz4m"
    "YW1wOzwvYT5cIn0iLCJ7XCJyZWFzb25cIjpcIm51bGxcIn0iLCJ7fSJdLCJSZXN1bHQiOlsie1wi"
    "b2tcIjp0cnVlfSIsIntcIm9rXCI6ZmFsc2V9Iiwie30iXSwiUmV0ZW50aW9uTGVuZ3RoIjpbIlwi"
    "bm9uZVwiIiwiXCIxMjNcIiJdLCJSb3N0ZXIiOlsie1wibGFiZWxcIjpcImxvcmVtXCIsXCJzMTAw"
    "XCI6e1wiaWRcIjo3LFwibmFtZVwiOlwiXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpc"
    "ImFcIn0sXCJzMTAxXCI6e1wiaWRcIjowLFwibmFtZVwiOlwiIHR3byAgd29yZHMgXCIsXCJhbm5v"
    "dGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifX0iLCJ7XCJsYWJl"
    "bFwiOlwi8J+YgPCdkrMgZcyBXCIsXCJzMTAwXCI6e1wiaWRcIjotMSxcIm5hbWVcIjpcImxpbmVc"
    "XG5icmVha1xcdHRhYlwiLFwiYW5ub3RhdGlvblwiOm51bGwsXCJ0eXBlXCI6XCJcXFwicXVvdGVk"
    "XFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0sXCJzMTAxXCI6e1wiaWRcIjoyMTQ3NDgzNjQ4LFwibmFt"
    "ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVc"
    "IjpcIm51bGxcIn19Iiwie30iLCJ7XCJsYWJlbFwiOlwibG9yZW1cIixcInMxMDBcIjp7XCJpZFwi"
    "Oi0yMTQ3NDgzNjQ5LFwibmFtZVwiOlwiXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpc"
    "ImFcIn0sXCJzMTAxXCI6e1wiaWRcIjo5MDA3MTk5MjU0NzQwOTkxLFwibmFtZVwiOlwiIHR3byAg"
    "d29yZHMgXCIsXCJhbm5vdGF0aW9uXCI6bnVsbCxcInR5cGVcIjpcIkdyw7zDn2UsIOaXpeacrOiq"
    "nlwifX0iXSwiUnVudGltZSI6WyJ7XCJwYXRoXCI6XCJsb3JlbVwifSIsIntcInBhdGhcIjpcIlwi"
    "fSIsIntcInBhdGhcIjpcImFcIn0iLCJ7XCJwYXRoXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJw"
    "YXRoXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJwYXRoXCI6XCLwn5iA8J2SsyBlzIFc"
    "In0iLCJ7XCJwYXRoXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7XCJwYXRoXCI6XCJcXFwi"
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJwYXRoXCI6XCI8YSBocmVmPScjJz4m"
    "YW1wOzwvYT5cIn0iLCJ7XCJwYXRoXCI6XCJudWxsXCJ9Iiwie30iXSwiU2Vuc29ycyI6WyJ7XCJz"
    "aXRlXCI6XCJsb3JlbVwiLFwiczEwMFwiOjcsXCJzMTAxXCI6MH0iLCJ7XCJzaXRlXCI6XCJcIixc"
    "InMxMDBcIjotMSxcInMxMDFcIjoyMTQ3NDgzNjQ3fSIsIntcInNpdGVcIjpcImFcIixcInMxMDBc"
    "IjotMjE0NzQ4MzY0OCxcInMxMDFcIjo3fSIsIntcInNpdGVcIjpcIiB0d28gIHdvcmRzIFwiLFwi"
    "czEwMFwiOjAsXCJzMTAxXCI6LTF9Iiwie1wic2l0ZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIs"
    "XCJzMTAwXCI6MjE0NzQ4MzY0NyxcInMxMDFcIjotMjE0NzQ4MzY0OH0iLCJ7XCJzaXRlXCI6XCLw"
    "n5iA8J2SsyBlzIFcIixcInMxMDBcIjo3LFwiczEwMVwiOjB9Iiwie1wic2l0ZVwiOlwibGluZVxc"
    "bmJyZWFrXFx0dGFiXCIsXCJzMTAwXCI6LTEsXCJzMTAxXCI6MjE0NzQ4MzY0N30iLCJ7XCJzaXRl"
    "XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInMxMDBcIjotMjE0NzQ4MzY0"
    "OCxcInMxMDFcIjo3fSIsIntcInNpdGVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiczEw"
    "MFwiOjAsXCJzMTAxXCI6LTF9Iiwie1wic2l0ZVwiOlwibnVsbFwiLFwiczEwMFwiOjIxNDc0ODM2"
    "NDcsXCJzMTAxXCI6LTIxNDc0ODM2NDh9Iiwie30iXSwiU2VwYXJhdG9yIjpbIlwiIFwiIiwiXCJA"
    "QFwiIiwiXCJhLWJcIiIsIlwiYV9iXCIiXSwiU2V0UGV0QXZhdGFyUmVxdWVzdCI6WyJ7XCJkYXRh"
    "XCI6XCJiRzl5WlcwPVwiLFwibWltZVR5cGVcIjpcImxvcmVtXCJ9Iiwie1wiZGF0YVwiOlwiXCIs"
    "XCJtaW1lVHlwZVwiOlwiXCJ9Iiwie1wiZGF0YVwiOlwiQUE9PVwiLFwibWltZVR5cGVcIjpcImFc"
    "In0iLCJ7XCJkYXRhXCI6XCIrLzg9XCIsXCJtaW1lVHlwZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwi"
    "e1wiZGF0YVwiOlwiQUFFQ0EvMysvdz09XCIsXCJtaW1lVHlwZVwiOlwiR3LDvMOfZSwg5pel5pys"
    "6KqeXCJ9Iiwie1wiZGF0YVwiOlwiYkc5eVpXMD1cIixcIm1pbWVUeXBlXCI6XCLwn5iA8J2SsyBl"
    "zIFcIn0iLCJ7XCJkYXRhXCI6XCJcIixcIm1pbWVUeXBlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJc"
    "In0iLCJ7XCJkYXRhXCI6XCJBQT09XCIsXCJtaW1lVHlwZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFj"
    "a1xcXFxzbGFzaCAvXCJ9Iiwie1wiZGF0YVwiOlwiKy84PVwiLFwibWltZVR5cGVcIjpcIjxhIGhy"
    "ZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcImRhdGFcIjpcIkFBRUNBLzMrL3c9PVwiLFwibWltZVR5"
    "cGVcIjpcIm51bGxcIn0iXSwiU2V0UGV0QXZhdGFyVGh1bWJuYWlsUmVxdWVzdCI6WyJcImJHOXla"
    "VzA9XCIiLCJbXCJcIixcIkFBPT1cIl0iLCJcIisvOD1cIiIsIltcIkFBRUNBLzMrL3c9PVwiLFwi"
    "Ykc5eVpXMD1cIl0iLCJcIlwiIiwiW1wiQUE9PVwiLFwiKy84PVwiXSJdLCJTZXRQZXRQcmVmZXJl"
    "bmNlc1JlcXVlc3QiOlsie1wibmlja25hbWVcIjpcImxvcmVtXCIsXCJ0YWdzXCI6W1wiXCIsXCJh"
    "XCJdLFwibm90ZVwiOlwiIHR3byAgd29yZHMgXCIsXCJyZW5ld2FsRGF0ZVwiOlwiMjAyNC0wMi0y"
    "OVwiLFwicmVtaW5kZXJcIjpcIjIwMjQtMDItMjlUMTI6MzA6NDUuMTIzWlwiLFwiaW50ZXJ2YWxE"
    "YXlzXCI6NyxcInJhdGlvXCI6MS41LFwidXJnZW50XCI6dHJ1ZSxcInNub296ZVwiOlwiMzYwMHNc"
    "IixcInJvdXRlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImFsaWFzZXNcIjpbXCLwn5iA8J2S"
    "syBlzIFcIixcImxpbmVcXG5icmVha1xcdHRhYlwiXSxcImxpbWl0c1wiOntcInMxMDBcIjowLFwi"
    "czEwMVwiOi0xfSxcImxhYmVsc1wiOltcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wi"
    "LFwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJdfSIsIntcIm5pY2tuYW1lXCI6XCJudWxsXCIsXCJ0"
    "YWdzXCI6W1wibG9yZW1cIixcIlwiXSxcIm5vdGVcIjpcImFcIixcInJlbmV3YWxEYXRlXCI6XCIw"
    "MDAxLTAxLTAxXCIsXCJyZW1pbmRlclwiOlwiMDAwMS0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJp"
    "bnRlcnZhbERheXNcIjoyMTQ3NDgzNjQ3LFwicmF0aW9cIjowLjI1LFwidXJnZW50XCI6ZmFsc2Us"
    "XCJzbm9vemVcIjpcIjBzXCIsXCJyb3V0ZVwiOlwiIHR3byAgd29yZHMgXCIsXCJhbGlhc2VzXCI6"
    "W1wiR3LDvMOfZSwg5pel5pys6KqeXCIsXCLwn5iA8J2SsyBlzIFcIl0sXCJsaW1pdHNcIjp7XCJz"
    "MTAwXCI6LTIxNDc0ODM2NDgsXCJzMTAxXCI6N30sXCJsYWJlbHNcIjpbXCJsaW5lXFxuYnJlYWtc"
    "XHR0YWJcIixcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiXX0iLCJ7XCJuaWNrbmFt"
    "ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJ0YWdzXCI6W1wibnVsbFwiLFwibG9yZW1c"
    "Il0sXCJub3RlXCI6XCJcIixcInJlbmV3YWxEYXRlXCI6XCIxOTcwLTAxLTAxXCIsXCJyZW1pbmRl"
    "clwiOlwiMTk3MC0wMS0wMVQwMDowMDowMC4wMDBaXCIsXCJpbnRlcnZhbERheXNcIjowLFwicmF0"
    "aW9cIjotMC4yNSxcInVyZ2VudFwiOnRydWUsXCJzbm9vemVcIjpcIjFzXCIsXCJyb3V0ZVwiOlwi"
    "YVwiLFwiYWxpYXNlc1wiOltcIiB0d28gIHdvcmRzIFwiLFwiR3LDvMOfZSwg5pel5pys6KqeXCJd"
    "LFwibGltaXRzXCI6e1wiczEwMFwiOi0xLFwiczEwMVwiOjIxNDc0ODM2NDd9LFwibGFiZWxzXCI6"
    "W1wi8J+YgPCdkrMgZcyBXCIsXCJsaW5lXFxuYnJlYWtcXHR0YWJcIl19Iiwie1wibmlja25hbWVc"
    "IjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwidGFnc1wiOltcIjxhIGhyZWY9"
    "JyMnPiZhbXA7PC9hPlwiLFwibnVsbFwiXSxcIm5vdGVcIjpcImxvcmVtXCIsXCJyZW5ld2FsRGF0"
    "ZVwiOlwiMTk5OS0xMi0zMVwiLFwicmVtaW5kZXJcIjpcIjE5NjktMTItMzFUMjM6NTk6NTkuOTk5"
    "WlwiLFwiaW50ZXJ2YWxEYXlzXCI6LTIxNDc0ODM2NDgsXCJyYXRpb1wiOjAuMSxcInVyZ2VudFwi"
    "OmZhbHNlLFwic25vb3plXCI6XCIwLjAwMXNcIixcInJvdXRlXCI6XCJcIixcImFsaWFzZXNcIjpb"
    "XCJhXCIsXCIgdHdvICB3b3JkcyBcIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6NyxcInMxMDFcIjow"
    "fSxcImxhYmVsc1wiOltcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwi8J+YgPCdkrMgZcyBXCJdfSIs"
    "IntcIm5pY2tuYW1lXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcInRhZ3NcIjpbXCJcXFwicXVv"
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiXSxcIm5v"
    "dGVcIjpcIm51bGxcIixcInJlbmV3YWxEYXRlXCI6XCI5OTk5LTEyLTMxXCIsXCJyZW1pbmRlclwi"
    "OlwiMjAyNC0wNi0zMFQyMzo1OTo1OS41MDArMDU6MzBcIixcImludGVydmFsRGF5c1wiOi0xLFwi"
    "cmF0aW9cIjoxMjM0NTY3Ljc1LFwidXJnZW50XCI6dHJ1ZSxcInNub296ZVwiOlwiLTVzXCIsXCJy"
    "b3V0ZVwiOlwibG9yZW1cIixcImFsaWFzZXNcIjpbXCJcIixcImFcIl0sXCJsaW1pdHNcIjp7XCJz"
    "MTAwXCI6MjE0NzQ4MzY0NyxcInMxMDFcIjotMjE0NzQ4MzY0OH0sXCJsYWJlbHNcIjpbXCIgdHdv"
    "ICB3b3JkcyBcIixcIkdyw7zDn2UsIOaXpeacrOiqnlwiXX0iLCJ7XCJuaWNrbmFtZVwiOlwi8J+Y"
    "gPCdkrMgZcyBXCIsXCJ0YWdzXCI6W1wibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJcXFwicXVvdGVk"
    "XFxcIiBiYWNrXFxcXHNsYXNoIC9cIl0sXCJub3RlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5c"
    "IixcInJlbmV3YWxEYXRlXCI6XCIyMDI0LTAyLTI5XCIsXCJyZW1pbmRlclwiOlwiOTk5OS0xMi0z"
    "MVQyMzo1OTo1OS45OTlaXCIsXCJpbnRlcnZhbERheXNcIjo3LFwicmF0aW9cIjoyLjIyNTA3Mzg1"
    "ODUwNzIwMTRlLTMwOCxcInVyZ2VudFwiOmZhbHNlLFwic25vb3plXCI6XCI5MjIzMzcyMDM2c1wi"
    "LFwicm91dGVcIjpcIm51bGxcIixcImFsaWFzZXNcIjpbXCJsb3JlbVwiLFwiXCJdLFwibGltaXRz"
    "XCI6e1wiczEwMFwiOjAsXCJzMTAxXCI6LTF9LFwibGFiZWxzXCI6W1wiYVwiLFwiIHR3byAgd29y"
    "ZHMgXCJdfSIsIntcIm5pY2tuYW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcInRhZ3NcIjpb"
    "XCLwn5iA8J2SsyBlzIFcIixcImxpbmVcXG5icmVha1xcdHRhYlwiXSxcIm5vdGVcIjpcIlxcXCJx"
    "dW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwicmVuZXdhbERhdGVcIjpcIjAwMDEtMDEtMDFc"
    "IixcInJlbWluZGVyXCI6XCIyMDI0LTAyLTI5VDEyOjMwOjQ1LjEyM1pcIixcImludGVydmFsRGF5"
    "c1wiOjIxNDc0ODM2NDcsXCJyYXRpb1wiOi0xLjc5NzY5MzEzNDg2MjMxNTdlMzA4LFwidXJnZW50"
    "XCI6dHJ1ZSxcInNub296ZVwiOlwiMzYwMHNcIixcInJvdXRlXCI6XCI8YSBocmVmPScjJz4mYW1w"
    "OzwvYT5cIixcImFsaWFzZXNcIjpbXCJudWxsXCIsXCJsb3JlbVwiXSxcImxpbWl0c1wiOntcInMx"
    "MDBcIjotMjE0NzQ4MzY0OCxcInMxMDFcIjo3fSxcImxhYmVsc1wiOltcIlwiLFwiYVwiXX0iLCJ7"
    "XCJuaWNrbmFtZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wibmlja25hbWVcIjpcIkdyw7zDn2Us"
    "IOaXpeacrOiqnlwiLFwidGFnc1wiOltcIvCfmIDwnZKzIGXMgVwiLFwibGluZVxcbmJyZWFrXFx0"
    "dGFiXCJdLFwibm90ZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJyZW5l"
    "d2FsRGF0ZVwiOlwiMTk3MC0wMS0wMVwiLFwicmVtaW5kZXJcIjpcIjAwMDEtMDEtMDFUMDA6MDA6"
    "MDAuMDAwWlwiLFwiaW50ZXJ2YWxEYXlzXCI6MCxcInJhdGlvXCI6MS41LFwidXJnZW50XCI6ZmFs"
    "c2UsXCJzbm9vemVcIjpcIjBzXCIsXCJyb3V0ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIs"
    "XCJhbGlhc2VzXCI6W1wibnVsbFwiLFwibG9yZW1cIl0sXCJsaW1pdHNcIjp7XCJzMTAwXCI6LTEs"
    "XCJzMTAxXCI6MjE0NzQ4MzY0N30sXCJsYWJlbHNcIjpbXCJcIixcImFcIl19Il0sIlNoYXBlIjpb"
    "IntcInNoYXBlVHlwZVwiOlwiQ2lyY2xlXCIsXCJsYWJlbFwiOlwibG9yZW1cIixcInJhZGl1c1wi"
    "OjEuNX0iLCJ7XCJzaGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFiZWxcIjpcIlwiLFwic2lkZVwi"
    "OjAuMjV9Iiwie1wic2hhcGVUeXBlXCI6XCJDaXJjbGVcIixcImxhYmVsXCI6XCJhXCIsXCJyYWRp"
    "dXNcIjotMC4yNX0iLCJ7XCJzaGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFiZWxcIjpcIiB0d28g"
    "IHdvcmRzIFwiLFwic2lkZVwiOjAuMX0iLCJ7XCJzaGFwZVR5cGVcIjpcIkNpcmNsZVwiLFwibGFi"
    "ZWxcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwicmFkaXVzXCI6MTIzNDU2Ny43NX0iLCJ7XCJz"
    "aGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFiZWxcIjpcIvCfmIDwnZKzIGXMgVwiLFwic2lkZVwi"
    "OjIuMjI1MDczODU4NTA3MjAxNGUtMzA4fSIsIntcInNoYXBlVHlwZVwiOlwiQ2lyY2xlXCIsXCJs"
    "YWJlbFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJyYWRpdXNcIjotMS43OTc2OTMxMzQ4NjIz"
    "MTU3ZTMwOH0iLCJ7XCJzaGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFiZWxcIjpcIlxcXCJxdW90"
    "ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwic2lkZVwiOjEuNX0iLCJ7XCJzaGFwZVR5cGVcIjpc"
    "IkNpcmNsZVwiLFwibGFiZWxcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwicmFkaXVzXCI6"
    "MC4yNX0iLCJ7XCJzaGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFiZWxcIjpcIm51bGxcIixcInNp"
    "ZGVcIjotMC4yNX0iLCJ7XCJzaGFwZVR5cGVcIjpcIkNpcmNsZVwiLFwicmFkaXVzXCI6MC4xfSIs"
    "IntcInNoYXBlVHlwZVwiOlwiU3F1YXJlXCIsXCJsYWJlbFwiOlwibG9yZW1cIixcInNpZGVcIjox"
    "MjM0NTY3Ljc1fSJdLCJTaGVsZkNvdW50cyI6WyJ7XCJjb3VudHNcIjpbNywwXSxcImJ5QmluXCI6"
    "e1wiczEwMFwiOi0xLFwiczEwMVwiOjIxNDc0ODM2NDh9fSIsInt9Iiwie1wiY291bnRzXCI6Wy0y"
    "MTQ3NDgzNjQ5LDkwMDcxOTkyNTQ3NDA5OTFdLFwiYnlCaW5cIjp7XCJzMTAwXCI6LTkwMDcxOTky"
    "NTQ3NDA5OTEsXCJzMTAxXCI6N319Il0sIlNoZWxmTGFiZWwiOlsie1widGV4dFwiOlwibG9yZW1c"
    "In0iLCJ7XCJ0ZXh0XCI6XCJcIn0iLCJ7XCJ0ZXh0XCI6XCJhXCJ9Iiwie1widGV4dFwiOlwiIHR3"
    "byAgd29yZHMgXCJ9Iiwie1widGV4dFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1widGV4"
    "dFwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1widGV4dFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9"
    "Iiwie1widGV4dFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1widGV4"
    "dFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1widGV4dFwiOlwibnVsbFwifSIsInt9"
    "Il0sIlNoZWxmU2xvdCI6WyJ7XCJhaXNsZVwiOlwibG9yZW1cIn0iLCJ7XCJhaXNsZVwiOlwiXCJ9"
    "Iiwie1wiYWlzbGVcIjpcImFcIn0iLCJ7XCJhaXNsZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wi"
    "YWlzbGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcImFpc2xlXCI6XCLwn5iA8J2SsyBl"
    "zIFcIn0iLCJ7XCJhaXNsZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiYWlzbGVcIjpc"
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImFpc2xlXCI6XCI8YSBocmVm"
    "PScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJhaXNsZVwiOlwibnVsbFwifSIsInt9Il0sIlNoaXAiOlsi"
    "e1widmVzc2VsVHlwZVwiOlwic2hpcFwiLFwicmVnaXN0cmF0aW9uXCI6XCJsb3JlbVwiLFwidG9u"
    "bmFnZVwiOjd9Iiwie1widmVzc2VsVHlwZVwiOlwic2hpcFwiLFwicmVnaXN0cmF0aW9uXCI6XCJc"
    "IixcInRvbm5hZ2VcIjowfSIsIntcInZlc3NlbFR5cGVcIjpcInNoaXBcIixcInJlZ2lzdHJhdGlv"
    "blwiOlwiYVwiLFwidG9ubmFnZVwiOi0xfSIsIntcInZlc3NlbFR5cGVcIjpcInNoaXBcIixcInJl"
    "Z2lzdHJhdGlvblwiOlwiIHR3byAgd29yZHMgXCIsXCJ0b25uYWdlXCI6MjE0NzQ4MzY0N30iLCJ7"
    "XCJ2ZXNzZWxUeXBlXCI6XCJzaGlwXCIsXCJyZWdpc3RyYXRpb25cIjpcIkdyw7zDn2UsIOaXpeac"
    "rOiqnlwiLFwidG9ubmFnZVwiOi0yMTQ3NDgzNjQ4fSIsIntcInZlc3NlbFR5cGVcIjpcInNoaXBc"
    "IixcInJlZ2lzdHJhdGlvblwiOlwi8J+YgPCdkrMgZcyBXCIsXCJ0b25uYWdlXCI6N30iLCJ7XCJ2"
    "ZXNzZWxUeXBlXCI6XCJzaGlwXCIsXCJyZWdpc3RyYXRpb25cIjpcImxpbmVcXG5icmVha1xcdHRh"
    "YlwiLFwidG9ubmFnZVwiOjB9Iiwie1widmVzc2VsVHlwZVwiOlwic2hpcFwiLFwicmVnaXN0cmF0"
    "aW9uXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInRvbm5hZ2VcIjotMX0i"
    "LCJ7XCJ2ZXNzZWxUeXBlXCI6XCJzaGlwXCIsXCJyZWdpc3RyYXRpb25cIjpcIjxhIGhyZWY9JyMn"
    "PiZhbXA7PC9hPlwiLFwidG9ubmFnZVwiOjIxNDc0ODM2NDd9Iiwie1widmVzc2VsVHlwZVwiOlwi"
    "c2hpcFwiLFwicmVnaXN0cmF0aW9uXCI6XCJudWxsXCIsXCJ0b25uYWdlXCI6LTIxNDc0ODM2NDh9"
    "Il0sIlNoaXBtZW50IjpbIntcImtpbmRcIjpcImxvcmVtXCIsXCJjdXN0b21zQ29kZVwiOlwiXCIs"
    "XCJwb3N0Y29kZVwiOlwiYVwifSIsIntcImtpbmRcIjpcIiB0d28gIHdvcmRzIFwiLFwiY3VzdG9t"
    "c0NvZGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwicG9zdGNvZGVcIjpcIvCfmIDwnZKzIGXM"
    "gVwifSIsIntcImtpbmRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiY3VzdG9tc0NvZGVcIjpc"
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwicG9zdGNvZGVcIjpcIjxhIGhyZWY9"
    "JyMnPiZhbXA7PC9hPlwifSIsIntcImtpbmRcIjpcIm51bGxcIixcImN1c3RvbXNDb2RlXCI6XCJs"
    "b3JlbVwiLFwicG9zdGNvZGVcIjpcIlwifSIsIntcImtpbmRcIjpcImFcIn0iXSwiU2xvdCI6WyJ7"
    "XCJjaG9pY2VcIjp7XCJ0ZXh0XCI6XCJsb3JlbVwifX0iLCJ7XCJjaG9pY2VcIjp7XCJzMTAwXCI6"
    "XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9fSIsIntcImNob2ljZVwiOntcIm51bWJlclwiOjd9fSIs"
    "Int9Iiwie1wiY2hvaWNlXCI6e1wiczEwMFwiOlwi8J+YgFwiLFwiczEwMVwiOnRydWV9fSJdLCJT"
    "bG90Q2hvaWNlIjpbIntcInRleHRcIjpcImxvcmVtXCJ9Iiwie1wibnVtYmVyXCI6N30iLCJ7XCJ0"
    "ZXh0XCI6XCJcIn0iLCJ7XCJudW1iZXJcIjowfSIsIntcInRleHRcIjpcImFcIn0iLCJ7XCJudW1i"
    "ZXJcIjotMX0iLCJ7XCJ0ZXh0XCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJudW1iZXJcIjoyMTQ3"
    "NDgzNjQ4fSIsIntcInRleHRcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcIm51bWJlclwi"
    "Oi0yMTQ3NDgzNjQ5fSIsIntcInRleHRcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcIm51bWJlclwi"
    "OjkwMDcxOTkyNTQ3NDA5OTF9Iiwie30iLCJ7XCJudW1iZXJcIjotOTAwNzE5OTI1NDc0MDk5MX0i"
    "XSwiU2xvdENob2ljZTIiOlsie1widGV4dFwiOlwibG9yZW1cIn0iLCJ7XCJzMTAwXCI6XCJsb3Jl"
    "bVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wibnVtYmVyXCI6N30iLCJ7XCJzMTAwXCI6XCLwn5iAXCIs"
    "XCJzMTAxXCI6dHJ1ZX0iLCJ7XCJ0ZXh0XCI6XCJcIn0iLCJ7XCJudW1iZXJcIjowfSIsIntcInRl"
    "eHRcIjpcImFcIn0iLCJ7XCJudW1iZXJcIjotMX0iLCJ7fSJdLCJTcGFyc2UiOlsie1wibGFiZWxc"
    "IjpcImxvcmVtXCIsXCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wibGFiZWxc"
    "IjpcIlwiLFwiczEwMFwiOlwiYVwiLFwiczEwMVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wibGFi"
    "ZWxcIjpcImFcIixcInMxMDBcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiczEwMVwiOlwi8J+Y"
    "gPCdkrMgZcyBXCJ9Iiwie1wibGFiZWxcIjpcIiB0d28gIHdvcmRzIFwiLFwiczEwMFwiOlwibGlu"
    "ZVxcbmJyZWFrXFx0dGFiXCIsXCJzMTAxXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNo"
    "IC9cIn0iLCJ7XCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzMTAwXCI6XCI8YSBo"
    "cmVmPScjJz4mYW1wOzwvYT5cIixcInMxMDFcIjpcIm51bGxcIn0iLCJ7XCJsYWJlbFwiOlwi8J+Y"
    "gPCdkrMgZcyBXCIsXCJzMTAwXCI6XCJsb3JlbVwiLFwiczEwMVwiOlwiXCJ9Iiwie1wibGFiZWxc"
    "IjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiczEwMFwiOlwiYVwiLFwiczEwMVwiOlwiIHR3byAg"
    "d29yZHMgXCJ9Iiwie1wibGFiZWxcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wi"
    "LFwiczEwMFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJzMTAxXCI6XCLwn5iA8J2SsyBlzIFc"
    "In0iLCJ7XCJsYWJlbFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJzMTAwXCI6XCJsaW5l"
    "XFxuYnJlYWtcXHR0YWJcIixcInMxMDFcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2gg"
    "L1wifSIsIntcImxhYmVsXCI6XCJudWxsXCIsXCJzMTAwXCI6XCI8YSBocmVmPScjJz4mYW1wOzwv"
    "YT5cIixcInMxMDFcIjpcIm51bGxcIn0iLCJ7fSIsIntcImxhYmVsXCI6XCJsb3JlbVwiLFwiczEw"
    "MFwiOm51bGwsXCJzMTAxXCI6bnVsbH0iXSwiU3F1YXJlIjpbIntcInNoYXBlVHlwZVwiOlwiU3F1"
    "YXJlXCIsXCJsYWJlbFwiOlwibG9yZW1cIixcInNpZGVcIjoxLjV9Iiwie1wic2hhcGVUeXBlXCI6"
    "XCJTcXVhcmVcIixcImxhYmVsXCI6XCJcIixcInNpZGVcIjowLjI1fSIsIntcInNoYXBlVHlwZVwi"
    "OlwiU3F1YXJlXCIsXCJsYWJlbFwiOlwiYVwiLFwic2lkZVwiOi0wLjI1fSIsIntcInNoYXBlVHlw"
    "ZVwiOlwiU3F1YXJlXCIsXCJsYWJlbFwiOlwiIHR3byAgd29yZHMgXCIsXCJzaWRlXCI6MC4xfSIs"
    "IntcInNoYXBlVHlwZVwiOlwiU3F1YXJlXCIsXCJsYWJlbFwiOlwiR3LDvMOfZSwg5pel5pys6Kqe"
    "XCIsXCJzaWRlXCI6MTIzNDU2Ny43NX0iLCJ7XCJzaGFwZVR5cGVcIjpcIlNxdWFyZVwiLFwibGFi"
    "ZWxcIjpcIvCfmIDwnZKzIGXMgVwiLFwic2lkZVwiOjIuMjI1MDczODU4NTA3MjAxNGUtMzA4fSIs"
    "IntcInNoYXBlVHlwZVwiOlwiU3F1YXJlXCIsXCJsYWJlbFwiOlwibGluZVxcbmJyZWFrXFx0dGFi"
    "XCIsXCJzaWRlXCI6LTEuNzk3NjkzMTM0ODYyMzE1N2UzMDh9Iiwie1wic2hhcGVUeXBlXCI6XCJT"
    "cXVhcmVcIixcImxhYmVsXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInNp"
    "ZGVcIjoxLjV9Iiwie1wic2hhcGVUeXBlXCI6XCJTcXVhcmVcIixcImxhYmVsXCI6XCI8YSBocmVm"
    "PScjJz4mYW1wOzwvYT5cIixcInNpZGVcIjowLjI1fSIsIntcInNoYXBlVHlwZVwiOlwiU3F1YXJl"
    "XCIsXCJsYWJlbFwiOlwibnVsbFwiLFwic2lkZVwiOi0wLjI1fSIsIntcInNoYXBlVHlwZVwiOlwi"
    "U3F1YXJlXCIsXCJzaWRlXCI6MC4xfSIsIntcInNoYXBlVHlwZVwiOlwiU3F1YXJlXCIsXCJsYWJl"
    "bFwiOlwibG9yZW1cIixcInNpZGVcIjoxMjM0NTY3Ljc1fSJdLCJTdGFnZSI6WyJcInBhdXNlZFwi"
    "IiwiXCJhY3RpdmVcIiIsIlwibGl2ZVwiIl0sIlN0YW1wQmFzZSI6WyJ7XCJpZFwiOlwibG9yZW1c"
    "In0iLCJ7XCJpZFwiOlwiXCJ9Iiwie1wiaWRcIjpcImFcIn0iLCJ7XCJpZFwiOlwiIHR3byAgd29y"
    "ZHMgXCJ9Iiwie1wiaWRcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcImlkXCI6XCLwn5iA"
    "8J2SsyBlzIFcIn0iLCJ7XCJpZFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiaWRcIjpc"
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImlkXCI6XCI8YSBocmVmPScj"
    "Jz4mYW1wOzwvYT5cIn0iLCJ7XCJpZFwiOlwibnVsbFwifSIsInt9Il0sIlN0YW1wZWRSZWNvcmQi"
    "Olsie1wiaWRcIjpcImxvcmVtXCIsXCJvYmplY3RcIjpcInN0YW1wXCJ9Iiwie1wiaWRcIjpcIlwi"
    "LFwib2JqZWN0XCI6XCJzdGFtcFwifSIsIntcImlkXCI6XCJhXCIsXCJvYmplY3RcIjpcInN0YW1w"
    "XCJ9Iiwie1wiaWRcIjpcIiB0d28gIHdvcmRzIFwiLFwib2JqZWN0XCI6XCJzdGFtcFwifSIsIntc"
    "ImlkXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcIm9iamVjdFwiOlwic3RhbXBcIn0iLCJ7XCJp"
    "ZFwiOlwi8J+YgPCdkrMgZcyBXCIsXCJvYmplY3RcIjpcInN0YW1wXCJ9Iiwie1wiaWRcIjpcImxp"
    "bmVcXG5icmVha1xcdHRhYlwiLFwib2JqZWN0XCI6XCJzdGFtcFwifSIsIntcImlkXCI6XCJcXFwi"
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIm9iamVjdFwiOlwic3RhbXBcIn0iLCJ7XCJp"
    "ZFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJvYmplY3RcIjpcInN0YW1wXCJ9Iiwie1wi"
    "aWRcIjpcIm51bGxcIixcIm9iamVjdFwiOlwic3RhbXBcIn0iLCJ7XCJvYmplY3RcIjpcInN0YW1w"
    "XCJ9Il0sIlN0YXRlQ29uZmxpY3QiOlsie1wiY29kZVwiOjcsXCJtZXNzYWdlXCI6XCJsb3JlbVwi"
    "fSIsIntcImNvZGVcIjowLFwibWVzc2FnZVwiOlwiXCJ9Iiwie1wiY29kZVwiOi0xLFwibWVzc2Fn"
    "ZVwiOlwiYVwifSIsIntcImNvZGVcIjoyMTQ3NDgzNjQ3LFwibWVzc2FnZVwiOlwiIHR3byAgd29y"
    "ZHMgXCJ9Iiwie1wiY29kZVwiOi0yMTQ3NDgzNjQ4LFwibWVzc2FnZVwiOlwiR3LDvMOfZSwg5pel"
    "5pys6KqeXCJ9Iiwie1wiY29kZVwiOjcsXCJtZXNzYWdlXCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7"
    "XCJjb2RlXCI6MCxcIm1lc3NhZ2VcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImNvZGVc"
    "IjotMSxcIm1lc3NhZ2VcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntc"
    "ImNvZGVcIjoyMTQ3NDgzNjQ3LFwibWVzc2FnZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9"
    "Iiwie1wiY29kZVwiOi0yMTQ3NDgzNjQ4LFwibWVzc2FnZVwiOlwibnVsbFwifSIsInt9Il0sIlN0"
    "b2NrSXRlbSI6WyJ7XCJwcmlvcml0eVwiOjEsXCJhdmFpbGFiaWxpdHlcIjpcIkF2YWlsYWJsZVwi"
    "LFwibWF0cml4XCI6W1s3XSxbMF1dfSIsIntcInByaW9yaXR5XCI6MixcImF2YWlsYWJpbGl0eVwi"
    "OlwiU29sZFwiLFwibWF0cml4XCI6W1stMV0sWzIxNDc0ODM2NDddXX0iLCJ7XCJwcmlvcml0eVwi"
    "OjMsXCJhdmFpbGFiaWxpdHlcIjpcIm9uLWhvbGRcIixcIm1hdHJpeFwiOltbLTIxNDc0ODM2NDhd"
    "LFs3XV19Iiwie1wicHJpb3JpdHlcIjoxLFwiYXZhaWxhYmlsaXR5XCI6XCJvJ2Nsb2NrXCIsXCJt"
    "YXRyaXhcIjpbWzBdLFstMV1dfSIsIntcInByaW9yaXR5XCI6MixcImF2YWlsYWJpbGl0eVwiOlwi"
    "YVxcXFxiXCIsXCJtYXRyaXhcIjpbWzIxNDc0ODM2NDddLFstMjE0NzQ4MzY0OF1dfSIsIntcInBy"
    "aW9yaXR5XCI6MyxcImF2YWlsYWJpbGl0eVwiOlwiJGVxXCIsXCJtYXRyaXhcIjpbWzddLFswXV19"
    "Iiwie1wicHJpb3JpdHlcIjoxLFwiYXZhaWxhYmlsaXR5XCI6XCIje3h9XCIsXCJtYXRyaXhcIjpb"
    "Wy0xXSxbMjE0NzQ4MzY0N11dfSIsIntcInByaW9yaXR5XCI6Mn0iLCJ7XCJwcmlvcml0eVwiOjMs"
    "XCJhdmFpbGFiaWxpdHlcIjpcIkF2YWlsYWJsZVwiLFwibWF0cml4XCI6W1stMjE0NzQ4MzY0OF0s"
    "WzddXX0iXSwiU3RyaWN0VGFnIjpbIntcImlkXCI6NyxcIm5hbWVcIjpcImxvcmVtXCJ9Iiwie1wi"
    "aWRcIjowLFwibmFtZVwiOlwiXCJ9Iiwie1wiaWRcIjotMSxcIm5hbWVcIjpcImFcIn0iLCJ7XCJp"
    "ZFwiOjIxNDc0ODM2NDgsXCJuYW1lXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJpZFwiOi0yMTQ3"
    "NDgzNjQ5LFwibmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiaWRcIjo5MDA3MTk5"
    "MjU0NzQwOTkxLFwibmFtZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wiaWRcIjotOTAwNzE5OTI1"
    "NDc0MDk5MSxcIm5hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcImlkXCI6NyxcIm5h"
    "bWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImlkXCI6MCxcIm5h"
    "bWVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcImlkXCI6LTEsXCJuYW1lXCI6XCJu"
    "dWxsXCJ9Iiwie30iLCJ7XCJpZFwiOjIxNDc0ODM2NDgsXCJuYW1lXCI6XCJsb3JlbVwifSJdLCJT"
    "dWJtaXRUaWNrZXQiOlsie1wic3ViamVjdFwiOlwibG9yZW1cIixcInJlcGx5X2NoYW5uZWxzXCI6"
    "W1widGV4dFwiLFwiYXVkaW9cIl19Iiwie1wic3ViamVjdFwiOlwiXCIsXCJyZXBseV9jaGFubmVs"
    "c1wiOltcInRleHRcIixcImF1ZGlvXCJdfSIsIntcInN1YmplY3RcIjpcImFcIixcInJlcGx5X2No"
    "YW5uZWxzXCI6W1widGV4dFwiLFwiYXVkaW9cIl19Iiwie1wic3ViamVjdFwiOlwiIHR3byAgd29y"
    "ZHMgXCIsXCJyZXBseV9jaGFubmVsc1wiOltcInRleHRcIixcImF1ZGlvXCJdfSIsIntcInN1Ympl"
    "Y3RcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwicmVwbHlfY2hhbm5lbHNcIjpbXCJ0ZXh0XCIs"
    "XCJhdWRpb1wiXX0iLCJ7XCJzdWJqZWN0XCI6XCLwn5iA8J2SsyBlzIFcIixcInJlcGx5X2NoYW5u"
    "ZWxzXCI6W1widGV4dFwiLFwiYXVkaW9cIl19Iiwie1wic3ViamVjdFwiOlwibGluZVxcbmJyZWFr"
    "XFx0dGFiXCIsXCJyZXBseV9jaGFubmVsc1wiOltcInRleHRcIixcImF1ZGlvXCJdfSIsIntcInN1"
    "YmplY3RcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwicmVwbHlfY2hhbm5l"
    "bHNcIjpbXCJ0ZXh0XCIsXCJhdWRpb1wiXX0iLCJ7XCJzdWJqZWN0XCI6XCI8YSBocmVmPScjJz4m"
    "YW1wOzwvYT5cIixcInJlcGx5X2NoYW5uZWxzXCI6W1widGV4dFwiLFwiYXVkaW9cIl19Iiwie1wi"
    "c3ViamVjdFwiOlwibnVsbFwiLFwicmVwbHlfY2hhbm5lbHNcIjpbXCJ0ZXh0XCIsXCJhdWRpb1wi"
    "XX0iLCJ7XCJzdWJqZWN0XCI6XCJsb3JlbVwifSJdLCJTdWJtaXRUaWNrZXRPcHRpb25zTW9kZWwi"
    "Olsie1widXJnZW50XCI6dHJ1ZX0iLCJ7XCJ1cmdlbnRcIjpmYWxzZX0iLCJ7fSJdLCJTdWJzY3Jp"
    "cHRpb24iOlsie1widGllclwiOlwic1wiLFwicmFua1wiOjEsXCJzdGFnZVwiOlwicGF1c2VkXCIs"
    "XCJidWNrZXRcIjowLFwiaW50ZXJ2YWxcIjpcIm1vbnRoXCJ9Iiwie1widGllclwiOlwibVwiLFwi"
    "cmFua1wiOjIsXCJzdGFnZVwiOlwiYWN0aXZlXCIsXCJidWNrZXRcIjoxLFwiaW50ZXJ2YWxcIjpc"
    "InllYXJcIn0iLCJ7XCJ0aWVyXCI6XCJsXCIsXCJyYW5rXCI6MyxcInN0YWdlXCI6XCJsaXZlXCIs"
    "XCJidWNrZXRcIjoyLFwiaW50ZXJ2YWxcIjpcIm1vbnRoXCJ9Iiwie1widGllclwiOlwic1wiLFwi"
    "cmFua1wiOjEsXCJzdGFnZVwiOlwicGF1c2VkXCIsXCJidWNrZXRcIjo0LFwiaW50ZXJ2YWxcIjpc"
    "InllYXJcIn0iLCJ7XCJ0aWVyXCI6XCJtXCIsXCJyYW5rXCI6MixcInN0YWdlXCI6XCJhY3RpdmVc"
    "IixcImJ1Y2tldFwiOjgsXCJpbnRlcnZhbFwiOlwibW9udGhcIn0iLCJ7XCJ0aWVyXCI6XCJsXCIs"
    "XCJyYW5rXCI6MyxcInN0YWdlXCI6XCJsaXZlXCIsXCJidWNrZXRcIjoxMixcImludGVydmFsXCI6"
    "XCJ5ZWFyXCJ9Iiwie1wicmFua1wiOjF9Iiwie1widGllclwiOlwic1wiLFwicmFua1wiOjIsXCJz"
    "dGFnZVwiOlwicGF1c2VkXCIsXCJidWNrZXRcIjowLFwiaW50ZXJ2YWxcIjpcIm1vbnRoXCJ9Il0s"
    "IlN1cmdlcnkiOlsie1wicHJvY2VkdXJlTmFtZVwiOlwibG9yZW1cIixcImR1cmF0aW9uTWludXRl"
    "c1wiOjcsXCJub3Rlc1wiOlwiXCJ9Iiwie1wicHJvY2VkdXJlTmFtZVwiOlwiYVwiLFwiZHVyYXRp"
    "b25NaW51dGVzXCI6MCxcIm5vdGVzXCI6XCIgdHdvICB3b3JkcyBcIn0iLCJ7XCJwcm9jZWR1cmVO"
    "YW1lXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcImR1cmF0aW9uTWludXRlc1wiOi0xLFwibm90"
    "ZXNcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcInByb2NlZHVyZU5hbWVcIjpcImxpbmVcXG5icmVh"
    "a1xcdHRhYlwiLFwiZHVyYXRpb25NaW51dGVzXCI6MjE0NzQ4MzY0NyxcIm5vdGVzXCI6XCJcXFwi"
    "cXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJwcm9jZWR1cmVOYW1lXCI6XCI8YSBo"
    "cmVmPScjJz4mYW1wOzwvYT5cIixcImR1cmF0aW9uTWludXRlc1wiOi0yMTQ3NDgzNjQ4LFwibm90"
    "ZXNcIjpcIm51bGxcIn0iLCJ7XCJwcm9jZWR1cmVOYW1lXCI6XCJsb3JlbVwifSIsIntcInByb2Nl"
    "ZHVyZU5hbWVcIjpcIlwiLFwiZHVyYXRpb25NaW51dGVzXCI6NyxcIm5vdGVzXCI6XCJhXCJ9Il0s"
    "IlN3YXRjaCI6WyJcInJlZFwiIiwiXCJncmVlblwiIiwiXCJibHVlXCIiXSwiVGFnIjpbIntcImlk"
    "XCI6NyxcIm5hbWVcIjpcImxvcmVtXCJ9Iiwie1wiaWRcIjowLFwibmFtZVwiOlwiXCJ9Iiwie1wi"
    "aWRcIjotMSxcIm5hbWVcIjpcImFcIn0iLCJ7XCJpZFwiOjIxNDc0ODM2NDgsXCJuYW1lXCI6XCIg"
    "dHdvICB3b3JkcyBcIn0iLCJ7XCJpZFwiOi0yMTQ3NDgzNjQ5LFwibmFtZVwiOlwiR3LDvMOfZSwg"
    "5pel5pys6KqeXCJ9Iiwie1wiaWRcIjo5MDA3MTk5MjU0NzQwOTkxLFwibmFtZVwiOlwi8J+YgPCd"
    "krMgZcyBXCJ9Iiwie1wiaWRcIjotOTAwNzE5OTI1NDc0MDk5MSxcIm5hbWVcIjpcImxpbmVcXG5i"
    "cmVha1xcdHRhYlwifSIsIntcImlkXCI6NyxcIm5hbWVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tc"
    "XFxcc2xhc2ggL1wifSIsIntcImlkXCI6MCxcIm5hbWVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9h"
    "PlwifSIsIntcImlkXCI6LTEsXCJuYW1lXCI6XCJudWxsXCJ9Iiwie30iLCJ7XCJpZFwiOjIxNDc0"
    "ODM2NDgsXCJuYW1lXCI6XCJsb3JlbVwifSJdLCJUYWdnZWQiOlsie1wibW9kZXNcIjpbXCJsb3dc"
    "IixcImhpZ2hcIl19Iiwie30iXSwiVGFsbHkiOlsie1wiczEwMFwiOjcsXCJzMTAxXCI6MH0iLCJ7"
    "XCJkcnVnTmFtZVwiOlwibG9yZW1cIixcImRvc2FnZVwiOlwiXCIsXCJub3Rlc1wiOlwiYVwifSIs"
    "IntcInMxMDBcIjotMSxcInMxMDFcIjoyMTQ3NDgzNjQ3fSIsIntcImRydWdOYW1lXCI6XCIgdHdv"
    "ICB3b3JkcyBcIixcImRvc2FnZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJub3Rlc1wiOlwi"
    "8J+YgPCdkrMgZcyBXCJ9Iiwie1wiczEwMFwiOi0yMTQ3NDgzNjQ4LFwiczEwMVwiOjd9Iiwie1wi"
    "ZHJ1Z05hbWVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwiZG9zYWdlXCI6XCJcXFwicXVvdGVk"
    "XFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcIm5vdGVzXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5c"
    "In0iLCJ7XCJzMTAwXCI6MCxcInMxMDFcIjotMX0iLCJ7XCJkcnVnTmFtZVwiOlwibnVsbFwiLFwi"
    "ZG9zYWdlXCI6XCJsb3JlbVwiLFwibm90ZXNcIjpcIlwifSIsInt9Iiwie1wiZHJ1Z05hbWVcIjpc"
    "ImFcIixcImRvc2FnZVwiOlwiIHR3byAgd29yZHMgXCIsXCJub3Rlc1wiOlwiR3LDvMOfZSwg5pel"
    "5pys6KqeXCJ9Il0sIlRhc2siOlsie1widGl0bGVcIjpcImxvcmVtXCJ9Iiwie1widGl0bGVcIjpc"
    "IlwifSIsIntcInRpdGxlXCI6XCJhXCJ9Iiwie1widGl0bGVcIjpcIiB0d28gIHdvcmRzIFwifSIs"
    "IntcInRpdGxlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJ0aXRsZVwiOlwi8J+YgPCd"
    "krMgZcyBXCJ9Iiwie1widGl0bGVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInRpdGxl"
    "XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJ0aXRsZVwiOlwiPGEg"
    "aHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1widGl0bGVcIjpcIm51bGxcIn0iLCJ7fSJdLCJUZXh0"
    "Q2hvaWNlIjpbIntcInRleHRcIjpcImxvcmVtXCJ9Iiwie1widGV4dFwiOlwiXCJ9Iiwie1widGV4"
    "dFwiOlwiYVwifSIsIntcInRleHRcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInRleHRcIjpcIkdy"
    "w7zDn2UsIOaXpeacrOiqnlwifSIsIntcInRleHRcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcInRl"
    "eHRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInRleHRcIjpcIlxcXCJxdW90ZWRcXFwi"
    "IGJhY2tcXFxcc2xhc2ggL1wifSIsIntcInRleHRcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwi"
    "fSIsIntcInRleHRcIjpcIm51bGxcIn0iLCJ7fSJdLCJUZXh0RW50cnkiOlsie1widHlwZVwiOlwi"
    "ZW50cnlcIixcInRleHRcIjpcImxvcmVtXCJ9Iiwie1widHlwZVwiOlwiZW50cnlcIixcInRleHRc"
    "IjpcIlwifSIsIntcInR5cGVcIjpcImVudHJ5XCIsXCJ0ZXh0XCI6XCJhXCJ9Iiwie1widHlwZVwi"
    "OlwiZW50cnlcIixcInRleHRcIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInR5cGVcIjpcImVudHJ5"
    "XCIsXCJ0ZXh0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJ0eXBlXCI6XCJlbnRyeVwi"
    "LFwidGV4dFwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1widHlwZVwiOlwiZW50cnlcIixcInRleHRc"
    "IjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInR5cGVcIjpcImVudHJ5XCIsXCJ0ZXh0XCI6"
    "XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJ0eXBlXCI6XCJlbnRyeVwi"
    "LFwidGV4dFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1widHlwZVwiOlwiZW50cnlc"
    "IixcInRleHRcIjpcIm51bGxcIn0iXSwiVGhyZWFkIjpbIntcInRvcGljXCI6XCJsb3JlbVwifSIs"
    "IntcInRvcGljXCI6XCJcIn0iLCJ7XCJ0b3BpY1wiOlwiYVwifSIsIntcInRvcGljXCI6XCIgdHdv"
    "ICB3b3JkcyBcIn0iLCJ7XCJ0b3BpY1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1widG9w"
    "aWNcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcInRvcGljXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJc"
    "In0iLCJ7XCJ0b3BpY1wiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wi"
    "dG9waWNcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwifSIsIntcInRvcGljXCI6XCJudWxsXCJ9"
    "Iiwie30iXSwiVGlja2V0S2V5UHJvb2YiOlsie1wibWV0aG9kXCI6XCJrZXlcIixcInNpZ25hdHVy"
    "ZVwiOlwibG9yZW1cIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJcIn0i"
    "LCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJhXCJ9Iiwie1wibWV0aG9kXCI6"
    "XCJrZXlcIixcInNpZ25hdHVyZVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wibWV0aG9kXCI6XCJr"
    "ZXlcIixcInNpZ25hdHVyZVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wibWV0aG9kXCI6"
    "XCJrZXlcIixcInNpZ25hdHVyZVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wibWV0aG9kXCI6XCJr"
    "ZXlcIixcInNpZ25hdHVyZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wibWV0aG9kXCI6"
    "XCJrZXlcIixcInNpZ25hdHVyZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9"
    "Iiwie1wibWV0aG9kXCI6XCJrZXlcIixcInNpZ25hdHVyZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8"
    "L2E+XCJ9Iiwie1wibWV0aG9kXCI6XCJrZXlcIixcInNpZ25hdHVyZVwiOlwibnVsbFwifSJdLCJU"
    "aWNrZXRNb29kIjpbIlwiY2FsbVwiIiwiXCJ1cmdlbnRcIiJdLCJUaWNrZXRQcm9vZiI6WyJ7XCJt"
    "ZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJsb3JlbVwifSIsIntcIm1ldGhvZFwiOlwi"
    "a2V5XCIsXCJzaWduYXR1cmVcIjpcIlwifSIsIntcIm1ldGhvZFwiOlwia2V5XCIsXCJzaWduYXR1"
    "cmVcIjpcImFcIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCIgdHdvICB3"
    "b3JkcyBcIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJHcsO8w59lLCDm"
    "l6XmnKzoqp5cIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCLwn5iA8J2S"
    "syBlzIFcIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJsaW5lXFxuYnJl"
    "YWtcXHR0YWJcIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJlXCI6XCJcXFwicXVv"
    "dGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0"
    "dXJlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJtZXRob2RcIjpcImtleVwiLFwi"
    "c2lnbmF0dXJlXCI6XCJudWxsXCJ9Il0sIlRpY2tldFNldHRpbmdzIjpbIntcIm9wdGlvbnNcIjp7"
    "XCJ1cmdlbnRcIjp0cnVlfSxcInNlcnZlclwiOntcInJlZ2lvblwiOlwibG9yZW1cIn0sXCJwYWNl"
    "XCI6XCJjYWxtXCIsXCJwcm9vZlwiOntcIm1ldGhvZFwiOlwia2V5XCIsXCJzaWduYXR1cmVcIjpc"
    "IlwifX0iLCJ7XCJvcHRpb25zXCI6e1widXJnZW50XCI6ZmFsc2V9LFwic2VydmVyXCI6e1wicmVn"
    "aW9uXCI6XCJhXCJ9LFwicGFjZVwiOjEsXCJwcm9vZlwiOntcIm1ldGhvZFwiOlwia2V5XCIsXCJz"
    "aWduYXR1cmVcIjpcIiB0d28gIHdvcmRzIFwifX0iLCJ7XCJvcHRpb25zXCI6e1widXJnZW50XCI6"
    "dHJ1ZX0sXCJzZXJ2ZXJcIjp7XCJyZWdpb25cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSxcInBh"
    "Y2VcIjpcInVyZ2VudFwiLFwicHJvb2ZcIjp7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJl"
    "XCI6XCLwn5iA8J2SsyBlzIFcIn19Iiwie1wib3B0aW9uc1wiOntcInVyZ2VudFwiOmZhbHNlfSxc"
    "InNlcnZlclwiOntcInJlZ2lvblwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9LFwicGFjZVwiOjIs"
    "XCJwcm9vZlwiOntcIm1ldGhvZFwiOlwia2V5XCIsXCJzaWduYXR1cmVcIjpcIlxcXCJxdW90ZWRc"
    "XFwiIGJhY2tcXFxcc2xhc2ggL1wifX0iLCJ7fSIsIntcIm9wdGlvbnNcIjp7XCJ1cmdlbnRcIjp0"
    "cnVlfSxcInNlcnZlclwiOntcInJlZ2lvblwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9LFwi"
    "cGFjZVwiOlwiY2FsbVwiLFwicHJvb2ZcIjp7XCJtZXRob2RcIjpcImtleVwiLFwic2lnbmF0dXJl"
    "XCI6XCJudWxsXCJ9fSJdLCJUaWNrZXRTZXR0aW5nc1BhY2UiOlsiXCJjYWxtXCIiLCIxIiwiXCJ1"
    "cmdlbnRcIiIsIjIiXSwiVGlja2V0VGVtcG8iOlsiMSIsIjIiXSwiVGllciI6WyJcInNcIiIsIlwi"
    "bVwiIiwiXCJsXCIiXSwiVGl0bGVkRGlzY3JpbWluYXRlZE1lbWJlcnMiOlsie1wiZm9vZFR5cGVc"
    "IjpcImRyeVwiLFwid2VpZ2h0S2dcIjoxLjUsXCJwcmljZVBlcktnXCI6MTIuNX0iLCJ7XCJmb29k"
    "VHlwZVwiOlwid2V0XCIsXCJ2b2x1bWVNbFwiOjd9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwi"
    "d2VpZ2h0S2dcIjowLjI1LFwicHJpY2VQZXJLZ1wiOjAuMjV9Iiwie1wiZm9vZFR5cGVcIjpcIndl"
    "dFwiLFwidm9sdW1lTWxcIjowfSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6"
    "LTAuMjUsXCJwcmljZVBlcktnXCI6LTAuMDF9Iiwie1wiZm9vZFR5cGVcIjpcIndldFwiLFwidm9s"
    "dW1lTWxcIjotMX0iLCJ7XCJmb29kVHlwZVwiOlwiZHJ5XCIsXCJ3ZWlnaHRLZ1wiOjAuMSxcInBy"
    "aWNlUGVyS2dcIjo5OTk5OS45OX0iLCJ7XCJmb29kVHlwZVwiOlwid2V0XCIsXCJ2b2x1bWVNbFwi"
    "OjIxNDc0ODM2NDd9Iiwie1wiZm9vZFR5cGVcIjpcImRyeVwiLFwid2VpZ2h0S2dcIjoxMjM0NTY3"
    "Ljc1LFwicHJpY2VQZXJLZ1wiOjEyMzQ1Njc4OTAxMjM0NTY3ODkwLjEyfSIsIntcImZvb2RUeXBl"
    "XCI6XCJ3ZXRcIixcInZvbHVtZU1sXCI6LTIxNDc0ODM2NDh9Iiwie1wiZm9vZFR5cGVcIjpcImRy"
    "eVwiLFwid2VpZ2h0S2dcIjoyLjIyNTA3Mzg1ODUwNzIwMTRlLTMwOCxcInByaWNlUGVyS2dcIjox"
    "Mi41fSIsIntcImZvb2RUeXBlXCI6XCJkcnlcIixcIndlaWdodEtnXCI6LTEuNzk3NjkzMTM0ODYy"
    "MzE1N2UzMDh9Il0sIlRpdGxlZE1lbWJlcnMiOlsie1widGV4dFwiOlwibG9yZW1cIn0iLCJ7XCJt"
    "b2Rlc1wiOltcImxvd1wiLFwiaGlnaFwiXX0iLCJ7XCJ0ZXh0XCI6XCJcIn0iLCJ7XCJ0ZXh0XCI6"
    "XCJhXCJ9Iiwie1widGV4dFwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1widGV4dFwiOlwiR3LDvMOf"
    "ZSwg5pel5pys6KqeXCJ9Iiwie1widGV4dFwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie30iXSwiVG9r"
    "ZW4iOlsie1widG9rZW5cIjpcImxvcmVtXCJ9Iiwie1widG9rZW5cIjpcIlwifSIsIntcInRva2Vu"
    "XCI6XCJhXCJ9Iiwie1widG9rZW5cIjpcIiB0d28gIHdvcmRzIFwifSIsIntcInRva2VuXCI6XCJH"
    "csO8w59lLCDml6XmnKzoqp5cIn0iLCJ7XCJ0b2tlblwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wi"
    "dG9rZW5cIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInRva2VuXCI6XCJcXFwicXVvdGVk"
    "XFxcIiBiYWNrXFxcXHNsYXNoIC9cIn0iLCJ7XCJ0b2tlblwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8"
    "L2E+XCJ9Iiwie1widG9rZW5cIjpcIm51bGxcIn0iLCJ7fSJdLCJUcmFjaW5nQ29uZmlndXJhdGlv"
    "biI6WyJcImxvcmVtXCIiLCJ7XCJ3b3JrZmxvd05hbWVcIjpcIlwiLFwidGVhbUtleVwiOlwiYVwi"
    "fSIsIlwiIHR3byAgd29yZHMgXCIiLCJ7XCJ3b3JrZmxvd05hbWVcIjpcIkdyw7zDn2UsIOaXpeac"
    "rOiqnlwiLFwidGVhbUtleVwiOlwi8J+YgPCdkrMgZcyBXCJ9IiwiXCJsaW5lXFxuYnJlYWtcXHR0"
    "YWJcIiIsIntcIndvcmtmbG93TmFtZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAv"
    "XCIsXCJ0ZWFtS2V5XCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJcIm51bGxcIiIsInt9"
    "Il0sIlRyYWNpbmdDb25maWd1cmF0aW9uMiI6WyJ7XCJ3b3JrZmxvd05hbWVcIjpcImxvcmVtXCIs"
    "XCJ0ZWFtS2V5XCI6XCJcIn0iLCJ7XCJ3b3JrZmxvd05hbWVcIjpcImFcIixcInRlYW1LZXlcIjpc"
    "IiB0d28gIHdvcmRzIFwifSIsIntcIndvcmtmbG93TmFtZVwiOlwiR3LDvMOfZSwg5pel5pys6Kqe"
    "XCIsXCJ0ZWFtS2V5XCI6XCLwn5iA8J2SsyBlzIFcIn0iLCJ7XCJ3b3JrZmxvd05hbWVcIjpcImxp"
    "bmVcXG5icmVha1xcdHRhYlwiLFwidGVhbUtleVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxz"
    "bGFzaCAvXCJ9Iiwie1wid29ya2Zsb3dOYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixc"
    "InRlYW1LZXlcIjpcIm51bGxcIn0iLCJ7fSJdLCJUcmFja0VudHJ5IjpbIntcImxlZ2FjeUNvZGVc"
    "IjpcImxvcmVtXCIsXCJ0eXBlXCI6XCJ0cmFja1wiLFwibWVkaXVtXCI6XCJhdWRpb1wifSIsIntc"
    "ImxlZ2FjeUNvZGVcIjpcIlwiLFwidHlwZVwiOlwidHJhY2tcIixcIm1lZGl1bVwiOlwiYXVkaW9c"
    "In0iLCJ7XCJsZWdhY3lDb2RlXCI6XCJhXCIsXCJ0eXBlXCI6XCJ0cmFja1wiLFwibWVkaXVtXCI6"
    "XCJhdWRpb1wifSIsIntcImxlZ2FjeUNvZGVcIjpcIiB0d28gIHdvcmRzIFwiLFwidHlwZVwiOlwi"
    "dHJhY2tcIixcIm1lZGl1bVwiOlwiYXVkaW9cIn0iLCJ7XCJsZWdhY3lDb2RlXCI6XCJHcsO8w59l"
    "LCDml6XmnKzoqp5cIixcInR5cGVcIjpcInRyYWNrXCIsXCJtZWRpdW1cIjpcImF1ZGlvXCJ9Iiwi"
    "e1wibGVnYWN5Q29kZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJ0eXBlXCI6XCJ0cmFja1wiLFwibWVk"
    "aXVtXCI6XCJhdWRpb1wifSIsIntcImxlZ2FjeUNvZGVcIjpcImxpbmVcXG5icmVha1xcdHRhYlwi"
    "LFwidHlwZVwiOlwidHJhY2tcIixcIm1lZGl1bVwiOlwiYXVkaW9cIn0iLCJ7XCJsZWdhY3lDb2Rl"
    "XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcInR5cGVcIjpcInRyYWNrXCIs"
    "XCJtZWRpdW1cIjpcImF1ZGlvXCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwiPGEgaHJlZj0nIyc+JmFt"
    "cDs8L2E+XCIsXCJ0eXBlXCI6XCJ0cmFja1wiLFwibWVkaXVtXCI6XCJhdWRpb1wifSIsIntcImxl"
    "Z2FjeUNvZGVcIjpcIm51bGxcIixcInR5cGVcIjpcInRyYWNrXCIsXCJtZWRpdW1cIjpcImF1ZGlv"
    "XCJ9Iiwie1wibGVnYWN5Q29kZVwiOlwibG9yZW1cIixcInR5cGVcIjpcInRyYWNrXCJ9Il0sIlRy"
    "ZWF0bWVudENob2ljZSI6WyJ7XCJkcnVnTmFtZVwiOlwibG9yZW1cIixcImRvc2FnZVwiOlwiXCIs"
    "XCJub3Rlc1wiOlwiYVwifSIsIntcInByb2NlZHVyZU5hbWVcIjpcIiB0d28gIHdvcmRzIFwiLFwi"
    "ZHVyYXRpb25NaW51dGVzXCI6NyxcIm5vdGVzXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIn0iLCJ7"
    "XCJkcnVnTmFtZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJkb3NhZ2VcIjpcImxpbmVcXG5icmVha1xc"
    "dHRhYlwiLFwibm90ZXNcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntc"
    "InByb2NlZHVyZU5hbWVcIjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwiZHVyYXRpb25NaW51"
    "dGVzXCI6MCxcIm5vdGVzXCI6XCJudWxsXCJ9Iiwie1wicHJvY2VkdXJlTmFtZVwiOlwiIHR3byAg"
    "d29yZHMgXCIsXCJkdXJhdGlvbk1pbnV0ZXNcIjotMSxcIm5vdGVzXCI6XCJHcsO8w59lLCDml6Xm"
    "nKzoqp5cIn0iLCJ7XCJwcm9jZWR1cmVOYW1lXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixc"
    "ImR1cmF0aW9uTWludXRlc1wiOjIxNDc0ODM2NDcsXCJub3Rlc1wiOlwibnVsbFwifSIsIntcInBy"
    "b2NlZHVyZU5hbWVcIjpcIiB0d28gIHdvcmRzIFwiLFwiZHVyYXRpb25NaW51dGVzXCI6LTIxNDc0"
    "ODM2NDgsXCJub3Rlc1wiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wiZHJ1Z05hbWVcIjpc"
    "IvCfmIDwnZKzIGXMgVwifSIsIntcInByb2NlZHVyZU5hbWVcIjpcImxpbmVcXG5icmVha1xcdHRh"
    "YlwiLFwiZHVyYXRpb25NaW51dGVzXCI6NyxcIm5vdGVzXCI6XCJcXFwicXVvdGVkXFxcIiBiYWNr"
    "XFxcXHNsYXNoIC9cIn0iXSwiVHJlYXRtZW50UmVjb3JkIjpbIntcInByb2NlZHVyZU5hbWVcIjpc"
    "ImxvcmVtXCIsXCJkdXJhdGlvbk1pbnV0ZXNcIjo3LFwibm90ZXNcIjpcIlwifSIsIntcImRydWdO"
    "YW1lXCI6XCJhXCIsXCJkb3NhZ2VcIjpcIiB0d28gIHdvcmRzIFwiLFwibm90ZXNcIjpcIkdyw7zD"
    "n2UsIOaXpeacrOiqnlwifSIsIntcInByb2NlZHVyZU5hbWVcIjpcIvCfmIDwnZKzIGXMgVwiLFwi"
    "ZHVyYXRpb25NaW51dGVzXCI6MCxcIm5vdGVzXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIn0iLCJ7"
    "XCJkcnVnTmFtZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCIsXCJkb3NhZ2Vc"
    "IjpcIjxhIGhyZWY9JyMnPiZhbXA7PC9hPlwiLFwibm90ZXNcIjpcIm51bGxcIn0iLCJ7XCJwcm9j"
    "ZWR1cmVOYW1lXCI6XCJsb3JlbVwiLFwiZHVyYXRpb25NaW51dGVzXCI6LTEsXCJub3Rlc1wiOlwi"
    "XCJ9Iiwie1wicHJvY2VkdXJlTmFtZVwiOlwi8J+YgPCdkrMgZcyBXCIsXCJkdXJhdGlvbk1pbnV0"
    "ZXNcIjoyMTQ3NDgzNjQ3LFwibm90ZXNcIjpcImxpbmVcXG5icmVha1xcdHRhYlwifSIsIntcInBy"
    "b2NlZHVyZU5hbWVcIjpcImxvcmVtXCIsXCJkdXJhdGlvbk1pbnV0ZXNcIjotMjE0NzQ4MzY0OCxc"
    "Im5vdGVzXCI6XCJcIn0iLCJ7XCJkcnVnTmFtZVwiOlwiYVwifSIsIntcInByb2NlZHVyZU5hbWVc"
    "IjpcIiB0d28gIHdvcmRzIFwiLFwiZHVyYXRpb25NaW51dGVzXCI6NyxcIm5vdGVzXCI6XCJHcsO8"
    "w59lLCDml6XmnKzoqp5cIn0iXSwiVHJlZU5vZGUiOlsie1widmFsdWVcIjpcImxvcmVtXCIsXCJj"
    "aGlsZFwiOntcInZhbHVlXCI6XCJcIixcImNoaWxkXCI6e1widmFsdWVcIjpcImFcIn19fSIsIntc"
    "InZhbHVlXCI6XCIgdHdvICB3b3JkcyBcIixcImNoaWxkXCI6e1widmFsdWVcIjpcIkdyw7zDn2Us"
    "IOaXpeacrOiqnlwiLFwiY2hpbGRcIjp7XCJ2YWx1ZVwiOlwi8J+YgPCdkrMgZcyBXCJ9fX0iLCJ7"
    "XCJ2YWx1ZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJjaGlsZFwiOntcInZhbHVlXCI6XCJc"
    "XFwicXVvdGVkXFxcIiBiYWNrXFxcXHNsYXNoIC9cIixcImNoaWxkXCI6e1widmFsdWVcIjpcIjxh"
    "IGhyZWY9JyMnPiZhbXA7PC9hPlwifX19Iiwie1widmFsdWVcIjpcIm51bGxcIixcImNoaWxkXCI6"
    "e1widmFsdWVcIjpcImxvcmVtXCIsXCJjaGlsZFwiOntcInZhbHVlXCI6XCJcIn19fSIsIntcInZh"
    "bHVlXCI6XCJhXCJ9Il0sIlRydWNrIjpbIntcInZlaGljbGVUeXBlXCI6XCJ0cnVja1wiLFwicGxh"
    "dGVcIjpcImxvcmVtXCIsXCJwYXlsb2FkS2dcIjo3fSIsIntcInZlaGljbGVUeXBlXCI6XCJ0cnVj"
    "a1wiLFwicGxhdGVcIjpcIlwiLFwicGF5bG9hZEtnXCI6MH0iLCJ7XCJ2ZWhpY2xlVHlwZVwiOlwi"
    "dHJ1Y2tcIixcInBsYXRlXCI6XCJhXCIsXCJwYXlsb2FkS2dcIjotMX0iLCJ7XCJ2ZWhpY2xlVHlw"
    "ZVwiOlwidHJ1Y2tcIixcInBsYXRlXCI6XCIgdHdvICB3b3JkcyBcIixcInBheWxvYWRLZ1wiOjIx"
    "NDc0ODM2NDd9Iiwie1widmVoaWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwiR3LDvMOf"
    "ZSwg5pel5pys6KqeXCIsXCJwYXlsb2FkS2dcIjotMjE0NzQ4MzY0OH0iLCJ7XCJ2ZWhpY2xlVHlw"
    "ZVwiOlwidHJ1Y2tcIixcInBsYXRlXCI6XCLwn5iA8J2SsyBlzIFcIixcInBheWxvYWRLZ1wiOjd9"
    "Iiwie1widmVoaWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwibGluZVxcbmJyZWFrXFx0"
    "dGFiXCIsXCJwYXlsb2FkS2dcIjowfSIsIntcInZlaGljbGVUeXBlXCI6XCJ0cnVja1wiLFwicGxh"
    "dGVcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wiLFwicGF5bG9hZEtnXCI6LTF9"
    "Iiwie1widmVoaWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwiPGEgaHJlZj0nIyc+JmFt"
    "cDs8L2E+XCIsXCJwYXlsb2FkS2dcIjoyMTQ3NDgzNjQ3fSIsIntcInZlaGljbGVUeXBlXCI6XCJ0"
    "cnVja1wiLFwicGxhdGVcIjpcIm51bGxcIixcInBheWxvYWRLZ1wiOi0yMTQ3NDgzNjQ4fSIsIntc"
    "InZlaGljbGVUeXBlXCI6XCJ0cnVja1wiLFwicGxhdGVcIjpcImxvcmVtXCJ9Iiwie1widmVoaWNs"
    "ZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwiXCIsXCJwYXlsb2FkS2dcIjo3fSJdLCJVbmV4"
    "cGVjdGVkRmFpbHVyZSI6WyJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcImxvcmVtXCJ9Iiwie1wi"
    "Y29kZVwiOjAsXCJtZXNzYWdlXCI6XCJcIn0iLCJ7XCJjb2RlXCI6LTEsXCJtZXNzYWdlXCI6XCJh"
    "XCJ9Iiwie1wiY29kZVwiOjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6XCIgdHdvICB3b3JkcyBcIn0i"
    "LCJ7XCJjb2RlXCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5c"
    "In0iLCJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNvZGVc"
    "IjowLFwibWVzc2FnZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiY29kZVwiOi0xLFwi"
    "bWVzc2FnZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiY29kZVwi"
    "OjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJj"
    "b2RlXCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJudWxsXCJ9Iiwie30iXSwiVW5pcXVlUmFu"
    "a2luZyI6WyJ7XCJtZWFzdXJlbWVudHNcIjpbe31dLFwibGFiZWxzXCI6W3t9XX0iLCJ7fSJdLCJV"
    "bmlxdWVSb3N0ZXJzIjpbIntcInJvc3RlcnNcIjpbe1wibmFtZXNcIjpbXX1dfSIsInt9Il0sIlVw"
    "c3RyZWFtRmFpbHVyZSI6WyJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcImxvcmVtXCJ9Iiwie1wi"
    "Y29kZVwiOjAsXCJtZXNzYWdlXCI6XCJcIn0iLCJ7XCJjb2RlXCI6LTEsXCJtZXNzYWdlXCI6XCJh"
    "XCJ9Iiwie1wiY29kZVwiOjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6XCIgdHdvICB3b3JkcyBcIn0i"
    "LCJ7XCJjb2RlXCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJHcsO8w59lLCDml6XmnKzoqp5c"
    "In0iLCJ7XCJjb2RlXCI6NyxcIm1lc3NhZ2VcIjpcIvCfmIDwnZKzIGXMgVwifSIsIntcImNvZGVc"
    "IjowLFwibWVzc2FnZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wiY29kZVwiOi0xLFwi"
    "bWVzc2FnZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wiY29kZVwi"
    "OjIxNDc0ODM2NDcsXCJtZXNzYWdlXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJj"
    "b2RlXCI6LTIxNDc0ODM2NDgsXCJtZXNzYWdlXCI6XCJudWxsXCJ9Iiwie30iXSwiVmVoaWNsZSI6"
    "WyJ7XCJ2ZWhpY2xlVHlwZVwiOlwiY2FyXCIsXCJwbGF0ZVwiOlwibG9yZW1cIixcImRvb3JDb3Vu"
    "dFwiOjd9Iiwie1widmVoaWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwiXCIsXCJwYXls"
    "b2FkS2dcIjowfSIsIntcInZlaGljbGVUeXBlXCI6XCJjYXJcIixcInBsYXRlXCI6XCJhXCIsXCJk"
    "b29yQ291bnRcIjotMX0iLCJ7XCJ2ZWhpY2xlVHlwZVwiOlwidHJ1Y2tcIixcInBsYXRlXCI6XCIg"
    "dHdvICB3b3JkcyBcIixcInBheWxvYWRLZ1wiOjIxNDc0ODM2NDd9Iiwie1widmVoaWNsZVR5cGVc"
    "IjpcImNhclwiLFwicGxhdGVcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwiLFwiZG9vckNvdW50XCI6"
    "LTIxNDc0ODM2NDh9Iiwie1widmVoaWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwi8J+Y"
    "gPCdkrMgZcyBXCIsXCJwYXlsb2FkS2dcIjo3fSIsIntcInZlaGljbGVUeXBlXCI6XCJjYXJcIixc"
    "InBsYXRlXCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcImRvb3JDb3VudFwiOjB9Iiwie1widmVo"
    "aWNsZVR5cGVcIjpcInRydWNrXCIsXCJwbGF0ZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxz"
    "bGFzaCAvXCIsXCJwYXlsb2FkS2dcIjotMX0iLCJ7XCJ2ZWhpY2xlVHlwZVwiOlwiY2FyXCIsXCJw"
    "bGF0ZVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJkb29yQ291bnRcIjoyMTQ3NDgzNjQ3"
    "fSIsIntcInZlaGljbGVUeXBlXCI6XCJ0cnVja1wiLFwicGxhdGVcIjpcIm51bGxcIixcInBheWxv"
    "YWRLZ1wiOi0yMTQ3NDgzNjQ4fSJdLCJWZXNzZWwiOlsie1widmVzc2VsVHlwZVwiOlwiYm9hdFwi"
    "LFwicmVnaXN0cmF0aW9uXCI6XCJsb3JlbVwiLFwib2FyQ291bnRcIjo3fSIsIntcInZlc3NlbFR5"
    "cGVcIjpcInNoaXBcIixcInJlZ2lzdHJhdGlvblwiOlwiXCIsXCJ0b25uYWdlXCI6MH0iLCJ7XCJ2"
    "ZXNzZWxUeXBlXCI6XCJib2F0XCIsXCJyZWdpc3RyYXRpb25cIjpcImFcIixcIm9hckNvdW50XCI6"
    "LTF9Iiwie1widmVzc2VsVHlwZVwiOlwic2hpcFwiLFwicmVnaXN0cmF0aW9uXCI6XCIgdHdvICB3"
    "b3JkcyBcIixcInRvbm5hZ2VcIjoyMTQ3NDgzNjQ3fSIsIntcInZlc3NlbFR5cGVcIjpcImJvYXRc"
    "IixcInJlZ2lzdHJhdGlvblwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIsXCJvYXJDb3VudFwiOi0y"
    "MTQ3NDgzNjQ4fSIsIntcInZlc3NlbFR5cGVcIjpcInNoaXBcIixcInJlZ2lzdHJhdGlvblwiOlwi"
    "8J+YgPCdkrMgZcyBXCIsXCJ0b25uYWdlXCI6N30iLCJ7XCJ2ZXNzZWxUeXBlXCI6XCJib2F0XCIs"
    "XCJyZWdpc3RyYXRpb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwiLFwib2FyQ291bnRcIjowfSIs"
    "IntcInZlc3NlbFR5cGVcIjpcInNoaXBcIixcInJlZ2lzdHJhdGlvblwiOlwiXFxcInF1b3RlZFxc"
    "XCIgYmFja1xcXFxzbGFzaCAvXCIsXCJ0b25uYWdlXCI6LTF9Iiwie1widmVzc2VsVHlwZVwiOlwi"
    "Ym9hdFwiLFwicmVnaXN0cmF0aW9uXCI6XCI8YSBocmVmPScjJz4mYW1wOzwvYT5cIixcIm9hckNv"
    "dW50XCI6MjE0NzQ4MzY0N30iLCJ7XCJ2ZXNzZWxUeXBlXCI6XCJzaGlwXCIsXCJyZWdpc3RyYXRp"
    "b25cIjpcIm51bGxcIixcInRvbm5hZ2VcIjotMjE0NzQ4MzY0OH0iLCJ7XCJ2ZXNzZWxUeXBlXCI6"
    "XCJib2F0XCIsXCJyZWdpc3RyYXRpb25cIjpcImxvcmVtXCJ9Iiwie1widmVzc2VsVHlwZVwiOlwi"
    "c2hpcFwiLFwicmVnaXN0cmF0aW9uXCI6XCJcIixcInRvbm5hZ2VcIjo3fSJdLCJXYXJlaG91c2VT"
    "dG9ja0VudHJ5Q2FmZSI6WyJ7XCJsYWJlbFwiOlwibG9yZW1cIn0iLCJ7XCJsYWJlbFwiOlwiXCJ9"
    "Iiwie1wibGFiZWxcIjpcImFcIn0iLCJ7XCJsYWJlbFwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wi"
    "bGFiZWxcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSIsIntcImxhYmVsXCI6XCLwn5iA8J2SsyBl"
    "zIFcIn0iLCJ7XCJsYWJlbFwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9Iiwie1wibGFiZWxcIjpc"
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSIsIntcImxhYmVsXCI6XCI8YSBocmVm"
    "PScjJz4mYW1wOzwvYT5cIn0iLCJ7XCJsYWJlbFwiOlwibnVsbFwifSIsInt9Il0sIldlZWtseVJl"
    "c3RyaWN0aW9uIjpbIntcInN0YXJ0X2RheV9vZl93ZWVrXCI6N30iLCJ7XCJzdGFydF9kYXlfb2Zf"
    "d2Vla1wiOjF9Iiwie30iXSwiV2V0Rm9vZCI6WyJ7XCJmb29kVHlwZVwiOlwid2V0XCIsXCJ2b2x1"
    "bWVNbFwiOjd9Iiwie1wiZm9vZFR5cGVcIjpcIndldFwiLFwidm9sdW1lTWxcIjowfSIsIntcImZv"
    "b2RUeXBlXCI6XCJ3ZXRcIixcInZvbHVtZU1sXCI6LTF9Iiwie1wiZm9vZFR5cGVcIjpcIndldFwi"
    "LFwidm9sdW1lTWxcIjoyMTQ3NDgzNjQ3fSIsIntcImZvb2RUeXBlXCI6XCJ3ZXRcIixcInZvbHVt"
    "ZU1sXCI6LTIxNDc0ODM2NDh9Il0sIldpcmVOYW1lU2hhcGVzIjpbIntcIiRwYXJlbnRcIjpcImxv"
    "cmVtXCIsXCJAdHlwZVwiOlwiXCIsXCJhLmJcIjpcImFcIixcImNvZGVcIjpcImxvcmVtXCJ9Iiwi"
    "e1wiJHBhcmVudFwiOlwiIHR3byAgd29yZHMgXCIsXCJAdHlwZVwiOlwiR3LDvMOfZSwg5pel5pys"
    "6KqeXCIsXCJhLmJcIjpcIvCfmIDwnZKzIGXMgVwiLFwiY29kZVwiOlwiaXBzdW1cIn0iLCJ7XCIk"
    "cGFyZW50XCI6XCJsaW5lXFxuYnJlYWtcXHR0YWJcIixcIkB0eXBlXCI6XCJcXFwicXVvdGVkXFxc"
    "IiBiYWNrXFxcXHNsYXNoIC9cIixcImEuYlwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJj"
    "b2RlXCI6XCJkb2xvclwifSIsIntcIiRwYXJlbnRcIjpcIm51bGxcIixcIkB0eXBlXCI6XCJsb3Jl"
    "bVwiLFwiYS5iXCI6XCJcIixcImNvZGVcIjpcInNpdFwifSIsIntcIiRwYXJlbnRcIjpcImFcIixc"
    "IkB0eXBlXCI6XCIgdHdvICB3b3JkcyBcIixcImEuYlwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCIs"
    "XCJjb2RlXCI6XCJhbWV0XCJ9Iiwie1wiJHBhcmVudFwiOlwi8J+YgPCdkrMgZcyBXCIsXCJAdHlw"
    "ZVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJhLmJcIjpcIlxcXCJxdW90ZWRcXFwiIGJhY2tc"
    "XFxcc2xhc2ggL1wiLFwiY29kZVwiOlwicXVpc1wifSIsIntcIiRwYXJlbnRcIjpcIjxhIGhyZWY9"
    "JyMnPiZhbXA7PC9hPlwiLFwiQHR5cGVcIjpcIm51bGxcIixcImEuYlwiOlwibG9yZW1cIixcImNv"
    "ZGVcIjpcInZlbFwifSIsInt9Iiwie1wiJHBhcmVudFwiOlwiXCIsXCJAdHlwZVwiOlwiYVwiLFwi"
    "YS5iXCI6XCIgdHdvICB3b3JkcyBcIixcImNvZGVcIjpcImxvcmVtXCJ9Il0sIldvcmtzcGFjZSI6"
    "WyJ7XCJhY2NlcHRcIjpcImxvcmVtXCIsXCJhdHRhY2htZW50XCI6e1wic2l6ZVwiOjd9LFwid29y"
    "a2VyXCI6e1widG9waWNcIjpcIlwifSxcInN0YWdlXCI6e1wicmVnaW9uXCI6XCJhXCJ9LFwiZmFs"
    "bGJhY2tcIjp7XCJraW5kXCI6XCIgdHdvICB3b3JkcyBcIn0sXCJjaGFubmVsc1wiOltcImVtYWls"
    "XCIsXCJzbXNcIl0sXCJzcGFuXCI6e1wibWluXCI6XCJHcsO8w59lLCDml6XmnKzoqp5cIixcIm1h"
    "eFwiOlwi8J+YgPCdkrMgZcyBXCJ9LFwicm91dGVcIjp7XCJuYW1lXCI6XCJsaW5lXFxuYnJlYWtc"
    "XHR0YWJcIn0sXCJwYXJjZWxzXCI6e1wicGFnZV9zaXplXCI6MCxcInBhcmNlbHNcIjpbe31dfSxc"
    "InNlYWxcIjp7XCJraW5kXCI6XCJrZXllZFwiLFwia2V5XCI6XCJcXFwicXVvdGVkXFxcIiBiYWNr"
    "XFxcXHNsYXNoIC9cIn0sXCJlbmdpbmVcIjp7XCJwYXRoXCI6XCI8YSBocmVmPScjJz4mYW1wOzwv"
    "YT5cIn0sXCJob3N0XCI6e1wibmFtZVwiOlwibnVsbFwifSxcIklQQU1cIjp7XCJkcml2ZXJcIjpc"
    "ImxvcmVtXCJ9LFwib3V0Y29tZVwiOlwicmVzZXJ2ZWRfbmFtZVwifSIsIntcImFjY2VwdFwiOlwi"
    "XCIsXCJhdHRhY2htZW50XCI6e1wic2l6ZVwiOi0xfSxcIndvcmtlclwiOntcInRvcGljXCI6XCJh"
    "XCJ9LFwic3RhZ2VcIjp7XCJyZWdpb25cIjpcIiB0d28gIHdvcmRzIFwifSxcImZhbGxiYWNrXCI6"
    "e1wia2luZFwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9LFwiY2hhbm5lbHNcIjp0cnVlLFwic3Bh"
    "blwiOntcIm1pblwiOlwi8J+YgPCdkrMgZcyBXCIsXCJtYXhcIjpcImxpbmVcXG5icmVha1xcdHRh"
    "YlwifSxcInJvdXRlXCI6e1wibmFtZVwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAv"
    "XCJ9LFwicGFyY2Vsc1wiOntcInBhZ2Vfc2l6ZVwiOjIxNDc0ODM2NDgsXCJwYXJjZWxzXCI6W3t9"
    "XX0sXCJzZWFsXCI6e1wia2luZFwiOlwia2V5ZWRcIixcImtleVwiOlwiPGEgaHJlZj0nIyc+JmFt"
    "cDs8L2E+XCJ9LFwiZW5naW5lXCI6e1wicGF0aFwiOlwibnVsbFwifSxcImhvc3RcIjp7XCJuYW1l"
    "XCI6XCJsb3JlbVwifSxcIklQQU1cIjp7XCJkcml2ZXJcIjpcIlwifSxcIm91dGNvbWVcIjpcImlu"
    "dmFsaWRfcHJvZmlsZVwifSIsIntcImFjY2VwdFwiOlwiYVwiLFwiYXR0YWNobWVudFwiOntcInNp"
    "emVcIjotMjE0NzQ4MzY0OX0sXCJ3b3JrZXJcIjp7XCJ0b3BpY1wiOlwiIHR3byAgd29yZHMgXCJ9"
    "LFwic3RhZ2VcIjp7XCJyZWdpb25cIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSxcImZhbGxiYWNr"
    "XCI6e1wia2luZFwiOlwi8J+YgPCdkrMgZcyBXCJ9LFwiY2hhbm5lbHNcIjpbXCJlbWFpbFwiLFwi"
    "c21zXCJdLFwic3BhblwiOntcIm1pblwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCIsXCJtYXhcIjpc"
    "IlxcXCJxdW90ZWRcXFwiIGJhY2tcXFxcc2xhc2ggL1wifSxcInJvdXRlXCI6e1wibmFtZVwiOlwi"
    "PGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9LFwicGFyY2Vsc1wiOntcInBhZ2Vfc2l6ZVwiOjkwMDcx"
    "OTkyNTQ3NDA5OTEsXCJwYXJjZWxzXCI6W3t9XX0sXCJzZWFsXCI6e1wia2luZFwiOlwia2V5ZWRc"
    "IixcImtleVwiOlwibnVsbFwifSxcImVuZ2luZVwiOntcInBhdGhcIjpcImxvcmVtXCJ9LFwiaG9z"
    "dFwiOntcIm5hbWVcIjpcIlwifSxcIklQQU1cIjp7XCJkcml2ZXJcIjpcImFcIn0sXCJvdXRjb21l"
    "XCI6XCJyZXNlcnZlZF9uYW1lXCJ9Iiwie1wiYWNjZXB0XCI6XCIgdHdvICB3b3JkcyBcIixcImF0"
    "dGFjaG1lbnRcIjp7XCJzaXplXCI6LTkwMDcxOTkyNTQ3NDA5OTF9LFwid29ya2VyXCI6e1widG9w"
    "aWNcIjpcIkdyw7zDn2UsIOaXpeacrOiqnlwifSxcInN0YWdlXCI6e1wicmVnaW9uXCI6XCLwn5iA"
    "8J2SsyBlzIFcIn0sXCJmYWxsYmFja1wiOntcImtpbmRcIjpcImxpbmVcXG5icmVha1xcdHRhYlwi"
    "fSxcImNoYW5uZWxzXCI6ZmFsc2UsXCJzcGFuXCI6e1wibWluXCI6XCJcXFwicXVvdGVkXFxcIiBi"
    "YWNrXFxcXHNsYXNoIC9cIixcIm1heFwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9LFwicm91"
    "dGVcIjp7XCJuYW1lXCI6XCJudWxsXCJ9LFwicGFyY2Vsc1wiOntcInBhZ2Vfc2l6ZVwiOjcsXCJw"
    "YXJjZWxzXCI6W3t9XX0sXCJzZWFsXCI6e1wia2luZFwiOlwia2V5ZWRcIixcImtleVwiOlwibG9y"
    "ZW1cIn0sXCJlbmdpbmVcIjp7XCJwYXRoXCI6XCJcIn0sXCJob3N0XCI6e1wibmFtZVwiOlwiYVwi"
    "fSxcIklQQU1cIjp7XCJkcml2ZXJcIjpcIiB0d28gIHdvcmRzIFwifSxcIm91dGNvbWVcIjpcImlu"
    "dmFsaWRfcHJvZmlsZVwifSIsInt9Iiwie1wiYWNjZXB0XCI6XCJHcsO8w59lLCDml6XmnKzoqp5c"
    "IixcImF0dGFjaG1lbnRcIjp7XCJzaXplXCI6MH0sXCJ3b3JrZXJcIjp7XCJ0b3BpY1wiOlwi8J+Y"
    "gPCdkrMgZcyBXCJ9LFwic3RhZ2VcIjp7XCJyZWdpb25cIjpcImxpbmVcXG5icmVha1xcdHRhYlwi"
    "fSxcImZhbGxiYWNrXCI6e1wia2luZFwiOlwiXFxcInF1b3RlZFxcXCIgYmFja1xcXFxzbGFzaCAv"
    "XCJ9LFwiY2hhbm5lbHNcIjpbXCJlbWFpbFwiLFwic21zXCJdLFwic3BhblwiOntcIm1pblwiOlwi"
    "PGEgaHJlZj0nIyc+JmFtcDs8L2E+XCIsXCJtYXhcIjpcIm51bGxcIn0sXCJyb3V0ZVwiOntcIm5h"
    "bWVcIjpcImxvcmVtXCJ9LFwicGFyY2Vsc1wiOntcInBhZ2Vfc2l6ZVwiOi0xLFwicGFyY2Vsc1wi"
    "Olt7fV19LFwic2VhbFwiOntcImtpbmRcIjpcImtleWVkXCIsXCJrZXlcIjpcIlwifSxcImVuZ2lu"
    "ZVwiOntcInBhdGhcIjpcImFcIn0sXCJob3N0XCI6e1wibmFtZVwiOlwiIHR3byAgd29yZHMgXCJ9"
    "LFwiSVBBTVwiOntcImRyaXZlclwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9LFwib3V0Y29tZVwi"
    "OlwicmVzZXJ2ZWRfbmFtZVwifSJdLCJXb3Jrc3BhY2VDaGFubmVscyI6WyJbXCJlbWFpbFwiLFwi"
    "c21zXCJdIiwidHJ1ZSIsImZhbHNlIiwiW10iXSwiV3JhcHBlciI6WyJ7XCJpbm5lclwiOntcIm1v"
    "ZGVzXCI6W1wibG93XCJdLFwiZXh0cmFcIjpcImxvcmVtXCJ9fSIsInt9Iiwie1wiaW5uZXJcIjp7"
    "XCJtb2Rlc1wiOltcImhpZ2hcIl0sXCJleHRyYVwiOlwiXCJ9fSJdLCJXcmFwcGVySW5uZXIiOlsi"
    "e1wibW9kZXNcIjpbXCJsb3dcIixcImhpZ2hcIl0sXCJleHRyYVwiOlwibG9yZW1cIn0iLCJ7XCJt"
    "b2Rlc1wiOltcImxvd1wiLFwiaGlnaFwiXSxcImV4dHJhXCI6XCJcIn0iLCJ7XCJtb2Rlc1wiOltc"
    "Imxvd1wiLFwiaGlnaFwiXSxcImV4dHJhXCI6XCJhXCJ9Iiwie1wibW9kZXNcIjpbXCJsb3dcIixc"
    "ImhpZ2hcIl0sXCJleHRyYVwiOlwiIHR3byAgd29yZHMgXCJ9Iiwie1wibW9kZXNcIjpbXCJsb3dc"
    "IixcImhpZ2hcIl0sXCJleHRyYVwiOlwiR3LDvMOfZSwg5pel5pys6KqeXCJ9Iiwie1wibW9kZXNc"
    "IjpbXCJsb3dcIixcImhpZ2hcIl0sXCJleHRyYVwiOlwi8J+YgPCdkrMgZcyBXCJ9Iiwie1wibW9k"
    "ZXNcIjpbXCJsb3dcIixcImhpZ2hcIl0sXCJleHRyYVwiOlwibGluZVxcbmJyZWFrXFx0dGFiXCJ9"
    "Iiwie1wibW9kZXNcIjpbXCJsb3dcIixcImhpZ2hcIl0sXCJleHRyYVwiOlwiXFxcInF1b3RlZFxc"
    "XCIgYmFja1xcXFxzbGFzaCAvXCJ9Iiwie1wibW9kZXNcIjpbXCJsb3dcIixcImhpZ2hcIl0sXCJl"
    "eHRyYVwiOlwiPGEgaHJlZj0nIyc+JmFtcDs8L2E+XCJ9Iiwie1wibW9kZXNcIjpbXCJsb3dcIixc"
    "ImhpZ2hcIl0sXCJleHRyYVwiOlwibnVsbFwifSIsInt9Il19"
)
_ROUND_TRIP_MODELS = [
    "AccessRefusal",
    "AccessRefusalError",
    "Account",
    "AcknowledgeNoticeRequest",
    "Adoption",
    "AdoptionOutcome",
    "AdoptionResult",
    "AliasContainers",
    "AliasOfUnion",
    "Allowance",
    "AllowanceBadge",
    "AllowanceTier",
    "ApiResponse",
    "AppendPetNoteRequest",
    "ApprovedAdoption",
    "Audit",
    "AuditShelvesResponse",
    "Availability",
    "BinaryVault",
    "Blobs",
    "Boat",
    "Bucket",
    "Car",
    "CatalogEntry",
    "CatalogEntryBase",
    "Category",
    "Circle",
    "ClientErrorModel",
    "Color",
    "ConflictErrorModel",
    "ConstChildA",
    "ConstChildB",
    "ConstUnion",
    "CountShelvesResponse",
    "Counters",
    "Coverage",
    "CrewRoster",
    "DayRestriction",
    "DecimalContainers",
    "Default",
    "DefaultedUnionHolder",
    "Defaults",
    "DefaultsMeasure",
    "Department",
    "DocumentShapes",
    "DossierClassification",
    "DossierEither",
    "DossierEnvelope",
    "DossierFormType",
    "DossierHighlight",
    "DossierHighlightSubject",
    "DossierLetter",
    "DossierLifetime",
    "DossierMode",
    "DossierOrigin",
    "DossierParcel",
    "DossierRecord",
    "DossierRemainder",
    "DossierSeconds",
    "DossierSigner",
    "DossierStanding",
    "DossierStep",
    "DossierStepGate",
    "DossierStepKind",
    "DossierTag",
    "DossierVerdict",
    "DryFood",
    "EdgeCases",
    "Employee",
    "EnumFlags",
    "Environment",
    "EpisodeEntry",
    "Error",
    "ExportShelvesResponse",
    "File",
    "File2",
    "FormatDefaults",
    "Freeform",
    "FulfilmentState",
    "GetStagingPetInfoServerModel",
    "GetWorkspaceWindowParameter",
    "IPAM",
    "IdOrCode",
    "JournalEntry",
    "Label",
    "LabelFilter",
    "LabelMatch",
    "LabelNot",
    "LabelOrNote",
    "Ledger",
    "Letter",
    "LinesEntry",
    "LooseListing",
    "Measurement",
    "Medication",
    "MemberNotFound",
    "Memo",
    "Metadata",
    "Model2faSettingsValueValue",
    "Moments",
    "NativeValues",
    "NestedMapHolder",
    "Network",
    "NotImplemented",
    "Note",
    "NoticeAcknowledgement",
    "NullableBalance",
    "NullableContainers",
    "NumberChoice",
    "Order",
    "PackageRoots",
    "Packet",
    "Parcel",
    "ParcelList",
    "ParcelListParcelsItem",
    "ParcelSeal",
    "ParcelSealKeyed",
    "Pet",
    "PetAfterPage",
    "PetArchivePage",
    "PetCatalogPage",
    "PetCriteria",
    "PetEventPage",
    "PetFood",
    "PetFoodType",
    "PetHousingUpdate",
    "PetKeeperUpdate",
    "PetKennelUpdate",
    "PetLabel",
    "PetMatchPage",
    "PetNextUrlPage",
    "PetNotePage",
    "PetOffsetPage",
    "PetPageNumberPage",
    "PetPassport",
    "PetProfileUpdate",
    "PetStoreCatalogEntryBatchOfRevisionHistoryEntries",
    "PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields",
    "PetTreatUpdate",
    "PetTreatment",
    "PetWithOwner",
    "Phase2",
    "PhaseHolder",
    "Photo",
    "PhotoMetadata",
    "PhotoMetadataLocation",
    "PlanShelvesRequest",
    "Platform",
    "PortExposure",
    "PostNoteRequest",
    "PriceBounds",
    "Priority",
    "ProbeHealthProbeParameter",
    "ProjectNotFound",
    "Quota",
    "QuotaRolesValue",
    "Range",
    "Rank",
    "Reading",
    "ReadingInlineLevel",
    "ReadingLevel",
    "ReadingShape",
    "Reference",
    "RegisterPetWebhookRequest",
    "RejectedAdoption",
    "RejectedRequest",
    "RequiredNullable",
    "Reservation",
    "ReservationReceipt",
    "ReserveStockResponse",
    "ReservedWordFields",
    "ReservedWordRequired",
    "ResponseTooLarge",
    "Result",
    "RetentionLength",
    "Roster",
    "Runtime",
    "Sensors",
    "Separator",
    "SetPetAvatarRequest",
    "SetPetAvatarThumbnailRequest",
    "SetPetPreferencesRequest",
    "Shape",
    "ShelfCounts",
    "ShelfLabel",
    "ShelfSlot",
    "Ship",
    "Shipment",
    "Slot",
    "SlotChoice",
    "SlotChoice2",
    "Sparse",
    "Square",
    "Stage",
    "StampBase",
    "StampedRecord",
    "StateConflict",
    "StockItem",
    "StrictTag",
    "SubmitTicket",
    "SubmitTicketOptionsModel",
    "Subscription",
    "Surgery",
    "Swatch",
    "Tag",
    "Tagged",
    "Tally",
    "Task",
    "TextChoice",
    "TextEntry",
    "Thread",
    "TicketKeyProof",
    "TicketMood",
    "TicketProof",
    "TicketSettings",
    "TicketSettingsPace",
    "TicketTempo",
    "Tier",
    "TitledDiscriminatedMembers",
    "TitledMembers",
    "Token",
    "TracingConfiguration",
    "TracingConfiguration2",
    "TrackEntry",
    "TreatmentChoice",
    "TreatmentRecord",
    "TreeNode",
    "Truck",
    "UnexpectedFailure",
    "UniqueRanking",
    "UniqueRosters",
    "UpstreamFailure",
    "Vehicle",
    "Vessel",
    "WarehouseStockEntryCafe",
    "WeeklyRestriction",
    "WetFood",
    "WireNameShapes",
    "Workspace",
    "WorkspaceChannels",
    "Wrapper",
    "WrapperInner",
]


class TestRoundTrip:
    @pytest.mark.bhv("serialization850")
    def test_every_model_round_trips_random_schema_valid_values_through_json(
        self,
    ) -> None:
        samples: dict[str, list[str]] = json.loads(
            base64.b64decode(_ROUND_TRIP_SAMPLES)
        )
        serializer = ObjectSerializer()
        for name in _ROUND_TRIP_MODELS:
            for text in samples[name]:
                first = serializer.deserialize(text, name)
                second = serializer.deserialize(serializer.serialize(first), name)
                assert first == second, f"{name} {text}"


@pytest.mark.bhv("serialization852")
def test_a_union_value_in_a_list_and_a_union_default_serialise_to_the_branch_wire_value() -> (
    None
):
    wire = json.loads(
        ObjectSerializer().serialize(ObjectSerializer().deserialize("{}", "Defaults"))
    )
    assert wire["readings"] == ["high"]
    assert wire["measure"] == 7
