import copy

import pytest
from petstore_client.secret_string import SecretString


class TestSecretString:
    def test_every_default_text_form_prints_the_placeholder_and_never_the_value(
        self,
    ) -> None:
        secret = SecretString("hunter2")
        assert str(secret) == "***"
        assert repr([secret]) == "[SecretString(***)]"
        assert f"{secret}" == "***"

    def test_only_the_accessor_reveals_the_value(self) -> None:
        assert SecretString("hunter2").expose() == "hunter2"

    def test_equality_compares_the_values(self) -> None:
        assert SecretString("a") == SecretString("a")
        assert hash(SecretString("a")) == hash(SecretString("a"))
        assert SecretString("a") != SecretString("b")

    def test_a_copy_keeps_the_value(self) -> None:
        assert copy.deepcopy(SecretString("a")).expose() == "a"

    def test_a_none_value_is_refused(self) -> None:
        with pytest.raises(TypeError):
            SecretString(None)  # type: ignore[arg-type]
