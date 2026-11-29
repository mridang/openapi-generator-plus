<?php

declare(strict_types=1);

use PetstoreClient\ServerConfiguration;
use PetstoreClient\Servers;
use PetstoreClient\ServerVariable;

test('bhv servers 013 the third global server keeps its hostile text unchanged', function (): void {
    $server = Servers::all()[2];

    expect($server->urlTemplate)->toBe('https://{tenant}.example.com/api');
    expect($server->description)->toBe('Bob\'s "sandbox" & co: $5 #{x} a*/b');
    $tenant = $server->variables['tenant'];
    expect($tenant->defaultValue)->toBe('o\'neil');
    expect($tenant->description)->toBe('Tenant\'s "id"');
    expect($tenant->enumValues)->toBe(['o\'neil', 'a&b']);
});

test('bhv servers 021 a server URL with special characters in its defaults and enum values resolves them raw', function (): void {
    $server = Servers::all()[2];

    expect($server->getUrl())->toBe('https://o\'neil.example.com/api');
    expect($server->getUrl(['tenant' => 'a&b']))->toBe('https://a&b.example.com/api');
});

test('bhv servers 011 template without variables is returned unchanged', function (): void {
    $server = new ServerConfiguration(urlTemplate: 'https://api.example.com');

    expect($server->getUrl())->toBe('https://api.example.com');
});

test('bhv servers 010 substitutes variables with their default values', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com/api/{version}',
        variables: [
            'env' => new ServerVariable(defaultValue: 'api', enumValues: ['api', 'staging']),
            'version' => new ServerVariable(defaultValue: 'v3', enumValues: ['v2', 'v3']),
        ],
    );

    expect($server->getUrl())->toBe('https://api.example.com/api/v3');
});

test('bhv misc 157 a server built with explicit variable values resolves those values into its URL', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com/api/{version}',
        variables: [
            'env' => new ServerVariable(defaultValue: 'api', enumValues: ['api', 'staging']),
            'version' => new ServerVariable(defaultValue: 'v3', enumValues: ['v2', 'v3']),
        ],
    );

    expect($server->getUrl(['env' => 'staging', 'version' => 'v2']))
        ->toBe('https://staging.example.com/api/v2');
});

test('bhv servers 001 a partial override keeps the other variables defaults', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com/api/{version}',
        variables: [
            'env' => new ServerVariable(defaultValue: 'api', enumValues: ['api', 'staging']),
            'version' => new ServerVariable(defaultValue: 'v3', enumValues: ['v2', 'v3']),
        ],
    );

    expect($server->getUrl(['env' => 'staging']))
        ->toBe('https://staging.example.com/api/v3');
});

test('bhv servers 008 rejects override value outside the variable enum', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com',
        variables: [
            'env' => new ServerVariable(defaultValue: 'api', enumValues: ['api', 'staging']),
        ],
    );

    // A server variable outside its enum is a caller mistake, not an SDK error.
    expect(fn () => $server->getUrl(['env' => 'invalid']))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(\InvalidArgumentException::class);
            expect($e)->not->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
        });
});

test('bhv servers 003 accepts an override value that is in the variable enum', function (): void {
    // An empty enum array means any value is accepted.
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com',
        variables: [
            'env' => new ServerVariable(defaultValue: 'api'),
        ],
    );

    expect($server->getUrl(['env' => 'anything']))->toBe('https://anything.example.com');
});

test('bhv servers 006 exposes the raw template and description', function (): void {
    $variables = ['env' => new ServerVariable(defaultValue: 'api')];
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com',
        description: 'Primary server',
        variables: $variables,
    );

    expect($server->urlTemplate)->toBe('https://{env}.example.com');
    expect($server->description)->toBe('Primary server');
    expect($server->variables)->toBe($variables);
});

test('bhv servers 012 the rejection names the value the variable and the allowed values', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com',
        variables: [
            'env' => new ServerVariable(defaultValue: 'api', enumValues: ['api', 'staging']),
        ],
    );

    expect(fn () => $server->getUrl(['env' => 'invalid']))
        ->toThrow(
            \InvalidArgumentException::class,
            "Invalid value 'invalid' for server variable 'env'. Allowed values: [api, staging]"
        );
});

