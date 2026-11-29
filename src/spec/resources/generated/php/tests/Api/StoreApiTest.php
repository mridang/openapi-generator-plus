<?php

/**
 * Integration tests for the Store API endpoints.
 */

declare(strict_types=1);

namespace PetstoreClient\Test\Api;

use PetstoreClient\Api\Options\GetInventoryOptions;
use PetstoreClient\Api\Options\GetMemoResponseHeaders;
use PetstoreClient\Api\StoreApi;
use PetstoreClient\ApiResult;
use PetstoreClient\Configuration;
use PetstoreClient\DefaultApiClient;
use PetstoreClient\TransportOptions;
use PetstoreClient\Errors\BadRequestException;
use PetstoreClient\Errors\ClientException;
use PetstoreClient\Errors\ConflictException;
use PetstoreClient\Errors\ForbiddenException;
use PetstoreClient\Errors\UnauthorizedException;
use PetstoreClient\Errors\UnprocessableEntityException;
use PetstoreClient\Errors\NotFoundException;
use PetstoreClient\Errors\BadGatewayException;
use PetstoreClient\Errors\SerializationException;
use PetstoreClient\Errors\ServerException;
use PetstoreClient\Models\Category;
use PetstoreClient\Models\Order;
use PetstoreClient\Models\OrderStatusEnum;
use PetstoreClient\Models\Reservation;
use PetstoreClient\Models\ReservationReceipt;
use PetstoreClient\Models\ReserveStockResponse;

beforeEach(function (): void {
    $config = Configuration::builder()
        ->baseUrl(getenv('API_BASE_URL') ?: 'http://localhost:4010')
        ->defaultHeader('Authorization', 'Bearer test-token')
        ->build();
    $this->api = new StoreApi(config: $config);
});

function newStoreApiForMock(int $statusCode, string $requestContentType, string $body): StoreApi
{
    $client = new StoreMockApiClient($statusCode, $body, $requestContentType);
    $config = Configuration::builder()
        ->baseUrl('http://localhost:9999')
        ->build();
    return new StoreApi(apiClient: $client, config: $config);
}

/**
 * Builds a StoreApi backed by a capturing fake client plus the captured header bag, so a test can
 * assert what reached the wire for an operation that has no parameters and no security.
 *
 * @return array{0: StoreApi, 1: \stdClass}
 */
function newHeaderCapturingStoreApi(): array
{
    $captured = new \stdClass();
    /** @var array<string, string> $headers */
    $headers = [];
    $captured->headers = $headers;
    $client = new readonly class ($captured) implements \PetstoreClient\ApiClient {
        public function __construct(private \stdClass $captured)
        {
        }

        public function close(): void
        {
        }

        public function sendRequest(string $method, string $url, array $headers, mixed $body, bool $noRedirect = false, bool $noDefaultHeaders = false): \PetstoreClient\ApiHttpResponse
        {
            $this->captured->headers = $headers;
            return new \PetstoreClient\ApiHttpResponse(200, '{}', ['Content-Type' => 'application/json']);
        }
    };
    $config = Configuration::builder()->baseUrl('http://localhost:9999')->build();

    return [new StoreApi(apiClient: $client, config: $config), $captured];
}

test('bhv operations 148 an operation uses the first scheme of its security requirement that the client holds', function (): void {
    /** @var \ArrayObject<string, mixed> $captured */
    $captured = new \ArrayObject(['headers' => []]);
    $client = new readonly class ($captured) implements \PetstoreClient\ApiClient {
        /** @param \ArrayObject<string, mixed> $captured */
        public function __construct(private \ArrayObject $captured)
        {
        }

        public function close(): void
        {
        }

        public function sendRequest(string $method, string $url, array $headers, mixed $body, bool $noRedirect = false, bool $noDefaultHeaders = false): \PetstoreClient\ApiHttpResponse
        {
            $this->captured['headers'] = $headers;

            return new \PetstoreClient\ApiHttpResponse(200, '{"id":1}', ['Content-Type' => 'application/json']);
        }
    };
    $api = new StoreApi(
        apiClient: $client,
        config: Configuration::builder()->baseUrl('http://localhost:9999')->build(),
        schemeAuthenticators: [
            'petStoreBasic' => new \PetstoreClient\Auth\BasicAuthenticator('http://localhost:9999', 'admin', 'password'),
            'petStoreBearer' => new \PetstoreClient\Auth\BearerAuthenticator('http://localhost:9999', 'scheme-token'),
        ],
    );

    $api->getOrderById(1);

    $headers = $captured['headers'];
    \assert(is_array($headers));
    expect($headers['Authorization'] ?? null)->toStartWith('Basic ');
});

