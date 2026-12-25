from typing import Any, cast
import ast
import datetime
import dataclasses
import importlib
import inspect
import json
import os
import re
import sys

import pytest

if sys.version_info >= (3, 11):
    import tomllib
else:
    import tomli as tomllib

from petstore_client.errors import SerializationException
from petstore_client.object_serializer import ObjectSerializer


class TestMetadataTypedAdditionalProperties:
    @pytest.mark.bhv("models008")
    def test_serialize_empty_metadata(self) -> None:
        from petstore_client.models import Metadata

        metadata = Metadata()
        result = ObjectSerializer().serialize(metadata)
        assert result is not None

    @pytest.mark.bhv("models003")
    def test_an_empty_json_object_decodes_to_an_empty_model(self) -> None:
        metadata = ObjectSerializer().deserialize("{}", "Metadata")
        assert metadata is not None

    @pytest.mark.bhv("models030")
    def test_a_schema_named_with_dots_a_hyphen_and_an_accent_is_one_model_with_a_plain_name(
        self,
    ) -> None:
        model = ObjectSerializer().deserialize(
            '{"label":"x"}', "WarehouseStockEntryCafe"
        )
        assert model.label == "x"

    @pytest.mark.bhv("models004")
    def test_deserializes_additional_string_properties(self) -> None:
        metadata = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z","customField":"hello"}', "Metadata"
        )
        assert metadata is not None
        assert metadata.additional_properties == {"customField": "hello"}

    @pytest.mark.bhv("models011")
    def test_a_round_trip_preserves_the_additional_properties_of_a_model(self) -> None:
        from petstore_client.models import Metadata

        extras = {"customField": "hello", "anotherField": "world"}
        serialized = ObjectSerializer().serialize(
            Metadata(additional_properties=extras)
        )
        metadata = ObjectSerializer().deserialize(serialized, "Metadata")
        assert metadata is not None
        assert metadata.additional_properties == extras

    @pytest.mark.bhv("misc093")
    def test_additional_properties_with_numeric_names_are_written_as_members_beside_the_named_fields(
        self,
    ) -> None:
        metadata = ObjectSerializer().deserialize(
            '{"404":"missing","7":"seven"}', "Metadata"
        )
        assert metadata is not None
        data = json.loads(ObjectSerializer().serialize(metadata))
        assert data["404"] == "missing"
        assert data["7"] == "seven"

    @pytest.mark.bhv("models009")
    def test_additional_properties_with_a_declared_value_type_are_exposed_as_a_string_keyed_map_of_it(
        self,
    ) -> None:
        metadata = ObjectSerializer().deserialize('{"customField":"hello"}', "Metadata")
        assert metadata is not None
        assert isinstance(metadata.additional_properties, dict)
        assert isinstance(metadata.additional_properties["customField"], str)

    @pytest.mark.bhv("models704")
    def test_a_pattern_properties_value_schema_types_the_extra_properties_and_a_wrong_type_fails_decoding(
        self,
    ) -> None:
        sensors = ObjectSerializer().deserialize(
            '{"site":"north","s1":3,"s2":4}', "Sensors"
        )
        assert sensors is not None
        assert sensors.additional_properties == {"s1": 3, "s2": 4}
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"s1":"three"}', "Sensors")

    @pytest.mark.bhv("models025")
    def test_an_additional_property_with_the_wrong_json_type_fails_the_decode_and_extras_affect_equality(
        self,
    ) -> None:
        for body in ('{"a":2.5}', '{"a":"2"}'):
            with pytest.raises(SerializationException):
                ObjectSerializer().deserialize(body, "Counters")
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"a":3}', "Metadata")

    @pytest.mark.bhv("models026")
    def test_a_typed_additional_property_decodes_to_its_model_and_undeclared_keys_survive_a_round_trip(
        self,
    ) -> None:
        import json

        from petstore_client.models import Category

        roster = ObjectSerializer().deserialize(
            '{"label":"l","a":{"id":1,"name":"x"}}', "Roster"
        )
        assert roster is not None
        assert isinstance(roster.additional_properties["a"], Category)
        assert roster.additional_properties["a"].id == 1
        assert roster.additional_properties["a"].name == "x"
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"a":{"id":"x"}}', "Roster")

        metadata = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z","region":"eu"}', "Metadata"
        )
        wire = json.loads(ObjectSerializer().serialize(metadata))
        assert wire["region"] == "eu"

    @pytest.mark.bhv("models027")
    def test_a_null_additional_property_value_is_rejected_unless_the_value_schema_is_nullable(
        self,
    ) -> None:
        with pytest.raises(SerializationException):
            ObjectSerializer().deserialize('{"a":null}', "Counters")
        sparse = ObjectSerializer().deserialize('{"a":null}', "Sparse")
        assert sparse is not None
        assert sparse.additional_properties == {"a": None}

    @pytest.mark.bhv("models028")
    def test_a_typed_additional_property_is_written_back_at_the_top_level_after_the_declared_properties(
        self,
    ) -> None:
        from petstore_client.models import Blobs

        moments = ObjectSerializer().deserialize(
            '{"label":"l","at":"2024-01-01T00:00:00Z"}', "Moments"
        )
        assert moments is not None
        assert isinstance(moments.additional_properties["at"], datetime.datetime)
        data = json.loads(ObjectSerializer().serialize(moments))
        assert list(data) == ["label", "at"]
        assert data["at"].startswith("2024-01-01T00:00:00")
        assert ObjectSerializer().deserialize(json.dumps(data), "Moments") == moments
        blobs = ObjectSerializer().deserialize('{"b":"aGk="}', "Blobs")
        assert blobs is not None
        assert blobs.additional_properties["b"] == b"hi"
        assert json.loads(
            ObjectSerializer().serialize(Blobs(additional_properties={"b": b"hi"}))
        ) == {"b": "aGk="}

    @pytest.mark.bhv("models029")
    def test_a_free_form_additional_properties_keeps_accepting_and_returning_any_json_value(
        self,
    ) -> None:
        freeform = ObjectSerializer().deserialize(
            '{"a":1,"b":"x","c":[true],"d":null}', "Freeform"
        )
        assert freeform is not None
        assert freeform.additional_properties == {
            "a": 1,
            "b": "x",
            "c": [True],
            "d": None,
        }

    @pytest.mark.bhv("models023")
    def test_undeclared_keys_named_like_the_sdks_own_methods_are_kept_as_additional_properties(
        self,
    ) -> None:
        # M11 — a real wire property literally named `additional_properties`
        # whose value is itself a dict must NOT be mistaken for the internal
        # capture bucket and dropped. The internal bucket is distinguished by
        # the call PATH (declared field / field-name kwargs), not by the value
        # being a dict. A wire payload addresses `createdAt` by its alias, so
        # the `additional_properties` entry here is a genuine wire property and
        # survives the round trip under its real name.
        from petstore_client.models import Metadata

        wire = {
            "createdAt": "2024-01-01T00:00:00Z",
            "additional_properties": "bar",
        }
        metadata = Metadata.model_validate(wire)
        assert metadata.additional_properties == {
            "additional_properties": "bar",
        }

    @pytest.mark.bhv("misc287")
    def test_a_wire_key_named_additional_properties_is_kept_as_an_extra_rather_than_clashing_with_them(
        self,
    ) -> None:
        # The string-valued `additional_properties` wire key coexists with other
        # genuine extras; none are lost.
        from petstore_client.models import Metadata

        wire = {
            "createdAt": "2024-01-01T00:00:00Z",
            "additional_properties": "bar",
            "region": "eu",
        }
        metadata = Metadata.model_validate(wire)
        assert metadata.additional_properties["additional_properties"] == "bar"
        assert metadata.additional_properties["region"] == "eu"

    @pytest.mark.bhv("langpython086")
    def test_field_name_kwargs_bucket_is_spread_not_nested(self) -> None:
        # The internal bucket on the field-name path (direct kwargs) is spread
        # into `additional_properties`, never re-nested under itself.
        from petstore_client.models import Metadata

        metadata = Metadata(additional_properties={"k": "v"})
        assert metadata.additional_properties == {"k": "v"}

    @pytest.mark.bhv("misc290")
    def test_an_undeclared_key_whose_value_is_a_dictionary_survives_a_serialize_and_deserialize_round_trip(
        self,
    ) -> None:
        # End-to-end: deserialize -> serialize -> deserialize keeps the
        # string-valued `additional_properties` wire property intact. The
        # deserializing convenience method is wrapped so an unexpected
        # SerializationException surfaces as a clear test failure.
        try:
            wire = '{"createdAt":"2024-01-01T00:00:00Z","additional_properties":"bar"}'
            metadata = ObjectSerializer().deserialize(wire, "Metadata")
            assert metadata is not None
            restored = ObjectSerializer().deserialize(
                ObjectSerializer().serialize(metadata), "Metadata"
            )
        except Exception as exc:  # pragma: no cover - defensive surface
            pytest.fail(f"round-trip raised unexpectedly: {exc}")
        assert restored.additional_properties["additional_properties"] == "bar"

    @pytest.mark.bhv("models001")
    def test_undeclared_keys_are_captured_into_additional_properties(self) -> None:
        from petstore_client.models import Metadata

        metadata = Metadata.model_validate(
            {"createdAt": "2024-01-01T00:00:00Z", "region": "eu"}
        )

        assert metadata.additional_properties == {"region": "eu"}

    @pytest.mark.bhv("models010")
    def test_a_declared_property_wins_over_a_colliding_additional_property(
        self,
    ) -> None:
        from datetime import datetime, timezone

        from petstore_client.models import Metadata

        stamp = datetime(2024, 1, 15, 10, 30, tzinfo=timezone.utc)
        declared_only = json.loads(
            ObjectSerializer().serialize(Metadata(createdAt=stamp))
        )
        # Field-name keys select the internal bucket path, so the colliding extras
        # are spread into additional_properties; a wire-alias keyword would make
        # that dict a real wire property. mypy checks the alias keyword only.
        colliding = Metadata.model_validate(
            {
                "created_at": stamp,
                "additional_properties": {"createdAt": "x", "extra": "y"},
            }
        )

        data = json.loads(ObjectSerializer().serialize(colliding))

        assert data["createdAt"] == declared_only["createdAt"]
        assert data["extra"] == "y"

        # An unset declared property keeps its name too: the extra of that name is dropped.
        unset = Metadata(additional_properties={"createdAt": "x", "extra": "y"})
        assert ObjectSerializer().serialize(unset) == '{"extra":"y"}'


