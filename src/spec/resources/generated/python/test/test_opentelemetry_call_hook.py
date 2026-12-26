import asyncio
import logging
import threading
from typing import Any, Optional

import pytest
from opentelemetry import propagate
from opentelemetry.propagators.textmap import TextMapPropagator
from opentelemetry.sdk.metrics import MeterProvider
from opentelemetry.sdk.metrics.export import InMemoryMetricReader
from opentelemetry.sdk.trace import ReadableSpan, TracerProvider
from opentelemetry.sdk.trace.export import SimpleSpanProcessor
from opentelemetry.sdk.trace.export.in_memory_span_exporter import InMemorySpanExporter
from opentelemetry.trace import SpanKind, StatusCode

from petstore_client.api.base_api import BaseApi, _ApiCall
from petstore_client.api_http_response import ApiHttpResponse, ResponseHeaders
from petstore_client.call_hook import CallHook, CallInfo
from petstore_client.clock import SystemClock
from petstore_client.configuration import Configuration
from petstore_client.default_api_client import DefaultApiClient
from petstore_client.operation_metadata import OperationMetadata
from petstore_client.errors import (
    NetworkException,
    NetworkTimeoutException,
    NotFoundException,
)
from petstore_client.opentelemetry_call_hook import OpenTelemetryCallHook
from petstore_client.transport_options import TransportOptions

_JSON = {"content-type": "application/json"}
_OK = ApiHttpResponse(status_code=200, body="{}", headers=ResponseHeaders(_JSON))


class _Transport(DefaultApiClient):
    """A transport that plays back replies (or raises them) and records what it sent."""

    def __init__(self, *replies: Any, max_retries: int = 0, clock: Any = None) -> None:
        super().__init__(
            TransportOptions.builder().max_retries(max_retries).build(), clock=clock
        )
        self._replies = list(replies)
        self.sent: list[dict[str, str]] = []
        self.started = threading.Event()
        self.release = threading.Event()
        self.blocking = False

    def send_request(
        self,
        method: str,
        url: str,
        headers: dict[str, str],
        body: Any = None,
        no_redirect: bool = False,
        handle: Any = None,
        deadline: Optional[float] = None,
        *,
        no_default_headers: bool = False,
        omit_default_headers: Any = (),
    ) -> ApiHttpResponse:
        self.sent.append(dict(headers))
        if self.blocking:
            self.started.set()
            self.release.wait(5)
        reply = self._replies.pop(0) if len(self._replies) > 1 else self._replies[0]
        if isinstance(reply, BaseException):
            raise reply
        assert isinstance(reply, ApiHttpResponse)
        return reply


class _Ticking(_Transport):
    """A transport whose every send takes ``seconds`` on the fake clock, then replies or raises."""

    def __init__(self, clock: Any, seconds: float, reply: Any = _OK) -> None:
        super().__init__(reply, clock=clock)
        self._fake_clock = clock
        self._seconds = seconds

    def send_request(
        self,
        method: str,
        url: str,
        headers: dict[str, str],
        body: Any = None,
        no_redirect: bool = False,
        handle: Any = None,
        deadline: Optional[float] = None,
        *,
        no_default_headers: bool = False,
        omit_default_headers: Any = (),
    ) -> ApiHttpResponse:
        self._fake_clock.advance(self._seconds)
        return super().send_request(
            method,
            url,
            headers,
            body,
            no_redirect,
            handle,
            deadline,
            no_default_headers=no_default_headers,
            omit_default_headers=omit_default_headers,
        )


class _Api(BaseApi):
    async def get(self, **extra: Any) -> Any:
        return await self._invoke_api_for_result(
            _ApiCall(
                "GET",
                "/items/7",
                extra.pop("query_params", {}),
                {},
                None,
                ["application/json"],
                "application/json",
                extra.pop("return_type", None),
                metadata=OperationMetadata("getItem", "GET", "/items/{id}"),
            )
        )


class _Recorded:
    def __init__(self) -> None:
        self.spans = InMemorySpanExporter()
        self.tracer_provider = TracerProvider()
        self.tracer_provider.add_span_processor(SimpleSpanProcessor(self.spans))
        self.reader = InMemoryMetricReader()
        self.meter_provider = MeterProvider(metric_readers=[self.reader])

    def hook(self) -> OpenTelemetryCallHook:
        return OpenTelemetryCallHook(self.tracer_provider, self.meter_provider)

    def api(
        self,
        transport: DefaultApiClient,
        hook: Optional[CallHook] = None,
        **config: Any,
    ) -> _Api:
        return _Api(
            api_client=transport,
            config=Configuration(
                base_url="https://Example.test:8443/v1",
                call_hook=hook or self.hook(),
                **config,
            ),
        )

    def has_metrics(self) -> bool:
        data = self.reader.get_metrics_data()
        return data is not None and bool(data.resource_metrics)

    def finished(self) -> list[ReadableSpan]:
        return list(self.spans.get_finished_spans())

    def metric(self, name: str) -> Any:
        data = self.reader.get_metrics_data()
        assert data is not None
        found = [
            (scope, metric)
            for resource in data.resource_metrics
            for scope in resource.scope_metrics
            for metric in scope.metrics
            if metric.name == name
        ]
        assert len(found) == 1
        return found[0]