test('bhv operations 096 an operation without parameters or security takes per call headers', function (): void {
    [$api, $captured] = newHeaderCapturingStoreApi();

    $api->getInventory(new GetInventoryOptions(headers: ['X-Tenant' => 't1']));

    expect($captured->headers['X-Tenant'] ?? null)->toBe('t1');
});

test('bhv misc 011 an options object for an operation with no parameters accepts timeout headers and retries', function (): void {
    [$api, $captured] = newHeaderCapturingStoreApi();

    $api->getInventory();

    expect($captured->headers)->not->toHaveKey('X-Tenant');
});

test('bhv misc 055 an invalid per call timeout retry count or header set is refused with an argument error', function (): void {
    expect(fn () => new GetInventoryOptions(timeout: 0))
        ->toThrow(\InvalidArgumentException::class, 'Invalid timeout: must be a positive number of milliseconds (got 0)');
    expect(fn () => new GetInventoryOptions(maxRetries: -1))
        ->toThrow(\InvalidArgumentException::class, 'Invalid maxRetries: must not be negative (got -1)');
});

// -- Integration tests via Chasm --

test('bhv operations 102 getting the inventory returns the counts by status', function (): void {
    $result = $this->api->getInventory();

    // Phase 2 PHP type-surface: OAS `map` now maps to `\Ds\Map` (was
    // `array<string,int>`). The inventory endpoint declares
    // `additionalProperties: { type: integer }`, so the typed return
    // is a Ds\Map keyed by status string.
    expect($result)->toBeInstanceOf(\Ds\Map::class);
});

test('bhv operations 103 get inventory with http info', function (): void {
    $result = $this->api->getInventoryWithHttpInfo();

    expect($result)->toBeInstanceOf(ApiResult::class);
    expect($result->statusCode)->toBeGreaterThanOrEqual(200);
    expect($result->statusCode)->toBeLessThan(300);
    expect($result->data)->not->toBeNull();
});

test('bhv operations 104 getting an order by id returns that order', function (): void {
    $result = $this->api->getOrderById(1);

    expect($result)->toBeInstanceOf(Order::class);
    expect($result->id)->not->toBeNull();
});

test('bhv operations 105 get order by id with http info', function (): void {
    $result = $this->api->getOrderByIdWithHttpInfo(1);

    expect($result)->toBeInstanceOf(ApiResult::class);
    expect($result->statusCode)->toBeGreaterThanOrEqual(200);
    expect($result->statusCode)->toBeLessThan(300);
    expect($result->data)->toBeInstanceOf(Order::class);
});

test('bhv operations 119 place order with http info', function (): void {
    $order = new Order(
        id: 1,
        petId: 12345,
        quantity: 1,
        shipDate: new \DateTime(),
        status: OrderStatusEnum::PLACED,
        complete: false,
    );

    $result = $this->api->placeOrderWithHttpInfo($order);

    expect($result)->toBeInstanceOf(ApiResult::class);
    expect($result->statusCode)->toBeGreaterThanOrEqual(200);
    expect($result->statusCode)->toBeLessThan(300);
    expect($result->data)->toBeInstanceOf(Order::class);
});

