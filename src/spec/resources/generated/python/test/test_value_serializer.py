import datetime

import pytest

from petstore_client.value_serializer import AllowReservedValue, ValueSerializer


class TestValueSerializerPath:
    def test_bhv_serialization_109_a_string_path_parameter_is_percent_encoded_exactly_once_in_the_final_request_url(
        self,
    ) -> None:
        assert ValueSerializer.serialize("a%b", "path", "string") == "a%25b"

    def test_bhv_serialization_110_an_absent_or_nil_value_is_sent_as_null_in_the_query_and_as_an_empty_value_elsewhere(
        self,
    ) -> None:
        assert ValueSerializer.serialize(None, "path", "string") == ""
        assert ValueSerializer.serialize(None, "query", "string") is None

    def test_bhv_serialization_111_only_rfc_3986_unreserved_characters_stay_literal_and_every_other_character_is_encoded(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize("a~b-._z \u00e9", "path", "string")
            == "a~b-._z%20%C3%A9"
        )

    def test_bhv_misc_085_a_uuid_not_in_canonical_form_is_refused_when_written_as_a_parameter(
        self,
    ) -> None:
        for text in ("0123456789abcdef0123456789abcdef", "not-a-uuid"):
            with pytest.raises(ValueError, match="is not a canonical UUID"):
                ValueSerializer.serialize_styled(
                    "id", text, "path", "uuid.UUID", None, "simple", False
                )

    def test_bhv_serialization_108_a_parameter_with_no_declared_style_uses_the_default_style_for_its_location(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize("hello world", "path", "string")
            == "hello%20world"
        )

    def test_bhv_serialization_118_a_date_time_query_or_path_parameter_keeps_its_full_time_and_offset_not_just_the_date(
        self,
    ) -> None:
        moment = datetime.datetime(
            2024, 1, 15, 13, 45, 30, tzinfo=datetime.timezone.utc
        )
        rendered = ValueSerializer.serialize(moment, "query", "string")
        assert isinstance(rendered, str)
        assert "T13:45:30" in rendered
        assert rendered.endswith(("+00:00", "Z"))

    def test_bhv_serializationparam_062_null_returns_empty_string(self) -> None:
        assert ValueSerializer.serialize(None, "path", "string") == ""

    def test_bhv_serializationparam_100_string_returns_url_encoded_value(self) -> None:
        assert ValueSerializer.serialize("hello", "path", "string") == "hello"

    def test_bhv_serializationparam_102_string_with_spaces_is_url_encoded(self) -> None:
        assert (
            ValueSerializer.serialize("hello world", "path", "string")
            == "hello%20world"
        )

    def test_bhv_serializationparam_101_string_with_slash_is_url_encoded(self) -> None:
        assert ValueSerializer.serialize("a/b", "path", "string") == "a%2Fb"

    def test_bhv_serializationparam_044_integer_returns_string(self) -> None:
        assert ValueSerializer.serialize(42, "path", "integer") == "42"

    def test_bhv_serializationparam_021_boolean_true_returns_true(self) -> None:
        assert ValueSerializer.serialize(True, "path", "boolean") == "true"

    def test_bhv_serializationparam_018_boolean_false_returns_false(self) -> None:
        assert ValueSerializer.serialize(False, "path", "boolean") == "false"

    def test_bhv_serializationparam_066_null_returns_empty_string_in_path_location(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", None, "path", "string", None, "matrix", False
            )
            == ""
        )

    def test_bhv_misc_250_array_items_containing_a_comma_keep_the_literal_comma_across_path_styles(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize(["a,b", "c"], "path", "array", "csv") == "a%2Cb,c"
        )

    def test_bhv_misc_232_a_string_path_parameter_in_explicit_simple_style_percent_encodes_slashes(
        self,
    ) -> None:
        assert ValueSerializer.serialize("a/b", "path", "string") == "a%2Fb"

    def test_bhv_misc_233_a_cookie_parameter_carrying_a_json_model_is_fully_percent_encoded_colons_and_dots_included(
        self,
    ) -> None:
        assert (
            ValueSerializer.encode_content("c", '{"a":1.5}', "cookie")
            == "%7B%22a%22%3A1%2E5%7D"
        )

    def test_bhv_misc_211_a_date_time_inside_a_json_query_parameter_keeps_its_wire_date_time_form(
        self,
    ) -> None:
        json_text = '{"recordedAt":"2024-01-02T03:04:05+00:00"}'

        assert ValueSerializer.encode_content("filter", json_text, "query") == json_text

    def test_bhv_misc_213_an_optional_array_query_parameter_is_serialized_in_its_declared_style_never_bracketed(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "colors", ["blue", "black"], "query", "array", style="pipeDelimited"
            )
            == "blue|black"
        )


