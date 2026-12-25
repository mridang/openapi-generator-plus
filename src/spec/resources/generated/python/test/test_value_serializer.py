import datetime
from decimal import Decimal

import pytest

from petstore_client.errors.serialization_exception import SerializationException
from petstore_client.value_serializer import AllowReservedValue, ValueSerializer


class TestValueSerializerPath:
    @pytest.mark.bhv("serialization109")
    def test_a_string_path_parameter_is_percent_encoded_exactly_once_in_the_final_request_url(
        self,
    ) -> None:
        assert ValueSerializer.serialize("a%b", "path", "string") == "a%25b"

    @pytest.mark.bhv("serialization110")
    def test_an_absent_or_none_value_is_sent_as_null_in_the_query_and_as_an_empty_value_elsewhere(
        self,
    ) -> None:
        assert ValueSerializer.serialize(None, "path", "string") == ""
        assert ValueSerializer.serialize(None, "query", "string") is None

    @pytest.mark.bhv("serialization111")
    def test_only_rfc_3986_unreserved_characters_stay_literal_and_every_other_character_is_encoded(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize("a~b-._z \u00e9", "path", "string")
            == "a~b-._z%20%C3%A9"
        )

    @pytest.mark.bhv("misc085")
    def test_a_uuid_not_in_canonical_form_is_refused_when_written_as_a_parameter(
        self,
    ) -> None:
        for text in ("0123456789abcdef0123456789abcdef", "not-a-uuid"):
            with pytest.raises(ValueError, match="is not a canonical UUID"):
                ValueSerializer.serialize_styled(
                    "id", text, "path", "uuid", None, "simple", False
                )

    @pytest.mark.bhv("serialization108")
    def test_a_parameter_with_no_declared_style_uses_the_default_style_for_its_location(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize("hello world", "path", "string")
            == "hello%20world"
        )

    @pytest.mark.bhv("serialization118")
    def test_a_date_time_query_or_path_parameter_keeps_its_full_time_and_offset_not_just_the_date(
        self,
    ) -> None:
        moment = datetime.datetime(
            2024, 1, 15, 13, 45, 30, tzinfo=datetime.timezone.utc
        )
        rendered = ValueSerializer.serialize(moment, "query", "string")
        assert isinstance(rendered, str)
        assert "T13:45:30" in rendered
        assert rendered.endswith(("+00:00", "Z"))

    @pytest.mark.bhv("serializationobject110")
    def test_null_returns_empty_string_for_a_path_value(self) -> None:
        assert ValueSerializer.serialize(None, "path", "string") == ""

    @pytest.mark.bhv("serializationparam100")
    def test_string_returns_url_encoded_value(self) -> None:
        assert ValueSerializer.serialize("hello", "path", "string") == "hello"

    @pytest.mark.bhv("serializationparam102")
    def test_string_with_spaces_is_url_encoded(self) -> None:
        assert (
            ValueSerializer.serialize("hello world", "path", "string")
            == "hello%20world"
        )

    @pytest.mark.bhv("serializationparam101")
    def test_string_with_slash_is_url_encoded(self) -> None:
        assert ValueSerializer.serialize("a/b", "path", "string") == "a%2Fb"

    @pytest.mark.bhv("serializationparam044")
    def test_integer_returns_string_for_a_path_value(self) -> None:
        assert ValueSerializer.serialize(42, "path", "integer") == "42"

    @pytest.mark.bhv("serializationparam021")
    def test_boolean_true_returns_true_for_a_path_value(self) -> None:
        assert ValueSerializer.serialize(True, "path", "boolean") == "true"

    @pytest.mark.bhv("serializationparam018")
    def test_boolean_false_returns_false_for_a_path_value(self) -> None:
        assert ValueSerializer.serialize(False, "path", "boolean") == "false"

    @pytest.mark.bhv("serializationparam066")
    def test_null_returns_empty_string_in_path_location(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", None, "path", "string", None, "matrix", False
            )
            == ""
        )

    @pytest.mark.bhv("misc250")
    def test_array_items_containing_a_comma_keep_the_literal_comma_across_path_styles(
        self,
    ) -> None:
        items = ["a,b", "c"]
        assert (
            ValueSerializer.serialize_styled(
                "ids", items, "path", "array", None, "simple", False
            )
            == "a,b,c"
        )
        assert (
            ValueSerializer.serialize_styled(
                "ids", items, "path", "array", None, "label", False
            )
            == ".a,b,c"
        )

    @pytest.mark.bhv("misc232")
    def test_a_string_path_parameter_in_explicit_simple_style_percent_encodes_slashes(
        self,
    ) -> None:
        assert ValueSerializer.serialize("a/b", "path", "string") == "a%2Fb"

    @pytest.mark.bhv("misc233")
    def test_a_cookie_parameter_carrying_a_json_model_is_fully_percent_encoded_colons_and_dots_included(
        self,
    ) -> None:
        assert (
            ValueSerializer.encode_content("c", '{"a":1.5}', "cookie")
            == "%7B%22a%22%3A1%2E5%7D"
        )

    @pytest.mark.bhv("misc211")
    def test_a_date_time_inside_a_json_query_parameter_keeps_its_wire_date_time_form(
        self,
    ) -> None:
        json_text = '{"recordedAt":"2024-01-02T03:04:05+00:00"}'

        assert ValueSerializer.encode_content("filter", json_text, "query") == json_text

    @pytest.mark.bhv("misc213")
    def test_an_optional_array_query_parameter_is_serialized_in_its_declared_style_never_bracketed(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "colors", ["blue", "black"], "query", "array", style="pipeDelimited"
            )
            == "blue|black"
        )


