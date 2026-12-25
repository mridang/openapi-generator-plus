<?php

declare(strict_types=1);

namespace PetstoreClient\Test;

use PetstoreClient\ResponseHeaders;
use PetstoreClient\ByteStream;
use PetstoreClient\Errors\ApiException;
use PetstoreClient\Errors\NetworkException;
use PetstoreClient\Errors\SerializationException;
use PetstoreClient\EventStream;
use PetstoreClient\ServerSentEvent;
use PetstoreClient\SseStream;
use PetstoreClient\StreamOptions;

/** A stream over canned bytes with the given Content-Type, delivered one chunk per string given. */
function eventBytesOf(string $contentType, string ...$chunks): ByteStream
{
    $pending = array_values($chunks);

    return new ByteStream(
        200,
        new ResponseHeaders(['content-type' => $contentType]),
        static function () use (&$pending): ?string {
            return array_shift($pending);
        },
        static function (): void {
        }
    );
}

/** A stream over canned bytes, delivered one chunk per string given. */
function eventBytes(string ...$chunks): ByteStream
{
    return eventBytesOf('text/event-stream', ...$chunks);
}

/**
 * Every event the parser dispatches over the given chunks.
 *
 * @return list<ServerSentEvent<string>>
 */
function parseEvents(string ...$chunks): array
{
    $parser = new EventStream(eventBytes(...$chunks), 1024);
    $events = [];
    while (($event = $parser->nextEvent()) instanceof \PetstoreClient\ServerSentEvent) {
        $events[] = $event;
    }

    return $events;
}

/**
 * The items of a JSON Lines body over the given text, each line handed over as it is.
 *
 * @return list<mixed>
 */
function lineItems(string ...$chunks): array
{
    return iterator_to_array(EventStream::jsonLines(eventBytes(...$chunks), null, 1024, 'GET', '/items'), false);
}

/**
 * The records of a JSON text sequence, decoded as the JSON Lines reader decodes its lines.
 *
 * @return list<mixed>
 */
function recordItems(string ...$chunks): array
{
    return iterator_to_array(EventStream::jsonLines(eventBytes(...$chunks), null, 1024, 'GET', '/items', true), false);
}

/**
 * The parts of a multipart body with the given Content-Type, decoded as the JSON Lines reader decodes its lines.
 *
 * @return list<mixed>
 */
function partItems(string $text, string $contentType = 'multipart/mixed; boundary=XYZ'): array
{
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    return iterator_to_array(EventStream::jsonLines(eventBytesOf($contentType, $text), null, 1024, 'GET', '/items'), false);
}

/**
 * An opener whose n-th connection (from 1) is the n-th scripted entry: a body, a ready stream or an
 * exception to throw; the last entry answers every later connection.
 *
 * @param list<ByteStream|\Throwable|string> $connections
 * @param list<string>                       $lastIds    receives the last event id of every connection asked for
 *
 * @return \Closure(string): ByteStream
 */
function scriptedOpener(array $connections, array &$lastIds): \Closure
{
    return function (string $lastEventId) use ($connections, &$lastIds): ByteStream {
        $lastIds[] = $lastEventId;
        $next = $connections[min(count($lastIds), count($connections)) - 1];
        if ($next instanceof \Throwable) {
            throw $next;
        }
        if ($next instanceof ByteStream) {
            return $next;
        }

        return eventBytes($next);
    };
}

/** A stream that answers 204 No Content. */
function noContentStream(): ByteStream
{
    return new ByteStream(204, new ResponseHeaders([]), static fn (): ?string => null, static function (): void {
    });
}

/**
 * Opens an event stream with no waiting between reconnects.
 *
 * @param \Closure(string): ByteStream $opener
 * @param \Closure(string): mixed|null $decoder
 *
 * @return SseStream<mixed>
 */
/* phpcs:ignore Generic.Files.LineLength.TooLong */
function openEvents(\Closure $opener, ?StreamOptions $options = null, ?\Closure $decoder = null, ?string $terminator = null, bool $hasBody = false, bool $singleUseBody = false): SseStream
{
    return SseStream::open(
        $opener,
        $decoder,
        $terminator,
        $options ?? new StreamOptions(reconnectDelay: 1),
        $hasBody,
        $hasBody ? 'POST' : 'GET',
        '/events',
        static function (int $millis): void {
        },
        $singleUseBody
    );
}