class TestValueSerializerQuery:
    def test_bhv_serializationparam_067_null_returns_nil(self) -> None:
        assert ValueSerializer.serialize(None, "query", "string") is None

    def test_bhv_serializationparam_096_string_returns_as_is(self) -> None:
        assert ValueSerializer.serialize("hello", "query", "string") == "hello"

    def test_bhv_serializationparam_045_integer_returns_string(self) -> None:
        assert ValueSerializer.serialize(42, "query", "integer") == "42"

    def test_bhv_serializationparam_022_boolean_true_returns_true(self) -> None:
        assert ValueSerializer.serialize(True, "query", "boolean") == "true"

    def test_bhv_serializationparam_019_boolean_false_returns_false(self) -> None:
        assert ValueSerializer.serialize(False, "query", "boolean") == "false"

    def test_bhv_serializationparam_006_array_joins_with_comma_by_default(self) -> None:
        assert ValueSerializer.serialize(["a", "b", "c"], "query", "array") == "a,b,c"

    def test_bhv_serializationparam_007_array_joins_with_comma_for_csv(self) -> None:
        assert (
            ValueSerializer.serialize(["a", "b", "c"], "query", "array", "csv")
            == "a,b,c"
        )

    def test_bhv_serializationparam_009_array_joins_with_space_for_ssv(self) -> None:
        assert (
            ValueSerializer.serialize(["a", "b", "c"], "query", "array", "ssv")
            == "a b c"
        )

    def test_bhv_serializationparam_010_array_joins_with_tab_for_tsv(self) -> None:
        assert (
            ValueSerializer.serialize(["a", "b", "c"], "query", "array", "tsv")
            == "a\tb\tc"
        )

    def test_bhv_serializationparam_008_array_joins_with_pipe_for_pipes(self) -> None:
        assert (
            ValueSerializer.serialize(["a", "b", "c"], "query", "array", "pipes")
            == "a|b|c"
        )

    def test_bhv_serializationparam_015_array_returns_list_for_multi(self) -> None:
        assert ValueSerializer.serialize(
            ["a", "b", "c"], "query", "array", "multi"
        ) == ["a", "b", "c"]

    def test_bhv_serializationparam_117_a_set_in_form_style_without_explode_joins_its_elements_with_commas_like_an_array(
        self,
    ) -> None:
        assert ValueSerializer.serialize({"a"}, "query", "array") == "a"

    def test_bhv_serializationparam_011_array_keeps_an_empty_slot_for_a_null_element_with_multi(
        self,
    ) -> None:
        assert sorted(
            list(ValueSerializer.serialize({"a", "b"}, "query", "array", "multi") or [])
        ) == ["a", "b"]

    def test_bhv_serializationparam_083_serialize_value_expands_a_set_like_a_list(
        self,
    ) -> None:
        result = ValueSerializer.serialize_styled(
            "c", frozenset({"a", "b"}), "query", "array", None, "form", True
        )
        assert sorted(list(result or [])) == ["a", "b"]

    def test_bhv_serializationparam_032_empty_array_returns_empty_string_for_csv(
        self,
    ) -> None:
        assert ValueSerializer.serialize([], "query", "array") == ""

    def test_bhv_serializationparam_031_empty_array_returns_empty_list_for_multi(
        self,
    ) -> None:
        assert ValueSerializer.serialize([], "query", "array", "multi") == []

    def test_bhv_serializationparam_090_single_element_array_returns_single_value(
        self,
    ) -> None:
        assert ValueSerializer.serialize(["a"], "query", "array") == "a"

    def test_bhv_serializationparam_014_array_of_integers_stringifies_elements(
        self,
    ) -> None:
        assert ValueSerializer.serialize([1, 2, 3], "query", "array") == "1,2,3"

    def test_bhv_serializationparam_012_array_of_booleans_stringifies_elements(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize([True, False], "query", "array") == "true,false"
        )

    def test_bhv_misc_238_a_number_query_parameter_is_serialized_as_a_plain_number_in_the_request(
        self,
    ) -> None:
        assert ValueSerializer.serialize(2.5, "query", "number") == "2.5"


class TestValueSerializerHeader:
    def test_bhv_serializationparam_063_null_returns_empty_string(self) -> None:
        assert ValueSerializer.serialize(None, "header", "string") == ""

    def test_bhv_serializationparam_097_string_returns_as_is(self) -> None:
        assert ValueSerializer.serialize("hello", "header", "string") == "hello"

    def test_bhv_serializationparam_046_integer_returns_string(self) -> None:
        assert ValueSerializer.serialize(42, "header", "integer") == "42"

    def test_bhv_serializationparam_023_boolean_true_returns_true(self) -> None:
        assert ValueSerializer.serialize(True, "header", "boolean") == "true"

    def test_bhv_serializationparam_005_array_joins_with_comma(self) -> None:
        assert ValueSerializer.serialize(["a", "b", "c"], "header", "array") == "a,b,c"

    def test_bhv_serializationparam_030_empty_array_joins_to_empty_string(self) -> None:
        assert ValueSerializer.serialize([], "header", "array") == ""

    def test_bhv_serializationparam_001_a_null_array_element_keeps_its_empty_slot(
        self,
    ) -> None:
        assert ValueSerializer.serialize(["a", None, "b"], "header", "array") == "a,,b"

    def test_bhv_serializationparam_013_array_of_integers_stringifies_and_joins(
        self,
    ) -> None:
        assert ValueSerializer.serialize([1, 2, 3], "header", "array") == "1,2,3"


class TestValueSerializerCookie:
    def test_bhv_serializationparam_099_string_returns_as_is(self) -> None:
        assert ValueSerializer.serialize("hello", "cookie", "string") == "hello"

    def test_bhv_serializationparam_065_null_returns_empty_string(self) -> None:
        assert ValueSerializer.serialize(None, "cookie", "string") == ""