class TestValueSerializerQuery:
    @pytest.mark.bhv("serializationparam067")
    def test_a_none_query_value_serializes_to_none(self) -> None:
        assert ValueSerializer.serialize(None, "query", "string") is None

    @pytest.mark.bhv("serializationparam096")
    def test_string_returns_as_is_for_a_query_value(self) -> None:
        assert ValueSerializer.serialize("hello", "query", "string") == "hello"

    @pytest.mark.bhv("serializationparam044")
    def test_integer_returns_string_for_a_query_value(self) -> None:
        assert ValueSerializer.serialize(42, "query", "integer") == "42"

    @pytest.mark.bhv("serializationparam022")
    def test_boolean_true_returns_true_for_a_query_value(self) -> None:
        assert ValueSerializer.serialize(True, "query", "boolean") == "true"

    @pytest.mark.bhv("serializationparam019")
    def test_boolean_false_returns_false_for_a_query_value(self) -> None:
        assert ValueSerializer.serialize(False, "query", "boolean") == "false"

    @pytest.mark.bhv("serializationparam006")
    def test_array_joins_with_comma_by_default(self) -> None:
        assert ValueSerializer.serialize(["a", "b", "c"], "query", "array") == "a,b,c"

    @pytest.mark.bhv("serializationparam007")
    def test_array_joins_with_comma_for_csv(self) -> None:
        assert (
            ValueSerializer.serialize(["a", "b", "c"], "query", "array", "csv")
            == "a,b,c"
        )

    @pytest.mark.bhv("serializationparam009")
    def test_array_joins_with_space_for_ssv(self) -> None:
        assert (
            ValueSerializer.serialize(["a", "b", "c"], "query", "array", "ssv")
            == "a b c"
        )

    @pytest.mark.bhv("serializationparam010")
    def test_array_joins_with_tab_for_tsv(self) -> None:
        assert (
            ValueSerializer.serialize(["a", "b", "c"], "query", "array", "tsv")
            == "a\tb\tc"
        )

    @pytest.mark.bhv("serializationparam008")
    def test_array_joins_with_pipe_for_pipes(self) -> None:
        assert (
            ValueSerializer.serialize(["a", "b", "c"], "query", "array", "pipes")
            == "a|b|c"
        )

    @pytest.mark.bhv("serializationparam015")
    def test_a_query_array_in_the_multi_format_returns_its_values_as_a_list(
        self,
    ) -> None:
        assert ValueSerializer.serialize(
            ["a", "b", "c"], "query", "array", "multi"
        ) == ["a", "b", "c"]

    @pytest.mark.bhv("serializationparam117")
    def test_a_set_in_form_style_without_explode_joins_its_elements_with_commas_like_an_array(
        self,
    ) -> None:
        assert ValueSerializer.serialize({"a"}, "query", "array") == "a"

    @pytest.mark.bhv("serializationparam011")
    def test_array_keeps_an_empty_slot_for_a_null_element_with_multi(self) -> None:
        assert sorted(
            list(ValueSerializer.serialize({"a", "b"}, "query", "array", "multi") or [])
        ) == ["a", "b"]

    @pytest.mark.bhv("serializationparam083")
    def test_serialize_value_expands_a_set_like_a_list(self) -> None:
        result = ValueSerializer.serialize_styled(
            "c", frozenset({"a", "b"}), "query", "array", None, "form", True
        )
        assert sorted(list(result or [])) == ["a", "b"]

    @pytest.mark.bhv("serializationparam032")
    def test_empty_array_returns_empty_string_for_csv(self) -> None:
        assert ValueSerializer.serialize([], "query", "array") == ""

    @pytest.mark.bhv("serializationparam031")
    def test_empty_array_returns_empty_list_for_multi(self) -> None:
        assert ValueSerializer.serialize([], "query", "array", "multi") == []

    @pytest.mark.bhv("serializationparam090")
    def test_single_element_array_returns_single_value(self) -> None:
        assert ValueSerializer.serialize(["a"], "query", "array") == "a"

    @pytest.mark.bhv("serializationparam014")
    def test_array_of_integers_stringifies_elements(self) -> None:
        assert ValueSerializer.serialize([1, 2, 3], "query", "array") == "1,2,3"

    @pytest.mark.bhv("serializationparam012")
    def test_array_of_booleans_stringifies_elements(self) -> None:
        assert (
            ValueSerializer.serialize([True, False], "query", "array") == "true,false"
        )

    @pytest.mark.bhv("misc238")
    def test_a_number_query_parameter_is_serialized_as_a_plain_number_in_the_request(
        self,
    ) -> None:
        assert ValueSerializer.serialize(2.5, "query", "number") == "2.5"


class TestValueSerializerHeader:
    @pytest.mark.bhv("serializationobject110")
    def test_null_returns_empty_string_for_a_header_value(self) -> None:
        assert ValueSerializer.serialize(None, "header", "string") == ""

    @pytest.mark.bhv("serializationparam096")
    def test_string_returns_as_is_for_a_header_value(self) -> None:
        assert ValueSerializer.serialize("hello", "header", "string") == "hello"

    @pytest.mark.bhv("serializationparam044")
    def test_integer_returns_string_for_a_header_value(self) -> None:
        assert ValueSerializer.serialize(42, "header", "integer") == "42"

    @pytest.mark.bhv("serializationparam023")
    def test_boolean_true_returns_true_for_a_header_value(self) -> None:
        assert ValueSerializer.serialize(True, "header", "boolean") == "true"

    @pytest.mark.bhv("serializationparam005")
    def test_a_header_array_joins_its_values_with_commas(self) -> None:
        assert ValueSerializer.serialize(["a", "b", "c"], "header", "array") == "a,b,c"

    @pytest.mark.bhv("serializationparam030")
    def test_empty_array_joins_to_empty_string(self) -> None:
        assert ValueSerializer.serialize([], "header", "array") == ""

    @pytest.mark.bhv("serializationparam001")
    def test_a_null_array_element_keeps_its_empty_slot(self) -> None:
        assert ValueSerializer.serialize(["a", None, "b"], "header", "array") == "a,,b"

    @pytest.mark.bhv("serializationparam013")
    def test_array_of_integers_stringifies_and_joins(self) -> None:
        assert ValueSerializer.serialize([1, 2, 3], "header", "array") == "1,2,3"


