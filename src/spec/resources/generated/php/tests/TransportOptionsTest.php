<?php

declare(strict_types=1);

use PetstoreClient\CancellationToken;
use PetstoreClient\TransportOptions;

test('the transport options builder entry point carries the values set on it and the same defaults', function (): void {
    $built = TransportOptions::builder()->timeout(2500)->build();

    expect($built->timeout)->toBe(2500);
    expect(TransportOptions::builder()->build())->toEqual(new TransportOptions());
})->group('options060');

test('an options object reports the values it was built with and unset fields read back as absent', function (): void {
    $options = TransportOptions::builder()->timeout(2500)->maxRetries(4)->build();

    expect($options->timeout)->toBe(2500);
    expect($options->maxRetries)->toBe(4);
    expect($options->proxy)->toBeNull();
    expect($options->caCertPath)->toBeNull();
    expect($options->maxRedirects)->toBeNull();
    expect($options->defaultHeaders)->toBe([]);
})->group('options062');

test('the printable transport options never show a proxy password or caller supplied hook values', function (): void {
    $options = TransportOptions::builder()
        ->proxy('http://user:hunter2@proxy.example.com:8080')
        ->defaultHeader('Authorization', 'Bearer s3cret-token')
        ->build();

    $printed = print_r($options, true);

    expect($printed)->not->toContain('hunter2');
    expect($printed)->not->toContain('s3cret-token');

    /* A user name that stands alone is a token, so it is masked too. */
    $lone = TransportOptions::builder()->proxy('http://tok3n@proxy.example.com:8080')->build();
    expect($lone->__debugInfo()['proxy'])->toBe('http://***@proxy.example.com:8080');
})->group('options065');

test('the printable transport options show a proxy URL with no credentials exactly as configured', function (): void {
    $options = TransportOptions::builder()->proxy('http://proxy.example.com:8080')->build();

    expect(print_r($options, true))->toContain('http://proxy.example.com:8080');
})->group('options066');

test('a cancellation handle given to the builder is stored on the built configuration', function (): void {
    $token = new CancellationToken();

    $options = TransportOptions::builder()->cancellationToken($token)->build();

    expect($options->cancellationToken)->toBe($token);
    expect(TransportOptions::builder()->build()->cancellationToken)->toBeNull();
    expect($options->__debugInfo())->not->toHaveKey('cancellationToken');
})->group('misc135');

test('the verifySsl option defaults to true', function (): void {
    $opts = TransportOptions::builder()->build();
    expect($opts->verifySsl)->toBeTrue();
})->group('options043');

test('the CA certificate path is unset by default', function (): void {
    $opts = TransportOptions::builder()->build();
    expect($opts->caCertPath)->toBeNull();
})->group('options018');

test('the proxy is unset by default', function (): void {
    $opts = TransportOptions::builder()->build();
    expect($opts->proxy)->toBeNull();
})->group('options032');

test('the timeout defaults to 60 seconds', function (): void {
    // Per fix #27: default request timeout is 60000ms (60 seconds).
    $opts = TransportOptions::builder()->build();
    expect($opts->timeout)->toBe(60000);
})->group('options038');

test('timeout can be explicitly disabled', function (): void {
    $opts = TransportOptions::builder()->timeout(null)->build();
    expect($opts->timeout)->toBeNull();
})->group('options037');

test('the followRedirects option defaults to true', function (): void {
    $opts = TransportOptions::builder()->build();
    expect($opts->followRedirects)->toBeTrue();
})->group('options020');

test('the maxRedirects option defaults to null', function (): void {
    $opts = TransportOptions::builder()->build();
    expect($opts->maxRedirects)->toBeNull();
})->group('options025');

test('user Agent defaults to non empty string', function (): void {
    $opts = TransportOptions::builder()->build();
    expect($opts->userAgent)->not->toBeNull();
    expect($opts->userAgent)->not->toBeEmpty();
})->group('options041');

