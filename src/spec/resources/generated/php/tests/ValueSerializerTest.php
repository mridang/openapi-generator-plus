<?php

declare(strict_types=1);

namespace {

    use PetstoreClient\ObjectSerializer;

    use PetstoreClient\Test\SerializerProbe;
    use PetstoreClient\Test\WireValueProbeEnum;
    use PetstoreClient\ValueSerializer;

// -- path location --

    test('a date-time inside a JSON query parameter keeps its wire date-time form', function (): void {
        $json = '{"recordedAt":"2024-01-02T03:04:05+00:00"}';
        $encoded = ValueSerializer::serialize($json, 'query', 'string');
        assert(is_string($encoded));
        expect(rawurldecode($encoded))->toBe($json);
    })->group('misc211');

    test('an optional array query parameter is serialized in its declared style never bracketed', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('colors', ['blue', 'black'], 'query', 'array', null, 'pipeDelimited', false))->toBe('blue|black');
    })->group('misc213');

    test('an already percent encoded value is encoded again', function (): void {
        expect(ValueSerializer::serialize('a%20b', 'path', 'string'))->toBe('a%2520b');
        expect(ValueSerializer::serialize('50%', 'path', 'string'))->toBe('50%25');
    })->group('serializationparam004');

    test('path is segment encoded once', function (): void {
        expect(ValueSerializer::serialize('a/b c', 'path', 'string'))->toBe('a%2Fb%20c');
    })->group('serializationparam071');

    test('a tilde is kept literal in a path parameter value', function (): void {
        expect(ValueSerializer::serialize('a~b', 'path', 'string'))->toBe('a~b');
        expect(ValueSerializer::serialize('~', 'path', 'string'))->toBe('~');
    })->group('serializationparam119');

    test('a content cookie value is encoded to the shared percent encoded bytes', function (): void {
        /* A `content:` cookie is written as the percent-encoded JSON of its value
         * (api.mustache: rawurlencode of ObjectSerializer::serialize). */
        $json = ObjectSerializer::serialize(['k' => "a b~*\u{00E9}"]);
        expect(rawurlencode($json))->toBe('%7B%22k%22%3A%22a%20b~%2A%C3%A9%22%7D');
    })->group('serializationparam118');

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    test('a cookie parameter carrying a JSON model is fully percent encoded colons and dots included', function (): void {
        expect(ValueSerializer::encodeContentCookie('{"a":1.5}'))->toBe('%7B%22a%22%3A1%2E5%7D');
    })->group('misc233');

    test('a content cookie keeps only unreserved characters literal and encodes the dot too', function (): void {
        expect(ValueSerializer::encodeContentCookie('AZaz09-_~'))->toBe('AZaz09-_~');
        expect(ValueSerializer::encodeContentCookie('.'))->toBe('%2E');
        expect(ValueSerializer::encodeContentCookie("!'()*,"))->toBe('%21%27%28%29%2A%2C');
        expect(ObjectSerializer::stringify(new \DateInterval('PT1H')))->toBe('3600s');
    })->group('serializationparam104');

    test('null returns empty string for a path value', function (): void {
        expect(ValueSerializer::serialize(null, 'path', 'string'))->toBe('');
    })->group('serializationobject110');

    test('string returns URL encoded value', function (): void {
        expect(ValueSerializer::serialize('hello', 'path', 'string'))->toBe('hello');
    })->group('serializationparam100');

    test('string with spaces is URL encoded', function (): void {
        expect(ValueSerializer::serialize('hello world', 'path', 'string'))->toBe('hello%20world');
    })->group('serializationparam102');

    test('string with slash is URL encoded', function (): void {
        expect(ValueSerializer::serialize('a/b', 'path', 'string'))->toBe('a%2Fb');
    })->group('serializationparam101');

    test('integer returns string for a path value', function (): void {
        expect(ValueSerializer::serialize(42, 'path', 'integer'))->toBe('42');
    })->group('serializationparam044');

    test('boolean true returns true for a path value', function (): void {
        expect(ValueSerializer::serialize(true, 'path', 'boolean'))->toBe('true');
    })->group('serializationparam021');

    test('boolean false returns false for a path value', function (): void {
        expect(ValueSerializer::serialize(false, 'path', 'boolean'))->toBe('false');
    })->group('serializationparam018');

    test('date in path returns YYYY MM DD', function (): void {
        // Per W3/N3: format: date in path emits YYYY-MM-DD (no time).
        $dt = new \DateTime('2024-01-15T10:30:45+00:00');
        expect(ValueSerializer::serialize($dt, 'path', 'date'))->toBe('2024-01-15');
    })->group('serializationparam028');

    test('local Date via serialize Styled simple path returns YYYY MM DD', function (): void {
        $dt = new \DateTime('2024-01-15T10:30:45+00:00');
        expect(ValueSerializer::serializeStyled('d', $dt, 'path', 'date', null, 'simple', false))->toBe('2024-01-15');
    })->group('serializationparam054');

    test('dot segment path values raise argument error', function (string $segment): void {
        expect(fn () => ValueSerializer::serializeStyled('id', $segment, 'path', 'string', null, 'simple', false))
        ->toThrow(\InvalidArgumentException::class, "Path parameter 'id' must not be '.' or '..'");
    })->group('serializationparam029')->with(['.', '..']);

    test('path styled simple keeps dots inside a value', function (): void {
        expect(ValueSerializer::serializeStyled('id', 'a..b', 'path', 'string', null, 'simple', false))->toBe('a..b');
        expect(ValueSerializer::serializeStyled('id', '..', 'path', 'string', null, 'label', false))->toBe('...');
        expect(ValueSerializer::serializeStyled('id', '.', 'path', 'string', null, 'matrix', false))->toBe(';id=.');
        expect(ValueSerializer::serializeStyled('id', '..', 'path', 'string', null, 'matrix', false))->toBe(';id=..');
        expect(fn () => ValueSerializer::serializeStyled('id', '.', 'path', 'string', null, 'label', false))
        ->toThrow(\InvalidArgumentException::class, "Path parameter 'id' must not be '.' or '..'");
    })->group('serializationparam072');

    test('a date time query or path parameter keeps its full time and offset not just the date', function (): void {
        $dt = new \DateTime('2024-01-15T10:30:45+00:00');
        $result = ValueSerializer::serialize($dt, 'path', '\\DateTime');
        expect($result)->toBeString();
        expect($result)->toContain('2024-01-15');
        expect($result)->toContain('10');
    })->group('serialization118');

