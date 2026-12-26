import datetime
import importlib.util
import os
import re
import socket
import struct
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import pytest

# Every dependency an emitted test imports is listed, with the test that needs
# it, in .openapi-generator/DEV-DEPENDENCIES. A client keep-lists its own
# pyproject.toml, so a dependency the generator started using is missing there
# until someone copies it across -- and the whole suite then dies at collection
# with an ImportError from whichever module happened to be imported first.
# Probing here turns that into one message that names the file to reconcile
# against. The distributions below are imported inside the fixtures rather than
# at module scope so this check runs before the failure it is reporting on.
DEV_DEPENDENCIES = ".openapi-generator/DEV-DEPENDENCIES"

_REQUIRED_TEST_DISTRIBUTIONS = {
    "docker": "docker",
    "faker": "Faker",
    "opentelemetry.sdk.trace": "opentelemetry-sdk",
    "pytest_asyncio": "pytest-asyncio",
    "pytest_cov": "pytest-cov",
    "testcontainers": "testcontainers",
}


def _is_installed(module):
    # find_spec imports the parent package of a dotted name, so it raises
    # rather than returning None when the parent is the part that is missing.
    try:
        return importlib.util.find_spec(module) is not None
    except (ImportError, ValueError):
        return False


def _assert_test_dependencies_installed():
    missing = sorted(
        distribution
        for module, distribution in _REQUIRED_TEST_DISTRIBUTIONS.items()
        if not _is_installed(module)
    )
    if missing:
        raise RuntimeError(
            "Missing test dependencies: "
            + ", ".join(missing)
            + ". Every dependency the generated tests import is listed in "
            + DEV_DEPENDENCIES
            + "; add the missing entries to this project's dependency manifest "
            "and reinstall."
        )


_assert_test_dependencies_installed()

# CHASM_HTTP_URL and PROXY_URL point at instances that are already running;
# the fixtures below then start nothing and read the addresses from the
# environment.
_EXTERNAL = bool(os.environ.get("CHASM_HTTP_URL") and os.environ.get("PROXY_URL"))


@pytest.fixture(scope="session")
def chasm_container(proxy_network):
    if _EXTERNAL:
        yield None
        return
    from testcontainers.core.container import DockerContainer
    from testcontainers.core.wait_strategies import LogMessageWaitStrategy

    host_app_path = os.environ.get("HOST_APP_PATH", os.getcwd())
    spec_path = os.path.join(host_app_path, "test", "fixtures", "openapi.yaml")
    cert_path = os.path.join(host_app_path, "test", "fixtures", "certs", "server.pem")
    key_path = os.path.join(
        host_app_path, "test", "fixtures", "certs", "server-key.pem"
    )

    container = (
        DockerContainer("mridang/chasm:1.3.0")
        .with_exposed_ports(4010, 8443)
        .with_volume_mapping(spec_path, "/tmp/openapi.yaml", "ro")
        .with_volume_mapping(cert_path, "/certs/cert.pem", "ro")
        .with_volume_mapping(key_path, "/certs/key.pem", "ro")
        .with_command(
            "mock /tmp/openapi.yaml --host 0.0.0.0 "
            "--tls-cert /certs/cert.pem --tls-key /certs/key.pem --tls-port 8443"
        )
        .waiting_for(LogMessageWaitStrategy("Listening on"))
    )
    container.start()
    proxy_network.connect(container.get_wrapped_container().id, aliases=["chasm"])
    yield container
    container.stop()


@pytest.fixture(scope="session")
def api_base_url(chasm_container):
    if _EXTERNAL:
        return os.environ["CHASM_HTTP_URL"]
    host = chasm_container.get_container_host_ip()
    port = chasm_container.get_exposed_port(4010)
    return f"http://{host}:{port}"


@pytest.fixture(scope="session")
def chasm_http_url(chasm_container):
    if _EXTERNAL:
        return os.environ["CHASM_HTTP_URL"]
    host = chasm_container.get_container_host_ip()
    port = chasm_container.get_exposed_port(4010)
    return f"http://{host}:{port}"