test('bhv servers 501 a server keeps the name it was built with and a server built without a name has none', function (): void {
    $named = new ServerConfiguration(urlTemplate: 'https://api.example.com', name: 'primary');
    $unnamed = new ServerConfiguration(urlTemplate: 'https://api.example.com');

    expect($named->name)->toBe('primary');
    expect($unnamed->name)->toBeNull();
});

test('bhv servers 502 looking up a server by a name that no server has fails listing the known names', function (): void {
    expect(fn () => Servers::byName('missing'))
        ->toThrow(\InvalidArgumentException::class, "Unknown server name 'missing'. Known names: []");
});

test('bhv servers 004 default value outside the enum is rejected', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com',
        variables: [
            'env' => new ServerVariable(defaultValue: 'dev', enumValues: ['api', 'staging']),
        ],
    );

    expect(fn () => $server->getUrl())
        ->toThrow(
            \InvalidArgumentException::class,
            "Invalid value 'dev' for server variable 'env'. Allowed values: [api, staging]"
        );
});

test('bhv servers 002 a variable repeated in the template is replaced everywhere', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{region}.example.com/{region}/v1',
        variables: [
            'region' => new ServerVariable(defaultValue: 'us', enumValues: ['us', 'eu']),
        ],
    );

    expect($server->getUrl())->toBe('https://us.example.com/us/v1');
    expect($server->getUrl(['region' => 'eu']))->toBe('https://eu.example.com/eu/v1');
});

test('bhv servers 005 does not expand a placeholder that a substituted value introduces', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com/{version}',
        variables: [
            'env' => new ServerVariable(defaultValue: '{version}'),
            'version' => new ServerVariable(defaultValue: 'v2'),
        ],
    );

    expect($server->getUrl())->toBe('https://{version}.example.com/v2');
});

test('bhv servers 023 a server variable value containing replacement patterns is substituted literally', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com',
        variables: [
            'env' => new ServerVariable(defaultValue: 'api'),
        ],
    );

    expect($server->getUrl(['env' => 'a$1\\0b']))->toBe('https://a$1\\0b.example.com');
});

test('bhv servers 007 leaves an unknown placeholder in the template untouched', function (): void {
    $server = new ServerConfiguration(urlTemplate: 'https://api.example.com/{unknown}');

    expect($server->getUrl())->toBe('https://api.example.com/{unknown}');
});

test('bhv servers 009 resolves url template using default variable values', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.api.example.com/v{version}',
        variables: [
            'env' => new ServerVariable(defaultValue: 'prod'),
            'version' => new ServerVariable(defaultValue: '2'),
        ],
    );

    expect($server->getUrl())->toBe('https://prod.api.example.com/v2');
});

test('bhv servers 014 variable without an enum accepts any override', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.api.example.com',
        variables: ['env' => new ServerVariable(defaultValue: 'prod')],
    );

    expect($server->getUrl(['env' => 'anything-goes']))->toBe('https://anything-goes.api.example.com');
});

test('bhv servers 025 changing the variables map a server configuration was built from does not change it', function (): void {
    $variables = ['env' => new ServerVariable(defaultValue: 'api')];
    $server = new ServerConfiguration(urlTemplate: 'https://{env}.example.com', variables: $variables);

    $variables['env'] = new ServerVariable(defaultValue: 'other');
    $variables['extra'] = new ServerVariable(defaultValue: 'x');

    expect(array_keys($server->variables))->toBe(['env']);
    expect($server->getUrl())->toBe('https://api.example.com');
});

test('bhv servers 028 the generated server list and its variables cannot be changed after creation', function (): void {
    $server = Servers::all()[2];
    expect(function () use ($server): void {
        (new \ReflectionProperty(ServerConfiguration::class, 'urlTemplate'))->setValue($server, 'https://evil.example.com');
    })->toThrow(\Error::class);
    expect(function () use ($server): void {
        $variables = (new \ReflectionProperty(ServerConfiguration::class, 'variables'))->getValue($server);
        \assert(is_array($variables));
        $variables['tenant'] = new ServerVariable(defaultValue: 'x');
        (new \ReflectionProperty(ServerConfiguration::class, 'variables'))->setValue($server, $variables);
    })->toThrow(\Error::class);
});

