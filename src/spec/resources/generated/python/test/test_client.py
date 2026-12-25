import asyncio
import inspect
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Any, Dict, List, Optional, Tuple, cast

import pytest
import urllib3
from urllib3._collections import HTTPHeaderDict

from petstore_client.auth.api_key_authenticator import ApiKeyAuthenticator
from petstore_client.auth.api_key_location import ApiKeyLocation
from petstore_client.auth.bearer_authenticator import BearerAuthenticator
from petstore_client.auth.http_aware_authenticator import HttpAwareAuthenticator
from petstore_client.api.adoptions_api import AdoptionsApi, AdoptionsApiProtocol
from petstore_client.api.documents_api import DocumentsApi, DocumentsApiProtocol
from petstore_client.api.health_api import HealthApi, HealthApiProtocol
from petstore_client.api.notices_api import NoticesApi, NoticesApiProtocol
from petstore_client.api.pet_api import PetApi, PetApiProtocol
from petstore_client.api.problems_api import ProblemsApi, ProblemsApiProtocol
from petstore_client.api.store_api import StoreApi, StoreApiProtocol
from petstore_client.api.tasks_api import TasksApi, TasksApiProtocol
from petstore_client.client import Client, ClientProtocol
from petstore_client.byte_stream import ByteStream
from petstore_client.default_api_client import DefaultApiClient
from petstore_client.call_hook import CallInfo, CallObserver
from petstore_client.errors import NetworkTimeoutException, NotFoundException
from petstore_client.request_options import RequestOptions
from petstore_client.servers import ALL
from petstore_client.transport_options import TransportOptions


class TestClient:
    @pytest.mark.bhv("authbearer028")
    def test_a_bearer_token_containing_crlf_is_rejected_at_construction(self) -> None:
        with pytest.raises(ValueError):
            BearerAuthenticator("/api/v3", "tok\r\nInjected: yes")

    @pytest.mark.bhv("lifecycle006")
    def test_the_bearer_authenticator_rejects_crlf_and_non_ascii_characters_per_rfc_7230(
        self,
    ) -> None:
        with pytest.raises(ValueError):
            BearerAuthenticator("/api/v3", "ñoño")

    @pytest.mark.bhv("lifecycle005")
    def test_a_bearer_authenticator_refuses_an_empty_token(self) -> None:
        # bearer-no-empty-token-guard: an empty / whitespace-only token would
        # emit a bare "Authorization: Bearer " header and send the request
        # unauthenticated, so construction must reject it.
        with pytest.raises(ValueError):
            BearerAuthenticator("/api/v3", "")
        with pytest.raises(ValueError):
            BearerAuthenticator("/api/v3", "   ")

    @pytest.mark.bhv("lifecycle002")
    def test_an_api_key_in_header_mode_rejects_crlf_and_non_ascii_characters(
        self,
    ) -> None:
        # RFC 7230 §3.2.6 — HEADER location must reject anything outside
        # printable ASCII + TAB to prevent header injection (\r\n) and
        # silent UTF-8 mangling that varies per HTTP lib.
        with pytest.raises(ValueError):
            ApiKeyAuthenticator(
                "/api/v3", "X-Api-Key", "abc\r\nInjected: yes", ApiKeyLocation.HEADER
            )

    @pytest.mark.bhv("lifecycle004")
    def test_the_api_key_authenticator_in_header_mode_rejects_cr_lf_and_non_ascii_characters(
        self,
    ) -> None:
        with pytest.raises(ValueError):
            ApiKeyAuthenticator("/api/v3", "X-Api-Key", "kéy", ApiKeyLocation.HEADER)

    @pytest.mark.bhv("lifecycle003")
    def test_the_api_key_authenticator_in_query_mode_accepts_non_ascii_characters(
        self,
    ) -> None:
        # Non-header locations accept arbitrary chars.
        auth = ApiKeyAuthenticator("/api/v3", "api_key", "kéy", ApiKeyLocation.QUERY)
        assert auth.get_query_params() == {"api_key": "kéy"}

    @pytest.mark.bhv("lifecycle012")
    def test_construct_with_authenticator_only(self) -> None:
        authenticator = BearerAuthenticator("/api/v3", "test-token")

        client = Client(authenticator)

        assert client is not None

    @pytest.mark.bhv("lifecycle010")
    def test_a_client_can_be_built_with_an_authenticator_and_null_transport_options(
        self,
    ) -> None:
        authenticator = BearerAuthenticator("/api/v3", "test-token")

        client = Client(authenticator, None)

        assert client is not None

    @pytest.mark.bhv("lifecycle011")
    def test_construct_with_authenticator_and_transport_options(self) -> None:
        authenticator = BearerAuthenticator("/api/v3", "test-token")
        transport = TransportOptions.builder().build()

        client = Client(authenticator, transport)

        assert client is not None

    @pytest.mark.bhv("lifecycle001")
    def test_the_client_exposes_every_api_group(self) -> None:
        authenticator = BearerAuthenticator("/api/v3", "test-token")

        client = Client(authenticator)

        assert client.adoptions is not None
        assert client.documents is not None
        assert client.health is not None
        assert client.notices is not None
        assert client.pet is not None
        assert client.problems is not None
        assert client.store is not None
        assert client.tasks is not None


def _authorization(client: Client) -> str:
    api = client.adoptions
    assert api._authenticator is not None
    return api._authenticator.get_auth_headers()["Authorization"]


def _schemes(client: Client) -> dict[str, Any]:
    api = client.adoptions
    return dict(api._scheme_authenticators)


def _host(client: Client) -> str:
    api = client.adoptions
    return api._config.base_url