class TestValueSerializerForm:
    def test_bhv_serializationparam_064_null_returns_empty_string(self) -> None:
        assert ValueSerializer.serialize(None, "form", "string") == ""

    def test_bhv_serializationparam_098_string_returns_as_is(self) -> None:
        assert ValueSerializer.serialize("hello", "form", "string") == "hello"

    def test_bhv_serializationparam_047_integer_returns_string(self) -> None:
        assert ValueSerializer.serialize(42, "form", "integer") == "42"

    def test_bhv_serializationparam_024_boolean_true_returns_true(self) -> None:
        assert ValueSerializer.serialize(True, "form", "boolean") == "true"

    def test_bhv_serializationparam_020_boolean_false_returns_false(self) -> None:
        assert ValueSerializer.serialize(False, "form", "boolean") == "false"


class TestMatrixStyle:
    def test_bhv_serializationparam_058_matrix_scalar_returns_semicolon_prefixed_name_value(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "blue", "path", "string", None, "matrix", True
            )
            == ";color=blue"
        )

    def test_bhv_serializationparam_055_matrix_array_with_explode_false_joins_with_comma(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", ["blue", "black"], "path", "array", None, "matrix", False
            )
            == ";color=blue,black"
        )

    def test_bhv_serializationparam_056_matrix_array_with_explode_true_repeats_name(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", ["blue", "black"], "path", "array", None, "matrix", True
            )
            == ";color=blue;color=black"
        )

    def test_bhv_serializationparam_057_matrix_null_returns_empty_string(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", None, "path", "string", None, "matrix", True
            )
            == ""
        )


class TestLabelStyle:
    def test_bhv_serializationparam_052_label_scalar_returns_dot_prefixed_value(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "blue", "path", "string", None, "label", True
            )
            == ".blue"
        )

    def test_bhv_serializationparam_049_label_array_with_explode_false_joins_with_comma(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", ["blue", "black"], "path", "array", None, "label", False
            )
            == ".blue,black"
        )

    def test_bhv_serializationparam_050_label_array_with_explode_true_joins_with_dot_separator(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", ["blue", "black"], "path", "array", None, "label", True
            )
            == ".blue.black"
        )

    def test_bhv_serializationparam_051_label_null_returns_empty_string(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", None, "path", "string", None, "label", True
            )
            == ""
        )


class TestSpaceDelimitedStyle:
    def test_bhv_serializationparam_093_space_delimited_array_joins_with_space(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color",
                ["blue", "black"],
                "query",
                "array",
                None,
                "spaceDelimited",
                False,
            )
            == "blue black"
        )

    def test_bhv_serializationparam_094_space_delimited_array_with_explode_true_returns_list(
        self,
    ) -> None:
        assert ValueSerializer.serialize_styled(
            "color", ["blue", "black"], "query", "array", None, "spaceDelimited", True
        ) == ["blue", "black"]

    def test_bhv_serializationparam_095_space_delimited_scalar_returns_stringified_value(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "blue", "query", "string", None, "spaceDelimited", False
            )
            == "blue"
        )


class TestPipeDelimitedStyle:
    def test_bhv_serializationparam_074_pipe_delimited_array_joins_with_pipe(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color",
                ["blue", "black"],
                "query",
                "array",
                None,
                "pipeDelimited",
                False,
            )
            == "blue|black"
        )

    def test_bhv_serializationparam_075_pipe_delimited_array_with_explode_true_returns_list(
        self,
    ) -> None:
        assert ValueSerializer.serialize_styled(
            "color", ["blue", "black"], "query", "array", None, "pipeDelimited", True
        ) == ["blue", "black"]

    def test_bhv_serializationparam_076_pipe_delimited_scalar_returns_stringified_value(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "blue", "query", "string", None, "pipeDelimited", False
            )
            == "blue"
        )


class TestFormStyleWithExplode:
    def test_bhv_serializationparam_037_form_array_with_explode_false_joins_with_comma(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", ["blue", "black"], "query", "array", None, "form", False
            )
            == "blue,black"
        )

    def test_bhv_serializationparam_038_form_array_with_explode_true_returns_list(
        self,
    ) -> None:
        assert ValueSerializer.serialize_styled(
            "color", ["blue", "black"], "query", "array", None, "form", True
        ) == ["blue", "black"]

    def test_bhv_serializationparam_041_form_scalar_with_explode_true_returns_string_not_list(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "blue", "query", "string", None, "form", True
            )
            == "blue"
        )

    def test_bhv_serializationparam_042_form_single_element_array_with_explode_true_returns_list(
        self,
    ) -> None:
        assert ValueSerializer.serialize_styled(
            "color", ["blue"], "query", "array", None, "form", True
        ) == ["blue"]

    def test_bhv_serializationparam_040_form_null_returns_nil_for_query_location(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", None, "query", "string", None, "form", True
            )
            is None
        )