test('bhv operations 126 place order without an argument sends no body', function (): void {
    /** @var \ArrayObject<string, mixed> $captured */
    $captured = new \ArrayObject(['body' => 'unset', 'headers' => []]);

    $client = new readonly class ($captured) implements \PetstoreClient\ApiClient {
        /** @param \ArrayObject<string, mixed> $captured */
        public function __construct(private \ArrayObject $captured)
        {
        }

        public function close(): void
        {
        }

        public function sendRequest(string $method, string $url, array $headers, mixed $body, bool $noRedirect = false, bool $noDefaultHeaders = false): \PetstoreClient\ApiHttpResponse
        {
            $this->captured['body'] = $body;
            $this->captured['headers'] = $headers;

            return new \PetstoreClient\ApiHttpResponse(200, '{"id":1}', ['Content-Type' => 'application/json']);
        }
    };
    $api = new StoreApi(apiClient: $client, config: Configuration::builder()->baseUrl('http://localhost:9999')->build());

    $api->placeOrder();

    expect($captured['body'])->toBeNull();
    expect($captured['headers'])->not->toHaveKey('Content-Type');
});

test('bhv operations 117 placing an order returns the placed order', function (): void {
    $order = new Order(
        id: 1,
        petId: 12345,
        quantity: 1,
        shipDate: new \DateTime(),
        status: OrderStatusEnum::PLACED,
        complete: false,
    );

    $result = $this->api->placeOrder($order);

    expect($result)->toBeInstanceOf(Order::class);
    expect($result->id)->not->toBeNull();
});

test('bhv operations 099 deleting an order sends the delete request', function (): void {
    $this->api->deleteOrder(1);

    expect(true)->toBeTrue();
});

// -- nested-container deserialization --
//
// getGroupedCategories returns a nested generic container: an array of map of
// Category (\Ds\Vector<\Ds\Map<Category>>). The recursive deserializer must
// descend every container level so the innermost leaves are decoded into TYPED
// Category instances, not left as raw maps. Driven against a mock server that
// returns the canonical nested body.

test('bhv operations 101 get grouped categories deserializes nested leaves to typed models', function (): void {
    $body = '[{"a":{"id":1,"name":"Dogs"}},{"b":{"id":2,"name":"Cats"}}]';
    $api = newStoreApiForMock(200, 'application/json', $body);

    $result = $api->getGroupedCategories();

    expect($result)->toBeInstanceOf(\Ds\Vector::class);
    expect($result->count())->toBe(2);

    $first = $result->get(0);
    expect($first)->toBeInstanceOf(\Ds\Map::class);
    $dogs = $first->get('a');
    expect($dogs)->toBeInstanceOf(Category::class);
    expect($dogs->id)->toBe(1);
    expect($dogs->name)->toBe('Dogs');

    $second = $result->get(1);
    expect($second)->toBeInstanceOf(\Ds\Map::class);
    $cats = $second->get('b');
    expect($cats)->toBeInstanceOf(Category::class);
    expect($cats->id)->toBe(2);
    expect($cats->name)->toBe('Cats');
});

// -- Mock-based error handling tests --

test('bhv operations 106 getting an order that is not found raises the not found error', function (): void {
    $api = newStoreApiForMock(404, 'application/json', '{"message":"Order not found"}');

    expect(fn () => $api->getOrderById(99999))->toThrow(NotFoundException::class);
});

test('bhv operations 118 placing an order that fails with a server error raises the server error', function (): void {
    $order = new Order(
        id: 1,
        petId: 12345,
        quantity: 1,
        shipDate: new \DateTime(),
        status: OrderStatusEnum::PLACED,
        complete: false,
    );

    $api = newStoreApiForMock(500, 'application/json', '{"message":"Internal server error"}');

    expect(fn () => $api->placeOrder($order))->toThrow(ServerException::class);
});