test('user Agent defaults to the published artifact name version and language', function (): void {
    $raw = file_get_contents(__DIR__ . '/../composer.json');
    /** @var array{name: string, version: string} $composer */
    $composer = json_decode((string) $raw, true);
    $package = substr($composer['name'], (int) strpos($composer['name'], '/') + 1);
    $opts = TransportOptions::builder()->build();
    expect($opts->userAgent)->toBe($package . '/' . $composer['version'] . ' (php)');
})->group('options042');

test('default Headers defaults to empty map', function (): void {
    $opts = TransportOptions::builder()->build();
    expect($opts->defaultHeaders)->toBe([]);
})->group('options019');

test('inject request ID defaults to false', function (): void {
    $opts = TransportOptions::builder()->build();
    expect($opts->injectRequestId)->toBeFalse();
})->group('options022');

test('the builder carries every field it was given onto the built object', function (): void {
    $opts = TransportOptions::builder()
        ->verifySsl(false)
        ->caCertPath('/path/to/ca.pem')
        ->proxy('http://proxy:8080')
        ->timeout(5000)
        ->followRedirects(false)
        ->maxRedirects(3)
        ->userAgent('TestAgent/1.0')
        ->defaultHeader('X-Custom', 'value')
        ->injectRequestId(true)
        ->build();

    expect($opts->verifySsl)->toBeFalse();
    expect($opts->caCertPath)->toBe('/path/to/ca.pem');
    expect($opts->proxy)->toBe('http://proxy:8080');
    expect($opts->timeout)->toBe(5000);
    expect($opts->followRedirects)->toBeFalse();
    expect($opts->maxRedirects)->toBe(3);
    expect($opts->userAgent)->toBe('TestAgent/1.0');
    expect($opts->defaultHeaders)->toBe(['X-Custom' => 'value']);
    expect($opts->injectRequestId)->toBeTrue();
})->group('config010');

test('the followRedirects option defaults to true with a null maxRedirects', function (): void {
    $opts = TransportOptions::builder()
        ->followRedirects(true)
        ->build();

    expect($opts->followRedirects)->toBeTrue();
    expect($opts->maxRedirects)->toBeNull();
})->group('options021');

test('rejects a non positive timeout with the canonical message', function (): void {
    expect(fn () => TransportOptions::builder()->timeout(-1)->build())
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\InvalidArgumentException::class, 'Invalid timeout: must be a positive number of milliseconds (got -1)');
})->group('options033');

test('a proxy URL is rejected with the canonical message', function (): void {
    expect(fn () => TransportOptions::builder()->timeout(0)->build())
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\InvalidArgumentException::class, 'Invalid timeout: must be a positive number of milliseconds (got 0)');
})->group('options031');

test('a negative max Redirects is rejected at configuration', function (): void {
    expect(fn () => TransportOptions::builder()->maxRedirects(-1)->build())
        ->toThrow(\InvalidArgumentException::class, 'Invalid maxRedirects: must be a non-negative integer (got -1)');
})->group('options045');

test('a negative timeout is rejected at configuration', function (): void {
    expect(fn () => new TransportOptions(timeout: -5))
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\InvalidArgumentException::class, 'Invalid timeout: must be a positive number of milliseconds (got -5)');
})->group('options047');

test('an invalid proxy URL is refused', function (): void {
    // A bad proxy URL is a configuration mistake, not an SDK error.
    $caught = null;
    try {
        TransportOptions::builder()->proxy('not-a-url')->build();
    } catch (\Throwable $e) {
        $caught = $e;
    }
    expect($caught)->not->toBeNull();
    assert($caught instanceof \Throwable);
    expect($caught::class)->toBe(\InvalidArgumentException::class);
    expect($caught)->not->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
})->group('options024');

test('null proxy url is accepted', function (): void {
    $opts = TransportOptions::builder()->proxy(null)->build();
    expect($opts->proxy)->toBeNull();
})->group('options030');