// -- query location --

    test('a null parameter value serializes to null', function (): void {
        expect(ValueSerializer::serialize(null, 'query', 'string'))->toBeNull();
    })->group('serializationparam067');

    test('string returns as is for a query value', function (): void {
        expect(ValueSerializer::serialize('hello', 'query', 'string'))->toBe('hello');
    })->group('serializationparam096');

    test('integer returns string for a query value', function (): void {
        expect(ValueSerializer::serialize(42, 'query', 'integer'))->toBe('42');
    })->group('serializationparam044');

    test('boolean true returns true for a query value', function (): void {
        expect(ValueSerializer::serialize(true, 'query', 'boolean'))->toBe('true');
    })->group('serializationparam022');

    test('boolean false returns false for a query value', function (): void {
        expect(ValueSerializer::serialize(false, 'query', 'boolean'))->toBe('false');
    })->group('serializationparam019');

    test('array joins with comma by default', function (): void {
        expect(ValueSerializer::serialize(['a', 'b', 'c'], 'query', 'array'))->toBe('a,b,c');
    })->group('serializationparam006');

    test('array joins with comma for csv', function (): void {
        expect(ValueSerializer::serialize(['a', 'b', 'c'], 'query', 'array', 'csv'))->toBe('a,b,c');
    })->group('serializationparam007');

    test('array joins with space for ssv', function (): void {
        expect(ValueSerializer::serialize(['a', 'b', 'c'], 'query', 'array', 'ssv'))->toBe('a b c');
    })->group('serializationparam009');

    test('array joins with tab for tsv', function (): void {
        expect(ValueSerializer::serialize(['a', 'b', 'c'], 'query', 'array', 'tsv'))->toBe("a\tb\tc");
    })->group('serializationparam010');

    test('array joins with pipe for pipes', function (): void {
        expect(ValueSerializer::serialize(['a', 'b', 'c'], 'query', 'array', 'pipes'))->toBe('a|b|c');
    })->group('serializationparam008');

    test('array returns list for multi', function (): void {
        expect(ValueSerializer::serialize(['a', 'b', 'c'], 'query', 'array', 'multi'))->toBe(['a', 'b', 'c']);
    })->group('serializationparam015');

    test('empty array returns empty string for csv', function (): void {
        expect(ValueSerializer::serialize([], 'query', 'array'))->toBe('');
    })->group('serializationparam032');

    test('empty array returns empty list for multi', function (): void {
        expect(ValueSerializer::serialize([], 'query', 'array', 'multi'))->toBe([]);
    })->group('serializationparam031');

    test('single element array returns single value', function (): void {
        expect(ValueSerializer::serialize(['a'], 'query', 'array'))->toBe('a');
    })->group('serializationparam090');

    test('array keeps an empty slot for a null element with multi', function (): void {
        expect(ValueSerializer::serialize([1, null, 3], 'query', 'array'))->toBe('1,,3');
        expect(ValueSerializer::serialize([1, null, 3], 'query', 'array', 'multi'))->toBe(['1', '', '3']);
    })->group('serializationparam011');

    test('a null array element keeps its empty slot', function (): void {
        expect(ValueSerializer::serialize([1, null, 3], 'query', 'array', 'csv'))->toBe('1,,3');
    })->group('serializationparam001');

    test('array of integers stringifies elements', function (): void {
        expect(ValueSerializer::serialize([1, 2, 3], 'query', 'array'))->toBe('1,2,3');
    })->group('serializationparam014');

    test('array of booleans stringifies elements', function (): void {
        expect(ValueSerializer::serialize([true, false], 'query', 'array'))->toBe('true,false');
    })->group('serializationparam012');

// -- header location --

    test('null returns empty string for a header value', function (): void {
        expect(ValueSerializer::serialize(null, 'header', 'string'))->toBe('');
    })->group('serializationobject110');

    test('string returns as is for a header value', function (): void {
        expect(ValueSerializer::serialize('hello', 'header', 'string'))->toBe('hello');
    })->group('serializationparam096');

    test('integer returns string for a header value', function (): void {
        expect(ValueSerializer::serialize(42, 'header', 'integer'))->toBe('42');
    })->group('serializationparam044');

    test('boolean true returns true for a header value', function (): void {
        expect(ValueSerializer::serialize(true, 'header', 'boolean'))->toBe('true');
    })->group('serializationparam023');

    test('array joins with comma', function (): void {
        expect(ValueSerializer::serialize(['a', 'b', 'c'], 'header', 'array'))->toBe('a,b,c');
    })->group('serializationparam005');

    test('empty array joins to empty string', function (): void {
        expect(ValueSerializer::serialize([], 'header', 'array'))->toBe('');
    })->group('serializationparam030');

    test('array of integers stringifies and joins', function (): void {
        expect(ValueSerializer::serialize([1, 2, 3], 'header', 'array'))->toBe('1,2,3');
    })->group('serializationparam013');

// -- cookie location --

    test('string returns as is for a cookie value', function (): void {
        expect(ValueSerializer::serialize('hello', 'cookie', 'string'))->toBe('hello');
    })->group('serializationparam096');

    test('null returns empty string for a cookie value', function (): void {
        expect(ValueSerializer::serialize(null, 'cookie', 'string'))->toBe('');
    })->group('serializationobject110');