/**
 * The data of every event the stream delivers.
 *
 * @param SseStream<mixed> $stream
 *
 * @return list<mixed>
 */
function eventData(SseStream $stream): array
{
    $data = [];
    foreach ($stream as $event) {
        $data[] = $event->data;
    }

    return $data;
}

/** Decodes a line or data as a number, raising the SDK serialization error when it is not one. */
function numberDecoder(): \Closure
{
    return static function (string $text): int {
        if (!ctype_digit($text)) {
            throw new SerializationException('not a number');
        }

        return (int) $text;
    };
}

test('a JSON Lines stream yields one decoded item per line and skips blank lines', function (): void {
    expect(lineItems("a\n\n  \nb\nc\n"))->toBe(['a', 'b', 'c']);
})->group('streaming002');

test('a JSON Lines stream accepts CRLF line ends and a last line without a newline', function (): void {
    expect(lineItems("a\r\nb\r\nc"))->toBe(['a', 'b', 'c']);
    expect(lineItems("a\r", "\nb\r\nc"))->toBe(['a', 'b', 'c']);
})->group('streaming003');

test('a JSON Lines line that does not decode raises a serialization error naming its line', function (): void {
    $stream = EventStream::jsonLines(eventBytes("1\n2\nnope\n4\n"), numberDecoder(), 1024, 'GET', '/items');
    $seen = [];

    try {
        foreach ($stream as $item) {
            $seen[] = $item;
        }
        test()->fail('Expected the bad line to raise');
    } catch (SerializationException $failure) {
        expect($failure->getMessage())->toContain('Line 3 of the JSON Lines response does not decode: ');
    }

    expect($seen)->toBe([1, 2]);
    expect($stream->valid())->toBeFalse();
})->group('streaming004');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a null item of a JSON Lines or JSON sequence stream raises the serialization error naming its line or record', function (): void {
    $decoder = static fn (string $text): mixed => json_decode($text, true, 512, JSON_THROW_ON_ERROR);
    $lines = EventStream::jsonLines(eventBytes("{\"a\":1}\nnull\n{\"b\":2}\n"), $decoder, 1024, 'GET', '/items');
    $seen = [];

    try {
        foreach ($lines as $item) {
            $seen[] = $item;
        }
        test()->fail('Expected the null item to raise');
    } catch (SerializationException $failure) {
        expect($failure->getMessage())->toBe('Line 2 of the JSON Lines response does not decode: the item is null');
    }
    expect($seen)->toBe([['a' => 1]]);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $records = EventStream::jsonLines(eventBytes("\x1e{\"a\":1}\n\x1enull\n\x1e{\"b\":2}\n"), $decoder, 1024, 'GET', '/items', true);
    $seen = [];

    try {
        foreach ($records as $item) {
            $seen[] = $item;
        }
        test()->fail('Expected the null record to raise');
    } catch (SerializationException $failure) {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect($failure->getMessage())->toBe('Record 2 of the JSON sequence response does not decode: the item is null');
    }
    expect($seen)->toBe([['a' => 1]]);
})->group('streaming801');

test('a JSON sequence stream yields one decoded item per record', function (): void {
    expect(recordItems("\x1e{\"a\":1}\n\x1e{\"b\":2}\n"))->toBe(['{"a":1}', '{"b":2}']);
})->group('streaming034');

test('a JSON sequence record may span several lines', function (): void {
    expect(recordItems("\x1e{\"a\":\n1}\n\x1e[2,\n3]\n"))->toBe(["{\"a\":\n1}", "[2,\n3]"]);
})->group('streaming035');

test('an empty JSON sequence record is skipped', function (): void {
    expect(recordItems("\x1e\n\x1e{\"a\":1}\n\x1e  \n"))->toBe(['{"a":1}']);
})->group('streaming036');

test('a JSON sequence record that does not decode names its record number and ends the stream', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $stream = EventStream::jsonLines(eventBytes("\x1e1\n\x1e2\n\x1enope\n\x1e4\n"), numberDecoder(), 1024, 'GET', '/items', true);
    $seen = [];

    try {
        foreach ($stream as $item) {
            $seen[] = $item;
        }
        test()->fail('Expected the bad record to raise');
    } catch (SerializationException $failure) {
        expect($failure->getMessage())->toContain('Record 3 of the JSON sequence response does not decode: ');
    }

    expect($seen)->toBe([1, 2]);
    expect($stream->valid())->toBeFalse();
})->group('streaming037');