@pytest.fixture(scope="session")
def chasm_https_url(chasm_container):
    if _EXTERNAL:
        return os.environ["CHASM_HTTPS_URL"]
    host = chasm_container.get_container_host_ip()
    port = chasm_container.get_exposed_port(8443)
    return f"https://{host}:{port}"


@pytest.fixture(scope="session")
def chasm_internal_http_url():
    return "http://chasm:4010"


@pytest.fixture(scope="session")
def chasm_internal_https_url():
    return "https://chasm:8443"


@pytest.fixture(scope="session")
def proxy_network():
    if _EXTERNAL:
        yield None
        return
    import docker

    client = docker.from_env()
    # A unique name: a run killed before teardown leaves its network behind, and
    # a fixed name would make every later run fail with a 409 Conflict.
    network = client.networks.create("proxy-test-network-" + os.urandom(4).hex())
    yield network
    network.remove()


@pytest.fixture(scope="session")
def squid_container(proxy_network):
    if _EXTERNAL:
        yield None
        return
    from testcontainers.core.container import DockerContainer
    from testcontainers.core.wait_strategies import (
        CompositeWaitStrategy,
        HttpWaitStrategy,
    )

    host_app_path = os.environ.get("HOST_APP_PATH", os.getcwd())
    squid_conf_path = os.path.join(
        host_app_path, "test", "fixtures", "proxy", "squid.conf"
    )

    # ubuntu/squid declares VOLUME /var/log/squid and VOLUME /var/spool/squid,
    # so every proxy container Docker creates leaves two anonymous volumes
    # behind after the suite stops it. Mounting both as tmpfs keeps the
    # container writable without allocating a volume. mode=1777 because squid
    # drops to the unprivileged `proxy` user before it opens its logs.
    # The port is open before Squid serves, so readiness is an answer from the
    # proxy itself: 400 for a request that names no target.
    container = (
        DockerContainer("ubuntu/squid:6.10-24.10_beta")
        .with_exposed_ports(3128, 3129)
        .with_volume_mapping(squid_conf_path, "/etc/squid/squid.conf", "ro")
        .with_tmpfs_mount("/var/log/squid", "rw,mode=1777")
        .with_tmpfs_mount("/var/spool/squid", "rw,mode=1777")
        .waiting_for(
            CompositeWaitStrategy(
                HttpWaitStrategy(3128).for_status_code(400),
                HttpWaitStrategy(3129).for_status_code(400),
            )
        )
    )
    container.start()
    proxy_network.connect(container.get_wrapped_container().id)
    yield container
    container.stop()


@pytest.fixture(scope="session")
def proxy_url(squid_container):
    if _EXTERNAL:
        return os.environ["PROXY_URL"]
    host = squid_container.get_container_host_ip()
    port = squid_container.get_exposed_port(3128)
    return f"http://{host}:{port}"


@pytest.fixture(scope="session")
def proxy_auth_host_port(squid_container):
    """host:port of the fixture proxy port that requires Basic credentials."""
    if _EXTERNAL:
        return os.environ["PROXY_AUTH_HOST_PORT"]
    host = squid_container.get_container_host_ip()
    port = squid_container.get_exposed_port(3129)
    return f"{host}:{port}"


@pytest.fixture(scope="session")
def ca_cert_path():
    return os.path.join(os.getcwd(), "test", "fixtures", "certs", "ca.pem")


@pytest.fixture
def system_root_pem():
    """The first certificate of the system trust bundle, as PEM text, for a CA file
    that must hold a certificate unrelated to the chasm server."""
    import ssl

    cafile = ssl.get_default_verify_paths().cafile
    if cafile is None:
        pytest.skip("no system trust bundle file on this platform")
    with open(cafile) as handle:
        block = re.search(
            r"-----BEGIN CERTIFICATE-----.*?-----END CERTIFICATE-----",
            handle.read(),
            re.S,
        )
    assert block is not None, "the system trust bundle holds no certificate"
    return block.group(0) + "\n"