test('bhv misc 297 server URL template variables are replaced with the supplied values when the URL is built', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{region}.api.example.com:{port}/v{version}',
        variables: [
            'region' => new ServerVariable(defaultValue: 'eu', enumValues: ['eu', 'us']),
            'port' => new ServerVariable(defaultValue: '8443'),
            'version' => new ServerVariable(defaultValue: '1'),
        ],
    );

    expect($server->getUrl(['region' => 'us', 'port' => '9443', 'version' => '2']))
        ->toBe('https://us.api.example.com:9443/v2');
});

test('bhv servers 029 a placeholder introduced by a substituted value stays literal and is never expanded again', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com/{version}',
        variables: [
            'env' => new ServerVariable(defaultValue: '{version}'),
            'version' => new ServerVariable(defaultValue: 'v2'),
        ],
    );

    expect($server->getUrl())->toBe('https://{version}.example.com/v2');
});

test('bhv servers 030 a value outside a server variables declared enum values is rejected with an error', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com',
        variables: [
            'env' => new ServerVariable(defaultValue: 'api', enumValues: ['api', 'staging']),
        ],
    );

    // A server variable outside its enum is a caller mistake, not an SDK error.
    expect(fn () => $server->getUrl(['env' => 'invalid']))
        ->toThrow(function (\Exception $e): void {
            expect($e::class)->toBe(\InvalidArgumentException::class);
            expect($e)->not->toBeInstanceOf(\PetstoreClient\Errors\OpenAPIException::class);
        });
});

test('bhv misc 257 a variable declared with an empty enum accepts any value and the URL uses it', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com',
        variables: ['env' => new ServerVariable(defaultValue: 'api', enumValues: [])],
    );

    expect($server->getUrl(['env' => 'anything']))->toBe('https://anything.example.com');
});

test('bhv misc 258 when no override is supplied for a variable its default value is used in the URL', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com',
        variables: ['env' => new ServerVariable(defaultValue: 'api', enumValues: ['api', 'staging'])],
    );

    expect($server->getUrl())->toBe('https://api.example.com');
});

test('bhv misc 259 a placeholder with no declared variable stays in the URL exactly as written', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://api.example.com/{unknown}/{env}',
        variables: ['env' => new ServerVariable(defaultValue: 'api')],
    );

    expect($server->getUrl(['env' => 'v1']))->toBe('https://api.example.com/{unknown}/v1');
});

test('bhv misc 260 passing nil for an enum variable is rejected with an error instead of being substituted', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com',
        variables: ['env' => new ServerVariable(defaultValue: 'api', enumValues: ['api', 'staging'])],
    );

    expect(fn () => callUnchecked($server, 'getUrl', ['env' => null]))->toThrow(\InvalidArgumentException::class);
});

test('bhv misc 261 a value containing backslash sequences is inserted into the URL exactly as given', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com',
        variables: ['env' => new ServerVariable(defaultValue: 'api')],
    );

    expect($server->getUrl(['env' => 'a\\nb']))->toBe('https://a\\nb.example.com');
});

test('bhv misc 154 editing the variables map from a server configuration does not change the configuration', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com',
        variables: ['env' => new ServerVariable(defaultValue: 'api')],
    );

    $variables = $server->variables;
    $variables['env'] = new ServerVariable(defaultValue: 'other');
    $variables['extra'] = new ServerVariable(defaultValue: 'x');

    expect(array_keys($server->variables))->toBe(['env']);
    expect($server->getUrl())->toBe('https://api.example.com');
});

test('bhv misc 155 a server URL with an unset enum variable is refused naming the variable and its values', function (): void {
    $server = new ServerConfiguration(
        urlTemplate: 'https://{env}.example.com',
        variables: ['env' => new ServerVariable(defaultValue: '', enumValues: ['api', 'staging'])],
    );

    expect(fn (): string => $server->getUrl())
        ->toThrow(\InvalidArgumentException::class, "for server variable 'env'. Allowed values: [api, staging]");
});

test('bhv misc 156 the list of all generated servers keeps the order in which they are declared', function (): void {
    expect(array_map(fn (ServerConfiguration $server): string => $server->urlTemplate, Servers::all()))
        ->toBe(['/api/v3', 'https://{environment}.example.com/api/{version}', 'https://{tenant}.example.com/api']);
});

test('bhv misc 158 a server built with a fixed URL reports exactly that URL unchanged', function (): void {
    $server = new ServerConfiguration(urlTemplate: 'https://api.example.com/v1/fixed');

    expect($server->getUrl())->toBe('https://api.example.com/v1/fixed');
});