test('a JSON sequence body with no record separator is a serialization error naming record 1', function (): void {
    try {
        recordItems("{\"a\":1}\n");
        test()->fail('Expected a body without RS to raise');
    } catch (SerializationException $failure) {
        expect($failure->getMessage())->toContain('Record 1');
    }
})->group('streaming038');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a multipart/mixed stream yields one decoded item per part and ignores the preamble and the epilogue', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(partItems("preamble\r\n--XYZ\r\nContent-Type: application/json\r\n\r\na\r\n--XYZ\r\n\r\nb\r\n--XYZ--\r\nepilogue\r\n"))->toBe(['a', 'b']);
})->group('streaming039');

test('a multipart part may span several lines', function (): void {
    expect(partItems("--XYZ\n\n{\"a\":\n1}\n--XYZ--\n"))->toBe(["{\"a\":\n1}"]);
})->group('streaming040');

test('an empty multipart part is skipped', function (): void {
    expect(partItems("--XYZ\n\n\n--XYZ\n\na\n--XYZ\n\n  \n--XYZ--\n"))->toBe(['a']);
})->group('streaming041');

test('a multipart part that does not decode names its part number and ends the stream', function (): void {
    $stream = EventStream::jsonLines(
        eventBytesOf('multipart/mixed; boundary="XYZ"', "--XYZ\n\n1\n--XYZ\n\n2\n--XYZ\n\nnope\n--XYZ\n\n4\n--XYZ--\n"),
        numberDecoder(),
        1024,
        'GET',
        '/items'
    );
    $seen = [];

    try {
        foreach ($stream as $item) {
            $seen[] = $item;
        }
        test()->fail('Expected the bad part to raise');
    } catch (SerializationException $failure) {
        expect($failure->getMessage())->toContain('Part 3');
    }

    expect($seen)->toBe([1, 2]);
    expect($stream->valid())->toBeFalse();
})->group('streaming042');

test('a multipart body whose last part has no closing delimiter is still decoded', function (): void {
    expect(partItems("--XYZ\n\na\n--XYZ\n\nb"))->toBe(['a', 'b']);
})->group('streaming043');

test('a multipart/mixed response with no boundary is a serialization error', function (): void {
    try {
        partItems("--XYZ\n\na\n", 'multipart/mixed');
        test()->fail('Expected a multipart response without a boundary to raise');
    } catch (SerializationException $failure) {
        expect($failure->getMessage())->toContain('no boundary');
    }
})->group('streaming044');

test('a JSON stream is read in the framing of its response content type', function (): void {
    $lines = EventStream::jsonLines(eventBytesOf('application/jsonl', "1\n2\n"), null, 1024, 'GET', '/items', true);
    expect(iterator_to_array($lines, false))->toBe(['1', '2']);
    expect(partItems("\x1e1\n\x1e2\n", 'application/json-seq; charset=utf-8'))->toBe(['1', '2']);
})->group('streaming045');

test('a line or event longer than the limit raises a serialization error and ends the stream', function (): void {
    $lines = EventStream::jsonLines(eventBytes("ok\n" . str_repeat('x', 50) . "\nlater\n"), null, 10, 'GET', '/items');
    expect($lines->current())->toBe('ok');
    expect(function () use ($lines): void {
        $lines->next();
    })->toThrow(
        SerializationException::class,
        'Line 2 of the JSON Lines response is too long: A line is longer than 10 bytes'
    );
    expect($lines->valid())->toBeFalse();

    $ids = [];
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $events = openEvents(scriptedOpener(["data: " . str_repeat('y', 50) . "\n\n"], $ids), new StreamOptions(reconnectDelay: 1, maxEventBytes: 10));
    expect(fn (): array => eventData($events))->toThrow(
        SerializationException::class,
        'An event of the stream is too long: A line is longer than 10 bytes'
    );
})->group('streaming005');