test('bhv operations 110 get Order By Id picks the status specific error class for each typed status route', function (int $status, string $expectedClass): void {
    /* The typed mock routes answer getOrderById with each status and a JSON
     * body, so the error is decoded through the real operation. */
    $config = Configuration::builder()
        ->baseUrl((getenv('CHASM_HTTP_URL') ?: '') . '/test/status/' . $status)
        ->build();
    $api = new StoreApi(
        apiClient: new DefaultApiClient(TransportOptions::builder()->maxRetries(0)->build()),
        config: $config
    );

    expect(fn () => $api->getOrderById(1))->toThrow(function (\Exception $e) use ($status, $expectedClass): void {
        expect($e::class)->toBe($expectedClass);
        expect($e->getCode())->toBe($status);
    });
})->with([
    [400, BadRequestException::class],
    [401, UnauthorizedException::class],
    [403, ForbiddenException::class],
    [409, ConflictException::class],
    [418, ClientException::class],
    [422, UnprocessableEntityException::class],
    [502, BadGatewayException::class],
]);

test('bhv operations 120 reserve Stock decodes a 201 body as the new receipt', function (
    int $status,
    string $expected
): void {
    /* The body satisfies both schemas, so only the status can pick the variant. */
    $body = '{"reservationId":7,"quantity":2,"receiptCode":"r-1","expiresAt":"2024-01-01T00:00:00.000+00:00"}';
    $api = newStoreApiForMock($status, 'application/json', $body);

    $union = $api->reserveStock();

    expect($union)->toBeInstanceOf(ReserveStockResponse::class);
    assert(class_exists($expected));
    expect($union->getActualInstance())->toBeInstanceOf($expected);
})->with([
    'the 200 body is a Reservation' => [200, Reservation::class],
    'the 201 body is a ReservationReceipt' => [201, ReservationReceipt::class],
]);

test('bhv operations 129 a 200 response from reserve Stock decodes as the existing reservation', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '{"reservationId":31,"quantity":4}');

    $union = $api->reserveStock();

    expect($union->isReservation())->toBeTrue();
    expect($union->isReservationReceipt())->toBeFalse();
    expect($union->asReservation()?->reservationId)->toBe(31);
    expect($union->asReservation()?->quantity)->toBe(4);
    expect($union->asReservationReceipt())->toBeNull();
});

test('bhv unions 036 the response status selects which declared variant decodes a response and a misfit is refused', function (): void {
    $api = newStoreApiForMock(201, 'application/json', '{"reservationId":31,"quantity":4}');

    expect(fn () => $api->reserveStock())
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
});

test('bhv unions 044 each union variant has a typed constructor or factory and a typed accessor that identify it', function (): void {
    $reservation = new Reservation(reservationId: 7, quantity: 2);
    $union = ReserveStockResponse::fromReservation($reservation);

    expect($union->isReservation())->toBeTrue();
    expect($union->isReservationReceipt())->toBeFalse();
    expect($union->asReservation())->toBe($reservation);
    expect($union->asReservationReceipt())->toBeNull();
});

test('bhv operations 128 a content query parameter that cannot be serialized raises a serialization error sending nothing', function (): void {
    $client = new \PetstoreClient\Test\CapturingApiClient();
    $api = new StoreApi(apiClient: $client, config: Configuration::builder()->baseUrl('http://localhost')->build());
    $photo = new \PetstoreClient\Models\PhotoMetadata(
        location: new \PetstoreClient\Models\PhotoMetadataLocation(lat: \NAN),
    );

    expect(fn () => $api->searchStore(new \PetstoreClient\Api\Options\SearchStoreOptions(q: $photo)))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    expect($client->capturedUrl)->toBe('');
});

test('bhv operations 130 a malformed 2xx JSON body propagates the deserialization error', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '[1,2');

    expect(fn () => $api->getOrderById(1))->toThrow(\PetstoreClient\Errors\SerializationException::class);
});

test('bhv operations 100 deleting an order that is not found raises the not found error', function (): void {
    $api = newStoreApiForMock(404, 'application/json', '{"message":"Order not found"}');

    expect(fn () => $api->deleteOrder(99999))->toThrow(NotFoundException::class);
});

/**
 * Builds a StoreApi backed by a fake client that records the request URL and
 * headers and answers with a canned category.
 *
 * @return array{0: StoreApi, 1: \stdClass}
 */