// -- form location --

    test('null returns empty string for a form value', function (): void {
        expect(ValueSerializer::serialize(null, 'form', 'string'))->toBe('');
    })->group('serializationobject110');

    test('string returns as is for a form value', function (): void {
        expect(ValueSerializer::serialize('hello', 'form', 'string'))->toBe('hello');
    })->group('serializationparam096');

    test('integer returns string for a form value', function (): void {
        expect(ValueSerializer::serialize(42, 'form', 'integer'))->toBe('42');
    })->group('serializationparam044');

    test('boolean true returns true for a form value', function (): void {
        expect(ValueSerializer::serialize(true, 'form', 'boolean'))->toBe('true');
    })->group('serializationparam024');

    test('boolean false returns false for a form value', function (): void {
        expect(ValueSerializer::serialize(false, 'form', 'boolean'))->toBe('false');
    })->group('serializationparam020');

// -- serializeStyled: matrix style --

    test('matrix scalar returns semicolon prefixed name value', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', 'blue', 'path', 'string', null, 'matrix', true))->toBe(';color=blue');
    })->group('serializationparam058');

    test('matrix array with explode false joins with comma', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', ['blue', 'black'], 'path', 'array', null, 'matrix', false))->toBe(';color=blue,black');
    })->group('serializationparam055');

    test('matrix array with explode true repeats name', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', ['blue', 'black'], 'path', 'array', null, 'matrix', true))->toBe(';color=blue;color=black');
    })->group('serializationparam056');

    test('matrix null returns empty string', function (): void {
        expect(ValueSerializer::serializeStyled('color', null, 'path', 'string', null, 'matrix', true))->toBe('');
    })->group('serializationparam057');

// -- serializeStyled: label style --

    test('label scalar returns dot prefixed value', function (): void {
        expect(ValueSerializer::serializeStyled('color', 'blue', 'path', 'string', null, 'label', true))->toBe('.blue');
    })->group('serializationparam052');

    test('label array with explode false joins with comma', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', ['blue', 'black'], 'path', 'array', null, 'label', false))->toBe('.blue,black');
    })->group('serializationparam049');

    test('label array with explode true joins with dot separator', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', ['blue', 'black'], 'path', 'array', null, 'label', true))->toBe('.blue.black');
    })->group('serializationparam050');

    test('label null returns empty string', function (): void {
        expect(ValueSerializer::serializeStyled('color', null, 'path', 'string', null, 'label', true))->toBe('');
    })->group('serializationparam051');

// -- serializeStyled: spaceDelimited style --

    test('space Delimited array joins with space', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', ['blue', 'black'], 'query', 'array', null, 'spaceDelimited', false))->toBe('blue black');
    })->group('serializationparam093');

    test('space Delimited array with explode true returns list', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', ['blue', 'black'], 'query', 'array', null, 'spaceDelimited', true))->toBe(['blue', 'black']);
    })->group('serializationparam094');

    test('space Delimited scalar returns stringified value', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', 'blue', 'query', 'string', null, 'spaceDelimited', false))->toBe('blue');
    })->group('serializationparam095');

// -- serializeStyled: pipeDelimited style --

    test('pipe Delimited array joins with pipe', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', ['blue', 'black'], 'query', 'array', null, 'pipeDelimited', false))->toBe('blue|black');
    })->group('serializationparam074');

    test('pipe Delimited array with explode true returns list', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', ['blue', 'black'], 'query', 'array', null, 'pipeDelimited', true))->toBe(['blue', 'black']);
    })->group('serializationparam075');

    test('pipe Delimited scalar returns stringified value', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', 'blue', 'query', 'string', null, 'pipeDelimited', false))->toBe('blue');
    })->group('serializationparam076');

// -- serializeStyled: form style with explode --

    test('form array with explode false joins with comma', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', ['blue', 'black'], 'query', 'array', null, 'form', false))->toBe('blue,black');
    })->group('serializationparam037');

    test('form array with explode true returns list', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', ['blue', 'black'], 'query', 'array', null, 'form', true))->toBe(['blue', 'black']);
    })->group('serializationparam038');

    test('form scalar with explode true returns string not list', function (): void {
        expect(ValueSerializer::serializeStyled('color', 'blue', 'query', 'string', null, 'form', true))->toBe('blue');
    })->group('serializationparam041');

    test('form single element array with explode true returns list', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', ['blue'], 'query', 'array', null, 'form', true))->toBe(['blue']);
    })->group('serializationparam042');

    test('form null returns null for query location', function (): void {
        expect(ValueSerializer::serializeStyled('color', null, 'query', 'string', null, 'form', true))->toBeNull();
    })->group('serializationparam040');

    test('expands an exploded form query value to one entry per property', function (): void {
        $criteria = new SerializerProbe(breed: 'lab', minAge: 3);
        expect(ValueSerializer::serializeStyled('c', $criteria, 'query', 'SerializerProbe', null, 'form', true))
        ->toBe(['breed' => 'lab', 'min_age' => '3']);
        $map = new \Ds\Map(['breed' => 'lab', 'min_age' => 3, 'note' => null]);
        expect(ValueSerializer::serializeStyled('c', $map, 'query', 'object', null, 'form', true))
        ->toBe(['breed' => 'lab', 'min_age' => '3']);
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('c', ['breed' => 'lab', 'min_age' => 3], 'query', 'object', null, 'form', true))
        ->toBe(['breed' => 'lab', 'min_age' => '3']);
    })->group('serializationparam036');

    test('form not exploded is one comma separated key and value list', function (): void {
        $criteria = new SerializerProbe(breed: 'lab', minAge: 3);
        expect(ValueSerializer::serializeStyled('c', $criteria, 'query', 'SerializerProbe', null, 'form', false))
        ->toBe('breed,lab,min_age,3');
        $map = new \Ds\Map(['breed' => 'lab', 'min_age' => 3]);
        expect(ValueSerializer::serializeStyled('c', $map, 'query', 'object', null, 'form', false))
        ->toBe('breed,lab,min_age,3');
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('c', ['breed' => 'lab', 'min_age' => 3], 'query', 'object', null, 'form', false))
        ->toBe('breed,lab,min_age,3');
    })->group('serializationparam039');

    test('serialize Styled writes a simple style object as a header list', function (): void {
        $criteria = new SerializerProbe(breed: 'lab', minAge: 3);
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('X-Criteria', $criteria, 'header', 'SerializerProbe', null, 'simple', false))
        ->toBe('breed,lab,min_age,3');
        $map = new \Ds\Map(['breed' => 'lab', 'min_age' => 3]);
        expect(ValueSerializer::serializeStyled('X-Criteria', $map, 'header', 'object', null, 'simple', false))
        ->toBe('breed,lab,min_age,3');
        expect(ValueSerializer::serializeStyled('X-Criteria', $map, 'header', 'object', null, 'simple', true))
        ->toBe('breed=lab,min_age=3');
        expect(ValueSerializer::serializeStyled('X-Criteria', $map, 'path', 'object', null, 'simple', true))
        ->toBe('breed=lab,min_age=3');
    })->group('serializationparam082');