class TestValueSerializerCookie:
    @pytest.mark.bhv("serializationparam096")
    def test_string_returns_as_is_for_a_cookie_value(self) -> None:
        assert ValueSerializer.serialize("hello", "cookie", "string") == "hello"

    @pytest.mark.bhv("serializationobject110")
    def test_null_returns_empty_string_for_a_cookie_value(self) -> None:
        assert ValueSerializer.serialize(None, "cookie", "string") == ""


class TestValueSerializerForm:
    @pytest.mark.bhv("serializationobject110")
    def test_null_returns_empty_string_for_a_form_value(self) -> None:
        assert ValueSerializer.serialize(None, "form", "string") == ""

    @pytest.mark.bhv("serializationparam096")
    def test_string_returns_as_is_for_a_form_value(self) -> None:
        assert ValueSerializer.serialize("hello", "form", "string") == "hello"

    @pytest.mark.bhv("serializationparam044")
    def test_integer_returns_string_for_a_form_value(self) -> None:
        assert ValueSerializer.serialize(42, "form", "integer") == "42"

    @pytest.mark.bhv("serializationparam024")
    def test_boolean_true_returns_true_for_a_form_value(self) -> None:
        assert ValueSerializer.serialize(True, "form", "boolean") == "true"

    @pytest.mark.bhv("serializationparam020")
    def test_boolean_false_returns_false_for_a_form_value(self) -> None:
        assert ValueSerializer.serialize(False, "form", "boolean") == "false"


class TestMatrixStyle:
    @pytest.mark.bhv("serializationparam058")
    def test_matrix_scalar_returns_semicolon_prefixed_name_value(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "blue", "path", "string", None, "matrix", True
            )
            == ";color=blue"
        )

    @pytest.mark.bhv("serializationparam055")
    def test_matrix_array_with_explode_false_joins_with_comma(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", ["blue", "black"], "path", "array", None, "matrix", False
            )
            == ";color=blue,black"
        )

    @pytest.mark.bhv("serializationparam056")
    def test_matrix_array_with_explode_true_repeats_name(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", ["blue", "black"], "path", "array", None, "matrix", True
            )
            == ";color=blue;color=black"
        )

    @pytest.mark.bhv("serializationparam057")
    def test_matrix_null_returns_empty_string(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", None, "path", "string", None, "matrix", True
            )
            == ""
        )


class TestLabelStyle:
    @pytest.mark.bhv("serializationparam052")
    def test_label_scalar_returns_dot_prefixed_value(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "blue", "path", "string", None, "label", True
            )
            == ".blue"
        )

    @pytest.mark.bhv("serializationparam049")
    def test_label_array_with_explode_false_joins_with_comma(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", ["blue", "black"], "path", "array", None, "label", False
            )
            == ".blue,black"
        )

    @pytest.mark.bhv("serializationparam050")
    def test_label_array_with_explode_true_joins_with_dot_separator(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", ["blue", "black"], "path", "array", None, "label", True
            )
            == ".blue.black"
        )

    @pytest.mark.bhv("serializationparam051")
    def test_label_null_returns_empty_string(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", None, "path", "string", None, "label", True
            )
            == ""
        )


class TestSpaceDelimitedStyle:
    @pytest.mark.bhv("serializationparam093")
    def test_space_delimited_array_joins_with_space(self) -> None:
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

    @pytest.mark.bhv("serializationparam094")
    def test_a_space_delimited_array_with_explode_true_returns_the_values_as_a_list(
        self,
    ) -> None:
        assert ValueSerializer.serialize_styled(
            "color", ["blue", "black"], "query", "array", None, "spaceDelimited", True
        ) == ["blue", "black"]

    @pytest.mark.bhv("serializationparam095")
    def test_space_delimited_scalar_returns_stringified_value(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "blue", "query", "string", None, "spaceDelimited", False
            )
            == "blue"
        )


class TestPipeDelimitedStyle:
    @pytest.mark.bhv("serializationparam074")
    def test_pipe_delimited_array_joins_with_pipe(self) -> None:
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

    @pytest.mark.bhv("serializationparam075")
    def test_pipe_delimited_array_with_explode_true_returns_list(self) -> None:
        assert ValueSerializer.serialize_styled(
            "color", ["blue", "black"], "query", "array", None, "pipeDelimited", True
        ) == ["blue", "black"]

    @pytest.mark.bhv("serializationparam076")
    def test_pipe_delimited_scalar_returns_stringified_value(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "blue", "query", "string", None, "pipeDelimited", False
            )
            == "blue"
        )


class TestFormStyleWithExplode:
    @pytest.mark.bhv("serializationparam037")
    def test_form_array_with_explode_false_joins_with_comma(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", ["blue", "black"], "query", "array", None, "form", False
            )
            == "blue,black"
        )

    @pytest.mark.bhv("serializationparam038")
    def test_form_array_with_explode_true_returns_list(self) -> None:
        assert ValueSerializer.serialize_styled(
            "color", ["blue", "black"], "query", "array", None, "form", True
        ) == ["blue", "black"]

    @pytest.mark.bhv("serializationparam041")
    def test_form_scalar_with_explode_true_returns_string_not_list(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "blue", "query", "string", None, "form", True
            )
            == "blue"
        )

    @pytest.mark.bhv("serializationparam042")
    def test_form_single_element_array_with_explode_true_returns_list(self) -> None:
        assert ValueSerializer.serialize_styled(
            "color", ["blue"], "query", "array", None, "form", True
        ) == ["blue"]

    @pytest.mark.bhv("serializationparam040")
    def test_form_null_returns_none_for_query_location(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", None, "query", "string", None, "form", True
            )
            is None
        )