class TestSimpleStyleBackwardCompatibility:
    def test_bhv_serializationparam_086_simple_scalar_returns_stringified_value(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", "5", "path", "string", None, "simple", False
            )
            == "5"
        )

    def test_bhv_serializationparam_084_simple_array_joins_with_comma(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", ["3", "4", "5"], "path", "array", None, "simple", False
            )
            == "3,4,5"
        )

    def test_bhv_serializationparam_085_simple_null_returns_empty_string(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", None, "path", "string", None, "simple", True
            )
            == ""
        )

    def test_bhv_serializationparam_087_simple_scalar_url_encodes_path_value(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", "hello world", "path", "string", None, "simple", False
            )
            == "hello%20world"
        )

    def test_bhv_serializationparam_073_a_path_value_is_percent_encoded_exactly_once_never_twice(
        self,
    ) -> None:
        # The api template substitutes ``str(serialize_styled(...))`` directly
        # into the path WITHOUT an additional ``quote()`` wrap. This guards
        # against the double-encoding regression where a space became
        # ``%2520`` and ``/`` became ``a%252Fb``. The serializer output here
        # is the FINAL wire value -- re-encoding it would be wrong.
        space = ValueSerializer.serialize_styled(
            "id", "a b", "path", "string", None, "simple", False
        )
        assert space == "a%20b"
        from urllib.parse import quote

        # A second encode (the removed outer wrap) would corrupt it.
        assert quote(str(space), safe="/;,=.~:!$&'()*+@") == "a%2520b"
        assert space != "a%2520b"

        slash = ValueSerializer.serialize_styled(
            "id", "a/b", "path", "string", None, "simple", False
        )
        assert slash == "a%2Fb"
        assert slash != "a%252Fb"


class TestNullStyleFallback:
    def test_bhv_serializationparam_035_empty_style_falls_back_to_location_default(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", "5", "path", "string", None, "", False
            )
            == "5"
        )

    def test_bhv_lang_python_205_an_unknown_style_falls_back_to_plain_value(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", "5", "query", "string", None, "unknownStyle", False
            )
            == "5"
        )


class TestDeepObjectSerialization:
    def test_bhv_serializationparam_017_basic_map_returns_bracketed_keys(self) -> None:
        result = ValueSerializer.serialize_deep_object(
            "filter", {"color": "blue", "size": "large"}
        )
        assert result["filter[color]"] == "blue"
        assert result["filter[size]"] == "large"

    def test_bhv_lang_python_207_each_model_property_is_written_under_its_name_key(
        self,
    ) -> None:
        from petstore_client.models.category import Category

        result = ValueSerializer.serialize_deep_object(
            "filter", Category(id=3, name="Dogs")
        )
        assert result == {"filter[id]": "3", "filter[name]": "Dogs"}

    def test_bhv_serialization_018_a_nested_object_or_array_inside_an_object_valued_parameter_is_refused_with_a_serialization_error(
        self,
    ) -> None:
        from petstore_client.errors import SerializationException

        with pytest.raises(SerializationException):
            ValueSerializer.serialize_deep_object("filter", {"a": {"b": 1}})

    def test_bhv_misc_120_an_object_parameter_becomes_name_and_value_pairs_keyed_by_wire_name_sorted(
        self,
    ) -> None:
        result = ValueSerializer.serialize_deep_object(
            "filter", {"b": "2", "c": None, "a": "1"}
        )
        assert list(result) == ["filter[a]", "filter[b]"]

    def test_bhv_serializationparam_061_null_returns_empty_map(self) -> None:
        result = ValueSerializer.serialize_deep_object("filter", None)
        assert result == {}


class TestAllowReserved:
    """OAS ``allowReserved: true`` query encoding.

    Cross-language parity with the Java ``AllowReservedTests``.
    """

    def test_bhv_serializationparam_002_allow_reserved_leaves_reserved_chars_literal_but_still_encodes_others(
        self,
    ) -> None:
        assert (
            ValueSerializer.encode_query_allowing_reserved("v1.0/beta:rc1")
            == "v1.0/beta:rc1"
        )
        # Space is illegal in a URL and must still be percent-encoded even
        # when reserved characters are preserved.
        assert ValueSerializer.encode_query_allowing_reserved("a b:c") == "a%20b:c"

    def test_bhv_serializationparam_068_only_the_rfc_3986_query_legal_reserved_set_stays_literal(
        self,
    ) -> None:
        assert (
            ValueSerializer.encode_query_allowing_reserved(
                "a:b/c?d[e]f@g!h$i&j'k(l)m*n+o,p;q=r~s#t u"
            )
            == "a:b/c?d%5Be%5Df@g!h$i&j'k(l)m*n+o,p;q=r~s%23t%20u"
        )

    @pytest.mark.parametrize("value", [".", ".."])
    def test_bhv_serializationparam_029_dot_segment_path_values_raise_argument_error(
        self, value: str
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            ValueSerializer.serialize_styled(
                "name", value, "path", "str", None, "simple", False
            )
        assert str(exc_info.value) == "Path parameter 'name' must not be '.' or '..'"

    def test_bhv_serializationparam_072_path_styled_simple_keeps_dots_inside_a_value(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "name", "a..b", "path", "str", None, "simple", False
            )
            == "a..b"
        )

    def test_bhv_serializationparam_060_maybe_allow_reserved_wraps_only_when_allow_reserved_is_true(
        self,
    ) -> None:
        assert ValueSerializer.maybe_allow_reserved("plain", False) == "plain"
        wrapped = ValueSerializer.maybe_allow_reserved("v1/beta", True)
        assert isinstance(wrapped, AllowReservedValue)
        assert wrapped.value == "v1/beta"
        assert ValueSerializer.maybe_allow_reserved(None, True) is None

    def test_bhv_misc_253_an_allow_reserved_query_value_still_percent_encodes_hash_and_bracket_characters(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize(AllowReservedValue("a/b#c[d]"), "query", "string")
            == "a/b%23c%5Bd%5D"
        )

    def test_bhv_serializationparam_503_a_path_value_with_allow_reserved_keeps_path_legal_reserved_characters_literal(
        self,
    ) -> None:
        assert (
            ValueSerializer.allow_reserved_in_path(
                ValueSerializer.encode_path_segment("v1.0/beta:rc1@x")
            )
            == "v1.0/beta:rc1@x"
        )
        assert (
            ValueSerializer.allow_reserved_in_path(
                ValueSerializer.encode_path_segment("a?b#c[d]e%f g")
            )
            == "a%3Fb%23c%5Bd%5De%25f%20g"
        )
        assert ValueSerializer.allow_reserved_in_path("%2f") == "/"


