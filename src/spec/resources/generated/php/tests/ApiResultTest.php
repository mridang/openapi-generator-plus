<?php

declare(strict_types=1);

use PetstoreClient\ResponseHeaders;
use PetstoreClient\ApiResult;

test('the headers of an API result are a read only copy taken when the result is built', function (): void {
    $source = ['X-Request-Id' => 'abc'];
    $result = new ApiResult(statusCode: 200, data: null, rawBody: '', headers: new ResponseHeaders($source));

    $source['X-Request-Id'] = 'changed';

    expect($result->headers->lines())->toBe(['x-request-id' => ['abc']]);
    expect(function () use ($result): void {
        $headers = (new \ReflectionProperty(ApiResult::class, 'headers'))->getValue($result);
        \assert(is_array($headers));
        $headers['X-Injected'] = 'x';
        (new \ReflectionProperty(ApiResult::class, 'headers'))->setValue($result, $headers);
    })->toThrow(\Error::class);
})->group('results006');

test('exposes status Code data raw Body and headers', function (): void {
    $result = new ApiResult(statusCode: 200, data: null, rawBody: '', headers: new ResponseHeaders([]));

    expect($result->statusCode)->toBe(200);
})->group('results003');

test('an API result exposes the deserialized data', function (): void {
    $data = ['id' => 1, 'name' => 'example'];
    $result = new ApiResult(statusCode: 200, data: $data, rawBody: '', headers: new ResponseHeaders([]));

    expect($result->data)->toBe($data);
})->group('results004');

test('an API result allows null data for an empty response', function (): void {
    $result = new ApiResult(statusCode: 204, data: null, rawBody: '', headers: new ResponseHeaders([]));

    expect($result->data)->toBeNull();
})->group('results001');

test('a result exposes the raw response body', function (): void {
    $result = new ApiResult(statusCode: 200, data: null, rawBody: '{"id":1}', headers: new ResponseHeaders([]));

    expect($result->rawBody)->toBe('{"id":1}');
})->group('results005');

test('an API result exposes the response headers it was built with', function (): void {
    $headers = ['Content-Type' => 'application/json', 'X-Request-Id' => 'abc'];
    $result = new ApiResult(statusCode: 200, data: null, rawBody: '', headers: new ResponseHeaders($headers));

    expect($result->headers->lines())->toBe(['content-type' => ['application/json'], 'x-request-id' => ['abc']]);
})->group('results002');

test('a result carries its payload headers and status together', function (): void {
    $result = new ApiResult(
        statusCode: 201,
        data: ['ok' => true],
        rawBody: '{"ok":true}',
        headers: new ResponseHeaders(['Location' => '/resources/1']),
    );

    expect($result->statusCode)->toBe(201);
    expect($result->data)->toBe(['ok' => true]);
    expect($result->rawBody)->toBe('{"ok":true}');
    expect($result->headers->lines())->toBe(['location' => ['/resources/1']]);
})->group('langphp063');

test('a result returns the payload raw body and response headers together exactly as supplied', function (): void {
    $result = new ApiResult(
        statusCode: 201,
        data: ['ok' => true],
        rawBody: '{"ok":true}',
        headers: new ResponseHeaders(['Location' => '/resources/1']),
    );

    expect($result->statusCode)->toBe(201);
    expect($result->data)->toBe(['ok' => true]);
    expect($result->rawBody)->toBe('{"ok":true}');
    expect($result->headers->lines())->toBe(['location' => ['/resources/1']]);
})->group('results007');