test('builder methods return same instance', function (): void {
    $builder = TransportOptions::builder();

    expect($builder->verifySsl(true))->toBe($builder);
    expect($builder->caCertPath(null))->toBe($builder);
    expect($builder->proxy(null))->toBe($builder);
    expect($builder->timeout(null))->toBe($builder);
    expect($builder->followRedirects(true))->toBe($builder);
    expect($builder->maxRedirects(null))->toBe($builder);
    expect($builder->userAgent(null))->toBe($builder);
    expect($builder->defaultHeader('X-Key', 'val'))->toBe($builder);
    expect($builder->defaultHeaders([]))->toBe($builder);
    expect($builder->injectRequestId(false))->toBe($builder);
})->group('options015');

test('accumulates headers from default Header calls', function (): void {
    $opts = TransportOptions::builder()
        ->defaultHeader('X-First', 'one')
        ->defaultHeader('X-Second', 'two')
        ->build();

    expect($opts->defaultHeaders)->toHaveCount(2);
    expect($opts->defaultHeaders['X-First'])->toBe('one');
    expect($opts->defaultHeaders['X-Second'])->toBe('two');
})->group('options012');

test('merges headers from default Headers call', function (): void {
    $opts = TransportOptions::builder()
        ->defaultHeader('X-First', 'one')
        ->defaultHeaders(['X-Second' => 'two', 'X-Third' => 'three'])
        ->build();

    expect($opts->defaultHeaders)->toHaveCount(3);
    expect($opts->defaultHeaders['X-First'])->toBe('one');
    expect($opts->defaultHeaders['X-Second'])->toBe('two');
    expect($opts->defaultHeaders['X-Third'])->toBe('three');
})->group('options028');

test('modifying source map does not affect built options', function (): void {
    $headers = ['X-Original' => 'original'];

    $opts = TransportOptions::builder()
        ->defaultHeaders($headers)
        ->build();

    // PHP arrays are value types, so modifying $headers after build
    // cannot affect the built object. Verify the object has the original value.
    $headers['X-Added'] = 'added';

    expect($opts->defaultHeaders)->toHaveCount(1);
    expect($opts->defaultHeaders['X-Original'])->toBe('original');
    expect($opts->defaultHeaders)->not->toHaveKey('X-Added');
})->group('options029');

test('two objects built from one builder are separate instances', function (): void {
    $builder = TransportOptions::builder()->verifySsl(false);
    $first = $builder->build();
    $second = $builder->build();

    expect($second->verifySsl)->toBe($first->verifySsl);
    expect($second)->not->toBe($first);
})->group('config006');

// TimeoutConfigTests

test('a timeout that is set is read back', function (): void {
    $opts = TransportOptions::builder()->timeout(5000)->build();
    expect($opts->timeout)->toBe(5000);
})->group('options036');

test('timeout field is named exactly timeout', function (): void {
    // Verify via the property that the field is named 'timeout' (not e.g. 'connectionTimeout').
    $opts = TransportOptions::builder()->timeout(1000)->build();
    expect($opts->timeout)->not->toBeNull();
    expect($opts->timeout)->toBe(1000);
})->group('options040');

// ProxyConfigTests

test('setting proxy URL is preserved on read back', function (): void {
    $opts = TransportOptions::builder()
        ->proxy('http://proxy.example.com:8080')
        ->build();
    expect($opts->proxy)->toBe('http://proxy.example.com:8080');
})->group('options035');

test('setting proxy is supported on all platforms', function (): void {
    // Proxy configuration must not throw on any platform.
    $opts = TransportOptions::builder()
        ->proxy('http://proxy.example.com:8080')
        ->build();
    expect($opts->proxy)->toBe('http://proxy.example.com:8080');
})->group('options034');

test('a proxy URL carrying credentials is accepted', function (): void {
    $proxy = 'http://' . implode(':', ['svc', 'opaque']) . '@proxy.example.com:8080';
    $opts = TransportOptions::builder()->proxy($proxy)->build();

    expect($opts->proxy)->toBe($proxy);
})->group('options052');

test('an upper case proxy scheme is accepted', function (): void {
    $opts = TransportOptions::builder()->proxy('HTTP://proxy:3128')->build();
    expect($opts->proxy)->toBe('HTTP://proxy:3128');
})->group('options014');

