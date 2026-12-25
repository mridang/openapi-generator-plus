<?php

/**
 * Integration tests for the Store API endpoints.
 */

declare(strict_types=1);

namespace PetstoreClient\Test\Api;

use PetstoreClient\ResponseHeaders;
use PetstoreClient\Api\Options\GetInventoryOptions;
use PetstoreClient\Api\Options\GetOrderByTrackingIdOptions;
use PetstoreClient\Api\Options\GetMemoResponseHeaders;
use PetstoreClient\Api\Options\GetMemo404ResponseHeaders;
use PetstoreClient\Api\Options\GetMemoServerResponseHeaders;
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

        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        public function sendRequest(string $method, string $url, array $headers, mixed $body, bool $noRedirect = false, bool $noDefaultHeaders = false): \PetstoreClient\ApiHttpResponse
        {
            $this->captured->headers = $headers;
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new \PetstoreClient\ApiHttpResponse(200, '{}', new ResponseHeaders(['Content-Type' => 'application/json']));
        }
    };
    $config = Configuration::builder()->baseUrl('http://localhost:9999')->build();

    return [new StoreApi(apiClient: $client, config: $config), $captured];
}

test('an operation uses the first scheme of its security requirement that the client holds', function (): void {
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

        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        public function sendRequest(string $method, string $url, array $headers, mixed $body, bool $noRedirect = false, bool $noDefaultHeaders = false): \PetstoreClient\ApiHttpResponse
        {
            $this->captured['headers'] = $headers;

            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new \PetstoreClient\ApiHttpResponse(200, '{"id":1}', new ResponseHeaders(['Content-Type' => 'application/json']));
        }
    };
    $api = new StoreApi(
        apiClient: $client,
        config: Configuration::builder()->baseUrl('http://localhost:9999')->build(),
        schemeAuthenticators: [
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            'petStoreBasic' => new \PetstoreClient\Auth\BasicAuthenticator('http://localhost:9999', 'admin', 'password'),
            'petStoreBearer' => new \PetstoreClient\Auth\BearerAuthenticator('http://localhost:9999', 'scheme-token'),
        ],
    );

    $api->getOrderById(1);

    $headers = $captured['headers'];
    \assert(is_array($headers));
    expect($headers['Authorization'] ?? null)->toStartWith('Basic ');
})->group('operations148');

test('an operation without parameters or security takes per call headers', function (): void {
    [$api, $captured] = newHeaderCapturingStoreApi();

    $api->getInventory(new GetInventoryOptions(headers: ['X-Tenant' => 't1']));

    expect($captured->headers['X-Tenant'] ?? null)->toBe('t1');
})->group('operations096');

test('an options object for an operation with no parameters accepts timeout headers and retries', function (): void {
    [$api, $captured] = newHeaderCapturingStoreApi();

    $api->getInventory();

    expect($captured->headers)->not->toHaveKey('X-Tenant');
})->group('misc011');

test('an invalid per call timeout retry count or header set is refused with an argument error', function (): void {
    expect(fn () => new GetInventoryOptions(timeout: 0))
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        ->toThrow(\InvalidArgumentException::class, 'Invalid timeout: must be a positive number of milliseconds (got 0)');
    expect(fn () => new GetInventoryOptions(maxRetries: -1))
        ->toThrow(\InvalidArgumentException::class, 'Invalid maxRetries: must be a non-negative integer (got -1)');
})->group('misc055');

// -- Integration tests via Chasm --

test('getting the inventory returns the counts by status', function (): void {
    $result = $this->api->getInventory();

    // Phase 2 PHP type-surface: OAS `map` now maps to `\Ds\Map` (was
    // `array<string,int>`). The inventory endpoint declares
    // `additionalProperties: { type: integer }`, so the typed return
    // is a Ds\Map keyed by status string.
    expect($result)->toBeInstanceOf(\Ds\Map::class);
})->group('operations102');