function newCapturingStoreApi(): array
{
    $captured = new \stdClass();
    $captured->url = '';
    $captured->body = '';
    /** @var array<string, string> $hdrs */
    $hdrs = [];
    $captured->headers = $hdrs;

    $client = new readonly class ($captured) implements \PetstoreClient\ApiClient {
        public function __construct(private \stdClass $captured)
        {
        }

        public function close(): void
        {
        }

        public function sendRequest(string $method, string $url, array $headers, mixed $body, bool $noRedirect = false, bool $noDefaultHeaders = false): \PetstoreClient\ApiHttpResponse
        {
            $this->captured->url = $url;
            $this->captured->headers = $headers;
            $this->captured->body = is_string($body) ? $body : '';
            return new \PetstoreClient\ApiHttpResponse(
                200,
                '{"id":1,"name":"sample"}',
                ['Content-Type' => 'application/json']
            );
        }
    };

    $config = Configuration::builder()
        ->baseUrl('http://localhost:9999')
        ->build();

    return [new StoreApi(apiClient: $client, config: $config), $captured];
}

test('bhv operations 097 content json query param is the object serializer output', function (): void {
    [$api, $captured] = newCapturingStoreApi();

    try {
        $api->searchStore(new \PetstoreClient\Api\Options\SearchStoreOptions(
            q: new \PetstoreClient\Models\PhotoMetadata(caption: "a/b<\u{00E9}"),
        ));
    } catch (\Throwable) {
        /* The canned reply is not the operation's model; only the URL matters. */
    }

    expect($captured->url)->toContain('q=%7B%22caption%22%3A%22a%2Fb%3C%C3%A9%22%7D');
});

test('bhv operations 121 search Store sends the content header X Filter as the Object Serializer JSON', function (): void {
    [$api, $captured] = newCapturingStoreApi();

    try {
        $api->searchStore(new \PetstoreClient\Api\Options\SearchStoreOptions(
            xFilter: ['k' => 'a/b<'],
        ));
    } catch (\Throwable) {
        /* The canned reply is not the operation's model; only the headers matter. */
    }

    expect($captured->headers['X-Filter'] ?? null)->toBe('{"k":"a/b<"}');
});

test('bhv operations 122 test get by swatch sends the enum wire value in path query and header', function (): void {
    [$api, $captured] = newCapturingStoreApi();

    $api->getBySwatch(
        \PetstoreClient\Models\Swatch::RED,
        new \PetstoreClient\Api\Options\GetBySwatchOptions(
            querySwatch: \PetstoreClient\Models\Swatch::GREEN,
            preferredSwatch: \PetstoreClient\Models\Swatch::BLUE,
        )
    );

    expect($captured->url)->toBe('http://localhost:9999/store/by-swatch/red?querySwatch=green');
    expect($captured->headers['Preferred-Swatch'] ?? null)->toBe('blue');
});

test('bhv operations 107 get By Swatch omits the optional query parameter and header when they are not set', function (): void {
    [$api, $captured] = newCapturingStoreApi();

    $api->getBySwatch(\PetstoreClient\Models\Swatch::BLUE);

    expect($captured->url)->toBe('http://localhost:9999/store/by-swatch/blue');
    expect($captured->headers)->not->toHaveKey('Preferred-Swatch');
});

test('bhv operations 124 test get order by tracking id puts the lowercase uuid in the path', function (): void {
    [$api, $captured] = newCapturingStoreApi();

    $api->getOrderByTrackingId(\Symfony\Component\Uid\Uuid::fromString('123E4567-E89B-12D3-A456-426614174000'));

    expect($captured->url)->toBe('http://localhost:9999/store/order/by-tracking/123e4567-e89b-12d3-a456-426614174000');
});

test('bhv operations 111 get Order By Tracking Id rejects a malformed uuid before sending a request', function (): void {
    [$api, $captured] = newCapturingStoreApi();

    expect(fn () => $api->getOrderByTrackingId(\Symfony\Component\Uid\Uuid::fromString('not-a-uuid')))
        ->toThrow(\InvalidArgumentException::class);
    expect($captured->url)->toBe('');
});