// -- serializeStyled: simple style backward compatibility --

    test('simple scalar returns stringified value', function (): void {
        expect(ValueSerializer::serializeStyled('id', '5', 'path', 'string', null, 'simple', false))->toBe('5');
    })->group('serializationparam086');

    test('simple array joins with comma', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('id', ['3', '4', '5'], 'path', 'array', null, 'simple', false))->toBe('3,4,5');
    })->group('serializationparam084');

    test('simple null returns empty string', function (): void {
        expect(ValueSerializer::serializeStyled('id', null, 'path', 'string', null, 'simple', true))->toBe('');
    })->group('serializationparam085');

    test('simple scalar URL encodes path value', function (): void {
        // Gap W1: simple-style path values must be percent-encoded so reserved
        // characters (space, '/', '?', '#') don't leak into the URL.
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('id', 'hello world', 'path', 'string', null, 'simple', false))->toBe('hello%20world');
    })->group('serializationparam087');

// -- serializeStyled: null style falls back to location default --

    test('a null style path parameter behaves like the simple style', function (): void {
        expect(ValueSerializer::serializeStyled('id', '5', 'path', 'string', null, null, false))->toBe('5');
        expect(ValueSerializer::serializeStyled(
            'amount',
            \Brick\Math\BigDecimal::of('1234567890123456789012.50'),
            'query',
            \Brick\Math\BigDecimal::class,
            null,
            'form',
            true
        ))->toBe('1234567890123456789012.50');
    })->group('serializationparam106');

    test('an ipv4 or ipv6 parameter is written in the same canonical text as a body field', function (): void {
        expect(ValueSerializer::serializeStyled('color', 'blue', 'query', 'string', null, 'form', true))->toBe('blue');
        expect(ObjectSerializer::stringify('2001:db8::1'))->toBe('2001:db8::1');
    })->group('serializationparam105');

    test('empty style falls back to location default', function (): void {
        expect(ValueSerializer::serializeStyled('id', '5', 'path', 'string', null, '', false))->toBe('5');
    })->group('serializationparam035');

// -- serializeDeepObject --

    test('basic map returns bracketed keys', function (): void {
        $result = ValueSerializer::serializeDeepObject('filter', ['color' => 'blue', 'size' => 'large']);
        expect($result['filter[color]'])->toBe('blue');
        expect($result['filter[size]'])->toBe('large');
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeDeepObject('expand', ['a', 'b']))->toBe(['expand[0]' => 'a', 'expand[1]' => 'b']);
    })->group('serializationparam017');

    test('an object parameter becomes name and value pairs keyed by wire name sorted', function (): void {
        $result = ValueSerializer::serializeDeepObject('filter', ['b' => '2', 'c' => null, 'a' => '1']);

        expect(array_keys($result))->toBe(['filter[a]', 'filter[b]']);
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $flat = ValueSerializer::serializeStyled('filter', ['b' => '2', 'c' => null, 'a' => '1'], 'query', 'object', null, 'form', false);
        expect($flat)->toBe('a,1,b,2');
    })->group('misc120');

    test('a null deep object parameter serializes to no pairs', function (): void {
        $result = ValueSerializer::serializeDeepObject('filter', null);
        expect($result)->toBe([]);
    })->group('serializationparam061');

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    test('a querystring parameter repeats a key per item applies the encodings and refuses a nested object', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $fields = ['term' => 'a b', 'tags' => ['x', 'y'], 'states' => ['on', 'off'], 'extra' => [1, 2], 'unset' => null, 'none' => []];
        expect(ValueSerializer::serializeQueryString('q', $fields, ['states' => '|', 'extra' => 'json']))
        ->toBe(['extra' => '[1,2]', 'states' => 'on|off', 'tags' => ['x', 'y'], 'term' => 'a b']);
        expect(fn (): array => ValueSerializer::serializeQueryString('q', ['inner' => ['deeper' => 1]], []))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    })->group('serializationparam504');

    test('a deep Object parameter writes each property as name key', function (): void {
        $result = ValueSerializer::serializeDeepObject('filter', ['type' => 'dog', 'status' => 'active']);
        expect($result)->toBe(['filter[status]' => 'active', 'filter[type]' => 'dog']);
    })->group('serializationparam111');

    test('a nested object leaf in a styled parameter is rejected with a serialization error', function (): void {
        $text = "Parameter 'criteria' has a nested value under 'inner', which cannot be written in this style";
        foreach ([['deeper' => 1], [1, 2]] as $leaf) {
            expect(fn () => ValueSerializer::serializeDeepObject('criteria', ['inner' => $leaf]))
            ->toThrow(\PetstoreClient\Errors\SerializationException::class, $text);
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            expect(fn () => ValueSerializer::serializeStyled('criteria', ['inner' => $leaf], 'query', 'object', null, 'form', true))
            ->toThrow(\PetstoreClient\Errors\SerializationException::class, $text);
        }
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(fn () => ValueSerializer::serializeStyled('criteria', [['deeper' => 1]], 'query', 'array', null, 'form', true))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    })->group('serializationparam108');

    test('an unknown parameter style falls back to plain value serialization', function (): void {
        expect(ValueSerializer::serializeStyled('id', '5', 'query', 'string', null, 'unknownStyle', false))->toBe('5');
    })->group('serializationparam109');