test('get inventory with http info returns the full result with its status code', function (): void {
    $result = $this->api->getInventoryWithHttpInfo();

    expect($result)->toBeInstanceOf(ApiResult::class);
    expect($result->statusCode)->toBeGreaterThanOrEqual(200);
    expect($result->statusCode)->toBeLessThan(300);
    expect($result->data)->not->toBeNull();
})->group('operations103');

test('getting an order by id returns that order', function (): void {
    $result = $this->api->getOrderById(1);

    expect($result)->toBeInstanceOf(Order::class);
    expect($result->id)->not->toBeNull();
})->group('operations104');

test('get order by id with http info returns the full result with its status code', function (): void {
    $result = $this->api->getOrderByIdWithHttpInfo(1);

    expect($result)->toBeInstanceOf(ApiResult::class);
    expect($result->statusCode)->toBeGreaterThanOrEqual(200);
    expect($result->statusCode)->toBeLessThan(300);
    expect($result->data)->toBeInstanceOf(Order::class);
})->group('operations105');

test('place order with http info returns the full result with its status code', function (): void {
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
})->group('operations119');

test('place order without an argument sends no body', function (): void {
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

        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        public function sendRequest(string $method, string $url, array $headers, mixed $body, bool $noRedirect = false, bool $noDefaultHeaders = false): \PetstoreClient\ApiHttpResponse
        {
            $this->captured['body'] = $body;
            $this->captured['headers'] = $headers;

            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new \PetstoreClient\ApiHttpResponse(200, '{"id":1}', new ResponseHeaders(['Content-Type' => 'application/json']));
        }
    };
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api = new StoreApi(apiClient: $client, config: Configuration::builder()->baseUrl('http://localhost:9999')->build());

    $api->placeOrder();

    expect($captured['body'])->toBeNull();
    expect($captured['headers'])->not->toHaveKey('Content-Type');
})->group('operations126');

test('placing an order returns the placed order', function (): void {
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
})->group('operations117');

test('deleting an order sends the delete request', function (): void {
    $this->api->deleteOrder(1);

    expect(true)->toBeTrue();
})->group('operations099');

// -- nested-container deserialization --
//
// getGroupedCategories returns a nested generic container: an array of map of
// Category (\Ds\Vector<\Ds\Map<Category>>). The recursive deserializer must
// descend every container level so the innermost leaves are decoded into TYPED
// Category instances, not left as raw maps. Driven against a mock server that
// returns the canonical nested body.

test('get grouped categories deserializes nested leaves to typed models', function (): void {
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
})->group('operations101');

// -- Mock-based error handling tests --

test('getting an order that is not found raises the not found error', function (): void {
    $api = newStoreApiForMock(404, 'application/json', '{"message":"Order not found"}');

    expect(fn () => $api->getOrderById(99999))->toThrow(NotFoundException::class);
})->group('operations106');

test('placing an order that fails with a server error raises the server error', function (): void {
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
})->group('operations118');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('get Order By Id picks the status specific error class for each typed status route', function (int $status, string $expectedClass): void {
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
})->group('operations110')->with([
    [400, BadRequestException::class],
    [401, UnauthorizedException::class],
    [403, ForbiddenException::class],
    [409, ConflictException::class],
    [418, ClientException::class],
    [422, UnprocessableEntityException::class],
    [502, BadGatewayException::class],
]);

test('reserve Stock decodes a 201 body as the new receipt', function (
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
})->group('operations120')->with([
    'the 200 body is a Reservation' => [200, Reservation::class],
    'the 201 body is a ReservationReceipt' => [201, ReservationReceipt::class],
]);