@pytest.fixture
def refused_url():
    """A URL that refuses every connection. Its port stays bound for the whole test and is
    never listened on, so nothing else can take it."""
    with socket.socket() as bound:
        bound.bind(("127.0.0.1", 0))
        yield f"http://127.0.0.1:{bound.getsockname()[1]}"


class _MountedRequest(BaseHTTPRequestHandler):
    """A request to the shared server, handed to the handler mounted under its first path segment."""

    def parse_request(self):
        if not super().parse_request():
            return False
        name, rest = re.match(r"/?([^/?]*)/?(.*)", self.path).groups()
        handler = self.server.handlers.get(name)
        if handler is None:
            self.send_error(404)
            return False
        # The handler sees the path as if it had a server of its own.
        self.path = "/" + rest
        self.__class__ = handler
        return True


class _SharedServer(ThreadingHTTPServer):
    """The HTTP server the tests share. Each test mounts its handler under a path of its own,
    so no test opens a port, and none gives one back that something else could take."""

    # Room for the tests that send many calls at once.
    request_queue_size = 64

    def __init__(self):
        super().__init__(("127.0.0.1", 0), _MountedRequest)
        self.handlers = {}
        self._mounted = 0

    def mount(self, handler):
        self._mounted += 1
        name = f"mount-{self._mounted}"
        self.handlers[name] = handler
        return f"http://127.0.0.1:{self.server_address[1]}/{name}"


@pytest.fixture(scope="session")
def shared_server():
    with _SharedServer() as server:
        threading.Thread(target=server.serve_forever, daemon=True).start()
        yield server
        server.shutdown()


@pytest.fixture
def mount(shared_server):
    """Serves a request handler class on the shared server until the test ends and returns its URL."""
    yield shared_server.mount
    shared_server.handlers.clear()


@pytest.fixture
def own_server():
    """Like ``mount``, on a server of its own, for a test that needs an origin or a whole path."""
    servers = []

    def start(handler):
        server = ThreadingHTTPServer(("127.0.0.1", 0), handler)
        servers.append(server)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        return f"http://127.0.0.1:{server.server_address[1]}"

    yield start
    for server in servers:
        server.shutdown()
        server.server_close()


class RawConnection:
    """One accepted connection of a :class:`RawServer`, handed to the script.

    The script writes the response by hand, so a test can stall a body, cut it
    short or reset the connection, which neither the shared mock server nor a
    plain HTTP server can do.
    """

    def __init__(self, server, sock, hit, request_head):
        self.server = server
        self.sock = sock
        self.hit = hit
        self.request_head = request_head

    def upload(self, on_first=None):
        """Read the request body that follows the head and return ``(data, chunked)``.

        A chunked body is read chunk by chunk and one with a Content-Length to its end.
        ``on_first`` runs once the first bytes have arrived, while the rest is still to come.
        """
        lower = self.request_head.lower()
        reader = self.sock.makefile("rb")
        received = b""
        if "transfer-encoding: chunked" in lower:
            while True:
                size = reader.readline().strip()
                if not size:
                    return received, True
                length = int(size, 16)
                if length == 0:
                    reader.readline()
                    return received, True
                received += reader.read(length)
                reader.readline()
                if on_first is not None:
                    on_first()
        for line in lower.split("\r\n"):
            if line.startswith("content-length:"):
                received = reader.read(int(line.split(":", 1)[1]))
        if on_first is not None:
            on_first()
        return received, False

    def head(self, status, *headers):
        lines = [f"HTTP/1.1 {status} Test", *headers, "Connection: close", "", ""]
        self.sock.sendall("\r\n".join(lines).encode("latin-1"))

    def chunk(self, data):
        if isinstance(data, str):
            data = data.encode()
        self.sock.sendall(f"{len(data):x}\r\n".encode() + data + b"\r\n")

    def end(self):
        self.sock.sendall(b"0\r\n\r\n")

    def send(self, data):
        self.sock.sendall(data.encode() if isinstance(data, str) else data)

    def reset(self):
        """Make the close of the socket reset the connection instead of ending it cleanly."""
        self.sock.setsockopt(
            socket.SOL_SOCKET, socket.SO_LINGER, struct.pack("ii", 1, 0)
        )

    def hold(self):
        """Wait until the test releases the server; False when that took too long."""
        return self.server.release.wait(20)

    def stream_forever(self, data=b"x" * 4096, pause=0.005):
        """Send chunks until the client drops the connection, which sets ``client_gone``."""
        try:
            while True:
                self.chunk(data)
                time.sleep(pause)
        except OSError:
            self.server.client_gone.set()