test('an SSE stream yields the id event data and retry of each event with message as default', function (): void {
    $events = parseEvents("id: 7\nevent: tick\nretry: 250\ndata: one\n\ndata: two\n\n");

    expect($events)->toHaveCount(2);
    expect([$events[0]->id, $events[0]->event, $events[0]->data, $events[0]->retry])->toBe(['7', 'tick', 'one', 250]);
    expect($events[1]->event)->toBe('message');
    expect($events[1]->data)->toBe('two');
    expect($events[1]->id)->toBe('7');

    $ids = [];
    $stream = openEvents(scriptedOpener(["id: 7\nevent: tick\nretry: 250\ndata: one\n\n"], $ids));
    $event = $stream->getIterator()->current();
    expect($event)->toBeInstanceOf(ServerSentEvent::class);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect([$event->id, $event->event, $event->data, $event->retry, $event->raw])->toBe(['7', 'tick', 'one', 250, 'one']);
})->group('sse001');

test('an SSE stream joins consecutive data lines with a newline and skips comment lines', function (): void {
    $events = parseEvents(": a comment\ndata: one\n: another\ndata: two\n\n");

    expect($events)->toHaveCount(1);
    expect($events[0]->data)->toBe("one\ntwo");
})->group('sse002');

test('an SSE stream drops a leading byte order mark and accepts CR LF and CRLF line ends', function (): void {
    foreach (["\n", "\r", "\r\n"] as $end) {
        $events = parseEvents("\xEF\xBB\xBFdata: a" . $end . 'data:  b' . $end . $end);

        expect($events)->toHaveCount(1);
        expect($events[0]->data)->toBe("a\n b");
    }
    expect(parseEvents("data:x\n\n")[0]->data)->toBe('x');
})->group('sse003');

test('an SSE event with an empty data buffer is not delivered but its id is kept', function (): void {
    $parser = new EventStream(eventBytes("id: 9\n\n"), 1024);

    expect($parser->nextEvent())->toBeNull();
    expect($parser->lastEventId())->toBe('9');
})->group('sse004');

test('an SSE data payload that does not decode raises a serialization error and ends the stream', function (): void {
    $ids = [];
    $stream = openEvents(scriptedOpener(["data: 1\n\ndata: oops\n\ndata: 3\n\n"], $ids), null, numberDecoder());
    $iterator = $stream->getIterator();

    expect($iterator->current()->data)->toBe(1);
    expect(function () use ($iterator): void {
        $iterator->next();
    })->toThrow(SerializationException::class);
    expect($iterator->valid())->toBeFalse();
})->group('sse005');

test('an SSE reconnect waits the server retry value else a delay that doubles up to a cap', function (): void {
    expect(SseStream::reconnectWaitMillis(3, 1000, 250, null, 0.0))->toBe(250);
    expect(SseStream::reconnectWaitMillis(1, 1000, null, null, 0.0))->toBe(1000);
    expect(SseStream::reconnectWaitMillis(2, 1000, null, null, 0.0))->toBe(2000);
    expect(SseStream::reconnectWaitMillis(3, 1000, null, null, 0.0))->toBe(4000);
    expect(SseStream::reconnectWaitMillis(10, 1000, null, null, 0.0))->toBe(30000);
    expect(SseStream::reconnectWaitMillis(1, 1000, null, null, 1.0))->toBe(750);
    expect(SseStream::reconnectWaitMillis(1, 1000, null, 5000, 0.0))->toBe(5000);
})->group('sse008');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an SSE GET stream stops after five consecutive failed reconnects by default and raises the last failure', function (): void {
    $ids = [];
    $stream = openEvents(scriptedOpener([''], $ids));

    expect(fn (): array => eventData($stream))->toThrow(NetworkException::class);
    expect($ids)->toHaveCount(6);
})->group('sse009');