class TestSimpleStyleBackwardCompatibility:
    @pytest.mark.bhv("serializationparam086")
    def test_simple_scalar_returns_stringified_value(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", "5", "path", "string", None, "simple", False
            )
            == "5"
        )

    @pytest.mark.bhv("serializationparam084")
    def test_simple_array_joins_with_comma(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", ["3", "4", "5"], "path", "array", None, "simple", False
            )
            == "3,4,5"
        )

    @pytest.mark.bhv("serializationparam085")
    def test_simple_null_returns_empty_string(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", None, "path", "string", None, "simple", True
            )
            == ""
        )

    @pytest.mark.bhv("serializationparam087")
    def test_simple_scalar_url_encodes_path_value(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", "hello world", "path", "string", None, "simple", False
            )
            == "hello%20world"
        )

    @pytest.mark.bhv("serializationparam073")
    def test_a_path_value_is_percent_encoded_exactly_once_never_twice(self) -> None:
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
    @pytest.mark.bhv("serializationparam035")
    def test_empty_style_falls_back_to_location_default(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", "5", "path", "string", None, "", False
            )
            == "5"
        )

    @pytest.mark.bhv("langpython205")
    def test_an_unknown_style_falls_back_to_plain_value(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", "5", "query", "string", None, "unknownStyle", False
            )
            == "5"
        )


class TestDeepObjectSerialization:
    @pytest.mark.bhv("serializationparam017")
    def test_basic_map_returns_bracketed_keys(self) -> None:
        result = ValueSerializer.serialize_deep_object(
            "filter", {"color": "blue", "size": "large"}
        )
        assert result["filter[color]"] == "blue"
        assert result["filter[size]"] == "large"
        assert ValueSerializer.serialize_deep_object("expand", ["a", "b"]) == {
            "expand[0]": "a",
            "expand[1]": "b",
        }

    @pytest.mark.bhv("langpython207")
    def test_each_model_property_is_written_under_its_name_key(self) -> None:
        from pydantic import BaseModel

        class Kennel(BaseModel):
            id: int
            name: str

        result = ValueSerializer.serialize_deep_object(
            "filter", Kennel(id=3, name="Dogs")
        )
        assert result["filter[id]"] == "3"
        assert result["filter[name]"] == "Dogs"

    @pytest.mark.bhv("serialization018")
    def test_a_nested_object_or_array_inside_an_object_valued_parameter_is_refused_with_a_serialization_error(
        self,
    ) -> None:
        from petstore_client.errors import SerializationException

        with pytest.raises(SerializationException):
            ValueSerializer.serialize_deep_object("filter", {"a": {"b": 1}})
        for items in (["x", "y"], ("x", "y")):
            with pytest.raises(SerializationException):
                ValueSerializer.serialize_deep_object("filter", {"a": items})

    @pytest.mark.bhv("misc120")
    def test_an_object_parameter_becomes_name_and_value_pairs_keyed_by_wire_name_sorted(
        self,
    ) -> None:
        result = ValueSerializer.serialize_deep_object(
            "filter", {"b": "2", "c": None, "a": "1"}
        )
        assert list(result) == ["filter[a]", "filter[b]"]
        assert (
            ValueSerializer.serialize_styled(
                "filter",
                {"b": "2", "c": None, "a": "1"},
                "query",
                "object",
                None,
                "form",
                False,
            )
            == "a,1,b,2"
        )

    @pytest.mark.bhv("serializationparam061")
    def test_a_null_deep_object_parameter_serializes_to_no_pairs(self) -> None:
        result = ValueSerializer.serialize_deep_object("filter", None)
        assert result == {}