class _Marker(TextMapPropagator):
    def inject(self, carrier: Any, context: Any = None, setter: Any = None) -> None:
        carrier["x-marker"] = "client-span"

    def extract(self, carrier: Any, context: Any = None, getter: Any = None) -> Any:
        return context

    @property
    def fields(self) -> Any:
        return {"x-marker"}


_GLOBAL_PROVIDERS_SCRIPT = """
import asyncio

from opentelemetry import metrics, trace

from test.test_opentelemetry_call_hook import _OK, _Api, _Recorded, _Transport
from petstore_client.configuration import Configuration
from petstore_client.opentelemetry_call_hook import OpenTelemetryCallHook

async def main():
    recorded = _Recorded()
    elsewhere = _Recorded()
    trace.set_tracer_provider(elsewhere.tracer_provider)
    metrics.set_meter_provider(elsewhere.meter_provider)

    await recorded.api(_Transport(_OK)).get()
    assert len(recorded.finished()) == 1
    assert elsewhere.finished() == []
    assert not elsewhere.has_metrics()

    api = _Api(
        api_client=_Transport(_OK),
        config=Configuration(base_url='https://example.test', call_hook=OpenTelemetryCallHook()),
    )
    await api.get()
    assert len(elsewhere.finished()) == 1
    assert elsewhere.has_metrics()
    assert len(recorded.finished()) == 1

asyncio.run(main())
"""


@pytest.fixture
def recorded() -> _Recorded:
    return _Recorded()


async def _fail(api: _Api, error: type, **extra: Any) -> BaseException:
    with pytest.raises(error) as exc_info:
        await api.get(**extra)
    return exc_info.value