test('an SSE reconnect counter resets after an event is received', function (): void {
    $ids = [];
    $stream = openEvents(
        scriptedOpener(["data: a\n\n", "data: b\n\n", "data: c\n\n", ''], $ids),
        new StreamOptions(maxReconnects: 1, reconnectDelay: 1)
    );
    $seen = [];

    try {
        foreach ($stream as $event) {
            $seen[] = $event->data;
        }
        test()->fail('Expected the last failure');
    } catch (NetworkException) {
    }

    expect($seen)->toBe(['a', 'b', 'c']);
})->group('sse010');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an SSE stream does not reconnect after a 204, a 4xx status or a response that is not text/event-stream', function (): void {
    $none = [];
    expect(eventData(openEvents(scriptedOpener([noContentStream()], $none))))->toBe([]);
    expect($none)->toHaveCount(1);

    $refused = [];
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $stream = openEvents(scriptedOpener(["data: a\n\n", new ApiException(404, 'missing', new ResponseHeaders([]), '{}')], $refused));
    try {
        $delivered = eventData($stream);
        test()->fail('Expected the 404 but got ' . count($delivered) . ' events');
    } catch (ApiException $failure) {
        expect($failure->getStatusCode())->toBe(404);
    }

    $wrongType = [];
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $html = new ByteStream(200, new ResponseHeaders(['content-type' => 'text/html']), static fn (): ?string => null, static function (): void {
    });
    $stream = openEvents(scriptedOpener(["data: a\n\n", $html], $wrongType));
    expect(fn (): array => eventData($stream))->toThrow(SerializationException::class);
    expect($wrongType)->toHaveCount(2);
})->group('sse011');

test('a max reconnects below minus one is refused before any request is sent', function (): void {
    foreach ([-2, -5] as $value) {
        $ids = [];
        expect(fn (): SseStream => openEvents(
            scriptedOpener(["data: a\n\n"], $ids),
            new StreamOptions(maxReconnects: $value)
        ))->toThrow(\InvalidArgumentException::class, "Invalid maxReconnects: must be -1 or more (got $value)");
        expect($ids)->toBe([]);
    }
})->group('sse030');

test('a negative reconnect delay is refused before any request is sent', function (): void {
    foreach ([-1] as $value) {
        $ids = [];
        expect(fn (): SseStream => openEvents(
            scriptedOpener(["data: a\n\n"], $ids),
            new StreamOptions(reconnectDelay: $value)
        ))->toThrow(\InvalidArgumentException::class, "Invalid reconnectDelay: must not be negative (got $value)");
        expect($ids)->toBe([]);
    }
})->group('sse031');

test('a max event bytes of zero or below is refused before any request is sent', function (): void {
    foreach ([0, -1] as $value) {
        $ids = [];
        expect(fn (): SseStream => openEvents(
            scriptedOpener(["data: a\n\n"], $ids),
            new StreamOptions(maxEventBytes: $value)
        ))->toThrow(\InvalidArgumentException::class, "Invalid maxEventBytes: must be positive (got $value)");
        expect($ids)->toBe([]);
    }
})->group('sse032');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an event stream reconnect reads the retry after header by the same grammar', function (string $value, int $millis): void {
    $ids = [];
    $waited = 0;
    $busy = new ApiException(503, 'busy', new ResponseHeaders(['retry-after' => $value]), '{}');
    $stream = SseStream::open(
        scriptedOpener(["data: a\n\n", $busy, noContentStream()], $ids),
        null,
        null,
        new StreamOptions(reconnectDelay: 1),
        false,
        'GET',
        '/events',
        static function (int $wait) use (&$waited): void {
            $waited += $wait;
        },
        jitter: false
    );

    expect(eventData($stream))->toBe(['a']);
    expect($waited)->toBe($millis);
})->group('sse033')->with([
    ['1.5', 1501],
    ['Sunday, 06-Nov-94 08:49:47 GMT', 1],
    ['1e1', 3],
]);

test('an SSE retry field that is not digits and an id containing NUL are ignored', function (): void {
    $parser = new EventStream(eventBytes("retry: 12x\nid: a\0b\ndata: x\n\n"), 1024);

    $event = $parser->nextEvent();

    expect($event?->data)->toBe('x');
    expect($event?->id)->toBeNull();
    expect($parser->retry())->toBeNull();
})->group('sse014');