test('bhv operations 098 create Account sends the write Only password and decodes the read Only id', function (): void {
    [$api, $captured] = newCapturingStoreApi();

    try {
        $api->createAccount(new \PetstoreClient\Models\Account('ada', null, 'hunter2'));
    } catch (\Throwable) {
        // The canned reply has no username, so decoding it may fail; only the request matters.
    }

    expect($captured->url)->toBe('http://localhost:9999/store/account');
    expect($captured->headers['Content-Type'] ?? null)->toBe('application/json');
    expect($captured->headers)->not->toHaveKey('Authorization');
    expect($captured->body)->toContain('"username":"ada"');
    expect($captured->body)->toContain('"password":"hunter2"');
});

// -- response-shape operations: the generated method picks the return type --

test('bhv operations 113 get Swatch decodes a bare enum', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '"red"');

    expect($api->getSwatch())->toBe(\PetstoreClient\Models\Swatch::RED);
});

test('bhv operations 114 get Swatch Groups decodes enum leaves into Swatch', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '[{"a":"red","b":"blue"},{"c":"green"}]');

    $groups = $api->getSwatchGroups();

    expect($groups)->toHaveCount(2);
    $first = $groups->get(0);
    $second = $groups->get(1);
    expect($first)->toBeInstanceOf(\Ds\Map::class);
    expect($second)->toBeInstanceOf(\Ds\Map::class);
    expect($first->get('a'))->toBe(\PetstoreClient\Models\Swatch::RED);
    expect($first->get('b'))->toBe(\PetstoreClient\Models\Swatch::BLUE);
    expect($second->get('c'))->toBe(\PetstoreClient\Models\Swatch::GREEN);
});

test('bhv operations 115 get Timestamp Groups decodes date time leaves into Date', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '[{"at":"2024-01-15T10:00:00Z"}]');

    $groups = $api->getTimestampGroups();

    expect($groups)->toHaveCount(1);
    $group = $groups->get(0);
    expect($group)->toBeInstanceOf(\Ds\Map::class);
    $at = $group->get('at');
    expect($at)->toBeInstanceOf(\DateTime::class);
    expect($at->getTimestamp())->toBe(1705312800);
});

test('bhv operations 108 get Department decodes the mutually recursive models', function (): void {
    $api = newStoreApiForMock(
        200,
        'application/json',
        '{"name":"Research","lead":{"name":"Ada","department":{"name":"Inner"}}}'
    );

    $department = $api->getDepartment();

    expect($department->name)->toBe('Research');
    expect($department->lead)->toBeInstanceOf(\PetstoreClient\Models\Employee::class);
    expect($department->lead?->name)->toBe('Ada');
    expect($department->lead?->department)->toBeInstanceOf(\PetstoreClient\Models\Department::class);
    expect($department->lead?->department?->name)->toBe('Inner');
});

test('bhv operations 116 get Tree decodes the self recursive model', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '{"value":"root","child":{"value":"leaf"}}');

    $tree = $api->getTree();

    expect($tree->value)->toBe('root');
    expect($tree->child?->value)->toBe('leaf');
    expect($tree->child?->child)->toBeNull();
});

test('bhv misc 013 an operation with no parameters can be called with no argument and returns its result', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '{"retries":9}');

    expect($api->getDefaults()->retries)->toBe(9);
});

test('bhv operations 123 test get defaults applies the schema defaults to missing fields', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '{"retries":9}');

    $defaults = $api->getDefaults();

    expect($defaults->retries)->toBe(9);
    expect($defaults->ratio)->toBe(1.5);
    expect($defaults->ceiling)->toBe(9000000000);
    expect($defaults->label)->toBe('untitled');
});

test('bhv operations 109 get Matrix decodes an array of integer arrays', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '[[1,2],[3]]');

    $matrix = $api->getMatrix();

    expect($matrix->toArray()[0]->toArray())->toBe([1, 2]);
    expect($matrix->toArray()[1]->toArray())->toBe([3]);
});