class TestSpan:
    @pytest.mark.bhv("telemetry001")
    async def test_the_span_is_named_with_the_spec_operation_id_and_has_kind_client(
        self, recorded: _Recorded
    ) -> None:
        await recorded.api(_Transport(_OK)).get()

        (span,) = recorded.finished()
        assert span.name == "getItem"
        assert span.kind == SpanKind.CLIENT

    @pytest.mark.bhv("telemetry002")
    async def test_a_2xx_response_sets_the_method_url_template_server_address_and_status_code_on_the_span_and_leaves_the_span_status_unset(
        self, recorded: _Recorded
    ) -> None:
        await recorded.api(_Transport(_OK)).get()

        (span,) = recorded.finished()
        assert dict(span.attributes or {}) == {
            "http.request.method": "GET",
            "url.template": "/items/{id}",
            "server.address": "example.test",
            "http.response.status_code": 200,
        }
        assert span.status.status_code == StatusCode.UNSET

    @pytest.mark.parametrize("status", [404, 503])
    @pytest.mark.bhv("telemetry003")
    async def test_a_4xx_or_5xx_response_sets_the_error_type_to_the_status_code_and_marks_the_span_as_an_error(
        self, recorded: _Recorded, status: int
    ) -> None:
        reply = ApiHttpResponse(
            status_code=status, body="{}", headers=ResponseHeaders(_JSON)
        )

        with pytest.raises(Exception):
            await recorded.api(_Transport(reply)).get()

        (span,) = recorded.finished()
        assert (span.attributes or {})["error.type"] == str(status)
        assert (span.attributes or {})["http.response.status_code"] == status
        assert span.status.status_code == StatusCode.ERROR
        assert not span.status.description

    @pytest.mark.parametrize(
        "reply,expected",
        [
            (NetworkTimeoutException("budget"), "timeout"),
            (NetworkException("refused"), "network_error"),
            (RuntimeError("The call was cancelled"), "cancelled"),
            (RuntimeError("boom"), "_OTHER"),
            (
                ApiHttpResponse(
                    status_code=200, body='{"id": 1, ', headers=ResponseHeaders(_JSON)
                ),
                "serialization_error",
            ),
        ],
    )
    @pytest.mark.bhv("telemetry004")
    async def test_the_error_type_is_timeout_network_error_serialization_error_cancelled_or_other_as_matched(
        self, recorded: _Recorded, reply: Any, expected: str
    ) -> None:
        with pytest.raises(Exception):
            await recorded.api(_Transport(reply)).get(return_type="object")

        (span,) = recorded.finished()
        assert (span.attributes or {})["error.type"] == expected
        assert span.status.status_code == StatusCode.ERROR

    @pytest.mark.bhv("langpython204")
    async def test_a_cancelled_call_is_cancelled(self, recorded: _Recorded) -> None:
        transport = _Transport(_OK)
        transport.blocking = True
        task = asyncio.ensure_future(recorded.api(transport).get())
        while not transport.started.is_set():
            await asyncio.sleep(0.01)

        task.cancel()
        try:
            with pytest.raises(asyncio.CancelledError):
                await task
        finally:
            transport.release.set()

        (span,) = recorded.finished()
        assert (span.attributes or {})["error.type"] == "cancelled"
        assert span.status.status_code == StatusCode.ERROR

    @pytest.mark.bhv("telemetry005")
    async def test_a_call_with_no_response_sets_no_status_code_on_the_span(
        self, recorded: _Recorded
    ) -> None:
        await _fail(
            recorded.api(_Transport(NetworkException("refused"))), NetworkException
        )

        (span,) = recorded.finished()
        assert "http.response.status_code" not in (span.attributes or {})

    @pytest.mark.bhv("telemetry006")
    async def test_the_span_is_a_child_of_the_callers_active_span_and_the_traceparent_names_it_as_parent(
        self, recorded: _Recorded
    ) -> None:
        transport = _Transport(_OK)
        tracer = recorded.tracer_provider.get_tracer("caller")

        with tracer.start_as_current_span("caller") as parent:
            await recorded.api(transport).get()

        client = next(s for s in recorded.finished() if s.name == "getItem")
        assert client.parent is not None
        assert client.parent.span_id == parent.get_span_context().span_id
        assert client.context is not None
        assert [
            name for name in transport.sent[0] if name.lower() == "traceparent"
        ] == ["traceparent"]
        trace_id = f"{client.context.trace_id:032x}"
        span_id = f"{client.context.span_id:016x}"
        assert transport.sent[0]["traceparent"].split("-")[1:3] == [trace_id, span_id]

    @pytest.mark.bhv("telemetry006")
    async def test_the_trace_headers_are_written_by_the_propagator_the_application_configured(
        self, recorded: _Recorded
    ) -> None:
        previous = propagate.get_global_textmap()
        propagate.set_global_textmap(_Marker())
        try:
            transport = _Transport(_OK)
            await recorded.api(transport).get()
        finally:
            propagate.set_global_textmap(previous)

        assert transport.sent[0]["x-marker"] == "client-span"
        assert [
            name for name in transport.sent[0] if name.lower() == "traceparent"
        ] == []

    @pytest.mark.bhv("telemetry040")
    async def test_a_propagator_handed_to_the_adapter_writes_the_trace_headers_instead_of_the_global_one(
        self, recorded: _Recorded
    ) -> None:
        given = OpenTelemetryCallHook(
            recorded.tracer_provider, recorded.meter_provider, propagator=_Marker()
        )
        headers: dict[str, str] = {}
        given.start(
            CallInfo(
                "getItem",
                "GET",
                "/items",
                "https://example.test/items",
                "example.test",
                SystemClock(),
            ),
            headers,
        )
        assert headers == {"x-marker": "client-span"}

    @pytest.mark.bhv("telemetry007")
    async def test_a_call_retried_by_the_transport_records_one_span_and_one_count(
        self, recorded: _Recorded
    ) -> None:
        busy = ApiHttpResponse(
            status_code=503,
            body="{}",
            headers=ResponseHeaders({**_JSON, "retry-after": "0"}),
        )
        transport = _Transport(busy, _OK, max_retries=1)

        await recorded.api(transport).get()

        assert len(transport.sent) == 2
        assert len(recorded.finished()) == 1
        _, count = recorded.metric("http.client.request.count")
        assert [point.value for point in count.data.data_points] == [1]

    @pytest.mark.bhv("telemetry013")
    async def test_the_span_ends_exactly_once_also_when_the_call_fails(
        self, recorded: _Recorded, caplog: pytest.LogCaptureFixture
    ) -> None:
        reply = ApiHttpResponse(
            status_code=404, body="{}", headers=ResponseHeaders(_JSON)
        )

        with caplog.at_level(logging.WARNING):
            await _fail(recorded.api(_Transport(reply)), NotFoundException)

        assert len(recorded.finished()) == 1
        assert "ended span" not in caplog.text

    @pytest.mark.bhv("telemetry014")
    async def test_no_attribute_carries_a_query_string_a_header_value_or_a_credential(
        self, recorded: _Recorded
    ) -> None:
        api = recorded.api(
            _Transport(_OK), default_headers={"Authorization": "Bearer s3cret"}
        )

        await api.get(query_params={"token": "s3cret"})

        (span,) = recorded.finished()
        _, count = recorded.metric("http.client.request.count")
        for attributes in (
            dict(span.attributes or {}),
            dict(count.data.data_points[0].attributes or {}),
        ):
            assert set(attributes) == {
                "http.request.method",
                "url.template",
                "server.address",
                "http.response.status_code",
            }
            assert not any(
                "s3cret" in str(value) or "?" in str(value)
                for value in attributes.values()
            )


