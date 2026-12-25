<?php

declare(strict_types=1);

use PetstoreClient\TraceContextUtil;
use OpenTelemetry\API\Instrumentation\Configurator;
use OpenTelemetry\API\Trace\Propagation\TraceContextPropagator;
use OpenTelemetry\API\Trace\Span;
use OpenTelemetry\API\Trace\SpanContext;
use OpenTelemetry\API\Trace\TraceFlags;
use OpenTelemetry\API\Trace\TraceState;
use OpenTelemetry\Context\Context;
use OpenTelemetry\Context\ContextInterface;
use OpenTelemetry\Context\Propagation\PropagationGetterInterface;
use OpenTelemetry\Context\Propagation\PropagationSetterInterface;
use OpenTelemetry\Context\Propagation\TextMapPropagatorInterface;
use OpenTelemetry\SDK\Trace\SpanExporter\InMemoryExporter;
use OpenTelemetry\SDK\Trace\SpanProcessor\SimpleSpanProcessor;
use OpenTelemetry\SDK\Trace\TracerProvider;

test('adding trace context does nothing when no tracer is active', function (): void {
    $headers = [];
    TraceContextUtil::injectTraceContext($headers);
    expect($headers)->toBeEmpty();
})->group('tracing007');

test('empty headers do not cause exception', function (): void {
    $headers = [];
    TraceContextUtil::injectTraceContext($headers);
    expect($headers)->toBeEmpty();
})->group('tracing003');

/**
 * Test that injectTraceContext does not inject traceparent when OTel is not installed.
 */
test('does not inject traceparent without OTel', function (): void {
    $headers = [];
    TraceContextUtil::injectTraceContext($headers);
    expect($headers)->not->toHaveKey('traceparent');
})->group('tracing001');

test('does not inject tracestate without OTel', function (): void {
    $headers = [];
    TraceContextUtil::injectTraceContext($headers);
    expect($headers)->not->toHaveKey('tracestate');
})->group('tracing002');

test('adding trace context preserves the Authorization header', function (): void {
    $headers = ['Authorization' => 'Bearer token123'];
    TraceContextUtil::injectTraceContext($headers);
    expect($headers['Authorization'])->toEqual('Bearer token123');
})->group('tracing010');

test('adding trace context preserves the Content-Type header', function (): void {
    $headers = ['Content-Type' => 'application/json'];
    TraceContextUtil::injectTraceContext($headers);
    expect($headers['Content-Type'])->toEqual('application/json');
})->group('tracing011');

test('preserves X Request ID header', function (): void {
    $headers = ['X-Request-ID' => 'req-12345'];
    TraceContextUtil::injectTraceContext($headers);
    expect($headers['X-Request-ID'])->toEqual('req-12345');
})->group('tracing012');

test('adding trace context preserves all existing headers', function (): void {
    $headers = [
        'Authorization' => 'Bearer token',
        'Content-Type' => 'application/json',
        'X-Request-ID' => 'abc-123',
    ];
    TraceContextUtil::injectTraceContext($headers);
    expect($headers)->toHaveCount(3);
    expect($headers['Authorization'])->toEqual('Bearer token');
    expect($headers['Content-Type'])->toEqual('application/json');
    expect($headers['X-Request-ID'])->toEqual('abc-123');
})->group('tracing009');

/**
 * Registers an OpenTelemetry SDK with the W3C trace-context propagator and an
 * in-memory exporter as the global instance for the duration of $body.
 *
 * @param callable(InMemoryExporter, TracerProvider): void $body
 */
function withTestTracing(callable $body): void
{
    $exporter = new InMemoryExporter();
    $tracerProvider = new TracerProvider(new SimpleSpanProcessor($exporter));
    $scope = Configurator::create()
        ->withTracerProvider($tracerProvider)
        ->withPropagator(TraceContextPropagator::getInstance())
        ->activate();
    try {
        $body($exporter, $tracerProvider);
    } finally {
        $scope->detach();
        $tracerProvider->shutdown();
    }
}

/**
 * Starts a span under $parent, injects the trace context while it is
 * current, ends it, and returns the injected headers with the span's ids.
 *
 * @return array<string, string>
 */
