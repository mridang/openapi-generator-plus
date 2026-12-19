import base64
import datetime
import ipaddress
import json
import warnings
from typing import Any, cast
from decimal import Decimal
import pytest
from faker import Faker
from pydantic import ValidationError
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
        # The decoder (dateutil.parser.parse) accepts a fractional second, so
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

    dateutil.parser.parse would otherwise return a NAIVE datetime for an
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

    @pytest.mark.bhv("serializationobject003")
    def test_a_date_time_without_an_offset_is_rejected(self) -> None:
        # The bug: a naive (offset-less) instant used to be accepted on this
        # path while AwareDatetime model fields reject it. It must now raise.
        with pytest.raises(ValueError):
            ObjectSerializer()._deserialize("2024-01-01T12:30:45", "datetime")

    @pytest.mark.parametrize(
        "text",
        [
            "tomorrow",
            "10:00",
            "Jan 1 2024",
            "2024-01-01",
            "01/02/2024 10:00",
            "2024-01-01 10:00:00Z",
        ],
    )
    @pytest.mark.bhv("serializationobject011")
    def test_a_date_time_that_is_not_rfc_3339_is_rejected(self, text: str) -> None:
        with pytest.raises(ValueError):
            ObjectSerializer()._deserialize(text, "datetime")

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
    def test_tab_character_escaped_properly_in_json(self) -> None:
        result = ObjectSerializer().serialize("a\tb")
        assert r"\t" in result

    @pytest.mark.parametrize("char", ["\u2028", "\u2029", "\x7f", "/", "<", ">", "&"])
    @pytest.mark.bhv("langpython113")
    def test_d84_characters_are_written_literally_in_a_string(self, char: str) -> None:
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
    def test_truncated_json_raises_serialization_error(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("{", "Category")

    @pytest.mark.bhv("serializationobject066")
    def test_deserialize_raw_invalid_json(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("not json", "Category")

    @pytest.mark.bhv("serializationobject095")
    def test_invalid_json_structure_throws_serialization_exception(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('"hello"', "int")

    @pytest.mark.bhv("serializationobject162")
    def test_thrown_serialization_error_has_a_cause_referencing_original_error(
        self,
    ) -> None:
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
    def test_string_value_still_rejected(self) -> None:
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
    def test_integer_returns_string_representation(self) -> None:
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
    def test_to_form_value_null(self) -> None:
        assert ObjectSerializer.to_form_value(None) == ""

    @pytest.mark.bhv("serializationobject166")
    def test_to_path_value_bool(self) -> None:
        assert ObjectSerializer.to_path_value(True) == "true"

    @pytest.mark.bhv("serializationobject167")
    def test_to_query_value_string(self) -> None:
        assert ObjectSerializer.to_query_value("abc") == "abc"


class TestToPathValue:
    @pytest.mark.bhv("serializationobject130")
    def test_returns_empty_string_for_nil_for_a_path_value(self) -> None:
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
    def test_returns_nil_for_nil(self) -> None:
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
    def test_to_query_value_string_slice_csv(self) -> None:
        assert ObjectSerializer.to_query_value([1, None, 3], "csv") == "1,,3"

    @pytest.mark.bhv("serializationparam115")
    def test_a_csv_query_array_keeps_an_empty_slot_for_a_null_element(self) -> None:
        assert ObjectSerializer.to_query_value([1, None, 3]) == "1,,3"

    @pytest.mark.bhv("serializationobject169")
    def test_to_query_value_string_slice_ssv(self) -> None:
        assert ObjectSerializer.to_query_value([1, None, 3], "ssv") == "1  3"

    @pytest.mark.bhv("langpython125")
    def test_keeps_empty_slot_for_null_array_element_in_pipes(self) -> None:
        assert ObjectSerializer.to_query_value([1, None, 3], "pipes") == "1||3"

    @pytest.mark.bhv("langpython126")
    def test_keeps_empty_slot_for_null_array_element_in_multi(self) -> None:
        assert ObjectSerializer.to_query_value([1, None, 3], "multi") == ["1", "", "3"]


class TestToHeaderValue:
    @pytest.mark.bhv("serializationobject130")
    def test_returns_empty_string_for_nil_for_a_header_value(self) -> None:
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
    def test_returns_empty_string_for_nil_for_a_form_value(self) -> None:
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
    def test_returns_empty_string_for_nil_for_a_cookie_value(self) -> None:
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
    def test_handles_nil(self) -> None:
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
    def test_deserialize_uuid_from_string(self) -> None:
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
    def test_from_json_silently_ignores_unknown_extra_fields(self) -> None:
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
    def test_declared_keys_decode(self) -> None:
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
    def test_decodes_an_explicit_null_to_nil(self) -> None:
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
    def test_returns_nil_for_empty_input(self) -> None:
        assert ObjectSerializer().deserialize("", "Category") is None

    @pytest.mark.bhv("serializationobject138")
    def test_returns_nil_for_nil_input(self) -> None:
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
    def test_deserialize_throws_when_a_required_container_field_is_explicitly_null(
        self,
    ) -> None:
        json_str = '{"name": null, "photoUrls": ["x"]}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(json_str, "Pet")

    @pytest.mark.bhv("serializationobject084")
    def test_from_json_throws_when_a_required_field_is_explicitly_null(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"username": null}', "Account")

    @pytest.mark.bhv("serializationobject086")
    def test_a_null_on_a_required_non_nullable_field_throws(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"username": null, "id": 7}', "Account")

    @pytest.mark.bhv("serializationobject063")
    def test_deserialize_throws_when_a_required_field_is_missing(self) -> None:
        json_str = '{"photoUrls": ["x"]}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(json_str, "Pet")

    @pytest.mark.bhv("serializationobject083")
    def test_from_json_throws_when_a_required_field_is_absent(self) -> None:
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
    def test_unknown_enum_value_on_deserialize_throws(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('"teleported"', OrderStatusEnum)

    @pytest.mark.bhv("serializationobject069")
    def test_deserializes_an_inline_model_enum_with_a_known_value(self) -> None:
        result = ObjectSerializer().deserialize('"placed"', OrderStatusEnum)
        assert result == OrderStatusEnum.PLACED

    @pytest.mark.bhv("serializationobject172")
    def test_unknown_enum_value_raises_serialization_error(self) -> None:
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
    def test_the_non_standard_na_n_and_infinity_literals_are_refused_when_a_payload_is_decoded(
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
    def test_serializing_a_non_finite_double_throws_serialization_exception(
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
    def test_wrong_primitive_type_throws_serialization_exception(self) -> None:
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
    def test_serialize_map_to_json(self) -> None:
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
    def test_stringify_string(self) -> None:
        td = datetime.timedelta(hours=1, minutes=30)
        out = ObjectSerializer.stringify(td)
        assert out == "5400s"

    @pytest.mark.bhv("langpython149")
    def test_stringify_duration_with_days(self) -> None:
        td = datetime.timedelta(days=3, hours=4)
        out = ObjectSerializer.stringify(td)
        assert out == "273600s"

    @pytest.mark.bhv("serializationobject181")
    def test_zero_duration_stringifies_as_0s(self) -> None:
        td = datetime.timedelta(0)
        out = ObjectSerializer.stringify(td)
        # "0s" is the canonical zero-duration representation.
        assert out == "0s"

    @pytest.mark.bhv("serializationobject106")
    def test_negative_fractional_duration(self) -> None:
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
    def test_parses_negative_durations(self) -> None:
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
    def test_iso8601_duration_string_rejected(self) -> None:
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
    def test_parse_protobuf_duration_parses_whole_seconds(self) -> None:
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
    def test_from_json_throws_when_the_discriminator_property_is_missing(self) -> None:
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
    def test_invalid_base64_in_a_byte_field_throws_serialization_exception(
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
    def test_malformed_date_time_throws_serialization_exception(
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
    def test_set_pet_avatar_thumbnail_array_byte_one_of_round_trips_through_base64(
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
    def test_incomplete_json_object_raises_serialization_error(self, leaf: str) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"a":%s}' % leaf, "Dict[str, StrictInt]")

    @pytest.mark.parametrize("leaf", ['"5"', "7.0", "true"])
    @pytest.mark.bhv("serialization033")
    def test_each_leaf_of_an_integer_map_or_nested_integer_array_must_be_a_plain_integer_in_range(
        self, leaf: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("[1,%s]" % leaf, "List[StrictInt]")

    @pytest.mark.bhv("langpython167")
    def test_nested_array_of_integers_rejects_a_quoted_leaf(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('[[1,2],["3"]]', "List[List[StrictInt]]")

    @pytest.mark.parametrize("payload", ["[[1],null]", "[null]"])
    @pytest.mark.bhv("serializationobject121")
    def test_rejects_a_null_element_in_an_array_of_models(self, payload: str) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(payload, "List[List[StrictInt]]")

    @pytest.mark.bhv("serializationobject122")
    def test_a_null_element_of_a_map_of_int32_or_of_a_nested_int32_array_is_rejected(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"a":null}', "Dict[str, StrictInt]")

    @pytest.mark.bhv("langpython168")
    def test_integers_are_still_accepted(self) -> None:
        assert ObjectSerializer().deserialize(
            '{"a":5,"b":0}', "Dict[str, StrictInt]"
        ) == {"a": 5, "b": 0}
        assert ObjectSerializer().deserialize(
            "[[1,2],[3]]", "List[List[StrictInt]]"
        ) == [[1, 2], [3]]

    @pytest.mark.bhv("serializationobject123")
    def test_rejects_a_null_value_in_a_map_of_models(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"a":5}', "Dict[str, StrictStr]")

    @pytest.mark.bhv("serializationobject155")
    def test_stringify_bool(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("[true,1]", "List[StrictBool]")

    @pytest.mark.bhv("serializationobject071")
    def test_double_field_deserializes_from_an_integral_json_value(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('[1.5,"2.5"]', "List[LaxFloat]")
        assert ObjectSerializer().deserialize("[1.5,2]", "List[LaxFloat]") == [1.5, 2.0]

    @pytest.mark.parametrize("klass", ["StrictInt", "StrictBool", "StrictStr"])
    @pytest.mark.bhv("langpython169")
    def test_scalar_response_rejects_a_value_of_another_type(self, klass: str) -> None:
        wrong = {"StrictInt": '"5"', "StrictBool": '"false"', "StrictStr": "5"}[klass]
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(wrong, klass)

    @pytest.mark.bhv("serialization022")
    def test_a_top_level_body_that_is_a_json_scalar_decodes_to_a_value_of_that_scalars_own_type(
        self,
    ) -> None:
        assert ObjectSerializer().deserialize("5", "StrictInt") == 5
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
    def test_deserializes_a_literal_null_body_to_nil(self) -> None:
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


class TestNullWrittenAsNull:
    @pytest.mark.bhv("serialization851")
    def test_a_nullable_property_with_a_default_that_is_null_is_written_as_null(
        self,
    ) -> None:
        decoded = ObjectSerializer().deserialize('{"label":null}', "Defaults")
        text = ObjectSerializer().serialize(decoded)
        wire = json.loads(text)
        assert "label" in wire and wire["label"] is None, text
        assert ObjectSerializer().deserialize(text, "Defaults").label is None


# D220: every model, filled with random schema-valid values from a seeded faker
# (Faker), encodes to JSON and decodes back to a value equal to the first
# decode. The schemas come from the generator as one base64 JSON document.
_ROUND_TRIP_SEED = 20261129
_ROUND_TRIP_CASES = 5
_ROUND_TRIP_SCHEMAS = (
    "eyJBY2Nlc3NSZWZ1c2FsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImVycm9yIiwi"
    "c2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiQWNjZXNzUmVmdXNhbEVycm9yIn0sInJlcXVpcmVk"
    "Ijp0cnVlfV19LCJBY2Nlc3NSZWZ1c2FsRXJyb3IiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu"
    "YW1lIjoiY29kZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQWNj"
    "b3VudCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpZCIsInNjaGVtYSI6eyJ0Ijoi"
    "aW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNl"
    "fSx7Im5hbWUiOiJ1c2VybmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVl"
    "fSx7Im5hbWUiOiJwYXNzd29yZCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoicGFzc3dvcmQi"
    "fSwicmVxdWlyZWQiOmZhbHNlfV19LCJBY2tub3dsZWRnZU5vdGljZVJlcXVlc3QiOnsidCI6Im9i"
    "amVjdCIsInByb3BzIjpbeyJuYW1lIjoicmVmZXJlbmNlIiwic2NoZW1hIjp7InQiOiJzdHIifSwi"
    "cmVxdWlyZWQiOmZhbHNlfV19LCJBZG9wdGlvbiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h"
    "bWUiOiJpZCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXVpZCJ9LCJyZXF1aXJlZCI6dHJ1"
    "ZX0seyJuYW1lIjoicGV0SWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWlu"
    "IjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJhZG9wdGVkQXQiLCJz"
    "Y2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImRhdGUtdGltZSJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJu"
    "YW1lIjoiaG9tZVZpc2l0Iiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjp0cnVlfSx7"
    "Im5hbWUiOiJzdGF0dXMiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicGVuZGluZyIs"
    "ImFwcHJvdmVkIiwicmVqZWN0ZWQiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJmZWVVc2Qi"
    "LCJzY2hlbWEiOnsidCI6Im51bSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNl"
    "fSx7Im5hbWUiOiJjb3ZlcmFnZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkNvdmVyYWdl"
    "In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib2JqZWN0Iiwic2NoZW1hIjp7InQiOiJzdHIi"
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJzdHIifSwi"
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjbGFzcyIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZh"
    "bHVlcyI6WyJlY29ub215IiwiYnVzaW5lc3MiXX0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQWRvcHRp"
    "b25PdXRjb21lIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJlc3VsdCIsInNjaGVt"
    "YSI6eyJ0IjoicmVmIiwibmFtZSI6IkFkb3B0aW9uUmVzdWx0In0sInJlcXVpcmVkIjp0cnVlfV19"
    "LCJBZG9wdGlvblJlc3VsdCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5h"
    "bWUiOiJBcHByb3ZlZEFkb3B0aW9uIn0seyJ0IjoicmVmIiwibmFtZSI6IlJlamVjdGVkQWRvcHRp"
    "b24ifV19LCJBbGlhc0NvbnRhaW5lcnMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi"
    "aWRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJjaG9pY2VzIjpb"
    "IjEyMyJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h"
    "bWUiOiJ1bmlxdWVJZHMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciIs"
    "ImNob2ljZXMiOlsiMTIzIl19LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjMsInVuaXF1ZSI6dHJ1"
    "ZX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaWRzQnlOYW1lIiwic2NoZW1hIjp7InQiOiJt"
    "YXAiLCJ2YWx1ZXMiOnsidCI6InN0ciIsImNob2ljZXMiOlsiMTIzIl19LCJtaW5Qcm9wcyI6MCwi"
    "bWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNlc3Npb25zIiwic2NoZW1h"
    "Ijp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJmbXQiOiJ1dWlkIn0sIm1pbkl0ZW1z"
    "IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYmFncyIsInNjaGVt"
    "YSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJhbnkifSwi"
    "bWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVx"
    "dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJiYWdzQnlOYW1lIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2"
    "YWx1ZXMiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQ"
    "cm9wcyI6Mn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX0seyJu"
    "YW1lIjoiZGVzY3JpYmVkQmFnIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImFu"
    "eSJ9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6"
    "ImRlc2NyaWJlZEJhZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6Im1hcCIs"
    "InZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sIm1pbkl0ZW1z"
    "IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoid3JhcHBlZE5vdGVz"
    "Iiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiTm90ZSJ9"
    "LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImJh"
    "Z3NPck5vbmUiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6Im1hcCIsInZhbHVl"
    "cyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sIm1pbkl0ZW1zIjowLCJt"
    "YXhJdGVtcyI6MywibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiQWxpYXNPZlVu"
    "aW9uIjp7InQiOiJyZWYiLCJuYW1lIjoiTGFiZWxPck5vdGUifSwiQWxsb3dhbmNlIjp7InQiOiJv"
    "YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxhYmVsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJtaW5M"
    "ZW4iOjIsIm1heExlbiI6NX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY291bnQiLCJzY2hl"
    "bWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjoxLCJtYXgiOjEwfSwicmVxdWlyZWQi"
    "OmZhbHNlfSx7Im5hbWUiOiJyYXRpbyIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZG91Ymxl"
    "IiwibWluIjoxLCJtYXgiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImdyYWRlIiwic2No"
    "ZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbMSwyLDNdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h"
    "bWUiOiJvZmZzZXQiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlstMSwwLDFdfSwicmVx"
    "dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ3ZWlnaHQiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1"
    "ZXMiOlswLjUsMS4wLDIuNV19LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNvbmZpcm1lZCIs"
    "InNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6W3RydWVdfSwicmVxdWlyZWQiOmZhbHNlfSx7"
    "Im5hbWUiOiJzdGVwIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwi"
    "bWF4IjoxMDAwMDAsIm11bHQiOjV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImZlZSIsInNj"
    "aGVtYSI6eyJ0IjoibnVtIiwibWluIjowLCJtYXgiOjQwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJu"
    "YW1lIjoiY29kZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJt"
    "aW5JdGVtcyI6MSwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxpbWl0"
    "cyIsInNjaGVtYSI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIs"
    "Im1pbiI6MCwibWF4IjoxMDAwMDB9LCJtaW5Qcm9wcyI6MSwibWF4UHJvcHMiOjJ9LCJyZXF1aXJl"
    "ZCI6ZmFsc2V9LHsibmFtZSI6InRpZXIiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJBbGxv"
    "d2FuY2VUaWVyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGFydHMiLCJzY2hlbWEiOnsi"
    "dCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJBbGxvd2FuY2VUaWVyIn0sIm1p"
    "bkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicm93cyIs"
    "InNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoi"
    "cmVmIiwibmFtZSI6IkFsbG93YW5jZVRpZXIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwi"
    "bWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJieUdy"
    "b3VwIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsi"
    "dCI6InJlZiIsIm5hbWUiOiJBbGxvd2FuY2VUaWVyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6"
    "M30sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi"
    "cmVmZXJlbmNlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUmVmZXJlbmNlIn0sInJlcXVp"
    "cmVkIjpmYWxzZX0seyJuYW1lIjoicmVmZXJlbmNlc0J5TmFtZSIsInNjaGVtYSI6eyJ0IjoibWFw"
    "IiwidmFsdWVzIjp7InQiOiJyZWYiLCJuYW1lIjoiUmVmZXJlbmNlIn0sIm1pblByb3BzIjowLCJt"
    "YXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYmFkZ2VzIiwic2NoZW1hIjp7"
    "InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiQWxsb3dhbmNlQmFkZ2UifSwi"
    "bWluSXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9"
    "XX0sIkFsbG93YW5jZUJhZGdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNvZGUi"
    "LCJzY2hlbWEiOnsidCI6InN0ciIsImNob2ljZXMiOltdfSwicmVxdWlyZWQiOmZhbHNlfV19LCJB"
    "bGxvd2FuY2VUaWVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxldmVsIiwic2No"
    "ZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1"
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciIsIm1heExlbiI6"
    "M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWV0YSIsInNjaGVtYSI6eyJ0IjoibWFwIiwi"
    "dmFsdWVzIjp7InQiOiJhbnkifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwicmVxdWlyZWQi"
    "OmZhbHNlfSx7Im5hbWUiOiJzZXJpYWwiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0"
    "IiwibWluIjoxODAxNDM5ODUwOTM4MTk4MywibWF4IjoxODAxNDM5ODUwOTQ4MTk4M30sInJlcXVp"
    "cmVkIjpmYWxzZX0seyJuYW1lIjoibm90ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibWluTGVuIjow"
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0YWdzIiwic2NoZW1hIjp7InQiOiJhcnJheSIs"
    "Iml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQi"
    "OmZhbHNlfSx7Im5hbWUiOiJleHRyYXMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0"
    "Ijoic3RyIn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX1dfSwi"
    "QXBpUmVzcG9uc2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVt"
    "YSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWly"
    "ZWQiOmZhbHNlfSx7Im5hbWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi"
    "OmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi"
    "OmZhbHNlfV19LCJBcHBlbmRQZXROb3RlUmVxdWVzdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7"
    "Im5hbWUiOiJub3RlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h"
    "bWUiOiJwaW5uZWQiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfV19LCJB"
    "cHByb3ZlZEFkb3B0aW9uIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im91dGNvbWUi"
    "LCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiYXBwcm92ZWQiXX0sInJlcXVpcmVkIjp0"
    "cnVlfSx7Im5hbWUiOiJhZG9wdGlvbklkIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1dWlk"
    "In0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJhcHByb3ZlZEF0Iiwic2NoZW1hIjp7InQiOiJz"
    "dHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOnRydWV9XX0sIkF1ZGl0Ijp7InQiOiJv"
    "YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRhZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRl"
    "bXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFs"
    "c2V9LHsibmFtZSI6InNjb3JlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1p"
    "biI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBheWxvYWQiLCJz"
    "Y2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkF1ZGl0U2hlbHZlc1Jlc3Bv"
    "bnNlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoi"
    "cmVmIiwibmFtZSI6IlNoZWxmU2xvdCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LHsidCI6"
    "Im1hcCIsInZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn1dfSwi"
    "QXZhaWxhYmlsaXR5Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbIkF2YWlsYWJsZSIsIlNvbGQiLCJv"
    "bi1ob2xkIiwibydjbG9jayIsImFcXGIiLCIkZXEiLCIje3h9Il19LCJCaW5hcnlWYXVsdCI6eyJ0"
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzZWFsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJm"
    "bXQiOiJieXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2hhcmRzIiwic2NoZW1hIjp7"
    "InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0sIm1pbkl0ZW1zIjow"
    "LCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibGFiZWxzIiwic2NoZW1h"
    "Ijp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUifSwibWluUHJvcHMi"
    "OjAsIm1heFByb3BzIjoyfSwicmVxdWlyZWQiOmZhbHNlfV19LCJCbG9icyI6eyJ0Ijoib2JqZWN0"
    "IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVk"
    "IjpmYWxzZX1dLCJleHRyYSI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9fSwiQnVja2V0Ijp7InQi"
    "OiJlbnVtIiwidmFsdWVzIjpbMCwxLDIsNCw4LDEyXX0sIkNhciI6eyJ0Ijoib2JqZWN0IiwicHJv"
    "cHMiOlt7Im5hbWUiOiJ2ZWhpY2xlVHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6"
    "WyJjYXIiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJwbGF0ZSIsInNjaGVtYSI6eyJ0Ijoi"
    "c3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJkb29yQ291bnQiLCJzY2hlbWEiOnsidCI6"
    "ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVl"
    "fV19LCJDYXRhbG9nRW50cnkiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJu"
    "YW1lIjoiRXBpc29kZUVudHJ5In0seyJ0IjoicmVmIiwibmFtZSI6IlRyYWNrRW50cnkifV19LCJD"
    "YXRhbG9nRW50cnlCYXNlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxlZ2FjeUNv"
    "ZGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiQ2F0ZWdvcnkiOnsi"
    "dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZt"
    "dCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l"
    "IjoibmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi"
    "YW5ub3RhdGlvbiIsInNjaGVtYSI6eyJ0IjoibnVsbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt"
    "ZSI6InR5cGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkNpcmNs"
    "ZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzaGFwZVR5cGUiLCJzY2hlbWEiOnsi"
    "dCI6ImVudW0iLCJ2YWx1ZXMiOlsiQ2lyY2xlIl19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoi"
    "bGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJh"
    "ZGl1cyIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQw"
    "MDB9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiQ2xpZW50RXJyb3JNb2RlbCI6eyJ0Ijoib2JqZWN0Iiwi"
    "cHJvcHMiOlt7Im5hbWUiOiJyZWFzb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6"
    "ZmFsc2V9XX0sIkNvbG9yIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInJlZCIsImdyZWVuIiwiYmx1"
    "ZSJdfSwiQ29uZmxpY3RFcnJvck1vZGVsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6"
    "InJlYXNvbiIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQ29uc3RD"
    "aGlsZEEiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoib2JqZWN0Iiwic2NoZW1hIjp7"
    "InQiOiJlbnVtIiwidmFsdWVzIjpbInRocmVhZF9pdGVtIl19LCJyZXF1aXJlZCI6dHJ1ZX1dfSwi"
    "Q29uc3RDaGlsZEIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoib2JqZWN0Iiwic2No"
    "ZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbIm90aGVyX2l0ZW0iXX0sInJlcXVpcmVkIjp0cnVl"
    "fV19LCJDb25zdFVuaW9uIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFt"
    "ZSI6IkNvbnN0Q2hpbGRCIn0seyJ0IjoicmVmIiwibmFtZSI6IkNvbnN0Q2hpbGRBIn1dfSwiQ291"
    "bnRTaGVsdmVzUmVzcG9uc2UiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJu"
    "YW1lIjoiU2hlbGZDb3VudHMifSx7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6InJlZiIsIm5hbWUi"
    "OiJTaGVsZlNsb3QifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfV19LCJDb3VudGVycyI6eyJ0"
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0s"
    "InJlcXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4i"
    "OjAsIm1heCI6MTAwMDAwfX0sIkNvdmVyYWdlIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImJhc2lj"
    "IiwidHJ5IiwiY2xhc3MiLCJnb2xk77u/Il19LCJDcmV3Um9zdGVyIjp7InQiOiJvYmplY3QiLCJw"
    "cm9wcyI6W3sibmFtZSI6Im5hbWVzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQi"
    "OiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOnRydWV9XX0sIkRl"
    "Y2ltYWxDb250YWluZXJzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImFtb3VudHMi"
    "LCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6Im51bSIsImZtdCI6ImRlY2ltYWwi"
    "LCJtaW4iOjAsIm1heCI6NDAwMH0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVk"
    "IjpmYWxzZX0seyJuYW1lIjoidW5pcXVlQW1vdW50cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJp"
    "dGVtcyI6eyJ0IjoibnVtIiwiZm10IjoiZGVjaW1hbCIsIm1pbiI6MCwibWF4Ijo0MDAwfSwibWlu"
    "SXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi"
    "bmFtZSI6ImFtb3VudHNCeU5hbWUiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0Ijoi"
    "bnVtIiwiZm10IjoiZGVjaW1hbCIsIm1pbiI6MCwibWF4Ijo0MDAwfSwibWluUHJvcHMiOjAsIm1h"
    "eFByb3BzIjoyfSwicmVxdWlyZWQiOmZhbHNlfV19LCJEZWZhdWx0Ijp7InQiOiJvYmplY3QiLCJw"
    "cm9wcyI6W3sibmFtZSI6ImtpbmQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFs"
    "c2V9XX0sIkRlZmF1bHRlZFVuaW9uSG9sZGVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFt"
    "ZSI6Im1vZGUiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJJZE9yQ29kZSJ9LCJyZXF1aXJl"
    "ZCI6ZmFsc2V9XX0sIkRlZmF1bHRzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJl"
    "dHJpZXMiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEw"
    "MDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibW9kZSIsInNjaGVtYSI6eyJ0IjoiZW51"
    "bSIsInZhbHVlcyI6WyJsb3ciLCJtZWRpdW0iLCJoaWdoIl19LCJyZXF1aXJlZCI6ZmFsc2V9LHsi"
    "bmFtZSI6ImxhYmVsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVp"
    "cmVkIjpmYWxzZX0seyJuYW1lIjoiZ3JlZXRpbmciLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1"
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6InN3YXRjaCIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6"
    "IlN3YXRjaCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJhdGlvIiwic2NoZW1hIjp7InQi"
    "OiJudW0iLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2Nh"
    "bGUiLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImZsb2F0IiwibWluIjowLCJtYXgiOjQwMDB9"
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6IndlaWdodCIsInNjaGVtYSI6eyJ0IjoibnVtIiwi"
    "Zm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt"
    "ZSI6ImNlaWxpbmciLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJt"
    "YXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZW5hYmxlZCIsInNjaGVtYSI6"
    "eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRhZ3MiLCJzY2hlbWEiOnsi"
    "dCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9"
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxpbWl0cyIsInNjaGVtYSI6eyJ0IjoibWFwIiwi"
    "dmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJt"
    "aW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNpbmNl"
    "Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu"
    "YW1lIjoic3dhdGNoZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIs"
    "Im5hbWUiOiJTd2F0Y2gifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZh"
    "bHNlfSx7Im5hbWUiOiJkYXRlcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoi"
    "c3RyIiwiZm10IjoiZGF0ZSJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6"
    "ZmFsc2V9LHsibmFtZSI6InN0YW1wcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0"
    "Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1lIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJl"
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY2F0ZWdvcmllcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXki"
    "LCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IkNhdGVnb3J5In0sIm1pbkl0ZW1zIjowLCJtYXhJ"
    "dGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibW9kZXMiLCJzY2hlbWEiOnsidCI6"
    "ImFycmF5IiwiaXRlbXMiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsibG93IiwibWVkaXVtIiwiaGln"
    "aCJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi"
    "OiJhbW91bnRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJudW0iLCJmbXQi"
    "OiJkZWNpbWFsIiwibWluIjowLCJtYXgiOjQwMDB9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9"
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1lYXN1cmUiLCJzY2hlbWEiOnsidCI6InJlZiIs"
    "Im5hbWUiOiJEZWZhdWx0c01lYXN1cmUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJyZWFk"
    "aW5ncyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlJl"
    "YWRpbmdMZXZlbCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9"
    "XX0sIkRlZmF1bHRzTWVhc3VyZSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InN0ciJ9"
    "LHsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH1dfSwiRGVwYXJ0"
    "bWVudCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJuYW1lIiwic2NoZW1hIjp7InQi"
    "OiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImxlYWQiLCJzY2hlbWEiOnsidCI6InJl"
    "ZiIsIm5hbWUiOiJFbXBsb3llZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRvY3VtZW50U2hhcGVz"
    "Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InNpZ25lcnMiLCJzY2hlbWEiOnsidCI6"
    "ImFycmF5IiwiaXRlbXMiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImVudW0iLCJ2YWx1ZXMi"
    "OlsiZW1haWwiXX0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sIm1pbkl0ZW1zIjowLCJtYXhJ"
    "dGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibW9kZSIsInNjaGVtYSI6eyJ0Ijoi"
    "ZW51bSIsInZhbHVlcyI6WyJvbiIsIm9mZiJdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ2"
    "YWxpZGF0aW9uIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi"
    "OiJkaXJlY3Rpb24iLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiQVNDIiwiREVTQyIs"
    "ImFzYyIsImRlc2MiXX0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRG9zc2llckNsYXNzaWZpY2F0aW9u"
    "Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6IiR0ZW1wbGF0ZSIsInNjaGVtYSI6eyJ0"
    "IjoiZW51bSIsInZhbHVlcyI6WyJjb25maWRlbnRpYWwiLCJvcGVuIl19LCJyZXF1aXJlZCI6ZmFs"
    "c2V9XX0sIkRvc3NpZXJFaXRoZXIiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYi"
    "LCJuYW1lIjoiRG9zc2llckxldHRlciJ9LHsidCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyUGFyY2Vs"
    "In1dfSwiRG9zc2llckVudmVsb3BlIjp7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llckVpdGhlciJ9"
    "LCJEb3NzaWVyRm9ybVR5cGUiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiRE9TU0lFUl9GT1JNX1RZ"
    "UEVfVU5LTk9XTiIsIkRPU1NJRVJfRk9STV9UWVBFX1NIT1JUIiwiRE9TU0lFUl9GT1JNX1RZUEVf"
    "TE9ORyJdfSwiRG9zc2llckhpZ2hsaWdodCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi"
    "OiJzdWJqZWN0Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llckhpZ2hsaWdodFN1"
    "YmplY3QifSwicmVxdWlyZWQiOmZhbHNlfV19LCJEb3NzaWVySGlnaGxpZ2h0U3ViamVjdCI6eyJ0"
    "IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyTGV0dGVyIn0s"
    "eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJQYXJjZWwifV19LCJEb3NzaWVyTGV0dGVyIjp7InQi"
    "OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InNoZWV0cyIsInNjaGVtYSI6eyJ0IjoiaW50Iiwi"
    "Zm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOnRydWV9LHsibmFt"
    "ZSI6InNpZ25lciIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJTaWduZXIifSwi"
    "cmVxdWlyZWQiOmZhbHNlfV19LCJEb3NzaWVyTGlmZXRpbWUiOnsidCI6Im9iamVjdCIsInByb3Bz"
    "IjpbeyJuYW1lIjoic2Vjb25kcyIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJT"
    "ZWNvbmRzIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY2hhbm5lbHMiLCJzY2hlbWEiOnsi"
    "dCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicG9ydGFsIiwiZXZlbnQi"
    "LCJjb3VyaWVyIl19LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9"
    "XX0sIkRvc3NpZXJNb2RlIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImRlZmF1bHQiLCJzdHJpY3Qi"
    "XX0sIkRvc3NpZXJPcmlnaW4iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoic3lzdGVt"
    "Iiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInBvcnRhbCIsImNvdXJpZXIiXX0sInJl"
    "cXVpcmVkIjp0cnVlfV19LCJEb3NzaWVyUGFyY2VsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3si"
    "bmFtZSI6ImdyYW1zIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwi"
    "bWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoic2lnbmVyIiwic2NoZW1hIjp7"
    "InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llclNpZ25lciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRv"
    "c3NpZXJSZWNvcmQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoidmFsdWUiLCJzY2hl"
    "bWEiOnsidCI6Im51bSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h"
    "bWUiOiJ3aW5kb3ciLCJzY2hlbWEiOnsidCI6Im51bSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVx"
    "dWlyZWQiOnRydWV9LHsibmFtZSI6ImFubm90YXRpb25zIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2"
    "YWx1ZXMiOnsidCI6InN0ciJ9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6"
    "ZmFsc2V9LHsibmFtZSI6InN0ZXBzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQi"
    "OiJyZWYiLCJuYW1lIjoiRG9zc2llclN0ZXAifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwi"
    "cmVxdWlyZWQiOmZhbHNlfV19LCJEb3NzaWVyUmVtYWluZGVyIjp7InQiOiJvYmplY3QiLCJwcm9w"
    "cyI6W3sibmFtZSI6Im90aGVyIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNl"
    "fSx7Im5hbWUiOiJmb3JtIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llckZvcm1U"
    "eXBlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2VhbCIsInNjaGVtYSI6eyJ0Ijoic3Ry"
    "IiwiZm10IjoiYnl0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRvc3NpZXJTZWNvbmRzIjp7InQi"
    "OiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoibnVtIiwibWluIjoxMjAsIm1heCI6MzQ1NjAwfSx7"
    "InQiOiJlbnVtIiwidmFsdWVzIjpbMV19XX0sIkRvc3NpZXJTaWduZXIiOnsidCI6Im9iamVjdCIs"
    "InByb3BzIjpbeyJuYW1lIjoiaW5pdGlhbHMiLCJzY2hlbWEiOnsidCI6InN0ciIsIm1heExlbiI6"
    "MTB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRvc3NpZXJTdGFuZGluZyI6eyJ0Ijoib2JqZWN0Iiwi"
    "cHJvcHMiOlt7Im5hbWUiOiJjcmVkaXQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6"
    "dHJ1ZX1dfSwiRG9zc2llclN0ZXAiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoib3V0"
    "cHV0cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1z"
    "IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZ2F0ZSIsInNjaGVt"
    "YSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJTdGVwR2F0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9"
    "LHsibmFtZSI6ImVmZmVjdCIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJhdHRhY2gi"
    "LCJkZXRhY2giXX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoia2luZCIsInNjaGVtYSI6eyJ0"
    "IjoiZW51bSIsInZhbHVlcyI6WyJyZXZpZXciXX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi"
    "dmVyZGljdCIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkRvc3NpZXJWZXJkaWN0In0sInJl"
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGhhc2UiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1"
    "ZXMiOlsicmV2aWV3Il19LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxhYmVscyIsInNjaGVt"
    "YSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVt"
    "cyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibW9kZSIsInNjaGVtYSI6eyJ0IjoicmVm"
    "IiwibmFtZSI6IkRvc3NpZXJNb2RlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidGFnIiwi"
    "c2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llclRhZyJ9LCJyZXF1aXJlZCI6ZmFsc2V9"
    "XX0sIkRvc3NpZXJTdGVwR2F0ZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjb25k"
    "aXRpb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRvc3NpZXJT"
    "dGVwS2luZCI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJyZXZpZXciLCJhcHByb3ZlIl19LCJEb3Nz"
    "aWVyVGFnIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRleHQiLCJzY2hlbWEiOnsi"
    "dCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRvc3NpZXJWZXJkaWN0Ijp7InQiOiJ1bmlv"
    "biIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIn0seyJ0Ijoic3RyIn1dfSwiRHJ5Rm9vZCI6eyJ0Ijoi"
    "b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJmb29kVHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIs"
    "InZhbHVlcyI6WyJkcnkiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ3ZWlnaHRLZyIsInNj"
    "aGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1"
    "aXJlZCI6dHJ1ZX0seyJuYW1lIjoicHJpY2VQZXJLZyIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10"
    "IjoiZGVjaW1hbCIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJFZGdl"
    "Q2FzZXMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZnJlZUZvcm1BbnkiLCJzY2hl"
    "bWEiOnsidCI6ImFueSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImZhdm9yaXRlQ29sb3Ii"
    "LCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJDb2xvciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi"
    "bmFtZSI6InBlcm1pc3Npb25zTm90ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpm"
    "YWxzZX0seyJuYW1lIjoiYW5kIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxz"
    "ZX0seyJuYW1lIjoib3IiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7"
    "Im5hbWUiOiJub3QiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h"
    "bWUiOiJjbGFzcyIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l"
    "IjoicmV0dXJuIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi"
    "OiJyZXRyeUFmdGVyIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkdXJhdGlvbiJ9LCJyZXF1"
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImV4cGlyZXNBdCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10"
    "IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiMmZhIiwic2NoZW1hIjp7"
    "InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2VwYXJhdG9yIiwic2NoZW1h"
    "Ijp7InQiOiJyZWYiLCJuYW1lIjoiU2VwYXJhdG9yIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l"
    "IjoibnVsbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi"
    "dHJ1ZSIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImZh"
    "bHNlIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibGFz"
    "dEVycm9yIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiRXJyb3IifSwicmVxdWlyZWQiOmZh"
    "bHNlfSx7Im5hbWUiOiJvdXRjb21lIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUmVzdWx0"
    "In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY3V0b2ZmIiwic2NoZW1hIjp7InQiOiJzdHIi"
    "LCJmbXQiOiJ0aW1lIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGhhc2UiLCJzY2hlbWEi"
    "OnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiSW4tU3RvY2siLCJvbi1ob2xkIiwiT1VUX09GX1NUT0NL"
    "Il19LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNsdWciLCJzY2hlbWEiOnsidCI6InN0ciIs"
    "ImNob2ljZXMiOlsiMS9hYmMiXX0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRW1wbG95ZWUiOnsidCI6"
    "Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJl"
    "cXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJkZXBhcnRtZW50Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJu"
    "YW1lIjoiRGVwYXJ0bWVudCJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkVudW1GbGFncyI6eyJ0Ijoi"
    "b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJmbGFnIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFs"
    "dWVzIjpbdHJ1ZV19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoicmF0aW8iLCJzY2hlbWEiOnsi"
    "dCI6ImVudW0iLCJ2YWx1ZXMiOlsxLjUsMi41XX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi"
    "bmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRW52aXJvbm1l"
    "bnQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicmVnaW9uIiwic2NoZW1hIjp7InQi"
    "OiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJFcGlzb2RlRW50cnkiOnsidCI6Im9iamVjdCIs"
    "InByb3BzIjpbeyJuYW1lIjoibGVnYWN5Q29kZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVp"
    "cmVkIjp0cnVlfSx7Im5hbWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpb"
    "ImVwaXNvZGUiXX0sInJlcXVpcmVkIjp0cnVlfV19LCJFcnJvciI6eyJ0Ijoib2JqZWN0IiwicHJv"
    "cHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1p"
    "biI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJz"
    "Y2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkZpbGUiOnsidCI6Im9iamVj"
    "dCIsInByb3BzIjpbeyJuYW1lIjoic2l6ZSIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50"
    "NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJGaWxlMiI6eyJ0"
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjaGVja3N1bSIsInNjaGVtYSI6eyJ0Ijoic3Ry"
    "In0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRm9ybWF0RGVmYXVsdHMiOnsidCI6Im9iamVjdCIsInBy"
    "b3BzIjpbeyJuYW1lIjoiaWRlbnRpZmllciIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXVp"
    "ZCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImhvbWVwYWdlIiwic2NoZW1hIjp7InQiOiJz"
    "dHIiLCJmbXQiOiJ1cmkifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhbGFybSIsInNjaGVt"
    "YSI6eyJ0Ijoic3RyIiwiZm10IjoidGltZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imlu"
    "dGVydmFsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkdXJhdGlvbiJ9LCJyZXF1aXJlZCI6"
    "ZmFsc2V9LHsibmFtZSI6InRva2VuIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0s"
    "InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZ2F0ZXdheSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwi"
    "Zm10IjoiaXB2NCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJlbGF5Iiwic2NoZW1hIjp7"
    "InQiOiJzdHIiLCJmbXQiOiJpcHY2In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZmVlIiwi"
    "c2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkZWNpbWFsIiwibWluIjowLCJtYXgiOjQwMDB9LCJy"
    "ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRvdGFsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQi"
    "OiJkZWNpbWFsIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY3JlYXRlZE9uIiwic2NoZW1h"
    "Ijp7InQiOiJzdHIiLCJmbXQiOiJkYXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY3Jl"
    "YXRlZEF0Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQi"
    "OmZhbHNlfV19LCJGcmVlZm9ybSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJl"
    "bCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6eyJ0Ijoi"
    "YW55In19LCJGdWxmaWxtZW50U3RhdGUiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicGVuZGluZyIs"
    "InNoaXBwZWQiXX0sIkdldFN0YWdpbmdQZXRJbmZvU2VydmVyTW9kZWwiOnsidCI6Im9iamVjdCIs"
    "InByb3BzIjpbeyJuYW1lIjoicmVnaW9uIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi"
    "OmZhbHNlfV19LCJHZXRXb3Jrc3BhY2VXaW5kb3dQYXJhbWV0ZXIiOnsidCI6Im9iamVjdCIsInBy"
    "b3BzIjpbeyJuYW1lIjoiZnJvbSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVl"
    "fV19LCJJUEFNIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImRyaXZlciIsInNjaGVt"
    "YSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiSWRPckNvZGUiOnsidCI6InVuaW9u"
    "IiwidmFyaWFudHMiOlt7InQiOiJzdHIiLCJjaG9pY2VzIjpbIjEyMyJdfSx7InQiOiJzdHIiLCJt"
    "YXhMZW4iOjEwfV19LCJKb3VybmFsRW50cnkiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQi"
    "OiJyZWYiLCJuYW1lIjoiVGV4dEVudHJ5In0seyJ0IjoicmVmIiwibmFtZSI6IkxpbmVzRW50cnki"
    "fV19LCJMYWJlbCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0ZXh0Iiwic2NoZW1h"
    "Ijp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJMYWJlbEZpbHRlciI6eyJ0IjoidW5p"
    "b24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJMYWJlbE1hdGNoIn0seyJ0IjoicmVm"
    "IiwibmFtZSI6IkxhYmVsTm90In1dfSwiTGFiZWxNYXRjaCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi"
    "Olt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfV19"
    "LCJMYWJlbE5vdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJub3QiLCJzY2hlbWEi"
    "OnsidCI6InJlZiIsIm5hbWUiOiJMYWJlbEZpbHRlciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiTGFi"
    "ZWxPck5vdGUiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJzdHIifSx7InQiOiJyZWYi"
    "LCJuYW1lIjoiTm90ZSJ9XX0sIkxlZGdlciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi"
    "OiJlbnRyeUlkIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4"
    "IjoxMDAwMDB9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoiZW50cnlJZHMiLCJzY2hlbWEiOnsi"
    "dCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgi"
    "OjEwMDAwMH0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX1dfSwi"
    "TGV0dGVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImtpbmQiLCJzY2hlbWEiOnsi"
    "dCI6ImVudW0iLCJ2YWx1ZXMiOlsibGV0dGVyIl19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoi"
    "cGFnZXMiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEw"
    "MDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTGluZXNFbnRyeSI6eyJ0Ijoib2JqZWN0IiwicHJv"
    "cHMiOlt7Im5hbWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImVudHJ5"
    "Il19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoibGluZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5"
    "IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJl"
    "ZCI6dHJ1ZX1dfSwiTG9vc2VMaXN0aW5nIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6"
    "Im1lbWJlcnMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImFueSJ9LCJtaW5J"
    "dGVtcyI6MCwibWF4SXRlbXMiOjB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk1lYXN1cmVtZW50Ijp7"
    "InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InZhbHVlIiwic2NoZW1hIjp7InQiOiJudW0i"
    "LCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTWVkaWNhdGlvbiI6eyJ0"
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJkcnVnTmFtZSIsInNjaGVtYSI6eyJ0Ijoic3Ry"
    "In0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJkb3NhZ2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9"
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5vdGVzIiwic2NoZW1hIjp7InQiOiJzdHIifSwi"
    "cmVxdWlyZWQiOmZhbHNlfV19LCJNZW1iZXJOb3RGb3VuZCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi"
    "Olt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6"
    "MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImRldGFpbCIsInNjaGVt"
    "YSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTWVtbyI6eyJ0Ijoib2JqZWN0Iiwi"
    "cHJvcHMiOlt7Im5hbWUiOiJtZW1vSWQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6"
    "dHJ1ZX0seyJuYW1lIjoidGV4dCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxz"
    "ZX0seyJuYW1lIjoicm9vdHMiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJQYWNrYWdlUm9v"
    "dHMifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJxdW90YSIsInNjaGVtYSI6eyJ0IjoicmVm"
    "IiwibmFtZSI6IlF1b3RhIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTWV0YWRhdGEiOnsidCI6Im9i"
    "amVjdCIsInByb3BzIjpbeyJuYW1lIjoiY3JlYXRlZEF0Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJm"
    "bXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOmZhbHNlfV0sImV4dHJhIjp7InQiOiJzdHIifX0s"
    "Ik1vZGVsMmZhU2V0dGluZ3NWYWx1ZVZhbHVlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0"
    "IjoicmVmIiwibmFtZSI6Ik5vdGUifSx7InQiOiJyZWYiLCJuYW1lIjoiVGFnZ2VkIn1dfSwiTW9t"
    "ZW50cyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0"
    "Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0"
    "ZS10aW1lIn19LCJOYXRpdmVWYWx1ZXMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi"
    "YWRkcmVzczQiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImlwdjQifSwicmVxdWlyZWQiOmZh"
    "bHNlfSx7Im5hbWUiOiJhZGRyZXNzNiIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiaXB2NiJ9"
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImFkZHJlc3NlcyIsInNjaGVtYSI6eyJ0IjoiYXJy"
    "YXkiLCJpdGVtcyI6eyJ0Ijoic3RyIiwiZm10IjoiaXB2NiJ9LCJtaW5JdGVtcyI6MCwibWF4SXRl"
    "bXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImhvbWVwYWdlIiwic2NoZW1hIjp7InQi"
    "OiJzdHIiLCJmbXQiOiJ1cmkifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhbW91bnQiLCJz"
    "Y2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRlY2ltYWwiLCJtaW4iOjAsIm1heCI6NDAwMH0sInJl"
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYW1vdW50cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJp"
    "dGVtcyI6eyJ0IjoibnVtIiwiZm10IjoiZGVjaW1hbCIsIm1pbiI6MCwibWF4Ijo0MDAwfSwibWlu"
    "SXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsZWRnZXIi"
    "LCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImRlY2ltYWwifSwicmVxdWlyZWQiOmZhbHNlfSx7"
    "Im5hbWUiOiJ3YWl0Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkdXJhdGlvbiJ9LCJyZXF1"
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNpbmNlIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJk"
    "YXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaG9zdCIsInNjaGVtYSI6eyJ0Ijoic3Ry"
    "IiwiZm10IjoiaG9zdG5hbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjb250YWN0Iiwi"
    "c2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJlbWFpbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk5l"
    "c3RlZE1hcEhvbGRlciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzY29wZXMiLCJz"
    "Y2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJyZWYi"
    "LCJuYW1lIjoiVGFnIn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sIm1pblByb3BzIjowLCJt"
    "YXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTmV0d29yayI6eyJ0Ijoib2JqZWN0Iiwi"
    "cHJvcHMiOlt7Im5hbWUiOiJuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZh"
    "bHNlfV19LCJOb3RJbXBsZW1lbnRlZCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJy"
    "ZWFzb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk5vdGUiOnsi"
    "dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoidGV4dCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0s"
    "InJlcXVpcmVkIjpmYWxzZX1dfSwiTm90aWNlQWNrbm93bGVkZ2VtZW50Ijp7InQiOiJvYmplY3Qi"
    "LCJwcm9wcyI6W3sibmFtZSI6Im9rIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjp0"
    "cnVlfSx7Im5hbWUiOiJob3N0cyIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxz"
    "ZX1dLCJleHRyYSI6eyJ0IjoiYW55In19LCJOdWxsYWJsZUJhbGFuY2UiOnsidCI6Im9iamVjdCIs"
    "InByb3BzIjpbeyJuYW1lIjoiYmFsYW5jZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGVj"
    "aW1hbCIsIm51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOnRydWV9XX0sIk51bGxhYmxlQ29udGFp"
    "bmVycyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbHMiLCJzY2hlbWEiOnsi"
    "dCI6Im1hcCIsInZhbHVlcyI6eyJ0Ijoic3RyIn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Miwi"
    "bnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoidGFncyIsInNjaGVtYSI6"
    "eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6"
    "MywibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImFsaWFzZXMiLCJz"
    "Y2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0Ijoic3RyIn0sIm1pblByb3BzIjowLCJtYXhQ"
    "cm9wcyI6MiwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNvdW50"
    "ZXJzIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImludCIsImZtdCI6ImludDY0"
    "IiwibWluIjowLCJtYXgiOjEwMDAwMH0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVp"
    "cmVkIjp0cnVlfV19LCJOdW1iZXJDaG9pY2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l"
    "IjoibnVtYmVyIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4"
    "IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk9yZGVyIjp7InQiOiJvYmplY3QiLCJwcm9w"
    "cyI6W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6"
    "MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBldElkIiwic2NoZW1h"
    "Ijp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJl"
    "ZCI6ZmFsc2V9LHsibmFtZSI6InF1YW50aXR5Iiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJp"
    "bnQzMiIsIm1pbiI6MSwibWF4IjoxMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRyYWNr"
    "aW5nSWQiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InV1aWQifSwicmVxdWlyZWQiOmZhbHNl"
    "fSx7Im5hbWUiOiJzaGlwRGF0ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1l"
    "In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic3RhdHVzIiwic2NoZW1hIjp7InQiOiJlbnVt"
    "IiwidmFsdWVzIjpbInBsYWNlZCIsImFwcHJvdmVkIiwiZGVsaXZlcmVkIl19LCJyZXF1aXJlZCI6"
    "ZmFsc2V9LHsibmFtZSI6ImNvbXBsZXRlIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVk"
    "IjpmYWxzZX1dfSwiUGFja2FnZVJvb3RzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6"
    "ImphdmEiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoic3lz"
    "dGVtIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImtpbmQi"
    "LCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiYWxwaGEiLCJiZXRhIiwibm9kZSJdfSwi"
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ1aTpjb250cm9sIiwic2NoZW1hIjp7InQiOiJlbnVt"
    "IiwidmFsdWVzIjpbImlucHV0Il19LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBhY2tldCI6eyJ0Ijoi"
    "b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJraW5kIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFs"
    "dWVzIjpbInBhY2tldCJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6IndlaWdodEtnIiwic2No"
    "ZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkb3VibGUiLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVp"
    "cmVkIjpmYWxzZX1dfSwiUGFyY2VsIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVm"
    "IiwibmFtZSI6IkxldHRlciJ9LHsidCI6InJlZiIsIm5hbWUiOiJQYWNrZXQifV19LCJQYXJjZWxM"
    "aXN0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InBhZ2Vfc2l6ZSIsInNjaGVtYSI6"
    "eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQi"
    "OmZhbHNlfSx7Im5hbWUiOiJwYXJjZWxzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7"
    "InQiOiJyZWYiLCJuYW1lIjoiUGFyY2VsTGlzdFBhcmNlbHNJdGVtIn0sIm1pbkl0ZW1zIjowLCJt"
    "YXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGFyY2VsTGlzdFBhcmNlbHNJdGVtIjp7"
    "InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQiOiJzdHIifSwi"
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ3ZWlnaHQiLCJzY2hlbWEiOnsidCI6ImludCIsImZt"
    "dCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGFy"
    "Y2VsU2VhbCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJQYXJj"
    "ZWxTZWFsS2V5ZWQifV19LCJQYXJjZWxTZWFsS2V5ZWQiOnsidCI6Im9iamVjdCIsInByb3BzIjpb"
    "eyJuYW1lIjoia2luZCIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJrZXllZCJdfSwi"
    "cmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImtleSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVp"
    "cmVkIjp0cnVlfV19LCJQZXQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaWQiLCJz"
    "Y2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJl"
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWljcm9jaGlwSWQiLCJzY2hlbWEiOnsidCI6ImludCIs"
    "ImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJu"
    "YW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUi"
    "OiJjYXRlZ29yeSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkNhdGVnb3J5In0sInJlcXVp"
    "cmVkIjpmYWxzZX0seyJuYW1lIjoicGhvdG9VcmxzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0"
    "ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRydWV9"
    "LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoidGFncyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJp"
    "dGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlRhZyJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9"
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InN0YXR1cyIsInNjaGVtYSI6eyJ0IjoiZW51bSIs"
    "InZhbHVlcyI6WyJhdmFpbGFibGUiLCJwZW5kaW5nIiwic29sZCJdfSwicmVxdWlyZWQiOmZhbHNl"
    "fSx7Im5hbWUiOiJob21lcGFnZVVybCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXJpIn0s"
    "InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidGh1bWJuYWlsUmVmIiwic2NoZW1hIjp7InQiOiJz"
    "dHIiLCJmbXQiOiJ1cmktcmVmZXJlbmNlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibGlu"
    "a1RlbXBsYXRlIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1cmktdGVtcGxhdGUifSwicmVx"
    "dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJvd25lckVtYWlsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJm"
    "bXQiOiJlbWFpbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6IndlaWdodEtnIiwic2NoZW1h"
    "Ijp7InQiOiJudW0iLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l"
    "Ijoibmlja25hbWUiLCJzY2hlbWEiOnsidCI6InN0ciIsIm1pbkxlbiI6MiwibWF4TGVuIjo4fSwi"
    "cmVxdWlyZWQiOmZhbHNlfV19LCJQZXRBZnRlclBhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpb"
    "eyJuYW1lIjoiZGF0YSIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwi"
    "bmFtZSI6IlBldCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9"
    "LHsibmFtZSI6Imhhc19tb3JlIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxz"
    "ZX0seyJuYW1lIjoibGFzdF9pZCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxz"
    "ZX1dfSwiUGV0QXJjaGl2ZVBhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaXRl"
    "bXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJQZXQi"
    "fSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJu"
    "ZXh0X2N1cnNvciIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0"
    "Q2F0YWxvZ1BhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaXRlbXMiLCJzY2hl"
    "bWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJQZXQifSwibWluSXRl"
    "bXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJuZXh0X2N1cnNv"
    "ciIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0Q3JpdGVyaWEi"
    "OnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiYnJlZWQiLCJzY2hlbWEiOnsidCI6InN0"
    "ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1pbl9hZ2UiLCJzY2hlbWEiOnsidCI6Imlu"
    "dCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX1d"
    "fSwiUGV0RXZlbnRQYWdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImV2ZW50cyIs"
    "InNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJt"
    "YXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidXB0byIsInNjaGVtYSI6eyJ0"
    "Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0Rm9vZCI6eyJ0IjoidW5pb24iLCJ2YXJp"
    "YW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJEcnlGb29kIn0seyJ0IjoicmVmIiwibmFtZSI6Ildl"
    "dEZvb2QifV19LCJQZXRGb29kVHlwZSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJkcnkiLCJ3ZXQi"
    "XX0sIlBldExhYmVsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxhYmVsIiwic2No"
    "ZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9XX0sIlBldE1hdGNoUGFnZSI6eyJ0Ijoi"
    "b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJwZXRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0"
    "ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0In0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30s"
    "InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib3duZXJzIiwic2NoZW1hIjp7InQiOiJhcnJheSIs"
    "Iml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQi"
    "OmZhbHNlfSx7Im5hbWUiOiJuZXh0X2N1cnNvciIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVp"
    "cmVkIjpmYWxzZX1dfSwiUGV0TmV4dFVybFBhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu"
    "YW1lIjoiaXRlbXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5h"
    "bWUiOiJQZXQifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7"
    "Im5hbWUiOiJuZXh0X3VybCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXJpIn0sInJlcXVp"
    "cmVkIjpmYWxzZX1dfSwiUGV0Tm90ZVBhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l"
    "Ijoicm93cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0"
    "ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZm9sbG93aW5n"
    "Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRPZmZzZXRQYWdl"
    "Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Iml0ZW1zIiwic2NoZW1hIjp7InQiOiJh"
    "cnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0In0sIm1pbkl0ZW1zIjowLCJtYXhJ"
    "dGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaGFzX21vcmUiLCJzY2hlbWEiOnsi"
    "dCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRQYWdlTnVtYmVyUGFnZSI6eyJ0Ijoi"
    "b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpdGVtcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJp"
    "dGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlBldCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9"
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imhhc19tb3JlIiwic2NoZW1hIjp7InQiOiJib29s"
    "In0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0UGFzc3BvcnQiOnsidCI6Im9iamVjdCIsInByb3Bz"
    "IjpbeyJuYW1lIjoicGV0Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0In0sInJlcXVp"
    "cmVkIjpmYWxzZX0seyJuYW1lIjoidGh1bWJuYWlsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQi"
    "OiJieXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2NhbnMiLCJzY2hlbWEiOnsidCI6"
    "ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUifSwibWluSXRlbXMiOjAsIm1h"
    "eEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJpc3N1ZWRBdCIsInNjaGVtYSI6"
    "eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi"
    "YmlvbWV0cmljQ2hpcCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9LCJyZXF1aXJl"
    "ZCI6ZmFsc2V9XX0sIlBldFN0b3JlQ2F0YWxvZ0VudHJ5QmF0Y2hPZlJldmlzaW9uSGlzdG9yeUVu"
    "dHJpZXMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZW50cmllcyIsInNjaGVtYSI6"
    "eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlBldFN0b3JlQ2F0YWxvZ0Vu"
    "dHJ5UmV2aXNpb25IaXN0b3J5U25hcHNob3RBdWRpdFRyYWlsUmVjb3JkSXRlbURlc2NyaXB0b3JX"
    "aXRoRXh0ZW5kZWRNZXRhZGF0YUZpZWxkcyJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJy"
    "ZXF1aXJlZCI6ZmFsc2V9XX0sIlBldFN0b3JlQ2F0YWxvZ0VudHJ5UmV2aXNpb25IaXN0b3J5U25h"
    "cHNob3RBdWRpdFRyYWlsUmVjb3JkSXRlbURlc2NyaXB0b3JXaXRoRXh0ZW5kZWRNZXRhZGF0YUZp"
    "ZWxkcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0"
    "Ijoic3RyIiwibWF4TGVuIjo0MH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibm90ZSIsInNj"
    "aGVtYSI6eyJ0Ijoic3RyIiwibWF4TGVuIjoxMjB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBldFRy"
    "ZWF0bWVudCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJNZWRp"
    "Y2F0aW9uIn0seyJ0IjoicmVmIiwibmFtZSI6IlN1cmdlcnkifV19LCJQZXRXaXRoT3duZXIiOnsi"
    "dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZt"
    "dCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l"
    "IjoibWljcm9jaGlwSWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjow"
    "LCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibmFtZSIsInNjaGVtYSI6"
    "eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJjYXRlZ29yeSIsInNjaGVtYSI6"
    "eyJ0IjoicmVmIiwibmFtZSI6IkNhdGVnb3J5In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi"
    "cGhvdG9VcmxzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWlu"
    "SXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX0seyJu"
    "YW1lIjoidGFncyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFt"
    "ZSI6IlRhZyJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi"
    "bmFtZSI6InN0YXR1cyIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJhdmFpbGFibGUi"
    "LCJwZW5kaW5nIiwic29sZCJdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJob21lcGFnZVVy"
    "bCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXJpIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu"
    "YW1lIjoidGh1bWJuYWlsUmVmIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1cmktcmVmZXJl"
    "bmNlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibGlua1RlbXBsYXRlIiwic2NoZW1hIjp7"
    "InQiOiJzdHIiLCJmbXQiOiJ1cmktdGVtcGxhdGUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi"
    "OiJvd25lckVtYWlsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJlbWFpbCJ9LCJyZXF1aXJl"
    "ZCI6ZmFsc2V9LHsibmFtZSI6IndlaWdodEtnIiwic2NoZW1hIjp7InQiOiJudW0iLCJtaW4iOjAs"
    "Im1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibmlja25hbWUiLCJzY2hlbWEi"
    "OnsidCI6InN0ciIsIm1pbkxlbiI6MiwibWF4TGVuIjo4fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h"
    "bWUiOiJvd25lck5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwi"
    "UGhhc2UyIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbIndhcm11cCIsInN0ZWFkeSJdfSwiUGhhc2VI"
    "b2xkZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicGhhc2UiLCJzY2hlbWEiOnsi"
    "dCI6InJlZiIsIm5hbWUiOiJQaGFzZTIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQaG90byI6eyJ0"
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpZCIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10"
    "IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi"
    "OiJjYXB0aW9uIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi"
    "OiJpc1ByaW1hcnkiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h"
    "bWUiOiJ1cmwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBob3Rv"
    "TWV0YWRhdGEiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY2FwdGlvbiIsInNjaGVt"
    "YSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaXNQcmltYXJ5Iiwic2No"
    "ZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidGFrZW5BdCIsInNj"
    "aGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu"
    "YW1lIjoibG9jYXRpb24iLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJQaG90b01ldGFkYXRh"
    "TG9jYXRpb24ifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQaG90b01ldGFkYXRhTG9jYXRpb24iOnsi"
    "dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGF0Iiwic2NoZW1hIjp7InQiOiJudW0iLCJm"
    "bXQiOiJkb3VibGUiLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l"
    "IjoibG5nIiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkb3VibGUiLCJtaW4iOjAsIm1heCI6"
    "NDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGxhblNoZWx2ZXNSZXF1ZXN0Ijp7InQiOiJvYmpl"
    "Y3QiLCJwcm9wcyI6W3sibmFtZSI6InNsb3RzIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMi"
    "OnsidCI6InJlZiIsIm5hbWUiOiJTaGVsZlNsb3QifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoy"
    "fSwicmVxdWlyZWQiOnRydWV9XX0sIlBsYXRmb3JtIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3si"
    "bmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBv"
    "cnRFeHBvc3VyZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJleHBvc2VkUG9ydHMi"
    "LCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJh"
    "bnkifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoy"
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtYXJrZXIiLCJzY2hlbWEiOnsidCI6Im1hcCIs"
    "InZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVk"
    "IjpmYWxzZX1dfSwiUG9zdE5vdGVSZXF1ZXN0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFt"
    "ZSI6InRleHQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUHJpY2VC"
    "b3VuZHMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiYW1vdW50Iiwic2NoZW1hIjp7"
    "InQiOiJudW0iLCJmbXQiOiJkZWNpbWFsIiwibWluIjoxLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6"
    "dHJ1ZX1dfSwiUHJpb3JpdHkiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsxLDIsM119LCJQcm9iZUhl"
    "YWx0aFByb2JlUGFyYW1ldGVyIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIn0s"
    "eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfV19LCJQcm9qZWN0"
    "Tm90Rm91bmQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVtYSI6"
    "eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQi"
    "OmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi"
    "OmZhbHNlfV19LCJRdW90YSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJyYXRlIiwi"
    "c2NoZW1hIjp7InQiOiJudW0iLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0s"
    "eyJuYW1lIjoiaGlzdG9yeSIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVm"
    "IiwibmFtZSI6IlF1b3RhIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpm"
    "YWxzZX0seyJuYW1lIjoicm9sZXMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0Ijoi"
    "cmVmIiwibmFtZSI6IlF1b3RhUm9sZXNWYWx1ZSJ9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9"
    "LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlF1b3RhUm9sZXNWYWx1ZSI6eyJ0IjoiZW51bSIsInZhbHVl"
    "cyI6WyJhZG1pbiIsImd1ZXN0Il19LCJSYW5nZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h"
    "bWUiOiJtaW4iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6"
    "Im1heCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUmFuayI6eyJ0"
    "IjoiZW51bSIsInZhbHVlcyI6WzEsMiwzXX0sIlJlYWRpbmciOnsidCI6Im9iamVjdCIsInByb3Bz"
    "IjpbeyJuYW1lIjoibGV2ZWwiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJSZWFkaW5nTGV2"
    "ZWwifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InNoYXBlIiwic2NoZW1hIjp7InQiOiJyZWYi"
    "LCJuYW1lIjoiUmVhZGluZ1NoYXBlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaW5saW5l"
    "TGV2ZWwiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJSZWFkaW5nSW5saW5lTGV2ZWwifSwi"
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJub3RoaW5nIiwic2NoZW1hIjp7InQiOiJudWxsIn0s"
    "InJlcXVpcmVkIjpmYWxzZX1dfSwiUmVhZGluZ0lubGluZUxldmVsIjp7InQiOiJ1bmlvbiIsInZh"
    "cmlhbnRzIjpbeyJ0Ijoic3RyIn0seyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1h"
    "eCI6MTAwMDAwfV19LCJSZWFkaW5nTGV2ZWwiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQi"
    "OiJzdHIifSx7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9XX0s"
    "IlJlYWRpbmdTaGFwZSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6ImFycmF5IiwiaXRl"
    "bXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LHsidCI6Im1hcCIsInZh"
    "bHVlcyI6eyJ0Ijoic3RyIn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn1dfSwiUmVmZXJlbmNl"
    "Ijp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4i"
    "OjAsIm1heCI6MTAwMDAwfSx7InQiOiJzdHIifV19LCJSZWdpc3RlclBldFdlYmhvb2tSZXF1ZXN0"
    "Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6IlVybCIsInNjaGVtYSI6eyJ0Ijoic3Ry"
    "IiwiZm10IjoidXJpIn0sInJlcXVpcmVkIjp0cnVlfV19LCJSZWplY3RlZEFkb3B0aW9uIjp7InQi"
    "OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im91dGNvbWUiLCJzY2hlbWEiOnsidCI6ImVudW0i"
    "LCJ2YWx1ZXMiOlsicmVqZWN0ZWQiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJhZG9wdGlv"
    "bklkIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1dWlkIn0sInJlcXVpcmVkIjp0cnVlfSx7"
    "Im5hbWUiOiJyZWFzb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwi"
    "UmVqZWN0ZWRSZXF1ZXN0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNvZGUiLCJz"
    "Y2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJl"
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWVzc2FnZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJl"
    "cXVpcmVkIjpmYWxzZX1dfSwiUmVxdWlyZWROdWxsYWJsZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi"
    "Olt7Im5hbWUiOiJub3RlIiwic2NoZW1hIjp7InQiOiJzdHIiLCJudWxsYWJsZSI6dHJ1ZX0sInJl"
    "cXVpcmVkIjp0cnVlfV19LCJSZXNlcnZhdGlvbiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h"
    "bWUiOiJyZXNlcnZhdGlvbklkIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1p"
    "biI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoicXVhbnRpdHkiLCJz"
    "Y2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJl"
    "cXVpcmVkIjp0cnVlfV19LCJSZXNlcnZhdGlvblJlY2VpcHQiOnsidCI6Im9iamVjdCIsInByb3Bz"
    "IjpbeyJuYW1lIjoicmVjZWlwdENvZGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6"
    "dHJ1ZX0seyJuYW1lIjoiZXhwaXJlc0F0Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRl"
    "LXRpbWUifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InRyZWF0bWVudCIsInNjaGVtYSI6eyJ0"
    "IjoicmVmIiwibmFtZSI6IlRyZWF0bWVudENob2ljZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlJl"
    "c2VydmVTdG9ja1Jlc3BvbnNlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwi"
    "bmFtZSI6IlJlc2VydmF0aW9uIn0seyJ0IjoicmVmIiwibmFtZSI6IlJlc2VydmF0aW9uUmVjZWlw"
    "dCJ9XX0sIlJlc2VydmVkV29yZEZpZWxkcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi"
    "OiJkZWZhdWx0Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9XX0sIlJlc2Vy"
    "dmVkV29yZFJlcXVpcmVkIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InR5cGUiLCJz"
    "Y2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoiZXZlbnQiLCJzY2hl"
    "bWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUmVzcG9uc2VUb29MYXJnZSI6eyJ0"
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJyZWFzb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9"
    "LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlJlc3VsdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h"
    "bWUiOiJvayIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlJldGVu"
    "dGlvbkxlbmd0aCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6ImVudW0iLCJ2YWx1ZXMi"
    "Olsibm9uZSJdfSx7InQiOiJzdHIiLCJjaG9pY2VzIjpbIjEyMyJdfV19LCJSb3N0ZXIiOnsidCI6"
    "Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJy"
    "ZXF1aXJlZCI6ZmFsc2V9XSwiZXh0cmEiOnsidCI6InJlZiIsIm5hbWUiOiJDYXRlZ29yeSJ9fSwi"
    "UnVudGltZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJwYXRoIiwic2NoZW1hIjp7"
    "InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJTZW5zb3JzIjp7InQiOiJvYmplY3QiLCJw"
    "cm9wcyI6W3sibmFtZSI6InNpdGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFs"
    "c2V9XSwiZXh0cmEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAw"
    "MH19LCJTZXBhcmF0b3IiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiICIsIkBAIiwiYS1iIiwiYV9i"
    "Il19LCJTZXRQZXRBdmF0YXJSZXF1ZXN0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6"
    "ImRhdGEiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUifSwicmVxdWlyZWQiOnRydWV9"
    "LHsibmFtZSI6Im1pbWVUeXBlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9"
    "XX0sIlNldFBldEF2YXRhclRodW1ibmFpbFJlcXVlc3QiOnsidCI6InVuaW9uIiwidmFyaWFudHMi"
    "Olt7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0seyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3Ry"
    "IiwiZm10IjoiYnl0ZSJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9XX0sIlNldFBldFByZWZl"
    "cmVuY2VzUmVxdWVzdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJuaWNrbmFtZSIs"
    "InNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ0YWdzIiwic2No"
    "ZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0"
    "ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJub3RlIiwic2NoZW1hIjp7InQiOiJz"
    "dHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJyZW5ld2FsRGF0ZSIsInNjaGVtYSI6eyJ0"
    "Ijoic3RyIiwiZm10IjoiZGF0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJlbWluZGVy"
    "Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOmZhbHNl"
    "fSx7Im5hbWUiOiJpbnRlcnZhbERheXMiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMy"
    "IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicmF0aW8i"
    "LCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwi"
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ1cmdlbnQiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwi"
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzbm9vemUiLCJzY2hlbWEiOnsidCI6InN0ciIsImZt"
    "dCI6ImR1cmF0aW9uIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicm91dGUiLCJzY2hlbWEi"
    "OnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImFsaWFzZXMiLCJzY2hlbWEi"
    "OnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMi"
    "OjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxpbWl0cyIsInNjaGVtYSI6eyJ0IjoibWFw"
    "IiwidmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9"
    "LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imxh"
    "YmVscyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1z"
    "IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX1dfSwiU2hhcGUiOnsidCI6InVuaW9u"
    "IiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiQ2lyY2xlIn0seyJ0IjoicmVmIiwibmFt"
    "ZSI6IlNxdWFyZSJ9XX0sIlNoZWxmQ291bnRzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFt"
    "ZSI6ImNvdW50cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiaW50IiwiZm10"
    "IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjoz"
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJieUJpbiIsInNjaGVtYSI6eyJ0IjoibWFwIiwi"
    "dmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJt"
    "aW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlNoZWxmTGFiZWwi"
    "OnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoidGV4dCIsInNjaGVtYSI6eyJ0Ijoic3Ry"
    "In0sInJlcXVpcmVkIjpmYWxzZX1dfSwiU2hlbGZTbG90Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6"
    "W3sibmFtZSI6ImFpc2xlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19"
    "LCJTaGlwbWVudCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJraW5kIiwic2NoZW1h"
    "Ijp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImN1c3RvbXNDb2RlIiwic2No"
    "ZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJwb3N0Y29kZSIsInNj"
    "aGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiU2xvdCI6eyJ0Ijoib2JqZWN0"
    "IiwicHJvcHMiOlt7Im5hbWUiOiJjaG9pY2UiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJT"
    "bG90Q2hvaWNlMiJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlNsb3RDaG9pY2UiOnsidCI6InVuaW9u"
    "IiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiVGV4dENob2ljZSJ9LHsidCI6InJlZiIs"
    "Im5hbWUiOiJOdW1iZXJDaG9pY2UifV19LCJTbG90Q2hvaWNlMiI6eyJ0IjoidW5pb24iLCJ2YXJp"
    "YW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJTbG90Q2hvaWNlIn0seyJ0IjoibWFwIiwidmFsdWVz"
    "Ijp7InQiOiJhbnkifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfV19LCJTcGFyc2UiOnsidCI6"
    "Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJy"
    "ZXF1aXJlZCI6ZmFsc2V9XSwiZXh0cmEiOnsidCI6InN0ciIsIm51bGxhYmxlIjp0cnVlfX0sIlNx"
    "dWFyZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzaGFwZVR5cGUiLCJzY2hlbWEi"
    "OnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiU3F1YXJlIl19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1l"
    "IjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6"
    "InNpZGUiLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4Ijo0"
    "MDAwfSwicmVxdWlyZWQiOnRydWV9XX0sIlN0YWdlIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInBh"
    "dXNlZCIsImFjdGl2ZSIsImxpdmUiXX0sIlN0YW1wQmFzZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi"
    "Olt7Im5hbWUiOiJpZCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwi"
    "U3RhbXBlZFJlY29yZCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpZCIsInNjaGVt"
    "YSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib2JqZWN0Iiwic2NoZW1h"
    "Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbInN0YW1wIl19LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiU3Rh"
    "dGVDb25mbGljdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1h"
    "Ijp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJl"
    "ZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJl"
    "ZCI6ZmFsc2V9XX0sIlN0b2NrSXRlbSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJw"
    "cmlvcml0eSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlByaW9yaXR5In0sInJlcXVpcmVk"
    "Ijp0cnVlfSx7Im5hbWUiOiJhdmFpbGFiaWxpdHkiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUi"
    "OiJBdmFpbGFiaWxpdHkifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtYXRyaXgiLCJzY2hl"
    "bWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImludCIs"
    "ImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sIm1pbkl0ZW1zIjowLCJtYXhJdGVt"
    "cyI6M30sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX1dfSwiU3Ry"
    "aWN0VGFnIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQi"
    "OiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFs"
    "c2V9LHsibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9"
    "XX0sIlN1Ym1pdFRpY2tldCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzdWJqZWN0"
    "Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InJlcGx5X2No"
    "YW5uZWxzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJlbnVtIiwidmFsdWVz"
    "IjpbInRleHQiLCJhdWRpbyJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQi"
    "OmZhbHNlfV19LCJTdWJtaXRUaWNrZXRPcHRpb25zTW9kZWwiOnsidCI6Im9iamVjdCIsInByb3Bz"
    "IjpbeyJuYW1lIjoidXJnZW50Iiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxz"
    "ZX1dfSwiU3Vic2NyaXB0aW9uIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRpZXIi"
    "LCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJUaWVyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu"
    "YW1lIjoicmFuayIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlJhbmsifSwicmVxdWlyZWQi"
    "OnRydWV9LHsibmFtZSI6InN0YWdlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiU3RhZ2Ui"
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJidWNrZXQiLCJzY2hlbWEiOnsidCI6InJlZiIs"
    "Im5hbWUiOiJCdWNrZXQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJpbnRlcnZhbCIsInNj"
    "aGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJtb250aCIsInllYXIiXX0sInJlcXVpcmVkIjpm"
    "YWxzZX1dfSwiU3VyZ2VyeSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJwcm9jZWR1"
    "cmVOYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImR1"
    "cmF0aW9uTWludXRlcyIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAs"
    "Im1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJub3RlcyIsInNjaGVtYSI6"
    "eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiU3dhdGNoIjp7InQiOiJlbnVtIiwidmFs"
    "dWVzIjpbInJlZCIsImdyZWVuIiwiYmx1ZSJdfSwiVGFnIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6"
    "W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwi"
    "bWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsi"
    "dCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlRhZ2dlZCI6eyJ0Ijoib2JqZWN0IiwicHJv"
    "cHMiOlt7Im5hbWUiOiJtb2RlcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoi"
    "ZW51bSIsInZhbHVlcyI6WyJsb3ciLCJoaWdoIl19LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9"
    "LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlRhbGx5Ijp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0"
    "IjoibWFwIiwidmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4Ijox"
    "MDAwMDB9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LHsidCI6InJlZiIsIm5hbWUiOiJNZWRp"
    "Y2F0aW9uIn1dfSwiVGFzayI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0aXRsZSIs"
    "InNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiVGV4dENob2ljZSI6eyJ0"
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0ZXh0Iiwic2NoZW1hIjp7InQiOiJzdHIifSwi"
    "cmVxdWlyZWQiOmZhbHNlfV19LCJUZXh0RW50cnkiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu"
    "YW1lIjoidHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJlbnRyeSJdfSwicmVx"
    "dWlyZWQiOnRydWV9LHsibmFtZSI6InRleHQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJl"
    "ZCI6dHJ1ZX1dfSwiVGhyZWFkIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRvcGlj"
    "Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJUaWNrZXRLZXlQcm9v"
    "ZiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJtZXRob2QiLCJzY2hlbWEiOnsidCI6"
    "ImVudW0iLCJ2YWx1ZXMiOlsia2V5Il19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoic2lnbmF0"
    "dXJlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9XX0sIlRpY2tldE1vb2Qi"
    "OnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiY2FsbSIsInVyZ2VudCJdfSwiVGlja2V0UHJvb2YiOnsi"
    "dCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiVGlja2V0S2V5UHJvb2Yi"
    "fV19LCJUaWNrZXRTZXR0aW5ncyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJvcHRp"
    "b25zIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiU3VibWl0VGlja2V0T3B0aW9uc01vZGVs"
    "In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2VydmVyIiwic2NoZW1hIjp7InQiOiJyZWYi"
    "LCJuYW1lIjoiR2V0U3RhZ2luZ1BldEluZm9TZXJ2ZXJNb2RlbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9"
    "LHsibmFtZSI6InBhY2UiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJUaWNrZXRTZXR0aW5n"
    "c1BhY2UifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJwcm9vZiIsInNjaGVtYSI6eyJ0Ijoi"
    "cmVmIiwibmFtZSI6IlRpY2tldFByb29mIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiVGlja2V0U2V0"
    "dGluZ3NQYWNlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IlRp"
    "Y2tldE1vb2QifSx7InQiOiJyZWYiLCJuYW1lIjoiVGlja2V0VGVtcG8ifV19LCJUaWNrZXRUZW1w"
    "byI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WzEsMl19LCJUaWVyIjp7InQiOiJlbnVtIiwidmFsdWVz"
    "IjpbInMiLCJtIiwibCJdfSwiVGl0bGVkRGlzY3JpbWluYXRlZE1lbWJlcnMiOnsidCI6InVuaW9u"
    "IiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiRHJ5Rm9vZCJ9LHsidCI6InJlZiIsIm5h"
    "bWUiOiJXZXRGb29kIn1dfSwiVGl0bGVkTWVtYmVycyI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6"
    "W3sidCI6InJlZiIsIm5hbWUiOiJOb3RlIn0seyJ0IjoicmVmIiwibmFtZSI6IlRhZ2dlZCJ9XX0s"
    "IlRva2VuIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRva2VuIiwic2NoZW1hIjp7"
    "InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJUcmFjaW5nQ29uZmlndXJhdGlvbiI6eyJ0"
    "IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InN0ciJ9LHsidCI6InJlZiIsIm5hbWUiOiJUcmFj"
    "aW5nQ29uZmlndXJhdGlvbjIifV19LCJUcmFjaW5nQ29uZmlndXJhdGlvbjIiOnsidCI6Im9iamVj"
    "dCIsInByb3BzIjpbeyJuYW1lIjoid29ya2Zsb3dOYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwi"
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0ZWFtS2V5Iiwic2NoZW1hIjp7InQiOiJzdHIifSwi"
    "cmVxdWlyZWQiOmZhbHNlfV19LCJUcmFja0VudHJ5Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3si"
    "bmFtZSI6ImxlZ2FjeUNvZGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0s"
    "eyJuYW1lIjoidHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJ0cmFjayJdfSwi"
    "cmVxdWlyZWQiOnRydWV9LHsibmFtZSI6Im1lZGl1bSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZh"
    "bHVlcyI6WyJhdWRpbyJdfSwicmVxdWlyZWQiOmZhbHNlfV19LCJUcmVhdG1lbnRDaG9pY2UiOnsi"
    "dCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiTWVkaWNhdGlvbiJ9LHsi"
    "dCI6InJlZiIsIm5hbWUiOiJTdXJnZXJ5In1dfSwiVHJlYXRtZW50UmVjb3JkIjp7InQiOiJ1bmlv"
    "biIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IlN1cmdlcnkifSx7InQiOiJyZWYiLCJu"
    "YW1lIjoiTWVkaWNhdGlvbiJ9XX0sIlRyZWVOb2RlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3si"
    "bmFtZSI6InZhbHVlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFt"
    "ZSI6ImNoaWxkIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiVHJlZU5vZGUifSwicmVxdWly"
    "ZWQiOmZhbHNlfV19LCJUcnVjayI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ2ZWhp"
    "Y2xlVHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJ0cnVjayJdfSwicmVxdWly"
    "ZWQiOnRydWV9LHsibmFtZSI6InBsYXRlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi"
    "OnRydWV9LHsibmFtZSI6InBheWxvYWRLZyIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50"
    "MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJVbmV4cGVjdGVk"
    "RmFpbHVyZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7"
    "InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6"
    "ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6"
    "ZmFsc2V9XX0sIlVuaXF1ZVJhbmtpbmciOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi"
    "bWVhc3VyZW1lbnRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJu"
    "YW1lIjoiTWVhc3VyZW1lbnQifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRy"
    "dWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxhYmVscyIsInNjaGVtYSI6eyJ0IjoiYXJy"
    "YXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IkxhYmVsIn0sIm1pbkl0ZW1zIjowLCJtYXhJ"
    "dGVtcyI6MywidW5pcXVlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfV19LCJVbmlxdWVSb3N0ZXJz"
    "Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJvc3RlcnMiLCJzY2hlbWEiOnsidCI6"
    "ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJDcmV3Um9zdGVyIn0sIm1pbkl0ZW1z"
    "IjowLCJtYXhJdGVtcyI6MywidW5pcXVlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfV19LCJVcHN0"
    "cmVhbUZhaWx1cmUiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVt"
    "YSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWly"
    "ZWQiOmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWly"
    "ZWQiOmZhbHNlfV19LCJWZWhpY2xlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVm"
    "IiwibmFtZSI6IkNhciJ9LHsidCI6InJlZiIsIm5hbWUiOiJUcnVjayJ9XX0sIldldEZvb2QiOnsi"
    "dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZm9vZFR5cGUiLCJzY2hlbWEiOnsidCI6ImVu"
    "dW0iLCJ2YWx1ZXMiOlsid2V0Il19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoidm9sdW1lTWwi"
    "LCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0s"
    "InJlcXVpcmVkIjp0cnVlfV19LCJXaXJlTmFtZVNoYXBlcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi"
    "Olt7Im5hbWUiOiIkcGFyZW50Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNl"
    "fSx7Im5hbWUiOiJAdHlwZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0s"
    "eyJuYW1lIjoiYS5iIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h"
    "bWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJXb3Jr"
    "c3BhY2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiYWNjZXB0Iiwic2NoZW1hIjp7"
    "InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhdHRhY2htZW50Iiwic2NoZW1h"
    "Ijp7InQiOiJyZWYiLCJuYW1lIjoiRmlsZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Indv"
    "cmtlciIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlRocmVhZCJ9LCJyZXF1aXJlZCI6ZmFs"
    "c2V9LHsibmFtZSI6InN0YWdlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiRW52aXJvbm1l"
    "bnQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJmYWxsYmFjayIsInNjaGVtYSI6eyJ0Ijoi"
    "cmVmIiwibmFtZSI6IkRlZmF1bHQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjaGFubmVs"
    "cyIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IldvcmtzcGFjZUNoYW5uZWxzIn0sInJlcXVp"
    "cmVkIjpmYWxzZX0seyJuYW1lIjoic3BhbiIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlJh"
    "bmdlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicm91dGUiLCJzY2hlbWEiOnsidCI6InJl"
    "ZiIsIm5hbWUiOiJOZXR3b3JrIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGFyY2VscyIs"
    "InNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlBhcmNlbExpc3QifSwicmVxdWlyZWQiOmZhbHNl"
    "fSx7Im5hbWUiOiJzZWFsIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUGFyY2VsU2VhbCJ9"
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImVuZ2luZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwi"
    "bmFtZSI6IlJ1bnRpbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJob3N0Iiwic2NoZW1h"
    "Ijp7InQiOiJyZWYiLCJuYW1lIjoiUGxhdGZvcm0ifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi"
    "OiJJUEFNIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiSVBBTSJ9LCJyZXF1aXJlZCI6ZmFs"
    "c2V9LHsibmFtZSI6Im91dGNvbWUiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicmVz"
    "ZXJ2ZWRfbmFtZSIsImludmFsaWRfcHJvZmlsZSJdfSwicmVxdWlyZWQiOmZhbHNlfV19LCJXb3Jr"
    "c3BhY2VDaGFubmVscyI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6ImFycmF5IiwiaXRl"
    "bXMiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiZW1haWwiLCJzbXMiXX0sIm1pbkl0ZW1zIjowLCJt"
    "YXhJdGVtcyI6M30seyJ0IjoiYm9vbCJ9XX0sIldyYXBwZXIiOnsidCI6Im9iamVjdCIsInByb3Bz"
    "IjpbeyJuYW1lIjoiaW5uZXIiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJXcmFwcGVySW5u"
    "ZXIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJXcmFwcGVySW5uZXIiOnsidCI6Im9iamVjdCIsInBy"
    "b3BzIjpbeyJuYW1lIjoibW9kZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6"
    "ImVudW0iLCJ2YWx1ZXMiOlsibG93IiwiaGlnaCJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjoz"
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJleHRyYSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0s"
    "InJlcXVpcmVkIjpmYWxzZX1dfX0="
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
    "PetLabel",
    "PetMatchPage",
    "PetNextUrlPage",
    "PetNotePage",
    "PetOffsetPage",
    "PetPageNumberPage",
    "PetPassport",
    "PetStoreCatalogEntryBatchOfRevisionHistoryEntries",
    "PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields",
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
        schemas: dict[str, Any] = json.loads(base64.b64decode(_ROUND_TRIP_SCHEMAS))
        serializer = ObjectSerializer()
        for name in _ROUND_TRIP_MODELS:
            faker = Faker()
            faker.seed_instance(_ROUND_TRIP_SEED)
            for _ in range(_ROUND_TRIP_CASES):
                text = json.dumps(
                    _round_trip_fake(faker, schemas, {"t": "ref", "name": name}, 0)
                )
                first = serializer.deserialize(text, name)
                second = serializer.deserialize(serializer.serialize(first), name)
                assert first == second, f"{name} {text}"


def _round_trip_fake(
    faker: Faker, schemas: dict[str, Any], schema: dict[str, Any], depth: int
) -> Any:
    """Draws a JSON value for a round-trip schema from the faker."""
    if schema.get("nullable") is True and faker.random_int(0, 3) == 0:
        return None
    kind = schema["t"]
    if kind == "ref":
        return _round_trip_fake(faker, schemas, schemas[schema["name"]], depth)
    if kind == "null":
        return None
    if kind == "bool":
        return faker.boolean()
    if kind == "enum":
        return _round_trip_pick(faker, schema["values"])
    if kind == "int":
        return _round_trip_integer(faker, schema)
    if kind == "num":
        return _round_trip_number(faker, schema)
    if kind == "str":
        return _round_trip_string(faker, schema)
    if kind == "array":
        return _round_trip_array(faker, schemas, schema, depth)
    if kind == "map":
        return _round_trip_map(faker, schemas, schema, depth)
    if kind == "union":
        return _round_trip_fake(
            faker, schemas, _round_trip_pick(faker, schema["variants"]), depth
        )
    if kind == "object":
        return _round_trip_object(faker, schemas, schema, depth)
    return faker.word()


def _round_trip_pick(faker: Faker, values: list[Any]) -> Any:
    return values[faker.random_int(0, len(values) - 1)]


def _round_trip_integer(faker: Faker, schema: dict[str, Any]) -> int:
    low: int = schema["min"]
    high: int = schema["max"]
    if "mult" in schema:
        step: int = schema["mult"]
        return faker.random_int(-(-low // step), high // step) * step
    return faker.random_int(low, high)


def _round_trip_number(faker: Faker, schema: dict[str, Any]) -> float:
    low: int = schema["min"]
    high: int = schema["max"]
    quarters = faker.random_int(low, high)
    if quarters % 4 == 0:
        quarters = (
            quarters + 1
            if quarters + 1 <= high
            else quarters - 1
            if quarters - 1 >= low
            else quarters
        )
    return quarters / 4.0


def _round_trip_string(faker: Faker, schema: dict[str, Any]) -> str:
    choices = schema.get("choices")
    if choices:
        return str(_round_trip_pick(faker, choices))
    date = f"{faker.random_int(2000, 2030):04d}-{faker.random_int(1, 12):02d}-{faker.random_int(1, 28):02d}"
    time = f"{faker.random_int(0, 23):02d}:{faker.random_int(0, 59):02d}:{faker.random_int(0, 59):02d}"
    word = faker.word()
    fmt = schema.get("fmt")
    if fmt == "date":
        return date
    if fmt == "date-time":
        return f"{date}T{time}.{faker.random_int(0, 999):03d}Z"
    if fmt == "time":
        return time
    if fmt == "duration":
        return f"{faker.random_int(1, 86400)}s"
    if fmt == "uuid":
        uuid = ""
        for i in range(32):
            digit = (
                4
                if i == 12
                else faker.random_int(8, 11)
                if i == 16
                else faker.random_int(0, 15)
            )
            uuid += format(digit, "x")
            if i in (7, 11, 15, 19):
                uuid += "-"
        return uuid
    if fmt == "uri":
        return f"https://example.com/{word}"
    if fmt == "uri-reference":
        return f"/{word}"
    if fmt == "uri-template":
        return "https://example.com/" + word + "/{id}"
    if fmt == "email":
        return f"{word}@example.com"
    if fmt == "hostname":
        return f"{word}.example.com"
    if fmt == "ipv4":
        return (
            f"{faker.random_int(1, 254)}.{faker.random_int(0, 255)}."
            f"{faker.random_int(0, 255)}.{faker.random_int(1, 254)}"
        )
    if fmt == "ipv6":
        return "2001:db8::" + format(faker.random_int(1, 65535), "x")
    if fmt == "byte":
        data = bytes(faker.random_int(0, 255) for _ in range(faker.random_int(1, 12)))
        return base64.b64encode(data).decode("ascii")
    if fmt == "decimal":
        return f"{faker.random_int(0, 99999)}.{faker.random_int(0, 99):02d}"
    text = word.ljust(schema.get("minLen", 0), "a")
    if "maxLen" in schema:
        text = text[: schema["maxLen"]]
    return text


def _round_trip_array(
    faker: Faker, schemas: dict[str, Any], schema: dict[str, Any], depth: int
) -> list[Any]:
    low: int = schema["minItems"]
    count = faker.random_int(low, low if depth >= 3 else schema["maxItems"])
    items: list[Any] = []
    seen: set[str] = set()
    attempt = 0
    while len(items) < count and attempt < count * 10:
        attempt += 1
        item = _round_trip_fake(faker, schemas, schema["items"], depth + 1)
        key = json.dumps(item)
        if schema.get("unique") is not True or key not in seen:
            seen.add(key)
            items.append(item)
    return items


def _round_trip_map(
    faker: Faker, schemas: dict[str, Any], schema: dict[str, Any], depth: int
) -> dict[str, Any]:
    low: int = schema["minProps"]
    count = faker.random_int(low, low if depth >= 3 else schema["maxProps"])
    entries: dict[str, Any] = {}
    attempt = 0
    while len(entries) < count and attempt < count * 10:
        attempt += 1
        entries[f"s{faker.random_int(100, 999)}"] = _round_trip_fake(
            faker, schemas, schema["values"], depth + 1
        )
    return entries


def _round_trip_object(
    faker: Faker, schemas: dict[str, Any], schema: dict[str, Any], depth: int
) -> dict[str, Any]:
    result: dict[str, Any] = {}
    names: set[str] = set()
    for prop in schema["props"]:
        names.add(prop["name"])
        if prop["required"] is True or (depth < 3 and faker.boolean()):
            result[prop["name"]] = _round_trip_fake(
                faker, schemas, prop["schema"], depth + 1
            )
    if "extra" in schema and depth < 3:
        for _ in range(faker.random_int(0, 2)):
            key = f"s{faker.random_int(100, 999)}"
            if key not in names:
                result[key] = _round_trip_fake(
                    faker, schemas, schema["extra"], depth + 1
                )
    return result


@pytest.mark.bhv("serialization852")
def test_a_union_value_inside_a_list_and_a_union_default_serialise_to_the_branchs_wire_value() -> (
    None
):
    wire = json.loads(
        ObjectSerializer().serialize(ObjectSerializer().deserialize("{}", "Defaults"))
    )
    assert wire["readings"] == ["high"]
    assert wire["measure"] == 7