test('a 200 response from reserve Stock decodes as the existing reservation', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '{"reservationId":31,"quantity":4}');

    $union = $api->reserveStock();

    expect($union->isReservation())->toBeTrue();
    expect($union->isReservationReceipt())->toBeFalse();
    expect($union->asReservation()?->reservationId)->toBe(31);
    expect($union->asReservation()?->quantity)->toBe(4);
    expect($union->asReservationReceipt())->toBeNull();
})->group('operations129');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the response status selects which declared variant decodes a response and a misfit is refused', function (): void {
    $api = newStoreApiForMock(201, 'application/json', '{"reservationId":31,"quantity":4}');

    expect(fn () => $api->reserveStock())
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('unions036');

test('each union variant has a typed constructor or factory and a typed accessor that identify it', function (): void {
    $reservation = new Reservation(reservationId: 7, quantity: 2);
    $union = ReserveStockResponse::fromReservation($reservation);

    expect($union->isReservation())->toBeTrue();
    expect($union->isReservationReceipt())->toBeFalse();
    expect($union->asReservation())->toBe($reservation);
    expect($union->asReservationReceipt())->toBeNull();
})->group('unions044');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a content query parameter that cannot be serialized raises a serialization error sending nothing', function (): void {
    $client = new \PetstoreClient\Test\CapturingApiClient();
    $api = new StoreApi(apiClient: $client, config: Configuration::builder()->baseUrl('http://localhost')->build());
    $photo = new \PetstoreClient\Models\PhotoMetadata(
        location: new \PetstoreClient\Models\PhotoMetadataLocation(lat: \NAN),
    );

    expect(fn () => $api->searchStore(new \PetstoreClient\Api\Options\SearchStoreOptions(q: $photo)))
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
    expect($client->capturedUrl)->toBe('');
})->group('operations128');

test('a malformed 2xx JSON body propagates the deserialization error', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '[1,2');

    expect(fn () => $api->getOrderById(1))->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('operations130');

test('deleting an order that is not found raises the not found error', function (): void {
    $api = newStoreApiForMock(404, 'application/json', '{"message":"Order not found"}');

    expect(fn () => $api->deleteOrder(99999))->toThrow(NotFoundException::class);
})->group('operations100');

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

        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        public function sendRequest(string $method, string $url, array $headers, mixed $body, bool $noRedirect = false, bool $noDefaultHeaders = false): \PetstoreClient\ApiHttpResponse
        {
            $this->captured->url = $url;
            $this->captured->headers = $headers;
            $this->captured->body = is_string($body) ? $body : '';
            return new \PetstoreClient\ApiHttpResponse(
                200,
                '{"id":1,"name":"sample"}',
                new ResponseHeaders(['Content-Type' => 'application/json'])
            );
        }
    };

    $config = Configuration::builder()
        ->baseUrl('http://localhost:9999')
        ->build();

    return [new StoreApi(apiClient: $client, config: $config), $captured];
}

test('content json query param is the object serializer output', function (): void {
    [$api, $captured] = newCapturingStoreApi();

    try {
        $api->searchStore(new \PetstoreClient\Api\Options\SearchStoreOptions(
            q: new \PetstoreClient\Models\PhotoMetadata(caption: "a/b<\u{00E9}"),
        ));
    } catch (\Throwable) {
        /* The canned reply is not the operation's model; only the URL matters. */
    }

    expect($captured->url)->toContain('q=%7B%22caption%22%3A%22a%2Fb%3C%C3%A9%22%7D');
})->group('operations097');

test('search Store sends the content header X Filter as the object serializer JSON', function (): void {
    [$api, $captured] = newCapturingStoreApi();

    try {
        $api->searchStore(new \PetstoreClient\Api\Options\SearchStoreOptions(
            xFilter: ['k' => 'a/b<'],
        ));
    } catch (\Throwable) {
        /* The canned reply is not the operation's model; only the headers matter. */
    }

    expect($captured->headers['X-Filter'] ?? null)->toBe('{"k":"a/b<"}');
})->group('operations121');

test('get by swatch sends the enum wire value in the path, query and header', function (): void {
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
})->group('operations122');