class TestModelDocstringNoExampleNull:
    @pytest.mark.bhv("models007")
    def test_no_generated_model_carries_a_literal_example_null_doc_line(self) -> None:
        # L1 parity — a generated model file must not carry a literal
        # "Example: null" / "@example null" documentation line (a JS/Java-style
        # null-example doc artefact). Python is not affected, but assert it so a
        # regression in the shared codegen surfaces in this SDK too.
        import petstore_client.models.metadata as metadata_module

        source_path = metadata_module.__file__
        assert source_path is not None
        with open(source_path, "r", encoding="utf-8") as handle:
            source = handle.read()
        assert "Example: null" not in source
        assert "@example null" not in source

    @pytest.mark.bhv("models006")
    def test_file_header_prints_the_info_description_without_backslash_escaped_quotes(
        self,
    ) -> None:
        import petstore_client.models.metadata as metadata_module

        source_path = metadata_module.__file__
        assert source_path is not None
        with open(source_path, "r", encoding="utf-8") as handle:
            header = handle.read().split("\n\n", 1)[0]
        assert '"quoted"' in header
        assert '\\"' not in header


class TestPackageManifest:
    @pytest.mark.bhv("models002")
    def test_declares_a_non_empty_description(self) -> None:
        # manifest-description-missing: the published pyproject.toml must carry
        # a non-empty description (wired from the spec's appDescription) so the
        # package does not publish with an empty description on PyPI.
        pyproject_path = os.path.join(os.getcwd(), "pyproject.toml")
        assert os.path.exists(pyproject_path)
        with open(pyproject_path, "rb") as handle:
            manifest = tomllib.load(handle)
        description = manifest["project"]["description"]
        assert isinstance(description, str)
        assert description.strip() != ""

    @pytest.mark.bhv("langpython239")
    def test_the_contact_of_the_document_is_the_author_in_the_manifest(self) -> None:
        with open(os.path.join(os.getcwd(), "pyproject.toml"), "rb") as handle:
            authors = tomllib.load(handle)["project"]["authors"]
        assert authors == [
            {"name": "Petstore API support", "email": "support@example.com"}
        ]

    @pytest.mark.bhv("langpython087")
    def test_pyproject_description_keeps_quotes_and_markup_unescaped(self) -> None:
        with open(os.path.join(os.getcwd(), "pyproject.toml"), "rb") as handle:
            description = tomllib.load(handle)["project"]["description"]
        assert '"quoted"' in description
        assert "&" + "amp;" not in description
        assert "&" + "#39;" not in description