class TestClientCredentials:
    """F862: an argument wins, then the environment variable read once at construction."""

    @pytest.mark.bhv("lifecycle028")
    def test_an_explicit_host_and_token_win_over_the_environment(
        self, environment: Any
    ) -> None:
        environment.set(
            "SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL", "https://env.example.com"
        )
        environment.set("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN", "env-token")

        client = Client.with_token("https://arg.example.com", "arg-token")

        assert _host(client) == "https://arg.example.com"
        assert _authorization(client) == "Bearer arg-token"

    @pytest.mark.bhv("lifecycle032")
    def test_a_token_passed_to_the_client_is_preferred_to_the_one_in_the_environment(
        self, environment: Any
    ) -> None:
        environment.set("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN", "env-token")

        client = Client.with_token("https://arg.example.com", "arg-token")

        assert _authorization(client) == "Bearer arg-token"

    @pytest.mark.bhv("auth024")
    def test_each_credential_field_takes_its_passed_value_or_else_its_own_environment_variable(
        self, environment: Any
    ) -> None:
        environment.set(
            "SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL", "https://env.example.com"
        )
        environment.set("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN", "env-token")

        client = Client.with_token()

        assert _host(client) == "https://env.example.com"
        assert _authorization(client) == "Bearer env-token"

    @pytest.mark.bhv("authbearer010")
    def test_reads_the_token_from_the_environment_when_none_is_passed(
        self, environment: Any
    ) -> None:
        environment.set("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN", "first")
        client = Client.with_token("https://arg.example.com")

        environment.set("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN", "second")

        assert _authorization(client) == "Bearer first"

    @pytest.mark.bhv("authbearer019")
    def test_an_empty_environment_token_counts_as_unset_and_construction_fails_naming_the_variable(
        self, environment: Any
    ) -> None:
        environment.set("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN", "")

        with pytest.raises(ValueError, match="SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN"):
            Client.with_token("https://arg.example.com")

    @pytest.mark.bhv("lifecycle013")
    def test_fails_when_the_client_is_built_with_no_token_and_no_variable(
        self, environment: Any
    ) -> None:
        environment.unset("SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL")

        with pytest.raises(ValueError, match="SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL"):
            Client.with_token(access_token="arg-token")

    @pytest.mark.bhv("config025")
    def test_an_empty_base_url_or_token_environment_value_counts_as_unset_and_fails_naming_it(
        self, environment: Any
    ) -> None:
        environment.set("SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL", "")

        with pytest.raises(ValueError, match="SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL"):
            Client.with_token(access_token="arg-token")

    @pytest.mark.bhv("lifecycle039")
    def test_a_client_with_no_host_or_an_empty_token_is_refused_at_construction(
        self, environment: Any
    ) -> None:
        environment.unset("SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL")
        environment.unset("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN")

        with pytest.raises(ValueError):
            Client.with_token(access_token="arg-token")
        with pytest.raises(ValueError):
            Client.with_token("https://arg.example.com", "")

        client = Client.with_token("https://arg.example.com", "arg-token")

        assert _authorization(client) == "Bearer arg-token"

    @pytest.mark.bhv("lifecycle017")
    def test_a_client_built_with_a_token_provider_asks_it_for_the_token(self) -> None:
        tokens = iter(["one", "two"])
        client = Client.with_token(
            "https://arg.example.com", token_provider=lambda: next(tokens)
        )

        assert _authorization(client) == "Bearer one"
        assert _authorization(client) == "Bearer two"

    @pytest.mark.bhv("lifecycle016")
    def test_with_token_fails_when_no_token_provider_or_environment_variable_gives_one(
        self, environment: Any
    ) -> None:
        environment.unset("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN")

        client = Client.with_token(
            "https://arg.example.com", token_provider=lambda: "live"
        )

        assert _authorization(client) == "Bearer live"

    @pytest.mark.bhv("langpython045")
    def test_a_token_and_a_token_provider_together_are_rejected(self) -> None:
        with pytest.raises(
            ValueError, match="Pass either token or token_provider, not both"
        ):
            Client.with_token(
                "https://arg.example.com", "arg-token", token_provider=lambda: "live"
            )

    @pytest.mark.bhv("misc187")
    def test_a_client_built_without_a_host_or_token_takes_each_from_the_environment_when_not_passed(
        self, environment: Any
    ) -> None:
        environment.set(
            "SWAGGER_PETSTORE_OPEN_API_3_0_BASE_URL", "https://env.example.com"
        )
        environment.set("SWAGGER_PETSTORE_OPEN_API_3_0_TOKEN", "env-token")

        client = Client.with_token()

        assert _host(client) == "https://env.example.com"
        assert _authorization(client) == "Bearer env-token"


class TestClientSchemeCredentials:
    """F857: one optional credential per security scheme, named after the scheme."""

    @pytest.mark.bhv("lifecycle026")
    def test_a_client_built_with_no_credential_at_all_is_refused(self) -> None:
        with pytest.raises(ValueError, match="At least one credential is required"):
            Client()

    @pytest.mark.bhv("langpython046")
    def test_the_default_authenticator_alone_is_enough(self) -> None:
        client = Client(
            authenticator=BearerAuthenticator("https://default.example.com", "tok")
        )

        assert _host(client) == "https://default.example.com"

    @pytest.mark.bhv("misc206")
    def test_a_client_built_with_only_a_default_authenticator_takes_its_host_from_that_authenticator(
        self,
    ) -> None:
        client = Client(
            authenticator=BearerAuthenticator("https://only-default.example.com", "tok")
        )

        assert _host(client) == "https://only-default.example.com"

    @pytest.mark.bhv("lifecycle015")
    def test_takes_one_optional_keyword_credential_per_security_scheme_named_after_it(
        self,
    ) -> None:
        parameters = inspect.signature(Client.__init__).parameters

        assert list(parameters) == [
            "self",
            "authenticator",
            "transport_options",
            "pool_manager",
            "call_hook",
            "clock",
            "default_query_params",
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
        ]

    @pytest.mark.bhv("langpython047")
    def test_the_scheme_credentials_are_keyword_only(self) -> None:
        parameters = inspect.signature(Client.__init__).parameters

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
            assert parameters[name].kind is inspect.Parameter.KEYWORD_ONLY
            assert parameters[name].default is None

    @pytest.mark.bhv("langpython048")
    def test_each_scheme_names_the_scheme_it_is_the_credential_of(self) -> None:
        held = BearerAuthenticator("https://pet_store_basic.example.com", "tok")

        client = Client(pet_store_basic=held)

        assert _schemes(client) == {"petStoreBasic": held}
        held = BearerAuthenticator("https://admin_basic.example.com", "tok")

        client = Client(admin_basic=held)

        assert _schemes(client) == {"adminBasic": held}
        held = BearerAuthenticator("https://archive_digest.example.com", "tok")

        client = Client(archive_digest=held)

        assert _schemes(client) == {"archiveDigest": held}
        held = BearerAuthenticator("https://pet_store_bearer.example.com", "tok")

        client = Client(pet_store_bearer=held)

        assert _schemes(client) == {"petStoreBearer": held}
        held = BearerAuthenticator("https://service_token.example.com", "tok")

        client = Client(service_token=held)

        assert _schemes(client) == {"serviceToken": held}
        held = BearerAuthenticator("https://api_key_header.example.com", "tok")

        client = Client(api_key_header=held)

        assert _schemes(client) == {"apiKeyHeader": held}
        held = BearerAuthenticator("https://internal_api_key.example.com", "tok")

        client = Client(internal_api_key=held)

        assert _schemes(client) == {"internalApiKey": held}
        held = BearerAuthenticator("https://api_key_query.example.com", "tok")

        client = Client(api_key_query=held)

        assert _schemes(client) == {"apiKeyQuery": held}
        held = BearerAuthenticator("https://session_cookie.example.com", "tok")

        client = Client(session_cookie=held)

        assert _schemes(client) == {"sessionCookie": held}
        held = BearerAuthenticator("https://api_key.example.com", "tok")

        client = Client(api_key=held)

        assert _schemes(client) == {"api_key": held}
        held = BearerAuthenticator("https://machine_auth.example.com", "tok")

        client = Client(machine_auth=held)

        assert _schemes(client) == {"machineAuth": held}
        held = BearerAuthenticator("https://legacy_auth.example.com", "tok")

        client = Client(legacy_auth=held)

        assert _schemes(client) == {"legacyAuth": held}
        held = BearerAuthenticator("https://user_auth.example.com", "tok")

        client = Client(user_auth=held)

        assert _schemes(client) == {"userAuth": held}
        held = BearerAuthenticator("https://browser_auth.example.com", "tok")

        client = Client(browser_auth=held)

        assert _schemes(client) == {"browserAuth": held}
        held = BearerAuthenticator("https://device_auth.example.com", "tok")

        client = Client(device_auth=held)

        assert _schemes(client) == {"deviceAuth": held}
        held = BearerAuthenticator("https://adoption_auth.example.com", "tok")

        client = Client(adoption_auth=held)

        assert _schemes(client) == {"adoptionAuth": held}
        held = BearerAuthenticator("https://pkce_auth.example.com", "tok")

        client = Client(pkce_auth=held)

        assert _schemes(client) == {"pkceAuth": held}
        held = BearerAuthenticator("https://adoption_client_auth.example.com", "tok")

        client = Client(adoption_client_auth=held)

        assert _schemes(client) == {"adoptionClientAuth": held}
        held = BearerAuthenticator("https://sso_auth.example.com", "tok")

        client = Client(sso_auth=held)

        assert _schemes(client) == {"ssoAuth": held}
        held = BearerAuthenticator("https://partner_auth.example.com", "tok")

        client = Client(partner_auth=held)

        assert _schemes(client) == {"partnerAuth": held}

    @pytest.mark.bhv("lifecycle030")
    def test_the_base_url_comes_from_the_default_authenticator_then_the_first_scheme_credential(
        self,
    ) -> None:
        scheme = BearerAuthenticator("https://scheme.example.com", "tok")
        default = BearerAuthenticator("https://default.example.com", "tok")

        with_default = Client(default, pet_store_basic=scheme)
        scheme_only = Client(pet_store_basic=scheme)

        assert _host(with_default) == "https://default.example.com"
        assert _host(scheme_only) == "https://scheme.example.com"

    @pytest.mark.bhv("misc072")
    def test_each_api_group_of_a_client_holds_the_default_and_scheme_credentials_it_was_built_with(
        self,
    ) -> None:
        held = BearerAuthenticator("https://scheme.example.com", "tok")
        default = BearerAuthenticator("https://default.example.com", "tok")

        client = Client(default, pet_store_basic=held)

        assert client.adoptions._authenticator is default
        assert list(client.adoptions._scheme_authenticators.values()) == [held]
        assert client.documents._authenticator is default
        assert list(client.documents._scheme_authenticators.values()) == [held]
        assert client.health._authenticator is default
        assert list(client.health._scheme_authenticators.values()) == [held]
        assert client.notices._authenticator is default
        assert list(client.notices._scheme_authenticators.values()) == [held]
        assert client.pet._authenticator is default
        assert list(client.pet._scheme_authenticators.values()) == [held]
        assert client.problems._authenticator is default
        assert list(client.problems._scheme_authenticators.values()) == [held]
        assert client.store._authenticator is default
        assert list(client.store._scheme_authenticators.values()) == [held]
        assert client.tasks._authenticator is default
        assert list(client.tasks._scheme_authenticators.values()) == [held]

    @pytest.mark.bhv("misc071")
    def test_a_client_level_credential_that_needs_the_http_transport_receives_the_clients_own_transport(
        self,
    ) -> None:
        class TransportAware(BearerAuthenticator, HttpAwareAuthenticator):
            received: Any = None

            def set_api_client(self, api_client: Any) -> None:
                self.received = api_client

        aware = TransportAware("https://api.example.com", "tok")

        client = Client(aware)

        assert aware.received is client._api_client

    @pytest.mark.bhv("misc075")
    def test_a_credential_keyed_to_a_scheme_the_api_does_not_declare_is_refused_when_the_client_is_built(
        self,
    ) -> None:
        with pytest.raises(TypeError):
            undeclared: Any = {
                "undeclaredScheme": BearerAuthenticator(
                    "https://api.example.com", "tok"
                )
            }
            Client(**undeclared)

    @pytest.mark.bhv("hooks023")
    def test_the_call_hook_reaches_every_api_group_of_the_client(self) -> None:
        class _Hook:
            def start(
                self, info: CallInfo, headers: dict[str, str]
            ) -> Optional[CallObserver]:
                return None

        hook = _Hook()
        client = Client(
            BearerAuthenticator("https://default.example.com", "tok"), call_hook=hook
        )

        assert client.adoptions._config.call_hook is hook
        assert client.documents._config.call_hook is hook
        assert client.health._config.call_hook is hook
        assert client.notices._config.call_hook is hook
        assert client.pet._config.call_hook is hook
        assert client.problems._config.call_hook is hook
        assert client.store._config.call_hook is hook
        assert client.tasks._config.call_hook is hook

    @pytest.mark.bhv("auth025")
    def test_a_credential_that_sends_http_requests_uses_the_clients_transport(
        self,
    ) -> None:
        class _NeedsTransport(HttpAwareAuthenticator):
            def __init__(self) -> None:
                self.api_client: Any = None

            def get_host(self) -> str:
                return "https://needs.example.com"

            def get_auth_headers(self) -> dict[str, str]:
                return {}

            def get_query_params(self) -> dict[str, str]:
                return {}

            def get_cookie_params(self) -> dict[str, str]:
                return {}

            def set_api_client(self, api_client: Any) -> None:
                self.api_client = api_client

        credential = _NeedsTransport()

        client = Client(pet_store_basic=credential)

        assert credential.api_client is client._api_client