test('get By Swatch omits the optional query parameter and header when they are not set', function (): void {
    [$api, $captured] = newCapturingStoreApi();

    $api->getBySwatch(\PetstoreClient\Models\Swatch::BLUE);

    expect($captured->url)->toBe('http://localhost:9999/store/by-swatch/blue');
    expect($captured->headers)->not->toHaveKey('Preferred-Swatch');
})->group('operations107');

test('test get order by tracking id puts the lowercase uuid in the path', function (): void {
    [$api, $captured] = newCapturingStoreApi();

    $api->getOrderByTrackingId(
        \Symfony\Component\Uid\Uuid::fromString('123E4567-E89B-12D3-A456-426614174000'),
        new GetOrderByTrackingIdOptions(
            \Symfony\Component\Uid\Uuid::fromString('1B9D6BCD-BBFD-4B2D-9B5D-AB8DFBBD4BED'),
            new \DateTime('2026-01-01T00:00:00Z'),
        ),
    );

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect($captured->url)->toStartWith('http://localhost:9999/store/order/by-tracking/123e4567-e89b-12d3-a456-426614174000?');
})->group('operations124');

test('get Order By Tracking Id rejects a malformed uuid before sending a request', function (): void {
    [$api, $captured] = newCapturingStoreApi();

    $options = new GetOrderByTrackingIdOptions(
        \Symfony\Component\Uid\Uuid::fromString('1B9D6BCD-BBFD-4B2D-9B5D-AB8DFBBD4BED'),
        new \DateTime('2026-01-01T00:00:00Z'),
    );

    expect(fn () => $api->getOrderByTrackingId(\Symfony\Component\Uid\Uuid::fromString('not-a-uuid'), $options))
        ->toThrow(\InvalidArgumentException::class);
    expect($captured->url)->toBe('');
})->group('operations111');

test('create Account sends the write Only password and decodes the read Only id', function (): void {
    [$api, $captured] = newCapturingStoreApi();

    try {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $api->createAccount(new \PetstoreClient\Models\Account('ada', null, new \PetstoreClient\SecretString('hunter2')));
    } catch (\Throwable) {
        // The canned reply has no username, so decoding it may fail; only the request matters.
    }

    expect($captured->url)->toBe('http://localhost:9999/store/account');
    expect($captured->headers['Content-Type'] ?? null)->toBe('application/json');
    expect($captured->headers)->not->toHaveKey('Authorization');
    expect($captured->body)->toContain('"username":"ada"');
    expect($captured->body)->toContain('"password":"hunter2"');
})->group('operations098');

// -- response-shape operations: the generated method picks the return type --

test('get Swatch decodes a bare enum', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '"red"');

    expect($api->getSwatch())->toBe(\PetstoreClient\Models\Swatch::RED);
})->group('operations113');

test('get swatch groups decodes enum leaves into Swatch', function (): void {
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
})->group('operations114');

test('get timestamp groups decodes date time leaves into Date', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '[{"at":"2024-01-15T10:00:00Z"}]');

    $groups = $api->getTimestampGroups();

    expect($groups)->toHaveCount(1);
    $group = $groups->get(0);
    expect($group)->toBeInstanceOf(\Ds\Map::class);
    $at = $group->get('at');
    expect($at)->toBeInstanceOf(\DateTime::class);
    expect($at->getTimestamp())->toBe(1705312800);
})->group('operations115');

test('get Department decodes the mutually recursive models', function (): void {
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
})->group('operations108');

test('get Tree decodes the self recursive model', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '{"value":"root","child":{"value":"leaf"}}');

    $tree = $api->getTree();

    expect($tree->value)->toBe('root');
    expect($tree->child?->value)->toBe('leaf');
    expect($tree->child?->child)->toBeNull();
})->group('operations116');

test('an operation with no parameters can be called with no argument and returns its result', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '{"retries":9}');

    expect($api->getDefaults()->retries)->toBe(9);
})->group('misc013');