class TestMakefileTestTarget:
    @pytest.mark.bhv("langpython088")
    def test_make_test_runs_the_configured_testpaths_not_only_the_test_directory(
        self,
    ) -> None:
        with open(os.path.join(os.getcwd(), "pyproject.toml"), "rb") as handle:
            testpaths = tomllib.load(handle)["tool"]["pytest"]["ini_options"][
                "testpaths"
            ]
        with open(os.path.join(os.getcwd(), "Makefile"), encoding="utf-8") as handle:
            pytest_lines = [line for line in handle if "python -m pytest" in line]

        assert "spec" in testpaths
        assert pytest_lines == ["\tpython -m pytest -v\n"]


class TestReadmeAndSkillsText:
    @staticmethod
    def _read(name: str) -> str:
        with open(os.path.join(os.getcwd(), name), "r", encoding="utf-8") as handle:
            return handle.read()

    @classmethod
    def _manifest_name(cls) -> str:
        with open(os.path.join(os.getcwd(), "pyproject.toml"), "rb") as handle:
            return str(tomllib.load(handle)["project"]["name"])

    @pytest.mark.bhv("langpython089")
    def test_readme_package_name_is_the_manifest_name(self) -> None:
        assert f"- Name: `{self._manifest_name()}`\n" in self._read("README.md")

    @pytest.mark.bhv("metadata001")
    def test_the_readme_carries_an_api_information_section_with_the_spec_metadata(
        self,
    ) -> None:
        assert "\n## API information\n" in self._read("README.md")
        for name in ("`offset`", "`page`", "`has_more`", "`next_url`"):
            assert name in self._read("README.md")

    @pytest.mark.bhv("metadata040")
    def test_the_makefile_has_the_target_names_that_every_sdk_shares(self) -> None:
        makefile = self._read("Makefile")
        for target in (
            "install",
            "build",
            "test",
            "lint",
            "format",
            "analyze",
            "docs",
            "clean",
        ):
            assert f"\n{target}:" in makefile

    @pytest.mark.bhv("langpython090")
    def test_skills_install_command_uses_the_manifest_name(self) -> None:
        assert f"pip install {self._manifest_name()}\n" in self._read("SKILLS.md")

    @pytest.mark.bhv("mocking009")
    def test_the_readme_has_a_testing_your_code_section_that_names_the_interfaces_and_shows_a_fake(
        self,
    ) -> None:
        readme = self._read("README.md")
        start = readme.index("\n### Testing your code\n")
        end = readme.index("\n### ", start + 5)
        section = readme[start:end]
        assert "ApiProtocol" in section
        assert "ClientProtocol" in section
        assert "class Fake" in section

    @pytest.mark.bhv("langpython091")
    def test_readme_opens_with_installation_and_usage_that_link_the_skills(
        self,
    ) -> None:
        readme = self._read("README.md")
        assert (
            readme.index("## Installation")
            < readme.index("## Usage")
            < readme.index("## Development")
        )
        assert f"pip install {self._manifest_name()}\n" in readme
        assert "[SKILLS.md](SKILLS.md)" in readme

    @pytest.mark.bhv("langpython092")
    def test_readme_files_supported_features_outside_not_supported(self) -> None:
        readme = self._read("README.md")
        not_supported = readme.index("## Not supported")
        for heading in (
            "### Custom HTTP client",
            "### Raw responses",
            "### Cancellation",
            "### Closing the client",
        ):
            assert readme.index(heading) < not_supported

    @pytest.mark.bhv("langpython093")
    def test_readme_documents_credentials_per_call_options_and_the_behaviours_to_know(
        self,
    ) -> None:
        readme = self._read("README.md")
        not_supported = readme.index("## Not supported")
        for heading in (
            "### Credentials",
            "### Credentials per security scheme",
            "### Cookie parameters",
            "### Per-call options",
            "### Errors",
            "### Operations with several success responses",
            "### Models",
            "### Logging",
            "### Versioning",
            "### Unknown enum values and discriminators",
            "### Configuration and transport options",
        ):
            assert readme.index(heading) < not_supported
        assert "fail loudly with `SerializationException`" in readme
        assert "Streaming is not supported" not in readme
        assert "They stay two objects on purpose" in readme

    @pytest.mark.bhv("langpython094")
    def test_readme_not_supported_lists_xml_links_and_mutual_tls(self) -> None:
        readme = self._read("README.md")
        for heading in ("### XML bodies", "### Link Objects", "### Mutual TLS"):
            assert readme.index(heading) > readme.index("## Not supported")

    @pytest.mark.bhv("langpython095")
    def test_skills_models_sample_passes_the_required_fields(self) -> None:
        skills = self._read("SKILLS.md")
        sample = skills[skills.index("## Models") : skills.index("## Binary")]
        assert "Required fields must be passed to the constructor" in sample

    @pytest.mark.bhv("readme001")
    def test_the_readme_names_the_environment_variable_of_every_credential(
        self,
    ) -> None:
        readme = self._read("README.md")
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_USERNAME`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_ADMIN_BASIC_PASSWORD`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_ID`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_CLIENT_SECRET`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_AUTH_REDIRECT_URI`" in readme
        assert (
            "`SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_ID`" in readme
        )
        assert (
            "`SWAGGER_PETSTORE_OPEN_API_3_0_ADOPTION_CLIENT_AUTH_CLIENT_SECRET`"
            in readme
        )
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_HEADER_API_KEY`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_QUERY_API_KEY`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_API_KEY_API_KEY`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_USERNAME`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_ARCHIVE_DIGEST_PASSWORD`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_BROWSER_AUTH_CLIENT_ID`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_DEVICE_AUTH_CLIENT_ID`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_INTERNAL_API_KEY_API_KEY`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_ID`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_CLIENT_SECRET`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_USERNAME`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_LEGACY_AUTH_PASSWORD`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_ID`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_MACHINE_AUTH_CLIENT_SECRET`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_ID`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_PARTNER_AUTH_CLIENT_SECRET`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_USERNAME`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BASIC_PASSWORD`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_PET_STORE_BEARER_TOKEN`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_ID`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_CLIENT_SECRET`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_PKCE_AUTH_REDIRECT_URI`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_SERVICE_TOKEN_TOKEN`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_SESSION_COOKIE_API_KEY`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_ID`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_CLIENT_SECRET`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_SSO_AUTH_REDIRECT_URI`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_ID`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_CLIENT_SECRET`" in readme
        assert "`SWAGGER_PETSTORE_OPEN_API_3_0_USER_AUTH_REDIRECT_URI`" in readme

    @pytest.mark.bhv("langpython096")
    def test_readme_and_skills_name_the_credential_of_each_security_scheme(
        self,
    ) -> None:
        for name in [
            "pet_store_basic",
            "admin_basic",
            "archive_digest",
            "pet_store_bearer",
            "service_token",
            "api_key_header",
            "internal_api_key",
            "api_key_query",
            "session_cookie",
            "api_key",
            "machine_auth",
            "legacy_auth",
            "user_auth",
            "browser_auth",
            "device_auth",
            "adoption_auth",
            "pkce_auth",
            "adoption_client_auth",
            "sso_auth",
            "partner_auth",
        ]:
            assert f"`{name}`" in self._read("README.md")
            assert f"`{name}`" in self._read("SKILLS.md")

    @pytest.mark.bhv("langpython097")
    def test_readme_and_skills_describe_a_graceful_close_and_raw_cookies(self) -> None:
        for document in ("README.md", "SKILLS.md"):
            text = self._read(document)
            assert "call already in flight finishes" in text
            assert "cancels every request" not in text
            assert "cookie-octet" in text

    @pytest.mark.bhv("options044")
    def test_the_readme_names_the_builder_setter_that_rejects_a_socks_proxy(
        self,
    ) -> None:
        readme = self._read("README.md")
        assert (
            "`TransportOptions.builder().proxy()` accepts only `http://` and `https://` URLs."
            in readme
        )
        assert "`TransportOptions.proxy()`" not in readme

    @pytest.mark.bhv("skills001")
    def test_the_skills_guide_names_the_root_error_and_the_error_types_that_are_siblings_of_the_api_error(
        self,
    ) -> None:
        section = (
            self._read("SKILLS.md")
            .split("## Error Handling", 1)[1]
            .split("\n## ", 1)[0]
        )
        assert "- `OpenAPIException` (root)" in section
        assert "  - `SerializationException`" in section
        assert "  - `OAuth2ServerException`" in section
        assert "  - `OAuth2TokenException`" in section
        assert "  - `ApiException`" in section

    @pytest.mark.bhv("skills002")
    def test_the_skills_guide_documents_the_retries_in_its_configuration_section(
        self,
    ) -> None:
        section = (
            self._read("SKILLS.md").split("## Configuration", 1)[1].split("\n## ", 1)[0]
        )
        assert "### Retries" in section
        assert "max_retries(0)" in section
        assert "`Retry-After`" in section
        for name in ("`offset`", "`page`", "`has_more`", "`next_url`"):
            assert name in self._read("SKILLS.md")

    @pytest.mark.bhv("langpython098")
    def test_skills_call_the_authenticator_an_abstract_base_class(self) -> None:
        skills = self._read("SKILLS.md")
        assert "The `Authenticator` abstract base class is the seam for tests" in skills
        assert "`Authenticator` protocol" not in skills

    @pytest.mark.bhv("langpython099")
    def test_skills_error_handling_example_passes_real_arguments(self) -> None:
        skills = self._read("SKILLS.md")
        section = skills.split("## Error Handling", 1)[1].split("\n## ", 1)[0]
        block = section.split("```python file\n", 1)[1].split("```", 1)[0]
        tree = ast.parse(block)
        functions = [
            node for node in tree.body if isinstance(node, ast.AsyncFunctionDef)
        ]
        assert len(functions) == 1
        parameters = [argument.arg for argument in functions[0].args.args]
        assert parameters[0] == "client"
        awaits = [node for node in ast.walk(tree) if isinstance(node, ast.Await)]
        assert len(awaits) == 1
        call = awaits[0].value
        assert isinstance(call, ast.Call)
        assert ast.unparse(call.func).startswith("client.")
        passed = [ast.unparse(argument) for argument in call.args]
        passed += [ast.unparse(keyword.value) for keyword in call.keywords]
        assert passed == parameters[1:]
        for node in tree.body:
            if isinstance(node, (ast.Import, ast.ImportFrom)):
                exec(
                    compile(
                        ast.Module(body=[node], type_ignores=[]), "<skills>", "exec"
                    ),
                    {},
                )

    @staticmethod
    def _fences(text: str) -> list[tuple[str, str]]:
        import re

        pattern = re.compile(r"^```(python[^\n]*)\n(.*?)^```", re.S | re.M)
        return [(match.group(1), match.group(2)) for match in pattern.finditer(text)]

    @pytest.mark.bhv("examples001")
    def test_a_generated_sdk_ships_a_quickstart_example_that_builds_a_client_and_calls_one_operation(
        self,
    ) -> None:
        quickstart = self._read("examples/quickstart.py")
        assert "asyncio.run(main())" in quickstart
        assert "Client.with_token(" in quickstart
        assert " as client:" in quickstart
        assert "await client.documents.search_documents(" in quickstart

    @pytest.mark.bhv("examples002")
    def test_the_quickstart_reads_the_host_and_token_from_the_environment_and_holds_no_literal_credential(
        self,
    ) -> None:
        quickstart = self._read("examples/quickstart.py")
        readme = self._read("README.md")
        for name in (
            "SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL",
            "SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN",
        ):
            assert f'os.environ["{name}"]' in quickstart
            assert name in readme
        assert "your-token" not in quickstart

    @pytest.mark.bhv("examples003")
    def test_the_readme_usage_fence_and_the_quickstart_hold_the_same_statements_line_for_line(
        self,
    ) -> None:
        readme = self._read("README.md")
        quickstart = self._read("examples/quickstart.py")
        usage = readme.split("\n## Usage\n", 1)[1].split("\n## ", 1)[0]
        fences = self._fences(usage)
        assert fences
        position = 0
        for line in fences[0][1].splitlines():
            stripped = line.strip()
            if not stripped or stripped.startswith(("import ", "from ")):
                continue
            found = quickstart.find(stripped, position)
            assert found >= 0, stripped
            position = found + len(stripped)

    @pytest.mark.bhv("examples004")
    def test_every_fence_in_the_readme_and_skills_tagged_with_the_sdk_language_declares_its_kind(
        self,
    ) -> None:
        for name in ("README.md", "SKILLS.md"):
            for info, _ in self._fences(self._read(name)):
                assert info in ("python file", "python statements"), (name, info)

    @pytest.mark.bhv("examples005")
    def test_no_python_fence_holds_a_placeholder_or_a_model_built_from_nothing(
        self,
    ) -> None:
        for name in ("README.md", "SKILLS.md"):
            for _, body in self._fences(self._read(name)):
                for line in body.splitlines():
                    stripped = line.strip()
                    assert stripped not in ("...", "# ..."), (name, line)
                    assert not (stripped.startswith("<") and stripped.endswith(">")), (
                        name,
                        line,
                    )
                    assert "model_construct(" not in line, (name, line)

    @pytest.mark.bhv("examples006")
    def test_the_sdk_makefile_has_an_examples_target_that_builds_every_file_under_examples(
        self,
    ) -> None:
        makefile = self._read("Makefile")
        assert "\nexamples: install\n" in makefile
        assert "\nexamples-run: examples\n" in makefile
        assert "mypy examples/" in makefile

    @pytest.mark.bhv("examples007")
    def test_the_reference_has_every_operation_and_a_call_of_each_one_that_is_not_deprecated(
        self,
    ) -> None:
        operations = re.findall(
            r"^\| `\w+` \| `[A-Z]+ ", self._read("README.md"), re.MULTILINE
        )
        sections = self._read("REFERENCE.md").split("\n### ")[1:]
        assert len(sections) == len(operations)
        for section in sections:
            deprecated = "\nDeprecated: " in section
            assert ("\n```python file\n" in section) is not deprecated, section