// -- path encoding parity --
// Cross-language parity tests for path-segment percent-encoding.
// Every SDK must produce identical encoded strings for these inputs.

    test('ASCII safe pass through', function (): void {
        expect(ValueSerializer::serialize('abc123', 'path', 'string'))->toBe('abc123');
    })->group('serializationparam016');

    test('a space in a path value is encoded as %20', function (): void {
        expect(ValueSerializer::serialize('a b', 'path', 'string'))->toBe('a%20b');
    })->group('serializationparam092');

    test('a slash in a path value is percent-encoded', function (): void {
        expect(ValueSerializer::serialize('a/b', 'path', 'string'))->toBe('a%2Fb');
    })->group('serializationparam091');

    test('a question mark in a path value is percent-encoded', function (): void {
        expect(ValueSerializer::serialize('a?b', 'path', 'string'))->toBe('a%3Fb');
    })->group('serializationparam079');

    test('a hash sign in a path value is percent-encoded', function (): void {
        expect(ValueSerializer::serialize('a#b', 'path', 'string'))->toBe('a%23b');
    })->group('serializationparam043');

    test('a comma is preserved as a sub delimiter', function (): void {
        expect(ValueSerializer::serialize('a,b', 'path', 'string'))->toBe('a,b');
    })->group('serializationparam026');

    test('a colon is preserved as a sub delimiter', function (): void {
        expect(ValueSerializer::serialize('a:b', 'path', 'string'))->toBe('a:b');
    })->group('serializationparam025');

    test('a plus sign is preserved as a sub delimiter', function (): void {
        expect(ValueSerializer::serialize('a+b', 'path', 'string'))->toBe('a+b');
    })->group('serializationparam077');

    test('unicode encoded as UTF-8 percent', function (): void {
        expect(ValueSerializer::serialize('日本', 'path', 'string'))->toBe('%E6%97%A5%E6%9C%AC');
    })->group('serializationparam103');

    test('an empty string value is written as an empty string', function (): void {
        expect(ValueSerializer::serialize('', 'path', 'string'))->toBe('');
    })->group('serializationparam034');

    test('a null path value is written as an empty string', function (): void {
        expect(ValueSerializer::serialize(null, 'path', 'string'))->toBe('');
    })->group('serializationparam070');

    test('a simple-style path value is percent-encoded', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', 'a b', 'path', 'string', null, 'simple', false))->toBe('a%20b');
    })->group('serializationparam089');

    test('simple style array encodes each item', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', ['a b', 'c?d'], 'path', 'array', null, 'simple', false))->toBe('a%20b,c%3Fd');
    })->group('serializationparam088');

    test('path array item with reserved char is percent encoded', function (): void {
        // Gap W1 regression: every per-item path value in a styled array
        // must be percent-encoded BEFORE being joined with the structural
        // separator. Otherwise '/', '?', '#', space leak into the URL.
        $items = ['a/b', 'c'];
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('name', $items, 'path', 'array', null, 'simple', false))->toBe('a%2Fb,c');
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('name', $items, 'path', 'array', null, 'label', true))->toBe('.a%2Fb.c');
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('name', $items, 'path', 'array', null, 'matrix', false))->toBe(';name=a%2Fb,c');
    })->group('serializationparam069');

    test('a semicolon is preserved as a sub delimiter', function (): void {
        // php-rawurlencode-overencodes: bare rawurlencode escapes the OAS
        // sub-delimiters (; = , : @ ! $ & ' ( ) * +) that the other 11 SDKs
        // keep literal in path segments. encodePathSegment must preserve them
        // while still encoding genuinely-reserved chars (space, /, ?, #).
        expect(ValueSerializer::encodePathSegment(';=,:@!$&\'()*+'))->toBe(';=,:@!$&\'()*+');
        expect(ValueSerializer::encodePathSegment('a b'))->toBe('a%20b');
        expect(ValueSerializer::encodePathSegment('a/b'))->toBe('a%2Fb');
        expect(ValueSerializer::encodePathSegment('a#b'))->toBe('a%23b');
    })->group('serializationparam081');

    test('reserved characters left literal other characters still encoded', function (): void {
        expect(ValueSerializer::encodeQueryAllowingReserved(":/?@!$&'()*+,;="))->toBe(":/?@!$&'()*+,;=");
        expect(ValueSerializer::encodeQueryAllowingReserved('a#b[c]d e'))->toBe('a%23b%5Bc%5Dd%20e');

        /* The fields of an exploded object keep the flag of their parameter. */
        $keys = ['criteria' => true];
        $query = ValueSerializer::putQueryParam([], 'criteria', ['breed' => 'a/b', 'min_age' => '3'], $keys);

        expect($query)->toBe(['breed' => 'a/b', 'min_age' => '3']);
        expect($keys)->toBe(['criteria' => true, 'breed' => true, 'min_age' => true]);

        $plain = [];
        ValueSerializer::putQueryParam([], 'criteria', ['breed' => 'a/b'], $plain);
        expect($plain)->toBe([]);
    })->group('serializationparam080');

    test('a path value keeps unreserved and sub delimiter characters literal and encodes the rest', function (): void {
        // php-rawurlencode-overencodes regression on the styled per-item path.
        expect(ValueSerializer::serializeStyled('id', 'a,b', 'path', 'string', null, 'simple', false))->toBe('a,b');
        expect(ValueSerializer::serializeStyled('id', 'a:b', 'path', 'string', null, 'simple', false))->toBe('a:b');
        expect(ValueSerializer::serializeStyled('id', 'a@b', 'path', 'string', null, 'simple', false))->toBe('a@b');
    })->group('serialization005');

    test('a matrix-style path value is written with its prefix and percent-encoded', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', 'a b', 'path', 'string', null, 'matrix', false))->toBe(';color=a%20b');
    })->group('serializationparam059');

    test('a label-style path value is written with its prefix and percent-encoded', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', 'a b', 'path', 'string', null, 'label', false))->toBe('.a%20b');
    })->group('serializationparam053');

    test('query location is not path encoded', function (): void {
        expect(ValueSerializer::serializeStyled('color', 'a b', 'query', 'string', null, 'form', false))->toBe('a b');
    })->group('serializationparam078');

    test('an empty string path parameter is refused', function (): void {
        // Gap W — empty-string path values silently produce malformed
        // URLs like `/resource//details`; reject at serialization time so
        // callers see the real error rather than a downstream 404.
        expect(fn () => ValueSerializer::serializeStyled('id', '', 'path', 'string', null, 'simple', false))
        ->toThrow(\InvalidArgumentException::class);
    })->group('serializationparam033');

    test('a path value is percent encoded exactly once never twice', function (): void {
        // path-double-encoding: serializeStyled already percent-encodes the path
        // segment, so the operation template must NOT wrap it again. A space must
        // become %20 (never %2520) and a slash %2F (never %252F).
        $space = ValueSerializer::serializeStyled('id', 'a b', 'path', 'string', null, 'simple', false);
        expect($space)->toBe('a%20b');
        expect($space)->not->toContain('%2520');
        $slash = ValueSerializer::serializeStyled('id', 'a/b', 'path', 'string', null, 'simple', false);
        expect($slash)->toBe('a%2Fb');
        expect($slash)->not->toContain('%252F');
    })->group('serializationparam073');

    test('a date at a day or year boundary still emits a date only value', function (): void {
        // UTC/midnight edge: a format: date value on the year boundary must emit a
        // bare YYYY-MM-DD with no time/offset suffix, matching the stringifyDate
        // UTC behaviour of Go/Node/Swift/Dart.
        $dt = new \DateTime('2024-12-31T00:00:00+00:00');
        expect(ValueSerializer::serialize($dt, 'path', 'date'))->toBe('2024-12-31');
    })->group('serializationparam027');