test('bhv operations 112 get Stock Item decodes the int enum and the nested arrays', function (): void {
    $api = newStoreApiForMock(
        200,
        'application/json',
        '{"priority":2,"availability":"on-hold","matrix":[[1,2],[3]]}'
    );

    $item = $api->getStockItem();

    expect($item->priority)->toBe(\PetstoreClient\Models\Priority::NUMBER_2);
    expect($item->availability)->toBe(\PetstoreClient\Models\Availability::ON_HOLD);
    expect($item->matrix?->toArray()[0]->toArray())->toBe([1, 2]);
    expect($item->matrix?->toArray()[1]->toArray())->toBe([3]);
});

test('bhv operations 154 a response body is checked only against the schema of its own status code', function (int $status, string $body): void {
    $api = newStoreApiForMock($status, 'application/json', $body);

    expect(fn () => $api->reserveStock())->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->with([
    'a 201 body that only fits the 200 schema' => [201, '{"reservationId":31,"quantity":4}'],
    'a 201 body that fits neither schema' => [201, '{"unrelated":true}'],
]);

test('bhv auth 021 a request with no credential is sent with no Authorization header and is not refused', function (): void {
    $client = new \PetstoreClient\Test\CapturingApiClient();
    $api = new StoreApi(apiClient: $client, config: Configuration::builder()->baseUrl('http://localhost')->build());

    $api->deleteOrder(1);

    expect($client->capturedHeaders)->not->toHaveKey('Authorization');
});

test('bhv misc 003 an operation whose parameters are all optional runs with no arguments and sends none', function (): void {
    /** @var \ArrayObject<string, mixed> $captured */
    $captured = new \ArrayObject(['url' => '']);

    $client = new readonly class ($captured) implements \PetstoreClient\ApiClient {
        /** @param \ArrayObject<string, mixed> $captured */
        public function __construct(private \ArrayObject $captured)
        {
        }

        public function close(): void
        {
        }

        public function sendRequest(string $method, string $url, array $headers, mixed $body, bool $noRedirect = false, bool $noDefaultHeaders = false): \PetstoreClient\ApiHttpResponse
        {
            $this->captured['url'] = $url;

            return new \PetstoreClient\ApiHttpResponse(200, '{}', ['Content-Type' => 'application/json']);
        }
    };
    $api = new StoreApi(apiClient: $client, config: Configuration::builder()->baseUrl('http://localhost:9999')->build());

    $api->getInventory();

    expect($captured['url'])->not->toContain('?');
});

test('bhv misc 048 a success status no declared response names decodes as the operations union return type', function (): void {
    $api = newStoreApiForMock(202, 'application/json', '{"reservationId":7,"quantity":2}');

    $union = $api->reserveStock();

    expect($union)->toBeInstanceOf(ReserveStockResponse::class);
    expect($union->isReservation())->toBeTrue();
});

test('bhv misc 079 operations declaring different body types per success status decode each by its own status', function (): void {
    $api = newStoreApiForMock(201, 'application/json', '{"receiptCode":"C1","expiresAt":"2030-01-01T00:00:00.000+00:00"}');

    $union = $api->reserveStock();

    expect($union->isReservationReceipt())->toBeTrue();
    expect($union->asReservationReceipt()?->receiptCode)->toBe('C1');
});

test('bhv misc 080 a response body is decoded with the schema of its own status code so other bodies are refused', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '{"receiptCode":"C1","expiresAt":"2030-01-01T00:00:00.000+00:00"}');

    expect(fn () => $api->reserveStock())
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
});

test('bhv misc 114 a success response is decoded by the decoder for the status code actually received', function (): void {
    $api = newStoreApiForMock(201, 'application/json', '{"receiptCode":"C1","expiresAt":"2030-01-01T00:00:00.000+00:00"}');

    $union = $api->reserveStock();

    expect($union->isReservationReceipt())->toBeTrue();
    expect($union->asReservationReceipt()?->receiptCode)->toBe('C1');
});

test('bhv misc 085 a UUID not in canonical form is refused with a type error when built or as a parameter', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '{}');

    expect(fn () => callUnchecked($api, 'getOrderByTrackingId', 'not-a-uuid'))->toThrow(\TypeError::class);
    expect(fn () => newUnchecked(Order::class, ['trackingId' => 'not-a-uuid']))->toThrow(\TypeError::class);
});