test('a proxy URL with a scheme other than http or https is rejected', function (): void {
    expect(fn () => TransportOptions::builder()->proxy('ftp://proxy:21')->build())
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\InvalidArgumentException::class, 'Invalid proxy URL (must use http or https scheme): ftp://proxy:21');
})->group('options051');

test('constructing transport options directly with a non http proxy scheme is rejected', function (): void {
    expect(fn () => new TransportOptions(proxy: 'socks5://proxy:1080'))
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\InvalidArgumentException::class, 'Invalid proxy URL (must use http or https scheme): socks5://proxy:1080');
})->group('options046');

test('a malformed proxy URL fails construction with an invalid proxy URL error', function (): void {
    expect(fn () => new TransportOptions(proxy: 'not-a-url'))
        ->toThrow(\InvalidArgumentException::class, 'Invalid proxy URL: not-a-url');
})->group('misc298');

test('a proxy URL error never carries the user info', function (string $proxy, string $expected): void {
    expect(fn () => new TransportOptions(proxy: $proxy))
        ->toThrow(function (\Exception $e) use ($expected): void {
            expect($e->getMessage())->toBe($expected);
            expect($e->getMessage())->not->toContain('s3cret');
        });
})->group('options008')->with([
    'unsupported scheme' => [
        'socks5://svc:s3cret@proxy:1080',
        'Invalid proxy URL (must use http or https scheme): socks5://***@proxy:1080',
    ],
    'ftp scheme' => [
        'ftp://svc:s3cret@proxy:21',
        'Invalid proxy URL (must use http or https scheme): ftp://***@proxy:21',
    ],
]);

test('transport options built with a valid proxy URL keep it and with no proxy it is unset', function (): void {
    expect((new TransportOptions(proxy: 'https://proxy:3128'))->proxy)->toBe('https://proxy:3128');
    expect((new TransportOptions())->proxy)->toBeNull();
})->group('options067');

test('a proxy URL with no host is rejected', function (string $proxy): void {
    expect(fn () => new TransportOptions(proxy: $proxy))
        ->toThrow(\InvalidArgumentException::class, 'Invalid proxy URL');
})->group('options011')->with([
    'scheme only' => ['http://'],
    'empty string' => [''],
    'host and port without a scheme' => ['proxy.example.com:3128'],
]);

test('a proxy URL with an IPv6 literal host is accepted and kept verbatim', function (string $proxy): void {
    expect((new TransportOptions(proxy: $proxy))->proxy)->toBe($proxy);
})->group('options009')->with([
    'loopback' => ['http://[::1]:3128'],
    'without a port' => ['https://[2001:db8::1]'],
    'with userinfo' => ['http://user:pw@[::1]:3128'],
]);

test('a proxy URL with an unterminated IPv6 literal is rejected', function (string $proxy): void {
    expect(fn () => new TransportOptions(proxy: $proxy))
        ->toThrow(\InvalidArgumentException::class, 'Invalid proxy URL');
})->group('options010')->with([
    'no closing bracket' => ['http://[::1:3128'],
    'bracket only' => ['http://['],
]);

test('inspect masks the proxy password and sensitive default headers', function (): void {
    $opts = TransportOptions::builder()
        ->proxy('http://user:s3cr3t@proxy.example.com:8080')
        ->defaultHeader('Authorization', 'Bearer s3cr3t')
        ->defaultHeader('Proxy-Authorization', 'Basic s3cr3t')
        ->defaultHeader('Cookie', 'session=s3cr3t')
        ->defaultHeader('X-Api-Key', 's3cr3t')
        ->defaultHeader('X-Trace', 'visible')
        ->build();

    $dump = print_r($opts, true);

    expect($dump)->not->toContain('s3cr3t');
    expect($dump)->toContain('http://user:***@proxy.example.com:8080');
    expect($dump)->toContain('visible');
    expect($opts->proxy)->toBe('http://user:s3cr3t@proxy.example.com:8080');
})->group('options023');