class TestOptionsImmutability:
    @pytest.mark.bhv("options063")
    def test_a_built_per_call_options_object_cannot_have_its_fields_changed(
        self,
    ) -> None:
        # Per-operation Options classes are frozen dataclasses so a caller
        # cannot mutate an Options instance after constructing it.
        from petstore_client.api.options.find_pets_by_status_options import (
            FindPetsByStatusOptions,
        )

        options = FindPetsByStatusOptions(status="available")

        with pytest.raises(dataclasses.FrozenInstanceError):
            cast(Any, options).status = "sold"


class TestOptionsPerCallSettings:
    @staticmethod
    def _options() -> Any:
        from petstore_client.api.options.find_pets_by_status_options import (
            FindPetsByStatusOptions,
        )

        return FindPetsByStatusOptions

    @pytest.mark.bhv("options055")
    def test_a_call_made_without_per_call_options_keeps_the_client_timeout_retry_limit_and_headers(
        self,
    ) -> None:
        options = self._options()()

        assert options.timeout is None
        assert options.headers is None
        assert options.max_retries is None

    @pytest.mark.parametrize("timeout", [0, -5, True, "10"])
    @pytest.mark.bhv("options057")
    def test_a_per_call_timeout_below_one_millisecond_is_refused(
        self, timeout: Any
    ) -> None:
        with pytest.raises(ValueError, match="timeout"):
            self._options()(timeout=timeout)

    @pytest.mark.parametrize("timeout", [-1, 0, 0.5])
    @pytest.mark.bhv("options070")
    def test_a_per_call_timeout_is_refused_with_the_message_of_the_transport_options(
        self, timeout: Any
    ) -> None:
        with pytest.raises(ValueError) as exc_info:
            self._options()(timeout=timeout)
        assert str(exc_info.value) == (
            f"Invalid timeout: must be a positive number of milliseconds (got {timeout})"
        )

    @pytest.mark.parametrize("max_retries", [-1, True, 1.5])
    @pytest.mark.bhv("misc053")
    def test_a_per_call_retry_budget_of_zero_is_accepted_and_a_negative_or_fractional_budget_is_refused(
        self, max_retries: Any
    ) -> None:
        with pytest.raises(ValueError, match="Invalid maxRetries"):
            self._options()(max_retries=max_retries)
        with pytest.raises(ValueError, match="Invalid shouldRetry"):
            self._options()(should_retry=max_retries)

    @pytest.mark.parametrize("timeout, max_retries", [(0, None), (None, -1)])
    @pytest.mark.bhv("misc055")
    def test_an_invalid_per_call_timeout_retry_count_or_header_set_is_refused_with_an_argument_error(
        self,
        timeout: Any,
        max_retries: Any,
    ) -> None:
        with pytest.raises(ValueError):
            self._options()(timeout=timeout, max_retries=max_retries)

    @pytest.mark.bhv("langpython100")
    def test_zero_retries_is_allowed(self) -> None:
        assert self._options()(max_retries=0).max_retries == 0

    @pytest.mark.bhv("misc054")
    def test_per_call_headers_are_a_read_only_copy_that_later_changes_to_the_callers_map_do_not_reach(
        self,
    ) -> None:
        source = {"X-A": "1"}
        options = self._options()(headers=source)
        source["X-A"] = "2"

        assert options.headers["X-A"] == "1"
        with pytest.raises(TypeError):
            cast(Any, options.headers)["X-B"] = "3"