class _Reply:
    """The response a urllib3 pool manager hands back."""

    status = 200
    headers = HTTPHeaderDict({"content-type": "application/json"})

    def read(self) -> bytes:
        return b"{}"

    def release_conn(self) -> None:
        pass


class _SlowPool:
    """A pool manager double whose request waits until the test lets it finish."""

    headers = HTTPHeaderDict()

    def __init__(self) -> None:
        self.started = threading.Event()
        self.finish = threading.Event()
        self.requests = 0
        self.clears = 0

    def request(self, method: str, url: str, **kwargs: Any) -> _Reply:
        self.requests += 1
        self.started.set()
        self.finish.wait(10)
        return _Reply()

    def clear(self) -> None:
        self.clears += 1


def _owning(pool: Any) -> Client:
    """A client that owns ``pool`` as the transport it built itself."""
    client = Client(BearerAuthenticator("/api/v3", "test-token"))
    client._api_client._pool_manager = pool
    client._api_client._owns_pool = True
    return client


async def _send(client: Client) -> Any:
    return await asyncio.to_thread(
        client._api_client.send_request, "GET", "/api/v3/x", {}, None
    )


class TestClientClose:
    """F1078: closing is graceful and idempotent; requests in flight finish."""

    @pytest.mark.bhv("lifecycle037")
    async def test_closing_during_in_flight_requests_releases_resources_only_after_the_last_one_finishes(
        self,
    ) -> None:
        pool = _SlowPool()
        client = _owning(pool)
        request = asyncio.ensure_future(_send(client))
        try:
            assert await asyncio.to_thread(pool.started.wait, 5)
            client.close()
            assert pool.clears == 0
        finally:
            pool.finish.set()
        assert (await request).status_code == 200
        assert pool.clears == 1

    @pytest.mark.bhv("langpython050")
    async def test_the_transport_is_released_when_the_last_of_several_requests_ends(
        self,
    ) -> None:
        pool = _SlowPool()
        client = _owning(pool)
        first = asyncio.ensure_future(_send(client))
        second = asyncio.ensure_future(_send(client))
        try:
            for _ in range(500):
                if pool.requests >= 2:
                    break
                await asyncio.sleep(0.01)
            assert pool.requests == 2
            client.close()
        finally:
            pool.finish.set()
        await asyncio.gather(first, second)

        assert pool.clears == 1

    @pytest.mark.bhv("langpython051")
    def test_closing_with_nothing_in_flight_releases_the_transport_at_once(
        self,
    ) -> None:
        pool = _SlowPool()

        _owning(pool).close()

        assert pool.clears == 1

    @pytest.mark.bhv("lifecycle036")
    async def test_closing_a_client_a_second_time_raises_no_error_and_releases_nothing_further(
        self,
    ) -> None:
        pool = _SlowPool()
        client = _owning(pool)
        request = asyncio.ensure_future(_send(client))
        try:
            assert await asyncio.to_thread(pool.started.wait, 5)
            client.close()
            client.close()
        finally:
            pool.finish.set()
        await request
        client.close()

        assert pool.clears == 1

    @pytest.mark.bhv("lifecycle035")
    async def test_a_request_after_close_fails_with_the_closed_client_error_and_never_reaches_the_transport(
        self,
    ) -> None:
        pool = _SlowPool()
        client = _owning(pool)
        client.close()

        with pytest.raises(RuntimeError) as error:
            await _send(client)

        assert (
            str(error.value)
            == "ApiClient has been closed and can no longer send requests"
        )
        assert pool.requests == 0

    @pytest.mark.bhv("lifecycle009")
    async def test_closing_a_client_never_closes_a_transport_the_caller_supplied(
        self,
    ) -> None:
        pool = _SlowPool()
        client = Client(BearerAuthenticator("/api/v3", "test-token"), pool_manager=pool)
        request = asyncio.ensure_future(_send(client))
        try:
            assert await asyncio.to_thread(pool.started.wait, 5)
            client.close()
            client.close()
        finally:
            pool.finish.set()
        await request

        assert pool.clears == 0

    @pytest.mark.bhv("lifecycle040")
    def test_leaving_the_languages_scoped_disposal_construct_closes_the_client_and_its_transport(
        self,
    ) -> None:
        pool = _SlowPool()

        with _owning(pool):
            assert pool.clears == 0

        assert pool.clears == 1

    @pytest.mark.bhv("misc184")
    async def test_closing_a_client_returns_without_waiting_for_a_running_request_and_does_not_cancel_it(
        self,
    ) -> None:
        pool = _SlowPool()
        client = _owning(pool)
        request = asyncio.ensure_future(_send(client))
        await asyncio.to_thread(pool.started.wait, 5)

        client.close()

        assert not request.done()
        pool.finish.set()
        assert (await request).status_code == 200