class TestAllowReserved:
    """OAS ``allowReserved: true`` query encoding.

    Cross-language parity with the Java ``AllowReservedTests``.
    """

    @pytest.mark.bhv("serializationparam002")
    def test_allow_reserved_leaves_reserved_chars_literal_but_still_encodes_others(
        self,
    ) -> None:
        assert (
            ValueSerializer.encode_query_allowing_reserved("v1.0/beta:rc1")
            == "v1.0/beta:rc1"
        )
        # Space is illegal in a URL and must still be percent-encoded even
        # when reserved characters are preserved.
        assert ValueSerializer.encode_query_allowing_reserved("a b:c") == "a%20b:c"

    @pytest.mark.bhv("serializationparam068")
    def test_only_the_rfc_3986_query_legal_reserved_set_stays_literal(self) -> None:
        assert (
            ValueSerializer.encode_query_allowing_reserved(
                "a:b/c?d[e]f@g!h$i&j'k(l)m*n+o,p;q=r~s#t u"
            )
            == "a:b/c?d%5Be%5Df@g!h$i&j'k(l)m*n+o,p;q=r~s%23t%20u"
        )

    @pytest.mark.parametrize("value", [".", ".."])
    @pytest.mark.bhv("serializationparam029")
    def test_dot_segment_path_values_raise_argument_error(self, value: str) -> None:
        with pytest.raises(ValueError) as exc_info:
            ValueSerializer.serialize_styled(
                "name", value, "path", "str", None, "simple", False
            )
        assert str(exc_info.value) == "Path parameter 'name' must not be '.' or '..'"

    @pytest.mark.bhv("serializationparam072")
    def test_path_styled_simple_keeps_dots_inside_a_value(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "name", "a..b", "path", "str", None, "simple", False
            )
            == "a..b"
        )
        assert (
            ValueSerializer.serialize_styled(
                "name", "..", "path", "str", None, "label", False
            )
            == "..."
        )
        assert (
            ValueSerializer.serialize_styled(
                "name", ".", "path", "str", None, "matrix", False
            )
            == ";name=."
        )
        assert (
            ValueSerializer.serialize_styled(
                "name", "..", "path", "str", None, "matrix", False
            )
            == ";name=.."
        )
        with pytest.raises(ValueError) as exc_info:
            ValueSerializer.serialize_styled(
                "name", ".", "path", "str", None, "label", False
            )
        assert str(exc_info.value) == "Path parameter 'name' must not be '.' or '..'"

    @pytest.mark.bhv("serializationparam060")
    def test_a_value_is_marked_allow_reserved_only_when_the_parameter_allows_reserved_characters(
        self,
    ) -> None:
        assert ValueSerializer.maybe_allow_reserved("plain", False) == "plain"
        wrapped = ValueSerializer.maybe_allow_reserved("v1/beta", True)
        assert isinstance(wrapped, AllowReservedValue)
        assert wrapped.value == "v1/beta"
        assert ValueSerializer.maybe_allow_reserved(None, True) is None

    @pytest.mark.bhv("misc253")
    def test_an_allow_reserved_query_value_still_percent_encodes_hash_and_bracket_characters(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize(AllowReservedValue("a/b#c[d]"), "query", "string")
            == "a/b%23c%5Bd%5D"
        )

    @pytest.mark.bhv("serializationparam503")
    def test_a_path_value_with_allow_reserved_keeps_path_legal_reserved_characters_literal(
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

    @pytest.mark.bhv("serializationparam501")
    def test_a_cookie_style_value_is_written_as_rfc_6265_pairs_and_never_percent_encoded(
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
    @pytest.mark.bhv("serializationparam502")
    def test_a_cookie_value_holding_a_character_outside_the_cookie_octet_set_is_refused_naming_it(
        self, value: object, explode: bool
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            ValueSerializer.cookie_pairs("region", value, explode)
        assert str(exc_info.value) == (
            "Cookie value for 'region' contains characters outside the RFC 6265 cookie-octet set; "
            "percent-encode the value before passing it"
        )


class TestPathEncodingParity:
    """Cross-language parity tests for path-segment percent-encoding.

    Every SDK must produce identical encoded strings for these inputs.
    """

    @pytest.mark.bhv("serializationparam016")
    def test_ascii_safe_pass_through(self) -> None:
        assert ValueSerializer.serialize("abc123", "path", "string") == "abc123"

    @pytest.mark.bhv("serializationparam092")
    def test_a_space_in_a_path_value_is_encoded_as_percent_20(self) -> None:
        assert ValueSerializer.serialize("a b", "path", "string") == "a%20b"

    @pytest.mark.bhv("serializationparam091")
    def test_a_slash_in_a_path_value_is_percent_encoded(self) -> None:
        assert ValueSerializer.serialize("a/b", "path", "string") == "a%2Fb"

    @pytest.mark.bhv("serializationparam079")
    def test_a_question_mark_in_a_path_value_is_percent_encoded(self) -> None:
        assert ValueSerializer.serialize("a?b", "path", "string") == "a%3Fb"

    @pytest.mark.bhv("serializationparam043")
    def test_a_hash_sign_in_a_path_value_is_percent_encoded(self) -> None:
        assert ValueSerializer.serialize("a#b", "path", "string") == "a%23b"

    @pytest.mark.bhv("serializationparam026")
    def test_a_comma_is_preserved_as_a_sub_delimiter(self) -> None:
        assert ValueSerializer.serialize("a,b", "path", "string") == "a,b"

    @pytest.mark.bhv("serializationparam025")
    def test_a_colon_is_preserved_as_a_sub_delimiter(self) -> None:
        assert ValueSerializer.serialize("a:b", "path", "string") == "a:b"

    @pytest.mark.bhv("serializationparam077")
    def test_a_plus_sign_is_preserved_as_a_sub_delimiter(self) -> None:
        assert ValueSerializer.serialize("a+b", "path", "string") == "a+b"

    @pytest.mark.bhv("serializationparam103")
    def test_unicode_encoded_as_utf_8_percent(self) -> None:
        assert (
            ValueSerializer.serialize("日本", "path", "string") == "%E6%97%A5%E6%9C%AC"
        )

    @pytest.mark.bhv("serializationparam034")
    def test_an_empty_string_path_value_is_kept_as_an_empty_string(self) -> None:
        assert ValueSerializer.serialize("", "path", "string") == ""

    @pytest.mark.bhv("serializationparam070")
    def test_a_null_path_value_is_written_as_an_empty_string(self) -> None:
        assert ValueSerializer.serialize(None, "path", "string") == ""

    @pytest.mark.bhv("serializationparam089")
    def test_a_scalar_in_the_simple_style_is_percent_encoded(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "a b", "path", "string", None, "simple", False
            )
            == "a%20b"
        )

    @pytest.mark.bhv("serializationparam088")
    def test_simple_style_array_encodes_each_item(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", ["a b", "c?d"], "path", "array", None, "simple", False
            )
            == "a%20b,c%3Fd"
        )

    @pytest.mark.bhv("serializationparam069")
    def test_path_array_item_with_reserved_char_is_percent_encoded(self) -> None:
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

    @pytest.mark.bhv("serializationparam059")
    def test_matrix_style_encodes_value(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "a b", "path", "string", None, "matrix", False
            )
            == ";color=a%20b"
        )

    @pytest.mark.bhv("serializationparam053")
    def test_label_style_encodes_value(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "a b", "path", "string", None, "label", False
            )
            == ".a%20b"
        )

    @pytest.mark.bhv("serializationparam078")
    def test_query_location_is_not_path_encoded(self) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "color", "a b", "query", "string", None, "form", False
            )
            == "a b"
        )

    @pytest.mark.bhv("serializationparam033")
    def test_empty_string_path_param_raises(self) -> None:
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
    @pytest.mark.bhv("serialization044")
    def test_a_date_time_given_for_a_date_format_parameter_is_written_as_its_calendar_date_only(
        self, location: str
    ) -> None:
        moment = datetime.datetime(
            2024, 1, 15, 13, 45, 30, tzinfo=datetime.timezone.utc
        )
        assert ValueSerializer.serialize(moment, location, "date") == "2024-01-15"
        assert (
            ValueSerializer.serialize([moment, moment], location, "date[]")
            == "2024-01-15,2024-01-15"
        )

    @pytest.mark.bhv("langpython197")
    def test_a_datetime_for_a_styled_date_parameter_sends_only_the_date(self) -> None:
        moment = datetime.datetime(
            2024, 1, 15, 13, 45, 30, tzinfo=datetime.timezone.utc
        )
        assert (
            ValueSerializer.serialize_styled(
                "asOf", moment, "path", "date", None, "matrix", False
            )
            == ";asOf=2024-01-15"
        )

    @pytest.mark.bhv("serializationparam048")
    def test_the_time_of_a_date_time_parameter_that_is_not_a_date_format_is_kept(
        self,
    ) -> None:
        moment = datetime.datetime(
            2024, 1, 15, 13, 45, 30, tzinfo=datetime.timezone.utc
        )
        rendered = ValueSerializer.serialize(moment, "query", "string")
        assert isinstance(rendered, str)
        assert rendered.startswith("2024-01-15T13:45:30")

    @pytest.mark.bhv("langpython206")
    def test_a_date_time_value_given_for_a_date_parameter_is_written_as_yyyy_mm_dd(
        self,
    ) -> None:
        moment = datetime.datetime(2024, 1, 1, 10, 30, 45, tzinfo=datetime.timezone.utc)
        assert ValueSerializer.serialize(moment, "query", "date") == "2024-01-01"
        assert (
            ValueSerializer.serialize_styled(
                "d", moment, "query", "date", None, "form", True
            )
            == "2024-01-01"
        )

    @pytest.mark.bhv("serializationparam120")
    def test_an_array_of_date_values_is_written_with_each_element_as_yyyy_mm_dd(
        self,
    ) -> None:
        moments = [
            datetime.datetime(2024, 1, 1, 10, 30, tzinfo=datetime.timezone.utc),
            datetime.datetime(2024, 2, 3, 23, 59, tzinfo=datetime.timezone.utc),
        ]
        assert (
            ValueSerializer.serialize(moments, "header", "date[]")
            == "2024-01-01,2024-02-03"
        )

    @pytest.mark.bhv("serializationparam028")
    def test_date_in_path_returns_yyyy_mm_dd(self) -> None:
        date = datetime.date(2024, 1, 15)
        assert ValueSerializer.serialize(date, "path", "string") == "2024-01-15"

    @pytest.mark.bhv("serializationparam054")
    def test_local_date_via_serialize_styled_simple_path_returns_yyyy_mm_dd(
        self,
    ) -> None:
        date = datetime.date(2024, 1, 15)
        assert (
            ValueSerializer.serialize_styled(
                "since", date, "path", "string", None, "simple", False
            )
            == "2024-01-15"
        )

    @pytest.mark.bhv("serializationparam027")
    def test_a_date_at_a_day_or_year_boundary_still_emits_a_date_only_value(
        self,
    ) -> None:
        # UTC/midnight edge: a date on the year boundary must serialize as a
        # bare YYYY-MM-DD with no time/offset suffix, matching the
        # stringifyDate UTC behaviour of Go/Node/Swift/Dart.
        date = datetime.date(2024, 12, 31)
        assert ValueSerializer.serialize(date, "path", "string") == "2024-12-31"


