"""The async transport: the calls the default transport sends, made on the event loop with httpx.

The rules of a call are shared by the two transports and tested with the default one. These tests
cover what httpx does itself, and that both put the same bytes on the wire.
"""

import asyncio
import gzip
import re
import subprocess
import sys
import time
import zlib
from concurrent.futures import ThreadPoolExecutor
from typing import Any, AsyncIterator, Awaitable, Callable, Dict, List, Optional

import brotli
import pytest
import zstandard
from petstore_client._httpx_api_client import HttpxApiClient
from petstore_client.api.base_api import BaseApi, _ApiCall
from petstore_client.api_result import ApiResult
from petstore_client.auth.bearer_authenticator import BearerAuthenticator
from petstore_client.body_source import BodySource
from petstore_client.byte_stream import ByteStream
from petstore_client.cancellation_token import CancellationToken
from petstore_client.client import Client
from petstore_client.configuration import Configuration
from petstore_client.default_api_client import DefaultApiClient
from petstore_client.errors import (
    ApiException,
    NetworkException,
    NetworkTimeoutException,
    ResponseTooLargeException,
    StreamException,
)
from petstore_client.request_options import RequestOptions
from petstore_client.transport_options import TransportOptions, TransportOptionsBuilder


class _Request:
    def __init__(self, head: str, body: bytes) -> None:
        lines = head.split("\r\n")
        self.line = lines[0]
        self.path = self.line.split(" ")[1]
        self.headers: Dict[str, str] = dict(
            line.split(": ", 1) for line in lines[1:] if line
        )
        self.body = body


_Reply = Callable[[_Request, asyncio.StreamWriter], Awaitable[None]]


def _response(
    body: bytes, *headers: str, status: str = "200 OK", length: Optional[int] = None
) -> bytes:
    lines = [
        f"HTTP/1.1 {status}",
        f"Content-Length: {len(body) if length is None else length}",
        *headers,
    ]
    return "\r\n".join(lines).encode() + b"\r\n\r\n" + body


class _Server:
    """An HTTP/1.1 server on the loop of the test that keeps what it is sent."""

    def __init__(self) -> None:
        self.requests: List[_Request] = []
        self.dropped = asyncio.Event()
        self.reply: _Reply = self.json
        self.url = ""

    async def json(self, request: _Request, writer: asyncio.StreamWriter) -> None:
        writer.write(_response(b'{"ok":true}', "Content-Type: application/json"))

    def answer(self, *pieces: bytes, then_wait: bool = False) -> None:
        """Answer every request with these bytes, and then keep silent or close the connection."""

        async def reply(request: _Request, writer: asyncio.StreamWriter) -> None:
            for piece in pieces:
                writer.write(piece)
                await writer.drain()
            if then_wait:
                await asyncio.sleep(30)

        self.reply = reply

    async def serve(
        self, reader: asyncio.StreamReader, writer: asyncio.StreamWriter
    ) -> None:
        try:
            while True:
                head = (await reader.readuntil(b"\r\n\r\n")).decode("latin-1")
                request = _Request(head, b"")
                if "Content-Length" in request.headers:
                    request.body = await reader.readexactly(
                        int(request.headers["Content-Length"])
                    )
                elif "Transfer-Encoding" in request.headers:
                    while size := int(await reader.readline(), 16):
                        request.body += (await reader.readexactly(size + 2))[:-2]
                    await reader.readline()
                self.requests.append(request)
                replying = asyncio.ensure_future(self.reply(request, writer))
                closing = asyncio.ensure_future(reader.read(1))
                await asyncio.wait(
                    {replying, closing}, return_when=asyncio.FIRST_COMPLETED
                )
                if not replying.done():
                    replying.cancel()
                    self.dropped.set()
                    return
                closing.cancel()
                await asyncio.wait({closing})
                if self.reply != self.json:
                    return
        except (asyncio.IncompleteReadError, ConnectionError):
            pass
        finally:
            writer.close()


@pytest.fixture
async def server() -> AsyncIterator[_Server]:
    held = _Server()
    listener = await asyncio.start_server(held.serve, "127.0.0.1", 0)
    held.url = f"http://127.0.0.1:{listener.sockets[0].getsockname()[1]}"
    yield held
    listener.close()


def _options() -> TransportOptionsBuilder:
    return TransportOptions.builder().async_transport(True).max_retries(0)