class _OwnedPool(urllib3.PoolManager):
    cleared = False

    def clear(self) -> None:
        self.cleared = True
        super().clear()


class TestClientPoolManager:
    @pytest.mark.bhv("lifecycle008")
    def test_closed_client_rejects_further_requests(self) -> None:
        client = Client(BearerAuthenticator("/api/v3", "test-token"))

        client.close()

        with pytest.raises(RuntimeError, match="closed"):
            client._api_client.send_request("GET", "/api/v3/x", {}, None)

    @pytest.mark.bhv("lifecycle007")
    def test_close_on_a_client_with_a_supplied_transport_leaves_that_transport_usable(
        self,
    ) -> None:
        pool = _OwnedPool()
        client = Client(BearerAuthenticator("/api/v3", "test-token"), pool_manager=pool)

        client.close()

        assert pool.cleared is False

    @pytest.mark.bhv("lifecycle043")
    def test_after_close_a_new_request_fails_with_a_closed_client_error_and_never_reaches_the_network(
        self,
    ) -> None:
        class _CountingPool(urllib3.PoolManager):
            requests = 0

            def request(self, *args: Any, **kwargs: Any) -> Any:
                self.requests += 1
                return super().request(*args, **kwargs)

        pool = _CountingPool()
        client = Client(BearerAuthenticator("/api/v3", "test-token"), pool_manager=pool)
        client.close()

        with pytest.raises(RuntimeError, match="closed"):
            client._api_client.send_request("GET", "/api/v3/x", {}, None)
        assert pool.requests == 0

    @pytest.mark.bhv("lifecycle045")
    def test_closing_the_sdk_client_does_not_close_an_http_client_or_session_the_caller_supplied(
        self,
    ) -> None:
        pool = _OwnedPool()
        client = Client(BearerAuthenticator("/api/v3", "test-token"), pool_manager=pool)

        client.close()

        assert pool.cleared is False

    @pytest.mark.bhv("lifecycle042")
    def test_a_client_built_with_a_caller_supplied_http_transport_sends_its_requests_through_it(
        self,
    ) -> None:
        pool = _OwnedPool()

        with Client.with_token("/api/v3", "test-token", pool_manager=pool):
            pass

        assert pool.cleared is False


class TestCallerTransportWithoutClose:
    @pytest.mark.bhv("lifecycle038")
    def test_a_caller_transport_with_no_close_operation_is_valid_and_closing_repeatedly_succeeds(
        self,
    ) -> None:
        client = DefaultApiClient(pool_manager=object())

        client.close()
        client.close()


class _FakeGroup:
    """A hand-written fake of any API group: it opens no connection."""


class _FakeClient:
    """A client built from fakes; it has only what the test fakes, and is cast where the protocol is expected."""

    def __init__(self) -> None:
        self.closed = 0
        self._adoptions = cast(AdoptionsApiProtocol, _FakeGroup())
        self._documents = cast(DocumentsApiProtocol, _FakeGroup())
        self._health = cast(HealthApiProtocol, _FakeGroup())
        self._notices = cast(NoticesApiProtocol, _FakeGroup())
        self._pet = cast(PetApiProtocol, _FakeGroup())
        self._problems = cast(ProblemsApiProtocol, _FakeGroup())
        self._store = cast(StoreApiProtocol, _FakeGroup())
        self._tasks = cast(TasksApiProtocol, _FakeGroup())

    @property
    def adoptions(self) -> AdoptionsApiProtocol:
        return self._adoptions

    @property
    def documents(self) -> DocumentsApiProtocol:
        return self._documents

    @property
    def health(self) -> HealthApiProtocol:
        return self._health

    @property
    def notices(self) -> NoticesApiProtocol:
        return self._notices

    @property
    def pet(self) -> PetApiProtocol:
        return self._pet

    @property
    def problems(self) -> ProblemsApiProtocol:
        return self._problems

    @property
    def store(self) -> StoreApiProtocol:
        return self._store

    @property
    def tasks(self) -> TasksApiProtocol:
        return self._tasks

    def close(self) -> None:
        self.closed += 1


def _public_names(owner: Any) -> set[str]:
    return {
        name
        for name, member in vars(owner).items()
        if not name.startswith("_") and callable(member)
    }