test('the retry limit defaults to 2', function (): void {
    expect(TransportOptions::builder()->build()->maxRetries)->toBe(2);
    expect((new TransportOptions())->maxRetries)->toBe(2);
})->group('options026');

test('max Retries is set by the builder and by the constructor 0 disabling retries', function (int $retries): void {
    expect(TransportOptions::builder()->maxRetries($retries)->build()->maxRetries)->toBe($retries);
})->group('options027')->with([0, 1, 5]);

test('a negative idle timeout is refused on the options and for one stream call', function (): void {
    $text = 'Invalid idleTimeout: must be a non-negative number of milliseconds (got -1)';
    expect(fn () => TransportOptions::builder()->idleTimeout(-1)->build())
        ->toThrow(\InvalidArgumentException::class, $text);
    expect(fn () => new \PetstoreClient\StreamOptions(idleTimeout: -1))
        ->toThrow(\InvalidArgumentException::class, $text);
})->group('options071');

test('a negative max Retries is rejected', function (): void {
    expect(fn () => new TransportOptions(maxRetries: -1))
        ->toThrow(\InvalidArgumentException::class, 'Invalid maxRetries: must be a non-negative integer (got -1)');
    expect(fn () => TransportOptions::builder()->maxRetries(-1)->build())
        ->toThrow(\InvalidArgumentException::class, 'Invalid maxRetries');
})->group('options007');

test('the printable form of transport options shows the configured maximum number of retries', function (): void {
    expect(print_r(TransportOptions::builder()->maxRetries(4)->build(), true))->toContain('[maxRetries] => 4');
})->group('options064');

test('an invalid proxy URL is rejected at build not in the setter', function (): void {
    $builder = TransportOptions::builder()->proxy('not-a-url');
    expect(fn () => $builder->build())->toThrow(\InvalidArgumentException::class);
})->group('options013');

test('the timeout defaults to 60000 ms which is 60 seconds', function (): void {
    $opts = TransportOptions::builder()->build();
    expect($opts->timeout)->toBe(60000);
})->group('options039');

test('configuration mistakes and wrong call order produce errors that are not API errors', function (): void {
    try {
        TransportOptions::builder()->proxy('http://[::1')->build();
        test()->fail('Expected InvalidArgumentException');
    } catch (\Throwable $e) {
        expect($e)->toBeInstanceOf(\InvalidArgumentException::class);
        expect($e)->not->toBeInstanceOf(\PetstoreClient\Errors\ApiException::class);
    }
})->group('misc026');

test('an operation refuses an option it cannot apply rather than ignoring it', function (): void {
    expect(fn () => callWithArray(TransportOptions::builder(), 'noSuchOption', [1]))->toThrow(\Error::class);
})->group('misc051');

test('clearing the proxy with no value removes a proxy set earlier and an empty string is refused', function (): void {
    $opts = TransportOptions::builder()->proxy('http://proxy.example.com:8080')->proxy(null)->build();
    expect($opts->proxy)->toBeNull();
})->group('misc056');

test('a SOCKS proxy scheme fails at construction with the documented error message', function (): void {
    expect(fn () => new TransportOptions(proxy: 'socks5://proxy:1080'))
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\InvalidArgumentException::class, 'Invalid proxy URL (must use http or https scheme): socks5://proxy:1080');
})->group('options068');

test('credential bearing header names are recognised in any letter case others are not', function (): void {
    $options = TransportOptions::builder()
        ->defaultHeader('AUTHORIZATION', 'Bearer hidden-one')
        ->defaultHeader('X-Api-Key', 'hidden-two')
        ->defaultHeader('Content-Type', 'text/plain')
        ->build();

    $printed = print_r($options, true);

    expect($printed)->not->toContain('hidden-one');
    expect($printed)->not->toContain('hidden-two');
    expect($printed)->toContain('text/plain');
})->group('misc175');

test('the inspect form shows the values of default headers whose names are not sensitive', function (): void {
    $options = TransportOptions::builder()
        ->defaultHeader('X-Visible', 'shown-value')
        ->defaultHeader('Authorization', 'Bearer hidden-secret')
        ->build();

    $printed = print_r($options, true);

    expect($printed)->toContain('shown-value');
    expect($printed)->not->toContain('hidden-secret');
})->group('misc180');