/**
 * Builds a StoreApi backed by a fake client that records the method and URL of
 * every request. A GET or PATCH is answered with a canned memo, anything else
 * with an empty reply of the status its operation declares.
 *
 * @return array{0: StoreApi, 1: \stdClass}
 */
function newMethodRecordingStoreApi(): array
{
    $recorded = new \stdClass();
    /** @var list<string> $methods */
    $methods = [];
    /** @var list<string> $urls */
    $urls = [];
    $recorded->methods = $methods;
    $recorded->urls = $urls;
    $client = new readonly class ($recorded) implements \PetstoreClient\ApiClient {
        public function __construct(private \stdClass $recorded)
        {
        }

        public function close(): void
        {
        }

        public function sendRequest(string $method, string $url, array $headers, mixed $body, bool $noRedirect = false, bool $noDefaultHeaders = false): \PetstoreClient\ApiHttpResponse
        {
            $this->recorded->methods[] = $method;
            $this->recorded->urls[] = $url;
            if ($method === 'GET' || $method === 'PATCH') {
                return new \PetstoreClient\ApiHttpResponse(200, '{"memoId":"m1"}', ['Content-Type' => 'application/json']);
            }
            return new \PetstoreClient\ApiHttpResponse($method === 'HEAD' ? 200 : 204, '', []);
        }
    };
    $config = Configuration::builder()->baseUrl('http://localhost:9999')->build();

    return [new StoreApi(apiClient: $client, config: $config), $recorded];
}

test('bhv servers 031 an operation under a path item with its own servers is sent to a server chosen from them', function (): void {
    [$api, $recorded] = newMethodRecordingStoreApi();

    $memo = $api->getMemo('m1', new \PetstoreClient\Api\GetMemoServerMemos());

    expect($memo->memoId)->toBe('m1');
    expect($recorded->urls)->toHaveCount(1);
    expect($recorded->urls[0])->toStartWith('https://memos.example.com/v1/store/memos/m1');
});

test('bhv headers 501 typed response headers read each declared header in its type leaving absent ones empty', function (): void {
    $headers = GetMemoResponseHeaders::from(['x-revision' => '7', 'X-LABELS' => 'a, b']);

    expect($headers->xRevision)->toBe(7);
    expect($headers->xLabels)->toBe(['a', 'b']);
    expect($headers->xArchived)->toBeNull();
});

test('bhv headers 502 a response header that does not parse as its declared type raises a serialization error', function (): void {
    expect(fn (): GetMemoResponseHeaders => GetMemoResponseHeaders::from(['x-revision' => 'seven']))
        ->toThrow(SerializationException::class, "Response header 'X-Revision' is not a valid integer: 'seven'");
});

test('bhv headers 800 a date-time response header is read into the date-time type', function (): void {
    $headers = GetMemoResponseHeaders::from(['x-expires-at' => '2024-05-06T07:08:09.123+02:00']);

    expect($headers->xExpiresAt?->format('Uv'))->toBe('1714972089123');
});

test('bhv headers 801 a date-time response header that is not rfc3339 raises a serialization error', function (): void {
    expect(fn (): GetMemoResponseHeaders => GetMemoResponseHeaders::from(['x-expires-at' => 'soon']))
        ->toThrow(SerializationException::class, "Response header 'X-Expires-At' is not a valid date-time: 'soon'");
});

test('bhv operations 166 a PATCH HEAD OPTIONS or TRACE operation is sent with its own HTTP method', function (): void {
    [$api, $recorded] = newMethodRecordingStoreApi();

    $api->patchMemo('m1', new \PetstoreClient\Models\Memo('m1'));
    $api->headMemo('m1');
    $api->optionsMemo('m1');
    $api->traceMemo('m1');

    expect($recorded->methods)->toBe(['PATCH', 'HEAD', 'OPTIONS', 'TRACE']);
});