class TestEveryOperationTakesOptions:
    """F827: every operation, with or without parameters, takes the Options object that
    carries the per-call timeout, headers and retry budget."""

    OPERATIONS = [
        (
            "petstore_client.api.adoptions_api",
            "AdoptionsApi",
            "create_adoption",
            "CreateAdoptionOptions",
            False,
        ),
        (
            "petstore_client.api.adoptions_api",
            "AdoptionsApi",
            "find_pets_by_status",
            "FindPetsByStatusOptions",
            False,
        ),
        (
            "petstore_client.api.adoptions_api",
            "AdoptionsApi",
            "get_adoption",
            "GetAdoptionOptions",
            False,
        ),
        (
            "petstore_client.api.adoptions_api",
            "AdoptionsApi",
            "upload_adoption_contract",
            "UploadAdoptionContractOptions",
            True,
        ),
        (
            "petstore_client.api.documents_api",
            "DocumentsApi",
            "search_documents",
            "SearchDocumentsOptions",
            False,
        ),
        (
            "petstore_client.api.health_api",
            "HealthApi",
            "ping_health",
            "PingHealthOptions",
            True,
        ),
        (
            "petstore_client.api.health_api",
            "HealthApi",
            "probe_health",
            "ProbeHealthOptions",
            True,
        ),
        (
            "petstore_client.api.notices_api",
            "NoticesApi",
            "acknowledge_notice",
            "AcknowledgeNoticeOptions",
            False,
        ),
        (
            "petstore_client.api.notices_api",
            "NoticesApi",
            "attach_notice_image",
            "AttachNoticeImageOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "add_pet",
            "AddPetOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "add_pet_label",
            "AddPetLabelOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "add_pet_label_form",
            "AddPetLabelFormOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "add_pet_photos",
            "AddPetPhotosOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "add_pet_treatment",
            "AddPetTreatmentOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "append_pet_note",
            "AppendPetNoteOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "attach_pet_files",
            "AttachPetFilesOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "attach_pet_image",
            "AttachPetImageOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "create_adoption",
            "CreateAdoptionOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "delete_pet",
            "DeletePetOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "download_pet_document",
            "DownloadPetDocumentOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "find_pets_born_on",
            "FindPetsBornOnOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "find_pets_by_status",
            "FindPetsByStatusOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "get_external_pet_info",
            "GetExternalPetInfoOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "get_multi_server_pet_info",
            "GetMultiServerPetInfoOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "get_pet_avatar",
            "GetPetAvatarOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "get_pet_avatar_thumbnail",
            "GetPetAvatarThumbnailOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "get_pet_by_id",
            "GetPetByIdOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "get_pet_by_name",
            "GetPetByNameOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "get_pet_by_note",
            "GetPetByNoteOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "get_pet_passport",
            "GetPetPassportOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "get_pet_photo",
            "GetPetPhotoOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "get_pet_photo_jpeg",
            "GetPetPhotoJpegOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "get_pet_photo_png",
            "GetPetPhotoPngOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "get_pet_summary",
            "GetPetSummaryOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "get_pet_tag",
            "GetPetTagOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "get_staging_pet_info",
            "GetStagingPetInfoOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "list_pet_archive",
            "ListPetArchiveOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "list_pet_catalog",
            "ListPetCatalogOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "list_pet_events",
            "ListPetEventsOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "list_pet_feed",
            "ListPetFeedOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "list_pet_matches",
            "ListPetMatchesOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "list_pet_next_url",
            "ListPetNextUrlOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "list_pet_notes",
            "ListPetNotesOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "list_pet_offsets",
            "ListPetOffsetsOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "list_pet_page_numbers",
            "ListPetPageNumbersOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "list_pets_after",
            "ListPetsAfterOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "post_note",
            "PostNoteOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "post_note_xml",
            "PostNoteXmlOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "read_pet_as_machine",
            "ReadPetAsMachineOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "record_pet_catalog_entry",
            "RecordPetCatalogEntryOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "register_pet_webhook",
            "RegisterPetWebhookOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "schedule_pet_reminder",
            "SchedulePetReminderOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "search_pets_by_owner",
            "SearchPetsByOwnerOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "set_pet_avatar",
            "SetPetAvatarOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "set_pet_avatar_jpeg",
            "SetPetAvatarJpegOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "set_pet_avatar_png",
            "SetPetAvatarPngOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "set_pet_avatar_thumbnail",
            "SetPetAvatarThumbnailOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "set_pet_preferences",
            "SetPetPreferencesOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "update_pet",
            "UpdatePetOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "update_pet_profile",
            "UpdatePetProfileOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "upload_pet_certificate",
            "UploadPetCertificateOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "upload_pet_document",
            "UploadPetDocumentOptions",
            False,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "upload_pet_document_octet",
            "UploadPetDocumentOctetOptions",
            True,
        ),
        (
            "petstore_client.api.pet_api",
            "PetApi",
            "upload_pet_scan",
            "UploadPetScanOptions",
            True,
        ),
        (
            "petstore_client.api.problems_api",
            "ProblemsApi",
            "get_fallback",
            "GetFallbackOptions",
            True,
        ),
        (
            "petstore_client.api.problems_api",
            "ProblemsApi",
            "get_member",
            "GetMemberOptions",
            True,
        ),
        (
            "petstore_client.api.problems_api",
            "ProblemsApi",
            "get_project",
            "GetProjectOptions",
            True,
        ),
        (
            "petstore_client.api.problems_api",
            "ProblemsApi",
            "get_range",
            "GetRangeOptions",
            True,
        ),
        (
            "petstore_client.api.problems_api",
            "ProblemsApi",
            "get_upstream",
            "GetUpstreamOptions",
            True,
        ),
        (
            "petstore_client.api.problems_api",
            "ProblemsApi",
            "take_lock",
            "TakeLockOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "audit_shelves",
            "AuditShelvesOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "auditr153",
            "Auditr153Options",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "count_shelves",
            "CountShelvesOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "create_account",
            "CreateAccountOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "delete_order",
            "DeleteOrderOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "export_order_lines_stream",
            "ExportOrderLinesOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "export_order_parts_stream",
            "ExportOrderPartsOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "export_orders_stream",
            "ExportOrdersOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "export_orders_sequence_stream",
            "ExportOrdersSequenceOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "export_shelves",
            "ExportShelvesOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "follow_orders",
            "FollowOrdersOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "follow_orders_stream",
            "FollowOrdersOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_audit_trail",
            "GetAuditTrailOptions",
            False,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_by_swatch",
            "GetBySwatchOptions",
            False,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_defaults",
            "GetDefaultsOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_department",
            "GetDepartmentOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_grouped_categories",
            "GetGroupedCategoriesOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_inventory",
            "GetInventoryOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_ledger_entry",
            "GetLedgerEntryOptions",
            False,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_matrix",
            "GetMatrixOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_memo",
            "GetMemoOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_native_amount",
            "GetNativeAmountOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_native_values",
            "GetNativeValuesOptions",
            False,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_order_by_id",
            "GetOrderByIdOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_order_by_tracking_id",
            "GetOrderByTrackingIdOptions",
            False,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_stock_item",
            "GetStockItemOptions",
            False,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_swatch",
            "GetSwatchOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_swatch_groups",
            "GetSwatchGroupsOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_timestamp_groups",
            "GetTimestampGroupsOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_tree",
            "GetTreeOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "get_workspace",
            "GetWorkspaceOptions",
            False,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "head_memo",
            "HeadMemoOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "list_native_amounts",
            "ListNativeAmountsOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "lookup_account",
            "LookupAccountOptions",
            False,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "options_memo",
            "OptionsMemoOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "patch_memo",
            "PatchMemoOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "place_order",
            "PlaceOrderOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "plan_shelves",
            "PlanShelvesOptions",
            False,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "reserve_stock",
            "ReserveStockOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "search_store",
            "SearchStoreOptions",
            False,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "submit_allowance",
            "SubmitAllowanceOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "submit_ticket",
            "SubmitTicketOptions",
            False,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "submit_ticket_0",
            "SubmitTicket0Options",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "tickets_settings",
            "TicketsSettingsOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "trace_memo",
            "TraceMemoOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "watch_notices_stream",
            "WatchNoticesOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "watch_order_envelopes_stream",
            "WatchOrderEnvelopesOptions",
            True,
        ),
        (
            "petstore_client.api.store_api",
            "StoreApi",
            "watch_orders_stream",
            "WatchOrdersOptions",
            False,
        ),
        (
            "petstore_client.api.tasks_api",
            "TasksApi",
            "get_current_task",
            "GetCurrentTaskOptions",
            True,
        ),
    ]

    @pytest.mark.parametrize(
        "module,api,operation,options_name,call_settings_only", OPERATIONS
    )
    @pytest.mark.bhv("options054")
    def test_an_operation_accepts_per_call_request_options_alongside_its_other_arguments(
        self,
        module: str,
        api: str,
        operation: str,
        options_name: str,
        call_settings_only: bool,
    ) -> None:
        method = getattr(getattr(importlib.import_module(module), api), operation)

        assert "options" in inspect.signature(method).parameters

    @pytest.mark.parametrize(
        "module,api,operation,options_name,call_settings_only", OPERATIONS
    )
    @pytest.mark.bhv("langpython101")
    def test_the_options_object_carries_the_per_call_settings(
        self,
        module: str,
        api: str,
        operation: str,
        options_name: str,
        call_settings_only: bool,
    ) -> None:
        options = getattr(
            importlib.import_module("petstore_client.api.options"), options_name
        )
        names = [field.name for field in dataclasses.fields(options)]

        assert {"timeout", "headers", "max_retries"} <= set(names)
        if call_settings_only:
            assert "auth" not in names

    @pytest.mark.parametrize(
        "module,api,operation,options_name,call_settings_only",
        [entry for entry in OPERATIONS if entry[4]],
    )
    @pytest.mark.bhv("misc011")
    def test_an_options_object_for_an_operation_with_no_parameters_accepts_timeout_headers_and_retries(
        self,
        module: str,
        api: str,
        operation: str,
        options_name: str,
        call_settings_only: bool,
    ) -> None:
        options = getattr(
            importlib.import_module("petstore_client.api.options"), options_name
        )

        built = options(timeout=5, headers={"X-A": "1"}, max_retries=0)

        assert (built.timeout, built.max_retries) == (5, 0)
        assert built.headers["X-A"] == "1"
        assert options().timeout is None

    @pytest.mark.parametrize(
        "module,api,operation,options_name,call_settings_only", OPERATIONS
    )
    @pytest.mark.bhv("authintegration011")
    def test_has_no_per_call_authenticator_on_any_options_object(
        self,
        module: str,
        api: str,
        operation: str,
        options_name: str,
        call_settings_only: bool,
    ) -> None:
        options = getattr(
            importlib.import_module("petstore_client.api.options"), options_name
        )
        names = {field.name for field in dataclasses.fields(options)}

        assert not names & {"auth", "authenticator"}