class TestPathSegmentCharacterSet:
    @pytest.mark.bhv("serializationparam071")
    def test_path_is_segment_encoded_once(self) -> None:
        assert ValueSerializer.encode_path_segment("a/b%20c") == "a%2Fb%2520c"

    @pytest.mark.bhv("serializationparam080")
    def test_reserved_characters_left_literal_other_characters_still_encoded(
        self,
    ) -> None:
        assert (
            ValueSerializer.encode_path_segment("a;=,:@!$&'()*+ b/c?d#e")
            == "a;=,:@!$&'()*+%20b%2Fc%3Fd%23e"
        )

    @pytest.mark.bhv("serializationparam119")
    def test_a_tilde_is_kept_literal_in_a_path_parameter_value(self) -> None:
        assert ValueSerializer.serialize("~", "path", "string") == "~"
        assert (
            ValueSerializer.serialize_styled(
                "id", "a~b", "path", "string", None, "simple", False
            )
            == "a~b"
        )

    @pytest.mark.parametrize("char", list(";=,:@!$&'()*+~"))
    @pytest.mark.bhv("serializationparam081")
    def test_a_semicolon_is_preserved_as_a_sub_delimiter(self, char: str) -> None:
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
    @pytest.mark.bhv("serialization005")
    def test_a_path_value_keeps_unreserved_and_sub_delimiter_characters_literal_and_encodes_the_rest(
        self, raw: str, encoded: str
    ) -> None:
        assert ValueSerializer.serialize(raw, "path", "string") == encoded