def _api(
    client: DefaultApiClient,
    url: str,
    token: Optional[str] = None,
    query: Optional[Dict[str, Any]] = None,
) -> BaseApi:
    authenticator = None if token is None else BearerAuthenticator(url, token)
    return BaseApi(
        client,
        Configuration.builder().base_url(url).default_query_params(query or {}).build(),
        authenticator,
    )


async def _get(
    options: TransportOptions, url: str, path: str = "/things"
) -> ApiResult[Any]:
    client = HttpxApiClient(options)
    try:
        return await _api(client, url)._request("GET", path)
    finally:
        client.close()


async def _open(client: HttpxApiClient, url: str) -> ByteStream:
    result = await _api(client, url)._invoke_api_for_stream(
        _ApiCall("GET", "/file", {}, {}, None, ["*/*"], None)
    )
    assert result.data is not None
    return result.data


class TestConcurrency:
    @pytest.mark.bhv("langpython243")
    async def test_calls_on_the_async_transport_wait_side_by_side_without_a_worker_thread_each(
        self, server: _Server
    ) -> None:
        asyncio.get_running_loop().set_default_executor(ThreadPoolExecutor(1))
        calls = 40
        everyone = asyncio.Event()

        async def reply(request: _Request, writer: asyncio.StreamWriter) -> None:
            if len(server.requests) == calls:
                everyone.set()
            await everyone.wait()
            await server.json(request, writer)

        server.reply = reply
        client = HttpxApiClient(_options().timeout(10000).build())
        api = _api(client, server.url)

        # The server answers no call before it has all of them, so calls that queue would time out.
        results = await asyncio.gather(
            *(api._request("GET", "/things") for _ in range(calls))
        )

        assert [result.status_code for result in results] == [200] * calls
        client.close()

    @pytest.mark.bhv("langpython244")
    def test_a_client_with_the_async_transport_works_on_one_event_loop_after_another(
        self,
    ) -> None:
        client = HttpxApiClient(_options().build())

        async def call() -> int:
            held = _Server()
            listener = await asyncio.start_server(held.serve, "127.0.0.1", 0)
            url = f"http://127.0.0.1:{listener.sockets[0].getsockname()[1]}"
            result = await _api(client, url)._request("GET", "/things")
            listener.close()
            return result.status_code

        assert [asyncio.run(call()), asyncio.run(call())] == [200, 200]
        client.close()