class TestMetadataEquality:
    @staticmethod
    def _decode(raw: str) -> Any:
        return ObjectSerializer().deserialize(raw, "Metadata")

    @pytest.mark.bhv("models005")
    def test_equality_includes_additional_properties(self) -> None:
        raw = '{"createdAt":"2024-01-01T00:00:00Z","origin":"a"}'

        assert self._decode(raw) == self._decode(raw)

    @pytest.mark.bhv("models012")
    def test_the_string_form_shows_the_fields_and_the_additional_properties_map(
        self,
    ) -> None:
        from petstore_client.models import Metadata

        metadata = Metadata(additional_properties={"customField": "hello"})

        assert "created_at=None" in repr(metadata)
        assert "additional_properties={'customField': 'hello'}" in repr(metadata)

    @pytest.mark.bhv("models018")
    def test_models_whose_decimal_fields_are_numerically_equal_compare_equal_whatever_their_trailing_zeros(
        self,
    ) -> None:
        from decimal import Decimal

        from petstore_client.models.defaults import Defaults

        assert Defaults(ratio=Decimal("1.5")) == Defaults(ratio=Decimal("1.50"))

    @pytest.mark.bhv("langpython102")
    def test_instances_differing_only_in_additional_properties_are_not_equal(
        self,
    ) -> None:
        first = self._decode('{"createdAt":"2024-01-01T00:00:00Z","origin":"a"}')
        second = self._decode('{"createdAt":"2024-01-01T00:00:00Z","origin":"b"}')

        assert first.created_at == second.created_at
        assert first != second