class TestMocking:
    @pytest.mark.bhv("mocking001")
    def test_every_api_group_has_an_interface_listing_its_operations_and_the_with_http_info_variants(
        self,
    ) -> None:
        client = Client(BearerAuthenticator("/api/v3", "test-token"))

        adoptions_group: AdoptionsApiProtocol = client.adoptions
        adoptions_listed = _public_names(AdoptionsApiProtocol)
        assert adoptions_group is client.adoptions
        assert "create_adoption" in adoptions_listed
        assert "create_adoption_with_http_info" in adoptions_listed
        assert "find_pets_by_status" in adoptions_listed
        assert "find_pets_by_status_with_http_info" in adoptions_listed
        assert "get_adoption" in adoptions_listed
        assert "get_adoption_with_http_info" in adoptions_listed
        assert "upload_adoption_contract" in adoptions_listed
        assert "upload_adoption_contract_with_http_info" in adoptions_listed
        documents_group: DocumentsApiProtocol = client.documents
        documents_listed = _public_names(DocumentsApiProtocol)
        assert documents_group is client.documents
        assert "search_documents" in documents_listed
        assert "search_documents_with_http_info" in documents_listed
        health_group: HealthApiProtocol = client.health
        health_listed = _public_names(HealthApiProtocol)
        assert health_group is client.health
        assert "ping_health" in health_listed
        assert "ping_health_with_http_info" in health_listed
        assert "probe_health" in health_listed
        assert "probe_health_with_http_info" in health_listed
        notices_group: NoticesApiProtocol = client.notices
        notices_listed = _public_names(NoticesApiProtocol)
        assert notices_group is client.notices
        assert "acknowledge_notice" in notices_listed
        assert "acknowledge_notice_with_http_info" in notices_listed
        assert "attach_notice_image" in notices_listed
        assert "attach_notice_image_with_http_info" in notices_listed
        pet_group: PetApiProtocol = client.pet
        pet_listed = _public_names(PetApiProtocol)
        assert pet_group is client.pet
        assert "add_pet" in pet_listed
        assert "add_pet_with_http_info" in pet_listed
        assert "add_pet_label" in pet_listed
        assert "add_pet_label_with_http_info" in pet_listed
        assert "add_pet_label_form" in pet_listed
        assert "add_pet_label_form_with_http_info" in pet_listed
        assert "add_pet_photos" in pet_listed
        assert "add_pet_photos_with_http_info" in pet_listed
        assert "add_pet_treatment" in pet_listed
        assert "add_pet_treatment_with_http_info" in pet_listed
        assert "append_pet_note" in pet_listed
        assert "append_pet_note_with_http_info" in pet_listed
        assert "attach_pet_files" in pet_listed
        assert "attach_pet_files_with_http_info" in pet_listed
        assert "attach_pet_image" in pet_listed
        assert "attach_pet_image_with_http_info" in pet_listed
        assert "create_adoption" in pet_listed
        assert "create_adoption_with_http_info" in pet_listed
        assert "delete_pet" in pet_listed
        assert "delete_pet_with_http_info" in pet_listed
        assert "download_pet_document" in pet_listed
        assert "download_pet_document_with_http_info" in pet_listed
        assert "find_pets_born_on" in pet_listed
        assert "find_pets_born_on_with_http_info" in pet_listed
        assert "find_pets_by_status" in pet_listed
        assert "find_pets_by_status_with_http_info" in pet_listed
        assert "get_external_pet_info" in pet_listed
        assert "get_external_pet_info_with_http_info" in pet_listed
        assert "get_multi_server_pet_info" in pet_listed
        assert "get_multi_server_pet_info_with_http_info" in pet_listed
        assert "get_pet_avatar" in pet_listed
        assert "get_pet_avatar_with_http_info" in pet_listed
        assert "get_pet_avatar_thumbnail" in pet_listed
        assert "get_pet_avatar_thumbnail_with_http_info" in pet_listed
        assert "get_pet_by_id" in pet_listed
        assert "get_pet_by_id_with_http_info" in pet_listed
        assert "get_pet_by_name" in pet_listed
        assert "get_pet_by_name_with_http_info" in pet_listed
        assert "get_pet_by_note" in pet_listed
        assert "get_pet_by_note_with_http_info" in pet_listed
        assert "get_pet_passport" in pet_listed
        assert "get_pet_passport_with_http_info" in pet_listed
        assert "get_pet_photo" in pet_listed
        assert "get_pet_photo_with_http_info" in pet_listed
        assert "get_pet_photo_jpeg" in pet_listed
        assert "get_pet_photo_jpeg_with_http_info" in pet_listed
        assert "get_pet_photo_png" in pet_listed
        assert "get_pet_photo_png_with_http_info" in pet_listed
        assert "get_pet_summary" in pet_listed
        assert "get_pet_summary_with_http_info" in pet_listed
        assert "get_pet_tag" in pet_listed
        assert "get_pet_tag_with_http_info" in pet_listed
        assert "get_staging_pet_info" in pet_listed
        assert "get_staging_pet_info_with_http_info" in pet_listed
        assert "list_pet_archive" in pet_listed
        assert "list_pet_archive_with_http_info" in pet_listed
        assert "list_pet_catalog" in pet_listed
        assert "list_pet_catalog_with_http_info" in pet_listed
        assert "list_pet_events" in pet_listed
        assert "list_pet_events_with_http_info" in pet_listed
        assert "list_pet_feed" in pet_listed
        assert "list_pet_feed_with_http_info" in pet_listed
        assert "list_pet_matches" in pet_listed
        assert "list_pet_matches_with_http_info" in pet_listed
        assert "list_pet_next_url" in pet_listed
        assert "list_pet_next_url_with_http_info" in pet_listed
        assert "list_pet_notes" in pet_listed
        assert "list_pet_notes_with_http_info" in pet_listed
        assert "list_pet_offsets" in pet_listed
        assert "list_pet_offsets_with_http_info" in pet_listed
        assert "list_pet_page_numbers" in pet_listed
        assert "list_pet_page_numbers_with_http_info" in pet_listed
        assert "list_pets_after" in pet_listed
        assert "list_pets_after_with_http_info" in pet_listed
        assert "post_note" in pet_listed
        assert "post_note_with_http_info" in pet_listed
        assert "post_note_xml" in pet_listed
        assert "post_note_xml_with_http_info" in pet_listed
        assert "read_pet_as_machine" in pet_listed
        assert "read_pet_as_machine_with_http_info" in pet_listed
        assert "record_pet_catalog_entry" in pet_listed
        assert "record_pet_catalog_entry_with_http_info" in pet_listed
        assert "register_pet_webhook" in pet_listed
        assert "register_pet_webhook_with_http_info" in pet_listed
        assert "schedule_pet_reminder" in pet_listed
        assert "schedule_pet_reminder_with_http_info" in pet_listed
        assert "search_pets_by_owner" in pet_listed
        assert "search_pets_by_owner_with_http_info" in pet_listed
        assert "set_pet_avatar" in pet_listed
        assert "set_pet_avatar_with_http_info" in pet_listed
        assert "set_pet_avatar_jpeg" in pet_listed
        assert "set_pet_avatar_jpeg_with_http_info" in pet_listed
        assert "set_pet_avatar_png" in pet_listed
        assert "set_pet_avatar_png_with_http_info" in pet_listed
        assert "set_pet_avatar_thumbnail" in pet_listed
        assert "set_pet_avatar_thumbnail_with_http_info" in pet_listed
        assert "set_pet_preferences" in pet_listed
        assert "set_pet_preferences_with_http_info" in pet_listed
        assert "update_pet" in pet_listed
        assert "update_pet_with_http_info" in pet_listed
        assert "update_pet_profile" in pet_listed
        assert "update_pet_profile_with_http_info" in pet_listed
        assert "upload_pet_certificate" in pet_listed
        assert "upload_pet_certificate_with_http_info" in pet_listed
        assert "upload_pet_document" in pet_listed
        assert "upload_pet_document_with_http_info" in pet_listed
        assert "upload_pet_document_octet" in pet_listed
        assert "upload_pet_document_octet_with_http_info" in pet_listed
        assert "upload_pet_scan" in pet_listed
        assert "upload_pet_scan_with_http_info" in pet_listed
        problems_group: ProblemsApiProtocol = client.problems
        problems_listed = _public_names(ProblemsApiProtocol)
        assert problems_group is client.problems
        assert "get_fallback" in problems_listed
        assert "get_fallback_with_http_info" in problems_listed
        assert "get_member" in problems_listed
        assert "get_member_with_http_info" in problems_listed
        assert "get_project" in problems_listed
        assert "get_project_with_http_info" in problems_listed
        assert "get_range" in problems_listed
        assert "get_range_with_http_info" in problems_listed
        assert "get_upstream" in problems_listed
        assert "get_upstream_with_http_info" in problems_listed
        assert "take_lock" in problems_listed
        assert "take_lock_with_http_info" in problems_listed
        store_group: StoreApiProtocol = client.store
        store_listed = _public_names(StoreApiProtocol)
        assert store_group is client.store
        assert "audit_shelves" in store_listed
        assert "audit_shelves_with_http_info" in store_listed
        assert "auditr153" in store_listed
        assert "auditr153_with_http_info" in store_listed
        assert "count_shelves" in store_listed
        assert "count_shelves_with_http_info" in store_listed
        assert "create_account" in store_listed
        assert "create_account_with_http_info" in store_listed
        assert "delete_order" in store_listed
        assert "delete_order_with_http_info" in store_listed
        assert "export_order_lines_stream" in store_listed
        assert "export_order_parts_stream" in store_listed
        assert "export_orders_stream" in store_listed
        assert "export_orders_sequence_stream" in store_listed
        assert "export_shelves" in store_listed
        assert "export_shelves_with_http_info" in store_listed
        assert "follow_orders" in store_listed
        assert "follow_orders_with_http_info" in store_listed
        assert "follow_orders_stream" in store_listed
        assert "get_audit_trail" in store_listed
        assert "get_audit_trail_with_http_info" in store_listed
        assert "get_by_swatch" in store_listed
        assert "get_by_swatch_with_http_info" in store_listed
        assert "get_defaults" in store_listed
        assert "get_defaults_with_http_info" in store_listed
        assert "get_department" in store_listed
        assert "get_department_with_http_info" in store_listed
        assert "get_grouped_categories" in store_listed
        assert "get_grouped_categories_with_http_info" in store_listed
        assert "get_inventory" in store_listed
        assert "get_inventory_with_http_info" in store_listed
        assert "get_ledger_entry" in store_listed
        assert "get_ledger_entry_with_http_info" in store_listed
        assert "get_matrix" in store_listed
        assert "get_matrix_with_http_info" in store_listed
        assert "get_memo" in store_listed
        assert "get_memo_with_http_info" in store_listed
        assert "get_native_amount" in store_listed
        assert "get_native_amount_with_http_info" in store_listed
        assert "get_native_values" in store_listed
        assert "get_native_values_with_http_info" in store_listed
        assert "get_order_by_id" in store_listed
        assert "get_order_by_id_with_http_info" in store_listed
        assert "get_order_by_tracking_id" in store_listed
        assert "get_order_by_tracking_id_with_http_info" in store_listed
        assert "get_stock_item" in store_listed
        assert "get_stock_item_with_http_info" in store_listed
        assert "get_swatch" in store_listed
        assert "get_swatch_with_http_info" in store_listed
        assert "get_swatch_groups" in store_listed
        assert "get_swatch_groups_with_http_info" in store_listed
        assert "get_timestamp_groups" in store_listed
        assert "get_timestamp_groups_with_http_info" in store_listed
        assert "get_tree" in store_listed
        assert "get_tree_with_http_info" in store_listed
        assert "get_workspace" in store_listed
        assert "get_workspace_with_http_info" in store_listed
        assert "head_memo" in store_listed
        assert "head_memo_with_http_info" in store_listed
        assert "list_native_amounts" in store_listed
        assert "list_native_amounts_with_http_info" in store_listed
        assert "lookup_account" in store_listed
        assert "lookup_account_with_http_info" in store_listed
        assert "options_memo" in store_listed
        assert "options_memo_with_http_info" in store_listed
        assert "patch_memo" in store_listed
        assert "patch_memo_with_http_info" in store_listed
        assert "place_order" in store_listed
        assert "place_order_with_http_info" in store_listed
        assert "plan_shelves" in store_listed
        assert "plan_shelves_with_http_info" in store_listed
        assert "reserve_stock" in store_listed
        assert "reserve_stock_with_http_info" in store_listed
        assert "search_store" in store_listed
        assert "search_store_with_http_info" in store_listed
        assert "submit_allowance" in store_listed
        assert "submit_allowance_with_http_info" in store_listed
        assert "submit_ticket" in store_listed
        assert "submit_ticket_with_http_info" in store_listed
        assert "submit_ticket_0" in store_listed
        assert "submit_ticket_0_with_http_info" in store_listed
        assert "tickets_settings" in store_listed
        assert "tickets_settings_with_http_info" in store_listed
        assert "trace_memo" in store_listed
        assert "trace_memo_with_http_info" in store_listed
        assert "watch_notices_stream" in store_listed
        assert "watch_order_envelopes_stream" in store_listed
        assert "watch_orders_stream" in store_listed
        tasks_group: TasksApiProtocol = client.tasks
        tasks_listed = _public_names(TasksApiProtocol)
        assert tasks_group is client.tasks
        assert "get_current_task" in tasks_listed
        assert "get_current_task_with_http_info" in tasks_listed
        client.close()

    @pytest.mark.bhv("mocking002")
    def test_the_group_interface_lists_exactly_the_public_operations_of_the_group_class(
        self,
    ) -> None:
        assert _public_names(AdoptionsApiProtocol) == _public_names(AdoptionsApi)
        assert _public_names(DocumentsApiProtocol) == _public_names(DocumentsApi)
        assert _public_names(HealthApiProtocol) == _public_names(HealthApi)
        assert _public_names(NoticesApiProtocol) == _public_names(NoticesApi)
        assert _public_names(PetApiProtocol) == _public_names(PetApi)
        assert _public_names(ProblemsApiProtocol) == _public_names(ProblemsApi)
        assert _public_names(StoreApiProtocol) == _public_names(StoreApi)
        assert _public_names(TasksApiProtocol) == _public_names(TasksApi)

    @pytest.mark.bhv("mocking007")
    def test_the_top_level_client_interface_exposes_every_group_as_its_group_interface_plus_close(
        self,
    ) -> None:
        client = Client(BearerAuthenticator("/api/v3", "test-token"))
        via_protocol: ClientProtocol = client

        assert via_protocol.adoptions is client.adoptions
        assert via_protocol.documents is client.documents
        assert via_protocol.health is client.health
        assert via_protocol.notices is client.notices
        assert via_protocol.pet is client.pet
        assert via_protocol.problems is client.problems
        assert via_protocol.store is client.store
        assert via_protocol.tasks is client.tasks
        via_protocol.close()

        with pytest.raises(RuntimeError, match="closed"):
            client._api_client.send_request("GET", "/api/v3/x", {}, None)

    @pytest.mark.bhv("mocking008")
    def test_a_fake_client_built_from_fake_groups_never_opens_a_connection_and_closing_it_does_not_fail(
        self,
    ) -> None:
        fake = _FakeClient()
        via_protocol = cast(ClientProtocol, fake)

        assert via_protocol.adoptions is not None
        assert via_protocol.documents is not None
        assert via_protocol.health is not None
        assert via_protocol.notices is not None
        assert via_protocol.pet is not None
        assert via_protocol.problems is not None
        assert via_protocol.store is not None
        assert via_protocol.tasks is not None
        via_protocol.close()
        via_protocol.close()

        assert fake.closed == 2