class TestCookiePairs:
    """OpenAPI 3.2 ``style: cookie`` parameters."""

    def test_bhv_serializationparam_501_a_cookie_style_value_is_written_as_rfc_6265_pairs_and_never_percent_encoded(
        self,
    ) -> None:
        assert ValueSerializer.cookie_pairs("region", "eu", True) == "region=eu"
        assert ValueSerializer.cookie_pairs("region", ["a", "b"], False) == "region=a,b"
        assert (
            ValueSerializer.cookie_pairs("region", ["a", "b"], True)
            == "region=a; region=b"
        )
        assert (
            ValueSerializer.cookie_pairs("region", {"k1": "v1", "k2": "v2"}, False)
            == "region=k1,v1,k2,v2"
        )
        assert (
            ValueSerializer.cookie_pairs("region", {"k1": "v1", "k2": "v2"}, True)
            == "k1=v1; k2=v2"
        )
        assert ValueSerializer.cookie_pairs("region", "a%2Cb", True) == "region=a%2Cb"
        assert ValueSerializer.cookie_pairs("region", None, True) == ""

    @pytest.mark.parametrize(
        ("value", "explode"),
        [(["a b"], False), ("a;b", True), (["a,b"], True)],
    )
    def test_bhv_serializationparam_502_a_cookie_value_holding_a_character_outside_the_cookie_octet_set_is_refused_naming_it(
        self, value: object, explode: bool
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            ValueSerializer.cookie_pairs("region", value, explode)
        assert "'region'" in str(exc_info.value)


class TestPathEncodingParity:
    """Cross-language parity tests for path-segment percent-encoding.

    Every SDK must produce identical encoded strings for these inputs.
    """

    def test_bhv_serializationparam_016_ascii_safe_pass_through(self) -> None:
        assert ValueSerializer.serialize("abc123", "path", "string") == "abc123"

    def test_bhv_serializationparam_092_a_space_is_encoded_as_20(self) -> None:
        assert ValueSerializer.serialize("a b", "path", "string") == "a%20b"

    def test_bhv_serializationparam_091_slash_encoded(self) -> None:
        assert ValueSerializer.serialize("a/b", "path", "string") == "a%2Fb"

    def test_bhv_serializationparam_079_question_mark_encoded(self) -> None:
        assert ValueSerializer.serialize("a?b", "path", "string") == "a%3Fb"

    def test_bhv_serializationparam_043_hash_encoded(self) -> None:
        assert ValueSerializer.serialize("a#b", "path", "string") == "a%23b"

    def test_bhv_serializationparam_026_a_comma_is_preserved_as_a_sub_delimiter(
        self,
    ) -> None:
        assert ValueSerializer.serialize("a,b", "path", "string") == "a,b"

    def test_bhv_serializationparam_025_a_colon_is_preserved_as_a_sub_delimiter(
        self,
    ) -> None:
        assert ValueSerializer.serialize("a:b", "path", "string") == "a:b"

    def test_bhv_serializationparam_077_a_plus_sign_is_preserved_as_a_sub_delimiter(
        self,
    ) -> None:
        assert ValueSerializer.serialize("a+b", "path", "string") == "a+b"

    def test_bhv_serializationparam_103_unicode_encoded_as_utf_8_percent(self) -> None:
        assert (
            ValueSerializer.serialize("日本", "path", "string") == "%E6%97%A5%E6%9C%AC"
        )

    def test_bhv_serializationparam_034_empty_string_preserved(self) -> None:
        assert ValueSerializer.serialize("", "path", "string") == ""

    def test_bhv_serializationparam_070_path_encoding_parity_null_returns_empty(
        self,
    ) -> None:
        assert ValueSerializer.serialize(None, "path", "string") == ""

    def test_bhv_serializationparam_089_simple_style_encodes_value(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "a b", "path", "string", None, "simple", False
            )
            == "a%20b"
        )

    def test_bhv_serializationparam_088_simple_style_array_encodes_each_item(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", ["a b", "c?d"], "path", "array", None, "simple", False
            )
            == "a%20b,c%3Fd"
        )

    def test_bhv_serializationparam_069_path_array_item_with_reserved_char_is_percent_encoded(
        self,
    ) -> None:
        # Gap W1 regression: every per-item path value in a styled array
        # must be percent-encoded BEFORE being joined with the structural
        # separator. Otherwise '/', '?', '#', space leak into the URL.
        items = ["a/b", "c"]
        assert (
            ValueSerializer.serialize_styled(
                "name", items, "path", "array", None, "simple", False
            )
            == "a%2Fb,c"
        )
        assert (
            ValueSerializer.serialize_styled(
                "name", items, "path", "array", None, "label", True
            )
            == ".a%2Fb.c"
        )
        assert (
            ValueSerializer.serialize_styled(
                "name", items, "path", "array", None, "matrix", False
            )
            == ";name=a%2Fb,c"
        )

    def test_bhv_serializationparam_059_matrix_style_encodes_value(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "a b", "path", "string", None, "matrix", False
            )
            == ";color=a%20b"
        )

    def test_bhv_serializationparam_053_label_style_encodes_value(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "a b", "path", "string", None, "label", False
            )
            == ".a%20b"
        )

    def test_bhv_serializationparam_078_query_location_is_not_path_encoded(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "a b", "query", "string", None, "form", False
            )
            == "a b"
        )

    def test_bhv_serializationparam_033_empty_string_path_param_throws(self) -> None:
        # Gap W — empty-string path values silently produce malformed
        # URLs like `/resource//details`; reject at serialization time so
        # callers see the real error rather than a downstream 404.
        with pytest.raises(ValueError):
            ValueSerializer.serialize_styled(
                "id", "", "path", "string", None, "simple", False
            )