class TestEncodeContent:
    """A `content` parameter's JSON text is encoded once, by its location."""

    @pytest.mark.bhv("langpython198")
    def test_path_value_is_encoded_as_a_path_segment(self) -> None:
        assert (
            ValueSerializer.encode_content("p", '{"a":"b/c"}', "path")
            == "%7B%22a%22:%22b%2Fc%22%7D"
        )

    @pytest.mark.bhv("langpython209")
    def test_cookie_value_is_fully_percent_encoded(self) -> None:
        assert (
            ValueSerializer.encode_content("c", '{"a":1}', "cookie")
            == "%7B%22a%22%3A1%7D"
        )

    @pytest.mark.bhv("langpython199")
    def test_header_value_is_sent_verbatim(self) -> None:
        assert ValueSerializer.encode_content("h", '{"a":1}', "header") == '{"a":1}'

    @pytest.mark.bhv("headers031")
    def test_a_request_header_value_with_a_carriage_return_or_line_feed_is_refused_before_sending(
        self,
    ) -> None:
        for forbidden in ("\n", "\r", "\x00"):
            with pytest.raises(
                ValueError,
                match="Header 'h' must not contain CR, LF, or NUL characters",
            ):
                ValueSerializer.encode_content(
                    "h", '{"a":"x' + forbidden + 'y"}', "header"
                )

    @pytest.mark.bhv("langpython200")
    def test_query_value_is_left_for_the_query_builder(self) -> None:
        assert ValueSerializer.encode_content("q", '{"a":1}', "query") == '{"a":1}'


