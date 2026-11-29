<?php

declare(strict_types=1);

use PetstoreClient\ServerVariable;

test('bhv langphp 066 a server variable exposes its default value', function (): void {
    $variable = new ServerVariable(defaultValue: 'v3');

    expect($variable->defaultValue)->toBe('v3');
});

test('bhv servers 015 allows a null description', function (): void {
    $variable = new ServerVariable(defaultValue: 'v3');

    expect($variable->description)->toBeNull();
});

test('bhv servers 016 empty enum values means any value allowed', function (): void {
    $variable = new ServerVariable(defaultValue: 'v3');

    expect($variable->enumValues)->toBe([]);
});

test('bhv servers 017 exposes the default value description and enum values', function (): void {
    $variable = new ServerVariable(
        defaultValue: 'v3',
        description: 'API version',
        enumValues: ['v2', 'v3'],
    );

    expect($variable->defaultValue)->toBe('v3');
    expect($variable->description)->toBe('API version');
    expect($variable->enumValues)->toBe(['v2', 'v3']);
});

test('bhv servers 018 enum Values are exposed for validation', function (): void {
    $variable = new ServerVariable(defaultValue: 'v3', enumValues: ['v2', 'v3']);

    expect($variable->enumValues)->toContain('v2');
    expect($variable->enumValues)->toContain('v3');
});

test('bhv servers 019 enum does not contain a value outside the allowed set', function (): void {
    $variable = new ServerVariable(defaultValue: 'v3', enumValues: ['v2', 'v3']);

    expect($variable->enumValues)->not->toContain('v9');
});

test('bhv servers 024 a server variable freezes its enum values so they cannot be mutated', function (): void {
    $variable = new ServerVariable(defaultValue: 'v3', enumValues: ['v2', 'v3']);

    expect(function () use ($variable): void {
        $values = (new \ReflectionProperty(ServerVariable::class, 'enumValues'))->getValue($variable);
        \assert(is_array($values));
        $values[] = 'v4';
        (new \ReflectionProperty(ServerVariable::class, 'enumValues'))->setValue($variable, $values);
    })->toThrow(\Error::class);
});

test('bhv servers 026 changing the allowed values a server variable was built from does not change them', function (): void {
    $values = ['v2', 'v3'];
    $variable = new ServerVariable(defaultValue: 'v3', enumValues: $values);

    $values[] = 'v9';

    expect($variable->enumValues)->toBe(['v2', 'v3']);
});

test('bhv servers 027 two server variables built with the same default description and allowed values are equal', function (): void {
    $first = new ServerVariable(defaultValue: 'v3', description: 'API version', enumValues: ['v2', 'v3']);
    $second = new ServerVariable(defaultValue: 'v3', description: 'API version', enumValues: ['v2', 'v3']);

    expect($first == $second)->toBeTrue();
});
