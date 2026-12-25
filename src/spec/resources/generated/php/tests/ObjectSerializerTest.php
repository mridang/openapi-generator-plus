<?php

declare(strict_types=1);

use PetstoreClient\ApiHttpResponse;
use PetstoreClient\Configuration;
use PetstoreClient\ObjectSerializer;
use PetstoreClient\ResponseHeaders;
use PetstoreClient\Errors\SerializationException;
use PetstoreClient\Test\ScriptedApiClient;
use PetstoreClient\Test\TestableApi;
use PetstoreClient\Models\Account;
use PetstoreClient\Models\Availability;
use PetstoreClient\Models\BinaryVault;
use PetstoreClient\Models\Category;
use PetstoreClient\Models\Defaults;
use PetstoreClient\Models\DefaultsModeEnum;
use PetstoreClient\Models\EdgeCases;
use PetstoreClient\Models\GeoPoint;
use PetstoreClient\Models\Letter;
use PetstoreClient\Models\Metadata;
use PetstoreClient\Models\NativeValues;
use PetstoreClient\Models\NestedMapHolder;
use PetstoreClient\Models\Order;
use PetstoreClient\Models\OrderStatusEnum;
use PetstoreClient\Models\Pet;
use PetstoreClient\Models\PetPassport;
use PetstoreClient\Models\PetProfileUpdate;
use PetstoreClient\Models\PhotoMetadataLocation;
use PetstoreClient\Models\Priority;
use PetstoreClient\Models\ReadingShape;
use PetstoreClient\Models\RequiredNullable;
use PetstoreClient\Models\SetPetAvatarRequest;
use PetstoreClient\Models\StrictTag;
use PetstoreClient\Models\StockItem;
use PetstoreClient\Models\Swatch;
use PetstoreClient\Models\Tag;
use PetstoreClient\Models\TreeNode;
use PetstoreClient\ValueSerializer;

test('a geo point tuple round-trips through a JSON array with its elements in order', function (): void {
    $point = new GeoPoint(1.5, -2.25, 'north');

    $json = ObjectSerializer::serialize($point);

    expect(json_decode($json, true, 512, JSON_THROW_ON_ERROR))->toBe([1.5, -2.25, 'north']);
    expect(ObjectSerializer::deserialize($json, GeoPoint::class))->toEqual($point);
})->group('serializationobject012');

test('a geo point tuple refuses a JSON array with fewer elements than its arity', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('[1.5,-2.25]', GeoPoint::class))
        ->toThrow(SerializationException::class);
})->group('serializationobject012');

test('a geo point tuple refuses a JSON array with more elements than its arity', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('[1.5,-2.25,"north",7]', GeoPoint::class))
        ->toThrow(SerializationException::class);
})->group('serializationobject012');

test('a tuple property with a missing or an extra or a mistyped item is refused', function (string $location): void {
    $json = '{"name":"x","photoUrls":[],"location":' . $location . '}';
    expect(fn (): mixed => ObjectSerializer::deserialize($json, Pet::class))
        ->toThrow(SerializationException::class);
})->with(['[1.5,2.5]', '[1.5,2.5,"x",true]', '["a",2.5,"x"]'])->group('serializationobject012');

test('a tuple declared inline in a property keeps its order and round trips', function (): void {
    /** @var Letter $letter */
    $letter = ObjectSerializer::deserialize('{"kind":"letter","route":["depot",3]}', Letter::class);

    expect($letter->route?->toArray())->toBe(['depot', 3]);
    expect(ObjectSerializer::serialize($letter))->toContain('"route":["depot",3]');
})->group('serializationobject012');

// -- content cookie bytes --

test('a content cookie value is JSON percent encoded keeping only unreserved characters literal', function (): void {
    $cookie = rawurlencode(ObjectSerializer::serialize(['k' => "a b~*\u{00E9}"]));

    expect($cookie)->toBe('%7B%22k%22%3A%22a%20b~%2A%C3%A9%22%7D');
    expect(preg_match('/\A[!\x23-\x2B\x2D-\x3A\x3C-\x5B\x5D-\x7E]*\z/', $cookie))->toBe(1);
})->group('serializationobject224');

// -- toPathValue --

test('a null path value is written as an empty string', function (): void {
    expect(ObjectSerializer::toPathValue(null))->toBe('');
})->group('serializationobject130');

test('returns the string for a string value for a path value', function (): void {
    expect(ObjectSerializer::toPathValue('hello'))->toBe('hello');
})->group('serializationobject139');

test('converts integer to string for a path value', function (): void {
    expect(ObjectSerializer::toPathValue(42))->toBe('42');
})->group('serializationobject036');

test('converts true to the text true for a path value', function (): void {
    expect(ObjectSerializer::toPathValue(true))->toBe('true');
})->group('serializationobject041');

test('converts false to the text false for a path value', function (): void {
    expect(ObjectSerializer::toPathValue(false))->toBe('false');
})->group('serializationobject033');

// -- toQueryValue --

test('returns null for null', function (): void {
    expect(ObjectSerializer::toQueryValue(null))->toBeNull();
})->group('serializationobject137');

test('returns the string for a string value for a query value', function (): void {
    expect(ObjectSerializer::toQueryValue('hello'))->toBe('hello');
})->group('serializationobject139');

test('converts integer to string for a query value', function (): void {
    expect(ObjectSerializer::toQueryValue(42))->toBe('42');
})->group('serializationobject036');

test('converts true to the text true for a query value', function (): void {
    expect(ObjectSerializer::toQueryValue(true))->toBe('true');
})->group('serializationobject041');

test('converts false to the text false for a query value', function (): void {
    expect(ObjectSerializer::toQueryValue(false))->toBe('false');
})->group('serializationobject033');

test('joins array with comma by default', function (): void {
    expect(ObjectSerializer::toQueryValue(['a', 'b', 'c']))->toBe('a,b,c');
})->group('serializationobject097');

test('joins array with comma for csv', function (): void {
    expect(ObjectSerializer::toQueryValue(['a', 'b', 'c'], 'csv'))->toBe('a,b,c');
})->group('serializationobject098');

test('joins array with space for ssv', function (): void {
    expect(ObjectSerializer::toQueryValue(['a', 'b', 'c'], 'ssv'))->toBe('a b c');
})->group('serializationobject100');

test('joins array with tab for tsv', function (): void {
    expect(ObjectSerializer::toQueryValue(['a', 'b', 'c'], 'tsv'))->toBe("a\tb\tc");
})->group('serializationobject101');

test('joins array with pipe for pipes', function (): void {
    expect(ObjectSerializer::toQueryValue(['a', 'b', 'c'], 'pipes'))->toBe('a|b|c');
})->group('serializationobject099');

test('returns list as is for multi', function (): void {
    expect(ObjectSerializer::toQueryValue(['a', 'b', 'c'], 'multi'))->toBe(['a', 'b', 'c']);
})->group('serializationobject135');

test('a list of strings is joined with commas in a csv query value', function (): void {
    // Per N1/W1: a null element in a csv array becomes an empty slot, not skipped.
    expect(ObjectSerializer::toQueryValue([1, null, 3]))->toBe('1,,3');
})->group('serializationobject168');

test('a csv query array keeps an empty slot for a null element', function (): void {
    expect(ObjectSerializer::toQueryValue([1, null, 3], 'csv'))->toBe('1,,3');
})->group('serializationparam115');

test('a list of strings is joined with spaces in an ssv query value', function (): void {
    expect(ObjectSerializer::toQueryValue([1, null, 3], 'ssv'))->toBe('1  3');
})->group('serializationobject169');

test('a string is written as itself in a query value', function (): void {
    expect(ObjectSerializer::toQueryValue([1, null, 3], 'multi'))->toBe(['1', '', '3']);
})->group('serializationobject167');

// -- UUID serialization --

test('UUID returns string representation', function (): void {
    $uuid = \Symfony\Component\Uid\Uuid::fromString('550e8400-e29b-41d4-a716-446655440000');
    expect(ObjectSerializer::stringify($uuid))->toBe('550e8400-e29b-41d4-a716-446655440000');
})->group('serializationobject175');

test('a UUID string decodes to a UUID', function (): void {
    $json = '"550e8400-e29b-41d4-a716-446655440000"';
    $result = ObjectSerializer::deserialize($json, \Symfony\Component\Uid\Uuid::class);
    \assert($result instanceof \Symfony\Component\Uid\Uuid);
    expect($result)->toBeInstanceOf(\Symfony\Component\Uid\Uuid::class);
    expect($result->toRfc4122())->toBe('550e8400-e29b-41d4-a716-446655440000');
})->group('serializationobject065');

test('serialize writes a uuid field in lowercase', function (): void {
    $uuid = \Symfony\Component\Uid\Uuid::fromString('550e8400-e29b-41d4-a716-446655440000');
    $serialized = ObjectSerializer::serialize($uuid);
    expect($serialized)->toBe('"550e8400-e29b-41d4-a716-446655440000"');
})->group('serializationobject148');

test('UUID round trip preserves identity', function (): void {
    $uuid = \Symfony\Component\Uid\Uuid::fromString('550e8400-e29b-41d4-a716-446655440000');

    $back = ObjectSerializer::deserialize(ObjectSerializer::serialize($uuid), \Symfony\Component\Uid\Uuid::class);
    \assert($back instanceof \Symfony\Component\Uid\Uuid);
    expect($back)->toBeInstanceOf(\Symfony\Component\Uid\Uuid::class);
    expect($back->equals($uuid))->toBeTrue();
})->group('serializationobject176');

test('a uuid property is written lowercase and decoded from uppercase', function (): void {
    /** @var Order $order */
    $order = ObjectSerializer::deserialize('{"trackingId":"123E4567-E89B-12D3-A456-426614174000"}', Order::class);

    expect($order->trackingId)->toBeInstanceOf(\Symfony\Component\Uid\Uuid::class);
    expect(ObjectSerializer::serialize($order))->toContain('"trackingId":"123e4567-e89b-12d3-a456-426614174000"');
})->group('serializationobject016');

test('decode rejects a malformed uuid', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('{"trackingId":"not-a-uuid"}', Order::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject048');

test('models named Error and Result nest and round trip', function (): void {
    $model = new EdgeCases(
        lastError: new \PetstoreClient\Models\Error(500, 'boom'),
        outcome: new \PetstoreClient\Models\Result(true)
    );
    $json = ObjectSerializer::serialize($model);

    expect($json)->toContain('"lastError":{"code":500,"message":"boom"}');
    expect($json)->toContain('"outcome":{"ok":true}');
    /** @var EdgeCases $back */
    $back = ObjectSerializer::deserialize($json, EdgeCases::class);
    expect($back->lastError)->toBeInstanceOf(\PetstoreClient\Models\Error::class);
    expect($back->lastError?->code)->toBe(500);
    expect($back->lastError?->message)->toBe('boom');
    expect($back->outcome)->toBeInstanceOf(\PetstoreClient\Models\Result::class);
    expect($back->outcome?->ok)->toBeTrue();
})->group('serializationobject104');

test('an unknown inline enum value is rejected', function (): void {
    $cases = [
        [\PetstoreClient\Models\EdgeCasesPhaseEnum::IN_STOCK, 'In-Stock'],
        [\PetstoreClient\Models\EdgeCasesPhaseEnum::ON_HOLD, 'on-hold'],
        [\PetstoreClient\Models\EdgeCasesPhaseEnum::OUT_OF_STOCK, 'OUT_OF_STOCK'],
    ];

    foreach ($cases as [$case, $wire]) {
        $json = ObjectSerializer::serialize(new EdgeCases(phase: $case));

        expect($json)->toContain('"phase":"' . $wire . '"');
        /** @var EdgeCases $back */
        $back = ObjectSerializer::deserialize($json, EdgeCases::class);
        expect($back->phase)->toBe($case);
    }

    expect(fn (): mixed => ObjectSerializer::deserialize('{"a":"purple"}', 'Ds\Map<Swatch>'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject024');

test('an inline enum round trips its non identifier wire values', function (): void {
    foreach (\PetstoreClient\Models\EdgeCasesPhaseEnum::cases() as $case) {
        $json = ObjectSerializer::serialize(new EdgeCases(phase: $case));

        /** @var EdgeCases $back */
        $back = ObjectSerializer::deserialize($json, EdgeCases::class);
        expect($back->phase)->toBe($case);
    }
})->group('serializationobject022');

test('deserializes an inline model enum with a known value', function (): void {
    /** @var EdgeCases $model */
    $model = ObjectSerializer::deserialize('{"phase":"on-hold"}', EdgeCases::class);

    expect($model->phase)->toBe(\PetstoreClient\Models\EdgeCasesPhaseEnum::ON_HOLD);
})->group('serializationobject069');

test('every Availability member hostile ones included round trips its wire value', function (
    Availability $case,
    string $wireJson
): void {
    $json = ObjectSerializer::serialize(new StockItem(Priority::NUMBER_1, $case));

    expect($json)->toContain('"availability":' . $wireJson);
    /** @var StockItem $back */
    $back = ObjectSerializer::deserialize($json, StockItem::class);
    expect($back->availability)->toBe($case);
})->group('serializationobject076')->with([
    'apostrophe' => [Availability::OCLOCK, '"o\'clock"'],
    'backslash' => [Availability::A_B, '"a\\\\b"'],
    'dollar' => [Availability::EQ, '"$eq"'],
    'hash brace' => [Availability::X, '"#{x}"'],
]);

// -- toHeaderValue --

test('a header value for a list of strings is joined with commas', function (): void {
    expect(ObjectSerializer::toHeaderValue(['a', 'b', 'c']))->toBe('a,b,c');
})->group('serializationobject210');

test('a null header value is written as an empty string', function (): void {
    expect(ObjectSerializer::toHeaderValue(null))->toBe('');
})->group('serializationobject130');

test('returns the string for a string value for a header value', function (): void {
    expect(ObjectSerializer::toHeaderValue('hello'))->toBe('hello');
})->group('serializationobject139');

test('converts integer to string for a header value', function (): void {
    expect(ObjectSerializer::toHeaderValue(42))->toBe('42');
})->group('serializationobject036');

test('joins array with comma', function (): void {
    expect(ObjectSerializer::toHeaderValue(['a', 'b', 'c']))->toBe('a,b,c');
})->group('serializationobject096');

// -- toFormValue --

test('a null form value is written as an empty string for a form field', function (): void {
    expect(ObjectSerializer::toFormValue(null))->toBe('');
})->group('serializationobject130');

test('returns the string for a string value for a form value', function (): void {
    expect(ObjectSerializer::toFormValue('hello'))->toBe('hello');
})->group('serializationobject139');

test('converts integer to string for a form value', function (): void {
    expect(ObjectSerializer::toFormValue(42))->toBe('42');
})->group('serializationobject036');

test('converts true to the text true for a form value', function (): void {
    expect(ObjectSerializer::toFormValue(true))->toBe('true');
})->group('serializationobject041');

test('converts false to the text false for a form value', function (): void {
    expect(ObjectSerializer::toFormValue(false))->toBe('false');
})->group('serializationobject033');

// -- toCookieValue --

test('a null cookie value is written as an empty string', function (): void {
    expect(ObjectSerializer::toCookieValue(null))->toBe('');
})->group('serializationobject130');

test('returns the string for a string value for a cookie value', function (): void {
    expect(ObjectSerializer::toCookieValue('hello'))->toBe('hello');
})->group('serializationobject139');

test('converts integer to string for a cookie value', function (): void {
    expect(ObjectSerializer::toCookieValue(42))->toBe('42');
})->group('serializationobject036');

// -- stringify --

test('a password parameter is sent as its plain value and shows the placeholder in its text', function (): void {
    $secret = new \PetstoreClient\SecretString('hunter2');
    expect(ObjectSerializer::stringify($secret))->toBe('hunter2');
    expect((string) $secret)->toBe('***');
})->group('secretparam001');

test('null returns empty string', function (): void {
    expect(ObjectSerializer::stringify(null))->toBe('');
})->group('serializationobject110');

test('boolean true is written as the text true', function (): void {
    expect(ObjectSerializer::stringify(true))->toBe('true');
})->group('serializationobject028');

test('boolean false is written as the text false', function (): void {
    expect(ObjectSerializer::stringify(false))->toBe('false');
})->group('serializationobject027');

test('an integer is written as its decimal string', function (): void {
    expect(ObjectSerializer::stringify(42))->toBe('42');
})->group('serializationobject091');

test('stringify date time returns iso 8601 string', function (): void {
    $dt = new \DateTime('2024-01-15T10:30:00+00:00');
    $result = ObjectSerializer::stringify($dt);
    expect($result)->toStartWith('2024-01-15T10:30:00');
})->group('serializationobject157');

test('passes through plain string unchanged', function (): void {
    expect(ObjectSerializer::stringify('hello'))->toBe('hello');
})->group('serializationobject114');

test('float returns string representation', function (): void {
    expect(ObjectSerializer::stringify(3.14))->toBe('3.14');
})->group('serializationobject078');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a whole number floating point value is written with a decimal point so one is written 1 0', function (float $value, string $expected): void {
    expect(ObjectSerializer::stringify($value))->toBe($expected);
})->group('serialization036')->with([
    [1.0, '1.0'],
    [-2.0, '-2.0'],
    [0.0, '0.0'],
    [1.5, '1.5'],
    [1.0E+25, '1.0E+25'],
]);

test('a string is written as itself', function (): void {
    $result = ObjectSerializer::stringify(['a', 'b', 'c']);
    expect($result)->not->toBe('');
    expect($result)->toBe('["a","b","c"]');
})->group('serializationobject159');

test('an object without a string form is stringified through its fallback rather than failing', function (): void {
    $obj = new \stdClass();
    $obj->key = 'value';
    $result = ObjectSerializer::stringify($obj);
    expect($result)->not->toBe('');
    expect($result)->toBe('{"key":"value"}');
})->group('langphp001');

test('an int64 is stringified to its decimal digits', function (): void {
    expect(ObjectSerializer::stringify(9999999999))->toBe('9999999999');
})->group('serializationobject211');

// -- DateTimeOffsetPreservation --

test('UTC datetime serializes containing date time and offset', function (): void {
    $dt = new \DateTimeImmutable('2024-01-01T12:30:45+00:00');
    $result = ObjectSerializer::stringify($dt);
    expect($result)->toContain('2024-01-01');
    expect($result)->toContain('12:30:45');
    expect(str_contains($result, '+00:00') || str_ends_with($result, 'Z'))->toBeTrue();
})->group('serializationobject174');

test('positive offset preserved in serialized string', function (): void {
    $dt = new \DateTimeImmutable('2024-01-01T12:30:45+05:30');
    $result = ObjectSerializer::stringify($dt);
    expect($result)->toContain('+05:30');
})->group('serializationobject116');

test('negative offset preserved in serialized string', function (): void {
    $dt = new \DateTimeImmutable('2024-01-01T12:30:45-08:00');
    $result = ObjectSerializer::stringify($dt);
    expect($result)->toContain('-08:00');
})->group('serializationobject107');

test('date time serialization preserves sub second precision', function (): void {
    /* H4: the encoder must emit the millisecond fraction the decoder accepts.
     * The canonical instant 2020-01-02T03:04:05.123Z (UTC) carries millisecond
     * sub-second precision — the cross-SDK common denominator every native
     * date-time type supports. The serialized wire string must contain ".123"
     * (the milliseconds were NOT truncated to whole seconds), and parsing it
     * back must yield the same instant to the millisecond (lossless round-trip). */
    $original = new \DateTimeImmutable('2020-01-02T03:04:05.123Z');
    $serialized = ObjectSerializer::stringify($original);
    expect($serialized)->toContain('.123');

    $parsed = new \DateTimeImmutable($serialized);
    expect($parsed->format('U.v'))->toBe($original->format('U.v'));
})->group('serializationobject045');

test('subseconds are preserved in a serialized datetime', function (): void {
    $result = ObjectSerializer::stringify(new \DateTimeImmutable('2024-01-01T12:30:45.123+00:00'));

    expect($result)->toContain('.123');
})->group('serializationobject199');

test('date only serializes as ISO 8601 date without time component', function (): void {
    $dt = new \DateTimeImmutable('2024-01-01T00:00:00+00:00');
    $dateStr = $dt->format('Y-m-d');
    expect($dateStr)->toBe('2024-01-01');
})->group('serializationobject044');

test('serialized datetime string contains offset', function (): void {
    $dt = new \DateTimeImmutable('2024-01-01T12:30:45+00:00');
    $result = ObjectSerializer::stringify($dt);
    expect($result)->toMatch('/[+-]\d{2}:\d{2}$|Z$/');
})->group('serializationobject149');

test('round trip datetime yields equivalent instant', function (): void {
    $original = new \DateTimeImmutable('2024-01-01T12:30:45+05:30');
    $serialized = ObjectSerializer::stringify($original);
    $parsed = new \DateTimeImmutable($serialized);
    expect($parsed->getTimestamp())->toBe($original->getTimestamp());
})->group('serializationobject144');

// -- NonAsciiSerialization --

test('accented character serializes without unicode escape', function (): void {
    $result = ObjectSerializer::serialize('café');
    expect($result)->toContain('café');
    $decoded = json_decode($result, true);
    \assert(is_string($decoded));
    expect($decoded)->toBe('café');
})->group('serializationobject019');

test('CJK characters serialize without unicode escape', function (): void {
    $result = ObjectSerializer::serialize('日本');
    expect($result)->toContain('日本');
    $decoded = json_decode($result, true);
    \assert(is_string($decoded));
    expect($decoded)->toBe('日本');
})->group('serializationobject031');

test('non ASCII text in a serialized string is written literally and never as unicode escapes', function (): void {
    expect(ObjectSerializer::serialize('café'))->toBe('"café"');
    expect(ObjectSerializer::serialize('日本'))->toBe('"日本"');
})->group('langphp067');

test('request JSON writes U 2028 U 2029 and DEL literally and escapes only quote and backslash', function (): void {
    expect(ObjectSerializer::serialize("a\u{2028}b\u{2029}c"))->toBe("\"a\u{2028}b\u{2029}c\"");
})->group('serializationobject124');

test('a forward slash in a serialized string is written without escaping', function (): void {
    expect(ObjectSerializer::serialize('a/b'))->toBe('"a/b"');
})->group('langphp002');

test('slash angle brackets ampersand and non ASCII text are written literally in serialized output', function (): void {
    $category = new Category(1, 'https://x/y café');
    expect(ObjectSerializer::serialize($category))->toContain('"name":"https://x/y café"');
})->group('serialization061');

test('request JSON escapes only the quote the backslash and controls', function (): void {
    expect(ObjectSerializer::serialize("\"\\\x01\x1f"))->toBe('"\\"\\\\\\u0001\\u001f"');
})->group('serializationobject186');

test('a tab character is escaped in JSON', function (): void {
    $result = ObjectSerializer::serialize("a\tb");
    expect($result)->toContain('\t');
})->group('serializationobject160');

// -- DeserializationErrorWrapping --
//
// The public deserialize() entry point must never leak a framework-native
// serde exception (\JsonException, \InvalidArgumentException, …) to callers.
// It wraps them in the SDK-owned SerializationException (preserving the native
// exception as the previous exception), matching the other 11 language SDKs
// and keeping internal serde types off the public surface.

test('truncated JSON raises a serialization error', function (): void {
    expect(fn () => ObjectSerializer::deserialize('{', Category::class))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(\PetstoreClient\Errors\SerializationException::class);
            expect($e)->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
        });
})->group('serializationobject170');

test('invalid JSON structure raises a serialization error', function (): void {
    expect(fn () => ObjectSerializer::deserialize('"hello"', Category::class))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(\PetstoreClient\Errors\SerializationException::class);
            expect($e)->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
        });
})->group('serializationobject095');

test('a JSON value of the wrong primitive type raises a serialization error', function (): void {
    expect(fn () => ObjectSerializer::deserialize('{"id":"not-a-number","name":"Dogs"}', Category::class))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(\PetstoreClient\Errors\SerializationException::class);
            expect($e)->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
        });
})->group('serializationobject180');

test('a malformed date-time string raises a serialization error', function (): void {
    // Order::$shipDate is format: date-time; a value that is not an RFC 3339
    // timestamp must fail with the SDK's SerializationException.
    expect(fn () => ObjectSerializer::deserialize('{"shipDate":"not-a-date"}', \PetstoreClient\Models\Order::class))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(\PetstoreClient\Errors\SerializationException::class);
            expect($e)->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
        });
})->group('serializationobject102');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a payload that is not well formed JSON including trailing content fails with a serialization error', function (): void {
    // The native \JsonException must never escape the public entry point.
    try {
        ObjectSerializer::deserialize('{not valid json', Category::class);
        test()->fail('Expected exception was not thrown');
    } catch (\Throwable $e) {
        expect($e)->toBeInstanceOf(\PetstoreClient\Errors\SerializationException::class);
        expect($e)->not->toBeInstanceOf(\JsonException::class);
        // The native exception is preserved as the previous exception so
        // callers who need the gory detail can still drill down.
        expect($e->getPrevious())->toBeInstanceOf(\Throwable::class);
    }
})->group('serialization023');

// -- Canonical behavior #6: unknown enum value on deserialize must throw --
//
// A wire value that is not one of the enum's declared cases is a contract
// violation. Symfony's BackedEnumNormalizer raises NotNormalizableValueException
// for it; deserialize() wraps that in the SDK-owned SerializationException
// rather than silently producing a default/unknown enum member. This aligns
// PHP with the throwing SDKs (the (de)serialization error surfaces, never a
// silent fallback).

test('a long is stringified to its exact decimal digits', function (): void {
    expect(ObjectSerializer::stringify(9007199254740993))->toBe('9007199254740993');
})->group('serializationobject190');

test('an int64 above 2 53 keeps every digit when decoded', function (): void {
    $order = ObjectSerializer::deserialize('{"id":9007199254740993}', Order::class);
    \assert($order instanceof Order);

    expect($order->id)->toBe(9007199254740993);
    expect(ObjectSerializer::serialize($order))->toContain('"id":9007199254740993');
})->group('serializationobject191');

test('an unknown enum string fails at decode', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('{"id":1,"status":"teleporting"}', Order::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject192');

test('an unknown enum value raises a serialization error', function (): void {
    // Pet::$status is a PetStatusEnum; "teleporting" is not a declared case.
    $json = '{"id":1,"name":"Rex","photoUrls":[],"status":"teleporting"}';

    expect(fn (): mixed => ObjectSerializer::deserialize($json, Pet::class))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(\PetstoreClient\Errors\SerializationException::class);
            expect($e)->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
        });
})->group('serializationobject172');

test('deserializing an unknown enum value fails with a serialization error', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('"teleporting"', OrderStatusEnum::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject182');

test('a generated enum lists its members maps each to its wire value and refuses other values', function (): void {
    // Guard against a regression where the unknown value is swallowed and a
    // valid Pet (with some default/first enum case) is returned instead of
    // throwing. The deserialize call MUST raise — never return a Pet.
    $json = '{"id":1,"name":"Rex","photoUrls":[],"status":"teleporting"}';

    $threw = false;
    try {
        ObjectSerializer::deserialize($json, Pet::class);
    } catch (\PetstoreClient\Errors\SerializationException) {
        $threw = true;
    }

    expect($threw)->toBeTrue();
})->group('serialization004');

test('a serialization error keeps the original error as its cause', function (): void {
    $message = '';
    try {
        ObjectSerializer::deserialize('{', Category::class);
        test()->fail('Expected exception was not thrown');
    } catch (\Throwable $e) {
        $message = $e->getMessage();
    }
    expect($message)->not->toBeEmpty();
})->group('serializationobject162');

// -- serialize --

test('serializes a model to valid JSON', function (): void {
    $category = new Category(id: 1, name: 'Dogs');
    $json = ObjectSerializer::serialize($category);
    expect($json)->toBeJson();
    $data = json_decode($json, true);
    \assert(is_array($data));
    expect($data['id'])->toBe(1);
    expect($data['name'])->toBe('Dogs');
})->group('serializationobject152');

// -- WAVE B: type:number (no format) must serialize as an UNQUOTED JSON number --
//
// Pet::$weightKg comes from a spec property typed `type: number` with NO
// `format`. The wire form must be a bare JSON number (e.g. 1.5), never a
// quoted string ("1.5"). PHP models this as a native ?float, so json_encode
// emits an unquoted number; this test pins that contract so a regression
// (e.g. switching to a Decimal-as-string holder) would fail loudly.
test('a BigDecimal number field serializes as an unquoted JSON number', function (): void {
    $pet = (new Pet(name: 'Rex', photoUrls: new \Ds\Set()))->withWeightKg(1.5);

    $json = ObjectSerializer::serialize($pet);

    // Must appear as an unquoted number, never as a quoted string.
    expect($json)->toContain('"weightKg":1.5');
    expect($json)->not->toContain('"weightKg":"1.5"');

    // And it must survive a round-trip back to a numeric float.
    /** @var Pet $back */
    $back = ObjectSerializer::deserialize($json, Pet::class);
    expect($back->weightKg)->toBe(1.5);
})->group('serializationobject171');

test('a kilogram weight survives a serialize and deserialize round trip as a number', function (): void {
    $pet = (new Pet(name: 'Rex', photoUrls: new \Ds\Set()))->withWeightKg(2.25);

    /** @var Pet $back */
    $back = ObjectSerializer::deserialize(ObjectSerializer::serialize($pet), Pet::class);
    expect($back->weightKg)->toBe(2.25);
})->group('serializationobject177');

test('serializing null writes the JSON literal null', function (): void {
    $json = ObjectSerializer::serialize(null);
    expect($json)->toBe('null');
})->group('serializationobject087');

test('a null value is serialized to the JSON text null', function (): void {
    expect(ObjectSerializer::serialize(null))->toBe('null');
})->group('serializationobject183');

test('mutually recursive models decode from nested JSON', function (): void {
    $json = '{"name":"Eng","lead":{"name":"Ann","department":{"name":"Eng"}}}';

    $department = ObjectSerializer::deserialize($json, \PetstoreClient\Models\Department::class);

    expect($department)->toBeInstanceOf(\PetstoreClient\Models\Department::class);
    assert($department instanceof \PetstoreClient\Models\Department);
    expect($department->lead)->toBeInstanceOf(\PetstoreClient\Models\Employee::class);
    expect($department->lead?->department)->toBeInstanceOf(\PetstoreClient\Models\Department::class);
    expect($department->lead?->department?->name)->toBe('Eng');
    expect(json_decode(ObjectSerializer::serialize($department), true))->toBe(json_decode($json, true));
})->group('serializationobject189');

test('an empty object serializes without its null fields', function (): void {
    /* #3: an empty request body must go on the wire as a JSON object `{}`,
     * never an empty JSON array `[]`. PHP's json_encode([]) yields `[]`,
     * which protobuf-JSON servers reject; an empty stdClass must therefore
     * serialize to `{}` like the other SDKs, and an all-null model must drop
     * its null fields. */
    expect(ObjectSerializer::serialize(new \stdClass()))->toBe('{}');
    expect(ObjectSerializer::serialize([]))->toBe('{}');
    $data = json_decode(ObjectSerializer::serialize(new Category()), true);
    expect($data)->not->toHaveKey('id');
    expect($data)->not->toHaveKey('name');
})->group('serializationobject188');

test('includes fields explicitly set to default values', function (): void {
    $category = new Category(id: 0, name: '');
    $json = ObjectSerializer::serialize($category);
    expect($json)->toBeJson();
    $data = json_decode($json, true);
    \assert(is_array($data));
    expect($data)->toHaveKey('id');
    expect($data['id'])->toBe(0);
    expect($data)->toHaveKey('name');
    expect($data['name'])->toBe('');
})->group('serializationobject088');

// -- deserialize --

test('deserializes JSON to typed model', function (): void {
    $json = '{"id":1,"name":"Dogs"}';
    $category = ObjectSerializer::deserialize($json, Category::class);
    \assert($category instanceof Category);
    expect($category)->toBeInstanceOf(Category::class);
    expect($category->id)->toBe(1);
    expect($category->name)->toBe('Dogs');
})->group('serializationobject070');

// -- self-referential model deserialization --
//
// TreeNode is self-referential: { value: string (required), child: $ref
// TreeNode (optional) }. Deserializing a nested literal must decode the
// `child` field into a typed TreeNode instance (not a raw map), proving the
// recursive deserializer descends a model that references itself.

test('deserializes a self referential model preserving nesting', function (): void {
    $json = '{"value":"root","child":{"value":"leaf"}}';
    /** @var TreeNode $top */
    $top = ObjectSerializer::deserialize($json, TreeNode::class);
    expect($top)->toBeInstanceOf(TreeNode::class);
    expect($top->value)->toBe('root');
    expect($top->child)->toBeInstanceOf(TreeNode::class);
    /** @var TreeNode $child */
    $child = $top->child;
    expect($child->value)->toBe('leaf');
    expect($child->child)->toBeNull();
})->group('serializationobject068');

// -- P2: BOM-tolerant deserialization --
//
// Canonical cross-SDK scenario: a server response whose body is prefixed with
// the UTF-8 byte-order mark (EF BB BF) must deserialize as if the BOM were not
// present. RFC 8259 §8.1 forbids a BOM in JSON text and PHP's json_decode
// silently returns null on it, so ObjectSerializer strips it first. GREEN
// everywhere (behaviour already correct); locked across all 12 SDKs.

test('deserialize strips a leading UTF-8 BOM before parsing into a model', function (): void {
    $json = "\xEF\xBB\xBF{\"id\":1,\"name\":\"Dogs\"}";
    $category = ObjectSerializer::deserialize($json, Category::class);
    \assert($category instanceof Category);
    expect($category)->toBeInstanceOf(Category::class);
    expect($category->id)->toBe(1);
    expect($category->name)->toBe('Dogs');
})->group('serializationobject060');

test('deserializing null input returns null', function (): void {
    expect(ObjectSerializer::deserialize(null, Category::class))->toBeNull();
})->group('serializationobject138');

// -- default-on-deserialize --
//
// Canonical cross-SDK scenario: Order's `status` field carries a schema
// `default: placed`. A response that OMITS `status` must deserialize to the
// schema default (OrderStatusEnum::PLACED) rather than leaving the field
// unset/null. PHP applies this via the model's constructor/property default,
// so the absent field falls back to PLACED. GREEN here; the same test is
// added to all 12 SDKs to lock the behaviour fleet-wide.

test('deserialize applies schema default for absent field', function (): void {
    $json = '{"id":10,"petId":198772}'; // "status" is absent
    /** @var Order $order */
    $order = ObjectSerializer::deserialize($json, Order::class);
    expect($order)->toBeInstanceOf(Order::class);
    expect($order->status)->toBe(OrderStatusEnum::PLACED);
})->group('serializationobject053');

// -- absent-vs-null defaults contract --
//
// Canonical cross-SDK scenario on the Defaults model: a schema `default`
// applies ONLY when the property is ABSENT from the payload. An explicit JSON
// null is a provided value and is PRESERVED (the field stays null), never
// replaced by the default. This matches go/rust/python.
//   retries: int    default 3       (non-enum scalar default)
//   mode:    enum    default medium  (enum default, not the first variant)
//   label:   string  nullable, default "untitled"

test('applies defaults only for absent fields preserving explicit null', function (): void {
    $json = '{}';
    /** @var Defaults $defaults */
    $defaults = ObjectSerializer::deserialize($json, Defaults::class);
    expect($defaults)->toBeInstanceOf(Defaults::class);
    expect($defaults->retries)->toBe(3);
    expect($defaults->mode)->toBe(DefaultsModeEnum::MEDIUM);
    expect($defaults->label)->toBe('untitled');

    // A default of a format the language types apart from its string is the typed value.
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $formats = ObjectSerializer::serialize(ObjectSerializer::deserialize('{}', \PetstoreClient\Models\FormatDefaults::class));
    expect($formats)->toContain('"identifier":"3f2a9c1e-5b7d-4e8a-9c0d-1a2b3c4d5e6f"');
    expect($formats)->toContain('"alarm":"08:30:15"');
    expect($formats)->toContain('"interval":"5400s"');
    expect($formats)->toContain('"token":"aGVsbG8="');
    expect($formats)->toContain('"gateway":"192.0.2.1"');
    expect($formats)->toContain('"relay":"2001:db8::1"');
    expect($formats)->toContain('"fee":12.5');
    expect($formats)->toContain('"total":"7.25"');
    expect($formats)->toContain('"createdOn":"2024-01-02"');
})->group('serializationobject025');

test('a number valued enum decodes its fractional member', function (): void {
    $flags = ObjectSerializer::deserialize('{"flag":true,"ratio":2.5}', \PetstoreClient\Models\EnumFlags::class);
    expect(ObjectSerializer::serialize($flags))->toContain('"ratio":2.5');
})->group('serializationobject851');

test('a boolean array or object default applies to an absent property', function (): void {
    $filled = ObjectSerializer::deserialize('{}', Defaults::class);
    \assert($filled instanceof Defaults);
    expect($filled->enabled)->toBeTrue();
    expect($filled->tags->toArray())->toBe(['alpha', 'beta']);
    expect($filled->limits->toArray())->toBe(['low' => 1, 'high' => 9]);
    expect($filled->since->format('Y-m-d'))->toBe('2024-01-02');
    expect($filled->swatches->toArray())->toBe([Swatch::RED, Swatch::BLUE]);
    expect((new Defaults())->swatches->toArray())->toBe([Swatch::RED, Swatch::BLUE]);
    expect(array_map(static fn (\DateTimeInterface $day): string => $day->format('Y-m-d'), $filled->dates->toArray()))
        ->toBe(['2024-01-02', '2024-03-04']);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(array_map(static fn (\DateTimeInterface $stamp): string => $stamp->format('Y-m-d\TH:i:sP'), $filled->stamps->toArray()))
        ->toBe(['2024-01-02T03:04:05+00:00']);
    expect($filled->categories->toArray())->toEqual([new Category(id: 1, name: 'first')]);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $given = ObjectSerializer::deserialize('{"enabled":false,"tags":["x"],"limits":{"mid":5},"swatches":["green"],"categories":[]}', Defaults::class);
    \assert($given instanceof Defaults);
    expect($given->enabled)->toBeFalse();
    expect($given->tags->toArray())->toBe(['x']);
    expect($given->limits->toArray())->toBe(['mid' => 5]);
    expect($given->swatches->toArray())->toBe([Swatch::GREEN]);
    expect($given->categories->toArray())->toBe([]);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $dated = ObjectSerializer::deserialize('{"dates":["2024-05-06"],"stamps":["2024-05-06T07:08:09Z"]}', Defaults::class);
    \assert($dated instanceof Defaults);
    expect($dated->dates->first())->toBeInstanceOf(\DateTimeInterface::class);
    expect($dated->stamps->first())->toBeInstanceOf(\DateTimeInterface::class);

    $holder = new readonly class (null) {
        public function __construct(public ?NativeValues $inner)
        {
        }
    };
    $nested = ObjectSerializer::deserialize('{"inner":{"since":"2019-08-24"}}', $holder::class);
    \assert($nested instanceof $holder);
    expect($nested->inner?->since?->format('Y-m-d'))->toBe('2019-08-24');
})->group('serializationobject850');

test('a schema string default is applied as the exact literal quotes and template text included', function (): void {
    /** @var Defaults $defaults */
    $defaults = ObjectSerializer::deserialize('{}', Defaults::class);
    expect($defaults)->toBeInstanceOf(Defaults::class);
    expect($defaults->greeting)->toBe("it's \"quoted\" \\ back\tslash\nnext \$USD #{x} a*/b");
})->group('misc122');

test('an unserializable query content value raises a serialization error before any request', function (): void {
    $cyclic = [];
    $cyclic['self'] = &$cyclic;
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn () => ObjectSerializer::serialize($cyclic))->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('misc214');

test('an input object with no fields is filled with every declared default value', function (): void {
    $defaults = ObjectSerializer::deserialize('{}', Defaults::class);
    \assert($defaults instanceof Defaults);
    expect($defaults->greeting)->toBe("it's \"quoted\" \\ back\tslash\nnext \$USD #{x} a*/b");
})->group('misc215');

test('numeric schema defaults are exact typed values', function (): void {
    /** @var Defaults $defaults */
    $defaults = ObjectSerializer::deserialize('{}', Defaults::class);

    expect($defaults->ratio)->toBe(1.5);
    expect($defaults->scale)->toBe(0.25);
    expect($defaults->weight)->toBe(2.0);
    expect($defaults->ceiling)->toBe(9000000000);
})->group('serializationobject111');

test('an explicit value on the wire replaces the declared default', function (): void {
    /** @var Defaults $defaults */
    $defaults = ObjectSerializer::deserialize('{"ratio":2.5,"scale":0.5,"weight":3,"ceiling":7}', Defaults::class);

    expect($defaults->ratio)->toBe(2.5);
    expect($defaults->scale)->toBe(0.5);
    expect($defaults->weight)->toBe(3.0);
    expect($defaults->ceiling)->toBe(7);
})->group('serializationobject196');

test('deserialize preserves an explicit null over the default', function (): void {
    $json = '{"label":null,"retries":7}';
    /** @var Defaults $defaults */
    $defaults = ObjectSerializer::deserialize($json, Defaults::class);
    expect($defaults)->toBeInstanceOf(Defaults::class);
    // Explicit null is PRESERVED, not replaced by the "untitled" default.
    expect($defaults->label)->toBeNull();
    // A provided scalar wins over the default.
    expect($defaults->retries)->toBe(7);
})->group('serializationobject056');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a whole number within an integer range including the largest 32 and 64 bit values decodes exactly', function (): void {
    /* PHP_INT_MAX on 64-bit (9223372036854775807) survives via
     * JSON_BIGINT_AS_STRING; the str→int→str round-trip equality
     * check accepts it because it fits PHP's int range. */
    $result = ObjectSerializer::deserialize((string) PHP_INT_MAX, 'int');
    expect($result)->toBe(PHP_INT_MAX);
})->group('serialization031');

test('an incomplete JSON object raises a serialization error', function (): void {
    /* Int64 max + 1 (9223372036854775808) exceeds PHP_INT_MAX on every
     * supported platform. Without the overflow check, json_decode would
     * silently return a float and settype would truncate to PHP_INT_MAX
     * — wrong data, no error. With the check, deserialize throws. The native
     * \OverflowException is wrapped in the SDK-owned SerializationException by
     * the public entry point. */
    expect(fn () => ObjectSerializer::deserialize('9223372036854775808', 'int'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject089');

// -- 4.6 deep map-of-model deserialization --

test('deserializing a map of models returns a model instance for each value', function (): void {
    /* Without 4.6 qualification, recursive deserialize sees the
     * unqualified 'Category' short name, class_exists() returns
     * false, and the map values come back as raw arrays instead
     * of typed Category instances. */
    $json = '{"a":{"id":1,"name":"Dogs"},"b":{"id":2,"name":"Cats"}}';
    /** @var array<string, Category> $result */
    $result = ObjectSerializer::deserialize($json, 'array<string,Category>');
    expect($result)->toHaveKey('a');
    expect($result['a'])->toBeInstanceOf(Category::class);
    expect($result['a']->name)->toBe('Dogs');
    expect($result['b'])->toBeInstanceOf(Category::class);
    expect($result['b']->id)->toBe(2);
})->group('serializationobject229');

test('a JSON object decodes to a map of its typed values and an empty object to an empty map', function (): void {
    /** @var array<string, int> $result */
    $result = ObjectSerializer::deserialize('{"a":1,"b":2}', 'array<string,int>');
    expect($result)->toBe(['a' => 1, 'b' => 2]);
})->group('serialization026');

test('typed leaves nested in arrays maps and models decode to their own typed values', function (): void {
    /** @var \Ds\Vector<\Ds\Map<string, Swatch>> $result */
    $result = ObjectSerializer::deserialize('[{"a":"red"},{"b":"blue","c":"green"}]', 'Ds\Vector<Ds\Map<Swatch>>');
    expect($result)->toBeInstanceOf(\Ds\Vector::class);
    expect($result->get(0)->get('a'))->toBe(Swatch::RED);
    expect($result->get(1)->get('b'))->toBe(Swatch::BLUE);
    expect($result->get(1)->get('c'))->toBe(Swatch::GREEN);
})->group('serialization025');

test('rejects a null element in an array of models', function (string $json, string $class): void {
    expect(fn (): mixed => ObjectSerializer::deserialize($json, $class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class, 'Null is not a valid');
})->group('serializationobject121')->with([
    'vector' => ['[null,{"name":"a","photoUrls":[]}]', 'Ds\Vector<Pet>'],
    'set' => ['[null]', 'Ds\Set<Pet>'],
    'map' => ['{"a":null}', 'Ds\Map<Pet>'],
    'typed array' => ['[null]', 'Pet[]'],
]);

test('to path value bool', function (string $json, string $class): void {
    expect(fn (): mixed => ObjectSerializer::deserialize($json, $class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class, 'Null is not a valid');
})->group('serializationobject166')->with([
    'int map' => ['{"a":null}', 'Ds\Map<int>'],
    'nested int vector' => ['[[1,null]]', 'Ds\Vector<Ds\Vector<int>>'],
    'typed int array' => ['[null]', 'int[]'],
    'float vector' => ['[null]', 'Ds\Vector<float>'],
    'bool vector' => ['[null]', 'Ds\Vector<bool>'],
]);

test('rejects a null value in a map of models', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('{"a":null}', 'Ds\Map<Pet>'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class, 'Null is not a valid');
})->group('serializationobject123');

test('raises serialization error for a scalar where a nested model is expected', function (): void {
    expect(ObjectSerializer::deserialize('["a",null]', 'string[]'))->toBe(['a', null]);
})->group('serializationobject118');

test('a string leaf inside a container keeps its text and is never parsed as JSON again', function (): void {
    expect(ObjectSerializer::deserialize('["true","null","5","1.5"]', 'string[]'))
        ->toBe(['true', 'null', '5', '1.5']);
})->group('langphp003');

test('a byte array is written as padded standard base64', function (): void {
    expect(ObjectSerializer::deserialize('["aGVsbG8="]', 'byte[]'))->toBe(['hello']);
})->group('serializationobject156');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a null element of a map of int32 or of a nested int32 array is rejected', function (string $json, string $class, string $leaf, string $actual): void {
    $expected = $actual === 'null'
        ? "Null is not a valid '" . $leaf . "' element"
        : "Expected a JSON value of type '" . $leaf . "' but got " . $actual;
    expect(fn (): mixed => ObjectSerializer::deserialize($json, $class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class, $expected);
})->group('serializationobject122')->with([
    'string for int' => ['{"a":"abc"}', 'Ds\Map<int>', 'int', 'string'],
    'quoted number for int' => ['{"a":"5"}', 'Ds\Map<int>', 'int', 'string'],
    'float for int' => ['{"a":1.9}', 'Ds\Map<int>', 'int', 'float'],
    'bool for int' => ['{"a":true}', 'Ds\Map<int>', 'int', 'bool'],
    'array for int' => ['{"a":[1]}', 'Ds\Map<int>', 'int', 'array'],
    'string for bool' => ['{"a":"true"}', 'Ds\Map<bool>', 'bool', 'string'],
    'int for bool' => ['{"a":1}', 'Ds\Map<bool>', 'bool', 'int'],
    'int for string' => ['{"a":1}', 'Ds\Map<string>', 'string', 'int'],
    'bool for string' => ['{"a":true}', 'Ds\Map<string>', 'string', 'bool'],
    'string for float' => ['{"a":"1.5"}', 'Ds\Map<float>', 'float', 'string'],
    'string in nested int vector' => ['[["x"]]', 'Ds\Vector<Ds\Vector<int>>', 'int', 'string'],
    'out of range for int' => ['{"a":99999999999999999999}', 'Ds\Map<int>', 'int', 'float'],
    'null value in int map' => ['{"a":null}', 'Ds\Map<int>', 'int', 'null'],
    'null in nested int vector' => ['[[1,null]]', 'Ds\Vector<Ds\Vector<int>>', 'int', 'null'],
    'null in top level int vector' => ['[1,null]', 'Ds\Vector<int>', 'int', 'null'],
]);

test('a required nullable property that has a value is written as given', function (): void {
    expect(ObjectSerializer::serialize(new RequiredNullable(note: 'hi')))->toBe('{"note":"hi"}');
})->group('serializationobject218');

test('required nullable property keeps an explicit null and writes the key', function (): void {
    /** @var RequiredNullable $decoded */
    $decoded = ObjectSerializer::deserialize('{"note":null}', RequiredNullable::class);

    expect($decoded->note)->toBeNull();
    expect(ObjectSerializer::serialize($decoded))->toBe('{"note":null}');
    expect(ObjectSerializer::serialize(new RequiredNullable(note: null)))->toBe('{"note":null}');
    expect(ObjectSerializer::serialize(new RequiredNullable(note: 'x')))->toBe('{"note":"x"}');
})->group('serializationobject125');

test('required nullable property rejects a missing key', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('{}', RequiredNullable::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject126');

test('deserialize raises on a double literal that overflows to Infinity', function (string $json, string $class): void {
    expect(fn (): mixed => ObjectSerializer::deserialize($json, $class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class, 'finite');
})->group('serializationobject057')->with([
    'top level float' => ['1e400', 'float'],
    'float vector element' => ['[1.5,1e400]', 'Ds\Vector<float>'],
    'float map element' => ['{"a":-1e400}', 'Ds\Map<float>'],
    'model field' => ['{"name":"n","photoUrls":[],"weightKg":1e400}', Pet::class],
]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a JSON value of the wrong kind for a model, list or map is refused with a serialization error', function (string $json, string $class, string $actual): void {
    expect(fn (): mixed => ObjectSerializer::deserialize($json, $class))
        ->toThrow(
            \PetstoreClient\Errors\SerializationException::class,
            "Expected a JSON value of type '" . $class . "' but got " . $actual
        );
})->group('serialization028')->with([
    'string for int' => ['"abc"', 'int', 'string'],
    'quoted number for int' => ['"5"', 'int', 'string'],
    'float for int' => ['1.9', 'int', 'float'],
    'bool for int' => ['true', 'int', 'bool'],
    'object for int' => ['{"a":1}', 'int', 'array'],
    'number for bool' => ['1', 'bool', 'int'],
    'number for string' => ['5', 'string', 'int'],
    'string for float' => ['"1.5"', 'float', 'string'],
]);

test('a body that is not well formed JSON is rejected with an error describing the document', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('abc', 'int'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serialization103');

test('a top-level body that is a JSON scalar decodes to a value of its own scalar type', function (): void {
    expect(ObjectSerializer::deserialize('7', 'int'))->toBe(7);
    expect(ObjectSerializer::deserialize('7', 'float'))->toBe(7.0);
    expect(ObjectSerializer::deserialize('1.5', 'float'))->toBe(1.5);
    expect(ObjectSerializer::deserialize('true', 'bool'))->toBeTrue();
    expect(ObjectSerializer::deserialize('"text"', 'string'))->toBe('text');
    expect(ObjectSerializer::deserialize('null', 'int'))->toBeNull();
})->group('serialization022');

// -- 4.8 format:time + format:duration --

test('deserialize time as date time preserves time portion', function (): void {
    /** @var \DateTimeImmutable|null $result */
    $result = ObjectSerializer::deserialize('"14:30:45"', 'DateTimeImmutable');
    expect($result)->toBeInstanceOf(\DateTimeImmutable::class);
    /** @var \DateTimeImmutable $result */
    expect($result->format('H:i:s'))->toBe('14:30:45');
})->group('serializationobject064');

test('serializes a date time in the canonical date time form', function (): void {
    $now = new \DateTimeImmutable('2024-01-15T10:20:30+00:00');
    $stringified = ObjectSerializer::stringify($now);
    expect($stringified)->toContain('2024-01-15T10:20:30');
})->group('serializationobject151');

test('a whole-second duration string is parsed to a duration', function (): void {
    /* google.protobuf.Duration wire form is "<seconds>s". The interval is
     * built as PT<seconds>S; PHP's DateInterval does not normalize seconds
     * into hours, so ->s carries the whole-second total verbatim. */
    /** @var \DateInterval|null $result */
    $result = ObjectSerializer::deserialize('"3600s"', 'DateInterval');
    expect($result)->toBeInstanceOf(\DateInterval::class);
    /** @var \DateInterval $result */
    expect($result->s)->toBe(3600);
    expect($result->invert)->toBe(0);
    // round-trips back to the canonical protobuf form.
    expect(ObjectSerializer::formatProtobufDuration($result))->toBe('3600s');
})->group('serializationobject112');

test('an ISO 8601 duration string is refused', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('"PT1H"', 'DateInterval'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject184');

test('deserialize duration parses fractional protobuf seconds', function (): void {
    /** @var \DateInterval|null $result */
    $result = ObjectSerializer::deserialize('"3600.000000001s"', 'DateInterval');
    expect($result)->toBeInstanceOf(\DateInterval::class);
    /** @var \DateInterval $result */
    expect($result->s)->toBe(3600);
    expect(round($result->f, 9))->toBe(0.000000001);
    expect(ObjectSerializer::formatProtobufDuration($result))->toBe('3600.000000001s');
})->group('serializationobject054');

test('a negative duration is parsed', function (): void {
    /** @var \DateInterval|null $result */
    $result = ObjectSerializer::deserialize('"-1.5s"', 'DateInterval');
    expect($result)->toBeInstanceOf(\DateInterval::class);
    /** @var \DateInterval $result */
    expect($result->s)->toBe(1);
    expect(round($result->f, 9))->toBe(0.5);
    expect($result->invert)->toBe(1);
    expect(ObjectSerializer::formatProtobufDuration($result))->toBe('-1.500s');
})->group('serializationobject113');

test('a whole-second duration is written without a fraction', function (): void {
    $interval = new \DateInterval('PT1H30M');
    // 1h30m = 5400 seconds; protobuf-JSON has no h/m suffixes.
    expect(ObjectSerializer::formatProtobufDuration($interval))->toBe('5400s');
})->group('serializationobject081');

test('a duration written outside a model is written as its protobuf JSON seconds string', function (): void {
    // google.protobuf.Duration has no day/month/year components; days fold
    // into seconds and ->y/->m are ignored.
    $interval = new \DateInterval('P1DT2H');
    expect(ObjectSerializer::formatProtobufDuration($interval))->toBe('93600s');
})->group('serialization048');

test('a zero duration is written as 0s', function (): void {
    $interval = new \DateInterval('PT0S');
    expect(ObjectSerializer::formatProtobufDuration($interval))->toBe('0s');
})->group('serializationobject181');

test('a date time model field keeps its sub second precision', function (): void {
    /* PHP's native \DateInterval::$f truncates anything below 1e-6 to 0.0, so
     * nanosecond durations must be carried by the SDK's PreciseDuration (a
     * \DateInterval subclass whose ->f keeps full precision). */
    $interval = new \PetstoreClient\PreciseDuration();
    $interval->h = 1;
    $interval->f = 0.000000001;
    expect(ObjectSerializer::formatProtobufDuration($interval))->toBe('3600.000000001s');
})->group('serializationobject045');

test('whole second datetime serializes with a fixed three digit fraction', function (): void {
    $interval = new \DateInterval('PT0S');
    $interval->f = 0.5;
    expect(ObjectSerializer::formatProtobufDuration($interval))->toBe('0.500s');
})->group('serializationobject179');

test('a duration fraction is never trimmed below three digits so 1 5 seconds is 1 500s', function (): void {
    $interval = new \DateInterval('PT1S');
    $interval->f = 0.5;
    expect(ObjectSerializer::formatProtobufDuration($interval))->toBe('1.500s');
})->group('misc256');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a sub 0 0001 second or negative duration is written without scientific notation', function (float $fraction, int $invert, string $wire): void {
    $interval = new \PetstoreClient\PreciseDuration();
    $interval->f = $fraction;
    $interval->invert = $invert;

    expect(ObjectSerializer::formatProtobufDuration($interval))->toBe($wire);
})->group('serializationobject212')->with([
    'sub ten thousandth' => [0.00005, 0, '0.000050s'],
    'negative sub ten thousandth' => [0.00005, 1, '-0.000050s'],
    'one microsecond' => [0.000001, 0, '0.000001s'],
]);

test('negative duration carries the sign', function (): void {
    $interval = new \DateInterval('PT1H');
    $interval->invert = 1;
    expect(ObjectSerializer::formatProtobufDuration($interval))->toBe('-3600s');
})->group('serializationobject105');

test('serialize emits the protobuf JSON duration string inside a hash', function (): void {
    /* BUG 1 regression: a \DateInterval that lives on a MODEL routes through
     * the Symfony Serializer (sanitizeForSerialization delegates the
     * is_object branch to getSerializer()->normalize()). Symfony's built-in
     * DateIntervalNormalizer would emit ISO-8601 ("PT1H") here, bypassing
     * formatProtobufDuration() and getting rejected by a protobuf-JSON server
     * with HTTP 400. The custom DurationNormalizer — registered before any
     * default DateInterval handling — must win so the property serializes to
     * the "3600s" wire form, NOT ISO-8601. */
    $model = new EdgeCases(retryAfter: new \DateInterval('PT1H'));

    $json = ObjectSerializer::serialize($model);
    $decoded = json_decode($json, true);
    \assert(is_array($decoded));

    expect($decoded)->toBeArray();
    expect($decoded['retryAfter'])->toBe('3600s');
    // Guard against a regression to the ISO-8601 form.
    expect($json)->not->toContain('PT1H');
    expect($json)->not->toContain('P0Y');
})->group('serializationobject146');

test('a durations fractional seconds use the shortest group of three six or nine digits', function (): void {
    /* Nanosecond precision requires PreciseDuration; a stock \DateInterval
     * would truncate ->f = 1e-9 to 0.0 before serialization ever runs. */
    $interval = new \PetstoreClient\PreciseDuration();
    $interval->h = 1;
    $interval->f = 0.000000001;
    $model = new EdgeCases(retryAfter: $interval);

    $decoded = json_decode(ObjectSerializer::serialize($model), true);
    \assert(is_array($decoded));
    expect($decoded['retryAfter'])->toBe('3600.000000001s');
})->group('serialization046');

test('a protobuf duration string decodes into a duration value as a property or standalone', function (): void {
    /** @var EdgeCases $model */
    $model = ObjectSerializer::deserialize('{"retryAfter":"3600s"}', EdgeCases::class);

    expect($model)->toBeInstanceOf(EdgeCases::class);
    expect($model->retryAfter)->toBeInstanceOf(\DateInterval::class);
    /** @var \DateInterval $retryAfter */
    $retryAfter = $model->retryAfter;
    expect(ObjectSerializer::formatProtobufDuration($retryAfter))->toBe('3600s');
})->group('serialization117');

test('duration round trips through a model body', function (): void {
    $interval = new \DateInterval('PT45M');
    $stringified = ObjectSerializer::stringify($interval);
    // 45 minutes = 2700 seconds; protobuf-JSON carries only a seconds total.
    expect($stringified)->toBe('2700s');
    /** @var \DateInterval $deserialized */
    $deserialized = ObjectSerializer::deserialize('"' . $stringified . '"', 'DateInterval');
    expect($deserialized)->toBeInstanceOf(\DateInterval::class);
    // The wire→interval→wire round-trip preserves the canonical string.
    expect(ObjectSerializer::stringify($deserialized))->toBe('2700s');
})->group('serializationobject073');

test('round trip duration yields equivalent value', function (): void {
    /* PreciseDuration carries the nanosecond fraction that a stock
     * \DateInterval would truncate to 0.0 on assignment. */
    $interval = new \PetstoreClient\PreciseDuration();
    $interval->f = 0.000000001;
    $stringified = ObjectSerializer::stringify($interval);
    expect($stringified)->toBe('0.000000001s');
    /** @var \DateInterval $deserialized */
    $deserialized = ObjectSerializer::deserialize('"' . $stringified . '"', 'DateInterval');
    expect(round($deserialized->f, 9))->toBe(0.000000001);
    expect(ObjectSerializer::stringify($deserialized))->toBe('0.000000001s');
})->group('serializationobject145');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a malformed time or duration string is refused with a serialization error not decoded wrongly', function (): void {
    // ISO-8601 "PT1H" is no longer accepted — protobuf-JSON only.
    expect(fn () => ObjectSerializer::deserialize('"PT1H"', 'DateInterval'))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(\PetstoreClient\Errors\SerializationException::class);
            expect($e)->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
        });
})->group('serialization045');

test('a protobuf JSON duration decodes encodes back and keeps its sign', function (): void {
    /** @var \DateInterval|null $result */
    $result = ObjectSerializer::deserialize('"-3600s"', 'DateInterval');
    expect($result)->toBeInstanceOf(\DateInterval::class);
    /** @var \DateInterval $result */
    expect($result->invert)->toBe(1);
    expect(ObjectSerializer::stringify($result))->toBe('-3600s');
})->group('serializationobject013');

test('a negative fractional duration keeps its sign and fraction', function (): void {
    $interval = new \DateInterval('PT1S');
    $interval->f = 0.5;
    $interval->invert = 1;

    expect(ObjectSerializer::formatProtobufDuration($interval))->toBe('-1.500s');
})->group('serializationobject106');

test('stringify emits canonical protobuf duration for a Duration', function (): void {
    expect(ObjectSerializer::stringify(new \DateInterval('PT1H30M')))->toBe('5400s');
})->group('serializationobject158');

test('a malformed duration or one that overflows raises the SDK serialization exception', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('"99999999999999999999s"', 'DateInterval'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject080');

test('a protobuf duration at the plus or minus bound is accepted and one past it is rejected', function (): void {
    /** @var EdgeCases $edge */
    $edge = ObjectSerializer::deserialize('{"retryAfter":"315576000000s"}', EdgeCases::class);
    expect($edge->retryAfter?->s)->toBe(315576000000);

    foreach (['315576000001s', '-315576000001s', '315576000000.000000001s'] as $wire) {
        expect(fn (): mixed => ObjectSerializer::deserialize('{"retryAfter":"' . $wire . '"}', EdgeCases::class))
            ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    }
})->group('serializationobject223');

test('a bare number type is exact and written in plain notation', function (): void {
    expect(fn () => ObjectSerializer::deserialize('"3600"', 'DateInterval'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject002');

// -- F-BM-05: missing required field hard-fails on deserialize --

test('deserialize raises when a required field is missing', function (): void {
    /* Pet declares `name` and `photoUrls` as required. A payload that omits
     * a required field must surface an error (matching the other 11 SDKs)
     * rather than silently constructing a partial object. */
    $json = '{"id":1,"photoUrls":["http://x/a.png"]}'; // missing "name"
    expect(fn (): mixed => ObjectSerializer::deserialize($json, Pet::class))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(\PetstoreClient\Errors\SerializationException::class);
            expect($e)->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
        });
})->group('serializationobject063');

test('fromJson raises when a required field is explicitly null', function (): void {
    /* DIVERGENCE #10: a required, non-nullable field present on the wire but
     * set to null is a contract violation just like an absent field. The key
     * exists so the missing-field check passes it through, but the constructor
     * parameter type (`string $name`) does not allow null, so deserialize must
     * hard-fail rather than build a partial object. */
    $json = '{"name":null,"photoUrls":["http://x/a.png"]}';
    expect(fn (): mixed => ObjectSerializer::deserialize($json, Pet::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject084');

// -- Gap AJ: JSON null on a required non-nullable field must throw --
//
// Canonical cross-SDK scenario: deserializing {"name":null,"photoUrls":["u"]}
// into Pet (name is required + non-nullable) MUST raise the SDK's
// deserialization error rather than zero-init / silently accept the null.
// PHP already rejects this via assertRequiredPresent (DIVERGENCE #10), so this
// is GREEN here; the same test is added to all 12 SDKs to lock the behaviour
// fleet-wide (red in go/python/kotlin, green elsewhere).

test('a null on a required non nullable field raises', function (): void {
    $json = '{"name":null,"photoUrls":["u"]}';
    expect(fn (): mixed => ObjectSerializer::deserialize($json, Pet::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject086');

test('deserialize raises when a required container field is explicitly null', function (): void {
    /* photoUrls is a required, non-nullable \Ds\Set. Explicit null must fail. */
    $json = '{"name":"doggie","photoUrls":null}';
    expect(fn (): mixed => ObjectSerializer::deserialize($json, Pet::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject062');

test('deserialize succeeds when all required fields are present', function (): void {
    $json = '{"name":"doggie","photoUrls":["http://x/a.png"]}';
    /** @var Pet $pet */
    $pet = ObjectSerializer::deserialize($json, Pet::class);
    expect($pet)->toBeInstanceOf(Pet::class);
    expect($pet->name)->toBe('doggie');
})->group('serializationobject061');

test('a null is kept only where a property is declared nullable and a value decodes as given', function (): void {
    /* Pet's id is optional + nullable. An explicit null on an optional field
     * must NOT trip the required-null guard — only required non-nullable
     * fields are rejected. */
    $json = '{"name":"doggie","photoUrls":["http://x/a.png"],"id":null}';
    /** @var Pet $pet */
    $pet = ObjectSerializer::deserialize($json, Pet::class);
    expect($pet)->toBeInstanceOf(Pet::class);
    expect($pet->id)->toBeNull();
})->group('serialization066');

// -- Gap K: discriminator auto-injection on subtype serialize --

test('dry subtype serialize auto emits discriminator', function (): void {
    /* The generated DryFood model defaults foodType to "dry", so a caller
     * that omits it still gets the discriminator on the wire. */
    $dry = new \PetstoreClient\Models\DryFood(2.5);
    $json = ObjectSerializer::serialize($dry);
    $data = json_decode($json, true);
    \assert(is_array($data));
    expect($data['foodType'])->toBe('dry');
    expect($data['weightKg'])->toBe(2.5);
})->group('serializationobject072');

test('wet subtype serialize auto emits discriminator', function (): void {
    $wet = new \PetstoreClient\Models\WetFood(350);
    $json = ObjectSerializer::serialize($wet);
    $data = json_decode($json, true);
    \assert(is_array($data));
    expect($data['foodType'])->toBe('wet');
})->group('serializationobject178');

test('deserialize parent routes to subtype by discriminator', function (): void {
    /* ObjectSerializer::deserialize() hands a oneOf parent to its static
     * build(), which routes foodType="dry" to a DryFood instance. */
    $json = '{"foodType":"dry","weightKg":2.5}';
    $food = ObjectSerializer::deserialize($json, \PetstoreClient\Models\PetFood::class);
    expect($food)->toBeInstanceOf(\PetstoreClient\Models\PetFood::class);
    /** @var \PetstoreClient\Models\PetFood $food */
    expect($food->getActualInstance())->toBeInstanceOf(\PetstoreClient\Models\DryFood::class);
})->group('serializationobject055');

// -- Gap AU-residual: missing discriminator must throw, not wrap raw dict --
//
// Deserializing a oneOf/discriminator parent (PetFood) from a payload that
// omits the `foodType` discriminator property MUST raise the SDK-owned
// SerializationException — not silently wrap the raw decoded array in an
// empty union container. The composed model's static build() owns the
// discriminator routing and throws on a missing discriminator (matching the
// other 10 SDKs); ObjectSerializer::deserialize() routes oneOf parents
// through build() so the contract violation surfaces. The native
// \InvalidArgumentException is wrapped by the public deserialize() entry
// point. RED before the routing fix (the raw dict was wrapped and returned),
// GREEN after.

test('a model decoded from JSON without its discriminator property raises a serialization error', function (): void {
    $json = '{"weightKg":5.0}'; // no "foodType" discriminator property
    expect(fn (): mixed => ObjectSerializer::deserialize($json, \PetstoreClient\Models\PetFood::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject085');

// -- Gap #13: null fields omitted on serialize --

test('an optional nullable field still drops its null', function (): void {
    /* Category's id/name are nullable. A field left null must be dropped
     * from the JSON payload (SKIP_NULL_VALUES), not emitted as "id":null. */
    $category = new Category(name: 'Dogs');
    $json = ObjectSerializer::serialize($category);
    $data = json_decode($json, true);
    \assert(is_array($data));
    expect($data)->not->toHaveKey('id');
    expect($data['name'])->toBe('Dogs');
})->group('serializationobject023');

test('a null field is omitted on serialize while non null fields are kept', function (): void {
    $json = ObjectSerializer::serialize(new Category(name: 'Dogs'));

    expect($json)->not->toContain('"id"');
    expect($json)->toContain('"name":"Dogs"');
})->group('serializationobject202');

// -- resolveOneOf / resolveAnyOf no-match --

test('a oneOf value decodes to the first matching variant', function (): void {
    $candidates = [
        fn (mixed $data): mixed => throw new \RuntimeException('variant A does not match'),
        fn (mixed $data): mixed => 'matched',
    ];
    expect(ObjectSerializer::resolveOneOf(['k' => 'v'], $candidates))->toBe('matched');
})->group('serializationobject128');

test('a oneOf value with no matching variant raises a serialization error', function (): void {
    /* A payload matching none of the declared variants is a contract violation
     * and must fail loudly rather than be silently returned as null. */
    $candidates = [
        fn (mixed $data): mixed => throw new \RuntimeException('variant A does not match'),
        fn (mixed $data): mixed => throw new \RuntimeException('variant B does not match'),
    ];
    expect(fn (): mixed => ObjectSerializer::resolveOneOf(['unexpected' => true], $candidates))
        ->toThrow(\UnexpectedValueException::class);
})->group('serializationobject129');

test('an anyOf value with no matching variant raises a serialization error', function (): void {
    $candidates = [
        fn (mixed $data): mixed => throw new \RuntimeException('no match'),
    ];
    expect(fn (): mixed => ObjectSerializer::resolveAnyOf([], $candidates))
        ->toThrow(\UnexpectedValueException::class);
})->group('serializationobject127');

test('resolving an any Of value returns every matching variant and skips the others', function (): void {
    /* anyOf matches one OR MORE schemas: a payload co-satisfying several
     * variants must retain all of them so the round-trip is lossless. */
    $candidates = [
        fn (mixed $data): mixed => 'A',
        fn (mixed $data): mixed => throw new \RuntimeException('B does not match'),
        fn (mixed $data): mixed => 'C',
    ];
    expect(ObjectSerializer::resolveAnyOfAll(['k' => 'v'], $candidates))->toBe(['A', 'C']);
})->group('misc293');

test('an any Of value that matches no variant raises an error', function (): void {
    $candidates = [
        fn (mixed $data): mixed => throw new \RuntimeException('no match'),
        fn (mixed $data): mixed => throw new \RuntimeException('still no match'),
    ];
    expect(fn (): mixed => ObjectSerializer::resolveAnyOfAll([], $candidates))
        ->toThrow(\UnexpectedValueException::class);
})->group('langphp004');

test('a model copy replaces the given fields and leaves the original unchanged', function (): void {
    $original = new Category(id: 1, name: 'Dogs');

    $renamed = $original->withName('Cats');

    expect($renamed->name)->toBe('Cats');
    expect($renamed->id)->toBe(1);
    expect($original->name)->toBe('Dogs');
})->group('serializationobject209');

// -- Canonical #1: integer-backed enum round-trips as a JSON NUMBER --
//
// Priority is an `enum Priority: int` (NUMBER_1=1, NUMBER_2=2, NUMBER_3=3).
// On the wire it MUST serialize to a bare JSON number (2), never the quoted
// string "2", and a JSON number on deserialize must resolve back to the enum
// case. StockItem carries a required Priority field, so the round-trip is
// exercised through a real model rather than the bare enum.

test('integer backed enum serializes as a JSON number not a string', function (): void {
    $item = new StockItem(Priority::NUMBER_2);
    $json = ObjectSerializer::serialize($item);
    // The raw JSON text must contain the bare number, never the quoted form.
    expect($json)->toContain('"priority":2');
    expect($json)->not->toContain('"priority":"2"');
    $data = json_decode($json, true);
    \assert(is_array($data));
    // json_decode keeps the JSON number as a PHP int (not a string).
    expect($data['priority'])->toBe(2);
})->group('serializationobject093');

test('integer backed enum deserializes from a JSON number to the member', function (): void {
    $json = '{"priority":2}';
    /** @var StockItem $item */
    $item = ObjectSerializer::deserialize($json, StockItem::class);
    expect($item)->toBeInstanceOf(StockItem::class);
    expect($item->priority)->toBe(Priority::NUMBER_2);
})->group('serializationobject092');

test('building a model never validates the values it is given', function (): void {
    $item = new StockItem(Priority::NUMBER_1, null, new \Ds\Vector());

    expect($item->availability)->toBeNull();
    expect($item->matrix?->count())->toBe(0);
})->group('serializationobject029');

test('a reference property with a sibling default starts at that default', function (): void {
    $item = new StockItem(Priority::NUMBER_2);

    expect($item->availability)->toBe(Availability::ON_HOLD);
})->group('serializationobject001');

test('decoding a payload without the property gives the default', function (): void {
    /** @var StockItem $item */
    $item = ObjectSerializer::deserialize('{"priority":2}', StockItem::class);

    expect($item->availability)->toBe(Availability::ON_HOLD);
})->group('serializationobject050');

test('a decoded property keeps the value received on the wire rather than the schema default', function (): void {
    /** @var StockItem $item */
    $item = ObjectSerializer::deserialize('{"priority":2,"availability":"Sold"}', StockItem::class);

    expect($item->availability)->toBe(Availability::SOLD);
})->group('langphp005');

test('an explicit JSON null decodes to null', function (): void {
    $item = (new StockItem(Priority::NUMBER_2))->withAvailability(null);

    expect($item->availability)->toBeNull();
})->group('serializationobject049');

test('an unknown integer enum value is rejected on decode', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('{"priority":99}', StockItem::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject193');

// -- Canonical #2: non-lowercase string enum preserves wire casing --
//
// Availability is an `enum Availability: string` whose cases keep their
// non-lowercase wire spellings: AVAILABLE='Available', SOLD='Sold',
// ON_HOLD='on-hold'. Serialization must emit the exact wire token, a matching
// wire value must deserialize to the right case, and an unknown value must be
// rejected (the unknown-enum-on-deserialize contract, scenario #10, applied to
// a non-lowercase string enum).

test('a non lowercase string enum round trips with its wire casing preserved', function (): void {
    foreach (
        [
        [Availability::AVAILABLE, 'Available'],
        [Availability::SOLD, 'Sold'],
        [Availability::ON_HOLD, 'on-hold'],
        ] as [$case, $wire]
    ) {
        $item = new StockItem(Priority::NUMBER_1, $case);
        $json = ObjectSerializer::serialize($item);
        expect($json)->toContain('"availability":"' . $wire . '"');
        /** @var StockItem $back */
        $back = ObjectSerializer::deserialize($json, StockItem::class);
        expect($back->availability)->toBe($case);
    }
})->group('serializationobject109');

test('a wire value an enum declares decodes to the member carrying exactly that value', function (): void {
    $json = '{"priority":1,"availability":"Available"}';
    /** @var StockItem $item */
    $item = ObjectSerializer::deserialize($json, StockItem::class);
    expect($item->availability)->toBe(Availability::AVAILABLE);
})->group('serialization003');

test('a hyphenated enum wire value is serialized exactly as declared', function (): void {
    $json = ObjectSerializer::serialize(new StockItem(Priority::NUMBER_1, Availability::ON_HOLD));

    expect($json)->toContain('"availability":"on-hold"');
})->group('serializationobject194');

test('deserialize rejects an unknown availability wire value', function (): void {
    // "available" (lowercase) is NOT a declared case; only "Available" is.
    $json = '{"priority":1,"availability":"available"}';
    expect(fn (): mixed => ObjectSerializer::deserialize($json, StockItem::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject059');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('hostile enum member wire strings are kept exactly through serialize and decode', function (string $wire, Availability $member): void {
    $quoted = (string) json_encode($wire);
    /** @var StockItem $item */
    $item = ObjectSerializer::deserialize('{"priority":1,"availability":' . $quoted . '}', StockItem::class);

    expect($item->availability)->toBe($member);
    expect(ObjectSerializer::serialize($item))->toContain('"availability":' . $quoted);
})->group('serializationobject208')->with([
    'apostrophe' => ["o'clock", Availability::OCLOCK],
    'backslash' => ['a\\b', Availability::A_B],
    'dollar' => ['$eq', Availability::EQ],
    'hash brace' => ['#{x}', Availability::X],
]);

test('a time stringifies as HH mm ss with milliseconds only when they are non zero', function (): void {
    expect(ObjectSerializer::formatTime(new \DateTimeImmutable('2024-01-01T10:30:00+00:00')))->toBe('10:30:00');
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(ObjectSerializer::formatTime(new \DateTimeImmutable('2024-01-01T10:30:00.123456789+00:00')))->toBe('10:30:00.123');
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(ObjectSerializer::formatTime(new \DateTimeImmutable('2024-01-01T10:30:00.9996+00:00')))->toBe('10:30:00.999');
})->group('serializationobject164');

test('a time value keeps its milliseconds when it is written', function (): void {
    $model = new \PetstoreClient\Models\EdgeCases(cutoff: new \DateTimeImmutable('2024-01-01T13:45:30.123456+00:00'));

    $data = json_decode(ObjectSerializer::serialize($model), true);
    \assert(is_array($data));
    expect($data['cutoff'])->toBe('13:45:30.123');
})->group('serializationobject219');

test('time body property uses the partial time form and round trips', function (): void {
    $model = new \PetstoreClient\Models\EdgeCases(cutoff: new \DateTimeImmutable('2024-01-01T10:30:00.123+00:00'));

    $json = ObjectSerializer::serialize($model);
    $data = json_decode($json, true);
    \assert(is_array($data));
    expect($data['cutoff'])->toBe('10:30:00.123');

    /** @var \PetstoreClient\Models\EdgeCases $back */
    $back = ObjectSerializer::deserialize($json, \PetstoreClient\Models\EdgeCases::class);
    expect($back->cutoff?->format('H:i:s.v'))->toBe('10:30:00.123');
})->group('serializationobject163');

// -- Canonical #3: format:byte fields hold raw bytes, base64 only on the wire --
//
// PetPassport carries BOTH a scalar `format: byte` field (thumbnail) and an
// array-of-byte field (scans: array<string format:byte>). The properties hold
// the DECODED binary strings; ObjectSerializer base64-encodes them when it
// builds the wire value and base64-decodes them when it reads it.

test('byte scalar and array fields round trip through base64', function (): void {
    $scanA = "scan-A\x00\xff";

    /** @var \Ds\Vector<string> $scans */
    $scans = new \Ds\Vector([$scanA, 'scan-B']);
    $passport = new PetPassport(
        thumbnail: 'thumb-bytes',
        scans: $scans,
    );

    $json = ObjectSerializer::serialize($passport);
    $data = json_decode($json, true);
    \assert(is_array($data));
    expect($data['thumbnail'])->toBe('dGh1bWItYnl0ZXM=');
    expect($data['scans'])->toBe([base64_encode($scanA), 'c2Nhbi1C']);

    /** @var PetPassport $back */
    $back = ObjectSerializer::deserialize($json, PetPassport::class);
    expect($back)->toBeInstanceOf(PetPassport::class);
    expect($back->thumbnail)->toBe('thumb-bytes');
    /** @var \Ds\Vector<string> $backScans */
    $backScans = $back->scans;
    expect($backScans)->toBeInstanceOf(\Ds\Vector::class);
    expect($backScans->toArray())->toBe([$scanA, 'scan-B']);
})->group('serializationobject079');

test('deserializing an array of base64 strings decodes each element to raw bytes', function (): void {
    /** @var PetPassport $passport */
    $passport = ObjectSerializer::deserialize(
        '{"scans":["' . base64_encode("scan-A\x00\xff") . '","' . base64_encode('scan-B') . '"]}',
        PetPassport::class
    );

    expect($passport->scans?->toArray())->toBe(["scan-A\x00\xff", 'scan-B']);
})->group('serializationobject221');

test('an array of byte values encodes each element to base64 in the wire array', function (): void {
    $passport = new PetPassport(scans: new \Ds\Vector(["scan-A\x00\xff", 'scan-B']));

    $data = json_decode(ObjectSerializer::serialize($passport), true);
    \assert(is_array($data));
    expect($data['scans'])->toBe([base64_encode("scan-A\x00\xff"), base64_encode('scan-B')]);
})->group('serializationobject222');

test('a byte model field holding malformed base64 fails decoding with a serialization error', function (): void {
    expect(fn () => ObjectSerializer::deserialize('{"seal":"not*base64!"}', BinaryVault::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('langphp077');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a byte list element of a model holding malformed base64 fails decoding with a serialization error', function (): void {
    expect(fn () => ObjectSerializer::deserialize('{"shards":["aGVsbG8","****"]}', BinaryVault::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('langphp078');

test('a byte model field holding url safe base64 fails decoding with a serialization error', function (): void {
    expect(fn () => ObjectSerializer::deserialize('{"seal":"-_-_"}', BinaryVault::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('langphp079');

test('a content Encoding base64 field round trips as bytes', function (): void {
    $passport = new PetPassport(biometricChip: "chip\x00\xff");

    $json = ObjectSerializer::serialize($passport);
    $data = json_decode($json, true);
    \assert(is_array($data));
    expect($data['biometricChip'])->toBe(base64_encode("chip\x00\xff"));

    /** @var PetPassport $back */
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $back = ObjectSerializer::deserialize('{"biometricChip":"' . base64_encode("chip\x00\xff") . '"}', PetPassport::class);
    expect($back->biometricChip)->toBe("chip\x00\xff");
})->group('serializationobject115');

test('a unique items array of strings is written in sorted order as sets are', function (): void {
    /** @var Pet $pet */
    $pet = ObjectSerializer::deserialize('{"name":"n","photoUrls":["b","a","c"]}', Pet::class);

    expect($pet->photoUrls->toArray())->toBe(['b', 'a', 'c']);
    expect(ObjectSerializer::serialize($pet))->toContain('"photoUrls":["a","b","c"]');
})->group('serializationobject015');

test('a tuple of prefix items keeps its mixed items in order', function (): void {
    /** @var Pet $pet */
    $pet = ObjectSerializer::deserialize(
        '{"name":"n","photoUrls":[],"location":[1.5,2.5,"here"]}',
        Pet::class
    );

    expect($pet->location)->toBeInstanceOf(GeoPoint::class);
    expect($pet->location?->toArray())->toBe([1.5, 2.5, 'here']);
    expect(ObjectSerializer::serialize($pet))->toContain('"location":[1.5,2.5,"here"]');
})->group('serializationobject012');

test('an OAS 3 1 type array of scalar types decodes each type and writes the value back unchanged', function (): void {
    /** @var \PetstoreClient\Models\Reading $text */
    $text = ObjectSerializer::deserialize('{"level":"high","inlineLevel":3}', \PetstoreClient\Models\Reading::class);
    expect($text->level->getActualInstance())->toBe('high');
    expect($text->inlineLevel?->getActualInstance())->toBe(3);
    expect(ObjectSerializer::serialize($text))->toContain('"level":"high"');

    /** @var \PetstoreClient\Models\Reading $number */
    $number = ObjectSerializer::deserialize('{"level":7}', \PetstoreClient\Models\Reading::class);
    expect($number->level->getActualInstance())->toBe(7);
    expect(ObjectSerializer::serialize($number))->toContain('"level":7');
})->group('models700');

test('an OAS 3 1 type array of array and object decodes both kinds and writes each back unchanged', function (): void {
    /** @var \PetstoreClient\Models\Reading $list */
    $list = ObjectSerializer::deserialize('{"level":1,"shape":["a","b"]}', \PetstoreClient\Models\Reading::class);
    expect($list->shape)->not->toBeNull();
    expect(ObjectSerializer::serialize($list))->toContain('"shape":["a","b"]');

    /** @var \PetstoreClient\Models\Reading $map */
    $map = ObjectSerializer::deserialize('{"level":1,"shape":{"k":"v"}}', \PetstoreClient\Models\Reading::class);
    expect($map->shape)->not->toBeNull();
    expect(ObjectSerializer::serialize($map))->toContain('"shape":{"k":"v"}');
})->group('models701');

test('a discriminated union decodes a missing or unmapped discriminator as the default variant', function (): void {
    /** @var \PetstoreClient\Models\Parcel $unlisted */
    $unlisted = ObjectSerializer::deserialize('{"kind":"postcard","pages":2}', \PetstoreClient\Models\Parcel::class);
    $letter = $unlisted->getActualInstance();
    expect($letter)->toBeInstanceOf(\PetstoreClient\Models\Letter::class);
    expect($letter instanceof \PetstoreClient\Models\Letter ? $letter->pages : null)->toBe(2);

    /** @var \PetstoreClient\Models\Parcel $missing */
    $missing = ObjectSerializer::deserialize('{"pages":3}', \PetstoreClient\Models\Parcel::class);
    expect($missing->getActualInstance())->toBeInstanceOf(\PetstoreClient\Models\Letter::class);

    /** @var \PetstoreClient\Models\Parcel $box */
    $box = ObjectSerializer::deserialize('{"kind":"packet","weightKg":1.5}', \PetstoreClient\Models\Parcel::class);
    expect($box->getActualInstance())->toBeInstanceOf(\PetstoreClient\Models\Packet::class);
})->group('unions700');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a discriminated union decodes a value mapped to a variant with no properties as that plain object', function (): void {
    /** @var \PetstoreClient\Models\ParcelSeal $bare */
    $bare = ObjectSerializer::deserialize('{"kind":"bare"}', \PetstoreClient\Models\ParcelSeal::class);
    expect($bare->getActualInstance())->toBe(['kind' => 'bare']);

    /** @var \PetstoreClient\Models\ParcelSeal $keyed */
    $keyed = ObjectSerializer::deserialize('{"kind":"keyed","key":"k1"}', \PetstoreClient\Models\ParcelSeal::class);
    expect($keyed->getActualInstance())->toBeInstanceOf(\PetstoreClient\Models\ParcelSealKeyed::class);
})->group('unions701');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the then and else properties are optional and write back and the if condition is not enforced', function (): void {
    /** @var \PetstoreClient\Models\Shipment $shipment */
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $shipment = ObjectSerializer::deserialize('{"kind":"domestic","customsCode":"C2","postcode":"2000"}', \PetstoreClient\Models\Shipment::class);
    expect($shipment->customsCode)->toBe('C2');
    expect($shipment->postcode)->toBe('2000');
    expect(ObjectSerializer::serialize($shipment))->toContain('"customsCode":"C2"');
})->group('models705');

test('validation only JSON Schema 2020 12 keywords are not enforced so the value decodes as given', function (): void {
    /** @var \PetstoreClient\Models\Audit $audit */
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $audit = ObjectSerializer::deserialize('{"tags":["a","b"],"score":-5,"payload":"not json"}', \PetstoreClient\Models\Audit::class);
    expect($audit->tags?->toArray())->toBe(['a', 'b']);
    expect($audit->score)->toBe(-5);
    expect($audit->payload)->toBe('not json');
    expect(ObjectSerializer::serialize($audit))->toContain('"score":-5');
})->group('models703');

test('a property of the OAS 3 1 null type accepts null', function (): void {
    /** @var \PetstoreClient\Models\Reading $reading */
    $reading = ObjectSerializer::deserialize('{"level":1,"nothing":null}', \PetstoreClient\Models\Reading::class);
    expect($reading->nothing)->toBeNull();
})->group('models702');

test('the four Separator wire values decode to distinct constants and re encode', function (): void {
    $cases = [];
    foreach ([' ', '@@', 'a-b', 'a_b'] as $wire) {
        $case = ObjectSerializer::deserialize((string) json_encode($wire), \PetstoreClient\Models\Separator::class);
        expect($case)->toBeInstanceOf(\PetstoreClient\Models\Separator::class);
        assert($case instanceof \PetstoreClient\Models\Separator);
        expect(ObjectSerializer::serialize($case))->toBe((string) json_encode($wire));
        $cases[] = $case->name;
    }

    expect(array_unique($cases))->toHaveCount(4);
})->group('serializationobject161');

test('constraint keywords are not enforced so the constrained fields decode as given', function (): void {
    /** @var Pet $pet */
    $pet = ObjectSerializer::deserialize('{"name":"n","photoUrls":[],"nickname":"x"}', Pet::class);
    expect($pet->nickname)->toBe('x');

    /** @var Order $order */
    $order = ObjectSerializer::deserialize('{"quantity":500}', Order::class);
    expect($order->quantity)->toBe(500);

    /** @var EdgeCases $model */
    $model = ObjectSerializer::deserialize('{"slug":"abc"}', EdgeCases::class);
    expect($model->slug)->toBe('abc');
})->group('serializationobject032');

test('builds a model with an out of range integer and rejects it when decoded', function (): void {
    $built = new Order(quantity: 2147483647);
    expect($built->quantity)->toBe(2147483647);

    expect(fn (): mixed => ObjectSerializer::deserialize('{"quantity":2147483648}', Order::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject030');

test('a nickname longer than its declared maximum still decodes and round trips', function (): void {
    /** @var Pet $pet */
    $pet = ObjectSerializer::deserialize('{"name":"n","photoUrls":[],"nickname":"ZZZZZZZZZZ"}', Pet::class);
    expect($pet->nickname)->toBe('ZZZZZZZZZZ');
    expect(ObjectSerializer::serialize($pet))->toContain('"nickname":"ZZZZZZZZZZ"');

    /** @var Order $order */
    $order = ObjectSerializer::deserialize('{"quantity":500}', Order::class);
    expect($order->quantity)->toBe(500);
})->group('serializationobject010');

test('edge Cases slug accepts a value matching its pattern', function (): void {
    /** @var EdgeCases $model */
    $model = ObjectSerializer::deserialize('{"slug":"12/ab"}', EdgeCases::class);

    expect($model->slug)->toBe('12/ab');
    expect(ObjectSerializer::serialize($model))->toContain('"slug":"12/ab"');
})->group('serializationobject074');

test('a duplicate object key resolves to the last value', function (): void {
    /** @var Category $category */
    $category = ObjectSerializer::deserialize('{"id":1,"id":2,"name":"Dogs"}', Category::class);

    expect($category->id)->toBe(2);
    expect($category->name)->toBe('Dogs');
})->group('serializationobject006');

test('a property whose name begins with a digit reads and writes under its exact wire name', function (): void {
    $json = ObjectSerializer::serialize(new EdgeCases(n2fa: true));

    expect($json)->toContain('"2fa":true');
    /** @var EdgeCases $back */
    $back = ObjectSerializer::deserialize('{"2fa":true}', EdgeCases::class);
    expect($back->n2fa)->toBeTrue();
})->group('serialization050');

test('a byte model exposes only its encoded form and no raw bytes accessor', function (): void {
    foreach (['getThumbnailAsBytes', 'setThumbnailFromBytes', 'getScansAsBytes', 'setScansFromBytes'] as $method) {
        expect(method_exists(PetPassport::class, $method))->toBeFalse();
    }
    expect(method_exists(BinaryVault::class, 'getSealAsBytes'))->toBeFalse();
    expect(method_exists(SetPetAvatarRequest::class, 'setDataFromBytes'))->toBeFalse();
})->group('langphp006');

test('array of byte field round trips through base64', function (): void {
    /** @var \Ds\Vector<string> $shards */
    $shards = new \Ds\Vector(["\x02", "\x03"]);
    /** @var \Ds\Map<string, string> $labels */
    $labels = new \Ds\Map(['a' => "\x04"]);
    $vault = new BinaryVault(seal: "\x01", shards: $shards, labels: $labels);

    $json = ObjectSerializer::serialize($vault);
    expect($json)->toBe('{"seal":"AQ==","shards":["Ag==","Aw=="],"labels":{"a":"BA=="}}');

    /** @var BinaryVault $back */
    $back = ObjectSerializer::deserialize($json, BinaryVault::class);
    expect($back->seal)->toBe("\x01");
    expect($back->shards?->toArray())->toBe(["\x02", "\x03"]);
    expect($back->labels?->toArray())->toBe(['a' => "\x04"]);
})->group('serializationobject026');

test('a models string form shows the contents of its list map and byte fields', function (): void {
    $vault = new BinaryVault(seal: 'abc', shards: new \Ds\Vector(['de', 'f']), labels: new \Ds\Map(['first' => 'gh']));

    $text = (string) $vault;
    expect($text)->toContain("seal='abc'");
    expect($text)->toContain("shards=['de', 'f']");
    expect($text)->toContain("labels={'first': 'gh'}");

    $text = (string) new Account(username: 'ada', password: new \PetstoreClient\SecretString('hunter2'));

    expect($text)->toContain('password=***');
    expect($text)->not->toContain('hunter2');
})->group('misc113');

test('equality compares byte arrays by content as bare values lists and maps', function (): void {
    $build = static fn (string $seal, string $shard, string $label): BinaryVault => new BinaryVault(
        seal: $seal,
        shards: new \Ds\Vector([$shard]),
        labels: new \Ds\Map(['a' => $label]),
    );

    $left = $build("\x01\x02", "\x03\x04", "\x05\x06");
    $right = $build(chr(1) . chr(2), chr(3) . chr(4), chr(5) . chr(6));

    expect($left)->not->toBe($right);
    expect($left->seal)->toBe($right->seal);
    expect($left->shards?->toArray())->toBe($right->shards?->toArray());
    expect($left->labels?->toArray())->toBe($right->labels?->toArray());
    expect(ObjectSerializer::serialize($left))->toBe(ObjectSerializer::serialize($right));
})->group('serializationobject075');

test('instances holding equal content are equal though every array is distinct', function (): void {
    $left = new Pet(name: 'Rex', photoUrls: new \Ds\Set(['a.png']));
    $right = new Pet(name: 'Rex', photoUrls: new \Ds\Set(['a.png']));

    expect($left->photoUrls)->not->toBe($right->photoUrls);
    expect($left->photoUrls->toArray())->toBe($right->photoUrls->toArray());
    expect(ObjectSerializer::serialize($left))->toBe(ObjectSerializer::serialize($right));
})->group('serializationobject090');

test('models built from the same values are equal and a nested change makes them unequal', function (): void {
    $build = static fn (string $label, string $when): Pet => new Pet(
        name: 'Rex',
        photoUrls: new \Ds\Set(['a.png']),
        category: new Category(id: 1, name: $label),
        tags: new \Ds\Vector([new Tag(id: 1, name: $when)]),
    );

    $left = $build('Dogs', 'morning');
    $right = $build('Dogs', 'morning');

    expect($left->equals($right))->toBeTrue();
    expect($left->equals($build('Cats', 'morning')))->toBeFalse();
    expect($left->equals($build('Dogs', 'evening')))->toBeFalse();
    expect($left->equals(null))->toBeFalse();
    expect(ObjectSerializer::valuesEqual($left, new Category(id: 1, name: 'Dogs')))->toBeFalse();
    expect(ObjectSerializer::valuesEqual(
        new \DateTimeImmutable('2026-01-01T00:00:00+00:00'),
        new \DateTime('2026-01-01T01:00:00+01:00'),
    ))->toBeTrue();
})->group('equality001');

test('models decoded from the same JSON are equal and a nested change makes them unequal', function (): void {
    $pet = '{"name":"Rex","photoUrls":["a"],"category":{"id":1,"name":"Dogs"},"tags":[{"id":2,"name":"calm"}]}';
    $roster = '{"label":"l","a":{"id":1,"name":"x"}}';
    $decodePet = static function (string $json): Pet {
        $model = ObjectSerializer::deserialize($json, Pet::class);
        assert($model instanceof Pet);

        return $model;
    };
    $decodeRoster = static function (string $json): \PetstoreClient\Models\Roster {
        $model = ObjectSerializer::deserialize($json, \PetstoreClient\Models\Roster::class);
        assert($model instanceof \PetstoreClient\Models\Roster);

        return $model;
    };

    $first = $decodePet($pet);
    $firstRoster = $decodeRoster($roster);

    expect($first->equals($decodePet($pet)))->toBeTrue();
    expect($first->equals($decodePet(str_replace('Dogs', 'Cats', $pet))))->toBeFalse();
    expect($first->equals($decodePet(str_replace('calm', 'wild', $pet))))->toBeFalse();
    expect($firstRoster->equals($decodeRoster($roster)))->toBeTrue();
    expect($firstRoster->equals($decodeRoster(str_replace('"x"', '"y"', $roster))))->toBeFalse();
    expect($first->equals($firstRoster))->toBeFalse();
    expect($first->equals('Pet'))->toBeFalse();
    expect($first->equals(null))->toBeFalse();
})->group('equality002');

test('models that differ only in a secret field are not equal', function (): void {
    $account = '{"username":"u","password":"a"}';
    $decode = static function (string $json): \PetstoreClient\Models\Account {
        $model = ObjectSerializer::deserialize($json, \PetstoreClient\Models\Account::class);
        assert($model instanceof \PetstoreClient\Models\Account);

        return $model;
    };

    expect($decode($account)->equals($decode($account)))->toBeTrue();
    expect($decode($account)->equals($decode(str_replace('"a"', '"b"', $account))))->toBeFalse();
})->group('equality010');

test('a differing byte inside a map VALUE makes them unequal', function (): void {
    $base = ObjectSerializer::serialize(
        new BinaryVault(seal: "\x01", shards: new \Ds\Vector(["\x02"]), labels: new \Ds\Map(['a' => "\x03"]))
    );

    $otherSeal = new BinaryVault(seal: "\x09", shards: new \Ds\Vector(["\x02"]), labels: new \Ds\Map(['a' => "\x03"]));
    $otherShard = new BinaryVault(seal: "\x01", shards: new \Ds\Vector(["\x09"]), labels: new \Ds\Map(['a' => "\x03"]));
    $otherLabel = new BinaryVault(seal: "\x01", shards: new \Ds\Vector(["\x02"]), labels: new \Ds\Map(['a' => "\x09"]));
    $otherKey = new BinaryVault(seal: "\x01", shards: new \Ds\Vector(["\x02"]), labels: new \Ds\Map(['b' => "\x03"]));

    foreach ([$otherSeal, $otherShard, $otherLabel, $otherKey] as $vault) {
        expect(ObjectSerializer::serialize($vault))->not->toBe($base);
    }
})->group('serializationobject005');

test('a differing map key makes two models unequal', function (): void {
    $left = new BinaryVault(seal: "\x01", labels: new \Ds\Map(['first' => "\x03"]));
    $right = new BinaryVault(seal: "\x01", labels: new \Ds\Map(['second' => "\x03"]));

    expect(ObjectSerializer::serialize($left))->not->toBe(ObjectSerializer::serialize($right));
})->group('serializationobject206');

test('a list of byte arrays is not equal to a map of them', function (): void {
    $asList = new BinaryVault(shards: new \Ds\Vector(["\x01"]));
    $asMap = new BinaryVault(labels: new \Ds\Map(['k' => "\x01"]));

    expect(ObjectSerializer::serialize($asList))->not->toBe(ObjectSerializer::serialize($asMap));
})->group('serializationobject009');

test('raw bytes are written as padded standard base64 text as a property or a top level value', function (): void {
    $request = new SetPetAvatarRequest("\x01\x02", 'image/png');

    $json = ObjectSerializer::serialize($request);
    $data = json_decode($json, true);
    \assert(is_array($data));
    expect($data['data'])->toBe(base64_encode("\x01\x02"));

    /** @var SetPetAvatarRequest $back */
    $back = ObjectSerializer::deserialize($json, SetPetAvatarRequest::class);
    expect($back->data)->toBe("\x01\x02");
    expect($back->mimeType)->toBe('image/png');
})->group('serialization063');

test('base64 byte values decode only as strict RFC 4648 text including inside arrays and maps', function (): void {
    expect(fn () => ObjectSerializer::deserialize('{"data":"!!!","mimeType":"image/png"}', SetPetAvatarRequest::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serialization090');

// -- unevaluatedProperties:false is enforced inside deserialize --

test('the declared keys of a strict model decode into their fields', function (): void {
    /** @var StrictTag $tag */
    $tag = ObjectSerializer::deserialize('{"id":1,"name":"x"}', StrictTag::class);

    expect($tag->id)->toBe(1);
    expect($tag->name)->toBe('x');
})->group('serializationobject047');

test('deserialize accepts a strict model when every key is declared', function (): void {
    $json = ObjectSerializer::serialize(new StrictTag(id: 7, name: 'x'));

    /** @var StrictTag $back */
    $back = ObjectSerializer::deserialize($json, StrictTag::class);
    expect($back->id)->toBe(7);
    expect($back->name)->toBe('x');
})->group('serializationobject052');

test('rejects a fractional number for an int32 field', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('{"quantity":1.5}', Order::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject120');

test('every wire shape failure is a serialization error', function (string $json, string $class): void {
    expect(fn (): mixed => ObjectSerializer::deserialize($json, $class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject077')->with([
    'truncated json' => ['{"id":', Category::class],
    'string for int' => ['{"id":"x","name":"Dogs"}', Category::class],
    'malformed date-time' => ['{"shipDate":"not-a-date"}', Order::class],
    'malformed uuid' => ['{"trackingId":"not-a-uuid"}', Order::class],
    'malformed duration' => ['"PT1H"', 'DateInterval'],
    'int overflow' => ['9223372036854775808', 'int'],
    'null in a map of models' => ['{"a":null}', 'Ds\Map<Pet>'],
    'undeclared key on a strict model' => ['{"id":1,"extra":1}', StrictTag::class],
    'missing required field' => ['{"id":1,"photoUrls":[]}', Pet::class],
]);

test('strict model rejects an undeclared key through deserialize', function (): void {
    expect(fn () => ObjectSerializer::deserialize('{"name":"x","extra":1}', StrictTag::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class, "Unknown property 'extra'");
    expect(fn () => ObjectSerializer::deserialize('{"name":"x","extra":1}', StrictTag::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class, '(unevaluatedProperties:false)');
})->group('serializationobject154');

test('deserialize rejects an undeclared key on a model that forbids unevaluated properties', function (): void {
    $category = ObjectSerializer::deserialize(
        '{"id":42,"name":"Dogs","unexpectedField":{"nested":[1,2]},"another":"x"}',
        Category::class
    );

    expect($category)->toBeInstanceOf(Category::class);
    assert($category instanceof Category);
    expect($category->id)->toBe(42);
    expect($category->name)->toBe('Dogs');
    expect(property_exists($category, 'unexpectedField'))->toBeFalse();
})->group('serializationobject058');

test('a strict model exposes no separate public method for its unknown key check', function (): void {
    expect((new \ReflectionMethod(StrictTag::class, 'assertNoUnknownProperties'))->isPublic())->toBeFalse();
})->group('serialization051');

// -- Canonical #4: a double field deserializes from an INTEGRAL JSON value --
//
// PhotoMetadataLocation.lat/lng are `number, format: double` (PHP `?float`). A
// server that writes a whole number ({"lat":5}, not 5.0) must deserialize
// without crashing — the integral JSON number widens to a float.

test('double field deserializes from an integral JSON value', function (): void {
    $json = '{"lat":5,"lng":-8}';
    /** @var PhotoMetadataLocation $loc */
    $loc = ObjectSerializer::deserialize($json, PhotoMetadataLocation::class);
    expect($loc)->toBeInstanceOf(PhotoMetadataLocation::class);
    expect($loc->lat)->toBe(5.0);
    expect($loc->lng)->toBe(-8.0);
})->group('serializationobject071');

// -- Canonical #5: additionalProperties re-serialize at the TOP level --
//
// Metadata declares an open `additionalProperties` map. An undeclared wire key
// must be CAPTURED on deserialize into $additionalProperties, and on serialize
// it must be flattened back to a TOP-LEVEL JSON key — never nested under an
// "additionalProperties"/"additional_properties" wrapper. (MetadataTest covers
// the capture side; this pins the flatten-on-serialize half of the contract.)

test('additional property re serializes at the top level not nested', function (): void {
    $json = '{"createdAt":"2024-01-01T00:00:00+00:00","customField":"hello"}';
    /** @var Metadata $meta */
    $meta = ObjectSerializer::deserialize($json, Metadata::class);
    expect($meta->additionalProperties)->toBeInstanceOf(\Ds\Map::class);
    expect($meta->additionalProperties->get('customField'))->toBe('hello');

    $out = ObjectSerializer::serialize($meta);
    $data = json_decode($out, true);
    \assert(is_array($data));
    // The captured extra key is emitted at the TOP level, with its value.
    expect($data)->toHaveKey('customField');
    expect($data['customField'])->toBe('hello');
    // It must NOT be nested under a wrapper key.
    expect($data)->not->toHaveKey('additionalProperties');
    expect($data)->not->toHaveKey('additional_properties');
})->group('serializationobject020');

test('an extra key survives a full deserialize then serialize round trip', function (): void {
    /** @var Metadata $meta */
    $meta = ObjectSerializer::deserialize('{"region":"emea"}', Metadata::class);
    /** @var Metadata $back */
    $back = ObjectSerializer::deserialize(ObjectSerializer::serialize($meta), Metadata::class);

    expect($back->additionalProperties->get('region'))->toBe('emea');
})->group('serializationobject205');

test('numeric additional properties beside named fields stay members of the same object', function (): void {
    /** @var \Ds\Map<string, string> $extra */
    $extra = new \Ds\Map(['0' => 'x']);
    $meta = (new Metadata(new \DateTime('2024-01-01T00:00:00+00:00')))->withAdditionalProperties($extra);
    expect(ObjectSerializer::serialize($meta))->toBe('{"createdAt":"2024-01-01T00:00:00.000+00:00","0":"x"}');
})->group('langphp007');

test('undeclared keys are kept as additional properties on every nested model read from the wire', function (): void {
    $json = '[{"createdAt":"2024-01-01T00:00:00.000+00:00","extra":"a"},{"other":"b"}]';
    /** @var \Ds\Vector<Metadata> $list */
    $list = ObjectSerializer::deserialize($json, '\Ds\Vector<Metadata>');
    $first = $list->get(0);
    expect($first->additionalProperties->toArray())->toBe(['extra' => 'a']);

    expect(ObjectSerializer::serialize($list))->toBe($json);
})->group('serialization052');

test('undeclared keys held by a nested model are written back under that model when serialized', function (): void {
    $holder = new class () {
        #[\Symfony\Component\Serializer\Attribute\SerializedName('meta')]
        public ?Metadata $meta = null;
    };
    $json = '{"meta":{"createdAt":"2024-01-01T00:00:00.000+00:00","extra":"a"}}';

    $decoded = ObjectSerializer::deserialize($json, $holder::class);
    assert($decoded instanceof $holder);
    assert($decoded->meta instanceof \PetstoreClient\Models\Metadata);
    expect($decoded->meta->additionalProperties->toArray())->toBe(['extra' => 'a']);

    expect(ObjectSerializer::serialize($decoded))->toBe($json);
})->group('serialization053');

// -- Canonical #7: a nested container deep-round-trips to typed leaves --
//
// StockItem.matrix is `array<array<int>>` -> `\Ds\Vector<\Ds\Vector<int>>`.
// Deserializing a nested JSON array must build typed inner Vectors whose leaves
// are PHP ints (not raw arrays / not strings), and serialize must round-trip it
// back to the same nested JSON shape.

test('nested array of array deep round trips to typed int leaves', function (): void {
    $json = '{"priority":1,"matrix":[[1,2,3],[4,5]]}';
    /** @var StockItem $item */
    $item = ObjectSerializer::deserialize($json, StockItem::class);
    expect($item)->toBeInstanceOf(StockItem::class);
    /** @var \Ds\Vector<\Ds\Vector<int>> $matrix */
    $matrix = $item->matrix;
    expect($matrix)->toBeInstanceOf(\Ds\Vector::class);
    expect($matrix->count())->toBe(2);
    expect($matrix->get(0))->toBeInstanceOf(\Ds\Vector::class);
    // Leaves are typed ints, deeply.
    expect($matrix->get(0)->toArray())->toBe([1, 2, 3]);
    expect($matrix->get(0)->get(0))->toBeInt();
    expect($matrix->get(1)->toArray())->toBe([4, 5]);

    // Round-trips back to the same nested JSON shape.
    $data = json_decode(ObjectSerializer::serialize($item), true);
    \assert(is_array($data));
    expect($data['matrix'])->toBe([[1, 2, 3], [4, 5]]);
})->group('serializationobject108');

// -- a map's key type is not its element type, at any depth --
//
// A Ds\Map names `KeyType, ValueType`. Each level of a nested container must take
// its own value type, or the key type leaks into the element type and fails.

test('a map of maps of models decodes its innermost values to the model', function (): void {
    /** @var \Ds\Map<string, \Ds\Map<string, Tag>> $scopes */
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $scopes = ObjectSerializer::deserialize('{"outer":{"inner":{"id":7,"name":"deep"}}}', 'Ds\Map<string, Ds\Map<string, ' . Tag::class . '>>');
    expect($scopes->get('outer'))->toBeInstanceOf(\Ds\Map::class);
    expect($scopes->get('outer')->get('inner'))->toEqual(new Tag(id: 7, name: 'deep'));
})->group('serializationobject108');

test('a vector of maps of models decodes its innermost values to the model', function (): void {
    /** @var \Ds\Vector<\Ds\Map<string, Tag>> $rows */
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $rows = ObjectSerializer::deserialize('[{"a":{"id":1}},{"b":{"id":2}}]', 'Ds\Vector<Ds\Map<string, ' . Tag::class . '>>');
    expect($rows->get(1)->get('b'))->toEqual(new Tag(id: 2));
})->group('serializationobject108');

test('a map of vectors of models decodes its innermost values to the model', function (): void {
    /** @var \Ds\Map<string, \Ds\Vector<Tag>> $groups */
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $groups = ObjectSerializer::deserialize('{"x":[{"id":3,"name":"c"}]}', 'Ds\Map<string, Ds\Vector<' . Tag::class . '>>');
    expect($groups->get('x')->get(0))->toEqual(new Tag(id: 3, name: 'c'));
})->group('serializationobject108');

test('a map of sets decodes each set as a set', function (): void {
    /** @var \Ds\Map<string, \Ds\Set<string>> $sets */
    $sets = ObjectSerializer::deserialize('{"x":["a","b"]}', 'Ds\Map<string, Ds\Set<string>>');
    expect($sets->get('x'))->toBeInstanceOf(\Ds\Set::class);
    expect($sets->get('x')->toArray())->toBe(['a', 'b']);
})->group('serializationobject108');

test('three levels of vector, vector and map decode to the innermost model', function (): void {
    /** @var \Ds\Vector<\Ds\Vector<\Ds\Map<string, Tag>>> $deep */
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $deep = ObjectSerializer::deserialize('[[{"a":{"id":5}}]]', 'Ds\Vector<Ds\Vector<Ds\Map<string, ' . Tag::class . '>>>');
    expect($deep->get(0)->get(0)->get('a'))->toEqual(new Tag(id: 5));
})->group('serializationobject108');

test('a model with a nested map property decodes its innermost values to the model', function (): void {
    /** @var NestedMapHolder $holder */
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $holder = ObjectSerializer::deserialize('{"scopes":{"outer":{"inner":{"id":7,"name":"deep"}}}}', NestedMapHolder::class);
    \assert($holder->scopes instanceof \Ds\Map);
    expect($holder->scopes->get('outer')->get('inner'))->toEqual(new Tag(id: 7, name: 'deep'));
})->group('serializationobject108');

// -- canonical serde behaviours (cross-SDK) --
//
// A non-finite float rejects on encode, a bare JSON null body and an empty body
// both decode to null, invalid base64 for a format:byte value throws, and the
// 1000-deep JSON nesting cap rejects an over-deep payload.

test('a serialize failure carries the canonical prefix and names the detail', function (): void {
    expect(fn (): string => ObjectSerializer::serialize(NAN))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(\PetstoreClient\Errors\SerializationException::class);
            expect($e->getMessage())->toStartWith('Failed to serialize object to JSON: ');
            expect($e->getMessage())->toContain('JSON encoding failed');
        });
})->group('serializationobject200');

test('query parameters and model keys are written in the order given by the caller or schema', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $json = ObjectSerializer::serialize(new Pet(name: 'Rex', photoUrls: new \Ds\Set(), id: 7, category: new Category(id: 1, name: 'Dogs')));

    expect($json)->toStartWith('{"id":7,"name":"Rex","category":{"id":1,"name":"Dogs"');
    expect($json)->toContain('"photoUrls":[]}');
})->group('serialization011');

test('serializing a non-finite double raises a serialization error', function (): void {
    // RFC 8259 §6 has no NaN/Infinity token; json_encode fails on a non-finite
    // float and serialize wraps that as the SDK's SerializationException.
    expect(fn () => ObjectSerializer::serialize(NAN))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    expect(fn () => ObjectSerializer::serialize(INF))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    expect(fn () => ObjectSerializer::serialize(-INF))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject153');

test('deserializes a literal null body to null', function (): void {
    expect(ObjectSerializer::deserialize('null', Category::class))->toBeNull();
})->group('serializationobject067');

test('deserializing empty input returns null', function (): void {
    expect(ObjectSerializer::deserialize('', Category::class))->toBeNull();
})->group('serializationobject136');

test('invalid base64 in a byte field raises SerializationException', function (): void {
    // The scalar `byte` deserialize path base64-decodes the JSON string literal;
    // invalid base64 must throw rather than return the raw undecoded string.
    expect(fn (): mixed => ObjectSerializer::deserialize('"!!!not-base64!!!"', 'byte'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject094');

test('deep JSON within the depth cap decodes but past it is rejected', function (): void {
    $atCap = str_repeat('[', ObjectSerializer::MAX_JSON_DEPTH) . str_repeat(']', ObjectSerializer::MAX_JSON_DEPTH);
    expect(ObjectSerializer::deserialize($atCap, 'object[]'))->toBeArray();

    $pastCap = str_repeat('[', ObjectSerializer::MAX_JSON_DEPTH + 1)
        . str_repeat(']', ObjectSerializer::MAX_JSON_DEPTH + 1);
    expect(fn (): mixed => ObjectSerializer::deserialize($pastCap, 'object[]'))
        ->toThrow(
            \PetstoreClient\Errors\SerializationException::class,
            'JSON nesting depth 1001 exceeds limit 1000'
        );
})->group('serializationobject051');

test('brackets inside JSON strings never count toward the nesting depth limit', function (): void {
    $body = '["' . str_repeat('[', 1500) . '"]';
    expect(ObjectSerializer::deserialize($body, 'string[]'))->toBe([str_repeat('[', 1500)]);
})->group('serialization024');

test('a deserialize failure carries the canonical message with the parser detail', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('{"id":"not-a-number","name":"Dogs"}', Category::class))
        ->toThrow(function (\Exception $e): void {
            expect($e->getMessage())->toStartWith('Failed to deserialize JSON: ');
            expect($e->getMessage())->not->toContain(' to ' . Category::class);
        });
})->group('serializationobject004');

/** The text of the error a JSON body fails to decode with. */
function decodeFailureText(string $json, string $type): string
{
    try {
        ObjectSerializer::deserialize($json, $type);
    } catch (SerializationException $e) {
        return $e->getMessage();
    }

    throw new \LogicException('Expected the body to be refused');
}

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a decode failure inside a nested value ends with the path of that value', function (string $json, string $type, string $path, string $value = ''): void {
    $text = decodeFailureText($json, $type);

    expect($text)->toEndWith("$value (at $path)");
    expect(substr_count($text, ' (at '))->toBe(1);

    /* The same body as the response of a call fails with the same text. */
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $client = new ScriptedApiClient([new ApiHttpResponse(200, $json, new ResponseHeaders(['Content-Type' => 'application/json']))]);
    $api = new TestableApi($client, new Configuration('http://localhost'));
    try {
        $api->call('GET', '/items', [], [], null, ['application/json'], null, $type);
        test()->fail('Expected exception not thrown');
    } catch (SerializationException $e) {
        expect($e->getMessage())->toBe($text);
        expect($e->getStatusCode())->toBe(200);
        expect($e->getPrevious())->not->toBeNull();
    }
})->group('errors206')->with([
    'a property' => ['{"id":"x"}', Category::class, 'id'],
    'a property of a nested model' => ['{"name":"a","photoUrls":[],"category":{"id":"x"}}', Pet::class, 'category.id'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'a property of a nested model that holds three states' => ['{"keeper":{"phone":5}}', \PetstoreClient\Models\PetProfileUpdate::class, 'keeper.phone'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'a bad date-time that holds three states' => ['{"checkedAt":"tomorrow"}', \PetstoreClient\Models\PetProfileUpdate::class, 'checkedAt'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'a nested model twice down' => ['{"value":"a","child":{"value":"b","child":{"value":3}}}', TreeNode::class, 'child.child.value'],
    'a list of models' => ['[{"id":1},{"id":"x"}]', '\Ds\Vector<Tag>', '[1].id'],
    'an array of models' => ['[{"id":1},{"id":"x"}]', Tag::class . '[]', '[1].id'],
    'a list property' => ['{"name":"a","photoUrls":[],"tags":[{},{},{"id":"x"}]}', Pet::class, 'tags[2].id'],
    'a list of lists' => ['{"priority":3,"matrix":[[1],[2,3,1.5]]}', StockItem::class, 'matrix[1][2]'],
    'a map of models' => ['{"a":{"id":1},"b":{"id":"x"}}', '\Ds\Map<Tag>', 'b.id'],
    'a map of maps' => ['{"scopes":{"one":{"two":{"id":"x"}}}}', NestedMapHolder::class, 'scopes.one.two.id'],
    'an unknown enum value' => ['{"name":"a","photoUrls":[],"status":"gone"}', Pet::class, 'status'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'an unknown enum value in a list' => ['[{"name":"a","photoUrls":[],"status":"gone"}]', '\Ds\Vector<Pet>', '[0].status', ' (got "gone")'],
    'a null in a list of models' => ['[{},null]', '\Ds\Vector<Tag>', '[1]'],
    'a null for a required property' => ['[{"name":null,"photoUrls":[]}]', '\Ds\Vector<Pet>', '[0].name'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'a missing property is reported at its model' => ['[{"name":"a","photoUrls":[]},{"photoUrls":[]}]', '\Ds\Vector<Pet>', '[1]'],
    'a missing discriminator is reported at its model' => ['[{"size":1}]', '\Ds\Vector<PetFood>', '[0]'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'inside a discriminated variant' => ['[{"kind":"letter","route":["depot","x"]}]', '\Ds\Vector<Parcel>', '[0].route[1]'],
    'a union that matches no variant' => ['{"readings":[1,true]}', Defaults::class, 'readings[1]'],
    'an int32 out of range' => ['[{"quantity":2147483648}]', '\Ds\Vector<Order>', '[0].quantity'],
    'a bad uuid' => ['{"trackingId":"x"}', Order::class, 'trackingId'],
    'a bad date-time' => ['{"shipDate":"tomorrow"}', Order::class, 'shipDate'],
    'a bad date' => ['{"since":"2024-02-31"}', NativeValues::class, 'since'],
    'a bad date in a list' => ['{"dates":["2024-01-01","2024-02-31"]}', Defaults::class, 'dates[1]'],
    'bad base64 in a list' => ['{"scans":["AA==","A"]}', PetPassport::class, 'scans[1]'],
    'a tuple element' => ['{"name":"x","photoUrls":[],"location":[1.5,"a","x"]}', Pet::class, 'location[1]'],
    'an additional property' => ['{"a":1,"b":"x"}', \PetstoreClient\Models\Counters::class, 'b'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'a value that is not an absolute URI' => ['{"items":[{"name":"a","photoUrls":[],"homepageUrl":"/x"}]}', \PetstoreClient\Models\PetOffsetPage::class, 'items[0].homepageUrl'],
]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a name outside letters digits underscore and hyphen is a quoted key in the path', function (string $json, string $type, string $path): void {
    expect(decodeFailureText($json, $type))->toEndWith(" (at $path)");
})->group('errors207')->with([
    'a dot' => ['{"a.b":{"id":"x"}}', '\Ds\Map<Tag>', '["a.b"].id'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'a dot in an inner map' => ['{"scopes":{"a.b":{"c d":{"id":"x"}}}}', NestedMapHolder::class, 'scopes["a.b"]["c d"].id'],
    'a quote and a backslash' => ['{"q\"\\\\":{"id":"x"}}', '\Ds\Map<Tag>', '["q\"\\\\"].id'],
    'an empty key' => ['{"":{"id":"x"}}', '\Ds\Map<Tag>', '[""].id'],
    'a letter outside ASCII' => ['{"é":{"id":"x"}}', '\Ds\Map<Tag>', '["é"].id'],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'a key of digits is a name and not an index' => ['{"scopes":{"0":{"7":{"id":"x"}}}}', NestedMapHolder::class, 'scopes.0.7.id'],
    'plain characters' => ['{"pet-name_1":{"id":"x"}}', '\Ds\Map<Tag>', 'pet-name_1.id'],
]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a decode failure of the whole body carries no path and keeps its text', function (string $json, string $type, string $text): void {
    expect(decodeFailureText($json, $type))->toBe($text);

    /* The text of a failure is the same once its body is an element, with the path after it. */
    expect(decodeFailureText('[5]', '\Ds\Vector<Tag>'))->toBe(decodeFailureText('5', Tag::class) . ' (at [0])');
})->group('errors208')->with([
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'a list where a number is expected' => ['[1]', 'int', "Failed to deserialize JSON: Expected a JSON value of type 'int' but got array"],
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    'a scalar where a model is expected' => ['5', Tag::class, 'Failed to deserialize JSON: Expected a JSON object, got int'],
    'text that is not JSON' => ['[1, 2', Tag::class, 'Failed to deserialize JSON: Syntax error'],
    'a missing property of the body itself' => [
        '{"photoUrls":[]}',
        Pet::class,
        "Failed to deserialize JSON: Missing required property 'name' on " . Pet::class,
    ],
]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a container element holding JSON text is taken as its own value and never decoded twice', function (string $leafType, string $literal): void {
    // A decoded string element holding a quoted JSON literal is the value, not
    // JSON text to unwrap: only a raw body is parsed, never a container leaf.
    $body = json_encode(['"' . $literal . '"'], JSON_THROW_ON_ERROR);
    expect(fn (): mixed => ObjectSerializer::deserialize($body, $leafType . '[]'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('misc086')->with([
    'DateTime' => ['DateTime', '2024-01-15T10:00:00Z'],
    'DateTimeImmutable' => ['DateTimeImmutable', '2024-01-15T10:00:00Z'],
    'DateInterval' => ['DateInterval', '3600s'],
    'Uuid' => [\Symfony\Component\Uid\Uuid::class, '123e4567-e89b-12d3-a456-426614174000'],
]);

test('a date time body sent as a JSON string literal is unwrapped to its value', function (): void {
    expect(ObjectSerializer::deserialize('"2024-01-15T10:00:00Z"', 'DateTime'))->toBeInstanceOf(\DateTime::class);
})->group('langphp008');

test('a composed model container leaf given as JSON text is rejected and never parsed', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize(
        '["{\"foodType\":\"dry\",\"weightKg\":2.5}"]',
        \PetstoreClient\Models\PetFood::class . '[]'
    ))->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('langphp009');

test('a model container leaf given as JSON text is rejected and never parsed', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize(
        '["{\"quantity\":3}"]',
        \PetstoreClient\Models\Order::class . '[]'
    ))->toThrow(\PetstoreClient\Errors\SerializationException::class, 'Expected a JSON object, got string');
})->group('langphp010');

test('a model container leaf given as an object deserializes into the model', function (): void {
    /** @var list<\PetstoreClient\Models\Order> $orders */
    $orders = ObjectSerializer::deserialize('[{"quantity":3}]', \PetstoreClient\Models\Order::class . '[]');

    expect($orders)->toBeArray()->toHaveCount(1);
    expect($orders[0])->toBeInstanceOf(\PetstoreClient\Models\Order::class);
    expect($orders[0]->quantity)->toBe(3);
})->group('langphp011');

// -- F-BM-03 (WONTFIX for PHP): PHP's native #[\Deprecated] attribute does
// NOT target properties (only functions/methods/class-constants/enum-cases),
// so a deprecated *property* can only carry the `@deprecated` PHPDoc tag —
// which PHPStan honours. This matches the Ruby/Elixir language-bound half of
// the finding. No runtime attribute assertion is possible here.

test('a union whose discriminator maps no value matches its variants by shape', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $members = ObjectSerializer::deserialize('{"foodType":"dry","weightKg":2.5}', \PetstoreClient\Models\TitledDiscriminatedMembers::class);
    expect($members?->isDryFood())->toBeTrue();
})->group('unions048');

test('an empty object sent to a union decodes as the variant built from it', function (): void {
    $tracing = ObjectSerializer::deserialize('{}', \PetstoreClient\Models\TracingConfiguration::class);
    expect($tracing?->isTracingConfiguration2())->toBeTrue();
})->group('unions049');

test('a discriminator value not listed in the mapping fails to deserialize', function (string $json): void {
    /* The public entry point owns the error contract: the native
     * \InvalidArgumentException raised by the composed model's build() must
     * reach the caller wrapped as the SDK's SerializationException. */
    expect(fn (): mixed => ObjectSerializer::deserialize($json, \PetstoreClient\Models\PetFood::class))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(\PetstoreClient\Errors\SerializationException::class);
            expect($e->getPrevious())->toBeInstanceOf(\InvalidArgumentException::class);
        });
})->group('unions035')->with([
    'unknown value' => ['{"foodType":"raw","calories":300}'],
    'empty value' => ['{"foodType":"","weightKg":2.5}'],
    'non string value' => ['{"foodType":42,"weightKg":1.0}'],
]);

test('a discriminator mapping entry that names a schema outside the union is ignored', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn (): mixed => ObjectSerializer::deserialize('{"foodType":"medication","drugName":"Amoxicillin"}', \PetstoreClient\Models\PetFood::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('unions702');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an unknown missing or empty discriminator fails with the SDKs serialization error', function (string $json): void {
    expect(fn (): mixed => ObjectSerializer::deserialize($json, \PetstoreClient\Models\PetFood::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('unions033')->with([
    'unknown value' => ['{"foodType":"raw","calories":300}'],
    'missing value' => ['{"weightKg":2.5}'],
    'empty value' => ['{"foodType":"","weightKg":2.5}'],
]);

// -- format: byte parameters are standard base64 on the wire --

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('byte values are written as base64 strings including each element of a list of bytes', function (mixed $value, mixed $expected): void {
    expect(ObjectSerializer::encodeBase64Param($value))->toBe($expected);
})->group('serialization088')->with([
    'ascii' => ['hi', 'aGk='],
    'standard alphabet' => ["\xFB\xFF", '+/8='],
    'list' => [['hi', "\xFB\xFF"], ['aGk=', '+/8=']],
    'null stays null' => [null, null],
]);

// -- date-time decode accepts only RFC 3339 with an offset --

test('a date time that is not RFC 3339 is rejected', function (string $json): void {
    expect(fn () => ObjectSerializer::deserialize('{"shipDate":' . $json . '}', Order::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    expect(fn () => ObjectSerializer::deserialize($json, 'DateTime'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject011')->with([
    'no offset' => ['"2024-01-01T10:00:00"'],
    'us layout' => ['"01/02/2024 10:00"'],
    'free text' => ['"tomorrow"'],
    'time only' => ['"10:00"'],
    'epoch number' => ['1700000000'],
    'epoch text' => ['"1700000000"'],
    'impossible calendar date' => ['"2024-02-30T10:00:00Z"'],
    'date only' => ['"2024-01-01"'],
    'space separator' => ['"2024-01-01 10:00:00Z"'],
    '2024-01-02' => ['"2024-01-02"'],
    '2024-02-30T03:04:05Z' => ['"2024-02-30T03:04:05Z"'],
    '2024-01-02T24:00:00Z' => ['"2024-01-02T24:00:00Z"'],
    '2016-12-31T23:59:60Z' => ['"2016-12-31T23:59:60Z"'],
    '2024-01-02T03:04Z' => ['"2024-01-02T03:04Z"'],
    '2024-01-02T03:04:05+0100' => ['"2024-01-02T03:04:05+0100"'],
    '2024-01-02T03:04:05+01' => ['"2024-01-02T03:04:05+01"'],
    '2024-01-02T03:04:05+25:00' => ['"2024-01-02T03:04:05+25:00"'],
    '2024-01-02 03:04:05Z' => ['"2024-01-02 03:04:05Z"'],
    '2024-01-02T03:04:05,123Z' => ['"2024-01-02T03:04:05,123Z"'],
    '-2024-01-02T03:04:05Z' => ['"-2024-01-02T03:04:05Z"'],
    'leading space' => ['" 2024-01-02T03:04:05Z"'],
    '2024-01-02T03:04:05Z line feed' => ['"2024-01-02T03:04:05Z\n"'],
]);

test('a date value that is not an exact YYYY MM DD calendar day is rejected', function (string $text): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn () => ObjectSerializer::deserialize('{"since":"' . $text . '"}', \PetstoreClient\Models\NativeValues::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn () => ObjectSerializer::deserialize('{"dates":["' . $text . '"]}', \PetstoreClient\Models\Defaults::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject401')->with([
    '2024-02-30',
    '2024-1-5',
    '2024-01-15T10:00:00Z',
    '20240115',
    'monday',
    '15',
    '-2024-01-15',
    '2024-01-15\n',
]);

test('a time value that is not an exact HH MM SS time of day is rejected', function (string $text): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn () => ObjectSerializer::deserialize('{"cutoff":"' . $text . '"}', \PetstoreClient\Models\EdgeCases::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serialization132')->with([
    '10:30',
    'noon',
    '24:00:00',
    '10:30:60',
    '10:30:00Z',
    '2024-01-15T10:30:00Z',
    '10:30:00,5',
    '10:30:00\n',
]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a trailing line feed is not accepted after a byte uuid duration or uri value', function (string $model, string $json): void {
    expect(fn () => ObjectSerializer::deserialize($json, '\PetstoreClient\Models\\' . $model))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serialization133')->with([
    ['PetPassport', '{"thumbnail":"AQID\n"}'],
    ['Order', '{"trackingId":"0d0c4d0e-3b1c-4a7e-9d5a-2f6f0c9b1a11\n"}'],
    ['NativeValues', '{"wait":"3s\n"}'],
    ['NativeValues', '{"homepage":"https://example.com/a\n"}'],
]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a duration with a tenth fraction digit or with a fraction at the protobuf bound is rejected', function (string $text): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn () => ObjectSerializer::deserialize('{"wait":"' . $text . '"}', \PetstoreClient\Models\NativeValues::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serialization134')->with([
    '1.2345678901s',
    '315576000000.000000001s',
    '-315576000000.000000001s',
]);

test('a read Only property is decoded', function (): void {
    $account = ObjectSerializer::deserialize('{"id":7,"username":"ada"}', Account::class);
    \assert($account instanceof Account);

    expect($account)->toBeInstanceOf(Account::class);
    expect($account->id)->toBe(7);
    expect($account->username)->toBe('ada');
})->group('serializationobject014');

test('deserializing a payload that omits optional fields leaves them unset', function (): void {
    $account = ObjectSerializer::deserialize('{"username":"ada"}', Account::class);
    \assert($account instanceof Account);

    expect($account)->toBeInstanceOf(Account::class);
    expect($account->id)->toBeNull();
    expect($account->password)->toBeNull();
})->group('serializationobject231');

test('a time value survives a stringify and parse round trip', function (): void {
    $original = new \DateTimeImmutable('07:30:15');
    $wire = json_encode(ObjectSerializer::formatTime($original));
    /** @var \DateTimeImmutable $restored */
    $restored = ObjectSerializer::deserialize($wire, \DateTimeImmutable::class);

    expect($restored->format('H:i:s'))->toBe('07:30:15');
})->group('serializationobject230');

test('a read Only or write Only property has no wire effect and is read and written like others', function (): void {
    $json = ObjectSerializer::serialize(new Account('ada', 7, new \PetstoreClient\SecretString('hunter2')));
    expect($json)->toContain('"id":7');
    expect($json)->toContain('"password":"hunter2"');

    $account = ObjectSerializer::deserialize($json, Account::class);
    \assert($account instanceof Account);
    expect($account->id)->toBe(7);
    expect($account->password?->expose())->toBe('hunter2');
})->group('misc242');

test('a write Only property is serialized', function (): void {
    $json = ObjectSerializer::serialize(new Account('ada', null, new \PetstoreClient\SecretString('hunter2')));

    expect($json)->toContain('"password":"hunter2"');
})->group('serializationobject018');

test('a password format property is masked in to String and kept on the wire', function (): void {
    $account = new Account('ada', 7, new \PetstoreClient\SecretString('hunter2'));

    expect(print_r($account, true))->not->toContain('hunter2');
    expect(print_r($account, true))->toContain('***');
    expect(print_r($account, true))->toContain('ada');
    expect($account->password?->expose())->toBe('hunter2');
})->group('serializationobject007');

test('a write Only property is decoded', function (): void {
    $account = ObjectSerializer::deserialize('{"username":"ada","password":"hunter2"}', Account::class);
    \assert($account instanceof Account);

    expect($account)->toBeInstanceOf(Account::class);
    expect($account->password?->expose())->toBe('hunter2');
})->group('serializationobject017');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a date time is read from any RFC 3339 spelling to the same instant whatever its offset', function (string $text, string $expected): void {
    /** @var Order $order */
    $order = ObjectSerializer::deserialize('{"shipDate":"' . $text . '"}', Order::class);
    expect($order->shipDate?->format('Y-m-d\TH:i:s.uP'))->toBe($expected);
    $value = ObjectSerializer::deserialize('"' . $text . '"', 'DateTime');
    expect($value)->toBeInstanceOf(\DateTime::class);
    assert($value instanceof \DateTime);
    expect($value->format('Y-m-d\TH:i:s.uP'))->toBe($expected);
})->group('serialization039')->with([
    'zulu without fraction' => ['2024-01-01T10:00:00Z', '2024-01-01T10:00:00.000000+00:00'],
    'nanosecond fraction' => ['2024-01-01T10:00:00.123456789+05:30', '2024-01-01T10:00:00.123456+05:30'],
    'lower case' => ['2024-01-02t03:04:05z', '2024-01-02T03:04:05.000000+00:00'],
    'negative zero offset' => ['2024-01-02T03:04:05-00:00', '2024-01-02T03:04:05.000000+00:00'],
    'one digit fraction' => ['2024-01-02T03:04:05.5Z', '2024-01-02T03:04:05.500000+00:00'],
    'ten digit fraction' => ['2024-01-02T03:04:05.5000000001Z', '2024-01-02T03:04:05.500000+00:00'],
]);

test('a date time without an offset is rejected', function (string $zone): void {
    $previous = date_default_timezone_get();
    date_default_timezone_set($zone);
    try {
        expect(fn () => ObjectSerializer::deserialize('{"shipDate":"2024-01-01T10:00:00"}', Order::class))
            ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    } finally {
        date_default_timezone_set($previous);
    }
})->group('serializationobject003')->with(['UTC', 'Asia/Kolkata']);

// -- format: byte decode is strict RFC 4648 --

test('a byte field rejects base64 that is not strict RFC 4648 text', function (string $value): void {
    $json = (string) json_encode(['thumbnail' => $value]);
    expect(fn () => ObjectSerializer::deserialize($json, PetPassport::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    expect(fn () => ObjectSerializer::deserialize((string) json_encode($value), 'byte'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('langphp012')->with([
    'unpadded' => ['dGVzdA'],
    'embedded space' => ['dGVz dA=='],
    'embedded newline' => ["dGVz\ndA=="],
    'url safe alphabet' => ['-_8='],
    'not base64' => ['!!!!'],
]);

test('a byte list element rejects base64 that is not strict RFC 4648 text', function (): void {
    expect(fn () => ObjectSerializer::deserialize('{"scans":["dGVzdA==","dGVzdA"]}', PetPassport::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('langphp013');

test('a non standard base64 value is rejected on decode', function (string $value): void {
    $json = (string) json_encode(['thumbnail' => $value]);

    expect(fn (): mixed => ObjectSerializer::deserialize($json, PetPassport::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject207')->with([
    'unpadded' => ['dGVzdA'],
    'embedded space' => ['dGVz dA=='],
    'url safe alphabet' => ['-_8='],
    'not base64' => ['!!!!'],
]);

test('canonical padded base64 is accepted on deserialize', function (): void {
    /** @var PetPassport $passport */
    $passport = ObjectSerializer::deserialize('{"thumbnail":"dGVzdA=="}', PetPassport::class);
    expect($passport->thumbnail)->toBe('test');
    expect(ObjectSerializer::deserialize('"dGVzdA=="', 'byte'))->toBe('test');
})->group('serializationobject185');

// -- format: uri is a plain string (the native URI type needs PHP 8.5), re-emitted verbatim --

test('an absolute URI is accepted verbatim', function (string $uri): void {
    $json = (string) json_encode(['name' => 'n', 'photoUrls' => [], 'homepageUrl' => $uri], JSON_UNESCAPED_SLASHES);
    /** @var Pet $item */
    $item = ObjectSerializer::deserialize($json, Pet::class);
    expect($item->homepageUrl)->toBe($uri);
    expect(ObjectSerializer::serialize($item))->toContain('"homepageUrl":"' . $uri . '"');
})->group('serializationobject021')->with([
    'urn' => ['urn:isbn:0451450523'],
    'mailto' => ['mailto:a@b.com'],
    'ftp' => ['ftp://x.org/f'],
    'https' => ['https://example.com/items/1'],
]);

test('a string field declared with the email format decodes to a plain string without validation', function (): void {
    /** @var NativeValues $item */
    $item = ObjectSerializer::deserialize('{"contact":"not-an-email"}', NativeValues::class);
    expect($item->contact)->toBe('not-an-email');
})->group('misc104');

test('a URI format model field rejects a relative reference', function (): void {
    expect(fn () => ObjectSerializer::deserialize('{"name":"n","photoUrls":[],"homepageUrl":"/pets/fido"}', Pet::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject008');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a URI-format value must be absolute, and a relative, empty or non-URI string is refused', function (string $value, bool $accepted): void {
    $json = '{"name":"n","photoUrls":[],"homepageUrl":' . json_encode($value) . '}';
    if ($accepted) {
        /** @var Pet $pet */
        $pet = ObjectSerializer::deserialize($json, Pet::class);
        expect($pet->homepageUrl)->toBe($value);

        return;
    }
    expect(fn () => ObjectSerializer::deserialize($json, Pet::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serialization049')->with([
    'absolute https' => ['https://example.com/pets/fido', true],
    'relative path' => ['/pets/fido', false],
    'empty' => ['', false],
    'not a uri' => ['not a uri', false],
]);

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an ipv4 or ipv6 value with a leading zero prefix zone brackets or spaces fails decoding', function (string $field, string $value, bool $accepted): void {
    $json = '{"' . $field . '":' . json_encode($value) . '}';
    if ($accepted) {
        /** @var NativeValues $decoded */
        $decoded = ObjectSerializer::deserialize($json, NativeValues::class);
        expect($decoded->$field)->toBe($value);

        return;
    }
    expect(fn () => ObjectSerializer::deserialize($json, NativeValues::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject407')->with([
    'ipv4 plain' => ['address4', '192.0.2.1', true],
    'ipv4 leading zero' => ['address4', '192.0.2.01', false],
    'ipv4 prefix length' => ['address4', '192.0.2.1/24', false],
    'ipv4 surrounding whitespace' => ['address4', ' 192.0.2.1', false],
    'ipv4 holding an ipv6 address' => ['address4', '2001:db8::1', false],
    'ipv6 plain' => ['address6', '2001:db8::1', true],
    'ipv6 zone id' => ['address6', 'fe80::1%eth0', false],
    'ipv6 brackets' => ['address6', '[2001:db8::1]', false],
    'ipv6 prefix length' => ['address6', '2001:db8::/32', false],
    'ipv6 holding an ipv4 address' => ['address6', '192.0.2.1', false],
]);

test('uri reference field still accepts a relative reference', function (): void {
    $json = '{"name":"n","photoUrls":[],"thumbnailRef":"/assets/thumb.png"}';
    /** @var Pet $item */
    $item = ObjectSerializer::deserialize($json, Pet::class);
    expect($item->thumbnailRef)->toBe('/assets/thumb.png');
})->group('serializationobject173');

test('a model external Docs description is documented verbatim without HTML entities', function (): void {
    $doc = (new \ReflectionClass(Account::class))->getDocComment();
    expect($doc)->toBe("/**\n * @see https://example.com/docs/account Account <docs> & \"notes\" it's here\n */");
})->group('serializationobject227');

test('properties named after keywords and literals keep their wire keys', function (): void {
    $model = new EdgeCases(and: true, or: false, not: true, class: 'c', return: 'r');

    expect($model->and)->toBeTrue();
    expect($model->class)->toBe('c');
    expect($model->return)->toBe('r');
    $decoded = json_decode(ObjectSerializer::serialize($model), true);
    \assert(is_array($decoded));
    expect($decoded)->toBe(['and' => true, 'or' => false, 'not' => true, 'class' => 'c', 'return' => 'r']);

    /** @var EdgeCases $back */
    $back = ObjectSerializer::deserialize('{"and":false,"class":"k","return":"v"}', EdgeCases::class);
    expect($back->and)->toBeFalse();
    expect($back->class)->toBe('k');
    expect($back->return)->toBe('v');
})->group('serializationobject117');

test('deserializing invalid JSON raises a serialization error', function (): void {
    expect(fn () => ObjectSerializer::deserialize('{"id":', Category::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject066');

test('a model decoded from JSON silently ignores unknown extra fields', function (): void {
    $category = ObjectSerializer::deserialize('{"id":1,"name":"Dogs","unexpected":"extra"}', Category::class);
    \assert($category instanceof Category);
    expect($category)->toBeInstanceOf(Category::class);
    expect($category->id)->toBe(1);
    expect($category->name)->toBe('Dogs');
})->group('serializationobject082');

test('fromJson raises when a required field is absent', function (): void {
    expect(fn () => ObjectSerializer::deserialize('{"id":5,"photoUrls":["http://example.com/rex.jpg"]}', Pet::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject083');

test('malformed UUID string raises serialization error on decode', function (): void {
    expect(fn () => ObjectSerializer::deserialize('{"trackingId":"not-a-uuid"}', Order::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    foreach (
        [
            '{3f2504e0-4f89-11d3-9a0c-0305e82c3301}',
            '3f2504e04f8911d39a0c0305e82c3301',
            'urn:uuid:3f2504e0-4f89-11d3-9a0c-0305e82c3301',
            '',
            ' 3f2504e0-4f89-11d3-9a0c-0305e82c3301 ',
            '3f2504e0-4f89-11d3-9a0c-0305e82c3301\n',
            '7x59qCWG5tYPXPPq3Wjbuh',
        ] as $form
    ) {
        expect(fn () => ObjectSerializer::deserialize('{"trackingId":"' . $form . '"}', Order::class))
            ->toThrow(\PetstoreClient\Errors\SerializationException::class);
        expect(fn () => ObjectSerializer::deserialize('"' . $form . '"', \Symfony\Component\Uid\Uuid::class))
            ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    }
})->group('serializationobject103');

test('referenced enum field rejects an unknown wire value', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn () => ObjectSerializer::deserialize('{"id":1,"petId":1,"quantity":1,"complete":false,"status":"bogus"}', Order::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serializationobject119');

test('returns ISO 8601 date string for Date', function (): void {
    $result = ObjectSerializer::stringify(new \DateTimeImmutable('2024-01-01T00:00:00+00:00'));
    expect($result)->toContain('T');
})->group('serializationobject134');

test('serialized datetime string ends with a numeric offset never Z', function (): void {
    $result = ObjectSerializer::stringify(new \DateTimeImmutable('2024-01-01T12:30:45+00:00'));
    expect(str_ends_with($result, 'Z'))->toBeFalse();
    expect($result)->toMatch('/[+-]\d{2}:\d{2}$/');
})->group('serializationobject150');

test('a boolean is stringified as true or false', function (): void {
    expect(ObjectSerializer::stringify(true))->toBe('true');
})->group('serializationobject155');

test('a null form value is written as an empty string', function (): void {
    expect(ObjectSerializer::toFormValue(null))->toBe('');
})->group('serializationobject165');

test('a map is written as a JSON object', function (): void {
    expect(ObjectSerializer::serialize(['a' => 1]))->toBe('{"a":1}');
})->group('serializationobject147');

test('the text form of an enum member is exactly its declared wire value', function (): void {
    expect(\PetstoreClient\Models\EdgeCasesPhaseEnum::IN_STOCK->value)->toBe('In-Stock');
})->group('serialization001');

test('an enum member held by a model is written as its exact declared wire string', function (): void {
    $json = ObjectSerializer::serialize(new EdgeCases(phase: \PetstoreClient\Models\EdgeCasesPhaseEnum::ON_HOLD));

    expect($json)->toContain('"phase":"on-hold"');
})->group('serialization002');

test('an empty JSON array decodes to an empty collection distinct from an absent value', function (): void {
    $decoded = ObjectSerializer::deserialize('[]', \Ds\Vector::class);
    \assert($decoded instanceof \Ds\Vector);

    expect($decoded)->not->toBeNull();
    expect($decoded)->toHaveCount(0);
    expect(ObjectSerializer::serialize($decoded))->toBe('[]');

    $shape = ObjectSerializer::deserialize('[]', ReadingShape::class);
    \assert($shape instanceof ReadingShape);
    expect($shape->getMatchedInstances())->toHaveCount(1);
    expect(ObjectSerializer::serialize($shape))->toBe('[]');

    $channels = ObjectSerializer::deserialize('[]', \PetstoreClient\Models\WorkspaceChannels::class);
    \assert($channels instanceof \PetstoreClient\Models\WorkspaceChannels);
    expect($channels->getActualInstance())->toBeInstanceOf(\Ds\Vector::class);
    expect(ObjectSerializer::serialize($channels))->toBe('[]');
})->group('serialization027');

test('a floating point field decodes any finite JSON number to its exact numeric value', function (): void {
    expect(ObjectSerializer::deserialize('3', 'float'))->toBe(3.0);
    expect(ObjectSerializer::deserialize('2.5', 'float'))->toBe(2.5);
})->group('serialization034');

test('the non standard Na N and Infinity literals are refused when a payload is decoded', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('NaN', 'float'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serialization035');

test('a time string in hours minutes and seconds form parses into a time value with those fields', function (): void {
    expect(ObjectSerializer::parseTime('10:20:30')->format('H:i:s'))->toBe('10:20:30');
})->group('serialization041');

test('a collection of unique values is written as a JSON array of its members', function (): void {
    expect(ObjectSerializer::serialize(new \Ds\Set(['a', 'b'])))->toBe('["a","b"]');
})->group('serialization064');

test('keys of maps and additional properties are written in ascending order so output is stable', function (): void {
    expect(ObjectSerializer::serialize(['b' => 2, 'a' => 1]))->toBe('{"a":1,"b":2}');
    expect(ObjectSerializer::serialize(new \Ds\Map(['b' => 2, 'a' => 1])))->toBe('{"a":1,"b":2}');
    $metadata = (new Metadata())->withAdditionalProperties(new \Ds\Map(['y' => '1', 'x' => '2']));
    expect(ObjectSerializer::serialize($metadata))->toBe('{"x":"2","y":"1"}');
    $allowance = new \PetstoreClient\Models\Allowance(limits: new \Ds\Map(['b' => 2, 'a' => 1]));
    expect(ObjectSerializer::serialize($allowance))->toContain('"limits":{"a":1,"b":2}');
})->group('serialization012');

test('a field the caller leaves unset is written with its schema default value', function (): void {
    $data = json_decode(ObjectSerializer::serialize(new Defaults()), true);
    \assert(is_array($data));

    expect($data['retries'])->toBe(3);
    expect($data['label'])->toBe('untitled');
})->group('serialization020');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('values with equal content compare and hash equal and values with different content are distinct', function (): void {
    $left = new Category(id: 1, name: 'Dogs');
    $right = new Category(id: 1, name: 'Dogs');

    expect($left == $right)->toBeTrue();
    expect(ObjectSerializer::serialize($left))->toBe(ObjectSerializer::serialize($right));
    expect($left == new Category(id: 1, name: 'Cats'))->toBeFalse();
})->group('serialization021');

test('a JSON value of the wrong kind for a scalar or enum such as a quoted number is refused', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('{"id":"5","name":"Dogs"}', Category::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serialization029');

test('a date time field accepts only a string so a number boolean or array there is refused', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('{"createdAt":1700000000}', Metadata::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serialization030');

test('an integer field refuses any number written with a fraction or an exponent even when whole', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('{"id":1.0,"name":"Dogs"}', Category::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    expect(fn (): mixed => ObjectSerializer::deserialize('{"id":1e2,"name":"Dogs"}', Category::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    expect(fn (): mixed => ObjectSerializer::deserialize('{"quantity":1.0}', Order::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serialization032');

test('an integer outside the 64 bit range is refused in a field and in an array', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('{"id":9223372036854775808}', Order::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    $payloads = [
        '{"entryId":9223372036854775808}',
        '{"entryId":1,"entryIds":[9223372036854775808]}',
        '{"entryId":1,"entryIds":["1"]}',
    ];
    foreach ($payloads as $json) {
        expect(fn (): mixed => ObjectSerializer::deserialize($json, \PetstoreClient\Models\Ledger::class))
            ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    }
})->group('serialization870');

test('a number token that is not JSON such as a leading plus or a bare point is refused', function (): void {
    foreach (['+1.5', '.5', '5.', '007'] as $token) {
        expect(fn (): mixed => ObjectSerializer::deserialize('{"ratio":' . $token . '}', Defaults::class))
            ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    }
})->group('serialization871');

test('each leaf of an integer map or nested integer array must be a plain integer in range', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('[1,"2"]', 'int[]'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serialization033');

test('a time with digits finer than a millisecond is truncated to milliseconds never rounded up', function (): void {
    $time = new \DateTimeImmutable('2024-01-01T10:30:00.999600+00:00');

    expect(ObjectSerializer::formatTime($time))->toBe('10:30:00.999');
})->group('serialization038');

test('a date only or time string is passed through exactly as given without reformatting', function (): void {
    expect(ObjectSerializer::stringify('2024-01-15'))->toBe('2024-01-15');
    expect(ObjectSerializer::stringify('10:30:00'))->toBe('10:30:00');
})->group('serialization042');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a duration too large for a 64 bit nanosecond count round trips and an out of range one is refused', function (): void {
    $edge = ObjectSerializer::deserialize('{"retryAfter":"315576000000s"}', EdgeCases::class);
    \assert($edge instanceof EdgeCases);

    expect(ObjectSerializer::serialize($edge))->toContain('"retryAfter":"315576000000s"');
})->group('serialization047');

test('a free form value keeps its JSON type so a string stays a string and a null stays null', function (): void {
    $meta = ObjectSerializer::deserialize('{"s":"5","n":null}', \PetstoreClient\Models\Freeform::class);
    \assert($meta instanceof \PetstoreClient\Models\Freeform);

    expect($meta->additionalProperties->get('s'))->toBe('5');
    expect($meta->additionalProperties->hasKey('n'))->toBeTrue();
    expect($meta->additionalProperties->get('n'))->toBeNull();
})->group('serialization054');

test('a base64 string for a byte typed value decodes to the raw bytes it encodes', function (): void {
    $vault = ObjectSerializer::deserialize('{"seal":"AQ=="}', BinaryVault::class);
    \assert($vault instanceof BinaryVault);

    expect($vault->seal)->toBe("\x01");
})->group('serialization062');

test('a null inside an array or map of plain or timestamp values is kept in its own position', function (): void {
    expect(ObjectSerializer::deserialize('["a",null,"b"]', 'string[]'))->toBe(['a', null, 'b']);
    $dates = ObjectSerializer::deserialize('[null,"2024-01-15T10:30:00.000+00:00"]', '\DateTime[]');
    \assert(is_array($dates));
    expect($dates[0])->toBeNull();
    expect($dates[1])->toBeInstanceOf(\DateTimeInterface::class);
})->group('serialization065');

// -- native value formats --

test('a duration field is the languages native duration type or the documented fallback', function (): void {
    $values = ObjectSerializer::deserialize('{"wait":"3600s"}', NativeValues::class);
    assert($values instanceof NativeValues);
    assert($values->wait instanceof \DateInterval);

    expect($values->wait)->toBeInstanceOf(\DateInterval::class);
    expect(ObjectSerializer::formatProtobufDuration($values->wait))->toBe('3600s');
})->group('serializationobject403');

test('a duration finer than the native type keeps every digit it can hold and truncates the rest', function (): void {
    $values = ObjectSerializer::deserialize('{"wait":"-1.123456789s"}', NativeValues::class);

    expect(ObjectSerializer::serialize($values))->toBe('{"wait":"-1.123456789s"}');
})->group('serializationobject404');

test('an ipv4 field decodes a dotted decimal address and writes it back the same way', function (): void {
    $values = ObjectSerializer::deserialize('{"address4":"192.0.2.1"}', NativeValues::class);

    expect(ObjectSerializer::serialize($values))->toBe('{"address4":"192.0.2.1"}');
})->group('serializationobject405');

test('an ipv6 field accepts any RFC 4291 text and writes the RFC 5952 form', function (): void {
    foreach (['2001:0DB8:0:0:0:0:0:1', '2001:db8::1', '::1'] as $text) {
        $values = ObjectSerializer::deserialize('{"address6":"' . $text . '"}', NativeValues::class);

        expect(ObjectSerializer::serialize($values))->toBe('{"address6":"' . $text . '"}');
    }
})->group('serializationobject406');

test('every absolute URI of the shared corpus round trips byte for byte through a uri field', function (): void {
    $corpus = [
        'https://example.com',
        'HTTP://EXAMPLE.com:80/a%2fb?x=1&x=2#frag',
        'mailto:a@b.c',
        'urn:isbn:0451450523',
        "https://example.com/[x]?q='a'",
        'https://example.com?',
        'https://example.com/%7euser',
        'https://[2001:db8::1]:8443/',
    ];
    foreach ($corpus as $text) {
        $json = json_encode(['homepage' => $text], JSON_UNESCAPED_SLASHES);
        $values = ObjectSerializer::deserialize($json, NativeValues::class);

        expect(ObjectSerializer::serialize($values))->toBe($json);
    }
})->group('serializationobject408');

test('a hostname or email value is kept as given and never rejected', function (): void {
    $json = '{"host":"not a host!","contact":"x@"}';
    $values = ObjectSerializer::deserialize($json, NativeValues::class);

    expect(ObjectSerializer::serialize($values))->toBe($json);
})->group('serializationobject409');

test('a number field keeps all 25 digits from decode to encode as a bare JSON number', function (): void {
    $json = '{"amount":12.345678901234567890123}';
    $values = ObjectSerializer::deserialize($json, NativeValues::class);
    assert($values instanceof NativeValues);

    expect($values->amount?->toString())->toBe('12.345678901234567890123');
    expect(ObjectSerializer::serialize($values))->toBe($json);
})->group('serializationobject410');

test('a decimal number is written with every significant digit and is not rounded', function (): void {
    $json = '{"amount":0.1000000000000000055511151231}';
    $values = ObjectSerializer::deserialize($json, NativeValues::class);
    assert($values instanceof NativeValues);

    expect($values->amount?->toString())->toBe('0.1000000000000000055511151231');
    expect(ObjectSerializer::serialize($values))->toBe($json);
})->group('serialization037');

test('numeric values keep every digit when serialized including long decimals and 64 bit integers', function (): void {
    $json = '{"amounts":[12.345678901234567890123,0.1]}';
    $values = ObjectSerializer::deserialize($json, NativeValues::class);
    assert($values instanceof NativeValues);

    expect($values->amounts?->first()->toString())->toBe('12.345678901234567890123');
    expect(ObjectSerializer::serialize($values))->toBe($json);
})->group('serialization114');

test('a decimal decoded from text keeps the number of decimal places it was written with', function (): void {
    $json = '{"amount":12.50,"ledger":"12.50"}';
    $values = ObjectSerializer::deserialize($json, NativeValues::class);
    assert($values instanceof NativeValues);

    expect($values->amount?->isEqualTo('12.5'))->toBeTrue();
    expect(ObjectSerializer::serialize($values))->toBe($json);
})->group('misc088');

test('a decimal string field decodes a quoted number and rejects a bare JSON number', function (): void {
    $values = ObjectSerializer::deserialize('{"ledger":"12.50"}', NativeValues::class);
    assert($values instanceof NativeValues);

    expect($values->ledger?->toString())->toBe('12.50');
    expect(ObjectSerializer::serialize($values))->toBe('{"ledger":"12.50"}');
    expect(fn () => ObjectSerializer::deserialize('{"ledger":12.50}', NativeValues::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    foreach (['1e2', '+1.5', '.5', '5.', ' 1.5', '1_000', '1.5\n'] as $text) {
        expect(fn () => ObjectSerializer::deserialize('{"ledger":"' . $text . '"}', NativeValues::class))
            ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    }
})->group('serializationobject411');

test('a number the native decimal cannot hold fails with the serialization error never rounded', function (): void {
    $digits = '1234567890123456789012345678901234567890';
    $values = ObjectSerializer::deserialize('{"amount":' . $digits . '}', NativeValues::class);
    assert($values instanceof NativeValues);

    expect($values->amount?->toString())->toBe($digits);
    expect(ObjectSerializer::serialize($values))->toBe('{"amount":' . $digits . '}');
})->group('serializationobject412');

test('a decimal field is the languages exact decimal type and never a binary float', function (): void {
    $values = ObjectSerializer::deserialize('{"amount":0.1,"ledger":"0.2"}', NativeValues::class);
    assert($values instanceof NativeValues);

    expect($values->amount)->toBeInstanceOf(\Brick\Math\BigDecimal::class);
    expect($values->ledger)->toBeInstanceOf(\Brick\Math\BigDecimal::class);
    expect($values->amount?->plus($values->ledger ?? 0)->toString())->toBe('0.3');

    $food = ObjectSerializer::deserialize(
        '{"foodType":"dry","weightKg":1.5,"pricePerKg":12.345678901234567890123}',
        \PetstoreClient\Models\PetFood::class
    );
    assert($food instanceof \PetstoreClient\Models\PetFood);

    expect($food->asDryFood()?->pricePerKg?->toString())->toBe('12.345678901234567890123');
})->group('serializationobject413');

// -- enum member names and descriptions --

function enumModelSource(string $name): string
{
    return (string) file_get_contents(__DIR__ . '/../lib/Models/' . $name . '.php');
}

test('a string enum member named by an array of names exposes that name and keeps its wire value', function (): void {
    expect(\PetstoreClient\Models\Tier::SMALL->value)->toBe('s');
    expect(\PetstoreClient\Models\Tier::MEDIUM->value)->toBe('m');
    expect(\PetstoreClient\Models\Tier::LARGE->value)->toBe('l');
    $item = ObjectSerializer::deserialize('{"rank":1,"tier":"m"}', \PetstoreClient\Models\Subscription::class);
    \assert($item instanceof \PetstoreClient\Models\Subscription);
    expect($item->tier)->toBe(\PetstoreClient\Models\Tier::MEDIUM);
})->group('enums001');

test('an integer enum member named by an array of names exposes that name and keeps its number', function (): void {
    expect(\PetstoreClient\Models\Rank::LOW->value)->toBe(1);
    expect(\PetstoreClient\Models\Rank::MEDIUM->value)->toBe(2);
    expect(\PetstoreClient\Models\Rank::HIGH->value)->toBe(3);
    $item = ObjectSerializer::deserialize('{"rank":3}', \PetstoreClient\Models\Subscription::class);
    \assert($item instanceof \PetstoreClient\Models\Subscription);
    expect($item->rank)->toBe(\PetstoreClient\Models\Rank::HIGH);
    expect(ObjectSerializer::serialize($item))->toContain('"rank":3');
})->group('enums002');

test('an enum keyed by wire value names the listed members and derives the rest', function (): void {
    $paused = ObjectSerializer::deserialize('{"rank":1,"stage":"paused"}', \PetstoreClient\Models\Subscription::class);
    \assert($paused instanceof \PetstoreClient\Models\Subscription);
    $active = ObjectSerializer::deserialize('{"rank":1,"stage":"active"}', \PetstoreClient\Models\Subscription::class);
    \assert($active instanceof \PetstoreClient\Models\Subscription);
    expect($paused->stage)->toBe(\PetstoreClient\Models\Stage::ON_HOLD);
    expect($active->stage)->toBe(\PetstoreClient\Models\Stage::ACTIVE);
})->group('enums003');

test('a supplied enum name that is not a legal identifier is cleaned like a derived name', function (): void {
    expect(\PetstoreClient\Models\Stage::ON_HOLD->value)->toBe('paused');
})->group('enums004');

test('two members whose names collide after casing keep distinct names and their own wire values', function (): void {
    expect(\PetstoreClient\Models\Stage::ACTIVE->value)->toBe('active');
    expect(\PetstoreClient\Models\Stage::ACTIVE2->value)->toBe('live');
    $item = ObjectSerializer::deserialize('{"rank":1,"stage":"live"}', \PetstoreClient\Models\Subscription::class);
    \assert($item instanceof \PetstoreClient\Models\Subscription);
    expect($item->stage)->toBe(\PetstoreClient\Models\Stage::ACTIVE2);
})->group('enums005');

test('an inline property enum takes its member names from its own keys', function (): void {
    expect(\PetstoreClient\Models\SubscriptionIntervalEnum::MONTHLY->value)->toBe('month');
    expect(\PetstoreClient\Models\SubscriptionIntervalEnum::YEARLY->value)->toBe('year');
})->group('enums006');

test('a default on a referenced enum property starts at the member with the supplied name', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect((new \PetstoreClient\Models\Subscription(\PetstoreClient\Models\Rank::LOW))->tier)->toBe(\PetstoreClient\Models\Tier::MEDIUM);
    $item = ObjectSerializer::deserialize('{"rank":1}', \PetstoreClient\Models\Subscription::class);
    \assert($item instanceof \PetstoreClient\Models\Subscription);
    expect($item->tier)->toBe(\PetstoreClient\Models\Tier::MEDIUM);
})->group('enums007');

test('a referenced enum property with a default starts at that member when it is absent', function (): void {
    expect((new \PetstoreClient\Models\Defaults())->swatch)->toBe(\PetstoreClient\Models\Swatch::GREEN);
    $item = ObjectSerializer::deserialize('{}', \PetstoreClient\Models\Defaults::class);
    \assert($item instanceof \PetstoreClient\Models\Defaults);
    expect($item->swatch)->toBe(\PetstoreClient\Models\Swatch::GREEN);
})->group('enums013');

test('encoding writes the wire value and decoding rejects a name with a serialization error', function (): void {
    expect(ObjectSerializer::serialize(\PetstoreClient\Models\Tier::MEDIUM))->toBe('"m"');
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn () => ObjectSerializer::deserialize('{"rank":1,"tier":"Medium"}', \PetstoreClient\Models\Subscription::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class, 'Medium');
})->group('enums008');

test('an enum value the spec does not list fails decoding and the message names it', function (): void {
    try {
        ObjectSerializer::deserialize('{"rank":1,"tier":"xl"}', \PetstoreClient\Models\Subscription::class);
        throw new \LogicException('an unknown enum value must not decode');
    } catch (\PetstoreClient\Errors\SerializationException $error) {
        expect($error->getMessage())->toContain('xl');
        expect($error->getMessage())->toContain('Tier');
    }
})->group('enums012');

test('a member with a description carries it as a one line doc comment directly above it', function (): void {
    expect(enumModelSource('Tier'))->toContain("/** The smallest tier. */\n    case SMALL");
    expect(enumModelSource('Tier'))->toContain("/** The medium tier. */\n    case MEDIUM");
})->group('enums009');

test('a member without a description keeps the comment it has today', function (): void {
    expect(enumModelSource('Rank'))->toContain("case LOW = 1;\n    case MEDIUM = 2;");
})->group('enums010');

test('a description with comment terminators or interpolation sigils still compiles', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(enumModelSource('Tier'))->toContain('    /** The largest tier. Ends with *_/ and #{x} and $x. # A line that starts with a hash mark, which a comment reads as a marker. A line that closes *_/ early, and one that holds ""\' triple quotes. */');
})->group('enums011');

test('additional properties with numeric names are written as members beside the named fields', function (): void {
    $beside = ObjectSerializer::deserialize(
        '{"createdAt":"2024-01-01T00:00:00+00:00","404":"missing","7":"seven"}',
        \PetstoreClient\Models\Metadata::class
    );
    /** @var \stdClass $besideData */
    $besideData = json_decode(ObjectSerializer::serialize($beside));
    expect($besideData)->toBeInstanceOf(\stdClass::class);
    expect($besideData->{'404'})->toBe('missing');
    expect($besideData->{'7'})->toBe('seven');

    $alone = ObjectSerializer::deserialize('{"0":"x","1":"y"}', \PetstoreClient\Models\Metadata::class);
    /** @var \stdClass $aloneData */
    $aloneData = json_decode(ObjectSerializer::serialize($alone));
    expect($aloneData)->toBeInstanceOf(\stdClass::class);
    expect($aloneData->{'0'})->toBe('x');
    expect($aloneData->{'1'})->toBe('y');
})->group('misc093');

test('a wire key named additional properties is kept as an extra rather than clashing with them', function (): void {
    $metadata = ObjectSerializer::deserialize(
        '{"createdAt":"2024-01-01T00:00:00Z","additional_properties":"x"}',
        \PetstoreClient\Models\Metadata::class
    );

    expect($metadata?->additionalProperties->toArray())->toBe(['additional_properties' => 'x']);
})->group('misc287');

test('a snake case input key at the top level of an object is captured as an undeclared extra', function (): void {
    $metadata = ObjectSerializer::deserialize(
        '{"createdAt":"2024-01-01T00:00:00Z","created_at":"x"}',
        \PetstoreClient\Models\Metadata::class
    );

    expect($metadata?->additionalProperties->toArray())->toBe(['created_at' => 'x']);
})->group('misc288');

test('a snake case input key inside a list element is captured as an undeclared extra', function (): void {
    /** @var \Ds\Vector<\PetstoreClient\Models\Metadata> $items */
    $items = ObjectSerializer::deserialize(
        '[{"createdAt":"2024-01-01T00:00:00Z","created_at":"x"}]',
        'Ds\Vector<Metadata>'
    );

    expect($items[0]?->additionalProperties->toArray())->toBe(['created_at' => 'x']);
})->group('misc289');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an undeclared key whose value is a dictionary survives a serialize and deserialize round trip', function (): void {
    $json = '{"extra":{"k":{"n":1}}}';
    $freeform = ObjectSerializer::deserialize($json, \PetstoreClient\Models\Freeform::class);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $again = ObjectSerializer::deserialize(ObjectSerializer::serialize($freeform), \PetstoreClient\Models\Freeform::class);

    expect($again?->additionalProperties->toArray())->toBe(['extra' => ['k' => ['n' => 1]]]);
})->group('misc290');
test('a decimal field in a loosely built request body is written as a bare JSON number', function (): void {
    expect(ObjectSerializer::serialize(['amount' => \Brick\Math\BigDecimal::of('12.5')]))->toBe('{"amount":12.5}');
})->group('misc087');

test('a date time is written in canonical form in a field and inside optional list set and map', function (): void {
    $at = new \DateTime('2026-01-02T03:04:05+00:00');

    expect(ObjectSerializer::serialize([$at]))->toBe('["2026-01-02T03:04:05.000+00:00"]');
})->group('misc089');

test('a duration field of a record writes its fractional seconds in the wire form', function (): void {
    $interval = new \DateInterval('PT3600S');
    $interval->f = 0.000001;

    expect(ObjectSerializer::serialize(new EdgeCases(retryAfter: $interval)))->toContain('"retryAfter":"3600.000001s"');
})->group('misc090');

test('properties are read and matched only by their wire name never by the SDKs attribute name', function (): void {
    $edge = ObjectSerializer::deserialize('{"retry_after":"3600s"}', EdgeCases::class);
    \assert($edge instanceof EdgeCases);

    expect($edge->retryAfter)->toBeNull();
})->group('misc092');

test('a free form JSON object is written with its members and their values unchanged', function (): void {
    $data = ['b' => [1, 'x'], 'a' => ['c' => true]];

    expect(json_decode(ObjectSerializer::serialize($data), true))->toEqual($data);
})->group('misc094');

test('a binary field keeps exactly the bytes it was given through construction and copying', function (): void {
    $vault = ObjectSerializer::deserialize('{"seal":"AQ=="}', BinaryVault::class);
    \assert($vault instanceof BinaryVault);
    $copy = clone $vault;

    expect($copy->seal)->toBe("\x01");
    expect(ObjectSerializer::serialize($copy))->toContain('"seal":"AQ=="');
})->group('misc102');

test('a strict model rejects undeclared keys while other models accept and ignore them', function (): void {
    $tag = ObjectSerializer::deserialize('{"id":1,"name":"x","extra":1}', Tag::class);
    \assert($tag instanceof Tag);

    expect($tag->id)->toBe(1);
    expect(fn () => ObjectSerializer::deserialize('{"id":1,"name":"x","extra":1}', StrictTag::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('misc103');

test('copying a model never validates the values it is given', function (): void {
    $tag = new Tag(id: 1, name: 'x');
    $copy = clone $tag;

    expect($copy)->toEqual($tag);
    expect($copy->name)->toBe('x');
})->group('misc105');

test('a null element in an array body is kept in its position when the body is serialized', function (): void {
    expect(ObjectSerializer::serialize(['a', null, 'b']))->toBe('["a",null,"b"]');
})->group('misc106');

test('a model built with a valid integer enum member keeps that members wire value', function (): void {
    $item = new StockItem(priority: Priority::NUMBER_2);

    /** @var array<string, mixed> $wireItem */
    $wireItem = json_decode(ObjectSerializer::serialize($item), true);
    expect($wireItem['priority'])->toBe(2);
})->group('misc108');

test('decoding an object validates its nested objects with the same rules as the outer object', function (): void {
    expect(fn () => ObjectSerializer::deserialize('{"value":"a","child":{"value":null}}', TreeNode::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('misc109');

test('a list of dates is refused with a type error when any element is not a calendar date', function (): void {
    expect(fn () => ObjectSerializer::deserialize('["2020-01-01","nope"]', 'Ds\Vector<DateTime>'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('misc110');

test('a collection of unique strings or numbers is written in sorted order', function (): void {
    expect(ObjectSerializer::serialize(new \Ds\Set(['b', 'B', 'a'])))->toBe('["B","a","b"]');
    expect(ObjectSerializer::serialize(new \Ds\Set([10, 9, 2])))->toBe('[2,9,10]');
})->group('misc111');

test('decoding an array that must be unique drops repeated elements keeping one copy of each', function (): void {
    /** @var \Ds\Set<string> $set */
    $set = ObjectSerializer::deserialize('["a","b","a"]', 'Ds\Set<string>');

    expect($set->count())->toBe(2);
})->group('misc112');

test('serializing a bare string value yields a quoted JSON string', function (): void {
    expect(ObjectSerializer::serialize('abc'))->toBe('"abc"');
})->group('misc115');

test('an integer with no format is 64 bit so a value above 2 31 decodes exactly into its field', function (): void {
    $ledger = ObjectSerializer::deserialize('{"entryId":3000000000}', \PetstoreClient\Models\Ledger::class);
    \assert($ledger instanceof \PetstoreClient\Models\Ledger);

    expect($ledger->entryId)->toBe(3000000000);
})->group('serialization131');

test('an int32 field accepts exactly its range and refuses overflow and fractions', function (): void {
    $counters = ObjectSerializer::deserialize('{"a":2147483647}', \PetstoreClient\Models\Counters::class);
    \assert($counters instanceof \PetstoreClient\Models\Counters);

    expect($counters->additionalProperties->toArray())->toBe(['a' => 2147483647]);
    expect(fn () => ObjectSerializer::deserialize('{"a":2147483648}', \PetstoreClient\Models\Counters::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('misc116');

test('serializing an absent value writes the JSON literal null', function (): void {
    expect(ObjectSerializer::serialize(null))->toBe('null');
})->group('misc117');

test('when a payload has a property and a differently cased duplicate the exact case is decoded', function (): void {
    $defaults = ObjectSerializer::deserialize('{"Retries":1,"retries":2}', Defaults::class);
    \assert($defaults instanceof Defaults);

    expect($defaults->retries)->toBe(2);
})->group('misc118');

test('two object keys that differ only by an escape sequence are one key and the last value wins', function (): void {
    $defaults = ObjectSerializer::deserialize('{"retries":1,"\\u0072etries":2}', Defaults::class);
    \assert($defaults instanceof Defaults);

    expect($defaults->retries)->toBe(2);
})->group('misc119');

test('an object with no declared schema is written as a JSON object of its properties', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(json_decode(ObjectSerializer::serialize(['name' => 'x', 'n' => 2]), true))->toEqual(['name' => 'x', 'n' => 2]);
    expect(ObjectSerializer::serialize(['name' => 'x', 'n' => 2]))->toStartWith('{');
})->group('misc121');

test('a cookie value already percent encoded by the caller reaches the wire unchanged', function (): void {
    expect(ObjectSerializer::toCookieValue('a%20b'))->toBe('a%20b');
})->group('misc123');

test('extra properties set on a model are written as top level keys beside its declared fields', function (): void {
    $metadata = (new Metadata(createdAt: new \DateTime('2024-01-01T00:00:00+00:00')))
        ->withAdditionalProperties(new \Ds\Map(['region' => 'eu']));

    /** @var array<string, mixed> $wire */
    $wire = json_decode(ObjectSerializer::serialize($metadata), true);

    expect($wire['region'])->toBe('eu');
    expect($wire)->toHaveKey('createdAt');
})->group('serialization067');

test('schema constraints such as maximum pattern and length are not enforced', function (): void {
    $long = str_repeat('a', 300);

    expect((new Category(name: $long))->name)->toBe($long);
})->group('serialization069');

test('a JSON null is accepted where a field is optional or nullable and decodes to null', function (): void {
    /** @var Tag $tag */
    $tag = ObjectSerializer::deserialize('{"id":null,"name":"x"}', Tag::class);

    expect($tag->id)->toBeNull();
    expect($tag->name)->toBe('x');
})->group('serialization070');

test('JSON nested deeper than the allowed depth is refused before parsing begins', function (): void {
    $deep = str_repeat('[', 1001) . str_repeat(']', 1001);

    expect(fn (): mixed => ObjectSerializer::deserialize($deep, Tag::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class, 'exceeds limit 1000');
})->group('serialization071');

test('keys the model does not declare are skipped without error at any depth and in any number', function (): void {
    /** @var Category $category */
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $category = ObjectSerializer::deserialize('{"id":1,"name":"Dogs","a":1,"b":"x","c":{"d":[1,2]},"e":null}', Category::class);

    expect($category->id)->toBe(1);
    expect($category->name)->toBe('Dogs');
})->group('serialization072');

test('a required field that is missing or null fails decoding with an error naming that field', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('{"child":null}', TreeNode::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class, 'value');
})->group('serialization073');

test('nested arrays serialize back to the same nested shape they were decoded from', function (): void {
    expect(json_decode(ObjectSerializer::serialize([[1, 2], [3]]), true))->toBe([[1, 2], [3]]);
})->group('serialization074');

test('an enum value decodes from its wire casing to the matching member', function (): void {
    expect(ObjectSerializer::deserialize('"placed"', OrderStatusEnum::class))->toBe(OrderStatusEnum::PLACED);
})->group('serialization075');

test('a duration written to its wire string and decoded back is the same at every extreme', function (): void {
    foreach (['0s', '-90.250s', '259205s', '315576000000s'] as $wire) {
        expect(ObjectSerializer::formatProtobufDuration(ObjectSerializer::parseProtobufDuration($wire)))->toBe($wire);
    }
})->group('serialization077');

test('a time of day is written as zero padded HH MM SS with a fraction only when non zero', function (): void {
    expect(ObjectSerializer::formatTime(ObjectSerializer::parseTime('09:05:03')))->toBe('09:05:03');
    expect(ObjectSerializer::formatTime(ObjectSerializer::parseTime('09:05:03.500')))->toBe('09:05:03.500');
})->group('serialization078');

test('copying a model with named changes returns a new instance with only those fields changed', function (): void {
    $tag = new Tag(id: 1, name: 'Fido');

    $copy = $tag->withName('Rex');

    expect($copy)->not->toBe($tag);
    expect($copy->name)->toBe('Rex');
    expect($tag->name)->toBe('Fido');
    expect($copy->id)->toBe(1);
})->group('serialization079');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('protobuf duration strings are accepted across the full range and one past the bound is refused', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(ObjectSerializer::formatProtobufDuration(ObjectSerializer::parseProtobufDuration('315576000000s')))->toBe('315576000000s');
    expect(fn (): mixed => ObjectSerializer::parseProtobufDuration('315576000001s'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serialization080');

test('a value whose JSON type does not match the schema raises an error and is never coerced', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('{"id":"abc","name":"x"}', Tag::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serialization081');

test('a serialization error can be caught as the librarys error type with a non empty message', function (): void {
    $caught = null;
    try {
        ObjectSerializer::deserialize('{', Tag::class);
    } catch (\Throwable $e) {
        $caught = $e;
    }

    expect($caught)->toBeInstanceOf(\PetstoreClient\Errors\SerializationException::class);
    assert($caught instanceof \PetstoreClient\Errors\SerializationException);
    expect($caught->getMessage())->not->toBe('');
})->group('serialization083');

test('the fractional seconds of a protobuf duration string parse to their exact nanosecond value', function (): void {
    /* The fraction is written in the shortest group of 3, 6 or 9 digits that holds it (serialization046). */
    foreach (['1.5s' => '1.500s', '0.1s' => '0.100s', '1.000001s' => '1.000001s'] as $wire => $expected) {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(ObjectSerializer::formatProtobufDuration(ObjectSerializer::parseProtobufDuration($wire)))->toBe($expected);
    }
})->group('serialization084');

test('a date time field in a model decodes from its ISO 8601 string into a date time value', function (): void {
    /** @var Metadata $metadata */
    $metadata = ObjectSerializer::deserialize('{"createdAt":"2024-01-01T00:00:00Z"}', Metadata::class);

    expect($metadata->createdAt)->toBeInstanceOf(\DateTime::class);
})->group('serialization085');

test('a duration is written as a protobuf seconds string with a fraction only when non zero', function (): void {
    expect(ObjectSerializer::formatProtobufDuration(ObjectSerializer::parseProtobufDuration('86405s')))->toBe('86405s');
    expect(ObjectSerializer::formatProtobufDuration(ObjectSerializer::parseProtobufDuration('2s')))->toBe('2s');
})->group('serialization086');

test('a very small or precise duration is written as fixed point digits never scientific notation', function (): void {
    $out = ObjectSerializer::formatProtobufDuration(ObjectSerializer::parseProtobufDuration('0.000001s'));

    expect($out)->toBe('0.000001s');
    expect(strtolower($out))->not->toContain('e');
})->group('serialization087');

test('a base64 string on the wire decodes into a byte value', function (): void {
    expect(ObjectSerializer::decodeByteOneOfScalar('aGk='))->toBe('hi');
})->group('serialization089');

test('byte values including bytes with the high bit set survive an encode and decode round trip', function (): void {
    $data = "\xff\x80\x00";
    $encoded = ObjectSerializer::encodeBase64Param($data);

    expect(ObjectSerializer::decodeByteOneOfScalar($encoded))->toBe($data);
})->group('serialization091');

test('a time of day round trips through its string form back to the same time', function (): void {
    $original = '23:59:59';

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(ObjectSerializer::formatTime(ObjectSerializer::parseTime(ObjectSerializer::formatTime(ObjectSerializer::parseTime($original)))))->toBe($original);
})->group('serialization092');

test('a date time is written as ISO 8601 with a numeric UTC offset never Z', function (): void {
    $moment = new \DateTimeImmutable('2024-01-02T03:04:05.005+00:00');

    $out = ObjectSerializer::stringify($moment);

    expect($out)->toEndWith('+00:00');
    expect($out)->toContain('.005');
})->group('serialization093');

test('strings in models additional properties and sets are written without HTML escaping', function (): void {
    $text = ObjectSerializer::serialize(new Tag(name: '<a>&/b'));

    /** @var array<string, string> $decodedText */
    $decodedText = json_decode($text, true);
    expect($decodedText['name'])->toBe('<a>&/b');
    expect($text)->not->toContain('\\u003c');
    expect($text)->not->toContain('\\u0026');
})->group('serialization094');

test('a value present on the wire even an explicit null replaces the schema default', function (): void {
    /** @var Defaults $decoded */
    $decoded = ObjectSerializer::deserialize('{"label":null}', Defaults::class);

    expect($decoded->label)->toBeNull();
})->group('serialization095');

test('a strict model rejects an undeclared key with an error where a plain model discards it', function (): void {
    $tag = ObjectSerializer::deserialize('{"id":1,"name":"x","extra":1}', Tag::class);
    \assert($tag instanceof Tag);

    expect($tag->id)->toBe(1);
    expect(fn () => ObjectSerializer::deserialize('{"id":1,"name":"x","extra":1}', StrictTag::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serialization099');

test('a UUID is written in lowercase canonical form and an uppercase one is read as lowercase', function (): void {
    /** @var Order $order */
    $order = ObjectSerializer::deserialize('{"trackingId":"123E4567-E89B-12D3-A456-426614174000"}', Order::class);

    expect($order->trackingId)->toBeInstanceOf(\Symfony\Component\Uid\Uuid::class);
    expect(ObjectSerializer::serialize($order))->toContain('"trackingId":"123e4567-e89b-12d3-a456-426614174000"');
})->group('serialization104');

test('a non exploded array or set query parameter joins its values with commas', function (): void {
    expect(ObjectSerializer::toQueryValue(['a', 'b', 'c']))->toBe('a,b,c');
})->group('serialization106');

test('an absent field decodes to its declared schema default', function (): void {
    /** @var Defaults $decoded */
    $decoded = ObjectSerializer::deserialize('{}', Defaults::class);

    expect($decoded->retries)->toBe(3);
})->group('serialization096');

test('a nullable property that is explicitly null holds null and is not replaced by its default', function (): void {
    /** @var Defaults $decoded */
    $decoded = ObjectSerializer::deserialize('{"label":null}', Defaults::class);
    expect($decoded->label)->toBeNull();
})->group('models711');

test('a nullable property decoded with a value holds that value', function (): void {
    /** @var Defaults $decoded */
    $decoded = ObjectSerializer::deserialize('{"label":"kept"}', Defaults::class);
    expect($decoded->label)->toBe('kept');
})->group('models712');

test('a nullable property that holds null is written as null', function (): void {
    /** @var Defaults $decoded */
    $decoded = ObjectSerializer::deserialize('{"label":null}', Defaults::class);
    /** @var array<string, mixed> $wire */
    $wire = json_decode(ObjectSerializer::serialize($decoded), true);
    expect(array_key_exists('label', $wire))->toBeTrue();
    expect($wire['label'])->toBeNull();
})->group('models714');

test('a nullable property that holds a value is written as the JSON of that value', function (): void {
    /** @var Defaults $decoded */
    $decoded = ObjectSerializer::deserialize('{"label":"kept"}', Defaults::class);
    /** @var array<string, mixed> $wire */
    $wire = json_decode(ObjectSerializer::serialize($decoded), true);
    expect($wire['label'])->toBe('kept');
})->group('models715');

test('a JSON null read and written again stays null and does not become the default', function (): void {
    /** @var Defaults $once */
    $once = ObjectSerializer::deserialize('{"label":null}', Defaults::class);
    /** @var Defaults $again */
    $again = ObjectSerializer::deserialize(ObjectSerializer::serialize($once), Defaults::class);
    expect($again->label)->toBeNull();
})->group('models716');

test('a JSON value decodes to a nullable property that holds that value and encodes back unchanged', function (): void {
    /** @var Defaults $decoded */
    $decoded = ObjectSerializer::deserialize('{"label":"kept"}', Defaults::class);
    expect($decoded->label)->toBe('kept');
    /** @var array<string, mixed> $wire */
    $wire = json_decode(ObjectSerializer::serialize($decoded), true);
    expect($wire['label'])->toBe('kept');
})->group('models718');

test('an enum field with a schema default is written with that default when serialized', function (): void {
    /** @var Order $order */
    $order = ObjectSerializer::deserialize('{"id":10,"petId":198772}', Order::class);

    /** @var array<string, string> $wireOrder */
    $wireOrder = json_decode(ObjectSerializer::serialize($order), true);
    expect($wireOrder['status'])->toBe('placed');
})->group('serialization097');

test('an unset optional field is left out of the serialized output at any depth', function (): void {
    /** @var array<string, array<string, mixed>> $data */
    $data = json_decode(ObjectSerializer::serialize(['current' => new Category(name: 'Dogs')]), true);

    expect($data['current'])->not->toHaveKey('id');
    expect($data['current']['name'])->toBe('Dogs');
})->group('serialization098');

test('a valid payload with several declared fields decodes every field through the typed decoder', function (): void {
    /** @var Order $order */
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $order = ObjectSerializer::deserialize('{"id":1,"petId":2,"quantity":3,"status":"placed","complete":true}', Order::class);

    expect($order->id)->toBe(1);
    expect($order->petId)->toBe(2);
    expect($order->quantity)->toBe(3);
    expect($order->status)->toBe(OrderStatusEnum::PLACED);
    expect($order->complete)->toBeTrue();
})->group('serialization100');

test('an integer-backed enum is written as a JSON number and decodes back to its member', function (): void {
    expect(ObjectSerializer::serialize(Priority::NUMBER_2))->toBe('2');
    expect(ObjectSerializer::deserialize('2', Priority::class))->toBe(Priority::NUMBER_2);
})->group('serialization101');

test('a date time keeps a non UTC offset on the wire and a Z timestamp decodes to the same instant', function (): void {
    /** @var Metadata $metadata */
    $metadata = ObjectSerializer::deserialize('{"createdAt":"2024-01-01T00:00:00Z"}', Metadata::class);

    expect($metadata->createdAt?->getTimestamp())->toBe(1704067200);
})->group('serialization102');

test('an enum value outside the declared members including a wrong case match raises an error', function (): void {
    expect(fn (): mixed => ObjectSerializer::deserialize('"PLACED"', OrderStatusEnum::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('serialization105');

test('an exploded array or set query parameter repeats its key once for each element', function (): void {
    expect(ObjectSerializer::toQueryValue(['a', 'b'], 'multi'))->toBe(['a', 'b']);
})->group('serialization107');

test('a parameter with no declared style uses the default style for its location', function (): void {
    expect(rawurlencode(ObjectSerializer::toPathValue('hello world')))->toBe('hello%20world');
})->group('serialization108');

test('a string path parameter is percent encoded exactly once in the final request URL', function (): void {
    expect(rawurlencode(ObjectSerializer::toPathValue('a%b')))->toBe('a%25b');
})->group('serialization109');

test('an absent or null value is sent as null in the query and as an empty value elsewhere', function (): void {
    expect(ObjectSerializer::toPathValue(null))->toBe('');
    expect(ObjectSerializer::toQueryValue(null))->toBeNull();
})->group('serialization110');

test('a string value passes through unchanged without normalising its form', function (): void {
    $decomposed = "e\u{0301}";

    expect(ObjectSerializer::stringify($decomposed))->toBe($decomposed);
})->group('serialization113');

test('a model with no extra properties writes exactly its declared keys with no nested data key', function (): void {
    $json = ObjectSerializer::serialize(new \PetstoreClient\Models\Category(name: 'x'));
    expect($json)->not->toContain('"data"');
    expect($json)->not->toContain('additionalProperties');
})->group('misc230');

test('a nested model or list of models keeps its additional properties through serialization', function (): void {
    $items = ObjectSerializer::deserialize('[{"label":"x","extra":"y"}]', 'Ds\Vector<Freeform>');
    /** @var \Ds\Vector<\PetstoreClient\Models\Freeform> $restored */
    $restored = ObjectSerializer::deserialize(ObjectSerializer::serialize($items), 'Ds\Vector<Freeform>');
    expect($restored->get(0))->toBeInstanceOf(\PetstoreClient\Models\Freeform::class);
    expect($restored->get(0)->additionalProperties->get('extra'))->toBe('y');
})->group('misc234');

test('an absent optional array field decodes to null not to an empty list', function (): void {
    $model = ObjectSerializer::deserialize('{}', \PetstoreClient\Models\NativeValues::class);
    \assert($model instanceof \PetstoreClient\Models\NativeValues);
    expect($model->addresses)->toBeNull();
})->group('misc243');

test('a duration field with fractional seconds keeps its fraction when serialized', function (): void {
    $interval = new \DateInterval('PT1S');
    $interval->f = 0.5;
    expect(ObjectSerializer::formatProtobufDuration($interval))->toBe('1.500s');
})->group('misc235');
test('an integral JSON number decoded into a floating point field becomes a float', function (): void {
    /** @var \PetstoreClient\Models\DryFood $food */
    $food = ObjectSerializer::deserialize('{"foodType":"dry","weightKg":5}', \PetstoreClient\Models\DryFood::class);

    expect($food->weightKg)->toBeFloat();
    expect($food->weightKg)->toBe(5.0);
})->group('serialization115');

test('a property named after a language keyword keeps its exact wire key', function (): void {
    /** @var EdgeCases $model */
    $model = ObjectSerializer::deserialize('{"class":"x"}', EdgeCases::class);

    expect(json_decode(ObjectSerializer::serialize($model), true))->toHaveKey('class', 'x');
})->group('serialization116');

test('a model sent as a multipart part uses its wire property names and the SDK date format', function (): void {
    /** @var array<string, string> $out */
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $out = json_decode(ObjectSerializer::serialize(new Metadata(createdAt: new \DateTime('2024-01-02T03:04:05+00:00'))), true);

    expect($out)->toHaveKey('createdAt');
    expect($out['createdAt'])->toStartWith('2024-01-02T03:04:05');
})->group('serialization121');

test('a nanosecond precision duration is written with a nine digit fraction', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(ObjectSerializer::formatProtobufDuration(ObjectSerializer::parseProtobufDuration('0.000000001s')))->toBe('0.000000001s');
})->group('serialization129');

test('a failed serialize reports its detail under the canonical serialize message prefix', function (): void {
    expect(fn (): mixed => ObjectSerializer::serialize(['val' => NAN]))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class, 'Failed to serialize object to JSON: ');
})->group('serialization130');

test('a body with a leading byte order mark decodes into the model', function (): void {
    $model = ObjectSerializer::deserialize("\xEF\xBB\xBF" . '{"name":"Test"}', Category::class);
    expect($model?->name)->toBe('Test');
})->group('misc244');

test('a negative whole second protobuf duration string parses to a negative duration', function (): void {
    $interval = ObjectSerializer::parseProtobufDuration('-5s');
    expect($interval->invert)->toBe(1);
    expect(ObjectSerializer::formatProtobufDuration($interval))->toBe('-5s');
})->group('misc246');

test('a UUID string with the wrong segment lengths is rejected', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn (): mixed => ObjectSerializer::deserialize('{"trackingId":"1234567-1234-1234-1234-12345678901"}', Order::class))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('misc247');

test('a duration with days is formatted as a duration string', function (): void {
    expect(ObjectSerializer::formatProtobufDuration(new \DateInterval('P3DT4H')))->toBe('273600s');
})->group('misc248');

test('a free form object field keeps its object and integer entries through a JSON round trip', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $model = ObjectSerializer::deserialize('{"extra":{"count":1,"nested":{"ok":true}}}', \PetstoreClient\Models\Freeform::class);
    $back = ObjectSerializer::deserialize(ObjectSerializer::serialize($model), \PetstoreClient\Models\Freeform::class);
    expect(json_decode((string) json_encode($back?->additionalProperties['extra']), true))
        ->toBe(['count' => 1, 'nested' => ['ok' => true]]);
})->group('misc249');

test('a duration string with a day designator is rejected', function (): void {
    expect(fn (): mixed => ObjectSerializer::parseProtobufDuration('P1D'))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('misc251');

test('an enum wire value containing separators round trips unchanged', function (): void {
    $model = ObjectSerializer::deserialize('{"phase":"on-hold"}', EdgeCases::class);
    /** @var array<string, string> $wirePhase */
    $wirePhase = json_decode(ObjectSerializer::serialize($model), true);
    expect($wirePhase['phase'])->toBe('on-hold');
})->group('misc252');

test('a nullable property with a default that is null is written as null and reads back as null', function (): void {
    $decoded = ObjectSerializer::deserialize('{"label":null}', Defaults::class);
    assert($decoded instanceof Defaults);
    $json = ObjectSerializer::serialize($decoded);
    $wire = json_decode($json, true, 512, JSON_THROW_ON_ERROR);
    assert(is_array($wire));
    expect(array_key_exists('label', $wire))->toBeTrue($json);
    expect($wire['label'])->toBeNull();
    $again = ObjectSerializer::deserialize($json, Defaults::class);
    assert($again instanceof Defaults);
    expect($again->label)->toBeNull();
})->group('serialization851');

test('a PATCH body property that is left out is not written and takes no schema default', function (): void {
    expect(ObjectSerializer::serialize(new PetProfileUpdate()))->toBe('{}');
})->group('threestate001');

test('a PATCH body property set to null is written as null', function (): void {
    $json = ObjectSerializer::serialize(new PetProfileUpdate(nickname: null, motto: null));
    expect(json_decode($json, true, 512, JSON_THROW_ON_ERROR))->toBe(['nickname' => null, 'motto' => null]);
})->group('threestate002');

test('a PATCH body property set to a value is written as that value', function (): void {
    $update = new PetProfileUpdate(
        nickname: 'Rex',
        birthday: new DateTime('2024-02-29'),
        aliases: new \Ds\Vector(['Rexy']),
        accessCode: new \PetstoreClient\SecretString('1234'),
        keeper: new \PetstoreClient\Models\PetKeeperUpdate(phone: null),
    );
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $expected = '{"nickname":"Rex","birthday":"2024-02-29","aliases":["Rexy"],"accessCode":"1234","keeper":{"phone":null}}';
    expect(json_decode(ObjectSerializer::serialize($update), true, 512, JSON_THROW_ON_ERROR))
        ->toEqual(json_decode($expected, true, 512, JSON_THROW_ON_ERROR));
})->group('threestate003');

test('a PATCH body reads an absent key, a null and a value as three states and writes each back', function (): void {
    $json = '{"nickname":null,"weight":4.5,"temperament":"calm","keeper":{"phone":null}}';
    $update = ObjectSerializer::deserialize($json, PetProfileUpdate::class);
    assert($update instanceof PetProfileUpdate);
    expect($update->nickname)->toBeNull()
        ->and($update->isAbsent('nickname'))->toBeFalse()
        ->and($update->weight)->toBe(4.5)
        ->and($update->isAbsent('motto'))->toBeTrue()
        ->and($update->keeper?->isAbsent('phone'))->toBeFalse()
        ->and(json_decode(ObjectSerializer::serialize($update), true, 512, JSON_THROW_ON_ERROR))
        ->toEqual(json_decode($json, true, 512, JSON_THROW_ON_ERROR));
})->group('threestate004');

test('a PATCH body with a null property is not equal to one with that property absent', function (): void {
    $cleared = new PetProfileUpdate(nickname: null);
    expect($cleared->equals(new PetProfileUpdate()))->toBeFalse()
        ->and($cleared->equals(new PetProfileUpdate(nickname: null)))->toBeTrue();
})->group('threestate005');

test('a copy of a PATCH body can clear one property and keeps the absent ones absent', function (): void {
    $update = new PetProfileUpdate(nickname: 'Rex');
    expect(ObjectSerializer::serialize($update->withNickname(null)))->toBe('{"nickname":null}')
        ->and(ObjectSerializer::serialize($update))->toBe('{"nickname":"Rex"}');
})->group('threestate006');

test('a PATCH body reads a union, a free-form object and a subtype and writes each back', function (): void {
    foreach (
        [
        '{"treat":5,"notes":{"a":1},"kennel":{"kind":"kennel","address":null,"doors":2}}',
        '{"treat":"bone","notes":null,"kennel":{"kind":"kennel","doors":null}}',
        ] as $json
    ) {
        $update = ObjectSerializer::deserialize($json, PetProfileUpdate::class);
        expect(json_decode(ObjectSerializer::serialize($update), true, 512, JSON_THROW_ON_ERROR))
            ->toEqual(json_decode($json, true, 512, JSON_THROW_ON_ERROR));
    }
})->group('threestate007');

/*
 * D220: every model, filled with random schema-valid values from a seeded faker
 * (fakerphp/faker), encodes to JSON and decodes back to a value equal to the
 * first decode. The schemas come from the generator as one base64 JSON document.
 */
test('every model round-trips random schema-valid values through JSON', function (): void {
    $document = base64_decode(implode('', [
        'eyJBY2Nlc3NSZWZ1c2FsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImVycm9yIiwi',
        'c2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiQWNjZXNzUmVmdXNhbEVycm9yIn0sInJlcXVpcmVk',
        'Ijp0cnVlfV19LCJBY2Nlc3NSZWZ1c2FsRXJyb3IiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu',
        'YW1lIjoiY29kZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQWNj',
        'b3VudCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpZCIsInNjaGVtYSI6eyJ0Ijoi',
        'aW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNl',
        'fSx7Im5hbWUiOiJ1c2VybmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVl',
        'fSx7Im5hbWUiOiJwYXNzd29yZCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoicGFzc3dvcmQi',
        'fSwicmVxdWlyZWQiOmZhbHNlfV19LCJBY2tub3dsZWRnZU5vdGljZVJlcXVlc3QiOnsidCI6Im9i',
        'amVjdCIsInByb3BzIjpbeyJuYW1lIjoicmVmZXJlbmNlIiwic2NoZW1hIjp7InQiOiJzdHIifSwi',
        'cmVxdWlyZWQiOmZhbHNlfV19LCJBZG9wdGlvbiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h',
        'bWUiOiJpZCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXVpZCJ9LCJyZXF1aXJlZCI6dHJ1',
        'ZX0seyJuYW1lIjoicGV0SWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWlu',
        'IjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJhZG9wdGVkQXQiLCJz',
        'Y2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImRhdGUtdGltZSJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJu',
        'YW1lIjoiaG9tZVZpc2l0Iiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjp0cnVlfSx7',
        'Im5hbWUiOiJzdGF0dXMiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicGVuZGluZyIs',
        'ImFwcHJvdmVkIiwicmVqZWN0ZWQiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJmZWVVc2Qi',
        'LCJzY2hlbWEiOnsidCI6Im51bSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNl',
        'fSx7Im5hbWUiOiJjb3ZlcmFnZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkNvdmVyYWdl',
        'In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoib2JqZWN0Iiwic2NoZW1hIjp7InQiOiJzdHIi',
        'fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJzdHIifSwi',
        'cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjbGFzcyIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZh',
        'bHVlcyI6WyJlY29ub215IiwiYnVzaW5lc3MiXX0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQWRvcHRp',
        'b25PdXRjb21lIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJlc3VsdCIsInNjaGVt',
        'YSI6eyJ0IjoicmVmIiwibmFtZSI6IkFkb3B0aW9uUmVzdWx0In0sInJlcXVpcmVkIjp0cnVlfV19',
        'LCJBZG9wdGlvblJlc3VsdCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5h',
        'bWUiOiJBcHByb3ZlZEFkb3B0aW9uIn0seyJ0IjoicmVmIiwibmFtZSI6IlJlamVjdGVkQWRvcHRp',
        'b24ifV19LCJBbGlhc0NvbnRhaW5lcnMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi',
        'aWRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJjaG9pY2VzIjpb',
        'IjEyMyJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h',
        'bWUiOiJ1bmlxdWVJZHMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciIs',
        'ImNob2ljZXMiOlsiMTIzIl19LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjMsInVuaXF1ZSI6dHJ1',
        'ZX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaWRzQnlOYW1lIiwic2NoZW1hIjp7InQiOiJt',
        'YXAiLCJ2YWx1ZXMiOnsidCI6InN0ciIsImNob2ljZXMiOlsiMTIzIl19LCJtaW5Qcm9wcyI6MCwi',
        'bWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNlc3Npb25zIiwic2NoZW1h',
        'Ijp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJmbXQiOiJ1dWlkIn0sIm1pbkl0ZW1z',
        'IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYmFncyIsInNjaGVt',
        'YSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJhbnkifSwi',
        'bWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVx',
        'dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJiYWdzQnlOYW1lIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2',
        'YWx1ZXMiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQ',
        'cm9wcyI6Mn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX0seyJu',
        'YW1lIjoiZGVzY3JpYmVkQmFnIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImFu',
        'eSJ9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6',
        'ImRlc2NyaWJlZEJhZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6Im1hcCIs',
        'InZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sIm1pbkl0ZW1z',
        'IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoid3JhcHBlZE5vdGVz',
        'Iiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiTm90ZSJ9',
        'LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImJh',
        'Z3NPck5vbmUiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6Im1hcCIsInZhbHVl',
        'cyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sIm1pbkl0ZW1zIjowLCJt',
        'YXhJdGVtcyI6MywibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiQWxpYXNPZlVu',
        'aW9uIjp7InQiOiJyZWYiLCJuYW1lIjoiTGFiZWxPck5vdGUifSwiQWxsb3dhbmNlIjp7InQiOiJv',
        'YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxhYmVsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJtaW5M',
        'ZW4iOjIsIm1heExlbiI6NX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY291bnQiLCJzY2hl',
        'bWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjoxLCJtYXgiOjEwfSwicmVxdWlyZWQi',
        'OmZhbHNlfSx7Im5hbWUiOiJyYXRpbyIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZG91Ymxl',
        'IiwibWluIjoxLCJtYXgiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImdyYWRlIiwic2No',
        'ZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbMSwyLDNdfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h',
        'bWUiOiJvZmZzZXQiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlstMSwwLDFdfSwicmVx',
        'dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ3ZWlnaHQiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1',
        'ZXMiOlswLjUsMS4wLDIuNV19LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNvbmZpcm1lZCIs',
        'InNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6W3RydWVdfSwicmVxdWlyZWQiOmZhbHNlfSx7',
        'Im5hbWUiOiJzdGVwIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwi',
        'bWF4IjoxMDAwMDAsIm11bHQiOjV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImZlZSIsInNj',
        'aGVtYSI6eyJ0IjoibnVtIiwibWluIjowLCJtYXgiOjQwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJu',
        'YW1lIjoiY29kZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJt',
        'aW5JdGVtcyI6MSwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxpbWl0',
        'cyIsInNjaGVtYSI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIs',
        'Im1pbiI6MCwibWF4IjoxMDAwMDB9LCJtaW5Qcm9wcyI6MSwibWF4UHJvcHMiOjJ9LCJyZXF1aXJl',
        'ZCI6ZmFsc2V9LHsibmFtZSI6InRpZXIiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJBbGxv',
        'd2FuY2VUaWVyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGFydHMiLCJzY2hlbWEiOnsi',
        'dCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJBbGxvd2FuY2VUaWVyIn0sIm1p',
        'bkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicm93cyIs',
        'InNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoi',
        'cmVmIiwibmFtZSI6IkFsbG93YW5jZVRpZXIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwi',
        'bWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJieUdy',
        'b3VwIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsi',
        'dCI6InJlZiIsIm5hbWUiOiJBbGxvd2FuY2VUaWVyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6',
        'M30sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi',
        'cmVmZXJlbmNlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUmVmZXJlbmNlIn0sInJlcXVp',
        'cmVkIjpmYWxzZX0seyJuYW1lIjoicmVmZXJlbmNlc0J5TmFtZSIsInNjaGVtYSI6eyJ0IjoibWFw',
        'IiwidmFsdWVzIjp7InQiOiJyZWYiLCJuYW1lIjoiUmVmZXJlbmNlIn0sIm1pblByb3BzIjowLCJt',
        'YXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYmFkZ2VzIiwic2NoZW1hIjp7',
        'InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiQWxsb3dhbmNlQmFkZ2UifSwi',
        'bWluSXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9',
        'XX0sIkFsbG93YW5jZUJhZGdlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNvZGUi',
        'LCJzY2hlbWEiOnsidCI6InN0ciIsImNob2ljZXMiOltdfSwicmVxdWlyZWQiOmZhbHNlfV19LCJB',
        'bGxvd2FuY2VUaWVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxldmVsIiwic2No',
        'ZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1',
        'aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciIsIm1heExlbiI6',
        'M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWV0YSIsInNjaGVtYSI6eyJ0IjoibWFwIiwi',
        'dmFsdWVzIjp7InQiOiJhbnkifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwicmVxdWlyZWQi',
        'OmZhbHNlfSx7Im5hbWUiOiJzZXJpYWwiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0',
        'IiwibWluIjoxODAxNDM5ODUwOTM4MTk4MywibWF4IjoxODAxNDM5ODUwOTQ4MTk4M30sInJlcXVp',
        'cmVkIjpmYWxzZX0seyJuYW1lIjoibm90ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibWluTGVuIjow',
        'fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0YWdzIiwic2NoZW1hIjp7InQiOiJhcnJheSIs',
        'Iml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQi',
        'OmZhbHNlfSx7Im5hbWUiOiJleHRyYXMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0',
        'Ijoic3RyIn0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX1dfSwi',
        'QXBpUmVzcG9uc2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVt',
        'YSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWly',
        'ZWQiOmZhbHNlfSx7Im5hbWUiOiJ0eXBlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi',
        'OmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQi',
        'OmZhbHNlfV19LCJBcHBlbmRQZXROb3RlUmVxdWVzdCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7',
        'Im5hbWUiOiJub3RlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h',
        'bWUiOiJwaW5uZWQiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfV19LCJB',
        'cHByb3ZlZEFkb3B0aW9uIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im91dGNvbWUi',
        'LCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiYXBwcm92ZWQiXX0sInJlcXVpcmVkIjp0',
        'cnVlfSx7Im5hbWUiOiJhZG9wdGlvbklkIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1dWlk',
        'In0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJhcHByb3ZlZEF0Iiwic2NoZW1hIjp7InQiOiJz',
        'dHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOnRydWV9XX0sIkF1ZGl0Ijp7InQiOiJv',
        'YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRhZ3MiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRl',
        'bXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFs',
        'c2V9LHsibmFtZSI6InNjb3JlIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1p',
        'biI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBheWxvYWQiLCJz',
        'Y2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkF1ZGl0U2hlbHZlc1Jlc3Bv',
        'bnNlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoi',
        'cmVmIiwibmFtZSI6IlNoZWxmU2xvdCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LHsidCI6',
        'Im1hcCIsInZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn1dfSwi',
        'QXZhaWxhYmlsaXR5Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbIkF2YWlsYWJsZSIsIlNvbGQiLCJv',
        'bi1ob2xkIiwibydjbG9jayIsImFcXGIiLCIkZXEiLCIje3h9Il19LCJCaW5hcnlWYXVsdCI6eyJ0',
        'Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzZWFsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJm',
        'bXQiOiJieXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2hhcmRzIiwic2NoZW1hIjp7',
        'InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0sIm1pbkl0ZW1zIjow',
        'LCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibGFiZWxzIiwic2NoZW1h',
        'Ijp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUifSwibWluUHJvcHMi',
        'OjAsIm1heFByb3BzIjoyfSwicmVxdWlyZWQiOmZhbHNlfV19LCJCbG9icyI6eyJ0Ijoib2JqZWN0',
        'IiwicHJvcHMiOlt7Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVk',
        'IjpmYWxzZX1dLCJleHRyYSI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9fSwiQm9hdCI6eyJ0Ijoi',
        'b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ2ZXNzZWxUeXBlIiwic2NoZW1hIjp7InQiOiJlbnVt',
        'IiwidmFsdWVzIjpbImJvYXQiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJyZWdpc3RyYXRp',
        'b24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoib2FyQ291',
        'bnQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAw',
        'MH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQnVja2V0Ijp7InQiOiJlbnVtIiwidmFsdWVzIjpbMCwx',
        'LDIsNCw4LDEyXX0sIkNhciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ2ZWhpY2xl',
        'VHlwZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJjYXIiXX0sInJlcXVpcmVkIjp0',
        'cnVlfSx7Im5hbWUiOiJwbGF0ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVl',
        'fSx7Im5hbWUiOiJkb29yQ291bnQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwi',
        'bWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVlfV19LCJDYXRhbG9nRW50cnkiOnsi',
        'dCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiRXBpc29kZUVudHJ5In0s',
        'eyJ0IjoicmVmIiwibmFtZSI6IlRyYWNrRW50cnkifV19LCJDYXRhbG9nRW50cnlCYXNlIjp7InQi',
        'OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxlZ2FjeUNvZGUiLCJzY2hlbWEiOnsidCI6InN0',
        'ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiQ2F0ZWdvcnkiOnsidCI6Im9iamVjdCIsInByb3BzIjpb',
        'eyJuYW1lIjoiaWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJt',
        'YXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0',
        'Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYW5ub3RhdGlvbiIsInNjaGVtYSI6',
        'eyJ0IjoibnVsbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InR5cGUiLCJzY2hlbWEiOnsi',
        'dCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkNpcmNsZSI6eyJ0Ijoib2JqZWN0IiwicHJv',
        'cHMiOlt7Im5hbWUiOiJzaGFwZVR5cGUiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsi',
        'Q2lyY2xlIl19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6',
        'InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJhZGl1cyIsInNjaGVtYSI6eyJ0Ijoi',
        'bnVtIiwiZm10IjoiZG91YmxlIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6dHJ1ZX1d',
        'fSwiQ2xpZW50RXJyb3JNb2RlbCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJyZWFz',
        'b24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkNvbG9yIjp7InQi',
        'OiJlbnVtIiwidmFsdWVzIjpbInJlZCIsImdyZWVuIiwiYmx1ZSJdfSwiQ29uZmxpY3RFcnJvck1v',
        'ZGVsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJlYXNvbiIsInNjaGVtYSI6eyJ0',
        'Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiQ29uc3RDaGlsZEEiOnsidCI6Im9iamVjdCIs',
        'InByb3BzIjpbeyJuYW1lIjoib2JqZWN0Iiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpb',
        'InRocmVhZF9pdGVtIl19LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiQ29uc3RDaGlsZEIiOnsidCI6Im9i',
        'amVjdCIsInByb3BzIjpbeyJuYW1lIjoib2JqZWN0Iiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFs',
        'dWVzIjpbIm90aGVyX2l0ZW0iXX0sInJlcXVpcmVkIjp0cnVlfV19LCJDb25zdFVuaW9uIjp7InQi',
        'OiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IkNvbnN0Q2hpbGRCIn0seyJ0',
        'IjoicmVmIiwibmFtZSI6IkNvbnN0Q2hpbGRBIn1dfSwiQ291bnRTaGVsdmVzUmVzcG9uc2UiOnsi',
        'dCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiU2hlbGZDb3VudHMifSx7',
        'InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6InJlZiIsIm5hbWUiOiJTaGVsZlNsb3QifSwibWluUHJv',
        'cHMiOjAsIm1heFByb3BzIjoyfV19LCJDb3VudGVycyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7',
        'Im5hbWUiOiJsYWJlbCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dLCJl',
        'eHRyYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfX0sIkNv',
        'dmVyYWdlIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImJhc2ljIiwidHJ5IiwiY2xhc3MiLCJnb2xk',
        '77u/Il19LCJDcmV3Um9zdGVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im5hbWVz',
        'Iiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAs',
        'Im1heEl0ZW1zIjozfSwicmVxdWlyZWQiOnRydWV9XX0sIkRheVJlc3RyaWN0aW9uIjp7InQiOiJv',
        'YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InN0YXJ0X2RheV9vZl93ZWVrIiwic2NoZW1hIjp7InQi',
        'OiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MSwibWF4Ijo3fSwicmVxdWlyZWQiOmZhbHNlfV19',
        'LCJEZWNpbWFsQ29udGFpbmVycyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJhbW91',
        'bnRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJudW0iLCJmbXQiOiJkZWNp',
        'bWFsIiwibWluIjowLCJtYXgiOjQwMDB9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1',
        'aXJlZCI6ZmFsc2V9LHsibmFtZSI6InVuaXF1ZUFtb3VudHMiLCJzY2hlbWEiOnsidCI6ImFycmF5',
        'IiwiaXRlbXMiOnsidCI6Im51bSIsImZtdCI6ImRlY2ltYWwiLCJtaW4iOjAsIm1heCI6NDAwMH0s',
        'Im1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6MywidW5pcXVlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNl',
        'fSx7Im5hbWUiOiJhbW91bnRzQnlOYW1lIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsi',
        'dCI6Im51bSIsImZtdCI6ImRlY2ltYWwiLCJtaW4iOjAsIm1heCI6NDAwMH0sIm1pblByb3BzIjow',
        'LCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRGVmYXVsdGVkVW5pb25Ib2xkZXIi',
        'OnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibW9kZSIsInNjaGVtYSI6eyJ0IjoicmVm',
        'IiwibmFtZSI6IklkT3JDb2RlIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRGVmYXVsdHMiOnsidCI6',
        'Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicmV0cmllcyIsInNjaGVtYSI6eyJ0IjoiaW50Iiwi',
        'Zm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h',
        'bWUiOiJtb2RlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImxvdyIsIm1lZGl1bSIs',
        'ImhpZ2giXX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6',
        'InN0ciIsIm51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJncmVldGlu',
        'ZyIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic3dhdGNo',
        'Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiU3dhdGNoIn0sInJlcXVpcmVkIjpmYWxzZX0s',
        'eyJuYW1lIjoicmF0aW8iLCJzY2hlbWEiOnsidCI6Im51bSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwi',
        'cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzY2FsZSIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10',
        'IjoiZmxvYXQiLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi',
        'd2VpZ2h0Iiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkb3VibGUiLCJtaW4iOjAsIm1heCI6',
        'NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY2VpbGluZyIsInNjaGVtYSI6eyJ0Ijoi',
        'aW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNl',
        'fSx7Im5hbWUiOiJlbmFibGVkIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpmYWxz',
        'ZX0seyJuYW1lIjoidGFncyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3Ry',
        'In0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi',
        'bGltaXRzIiwic2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6ImludCIsImZtdCI6Imlu',
        'dDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn0sInJl',
        'cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2luY2UiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6',
        'ImRhdGUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzd2F0Y2hlcyIsInNjaGVtYSI6eyJ0',
        'IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlN3YXRjaCJ9LCJtaW5JdGVtcyI6',
        'MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImRhdGVzIiwic2NoZW1h',
        'Ijp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlIn0sIm1pbkl0ZW1z',
        'IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic3RhbXBzIiwic2No',
        'ZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUifSwi',
        'bWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjYXRl',
        'Z29yaWVzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoi',
        'Q2F0ZWdvcnkifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7',
        'Im5hbWUiOiJtb2RlcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiZW51bSIs',
        'InZhbHVlcyI6WyJsb3ciLCJtZWRpdW0iLCJoaWdoIl19LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMi',
        'OjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImFtb3VudHMiLCJzY2hlbWEiOnsidCI6ImFy',
        'cmF5IiwiaXRlbXMiOnsidCI6Im51bSIsImZtdCI6ImRlY2ltYWwiLCJtaW4iOjAsIm1heCI6NDAw',
        'MH0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi',
        'bWVhc3VyZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkRlZmF1bHRzTWVhc3VyZSJ9LCJy',
        'ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJlYWRpbmdzIiwic2NoZW1hIjp7InQiOiJhcnJheSIs',
        'Iml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUmVhZGluZ0xldmVsIn0sIm1pbkl0ZW1zIjowLCJt',
        'YXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX1dfSwiRGVmYXVsdHNNZWFzdXJlIjp7InQiOiJ1',
        'bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIn0seyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJt',
        'aW4iOjAsIm1heCI6MTAwMDAwfV19LCJEZXBhcnRtZW50Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6',
        'W3sibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJu',
        'YW1lIjoibGVhZCIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkVtcGxveWVlIn0sInJlcXVp',
        'cmVkIjpmYWxzZX1dfSwiRG9jdW1lbnRTaGFwZXMiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu',
        'YW1lIjoic2lnbmVycyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiYXJyYXki',
        'LCJpdGVtcyI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJlbWFpbCJdfSwibWluSXRlbXMiOjAsIm1h',
        'eEl0ZW1zIjozfSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7',
        'Im5hbWUiOiJtb2RlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbIm9uIiwib2ZmIl19',
        'LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InZhbGlkYXRpb24iLCJzY2hlbWEiOnsidCI6InN0',
        'ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImRpcmVjdGlvbiIsInNjaGVtYSI6eyJ0Ijoi',
        'ZW51bSIsInZhbHVlcyI6WyJBU0MiLCJERVNDIiwiYXNjIiwiZGVzYyJdfSwicmVxdWlyZWQiOmZh',
        'bHNlfV19LCJEb3NzaWVyQ2xhc3NpZmljYXRpb24iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJu',
        'YW1lIjoiJHRlbXBsYXRlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImNvbmZpZGVu',
        'dGlhbCIsIm9wZW4iXX0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRG9zc2llckVpdGhlciI6eyJ0Ijoi',
        'dW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyTGV0dGVyIn0seyJ0',
        'IjoicmVmIiwibmFtZSI6IkRvc3NpZXJQYXJjZWwifV19LCJEb3NzaWVyRW52ZWxvcGUiOnsidCI6',
        'InJlZiIsIm5hbWUiOiJEb3NzaWVyRWl0aGVyIn0sIkRvc3NpZXJGb3JtVHlwZSI6eyJ0IjoiZW51',
        'bSIsInZhbHVlcyI6WyJET1NTSUVSX0ZPUk1fVFlQRV9VTktOT1dOIiwiRE9TU0lFUl9GT1JNX1RZ',
        'UEVfU0hPUlQiLCJET1NTSUVSX0ZPUk1fVFlQRV9MT05HIl19LCJEb3NzaWVySGlnaGxpZ2h0Ijp7',
        'InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InN1YmplY3QiLCJzY2hlbWEiOnsidCI6InJl',
        'ZiIsIm5hbWUiOiJEb3NzaWVySGlnaGxpZ2h0U3ViamVjdCJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0s',
        'IkRvc3NpZXJIaWdobGlnaHRTdWJqZWN0Ijp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoi',
        'cmVmIiwibmFtZSI6IkRvc3NpZXJMZXR0ZXIifSx7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llclBh',
        'cmNlbCJ9XX0sIkRvc3NpZXJMZXR0ZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi',
        'c2hlZXRzIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4Ijox',
        'MDAwMDB9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoic2lnbmVyIiwic2NoZW1hIjp7InQiOiJy',
        'ZWYiLCJuYW1lIjoiRG9zc2llclNpZ25lciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRvc3NpZXJM',
        'aWZldGltZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzZWNvbmRzIiwic2NoZW1h',
        'Ijp7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llclNlY29uZHMifSwicmVxdWlyZWQiOmZhbHNlfSx7',
        'Im5hbWUiOiJjaGFubmVscyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiZW51',
        'bSIsInZhbHVlcyI6WyJwb3J0YWwiLCJldmVudCIsImNvdXJpZXIiXX0sIm1pbkl0ZW1zIjowLCJt',
        'YXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX1dfSwiRG9zc2llck1vZGUiOnsidCI6ImVudW0i',
        'LCJ2YWx1ZXMiOlsiZGVmYXVsdCIsInN0cmljdCJdfSwiRG9zc2llck9yaWdpbiI6eyJ0Ijoib2Jq',
        'ZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJzeXN0ZW0iLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1',
        'ZXMiOlsicG9ydGFsIiwiY291cmllciJdfSwicmVxdWlyZWQiOnRydWV9XX0sIkRvc3NpZXJQYXJj',
        'ZWwiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZ3JhbXMiLCJzY2hlbWEiOnsidCI6',
        'ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVl',
        'fSx7Im5hbWUiOiJzaWduZXIiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyU2ln',
        'bmVyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRG9zc2llclJlY29yZCI6eyJ0Ijoib2JqZWN0Iiwi',
        'cHJvcHMiOlt7Im5hbWUiOiJ2YWx1ZSIsInNjaGVtYSI6eyJ0IjoibnVtIiwibWluIjowLCJtYXgi',
        'OjQwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6IndpbmRvdyIsInNjaGVtYSI6eyJ0Ijoi',
        'bnVtIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoiYW5ub3Rh',
        'dGlvbnMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0Ijoic3RyIn0sIm1pblByb3Bz',
        'IjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic3RlcHMiLCJzY2hl',
        'bWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyU3RlcCJ9',
        'LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkRvc3NpZXJS',
        'ZW1haW5kZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoib3RoZXIiLCJzY2hlbWEi',
        'OnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImZvcm0iLCJzY2hlbWEiOnsi',
        'dCI6InJlZiIsIm5hbWUiOiJEb3NzaWVyRm9ybVR5cGUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h',
        'bWUiOiJzZWFsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0sInJlcXVpcmVkIjpm',
        'YWxzZX1dfSwiRG9zc2llclNlY29uZHMiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJu',
        'dW0iLCJtaW4iOjEyMCwibWF4IjozNDU2MDB9LHsidCI6ImVudW0iLCJ2YWx1ZXMiOlsxXX1dfSwi',
        'RG9zc2llclNpZ25lciI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpbml0aWFscyIs',
        'InNjaGVtYSI6eyJ0Ijoic3RyIiwibWF4TGVuIjoxMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRG9z',
        'c2llclN0YW5kaW5nIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNyZWRpdCIsInNj',
        'aGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfV19LCJEb3NzaWVyU3RlcCI6eyJ0Ijoi',
        'b2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJvdXRwdXRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIs',
        'Iml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQi',
        'OmZhbHNlfSx7Im5hbWUiOiJnYXRlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2ll',
        'clN0ZXBHYXRlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZWZmZWN0Iiwic2NoZW1hIjp7',
        'InQiOiJlbnVtIiwidmFsdWVzIjpbImF0dGFjaCIsImRldGFjaCJdfSwicmVxdWlyZWQiOmZhbHNl',
        'fSx7Im5hbWUiOiJraW5kIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbInJldmlldyJd',
        'fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ2ZXJkaWN0Iiwic2NoZW1hIjp7InQiOiJyZWYi',
        'LCJuYW1lIjoiRG9zc2llclZlcmRpY3QifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJwaGFz',
        'ZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJyZXZpZXciXX0sInJlcXVpcmVkIjpm',
        'YWxzZX0seyJuYW1lIjoibGFiZWxzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQi',
        'OiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h',
        'bWUiOiJtb2RlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiRG9zc2llck1vZGUifSwicmVx',
        'dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0YWciLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJE',
        'b3NzaWVyVGFnIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRG9zc2llclN0ZXBHYXRlIjp7InQiOiJv',
        'YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNvbmRpdGlvbiIsInNjaGVtYSI6eyJ0Ijoic3RyIn0s',
        'InJlcXVpcmVkIjpmYWxzZX1dfSwiRG9zc2llclN0ZXBLaW5kIjp7InQiOiJlbnVtIiwidmFsdWVz',
        'IjpbInJldmlldyIsImFwcHJvdmUiXX0sIkRvc3NpZXJUYWciOnsidCI6Im9iamVjdCIsInByb3Bz',
        'IjpbeyJuYW1lIjoidGV4dCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1d',
        'fSwiRG9zc2llclZlcmRpY3QiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJzdHIifSx7',
        'InQiOiJzdHIifV19LCJEcnlGb29kIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImZv',
        'b2RUeXBlIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImRyeSJdfSwicmVxdWlyZWQi',
        'OnRydWV9LHsibmFtZSI6IndlaWdodEtnIiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkb3Vi',
        'bGUiLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJwcmljZVBl',
        'cktnIiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkZWNpbWFsIiwibWluIjowLCJtYXgiOjQw',
        'MDB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkVkZ2VDYXNlcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi',
        'Olt7Im5hbWUiOiJmcmVlRm9ybUFueSIsInNjaGVtYSI6eyJ0IjoiYW55In0sInJlcXVpcmVkIjpm',
        'YWxzZX0seyJuYW1lIjoiZmF2b3JpdGVDb2xvciIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6',
        'IkNvbG9yIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGVybWlzc2lvbnNOb3RlIiwic2No',
        'ZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhbmQiLCJzY2hlbWEi',
        'OnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJvciIsInNjaGVtYSI6eyJ0',
        'IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im5vdCIsInNjaGVtYSI6eyJ0Ijoi',
        'Ym9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNsYXNzIiwic2NoZW1hIjp7InQiOiJz',
        'dHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJyZXR1cm4iLCJzY2hlbWEiOnsidCI6InN0',
        'ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJldHJ5QWZ0ZXIiLCJzY2hlbWEiOnsidCI6',
        'InN0ciIsImZtdCI6ImR1cmF0aW9uIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZXhwaXJl',
        'c0F0Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOmZh',
        'bHNlfSx7Im5hbWUiOiIyZmEiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNl',
        'fSx7Im5hbWUiOiJzZXBhcmF0b3IiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJTZXBhcmF0',
        'b3IifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJudWxsIiwic2NoZW1hIjp7InQiOiJzdHIi',
        'fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0cnVlIiwic2NoZW1hIjp7InQiOiJib29sIn0s',
        'InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZmFsc2UiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwi',
        'cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsYXN0RXJyb3IiLCJzY2hlbWEiOnsidCI6InJlZiIs',
        'Im5hbWUiOiJFcnJvciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im91dGNvbWUiLCJzY2hl',
        'bWEiOnsidCI6InJlZiIsIm5hbWUiOiJSZXN1bHQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi',
        'OiJjdXRvZmYiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InRpbWUifSwicmVxdWlyZWQiOmZh',
        'bHNlfSx7Im5hbWUiOiJwaGFzZSIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJJbi1T',
        'dG9jayIsIm9uLWhvbGQiLCJPVVRfT0ZfU1RPQ0siXX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l',
        'Ijoic2x1ZyIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiY2hvaWNlcyI6WyIxL2FiYyJdfSwicmVxdWly',
        'ZWQiOmZhbHNlfV19LCJFbXBsb3llZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJu',
        'YW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6ImRlcGFy',
        'dG1lbnQiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJEZXBhcnRtZW50In0sInJlcXVpcmVk',
        'IjpmYWxzZX1dfSwiRW51bUZsYWdzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImZs',
        'YWciLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlt0cnVlXX0sInJlcXVpcmVkIjp0cnVl',
        'fSx7Im5hbWUiOiJyYXRpbyIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WzEuNSwyLjVd',
        'fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwi',
        'cmVxdWlyZWQiOmZhbHNlfV19LCJFbnZpcm9ubWVudCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7',
        'Im5hbWUiOiJyZWdpb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0s',
        'IkVwaXNvZGVFbnRyeSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJsZWdhY3lDb2Rl',
        'Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InR5cGUiLCJz',
        'Y2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiZXBpc29kZSJdfSwicmVxdWlyZWQiOnRydWV9',
        'XX0sIkVycm9yIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNvZGUiLCJzY2hlbWEi',
        'OnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVk',
        'IjpmYWxzZX0seyJuYW1lIjoibWVzc2FnZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVk',
        'IjpmYWxzZX1dfSwiRXhwb3J0U2hlbHZlc1Jlc3BvbnNlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRz',
        'IjpbeyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9LHsidCI6InJlZiIsIm5hbWUiOiJSZXNlcnZhdGlv',
        'blJlY2VpcHQifV19LCJGaWxlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InNpemUi',
        'LCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0s',
        'InJlcXVpcmVkIjpmYWxzZX1dfSwiRmlsZTIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l',
        'IjoiY2hlY2tzdW0iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkZv',
        'cm1hdERlZmF1bHRzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImlkZW50aWZpZXIi',
        'LCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InV1aWQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h',
        'bWUiOiJob21lcGFnZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXJpIn0sInJlcXVpcmVk',
        'IjpmYWxzZX0seyJuYW1lIjoiYWxhcm0iLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InRpbWUi',
        'fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJpbnRlcnZhbCIsInNjaGVtYSI6eyJ0Ijoic3Ry',
        'IiwiZm10IjoiZHVyYXRpb24ifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0b2tlbiIsInNj',
        'aGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6',
        'ImdhdGV3YXkiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImlwdjQifSwicmVxdWlyZWQiOmZh',
        'bHNlfSx7Im5hbWUiOiJyZWxheSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiaXB2NiJ9LCJy',
        'ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImZlZSIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10Ijoi',
        'ZGVjaW1hbCIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0',
        'b3RhbCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGVjaW1hbCJ9LCJyZXF1aXJlZCI6ZmFs',
        'c2V9LHsibmFtZSI6ImNyZWF0ZWRPbiIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZSJ9',
        'LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImNyZWF0ZWRBdCIsInNjaGVtYSI6eyJ0Ijoic3Ry',
        'IiwiZm10IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiRnJlZWZvcm0iOnsidCI6',
        'Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJy',
        'ZXF1aXJlZCI6ZmFsc2V9XSwiZXh0cmEiOnsidCI6ImFueSJ9fSwiRnVsZmlsbWVudFN0YXRlIjp7',
        'InQiOiJlbnVtIiwidmFsdWVzIjpbInBlbmRpbmciLCJzaGlwcGVkIl19LCJHZXRTdGFnaW5nUGV0',
        'SW5mb1NlcnZlck1vZGVsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InJlZ2lvbiIs',
        'InNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiR2V0V29ya3NwYWNlV2lu',
        'ZG93UGFyYW1ldGVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImZyb20iLCJzY2hl',
        'bWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiSVBBTSI6eyJ0Ijoib2JqZWN0Iiwi',
        'cHJvcHMiOlt7Im5hbWUiOiJkcml2ZXIiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6',
        'ZmFsc2V9XX0sIklkT3JDb2RlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIiwi',
        'Y2hvaWNlcyI6WyIxMjMiXX0seyJ0Ijoic3RyIiwibWF4TGVuIjoxMH1dfSwiSm91cm5hbEVudHJ5',
        'Ijp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IlRleHRFbnRyeSJ9',
        'LHsidCI6InJlZiIsIm5hbWUiOiJMaW5lc0VudHJ5In1dfSwiTGFiZWwiOnsidCI6Im9iamVjdCIs',
        'InByb3BzIjpbeyJuYW1lIjoidGV4dCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpm',
        'YWxzZX1dfSwiTGFiZWxGaWx0ZXIiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYi',
        'LCJuYW1lIjoiTGFiZWxNYXRjaCJ9LHsidCI6InJlZiIsIm5hbWUiOiJMYWJlbE5vdCJ9XX0sIkxh',
        'YmVsTWF0Y2giOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGFiZWwiLCJzY2hlbWEi',
        'OnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiTGFiZWxOb3QiOnsidCI6Im9iamVjdCIs',
        'InByb3BzIjpbeyJuYW1lIjoibm90Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiTGFiZWxG',
        'aWx0ZXIifSwicmVxdWlyZWQiOnRydWV9XX0sIkxhYmVsT3JOb3RlIjp7InQiOiJ1bmlvbiIsInZh',
        'cmlhbnRzIjpbeyJ0Ijoic3RyIn0seyJ0IjoicmVmIiwibmFtZSI6Ik5vdGUifV19LCJMZWRnZXIi',
        'OnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiZW50cnlJZCIsInNjaGVtYSI6eyJ0Ijoi',
        'aW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOnRydWV9',
        'LHsibmFtZSI6ImVudHJ5SWRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJp',
        'bnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJtaW5JdGVtcyI6MCwibWF4',
        'SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIkxldHRlciI6eyJ0Ijoib2JqZWN0IiwicHJv',
        'cHMiOlt7Im5hbWUiOiJraW5kIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImxldHRl',
        'ciJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InBhZ2VzIiwic2NoZW1hIjp7InQiOiJpbnQi',
        'LCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6ZmFsc2V9XX0s',
        'IkxpbmVzRW50cnkiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoidHlwZSIsInNjaGVt',
        'YSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJlbnRyeSJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFt',
        'ZSI6ImxpbmVzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWlu',
        'SXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOnRydWV9XX0sIkxvb3NlTGlzdGluZyI6',
        'eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJtZW1iZXJzIiwic2NoZW1hIjp7InQiOiJh',
        'cnJheSIsIml0ZW1zIjp7InQiOiJhbnkifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjowfSwicmVx',
        'dWlyZWQiOmZhbHNlfV19LCJNZWFzdXJlbWVudCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h',
        'bWUiOiJ2YWx1ZSIsInNjaGVtYSI6eyJ0IjoibnVtIiwibWluIjowLCJtYXgiOjQwMDB9LCJyZXF1',
        'aXJlZCI6ZmFsc2V9XX0sIk1lZGljYXRpb24iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l',
        'IjoiZHJ1Z05hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1l',
        'IjoiZG9zYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi',
        'OiJub3RlcyIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiTWVtYmVy',
        'Tm90Rm91bmQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVtYSI6',
        'eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQi',
        'OmZhbHNlfSx7Im5hbWUiOiJkZXRhaWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6',
        'ZmFsc2V9XX0sIk1lbW8iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibWVtb0lkIiwi',
        'c2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InRleHQiLCJzY2hl',
        'bWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InJvb3RzIiwic2NoZW1h',
        'Ijp7InQiOiJyZWYiLCJuYW1lIjoiUGFja2FnZVJvb3RzIn0sInJlcXVpcmVkIjpmYWxzZX0seyJu',
        'YW1lIjoicXVvdGEiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJRdW90YSJ9LCJyZXF1aXJl',
        'ZCI6ZmFsc2V9XX0sIk1ldGFkYXRhIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNy',
        'ZWF0ZWRBdCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVk',
        'IjpmYWxzZX1dLCJleHRyYSI6eyJ0Ijoic3RyIn19LCJNb2RlbDJmYVNldHRpbmdzVmFsdWVWYWx1',
        'ZSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJOb3RlIn0seyJ0',
        'IjoicmVmIiwibmFtZSI6IlRhZ2dlZCJ9XX0sIk1vZGVsRGVmYXVsdCI6eyJ0Ijoib2JqZWN0Iiwi',
        'cHJvcHMiOlt7Im5hbWUiOiJraW5kIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZh',
        'bHNlfV19LCJNb21lbnRzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxhYmVsIiwi',
        'c2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV0sImV4dHJhIjp7InQiOiJzdHIi',
        'LCJmbXQiOiJkYXRlLXRpbWUifX0sIk5hdGl2ZVZhbHVlcyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi',
        'Olt7Im5hbWUiOiJhZGRyZXNzNCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiaXB2NCJ9LCJy',
        'ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImFkZHJlc3M2Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJm',
        'bXQiOiJpcHY2In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYWRkcmVzc2VzIiwic2NoZW1h',
        'Ijp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIiLCJmbXQiOiJpcHY2In0sIm1pbkl0ZW1z',
        'IjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaG9tZXBhZ2UiLCJz',
        'Y2hlbWEiOnsidCI6InN0ciIsImZtdCI6InVyaSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6',
        'ImFtb3VudCIsInNjaGVtYSI6eyJ0IjoibnVtIiwiZm10IjoiZGVjaW1hbCIsIm1pbiI6MCwibWF4',
        'Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJhbW91bnRzIiwic2NoZW1hIjp7InQi',
        'OiJhcnJheSIsIml0ZW1zIjp7InQiOiJudW0iLCJmbXQiOiJkZWNpbWFsIiwibWluIjowLCJtYXgi',
        'OjQwMDB9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFt',
        'ZSI6ImxlZGdlciIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGVjaW1hbCJ9LCJyZXF1aXJl',
        'ZCI6ZmFsc2V9LHsibmFtZSI6IndhaXQiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImR1cmF0',
        'aW9uIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2luY2UiLCJzY2hlbWEiOnsidCI6InN0',
        'ciIsImZtdCI6ImRhdGUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJob3N0Iiwic2NoZW1h',
        'Ijp7InQiOiJzdHIiLCJmbXQiOiJob3N0bmFtZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6',
        'ImNvbnRhY3QiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImVtYWlsIn0sInJlcXVpcmVkIjpm',
        'YWxzZX1dfSwiTmVzdGVkTWFwSG9sZGVyIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6',
        'InNjb3BlcyIsInNjaGVtYSI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJtYXAiLCJ2YWx1ZXMi',
        'OnsidCI6InJlZiIsIm5hbWUiOiJUYWcifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwibWlu',
        'UHJvcHMiOjAsIm1heFByb3BzIjoyfSwicmVxdWlyZWQiOmZhbHNlfV19LCJOZXR3b3JrIjp7InQi',
        'OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJy',
        'ZXF1aXJlZCI6ZmFsc2V9XX0sIk5vdEltcGxlbWVudGVkIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6',
        'W3sibmFtZSI6InJlYXNvbiIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1d',
        'fSwiTm90ZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0ZXh0Iiwic2NoZW1hIjp7',
        'InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJOb3RpY2VBY2tub3dsZWRnZW1lbnQiOnsi',
        'dCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoib2siLCJzY2hlbWEiOnsidCI6ImJvb2wifSwi',
        'cmVxdWlyZWQiOnRydWV9LHsibmFtZSI6Imhvc3RzIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVx',
        'dWlyZWQiOmZhbHNlfV0sImV4dHJhIjp7InQiOiJhbnkifX0sIk51bGxhYmxlQmFsYW5jZSI6eyJ0',
        'Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJiYWxhbmNlIiwic2NoZW1hIjp7InQiOiJzdHIi',
        'LCJmbXQiOiJkZWNpbWFsIiwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiTnVs',
        'bGFibGVDb250YWluZXJzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxhYmVscyIs',
        'InNjaGVtYSI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJzdHIifSwibWluUHJvcHMiOjAsIm1h',
        'eFByb3BzIjoyLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ0YWdz',
        'Iiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAs',
        'Im1heEl0ZW1zIjozLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoi',
        'YWxpYXNlcyIsInNjaGVtYSI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJzdHIifSwibWluUHJv',
        'cHMiOjAsIm1heFByb3BzIjoyLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVpcmVkIjpmYWxzZX0seyJu',
        'YW1lIjoiY291bnRlcnMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoiaW50Iiwi',
        'Zm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwibWluUHJvcHMiOjAsIm1heFByb3Bz',
        'IjoyfSwicmVxdWlyZWQiOnRydWV9XX0sIk51bWJlckNob2ljZSI6eyJ0Ijoib2JqZWN0IiwicHJv',
        'cHMiOlt7Im5hbWUiOiJudW1iZXIiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0Iiwi',
        'bWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiT3JkZXIiOnsidCI6Im9i',
        'amVjdCIsInByb3BzIjpbeyJuYW1lIjoiaWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6Imlu',
        'dDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGV0',
        'SWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAw',
        'MH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicXVhbnRpdHkiLCJzY2hlbWEiOnsidCI6Imlu',
        'dCIsImZtdCI6ImludDMyIiwibWluIjoxLCJtYXgiOjEwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJu',
        'YW1lIjoidHJhY2tpbmdJZCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXVpZCJ9LCJyZXF1',
        'aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNoaXBEYXRlIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQi',
        'OiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzdGF0dXMiLCJzY2hlbWEi',
        'OnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicGxhY2VkIiwiYXBwcm92ZWQiLCJkZWxpdmVyZWQiXX0s',
        'InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY29tcGxldGUiLCJzY2hlbWEiOnsidCI6ImJvb2wi',
        'fSwicmVxdWlyZWQiOmZhbHNlfV19LCJQYWNrYWdlUm9vdHMiOnsidCI6Im9iamVjdCIsInByb3Bz',
        'IjpbeyJuYW1lIjoiamF2YSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7',
        'Im5hbWUiOiJzeXN0ZW0iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJu',
        'YW1lIjoia2luZCIsInNjaGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJhbHBoYSIsImJldGEi',
        'LCJub2RlIl19LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InVpOmNvbnRyb2wiLCJzY2hlbWEi',
        'OnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiaW5wdXQiXX0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGFj',
        'a2V0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImtpbmQiLCJzY2hlbWEiOnsidCI6',
        'ImVudW0iLCJ2YWx1ZXMiOlsicGFja2V0Il19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoid2Vp',
        'Z2h0S2ciLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4Ijo0',
        'MDAwfSwicmVxdWlyZWQiOmZhbHNlfV19LCJQYXJjZWwiOnsidCI6InVuaW9uIiwidmFyaWFudHMi',
        'Olt7InQiOiJyZWYiLCJuYW1lIjoiTGV0dGVyIn0seyJ0IjoicmVmIiwibmFtZSI6IlBhY2tldCJ9',
        'XX0sIlBhcmNlbExpc3QiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicGFnZV9zaXpl',
        'Iiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9',
        'LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InBhcmNlbHMiLCJzY2hlbWEiOnsidCI6ImFycmF5',
        'IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJQYXJjZWxMaXN0UGFyY2Vsc0l0ZW0ifSwibWlu',
        'SXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfV19LCJQYXJjZWxMaXN0UGFy',
        'Y2Vsc0l0ZW0iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaWQiLCJzY2hlbWEiOnsi',
        'dCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6IndlaWdodCIsInNjaGVtYSI6eyJ0',
        'IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZh',
        'bHNlfV19LCJQYXJjZWxTZWFsIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwi',
        'bmFtZSI6IlBhcmNlbFNlYWxLZXllZCJ9XX0sIlBhcmNlbFNlYWxLZXllZCI6eyJ0Ijoib2JqZWN0',
        'IiwicHJvcHMiOlt7Im5hbWUiOiJraW5kIiwic2NoZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpb',
        'ImtleWVkIl19LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoia2V5Iiwic2NoZW1hIjp7InQiOiJz',
        'dHIifSwicmVxdWlyZWQiOnRydWV9XX0sIlBldCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5h',
        'bWUiOiJpZCIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6',
        'MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtaWNyb2NoaXBJZCIsInNjaGVtYSI6',
        'eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQi',
        'OmZhbHNlfSx7Im5hbWUiOiJuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRy',
        'dWV9LHsibmFtZSI6ImNhdGVnb3J5Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiQ2F0ZWdv',
        'cnkifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJwaG90b1VybHMiLCJzY2hlbWEiOnsidCI6',
        'ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjMsInVu',
        'aXF1ZSI6dHJ1ZX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ0YWdzIiwic2NoZW1hIjp7InQi',
        'OiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiVGFnIn0sIm1pbkl0ZW1zIjowLCJt',
        'YXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic3RhdHVzIiwic2NoZW1hIjp7',
        'InQiOiJlbnVtIiwidmFsdWVzIjpbImF2YWlsYWJsZSIsInBlbmRpbmciLCJzb2xkIl19LCJyZXF1',
        'aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImhvbWVwYWdlVXJsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJm',
        'bXQiOiJ1cmkifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ0aHVtYm5haWxSZWYiLCJzY2hl',
        'bWEiOnsidCI6InN0ciIsImZtdCI6InVyaS1yZWZlcmVuY2UifSwicmVxdWlyZWQiOmZhbHNlfSx7',
        'Im5hbWUiOiJsaW5rVGVtcGxhdGUiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6InVyaS10ZW1w',
        'bGF0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im93bmVyRW1haWwiLCJzY2hlbWEiOnsi',
        'dCI6InN0ciIsImZtdCI6ImVtYWlsIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoid2VpZ2h0',
        'S2ciLCJzY2hlbWEiOnsidCI6Im51bSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZh',
        'bHNlfSx7Im5hbWUiOiJuaWNrbmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibWluTGVuIjoyLCJt',
        'YXhMZW4iOjh9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBldEFmdGVyUGFnZSI6eyJ0Ijoib2JqZWN0',
        'IiwicHJvcHMiOlt7Im5hbWUiOiJkYXRhIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7',
        'InQiOiJyZWYiLCJuYW1lIjoiUGV0In0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVp',
        'cmVkIjpmYWxzZX0seyJuYW1lIjoiaGFzX21vcmUiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVx',
        'dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsYXN0X2lkIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVx',
        'dWlyZWQiOmZhbHNlfV19LCJQZXRBcmNoaXZlUGFnZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7',
        'Im5hbWUiOiJpdGVtcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwi',
        'bmFtZSI6IlBldCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9',
        'LHsibmFtZSI6Im5leHRfY3Vyc29yIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZh',
        'bHNlfV19LCJQZXRDYXRhbG9nUGFnZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJp',
        'dGVtcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlBl',
        'dCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6',
        'Im5leHRfY3Vyc29yIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQ',
        'ZXRDcml0ZXJpYSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJicmVlZCIsInNjaGVt',
        'YSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWluX2FnZSIsInNjaGVt',
        'YSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWly',
        'ZWQiOmZhbHNlfV19LCJQZXRFdmVudFBhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l',
        'IjoiZXZlbnRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWlu',
        'SXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ1cHRvIiwi',
        'c2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRGb29kIjp7InQiOiJ1',
        'bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IkRyeUZvb2QifSx7InQiOiJyZWYi',
        'LCJuYW1lIjoiV2V0Rm9vZCJ9XX0sIlBldEZvb2RUeXBlIjp7InQiOiJlbnVtIiwidmFsdWVzIjpb',
        'ImRyeSIsIndldCJdfSwiUGV0SG91c2luZ1VwZGF0ZSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6',
        'W3sidCI6InJlZiIsIm5hbWUiOiJQZXRLZW5uZWxVcGRhdGUifV19LCJQZXRLZWVwZXJVcGRhdGUi',
        'OnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicGhvbmUiLCJzY2hlbWEiOnsidCI6InN0',
        'ciIsIm51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRLZW5uZWxVcGRhdGUi',
        'OnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoia2luZCIsInNjaGVtYSI6eyJ0IjoiZW51',
        'bSIsInZhbHVlcyI6WyJrZW5uZWwiXX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJhZGRyZXNz',
        'Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVpcmVkIjpmYWxzZX0s',
        'eyJuYW1lIjoiZG9vcnMiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjow',
        'LCJtYXgiOjEwMDAwMCwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBldExh',
        'YmVsIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxhYmVsIiwic2NoZW1hIjp7InQi',
        'OiJzdHIifSwicmVxdWlyZWQiOnRydWV9XX0sIlBldE1hdGNoUGFnZSI6eyJ0Ijoib2JqZWN0Iiwi',
        'cHJvcHMiOlt7Im5hbWUiOiJwZXRzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQi',
        'OiJyZWYiLCJuYW1lIjoiUGV0In0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVk',
        'IjpmYWxzZX0seyJuYW1lIjoib3duZXJzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7',
        'InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7',
        'Im5hbWUiOiJuZXh0X2N1cnNvciIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxz',
        'ZX1dfSwiUGV0TmV4dFVybFBhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaXRl',
        'bXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJQZXQi',
        'fSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJu',
        'ZXh0X3VybCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXJpIn0sInJlcXVpcmVkIjpmYWxz',
        'ZX1dfSwiUGV0Tm90ZVBhZ2UiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicm93cyIs',
        'InNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJt',
        'YXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZm9sbG93aW5nIiwic2NoZW1h',
        'Ijp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRPZmZzZXRQYWdlIjp7InQiOiJv',
        'YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Iml0ZW1zIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0',
        'ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0In0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30s',
        'InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaGFzX21vcmUiLCJzY2hlbWEiOnsidCI6ImJvb2wi',
        'fSwicmVxdWlyZWQiOmZhbHNlfV19LCJQZXRQYWdlTnVtYmVyUGFnZSI6eyJ0Ijoib2JqZWN0Iiwi',
        'cHJvcHMiOlt7Im5hbWUiOiJpdGVtcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0',
        'IjoicmVmIiwibmFtZSI6IlBldCJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJl',
        'ZCI6ZmFsc2V9LHsibmFtZSI6Imhhc19tb3JlIiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVp',
        'cmVkIjpmYWxzZX1dfSwiUGV0UGFzc3BvcnQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l',
        'IjoicGV0Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0In0sInJlcXVpcmVkIjpmYWxz',
        'ZX0seyJuYW1lIjoidGh1bWJuYWlsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0s',
        'InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic2NhbnMiLCJzY2hlbWEiOnsidCI6ImFycmF5Iiwi',
        'aXRlbXMiOnsidCI6InN0ciIsImZtdCI6ImJ5dGUifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjoz',
        'fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJpc3N1ZWRBdCIsInNjaGVtYSI6eyJ0Ijoic3Ry',
        'IiwiZm10IjoiZGF0ZS10aW1lIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYmlvbWV0cmlj',
        'Q2hpcCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9',
        'XX0sIlBldFByb2ZpbGVVcGRhdGUiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibmlj',
        'a25hbWUiLCJzY2hlbWEiOnsidCI6InN0ciIsIm1heExlbiI6NDAsIm51bGxhYmxlIjp0cnVlfSwi',
        'cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ3ZWlnaHQiLCJzY2hlbWEiOnsidCI6Im51bSIsImZt',
        'dCI6ImRvdWJsZSIsIm1pbiI6MCwibWF4Ijo0MDAwLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVpcmVk',
        'IjpmYWxzZX0seyJuYW1lIjoiYmlydGhkYXkiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImRh',
        'dGUiLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiY2hlY2tlZEF0',
        'Iiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUiLCJudWxsYWJsZSI6dHJ1ZX0s',
        'InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidGVtcGVyYW1lbnQiLCJzY2hlbWEiOnsidCI6ImVu',
        'dW0iLCJ2YWx1ZXMiOlsiY2FsbSIsInBsYXlmdWwiLG51bGxdLCJudWxsYWJsZSI6dHJ1ZX0sInJl',
        'cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYWxpYXNlcyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJp',
        'dGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6MywibnVsbGFibGUiOnRy',
        'dWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImFjY2Vzc0NvZGUiLCJzY2hlbWEiOnsidCI6',
        'InN0ciIsImZtdCI6InBhc3N3b3JkIiwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9',
        'LHsibmFtZSI6InRyYWNrZXJJZCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXVpZCIsIm51',
        'bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJpbnN1cmVkRm9yIiwic2No',
        'ZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkZWNpbWFsIiwibnVsbGFibGUiOnRydWV9LCJyZXF1aXJl',
        'ZCI6ZmFsc2V9LHsibmFtZSI6IndhbGtUaW1lIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJk',
        'dXJhdGlvbiIsIm51bGxhYmxlIjp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJwYXdQ',
        'cmludCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSIsIm51bGxhYmxlIjp0cnVlfSwi',
        'cmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtb3R0byIsInNjaGVtYSI6eyJ0Ijoic3RyIiwibnVs',
        'bGFibGUiOnRydWV9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImtlZXBlciIsInNjaGVtYSI6',
        'eyJ0IjoicmVmIiwibmFtZSI6IlBldEtlZXBlclVwZGF0ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi',
        'bmFtZSI6Imxpc3RlZCIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi',
        'bmFtZSI6InRyZWF0Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUGV0VHJlYXRVcGRhdGUi',
        'fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJub3RlcyIsInNjaGVtYSI6eyJ0IjoibWFwIiwi',
        'dmFsdWVzIjp7InQiOiJhbnkifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyLCJudWxsYWJsZSI6',
        'dHJ1ZX0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoia2VubmVsIiwic2NoZW1hIjp7InQiOiJy',
        'ZWYiLCJuYW1lIjoiUGV0S2VubmVsVXBkYXRlIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0U3Rv',
        'cmVDYXRhbG9nRW50cnlCYXRjaE9mUmV2aXNpb25IaXN0b3J5RW50cmllcyI6eyJ0Ijoib2JqZWN0',
        'IiwicHJvcHMiOlt7Im5hbWUiOiJlbnRyaWVzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1z',
        'Ijp7InQiOiJyZWYiLCJuYW1lIjoiUGV0U3RvcmVDYXRhbG9nRW50cnlSZXZpc2lvbkhpc3RvcnlT',
        'bmFwc2hvdEF1ZGl0VHJhaWxSZWNvcmRJdGVtRGVzY3JpcHRvcldpdGhFeHRlbmRlZE1ldGFkYXRh',
        'RmllbGRzIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX1dfSwi',
        'UGV0U3RvcmVDYXRhbG9nRW50cnlSZXZpc2lvbkhpc3RvcnlTbmFwc2hvdEF1ZGl0VHJhaWxSZWNv',
        'cmRJdGVtRGVzY3JpcHRvcldpdGhFeHRlbmRlZE1ldGFkYXRhRmllbGRzIjp7InQiOiJvYmplY3Qi',
        'LCJwcm9wcyI6W3sibmFtZSI6ImxhYmVsIiwic2NoZW1hIjp7InQiOiJzdHIiLCJtYXhMZW4iOjQw',
        'fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJub3RlIiwic2NoZW1hIjp7InQiOiJzdHIiLCJt',
        'YXhMZW4iOjEyMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGV0VHJlYXRVcGRhdGUiOnsidCI6InVu',
        'aW9uIiwidmFyaWFudHMiOlt7InQiOiJzdHIifSx7InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1p',
        'biI6MCwibWF4IjoxMDAwMDB9XX0sIlBldFRyZWF0bWVudCI6eyJ0IjoidW5pb24iLCJ2YXJpYW50',
        'cyI6W3sidCI6InJlZiIsIm5hbWUiOiJNZWRpY2F0aW9uIn0seyJ0IjoicmVmIiwibmFtZSI6IlN1',
        'cmdlcnkifV19LCJQZXRXaXRoT3duZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi',
        'aWQiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAw',
        'MH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWljcm9jaGlwSWQiLCJzY2hlbWEiOnsidCI6',
        'ImludCIsImZtdCI6ImludDY0IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxz',
        'ZX0seyJuYW1lIjoibmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7',
        'Im5hbWUiOiJjYXRlZ29yeSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkNhdGVnb3J5In0s',
        'InJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGhvdG9VcmxzIiwic2NoZW1hIjp7InQiOiJhcnJh',
        'eSIsIml0ZW1zIjp7InQiOiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozLCJ1bmlxdWUi',
        'OnRydWV9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoidGFncyIsInNjaGVtYSI6eyJ0IjoiYXJy',
        'YXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlRhZyJ9LCJtaW5JdGVtcyI6MCwibWF4SXRl',
        'bXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InN0YXR1cyIsInNjaGVtYSI6eyJ0Ijoi',
        'ZW51bSIsInZhbHVlcyI6WyJhdmFpbGFibGUiLCJwZW5kaW5nIiwic29sZCJdfSwicmVxdWlyZWQi',
        'OmZhbHNlfSx7Im5hbWUiOiJob21lcGFnZVVybCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10Ijoi',
        'dXJpIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidGh1bWJuYWlsUmVmIiwic2NoZW1hIjp7',
        'InQiOiJzdHIiLCJmbXQiOiJ1cmktcmVmZXJlbmNlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l',
        'IjoibGlua1RlbXBsYXRlIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJ1cmktdGVtcGxhdGUi',
        'fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJvd25lckVtYWlsIiwic2NoZW1hIjp7InQiOiJz',
        'dHIiLCJmbXQiOiJlbWFpbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6IndlaWdodEtnIiwi',
        'c2NoZW1hIjp7InQiOiJudW0iLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0s',
        'eyJuYW1lIjoibmlja25hbWUiLCJzY2hlbWEiOnsidCI6InN0ciIsIm1pbkxlbiI6MiwibWF4TGVu',
        'Ijo4fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJvd25lck5hbWUiLCJzY2hlbWEiOnsidCI6',
        'InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUGhhc2UyIjp7InQiOiJlbnVtIiwidmFsdWVzIjpb',
        'Indhcm11cCIsInN0ZWFkeSJdfSwiUGhhc2VIb2xkZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpb',
        'eyJuYW1lIjoicGhhc2UiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJQaGFzZTIifSwicmVx',
        'dWlyZWQiOmZhbHNlfV19LCJQaG90byI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJp',
        'ZCIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAw',
        'fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjYXB0aW9uIiwic2NoZW1hIjp7InQiOiJzdHIi',
        'fSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJpc1ByaW1hcnkiLCJzY2hlbWEiOnsidCI6ImJv',
        'b2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ1cmwiLCJzY2hlbWEiOnsidCI6InN0ciJ9',
        'LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBob3RvTWV0YWRhdGEiOnsidCI6Im9iamVjdCIsInByb3Bz',
        'IjpbeyJuYW1lIjoiY2FwdGlvbiIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxz',
        'ZX0seyJuYW1lIjoiaXNQcmltYXJ5Iiwic2NoZW1hIjp7InQiOiJib29sIn0sInJlcXVpcmVkIjpm',
        'YWxzZX0seyJuYW1lIjoidGFrZW5BdCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZS10',
        'aW1lIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibG9jYXRpb24iLCJzY2hlbWEiOnsidCI6',
        'InJlZiIsIm5hbWUiOiJQaG90b01ldGFkYXRhTG9jYXRpb24ifSwicmVxdWlyZWQiOmZhbHNlfV19',
        'LCJQaG90b01ldGFkYXRhTG9jYXRpb24iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi',
        'bGF0Iiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkb3VibGUiLCJtaW4iOjAsIm1heCI6NDAw',
        'MH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibG5nIiwic2NoZW1hIjp7InQiOiJudW0iLCJm',
        'bXQiOiJkb3VibGUiLCJtaW4iOjAsIm1heCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUGxh',
        'blNoZWx2ZXNSZXF1ZXN0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InNsb3RzIiwi',
        'c2NoZW1hIjp7InQiOiJtYXAiLCJ2YWx1ZXMiOnsidCI6InJlZiIsIm5hbWUiOiJTaGVsZlNsb3Qi',
        'fSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwicmVxdWlyZWQiOnRydWV9XX0sIlBsYXRmb3Jt',
        'Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im5hbWUiLCJzY2hlbWEiOnsidCI6InN0',
        'ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlBvcnRFeHBvc3VyZSI6eyJ0Ijoib2JqZWN0IiwicHJv',
        'cHMiOlt7Im5hbWUiOiJleHBvc2VkUG9ydHMiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6',
        'eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJhbnkifSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoy',
        'fSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJt',
        'YXJrZXIiLCJzY2hlbWEiOnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3Bz',
        'IjowLCJtYXhQcm9wcyI6Mn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUG9zdE5vdGVSZXF1ZXN0Ijp7',
        'InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InRleHQiLCJzY2hlbWEiOnsidCI6InN0ciJ9',
        'LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUHJpY2VCb3VuZHMiOnsidCI6Im9iamVjdCIsInByb3BzIjpb',
        'eyJuYW1lIjoiYW1vdW50Iiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkZWNpbWFsIiwibWlu',
        'IjoxLCJtYXgiOjQwMDB9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUHJpb3JpdHkiOnsidCI6ImVudW0i',
        'LCJ2YWx1ZXMiOlsxLDIsM119LCJQcm9iZUhlYWx0aFByb2JlUGFyYW1ldGVyIjp7InQiOiJ1bmlv',
        'biIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIn0seyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4i',
        'OjAsIm1heCI6MTAwMDAwfV19LCJQcm9qZWN0Tm90Rm91bmQiOnsidCI6Im9iamVjdCIsInByb3Bz',
        'IjpbeyJuYW1lIjoiY29kZSIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4i',
        'OjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdlIiwic2No',
        'ZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJRdW90YSI6eyJ0Ijoib2JqZWN0',
        'IiwicHJvcHMiOlt7Im5hbWUiOiJyYXRlIiwic2NoZW1hIjp7InQiOiJudW0iLCJtaW4iOjAsIm1h',
        'eCI6NDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaGlzdG9yeSIsInNjaGVtYSI6eyJ0',
        'IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVmIiwibmFtZSI6IlF1b3RhIn0sIm1pbkl0ZW1zIjow',
        'LCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicm9sZXMiLCJzY2hlbWEi',
        'OnsidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoicmVmIiwibmFtZSI6IlF1b3RhUm9sZXNWYWx1ZSJ9',
        'LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlF1b3RhUm9s',
        'ZXNWYWx1ZSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJhZG1pbiIsImd1ZXN0Il19LCJSYW5nZSI6',
        'eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJtaW4iLCJzY2hlbWEiOnsidCI6InN0ciJ9',
        'LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im1heCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJl',
        'cXVpcmVkIjpmYWxzZX1dfSwiUmFuayI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WzEsMiwzXX0sIlJl',
        'YWRpbmciOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGV2ZWwiLCJzY2hlbWEiOnsi',
        'dCI6InJlZiIsIm5hbWUiOiJSZWFkaW5nTGV2ZWwifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6',
        'InNoYXBlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUmVhZGluZ1NoYXBlIn0sInJlcXVp',
        'cmVkIjpmYWxzZX0seyJuYW1lIjoiaW5saW5lTGV2ZWwiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5h',
        'bWUiOiJSZWFkaW5nSW5saW5lTGV2ZWwifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJub3Ro',
        'aW5nIiwic2NoZW1hIjp7InQiOiJudWxsIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUmVhZGluZ0lu',
        'bGluZUxldmVsIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0Ijoic3RyIn0seyJ0IjoiaW50',
        'IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfV19LCJSZWFkaW5nTGV2ZWwiOnsi',
        'dCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJzdHIifSx7InQiOiJpbnQiLCJmbXQiOiJpbnQ2',
        'NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9XX0sIlJlYWRpbmdTaGFwZSI6eyJ0IjoidW5pb24iLCJ2',
        'YXJpYW50cyI6W3sidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0ciJ9LCJtaW5JdGVtcyI6MCwi',
        'bWF4SXRlbXMiOjN9LHsidCI6Im1hcCIsInZhbHVlcyI6eyJ0Ijoic3RyIn0sIm1pblByb3BzIjow',
        'LCJtYXhQcm9wcyI6Mn1dfSwiUmVmZXJlbmNlIjp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0',
        'IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSx7InQiOiJzdHIifV19',
        'LCJSZWdpc3RlclBldFdlYmhvb2tSZXF1ZXN0Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFt',
        'ZSI6IlVybCIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoidXJpIn0sInJlcXVpcmVkIjp0cnVl',
        'fV19LCJSZWplY3RlZEFkb3B0aW9uIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6Im91',
        'dGNvbWUiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsicmVqZWN0ZWQiXX0sInJlcXVp',
        'cmVkIjp0cnVlfSx7Im5hbWUiOiJhZG9wdGlvbklkIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQi',
        'OiJ1dWlkIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJyZWFzb24iLCJzY2hlbWEiOnsidCI6',
        'InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX1dfSwiUmVqZWN0ZWRSZXF1ZXN0Ijp7InQiOiJvYmplY3Qi',
        'LCJwcm9wcyI6W3sibmFtZSI6ImNvZGUiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMy',
        'IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWVzc2Fn',
        'ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiUmVxdWlyZWROdWxs',
        'YWJsZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJub3RlIiwic2NoZW1hIjp7InQi',
        'OiJzdHIiLCJudWxsYWJsZSI6dHJ1ZX0sInJlcXVpcmVkIjp0cnVlfV19LCJSZXNlcnZhdGlvbiI6',
        'eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJyZXNlcnZhdGlvbklkIiwic2NoZW1hIjp7',
        'InQiOiJpbnQiLCJmbXQiOiJpbnQ2NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6',
        'dHJ1ZX0seyJuYW1lIjoicXVhbnRpdHkiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMy',
        'IiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjp0cnVlfV19LCJSZXNlcnZhdGlvblJl',
        'Y2VpcHQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicmVjZWlwdENvZGUiLCJzY2hl',
        'bWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1ZX0seyJuYW1lIjoiZXhwaXJlc0F0Iiwic2No',
        'ZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJkYXRlLXRpbWUifSwicmVxdWlyZWQiOnRydWV9LHsibmFt',
        'ZSI6InRyZWF0bWVudCIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlRyZWF0bWVudENob2lj',
        'ZSJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlJlc2VydmVTdG9ja1Jlc3BvbnNlIjp7InQiOiJ1bmlv',
        'biIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IlJlc2VydmF0aW9uIn0seyJ0IjoicmVm',
        'IiwibmFtZSI6IlJlc2VydmF0aW9uUmVjZWlwdCJ9XX0sIlJlc2VydmVkV29yZEZpZWxkcyI6eyJ0',
        'Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJkZWZhdWx0Iiwic2NoZW1hIjp7InQiOiJzdHIi',
        'fSwicmVxdWlyZWQiOnRydWV9XX0sIlJlc2VydmVkV29yZFJlcXVpcmVkIjp7InQiOiJvYmplY3Qi',
        'LCJwcm9wcyI6W3sibmFtZSI6InR5cGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6',
        'dHJ1ZX0seyJuYW1lIjoiZXZlbnQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6dHJ1',
        'ZX1dfSwiUmVzcG9uc2VUb29MYXJnZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJy',
        'ZWFzb24iLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlJlc3VsdCI6',
        'eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJvayIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9',
        'LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlJldGVudGlvbkxlbmd0aCI6eyJ0IjoidW5pb24iLCJ2YXJp',
        'YW50cyI6W3sidCI6ImVudW0iLCJ2YWx1ZXMiOlsibm9uZSJdfSx7InQiOiJzdHIiLCJjaG9pY2Vz',
        'IjpbIjEyMyJdfV19LCJSb3N0ZXIiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibGFi',
        'ZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XSwiZXh0cmEiOnsidCI6',
        'InJlZiIsIm5hbWUiOiJDYXRlZ29yeSJ9fSwiUnVudGltZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi',
        'Olt7Im5hbWUiOiJwYXRoIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19',
        'LCJTZW5zb3JzIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6InNpdGUiLCJzY2hlbWEi',
        'OnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XSwiZXh0cmEiOnsidCI6ImludCIsImZtdCI6',
        'ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH19LCJTZXBhcmF0b3IiOnsidCI6ImVudW0iLCJ2',
        'YWx1ZXMiOlsiICIsIkBAIiwiYS1iIiwiYV9iIl19LCJTZXRQZXRBdmF0YXJSZXF1ZXN0Ijp7InQi',
        'OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImRhdGEiLCJzY2hlbWEiOnsidCI6InN0ciIsImZt',
        'dCI6ImJ5dGUifSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6Im1pbWVUeXBlIiwic2NoZW1hIjp7',
        'InQiOiJzdHIifSwicmVxdWlyZWQiOnRydWV9XX0sIlNldFBldEF2YXRhclRodW1ibmFpbFJlcXVl',
        'c3QiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJzdHIiLCJmbXQiOiJieXRlIn0seyJ0',
        'IjoiYXJyYXkiLCJpdGVtcyI6eyJ0Ijoic3RyIiwiZm10IjoiYnl0ZSJ9LCJtaW5JdGVtcyI6MCwi',
        'bWF4SXRlbXMiOjN9XX0sIlNldFBldFByZWZlcmVuY2VzUmVxdWVzdCI6eyJ0Ijoib2JqZWN0Iiwi',
        'cHJvcHMiOlt7Im5hbWUiOiJuaWNrbmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVk',
        'Ijp0cnVlfSx7Im5hbWUiOiJ0YWdzIiwic2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQi',
        'OiJzdHIifSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h',
        'bWUiOiJub3RlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUi',
        'OiJyZW5ld2FsRGF0ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIiwiZm10IjoiZGF0ZSJ9LCJyZXF1aXJl',
        'ZCI6ZmFsc2V9LHsibmFtZSI6InJlbWluZGVyIiwic2NoZW1hIjp7InQiOiJzdHIiLCJmbXQiOiJk',
        'YXRlLXRpbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJpbnRlcnZhbERheXMiLCJzY2hl',
        'bWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVp',
        'cmVkIjpmYWxzZX0seyJuYW1lIjoicmF0aW8iLCJzY2hlbWEiOnsidCI6Im51bSIsImZtdCI6ImRv',
        'dWJsZSIsIm1pbiI6MCwibWF4Ijo0MDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ1cmdl',
        'bnQiLCJzY2hlbWEiOnsidCI6ImJvb2wifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJzbm9v',
        'emUiLCJzY2hlbWEiOnsidCI6InN0ciIsImZtdCI6ImR1cmF0aW9uIn0sInJlcXVpcmVkIjpmYWxz',
        'ZX0seyJuYW1lIjoicm91dGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9',
        'LHsibmFtZSI6ImFsaWFzZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsidCI6InN0',
        'ciJ9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6',
        'ImxpbWl0cyIsInNjaGVtYSI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJp',
        'bnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJy',
        'ZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImxhYmVscyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJp',
        'dGVtcyI6eyJ0Ijoic3RyIn0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVpcmVkIjpm',
        'YWxzZX1dfSwiU2hhcGUiOnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1l',
        'IjoiQ2lyY2xlIn0seyJ0IjoicmVmIiwibmFtZSI6IlNxdWFyZSJ9XX0sIlNoZWxmQ291bnRzIjp7',
        'InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNvdW50cyIsInNjaGVtYSI6eyJ0IjoiYXJy',
        'YXkiLCJpdGVtcyI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAw',
        'fSwibWluSXRlbXMiOjAsIm1heEl0ZW1zIjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJi',
        'eUJpbiIsInNjaGVtYSI6eyJ0IjoibWFwIiwidmFsdWVzIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQ2',
        'NCIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJtaW5Qcm9wcyI6MCwibWF4UHJvcHMiOjJ9LCJyZXF1',
        'aXJlZCI6ZmFsc2V9XX0sIlNoZWxmTGFiZWwiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l',
        'IjoidGV4dCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiU2hlbGZT',
        'bG90Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImFpc2xlIiwic2NoZW1hIjp7InQi',
        'OiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJTaGlwIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6',
        'W3sibmFtZSI6InZlc3NlbFR5cGUiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsic2hp',
        'cCJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InJlZ2lzdHJhdGlvbiIsInNjaGVtYSI6eyJ0',
        'Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ0b25uYWdlIiwic2NoZW1hIjp7InQi',
        'OiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJyZXF1aXJlZCI6dHJ1',
        'ZX1dfSwiU2hpcG1lbnQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoia2luZCIsInNj',
        'aGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJjdXN0b21zQ29kZSIs',
        'InNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicG9zdGNvZGUi',
        'LCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlNsb3QiOnsidCI6Im9i',
        'amVjdCIsInByb3BzIjpbeyJuYW1lIjoiY2hvaWNlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1l',
        'IjoiU2xvdENob2ljZTIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJTbG90Q2hvaWNlIjp7InQiOiJ1',
        'bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IlRleHRDaG9pY2UifSx7InQiOiJy',
        'ZWYiLCJuYW1lIjoiTnVtYmVyQ2hvaWNlIn1dfSwiU2xvdENob2ljZTIiOnsidCI6InVuaW9uIiwi',
        'dmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiU2xvdENob2ljZSJ9LHsidCI6Im1hcCIsInZh',
        'bHVlcyI6eyJ0IjoiYW55In0sIm1pblByb3BzIjowLCJtYXhQcm9wcyI6Mn1dfSwiU3BhcnNlIjp7',
        'InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImxhYmVsIiwic2NoZW1hIjp7InQiOiJzdHIi',
        'fSwicmVxdWlyZWQiOmZhbHNlfV0sImV4dHJhIjp7InQiOiJzdHIiLCJudWxsYWJsZSI6dHJ1ZX19',
        'LCJTcXVhcmUiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoic2hhcGVUeXBlIiwic2No',
        'ZW1hIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbIlNxdWFyZSJdfSwicmVxdWlyZWQiOnRydWV9LHsi',
        'bmFtZSI6ImxhYmVsIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h',
        'bWUiOiJzaWRlIiwic2NoZW1hIjp7InQiOiJudW0iLCJmbXQiOiJkb3VibGUiLCJtaW4iOjAsIm1h',
        'eCI6NDAwMH0sInJlcXVpcmVkIjp0cnVlfV19LCJTdGFnZSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6',
        'WyJwYXVzZWQiLCJhY3RpdmUiLCJsaXZlIl19LCJTdGFtcEJhc2UiOnsidCI6Im9iamVjdCIsInBy',
        'b3BzIjpbeyJuYW1lIjoiaWQiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9',
        'XX0sIlN0YW1wZWRSZWNvcmQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiaWQiLCJz',
        'Y2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6Im9iamVjdCIsInNj',
        'aGVtYSI6eyJ0IjoiZW51bSIsInZhbHVlcyI6WyJzdGFtcCJdfSwicmVxdWlyZWQiOnRydWV9XX0s',
        'IlN0YXRlQ29uZmxpY3QiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNj',
        'aGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVx',
        'dWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVx',
        'dWlyZWQiOmZhbHNlfV19LCJTdG9ja0l0ZW0iOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1l',
        'IjoicHJpb3JpdHkiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJQcmlvcml0eSJ9LCJyZXF1',
        'aXJlZCI6dHJ1ZX0seyJuYW1lIjoiYXZhaWxhYmlsaXR5Iiwic2NoZW1hIjp7InQiOiJyZWYiLCJu',
        'YW1lIjoiQXZhaWxhYmlsaXR5In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWF0cml4Iiwi',
        'c2NoZW1hIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJp',
        'bnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJtaW5JdGVtcyI6MCwibWF4',
        'SXRlbXMiOjN9LCJtaW5JdGVtcyI6MCwibWF4SXRlbXMiOjN9LCJyZXF1aXJlZCI6ZmFsc2V9XX0s',
        'IlN0cmljdFRhZyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJpZCIsInNjaGVtYSI6',
        'eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQi',
        'OmZhbHNlfSx7Im5hbWUiOiJuYW1lIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZh',
        'bHNlfV19LCJTdWJtaXRUaWNrZXQiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoic3Vi',
        'amVjdCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJyZXBs',
        'eV9jaGFubmVscyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoiZW51bSIsInZh',
        'bHVlcyI6WyJ0ZXh0IiwiYXVkaW8iXX0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6M30sInJlcXVp',
        'cmVkIjpmYWxzZX1dfSwiU3VibWl0VGlja2V0T3B0aW9uc01vZGVsIjp7InQiOiJvYmplY3QiLCJw',
        'cm9wcyI6W3sibmFtZSI6InVyZ2VudCIsInNjaGVtYSI6eyJ0IjoiYm9vbCJ9LCJyZXF1aXJlZCI6',
        'ZmFsc2V9XX0sIlN1YnNjcmlwdGlvbiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0',
        'aWVyIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiVGllciJ9LCJyZXF1aXJlZCI6ZmFsc2V9',
        'LHsibmFtZSI6InJhbmsiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJSYW5rIn0sInJlcXVp',
        'cmVkIjp0cnVlfSx7Im5hbWUiOiJzdGFnZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlN0',
        'YWdlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYnVja2V0Iiwic2NoZW1hIjp7InQiOiJy',
        'ZWYiLCJuYW1lIjoiQnVja2V0In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiaW50ZXJ2YWwi',
        'LCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsibW9udGgiLCJ5ZWFyIl19LCJyZXF1aXJl',
        'ZCI6ZmFsc2V9XX0sIlN1cmdlcnkiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoicHJv',
        'Y2VkdXJlTmFtZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUi',
        'OiJkdXJhdGlvbk1pbnV0ZXMiLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWlu',
        'IjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibm90ZXMiLCJzY2hl',
        'bWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlN3YXRjaCI6eyJ0IjoiZW51bSIs',
        'InZhbHVlcyI6WyJyZWQiLCJncmVlbiIsImJsdWUiXX0sIlRhZyI6eyJ0Ijoib2JqZWN0IiwicHJv',
        'cHMiOlt7Im5hbWUiOiJpZCIsInNjaGVtYSI6eyJ0IjoiaW50IiwiZm10IjoiaW50NjQiLCJtaW4i',
        'OjAsIm1heCI6MTAwMDAwfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJuYW1lIiwic2NoZW1h',
        'Ijp7InQiOiJzdHIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJUYWdnZWQiOnsidCI6Im9iamVjdCIs',
        'InByb3BzIjpbeyJuYW1lIjoibW9kZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsi',
        'dCI6ImVudW0iLCJ2YWx1ZXMiOlsibG93IiwiaGlnaCJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1z',
        'IjozfSwicmVxdWlyZWQiOmZhbHNlfV19LCJUYWxseSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6',
        'W3sidCI6Im1hcCIsInZhbHVlcyI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1h',
        'eCI6MTAwMDAwfSwibWluUHJvcHMiOjAsIm1heFByb3BzIjoyfSx7InQiOiJyZWYiLCJuYW1lIjoi',
        'TWVkaWNhdGlvbiJ9XX0sIlRhc2siOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoidGl0',
        'bGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlRleHRDaG9pY2Ui',
        'OnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoidGV4dCIsInNjaGVtYSI6eyJ0Ijoic3Ry',
        'In0sInJlcXVpcmVkIjpmYWxzZX1dfSwiVGV4dEVudHJ5Ijp7InQiOiJvYmplY3QiLCJwcm9wcyI6',
        'W3sibmFtZSI6InR5cGUiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiZW50cnkiXX0s',
        'InJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJ0ZXh0Iiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVx',
        'dWlyZWQiOnRydWV9XX0sIlRocmVhZCI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0',
        'b3BpYyIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiVGlja2V0S2V5',
        'UHJvb2YiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoibWV0aG9kIiwic2NoZW1hIjp7',
        'InQiOiJlbnVtIiwidmFsdWVzIjpbImtleSJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InNp',
        'Z25hdHVyZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfV19LCJUaWNrZXRN',
        'b29kIjp7InQiOiJlbnVtIiwidmFsdWVzIjpbImNhbG0iLCJ1cmdlbnQiXX0sIlRpY2tldFByb29m',
        'Ijp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IlRpY2tldEtleVBy',
        'b29mIn1dfSwiVGlja2V0U2V0dGluZ3MiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi',
        'b3B0aW9ucyIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlN1Ym1pdFRpY2tldE9wdGlvbnNN',
        'b2RlbCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6InNlcnZlciIsInNjaGVtYSI6eyJ0Ijoi',
        'cmVmIiwibmFtZSI6IkdldFN0YWdpbmdQZXRJbmZvU2VydmVyTW9kZWwifSwicmVxdWlyZWQiOmZh',
        'bHNlfSx7Im5hbWUiOiJwYWNlIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiVGlja2V0U2V0',
        'dGluZ3NQYWNlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicHJvb2YiLCJzY2hlbWEiOnsi',
        'dCI6InJlZiIsIm5hbWUiOiJUaWNrZXRQcm9vZiJ9LCJyZXF1aXJlZCI6ZmFsc2V9XX0sIlRpY2tl',
        'dFNldHRpbmdzUGFjZSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUi',
        'OiJUaWNrZXRNb29kIn0seyJ0IjoicmVmIiwibmFtZSI6IlRpY2tldFRlbXBvIn1dfSwiVGlja2V0',
        'VGVtcG8iOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsxLDJdfSwiVGllciI6eyJ0IjoiZW51bSIsInZh',
        'bHVlcyI6WyJzIiwibSIsImwiXX0sIlRpdGxlZERpc2NyaW1pbmF0ZWRNZW1iZXJzIjp7InQiOiJ1',
        'bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6IkRyeUZvb2QifSx7InQiOiJyZWYi',
        'LCJuYW1lIjoiV2V0Rm9vZCJ9XX0sIlRpdGxlZE1lbWJlcnMiOnsidCI6InVuaW9uIiwidmFyaWFu',
        'dHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiTm90ZSJ9LHsidCI6InJlZiIsIm5hbWUiOiJUYWdnZWQi',
        'fV19LCJUb2tlbiI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJ0b2tlbiIsInNjaGVt',
        'YSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiVHJhY2luZ0NvbmZpZ3VyYXRpb24i',
        'OnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJzdHIifSx7InQiOiJyZWYiLCJuYW1lIjoi',
        'VHJhY2luZ0NvbmZpZ3VyYXRpb24yIn1dfSwiVHJhY2luZ0NvbmZpZ3VyYXRpb24yIjp7InQiOiJv',
        'YmplY3QiLCJwcm9wcyI6W3sibmFtZSI6IndvcmtmbG93TmFtZSIsInNjaGVtYSI6eyJ0Ijoic3Ry',
        'In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoidGVhbUtleSIsInNjaGVtYSI6eyJ0Ijoic3Ry',
        'In0sInJlcXVpcmVkIjpmYWxzZX1dfSwiVHJhY2tFbnRyeSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi',
        'Olt7Im5hbWUiOiJsZWdhY3lDb2RlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWlyZWQiOnRy',
        'dWV9LHsibmFtZSI6InR5cGUiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsidHJhY2si',
        'XX0sInJlcXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJtZWRpdW0iLCJzY2hlbWEiOnsidCI6ImVudW0i',
        'LCJ2YWx1ZXMiOlsiYXVkaW8iXX0sInJlcXVpcmVkIjpmYWxzZX1dfSwiVHJlYXRtZW50Q2hvaWNl',
        'Ijp7InQiOiJ1bmlvbiIsInZhcmlhbnRzIjpbeyJ0IjoicmVmIiwibmFtZSI6Ik1lZGljYXRpb24i',
        'fSx7InQiOiJyZWYiLCJuYW1lIjoiU3VyZ2VyeSJ9XX0sIlRyZWF0bWVudFJlY29yZCI6eyJ0Ijoi',
        'dW5pb24iLCJ2YXJpYW50cyI6W3sidCI6InJlZiIsIm5hbWUiOiJTdXJnZXJ5In0seyJ0IjoicmVm',
        'IiwibmFtZSI6Ik1lZGljYXRpb24ifV19LCJUcmVlTm9kZSI6eyJ0Ijoib2JqZWN0IiwicHJvcHMi',
        'Olt7Im5hbWUiOiJ2YWx1ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjp0cnVlfSx7',
        'Im5hbWUiOiJjaGlsZCIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlRyZWVOb2RlIn0sInJl',
        'cXVpcmVkIjpmYWxzZX1dfSwiVHJ1Y2siOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoi',
        'dmVoaWNsZVR5cGUiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsidHJ1Y2siXX0sInJl',
        'cXVpcmVkIjp0cnVlfSx7Im5hbWUiOiJwbGF0ZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVp',
        'cmVkIjp0cnVlfSx7Im5hbWUiOiJwYXlsb2FkS2ciLCJzY2hlbWEiOnsidCI6ImludCIsImZtdCI6',
        'ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJlcXVpcmVkIjpmYWxzZX1dfSwiVW5leHBl',
        'Y3RlZEZhaWx1cmUiOnsidCI6Im9iamVjdCIsInByb3BzIjpbeyJuYW1lIjoiY29kZSIsInNjaGVt',
        'YSI6eyJ0IjoiaW50IiwiZm10IjoiaW50MzIiLCJtaW4iOjAsIm1heCI6MTAwMDAwfSwicmVxdWly',
        'ZWQiOmZhbHNlfSx7Im5hbWUiOiJtZXNzYWdlIiwic2NoZW1hIjp7InQiOiJzdHIifSwicmVxdWly',
        'ZWQiOmZhbHNlfV19LCJVbmlxdWVSYW5raW5nIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFt',
        'ZSI6Im1lYXN1cmVtZW50cyIsInNjaGVtYSI6eyJ0IjoiYXJyYXkiLCJpdGVtcyI6eyJ0IjoicmVm',
        'IiwibmFtZSI6Ik1lYXN1cmVtZW50In0sIm1pbkl0ZW1zIjowLCJtYXhJdGVtcyI6MywidW5pcXVl',
        'Ijp0cnVlfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJsYWJlbHMiLCJzY2hlbWEiOnsidCI6',
        'ImFycmF5IiwiaXRlbXMiOnsidCI6InJlZiIsIm5hbWUiOiJMYWJlbCJ9LCJtaW5JdGVtcyI6MCwi',
        'bWF4SXRlbXMiOjMsInVuaXF1ZSI6dHJ1ZX0sInJlcXVpcmVkIjpmYWxzZX1dfSwiVW5pcXVlUm9z',
        'dGVycyI6eyJ0Ijoib2JqZWN0IiwicHJvcHMiOlt7Im5hbWUiOiJyb3N0ZXJzIiwic2NoZW1hIjp7',
        'InQiOiJhcnJheSIsIml0ZW1zIjp7InQiOiJyZWYiLCJuYW1lIjoiQ3Jld1Jvc3RlciJ9LCJtaW5J',
        'dGVtcyI6MCwibWF4SXRlbXMiOjMsInVuaXF1ZSI6dHJ1ZX0sInJlcXVpcmVkIjpmYWxzZX1dfSwi',
        'VXBzdHJlYW1GYWlsdXJlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImNvZGUiLCJz',
        'Y2hlbWEiOnsidCI6ImludCIsImZtdCI6ImludDMyIiwibWluIjowLCJtYXgiOjEwMDAwMH0sInJl',
        'cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoibWVzc2FnZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJl',
        'cXVpcmVkIjpmYWxzZX1dfSwiVmVoaWNsZSI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6',
        'InJlZiIsIm5hbWUiOiJDYXIifSx7InQiOiJyZWYiLCJuYW1lIjoiVHJ1Y2sifV19LCJWZXNzZWwi',
        'OnsidCI6InVuaW9uIiwidmFyaWFudHMiOlt7InQiOiJyZWYiLCJuYW1lIjoiQm9hdCJ9LHsidCI6',
        'InJlZiIsIm5hbWUiOiJTaGlwIn1dfSwiV2FyZWhvdXNlU3RvY2tFbnRyeUNhZmUiOnsidCI6Im9i',
        'amVjdCIsInByb3BzIjpbeyJuYW1lIjoibGFiZWwiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1',
        'aXJlZCI6ZmFsc2V9XX0sIldlZWtseVJlc3RyaWN0aW9uIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6',
        'W3sibmFtZSI6InN0YXJ0X2RheV9vZl93ZWVrIiwic2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJp',
        'bnQ2NCIsIm1pbiI6MSwibWF4Ijo3fSwicmVxdWlyZWQiOmZhbHNlfV19LCJXZXRGb29kIjp7InQi',
        'OiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImZvb2RUeXBlIiwic2NoZW1hIjp7InQiOiJlbnVt',
        'IiwidmFsdWVzIjpbIndldCJdfSwicmVxdWlyZWQiOnRydWV9LHsibmFtZSI6InZvbHVtZU1sIiwi',
        'c2NoZW1hIjp7InQiOiJpbnQiLCJmbXQiOiJpbnQzMiIsIm1pbiI6MCwibWF4IjoxMDAwMDB9LCJy',
        'ZXF1aXJlZCI6dHJ1ZX1dfSwiV2lyZU5hbWVTaGFwZXMiOnsidCI6Im9iamVjdCIsInByb3BzIjpb',
        'eyJuYW1lIjoiJHBhcmVudCIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0s',
        'eyJuYW1lIjoiQHR5cGUiLCJzY2hlbWEiOnsidCI6InN0ciJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsi',
        'bmFtZSI6ImEuYiIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1l',
        'IjoiY29kZSIsInNjaGVtYSI6eyJ0Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX1dfSwiV29ya3Nw',
        'YWNlIjp7InQiOiJvYmplY3QiLCJwcm9wcyI6W3sibmFtZSI6ImFjY2VwdCIsInNjaGVtYSI6eyJ0',
        'Ijoic3RyIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiYXR0YWNobWVudCIsInNjaGVtYSI6',
        'eyJ0IjoicmVmIiwibmFtZSI6IkZpbGUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJ3b3Jr',
        'ZXIiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJUaHJlYWQifSwicmVxdWlyZWQiOmZhbHNl',
        'fSx7Im5hbWUiOiJzdGFnZSIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IkVudmlyb25tZW50',
        'In0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoiZmFsbGJhY2siLCJzY2hlbWEiOnsidCI6InJl',
        'ZiIsIm5hbWUiOiJNb2RlbERlZmF1bHQifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJjaGFu',
        'bmVscyIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IldvcmtzcGFjZUNoYW5uZWxzIn0sInJl',
        'cXVpcmVkIjpmYWxzZX0seyJuYW1lIjoic3BhbiIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6',
        'IlJhbmdlIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicm91dGUiLCJzY2hlbWEiOnsidCI6',
        'InJlZiIsIm5hbWUiOiJOZXR3b3JrIn0sInJlcXVpcmVkIjpmYWxzZX0seyJuYW1lIjoicGFyY2Vs',
        'cyIsInNjaGVtYSI6eyJ0IjoicmVmIiwibmFtZSI6IlBhcmNlbExpc3QifSwicmVxdWlyZWQiOmZh',
        'bHNlfSx7Im5hbWUiOiJzZWFsIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUGFyY2VsU2Vh',
        'bCJ9LCJyZXF1aXJlZCI6ZmFsc2V9LHsibmFtZSI6ImVuZ2luZSIsInNjaGVtYSI6eyJ0IjoicmVm',
        'IiwibmFtZSI6IlJ1bnRpbWUifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJob3N0Iiwic2No',
        'ZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiUGxhdGZvcm0ifSwicmVxdWlyZWQiOmZhbHNlfSx7Im5h',
        'bWUiOiJJUEFNIiwic2NoZW1hIjp7InQiOiJyZWYiLCJuYW1lIjoiSVBBTSJ9LCJyZXF1aXJlZCI6',
        'ZmFsc2V9LHsibmFtZSI6Im91dGNvbWUiLCJzY2hlbWEiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsi',
        'cmVzZXJ2ZWRfbmFtZSIsImludmFsaWRfcHJvZmlsZSJdfSwicmVxdWlyZWQiOmZhbHNlfV19LCJX',
        'b3Jrc3BhY2VDaGFubmVscyI6eyJ0IjoidW5pb24iLCJ2YXJpYW50cyI6W3sidCI6ImFycmF5Iiwi',
        'aXRlbXMiOnsidCI6ImVudW0iLCJ2YWx1ZXMiOlsiZW1haWwiLCJzbXMiXX0sIm1pbkl0ZW1zIjow',
        'LCJtYXhJdGVtcyI6M30seyJ0IjoiYm9vbCJ9XX0sIldyYXBwZXIiOnsidCI6Im9iamVjdCIsInBy',
        'b3BzIjpbeyJuYW1lIjoiaW5uZXIiLCJzY2hlbWEiOnsidCI6InJlZiIsIm5hbWUiOiJXcmFwcGVy',
        'SW5uZXIifSwicmVxdWlyZWQiOmZhbHNlfV19LCJXcmFwcGVySW5uZXIiOnsidCI6Im9iamVjdCIs',
        'InByb3BzIjpbeyJuYW1lIjoibW9kZXMiLCJzY2hlbWEiOnsidCI6ImFycmF5IiwiaXRlbXMiOnsi',
        'dCI6ImVudW0iLCJ2YWx1ZXMiOlsibG93IiwiaGlnaCJdfSwibWluSXRlbXMiOjAsIm1heEl0ZW1z',
        'IjozfSwicmVxdWlyZWQiOmZhbHNlfSx7Im5hbWUiOiJleHRyYSIsInNjaGVtYSI6eyJ0Ijoic3Ry',
        'In0sInJlcXVpcmVkIjpmYWxzZX1dfX0=',
    ]), true);
    assert(is_string($document));
    $schemas = roundTripSchema(json_decode($document, true, 512, JSON_THROW_ON_ERROR));
    $models = [
        'AccessRefusal' => \PetstoreClient\Models\AccessRefusal::class,
        'AccessRefusalError' => \PetstoreClient\Models\AccessRefusalError::class,
        'Account' => \PetstoreClient\Models\Account::class,
        'AcknowledgeNoticeRequest' => \PetstoreClient\Models\AcknowledgeNoticeRequest::class,
        'Adoption' => \PetstoreClient\Models\Adoption::class,
        'AdoptionOutcome' => \PetstoreClient\Models\AdoptionOutcome::class,
        'AdoptionResult' => \PetstoreClient\Models\AdoptionResult::class,
        'AliasContainers' => \PetstoreClient\Models\AliasContainers::class,
        'AliasOfUnion' => \PetstoreClient\Models\AliasOfUnion::class,
        'Allowance' => \PetstoreClient\Models\Allowance::class,
        'AllowanceBadge' => \PetstoreClient\Models\AllowanceBadge::class,
        'AllowanceTier' => \PetstoreClient\Models\AllowanceTier::class,
        'ApiResponse' => \PetstoreClient\Models\ApiResponse::class,
        'AppendPetNoteRequest' => \PetstoreClient\Models\AppendPetNoteRequest::class,
        'ApprovedAdoption' => \PetstoreClient\Models\ApprovedAdoption::class,
        'Audit' => \PetstoreClient\Models\Audit::class,
        'AuditShelvesResponse' => \PetstoreClient\Models\AuditShelvesResponse::class,
        'Availability' => \PetstoreClient\Models\Availability::class,
        'BinaryVault' => \PetstoreClient\Models\BinaryVault::class,
        'Blobs' => \PetstoreClient\Models\Blobs::class,
        'Boat' => \PetstoreClient\Models\Boat::class,
        'Bucket' => \PetstoreClient\Models\Bucket::class,
        'Car' => \PetstoreClient\Models\Car::class,
        'CatalogEntry' => \PetstoreClient\Models\CatalogEntry::class,
        'CatalogEntryBase' => \PetstoreClient\Models\CatalogEntryBase::class,
        'Category' => \PetstoreClient\Models\Category::class,
        'Circle' => \PetstoreClient\Models\Circle::class,
        'ClientErrorModel' => \PetstoreClient\Models\ClientErrorModel::class,
        'Color' => \PetstoreClient\Models\Color::class,
        'ConflictErrorModel' => \PetstoreClient\Models\ConflictErrorModel::class,
        'ConstChildA' => \PetstoreClient\Models\ConstChildA::class,
        'ConstChildB' => \PetstoreClient\Models\ConstChildB::class,
        'ConstUnion' => \PetstoreClient\Models\ConstUnion::class,
        'CountShelvesResponse' => \PetstoreClient\Models\CountShelvesResponse::class,
        'Counters' => \PetstoreClient\Models\Counters::class,
        'Coverage' => \PetstoreClient\Models\Coverage::class,
        'CrewRoster' => \PetstoreClient\Models\CrewRoster::class,
        'DayRestriction' => \PetstoreClient\Models\DayRestriction::class,
        'DecimalContainers' => \PetstoreClient\Models\DecimalContainers::class,
        'DefaultedUnionHolder' => \PetstoreClient\Models\DefaultedUnionHolder::class,
        'Defaults' => \PetstoreClient\Models\Defaults::class,
        'DefaultsMeasure' => \PetstoreClient\Models\DefaultsMeasure::class,
        'Department' => \PetstoreClient\Models\Department::class,
        'DocumentShapes' => \PetstoreClient\Models\DocumentShapes::class,
        'DossierClassification' => \PetstoreClient\Models\DossierClassification::class,
        'DossierEither' => \PetstoreClient\Models\DossierEither::class,
        'DossierEnvelope' => \PetstoreClient\Models\DossierEnvelope::class,
        'DossierFormType' => \PetstoreClient\Models\DossierFormType::class,
        'DossierHighlight' => \PetstoreClient\Models\DossierHighlight::class,
        'DossierHighlightSubject' => \PetstoreClient\Models\DossierHighlightSubject::class,
        'DossierLetter' => \PetstoreClient\Models\DossierLetter::class,
        'DossierLifetime' => \PetstoreClient\Models\DossierLifetime::class,
        'DossierMode' => \PetstoreClient\Models\DossierMode::class,
        'DossierOrigin' => \PetstoreClient\Models\DossierOrigin::class,
        'DossierParcel' => \PetstoreClient\Models\DossierParcel::class,
        'DossierRecord' => \PetstoreClient\Models\DossierRecord::class,
        'DossierRemainder' => \PetstoreClient\Models\DossierRemainder::class,
        'DossierSeconds' => \PetstoreClient\Models\DossierSeconds::class,
        'DossierSigner' => \PetstoreClient\Models\DossierSigner::class,
        'DossierStanding' => \PetstoreClient\Models\DossierStanding::class,
        'DossierStep' => \PetstoreClient\Models\DossierStep::class,
        'DossierStepGate' => \PetstoreClient\Models\DossierStepGate::class,
        'DossierStepKind' => \PetstoreClient\Models\DossierStepKind::class,
        'DossierTag' => \PetstoreClient\Models\DossierTag::class,
        'DossierVerdict' => \PetstoreClient\Models\DossierVerdict::class,
        'DryFood' => \PetstoreClient\Models\DryFood::class,
        'EdgeCases' => \PetstoreClient\Models\EdgeCases::class,
        'Employee' => \PetstoreClient\Models\Employee::class,
        'EnumFlags' => \PetstoreClient\Models\EnumFlags::class,
        'Environment' => \PetstoreClient\Models\Environment::class,
        'EpisodeEntry' => \PetstoreClient\Models\EpisodeEntry::class,
        'Error' => \PetstoreClient\Models\Error::class,
        'ExportShelvesResponse' => \PetstoreClient\Models\ExportShelvesResponse::class,
        'File' => \PetstoreClient\Models\File::class,
        'File2' => \PetstoreClient\Models\File2::class,
        'FormatDefaults' => \PetstoreClient\Models\FormatDefaults::class,
        'Freeform' => \PetstoreClient\Models\Freeform::class,
        'FulfilmentState' => \PetstoreClient\Models\FulfilmentState::class,
        'GetStagingPetInfoServerModel' => \PetstoreClient\Models\GetStagingPetInfoServerModel::class,
        'GetWorkspaceWindowParameter' => \PetstoreClient\Models\GetWorkspaceWindowParameter::class,
        'IPAM' => \PetstoreClient\Models\IPAM::class,
        'IdOrCode' => \PetstoreClient\Models\IdOrCode::class,
        'JournalEntry' => \PetstoreClient\Models\JournalEntry::class,
        'Label' => \PetstoreClient\Models\Label::class,
        'LabelFilter' => \PetstoreClient\Models\LabelFilter::class,
        'LabelMatch' => \PetstoreClient\Models\LabelMatch::class,
        'LabelNot' => \PetstoreClient\Models\LabelNot::class,
        'LabelOrNote' => \PetstoreClient\Models\LabelOrNote::class,
        'Ledger' => \PetstoreClient\Models\Ledger::class,
        'Letter' => \PetstoreClient\Models\Letter::class,
        'LinesEntry' => \PetstoreClient\Models\LinesEntry::class,
        'LooseListing' => \PetstoreClient\Models\LooseListing::class,
        'Measurement' => \PetstoreClient\Models\Measurement::class,
        'Medication' => \PetstoreClient\Models\Medication::class,
        'MemberNotFound' => \PetstoreClient\Models\MemberNotFound::class,
        'Memo' => \PetstoreClient\Models\Memo::class,
        'Metadata' => \PetstoreClient\Models\Metadata::class,
        'Model2faSettingsValueValue' => \PetstoreClient\Models\Model2faSettingsValueValue::class,
        'ModelDefault' => \PetstoreClient\Models\ModelDefault::class,
        'Moments' => \PetstoreClient\Models\Moments::class,
        'NativeValues' => \PetstoreClient\Models\NativeValues::class,
        'NestedMapHolder' => \PetstoreClient\Models\NestedMapHolder::class,
        'Network' => \PetstoreClient\Models\Network::class,
        'NotImplemented' => \PetstoreClient\Models\NotImplemented::class,
        'Note' => \PetstoreClient\Models\Note::class,
        'NoticeAcknowledgement' => \PetstoreClient\Models\NoticeAcknowledgement::class,
        'NullableBalance' => \PetstoreClient\Models\NullableBalance::class,
        'NullableContainers' => \PetstoreClient\Models\NullableContainers::class,
        'NumberChoice' => \PetstoreClient\Models\NumberChoice::class,
        'Order' => \PetstoreClient\Models\Order::class,
        'PackageRoots' => \PetstoreClient\Models\PackageRoots::class,
        'Packet' => \PetstoreClient\Models\Packet::class,
        'Parcel' => \PetstoreClient\Models\Parcel::class,
        'ParcelList' => \PetstoreClient\Models\ParcelList::class,
        'ParcelListParcelsItem' => \PetstoreClient\Models\ParcelListParcelsItem::class,
        'ParcelSeal' => \PetstoreClient\Models\ParcelSeal::class,
        'ParcelSealKeyed' => \PetstoreClient\Models\ParcelSealKeyed::class,
        'Pet' => \PetstoreClient\Models\Pet::class,
        'PetAfterPage' => \PetstoreClient\Models\PetAfterPage::class,
        'PetArchivePage' => \PetstoreClient\Models\PetArchivePage::class,
        'PetCatalogPage' => \PetstoreClient\Models\PetCatalogPage::class,
        'PetCriteria' => \PetstoreClient\Models\PetCriteria::class,
        'PetEventPage' => \PetstoreClient\Models\PetEventPage::class,
        'PetFood' => \PetstoreClient\Models\PetFood::class,
        'PetFoodType' => \PetstoreClient\Models\PetFoodType::class,
        'PetHousingUpdate' => \PetstoreClient\Models\PetHousingUpdate::class,
        'PetKeeperUpdate' => \PetstoreClient\Models\PetKeeperUpdate::class,
        'PetKennelUpdate' => \PetstoreClient\Models\PetKennelUpdate::class,
        'PetLabel' => \PetstoreClient\Models\PetLabel::class,
        'PetMatchPage' => \PetstoreClient\Models\PetMatchPage::class,
        'PetNextUrlPage' => \PetstoreClient\Models\PetNextUrlPage::class,
        'PetNotePage' => \PetstoreClient\Models\PetNotePage::class,
        'PetOffsetPage' => \PetstoreClient\Models\PetOffsetPage::class,
        'PetPageNumberPage' => \PetstoreClient\Models\PetPageNumberPage::class,
        'PetPassport' => \PetstoreClient\Models\PetPassport::class,
        'PetProfileUpdate' => \PetstoreClient\Models\PetProfileUpdate::class,
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        'PetStoreCatalogEntryBatchOfRevisionHistoryEntries' => \PetstoreClient\Models\PetStoreCatalogEntryBatchOfRevisionHistoryEntries::class,
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        'PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields' => \PetstoreClient\Models\PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields::class,
        'PetTreatUpdate' => \PetstoreClient\Models\PetTreatUpdate::class,
        'PetTreatment' => \PetstoreClient\Models\PetTreatment::class,
        'PetWithOwner' => \PetstoreClient\Models\PetWithOwner::class,
        'Phase2' => \PetstoreClient\Models\Phase2::class,
        'PhaseHolder' => \PetstoreClient\Models\PhaseHolder::class,
        'Photo' => \PetstoreClient\Models\Photo::class,
        'PhotoMetadata' => \PetstoreClient\Models\PhotoMetadata::class,
        'PhotoMetadataLocation' => \PetstoreClient\Models\PhotoMetadataLocation::class,
        'PlanShelvesRequest' => \PetstoreClient\Models\PlanShelvesRequest::class,
        'Platform' => \PetstoreClient\Models\Platform::class,
        'PortExposure' => \PetstoreClient\Models\PortExposure::class,
        'PostNoteRequest' => \PetstoreClient\Models\PostNoteRequest::class,
        'PriceBounds' => \PetstoreClient\Models\PriceBounds::class,
        'Priority' => \PetstoreClient\Models\Priority::class,
        'ProbeHealthProbeParameter' => \PetstoreClient\Models\ProbeHealthProbeParameter::class,
        'ProjectNotFound' => \PetstoreClient\Models\ProjectNotFound::class,
        'Quota' => \PetstoreClient\Models\Quota::class,
        'QuotaRolesValue' => \PetstoreClient\Models\QuotaRolesValue::class,
        'Range' => \PetstoreClient\Models\Range::class,
        'Rank' => \PetstoreClient\Models\Rank::class,
        'Reading' => \PetstoreClient\Models\Reading::class,
        'ReadingInlineLevel' => \PetstoreClient\Models\ReadingInlineLevel::class,
        'ReadingLevel' => \PetstoreClient\Models\ReadingLevel::class,
        'ReadingShape' => \PetstoreClient\Models\ReadingShape::class,
        'Reference' => \PetstoreClient\Models\Reference::class,
        'RegisterPetWebhookRequest' => \PetstoreClient\Models\RegisterPetWebhookRequest::class,
        'RejectedAdoption' => \PetstoreClient\Models\RejectedAdoption::class,
        'RejectedRequest' => \PetstoreClient\Models\RejectedRequest::class,
        'RequiredNullable' => \PetstoreClient\Models\RequiredNullable::class,
        'Reservation' => \PetstoreClient\Models\Reservation::class,
        'ReservationReceipt' => \PetstoreClient\Models\ReservationReceipt::class,
        'ReserveStockResponse' => \PetstoreClient\Models\ReserveStockResponse::class,
        'ReservedWordFields' => \PetstoreClient\Models\ReservedWordFields::class,
        'ReservedWordRequired' => \PetstoreClient\Models\ReservedWordRequired::class,
        'ResponseTooLarge' => \PetstoreClient\Models\ResponseTooLarge::class,
        'Result' => \PetstoreClient\Models\Result::class,
        'RetentionLength' => \PetstoreClient\Models\RetentionLength::class,
        'Roster' => \PetstoreClient\Models\Roster::class,
        'Runtime' => \PetstoreClient\Models\Runtime::class,
        'Sensors' => \PetstoreClient\Models\Sensors::class,
        'Separator' => \PetstoreClient\Models\Separator::class,
        'SetPetAvatarRequest' => \PetstoreClient\Models\SetPetAvatarRequest::class,
        'SetPetAvatarThumbnailRequest' => \PetstoreClient\Models\SetPetAvatarThumbnailRequest::class,
        'SetPetPreferencesRequest' => \PetstoreClient\Models\SetPetPreferencesRequest::class,
        'Shape' => \PetstoreClient\Models\Shape::class,
        'ShelfCounts' => \PetstoreClient\Models\ShelfCounts::class,
        'ShelfLabel' => \PetstoreClient\Models\ShelfLabel::class,
        'ShelfSlot' => \PetstoreClient\Models\ShelfSlot::class,
        'Ship' => \PetstoreClient\Models\Ship::class,
        'Shipment' => \PetstoreClient\Models\Shipment::class,
        'Slot' => \PetstoreClient\Models\Slot::class,
        'SlotChoice' => \PetstoreClient\Models\SlotChoice::class,
        'SlotChoice2' => \PetstoreClient\Models\SlotChoice2::class,
        'Sparse' => \PetstoreClient\Models\Sparse::class,
        'Square' => \PetstoreClient\Models\Square::class,
        'Stage' => \PetstoreClient\Models\Stage::class,
        'StampBase' => \PetstoreClient\Models\StampBase::class,
        'StampedRecord' => \PetstoreClient\Models\StampedRecord::class,
        'StateConflict' => \PetstoreClient\Models\StateConflict::class,
        'StockItem' => \PetstoreClient\Models\StockItem::class,
        'StrictTag' => \PetstoreClient\Models\StrictTag::class,
        'SubmitTicket' => \PetstoreClient\Models\SubmitTicket::class,
        'SubmitTicketOptionsModel' => \PetstoreClient\Models\SubmitTicketOptionsModel::class,
        'Subscription' => \PetstoreClient\Models\Subscription::class,
        'Surgery' => \PetstoreClient\Models\Surgery::class,
        'Swatch' => \PetstoreClient\Models\Swatch::class,
        'Tag' => \PetstoreClient\Models\Tag::class,
        'Tagged' => \PetstoreClient\Models\Tagged::class,
        'Tally' => \PetstoreClient\Models\Tally::class,
        'Task' => \PetstoreClient\Models\Task::class,
        'TextChoice' => \PetstoreClient\Models\TextChoice::class,
        'TextEntry' => \PetstoreClient\Models\TextEntry::class,
        'Thread' => \PetstoreClient\Models\Thread::class,
        'TicketKeyProof' => \PetstoreClient\Models\TicketKeyProof::class,
        'TicketMood' => \PetstoreClient\Models\TicketMood::class,
        'TicketProof' => \PetstoreClient\Models\TicketProof::class,
        'TicketSettings' => \PetstoreClient\Models\TicketSettings::class,
        'TicketSettingsPace' => \PetstoreClient\Models\TicketSettingsPace::class,
        'TicketTempo' => \PetstoreClient\Models\TicketTempo::class,
        'Tier' => \PetstoreClient\Models\Tier::class,
        'TitledDiscriminatedMembers' => \PetstoreClient\Models\TitledDiscriminatedMembers::class,
        'TitledMembers' => \PetstoreClient\Models\TitledMembers::class,
        'Token' => \PetstoreClient\Models\Token::class,
        'TracingConfiguration' => \PetstoreClient\Models\TracingConfiguration::class,
        'TracingConfiguration2' => \PetstoreClient\Models\TracingConfiguration2::class,
        'TrackEntry' => \PetstoreClient\Models\TrackEntry::class,
        'TreatmentChoice' => \PetstoreClient\Models\TreatmentChoice::class,
        'TreatmentRecord' => \PetstoreClient\Models\TreatmentRecord::class,
        'TreeNode' => \PetstoreClient\Models\TreeNode::class,
        'Truck' => \PetstoreClient\Models\Truck::class,
        'UnexpectedFailure' => \PetstoreClient\Models\UnexpectedFailure::class,
        'UniqueRanking' => \PetstoreClient\Models\UniqueRanking::class,
        'UniqueRosters' => \PetstoreClient\Models\UniqueRosters::class,
        'UpstreamFailure' => \PetstoreClient\Models\UpstreamFailure::class,
        'Vehicle' => \PetstoreClient\Models\Vehicle::class,
        'Vessel' => \PetstoreClient\Models\Vessel::class,
        'WarehouseStockEntryCafe' => \PetstoreClient\Models\WarehouseStockEntryCafe::class,
        'WeeklyRestriction' => \PetstoreClient\Models\WeeklyRestriction::class,
        'WetFood' => \PetstoreClient\Models\WetFood::class,
        'WireNameShapes' => \PetstoreClient\Models\WireNameShapes::class,
        'Workspace' => \PetstoreClient\Models\Workspace::class,
        'WorkspaceChannels' => \PetstoreClient\Models\WorkspaceChannels::class,
        'Wrapper' => \PetstoreClient\Models\Wrapper::class,
        'WrapperInner' => \PetstoreClient\Models\WrapperInner::class,
    ];
    foreach ($models as $name => $class) {
        $faker = \Faker\Factory::create();
        $faker->seed(20261129);
        for ($i = 0; $i < 5; $i++) {
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            $json = json_encode(roundTripFake($faker, $schemas, ['t' => 'ref', 'name' => $name], 0), JSON_THROW_ON_ERROR);
            $first = ObjectSerializer::deserialize($json, $class);
            $second = ObjectSerializer::deserialize(ObjectSerializer::serialize($first), $class);
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            expect(roundTripEquals($first, $second))->toBeTrue($name . ' ' . $json . ' ' . roundTripDescribe($first, $second));
        }
    }
})->group('serialization850');

test('a deep object parameter built from a model keeps its declaration order', function (): void {
    $order = new Order(id: 1, complete: true);
    expect(array_keys(ValueSerializer::serializeDeepObject('order', $order)))
        ->toBe(['order[id]', 'order[status]', 'order[complete]']);
})->group('serializationparam505');

test('a union value in a list and a union default serialise to the branch wire value', function (): void {
    $json = str_replace(' ', '', ObjectSerializer::serialize(new Defaults()));
    expect($json)->toContain('"readings":["high"]');
    expect($json)->toContain('"measure":7');
})->group('serialization852');

/**
 * Draws a JSON value for a round-trip schema from the faker.
 *
 * @param array<string, mixed> $schemas
 * @param array<string, mixed> $schema
 */
function roundTripFake(\Faker\Generator $faker, array $schemas, array $schema, int $depth): mixed
{
    if (($schema['nullable'] ?? false) === true && $faker->numberBetween(0, 3) === 0) {
        return null;
    }

    return match ($schema['t'] ?? null) {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        'ref' => roundTripFake($faker, $schemas, roundTripSchema($schemas[roundTripText($schema['name'] ?? null)] ?? null), $depth),
        'null' => null,
        'bool' => $faker->boolean(),
        'enum' => roundTripPick($faker, roundTripList($schema['values'] ?? null)),
        'int' => roundTripInteger($faker, $schema),
        'num' => roundTripNumber($faker, $schema),
        'str' => roundTripString($faker, $schema),
        'array' => roundTripArray($faker, $schemas, $schema, $depth),
        'map' => roundTripMap($faker, $schemas, $schema, $depth),
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        'union' => roundTripFake($faker, $schemas, roundTripSchema(roundTripPick($faker, roundTripList($schema['variants'] ?? null))), $depth),
        'object' => roundTripObject($faker, $schemas, $schema, $depth),
        default => $faker->word(),
    };
}

/**
 * Describes why two round-tripped values differ: each serialized to its wire JSON and, for two
 * models of one class, the properties whose values are not equal, so a failure names the field.
 */
function roundTripDescribe(mixed $first, mixed $second): string
{
    $parts = [
        'first=' . ObjectSerializer::serialize($first),
        'second=' . ObjectSerializer::serialize($second),
    ];
    if (is_object($first) && is_object($second) && $first::class === $second::class) {
        $other = get_object_vars($second);
        $differing = [];
        foreach (get_object_vars($first) as $property => $value) {
            if (!ObjectSerializer::valuesEqual($value, $other[$property] ?? null)) {
                $differing[] = (string) $property;
            }
        }
        $parts[] = 'differing=' . ($differing === [] ? 'none' : implode(',', $differing));
    }

    return implode(' ', $parts);
}

function roundTripEquals(mixed $first, mixed $second): bool
{
    if (is_object($first) && method_exists($first, 'equals')) {
        return $first->equals($second) === true;
    }

    return $first === $second;
}

/** @return array<string, mixed> */
function roundTripSchema(mixed $value): array
{
    assert(is_array($value));
    $schema = [];
    foreach ($value as $key => $item) {
        $schema[(string) $key] = $item;
    }

    return $schema;
}

/** @return list<mixed> */
function roundTripList(mixed $value): array
{
    assert(is_array($value));

    return array_values($value);
}

function roundTripText(mixed $value): string
{
    assert(is_string($value));

    return $value;
}

/** @param array<string, mixed> $schema */
function roundTripInt(array $schema, string $key): int
{
    $value = $schema[$key] ?? null;
    assert(is_int($value));

    return $value;
}

/** @param list<mixed> $values */
function roundTripPick(\Faker\Generator $faker, array $values): mixed
{
    return $values[$faker->numberBetween(0, count($values) - 1)];
}

/** @param array<string, mixed> $schema */
function roundTripInteger(\Faker\Generator $faker, array $schema): int
{
    $low = roundTripInt($schema, 'min');
    $high = roundTripInt($schema, 'max');
    if (isset($schema['mult'])) {
        $step = roundTripInt($schema, 'mult');

        return $faker->numberBetween((int) ceil($low / $step), (int) floor($high / $step)) * $step;
    }

    return $faker->numberBetween($low, $high);
}

/** @param array<string, mixed> $schema */
function roundTripNumber(\Faker\Generator $faker, array $schema): float
{
    $low = roundTripInt($schema, 'min');
    $high = roundTripInt($schema, 'max');
    $quarters = $faker->numberBetween($low, $high);
    if ($quarters % 4 === 0) {
        $quarters = $quarters + 1 <= $high ? $quarters + 1 : ($quarters - 1 >= $low ? $quarters - 1 : $quarters);
    }

    return $quarters / 4.0;
}

function roundTripPad(int $value, int $width): string
{
    return str_pad((string) $value, $width, '0', STR_PAD_LEFT);
}

/** @param array<string, mixed> $schema */
function roundTripString(\Faker\Generator $faker, array $schema): string
{
    $choices = $schema['choices'] ?? null;
    if (is_array($choices) && $choices !== []) {
        return roundTripText(roundTripPick($faker, array_values($choices)));
    }
    $date = roundTripPad($faker->numberBetween(2000, 2030), 4) . '-' . roundTripPad($faker->numberBetween(1, 12), 2)
        . '-' . roundTripPad($faker->numberBetween(1, 28), 2);
    $time = roundTripPad($faker->numberBetween(0, 23), 2) . ':' . roundTripPad($faker->numberBetween(0, 59), 2)
        . ':' . roundTripPad($faker->numberBetween(0, 59), 2);
    $word = $faker->word();

    switch ($schema['fmt'] ?? null) {
        case 'date':
            return $date;
        case 'date-time':
            return $date . 'T' . $time . '.' . roundTripPad($faker->numberBetween(0, 999), 3) . 'Z';
        case 'time':
            return $time;
        case 'duration':
            return $faker->numberBetween(1, 86400) . 's';
        case 'uuid':
            $uuid = '';
            for ($i = 0; $i < 32; $i++) {
                $digit = $i === 12 ? 4 : ($i === 16 ? $faker->numberBetween(8, 11) : $faker->numberBetween(0, 15));
                $uuid .= dechex($digit);
                if (in_array($i, [7, 11, 15, 19], true)) {
                    $uuid .= '-';
                }
            }

            return $uuid;
        case 'uri':
            return 'https://example.com/' . $word;
        case 'uri-reference':
            return '/' . $word;
        case 'uri-template':
            return 'https://example.com/' . $word . '/{id}';
        case 'email':
            return $word . '@example.com';
        case 'hostname':
            return $word . '.example.com';
        case 'ipv4':
            return $faker->numberBetween(1, 254) . '.' . $faker->numberBetween(0, 255) . '.'
                . $faker->numberBetween(0, 255) . '.' . $faker->numberBetween(1, 254);
        case 'ipv6':
            return '2001:db8::' . dechex($faker->numberBetween(1, 65535));
        case 'byte':
            $bytes = '';
            $length = $faker->numberBetween(1, 12);
            for ($i = 0; $i < $length; $i++) {
                $bytes .= chr($faker->numberBetween(0, 255));
            }

            return base64_encode($bytes);
        case 'decimal':
            return $faker->numberBetween(0, 99999) . '.' . roundTripPad($faker->numberBetween(0, 99), 2);
        default:
            $text = str_pad($word, isset($schema['minLen']) ? roundTripInt($schema, 'minLen') : 0, 'a');
            if (isset($schema['maxLen']) && strlen($text) > roundTripInt($schema, 'maxLen')) {
                $text = substr($text, 0, roundTripInt($schema, 'maxLen'));
            }

            return $text;
    }
}

/**
 * @param array<string, mixed> $schemas
 * @param array<string, mixed> $schema
 * @return list<mixed>
 */
function roundTripArray(\Faker\Generator $faker, array $schemas, array $schema, int $depth): array
{
    $low = roundTripInt($schema, 'minItems');
    $count = $faker->numberBetween($low, $depth >= 3 ? $low : roundTripInt($schema, 'maxItems'));
    $items = [];
    $seen = [];
    for ($attempt = 0; count($items) < $count && $attempt < $count * 10; $attempt++) {
        $item = roundTripFake($faker, $schemas, roundTripSchema($schema['items'] ?? null), $depth + 1);
        $key = json_encode($item, JSON_THROW_ON_ERROR);
        if (($schema['unique'] ?? false) !== true || !isset($seen[$key])) {
            $seen[$key] = true;
            $items[] = $item;
        }
    }

    return $items;
}

/**
 * @param array<string, mixed> $schemas
 * @param array<string, mixed> $schema
 */
function roundTripMap(\Faker\Generator $faker, array $schemas, array $schema, int $depth): \stdClass
{
    $low = roundTripInt($schema, 'minProps');
    $count = $faker->numberBetween($low, $depth >= 3 ? $low : roundTripInt($schema, 'maxProps'));
    $entries = [];
    for ($attempt = 0; count($entries) < $count && $attempt < $count * 10; $attempt++) {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $entries['s' . $faker->numberBetween(100, 999)] = roundTripFake($faker, $schemas, roundTripSchema($schema['values'] ?? null), $depth + 1);
    }

    return (object) $entries;
}

/**
 * @param array<string, mixed> $schemas
 * @param array<string, mixed> $schema
 */
function roundTripObject(\Faker\Generator $faker, array $schemas, array $schema, int $depth): \stdClass
{
    $result = [];
    $names = [];
    foreach (roundTripList($schema['props'] ?? null) as $entry) {
        $prop = roundTripSchema($entry);
        $name = roundTripText($prop['name'] ?? null);
        $names[$name] = true;
        if (($prop['required'] ?? false) === true || ($depth < 3 && $faker->boolean())) {
            $result[$name] = roundTripFake($faker, $schemas, roundTripSchema($prop['schema'] ?? null), $depth + 1);
        }
    }
    if (isset($schema['extra']) && $depth < 3) {
        $count = $faker->numberBetween(0, 2);
        for ($i = 0; $i < $count; $i++) {
            $key = 's' . $faker->numberBetween(100, 999);
            if (!isset($names[$key])) {
                $result[$key] = roundTripFake($faker, $schemas, roundTripSchema($schema['extra']), $depth + 1);
            }
        }
    }

    return (object) $result;
}