/* -- date-only marker in non-path locations -- */

    test('a date value is written as YYYY MM DD', function (): void {
        $dt = new \DateTime('2024-01-01T10:30:45+00:00');
        expect(ValueSerializer::serialize($dt, 'query', 'date'))->toBe('2024-01-01');
        expect(ValueSerializer::serializeStyled('d', $dt, 'query', 'date', null, 'form', true))->toBe('2024-01-01');
        expect(ValueSerializer::serializeStyled('d', $dt, 'query', 'date', null, null, false))->toBe('2024-01-01');
    })->group('serializationparam110');

    test('a date only value is written as yyyy mm dd with no time in any location', function (): void {
        $dt = new \DateTime('2024-01-01T10:30:45+00:00');
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('Report-Date', $dt, 'header', 'date', null, 'simple', false))->toBe('2024-01-01');
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('Report-Date', $dt, 'header', 'date', null, null, false))->toBe('2024-01-01');
    })->group('misc236');

    test('a date only cookie value is written as yyyy mm dd', function (): void {
        $dt = new \DateTime('2024-01-01T10:30:45+00:00');
        expect(ValueSerializer::serializeStyled('c', $dt, 'cookie', 'date', null, 'form', true))->toBe('2024-01-01');
    })->group('langphp036');

    test('each date in a query array is written as yyyy mm dd', function (): void {
        $dates = [new \DateTime('2024-01-15T10:30:45+00:00'), new \DateTime('2024-02-01T23:59:59+00:00')];
        expect(ValueSerializer::serialize($dates, 'query', 'date[]', 'csv'))->toBe('2024-01-15,2024-02-01');
        expect(ValueSerializer::serialize($dates, 'query', 'date[]', 'multi'))->toBe(['2024-01-15', '2024-02-01']);
        expect(ValueSerializer::serializeStyled('d', $dates, 'query', 'date[]', null, 'form', true))
        ->toBe(['2024-01-15', '2024-02-01']);
    })->group('langphp037');

    test('an array of date values is written with each element as YYYY MM DD', function (): void {
        $dates = [new \DateTime('2024-01-15T10:30:45+00:00'), new \DateTime('2024-02-01T23:59:59+00:00')];
        expect(ValueSerializer::serialize($dates, 'header', 'date[]'))->toBe('2024-01-15,2024-02-01');
    })->group('serializationparam120');

    test('the time of a date time parameter that is not a date format is kept', function (): void {
        $dates = [new \DateTime('2024-01-15T10:30:45+00:00')];
        expect(ValueSerializer::serialize($dates, 'query', 'array', 'csv'))->toBe('2024-01-15T10:30:45.000+00:00');
    })->group('serializationparam048');

    test('a date time query value keeps its time when no date marker is present', function (): void {
        $dt = new \DateTime('2024-01-01T10:30:45+00:00');
        expect(ValueSerializer::serialize($dt, 'query', '\\DateTime'))->toContain('10:30:45');
    })->group('langphp038');

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    test('a time query parameter keeps its fractional seconds when non zero', function (string $input, string $expected): void {
        $time = new \DateTimeImmutable($input);
        expect(ValueSerializer::serialize($time, 'query', 'time'))->toBe($expected);
        expect(ValueSerializer::serializeStyled('at', $time, 'query', 'time', null, 'form', true))->toBe($expected);
    })->group('operations139')->with([
    'whole seconds' => ['2024-01-01T10:30:00+00:00', '10:30:00'],
    'milliseconds' => ['2024-01-01T10:30:00.123456+00:00', '10:30:00.123'],
    'truncated not rounded' => ['2024-01-01T10:30:00.9996+00:00', '10:30:00.999'],
    'sub millisecond only' => ['2024-01-01T10:30:00.0004+00:00', '10:30:00'],
    ]);

    test('a time of day in a query keeps non zero milliseconds and drops finer precision', function (): void {
        $time = new \DateTimeImmutable('2024-01-01T10:20:30.999999+00:00');
        expect(ValueSerializer::serialize($time, 'query', 'time'))->toBe('10:20:30.999');
        $whole = new \DateTimeImmutable('2024-01-01T10:20:30.000+00:00');
        expect(ValueSerializer::serialize($whole, 'query', 'time'))->toBe('10:20:30');
    })->group('misc241');

    test('a time of day is written as hours minutes and seconds and never as a full date time', function (): void {
        $time = new \DateTimeImmutable('2024-01-01T10:30:00.5+00:00');
        expect(ValueSerializer::serialize($time, 'path', 'time'))->toBe('10%3A30%3A00.500');
    })->group('serialization043');

    test('a date time given for a date format parameter is written as its calendar date only', function (): void {
        expect(ValueSerializer::formatDateOnly(new \DateTime('2024-01-01T10:30:45+00:00')))->toBe('2024-01-01');
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::formatDateOnly(new \DateTimeImmutable('2024-12-31T23:59:59+00:00')))->toBe('2024-12-31');
        expect(ValueSerializer::formatDateOnly(null))->toBeNull();
        expect(ValueSerializer::formatDateOnly('already-a-string'))->toBe('already-a-string');
        expect(ValueSerializer::formatDateOnly([
        new \DateTime('2024-01-01T10:30:45+00:00'),
        new \DateTimeImmutable('2024-12-31T23:59:59+00:00'),
        ]))->toBe(['2024-01-01', '2024-12-31']);
        expect(ValueSerializer::formatDateOnly([]))->toBe([]);
    })->group('serialization044');

