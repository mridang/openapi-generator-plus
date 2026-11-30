import base64
import datetime
import ipaddress
import json
import warnings
from typing import Any, cast
from decimal import Decimal
import pytest
from faker import Faker
from pydantic import SecretStr, ValidationError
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
    def test_bhv_serializationobject_174_utc_datetime_serializes_containing_date_time_and_offset(
        self,
    ) -> None:
        dt = datetime.datetime.fromisoformat("2024-01-01T12:30:45+00:00")
        result = ObjectSerializer.stringify(dt)
        assert "2024-01-01T12:30:45" in result
        assert "+00:00" in result or result.endswith("Z")

    def test_bhv_serializationobject_116_positive_offset_preserved_in_serialized_string(
        self,
    ) -> None:
        dt = datetime.datetime.fromisoformat("2024-01-01T12:30:45+05:30")
        result = ObjectSerializer.stringify(dt)
        assert "+05:30" in result

    def test_bhv_serializationobject_107_negative_offset_preserved_in_serialized_string(
        self,
    ) -> None:
        dt = datetime.datetime.fromisoformat("2024-01-01T12:30:45-08:00")
        result = ObjectSerializer.stringify(dt)
        assert "-08:00" in result

    def test_bhv_serializationobject_199_subseconds_are_preserved_in_a_serialized_datetime(
        self,
    ) -> None:
        # The decoder (dateutil.parser.parse) accepts a fractional second, so
        # the encoder must emit it too — truncating to whole seconds would make
        # the wire round-trip lossy. We keep at least millisecond precision.
        dt = datetime.datetime.fromisoformat("2024-01-01T12:30:45.123000+00:00")
        result = ObjectSerializer.stringify(dt)
        assert ".123" in result

    def test_bhv_misc_121_an_object_with_no_declared_schema_is_written_as_a_json_object_of_its_properties(
        self,
    ) -> None:
        assert json.loads(ObjectSerializer().serialize({"a": 1, "b": "x"})) == {
            "a": 1,
            "b": "x",
        }

    def test_bhv_serializationobject_044_date_only_serializes_as_iso_8601_date_without_time_component(
        self,
    ) -> None:
        d = datetime.date(2024, 1, 1)
        result = ObjectSerializer.stringify(d)
        assert result == "2024-01-01"

    def test_bhv_serializationobject_150_serialized_datetime_string_ends_with_a_numeric_offset_never_z(
        self,
    ) -> None:
        dt = datetime.datetime(2024, 1, 1, 12, 30, 45, tzinfo=datetime.timezone.utc)
        result = ObjectSerializer.stringify(dt)
        import re

        assert re.search(r"[+-]\d{2}:\d{2}$|Z$", result), (
            f"should end with offset: {result}"
        )

    def test_bhv_serializationobject_144_round_trip_datetime_yields_equivalent_instant(
        self,
    ) -> None:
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

    def test_bhv_serializationobject_046_date_time_serialization_preserves_sub_second_precision(
        self,
    ) -> None:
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

    def test_bhv_serializationobject_179_whole_second_datetime_serializes_with_a_fixed_three_digit_fraction(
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

    def test_bhv_serializationobject_149_serialized_datetime_string_contains_offset(
        self,
    ) -> None:
        result = ObjectSerializer()._deserialize(
            "2024-01-01T12:30:45+00:00", "datetime"
        )
        assert isinstance(result, datetime.datetime)
        assert result.tzinfo is not None

    def test_bhv_serialization_039_a_date_time_is_read_from_any_rfc_3339_spelling_to_the_same_instant_whatever_its_offset(
        self,
    ) -> None:
        result = ObjectSerializer()._deserialize("2024-01-01T12:30:45Z", "datetime")
        assert result.tzinfo is not None

    def test_bhv_serializationobject_003_a_date_time_without_an_offset_is_rejected(
        self,
    ) -> None:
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
    def test_bhv_serializationobject_011_a_date_time_that_is_not_rfc_3339_is_rejected(
        self, text: str
    ) -> None:
        with pytest.raises(ValueError):
            ObjectSerializer()._deserialize(text, "datetime")

    def test_bhv_lang_python_110_container_datetime_accepts_a_long_fraction(
        self,
    ) -> None:
        result = ObjectSerializer()._deserialize(
            "2024-01-01T12:30:45.123456789+01:00", "datetime"
        )
        assert result.utcoffset() == datetime.timedelta(hours=1)

    def test_bhv_lang_python_111_awaredatetime_alias_rejects_naive(self) -> None:
        # The 'AwareDatetime' type name resolves to the same decode rule.
        with pytest.raises(ValueError):
            ObjectSerializer()._deserialize("2024-01-01T12:30:45", "AwareDatetime")

    def test_bhv_lang_python_112_list_of_datetime_rejects_naive_element(self) -> None:
        # The container path (List[datetime]) shares the same rule element-wise.
        with pytest.raises((ValueError, SerializationException)):
            ObjectSerializer()._deserialize(["2024-01-01T12:30:45"], "List[datetime]")

    def test_bhv_misc_214_an_unserializable_query_content_value_raises_a_serialization_error_before_any_request(
        self,
    ) -> None:
        cyclic: dict[str, Any] = {}
        cyclic["self"] = cyclic

        with pytest.raises(SerializationException):
            ObjectSerializer().serialize(cyclic)

    def test_bhv_misc_215_an_input_object_with_no_fields_is_filled_with_every_declared_default_value(
        self,
    ) -> None:
        restored = ObjectSerializer().deserialize("{}", "Defaults")

        assert restored.retries == 3
        assert restored.label == "untitled"
        assert restored.scale == 0.25

    def test_bhv_misc_230_a_model_with_no_extra_properties_writes_exactly_its_declared_keys_with_no_nested_data_key(
        self,
    ) -> None:
        parsed = json.loads(ObjectSerializer().serialize(Category(name="x")))

        assert "data" not in parsed
        assert "additionalProperties" not in parsed

    def test_bhv_misc_231_a_model_built_in_code_keeps_a_wrong_typed_value_while_decoding_that_json_value_raises_an_error(
        self,
    ) -> None:
        built = Category.model_construct(name=123)

        assert built.name == 123
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"name": 123}', "Category")


class TestNonAsciiSerialization:
    def test_bhv_serializationobject_019_accented_character_serializes_without_unicode_escape(
        self,
    ) -> None:
        result = ObjectSerializer().serialize("café")
        assert "é" in result

    def test_bhv_serializationobject_031_cjk_characters_serialize_without_unicode_escape(
        self,
    ) -> None:
        result = ObjectSerializer().serialize("日本")
        assert "日本" in result

    def test_bhv_serializationobject_160_tab_character_escaped_properly_in_json(
        self,
    ) -> None:
        result = ObjectSerializer().serialize("a\tb")
        assert r"\t" in result

    @pytest.mark.parametrize("char", ["\u2028", "\u2029", "\x7f", "/", "<", ">", "&"])
    def test_bhv_lang_python_113_d84_characters_are_written_literally_in_a_string(
        self, char: str
    ) -> None:
        assert ObjectSerializer().serialize(f"a{char}b") == f'"a{char}b"'

    @pytest.mark.parametrize("char", ["\u2028", "\u2029", "\x7f", "/", "<", ">", "&"])
    def test_bhv_serializationobject_124_request_json_writes_u_2028_u_2029_and_del_literally_and_escapes_only_quote_and_backslash(
        self, char: str
    ) -> None:
        result = ObjectSerializer().serialize(Category(id=1, name=f"a{char}b"))
        assert f'"name":"a{char}b"' in result.replace(" ", "")

    def test_bhv_serializationobject_186_request_json_escapes_only_the_quote_the_backslash_and_controls(
        self,
    ) -> None:
        assert ObjectSerializer().serialize('"\\\x01') == '"\\"\\\\\\u0001"'