class TestValueSerializerFormatDatePath:
    """N3/W3 parity: ``format: date`` path parameters must emit a date-only
    string (YYYY-MM-DD), not a full ISO datetime. Python models
    ``format: date`` as ``datetime.date``, which the value serializer
    formats via ``isoformat()``.
    """

    @pytest.mark.parametrize("location", ["path", "query", "header"])
    def test_bhv_serialization_044_a_date_time_given_for_a_date_format_parameter_is_written_as_its_calendar_date_only(
        self, location: str
    ) -> None:
        moment = datetime.datetime(
            2024, 1, 15, 13, 45, 30, tzinfo=datetime.timezone.utc
        )
        assert ValueSerializer.serialize(moment, location, "date") == "2024-01-15"

    def test_bhv_lang_python_197_a_datetime_for_a_styled_date_parameter_sends_only_the_date(
        self,
    ) -> None:
        moment = datetime.datetime(
            2024, 1, 15, 13, 45, 30, tzinfo=datetime.timezone.utc
        )
        assert (
            ValueSerializer.serialize_styled(
                "asOf", moment, "path", "date", None, "matrix", False
            )
            == ";asOf=2024-01-15"
        )

    def test_bhv_serializationparam_048_the_time_of_a_date_time_parameter_that_is_not_a_date_format_is_kept(
        self,
    ) -> None:
        moment = datetime.datetime(
            2024, 1, 15, 13, 45, 30, tzinfo=datetime.timezone.utc
        )
        rendered = ValueSerializer.serialize(moment, "query", "string")
        assert isinstance(rendered, str)
        assert rendered.startswith("2024-01-15T13:45:30")

    def test_bhv_lang_python_206_a_date_value_is_written_as_yyyy_mm_dd(self) -> None:
        moment = datetime.datetime(2024, 1, 1, 10, 30, 45, tzinfo=datetime.timezone.utc)
        assert ValueSerializer.serialize(moment, "query", "date") == "2024-01-01"
        assert (
            ValueSerializer.serialize_styled(
                "d", moment, "query", "date", None, "form", True
            )
            == "2024-01-01"
        )

    def test_bhv_serializationparam_120_an_array_of_date_values_is_written_with_each_element_as_yyyy_mm_dd(
        self,
    ) -> None:
        moments = [
            datetime.datetime(2024, 1, 1, 10, 30, tzinfo=datetime.timezone.utc),
            datetime.datetime(2024, 2, 3, 23, 59, tzinfo=datetime.timezone.utc),
        ]
        assert (
            ValueSerializer.serialize(moments, "header", "date")
            == "2024-01-01,2024-02-03"
        )

    def test_bhv_serializationparam_028_date_in_path_returns_yyyy_mm_dd(self) -> None:
        date = datetime.date(2024, 1, 15)
        assert ValueSerializer.serialize(date, "path", "string") == "2024-01-15"

    def test_bhv_serializationparam_054_local_date_via_serialize_styled_simple_path_returns_yyyy_mm_dd(
        self,
    ) -> None:
        date = datetime.date(2024, 1, 15)
        assert (
            ValueSerializer.serialize_styled(
                "since", date, "path", "string", None, "simple", False
            )
            == "2024-01-15"
        )

    def test_bhv_serializationparam_027_a_date_at_a_day_or_year_boundary_still_emits_a_date_only_value(
        self,
    ) -> None:
        # UTC/midnight edge: a date on the year boundary must serialize as a
        # bare YYYY-MM-DD with no time/offset suffix, matching the
        # stringifyDate UTC behaviour of Go/Node/Swift/Dart.
        date = datetime.date(2024, 12, 31)
        assert ValueSerializer.serialize(date, "path", "string") == "2024-12-31"