test('an SSE request with a body is reconnected only when reconnect is on never a single use body', function (): void {
    $off = [];
    $noReconnect = openEvents(scriptedOpener(["data: a\n\n", "data: b\n\n"], $off), null, null, null, true);
    expect(eventData($noReconnect))->toBe(['a']);
    expect($off)->toHaveCount(1);

    $on = [];
    $reconnect = openEvents(
        scriptedOpener(["data: a\n\n", "data: b\n\n", noContentStream()], $on),
        new StreamOptions(maxReconnects: 2, reconnectDelay: 1),
        null,
        null,
        true
    );
    expect(eventData($reconnect))->toBe(['a', 'b']);

    $single = [];
    $once = openEvents(
        scriptedOpener(["data: a\n\n", "data: b\n\n"], $single),
        new StreamOptions(maxReconnects: 2, reconnectDelay: 1),
        null,
        null,
        true,
        true
    );
    expect(eventData($once))->toBe(['a']);
    expect($single)->toHaveCount(1);
})->group('sse016');

test('an SSE event with an id and no data is not dispatched but updates the last event id', function (): void {
    $ids = [];
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $stream = openEvents(scriptedOpener(["data: a\nid: 1\n\nid: 2\n\n", "data: b\nid: 3\n\n", noContentStream()], $ids));

    expect(eventData($stream))->toBe(['a', 'b']);
    expect(array_slice($ids, 0, 2))->toBe(['', '2']);
})->group('sse017');

test('an SSE stream reports the id of the last event so a caller can resume later', function (): void {
    $ids = [];
    $stream = openEvents(
        scriptedOpener(["data: a\nid: 1\n\ndata: b\n\nid: 2\n\n", noContentStream()], $ids),
        new StreamOptions(lastEventId: '0')
    );
    expect($stream->getLastEventId())->toBe('0');

    $seen = [];
    foreach ($stream as $event) {
        $seen[] = $stream->getLastEventId();
    }

    expect($seen)->toBe(['1', '1']);
    expect($stream->getLastEventId())->toBe('2');
})->group('langphp092');

test('an SSE event cut off by the end of the connection is discarded', function (): void {
    $events = parseEvents("data: whole\n\ndata: cut off\n");

    expect($events)->toHaveCount(1);
    expect($events[0]->data)->toBe('whole');
    expect(parseEvents('data: no newline at all'))->toBe([]);
})->group('sse019');

test('the configured SSE terminator ends the stream and is not delivered', function (): void {
    $ids = [];
    $stream = openEvents(scriptedOpener(["data: a\n\ndata: [DONE]\n\ndata: b\n\n"], $ids), null, null, '[DONE]');

    expect(eventData($stream))->toBe(['a']);
})->group('sse021');

test('an SSE error event raises the API error with the status and data and is not reconnected', function (): void {
    $ids = [];
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $stream = openEvents(scriptedOpener(["event: update\ndata: fine\n\nevent: error\ndata: {\"why\":\"bad\"}\n\n", "data: again\n\n"], $ids));
    $iterator = $stream->getIterator();

    expect($iterator->current()->event)->toBe('update');
    try {
        $iterator->next();
        test()->fail('Expected the error event to raise');
    } catch (ApiException $failure) {
        expect($failure->getStatusCode())->toBe(200);
        expect($failure->getResponseBody())->toBe('{"why":"bad"}');
    }
    expect($ids)->toHaveCount(1);
})->group('sse022');

test('an unknown SSE field is ignored', function (): void {
    $events = parseEvents("mystery: 1\ndata: x\nanother\n\n");

    expect($events)->toHaveCount(1);
    expect($events[0]->data)->toBe('x');
})->group('sse023');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a bounded read of a stream returns a buffered response with the status, the headers and the text', function (): void {
    $refused = static function (string $contentType, bool &$aborted): ByteStream {
        $pending = ['abc', 'def'];

        return new ByteStream(
            503,
            new ResponseHeaders(['content-type' => $contentType]),
            static function () use (&$pending): ?string {
                return array_shift($pending);
            },
            static function () use (&$aborted): void {
                $aborted = true;
            }
        );
    };
    $aborted = false;

    $text = $refused('text/plain', $aborted)->readBounded(4);

    expect($text)->toBeInstanceOf(\PetstoreClient\ApiHttpResponse::class);
    expect([$text->statusCode, $text->body])->toBe([503, 'abcd']);
    expect($text->headers->getFirstHeader('content-type'))->toBe('text/plain');
    expect($aborted)->toBeTrue();
    $binary = $refused('application/octet-stream', $aborted)->readBounded(4);
    expect($binary->body)->toBe(base64_encode('abcd'));
})->group('langphp860');