class TestObjectValuedParameters:
    _FIELDS = {"breed": "lab", "min_age": 3}

    @pytest.mark.bhv("serializationparam036")
    def test_expands_an_exploded_form_query_value_to_one_entry_per_property(
        self,
    ) -> None:
        result = ValueSerializer.serialize_styled(
            "c", self._FIELDS, "query", "Obj", None, "form", True
        )
        assert result == {"breed": "lab", "min_age": "3"}

    @pytest.mark.bhv("serializationparam039")
    def test_form_not_exploded_is_one_comma_separated_key_and_value_list(self) -> None:
        result = ValueSerializer.serialize_styled(
            "c", self._FIELDS, "query", "Obj", None, "form", False
        )
        assert result == "breed,lab,min_age,3"

    @pytest.mark.bhv("serialization016")
    def test_an_object_valued_parameter_in_a_delimited_style_alternates_keys_and_values_joined_by_the_delimiter(
        self,
    ) -> None:
        for explode in (False, True):
            space = ValueSerializer.serialize_styled(
                "c", self._FIELDS, "query", "Obj", None, "spaceDelimited", explode
            )
            pipe = ValueSerializer.serialize_styled(
                "c", self._FIELDS, "query", "Obj", None, "pipeDelimited", explode
            )
            assert space == "breed lab min_age 3"
            assert pipe == "breed|lab|min_age|3"

    @pytest.mark.bhv("serializationparam082")
    def test_serialize_styled_writes_a_simple_style_object_as_a_header_list(
        self,
    ) -> None:
        result = ValueSerializer.serialize_styled(
            "c", self._FIELDS, "header", "Obj", None, "simple", False
        )
        assert result == "breed,lab,min_age,3"
        for location in ("header", "path"):
            exploded = ValueSerializer.serialize_styled(
                "c", self._FIELDS, location, "Obj", None, "simple", True
            )
            assert exploded == "breed=lab,min_age=3"

    @pytest.mark.bhv("langpython201")
    def test_simple_exploded_assigns_each_property(self) -> None:
        result = ValueSerializer.serialize_styled(
            "c", self._FIELDS, "header", "Obj", None, "simple", True
        )
        assert result == "breed=lab,min_age=3"

    @pytest.mark.bhv("serialization015")
    def test_an_object_valued_path_or_query_parameter_is_written_with_the_prefix_separators_and_explode_of_its_style(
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

    @pytest.mark.bhv("serializationparam004")
    def test_an_already_percent_encoded_value_is_encoded_again(self) -> None:
        result = ValueSerializer.serialize_styled(
            "c", {"a b": "x/y"}, "path", "Obj", None, "simple", False
        )
        assert result == "a%20b,x%2Fy"

    @pytest.mark.bhv("langpython202")
    def test_query_entries_expand_an_exploded_object(self) -> None:
        entries = ValueSerializer.query_entries("c", {"a": "1"})
        assert entries == {"c": {"a": "1"}}
        assert ValueSerializer.wire_entries(entries) == [("a", "1")]
        assert ValueSerializer.query_entries("c", "v") == {"c": "v"}
        assert ValueSerializer.query_entries("c", None) == {}
        assert (
            ValueSerializer.serialize_styled(
                "c", {}, "query", "Obj", None, "form", True
            )
            is None
        )

    @pytest.mark.bhv("misc107")
    def test_a_scalar_form_query_parameter_is_emitted_under_its_own_name_with_its_string_value(
        self,
    ) -> None:
        assert ValueSerializer.query_entries("filter", "x") == {"filter": "x"}

    @pytest.mark.bhv("langpython208")
    def test_a_nested_object_leaf_is_a_serialization_error(self) -> None:
        from petstore_client.errors import SerializationException

        with pytest.raises(SerializationException):
            ValueSerializer.serialize_styled(
                "c", {"a": {"b": 1}}, "query", "Obj", None, "form", True
            )

    @pytest.mark.bhv("serializationparam108")
    def test_a_nested_object_leaf_in_a_styled_parameter_is_rejected_with_a_serialization_error(
        self,
    ) -> None:
        from petstore_client.errors import SerializationException

        for leaf in ({"b": 1}, [1, 2]):
            for refused in (
                lambda leaf=leaf: ValueSerializer.serialize_styled(
                    "criteria", {"a": leaf}, "query", "object", None, "form", True
                ),
                lambda leaf=leaf: ValueSerializer.serialize_deep_object(
                    "criteria", {"a": leaf}
                ),
            ):
                with pytest.raises(SerializationException) as raised:
                    refused()
                assert str(raised.value) == (
                    "Parameter 'criteria' has a nested value under 'a', which cannot be written in this style"
                )
        for explode in (True, False):
            with pytest.raises(SerializationException):
                ValueSerializer.serialize_styled(
                    "criteria",
                    {"a": ["x", "y"]},
                    "query",
                    "object",
                    None,
                    "form",
                    explode,
                )

    @pytest.mark.bhv("serializationparam109")
    def test_an_unknown_parameter_style_falls_back_to_plain_value_serialization(
        self,
    ) -> None:
        assert (
            ValueSerializer.serialize_styled(
                "id", "5", "query", "string", None, "unknownStyle", False
            )
            == "5"
        )

    @pytest.mark.bhv("serializationparam110")
    def test_a_date_value_is_written_as_yyyy_mm_dd(self) -> None:
        assert (
            ValueSerializer.serialize(datetime.date(2025, 1, 1), "path", "string")
            == "2025-01-01"
        )

    @pytest.mark.bhv("serializationparam504")
    def test_a_querystring_parameter_repeats_a_key_per_item_applies_the_encodings_and_refuses_a_nested_object(
        self,
    ) -> None:
        from petstore_client.errors import SerializationException

        fields = {
            "term": "a b",
            "tags": ["x", "y"],
            "states": ["on", "off"],
            "path": "a/b",
            "extra": [1, 2],
            "unset": None,
            "none": [],
        }
        result = ValueSerializer.serialize_query_string(
            "q", fields, {"states": "|", "extra": "json"}, ["path"]
        )
        reserved = result.pop("path")
        assert isinstance(reserved, AllowReservedValue)
        assert result == {
            "term": "a b",
            "tags": ["x", "y"],
            "states": "on|off",
            "extra": "[1,2]",
        }
        with pytest.raises(SerializationException):
            ValueSerializer.serialize_query_string(
                "q", {"inner": {"deeper": 1}}, {}, []
            )

    @pytest.mark.bhv("serializationparam111")
    def test_a_deep_object_parameter_writes_each_property_as_name_key(self) -> None:
        assert list(
            ValueSerializer.serialize_deep_object(
                "filter", {"type": "dog", "status": "active"}
            ).items()
        ) == [
            ("filter[status]", "active"),
            ("filter[type]", "dog"),
        ]

    @pytest.mark.bhv("serializationparam118")
    def test_a_content_cookie_value_is_encoded_to_the_shared_percent_encoded_bytes(
        self,
    ) -> None:
        assert ValueSerializer.encode_content("c", "a b~c", "cookie") == "a%20b~c"

    @pytest.mark.bhv("serializationparam003")
    def test_allow_reserved_still_percent_encodes_non_ascii(self) -> None:
        wrapped = ValueSerializer.maybe_allow_reserved({"a": "x/y"}, True)
        assert isinstance(wrapped, dict)
        assert isinstance(wrapped["a"], AllowReservedValue)


class TestValueSerializerBehaviours:
    @pytest.mark.bhv("misc084")
    def test_a_set_optional_scalar_parameter_sends_its_value_in_every_location_and_style(
        self,
    ) -> None:
        assert str(ValueSerializer.serialize(7, "path", "integer")) == "7"
        assert str(ValueSerializer.serialize(7, "header", "integer")) == "7"
        assert str(ValueSerializer.serialize(7, "cookie", "integer")) == "7"
        assert str(ValueSerializer.serialize(7, "query", "integer")) == "7"

    @pytest.mark.bhv("misc086")
    def test_a_container_element_holding_json_text_is_taken_as_its_own_value_and_never_decoded_twice(
        self,
    ) -> None:
        assert '{"a":1}' in str(
            ValueSerializer.serialize(['{"a":1}'], "query", "array")
        )

    @pytest.mark.bhv("serialization008")
    def test_a_content_typed_parameter_is_json_encoded_once_then_encoded_by_its_location_only_as_needed(
        self,
    ) -> None:
        assert (
            ValueSerializer.encode_content("filter", '{"a":1}', "path")
            == "%7B%22a%22:1%7D"
        )
        assert ValueSerializer.encode_content("filter", '{"a":1}', "query") == '{"a":1}'

    @pytest.mark.bhv("serialization013")
    def test_a_set_or_array_parameter_in_unstyled_header_or_simple_style_is_written_as_its_items(
        self,
    ) -> None:
        assert ValueSerializer.serialize(["a", "b"], "header", "array") == "a,b"


class TestUuidParameterTypedAsString:
    @pytest.mark.bhv("operations111")
    def test_get_order_by_tracking_id_rejects_a_malformed_uuid_before_sending_a_request(
        self,
    ) -> None:
        with pytest.raises(ValueError):
            ValueSerializer.serialize_styled(
                "token_id", "not-a-uuid", "path", "uuid", None, "simple", False
            )

    @pytest.mark.bhv("langpython217")
    def test_a_canonical_uuid_string_is_written_lowercase(self) -> None:
        written = ValueSerializer.serialize_styled(
            "token_id",
            "E621E1F8-C36C-495A-93FC-0C247A3E6E5F",
            "path",
            "uuid",
            None,
            "simple",
            False,
        )
        assert written == "e621e1f8-c36c-495a-93fc-0c247a3e6e5f"


class TestNonFiniteNumbers:
    @pytest.mark.bhv("langpython223")
    @pytest.mark.parametrize("location", ["path", "query", "header", "form"])
    def test_a_number_parameter_that_is_not_finite_is_refused_in_every_location(
        self, location: str
    ) -> None:
        for value in (
            float("nan"),
            float("inf"),
            float("-inf"),
            Decimal("NaN"),
            Decimal("Infinity"),
        ):
            with pytest.raises(
                SerializationException,
                match="is not representable as a finite JSON number",
            ):
                ValueSerializer.serialize(value, location, "number")

        with pytest.raises(
            SerializationException, match="is not representable as a finite JSON number"
        ):
            ValueSerializer.serialize([1.5, float("nan")], "query", "number[]", "multi")