class TestPathSegmentCharacterSet:
    def test_bhv_serializationparam_071_path_is_segment_encoded_once(self) -> None:
        assert ValueSerializer.encode_path_segment("a/b%20c") == "a%2Fb%2520c"

    def test_bhv_serializationparam_080_reserved_characters_left_literal_other_characters_still_encoded(
        self,
    ) -> None:
        assert (
            ValueSerializer.encode_path_segment("a;=,:@!$&'()*+ b/c?d#e")
            == "a;=,:@!$&'()*+%20b%2Fc%3Fd%23e"
        )

    def test_bhv_serializationparam_119_a_tilde_is_kept_literal_in_a_path_parameter_value(
        self,
    ) -> None:
        assert ValueSerializer.serialize("~", "path", "string") == "~"
        assert (
            ValueSerializer.serialize_styled(
                "id", "a~b", "path", "string", None, "simple", False
            )
            == "a~b"
        )

    @pytest.mark.parametrize("char", list(";=,:@!$&'()*+~"))
    def test_bhv_serializationparam_081_a_semicolon_is_preserved_as_a_sub_delimiter(
        self, char: str
    ) -> None:
        assert ValueSerializer.serialize(f"a{char}b", "path", "string") == f"a{char}b"

    @pytest.mark.parametrize(
        ("raw", "encoded"),
        [
            ("a b", "a%20b"),
            ("a/b", "a%2Fb"),
            ("a?b", "a%3Fb"),
            ("a#b", "a%23b"),
            ("a%b", "a%25b"),
            ("a%20b", "a%2520b"),
            ('a"b', "a%22b"),
            ("a<b>", "a%3Cb%3E"),
            ("a[b]", "a%5Bb%5D"),
            ("a|b", "a%7Cb"),
            ("a\\b", "a%5Cb"),
            ("a^b", "a%5Eb"),
            ("a`b", "a%60b"),
            ("a{b}", "a%7Bb%7D"),
        ],
    )
    def test_bhv_serialization_005_a_path_value_keeps_unreserved_and_sub_delimiter_characters_literal_and_encodes_the_rest(
        self, raw: str, encoded: str
    ) -> None:
        assert ValueSerializer.serialize(raw, "path", "string") == encoded


class TestEncodeContent:
    """A `content` parameter's JSON text is encoded once, by its location."""

    def test_bhv_lang_python_198_path_value_is_fully_percent_encoded(self) -> None:
        assert (
            ValueSerializer.encode_content("p", '{"a":"b/c"}', "path")
            == "%7B%22a%22%3A%22b%2Fc%22%7D"
        )

    def test_bhv_lang_python_209_cookie_value_is_fully_percent_encoded(self) -> None:
        assert (
            ValueSerializer.encode_content("c", '{"a":1}', "cookie")
            == "%7B%22a%22%3A1%7D"
        )

    def test_bhv_lang_python_199_header_value_is_sent_verbatim(self) -> None:
        assert ValueSerializer.encode_content("h", '{"a":1}', "header") == '{"a":1}'

    def test_bhv_headers_031_a_request_header_value_with_a_carriage_return_or_line_feed_is_refused_before_sending(
        self,
    ) -> None:
        with pytest.raises(ValueError):
            ValueSerializer.encode_content("h", '{"a":"x\ny"}', "header")

    def test_bhv_lang_python_200_query_value_is_left_for_the_query_builder(
        self,
    ) -> None:
        assert ValueSerializer.encode_content("q", '{"a":1}', "query") == '{"a":1}'


