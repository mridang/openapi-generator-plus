import copy

import pytest
from petstore_client.secret_string import SecretString


class TestSecretString:
    @pytest.mark.bhv("secretstring001")
    def test_every_default_text_form_prints_the_placeholder_and_never_the_value(
        self,
    ) -> None:
        secret = SecretString("hunter2")
        assert str(secret) == "***"
        assert repr([secret]) == "[SecretString(***)]"
        assert f"{secret}" == "***"

    @pytest.mark.bhv("secretstring002")
    def test_only_the_accessor_reveals_the_value(self) -> None:
        assert SecretString("hunter2").expose() == "hunter2"

    @pytest.mark.bhv("secretstring003")
    def test_two_secrets_with_the_same_value_are_equal(self) -> None:
        assert SecretString("a") == SecretString("a")
        assert hash(SecretString("a")) == hash(SecretString("a"))
        assert SecretString("a") != SecretString("b")

    @pytest.mark.bhv("secretstring003")
    def test_a_copy_keeps_the_value(self) -> None:
        assert copy.deepcopy(SecretString("a")).expose() == "a"

    @pytest.mark.bhv("secretstring003")
    def test_a_none_value_is_refused(self) -> None:
        with pytest.raises(TypeError):
            SecretString(None)  # type: ignore[arg-type]
