<?php

declare(strict_types=1);

use PetstoreClient\HeaderSelector;

beforeEach(function (): void {
    $this->headerSelector = new HeaderSelector();
});

// isJsonMime tests

test('returns true for application json', function (): void {
    expect($this->headerSelector->isJsonMime('application/json'))->toBeTrue();
})->group('headers019');

test('returns true for application json with a charset', function (): void {
    expect($this->headerSelector->isJsonMime('application/json; charset=UTF-8'))->toBeTrue();
})->group('headers020');

test('returns true for APPLICATION JSON in any case', function (): void {
    expect($this->headerSelector->isJsonMime('APPLICATION/JSON'))->toBeTrue();
})->group('headers021');

test('returns true for vendor JSON types', function (): void {
    expect($this->headerSelector->isJsonMime('application/vnd.api+json'))->toBeTrue();
    expect($this->headerSelector->isJsonMime('application/vnd.company+json'))->toBeTrue();
    expect($this->headerSelector->isJsonMime('application/hal+json'))->toBeTrue();
})->group('headers022');

test('returns false for text html', function (): void {
    expect($this->headerSelector->isJsonMime('text/html'))->toBeFalse();
})->group('headers016');

test('returns false for application xml', function (): void {
    expect($this->headerSelector->isJsonMime('application/xml'))->toBeFalse();
})->group('headers013');

test('returns false for application octet stream', function (): void {
    expect($this->headerSelector->isJsonMime('application/octet-stream'))->toBeFalse();
})->group('headers012');

test('returns false for empty string', function (): void {
    expect($this->headerSelector->isJsonMime(''))->toBeFalse();
})->group('headers014');

test('a null media type is not a JSON media type', function (): void {
    expect($this->headerSelector->isJsonMime(null))->toBeFalse();
})->group('headers015');

// selectHeaders tests

test('the Content-Type defaults to application/json when none is given', function (): void {
    $headers = $this->headerSelector->selectHeaders(['application/json'], null, false);
    expect($headers['Content-Type'])->toEqual('application/json');
})->group('headers002');

test('does not set Accept header for null accepts', function (): void {
    $headers = $this->headerSelector->selectHeaders(null, 'application/json', false);
    expect($headers)->not->toHaveKey('Accept');
})->group('headers005');

test('sets Accept header when accepts provided', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        ['application/json'],
        'application/json',
        false
    );
    expect($headers['Accept'])->toEqual('application/json');
})->group('headers024');

test('does not set Accept header for empty accepts', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        [],
        'application/json',
        false
    );
    expect($headers)->not->toHaveKey('Accept');
})->group('headers004');

test('returns empty string for empty accept array', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        [],
        'application/json',
        false
    );
    expect($headers)->not->toHaveKey('Accept');
})->group('headers027');

test('sets Content-Type header when not multipart', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        ['application/json'],
        'application/json',
        false
    );
    expect($headers['Content-Type'])->toEqual('application/json');
})->group('headers025');

test('does not set Content-Type header when multipart', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        ['application/json'],
        'application/json',
        true
    );
    expect($headers)->not->toHaveKey('Content-Type');
})->group('headers007');

test('does not set Accept header when all entries are blank', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        ['', '   '],
        'application/json',
        false
    );
    expect($headers)->not->toHaveKey('Accept');
})->group('headers006');

test('a single accept value is used as the Accept header', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        ['application/json'],
        'application/json',
        false
    );
    expect($headers['Accept'])->toEqual('application/json');
})->group('headers023');

test('defaults Content-Type to application json when empty', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        ['application/json'],
        '',
        false
    );
    expect($headers['Content-Type'])->toEqual('application/json');
})->group('headers001');

// selectAcceptHeader tests (via selectHeaders)

test('returns single accept as is', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        ['application/json'],
        'application/json',
        false
    );
    expect($headers['Accept'])->toEqual('application/json');
})->group('headers017');

test('returns single non JSON accept as is', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        ['text/html'],
        'application/json',
        false
    );
    expect($headers['Accept'])->toEqual('text/html');
})->group('headers018');

test('joins media types in declaration order with a comma', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        ['image/jpeg', 'image/png', 'application/json'],
        'application/json',
        false
    );
    expect($headers['Accept'])->toEqual('image/jpeg, image/png, application/json');
})->group('headers011');

test('does not reorder or prioritize JSON types', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        ['text/html', 'application/vnd.api+json', 'application/json'],
        'application/json',
        false
    );
    expect($headers['Accept'])->toEqual('text/html, application/vnd.api+json, application/json');
})->group('headers003');

test('the Accept header lists media types without quality weights', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        ['text/html', 'application/json'],
        'application/json',
        false
    );
    expect($headers['Accept'])->toEqual('text/html, application/json');
    expect($headers['Accept'])->not->toContain(';q=');
})->group('headers032');

test('should join non JSON types in declaration order', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        ['text/html', 'text/plain'],
        'application/json',
        false
    );
    expect($headers['Accept'])->toEqual('text/html, text/plain');
})->group('headers026');

test('filters out empty entries', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        ['', 'image/jpeg', '', 'image/png'],
        'application/json',
        false
    );
    expect($headers['Accept'])->toEqual('image/jpeg, image/png');
})->group('headers010');

test('filters out empty and blank entries', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        ['', 'application/json'],
        'application/json',
        false
    );
    expect($headers['Accept'])->toEqual('application/json');
})->group('headers009');

test('drops whitespace only entries', function (): void {
    $headers = $this->headerSelector->selectHeaders(
        ['   ', 'application/json'],
        'application/json',
        false
    );
    expect($headers['Accept'])->toEqual('application/json');
})->group('headers008');

test('the Accept header is empty when every entry is blank', function (): void {
    $method = new \ReflectionMethod($this->headerSelector, 'selectAcceptHeader');

    expect($method->invoke($this->headerSelector, ['', '   ']))->toBe('');
})->group('headers029');