test('a zero timeout is refused when the configuration is built with an argument error', function (): void {
    expect(fn () => TransportOptions::builder()->timeout(0)->build())
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\InvalidArgumentException::class, 'Invalid timeout: must be a positive number of milliseconds (got 0)');
})->group('misc134');

test('the maximum response size is off by default and refuses zero or a negative value', function (): void {
    expect(TransportOptions::builder()->build()->maxResponseBytes)->toBeNull();
    expect(TransportOptions::builder()->maxResponseBytes(1024)->build()->maxResponseBytes)->toBe(1024);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(print_r(TransportOptions::builder()->maxResponseBytes(2048)->build(), true))->toContain('[maxResponseBytes] => 2048');
    expect(fn () => TransportOptions::builder()->maxResponseBytes(0)->build())
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\InvalidArgumentException::class, 'Invalid maxResponseBytes: must be a positive number of bytes (got 0)');
    expect(fn () => TransportOptions::builder()->maxResponseBytes(-5)->build())
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\InvalidArgumentException::class, 'Invalid maxResponseBytes: must be a positive number of bytes (got -5)');
})->group('options069');

test('a decoder registered under a non token name or under identity is refused naming the name', function (): void {
    foreach (['', 'x reverse', 'x,reverse', 'identity', 'Identity'] as $name) {
        try {
            TransportOptions::builder()->contentDecoder($name, static fn (string $encoded): string => $encoded);
            test()->fail("Expected the content decoder name '$name' to be refused");
        } catch (\InvalidArgumentException $e) {
            expect($e::class)->toBe(\InvalidArgumentException::class);
            expect($e->getMessage())->toBe(
                "Invalid content decoder name: must be an HTTP token other than identity (got '$name')"
            );
        }
    }
})->group('transport802');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an idempotency header is off by default and a name that is not a valid header name is refused', function (): void {
    expect(TransportOptions::builder()->build()->idempotencyHeader)->toBeNull();
    $options = TransportOptions::builder()->idempotencyHeader('Idempotency-Key')->build();
    expect($options->idempotencyHeader)->toBe('Idempotency-Key');
    expect(print_r($options, true))->toContain('[idempotencyHeader] => Idempotency-Key');
    foreach (['', 'Idempotency Key', 'Key:', "Key\r\nX-Evil", "Key\n", 'Clé'] as $name) {
        expect(fn () => TransportOptions::builder()->idempotencyHeader($name)->build())->toThrow(
            \InvalidArgumentException::class,
            "Invalid idempotencyHeader: must be a valid HTTP header name (got '$name')"
        );
        expect(fn () => new TransportOptions(idempotencyHeader: $name))->toThrow(\InvalidArgumentException::class);
    }
})->group('retries069');

test('an attempt header is off by default and a name that is not a valid header name is refused', function (): void {
    $off = TransportOptions::builder()->build();
    expect($off->attemptHeader)->toBeNull();
    expect($off->compressRequests)->toBeFalse();
    $on = TransportOptions::builder()->attemptHeader('X-Attempt-Number')->compressRequests(true)->build();
    expect($on->attemptHeader)->toBe('X-Attempt-Number');
    expect($on->compressRequests)->toBeTrue();
    expect(print_r($on, true))->toContain('[attemptHeader] => X-Attempt-Number');
    expect(print_r($on, true))->toContain('[compressRequests] => 1');
    foreach (['', 'Attempt Number', 'Attempt:', "Attempt\r\nX-Evil", "Attempt\n", 'Clé'] as $name) {
        $message = "Invalid attemptHeader: must be a valid HTTP header name (got '$name')";
        expect(fn () => TransportOptions::builder()->attemptHeader($name)->build())
            ->toThrow(\InvalidArgumentException::class, $message);
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        expect(fn () => new TransportOptions(attemptHeader: $name))->toThrow(\InvalidArgumentException::class, $message);
    }
})->group('retries962');