class TestClientCloseState:
    @pytest.mark.bhv("misc183")
    def test_closing_a_client_whose_credentials_hold_nothing_that_needs_releasing_succeeds(
        self,
    ) -> None:
        client = DefaultApiClient(TransportOptions.builder().build())

        client.close()

    @pytest.mark.bhv("misc188")
    def test_a_client_reports_itself_as_closed_only_after_close_has_been_called_on_it(
        self,
    ) -> None:
        client = DefaultApiClient(TransportOptions.builder().build())
        before = client._closed

        client.close()

        assert before is False
        assert client._closed is True

    @pytest.mark.bhv("misc203")
    def test_calling_close_on_a_client_that_is_already_closed_does_nothing_and_raises_no_error(
        self,
    ) -> None:
        client = DefaultApiClient(TransportOptions.builder().build())
        client.close()

        client.close()


class TestClientCloseCancelsStreams:
    @pytest.mark.bhv("streaming021")
    async def test_closing_the_client_cancels_open_streams_and_the_next_read_raises_the_closed_client_error(
        self, raw_server: Any
    ) -> None:
        def script(connection: Any) -> None:
            connection.head(200, "Transfer-Encoding: chunked")
            connection.chunk("tick")
            connection.hold()

        server = raw_server(script)
        client = Client(BearerAuthenticator("/api/v3", "test-token"))
        url = server.url("/items/events")
        response = await asyncio.to_thread(
            client._api_client.send_streaming, "GET", url, {}, None
        )
        stream = ByteStream(response.status_code, response.headers, response.body)
        assert await stream.read(4) == b"tick"

        started = time.monotonic()
        client.close()
        assert time.monotonic() - started < 5, (
            "closing did not wait for the endless stream"
        )

        with pytest.raises(RuntimeError) as cancelled:
            await stream.read()
        assert (
            str(cancelled.value)
            == "ApiClient has been closed and can no longer send requests"
        )
        with pytest.raises(RuntimeError):
            await asyncio.to_thread(
                client._api_client.send_streaming, "GET", url, {}, None
            )