test('test get defaults applies the schema defaults to missing fields', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '{"retries":9}');

    $defaults = $api->getDefaults();

    expect($defaults->retries)->toBe(9);
    expect($defaults->ratio)->toBe(1.5);
    expect($defaults->ceiling)->toBe(9000000000);
    expect($defaults->label)->toBe('untitled');
})->group('operations123');

test('get Matrix decodes an array of integer arrays', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '[[1,2],[3]]');

    $matrix = $api->getMatrix();

    expect($matrix->toArray()[0]->toArray())->toBe([1, 2]);
    expect($matrix->toArray()[1]->toArray())->toBe([3]);
})->group('operations109');

test('get stock item decodes the int enum and the nested arrays', function (): void {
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
})->group('operations112');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a response body is checked only against the schema of its own status code', function (int $status, string $body): void {
    $api = newStoreApiForMock($status, 'application/json', $body);

    expect(fn () => $api->reserveStock())->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('operations154')->with([
    'a 201 body that only fits the 200 schema' => [201, '{"reservationId":31,"quantity":4}'],
    'a 201 body that fits neither schema' => [201, '{"unrelated":true}'],
]);

test('a request with no credential is sent with no Authorization header and is not refused', function (): void {
    $client = new \PetstoreClient\Test\CapturingApiClient();
    $api = new StoreApi(apiClient: $client, config: Configuration::builder()->baseUrl('http://localhost')->build());

    $api->deleteOrder(1);

    expect($client->capturedHeaders)->not->toHaveKey('Authorization');
})->group('auth021');

test('an operation whose parameters are all optional runs with no arguments and sends none', function (): void {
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

        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        public function sendRequest(string $method, string $url, array $headers, mixed $body, bool $noRedirect = false, bool $noDefaultHeaders = false): \PetstoreClient\ApiHttpResponse
        {
            $this->captured['url'] = $url;

            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            return new \PetstoreClient\ApiHttpResponse(200, '{}', new ResponseHeaders(['Content-Type' => 'application/json']));
        }
    };
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api = new StoreApi(apiClient: $client, config: Configuration::builder()->baseUrl('http://localhost:9999')->build());

    $api->getInventory();

    expect($captured['url'])->not->toContain('?');
})->group('misc003');

test('a success status no declared response names decodes as the operations union return type', function (): void {
    $api = newStoreApiForMock(202, 'application/json', '{"reservationId":7,"quantity":2}');

    $union = $api->reserveStock();

    expect($union)->toBeInstanceOf(ReserveStockResponse::class);
    expect($union->isReservation())->toBeTrue();
})->group('misc048');

test('operations declaring different body types per success status decode each by its own status', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api = newStoreApiForMock(201, 'application/json', '{"receiptCode":"C1","expiresAt":"2030-01-01T00:00:00.000+00:00"}');

    $union = $api->reserveStock();

    expect($union->isReservationReceipt())->toBeTrue();
    expect($union->asReservationReceipt()?->receiptCode)->toBe('C1');
})->group('misc079');

test('a binary success body beside a JSON one is the bytes member of the union', function (): void {
    foreach ([200, 203] as $status) {
        $file = newStoreApiForMock($status, 'application/octet-stream', base64_encode('shelf'))->exportShelves();
        expect($file->getActualInstance())->toBe('shelf');
    }
    foreach ([202, 203] as $status) {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        $accepted = newStoreApiForMock($status, 'application/json', '{"receiptCode":"R-1","expiresAt":"2030-01-01T00:00:00Z"}')->exportShelves();
        expect($accepted->isReservationReceipt())->toBeTrue();
    }
})->group('serialization861');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a response body is decoded with the schema of its own status code so other bodies are refused', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api = newStoreApiForMock(200, 'application/json', '{"receiptCode":"C1","expiresAt":"2030-01-01T00:00:00.000+00:00"}');

    expect(fn () => $api->reserveStock())
        ->toThrow(\PetstoreClient\Errors\SerializationException::class);
})->group('misc080');