function injectTraceUnder(TracerProvider $tracerProvider, ContextInterface $parent): array
{
    $span = $tracerProvider->getTracer('trace-context-test')
        ->spanBuilder('request')
        ->setParent($parent)
        ->startSpan();
    $headers = [];
    /* Activate on the CURRENT context, not on $parent: $parent is derived
     * from the root context and carries none of the tracer provider and
     * propagator that withTestTracing() put on the current one, so
     * Globals::propagator() would fall back to the no-op propagator and
     * inject nothing. The span already carries $parent's trace id. */
    $spanScope = $span->activate();
    try {
        TraceContextUtil::injectTraceContext($headers);
    } finally {
        $spanScope->detach();
        $span->end();
    }
    $headers['x-test-trace-id'] = $span->getContext()->getTraceId();
    $headers['x-test-span-id'] = $span->getContext()->getSpanId();
    $headers['x-test-flags'] = sprintf('%02x', $span->getContext()->getTraceFlags());

    return $headers;
}

function remoteTraceParent(int $flags, ?TraceState $state): ContextInterface
{
    return Span::wrap(SpanContext::createFromRemoteParent(
        '0af7651916cd43dd8448eb211c80319c',
        'b7ad6b7169203331',
        $flags,
        $state
    ))->storeInContext(Context::getRoot());
}

test('injects traceparent when a span is active', function (): void {
    withTestTracing(function (InMemoryExporter $exporter, TracerProvider $tracerProvider): void {
        $headers = injectTraceUnder($tracerProvider, Context::getRoot());
        expect($headers['traceparent'] ?? null)->toBe(
            '00-' . $headers['x-test-trace-id'] . '-' . $headers['x-test-span-id'] . '-' . $headers['x-test-flags']
        );
        expect($exporter->getSpans())->toHaveCount(1);
    });
})->group('tracing006');

test('includes tracestate when present on the active span', function (): void {
    withTestTracing(function (InMemoryExporter $exporter, TracerProvider $tracerProvider): void {
        $headers = injectTraceUnder(
            $tracerProvider,
            remoteTraceParent(TraceFlags::SAMPLED, new TraceState('vendor=value'))
        );
        expect($headers['traceparent'] ?? '')->toStartWith('00-0af7651916cd43dd8448eb211c80319c-');
        expect($headers['tracestate'] ?? null)->toBe('vendor=value');
    });
})->group('tracing005');

test('omits tracestate when empty on the active span', function (): void {
    withTestTracing(function (InMemoryExporter $exporter, TracerProvider $tracerProvider): void {
        $headers = injectTraceUnder($tracerProvider, remoteTraceParent(TraceFlags::SAMPLED, null));
        expect($headers)->toHaveKey('traceparent');
        expect($headers)->not->toHaveKey('tracestate');
    });
})->group('tracing008');

test('formats trace flags correctly on the active span', function (): void {
    withTestTracing(function (InMemoryExporter $exporter, TracerProvider $tracerProvider): void {
        $sampled = injectTraceUnder($tracerProvider, remoteTraceParent(TraceFlags::SAMPLED, null));
        $unsampled = injectTraceUnder($tracerProvider, remoteTraceParent(TraceFlags::DEFAULT, null));
        expect($sampled['traceparent'] ?? '')->toEndWith('-01');
        expect($unsampled['traceparent'] ?? '')->toEndWith('-00');
    });
})->group('tracing004');

test('a trace propagator the caller registers injects trace context and keeps existing headers', function (): void {
    $propagator = new class implements TextMapPropagatorInterface {
        /** @param mixed $carrier */
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        public function inject(&$carrier, ?PropagationSetterInterface $setter = null, ?ContextInterface $context = null): void
        {
            \assert(is_array($carrier));
            $carrier['x-caller-trace'] = 'registered';
        }

        /** @param mixed $carrier */
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        public function extract($carrier, ?PropagationGetterInterface $getter = null, ?ContextInterface $context = null): ContextInterface
        {
            return $context ?? Context::getRoot();
        }

        public function fields(): array
        {
            return ['x-caller-trace'];
        }
    };
    $scope = Configurator::create()->withPropagator($propagator)->activate();
    try {
        $headers = ['Authorization' => 'Bearer token'];
        TraceContextUtil::injectTraceContext($headers);

        expect($headers['x-caller-trace'] ?? null)->toBe('registered');
        expect($headers['Authorization'])->toBe('Bearer token');
    } finally {
        $scope->detach();
    }
})->group('misc002');