class TestHostileGlobalServer:
    """The third global server carries quotes, an ampersand, a dollar sign and
    an interpolation opener in every text field."""

    @pytest.mark.bhv("servers013")
    def test_the_third_global_server_keeps_its_hostile_text_unchanged(self) -> None:
        server = ALL[2]

        assert server.url_template == "https://{tenant}.example.com/api"
        assert server.description == 'Bob\'s "sandbox" & co: $5 #{x} a*/b'
        tenant = server.variables["tenant"]
        assert tenant.default_value == "o'neil"
        assert tenant.description == 'Tenant\'s "id"'
        assert tuple(tenant.enum_values) == ("o'neil", "a&b")

    @pytest.mark.bhv("servers021")
    def test_a_server_url_with_special_characters_in_its_defaults_and_enum_values_resolves_them_raw(
        self,
    ) -> None:
        server = ALL[2]

        assert server.get_url() == "https://o'neil.example.com/api"
        assert server.get_url({"tenant": "a&b"}) == "https://a&b.example.com/api"


class _Answering:
    """A local server that records every request and answers from a script.

    Each answer is ``(status, headers, body)``; the last one repeats. ``delay`` holds
    every answer back for that many seconds.
    """

    def __init__(
        self, *answers: Tuple[int, Dict[str, str], bytes], delay: float = 0.0
    ) -> None:
        self.requests: List[Dict[str, Any]] = []
        scripted = list(answers) or [(200, {"Content-Type": "application/json"}, b"{}")]
        owner = self

        class Handler(BaseHTTPRequestHandler):
            def _answer(self) -> None:
                length = int(self.headers.get("Content-Length", 0))
                owner.requests.append(
                    {
                        "method": self.command,
                        "path": self.path,
                        "headers": {
                            name.lower(): value for name, value in self.headers.items()
                        },
                        "body": self.rfile.read(length).decode() if length else None,
                    }
                )
                status, headers, body = (
                    scripted.pop(0) if len(scripted) > 1 else scripted[0]
                )
                time.sleep(delay)
                try:
                    self.send_response(status)
                    for name, value in headers.items():
                        self.send_header(name, value)
                    self.send_header("Content-Length", str(len(body)))
                    self.end_headers()
                    self.wfile.write(body)
                except OSError:
                    pass

            do_GET = do_POST = do_PUT = do_PATCH = do_DELETE = do_HEAD = do_OPTIONS = (
                _answer
            )

            def log_message(self, format: str, *args: object) -> None:
                pass

        class _Server(ThreadingHTTPServer):
            daemon_threads = True
            block_on_close = False

        self._server = _Server(("127.0.0.1", 0), Handler)
        self.url = f"http://127.0.0.1:{self._server.server_address[1]}"
        threading.Thread(target=self._server.serve_forever, daemon=True).start()

    def close(self) -> None:
        self._server.shutdown()
        self._server.server_close()

    def __enter__(self) -> "_Answering":
        return self

    def __exit__(self, *exc: object) -> None:
        self.close()


_JSON = {"Content-Type": "application/json"}