class RawServer:
    """An in-process HTTP/1.1 server on a raw socket that runs ``script(connection)``
    for every connection it accepts."""

    def __init__(self, script):
        self._script = script
        self._listener = socket.socket()
        self._listener.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        self._listener.bind(("127.0.0.1", 0))
        self._listener.listen(50)
        self._lock = threading.Lock()
        self._sockets = []
        self.hits = 0
        self.heads = []
        self.release = threading.Event()
        self.client_gone = threading.Event()
        threading.Thread(target=self._accept_loop, daemon=True).start()

    @property
    def port(self):
        return self._listener.getsockname()[1]

    @property
    def base_url(self):
        return f"http://127.0.0.1:{self.port}"

    def url(self, path):
        return self.base_url + path

    def _accept_loop(self):
        while True:
            try:
                sock, _ = self._listener.accept()
            except OSError:
                return
            with self._lock:
                self._sockets.append(sock)
            threading.Thread(target=self._handle, args=(sock,), daemon=True).start()

    def _handle(self, sock):
        try:
            head = b""
            while not head.endswith(b"\r\n\r\n"):
                data = sock.recv(1)
                if not data:
                    return
                head += data
            text = head.decode("latin-1")
            with self._lock:
                self.hits += 1
                hit = self.hits
                self.heads.append(text)
            self._script(RawConnection(self, sock, hit, text))
        except OSError:
            pass
        finally:
            sock.close()

    def close(self):
        self.release.set()
        self._listener.close()
        with self._lock:
            sockets = list(self._sockets)
        for sock in sockets:
            try:
                sock.shutdown(socket.SHUT_RDWR)
            except OSError:
                pass


class FakeClock:
    """A hand-written clock that stands still until a test moves it.

    It is passed to the client as its :class:`Clock`, so no test sleeps for real and
    no test patches the time module. ``sleep`` records the wait and moves time on by it.
    """

    def __init__(self, start: float = 1_000_000.0) -> None:
        self._seconds = start
        self.sleeps: list = []

    def set(self, seconds: float) -> None:
        self._seconds = seconds

    def advance(self, seconds: float) -> None:
        self._seconds += seconds

    def now(self) -> datetime.datetime:
        return datetime.datetime.fromtimestamp(self._seconds, datetime.timezone.utc)

    def monotonic(self) -> float:
        return self._seconds

    def sleep(self, seconds: float) -> None:
        self.sleeps.append(seconds)
        self._seconds += seconds

    async def asleep(self, seconds: float) -> None:
        self.sleep(seconds)


@pytest.fixture
def fake_clock() -> FakeClock:
    """A :class:`FakeClock` starting at a fixed epoch second."""
    return FakeClock()


@pytest.fixture
def raw_server():
    """Starts a :class:`RawServer` for a script and closes every one at teardown."""
    servers = []

    def start(script):
        server = RawServer(script)
        servers.append(server)
        return server

    yield start
    for server in servers:
        server.close()


class Environment:
    """Environment variables set for one test, put back as they were at teardown."""

    def __init__(self):
        self._previous = {}

    def set(self, name, value):
        self._remember(name)
        os.environ[name] = value

    def unset(self, name):
        self._remember(name)
        os.environ.pop(name, None)

    def restore(self):
        for name, value in self._previous.items():
            if value is None:
                os.environ.pop(name, None)
            else:
                os.environ[name] = value
        self._previous.clear()

    def _remember(self, name):
        if name not in self._previous:
            self._previous[name] = os.environ.get(name)


@pytest.fixture
def environment():
    """An :class:`Environment` whose changes are undone when the test ends."""
    env = Environment()
    try:
        yield env
    finally:
        env.restore()