class TestMetrics:
    @pytest.mark.bhv("telemetry008")
    async def test_the_request_count_is_incremented_once_per_call_with_the_same_attributes_as_the_span(
        self, recorded: _Recorded
    ) -> None:
        await recorded.api(_Transport(_OK)).get()

        (span,) = recorded.finished()
        _, count = recorded.metric("http.client.request.count")
        assert count.unit == "{request}"
        assert not count.description
        (point,) = count.data.data_points
        assert point.value == 1
        assert dict(point.attributes or {}) == dict(span.attributes or {})

    @pytest.mark.bhv("telemetry009")
    async def test_the_duration_histogram_records_one_value_in_seconds_per_call_with_the_spans_attributes(
        self, recorded: _Recorded
    ) -> None:
        await recorded.api(_Transport(_OK)).get()

        (span,) = recorded.finished()
        _, duration = recorded.metric("http.client.request.duration")
        assert duration.unit == "s"
        assert not duration.description
        (point,) = duration.data.data_points
        assert point.count == 1
        assert 0 <= point.sum < 5
        assert dict(point.attributes or {}) == dict(span.attributes or {})

    @pytest.mark.bhv("clock001")
    async def test_the_duration_is_measured_on_the_clock_the_client_was_built_with_and_not_the_system_clock(
        self, recorded: _Recorded, fake_clock: Any
    ) -> None:
        await recorded.api(_Ticking(fake_clock, seconds=2.5)).get()

        _, duration = recorded.metric("http.client.request.duration")
        (point,) = duration.data.data_points
        assert point.count == 1
        assert point.sum == pytest.approx(2.5)

        failed = _Recorded()
        transport = _Ticking(fake_clock, seconds=1.5, reply=NetworkException("refused"))
        await _fail(failed.api(transport), NetworkException)

        _, failed_duration = failed.metric("http.client.request.duration")
        (failed_point,) = failed_duration.data.data_points
        assert failed_point.count == 1
        assert failed_point.sum == pytest.approx(1.5)

    @pytest.mark.bhv("telemetry010")
    async def test_the_instrumentation_scope_is_named_after_the_published_package_and_carries_the_sdk_version(
        self, recorded: _Recorded
    ) -> None:
        await recorded.api(_Transport(_OK)).get()

        (span,) = recorded.finished()
        scope, _ = recorded.metric("http.client.request.count")
        assert span.instrumentation_scope is not None
        for name, version in (
            (span.instrumentation_scope.name, span.instrumentation_scope.version),
            (scope.scope.name, scope.scope.version),
        ):
            assert name == "petstore-client"
            assert version == "2.4.1"


class TestProviders:
    @pytest.mark.bhv("telemetry011")
    def test_a_provider_handed_to_the_adapter_is_used_instead_of_the_global_one(
        self,
    ) -> None:
        import os
        import subprocess
        import sys

        # The global providers can be set only once in a process, so the check
        # runs in a fresh interpreter that sets them through the public API.
        completed = subprocess.run(
            [sys.executable, "-c", _GLOBAL_PROVIDERS_SCRIPT],
            cwd=os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
            capture_output=True,
            text=True,
            timeout=60,
        )

        assert completed.returncode == 0, completed.stdout + completed.stderr

    @pytest.mark.bhv("telemetry012")
    async def test_with_no_provider_configured_the_adapter_does_nothing_and_the_call_is_unchanged(
        self,
    ) -> None:
        transport = _Transport(_OK)
        api = _Api(
            api_client=transport,
            config=Configuration(
                base_url="https://example.test", call_hook=OpenTelemetryCallHook()
            ),
        )

        result = await api.get()

        assert result.status_code == 200
        assert "traceparent" not in transport.sent[0]