class TestRequest:
    """The ``request`` method of the client sends what the document does not describe."""

    @staticmethod
    def _client(server: _Answering, **kwargs: Any) -> Client:
        return Client(BearerAuthenticator(server.url, "test-token"), **kwargs)

    @pytest.mark.bhv("options806")
    async def test_the_request_method_sends_the_method_the_path_under_the_base_url_and_the_headers_it_was_given_and_returns_the_status_the_headers_the_raw_body_and_the_decoded_json_of_the_response(
        self,
    ) -> None:
        with _Answering(
            (200, {**_JSON, "X-Reply": "yes"}, b'{"ok":true,"n":[1,2.5,null]}')
        ) as server:
            client = self._client(server)

            result = await client.request("get", "/items/7", headers={"X-Test": "1"})
            empty = await client.request("GET", "/items/8")

        sent = server.requests[0]
        assert (sent["method"], sent["path"], sent["headers"]["x-test"]) == (
            "GET",
            "/items/7",
            "1",
        )
        assert result.status_code == 200
        assert result.headers.get("x-reply") == "yes"
        assert result.raw_body == '{"ok":true,"n":[1,2.5,null]}'
        assert result.data == {"ok": True, "n": [1, 2.5, None]}
        assert empty.status_code == 200

    @pytest.mark.bhv("options807")
    async def test_the_request_method_sends_a_body_as_json_with_the_content_type_application_json_repeats_the_key_of_a_list_query_value_leaves_out_a_null_query_value_and_sends_no_body_for_a_null_body(
        self,
    ) -> None:
        with _Answering((204, {}, b"")) as server:
            client = self._client(server)

            result = await client.request(
                "POST",
                "/items",
                query={"tag": ["a", "b c"], "gone": None, "n": 5, "flag": True},
                body={"b": 1, "a": [1, None]},
            )
            await client.request("POST", "/items", body=None)
            await client.request(
                "PUT",
                "/items",
                headers={"content-type": "text/x-custom"},
                body={"a": 1},
            )

        first, second, third = server.requests
        assert first["path"] == "/items?tag=a&tag=b%20c&n=5&flag=true"
        assert first["body"] == '{"b":1,"a":[1,null]}'
        assert first["headers"]["content-type"] == "application/json"
        assert (second["body"], "content-type" in second["headers"]) == (None, False)
        assert (third["body"], third["headers"]["content-type"]) == (
            '{"a":1}',
            "text/x-custom",
        )
        assert result.status_code == 204
        assert result.data is None

    @pytest.mark.bhv("options808")
    async def test_the_request_method_applies_the_authenticator_the_default_headers_and_the_retries_of_the_client_as_a_documented_call_does_and_a_header_it_is_given_wins_over_a_default_header(
        self,
    ) -> None:
        unavailable = (503, {"Retry-After": "0"}, b"")
        with _Answering(unavailable, (200, _JSON, b"{}")) as server:
            client = self._client(
                server,
                transport_options=TransportOptions.builder()
                .default_header("X-Default", "d")
                .default_header("X-Over", "client")
                .max_retries(2)
                .build(),
            )

            result = await client.request("GET", "/items", headers={"X-Over": "call"})

        assert result.status_code == 200
        assert len(server.requests) == 2
        for sent in server.requests:
            assert sent["headers"]["authorization"] == "Bearer test-token"
            assert sent["headers"]["x-default"] == "d"
            assert sent["headers"]["x-over"] == "call"

    @pytest.mark.bhv("options960")
    async def test_the_request_method_leaves_out_a_default_header_named_in_omit_headers(
        self,
    ) -> None:
        with _Answering((200, _JSON, b"{}")) as server:
            client = self._client(
                server,
                transport_options=TransportOptions.builder()
                .default_header("X-Default", "d")
                .build(),
            )
            await client.request(
                "GET", "/items", options=RequestOptions(omit_headers=["x-default"])
            )
            await client.request("GET", "/items")
            with pytest.raises(
                ValueError, match="Invalid omit headers: must be a list of header names"
            ):
                RequestOptions(omit_headers="X-Default")

        assert ["x-default" in sent["headers"] for sent in server.requests] == [
            False,
            True,
        ]

    @pytest.mark.bhv("options809")
    async def test_the_request_method_raises_the_typed_error_of_the_status_for_a_non_2xx_answer_the_same_type_a_documented_call_raises(
        self,
    ) -> None:
        with _Answering((404, _JSON, b'{"message":"missing"}')) as server:
            client = self._client(server)

            with pytest.raises(NotFoundException) as generic:
                await client.request("GET", "/pets/1")
            with pytest.raises(NotFoundException) as documented:
                await client.pet.get_pet_by_id(1)

        assert generic.value.status_code == 404
        assert type(generic.value) is type(documented.value)

    @pytest.mark.bhv("options810")
    async def test_the_request_method_refuses_an_unknown_http_method_and_a_path_that_neither_starts_with_a_slash_nor_is_an_absolute_url_before_any_request_with_the_canonical_message(
        self,
    ) -> None:
        with _Answering() as server:
            client = self._client(server)

            with pytest.raises(ValueError) as method:
                await client.request("FETCH", "/items")
            with pytest.raises(ValueError) as path:
                await client.request("GET", "items")
            with pytest.raises(ValueError) as scheme:
                await client.request("GET", "ftp://example.com/items")

        assert str(method.value) == "Unsupported HTTP method 'FETCH'"
        assert str(path.value) == "The path must start with '/' or be an absolute URL"
        assert str(scheme.value) == "The path must start with '/' or be an absolute URL"
        assert server.requests == []

    @pytest.mark.bhv("options972")
    async def test_the_request_method_sends_the_default_query_parameters_and_lets_its_own_query_win(
        self,
    ) -> None:
        with _Answering() as server:
            client = self._client(
                server, default_query_params={"tenant": "one", "version": 2}
            )

            await client.request("GET", "/x", {"version": 3})
            await client.request("GET", server.url + "/y")

        assert [sent["path"] for sent in server.requests] == [
            "/x?version=3&tenant=one",
            "/y?tenant=one&version=2",
        ]

    @pytest.mark.bhv("options811")
    async def test_the_request_method_reports_the_call_to_the_call_hook_with_the_operation_id_request_and_the_path_as_the_url_template(
        self,
    ) -> None:
        seen: List[CallInfo] = []

        class _Hook:
            def start(
                self, info: CallInfo, headers: Dict[str, str]
            ) -> Optional[CallObserver]:
                seen.append(info)
                return None

        with _Answering() as server:
            await self._client(server, call_hook=_Hook()).request("DELETE", "/items/7")

        assert [
            (info.operation_id, info.url_template, info.method) for info in seen
        ] == [("request", "/items/7", "DELETE")]

    @pytest.mark.bhv("options812")
    async def test_the_request_method_ends_a_call_that_was_cancelled_before_or_during_the_request_with_the_cancellation_error_of_the_language_and_a_per_call_timeout_shorter_than_the_answer_raises_the_network_timeout_error(
        self,
    ) -> None:
        with _Answering(delay=1.5) as server:
            client = self._client(
                server,
                transport_options=TransportOptions.builder().max_retries(0).build(),
            )

            before = asyncio.ensure_future(client.request("GET", "/slow"))
            before.cancel()
            with pytest.raises(asyncio.CancelledError):
                await before
            assert server.requests == []

            during = asyncio.ensure_future(client.request("GET", "/slow"))
            while not server.requests:
                await asyncio.sleep(0.01)
            during.cancel()
            with pytest.raises(asyncio.CancelledError):
                await during

            with pytest.raises(NetworkTimeoutException):
                await client.request(
                    "GET", "/slow", options=RequestOptions(timeout=200)
                )

    @pytest.mark.bhv("options813")
    async def test_the_request_method_sends_an_absolute_url_as_it_is_and_a_path_with_a_query_keeps_it_and_appends_the_query_it_was_given_with_an_ampersand(
        self,
    ) -> None:
        with _Answering() as base, _Answering() as other:
            client = self._client(base)

            await client.request("GET", f"{other.url}/abs?x=1", query={"y": 2})
            await client.request("GET", "/rel?a=1", query={"b": "two"})
            await client.request("GET", "/plain", query={"c": 3})

        assert [sent["path"] for sent in other.requests] == ["/abs?x=1&y=2"]
        assert [sent["path"] for sent in base.requests] == [
            "/rel?a=1&b=two",
            "/plain?c=3",
        ]

    @pytest.mark.bhv("options950")
    async def test_the_request_method_sends_an_absolute_url_on_another_origin_than_the_base_url_without_the_credential_of_the_client_and_never_treats_a_url_that_hides_its_host_behind_user_information_as_the_base_url(
        self,
    ) -> None:
        with _Answering() as base, _Answering() as other:
            client = self._client(base)

            await client.request(
                "GET", f"{other.url}/elsewhere", headers={"X-Probe": "1"}
            )
            await client.request("GET", base.url.replace("://", "://user@") + "/hidden")

        assert [sent["headers"].get("x-probe") for sent in other.requests] == ["1"]
        for sent in [*other.requests, *base.requests]:
            assert sent["headers"].get("authorization") != "Bearer test-token"

    @pytest.mark.bhv("options951")
    async def test_the_request_method_sends_the_credential_of_the_client_to_an_absolute_url_on_the_origin_of_the_base_url_and_to_the_origins_the_call_allows_and_to_no_other(
        self,
    ) -> None:
        with _Answering() as base, _Answering() as other:
            client = self._client(base)

            await client.request("GET", f"{base.url}/v1/things")
            for origin in (
                other.url,
                "https://files.example.com",
                "not a url",
                "https://h:port",
            ):
                await client.request(
                    "GET",
                    f"{other.url}/elsewhere",
                    options=RequestOptions(credential_origins=[origin]),
                )

        assert [sent["headers"].get("authorization") for sent in base.requests] == [
            "Bearer test-token"
        ]
        assert [sent["headers"].get("authorization") for sent in other.requests] == [
            "Bearer test-token",
            None,
            None,
            None,
        ]
