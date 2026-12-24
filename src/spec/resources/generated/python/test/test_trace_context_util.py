"""Unit tests for TraceContextUtil."""

import re
from typing import Any

from opentelemetry import propagate, trace
from opentelemetry.context import Context
from opentelemetry.propagators.textmap import TextMapPropagator
from opentelemetry.sdk.trace import TracerProvider
from opentelemetry.sdk.trace.export import SimpleSpanProcessor
from opentelemetry.sdk.trace.export.in_memory_span_exporter import InMemorySpanExporter
from opentelemetry.sdk.trace.sampling import ALWAYS_OFF, ALWAYS_ON, Sampler
from opentelemetry.trace import (
    NonRecordingSpan,
    SpanContext,
    TraceFlags,
    TraceState,
    Tracer,
)

import pytest
from petstore_client.trace_context_util import inject_trace_context


class TestInjectTraceContext:
    """Tests for inject_trace_context function."""

    @pytest.mark.bhv("tracing007")
    def test_adding_trace_context_does_nothing_when_no_tracer_is_active(self) -> None:
        headers: dict[str, str] = {}
        inject_trace_context(headers)

    @pytest.mark.bhv("tracing003")
    def test_empty_headers_do_not_cause_exception(self) -> None:
        headers: dict[str, str] = {}
        inject_trace_context(headers)
        assert len(headers) == 0

    @pytest.mark.bhv("tracing001")
    def test_does_not_inject_traceparent_without_otel(self) -> None:
        headers: dict[str, str] = {}
        inject_trace_context(headers)
        assert "traceparent" not in headers

    @pytest.mark.bhv("tracing002")
    def test_does_not_inject_tracestate_without_otel(self) -> None:
        headers: dict[str, str] = {}
        inject_trace_context(headers)
        assert "tracestate" not in headers

    @pytest.mark.bhv("tracing010")
    def test_adding_trace_context_preserves_the_authorization_header(self) -> None:
        headers: dict[str, str] = {"Authorization": "Bearer token123"}
        inject_trace_context(headers)
        assert headers["Authorization"] == "Bearer token123"

    @pytest.mark.bhv("tracing011")
    def test_adding_trace_context_preserves_the_content_type_header(self) -> None:
        headers: dict[str, str] = {"Content-Type": "application/json"}
        inject_trace_context(headers)
        assert headers["Content-Type"] == "application/json"

    @pytest.mark.bhv("tracing012")
    def test_preserves_x_request_id_header(self) -> None:
        headers: dict[str, str] = {"X-Request-ID": "req-12345"}
        inject_trace_context(headers)
        assert headers["X-Request-ID"] == "req-12345"

    @pytest.mark.bhv("tracing009")
    def test_adding_trace_context_preserves_all_existing_headers(self) -> None:
        headers: dict[str, str] = {
            "Authorization": "Bearer token",
            "Content-Type": "application/json",
            "X-Request-ID": "abc-123",
        }
        inject_trace_context(headers)
        assert len(headers) == 3
        assert headers["Authorization"] == "Bearer token"
        assert headers["Content-Type"] == "application/json"
        assert headers["X-Request-ID"] == "abc-123"

    @pytest.mark.bhv("tracing006")
    def test_injects_traceparent_when_a_span_is_active(self) -> None:
        tracer, exporter = _sdk_tracer()
        headers: dict[str, str] = {}
        with tracer.start_as_current_span("request") as span:
            inject_trace_context(headers)
            ctx = span.get_span_context()
        assert (
            headers["traceparent"]
            == f"00-{ctx.trace_id:032x}-{ctx.span_id:016x}-{ctx.trace_flags:02x}"
        )
        assert [s.name for s in exporter.get_finished_spans()] == ["request"]

    @pytest.mark.bhv("tracing005")
    def test_includes_tracestate_when_present_on_the_active_span(self) -> None:
        tracer, _ = _sdk_tracer()
        parent = _remote_parent(TraceState([("vendor", "value")]))
        headers: dict[str, str] = {}
        with tracer.start_as_current_span("request", context=parent):
            inject_trace_context(headers)
        assert headers["tracestate"] == "vendor=value"

    @pytest.mark.bhv("tracing008")
    def test_omits_tracestate_when_empty_on_the_active_span(self) -> None:
        tracer, _ = _sdk_tracer()
        headers: dict[str, str] = {}
        with tracer.start_as_current_span("request"):
            inject_trace_context(headers)
        assert "traceparent" in headers
        assert "tracestate" not in headers

    @pytest.mark.bhv("tracing004")
    def test_formats_trace_flags_correctly_on_the_active_span(self) -> None:
        sampled, _ = _sdk_tracer()
        unsampled, _ = _sdk_tracer(ALWAYS_OFF)
        sampled_headers: dict[str, str] = {}
        unsampled_headers: dict[str, str] = {}
        with sampled.start_as_current_span("sampled"):
            inject_trace_context(sampled_headers)
        with unsampled.start_as_current_span("unsampled"):
            inject_trace_context(unsampled_headers)
        sampled_flags = sampled_headers["traceparent"].split("-")[3]
        unsampled_flags = unsampled_headers["traceparent"].split("-")[3]
        # Two lowercase hex digits; the low bit is the sampled flag.
        assert re.fullmatch("[0-9a-f]{2}", sampled_flags)
        assert re.fullmatch("[0-9a-f]{2}", unsampled_flags)
        assert int(sampled_flags, 16) & TraceFlags.SAMPLED == TraceFlags.SAMPLED
        assert int(unsampled_flags, 16) & TraceFlags.SAMPLED == 0

    @pytest.mark.bhv("misc002")
    def test_a_trace_propagator_the_caller_registers_injects_trace_context_and_keeps_existing_headers(
        self,
    ) -> None:
        tracer, _ = _sdk_tracer()
        original = propagate.get_global_textmap()
        propagate.set_global_textmap(_MarkingPropagator())
        headers: dict[str, str] = {"Authorization": "Bearer token123"}
        try:
            with tracer.start_as_current_span("request"):
                inject_trace_context(headers)
        finally:
            propagate.set_global_textmap(original)
        assert headers == {"Authorization": "Bearer token123", "x-marker": "caller"}


class _MarkingPropagator(TextMapPropagator):
    """A caller-registered propagator that writes one marker header and no trace context."""

    def inject(self, carrier: Any, context: Any = None, setter: Any = None) -> None:
        carrier["x-marker"] = "caller"

    def extract(self, carrier: Any, context: Any = None, getter: Any = None) -> Context:
        return context

    @property
    def fields(self) -> set[str]:
        return {"x-marker"}


def _sdk_tracer(sampler: Sampler = ALWAYS_ON) -> tuple[Tracer, InMemorySpanExporter]:
    """A tracer from a real OpenTelemetry SDK provider that records every
    finished span in memory, so the test controls the active span."""
    exporter = InMemorySpanExporter()
    provider = TracerProvider(sampler=sampler)
    provider.add_span_processor(SimpleSpanProcessor(exporter))
    return provider.get_tracer("trace-context-test"), exporter


def _remote_parent(trace_state: TraceState) -> Context:
    """A context whose active span is a sampled remote parent carrying the
    given tracestate, which a child span inherits."""
    parent = SpanContext(
        trace_id=0x0AF7651916CD43DD8448EB211C80319C,
        span_id=0xB7AD6B7169203331,
        is_remote=True,
        trace_flags=TraceFlags(TraceFlags.SAMPLED),
        trace_state=trace_state,
    )
    return trace.set_span_in_context(NonRecordingSpan(parent))