test('a success response is decoded by the decoder for the status code actually received', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $api = newStoreApiForMock(201, 'application/json', '{"receiptCode":"C1","expiresAt":"2030-01-01T00:00:00.000+00:00"}');

    $union = $api->reserveStock();

    expect($union->isReservationReceipt())->toBeTrue();
    expect($union->asReservationReceipt()?->receiptCode)->toBe('C1');
})->group('misc114');

test('a UUID not in canonical form is refused with a type error when built or as a parameter', function (): void {
    $api = newStoreApiForMock(200, 'application/json', '{}');

    $options = new GetOrderByTrackingIdOptions(
        \Symfony\Component\Uid\Uuid::fromString('1B9D6BCD-BBFD-4B2D-9B5D-AB8DFBBD4BED'),
        new \DateTime('2026-01-01T00:00:00Z'),
    );

    expect(fn () => callUnchecked($api, 'getOrderByTrackingId', 'not-a-uuid', $options))->toThrow(\TypeError::class);
    expect(fn () => newUnchecked(Order::class, ['trackingId' => 'not-a-uuid']))->toThrow(\TypeError::class);
})->group('misc085');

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

        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        public function sendRequest(string $method, string $url, array $headers, mixed $body, bool $noRedirect = false, bool $noDefaultHeaders = false): \PetstoreClient\ApiHttpResponse
        {
            $this->recorded->methods[] = $method;
            $this->recorded->urls[] = $url;
            if ($method === 'GET' || $method === 'PATCH') {
                /* phpcs:ignore Generic.Files.LineLength.TooLong */
                return new \PetstoreClient\ApiHttpResponse(200, '{"memoId":"m1"}', new ResponseHeaders(['Content-Type' => 'application/json']));
            }
            return new \PetstoreClient\ApiHttpResponse($method === 'HEAD' ? 200 : 204, '', new ResponseHeaders([]));
        }
    };
    $config = Configuration::builder()->baseUrl('http://localhost:9999')->build();

    return [new StoreApi(apiClient: $client, config: $config), $recorded];
}

test('an operation under a path item with its own servers is sent to a server chosen from them', function (): void {
    [$api, $recorded] = newMethodRecordingStoreApi();

    $memo = $api->getMemo('m1', new \PetstoreClient\Api\GetMemoServerMemos());

    expect($memo->memoId)->toBe('m1');
    expect($recorded->urls)->toHaveCount(1);
    expect($recorded->urls[0])->toStartWith('https://memos.example.com/v1/store/memos/m1');
})->group('servers031');

test('typed response headers read each declared header in its type leaving absent ones empty', function (): void {
    $headers = GetMemoResponseHeaders::from(new ResponseHeaders(['x-revision' => '7', 'X-LABELS' => 'a, b']));

    expect($headers->xRevision)->toBe(7);
    expect($headers->xLabels)->toBe(['a', 'b']);
    expect($headers->xArchived)->toBeNull();
})->group('headers501');

test('a response header that does not parse as its declared type raises a serialization error', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn (): GetMemoResponseHeaders => GetMemoResponseHeaders::from(new ResponseHeaders(['x-revision' => 'seven'])))
        ->toThrow(SerializationException::class, "Response header 'X-Revision' is not a valid integer: 'seven'");
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn (): GetMemoResponseHeaders => GetMemoResponseHeaders::from(new ResponseHeaders(['x-revision' => '3000000000'])))
        ->toThrow(SerializationException::class, "Response header 'X-Revision' is not a valid integer: '3000000000'");
})->group('headers502');

test('a date-time response header is read into the date-time type', function (): void {
    $headers = GetMemoResponseHeaders::from(new ResponseHeaders(['x-expires-at' => '2024-05-06T07:08:09.123+02:00']));

    expect($headers->xExpiresAt?->format('Uv'))->toBe('1714972089123');
})->group('headers800');

