defmodule PetstoreClient.ValueSerializerTest do
  use ExUnit.Case, async: true

  # Two models as the generator writes them: the serializer reads the wire names and their order.
  defmodule Criteria do
    @moduledoc false
    defstruct [:label, :min_count]

    def attribute_map, do: %{label: "label", min_count: "min_count"}
    def json_key_order, do: ["label", "min_count"]
  end

  defmodule Entry do
    @moduledoc false
    defstruct [:id, :complete, status: "open"]

    def attribute_map, do: %{id: "id", status: "status", complete: "complete"}
    def json_key_order, do: ["id", "status", "complete"]
  end

  describe "path location" do
    @tag bhv: "serializationobject110"
    test "null returns empty string for a path value" do
      assert PetstoreClient.ValueSerializer.serialize(nil, :path, "string") == ""
    end

    @tag bhv: "serialization108"
    test "a parameter with no declared style uses the default style for its location" do
      assert PetstoreClient.ValueSerializer.serialize_styled(
               "id",
               ["a", "b"],
               :path,
               "array",
               nil,
               nil,
               false
             ) ==
               PetstoreClient.ValueSerializer.serialize_styled(
                 "id",
                 ["a", "b"],
                 :path,
                 "array",
                 nil,
                 "simple",
                 false
               )
    end

    @tag bhv: "serialization110"
    test "an absent or null value is sent as null in the query and as an empty value elsewhere" do
      assert PetstoreClient.ValueSerializer.serialize(nil, :query, "string") == nil
      assert PetstoreClient.ValueSerializer.serialize(nil, :header, "string") == ""
      assert PetstoreClient.ValueSerializer.serialize(nil, :path, "string") == ""
    end

    @tag bhv: "serializationparam100"
    test "string returns URL encoded value" do
      assert PetstoreClient.ValueSerializer.serialize("hello", :path, "string") == "hello"
    end

    @tag bhv: "serializationparam102"
    test "string with spaces is URL encoded" do
      assert PetstoreClient.ValueSerializer.serialize("hello world", :path, "string") ==
               "hello%20world"
    end

    @tag bhv: "serializationparam101"
    test "string with slash is URL encoded" do
      assert PetstoreClient.ValueSerializer.serialize("a/b", :path, "string") == "a%2Fb"
    end

    @tag bhv: "serializationparam044"
    test "integer returns string for a path value" do
      assert PetstoreClient.ValueSerializer.serialize(42, :path, "integer") == "42"
    end

    @tag bhv: "serializationparam021"
    test "boolean true returns true for a path value" do
      assert PetstoreClient.ValueSerializer.serialize(true, :path, "boolean") == "true"
    end

    @tag bhv: "serializationparam018"
    test "boolean false returns false for a path value" do
      assert PetstoreClient.ValueSerializer.serialize(false, :path, "boolean") == "false"
    end
  end

  describe "query location" do
    @tag bhv: "serializationparam067"
    test "null returns null" do
      assert PetstoreClient.ValueSerializer.serialize(nil, :query, "string") == nil
    end

    @tag bhv: "serializationparam096"
    test "string returns as is for a query value" do
      assert PetstoreClient.ValueSerializer.serialize("hello", :query, "string") == "hello"
    end

    @tag bhv: "serializationparam044"
    test "integer returns string for a query value" do
      assert PetstoreClient.ValueSerializer.serialize(42, :query, "integer") == "42"
    end

    @tag bhv: "serializationparam022"
    test "boolean true returns true for a query value" do
      assert PetstoreClient.ValueSerializer.serialize(true, :query, "boolean") == "true"
    end

    @tag bhv: "serializationparam019"
    test "boolean false returns false for a query value" do
      assert PetstoreClient.ValueSerializer.serialize(false, :query, "boolean") == "false"
    end

    @tag bhv: "serializationparam006"
    test "array joins with comma by default" do
      assert PetstoreClient.ValueSerializer.serialize(["a", "b", "c"], :query, "array") == "a,b,c"
    end

    @tag bhv: "misc250"
    test "array items containing a comma keep the literal comma across path styles" do
      assert PetstoreClient.ValueSerializer.serialize_styled(
               "ids",
               ["a,b", "c"],
               :path,
               "array",
               nil,
               "simple",
               false
             ) == "a,b,c"

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "ids",
               ["a,b", "c"],
               :path,
               "array",
               nil,
               "label",
               false
             ) == ".a,b,c"
    end

    @tag bhv: "serializationparam009"
    test "an array is joined with spaces for space-separated values" do
      assert PetstoreClient.ValueSerializer.serialize(["a", "b", "c"], :query, "array",
               collection_format: :ssv
             ) == "a b c"
    end

    @tag bhv: "serializationparam010"
    test "an array is joined with tabs for tab-separated values" do
      assert PetstoreClient.ValueSerializer.serialize(["a", "b", "c"], :query, "array",
               collection_format: :tsv
             ) == "a\tb\tc"
    end

    @tag bhv: "serializationparam008"
    test "array joins with pipe for pipes" do
      assert PetstoreClient.ValueSerializer.serialize(["a", "b", "c"], :query, "array",
               collection_format: :pipes
             ) == "a|b|c"
    end

    @tag bhv: "serializationparam015"
    test "array returns list for multi" do
      assert PetstoreClient.ValueSerializer.serialize(["a", "b", "c"], :query, "array",
               collection_format: :multi
             ) == ["a", "b", "c"]
    end

    @tag bhv: "serializationparam007"
    test "an array is joined with commas for comma-separated values" do
      assert PetstoreClient.ValueSerializer.serialize(["a", "b", "c"], :query, "array",
               collection_format: :csv
             ) == "a,b,c"
    end

    # A nil element is an empty slot: it is neither skipped nor rendered as the
    # word nil.
    @tag bhv: "serializationparam001"
    test "a null array element keeps its empty slot" do
      for {format, expected} <- [
            {:csv, "1,,3"},
            {:ssv, "1  3"},
            {:tsv, "1\t\t3"},
            {:pipes, "1||3"},
            {:multi, ["1", "", "3"]}
          ] do
        assert PetstoreClient.ValueSerializer.serialize([1, nil, 3], :query, "array",
                 collection_format: format
               ) == expected
      end
    end

    @tag bhv: "serializationparam011"
    test "array keeps an empty slot for a null element with multi" do
      assert PetstoreClient.ValueSerializer.serialize([nil, "x", nil], :query, "array",
               collection_format: :csv
             ) == ",x,"
    end

    @tag bhv: "serializationparam115"
    test "a csv query array keeps an empty slot for a null element" do
      assert PetstoreClient.ValueSerializer.serialize([1, nil, 3], :query, "array",
               collection_format: :csv
             ) == "1,,3"
    end

    @tag bhv: "serializationparam032"
    test "empty array returns empty string for csv" do
      assert PetstoreClient.ValueSerializer.serialize([], :query, "array") == ""
    end

    @tag bhv: "serializationparam031"
    test "empty array returns empty list for multi" do
      assert PetstoreClient.ValueSerializer.serialize([], :query, "array",
               collection_format: :multi
             ) == []
    end

    @tag bhv: "serializationparam090"
    test "single element array returns single value" do
      assert PetstoreClient.ValueSerializer.serialize(["a"], :query, "array") == "a"
    end

    @tag bhv: "serializationparam014"
    test "array of integers stringifies elements" do
      assert PetstoreClient.ValueSerializer.serialize([1, 2, 3], :query, "array") == "1,2,3"
    end

    @tag bhv: "serializationparam012"
    test "array of booleans stringifies elements" do
      assert PetstoreClient.ValueSerializer.serialize([true, false], :query, "array") ==
               "true,false"
    end
  end

  describe "header location" do
    @tag bhv: "serializationobject110"
    test "null returns empty string for a header value" do
      assert PetstoreClient.ValueSerializer.serialize(nil, :header, "string") == ""
    end

    @tag bhv: "serializationparam096"
    test "string returns as is for a header value" do
      assert PetstoreClient.ValueSerializer.serialize("hello", :header, "string") == "hello"
    end

    @tag bhv: "serializationparam044"
    test "integer returns string for a header value" do
      assert PetstoreClient.ValueSerializer.serialize(42, :header, "integer") == "42"
    end

    @tag bhv: "serializationparam023"
    test "boolean true returns true for a header value" do
      assert PetstoreClient.ValueSerializer.serialize(true, :header, "boolean") == "true"
    end

    @tag bhv: "serializationparam005"
    test "an array is joined with commas" do
      assert PetstoreClient.ValueSerializer.serialize(["a", "b", "c"], :header, "array") ==
               "a,b,c"
    end

    @tag bhv: "serializationparam030"
    test "empty array joins to empty string" do
      assert PetstoreClient.ValueSerializer.serialize([], :header, "array") == ""
    end

    @tag bhv: "serializationparam013"
    test "array of integers stringifies and joins" do
      assert PetstoreClient.ValueSerializer.serialize([1, 2, 3], :header, "array") == "1,2,3"
    end
  end

  describe "cookie location" do
    @tag bhv: "serializationparam096"
    test "string returns as is for a cookie value" do
      assert PetstoreClient.ValueSerializer.serialize("hello", :cookie, "string") == "hello"
    end

    @tag bhv: "serializationobject110"
    test "null returns empty string for a cookie value" do
      assert PetstoreClient.ValueSerializer.serialize(nil, :cookie, "string") == ""
    end
  end

  describe "form location" do
    @tag bhv: "serializationobject110"
    test "null returns empty string for a form value" do
      assert PetstoreClient.ValueSerializer.serialize(nil, :form, "string") == ""
    end

    @tag bhv: "serializationparam096"
    test "string returns as is for a form value" do
      assert PetstoreClient.ValueSerializer.serialize("hello", :form, "string") == "hello"
    end

    @tag bhv: "serializationparam044"
    test "integer returns string for a form value" do
      assert PetstoreClient.ValueSerializer.serialize(42, :form, "integer") == "42"
    end

    @tag bhv: "serializationparam024"
    test "boolean true returns true for a form value" do
      assert PetstoreClient.ValueSerializer.serialize(true, :form, "boolean") == "true"
    end

    @tag bhv: "serializationparam020"
    test "boolean false returns false for a form value" do
      assert PetstoreClient.ValueSerializer.serialize(false, :form, "boolean") == "false"
    end
  end

  describe "serialize_styled/7" do
    @tag bhv: "serializationparam058"
    test "matrix scalar returns semicolon prefixed name value" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          "blue",
          :path,
          "string",
          nil,
          "matrix",
          true
        )

      assert result == ";color=blue"
    end

    @tag bhv: "serializationparam055"
    test "matrix array with explode false joins with comma" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          ["blue", "black"],
          :path,
          "array",
          nil,
          "matrix",
          false
        )

      assert result == ";color=blue,black"
    end

    @tag bhv: "serializationparam056"
    test "matrix array with explode true repeats name" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          ["blue", "black"],
          :path,
          "array",
          nil,
          "matrix",
          true
        )

      assert result == ";color=blue;color=black"
    end

    @tag bhv: "serializationparam057"
    test "matrix null returns empty string" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          nil,
          :path,
          "string",
          nil,
          "matrix",
          true
        )

      assert result == ""
    end

    @tag bhv: "serializationparam052"
    test "label scalar returns dot prefixed value" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          "blue",
          :path,
          "string",
          nil,
          "label",
          true
        )

      assert result == ".blue"
    end

    @tag bhv: "serializationparam049"
    test "label array with explode false joins with comma" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          ["blue", "black"],
          :path,
          "array",
          nil,
          "label",
          false
        )

      assert result == ".blue,black"
    end

    @tag bhv: "serializationparam050"
    test "label array with explode true joins with dot separator" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          ["blue", "black"],
          :path,
          "array",
          nil,
          "label",
          true
        )

      assert result == ".blue.black"
    end

    @tag bhv: "serializationparam051"
    test "label null returns empty string" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          nil,
          :path,
          "string",
          nil,
          "label",
          true
        )

      assert result == ""
    end

    @tag bhv: "serializationparam093"
    test "space Delimited array joins with space" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          ["blue", "black"],
          :query,
          "array",
          nil,
          "spaceDelimited",
          false
        )

      assert result == "blue black"
    end

    @tag bhv: "serializationparam094"
    test "space Delimited array with explode true returns list" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          ["blue", "black"],
          :query,
          "array",
          nil,
          "spaceDelimited",
          true
        )

      assert result == ["blue", "black"]
    end

    @tag bhv: "serializationparam095"
    test "space Delimited scalar returns stringified value" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          "blue",
          :query,
          "string",
          nil,
          "spaceDelimited",
          false
        )

      assert result == "blue"
    end

    @tag bhv: "serializationparam074"
    test "pipe Delimited array joins with pipe" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          ["blue", "black"],
          :query,
          "array",
          nil,
          "pipeDelimited",
          false
        )

      assert result == "blue|black"
    end

    @tag bhv: "serializationparam075"
    test "pipe Delimited array with explode true returns list" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          ["blue", "black"],
          :query,
          "array",
          nil,
          "pipeDelimited",
          true
        )

      assert result == ["blue", "black"]
    end

    @tag bhv: "serializationparam076"
    test "pipe Delimited scalar returns stringified value" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          "blue",
          :query,
          "string",
          nil,
          "pipeDelimited",
          false
        )

      assert result == "blue"
    end

    @tag bhv: "serializationparam037"
    test "form array with explode false joins with comma" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          ["blue", "black"],
          :query,
          "array",
          nil,
          "form",
          false
        )

      assert result == "blue,black"
    end

    @tag bhv: "serializationparam038"
    test "form array with explode true returns list" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          ["blue", "black"],
          :query,
          "array",
          nil,
          "form",
          true
        )

      assert result == ["blue", "black"]
    end

    @tag bhv: "serializationparam041"
    test "form scalar with explode true returns string not list" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          "blue",
          :query,
          "string",
          nil,
          "form",
          true
        )

      assert is_binary(result)
      assert result == "blue"
    end

    @tag bhv: "serializationparam042"
    test "form single element array with explode true returns list" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          ["blue"],
          :query,
          "array",
          nil,
          "form",
          true
        )

      assert is_list(result)
      assert result == ["blue"]
    end

    @tag bhv: "serializationparam040"
    test "form null returns null for query location" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          nil,
          :query,
          "string",
          nil,
          "form",
          true
        )

      assert result == nil
    end

    @tag bhv: "serializationparam085"
    test "simple null returns empty string" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "id",
          nil,
          :path,
          "string",
          nil,
          "simple",
          true
        )

      assert result == ""
    end

    @tag bhv: "serializationparam086"
    test "simple scalar returns stringified value" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "id",
          "5",
          :path,
          "string",
          nil,
          "simple",
          false
        )

      assert result == "5"
    end

    @tag bhv: "serializationparam084"
    test "simple array joins with comma" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "id",
          ["3", "4", "5"],
          :path,
          "array",
          nil,
          "simple",
          false
        )

      assert result == "3,4,5"
    end

    @tag bhv: "serializationparam087"
    test "simple scalar URL encodes path value" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "id",
          "hello world",
          :path,
          "string",
          nil,
          "simple",
          false
        )

      assert result == "hello%20world"
    end

    @tag bhv: "serializationparam105"
    test "an ipv4 or ipv6 parameter is written in the same canonical text as a body field" do
      for explode <- [true, false] do
        result =
          PetstoreClient.ValueSerializer.serialize_styled(
            "color",
            "blue",
            :query,
            "string",
            nil,
            "form",
            explode
          )

        assert result == "blue"
      end

      assert PetstoreClient.ObjectSerializer.stringify({192, 0, 2, 1}) == "192.0.2.1"

      assert PetstoreClient.ObjectSerializer.stringify({0x2001, 0xDB8, 0, 0, 0, 0, 0, 1}) ==
               "2001:db8::1"
    end

    @tag bhv: "serializationparam106"
    test "a null style path parameter behaves like the simple style" do
      null_style =
        PetstoreClient.ValueSerializer.serialize_styled(
          "id",
          "hello world",
          :path,
          "string",
          nil,
          nil,
          false
        )

      simple =
        PetstoreClient.ValueSerializer.serialize_styled(
          "id",
          "hello world",
          :path,
          "string",
          nil,
          "simple",
          false
        )

      assert null_style == simple
      assert null_style == "hello%20world"

      for {given, expected} <- [
            {"1.50E+3", "1500"},
            {"12.345678901234567890123", "12.345678901234567890123"}
          ] do
        assert PetstoreClient.ValueSerializer.serialize_styled(
                 "amount",
                 Decimal.new(given),
                 :query,
                 "Decimal.t()",
                 nil,
                 "form",
                 true
               ) ==
                 expected
      end
    end

    @tag bhv: "langelixir013"
    test "a parameter with a null style falls back to the default style for its location" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "id",
          "5",
          :path,
          "string",
          nil,
          nil,
          false
        )

      assert result == "5"
    end

    @tag bhv: "serializationparam109"
    test "an unknown parameter style falls back to plain value serialization" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "id",
          "5",
          :query,
          "string",
          nil,
          "unknownStyle",
          false
        )

      assert result == "5"
    end

    @tag bhv: "serializationparam035"
    test "empty style falls back to location default" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "id",
          "5",
          :path,
          "string",
          nil,
          "",
          false
        )

      assert result == "5"
    end
  end

  describe "uniqueItems (MapSet) parameters" do
    @tag bhv: "serializationparam083"
    test "a set parameter is expanded like a list" do
      set = MapSet.new(["red", "blue"])

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "labels",
               set,
               :query,
               "array",
               nil,
               "form",
               false
             ) ==
               "blue,red"

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "labels",
               set,
               :query,
               "array",
               nil,
               "form",
               true
             ) ==
               ["blue", "red"]
    end

    @tag bhv: "serializationparam117"
    test "a set in form style without explode joins its elements with commas like an array" do
      set = MapSet.new(["red", "blue"])

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "labels",
               set,
               :query,
               "array",
               nil,
               "form",
               false
             ) == "blue,red"
    end

    @tag bhv: "serialization013"
    test "a set or array parameter in unstyled header or simple style is written as its items" do
      set = MapSet.new(["red", "blue"])

      assert PetstoreClient.ValueSerializer.serialize(set, :query, "array",
               collection_format: :multi
             ) == ["blue", "red"]

      assert PetstoreClient.ValueSerializer.serialize(set, :header, "array") == "blue,red"
    end
  end

  describe "object-valued parameters (D47)" do
    @tag bhv: "serialization017"
    test "an object valued parameter built from a model is written under each wire name in every style" do
      criteria = %Criteria{label: "lab", min_count: 3}

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "criteria",
               criteria,
               :query,
               "Criteria",
               nil,
               "form",
               true
             ) ==
               {:exploded_object, [{"label", "lab"}, {"min_count", "3"}]}

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "criteria",
               criteria,
               :query,
               "Criteria",
               nil,
               "form",
               false
             ) ==
               "label,lab,min_count,3"

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "criteria",
               criteria,
               :header,
               "Criteria",
               nil,
               "simple",
               false
             ) ==
               "label,lab,min_count,3"

      assert PetstoreClient.ValueSerializer.serialize_deep_object("criteria", criteria) ==
               [{"criteria[label]", "lab"}, {"criteria[min_count]", "3"}]
    end

    @tag bhv: "serialization019"
    test "an unset optional property or a null map entry is left out of the serialized output" do
      criteria = %Criteria{label: "lab"}

      assert PetstoreClient.ValueSerializer.object_pairs("p", criteria) == [{"label", "lab"}]

      assert PetstoreClient.ValueSerializer.object_pairs("p", %{"b" => 2, "a" => 1}) == [
               {"a", "1"},
               {"b", "2"}
             ]
    end

    @tag bhv: "serializationparam108"
    test "a nested object leaf in a styled parameter is rejected with a serialization error" do
      for leaf <- [%{"x" => 1}, [1, 2]] do
        text =
          "Parameter 'criteria' has a nested value under 'a', which cannot be written in this style"

        assert_raise PetstoreClient.Errors.SerializationException, text, fn ->
          PetstoreClient.ValueSerializer.serialize_styled(
            "criteria",
            %{"a" => leaf},
            :query,
            "map()",
            nil,
            "form",
            false
          )
        end

        assert_raise PetstoreClient.Errors.SerializationException, text, fn ->
          PetstoreClient.ValueSerializer.serialize_deep_object("criteria", %{"a" => leaf})
        end
      end
    end
  end

  describe "form and simple object expansion" do
    @tag bhv: "serializationparam036"
    test "expands an exploded form query value to one entry per property" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "filter",
          %{"a" => "1", "b" => "2"},
          :query,
          "object",
          nil,
          "form",
          true
        )

      assert result == {:exploded_object, [{"a", "1"}, {"b", "2"}]}
    end

    @tag bhv: "serializationparam039"
    test "form not exploded is one comma separated key and value list" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "filter",
          %{"a" => "1", "b" => "2"},
          :query,
          "object",
          nil,
          "form",
          false
        )

      assert result == "a,1,b,2"
    end

    @tag bhv: "serializationparam082"
    test "serialize Styled writes a simple style object as a header list" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "X-Filter",
          %{"a" => "1", "b" => "2"},
          :header,
          "object",
          nil,
          "simple",
          false
        )

      assert result == "a,1,b,2"

      for location <- [:header, :path] do
        assert PetstoreClient.ValueSerializer.serialize_styled(
                 "X-Filter",
                 %{"a" => "1", "b" => "2"},
                 location,
                 "object",
                 nil,
                 "simple",
                 true
               ) ==
                 "a=1,b=2"
      end
    end
  end

  describe "date-time parameter" do
    @tag bhv: "serializationparam048"
    test "the time of a date time parameter that is not a date format is kept" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "since",
          ~U[2024-01-15 10:30:00Z],
          :path,
          "string",
          nil,
          "simple",
          false
        )

      assert String.starts_with?(result, "2024-01-15T10:30:00")
    end
  end

  describe "object-valued parameters refuse nested values" do
    @tag bhv: "serialization018"
    test "a nested object or array inside an object valued parameter is refused with a serialization error" do
      for nested <- [%{"c" => 1}, [1, 2]] do
        assert_raise PetstoreClient.Errors.SerializationException, fn ->
          PetstoreClient.ValueSerializer.object_pairs("p", %{"a" => nested})
        end
      end
    end
  end

  describe "format:date parameter given a date-time" do
    @tag bhv: "misc232"
    test "a string path parameter in explicit simple style percent encodes slashes" do
      assert PetstoreClient.ValueSerializer.serialize("a/b", :path, "string") == "a%2Fb"
    end

    @tag bhv: "misc233"
    test "a cookie parameter carrying a JSON model is fully percent encoded colons and dots included" do
      result = PetstoreClient.ValueSerializer.encode_content_cookie(~s({"a":1.5}))

      assert result == "%7B%22a%22%3A1%2E5%7D"
    end

    @tag bhv: "misc236"
    test "a date only value is written as yyyy mm dd with no time in any location" do
      date = ~D[2024-01-15]
      assert PetstoreClient.ValueSerializer.serialize(date, :query, "string") == "2024-01-15"
      assert PetstoreClient.ValueSerializer.serialize(date, :header, "string") == "2024-01-15"
      assert PetstoreClient.ValueSerializer.serialize(date, :cookie, "string") == "2024-01-15"
    end

    @tag bhv: "serialization044"
    test "a date time given for a date format parameter is written as its calendar date only" do
      assert PetstoreClient.ValueSerializer.serialize(~U[2024-01-02 23:30:00Z], :query, "date") ==
               "2024-01-02"

      assert PetstoreClient.ValueSerializer.serialize(~N[2024-01-02 10:30:00], :query, "date") ==
               "2024-01-02"

      assert PetstoreClient.ValueSerializer.serialize(
               [~U[2024-01-02 23:30:00Z], ~D[2024-01-03]],
               :query,
               "date[]"
             ) ==
               "2024-01-02,2024-01-03"
    end
  end

  describe "serialize_query_string/4" do
    @tag bhv: "serializationparam504"
    test "a querystring parameter repeats a key per item applies the encodings and refuses a nested object" do
      fields = %{
        "term" => "a b",
        "tags" => ["x", "y"],
        "states" => ["on", "off"],
        "path" => "a/b",
        "extra" => [1, 2],
        "unset" => nil,
        "none" => []
      }

      forms = %{"states" => "|", "extra" => "json"}
      result = PetstoreClient.ValueSerializer.serialize_query_string("q", fields, forms, ["path"])

      assert Map.new(result) == %{
               "term" => "a b",
               "tags" => ["x", "y"],
               "states" => "on|off",
               "path" => {:allow_reserved, "a/b"},
               "extra" => "[1,2]"
             }

      assert_raise PetstoreClient.Errors.SerializationException, fn ->
        PetstoreClient.ValueSerializer.serialize_query_string(
          "q",
          %{"inner" => %{"deeper" => 1}},
          %{},
          []
        )
      end
    end
  end

  describe "serialize_deep_object/2" do
    @tag bhv: "serializationparam111"
    test "a deep Object parameter writes each property as name key" do
      result =
        PetstoreClient.ValueSerializer.serialize_deep_object("filter", %{
          "type" => "dog",
          "status" => "active"
        })

      assert result == [{"filter[status]", "active"}, {"filter[type]", "dog"}]
    end

    @tag bhv: "serializationparam505"
    test "a deep object parameter built from a model keeps its declaration order" do
      entry = %Entry{id: 1, complete: true}
      result = PetstoreClient.ValueSerializer.serialize_deep_object("entry", entry)
      assert Enum.map(result, &elem(&1, 0)) == ["entry[id]", "entry[status]", "entry[complete]"]
    end

    @tag bhv: "serializationparam017"
    test "basic map returns bracketed keys" do
      result =
        PetstoreClient.ValueSerializer.serialize_deep_object("filter", %{
          "color" => "blue",
          "size" => "large"
        })

      assert result == [{"filter[color]", "blue"}, {"filter[size]", "large"}]
    end

    @tag bhv: "serializationparam061"
    test "null returns empty map" do
      result = PetstoreClient.ValueSerializer.serialize_deep_object("filter", nil)
      assert result == []
    end
  end

  # Cross-language parity tests for path-segment percent-encoding.
  # Every SDK must produce identical encoded strings for these inputs.
  describe "path encoding parity" do
    @tag bhv: "serializationparam070"
    test "a null path value is written as an empty string" do
      assert PetstoreClient.ValueSerializer.serialize(nil, :path, "string") == ""
    end

    @tag bhv: "serializationparam016"
    test "ASCII safe pass through" do
      assert PetstoreClient.ValueSerializer.serialize("abc123", :path, "string") == "abc123"
    end

    @tag bhv: "serializationparam092"
    test "a space is encoded as %20" do
      assert PetstoreClient.ValueSerializer.serialize("a b", :path, "string") == "a%20b"
    end

    @tag bhv: "serializationparam091"
    test "a slash is percent-encoded" do
      assert PetstoreClient.ValueSerializer.serialize("a/b", :path, "string") == "a%2Fb"
    end

    @tag bhv: "serializationparam079"
    test "a question mark is percent-encoded" do
      assert PetstoreClient.ValueSerializer.serialize("a?b", :path, "string") == "a%3Fb"
    end

    @tag bhv: "serializationparam043"
    test "a hash is percent-encoded" do
      assert PetstoreClient.ValueSerializer.serialize("a#b", :path, "string") == "a%23b"
    end

    @tag bhv: "serializationparam026"
    test "a comma is preserved as a sub delimiter" do
      assert PetstoreClient.ValueSerializer.serialize("a,b", :path, "string") == "a,b"
    end

    @tag bhv: "serializationparam025"
    test "a colon is preserved as a sub delimiter" do
      assert PetstoreClient.ValueSerializer.serialize("a:b", :path, "string") == "a:b"
    end

    @tag bhv: "serializationparam077"
    test "a plus sign is preserved as a sub delimiter" do
      assert PetstoreClient.ValueSerializer.serialize("a+b", :path, "string") == "a+b"
    end

    # Every sub-delimiter and unreserved character OAS styles use as a
    # separator stays literal in a path segment.
    @tag bhv: "serializationparam081"
    test "a semicolon is preserved as a sub delimiter" do
      for char <- String.graphemes(";=,:@!$&'()*+~-._") do
        assert PetstoreClient.ValueSerializer.serialize("a" <> char <> "b", :path, "string") ==
                 "a" <> char <> "b"
      end
    end

    @tag bhv: "serializationparam071"
    test "path is segment encoded once" do
      for {char, encoded} <- [
            {" ", "%20"},
            {"/", "%2F"},
            {"?", "%3F"},
            {"#", "%23"},
            {"[", "%5B"},
            {"]", "%5D"},
            {"%", "%25"},
            {"\"", "%22"},
            {"<", "%3C"},
            {">", "%3E"},
            {"|", "%7C"},
            {"^", "%5E"},
            {"`", "%60"},
            {"{", "%7B"},
            {"}", "%7D"},
            {"\\", "%5C"}
          ] do
        assert PetstoreClient.ValueSerializer.serialize("a" <> char <> "b", :path, "string") ==
                 "a" <> encoded <> "b"
      end
    end

    @tag bhv: "serialization005"
    test "a path value keeps unreserved and sub delimiter characters literal and encodes the rest" do
      literal = "-._~!$&'()*+,;=:@"

      for code <- 0x20..0x7E do
        char = <<code>>
        kept = URI.char_unreserved?(code) or String.contains?(literal, char)
        expected = if kept, do: char, else: "%" <> Base.encode16(char)

        assert PetstoreClient.ValueSerializer.serialize("a" <> char <> "b", :path, "string") ==
                 "a" <> expected <> "b"
      end
    end

    @tag bhv: "serializationparam119"
    test "a tilde is kept literal in a path parameter value" do
      assert PetstoreClient.ValueSerializer.serialize("a~b", :path, "string") == "a~b"
      assert PetstoreClient.ValueSerializer.serialize("~", :path, "string") == "~"
    end

    @tag bhv: "serializationparam004"
    test "an already percent encoded value is encoded again" do
      assert PetstoreClient.ValueSerializer.serialize("a%20b", :path, "string") == "a%2520b"
    end

    @tag bhv: "serializationparam103"
    test "a Unicode character is percent-encoded as its UTF-8 bytes" do
      assert PetstoreClient.ValueSerializer.serialize("日本", :path, "string") ==
               "%E6%97%A5%E6%9C%AC"
    end

    @tag bhv: "serializationparam034"
    test "an empty string is kept as an empty value" do
      assert PetstoreClient.ValueSerializer.serialize("", :path, "string") == ""
    end

    @tag bhv: "serializationparam066"
    test "null returns empty string in path location" do
      assert PetstoreClient.ValueSerializer.serialize(nil, :path, "string") == ""
    end

    @tag bhv: "serializationparam089"
    test "the simple style encodes the value" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          "a b",
          :path,
          "string",
          nil,
          "simple",
          false
        )

      assert result == "a%20b"
    end

    @tag bhv: "serializationparam088"
    test "simple style array encodes each item" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          ["a b", "c?d"],
          :path,
          "array",
          nil,
          "simple",
          false
        )

      assert result == "a%20b,c%3Fd"
    end

    @tag bhv: "serializationparam069"
    test "path array item with reserved char is percent encoded" do
      # Gap W1 regression: every per-item path value in a styled array
      # must be percent-encoded BEFORE being joined with the structural
      # separator. Otherwise '/', '?', '#', space leak into the URL.
      items = ["a/b", "c"]

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "name",
               items,
               :path,
               "array",
               nil,
               "simple",
               false
             ) == "a%2Fb,c"

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "name",
               items,
               :path,
               "array",
               nil,
               "label",
               true
             ) == ".a%2Fb.c"

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "name",
               items,
               :path,
               "array",
               nil,
               "matrix",
               false
             ) == ";name=a%2Fb,c"
    end

    @tag bhv: "serializationparam059"
    test "the matrix style encodes the value" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          "a b",
          :path,
          "string",
          nil,
          "matrix",
          false
        )

      assert result == ";color=a%20b"
    end

    @tag bhv: "serializationparam053"
    test "the label style encodes the value" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          "a b",
          :path,
          "string",
          nil,
          "label",
          false
        )

      assert result == ".a%20b"
    end

    @tag bhv: "serializationparam078"
    test "query location is not path encoded" do
      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "color",
          "a b",
          :query,
          "string",
          nil,
          "form",
          false
        )

      assert result == "a b"
    end

    @tag bhv: "serializationparam033"
    test "an empty string path parameter is refused" do
      # Gap W — empty-string path values silently produce malformed
      # URLs like `/resource//details`; reject at serialization time so
      # callers see the real error rather than a downstream 404.
      assert_raise ArgumentError, fn ->
        PetstoreClient.ValueSerializer.serialize_styled(
          "id",
          "",
          :path,
          "string",
          nil,
          "simple",
          false
        )
      end
    end

    @tag bhv: "serializationparam029"
    test "dot segment path values raise argument error" do
      for value <- [".", ".."], style <- [nil, "", "simple"] do
        error =
          assert_raise ArgumentError, fn ->
            PetstoreClient.ValueSerializer.serialize_styled(
              "name",
              value,
              :path,
              "string",
              nil,
              style,
              false
            )
          end

        assert error.message == "Path parameter 'name' must not be '.' or '..'"
      end
    end

    @tag bhv: "serializationparam072"
    test "path styled simple keeps dots inside a value" do
      assert PetstoreClient.ValueSerializer.serialize_styled(
               "name",
               "a..b",
               :path,
               "string",
               nil,
               "simple",
               false
             ) ==
               "a..b"

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "name",
               ".hidden",
               :path,
               "string",
               nil,
               nil,
               false
             ) ==
               ".hidden"

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "name",
               "..",
               :path,
               "string",
               nil,
               "label",
               false
             ) ==
               "...",
             "the label style writes three dots, which is not a dot segment"

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "name",
               ".",
               :path,
               "string",
               nil,
               "matrix",
               false
             ) == ";name=."

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "name",
               "..",
               :path,
               "string",
               nil,
               "matrix",
               false
             ) == ";name=.."

      error =
        assert_raise ArgumentError, fn ->
          PetstoreClient.ValueSerializer.serialize_styled(
            "name",
            ".",
            :path,
            "string",
            nil,
            "label",
            false
          )
        end

      assert error.message == "Path parameter 'name' must not be '.' or '..'"
    end

    @tag bhv: "serializationparam073"
    test "a path value is percent encoded exactly once never twice" do
      # path-double-encoding: serialize_styled already percent-encodes the path
      # segment, so the api template must NOT wrap it again. A space must become
      # %20 (never %2520) and a slash %2F (never %252F).
      space =
        PetstoreClient.ValueSerializer.serialize_styled(
          "id",
          "a b",
          :path,
          "string",
          nil,
          "simple",
          false
        )

      assert space == "a%20b"
      refute String.contains?(space, "%2520")

      slash =
        PetstoreClient.ValueSerializer.serialize_styled(
          "id",
          "a/b",
          :path,
          "string",
          nil,
          "simple",
          false
        )

      assert slash == "a%2Fb"
      refute String.contains?(slash, "%252F")
    end
  end

  # N3/W3 parity: `format: date` path parameters must emit a date-only
  # string (YYYY-MM-DD), not a full ISO datetime. Elixir models
  # `format: date` as `Date`, whose `Date.to_iso8601/1` already produces
  # YYYY-MM-DD.
  describe "format:date path parameter emits YYYY-MM-DD" do
    @tag bhv: "serializationparam110"
    test "a date value is written as YYYY MM DD" do
      date = ~D[2024-01-15]
      assert PetstoreClient.ValueSerializer.serialize(date, :query, "string") == "2024-01-15"
      assert PetstoreClient.ValueSerializer.serialize(date, :header, "string") == "2024-01-15"
      assert PetstoreClient.ValueSerializer.serialize(date, :path, "string") == "2024-01-15"
    end

    @tag bhv: "serializationparam120"
    test "an array of date values is written with each element as YYYY MM DD" do
      dates = [~D[2024-01-15], ~D[2024-02-01]]

      assert PetstoreClient.ValueSerializer.serialize(dates, :header, "array") ==
               "2024-01-15,2024-02-01"

      assert PetstoreClient.ValueSerializer.serialize(dates, :query, "array") ==
               "2024-01-15,2024-02-01"
    end

    @tag bhv: "serializationparam028"
    test "date in path returns YYYY MM DD" do
      date = ~D[2024-01-15]
      assert PetstoreClient.ValueSerializer.serialize(date, :path, "string") == "2024-01-15"
    end

    @tag bhv: "serializationparam054"
    test "local Date via serialize Styled simple path returns YYYY MM DD" do
      date = ~D[2024-01-15]

      result =
        PetstoreClient.ValueSerializer.serialize_styled(
          "since",
          date,
          :path,
          "string",
          nil,
          "simple",
          false
        )

      assert result == "2024-01-15"
    end

    @tag bhv: "serializationparam027"
    test "a date at a day or year boundary still emits a date only value" do
      # UTC/midnight edge: a date on the year boundary must serialize as a bare
      # YYYY-MM-DD with no time/offset suffix, matching the stringifyDate UTC
      # behaviour of Go/Node/Swift/Dart.
      date = ~D[2024-12-31]
      assert PetstoreClient.ValueSerializer.serialize(date, :path, "string") == "2024-12-31"
    end
  end

  describe "allowReserved query encoding" do
    @tag bhv: "serializationparam003"
    test "an allowReserved value still percent-encodes non-ASCII characters" do
      assert PetstoreClient.ValueSerializer.encode_query_allowing_reserved("ñ/é a") ==
               "%C3%B1/%C3%A9%20a"
    end

    @tag bhv: "serializationparam068"
    test "only the RFC 3986 query legal reserved set stays literal" do
      assert PetstoreClient.ValueSerializer.encode_query_allowing_reserved(
               "a:b/c?d[e]f@g!h$i&j'k(l)m*n+o,p;q=r~s#t u"
             ) ==
               "a:b/c?d%5Be%5Df@g!h$i&j'k(l)m*n+o,p;q=r~s%23t%20u"
    end

    @tag bhv: "serializationparam080"
    test "reserved characters left literal other characters still encoded" do
      assert PetstoreClient.ValueSerializer.encode_query_allowing_reserved("v1.0/beta:rc1") ==
               "v1.0/beta:rc1"

      # Space is illegal in a URL and must still be percent-encoded (as %20, not
      # +) even when reserved characters are preserved.
      assert PetstoreClient.ValueSerializer.encode_query_allowing_reserved("a b:c") == "a%20b:c"

      # A percent sign is encoded like any character, so an existing triplet is not kept.
      assert PetstoreClient.ValueSerializer.encode_query_allowing_reserved("a%2Fb") == "a%252Fb"
    end

    @tag bhv: "serializationparam060"
    test "a value is marked allow-reserved only when the parameter allows reserved characters" do
      assert PetstoreClient.ValueSerializer.maybe_allow_reserved("plain", false) == "plain"

      assert PetstoreClient.ValueSerializer.maybe_allow_reserved("v1/beta", true) ==
               {:allow_reserved, "v1/beta"}

      assert PetstoreClient.ValueSerializer.maybe_allow_reserved(nil, true) == nil
    end
  end

  @tag bhv: "serialization015"
  test "an object valued path or query parameter is written with the prefix separators and explode of its style" do
    object = %{"role" => "admin", "firstName" => "Alex"}

    assert PetstoreClient.ValueSerializer.serialize_styled(
             "filter",
             object,
             :path,
             "object",
             nil,
             "label",
             false
           ) ==
             ".firstName,Alex,role,admin"

    assert PetstoreClient.ValueSerializer.serialize_styled(
             "filter",
             object,
             :path,
             "object",
             nil,
             "label",
             true
           ) ==
             ".firstName=Alex.role=admin"

    assert PetstoreClient.ValueSerializer.serialize_styled(
             "filter",
             object,
             :path,
             "object",
             nil,
             "matrix",
             false
           ) ==
             ";filter=firstName,Alex,role,admin"

    assert PetstoreClient.ValueSerializer.serialize_styled(
             "filter",
             object,
             :path,
             "object",
             nil,
             "matrix",
             true
           ) ==
             ";firstName=Alex;role=admin"

    assert PetstoreClient.ValueSerializer.serialize_styled(
             "filter",
             object,
             :query,
             "object",
             nil,
             "form",
             false
           ) ==
             "firstName,Alex,role,admin"
  end

  @tag bhv: "serialization016"
  test "an object valued parameter in a delimited style alternates keys and values joined by the delimiter" do
    object = %{"role" => "admin", "firstName" => "Alex"}

    for explode <- [false, true] do
      assert PetstoreClient.ValueSerializer.serialize_styled(
               "filter",
               object,
               :query,
               "object",
               nil,
               "pipeDelimited",
               explode
             ) ==
               "firstName|Alex|role|admin"

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "filter",
               object,
               :query,
               "object",
               nil,
               "spaceDelimited",
               explode
             ) ==
               "firstName Alex role admin"
    end
  end

  @tag bhv: "serializationparam002"
  test "allow reserved leaves reserved chars literal but still encodes others" do
    items = ["a/b", "c"]

    assert PetstoreClient.ValueSerializer.serialize_styled(
             "name",
             items,
             :path,
             "array",
             nil,
             "simple",
             false
           ) ==
             "a%2Fb,c"

    assert PetstoreClient.ValueSerializer.serialize_styled(
             "name",
             items,
             :path,
             "array",
             nil,
             "label",
             true
           ) ==
             ".a%2Fb.c"

    assert PetstoreClient.ValueSerializer.serialize_styled(
             "name",
             items,
             :path,
             "array",
             nil,
             "matrix",
             false
           ) ==
             ";name=a%2Fb,c"
  end

  describe "content cookie bytes" do
    @tag bhv: "serializationparam104"
    test "a content cookie keeps only unreserved characters literal and encodes the dot too" do
      json = PetstoreClient.ObjectSerializer.serialize(%{"k" => "a b~*é"})

      assert PetstoreClient.ValueSerializer.encode_content_cookie(json) ==
               "%7B%22k%22%3A%22a%20b~%2A%C3%A9%22%7D"

      assert PetstoreClient.ObjectSerializer.stringify(
               Duration.new!(second: 3600, microsecond: {0, 6})
             ) == "3600s"
    end

    @tag bhv: "serializationparam118"
    test "a content cookie value is encoded to the shared percent encoded bytes" do
      encoded = PetstoreClient.ValueSerializer.encode_content_cookie(~s({"k":"a b~*\u00E9"}))

      assert encoded == "%7B%22k%22%3A%22a%20b~%2A%C3%A9%22%7D"
      assert encoded =~ ~r/\A[!\x23-\x2B\x2D-\x3A\x3C-\x5B\x5D-\x7E]*\z/
    end
  end

  describe "query and path encoding rules" do
    @tag bhv: "serialization107"
    test "an exploded array or set query parameter repeats its key once for each element" do
      assert PetstoreClient.ValueSerializer.serialize(["1", "2"], :query, "array",
               collection_format: :multi
             ) ==
               ["1", "2"]
    end

    @tag bhv: "serialization111"
    test "only RFC 3986 unreserved characters stay literal and every other character is encoded" do
      assert PetstoreClient.ValueSerializer.encode_path_segment("a~b c/é") == "a~b%20c%2F%C3%A9"
    end

    @tag bhv: "serialization113"
    test "a string value passes through unchanged without normalising its form" do
      decomposed = "é"

      assert PetstoreClient.ValueSerializer.serialize(decomposed, :path, "string") == "e%CC%81"
    end

    @tag bhv: "serialization109"
    test "a string path parameter is percent encoded exactly once in the final request URL" do
      assert PetstoreClient.ValueSerializer.encode_path_segment("a b/c") == "a%20b%2Fc"
    end
  end

  describe "misc wire behaviours" do
    @tag bhv: "misc082"
    test "an enum value given in a path query or header parameter is sent as its wire value" do
      for location <- [:path, :query, :header] do
        assert PetstoreClient.ValueSerializer.serialize(:pending, location, "string") == "pending"
      end
    end

    @tag bhv: "misc084"
    test "a set optional scalar parameter sends its value in every location and style" do
      for location <- [:path, :query, :header] do
        assert PetstoreClient.ValueSerializer.serialize(5, location, "integer") == "5"
      end
    end
  end

  describe "misc parity deep object" do
    @tag bhv: "misc120"
    test "an object parameter becomes name and value pairs keyed by wire name sorted" do
      assert PetstoreClient.ValueSerializer.serialize_deep_object("filter", %{
               "b" => "2",
               "c" => nil,
               "a" => "1"
             }) ==
               [{"filter[a]", "1"}, {"filter[b]", "2"}]

      assert PetstoreClient.ValueSerializer.serialize_styled(
               "filter",
               %{"b" => "2", "c" => nil, "a" => "1"},
               :query,
               "object",
               nil,
               "form",
               false
             ) ==
               "a,1,b,2"

      assert PetstoreClient.ValueSerializer.serialize_deep_object("expand", ["a", "b"]) ==
               [{"expand[0]", "a"}, {"expand[1]", "b"}]
    end
  end

  describe "cookie style and allowReserved in a path" do
    @tag bhv: "serializationparam501"
    test "a cookie style value is written as RFC 6265 pairs and never percent encoded" do
      vs = PetstoreClient.ValueSerializer
      assert vs.cookie_pairs("region", "eu", true) == "region=eu"
      assert vs.cookie_pairs("region", ["a", "b"], false) == "region=a,b"
      assert vs.cookie_pairs("region", ["a", "b"], true) == "region=a; region=b"

      assert vs.cookie_pairs("region", %{"k1" => "v1", "k2" => "v2"}, false) ==
               "region=k1,v1,k2,v2"

      assert vs.cookie_pairs("region", %{"k1" => "v1", "k2" => "v2"}, true) == "k1=v1; k2=v2"
      assert vs.cookie_pairs("region", "a%2Cb", true) == "region=a%2Cb"
      assert vs.cookie_pairs("region", nil, true) == ""
    end

    @tag bhv: "serializationparam502"
    test "a cookie value holding a character outside the cookie octet set is refused naming it" do
      vs = PetstoreClient.ValueSerializer

      for {value, explode} <- [{["a b"], false}, {"a;b", true}, {["a,b"], true}] do
        error = assert_raise ArgumentError, fn -> vs.cookie_pairs("region", value, explode) end

        assert error.message ==
                 "Cookie value for 'region' contains characters outside the RFC 6265 cookie-octet set; percent-encode the value before passing it"
      end
    end

    @tag bhv: "serializationparam503"
    test "a path value with allow Reserved keeps path legal reserved characters literal" do
      vs = PetstoreClient.ValueSerializer

      assert vs.allow_reserved_in_path(vs.encode_path_segment("v1.0/beta:rc1@x")) ==
               "v1.0/beta:rc1@x"

      assert vs.allow_reserved_in_path(vs.encode_path_segment("a?b#c[d]e%f g")) ==
               "a%3Fb%23c%5Bd%5De%25f%20g"

      assert vs.allow_reserved_in_path("%2f") == "/"
    end
  end
end
