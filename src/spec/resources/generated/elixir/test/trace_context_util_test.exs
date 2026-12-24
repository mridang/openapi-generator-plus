defmodule PetstoreClient.TraceContextUtilTest do
  use ExUnit.Case, async: true

  require OpenTelemetry.Tracer, as: Tracer

  # A propagator that writes a traceparent only for a carrier holding the marker
  # header, so the tests of this module that inject without it see no change.
  defmodule MarkedPropagator do
    def inject(_context, carrier, set_fun, _options) do
      if Map.has_key?(carrier, "x-marked") do
        set_fun.(
          "traceparent",
          "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01",
          carrier
        )
      else
        carrier
      end
    end
  end

  defp traceparent(span_ctx, flags) do
    "00-#{:otel_span.hex_trace_id(span_ctx)}-#{:otel_span.hex_span_id(span_ctx)}-#{flags}"
  end

  # A remote parent span arriving with the given flags and tracestate.
  defp remote_parent(flags, tracestate) do
    :otel_propagator_text_map.extract([
      {"traceparent", "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-#{flags}"},
      {"tracestate", tracestate}
    ])
  end

  describe "inject_trace_context/1" do
    @tag bhv: "tracing007"
    test "adding trace context does nothing when no tracer is active" do
      headers = %{}
      result = PetstoreClient.TraceContextUtil.inject_trace_context(headers)
      assert result == %{}
    end

    @tag bhv: "tracing003"
    test "empty headers do not cause exception" do
      headers = %{}
      result = PetstoreClient.TraceContextUtil.inject_trace_context(headers)
      assert result == %{}
    end

    @tag bhv: "tracing001"
    test "does not inject traceparent without OTel" do
      headers = %{}
      result = PetstoreClient.TraceContextUtil.inject_trace_context(headers)
      refute Map.has_key?(result, "traceparent")
    end

    @tag bhv: "tracing002"
    test "does not inject tracestate without OTel" do
      headers = %{}
      result = PetstoreClient.TraceContextUtil.inject_trace_context(headers)
      refute Map.has_key?(result, "tracestate")
    end

    @tag bhv: "tracing010"
    test "adding trace context preserves the Authorization header" do
      headers = %{"Authorization" => "Bearer token123"}
      result = PetstoreClient.TraceContextUtil.inject_trace_context(headers)
      assert result["Authorization"] == "Bearer token123"
    end

    @tag bhv: "tracing011"
    test "adding trace context preserves the Content-Type header" do
      headers = %{"Content-Type" => "application/json"}
      result = PetstoreClient.TraceContextUtil.inject_trace_context(headers)
      assert result["Content-Type"] == "application/json"
    end

    @tag bhv: "tracing012"
    test "preserves X Request ID header" do
      headers = %{"X-Request-ID" => "req-12345"}
      result = PetstoreClient.TraceContextUtil.inject_trace_context(headers)
      assert result["X-Request-ID"] == "req-12345"
    end

    @tag bhv: "tracing009"
    test "adding trace context preserves all existing headers" do
      headers = %{
        "Authorization" => "Bearer token",
        "Content-Type" => "application/json",
        "X-Request-ID" => "abc-123"
      }

      result = PetstoreClient.TraceContextUtil.inject_trace_context(headers)
      assert map_size(result) == 3
      assert result["Authorization"] == "Bearer token"
      assert result["Content-Type"] == "application/json"
      assert result["X-Request-ID"] == "abc-123"
    end
  end

  @tag bhv: "misc002"
  test "a trace propagator the caller registers injects trace context and keeps existing headers" do
    previous = :opentelemetry.get_text_map_injector()
    :opentelemetry.set_text_map_injector(MarkedPropagator)
    on_exit(fn -> :opentelemetry.set_text_map_injector(previous) end)

    headers =
      PetstoreClient.TraceContextUtil.inject_trace_context(%{
        "x-marked" => "1",
        "x-keep" => "yes"
      })

    assert headers["traceparent"] == "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01"
    assert headers["x-keep"] == "yes"
    assert headers["x-marked"] == "1"
  end

  describe "inject_trace_context/1 with an active OpenTelemetry span" do
    # The OpenTelemetry SDK runs with a simple processor whose exporter sends
    # every finished span to this test process: an in-memory exporter.
    setup do
      Application.load(:opentelemetry)
      Application.put_env(:opentelemetry, :traces_exporter, :none)
      Application.put_env(:opentelemetry, :processors, [{:otel_simple_processor, %{}}])
      {:ok, _} = Application.ensure_all_started(:opentelemetry)
      :otel_simple_processor.set_exporter(:otel_exporter_pid, self())
      :ok
    end

    @tag bhv: "tracing006"
    test "injects traceparent when a span is active" do
      Tracer.with_span "request" do
        headers = PetstoreClient.TraceContextUtil.inject_trace_context(%{})
        assert headers["traceparent"] == traceparent(Tracer.current_span_ctx(), "01")
      end

      assert_receive {:span, _span}
    end

    @tag bhv: "tracing005"
    test "includes tracestate when present on the active span" do
      remote_parent("01", "vendor=value")

      Tracer.with_span "request" do
        headers = PetstoreClient.TraceContextUtil.inject_trace_context(%{})
        assert headers["tracestate"] == "vendor=value"
      end
    end

    @tag bhv: "tracing008"
    test "omits tracestate when empty on the active span" do
      Tracer.with_span "request" do
        headers = PetstoreClient.TraceContextUtil.inject_trace_context(%{})
        assert Map.has_key?(headers, "traceparent")
        refute Map.has_key?(headers, "tracestate")
      end
    end

    @tag bhv: "tracing004"
    test "formats trace flags correctly on the active span" do
      Tracer.with_span "sampled" do
        headers = PetstoreClient.TraceContextUtil.inject_trace_context(%{})
        assert headers["traceparent"] == traceparent(Tracer.current_span_ctx(), "01")
      end

      # The default sampler follows the parent, so a child of an unsampled
      # remote parent is not sampled either.
      remote_parent("00", "")

      Tracer.with_span "unsampled" do
        headers = PetstoreClient.TraceContextUtil.inject_trace_context(%{})
        assert headers["traceparent"] == traceparent(Tracer.current_span_ctx(), "00")
      end
    end
  end
end