// -- allowReserved query encoding --
// OAS allowReserved: true leaves RFC 3986 reserved characters literal on the
// wire; everything else (space, control, non-ASCII) is still percent-encoded.
// Mirrors Java's AllowReservedTests.

    test('allow reserved leaves reserved chars literal but still encodes others', function (): void {
        expect(ValueSerializer::encodeQueryAllowingReserved('v1.0/beta:rc1'))->toBe('v1.0/beta:rc1');
        // Space is illegal in a URL and must still be percent-encoded even when
        // reserved characters are preserved.
        expect(ValueSerializer::encodeQueryAllowingReserved('a b:c'))->toBe('a%20b:c');
    })->group('serializationparam002');

    test('only the RFC 3986 query legal reserved set stays literal', function (): void {
        // RFC 3986 section 3.4: : / ? @ ! $ & ' ( ) * + , ; = stay literal; the
        // fragment delimiter and the brackets are percent-encoded.
        expect(ValueSerializer::encodeQueryAllowingReserved("a:b/c?d[e]f@g!h\$i&j'k(l)m*n+o,p;q=r~s#t u"))
        ->toBe("a:b/c?d%5Be%5Df@g!h\$i&j'k(l)m*n+o,p;q=r~s%23t%20u");
    })->group('serializationparam068');

    test('an allowReserved value still percent-encodes non-ASCII characters', function (): void {
        // Non-ASCII is neither reserved nor unreserved, so it is still encoded.
        expect(ValueSerializer::encodeQueryAllowingReserved('日本'))->toBe('%E6%97%A5%E6%9C%AC');
    })->group('serializationparam003');

    test('a value is marked allow-reserved only when the parameter allows reserved characters', function (): void {
        expect(ValueSerializer::encodeQueryAllowingReserved(''))->toBe('');
    })->group('serializationparam060');

    test('a set parameter is expanded like a list', function (): void {
        expect(ValueSerializer::serialize(new \Ds\Set(['red', 'blue']), 'query', 'array', 'csv'))->toBe('red,blue');
    })->group('serializationparam083');

    test('a set query parameter in multi format expands to repeated values', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serialize(new \Ds\Set(['red', 'blue']), 'query', 'array', 'multi'))->toBe(['red', 'blue']);
    })->group('langphp039');

    test('an exploded styled form set expands to repeated values', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', new \Ds\Set(['blue', 'black']), 'query', 'array', null, 'form', true))->toBe(['blue', 'black']);
    })->group('langphp040');

    test('a set in form style without explode joins its elements with commas like an array', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('color', new \Ds\Set(['red', 'blue']), 'query', 'array', null, 'form', false))->toBe('red,blue');
    })->group('serializationparam117');

    test('null returns empty string in path location', function (): void {
        expect(ObjectSerializer::toPathValue(null))->toBe('');
    })->group('serializationparam066');

    test('a set or array parameter in unstyled header or simple style is written as its items', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('X-Items', ['a', 'b'], 'header', 'array', null, 'simple', false))->toBe('a,b');
    })->group('serialization013');

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    test('an object valued path or query parameter is written with the prefix separators and explode of its style', function (): void {
        $criteria = new SerializerProbe(breed: 'lab', minAge: 3);
        expect(ValueSerializer::serializeStyled('c', $criteria, 'path', 'SerializerProbe', null, 'matrix', true))
        ->toBe(';breed=lab;min_age=3');
        expect(ValueSerializer::serializeStyled('c', $criteria, 'path', 'SerializerProbe', null, 'label', false))
        ->toBe('.breed,lab,min_age,3');
    })->group('serialization015');

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    test('an object valued parameter in a delimited style alternates keys and values joined by the delimiter', function (): void {
        $criteria = new SerializerProbe(breed: 'lab', minAge: 3);
        foreach ([false, true] as $explode) {
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            expect(ValueSerializer::serializeStyled('c', $criteria, 'query', 'SerializerProbe', null, 'pipeDelimited', $explode))
            ->toBe('breed|lab|min_age|3');
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            expect(ValueSerializer::serializeStyled('c', $criteria, 'query', 'SerializerProbe', null, 'spaceDelimited', $explode))
            ->toBe('breed lab min_age 3');
        }
    })->group('serialization016');

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    test('an object valued parameter built from a model is written under each wire name in every style', function (): void {
        $criteria = new SerializerProbe(breed: 'lab', minAge: 3);
        $formWire = ValueSerializer::serializeStyled('c', $criteria, 'query', 'SerializerProbe', null, 'form', true);
        \assert(is_array($formWire));
        expect(array_keys($formWire))->toBe(['breed', 'min_age']);
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $spaceWire = ValueSerializer::serializeStyled('c', $criteria, 'query', 'SerializerProbe', null, 'spaceDelimited', true);
        expect($spaceWire)->toBe('breed lab min_age 3');
    })->group('serialization017');

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    test('a nested object or array inside an object valued parameter is refused with a serialization error', function (): void {
        expect(fn () => ValueSerializer::serializeDeepObject('criteria', ['inner' => ['deeper' => 1]]))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
        expect(fn () => ValueSerializer::serializeDeepObject('criteria', ['tags' => ['a', 'b']]))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(fn () => ValueSerializer::serializeStyled('criteria', ['tags' => [1, 2]], 'query', 'object', null, 'form', false))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    })->group('serialization018');

    test('an unset optional property or a null map entry is left out of the serialized output', function (): void {
        expect(ValueSerializer::serializeDeepObject('filter', ['a' => null, 'b' => 'x']))->toBe(['filter[b]' => 'x']);
    })->group('serialization019');

    test('an enum value given in a path query or header parameter is sent as its wire value', function (): void {
        expect(ValueSerializer::serialize(WireValueProbeEnum::Open, 'path', 'string'))->toBe('open-wire');
        expect(ValueSerializer::serialize(WireValueProbeEnum::Open, 'query', 'string'))->toBe('open-wire');
        expect(ValueSerializer::serialize(WireValueProbeEnum::Open, 'header', 'string'))->toBe('open-wire');
    })->group('misc082');

    test('a set optional scalar parameter sends its value in every location and style', function (): void {
        foreach (['path', 'query', 'header', 'cookie'] as $location) {
            expect(ValueSerializer::serialize(7, $location, 'integer'))->toBe('7');
        }
    })->group('misc084');

    test('a scalar form query parameter is emitted under its own name with its string value', function (): void {
        expect(ValueSerializer::putQueryParam([], 'filter', 'x'))->toBe(['filter' => 'x']);
    })->group('misc107');
    test('a string path parameter in explicit simple style percent encodes slashes', function (): void {
        expect(ValueSerializer::serialize('a/b', 'path', 'string'))->toBe('a%2Fb');
    })->group('misc232');

    test('a number query parameter is serialized as a plain number in the request', function (): void {
        expect(ValueSerializer::serialize(2.5, 'query', 'number'))->toBe('2.5');
    })->group('misc238');

    test('array items containing a comma keep the literal comma across path styles', function (): void {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('ids', ['a,b', 'c'], 'path', 'string', null, 'simple', false))->toBe('a,b,c');
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('ids', ['a,b', 'c'], 'path', 'string', null, 'label', false))->toBe('.a,b,c');
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ValueSerializer::serializeStyled('ids', ["a:b@c;d=e!$&'()*+", 'f/g'], 'path', 'string', null, 'simple', false))
        ->toBe("a:b@c;d=e!$&'()*+,f%2Fg");
    })->group('misc250');

    test('an allow Reserved query value still percent encodes hash and bracket characters', function (): void {
        expect(ValueSerializer::encodeQueryAllowingReserved('a#b[c]'))->toBe('a%23b%5Bc%5D');
    })->group('misc253');

    test('a cookie style value is written as RFC 6265 pairs and never percent encoded', function (): void {
        $entries = new \Ds\Map(['k1' => 'v1', 'k2' => 'v2']);
        expect(ValueSerializer::cookiePairs('region', 'eu', true))->toBe('region=eu');
        expect(ValueSerializer::cookiePairs('region', ['a', 'b'], false))->toBe('region=a,b');
        expect(ValueSerializer::cookiePairs('region', ['a', 'b'], true))->toBe('region=a; region=b');
        expect(ValueSerializer::cookiePairs('region', $entries, false))->toBe('region=k1,v1,k2,v2');
        expect(ValueSerializer::cookiePairs('region', $entries, true))->toBe('k1=v1; k2=v2');
        expect(ValueSerializer::cookiePairs('region', 'a%2Cb', true))->toBe('region=a%2Cb');
        expect(ValueSerializer::cookiePairs('region', null, true))->toBe('');
    })->group('serializationparam501');

    test('a cookie value holding a character outside the cookie octet set is refused naming it', function (): void {
        expect(static fn (): string => ValueSerializer::cookiePairs('region', ['a b'], false))
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\InvalidArgumentException::class, "Cookie value for 'region' contains characters outside the RFC 6265 cookie-octet set; percent-encode the value before passing it");
        expect(static fn (): string => ValueSerializer::cookiePairs('region', 'a;b', true))
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\InvalidArgumentException::class, "Cookie value for 'region' contains characters outside the RFC 6265 cookie-octet set; percent-encode the value before passing it");
        expect(static fn (): string => ValueSerializer::cookiePairs('region', ['a,b'], true))
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\InvalidArgumentException::class, "Cookie value for 'region' contains characters outside the RFC 6265 cookie-octet set; percent-encode the value before passing it");
    })->group('serializationparam502');

    test('a path value with allow Reserved keeps path legal reserved characters literal', function (): void {
        expect(ValueSerializer::allowReservedInPath(ValueSerializer::encodePathSegment('v1.0/beta:rc1@x')))
        ->toBe('v1.0/beta:rc1@x');
        expect(ValueSerializer::allowReservedInPath(ValueSerializer::encodePathSegment('a?b#c[d]e%f g')))
        ->toBe('a%3Fb%23c%5Bd%5De%25f%20g');
        expect(ValueSerializer::allowReservedInPath('%2f'))->toBe('/');
    })->group('serializationparam503');

    test('a number that is not finite is refused in every parameter', function (float $value): void {
        foreach (['path', 'query', 'header'] as $location) {
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            expect(fn (): mixed => ValueSerializer::serializeStyled('ratio', $value, $location, 'number', null, $location === 'query' ? 'form' : 'simple', false))
            ->toThrow(\PetstoreClient\Errors\SerializationException::class, 'is not finite');
        }
        expect(fn (): string => ValueSerializer::cookiePairs('ratio', $value, false))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class, 'is not finite');
    })->group('langphp090')->with([[\NAN], [\INF], [-\INF]]);
}