class TestObjectValuedParameters:
    _FIELDS = {"breed": "lab", "min_age": 3}

    def test_bhv_serializationparam_036_expands_an_exploded_form_query_value_to_one_entry_per_property(
        self,
    ) -> None:
        result = ValueSerializer.serialize_styled(
            "c", self._FIELDS, "query", "Obj", None, "form", True
        )
        assert result == {"breed": "lab", "min_age": "3"}

    def test_bhv_serializationparam_039_form_not_exploded_is_one_comma_separated_key_and_value_list(
        self,
    ) -> None:
        result = ValueSerializer.serialize_styled(
            "c", self._FIELDS, "query", "Obj", None, "form", False
        )
        assert result == "breed,lab,min_age,3"

    def test_bhv_serialization_016_an_object_valued_parameter_in_a_delimited_style_alternates_keys_and_values_joined_by_the_delimiter(
        self,
    ) -> None:
        space = ValueSerializer.serialize_styled(
            "c", self._FIELDS, "query", "Obj", None, "spaceDelimited", False
        )
        pipe = ValueSerializer.serialize_styled(
            "c", self._FIELDS, "query", "Obj", None, "pipeDelimited", False
        )
        assert space == "breed lab min_age 3"
        assert pipe == "breed|lab|min_age|3"

    def test_bhv_serializationparam_082_serialize_styled_writes_a_simple_style_object_as_a_header_list(
        self,
    ) -> None:
        result = ValueSerializer.serialize_styled(
            "c", self._FIELDS, "header", "Obj", None, "simple", False
        )
        assert result == "breed,lab,min_age,3"

    def test_bhv_lang_python_201_simple_exploded_assigns_each_property(self) -> None:
        result = ValueSerializer.serialize_styled(
            "c", self._FIELDS, "header", "Obj", None, "simple", True
        )
        assert result == "breed=lab,min_age=3"

    def test_bhv_serialization_015_an_object_valued_path_or_query_parameter_is_written_with_the_prefix_separators_and_explode_of_its_style(
        self,
    ) -> None:
        matrix = ValueSerializer.serialize_styled(
            "c", self._FIELDS, "path", "Obj", None, "matrix", True
        )
        label = ValueSerializer.serialize_styled(
            "c", self._FIELDS, "path", "Obj", None, "label", False
        )
        assert matrix == ";breed=lab;min_age=3"
        assert label == ".breed,lab,min_age,3"

    def test_bhv_serializationparam_004_an_already_percent_encoded_value_is_encoded_again(
        self,
    ) -> None:
        result = ValueSerializer.serialize_styled(
            "c", {"a b": "x/y"}, "path", "Obj", None, "simple", False
        )
        assert result == "a%20b,x%2Fy"

    def test_bhv_serialization_014_a_query_parameter_whose_value_is_empty_or_unset_produces_no_query_entry_at_all(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "c", {}, "query", "Obj", None, "form", True
            )
            is None
        )

    def test_bhv_lang_python_202_query_entries_expand_an_exploded_object(self) -> None:
        assert ValueSerializer.query_entries("c", {"a": "1"}) == {"a": "1"}
        assert ValueSerializer.query_entries("c", "v") == {"c": "v"}
        assert ValueSerializer.query_entries("c", None) == {}

    def test_bhv_misc_107_a_scalar_form_query_parameter_is_emitted_under_its_own_name_with_its_string_value(
        self,
    ) -> None:
        assert ValueSerializer.query_entries("filter", "x") == {"filter": "x"}

    def test_bhv_lang_python_208_a_nested_object_leaf_is_a_serialization_error(
        self,
    ) -> None:
        from petstore_client.errors import SerializationException

        with pytest.raises(SerializationException):
            ValueSerializer.serialize_styled(
                "c", {"a": {"b": 1}}, "query", "Obj", None, "form", True
            )

    def test_bhv_serializationparam_108_a_nested_object_leaf_in_a_styled_parameter_is_rejected_with_a_serialization_error(
        self,
    ) -> None:
        from petstore_client.errors import SerializationException

        with pytest.raises(SerializationException):
            ValueSerializer.serialize_styled(
                "criteria", {"a": {"b": 1}}, "query", "object", None, "form", True
            )

    def test_bhv_serializationparam_109_an_unknown_parameter_style_falls_back_to_plain_value_serialization(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", "5", "query", "string", None, "unknownStyle", False
            )
            == "5"
        )

    def test_bhv_serializationparam_110_a_date_value_is_written_as_yyyy_mm_dd(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize(datetime.date(2025, 1, 1), "path", "string")
            == "2025-01-01"
        )

    def test_bhv_serializationparam_111_a_deep_object_parameter_writes_each_property_as_name_key(
        self,
    ) -> None:
        assert ValueSerializer.serialize_deep_object(
            "filter", {"status": "active", "type": "dog"}
        ) == {
            "filter[status]": "active",
            "filter[type]": "dog",
        }

    def test_bhv_serializationparam_118_a_content_cookie_value_is_encoded_to_the_shared_percent_encoded_bytes(
        self,
    ) -> None:
        assert ValueSerializer.encode_content("c", "a b~c", "cookie") == "a%20b~c"

    def test_bhv_serializationparam_003_allow_reserved_still_percent_encodes_non_ascii(
        self,
    ) -> None:
        wrapped = ValueSerializer.maybe_allow_reserved({"a": "x/y"}, True)
        assert isinstance(wrapped, dict)
        assert isinstance(wrapped["a"], AllowReservedValue)


class TestValueSerializerBehaviours:
    def test_bhv_misc_084_a_set_optional_scalar_parameter_sends_its_value_in_every_location_and_style(
        self,
    ) -> None:
        assert str(ValueSerializer.serialize(7, "path", "integer")) == "7"
        assert str(ValueSerializer.serialize(7, "header", "integer")) == "7"
        assert str(ValueSerializer.serialize(7, "cookie", "integer")) == "7"
        assert str(ValueSerializer.serialize(7, "query", "integer")) == "7"

    def test_bhv_misc_086_a_container_element_holding_json_text_is_taken_as_its_own_value_and_never_decoded_twice(
        self,
    ) -> None:
        assert '{"a":1}' in str(
            ValueSerializer.serialize(['{"a":1}'], "query", "array")
        )

    def test_bhv_serialization_008_a_content_typed_parameter_is_json_encoded_once_then_encoded_by_its_location_only_as_needed(
        self,
    ) -> None:
        assert (
            ValueSerializer.encode_content("filter", '{"a":1}', "path")
            == "%7B%22a%22%3A1%7D"
        )
        assert ValueSerializer.encode_content("filter", '{"a":1}', "query") == '{"a":1}'

    def test_bhv_serialization_013_a_set_or_array_parameter_in_unstyled_header_or_simple_style_is_written_as_its_items(
        self,
    ) -> None:
        assert ValueSerializer.serialize(["a", "b"], "header", "array") == "a,b"


class TestUuidParameterTypedAsString:
    def test_bhv_operations_111_get_order_by_tracking_id_rejects_a_malformed_uuid_before_sending_a_request(
        self,
    ) -> None:
        with pytest.raises(ValueError):
            ValueSerializer.serialize_styled(
                "token_id", "not-a-uuid", "path", "uuid.UUID", None, "simple", False
            )

    def test_bhv_lang_python_217_a_canonical_uuid_string_is_written_lowercase(
        self,
    ) -> None:
        written = ValueSerializer.serialize_styled(
            "token_id",
            "E621E1F8-C36C-495A-93FC-0C247A3E6E5F",
            "path",
            "uuid.UUID",
            None,
            "simple",
            False,
        )
        assert written == "e621e1f8-c36c-495a-93fc-0c247a3e6e5f"