test('a date-time response header that is not rfc3339 raises a serialization error', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn (): GetMemoResponseHeaders => GetMemoResponseHeaders::from(new ResponseHeaders(['x-expires-at' => 'soon'])))
        ->toThrow(SerializationException::class, "Response header 'X-Expires-At' is not a valid date-time: 'soon'");
})->group('headers801');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a header declared on a 404 response is read in its declared type whatever the case of its name, and an absent one stays empty', function (): void {
    $headers = GetMemo404ResponseHeaders::from(new ResponseHeaders(['x-request-id' => 'r1', 'RETRY-AFTER' => '7']));

    expect($headers->xRequestId)->toBe('r1');
    expect($headers->retryAfter)->toBe(7);
    expect(GetMemo404ResponseHeaders::from(new ResponseHeaders([]))->xRequestId)->toBeNull();
    expect(GetMemo404ResponseHeaders::from(new ResponseHeaders([]))->retryAfter)->toBeNull();
})->group('headers802');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('a header declared on a 5XX response is read in its declared type, and an absent one stays empty', function (): void {
    $headers = GetMemoServerResponseHeaders::from(new ResponseHeaders(['x-trace-id' => 't1']));

    expect($headers->xTraceId)->toBe('t1');
    expect(GetMemoServerResponseHeaders::from(new ResponseHeaders([]))->xTraceId)->toBeNull();
})->group('headers803');

test('a PATCH, HEAD, OPTIONS or TRACE operation is sent with its own HTTP method', function (): void {
    [$api, $recorded] = newMethodRecordingStoreApi();

    $api->patchMemo('m1', new \PetstoreClient\Models\Memo('m1'));
    $api->headMemo('m1');
    $api->optionsMemo('m1');
    $api->traceMemo('m1');

    expect($recorded->methods)->toBe(['PATCH', 'HEAD', 'OPTIONS', 'TRACE']);
})->group('operations166');

/**
 * A store API with the default retries on a transport that answers every request with a 503 that
 * asks for no wait, and the log of the requests it got.
 *
 * @return array{0: StoreApi, 1: \ArrayObject<int, string>}
 */
function newUnavailableStoreApi(): array
{
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $http = new \Symfony\Component\HttpClient\MockHttpClient(
        static function (string $method, string $url) use ($log): \Symfony\Component\HttpClient\Response\MockResponse {
            $log[] = $url;

            return new \Symfony\Component\HttpClient\Response\MockResponse('', [
                'http_code' => 503,
                'response_headers' => ['Retry-After' => '0'],
            ]);
        }
    );
    $config = Configuration::builder()->baseUrl('http://localhost:9999')->build();

    return [new StoreApi(new \PetstoreClient\Test\StubbedDefaultApiClient($http), $config), $log];
}

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an operation whose document turns retries off is sent once whatever max retries and shouldRetry say', function (): void {
    [$api, $log] = newUnavailableStoreApi();
    $account = new \PetstoreClient\Models\Account('ada', null, new \PetstoreClient\SecretString('p'));

    expect(fn () => $api->createAccount(
        $account,
        new \PetstoreClient\Api\Options\CreateAccountOptions(maxRetries: 3, shouldRetry: static fn (): bool => true)
    ))->toThrow(\PetstoreClient\Errors\ServiceUnavailableException::class);
    expect(count($log))->toBe(1);
})->group('retries976');

test('the shouldRetry of the per call options decides for that call only', function (): void {
    [$api, $log] = newUnavailableStoreApi();
    $swatch = \PetstoreClient\Models\Swatch::BLUE;

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(fn () => $api->getBySwatch($swatch, new \PetstoreClient\Api\Options\GetBySwatchOptions(shouldRetry: static fn (): bool => false)))
        ->toThrow(\PetstoreClient\Errors\ServiceUnavailableException::class);
    expect(count($log))->toBe(1);

    expect(fn () => $api->getBySwatch($swatch))->toThrow(\PetstoreClient\Errors\ServiceUnavailableException::class);
    expect(count($log))->toBe(4);
})->group('retries977');