class TestTheSameRequest:
    @pytest.mark.bhv("langpython245")
    async def test_both_transports_send_the_same_request_line_headers_and_body(
        self, server: _Server
    ) -> None:
        async def pieces() -> AsyncIterator[bytes]:
            yield b"one"
            yield b"two"

        async def send(
            client: DefaultApiClient, query: Optional[Dict[str, Any]] = None
        ) -> List[Any]:
            api = _api(client, server.url, "secret", query)
            await api._request(
                "GET", "/a%2fb/\u00fc;x=1/it's", {"q": ["a b", "\u00fc&=+"], "n": 1}
            )
            await api._request(
                "POST", "/things", headers={"X-Extra": "v"}, body={"name": "\u00fc"}
            )
            await api._request("POST", "/things")
            await api._request(
                "DELETE", "/things", options=RequestOptions(omit_headers=["x-team"])
            )
            for body in (
                BodySource.of(b"whole"),
                BodySource.once(pieces()),
                {"note": "text", "file": b"content"},
            ):
                kind = (
                    "multipart/form-data"
                    if isinstance(body, dict)
                    else "application/octet-stream"
                )
                await api._invoke_api(
                    _ApiCall("PUT", "/things", {}, {}, body, ["application/json"], kind)
                )
            client.close()
            sent = [
                (request.line, sorted(request.headers.items()), request.body)
                for request in server.requests
            ]
            server.requests.clear()
            # Every multipart body has a boundary of its own.
            boundary = re.compile(r"[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
            return [boundary.sub("boundary", repr(request)) for request in sent]

        plain = TransportOptions.builder().build()
        by_httpx = await send(HttpxApiClient(_options().build()))
        assert by_httpx == await send(DefaultApiClient(plain))
        assert len(by_httpx) == 7

        cleared = TransportOptions.builder().user_agent(None).build()
        by_httpx = await send(HttpxApiClient(cleared))
        assert by_httpx == await send(DefaultApiClient(cleared))
        assert "User-Agent" not in "".join(by_httpx)

        controlled = (
            TransportOptions.builder()
            .default_header("X-Team", "core")
            .attempt_header("X-Attempt")
            .compress_requests(True)
            .build()
        )
        by_httpx = await send(HttpxApiClient(controlled), {"tenant": "one"})
        assert by_httpx == await send(DefaultApiClient(controlled), {"tenant": "one"})
        assert ["('X-Team', 'core')" in request for request in by_httpx] == [
            True
        ] * 3 + [False] + [True] * 3
        assert all("('X-Attempt', '1')" in request for request in by_httpx)
        assert "('Content-Encoding', 'gzip')" in by_httpx[1]
        assert all("tenant=one HTTP/1.1" in request for request in by_httpx)

        for client in (HttpxApiClient(_options().build()), DefaultApiClient(plain)):
            with pytest.raises(ValueError, match="Not supported URL scheme ftp"):
                await client._send_async(
                    "GET", "ftp://127.0.0.1/things", {}, None, None
                )
            client.close()

        # The server stands in for a proxy, which gets the whole URL and its own credentials.
        proxied = (
            TransportOptions.builder()
            .proxy(server.url.replace("//", "//user:pass@"))
            .build()
        )
        for client in (HttpxApiClient(proxied), DefaultApiClient(proxied)):
            await client._send_async(
                "GET", "http://api.example.com/things?n=1", {}, None, None
            )
            client.close()
        first, second = (
            (
                request.line,
                sorted(
                    (name.lower(), value) for name, value in request.headers.items()
                ),
            )
            for request in server.requests
        )
        assert first == second
        assert first[0] == "GET http://api.example.com/things?n=1 HTTP/1.1"

    @pytest.mark.bhv("langpython246")
    async def test_the_async_transport_follows_a_redirect_and_drops_the_credentials_at_another_origin(
        self, server: _Server
    ) -> None:
        async def reply(request: _Request, writer: asyncio.StreamWriter) -> None:
            if request.path == "/things":
                target = server.url.replace("127.0.0.1", "localhost") + "/moved"
                writer.write(
                    _response(b"gone", f"Location: {target}", status="302 Found")
                )
            else:
                await server.json(request, writer)

        server.reply = reply
        client = HttpxApiClient(_options().build())

        result = await _api(client, server.url, "secret")._request("GET", "/things")

        assert result.data == {"ok": True}
        assert [request.path for request in server.requests] == ["/things", "/moved"]
        assert server.requests[0].headers["Authorization"] == "Bearer secret"
        assert "Authorization" not in server.requests[1].headers
        client.close()

    @pytest.mark.bhv("langpython247")
    async def test_the_async_transport_verifies_certificates_and_uses_the_configured_proxy(
        self,
        chasm_https_url: Any,
        chasm_internal_http_url: Any,
        ca_cert_path: Any,
        proxy_auth_host_port: Any,
    ) -> None:
        trusted = await _get(
            _options().ca_cert_path(ca_cert_path).build(), chasm_https_url, "/test/echo"
        )
        assert trusted.status_code == 200
        unchecked = await _get(
            _options().verify_ssl(False).build(), chasm_https_url, "/test/echo"
        )
        assert unchecked.status_code == 200
        with pytest.raises(NetworkException, match="CERTIFICATE_VERIFY_FAILED"):
            await _get(_options().max_retries(2).build(), chasm_https_url, "/test/echo")

        proxied = _options().proxy(f"http://user:pass@{proxy_auth_host_port}").build()
        assert (
            await _get(proxied, chasm_internal_http_url, "/test/echo")
        ).status_code == 200
        with pytest.raises(ApiException) as refused:
            await _get(
                _options().proxy(f"http://{proxy_auth_host_port}").build(),
                chasm_internal_http_url,
                "/test/echo",
            )
        assert refused.value.status_code == 407


_CODECS: Dict[str, Callable[[bytes], bytes]] = {
    "gzip": lambda data: gzip.compress(data[:9]) + gzip.compress(data[9:]),
    "deflate": zlib.compress,
    "br": brotli.compress,
    "zstd": lambda data: zstandard.ZstdCompressor().compress(data),
}


class TestResponses:
    @pytest.mark.parametrize("encoding", list(_CODECS))
    @pytest.mark.bhv("langpython248")
    async def test_the_async_transport_decodes_a_compressed_body_whether_it_is_buffered_or_streamed(
        self, server: _Server, encoding: str
    ) -> None:
        content = b'{"text":"' + b"x" * 200000 + b'"}'
        encoded = _response(
            _CODECS[encoding](content),
            "Content-Type: application/json",
            f"Content-Encoding: {encoding}",
        )
        # Cut in two places, so the codec sees the body in pieces.
        server.answer(encoded[:150], encoded[150:170], encoded[170:])

        assert (await _get(_options().build(), server.url)).raw_body == content.decode()
        client = HttpxApiClient(_options().build())
        stream = await _open(client, server.url)
        assert stream.headers.get("content-encoding") is None
        assert await stream.read_all() == content
        client.close()

    @pytest.mark.bhv("langpython249")
    async def test_a_corrupt_compressed_body_on_the_async_transport_is_an_api_error_with_the_real_status(
        self, server: _Server
    ) -> None:
        server.answer(_response(b"not gzip at all", "Content-Encoding: gzip"))
        with pytest.raises(ApiException, match="Failed to decompress gzip") as buffered:
            await _get(_options().build(), server.url)
        client = HttpxApiClient(_options().build())
        stream = await _open(client, server.url)
        with pytest.raises(ApiException, match="Failed to decompress gzip") as streamed:
            await stream.read()
        assert (buffered.value.status_code, streamed.value.status_code) == (200, 200)
        client.close()

    @pytest.mark.bhv("langpython250")
    async def test_a_body_that_ends_too_early_on_the_async_transport_is_a_network_or_a_stream_error(
        self, server: _Server
    ) -> None:
        server.answer(_response(b"short", length=50))
        with pytest.raises(NetworkException):
            await _get(_options().build(), server.url)
        client = HttpxApiClient(_options().build())
        stream = await _open(client, server.url)
        assert await stream.read(100) == b"short"
        with pytest.raises(StreamException):
            await stream.read()
        client.close()

    @pytest.mark.bhv("langpython251")
    async def test_the_async_transport_stops_reading_a_body_that_passes_the_size_limit(
        self, server: _Server
    ) -> None:
        server.answer(_response(b"x" * 100, length=10**9), then_wait=True)
        with pytest.raises(ResponseTooLargeException):
            await _get(_options().max_response_bytes(50).build(), server.url)
        await asyncio.wait_for(server.dropped.wait(), 5)


class TestTimeoutsAndCancellation:
    @pytest.mark.parametrize("sent", [b"", _response(b"half", length=8)])
    @pytest.mark.bhv("langpython252")
    async def test_the_timeout_of_the_async_transport_covers_the_headers_and_the_body(
        self, server: _Server, sent: bytes
    ) -> None:
        server.answer(sent, then_wait=True)
        started = time.monotonic()
        with pytest.raises(NetworkTimeoutException):
            await _get(_options().timeout(200).build(), server.url)
        assert time.monotonic() - started < 5
        await asyncio.wait_for(server.dropped.wait(), 5)

    @pytest.mark.bhv("langpython253")
    async def test_a_streamed_body_on_the_async_transport_that_falls_silent_raises_the_idle_timeout(
        self, server: _Server
    ) -> None:
        server.answer(_response(b"half", length=8), then_wait=True)
        client = HttpxApiClient(_options().idle_timeout(200).build())
        stream = await _open(client, server.url)
        assert await stream.read(100) == b"half"
        with pytest.raises(NetworkTimeoutException, match="silent for 200 ms"):
            await stream.read()
        await asyncio.wait_for(server.dropped.wait(), 5)
        client.close()

    @pytest.mark.bhv("langpython254")
    async def test_cancelling_the_task_or_the_client_token_drops_the_connection_of_the_async_transport(
        self, server: _Server
    ) -> None:
        server.answer(then_wait=True)
        task = asyncio.ensure_future(_get(_options().build(), server.url))
        while not server.requests:
            await asyncio.sleep(0.01)
        task.cancel()
        with pytest.raises(asyncio.CancelledError):
            await task
        await asyncio.wait_for(server.dropped.wait(), 5)

        server.requests.clear()
        token = CancellationToken()
        task = asyncio.ensure_future(
            _get(_options().cancellation_token(token).build(), server.url)
        )
        while not server.requests:
            await asyncio.sleep(0.01)
        await asyncio.to_thread(token.cancel)
        with pytest.raises(RuntimeError, match="The call was cancelled"):
            await task

        server.requests.clear()
        with pytest.raises(RuntimeError, match="The call was cancelled"):
            await _get(_options().cancellation_token(token).build(), server.url)
        assert server.requests == []

    @pytest.mark.bhv("langpython255")
    async def test_the_client_token_ends_an_open_stream_of_the_async_transport(
        self, server: _Server
    ) -> None:
        server.answer(_response(b"half", length=8), then_wait=True)
        token = CancellationToken()
        client = HttpxApiClient(_options().cancellation_token(token).build())
        stream = await _open(client, server.url)
        assert await stream.read(100) == b"half"
        reading = asyncio.ensure_future(stream.read())
        await asyncio.sleep(0.05)
        token.cancel()
        with pytest.raises(RuntimeError, match="The call was cancelled"):
            await reading
        client.close()

    @pytest.mark.bhv("langpython259")
    async def test_two_readers_of_one_stream_of_the_async_transport_take_turns(
        self, server: _Server
    ) -> None:
        head = _response(b"one", length=6)

        async def reply(request: _Request, writer: asyncio.StreamWriter) -> None:
            writer.write(head)
            await asyncio.sleep(0.05)
            writer.write(b"two")

        server.reply = reply
        client = HttpxApiClient(_options().build())
        stream = await _open(client, server.url)
        assert await asyncio.gather(stream.read(3), stream.read(3)) == [b"one", b"two"]
        client.close()

    @pytest.mark.bhv("langpython260")
    async def test_a_blocking_read_of_an_async_transport_body_works_on_a_thread_and_is_refused_on_the_loop(
        self, server: _Server
    ) -> None:
        client = HttpxApiClient(_options().build())
        response = await client._send_streaming_async(
            "GET", server.url + "/file", {}, None, None, None
        )
        with pytest.raises(RuntimeError, match="with await"):
            response.body.read(100)
        assert await asyncio.to_thread(response.body.read, 100) == b'{"ok":true}'
        client.close()


class TestLifecycle:
    @pytest.mark.bhv("langpython256")
    async def test_closing_a_client_with_the_async_transport_ends_its_streams_and_lets_a_running_call_finish(
        self, server: _Server
    ) -> None:
        server.answer(_response(b"half", length=8), then_wait=True)
        client = HttpxApiClient(_options().build())
        stream = await _open(client, server.url)
        going_on = asyncio.Event()

        async def reply(request: _Request, writer: asyncio.StreamWriter) -> None:
            await going_on.wait()
            await server.json(request, writer)

        server.reply = reply
        running = asyncio.ensure_future(
            _api(client, server.url)._request("GET", "/things")
        )
        while len(server.requests) < 2:
            await asyncio.sleep(0.01)
        client.close()
        going_on.set()

        assert (await running).status_code == 200
        with pytest.raises(RuntimeError, match="closed"):
            await stream.read()
        with pytest.raises(RuntimeError, match="closed"):
            await _api(client, server.url)._request("GET", "/things")
        assert len(server.requests) == 2

    @pytest.mark.bhv("langpython257")
    def test_the_async_transport_is_off_by_default_and_chosen_with_the_transport_options(
        self,
    ) -> None:
        assert TransportOptions.builder().build().async_transport is False
        assert "async_transport=True" in repr(_options().build())
        plain = Client.with_token("https://api.example.com", "token")
        chosen = Client.with_token(
            "https://api.example.com", "token", _options().build()
        )
        assert type(plain._api_client) is DefaultApiClient
        assert type(chosen._api_client) is HttpxApiClient
        with pytest.raises(ValueError, match="pool_manager"):
            Client.with_token(
                "https://api.example.com", "token", _options().build(), object()
            )
        with pytest.raises(ValueError, match="pool_manager"):
            Client.with_token(
                "https://api.example.com",
                "token",
                _options().pool_manager(object()).build(),
            )

    @pytest.mark.bhv("langpython258")
    def test_choosing_the_async_transport_without_httpx_names_the_extra_to_install(
        self,
    ) -> None:
        # An interpreter of its own, in which httpx cannot be imported.
        program = (
            "import sys\n"
            "sys.modules['httpx'] = None\n"
            "from petstore_client.client import Client\n"
            "from petstore_client.transport_options import TransportOptions\n"
            "url = 'https://api.example.com'\n"
            "Client.with_token(url, 'token').close()\n"
            "print('the default transport works')\n"
            "options = TransportOptions.builder().async_transport(True).build()\n"
            "Client.with_token(url, 'token', options)\n"
        )
        run = subprocess.run(
            [sys.executable, "-c", program], capture_output=True, text=True, timeout=60
        )
        assert run.returncode == 1
        assert "the default transport works" in run.stdout
        assert "ImportError: async_transport needs httpx" in run.stderr
        assert "[httpx]" in run.stderr