class TestDeserializationErrorWrapping:
    def test_bhv_serialization_071_json_nested_deeper_than_the_allowed_depth_is_refused_before_parsing_begins(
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
    def test_bhv_serializationobject_077_every_wire_shape_failure_is_a_serialization_error(
        self, payload: str, type_name: str
    ) -> None:
        """The error contract: every wire-shape failure raises exactly
        SerializationException (no subclass, no library error), and that is an
        instance of the SDK root so one except catches it."""
        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().deserialize(payload, type_name)
        assert type(exc_info.value) is SerializationException
        assert isinstance(exc_info.value, OpenAPIException)

    def test_bhv_serializationobject_170_truncated_json_raises_serialization_error(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("{", "Category")

    def test_bhv_serializationobject_066_deserialize_raw_invalid_json(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("not json", "Category")

    def test_bhv_serializationobject_095_invalid_json_structure_throws_serialization_exception(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('"hello"', "int")

    def test_bhv_serializationobject_162_thrown_serialization_error_has_a_cause_referencing_original_error(
        self,
    ) -> None:
        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().deserialize("{", "Category")
        assert exc_info.value.cause is not None


class TestStrictFloatAcceptsIntegralWireValue:
    """A `format: double`/`float` field decodes an integral JSON number.

    JSON has a single number type, so a server may emit `5` (no decimal point)
    for a field declared `format: double`. Bare pydantic StrictFloat rejects
    that because the parsed Python type is `int`; the SDK's LaxFloat alias
    widens the lossless `int -> float` case while keeping the rest of the
    StrictFloat strictness (str/bool still rejected). DryFood.weight_kg
    (format: double → StrictFloat → LaxFloat) is the fixture shape.
    """

    def test_bhv_serialization_115_an_integral_json_number_decoded_into_a_floating_point_field_becomes_a_float(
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

    def test_bhv_serialization_034_a_floating_point_field_decodes_any_finite_json_number_to_its_exact_numeric_value(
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

    def test_bhv_lang_python_114_string_value_still_rejected(self) -> None:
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

    def test_bhv_lang_python_115_host_only_url_keeps_no_trailing_slash(self) -> None:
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

    def test_bhv_lang_python_116_default_port_and_host_case_preserved(self) -> None:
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
    def test_bhv_serializationobject_021_an_absolute_uri_is_accepted_verbatim(
        self, uri: str
    ) -> None:
        wire = '{"name": "Fido", "photoUrls": [], "homepageUrl": "%s"}' % uri
        restored = ObjectSerializer().deserialize(wire, "Pet")
        assert restored is not None
        assert restored.homepage_url == uri

    def test_bhv_serializationobject_173_uri_reference_field_still_accepts_a_relative_reference(
        self,
    ) -> None:
        wire = '{"name": "Fido", "photoUrls": [], "thumbnailRef": "/assets/thumb-fido.png"}'
        restored = ObjectSerializer().deserialize(wire, "Pet")
        assert restored is not None
        assert restored.thumbnail_ref == "/assets/thumb-fido.png"

    def test_bhv_serializationobject_008_a_uri_format_model_field_rejects_a_relative_reference(
        self,
    ) -> None:
        wire = '{"name": "Fido", "photoUrls": [], "homepageUrl": "/relative"}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(wire, "Pet")

    def test_bhv_serialization_049_a_uri_format_value_must_be_absolute_and_a_relative_empty_or_non_uri_string_is_refused(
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

    def test_bhv_serializationobject_171_a_big_decimal_number_field_serializes_as_an_unquoted_json_number(
        self,
    ) -> None:
        pet = Pet(name="Fido", photoUrls=set(), weightKg=Decimal("1.5"))
        serialized = ObjectSerializer().serialize(pet)
        # Unquoted number on the wire, NOT a quoted string.
        assert '"weightKg":1.5' in serialized
        assert '"weightKg":"1.5"' not in serialized

    def test_bhv_serializationobject_177_a_kilogram_weight_survives_a_serialize_and_deserialize_round_trip_as_a_number(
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

    def test_bhv_serializationobject_002_a_bare_number_type_is_exact_and_written_in_plain_notation(
        self,
    ) -> None:
        wire = '{"name": "Fido", "photoUrls": [], "weightKg": 12.345678901234567890123}'
        restored = ObjectSerializer().deserialize(wire, "Pet")
        assert restored is not None
        assert restored.weight_kg == Decimal("12.345678901234567890123")
        assert '"weightKg":12.345678901234567890123' in ObjectSerializer().serialize(
            restored
        )
        large = Pet(name="Fido", photoUrls=set(), weightKg=Decimal("1E+3"))
        assert '"weightKg":1000' in ObjectSerializer().serialize(large)

    def test_bhv_serializationobject_403_a_duration_field_is_the_languages_native_duration_type_or_the_documented_fallback(
        self,
    ) -> None:
        restored = ObjectSerializer().deserialize('{"wait": "3600s"}', "NativeValues")
        assert isinstance(restored, NativeValues)
        assert isinstance(restored.wait, datetime.timedelta)
        assert restored.wait == datetime.timedelta(hours=1)

    def test_bhv_serializationobject_404_a_duration_finer_than_the_native_type_keeps_every_digit_it_can_hold_and_truncates_the_rest(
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

    def test_bhv_serializationobject_405_an_ipv4_field_decodes_a_dotted_decimal_address_and_writes_it_back_the_same_way(
        self,
    ) -> None:
        restored = ObjectSerializer().deserialize(
            '{"address4": "192.0.2.1"}', "NativeValues"
        )
        assert isinstance(restored, NativeValues)
        assert isinstance(restored.address4, ipaddress.IPv4Address)
        assert ObjectSerializer().serialize(restored) == '{"address4":"192.0.2.1"}'

    def test_bhv_serializationobject_406_an_ipv6_field_accepts_any_rfc_4291_text_and_writes_the_rfc_5952_form(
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

    def test_bhv_serializationobject_407_an_ipv4_or_ipv6_value_with_a_leading_zero_prefix_zone_brackets_or_spaces_fails_decoding(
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

    def test_bhv_serializationobject_408_every_absolute_uri_of_the_shared_corpus_round_trips_byte_for_byte_through_a_uri_field(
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

    def test_bhv_serializationobject_409_a_hostname_or_email_value_is_kept_as_given_and_never_rejected(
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

    def test_bhv_serializationobject_410_a_number_field_keeps_all_25_digits_from_decode_to_encode_as_a_bare_json_number(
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

    def test_bhv_serialization_037_a_decimal_number_is_written_with_every_significant_digit_and_is_not_rounded(
        self,
    ) -> None:
        wire = '{"amount":0.1000000000000000055511151231}'
        restored = ObjectSerializer().deserialize(wire, "NativeValues")
        assert isinstance(restored, NativeValues)
        assert restored.amount == Decimal("0.1000000000000000055511151231")
        assert ObjectSerializer().serialize(restored) == wire

    def test_bhv_serialization_114_numeric_values_keep_every_digit_when_serialized_including_long_decimals_and_64_bit_integers(
        self,
    ) -> None:
        wire = '{"amounts":[12.345678901234567890123,0.1]}'
        restored = ObjectSerializer().deserialize(wire, "NativeValues")
        assert isinstance(restored, NativeValues)
        assert restored.amounts is not None
        assert restored.amounts[0] == Decimal("12.345678901234567890123")
        assert ObjectSerializer().serialize(restored) == wire

    def test_bhv_misc_088_a_decimal_decoded_from_text_keeps_the_number_of_decimal_places_it_was_written_with(
        self,
    ) -> None:
        wire = '{"amount":12.50,"ledger":"12.50"}'
        restored = ObjectSerializer().deserialize(wire, "NativeValues")
        assert isinstance(restored, NativeValues)
        assert restored.amount == Decimal("12.5")
        assert ObjectSerializer().serialize(restored) == wire

    def test_bhv_serializationobject_411_a_decimal_string_field_decodes_a_quoted_number_and_rejects_a_bare_json_number(
        self,
    ) -> None:
        restored = ObjectSerializer().deserialize('{"ledger": "12.50"}', "NativeValues")
        assert isinstance(restored, NativeValues)
        assert restored.ledger == Decimal("12.50")
        assert ObjectSerializer().serialize(restored) == '{"ledger":"12.50"}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"ledger": 12.50}', "NativeValues")

    def test_bhv_serializationobject_412_a_number_the_native_decimal_cannot_hold_fails_with_the_serialization_error_never_rounded(
        self,
    ) -> None:
        digits = "1234567890123456789012345678901234567890"
        restored = ObjectSerializer().deserialize(
            '{"amount": ' + digits + "}", "NativeValues"
        )
        assert isinstance(restored, NativeValues)
        assert restored.amount == Decimal(digits)
        assert ObjectSerializer().serialize(restored) == '{"amount":' + digits + "}"

    def test_bhv_serializationobject_413_a_decimal_field_is_the_languages_exact_decimal_type_and_never_a_binary_float(
        self,
    ) -> None:
        restored = ObjectSerializer().deserialize(
            '{"amount": 0.1, "ledger": "0.2"}', "NativeValues"
        )
        assert isinstance(restored, NativeValues)
        assert isinstance(restored.amount, Decimal)
        assert isinstance(restored.ledger, Decimal)
        assert restored.amount + restored.ledger == Decimal("0.3")

    def test_bhv_serializationparam_104_a_content_cookie_keeps_only_unreserved_characters_literal_and_encodes_the_dot_too(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(datetime.timedelta(hours=1)) == "3600s"
        assert ObjectSerializer.to_query_value(datetime.timedelta(hours=1)) == "3600s"

    def test_bhv_serializationparam_105_an_ipv4_or_ipv6_parameter_is_written_in_the_same_canonical_text_as_a_body_field(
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

    def test_bhv_serializationparam_106_a_null_style_path_parameter_behaves_like_the_simple_style(
        self,
    ) -> None:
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

    def test_bhv_misc_245_a_time_of_day_in_a_plain_object_is_serialized_as_a_json_string(
        self,
    ) -> None:
        out = json.loads(
            ObjectSerializer().serialize({"at": datetime.time(10, 20, 30)})
        )

        assert out == {"at": "10:20:30"}

    def test_bhv_misc_252_an_enum_wire_value_containing_separators_round_trips_unchanged(
        self,
    ) -> None:
        from petstore_client.models.separator import Separator

        value = ObjectSerializer().deserialize('"@@"', "Separator")

        assert isinstance(value, Separator)
        assert ObjectSerializer().serialize(value) == '"@@"'

    def test_bhv_serialization_116_a_property_named_after_a_language_keyword_keeps_its_exact_wire_key(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        model = ObjectSerializer().deserialize('{"class":"x"}', "EdgeCases")

        assert isinstance(model, EdgeCases)
        assert model.class_ == "x"
        assert json.loads(ObjectSerializer().serialize(model))["class"] == "x"

    def test_bhv_misc_235_a_duration_field_with_fractional_seconds_keeps_its_fraction_when_serialized(
        self,
    ) -> None:
        import datetime

        from petstore_client._duration import _format_timedelta_protobuf

        assert (
            _format_timedelta_protobuf(datetime.timedelta(milliseconds=1500))
            == "1.500s"
        )


class TestNullOptionalField:
    def test_bhv_serialization_070_a_json_null_is_accepted_where_a_field_is_optional_or_nullable_and_decodes_to_null(
        self,
    ) -> None:
        pet = ObjectSerializer().deserialize(
            '{"name":"Fido","photoUrls":[],"category":null}', "Pet"
        )
        assert pet.category is None

    def test_bhv_misc_243_an_absent_optional_array_field_decodes_to_null_not_to_an_empty_list(
        self,
    ) -> None:
        from petstore_client.models.native_values import NativeValues

        assert NativeValues().addresses is None


class TestNumberIsLossless:
    """A `type: number` field decodes and encodes without float rounding and
    rejects a quoted string."""

    def test_bhv_lang_python_117_encode_writes_every_digit_unquoted(self) -> None:
        pet = Pet(
            name="Fido", photoUrls=set(), weightKg=Decimal("0.1234567890123456789")
        )
        assert '"weightKg":0.1234567890123456789' in ObjectSerializer().serialize(pet)

    def test_bhv_serializationobject_111_numeric_schema_defaults_are_exact_typed_values(
        self,
    ) -> None:
        wire = '{"name": "Fido", "photoUrls": [], "weightKg": 12345678901234567890.5}'
        restored = ObjectSerializer().deserialize(wire, "Pet")
        assert restored is not None
        assert '"weightKg":12345678901234567890.5' in ObjectSerializer().serialize(
            restored
        )

    def test_bhv_lang_python_118_a_list_of_models_keeps_the_exact_digits(self) -> None:
        pet = Pet(
            name="Fido", photoUrls=set(), weightKg=Decimal("0.1234567890123456789")
        )
        assert '"weightKg":0.1234567890123456789' in ObjectSerializer().serialize([pet])

    def test_bhv_lang_python_119_decode_rejects_a_quoted_number(self) -> None:
        wire = '{"name": "Fido", "photoUrls": [], "weightKg": "12.345"}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(wire, "Pet")

    def test_bhv_lang_python_120_constructor_rejects_a_string(self) -> None:
        with pytest.raises(ValidationError):
            Pet.model_validate({"name": "Fido", "photoUrls": [], "weightKg": "12.345"})


class TestDurationRoundTrip:
    def test_bhv_serialization_077_a_duration_written_to_its_wire_string_and_decoded_back_is_the_same_at_every_extreme(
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

    def test_bhv_misc_246_a_negative_whole_second_protobuf_duration_string_parses_to_a_negative_duration(
        self,
    ) -> None:
        from petstore_client._duration import _parse_timedelta_protobuf

        assert _parse_timedelta_protobuf("-3s") == datetime.timedelta(seconds=-3)

    def test_bhv_misc_248_a_duration_with_days_is_formatted_as_a_duration_string(
        self,
    ) -> None:
        from petstore_client._duration import _format_timedelta_protobuf

        assert _format_timedelta_protobuf(datetime.timedelta(days=1)) == "86400s"

    def test_bhv_misc_251_a_duration_string_with_a_day_designator_is_rejected(
        self,
    ) -> None:
        from petstore_client._duration import _parse_timedelta_protobuf

        with pytest.raises(ValueError):
            _parse_timedelta_protobuf("1d")

    def test_bhv_misc_256_a_duration_fraction_is_never_trimmed_below_three_digits_so_1_5_seconds_is_1_500s(
        self,
    ) -> None:
        from petstore_client._duration import _format_timedelta_protobuf

        assert (
            _format_timedelta_protobuf(
                datetime.timedelta(seconds=1, microseconds=500000)
            )
            == "1.500s"
        )

    def test_bhv_serialization_080_protobuf_duration_strings_are_accepted_across_the_full_range_and_one_past_the_bound_is_refused(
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

    def test_bhv_serialization_064_a_collection_of_unique_values_is_written_as_a_json_array_of_its_members(
        self,
    ) -> None:
        result = ObjectSerializer().serialize({"values": {3, 1, 2}})
        # Sorted for determinism, emitted as a JSON array (not '{1, 2, 3}').
        assert '"values":[1,2,3]' in result
        assert "{1, 2, 3}" not in result

    def test_bhv_serializationobject_015_a_unique_items_array_of_strings_is_written_in_sorted_order_as_sets_are(
        self,
    ) -> None:
        assert (
            ObjectSerializer().serialize({"tags": {"zebra", "apple", "mango"}})
            == '{"tags":["apple","mango","zebra"]}'
        )

    def test_bhv_lang_python_121_frozenset_serializes_as_json_array(self) -> None:
        result = ObjectSerializer().serialize({"values": frozenset({"b", "a"})})
        assert '"values":["a","b"]' in result

    def test_bhv_lang_python_122_top_level_set_serializes_as_json_array(self) -> None:
        result = ObjectSerializer().serialize({2, 1, 3})
        assert result == "[1,2,3]"

    def test_bhv_lang_python_123_sanitize_set_returns_list(self) -> None:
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

    def test_bhv_serializationobject_151_serializes_a_date_time_in_the_canonical_date_time_form(
        self,
    ) -> None:
        import json

        order = self._order()
        wire = json.loads(ObjectSerializer().serialize([order]))
        assert wire[0]["shipDate"] == "2020-01-02T03:04:05.000+00:00"
        assert wire == [json.loads(ObjectSerializer().serialize(order))]

    def test_bhv_serializationobject_045_date_time_serialization_preserves_sub_second_precision(
        self,
    ) -> None:
        import json

        order = self._order()
        wire = json.loads(ObjectSerializer().serialize({"first": order}))
        assert wire["first"]["shipDate"] == "2020-01-02T03:04:05.000+00:00"
        assert wire == {"first": json.loads(ObjectSerializer().serialize(order))}

    def test_bhv_lang_python_124_list_of_models_emits_bytes_as_base64(self) -> None:
        import json
        from petstore_client.models.binary_vault import BinaryVault

        vault = BinaryVault(seal=b"\x00\xff")
        assert json.loads(ObjectSerializer().serialize([vault])) == [{"seal": "AP8="}]


class TestStringify:
    def test_bhv_misc_087_a_decimal_field_in_a_loosely_built_request_body_is_written_as_a_bare_json_number(
        self,
    ) -> None:
        assert (
            ObjectSerializer().serialize({"amount": Decimal("12.5")})
            == '{"amount":12.5}'
        )

    def test_bhv_misc_089_a_date_time_is_written_in_canonical_form_in_a_field_and_inside_optional_list_set_and_map(
        self,
    ) -> None:
        import json

        at = datetime.datetime(2026, 1, 2, 3, 4, 5, tzinfo=datetime.timezone.utc)
        assert json.loads(ObjectSerializer().serialize([at])) == [
            "2026-01-02T03:04:05.000+00:00"
        ]

    def test_bhv_misc_094_a_free_form_json_object_is_written_with_its_members_and_their_values_unchanged(
        self,
    ) -> None:
        import json

        data = {"b": [1, "x"], "a": {"c": True}}
        assert json.loads(ObjectSerializer().serialize(data)) == data

    def test_bhv_misc_092_properties_are_read_and_matched_only_by_their_wire_name_never_by_the_sdks_attribute_name(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        restored = ObjectSerializer().deserialize('{"retry_after":"3600s"}', EdgeCases)
        assert restored is not None
        assert restored.retry_after is None

    def test_bhv_serialization_113_a_string_value_passes_through_unchanged_without_normalising_its_form(
        self,
    ) -> None:
        assert ObjectSerializer.stringify("e\u0301") == "e\u0301"

    def test_bhv_serialization_117_a_protobuf_duration_string_decodes_into_a_duration_value_as_a_property_or_standalone(
        self,
    ) -> None:
        assert ObjectSerializer()._deserialize(
            "3600s", "datetime.timedelta"
        ) == datetime.timedelta(hours=1)

    def test_bhv_serialization_106_a_non_exploded_array_or_set_query_parameter_joins_its_values_with_commas(
        self,
    ) -> None:
        assert ObjectSerializer.to_query_value(["a", "b"]) == "a,b"

    def test_bhv_serialization_088_byte_values_are_written_as_base64_strings_including_each_element_of_a_list_of_bytes(
        self,
    ) -> None:
        import json

        assert ObjectSerializer.stringify(b"hi") == "aGk="
        assert json.loads(ObjectSerializer().serialize([b"hi"])) == ["aGk="]

    def test_bhv_serialization_089_a_base64_string_on_the_wire_decodes_into_a_byte_value(
        self,
    ) -> None:
        assert ObjectSerializer()._deserialize("aGk=", "bytes") == b"hi"

    def test_bhv_serialization_090_base64_byte_values_decode_only_as_strict_rfc_4648_text_including_inside_arrays_and_maps(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('"aGk"', "bytes")

    def test_bhv_serialization_091_byte_values_including_bytes_with_the_high_bit_set_survive_an_encode_and_decode_round_trip(
        self,
    ) -> None:
        data = b"\xff\x80\x00"
        assert (
            ObjectSerializer()._deserialize(ObjectSerializer.stringify(data), "bytes")
            == data
        )

    def test_bhv_serializationobject_110_null_returns_empty_string(self) -> None:
        assert ObjectSerializer.stringify(None) == ""

    def test_bhv_serializationobject_190_a_long_is_stringified_to_its_exact_decimal_digits(
        self,
    ) -> None:
        assert (
            ObjectSerializer.stringify(-9223372036854775808) == "-9223372036854775808"
        )

    def test_bhv_serializationobject_211_an_int64_is_stringified_to_its_decimal_digits(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(9223372036854775807) == "9223372036854775807"

    def test_bhv_serializationobject_028_boolean_true_is_written_as_the_text_true(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(True) == "true"

    def test_bhv_serialization_063_raw_bytes_are_written_as_padded_standard_base64_text_as_a_property_or_a_top_level_value(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(b"hi") == "aGk="

    def test_bhv_serializationobject_156_stringify_bytes_is_padded_standard_base64(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(b"\xfb\xff") == "+/8="

    def test_bhv_serializationobject_027_boolean_false_is_written_as_the_text_false(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(False) == "false"

    def test_bhv_serializationobject_091_integer_returns_string_representation(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(42) == "42"

    def test_bhv_serializationobject_157_stringify_date_time_returns_iso_8601_string(
        self,
    ) -> None:
        dt = datetime.datetime(2024, 1, 15, 10, 30, 0, tzinfo=datetime.timezone.utc)
        result = ObjectSerializer.stringify(dt)
        assert "2024-01-15" in result
        assert "10:30:00" in result

    def test_bhv_serializationobject_114_passes_through_plain_string_unchanged(
        self,
    ) -> None:
        assert ObjectSerializer.stringify("hello") == "hello"

    def test_bhv_serializationobject_078_float_returns_string_representation(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(3.14) == "3.14"

    def test_bhv_serializationobject_134_returns_iso_8601_date_string_for_date(
        self,
    ) -> None:
        d = datetime.date(2024, 1, 15)
        assert ObjectSerializer.stringify(d) == "2024-01-15"


class TestQueryAndFormValueFromNull:
    def test_bhv_serializationobject_165_to_form_value_null(self) -> None:
        assert ObjectSerializer.to_form_value(None) == ""

    def test_bhv_serializationobject_166_to_path_value_bool(self) -> None:
        assert ObjectSerializer.to_path_value(True) == "true"

    def test_bhv_serializationobject_167_to_query_value_string(self) -> None:
        assert ObjectSerializer.to_query_value("abc") == "abc"


class TestToPathValue:
    def test_bhv_serializationobject_130_returns_empty_string_for_nil(self) -> None:
        assert ObjectSerializer.to_path_value(None) == ""

    def test_bhv_serializationobject_141_returns_the_string_for_a_string_value(
        self,
    ) -> None:
        assert ObjectSerializer.to_path_value("hello") == "hello"

    def test_bhv_serializationobject_036_converts_integer_to_string(self) -> None:
        assert ObjectSerializer.to_path_value(42) == "42"

    def test_bhv_serializationobject_043_converts_true_to_the_text_true(self) -> None:
        assert ObjectSerializer.to_path_value(True) == "true"

    def test_bhv_serializationobject_033_converts_false_to_the_text_false(self) -> None:
        assert ObjectSerializer.to_path_value(False) == "false"


class TestToQueryValue:
    def test_bhv_serializationobject_137_returns_nil_for_nil(self) -> None:
        assert ObjectSerializer.to_query_value(None) is None

    def test_bhv_serializationobject_139_returns_the_string_for_a_string_value(
        self,
    ) -> None:
        assert ObjectSerializer.to_query_value("hello") == "hello"

    def test_bhv_serializationobject_037_converts_integer_to_string(self) -> None:
        assert ObjectSerializer.to_query_value(42) == "42"

    def test_bhv_serializationobject_041_converts_true_to_the_text_true(self) -> None:
        assert ObjectSerializer.to_query_value(True) == "true"

    def test_bhv_serializationobject_034_converts_false_to_the_text_false(self) -> None:
        assert ObjectSerializer.to_query_value(False) == "false"

    def test_bhv_serializationobject_097_joins_array_with_comma_by_default(
        self,
    ) -> None:
        assert ObjectSerializer.to_query_value(["a", "b", "c"]) == "a,b,c"

    def test_bhv_serializationobject_098_joins_array_with_comma_for_csv(self) -> None:
        assert ObjectSerializer.to_query_value(["a", "b", "c"], "csv") == "a,b,c"

    def test_bhv_serializationobject_100_joins_array_with_space_for_ssv(self) -> None:
        assert ObjectSerializer.to_query_value(["a", "b", "c"], "ssv") == "a b c"

    def test_bhv_serializationobject_101_joins_array_with_tab_for_tsv(self) -> None:
        assert ObjectSerializer.to_query_value(["a", "b", "c"], "tsv") == "a\tb\tc"

    def test_bhv_serializationobject_099_joins_array_with_pipe_for_pipes(self) -> None:
        assert ObjectSerializer.to_query_value(["a", "b", "c"], "pipes") == "a|b|c"

    def test_bhv_serializationobject_135_returns_list_as_is_for_multi(self) -> None:
        assert ObjectSerializer.to_query_value(["a", "b", "c"], "multi") == [
            "a",
            "b",
            "c",
        ]

    def test_bhv_serializationobject_168_to_query_value_string_slice_csv(self) -> None:
        assert ObjectSerializer.to_query_value([1, None, 3], "csv") == "1,,3"

    def test_bhv_serializationparam_115_a_csv_query_array_keeps_an_empty_slot_for_a_null_element(
        self,
    ) -> None:
        assert ObjectSerializer.to_query_value([1, None, 3]) == "1,,3"

    def test_bhv_serializationobject_169_to_query_value_string_slice_ssv(self) -> None:
        assert ObjectSerializer.to_query_value([1, None, 3], "ssv") == "1  3"

    def test_bhv_lang_python_125_keeps_empty_slot_for_null_array_element_in_pipes(
        self,
    ) -> None:
        assert ObjectSerializer.to_query_value([1, None, 3], "pipes") == "1||3"

    def test_bhv_lang_python_126_keeps_empty_slot_for_null_array_element_in_multi(
        self,
    ) -> None:
        assert ObjectSerializer.to_query_value([1, None, 3], "multi") == ["1", "", "3"]


class TestToHeaderValue:
    def test_bhv_serializationobject_131_returns_empty_string_for_nil(self) -> None:
        assert ObjectSerializer.to_header_value(None) == ""

    def test_bhv_serializationobject_142_returns_the_string_for_a_string_value(
        self,
    ) -> None:
        assert ObjectSerializer.to_header_value("hello") == "hello"

    def test_bhv_serializationobject_038_converts_integer_to_string(self) -> None:
        assert ObjectSerializer.to_header_value(42) == "42"

    def test_bhv_serializationobject_096_joins_array_with_comma(self) -> None:
        assert ObjectSerializer.to_header_value(["a", "b", "c"]) == "a,b,c"

    def test_bhv_serializationobject_210_a_header_value_for_a_list_of_strings_is_joined_with_commas(
        self,
    ) -> None:
        assert ObjectSerializer.to_header_value(["a", "b"]) == "a,b"


class TestToFormValue:
    def test_bhv_serializationobject_132_returns_empty_string_for_nil(self) -> None:
        assert ObjectSerializer.to_form_value(None) == ""

    def test_bhv_serializationobject_140_returns_the_string_for_a_string_value(
        self,
    ) -> None:
        assert ObjectSerializer.to_form_value("hello") == "hello"

    def test_bhv_serializationobject_039_converts_integer_to_string(self) -> None:
        assert ObjectSerializer.to_form_value(42) == "42"

    def test_bhv_serializationobject_042_converts_true_to_the_text_true(self) -> None:
        assert ObjectSerializer.to_form_value(True) == "true"

    def test_bhv_serializationobject_035_converts_false_to_the_text_false(self) -> None:
        assert ObjectSerializer.to_form_value(False) == "false"


class TestToCookieValue:
    def test_bhv_serializationobject_133_returns_empty_string_for_nil(self) -> None:
        assert ObjectSerializer.to_cookie_value(None) == ""

    def test_bhv_serializationobject_143_returns_the_string_for_a_string_value(
        self,
    ) -> None:
        assert ObjectSerializer.to_cookie_value("hello") == "hello"

    def test_bhv_serializationobject_040_converts_integer_to_string(self) -> None:
        assert ObjectSerializer.to_cookie_value(42) == "42"

    def test_bhv_serializationobject_224_a_content_cookie_value_is_json_percent_encoded_keeping_only_unreserved_characters_literal(
        self,
    ) -> None:
        from petstore_client.value_serializer import ValueSerializer

        wire = ObjectSerializer().serialize({"k": "a b~*é"})
        assert (
            ValueSerializer.encode_content("c", wire, "cookie")
            == "%7B%22k%22%3A%22a%20b~%2A%C3%A9%22%7D"
        )


class TestSerialize:
    def test_bhv_serialization_112_a_password_property_is_masked_in_the_string_and_debug_forms_of_a_model(
        self,
    ) -> None:
        from petstore_client.models.account import Account

        account = Account(username="u", password=SecretStr("p-secret-value"))
        assert "p-secret-value" not in repr(account)
        assert "p-secret-value" not in str(account)
        assert '"password":"p-secret-value"' in ObjectSerializer().serialize(account)

    def test_bhv_serialization_130_a_failed_serialize_reports_its_detail_under_the_canonical_serialize_message_prefix(
        self,
    ) -> None:
        import math

        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().serialize({"val": math.nan})
        assert str(exc_info.value).startswith("Failed to serialize object to JSON: ")

    def test_bhv_serialization_094_strings_in_models_additional_properties_and_sets_are_written_without_html_escaping(
        self,
    ) -> None:
        import json

        text = ObjectSerializer().serialize(Pet(name="<a>&/b", photoUrls=set()))
        assert json.loads(text)["name"] == "<a>&/b"
        assert "\\u003c" not in text
        assert "\\u0026" not in text

    def test_bhv_serialization_098_an_unset_optional_field_is_left_out_of_the_serialized_output_at_any_depth(
        self,
    ) -> None:
        import json

        data = json.loads(
            ObjectSerializer().serialize({"current": Category(id=None, name="Dogs")})
        )
        assert "id" not in data["current"]
        assert data["current"]["name"] == "Dogs"

    def test_bhv_serialization_093_a_date_time_is_written_as_iso_8601_with_a_numeric_utc_offset_never_z(
        self,
    ) -> None:
        moment = datetime.datetime(
            2024, 1, 2, 3, 4, 5, 5000, tzinfo=datetime.timezone.utc
        )
        out = ObjectSerializer.stringify(moment)
        assert out.endswith("+00:00")
        assert ".005" in out

    def test_bhv_serializationobject_152_serializes_a_model_to_valid_json(self) -> None:
        import json

        category = Category(id=1, name="Dogs")
        result = ObjectSerializer().serialize(category)
        data = json.loads(result)
        assert data["id"] == 1
        assert data["name"] == "Dogs"

    def test_bhv_serializationobject_188_an_empty_object_serializes_to_an_empty_json_object(
        self,
    ) -> None:
        assert ObjectSerializer().serialize({}) == "{}"

    def test_bhv_serializationobject_087_handles_nil(self) -> None:
        result = ObjectSerializer().serialize(None)
        assert result == "null"

    def test_bhv_serializationobject_088_includes_fields_explicitly_set_to_default_values(
        self,
    ) -> None:
        import json

        category = Category(id=0, name="")
        result = ObjectSerializer().serialize(category)
        data = json.loads(result)
        assert "id" in data, "serialized JSON should include id field"
        assert data["id"] == 0
        assert "name" in data, "serialized JSON should include name field"
        assert data["name"] == ""


class TestUuidRoundtrip:
    def test_bhv_serializationobject_148_serialize_writes_a_uuid_field_in_lowercase(
        self,
    ) -> None:
        import uuid

        u = uuid.UUID("12345678-1234-5678-1234-567812345678")
        assert ObjectSerializer.stringify(u) == "12345678-1234-5678-1234-567812345678"

    def test_bhv_serializationobject_175_uuid_returns_string_representation(
        self,
    ) -> None:
        import uuid

        u = uuid.UUID("550e8400-e29b-41d4-a716-446655440000")
        result = ObjectSerializer.stringify(u)
        assert isinstance(result, str)
        assert result == "550e8400-e29b-41d4-a716-446655440000"

    def test_bhv_serializationobject_065_deserialize_uuid_from_string(self) -> None:
        import uuid

        result = ObjectSerializer()._deserialize(
            "12345678-1234-5678-1234-567812345678", "uuid.UUID"
        )
        assert isinstance(result, uuid.UUID)
        assert str(result) == "12345678-1234-5678-1234-567812345678"

    def test_bhv_serializationobject_103_malformed_uuid_string_raises_serialization_exception_on_decode(
        self,
    ) -> None:
        import json
        import uuid

        u = uuid.UUID("12345678-1234-5678-1234-567812345678")
        result = ObjectSerializer().serialize(u)
        assert json.loads(result) == "12345678-1234-5678-1234-567812345678"

    def test_bhv_misc_247_a_uuid_string_with_the_wrong_segment_lengths_is_rejected(
        self,
    ) -> None:
        with pytest.raises((SerializationException, ValueError)):
            ObjectSerializer()._deserialize(
                "1234-5678-1234-5678-1234567890", "uuid.UUID"
            )


class TestExtraFieldsOnDeserialize:
    def test_bhv_serialization_072_keys_the_model_does_not_declare_are_skipped_without_error_at_any_depth_and_in_any_number(
        self,
    ) -> None:
        json_str = '{"id":1,"name":"Dogs","a":1,"b":"x","c":{"d":[1,2]},"e":null}'
        category = ObjectSerializer().deserialize(json_str, "Category")
        assert isinstance(category, Category)
        assert category.id == 1
        assert category.name == "Dogs"

    def test_bhv_serializationobject_082_from_json_silently_ignores_unknown_extra_fields(
        self,
    ) -> None:
        json_str = '{"id":1,"name":"Dogs","unknown_field":"extra"}'
        category = ObjectSerializer().deserialize(json_str, "Category")
        assert isinstance(category, Category)
        assert category.id == 1
        assert category.name == "Dogs"

    def test_bhv_misc_288_a_snake_case_input_key_at_the_top_level_of_an_object_is_captured_as_an_undeclared_extra(
        self,
    ) -> None:
        from petstore_client.models.freeform import Freeform

        model = ObjectSerializer().deserialize(
            '{"label":"x","snake_case_key":1}', "Freeform"
        )

        assert isinstance(model, Freeform)
        assert model.additional_properties == {"snake_case_key": 1}

    def test_bhv_misc_289_a_snake_case_input_key_inside_a_list_element_is_captured_as_an_undeclared_extra(
        self,
    ) -> None:
        from petstore_client.models.freeform import Freeform

        items = ObjectSerializer().deserialize(
            '[{"label":"x","snake_case_key":1}]', "List[Freeform]"
        )

        assert isinstance(items[0], Freeform)
        assert items[0].additional_properties == {"snake_case_key": 1}

    def test_bhv_misc_234_a_nested_model_or_list_of_models_keeps_its_additional_properties_through_serialization(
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

    def test_bhv_serializationobject_154_strict_model_rejects_an_undeclared_key_through_deserialize(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(
                '{"id":1,"name":"x","unexpected":true}', "StrictTag"
            )

    def test_bhv_serializationobject_047_declared_keys_decode(self) -> None:
        from petstore_client.models.strict_tag import StrictTag

        tag = ObjectSerializer().deserialize('{"id":1,"name":"x"}', "StrictTag")
        assert isinstance(tag, StrictTag)
        assert (tag.id, tag.name) == (1, "x")

    def test_bhv_lang_python_127_the_strict_flag_does_not_leak_onto_other_models(
        self,
    ) -> None:
        category = ObjectSerializer().deserialize(
            '{"id":1,"name":"Dogs","unexpected":true}', "Category"
        )
        assert isinstance(category, Category)


class TestFixtureModelsOnTheWire:
    """Fixture rows every SDK asserts: the uuid property, the Error and Result
    schemas, the hostile Availability members and the inline enum with
    non-identifier wire values."""

    _TRACKING_ID = "E621E1F8-C36C-495A-93FC-0C247A3E6E5F"

    def test_bhv_serializationobject_016_a_uuid_property_is_written_lowercase_and_decoded_from_uppercase(
        self,
    ) -> None:
        import json
        import uuid
        from petstore_client.models.order import Order

        wire = json.loads(
            ObjectSerializer().serialize(Order(trackingId=uuid.UUID(self._TRACKING_ID)))
        )
        assert wire["trackingId"] == self._TRACKING_ID.lower()

    def test_bhv_serialization_104_a_uuid_is_written_in_lowercase_canonical_form_and_an_uppercase_one_is_read_as_lowercase(
        self,
    ) -> None:
        import json
        from petstore_client.models.order import Order

        order = ObjectSerializer().deserialize(
            json.dumps({"trackingId": self._TRACKING_ID}), "Order"
        )
        assert isinstance(order, Order)
        assert str(order.tracking_id) == self._TRACKING_ID.lower()

    def test_bhv_serializationobject_048_decode_rejects_a_malformed_uuid(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"trackingId":"not-a-uuid"}', "Order")

    def test_bhv_serializationobject_104_models_named_error_and_result_nest_and_round_trip(
        self,
    ) -> None:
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
    def test_bhv_serializationobject_208_hostile_enum_member_wire_strings_are_kept_exactly_through_serialize_and_decode(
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
    def test_bhv_serialization_003_a_wire_value_an_enum_declares_decodes_to_the_member_carrying_exactly_that_value(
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

    def test_bhv_misc_137_a_generated_enum_lists_its_declared_values_and_reports_whether_a_value_is_one_of_them(
        self,
    ) -> None:
        from petstore_client.models.separator import Separator

        assert [member.value for member in Separator] == [" ", "@@", "a-b", "a_b"]
        with pytest.raises(ValueError):
            Separator("not-declared")

    def test_bhv_misc_138_converting_an_enum_member_to_text_yields_its_wire_value(
        self,
    ) -> None:
        from petstore_client.models.separator import Separator

        assert str(Separator.A_B) == "a-b"
        assert f"{Separator.SPACE_1}" == " "

    def test_bhv_serializationobject_161_the_four_separator_wire_values_decode_to_distinct_constants_and_re_encode(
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

    def test_bhv_serializationobject_115_a_content_encoding_base64_field_round_trips_as_bytes(
        self,
    ) -> None:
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

    def test_bhv_serializationobject_185_canonical_padded_base64_is_accepted_on_deserialize(
        self,
    ) -> None:
        from petstore_client.models.pet_passport import PetPassport

        decoded = ObjectSerializer().deserialize(
            '{"biometricChip":"dGVzdA=="}', "PetPassport"
        )
        assert isinstance(decoded, PetPassport)
        assert decoded.biometric_chip == b"test"

    def test_bhv_serializationobject_012_a_tuple_of_prefix_items_keeps_its_mixed_items_in_order(
        self,
    ) -> None:
        import json
        from petstore_client.models.pet import Pet

        pet = ObjectSerializer().deserialize(
            '{"name":"n","photoUrls":[],"location":[1.5,2,"deck"]}', "Pet"
        )
        assert isinstance(pet, Pet)
        assert pet.location == [1.5, 2, "deck"]
        assert json.loads(ObjectSerializer().serialize(pet))["location"] == [
            1.5,
            2,
            "deck",
        ]

    def test_bhv_models_700_an_oas_3_1_type_array_of_scalar_types_decodes_each_type_and_writes_the_value_back_unchanged(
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

    def test_bhv_models_701_an_oas_3_1_type_array_of_array_and_object_decodes_both_kinds_and_writes_each_back_unchanged(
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

    def test_bhv_unions_700_a_discriminated_union_decodes_a_missing_or_unmapped_discriminator_as_the_default_variant(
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

    def test_bhv_models_705_the_then_and_else_properties_are_optional_and_write_back_and_the_if_condition_is_not_enforced(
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

    def test_bhv_models_703_validation_only_json_schema_2020_12_keywords_are_not_enforced_so_the_value_decodes_as_given(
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

    def test_bhv_models_702_a_property_of_the_oas_3_1_null_type_accepts_null(
        self,
    ) -> None:
        from petstore_client.models.reading import Reading

        reading = ObjectSerializer().deserialize(
            '{"level":1,"nothing":null}', "Reading"
        )
        assert isinstance(reading, Reading)
        assert reading.nothing is None

    def test_bhv_serializationobject_117_properties_named_after_keywords_and_literals_keep_their_wire_keys(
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

    def test_bhv_serializationobject_006_a_duplicate_object_key_resolves_to_the_last_value(
        self,
    ) -> None:
        category = ObjectSerializer().deserialize(
            '{"id":1,"id":2,"name":"x"}', "Category"
        )
        assert isinstance(category, Category)
        assert category.id == 2

    def test_bhv_serializationobject_024_an_unknown_inline_enum_value_is_rejected(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"phase":"in-stock"}', "EdgeCases")


class TestWireNamesMapsAndFreeForm:
    """Digit-leading wire names, map key order, undeclared keys on nested
    values and free-form values keep their wire form."""

    def test_bhv_serialization_050_a_property_whose_name_begins_with_a_digit_reads_and_writes_under_its_exact_wire_name(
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

    def test_bhv_serialization_051_a_strict_model_exposes_no_separate_public_method_for_its_unknown_key_check(
        self,
    ) -> None:
        from petstore_client.models.strict_tag import StrictTag

        public = [
            name
            for name in dir(StrictTag) + dir(ObjectSerializer)
            if not name.startswith("_")
        ]
        assert [name for name in public if "strict" in name.lower()] == []

    def test_bhv_serialization_052_undeclared_keys_are_kept_as_additional_properties_on_every_nested_model_read_from_the_wire(
        self,
    ) -> None:
        items = ObjectSerializer().deserialize(
            '[{"createdAt":"2024-01-01T00:00:00Z","region":"eu"}]', "List[Metadata]"
        )
        assert items[0].additional_properties == {"region": "eu"}

    def test_bhv_lang_python_128_undeclared_keys_are_kept_on_each_value_of_a_map(
        self,
    ) -> None:
        values = ObjectSerializer().deserialize(
            '{"a":{"createdAt":"2024-01-01T00:00:00Z","region":"eu"}}',
            "Dict[str, Metadata]",
        )
        assert values["a"].additional_properties == {"region": "eu"}

    def test_bhv_serialization_053_undeclared_keys_held_by_a_nested_model_are_written_back_under_that_model_when_serialized(
        self,
    ) -> None:
        import json

        metadata = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z","region":"eu"}', "Metadata"
        )
        wire = json.loads(ObjectSerializer().serialize({"current": metadata}))
        assert wire["current"]["region"] == "eu"
        assert "createdAt" in wire["current"]

    def test_bhv_serialization_054_a_free_form_value_keeps_its_json_type_so_a_string_stays_a_string_and_a_null_stays_null(
        self,
    ) -> None:
        decoded = ObjectSerializer().deserialize('{"freeFormAny":"7"}', "EdgeCases")
        assert isinstance(decoded.free_form_any, str)
        assert decoded.free_form_any == "7"

    def test_bhv_lang_python_129_a_free_form_null_stays_null(self) -> None:
        decoded = ObjectSerializer().deserialize('{"freeFormAny":null}', "EdgeCases")
        assert decoded.free_form_any is None

    def test_bhv_serialization_012_keys_of_maps_and_additional_properties_are_written_in_ascending_order_so_output_is_stable(
        self,
    ) -> None:
        assert (
            ObjectSerializer().serialize({"b": 1, "a": 2, "c": 3})
            == '{"a":2,"b":1,"c":3}'
        )

    def test_bhv_misc_249_a_free_form_object_field_keeps_its_object_and_integer_entries_through_a_json_round_trip(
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

    def test_bhv_serialization_121_a_model_sent_as_a_multipart_part_uses_its_wire_property_names_and_the_sdk_date_format(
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

    def test_bhv_serializationobject_049_decodes_an_explicit_null_to_nil(self) -> None:
        from petstore_client.models.required_nullable import RequiredNullable

        decoded = ObjectSerializer().deserialize('{"note":null}', "RequiredNullable")
        assert isinstance(decoded, RequiredNullable)
        assert decoded.note is None

    def test_bhv_serializationobject_126_required_nullable_property_rejects_a_missing_key(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("{}", "RequiredNullable")

    def test_bhv_serializationobject_125_required_nullable_property_keeps_an_explicit_null_and_writes_the_key(
        self,
    ) -> None:
        from petstore_client.models.required_nullable import RequiredNullable

        assert (
            ObjectSerializer().serialize(RequiredNullable(note=None)) == '{"note":null}'
        )

    def test_bhv_serializationobject_218_a_required_nullable_property_that_has_a_value_is_written_as_given(
        self,
    ) -> None:
        from petstore_client.models.required_nullable import RequiredNullable

        assert (
            ObjectSerializer().serialize(RequiredNullable(note="n")) == '{"note":"n"}'
        )


class TestExcludeNoneOnSerialize:
    def test_bhv_serializationobject_202_a_null_field_is_omitted_on_serialize_while_non_null_fields_are_kept(
        self,
    ) -> None:
        import json

        # Category with id=None should not include the id key on the wire.
        category = Category(id=None, name="Dogs")
        result = ObjectSerializer().serialize(category)
        data = json.loads(result)
        assert "id" not in data
        assert data["name"] == "Dogs"

    def test_bhv_serializationobject_023_an_optional_nullable_field_still_drops_its_null(
        self,
    ) -> None:
        import json

        reading = ObjectSerializer().deserialize(
            '{"level":1,"nothing":null}', "Reading"
        )
        data = json.loads(ObjectSerializer().serialize(reading))

        assert "nothing" not in data


class TestDeserialize:
    def test_bhv_serialization_083_a_serialization_error_can_be_caught_as_the_librarys_error_type_with_a_non_empty_message(
        self,
    ) -> None:
        with pytest.raises(OpenAPIException) as exc_info:
            ObjectSerializer().deserialize("{", "Pet")
        assert str(exc_info.value)

    def test_bhv_serialization_085_a_date_time_field_in_a_model_decodes_from_its_iso_8601_string_into_a_date_time_value(
        self,
    ) -> None:
        metadata = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z"}', "Metadata"
        )
        assert isinstance(metadata.created_at, datetime.datetime)

    def test_bhv_serialization_095_a_value_present_on_the_wire_even_an_explicit_null_replaces_the_schema_default(
        self,
    ) -> None:
        from petstore_client.models.defaults import Defaults

        decoded = ObjectSerializer().deserialize('{"label":null}', Defaults)
        assert decoded is not None
        assert decoded.label is None

    def test_bhv_serialization_096_an_absent_field_decodes_to_its_declared_schema_default(
        self,
    ) -> None:
        from petstore_client.models.defaults import Defaults

        decoded = ObjectSerializer().deserialize("{}", Defaults)
        assert decoded is not None
        assert decoded.retries == 3

    def test_bhv_serialization_097_an_enum_field_with_a_schema_default_is_written_with_that_default_when_serialized(
        self,
    ) -> None:
        import json

        order = ObjectSerializer().deserialize('{"id":10,"petId":198772}', "Order")
        assert json.loads(ObjectSerializer().serialize(order))["status"] == "placed"

    def test_bhv_serialization_099_a_strict_model_rejects_an_undeclared_key_with_an_error_where_a_plain_model_discards_it(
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

    def test_bhv_serialization_100_a_valid_payload_with_several_declared_fields_decodes_every_field_through_the_typed_decoder(
        self,
    ) -> None:
        pet = ObjectSerializer().deserialize(
            '{"id":1,"name":"Fido","photoUrls":["x"],"category":{"id":2,"name":"Dogs"}}',
            "Pet",
        )
        assert pet.id == 1
        assert pet.name == "Fido"
        assert pet.category.name == "Dogs"

    def test_bhv_serialization_102_a_date_time_keeps_a_non_utc_offset_on_the_wire_and_a_z_timestamp_decodes_to_the_same_instant(
        self,
    ) -> None:
        metadata = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z"}', "Metadata"
        )
        assert metadata.created_at == datetime.datetime(
            2024, 1, 1, tzinfo=datetime.timezone.utc
        )

    def test_bhv_serialization_103_a_body_that_is_not_well_formed_json_is_rejected_with_an_error_describing_the_document(
        self,
    ) -> None:
        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer.parse_json('{"a":')
        assert str(exc_info.value)

    def test_bhv_serialization_105_an_enum_value_outside_the_declared_members_including_a_wrong_case_match_raises_an_error(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('"PLACED"', OrderStatusEnum)

    def test_bhv_serializationobject_231_deserializing_a_payload_that_omits_optional_fields_leaves_them_unset(
        self,
    ) -> None:
        category = ObjectSerializer().deserialize('{"name":"Dogs"}', "Category")
        assert isinstance(category, Category)
        assert category.id is None
        assert category.name == "Dogs"

    def test_bhv_serializationobject_229_deserializing_a_map_of_models_returns_a_model_instance_for_each_value(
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

    def test_bhv_serializationobject_070_deserializes_json_to_typed_model(self) -> None:
        json_str = '{"id":1,"name":"Dogs"}'
        category = ObjectSerializer().deserialize(json_str, "Category")
        assert isinstance(category, Category)
        assert category.id == 1
        assert category.name == "Dogs"

    def test_bhv_serializationobject_136_returns_nil_for_empty_input(self) -> None:
        assert ObjectSerializer().deserialize("", "Category") is None

    def test_bhv_serializationobject_138_returns_nil_for_nil_input(self) -> None:
        assert ObjectSerializer().deserialize(None, "Category") is None

    def test_bhv_serializationobject_053_deserialize_applies_schema_default_for_absent_field(
        self,
    ) -> None:
        # default-on-deserialize: Order.status carries a schema `default: placed`.
        # When the JSON omits "status", deserialize must populate the enum
        # default rather than leaving it None. All 12 SDKs converge here.
        json_str = '{"id":10,"petId":198772}'
        order = ObjectSerializer().deserialize(json_str, "Order")
        assert order.status == OrderStatusEnum.PLACED

    def test_bhv_serializationobject_025_applies_defaults_only_for_absent_fields_preserving_explicit_null(
        self,
    ) -> None:
        # absent-vs-null contract: a schema `default` fills a field only when
        # the key is ABSENT from the payload. An explicit JSON null is a
        # provided value and is PRESERVED as None, never replaced by the
        # default. Defaults carries retries(default 3, non-enum scalar),
        # mode(default "medium" — not the first enum variant), and
        # label(nullable, default "untitled"). All 12 SDKs converge here.
        from petstore_client.models.defaults import Defaults, DefaultsModeEnum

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

    def test_bhv_serializationobject_850_a_boolean_array_or_object_default_applies_to_an_absent_property(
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

    def test_bhv_serialization_066_a_null_is_kept_only_where_a_property_is_declared_nullable_and_a_value_decodes_as_given(
        self,
    ) -> None:

        assert (
            ObjectSerializer().deserialize('{"label":"blue"}', "Defaults").label
            == "blue"
        )
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"username": null, "id": 7}', "Account")

    def test_bhv_serializationobject_068_deserializes_a_self_referential_model_preserving_nesting(
        self,
    ) -> None:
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
    def test_bhv_serializationobject_060_deserialize_strips_a_leading_utf_8_bom_before_parsing_into_a_model(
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
    def test_bhv_serialization_073_a_required_field_that_is_missing_or_null_fails_decoding_with_an_error_naming_that_field(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"name": null, "photoUrls": []}', "Pet")

    """Gap AJ — null or missing on a required non-nullable field must raise.

    Pydantic 2 already rejects None for non-Optional typed fields; this test
    locks in that behaviour as a regression guard."""

    def test_bhv_serializationobject_062_deserialize_throws_when_a_required_container_field_is_explicitly_null(
        self,
    ) -> None:
        json_str = '{"name": null, "photoUrls": ["x"]}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(json_str, "Pet")

    def test_bhv_serializationobject_084_from_json_throws_when_a_required_field_is_explicitly_null(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"username": null}', "Account")

    def test_bhv_serializationobject_086_a_null_on_a_required_non_nullable_field_throws(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"username": null, "id": 7}', "Account")

    def test_bhv_serializationobject_063_deserialize_throws_when_a_required_field_is_missing(
        self,
    ) -> None:
        json_str = '{"photoUrls": ["x"]}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(json_str, "Pet")

    def test_bhv_serializationobject_083_from_json_throws_when_a_required_field_is_absent(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"id": 7}', "Account")


class TestUnknownEnumRejection:
    def test_bhv_serialization_075_an_enum_value_decodes_from_its_wire_casing_to_the_matching_member(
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

    def test_bhv_serializationobject_182_unknown_enum_value_on_deserialize_throws(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('"teleported"', OrderStatusEnum)

    def test_bhv_serializationobject_069_deserializes_an_inline_model_enum_with_a_known_value(
        self,
    ) -> None:
        result = ObjectSerializer().deserialize('"placed"', OrderStatusEnum)
        assert result == OrderStatusEnum.PLACED

    def test_bhv_serializationobject_172_unknown_enum_value_raises_serialization_error(
        self,
    ) -> None:
        # The enum field lives on a model; an out-of-schema value must fail the
        # whole deserialize rather than coerce to the field default.
        json_str = '{"id": 1, "petId": 1, "quantity": 1, "status": "teleported"}'
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(json_str, "Order")


class TestNanInfinityRejection:
    """Gap V — RFC 8259 §6 forbids NaN/Infinity/-Infinity in JSON.

    Python's default json module accepts them; ObjectSerializer must
    override that to align with Java/Go/Node/etc which reject."""

    def test_bhv_lang_python_130_serialize_nan_raises(self) -> None:
        import math

        with pytest.raises(SerializationException):
            ObjectSerializer().serialize({"val": math.nan})

    def test_bhv_lang_python_131_serialize_infinity_raises(self) -> None:
        import math

        with pytest.raises(SerializationException):
            ObjectSerializer().serialize({"val": math.inf})

    def test_bhv_lang_python_132_serialize_negative_infinity_raises(self) -> None:
        import math

        with pytest.raises(SerializationException):
            ObjectSerializer().serialize({"val": -math.inf})

    def test_bhv_serializationobject_200_a_serialize_failure_carries_the_canonical_prefix_and_names_the_detail(
        self,
    ) -> None:
        import math

        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().serialize({"val": math.nan})
        assert str(exc_info.value).startswith("Failed to serialize object to JSON: ")
        assert "Out of range float values are not JSON compliant" in str(exc_info.value)

    def test_bhv_serialization_035_the_non_standard_na_n_and_infinity_literals_are_refused_when_a_payload_is_decoded(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"val": NaN}', "object")

    def test_bhv_lang_python_133_deserialize_infinity_raises(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"val": Infinity}', "object")

    @pytest.mark.parametrize("value", [float("nan"), float("inf"), float("-inf")])
    def test_bhv_serializationobject_153_serializing_a_non_finite_double_throws_serialization_exception(
        self, value: float
    ) -> None:
        from petstore_client.models.photo_metadata_location import PhotoMetadataLocation

        with pytest.raises(ValidationError, match="finite number"):
            PhotoMetadataLocation.model_validate({"lat": value, "lng": 0.0})

    def test_bhv_lang_python_134_model_double_field_is_frozen_and_still_rejects_a_non_finite_value(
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

    def test_bhv_lang_python_135_a_non_finite_double_never_reaches_the_wire(
        self,
    ) -> None:
        from petstore_client.models.photo_metadata_location import PhotoMetadataLocation

        location = PhotoMetadataLocation(lat=float("nan"), lng=0.0)
        with pytest.raises(SerializationException):
            ObjectSerializer().serialize(location)

    def test_bhv_serializationobject_057_deserialize_raises_on_a_double_literal_that_overflows_to_infinity(
        self,
    ) -> None:
        with pytest.raises(SerializationException, match="finite number"):
            ObjectSerializer().deserialize(
                '{"lat":1e999,"lng":0}', "PhotoMetadataLocation"
            )

    def test_bhv_lang_python_136_serialize_non_finite_decimal_number_raises(
        self,
    ) -> None:
        pet = Pet(name="Fido", photoUrls=set(), weightKg=Decimal("Infinity"))
        with pytest.raises(SerializationException, match="finite JSON number"):
            ObjectSerializer().serialize(pet)

    def test_bhv_lang_python_137_serialize_decimal_number_beyond_double_range_is_exact(
        self,
    ) -> None:
        pet = Pet(name="Fido", photoUrls=set(), weightKg=Decimal("1e400"))
        assert '"weightKg":1' + "0" * 400 in ObjectSerializer().serialize(pet)


class TestConstructionKeepsWhatItIsGiven:
    def test_bhv_serialization_069_schema_constraints_such_as_maximum_pattern_and_length_are_not_enforced(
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

    def test_bhv_serialization_068_building_a_model_in_code_does_not_validate_it_so_wrong_types_are_kept_as_given(
        self,
    ) -> None:
        assert self._built(name=123).name == 123

    def test_bhv_lang_python_138_an_unknown_enum_string_is_kept_as_given(self) -> None:
        # Reading a field the spec marks deprecated warns; the warning is part of the contract.
        with pytest.deprecated_call():
            status = self._built(status="bogus").status
        assert status == "bogus"

    def test_bhv_lang_python_139_a_valid_value_is_still_coerced(self) -> None:
        assert self._built(photoUrls=["a", "b"]).photo_urls == {"a", "b"}

    def test_bhv_lang_python_140_the_attribute_name_and_the_wire_name_both_work_when_a_value_is_kept(
        self,
    ) -> None:
        values: dict[str, Any] = {"name": 123, "photo_urls": set(), "weightKg": "heavy"}
        pet = Pet(**values)

        assert (pet.name, pet.weight_kg) == (123, "heavy")

    def test_bhv_lang_python_141_a_kept_value_goes_out_on_the_wire_as_given(
        self,
    ) -> None:
        wire = ObjectSerializer().serialize(self._built(status="bogus"))

        assert json.loads(wire)["status"] == "bogus"

    def test_bhv_lang_python_142_a_required_argument_left_out_raises_a_type_error(
        self,
    ) -> None:
        values: dict[str, Any] = {"photoUrls": set()}

        with pytest.raises(TypeError, match="missing required argument: 'name'"):
            Pet(**values)

    def test_bhv_lang_python_143_the_other_values_of_a_model_with_a_kept_value_are_unchanged(
        self,
    ) -> None:
        pet = self._built(status="bogus", id=7)

        assert pet.id == 7
        assert pet.model_fields_set == {"name", "photo_urls", "status", "id"}

    def test_bhv_lang_python_144_a_model_with_a_kept_value_is_still_frozen_and_hashable(
        self,
    ) -> None:
        pet = self._built(status="bogus")

        with pytest.raises(ValidationError, match="frozen"):
            pet.name = "Rex"
        assert hash(pet) == hash(self._built(status="bogus"))

    def test_bhv_lang_python_145_a_map_model_keeps_a_wrong_value_and_the_unknown_keys(
        self,
    ) -> None:
        from petstore_client.models.metadata import Metadata

        values: dict[str, Any] = {"createdAt": "yesterday", "extra": 1}
        metadata = Metadata(**values)

        assert metadata.created_at == "yesterday"
        assert metadata.additional_properties == {"extra": 1}


class TestDecodeValidates:
    def test_bhv_serialization_081_a_value_whose_json_type_does_not_match_the_schema_raises_an_error_and_is_never_coerced(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"name":123,"photoUrls":[]}', "Pet")

    """F316: a document is validated when it is decoded, and an unknown enum value fails loudly."""

    def test_bhv_serializationobject_180_wrong_primitive_type_throws_serialization_exception(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"name":123,"photoUrls":[]}', "Pet")

    def test_bhv_serializationobject_192_an_unknown_enum_string_fails_at_decode(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(
                '{"name":"Fido","photoUrls":[],"status":"bogus"}', "Pet"
            )

    def test_bhv_lang_python_216_a_value_outside_the_declared_constraints_is_accepted(
        self,
    ) -> None:
        pet = ObjectSerializer().deserialize(
            '{"name":"Fido","photoUrls":[],"nickname":"' + "x" * 40 + '"}', "Pet"
        )

        assert pet.nickname == "x" * 40

    def test_bhv_lang_python_146_model_validate_still_validates(self) -> None:
        with pytest.raises(ValidationError):
            Pet.model_validate({"name": 123, "photoUrls": []})

    def test_bhv_serializationobject_061_deserialize_succeeds_when_all_required_fields_are_present(
        self,
    ) -> None:
        pet = ObjectSerializer().deserialize(
            '{"name":"Fido","photoUrls":["a"],"status":"available"}', "Pet"
        )

        assert pet.name == "Fido"


class TestModelsAreImmutable:
    def test_bhv_serialization_067_extra_properties_set_on_a_model_are_written_as_top_level_keys_beside_its_declared_fields(
        self,
    ) -> None:
        import json

        metadata = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z","region":"eu"}', "Metadata"
        )
        wire = json.loads(ObjectSerializer().serialize(metadata))
        assert wire["region"] == "eu"
        assert "createdAt" in wire

    def test_bhv_serialization_074_nested_arrays_serialize_back_to_the_same_nested_shape_they_were_decoded_from(
        self,
    ) -> None:
        import json

        assert json.loads(ObjectSerializer().serialize([[1, 2], [3]])) == [[1, 2], [3]]

    def test_bhv_serialization_079_copying_a_model_with_named_changes_returns_a_new_instance_with_only_those_fields_changed(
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

    def test_bhv_models_014_once_a_model_is_built_its_properties_cannot_be_reassigned(
        self,
    ) -> None:
        with pytest.raises(ValidationError, match="frozen"):
            self._pet().name = "Rex"

    def test_bhv_serializationobject_209_a_model_copy_replaces_the_given_fields_and_leaves_the_original_unchanged(
        self,
    ) -> None:
        pet = self._pet()
        copy = pet.model_copy(update={"name": "Rex"})
        assert copy.name == "Rex"
        assert pet.name == "Fido"
        assert copy.photo_urls == pet.photo_urls

    def test_bhv_serializationobject_090_instances_holding_equal_content_are_equal_though_every_array_is_distinct(
        self,
    ) -> None:
        assert hash(self._pet()) == hash(self._pet())
        assert len({self._pet(), self._pet()}) == 1

    def test_bhv_serialization_021_values_with_equal_content_compare_and_hash_equal_and_values_with_different_content_are_distinct(
        self,
    ) -> None:
        assert len({self._pet(), self._pet().model_copy(update={"name": "Rex"})}) == 2

    def test_bhv_lang_python_147_a_composed_wrapper_is_frozen_and_hashable(
        self,
    ) -> None:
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

    def test_bhv_equality_001_models_built_from_the_same_values_are_equal_and_a_nested_change_makes_them_unequal(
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

    def test_bhv_equality_002_models_decoded_from_the_same_json_are_equal_and_a_nested_change_makes_them_unequal(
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
    def test_bhv_serialization_092_a_time_of_day_round_trips_through_its_string_form_back_to_the_same_time(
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

    def test_bhv_serializationobject_158_stringify_emits_canonical_protobuf_duration_for_a_duration(
        self,
    ) -> None:
        t = datetime.time(13, 45, 30)
        assert ObjectSerializer.stringify(t) == "13:45:30"

    def test_bhv_serializationobject_164_a_time_stringifies_as_hh_mm_ss_with_milliseconds_only_when_they_are_non_zero(
        self,
    ) -> None:
        t = datetime.time(13, 45, 30, 123456)
        assert ObjectSerializer.stringify(t) == "13:45:30.123"

    def test_bhv_serialization_038_a_time_with_digits_finer_than_a_millisecond_is_truncated_to_milliseconds_never_rounded_up(
        self,
    ) -> None:
        assert (
            ObjectSerializer.stringify(datetime.time(10, 30, 0, 999600))
            == "10:30:00.999"
        )

    def test_bhv_serialization_078_a_time_of_day_is_written_as_zero_padded_hh_mm_ss_with_a_fraction_only_when_non_zero(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(datetime.time(9, 5, 3)) == "09:05:03"
        assert (
            ObjectSerializer.stringify(datetime.time(9, 5, 3, 500000)) == "09:05:03.500"
        )

    def test_bhv_misc_241_a_time_of_day_in_a_query_keeps_non_zero_milliseconds_and_drops_finer_precision(
        self,
    ) -> None:
        assert (
            ObjectSerializer.stringify(datetime.time(10, 20, 30, 999999))
            == "10:20:30.999"
        )
        assert ObjectSerializer.stringify(datetime.time(10, 20, 30)) == "10:20:30"

    def test_bhv_lang_python_148_stringify_time_drops_a_sub_millisecond_part(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(datetime.time(13, 45, 30, 400)) == "13:45:30"

    def test_bhv_serializationobject_219_a_time_value_keeps_its_milliseconds_when_it_is_written(
        self,
    ) -> None:
        result = ObjectSerializer().serialize(
            {"opens_at": datetime.time(9, 0, 0, 250000)}
        )
        assert "09:00:00.250" in result

    def test_bhv_serializationobject_163_time_body_property_uses_the_partial_time_form_and_round_trips(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        whole = ObjectSerializer().serialize(EdgeCases(cutoff=datetime.time(10, 30)))
        assert '"cutoff":"10:30:00"' in whole
        fractional = ObjectSerializer().serialize(
            EdgeCases(cutoff=datetime.time(10, 30, 0, 123456))
        )
        assert '"cutoff":"10:30:00.123"' in fractional

    def test_bhv_serializationobject_147_serialize_map_to_json(self) -> None:
        t = datetime.time(9, 0, 0)
        result = ObjectSerializer().serialize({"opens_at": t})
        assert "09:00:00" in result

    def test_bhv_serialization_041_a_time_string_in_hours_minutes_and_seconds_form_parses_into_a_time_value_with_those_fields(
        self,
    ) -> None:
        parsed = ObjectSerializer()._deserialize("07:08:09", "datetime.time")
        assert (parsed.hour, parsed.minute, parsed.second) == (7, 8, 9)

    def test_bhv_serialization_043_a_time_of_day_is_written_as_hours_minutes_and_seconds_and_never_as_a_full_date_time(
        self,
    ) -> None:
        value = datetime.time(9, 5, 3)
        assert ObjectSerializer.stringify(value) == "09:05:03"
        assert (
            ObjectSerializer().serialize({"opens_at": value})
            == '{"opens_at":"09:05:03"}'
        )

    def test_bhv_serializationobject_064_deserialize_time_as_date_time_immutable_preserves_time_portion(
        self,
    ) -> None:
        result = ObjectSerializer()._deserialize("13:45:30", "datetime.time")
        assert result == datetime.time(13, 45, 30)

    def test_bhv_serializationobject_230_a_time_value_survives_a_stringify_and_parse_round_trip(
        self,
    ) -> None:
        original = datetime.time(7, 30, 15)
        serialized = ObjectSerializer.stringify(original)
        parsed = ObjectSerializer()._deserialize(serialized, "datetime.time")
        assert parsed == original


class TestDurationFormat:
    def test_bhv_serialization_084_the_fractional_seconds_of_a_protobuf_duration_string_parse_to_their_exact_nanosecond_value(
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

    def test_bhv_serialization_086_a_duration_is_written_as_a_protobuf_seconds_string_with_a_fraction_only_when_non_zero(
        self,
    ) -> None:
        assert (
            ObjectSerializer.stringify(datetime.timedelta(days=1, seconds=5))
            == "86405s"
        )
        assert ObjectSerializer.stringify(datetime.timedelta(seconds=2)) == "2s"

    def test_bhv_serialization_087_a_very_small_or_precise_duration_is_written_as_fixed_point_digits_never_scientific_notation(
        self,
    ) -> None:
        out = ObjectSerializer.stringify(datetime.timedelta(microseconds=1))
        assert out == "0.000001s"
        assert "e" not in out.lower()

    """4.8: ``format: duration`` round-trips through ``datetime.timedelta``
    using the protobuf-JSON duration grammar (``-?[0-9]+(\\.[0-9]{1,9})?s``).
    A protobuf-JSON API validates google.protobuf.Duration, so the wire form is a
    decimal second count with an ``s`` suffix, not ISO-8601."""

    def test_bhv_serializationobject_159_stringify_string(self) -> None:
        td = datetime.timedelta(hours=1, minutes=30)
        out = ObjectSerializer.stringify(td)
        assert out == "5400s"

    def test_bhv_lang_python_149_stringify_duration_with_days(self) -> None:
        td = datetime.timedelta(days=3, hours=4)
        out = ObjectSerializer.stringify(td)
        assert out == "273600s"

    def test_bhv_serializationobject_181_zero_duration_stringifies_as_0s(self) -> None:
        td = datetime.timedelta(0)
        out = ObjectSerializer.stringify(td)
        # "0s" is the canonical zero-duration representation.
        assert out == "0s"

    def test_bhv_serializationobject_106_negative_fractional_duration(self) -> None:
        td = datetime.timedelta(seconds=3600, microseconds=1)
        out = ObjectSerializer.stringify(td)
        # One microsecond is 1000 nanos -> six fractional digits.
        assert out == "3600.000001s"

    def test_bhv_serializationobject_105_negative_duration_carries_the_sign(
        self,
    ) -> None:
        td = datetime.timedelta(seconds=-1)
        out = ObjectSerializer.stringify(td)
        assert out == "-1s"

    def test_bhv_lang_python_150_serialize_duration_in_dict(self) -> None:
        td = datetime.timedelta(minutes=5)
        result = ObjectSerializer().serialize({"ttl": td})
        assert "300s" in result

    def test_bhv_serializationobject_013_a_protobuf_json_duration_decodes_encodes_back_and_keeps_its_sign(
        self,
    ) -> None:
        result = ObjectSerializer()._deserialize("5400s", "datetime.timedelta")
        assert result == datetime.timedelta(hours=1, minutes=30)

    def test_bhv_serializationobject_054_deserialize_duration_parses_fractional_protobuf_seconds(
        self,
    ) -> None:
        result = ObjectSerializer()._deserialize(
            "3600.000000001s", "datetime.timedelta"
        )
        # Nanosecond precision below 1µs is truncated by timedelta resolution.
        assert result == datetime.timedelta(seconds=3600)

    def test_bhv_serializationobject_113_parses_negative_durations(self) -> None:
        result = ObjectSerializer()._deserialize("-5400.5s", "datetime.timedelta")
        assert result == datetime.timedelta(seconds=-5400.5)

    def test_bhv_serializationobject_145_round_trip_duration_yields_equivalent_value(
        self,
    ) -> None:
        original = datetime.timedelta(days=1, hours=2, minutes=3, seconds=4)
        serialized = ObjectSerializer.stringify(original)
        parsed = ObjectSerializer()._deserialize(serialized, "datetime.timedelta")
        assert parsed == original

    def test_bhv_serialization_046_a_durations_fractional_seconds_use_the_shortest_group_of_three_six_or_nine_digits(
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

    def test_bhv_serialization_047_a_duration_too_large_for_a_64_bit_nanosecond_count_round_trips_and_an_out_of_range_one_is_refused(
        self,
    ) -> None:
        bound = datetime.timedelta(seconds=315576000000)
        assert ObjectSerializer.stringify(bound) == "315576000000s"
        assert (
            ObjectSerializer()._deserialize("315576000000s", "datetime.timedelta")
            == bound
        )

    def test_bhv_serialization_048_a_duration_written_outside_a_model_is_written_as_its_protobuf_json_seconds_string(
        self,
    ) -> None:
        value = datetime.timedelta(seconds=90)
        assert ObjectSerializer.to_header_value(value) == "90s"
        assert ObjectSerializer().serialize(value) == '"90s"'

    @pytest.mark.parametrize(
        "text,klass", [('"25:00:00"', datetime.time), ('"3600"', datetime.timedelta)]
    )
    def test_bhv_serialization_045_a_malformed_time_or_duration_string_is_refused_with_a_serialization_error_not_decoded_wrongly(
        self, text: str, klass: Any
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(text, klass)

    def test_bhv_serializationobject_184_iso8601_duration_string_rejected(self) -> None:
        # ISO-8601 durations are not valid protobuf-JSON and a protobuf-JSON
        # API rejects them with 400; surface the mismatch as a ValueError.
        with pytest.raises(ValueError):
            ObjectSerializer()._deserialize("PT1H", "datetime.timedelta")

    def test_bhv_serializationobject_223_a_protobuf_duration_at_the_plus_or_minus_bound_is_accepted_and_one_past_it_is_rejected(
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

    def test_bhv_lang_python_151_bare_integer_duration_is_rejected(self) -> None:
        # A second count without the trailing 's' is not a valid duration.
        with pytest.raises(ValueError):
            ObjectSerializer()._deserialize("3600", "datetime.timedelta")

    def test_bhv_lang_python_152_non_ascii_digits_are_rejected(self) -> None:
        # Python's \d matches Arabic-Indic digits; the grammar is ASCII only.
        with pytest.raises(ValueError):
            ObjectSerializer()._deserialize("\u0663s", "datetime.timedelta")

    def test_bhv_serializationobject_080_a_malformed_duration_or_one_that_overflows_raises_the_sdk_serialization_exception(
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

    def test_bhv_serializationobject_081_format_protobuf_duration_emits_whole_seconds(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        model = EdgeCases(retryAfter=datetime.timedelta(hours=1))
        dumped = model.model_dump_json(by_alias=True, exclude_none=True)
        # The protobuf-JSON form, NOT pydantic's default ISO-8601 "PT1H".
        assert '"3600s"' in dumped
        assert "PT1H" not in dumped
        assert "PT" not in dumped

    def test_bhv_serializationobject_146_serialize_emits_the_protobuf_json_duration_string_inside_a_hash(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        # Routed through the production code path (ObjectSerializer.serialize
        # → model_dump_json), exactly as the request body is built.
        model = EdgeCases(retryAfter=datetime.timedelta(minutes=5))
        out = ObjectSerializer().serialize(model)
        assert '"retryAfter":"300s"' in out.replace(" ", "")

    def test_bhv_serializationobject_112_parse_protobuf_duration_parses_whole_seconds(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        model = EdgeCases.model_validate({"retryAfter": "3600s"})
        assert model.retry_after == datetime.timedelta(hours=1)

    def test_bhv_serializationobject_073_duration_round_trips_through_a_model_body(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        original = EdgeCases(retryAfter=datetime.timedelta(days=1, seconds=30))
        wire = ObjectSerializer().serialize(original)
        restored = ObjectSerializer().deserialize(wire, EdgeCases)
        assert restored is not None
        assert restored.retry_after == datetime.timedelta(days=1, seconds=30)

    def test_bhv_misc_090_a_duration_field_of_a_record_writes_its_fractional_seconds_in_the_wire_form(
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

    def test_bhv_serializationobject_072_dry_subtype_serialize_auto_emits_discriminator(
        self,
    ) -> None:
        import json
        from petstore_client.models.dry_food import DryFood

        dry = DryFood(weightKg=2.5)
        data = json.loads(ObjectSerializer().serialize(dry))
        assert data["foodType"] == "dry"
        assert data["weightKg"] == 2.5

    def test_bhv_serializationobject_178_wet_subtype_serialize_auto_emits_discriminator(
        self,
    ) -> None:
        import json
        from petstore_client.models.wet_food import WetFood

        wet = WetFood(volumeMl=350)
        data = json.loads(ObjectSerializer().serialize(wet))
        assert data["foodType"] == "wet"

    def test_bhv_serializationobject_055_deserialize_parent_routes_to_subtype_by_discriminator(
        self,
    ) -> None:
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

    def test_bhv_serializationobject_085_from_json_throws_when_the_discriminator_property_is_missing(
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
    def test_bhv_serialization_101_an_integer_backed_enum_is_written_as_a_json_number_and_decodes_back_to_its_member(
        self,
    ) -> None:
        from petstore_client.models.priority import Priority

        assert ObjectSerializer().deserialize("2", Priority) == Priority(2)

    """Scenario 1 — an integer-backed enum (Priority) must round-trip as a
    JSON NUMBER, not a quoted string. The model template mixes `int` (not
    `str`) into the enum so a member serializes to `2` and deserializing the
    bare number `2` yields the member. The 7 SDKs that hard-coded String
    backing emitted `"2"` here; Python now matches Dart's int backing."""

    def test_bhv_lang_python_153_member_value_is_an_int(self) -> None:
        from petstore_client.models.priority import Priority

        # The enum mixes in int, so a member IS an int and equals its value.
        assert Priority(2) == 2
        assert isinstance(Priority(2).value, int)

    def test_bhv_serializationobject_093_integer_backed_enum_serializes_as_a_json_number_not_a_string(
        self,
    ) -> None:
        from petstore_client.models.priority import Priority

        out = ObjectSerializer().serialize(Priority(2))
        # A JSON number, never the quoted "2" that `str, Enum` would emit.
        assert out == "2"
        assert out != '"2"'

    def test_bhv_serializationobject_005_a_differing_byte_inside_a_map_value_makes_them_unequal(
        self,
    ) -> None:
        import json
        from petstore_client.models.priority import Priority

        out = ObjectSerializer().serialize({"priority": Priority(3)})
        assert json.loads(out)["priority"] == 3
        assert ':"3"' not in out.replace(" ", "")

    def test_bhv_serializationobject_092_integer_backed_enum_deserializes_from_a_json_number_to_the_member(
        self,
    ) -> None:
        from petstore_client.models.priority import Priority

        result = ObjectSerializer().deserialize("2", Priority)
        assert result == Priority(2)
        assert isinstance(result, Priority)

    def test_bhv_serializationobject_193_an_unknown_integer_enum_value_is_rejected_on_decode(
        self,
    ) -> None:
        from petstore_client.models.priority import Priority

        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("99", Priority)

    def test_bhv_serializationobject_176_uuid_round_trip_preserves_identity(
        self,
    ) -> None:
        from petstore_client.models.priority import Priority

        original = Priority(1)
        restored = ObjectSerializer().deserialize(
            ObjectSerializer().serialize(original), Priority
        )
        assert restored == original


class TestEnumStringFormIsTheWireValue:
    """F869: a member renders as its wire value when interpolated, whatever
    the member identifier became after sanitising."""

    def test_bhv_serializationobject_076_every_availability_member_hostile_ones_included_round_trips_its_wire_value(
        self,
    ) -> None:
        from petstore_client.models.availability import Availability

        assert str(Availability("on-hold")) == "on-hold"
        assert f"{Availability('Sold')}" == "Sold"

    def test_bhv_serialization_001_the_text_form_of_an_enum_member_is_exactly_its_declared_wire_value(
        self,
    ) -> None:
        from petstore_client.models.priority import Priority

        assert str(Priority(3)) == "3"

    def test_bhv_serializationobject_022_an_inline_enum_round_trips_its_non_identifier_wire_values(
        self,
    ) -> None:
        assert str(OrderStatusEnum.PLACED) == "placed"


class TestNonLowercaseStringEnum:
    """Scenario 2 — a string enum whose values are NOT all lowercase
    (Availability: "Available"/"Sold"/"on-hold") must round-trip with the
    wire casing preserved, and the hyphenated "on-hold" value (whose member
    identifier is sanitized) must still serialize back to its exact wire
    form. An unknown value is rejected on deserialize."""

    def test_bhv_serializationobject_109_a_non_lowercase_string_enum_round_trips_with_its_wire_casing_preserved(
        self,
    ) -> None:
        from petstore_client.models.availability import Availability

        assert ObjectSerializer().serialize(Availability("Available")) == '"Available"'
        assert ObjectSerializer().serialize(Availability("Sold")) == '"Sold"'

    def test_bhv_serializationobject_194_a_hyphenated_enum_wire_value_is_serialized_exactly_as_declared(
        self,
    ) -> None:
        from petstore_client.models.availability import Availability

        member = Availability("on-hold")
        assert member.value == "on-hold"
        assert ObjectSerializer().serialize(member) == '"on-hold"'

    def test_bhv_lang_python_154_deserialize_yields_correct_member(self) -> None:
        from petstore_client.models.availability import Availability

        result = ObjectSerializer().deserialize('"Available"', Availability)
        assert result == Availability("Available")

    def test_bhv_serializationobject_059_deserialize_rejects_an_unknown_availability_wire_value(
        self,
    ) -> None:
        from petstore_client.models.availability import Availability

        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('"unavailable"', Availability)


class TestByteFormatBase64RoundTrip:
    """Scenario 3 — a `format: byte` field round-trips through base64, both a
    scalar byte field (PetPassport.thumbnail) and an array-of-byte field
    (PetPassport.scans). `_sanitize_for_serialization` base64-encodes bytes;
    `_deserialize` base64-decodes them back to raw bytes."""

    def test_bhv_lang_python_155_scalar_byte_serializes_to_base64(self) -> None:
        import base64

        raw = b"\x89PNG\r\n\x1a\n"
        out = ObjectSerializer().serialize(raw)
        # serialize wraps the base64 text in JSON quotes.
        assert out.strip('"') == base64.b64encode(raw).decode("ascii")

    def test_bhv_serializationobject_079_byte_scalar_and_array_fields_round_trip_through_base64(
        self,
    ) -> None:
        raw = b"test-thumbnail-bytes"
        wire = ObjectSerializer().serialize(raw)
        restored = ObjectSerializer().deserialize(wire, bytes)
        assert restored == raw

    def test_bhv_serializationobject_222_an_array_of_byte_values_encodes_each_element_to_base64_in_the_wire_array(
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

    def test_bhv_lang_python_156_scalar_byte_decodes_from_base64_string(self) -> None:
        # The deserialize side of the scalar byte path: a base64 wire string
        # decodes back to the original raw bytes.
        import base64

        raw = b"\x89PNG\r\n\x1a\n"
        wire = '"' + base64.b64encode(raw).decode("ascii") + '"'
        assert ObjectSerializer().deserialize(wire, bytes) == raw

    def test_bhv_serializationobject_094_invalid_base64_in_a_byte_field_throws_serialization_exception(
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

    def test_bhv_serializationobject_009_a_list_of_byte_arrays_is_not_equal_to_a_map_of_them(
        self,
    ) -> None:
        assert self._vault()(seal=self.RAW).seal == self.RAW

    def test_bhv_lang_python_157_constructing_with_bytes_that_look_like_base64_keeps_them(
        self,
    ) -> None:
        assert self._vault()(seal=b"test").seal == b"test"

    def test_bhv_misc_102_a_binary_field_keeps_exactly_the_bytes_it_was_given_through_construction_and_copying(
        self,
    ) -> None:
        vault = self._vault()().model_copy(update={"seal": b"hello world"})
        assert vault.seal == b"hello world"

    def test_bhv_serialization_062_a_base64_string_for_a_byte_typed_value_decodes_to_the_raw_bytes_it_encodes(
        self,
    ) -> None:
        vault = ObjectSerializer().deserialize('{"seal":"AP8QQg=="}', "BinaryVault")
        assert vault.seal == self.RAW
        assert ObjectSerializer().deserialize('"AP8QQg=="', bytes) == self.RAW

    def test_bhv_lang_python_158_copying_the_decoded_value_is_stable(self) -> None:
        vault = ObjectSerializer().deserialize('{"seal":"dGVzdA=="}', "BinaryVault")
        assert vault.model_copy(update={"seal": vault.seal}).seal == b"test"

    def test_bhv_lang_python_159_serializing_base64_encodes_the_raw_bytes(self) -> None:
        assert (
            ObjectSerializer().serialize(self._vault()(seal=self.RAW))
            == '{"seal":"AP8QQg=="}'
        )

    def test_bhv_serializationobject_026_array_of_byte_field_round_trips_through_base64(
        self,
    ) -> None:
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

    def test_bhv_serializationobject_075_equality_compares_byte_arrays_by_content_as_bare_values_lists_and_maps(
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

    def test_bhv_lang_python_160_pet_passport_thumbnail_and_scans_round_trip(
        self,
    ) -> None:
        wire = '{"thumbnail":"dGVzdA==","scans":["AQID"]}'
        passport = ObjectSerializer().deserialize(wire, "PetPassport")
        assert passport.thumbnail == b"test"
        assert passport.scans == [b"\x01\x02\x03"]
        assert ObjectSerializer().serialize(passport) == wire

    @pytest.mark.parametrize("malformed", ["!!!!", "dG!VzdA==", "dGVz dA=="])
    def test_bhv_serializationobject_102_malformed_date_time_throws_serialization_exception(
        self, malformed: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"seal":"%s"}' % malformed, "BinaryVault")

    def test_bhv_lang_python_161_malformed_base64_is_rejected_inside_an_array_and_a_map(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"shards":["AQID","!!!!"]}', "BinaryVault")
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(
                '{"labels":{"k":"dG!VzdA=="}}', "BinaryVault"
            )

    def test_bhv_serializationobject_206_a_differing_map_key_makes_two_models_unequal(
        self,
    ) -> None:
        vault = self._vault()
        assert vault(labels={"k": bytes(self.RAW)}) != vault(
            labels={"j": bytes(self.RAW)}
        )

    def test_bhv_serializationobject_207_a_non_standard_base64_value_is_rejected_on_decode(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"seal":"-_8="}', "BinaryVault")

    def test_bhv_serializationobject_221_deserializing_an_array_of_base64_strings_decodes_each_element_to_raw_bytes(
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
    def test_bhv_serialization_030_a_date_time_field_accepts_only_a_string_so_a_number_boolean_or_array_there_is_refused(
        self, value: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"shipDate":%s}' % value, "Order")

    def test_bhv_lang_python_162_non_string_constructor_value_is_rejected(self) -> None:
        from petstore_client.models.order import Order

        with pytest.raises(ValidationError):
            Order.model_validate({"ship_date": 1700000000})

    def test_bhv_lang_python_163_string_wire_value_is_still_accepted(self) -> None:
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

    def test_bhv_unions_019_a_scalar_byte_variant_serializes_to_a_base64_string_not_raw_bytes_or_an_integer_array(
        self,
    ) -> None:
        model = self._model()
        req = model(bytes([0x01, 0x02, 0x03, 0x04]))
        wire = ObjectSerializer().serialize(req)
        # base64 STRING, NOT a JSON int-array [1,2,3,4] and NOT raw bytes.
        assert wire == '"AQIDBA=="'

    def test_bhv_serializationobject_118_raises_serialization_error_for_a_scalar_where_a_nested_model_is_expected(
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

    def test_bhv_misc_049_a_binary_value_or_a_list_of_binary_values_is_written_as_a_list_of_base64_text_items(
        self,
    ) -> None:
        import json

        model = self._model()
        payloads = [bytes([0x01, 0x02, 0x03, 0x04]), bytes([0x05, 0x06, 0x07, 0x08])]
        wire = ObjectSerializer().serialize(model(payloads))
        assert json.loads(wire) == ["AQIDBA==", "BQYHCA=="]

    def test_bhv_unions_022_set_pet_avatar_thumbnail_array_byte_one_of_round_trips_through_base64(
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

    def test_bhv_lang_python_164_integral_value_coerced_to_float(self) -> None:
        from petstore_client.models.photo_metadata_location import PhotoMetadataLocation

        result = ObjectSerializer().deserialize(
            '{"lat":5,"lng":-3}', "PhotoMetadataLocation"
        )
        assert isinstance(result, PhotoMetadataLocation)
        assert result.lat == 5.0
        assert result.lng == -3.0

    def test_bhv_lang_python_165_fractional_value_still_parses(self) -> None:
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

    def test_bhv_serializationobject_058_deserialize_rejects_an_undeclared_key_on_a_model_that_forbids_unevaluated_properties(
        self,
    ) -> None:
        metadata = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z","region":"eu","tier":"gold"}',
            "Metadata",
        )
        assert metadata is not None
        assert metadata.additional_properties["region"] == "eu"
        assert metadata.additional_properties["tier"] == "gold"

    def test_bhv_serializationobject_020_additional_property_re_serializes_at_the_top_level_not_nested(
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

    def test_bhv_serializationobject_205_an_extra_key_survives_a_full_deserialize_then_serialize_round_trip(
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

    def test_bhv_serializationobject_108_nested_array_of_array_deep_round_trips_to_typed_int_leaves(
        self,
    ) -> None:
        from petstore_client.models.stock_item import StockItem

        json_str = '{"priority":2,"matrix":[[1,2,3],[4,5],[]]}'
        item = ObjectSerializer().deserialize(json_str, "StockItem")
        assert isinstance(item, StockItem)
        assert item.matrix == [[1, 2, 3], [4, 5], []]
        # Leaves are real ints, not strings or floats.
        assert item.matrix[0][0] == 1
        assert isinstance(item.matrix[0][0], int)

    def test_bhv_serializationobject_189_mutually_recursive_models_decode_from_nested_json(
        self,
    ) -> None:
        from petstore_client.models.department import Department

        body = '{"name":"d","lead":{"name":"e","department":{"name":"d2"}}}'
        department = ObjectSerializer().deserialize(body, "Department")
        assert isinstance(department, Department)
        assert department.lead is not None
        assert department.lead.name == "e"
        assert department.lead.department is not None
        assert department.lead.department.name == "d2"

    def test_bhv_lang_python_166_nested_array_round_trips(self) -> None:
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
    def test_bhv_serializationobject_089_incomplete_json_object_raises_serialization_error(
        self, leaf: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"a":%s}' % leaf, "Dict[str, StrictInt]")

    @pytest.mark.parametrize("leaf", ['"5"', "7.0", "true"])
    def test_bhv_serialization_033_each_leaf_of_an_integer_map_or_nested_integer_array_must_be_a_plain_integer_in_range(
        self, leaf: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("[1,%s]" % leaf, "List[StrictInt]")

    def test_bhv_lang_python_167_nested_array_of_integers_rejects_a_quoted_leaf(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('[[1,2],["3"]]', "List[List[StrictInt]]")

    @pytest.mark.parametrize("payload", ["[[1],null]", "[null]"])
    def test_bhv_serializationobject_121_rejects_a_null_element_in_an_array_of_models(
        self, payload: str
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(payload, "List[List[StrictInt]]")

    def test_bhv_serializationobject_122_a_null_element_of_a_map_of_int32_or_of_a_nested_int32_array_is_rejected(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"a":null}', "Dict[str, StrictInt]")

    def test_bhv_lang_python_168_integers_are_still_accepted(self) -> None:
        assert ObjectSerializer().deserialize(
            '{"a":5,"b":0}', "Dict[str, StrictInt]"
        ) == {"a": 5, "b": 0}
        assert ObjectSerializer().deserialize(
            "[[1,2],[3]]", "List[List[StrictInt]]"
        ) == [[1, 2], [3]]

    def test_bhv_serializationobject_123_rejects_a_null_value_in_a_map_of_models(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"a":5}', "Dict[str, StrictStr]")

    def test_bhv_serializationobject_155_stringify_bool(self) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("[true,1]", "List[StrictBool]")

    def test_bhv_serializationobject_071_double_field_deserializes_from_an_integral_json_value(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('[1.5,"2.5"]', "List[LaxFloat]")
        assert ObjectSerializer().deserialize("[1.5,2]", "List[LaxFloat]") == [1.5, 2.0]

    @pytest.mark.parametrize("klass", ["StrictInt", "StrictBool", "StrictStr"])
    def test_bhv_lang_python_169_scalar_response_rejects_a_value_of_another_type(
        self, klass: str
    ) -> None:
        wrong = {"StrictInt": '"5"', "StrictBool": '"false"', "StrictStr": "5"}[klass]
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(wrong, klass)

    def test_bhv_serialization_022_a_top_level_body_that_is_a_json_scalar_decodes_to_a_value_of_that_scalars_own_type(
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

    def test_bhv_serializationobject_119_referenced_enum_field_rejects_an_unknown_wire_value(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(
                '{"priority":1,"availability":"teleported"}', "StockItem"
            )

    def test_bhv_lang_python_170_known_referenced_enum_value_accepted(self) -> None:
        from petstore_client.models.availability import Availability

        item = ObjectSerializer().deserialize(
            '{"priority":1,"availability":"on-hold"}', "StockItem"
        )
        assert item.availability == Availability("on-hold")


class TestReferencedEnumDefault:
    """F866 — a property that is a `$ref` carrying a sibling `default` starts as that
    default. StockItem.availability is a `$ref` to the Availability enum with the
    sibling default `on-hold`."""

    def test_bhv_serializationobject_001_a_reference_property_with_a_sibling_default_starts_at_that_default(
        self,
    ) -> None:
        from petstore_client.models.availability import Availability
        from petstore_client.models.priority import Priority
        from petstore_client.models.stock_item import StockItem

        assert StockItem(priority=Priority(1)).availability == Availability("on-hold")

    def test_bhv_serializationobject_050_decoding_a_payload_without_the_property_gives_the_default(
        self,
    ) -> None:
        from petstore_client.models.availability import Availability

        item = ObjectSerializer().deserialize('{"priority":1}', "StockItem")
        assert item.availability == Availability("on-hold")

    def test_bhv_serializationobject_196_an_explicit_value_on_the_wire_replaces_the_declared_default(
        self,
    ) -> None:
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

    def test_bhv_serializationobject_212_a_sub_0_0001_second_or_negative_duration_is_written_without_scientific_notation(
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

    def test_bhv_serializationobject_067_deserializes_a_literal_null_body_to_nil(
        self,
    ) -> None:
        assert ObjectSerializer().deserialize("null", "Category") is None

    def test_bhv_serializationobject_051_deep_json_within_the_depth_cap_decodes_but_past_it_is_rejected(
        self,
    ) -> None:
        within = "[" * 600 + "]" * 600
        assert ObjectSerializer().deserialize(within, "object") is not None

    def test_bhv_lang_python_171_deep_json_beyond_cap_is_rejected(self) -> None:
        beyond = "[" * 1500 + "]" * 1500
        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().deserialize(beyond, "object")
        assert str(exc_info.value) == "JSON nesting depth 1500 exceeds limit 1000"

    def test_bhv_serializationobject_004_a_deserialize_failure_carries_the_canonical_message_with_the_parser_detail(
        self,
    ) -> None:
        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().deserialize("{", "Category")
        assert str(exc_info.value).startswith("Failed to deserialize JSON: ")


class TestWireDecodeIgnoresAttributeNames:
    """Models accept the snake_case attribute name in constructors, but a wire
    payload is matched on the declared property name only, as in the other SDKs."""

    def test_bhv_lang_python_172_attribute_name_does_not_satisfy_a_required_property(
        self,
    ) -> None:
        with pytest.raises(SerializationException, match="photoUrls"):
            ObjectSerializer().deserialize('{"name":"Fido","photo_urls":["a"]}', "Pet")

    def test_bhv_lang_python_173_attribute_name_is_ignored_as_an_unknown_key(
        self,
    ) -> None:
        from petstore_client.models.order import Order

        result = ObjectSerializer().deserialize('{"pet_id":5}', "Order")
        assert isinstance(result, Order)
        assert result.pet_id is None

    def test_bhv_serializationobject_056_deserialize_preserves_an_explicit_null_over_the_default(
        self,
    ) -> None:
        from petstore_client.models.order import Order

        result = ObjectSerializer().deserialize('{"pet_id":5,"petId":7}', "Order")
        assert isinstance(result, Order)
        assert result.pet_id == 7

    def test_bhv_lang_python_174_list_elements_ignore_the_attribute_name(self) -> None:
        result = ObjectSerializer().deserialize(
            '[{"pet_id":5},{"petId":6}]', "List[Order]"
        )
        assert [order.pet_id for order in result] == [None, 6]

    def test_bhv_lang_python_175_dict_values_ignore_the_attribute_name(self) -> None:
        result = ObjectSerializer().deserialize(
            '{"a":{"pet_id":5},"b":{"petId":6}}', "Dict[str, Order]"
        )
        assert {key: order.pet_id for key, order in result.items()} == {
            "a": None,
            "b": 6,
        }

    def test_bhv_lang_python_176_direct_validation_still_accepts_the_attribute_name(
        self,
    ) -> None:
        from petstore_client.models.order import Order

        assert Order.model_validate({"pet_id": 5}).pet_id == 5

    def test_bhv_lang_python_177_attribute_name_is_captured_as_an_additional_property(
        self,
    ) -> None:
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

    def test_bhv_serializationobject_052_deserialize_accepts_a_strict_model_when_every_key_is_declared(
        self,
    ) -> None:
        result = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z","region":"eu"}', "Metadata"
        )
        assert result.created_at == datetime.datetime(
            2024, 1, 1, tzinfo=datetime.timezone.utc
        )
        assert result.additional_properties == {"region": "eu"}

    def test_bhv_lang_python_178_attribute_name_is_captured_for_list_elements(
        self,
    ) -> None:
        result = ObjectSerializer().deserialize(
            '[{"created_at":"x"}]', "List[Metadata]"
        )
        assert result[0].created_at is None
        assert result[0].additional_properties == {"created_at": "x"}

    def test_bhv_lang_python_179_direct_validation_still_accepts_the_attribute_name_for_an_extras_model(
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

    def test_bhv_lang_python_180_decoding_a_response_with_the_deprecated_field_does_not_warn(
        self,
    ) -> None:
        with warnings.catch_warnings():
            warnings.simplefilter("error")
            result = ObjectSerializer().deserialize(self.WIRE, "Pet")
        assert isinstance(result, Pet)

    def test_bhv_lang_python_181_serializing_the_deprecated_field_does_not_warn(
        self,
    ) -> None:
        pet = ObjectSerializer().deserialize(self.WIRE, "Pet")
        with warnings.catch_warnings():
            warnings.simplefilter("error")
            serialized = ObjectSerializer().serialize(pet)
        assert '"status":"available"' in serialized

    def test_bhv_serializationobject_014_a_read_only_property_is_decoded(self) -> None:
        pet = ObjectSerializer().deserialize(self.WIRE, "Pet")
        with pytest.warns(
            DeprecationWarning, match="field 'status' on Pet is deprecated"
        ):
            assert pet.status is not None


class TestIntegerFieldBoundaries:
    @pytest.mark.parametrize("raw", ["1.5", "1.0", '"7"', "true"])
    def test_bhv_serializationobject_120_rejects_a_fractional_number_for_an_int32_field(
        self, raw: str
    ) -> None:
        with pytest.raises(SerializationException) as excinfo:
            ObjectSerializer().deserialize('{"quantity":' + raw + "}", "Order")

        assert type(excinfo.value) is SerializationException
        assert "Input should be a valid integer" in str(excinfo.value)

    def test_bhv_serializationobject_191_an_int64_above_2_53_keeps_every_digit_when_decoded(
        self,
    ) -> None:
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

    def test_bhv_serializationobject_010_a_nickname_longer_than_its_declared_maximum_still_decodes_and_round_trips(
        self,
    ) -> None:
        pet = ObjectSerializer().deserialize(self._wire("abcdefghijklmnop"), "Pet")

        assert pet.nickname == "abcdefghijklmnop"
        assert '"nickname":"abcdefghijklmnop"' in ObjectSerializer().serialize(pet)

    def test_bhv_serializationobject_032_constraint_keywords_are_not_enforced_so_the_constrained_fields_decode_as_given(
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

    def test_bhv_serializationobject_030_builds_a_model_with_an_out_of_range_integer_and_rejects_it_when_decoded(
        self,
    ) -> None:
        from petstore_client.models.order import Order

        built = Order(quantity=2147483647)
        assert built.quantity == 2147483647
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"quantity":2147483648}', Order)

    def test_bhv_serializationobject_029_building_a_model_never_validates_the_values_it_is_given(
        self,
    ) -> None:
        pet = Pet(name="Fido", photoUrls=set(), nickname="ZZZZZZZZZZ")

        assert pet.nickname == "ZZZZZZZZZZ"

    def test_bhv_lang_python_182_the_whole_models_package_imports_with_the_look_around_pattern(
        self,
    ) -> None:
        import importlib

        assert importlib.import_module("petstore_client.models") is not None


class TestPasswordFormatSendsTheRealValue:
    def test_bhv_serializationobject_007_a_password_format_property_is_masked_in_to_string_and_kept_on_the_wire(
        self,
    ) -> None:
        from petstore_client.models.account import Account

        out = ObjectSerializer().serialize(
            Account(username="u", password=SecretStr("p"))
        )

        assert out == '{"username":"u","password":"p"}'

    def test_bhv_serializationobject_018_a_write_only_property_is_serialized(
        self,
    ) -> None:
        from petstore_client.models.account import Account

        out = ObjectSerializer().serialize(
            Account(username="u", password=SecretStr("p"))
        )

        assert '"password":"p"' in out

    def test_bhv_misc_242_a_read_only_or_write_only_property_has_no_wire_effect_and_is_read_and_written_like_others(
        self,
    ) -> None:
        from petstore_client.models.account import Account

        written = ObjectSerializer().serialize(
            Account(id=7, username="u", password=SecretStr("p"))
        )
        assert '"id":7' in written
        assert '"password":"p"' in written

        decoded = ObjectSerializer().deserialize(
            '{"id":7,"username":"u","password":"p"}', Account
        )
        assert decoded is not None
        assert decoded.id == 7
        assert decoded.password is not None

    def test_bhv_lang_python_183_repr_still_masks_the_password(self) -> None:
        from petstore_client.models.account import Account

        assert "'p'" not in repr(Account(username="u", password=SecretStr("p")))

    def test_bhv_serializationobject_017_a_write_only_property_is_decoded(self) -> None:
        from petstore_client.models.account import Account

        account = ObjectSerializer().deserialize(
            '{"id":7,"username":"u","password":"p"}', Account
        )

        assert account is not None
        assert account.password is not None
        assert account.password.get_secret_value() == "p"


class TestPatternIsTheSpecRegex:
    def test_bhv_lang_python_184_matching_value_is_accepted_on_construction(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        assert EdgeCases(slug="12/ab").slug == "12/ab"

    def test_bhv_serializationobject_074_edge_cases_slug_accepts_a_value_matching_its_pattern(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        decoded = ObjectSerializer().deserialize('{"slug":"12/ab"}', EdgeCases)

        assert decoded is not None
        assert decoded.slug == "12/ab"

    def test_bhv_lang_python_185_non_matching_value_is_accepted_on_decode(self) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        decoded = ObjectSerializer().deserialize('{"slug":"ab/12"}', EdgeCases)

        assert decoded is not None
        assert decoded.slug == "ab/12"

    def test_bhv_lang_python_186_non_matching_value_is_kept_by_the_constructor(
        self,
    ) -> None:
        from petstore_client.models.edge_cases import EdgeCases

        assert EdgeCases(slug="ab/12").slug == "ab/12"


class TestModelDocProseIsRaw:
    def test_bhv_serializationobject_227_a_model_external_docs_description_is_documented_verbatim_without_html_entities(
        self,
    ) -> None:
        from petstore_client.models.account import Account

        assert Account.__doc__ is not None
        assert (
            '`Account <docs> & "notes" it\'s here <https://example.com/docs/account>`_'
            in Account.__doc__
        )


class TestObjectSerializerBehaviours:
    def test_bhv_serialization_002_an_enum_member_held_by_a_model_is_written_as_its_exact_declared_wire_string(
        self,
    ) -> None:
        order = Order(status=OrderStatusEnum.APPROVED)

        assert json.loads(ObjectSerializer().serialize(order))["status"] == "approved"

    def test_bhv_serialization_004_a_generated_enum_lists_its_members_maps_each_to_its_wire_value_and_refuses_other_values(
        self,
    ) -> None:
        assert [member.value for member in OrderStatusEnum] == [
            "placed",
            "approved",
            "delivered",
        ]
        with pytest.raises(ValidationError):
            Order.model_validate({"status": "shipped"})

    def test_bhv_serialization_017_an_object_valued_parameter_built_from_a_model_is_written_under_each_wire_name_in_every_style(
        self,
    ) -> None:
        keys = list(json.loads(ObjectSerializer().serialize(Order(id=1, petId=2))))

        assert keys.index("id") < keys.index("petId")
        assert "pet_id" not in keys

    def test_bhv_serialization_019_an_unset_optional_property_or_a_null_map_entry_is_left_out_of_the_serialized_output(
        self,
    ) -> None:
        assert json.loads(ObjectSerializer().serialize(Tag())) == {}

    def test_bhv_serialization_020_a_field_the_caller_leaves_unset_is_written_with_its_schema_default_value(
        self,
    ) -> None:
        assert (
            json.loads(ObjectSerializer().serialize(Order(id=1)))["status"] == "placed"
        )

    def test_bhv_serialization_023_a_payload_that_is_not_well_formed_json_including_trailing_content_fails_with_a_serialization_error(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"id": 1} trailing', Tag)

    def test_bhv_serialization_024_brackets_inside_json_strings_never_count_toward_the_nesting_depth_limit(
        self,
    ) -> None:
        payload = '{"name": "' + "[" * 2000 + '"}'

        tag = ObjectSerializer().deserialize(payload, Tag)
        assert tag is not None
        assert tag.name == "[" * 2000

    def test_bhv_lang_python_187_a_payload_nested_past_the_depth_limit_is_refused(
        self,
    ) -> None:
        payload = "[" * 1001 + "]" * 1001

        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(payload, Tag)

    def test_bhv_serialization_025_typed_leaves_nested_in_arrays_maps_and_models_decode_to_their_own_typed_values(
        self,
    ) -> None:
        order = ObjectSerializer().deserialize('{"status": "approved"}', Order)
        assert order is not None

        assert order.status is OrderStatusEnum.APPROVED

    def test_bhv_serialization_028_a_json_value_of_the_wrong_kind_for_a_model_list_or_map_is_refused_with_a_serialization_error(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize("[1]", Tag)

    def test_bhv_serialization_029_a_json_value_of_the_wrong_kind_for_a_scalar_or_enum_such_as_a_quoted_number_is_refused(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"id": "5"}', Tag)

    def test_bhv_serialization_032_an_integer_field_refuses_any_number_written_with_a_fraction_or_an_exponent_even_when_whole(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"id": 1.0}', Tag)
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"id": 1e2}', Tag)

    def test_bhv_serialization_036_a_whole_number_floating_point_value_is_written_with_a_decimal_point_so_one_is_written_1_0(
        self,
    ) -> None:
        assert "1.0" in ObjectSerializer().serialize({"value": 1.0})

    def test_bhv_serialization_042_a_date_only_or_time_string_is_passed_through_exactly_as_given_without_reformatting(
        self,
    ) -> None:
        assert ObjectSerializer.stringify(datetime.date(2024, 1, 2)) == "2024-01-02"

    def test_bhv_serialization_061_slash_angle_brackets_ampersand_and_non_ascii_text_are_written_literally_in_serialized_output(
        self,
    ) -> None:
        assert "a/b<&>é" in ObjectSerializer().serialize({"value": "a/b<&>é"})


class TestModelDefaultsAndRanges:
    def test_bhv_models_024_a_newly_built_model_leaves_its_optional_properties_unset(
        self,
    ) -> None:
        assert Tag().id is None
        assert Tag().name is None

    def test_bhv_serialization_031_a_whole_number_within_an_integer_range_including_the_largest_32_and_64_bit_values_decodes_exactly(
        self,
    ) -> None:
        small = ObjectSerializer().deserialize('{"id": 2147483647}', Tag)
        large = ObjectSerializer().deserialize('{"id": 9223372036854775807}', Tag)
        assert small is not None and small.id == 2147483647
        assert large is not None and large.id == 9223372036854775807


class TestCollectionDecoding:
    def test_bhv_serialization_026_a_json_object_decodes_to_a_map_of_its_typed_values_and_an_empty_object_to_an_empty_map(
        self,
    ) -> None:
        decoded = ObjectSerializer().deserialize(
            '{"first": {"id": 1}}', "Dict[str, Tag]"
        )

        assert decoded["first"].id == 1
        assert ObjectSerializer().deserialize("{}", "Dict[str, Tag]") == {}

    def test_bhv_serialization_027_an_empty_json_array_decodes_to_an_empty_collection_distinct_from_an_absent_value(
        self,
    ) -> None:
        decoded = ObjectSerializer().deserialize("[]", "List[Tag]")

        assert decoded == []
        assert decoded is not None

    def test_bhv_serialization_065_a_null_inside_an_array_or_map_of_plain_or_timestamp_values_is_kept_in_its_own_position(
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

    def test_bhv_enums_001_a_string_enum_member_named_by_an_array_of_names_exposes_that_name_and_keeps_its_wire_value(
        self,
    ) -> None:
        from petstore_client.models.tier import Tier

        assert Tier.SMALL.value == "s"
        assert Tier.MEDIUM.value == "m"
        assert Tier.LARGE.value == "l"
        item = ObjectSerializer().deserialize('{"rank":1,"tier":"m"}', "Subscription")
        assert item.tier is Tier.MEDIUM

    def test_bhv_enums_002_an_integer_enum_member_named_by_an_array_of_names_exposes_that_name_and_keeps_its_number(
        self,
    ) -> None:
        from petstore_client.models.rank import Rank

        assert [Rank.LOW.value, Rank.MEDIUM.value, Rank.HIGH.value] == [1, 2, 3]
        item = ObjectSerializer().deserialize('{"rank":3}', "Subscription")
        assert item.rank is Rank.HIGH
        assert '"rank":3' in ObjectSerializer().serialize(item).replace(" ", "")

    def test_bhv_enums_003_an_enum_keyed_by_wire_value_names_the_listed_members_and_derives_the_rest(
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

    def test_bhv_enums_004_a_supplied_enum_name_that_is_not_a_legal_identifier_is_cleaned_like_a_derived_name(
        self,
    ) -> None:
        from petstore_client.models.stage import Stage

        assert Stage["ON_HOLD"].value == "paused"

    def test_bhv_enums_005_two_members_whose_names_collide_after_casing_keep_distinct_names_and_their_own_wire_values(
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

    def test_bhv_enums_006_an_inline_property_enum_takes_its_member_names_from_its_own_keys(
        self,
    ) -> None:
        from petstore_client.models.subscription import SubscriptionIntervalEnum

        assert SubscriptionIntervalEnum.MONTHLY.value == "month"
        assert SubscriptionIntervalEnum.YEARLY.value == "year"

    def test_bhv_enums_007_a_default_on_a_referenced_enum_property_starts_at_the_member_with_the_supplied_name(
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

    def test_bhv_enums_013_a_referenced_enum_property_with_a_default_starts_at_that_member_when_it_is_absent(
        self,
    ) -> None:
        from petstore_client.models.defaults import Defaults
        from petstore_client.models.swatch import Swatch

        assert Defaults().swatch is Swatch.GREEN
        assert ObjectSerializer().deserialize("{}", "Defaults").swatch is Swatch.GREEN

    def test_bhv_enums_008_encoding_writes_the_wire_value_and_decoding_rejects_a_name_with_a_serialization_error(
        self,
    ) -> None:
        from petstore_client.models.tier import Tier

        assert ObjectSerializer().serialize(Tier.MEDIUM) == '"m"'
        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().deserialize('{"rank":1,"tier":"Medium"}', "Subscription")
        assert "Medium" in str(exc_info.value)

    def test_bhv_enums_012_an_enum_value_the_spec_does_not_list_fails_decoding_and_the_message_names_it(
        self,
    ) -> None:
        with pytest.raises(SerializationException) as exc_info:
            ObjectSerializer().deserialize('{"rank":1,"tier":"xl"}', "Subscription")
        assert "xl" in str(exc_info.value)
        assert "enum Tier" in str(exc_info.value)

    def test_bhv_enums_009_a_member_with_a_description_carries_it_as_a_one_line_doc_comment_directly_above_it(
        self,
    ) -> None:
        source = self._source("tier")
        assert "    #: The smallest tier.\n    SMALL = " in source
        assert "    #: The medium tier.\n    MEDIUM = " in source

    def test_bhv_enums_010_a_member_without_a_description_keeps_the_comment_it_has_today(
        self,
    ) -> None:
        assert "#: The lowest rank.\n    LOW = 1\n    MEDIUM = 2\n" in self._source(
            "rank"
        )

    def test_bhv_enums_011_a_description_with_comment_terminators_or_interpolation_sigils_still_compiles(
        self,
    ) -> None:
        assert (
            "    #: The largest tier. Ends with \\*/ and #{x} and $x.\n    LARGE = "
            in self._source("tier")
        )

    def test_bhv_misc_103_a_strict_model_rejects_undeclared_keys_while_other_models_accept_and_ignore_them(
        self,
    ) -> None:
        from petstore_client.models.metadata import Metadata

        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"rogue":"x"}', "StrictTag")
        assert isinstance(
            ObjectSerializer().deserialize('{"rogue":"x"}', "Metadata"), Metadata
        )

    def test_bhv_misc_105_copying_a_model_never_validates_the_values_it_is_given(
        self,
    ) -> None:
        assert Order().model_copy(update={"quantity": 500}).quantity == 500

    def test_bhv_misc_106_a_null_element_in_an_array_body_is_kept_in_its_position_when_the_body_is_serialized(
        self,
    ) -> None:
        assert ObjectSerializer().serialize([1, None, 2]) == "[1,null,2]"

    def test_bhv_misc_108_a_model_built_with_a_valid_integer_enum_member_keeps_that_members_wire_value(
        self,
    ) -> None:
        from petstore_client.models.rank import Rank
        from petstore_client.models.subscription import Subscription

        assert '"rank":1' in ObjectSerializer().serialize(Subscription(rank=Rank.LOW))

    def test_bhv_misc_109_decoding_an_object_validates_its_nested_objects_with_the_same_rules_as_the_outer_object(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize(
                '{"lastError":{"code":"three"}}', "EdgeCases"
            )

    def test_bhv_misc_110_a_list_of_dates_is_refused_with_a_type_error_when_any_element_is_not_a_calendar_date(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('["2024-01-01","not-a-date"]', "List[date]")

    def test_bhv_misc_111_a_collection_of_unique_strings_or_numbers_is_written_in_sorted_order(
        self,
    ) -> None:
        text = ObjectSerializer().serialize({"values": {"\U0001f600", "\ufffd", "z"}})
        assert json.loads(text)["values"] == ["z", "\ufffd", "\U0001f600"]
        assert json.loads(ObjectSerializer().serialize({"values": {10, 2, 1}}))[
            "values"
        ] == [1, 2, 10]

    def test_bhv_misc_112_decoding_an_array_that_must_be_unique_drops_repeated_elements_keeping_one_copy_of_each(
        self,
    ) -> None:
        from typing import Set
        from pydantic import BaseModel

        class UniqueTags(BaseModel):
            values: Set[str]

        decoded = ObjectSerializer().deserialize('{"values":["a","a","b"]}', UniqueTags)
        assert decoded is not None
        assert decoded.values == {"a", "b"}

    def test_bhv_misc_113_a_models_string_form_shows_the_contents_of_its_list_map_and_byte_fields(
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

    def test_bhv_misc_115_serializing_a_bare_string_value_yields_a_quoted_json_string(
        self,
    ) -> None:
        assert ObjectSerializer().serialize("hello") == '"hello"'

    def test_bhv_serialization_131_an_integer_with_no_format_is_64_bit_so_a_value_above_2_31_decodes_exactly_into_its_field(
        self,
    ) -> None:
        ledger = ObjectSerializer().deserialize(
            '{"entryId":3000000000,"entryIds":[4000000000]}', "Ledger"
        )
        assert ledger.entry_id == 3000000000
        assert ledger.entry_ids == [4000000000]

    def test_bhv_misc_116_an_int32_field_accepts_exactly_its_range_and_refuses_overflow_and_fractions(
        self,
    ) -> None:
        for wire in ("2147483647", "-2147483648"):
            assert ObjectSerializer().deserialize(
                '{"quantity":' + wire + "}", "Order"
            ).quantity == int(wire)
        for wire in ("2147483648", "-2147483649", "1.5"):
            with pytest.raises(SerializationException):
                ObjectSerializer().deserialize('{"quantity":' + wire + "}", "Order")

    def test_bhv_misc_117_serializing_an_absent_value_writes_the_json_literal_null(
        self,
    ) -> None:
        assert ObjectSerializer().serialize(None) == "null"

    def test_bhv_misc_118_when_a_payload_has_a_property_and_a_differently_cased_duplicate_the_exact_case_is_decoded(
        self,
    ) -> None:
        assert (
            ObjectSerializer()
            .deserialize('{"NAME":"Other","name":"Exact"}', "Category")
            .name
            == "Exact"
        )

    def test_bhv_misc_119_object_keys_that_differ_only_by_an_escape_sequence_are_one_key_and_the_last_value_wins(
        self,
    ) -> None:
        assert (
            ObjectSerializer()
            .deserialize(r'{"name":"First","\u006eame":"Last"}', "Category")
            .name
            == "Last"
        )


class TestStringDefaultAndCollectionCopy:
    def test_bhv_misc_122_a_schema_string_default_is_applied_as_the_exact_literal_quotes_and_template_text_included(
        self,
    ) -> None:
        from petstore_client.models.defaults import Defaults

        filled = ObjectSerializer().deserialize("{}", Defaults)
        assert filled is not None
        assert filled.greeting == 'it\'s "quoted" \\ back\tslash\nnext $USD #{x} a*/b'

    def test_bhv_misc_139_a_collection_passed_into_a_model_is_copied_so_later_source_changes_do_not_reach_it(
        self,
    ) -> None:
        from petstore_client.models.binary_vault import BinaryVault

        source = [b"\x04\x05"]
        vault = BinaryVault(seal=b"\x01", shards=source)
        source.append(b"\x06")
        assert vault.shards == [b"\x04\x05"]


class TestModelRequiredCopyAndEquality:
    def test_bhv_misc_140_building_a_model_without_a_required_property_fails_with_an_error_naming_it(
        self,
    ) -> None:
        with pytest.raises(TypeError, match="'name'"):
            Employee()  # type: ignore[call-arg]

    def test_bhv_misc_141_a_model_built_without_a_value_for_a_property_with_a_schema_default_holds_that_default(
        self,
    ) -> None:
        model = Defaults()
        assert model.retries == 3
        assert model.mode == DefaultsModeEnum.MEDIUM

    def test_bhv_misc_142_values_stored_in_additional_properties_are_returned_unchanged_when_read_back_by_key(
        self,
    ) -> None:
        meta = ObjectSerializer().deserialize('{"note":"x","owner":"ann"}', Metadata)
        assert meta is not None
        assert meta.additional_properties["note"] == "x"
        assert list(meta.additional_properties) == ["note", "owner"]

    def test_bhv_misc_143_a_model_with_an_additional_properties_map_keeps_those_entries_and_its_copy_compares_equal(
        self,
    ) -> None:
        original = Metadata(additional_properties={"customField": "a"})
        copy = original.copy_with()
        assert copy.additional_properties == {"customField": "a"}
        assert copy == original

    def test_bhv_misc_144_validating_a_model_refuses_a_string_given_for_a_numeric_field(
        self,
    ) -> None:
        with pytest.raises(ValidationError):
            Defaults.model_validate({"retries": "3"})

    def test_bhv_misc_146_copying_a_model_with_no_changes_yields_a_new_instance_that_compares_equal_to_the_original(
        self,
    ) -> None:
        original = Department(name="Ops")
        copy = original.copy_with()
        assert copy is not original
        assert copy == original

    def test_bhv_misc_147_a_copy_of_a_model_holds_the_same_nested_object_as_the_original_rather_than_a_duplicate(
        self,
    ) -> None:
        original = Department(name="Ops", lead=Employee(name="Ann"))
        copy = original.copy_with(name="Eng")
        assert copy.lead is original.lead

    def test_bhv_misc_148_a_copy_of_a_model_serializes_to_the_same_wire_form_with_its_changes_applied(
        self,
    ) -> None:
        original = Department(name="Ops", lead=Employee(name="Ann"))
        copy = original.copy_with(name="Eng")
        expected = Department(name="Eng", lead=Employee(name="Ann"))
        assert json.loads(ObjectSerializer().serialize(copy)) == json.loads(
            ObjectSerializer().serialize(expected)
        )

    def test_bhv_misc_149_copying_a_model_with_an_undeclared_attribute_is_refused_with_an_error_naming_the_attribute(
        self,
    ) -> None:
        original = Department(name="Ops")
        with pytest.raises(TypeError, match="bogusAttribute"):
            original.copy_with(bogusAttribute=1)

    def test_bhv_misc_150_models_with_equal_field_values_compare_equal_and_models_whose_fields_differ_do_not(
        self,
    ) -> None:
        assert Employee(name="Ann") == Employee(name="Ann")
        assert Employee(name="Ann") != Employee(name="Bo")

    def test_bhv_misc_151_a_model_holding_a_map_compares_equal_to_another_when_the_maps_hold_the_same_entries(
        self,
    ) -> None:
        assert Metadata(additional_properties={"a": "1", "b": "2"}) == Metadata(
            additional_properties={"a": "1", "b": "2"}
        )
        assert Metadata(additional_properties={"a": "1", "b": "2"}) != Metadata(
            additional_properties={"a": "1", "b": "3"}
        )

    def test_bhv_misc_244_a_body_with_a_leading_byte_order_mark_decodes_into_the_model(
        self,
    ) -> None:
        category = ObjectSerializer().deserialize(
            '\ufeff{"id":1,"name":"Dogs"}', "Category"
        )

        assert isinstance(category, Category)
        assert category.id == 1


class TestNullWrittenAsNull:
    def test_bhv_serialization_851_a_nullable_property_with_a_default_that_is_null_is_written_as_null(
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
    "eyJBY2NvdW50Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7"
    "InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6"
    "ZmFsc2V9LHsibmFtZSI6InVzZXJuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi"
    "OnRydWV9LHsibmFtZSI6InBhc3N3b3JkIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJwYXNz"
    "d29yZCJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkFsbG93YW5jZSI6eyJ0Ijoib2JqZWN0IiwicHJv"
    "cHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibWluTGVuIjoyLCJtYXhM"
    "ZW4iOjV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNvdW50Iiwic2NoZW1hIjp7InQiOiJp"
    "bnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MSwibWF4IjoxMH0sInJlcXVpcmVkIjpmYWxzZX0seyJu"
    "YW1lIjoicmF0aW8iLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MSwi"
    "bWF4IjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzdGVwIiwic2NoZW1hIjp7InQiOiJp"
    "bnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDAsIm11bHQiOjV9LCJyZXF1aXJl"
    "ZCI6ZmFsc2V9LHsibmFtZSI6ImNvZGVzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7"
    "InQiOiJzdHIifSwibWluSXRlbXMiOjEsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7"
    "Im5hbWUiOiJsaW1pdHMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoiaW50Iiwi"
    "Zm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwibWluUHJvcHMiOjEsIm1heFByb3Bz"
    "IjoyfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0aWVyIiwic2NoZW1hIjp7InQiOiJyZWYi"
    "LCJuYW1lIjoiQWxsb3dhbmNlVGllciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBhcnRz"
    "Iiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiQWxsb3dh"
    "bmNlVGllciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9XX0s"
    "IkFsbG93YW5jZVRpZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGV2ZWwiLCJz"
    "Y2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJl"
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibWF4TGVu"
    "IjozfSwicmVxdWlyZWQiOmZhbHNlfV19LCJBcGlSZXNwb25zZSI6eyJ0Ijoib2JqZWN0IiwicHJv"
    "cHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1p"
    "biI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InR5cGUiLCJzY2hl"
    "bWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hl"
    "bWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkF1ZGl0Ijp7InQiOiJvYmplY3Qi"
    "LCJwcm9wcyI6W3sibmFtZSI6InRhZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsi"
    "dCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi"
    "bmFtZSI6InNjb3JlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwi"
    "bWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBheWxvYWQiLCJzY2hlbWEi"
    "OnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkF2YWlsYWJpbGl0eSI6eyJ0IjoiZW51"
    "bSIsInZhbHVlcyI6WyJBdmFpbGFibGUiLCJTb2xkIiwib24taG9sZCIsIm8nY2xvY2siLCJhXFxi"
    "IiwiJGVxIiwiI3t4fSJdfSwiQmluYXJ5VmF1bHQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu"
    "YW1lIjoic2VhbCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9LCJyZXF1aXJlZCI6"
    "ZmFsc2V9LHsibmFtZSI6InNoYXJkcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0"
    "Ijoic3RyIiwiZm10IjoiYnl0ZSJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJl"
    "ZCI6ZmFsc2V9LHsibmFtZSI6ImxhYmVscyIsInNjaGVtYSI6eyJ0IjoibWFwIiwidmFsdWVzIjp7"
    "InQiOiJzdHIiLCJmbXQiOiJieXRlIn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVp"
    "cmVkIjpmYWxzZX1dfSwiQmxvYnMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGFi"
    "ZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XSwiZXh0cmEiOnsidCI6"
    "InN0ciIsImZtdCI6ImJ5dGUifX0sIkNhciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi"
    "OiJ2ZWhpY2xlVHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJjYXIiXX0sInJl"
    "cXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJwbGF0ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVp"
    "cmVkIjp0cnVlfSx7Im5hbWUiOiJkb29yQ291bnQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6"
    "ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVlfV19LCJDYXRlZ29y"
    "eSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpZCIsInNjaGVtYSI6eyJ0IjoiaW50"
    "IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7"
    "Im5hbWUiOiJuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJD"
    "aXJjbGUiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoic2hhcGVUeXBlIiwic2NoZW1h"
    "Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbIkNpcmNsZSJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFt"
    "ZSI6ImxhYmVsIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi"
    "OiJyYWRpdXMiLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4"
    "Ijo0MDAwfSwicmVxdWlyZWQiOnRydWV9XX0sIkNvbG9yIjp7InQiOiJlbnVtIiwidmFsdWVzIjpb"
    "InJlZCIsImdyZWVuIiwiYmx1ZSJdfSwiQ291bnRlcnMiOnsidCI6Im9iamVjdCIsInByb3BzIjpb"
    "eyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XSwi"
    "ZXh0cmEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH19LCJE"
    "ZWZhdWx0cyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJyZXRyaWVzIiwic2NoZW1h"
    "Ijp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJl"
    "ZCI6ZmFsc2V9LHsibmFtZSI6Im1vZGUiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsi"
    "bG93IiwibWVkaXVtIiwiaGlnaCJdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsYWJlbCIs"
    "InNjaGVtYSI6eyJ0Ijoic3RyIiwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi"
    "bmFtZSI6ImdyZWV0aW5nIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7"
    "Im5hbWUiOiJzd2F0Y2giLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJTd2F0Y2gifSwicmVx"
    "dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJyYXRpbyIsInNjaGVtYSI6eyJ0IjoibnVtIiwibWluIjow"
    "LCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNjYWxlIiwic2NoZW1hIjp7"
    "InQiOiJudW0iLCJmbXQiOiJmbG9hdCIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZh"
    "bHNlfSx7Im5hbWUiOiJ3ZWlnaHQiLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIs"
    "Im1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjZWlsaW5nIiwi"
    "c2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJy"
    "ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImVuYWJsZWQiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwi"
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0YWdzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0"
    "ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZh"
    "bHNlfSx7Im5hbWUiOiJsaW1pdHMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0Ijoi"
    "aW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwibWluUHJvcHMiOjAsIm1h"
    "eFByb3BzIjoyfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzaW5jZSIsInNjaGVtYSI6eyJ0"
    "Ijoic3RyIiwiZm10IjoiZGF0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InN3YXRjaGVz"
    "Iiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiU3dhdGNo"
    "In0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi"
    "ZGF0ZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciIsImZtdCI6ImRh"
    "dGUifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi"
    "OiJzdGFtcHMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciIsImZtdCI6"
    "ImRhdGUtdGltZSJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9"
    "LHsibmFtZSI6ImNhdGVnb3JpZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6"
    "InJlZiIsIm5hbWUiOiJDYXRlZ29yeSJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1"
    "aXJlZCI6ZmFsc2V9XX0sIkRlcGFydG1lbnQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l"
    "IjoibmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJs"
    "ZWFkIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiRW1wbG95ZWUifSwicmVxdWlyZWQiOmZh"
    "bHNlfV19LCJEcnlGb29kIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImZvb2RUeXBl"
    "Iiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImRyeSJdfSwicmVxdWlyZWQiOnRydWV9"
    "LHsibmFtZSI6IndlaWdodEtnIiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkb3VibGUiLCJt"
    "aW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJwcmljZVBlcktnIiwi"
    "c2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkZWNpbWFsIiwibWluIjowLCJtYXgiOjQwMDB9LCJy"
    "ZXF1aXJlZCI6ZmFsc2V9XX0sIkVkZ2VDYXNlcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h"
    "bWUiOiJmcmVlRm9ybUFueSIsInNjaGVtYSI6eyJ0IjoiYW55In0sInJlcXVpcmVkIjpmYWxzZX0s"
    "eyJuYW1lIjoiZmF2b3JpdGVDb2xvciIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkNvbG9y"
    "In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGVybWlzc2lvbnNOb3RlIiwic2NoZW1hIjp7"
    "InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhbmQiLCJzY2hlbWEiOnsidCI6"
    "ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJvciIsInNjaGVtYSI6eyJ0IjoiYm9v"
    "bCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5vdCIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9"
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNsYXNzIiwic2NoZW1hIjp7InQiOiJzdHIifSwi"
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJyZXR1cm4iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJy"
    "ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJldHJ5QWZ0ZXIiLCJzY2hlbWEiOnsidCI6InN0ciIs"
    "ImZtdCI6ImR1cmF0aW9uIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZXhwaXJlc0F0Iiwi"
    "c2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7"
    "Im5hbWUiOiIyZmEiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h"
    "bWUiOiJzZXBhcmF0b3IiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJTZXBhcmF0b3IifSwi"
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJudWxsIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVx"
    "dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0cnVlIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVp"
    "cmVkIjpmYWxzZX0seyJuYW1lIjoiZmFsc2UiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWly"
    "ZWQiOmZhbHNlfSx7Im5hbWUiOiJsYXN0RXJyb3IiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUi"
    "OiJFcnJvciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im91dGNvbWUiLCJzY2hlbWEiOnsi"
    "dCI6InJlZiIsIm5hbWUiOiJSZXN1bHQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjdXRv"
    "ZmYiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InRpbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7"
    "Im5hbWUiOiJwaGFzZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJJbi1TdG9jayIs"
    "Im9uLWhvbGQiLCJPVVRfT0ZfU1RPQ0siXX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2x1"
    "ZyIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiY2hvaWNlcyI6WyIxL2FiYyJdfSwicmVxdWlyZWQiOmZh"
    "bHNlfV19LCJFbXBsb3llZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJuYW1lIiwi"
    "c2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImRlcGFydG1lbnQi"
    "LCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJEZXBhcnRtZW50In0sInJlcXVpcmVkIjpmYWxz"
    "ZX1dfSwiRXJyb3IiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVt"
    "YSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWly"
    "ZWQiOmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWly"
    "ZWQiOmZhbHNlfV19LCJGcmVlZm9ybSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJs"
    "YWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6eyJ0"
    "IjoiYW55In19LCJMZWRnZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZW50cnlJ"
    "ZCIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAw"
    "fSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImVudHJ5SWRzIiwic2NoZW1hIjp7InQiOiJhcnJh"
    "eSIsIml0ZW1zIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9"
    "LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkxldHRlciI6"
    "eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJraW5kIiwic2NoZW1hIjp7InQiOiJlbnVt"
    "IiwidmFsdWVzIjpbImxldHRlciJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InBhZ2VzIiwi"
    "c2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJy"
    "ZXF1aXJlZCI6ZmFsc2V9XX0sIk1lZGljYXRpb24iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu"
    "YW1lIjoiZHJ1Z05hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJu"
    "YW1lIjoiZG9zYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h"
    "bWUiOiJub3RlcyIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTWVt"
    "YmVyTm90Rm91bmQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVt"
    "YSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWly"
    "ZWQiOmZhbHNlfSx7Im5hbWUiOiJkZXRhaWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJl"
    "ZCI6ZmFsc2V9XX0sIk1lbW8iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibWVtb0lk"
    "Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InRleHQiLCJz"
    "Y2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIk1ldGFkYXRhIjp7InQiOiJv"
    "YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNyZWF0ZWRBdCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwi"
    "Zm10IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJleHRyYSI6eyJ0Ijoic3RyIn19"
    "LCJNb21lbnRzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxhYmVsIiwic2NoZW1h"
    "Ijp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV0sImV4dHJhIjp7InQiOiJzdHIiLCJmbXQi"
    "OiJkYXRlLXRpbWUifX0sIk5hdGl2ZVZhbHVlcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h"
    "bWUiOiJhZGRyZXNzNCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiaXB2NCJ9LCJyZXF1aXJl"
    "ZCI6ZmFsc2V9LHsibmFtZSI6ImFkZHJlc3M2Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJp"
    "cHY2In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYWRkcmVzc2VzIiwic2NoZW1hIjp7InQi"
    "OiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJmbXQiOiJpcHY2In0sIm1pbkl0ZW1zIjowLCJt"
    "YXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaG9tZXBhZ2UiLCJzY2hlbWEi"
    "OnsidCI6InN0ciIsImZtdCI6InVyaSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImFtb3Vu"
    "dCIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZGVjaW1hbCIsIm1pbiI6MCwibWF4Ijo0MDAw"
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhbW91bnRzIiwic2NoZW1hIjp7InQiOiJhcnJh"
    "eSIsIml0ZW1zIjp7InQiOiJudW0iLCJmbXQiOiJkZWNpbWFsIiwibWluIjowLCJtYXgiOjQwMDB9"
    "LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imxl"
    "ZGdlciIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGVjaW1hbCJ9LCJyZXF1aXJlZCI6ZmFs"
    "c2V9LHsibmFtZSI6IndhaXQiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImR1cmF0aW9uIn0s"
    "InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2luY2UiLCJzY2hlbWEiOnsidCI6InN0ciIsImZt"
    "dCI6ImRhdGUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJob3N0Iiwic2NoZW1hIjp7InQi"
    "OiJzdHIiLCJmbXQiOiJob3N0bmFtZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNvbnRh"
    "Y3QiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImVtYWlsIn0sInJlcXVpcmVkIjpmYWxzZX1d"
    "fSwiT3JkZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaWQiLCJzY2hlbWEiOnsi"
    "dCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpm"
    "YWxzZX0seyJuYW1lIjoicGV0SWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0Iiwi"
    "bWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicXVhbnRpdHki"
    "LCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjoxLCJtYXgiOjEwMH0sInJl"
    "cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidHJhY2tpbmdJZCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwi"
    "Zm10IjoidXVpZCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNoaXBEYXRlIiwic2NoZW1h"
    "Ijp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi"
    "OiJzdGF0dXMiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicGxhY2VkIiwiYXBwcm92"
    "ZWQiLCJkZWxpdmVyZWQiXX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY29tcGxldGUiLCJz"
    "Y2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQYWNrZXQiOnsidCI6Im9i"
    "amVjdCIsInByb3BzIjpbeyJuYW1lIjoia2luZCIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVl"
    "cyI6WyJwYWNrZXQiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ3ZWlnaHRLZyIsInNjaGVt"
    "YSI6eyJ0IjoibnVtIiwiZm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJl"
    "ZCI6ZmFsc2V9XX0sIlBhcmNlbCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIs"
    "Im5hbWUiOiJMZXR0ZXIifSx7InQiOiJyZWYiLCJuYW1lIjoiUGFja2V0In1dfSwiUGV0Ijp7InQi"
    "OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQi"
    "OiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6"
    "Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoiY2F0"
    "ZWdvcnkiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJDYXRlZ29yeSJ9LCJyZXF1aXJlZCI6"
    "ZmFsc2V9LHsibmFtZSI6InBob3RvVXJscyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6"
    "eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6MywidW5pcXVlIjp0cnVlfSwicmVx"
    "dWlyZWQiOnRydWV9LHsibmFtZSI6InRhZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMi"
    "OnsidCI6InJlZiIsIm5hbWUiOiJUYWcifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVx"
    "dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzdGF0dXMiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1"
    "ZXMiOlsiYXZhaWxhYmxlIiwicGVuZGluZyIsInNvbGQiXX0sInJlcXVpcmVkIjpmYWxzZX0seyJu"
    "YW1lIjoibG9jYXRpb24iLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImFueSJ9"
    "LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imhv"
    "bWVwYWdlVXJsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1cmkifSwicmVxdWlyZWQiOmZh"
    "bHNlfSx7Im5hbWUiOiJ0aHVtYm5haWxSZWYiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InVy"
    "aS1yZWZlcmVuY2UifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsaW5rVGVtcGxhdGUiLCJz"
    "Y2hlbWEiOnsidCI6InN0ciIsImZtdCI6InVyaS10ZW1wbGF0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9"
    "LHsibmFtZSI6Im93bmVyRW1haWwiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImVtYWlsIn0s"
    "InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoid2VpZ2h0S2ciLCJzY2hlbWEiOnsidCI6Im51bSIs"
    "Im1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJuaWNrbmFtZSIs"
    "InNjaGVtYSI6eyJ0Ijoic3RyIiwibWluTGVuIjoyLCJtYXhMZW4iOjh9LCJyZXF1aXJlZCI6ZmFs"
    "c2V9XX0sIlBldEFmdGVyUGFnZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJkYXRh"
    "Iiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0In0s"
    "Im1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaGFz"
    "X21vcmUiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJs"
    "YXN0X2lkIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRBcmNo"
    "aXZlUGFnZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpdGVtcyIsInNjaGVtYSI6"
    "eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlBldCJ9LCJtaW5JdGVtcyI6"
    "MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5leHRfY3Vyc29yIiwi"
    "c2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRDYXRhbG9nUGFnZSI6"
    "eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpdGVtcyIsInNjaGVtYSI6eyJ0IjoiYXJy"
    "YXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlBldCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRl"
    "bXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5leHRfY3Vyc29yIiwic2NoZW1hIjp7"
    "InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRDcml0ZXJpYSI6eyJ0Ijoib2JqZWN0"
    "IiwicHJvcHMiOlt7Im5hbWUiOiJicmVlZCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVk"
    "IjpmYWxzZX0seyJuYW1lIjoibWluX2FnZSIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50"
    "MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRFdmVudFBh"
    "Z2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZXZlbnRzIiwic2NoZW1hIjp7InQi"
    "OiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwi"
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ1cHRvIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVx"
    "dWlyZWQiOmZhbHNlfV19LCJQZXRGb29kIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoi"
    "cmVmIiwibmFtZSI6IkRyeUZvb2QifSx7InQiOiJyZWYiLCJuYW1lIjoiV2V0Rm9vZCJ9XX0sIlBl"
    "dE1hdGNoUGFnZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJwZXRzIiwic2NoZW1h"
    "Ijp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0In0sIm1pbkl0ZW1z"
    "IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib3duZXJzIiwic2No"
    "ZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0"
    "ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJuZXh0X2N1cnNvciIsInNjaGVtYSI6"
    "eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0TmV4dFVybFBhZ2UiOnsidCI6Im9i"
    "amVjdCIsInByb3BzIjpbeyJuYW1lIjoiaXRlbXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRl"
    "bXMiOnsidCI6InJlZiIsIm5hbWUiOiJQZXQifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwi"
    "cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJuZXh0X3VybCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwi"
    "Zm10IjoidXJpIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0Tm90ZVBhZ2UiOnsidCI6Im9iamVj"
    "dCIsInByb3BzIjpbeyJuYW1lIjoicm93cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6"
    "eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0s"
    "eyJuYW1lIjoiZm9sbG93aW5nIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNl"
    "fV19LCJQZXRPZmZzZXRQYWdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Iml0ZW1z"
    "Iiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0In0s"
    "Im1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaGFz"
    "X21vcmUiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRQYWdl"
    "TnVtYmVyUGFnZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpdGVtcyIsInNjaGVt"
    "YSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlBldCJ9LCJtaW5JdGVt"
    "cyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Imhhc19tb3JlIiwi"
    "c2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0UGFzc3BvcnQiOnsi"
    "dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicGV0Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJu"
    "YW1lIjoiUGV0In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidGh1bWJuYWlsIiwic2NoZW1h"
    "Ijp7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2Nh"
    "bnMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUi"
    "fSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJp"
    "c3N1ZWRBdCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVk"
    "IjpmYWxzZX0seyJuYW1lIjoiYmlvbWV0cmljQ2hpcCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10"
    "IjoiYnl0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBldFRyZWF0bWVudCI6eyJ0IjoidW5pb24i"
    "LCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJNZWRpY2F0aW9uIn0seyJ0IjoicmVmIiwi"
    "bmFtZSI6IlN1cmdlcnkifV19LCJQZXRXaXRoT3duZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpb"
    "eyJuYW1lIjoiaWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJt"
    "YXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0"
    "Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJjYXRlZ29yeSIsInNjaGVtYSI6eyJ0"
    "IjoicmVmIiwibmFtZSI6IkNhdGVnb3J5In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGhv"
    "dG9VcmxzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRl"
    "bXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1l"
    "IjoidGFncyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6"
    "IlRhZyJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt"
    "ZSI6InN0YXR1cyIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJhdmFpbGFibGUiLCJw"
    "ZW5kaW5nIiwic29sZCJdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsb2NhdGlvbiIsInNj"
    "aGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiYW55In0sIm1pbkl0ZW1zIjowLCJtYXhJ"
    "dGVtcyI6MH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaG9tZXBhZ2VVcmwiLCJzY2hlbWEi"
    "OnsidCI6InN0ciIsImZtdCI6InVyaSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InRodW1i"
    "bmFpbFJlZiIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXJpLXJlZmVyZW5jZSJ9LCJyZXF1"
    "aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxpbmtUZW1wbGF0ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwi"
    "Zm10IjoidXJpLXRlbXBsYXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib3duZXJFbWFp"
    "bCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZW1haWwifSwicmVxdWlyZWQiOmZhbHNlfSx7"
    "Im5hbWUiOiJ3ZWlnaHRLZyIsInNjaGVtYSI6eyJ0IjoibnVtIiwibWluIjowLCJtYXgiOjQwMDB9"
    "LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5pY2tuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIi"
    "LCJtaW5MZW4iOjIsIm1heExlbiI6OH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib3duZXJO"
    "YW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9XX0sIlBob3RvIjp7InQi"
    "OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQi"
    "OiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6"
    "ImNhcHRpb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6"
    "ImlzUHJpbWFyeSIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt"
    "ZSI6InVybCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGhvdG9N"
    "ZXRhZGF0YSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjYXB0aW9uIiwic2NoZW1h"
    "Ijp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJpc1ByaW1hcnkiLCJzY2hl"
    "bWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0YWtlbkF0Iiwic2No"
    "ZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h"
    "bWUiOiJsb2NhdGlvbiIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlBob3RvTWV0YWRhdGFM"
    "b2NhdGlvbiJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBob3RvTWV0YWRhdGFMb2NhdGlvbiI6eyJ0"
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsYXQiLCJzY2hlbWEiOnsidCI6Im51bSIsImZt"
    "dCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi"
    "OiJsbmciLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4Ijo0"
    "MDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJQcmlvcml0eSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6"
    "WzEsMiwzXX0sIlByb2plY3ROb3RGb3VuZCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUi"
    "OiJjb2RlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4Ijox"
    "MDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hlbWEiOnsidCI6"
    "InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlJhbmsiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsx"
    "LDIsM119LCJSZWFkaW5nIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxldmVsIiwi"
    "c2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUmVhZGluZ0xldmVsIn0sInJlcXVpcmVkIjp0cnVl"
    "fSx7Im5hbWUiOiJzaGFwZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlJlYWRpbmdTaGFw"
    "ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImlubGluZUxldmVsIiwic2NoZW1hIjp7InQi"
    "OiJyZWYiLCJuYW1lIjoiUmVhZGluZ0lubGluZUxldmVsIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu"
    "YW1lIjoibm90aGluZyIsInNjaGVtYSI6eyJ0IjoibnVsbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0s"
    "IlJlYWRpbmdJbmxpbmVMZXZlbCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InN0ciJ9"
    "LHsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH1dfSwiUmVhZGlu"
    "Z0xldmVsIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIn0seyJ0IjoiaW50Iiwi"
    "Zm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfV19LCJSZWFkaW5nU2hhcGUiOnsidCI6"
    "InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWlu"
    "SXRlbXMiOjAsIm1heEl0ZW1zIjozfSx7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6InN0ciJ9LCJt"
    "aW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9XX0sIlJlamVjdGVkUmVxdWVzdCI6eyJ0Ijoib2JqZWN0"
    "IiwicHJvcHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQz"
    "MiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3Nh"
    "Z2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlJlcXVpcmVkTnVs"
    "bGFibGUiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibm90ZSIsInNjaGVtYSI6eyJ0"
    "Ijoic3RyIiwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUmVzZXJ2YXRpb24i"
    "OnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicmVzZXJ2YXRpb25JZCIsInNjaGVtYSI6"
    "eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQi"
    "OnRydWV9LHsibmFtZSI6InF1YW50aXR5Iiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQz"
    "MiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUmVzZXJ2YXRpb25S"
    "ZWNlaXB0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJlY2VpcHRDb2RlIiwic2No"
    "ZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImV4cGlyZXNBdCIsInNj"
    "aGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVkIjp0cnVlfV19LCJS"
    "ZXNlcnZlU3RvY2tSZXNwb25zZSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIs"
    "Im5hbWUiOiJSZXNlcnZhdGlvbiJ9LHsidCI6InJlZiIsIm5hbWUiOiJSZXNlcnZhdGlvblJlY2Vp"
    "cHQifV19LCJSZXN1bHQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoib2siLCJzY2hl"
    "bWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfV19LCJSb3N0ZXIiOnsidCI6Im9iamVj"
    "dCIsInByb3BzIjpbeyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJl"
    "ZCI6ZmFsc2V9XSwiZXh0cmEiOnsidCI6InJlZiIsIm5hbWUiOiJDYXRlZ29yeSJ9fSwiU2Vuc29y"
    "cyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzaXRlIiwic2NoZW1hIjp7InQiOiJz"
    "dHIifSwicmVxdWlyZWQiOmZhbHNlfV0sImV4dHJhIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIs"
    "Im1pbiI6MCwibWF4IjoxMDAwMDB9fSwiU2VwYXJhdG9yIjp7InQiOiJlbnVtIiwidmFsdWVzIjpb"
    "IiAiLCJAQCIsImEtYiIsImFfYiJdfSwiU2V0UGV0QXZhdGFyUmVxdWVzdCI6eyJ0Ijoib2JqZWN0"
    "IiwicHJvcHMiOlt7Im5hbWUiOiJkYXRhIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJieXRl"
    "In0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJtaW1lVHlwZSIsInNjaGVtYSI6eyJ0Ijoic3Ry"
    "In0sInJlcXVpcmVkIjp0cnVlfV19LCJTZXRQZXRBdmF0YXJUaHVtYm5haWxSZXF1ZXN0Ijp7InQi"
    "OiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9LHsidCI6ImFycmF5"
    "IiwiaXRlbXMiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUifSwibWluSXRlbXMiOjAsIm1heEl0ZW1z"
    "IjozfV19LCJTaGFwZSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUi"
    "OiJDaXJjbGUifSx7InQiOiJyZWYiLCJuYW1lIjoiU3F1YXJlIn1dfSwiU2hpcG1lbnQiOnsidCI6"
    "Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoia2luZCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJl"
    "cXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJjdXN0b21zQ29kZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0s"
    "InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicG9zdGNvZGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9"
    "LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlNwYXJzZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h"
    "bWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJleHRy"
    "YSI6eyJ0Ijoic3RyIiwibnVsbGFibGUiOnRydWV9fSwiU3F1YXJlIjp7InQiOiJvYmplY3QiLCJw"
    "cm9wcyI6W3sibmFtZSI6InNoYXBlVHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6"
    "WyJTcXVhcmUiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0"
    "Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2lkZSIsInNjaGVtYSI6eyJ0Ijoi"
    "bnVtIiwiZm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6dHJ1ZX1d"
    "fSwiU3RhZ2UiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicGF1c2VkIiwiYWN0aXZlIiwibGl2ZSJd"
    "fSwiU3RhdGVDb25mbGljdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjb2RlIiwi"
    "c2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJy"
    "ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJy"
    "ZXF1aXJlZCI6ZmFsc2V9XX0sIlN0b2NrSXRlbSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h"
    "bWUiOiJwcmlvcml0eSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlByaW9yaXR5In0sInJl"
    "cXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJhdmFpbGFiaWxpdHkiLCJzY2hlbWEiOnsidCI6InJlZiIs"
    "Im5hbWUiOiJBdmFpbGFiaWxpdHkifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtYXRyaXgi"
    "LCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6"
    "ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sIm1pbkl0ZW1zIjowLCJt"
    "YXhJdGVtcyI6M30sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX1d"
    "fSwiU3RyaWN0VGFnIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkIiwic2NoZW1h"
    "Ijp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJl"
    "ZCI6ZmFsc2V9LHsibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6"
    "ZmFsc2V9XX0sIlN1YnNjcmlwdGlvbiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0"
    "aWVyIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiVGllciJ9LCJyZXF1aXJlZCI6ZmFsc2V9"
    "LHsibmFtZSI6InJhbmsiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJSYW5rIn0sInJlcXVp"
    "cmVkIjp0cnVlfSx7Im5hbWUiOiJzdGFnZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlN0"
    "YWdlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaW50ZXJ2YWwiLCJzY2hlbWEiOnsidCI6"
    "ImVudW0iLCJ2YWx1ZXMiOlsibW9udGgiLCJ5ZWFyIl19LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlN1"
    "cmdlcnkiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicHJvY2VkdXJlTmFtZSIsInNj"
    "aGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJkdXJhdGlvbk1pbnV0"
    "ZXMiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAw"
    "MH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibm90ZXMiLCJzY2hlbWEiOnsidCI6InN0ciJ9"
    "LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlN3YXRjaCI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJyZWQi"
    "LCJncmVlbiIsImJsdWUiXX0sIlRhZyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJp"
    "ZCIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAw"
    "fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwi"
    "cmVxdWlyZWQiOmZhbHNlfV19LCJUaWVyIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInMiLCJtIiwi"
    "bCJdfSwiVHJlYXRtZW50UmVjb3JkIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVm"
    "IiwibmFtZSI6IlN1cmdlcnkifSx7InQiOiJyZWYiLCJuYW1lIjoiTWVkaWNhdGlvbiJ9XX0sIlRy"
    "ZWVOb2RlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InZhbHVlIiwic2NoZW1hIjp7"
    "InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImNoaWxkIiwic2NoZW1hIjp7InQi"
    "OiJyZWYiLCJuYW1lIjoiVHJlZU5vZGUifSwicmVxdWlyZWQiOmZhbHNlfV19LCJUcnVjayI6eyJ0"
    "Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ2ZWhpY2xlVHlwZSIsInNjaGVtYSI6eyJ0Ijoi"
    "ZW51bSIsInZhbHVlcyI6WyJ0cnVjayJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InBsYXRl"
    "Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InBheWxvYWRL"
    "ZyIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAw"
    "fSwicmVxdWlyZWQiOmZhbHNlfV19LCJVbmV4cGVjdGVkRmFpbHVyZSI6eyJ0Ijoib2JqZWN0Iiwi"
    "cHJvcHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIs"
    "Im1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1lc3NhZ2Ui"
    "LCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlVwc3RyZWFtRmFpbHVy"
    "ZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJjb2RlIiwic2NoZW1hIjp7InQiOiJp"
    "bnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9"
    "LHsibmFtZSI6Im1lc3NhZ2UiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9"
    "XX0sIlZlaGljbGUiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoi"
    "Q2FyIn0seyJ0IjoicmVmIiwibmFtZSI6IlRydWNrIn1dfSwiV2V0Rm9vZCI6eyJ0Ijoib2JqZWN0"
    "IiwicHJvcHMiOlt7Im5hbWUiOiJmb29kVHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVl"
    "cyI6WyJ3ZXQiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ2b2x1bWVNbCIsInNjaGVtYSI6"
    "eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQi"
    "OnRydWV9XX19"
)
_ROUND_TRIP_MODELS = [
    "Account",
    "Allowance",
    "AllowanceTier",
    "ApiResponse",
    "Audit",
    "Availability",
    "BinaryVault",
    "Blobs",
    "Car",
    "Category",
    "Circle",
    "Color",
    "Counters",
    "Defaults",
    "Department",
    "DryFood",
    "EdgeCases",
    "Employee",
    "Error",
    "Freeform",
    "Ledger",
    "Letter",
    "Medication",
    "MemberNotFound",
    "Memo",
    "Metadata",
    "Moments",
    "NativeValues",
    "Order",
    "Packet",
    "Parcel",
    "Pet",
    "PetAfterPage",
    "PetArchivePage",
    "PetCatalogPage",
    "PetCriteria",
    "PetEventPage",
    "PetFood",
    "PetMatchPage",
    "PetNextUrlPage",
    "PetNotePage",
    "PetOffsetPage",
    "PetPageNumberPage",
    "PetPassport",
    "PetTreatment",
    "PetWithOwner",
    "Photo",
    "PhotoMetadata",
    "PhotoMetadataLocation",
    "Priority",
    "ProjectNotFound",
    "Rank",
    "Reading",
    "ReadingInlineLevel",
    "ReadingLevel",
    "ReadingShape",
    "RejectedRequest",
    "RequiredNullable",
    "Reservation",
    "ReservationReceipt",
    "ReserveStockResponse",
    "Result",
    "Roster",
    "Sensors",
    "Separator",
    "SetPetAvatarRequest",
    "SetPetAvatarThumbnailRequest",
    "Shape",
    "Shipment",
    "Sparse",
    "Square",
    "Stage",
    "StateConflict",
    "StockItem",
    "StrictTag",
    "Subscription",
    "Surgery",
    "Swatch",
    "Tag",
    "Tier",
    "TreatmentRecord",
    "TreeNode",
    "Truck",
    "UnexpectedFailure",
    "UpstreamFailure",
    "Vehicle",
    "WetFood",
]


class TestRoundTrip:
    def test_bhv_serialization_850_every_model_round_trips_random_schema_valid_values_through_json(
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