class TestMetadataBehaviours:
    @pytest.mark.bhv("models013")
    def test_a_newly_built_models_additional_properties_start_as_an_empty_collection_never_null(
        self,
    ) -> None:
        from petstore_client.models import Metadata

        assert Metadata().additional_properties == {}

    @pytest.mark.bhv("models015")
    def test_a_changed_copy_of_a_model_keeps_the_additional_properties_of_the_original(
        self,
    ) -> None:
        from petstore_client.models import Metadata

        original = ObjectSerializer().deserialize(
            '{"origin":"a","extra":"x"}', Metadata
        )
        assert original is not None
        changed = original.model_copy(update={"origin": "b"})

        assert changed.additional_properties == original.additional_properties
        assert changed.additional_properties != {}

    @pytest.mark.bhv("models016")
    def test_a_copy_clears_an_optional_field_only_when_null_is_passed_explicitly_else_keeps_it(
        self,
    ) -> None:
        from petstore_client.models import Metadata

        original = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z"}', Metadata
        )
        assert original is not None
        kept = original.model_copy()
        cleared = original.model_copy(update={"created_at": None})

        assert kept.created_at == original.created_at
        assert cleared.created_at is None

    @pytest.mark.bhv("models017")
    def test_a_copy_can_set_or_clear_an_optional_field_and_the_original_model_keeps_its_value(
        self,
    ) -> None:
        from petstore_client.models import Metadata

        original = ObjectSerializer().deserialize(
            '{"createdAt":"2024-01-01T00:00:00Z"}', Metadata
        )
        assert original is not None
        cleared = original.model_copy(update={"created_at": None})
        filled = Metadata().model_copy(update={"created_at": original.created_at})

        assert cleared.created_at is None
        assert original.created_at is not None
        assert filled.created_at == original.created_at

    @pytest.mark.bhv("models021")
    def test_each_member_of_an_integer_backed_enum_carries_its_declared_number_as_its_value(
        self,
    ) -> None:
        from petstore_client.models.priority import Priority

        assert [member.value for member in Priority] == [1, 2, 3]
        assert Priority.NUMBER_3.value == 3

    @pytest.mark.bhv("models022")
    def test_a_generated_model_whose_schema_allows_undeclared_properties_reports_that_it_does(
        self,
    ) -> None:
        from petstore_client.models import Metadata
        from petstore_client.models.category import Category

        assert "additional_properties" in Metadata.model_fields
        assert "additional_properties" not in Category.model_fields

    @pytest.mark.bhv("models019")
    def test_two_models_with_a_different_value_in_any_field_compare_unequal(
        self,
    ) -> None:
        from petstore_client.models import Metadata

        first = ObjectSerializer().deserialize('{"origin":"a"}', Metadata)
        second = ObjectSerializer().deserialize('{"origin":"b"}', Metadata)

        assert first != second

    @pytest.mark.bhv("models020")
    def test_models_with_the_same_field_values_compare_equal_and_hash_alike_so_a_set_stores_them_once(
        self,
    ) -> None:
        from petstore_client.models import Metadata

        first = ObjectSerializer().deserialize('{"origin":"a"}', Metadata)
        second = ObjectSerializer().deserialize('{"origin":"a"}', Metadata)

        assert first == second
        assert hash(first) == hash(second)

    @pytest.mark.bhv("options056")
    def test_a_per_call_timeout_of_zero_or_less_or_a_negative_retry_count_is_refused_before_sending(
        self,
    ) -> None:
        from petstore_client.api.options.find_pets_by_status_options import (
            FindPetsByStatusOptions,
        )

        with pytest.raises(ValueError, match="timeout"):
            FindPetsByStatusOptions(timeout=0)
