<?php

declare(strict_types=1);

namespace PetstoreClient\Test;

use PetstoreClient\Api\Options\ListPetCatalogOptions;
use PetstoreClient\Api\Options\ListPetFeedOptions;
use PetstoreClient\Api\Options\ListPetNextUrlOptions;
use PetstoreClient\Api\PetApi;
use PetstoreClient\Api\StoreApi;
use PetstoreClient\Auth\Authenticator;
use PetstoreClient\CancellationScope;
use PetstoreClient\CancellationToken;
use PetstoreClient\Errors\CancelledException;
use PetstoreClient\Configuration;
use PetstoreClient\DefaultApiClient;
use PetstoreClient\Errors\ApiException;
use PetstoreClient\Errors\NetworkException;
use PetstoreClient\Errors\NetworkTimeoutException;
use PetstoreClient\Errors\NotFoundException;
use PetstoreClient\Errors\PaginationException;
use PetstoreClient\Errors\SerializationException;
use PetstoreClient\Errors\OpenAPIException;
use PetstoreClient\Models\Pet;
use PetstoreClient\Models\PetCatalogPage;
use PetstoreClient\Page;
use PetstoreClient\Paginator;
use PetstoreClient\TransportOptions;

/**
 * An API on a raw test server with the default transport and the given retries.
 *
 * @param array<string, string> $headers default headers of every request
 */
/* phpcs:ignore Generic.Files.LineLength.TooLong */
function pagedApi(RawServer $server, int $maxRetries = 0, array $headers = [], ?Authenticator $authenticator = null): PetApi
{
    $config = Configuration::builder()->baseUrl($server->url(''));
    foreach ($headers as $name => $value) {
        $config = $config->defaultHeader($name, $value);
    }

    return new PetApi(
        new DefaultApiClient(TransportOptions::builder()->maxRetries($maxRetries)->build()),
        $config->build(),
        $authenticator
    );
}

/** A catalog of pages of pets: the cursor of page n is "c" followed by n, and the first page has no cursor. */
function catalogServer(int $pages, int $size): RawServer
{
    return RawServer::serve(str_replace(['PAGES', 'SIZE'], [(string) $pages, (string) $size], <<<'PHP'
        $cursor = queryOf($head)['cursor'] ?? null;
        $page = $cursor === null ? 0 : (int) substr((string) $cursor, 1);
        $items = [];
        for ($i = 0; $i < SIZE; $i++) {
            $items[] = ['id' => 1, 'name' => 'p' . $page . '-' . $i, 'photoUrls' => []];
        }
        $body = ['items' => $items];
        if ($page + 1 < PAGES) {
            $body['next_cursor'] = 'c' . ($page + 1);
        }
        replyJson($socket, 200, (string) json_encode($body), 'X-Page: ' . $page);
        PHP));
}

/** A feed of pages, one pet each, whose Link header names the next page on the same origin. */
function feedServer(int $pages): RawServer
{
    /* phpcs:disable Generic.Files.LineLength.TooLong */
    return RawServer::serve(str_replace('PAGES', (string) $pages, <<<'PHP'
        $page = (int) (queryOf($head)['page'] ?? 0);
        $headers = [];
        if ($page + 1 < PAGES) {
            $headers[] = 'Link: <' . selfUrl() . '/pet/feed?page=' . ($page + 1) . '&secret=s3>; rel="next"';
        }
        replyJson($socket, 200, (string) json_encode([['id' => 1, 'name' => 'f' . $page, 'photoUrls' => []]]), ...$headers);
        PHP));
    /* phpcs:enable Generic.Files.LineLength.TooLong */
}

/** Five pets in total, served two at a time from the offset the request names (the first from none). */
function offsetServer(): RawServer
{
    return RawServer::serve(<<<'PHP'
        $from = (int) (queryOf($head)['offset'] ?? 0);
        $items = [];
        for ($i = min($from, 5); $i < min($from + 2, 5); $i++) {
            $items[] = ['id' => 1, 'name' => 'p' . $i, 'photoUrls' => []];
        }
        replyJson($socket, 200, (string) json_encode(['items' => $items]));
        PHP);
}

/** Five pets in total, two to a numbered page, from page 1 (the first request names none). */
function pageNumberServer(): RawServer
{
    return RawServer::serve(<<<'PHP'
        $page = (int) (queryOf($head)['page'] ?? 1);
        $from = ($page - 1) * 2;
        $items = [];
        for ($i = min($from, 5); $i < min($from + 2, 5); $i++) {
            $items[] = ['id' => 1, 'name' => 'p' . $i, 'photoUrls' => []];
        }
        replyJson($socket, 200, (string) json_encode(['items' => $items, 'has_more' => true]));
        PHP);
}

/** Five pets in total, two to a page after the id the request names, each page with its last id and has_more. */
function afterServer(): RawServer
{
    /* phpcs:disable Generic.Files.LineLength.TooLong */
    return RawServer::serve(<<<'PHP'
        $after = queryOf($head)['starting_after'] ?? null;
        $from = $after === null ? 0 : (int) substr((string) $after, 1) + 1;
        $to = min($from + 2, 5);
        $data = [];
        for ($i = $from; $i < $to; $i++) {
            $data[] = ['id' => 1, 'name' => 'p' . $i, 'photoUrls' => []];
        }
        replyJson($socket, 200, (string) json_encode(['data' => $data, 'has_more' => $to < 5, 'last_id' => 'p' . ($to - 1)]));
        PHP);
    /* phpcs:enable Generic.Files.LineLength.TooLong */
}

/** Three pets, one to a page, each page with the URL of the next one in its body. */
function nextUrlServer(): RawServer
{
    return RawServer::serve(<<<'PHP'
        $index = (int) (queryOf($head)['p'] ?? 0);
        $next = $index + 1 < 3 ? ',"next_url":"' . selfUrl() . '/pet/next?p=' . ($index + 1) . '"' : '';
        replyJson($socket, 200, '{"items":[{"id":1,"name":"f' . $index . '","photoUrls":[]}]' . $next . '}');
        PHP);
}

/**
 * The names of the pets, in order.
 *
 * @param iterable<mixed> $pets
 *
 * @return list<string>
 */
function petNames(iterable $pets): array
{
    $names = [];
    foreach ($pets as $pet) {
        expect($pet)->toBeInstanceOf(Pet::class);
        assert($pet instanceof Pet);
        $names[] = $pet->name;
    }

    return $names;
}

/**
 * The cursor of every request a server saw, null for a request without one.
 *
 * @return list<mixed>
 */
function cursorsSeen(RawServer $server, string $name = 'cursor'): array
{
    $seen = [];
    for ($i = 0; $i < $server->hits(); $i++) {
        $seen[] = $server->query($i)[$name] ?? null;
    }

    return $seen;
}

test('a paged operation reads no page until the first item or page is requested', function (): void {
    $server = catalogServer(2, 2);

    $paginator = pagedApi($server)->listPetCatalogPages();
    $items = $paginator->items();
    $pages = $paginator->pages();
    $iterator = $paginator->getIterator();

    expect($server->hits())->toBe(0);
    expect($items->current())->toBeInstanceOf(Pet::class);
    expect($server->hits())->toBe(1);
    expect($pages)->toBeInstanceOf(\Generator::class);
    expect($iterator)->toBeInstanceOf(\Generator::class);
})->group('pagination001');

test('a token cursor operation yields every item of every page in order sending each next cursor', function (): void {
    $server = catalogServer(3, 2);

    expect(petNames(pagedApi($server)->listPetCatalogPages()))->toBe(['p0-0', 'p0-1', 'p1-0', 'p1-1', 'p2-0', 'p2-1']);
    expect(cursorsSeen($server))->toBe([null, 'c1', 'c2']);
})->group('pagination002');

test('the next request is sent only when the consumer asks for more items', function (): void {
    $server = catalogServer(3, 2);
    $items = pagedApi($server)->listPetCatalogPages()->items();

    $items->current();
    $items->next();
    expect($server->hits())->toBe(1);
    $items->next();
    expect($server->hits())->toBe(2);
})->group('pagination003');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an offset and limit operation advances the offset by the items received and ends on an empty page', function (): void {
    $server = offsetServer();

    expect(petNames(pagedApi($server)->listPetOffsetsPages()))->toBe(['p0', 'p1', 'p2', 'p3', 'p4']);
    expect(cursorsSeen($server, 'offset'))->toBe([null, '2', '4', '5']);
})->group('pagination004');

test('a page number operation starts at the supplied page and increments it', function (): void {
    $server = pageNumberServer();

    expect(petNames(pagedApi($server)->listPetPageNumbersPages()))->toBe(['p0', 'p1', 'p2', 'p3', 'p4']);
    expect(cursorsSeen($server, 'page'))->toBe([null, '2', '3', '4']);
})->group('pagination005');

test('an id cursor operation ends when has more is false', function (): void {
    $server = afterServer();

    expect(petNames(pagedApi($server)->listPetsAfterPages()))->toBe(['p0', 'p1', 'p2', 'p3', 'p4']);
    expect(cursorsSeen($server, 'starting_after'))->toBe([null, 'p1', 'p3']);
    expect($server->hits())->toBe(3);
})->group('pagination006');

test('a Link header operation follows rel next and ends when it is absent', function (): void {
    $server = feedServer(3);

    expect(petNames(pagedApi($server)->listPetFeedPages()))->toBe(['f0', 'f1', 'f2']);
    expect(cursorsSeen($server, 'page'))->toBe([null, '1', '2']);
    expect($server->path(2))->toBe('/pet/feed');
})->group('pagination007');

test('a Link next URL on another origin is refused and no credentials are sent to it', function (): void {
    $elsewhere = RawServer::serve(<<<'PHP'
        replyJson($socket, 200, (string) json_encode([['id' => 1, 'name' => 'stolen', 'photoUrls' => []]]));
        PHP);
    /* phpcs:disable Generic.Files.LineLength.TooLong */
    $origin = RawServer::serve(str_replace('ELSEWHERE', $elsewhere->url('/pet/feed?page=1'), <<<'PHP'
        replyJson($socket, 200, (string) json_encode([['id' => 1, 'name' => 'f0', 'photoUrls' => []]]), 'Link: <ELSEWHERE>; rel="next"');
        PHP));
    /* phpcs:enable Generic.Files.LineLength.TooLong */
    $items = pagedApi($origin, 0, ['Authorization' => 'Bearer secret'])->listPetFeedPages()->items();

    $first = $items->current();
    expect($first)->toBeInstanceOf(Pet::class);
    expect($origin->header('authorization'))->toBe('Bearer secret');
    try {
        $items->next();
        test()->fail('Expected the link to another origin to be refused');
    } catch (PaginationException $refused) {
        expect($refused->getMessage())->not->toContain('page=1');
    }

    expect($elsewhere->hits())->toBe(0);
    expect($origin->hits())->toBe(1);
})->group('pagination008');

test('an empty page with a next cursor continues and an absent null or empty cursor ends iteration', function (): void {
    foreach (['', ',"next_cursor":null', ',"next_cursor":""'] as $end) {
        $server = RawServer::serve(str_replace('END', $end, <<<'PHP'
            if (!isset(queryOf($head)['cursor'])) {
                replyJson($socket, 200, '{"items":[],"next_cursor":"c1"}');
                return;
            }
            replyJson($socket, 200, '{"items":[{"id":1,"name":"only","photoUrls":[]}]END}');
            PHP));

        expect(petNames(pagedApi($server)->listPetCatalogPages()))->toBe(['only']);
        expect($server->hits())->toBe(2);
    }
})->group('pagination009');

test('pages yield one page per response with its items status headers body and next cursor', function (): void {
    $server = catalogServer(2, 2);

    $pages = iterator_to_array(pagedApi($server)->listPetCatalogPages()->pages(), false);

    expect($pages)->toHaveCount(2);
    expect($pages[0])->toBeInstanceOf(Page::class);
    expect(petNames($pages[0]->items))->toBe(['p0-0', 'p0-1']);
    expect($pages[0]->result->statusCode)->toBe(200);
    expect($pages[0]->result->headers->getFirstHeader('x-page'))->toBe('0');
    expect($pages[1]->result->headers->getFirstHeader('x-page'))->toBe('1');
    expect($pages[0]->result->data)->toBeInstanceOf(PetCatalogPage::class);
    expect($pages[0]->nextCursor)->toBe('c1');
    expect($pages[1]->nextCursor)->toBeNull();
})->group('pagination010');

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('the cursor passed to the paged method is the starting position and the first request sends it', function (): void {
    $server = catalogServer(3, 1);

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(petNames(pagedApi($server)->listPetCatalogPages(new ListPetCatalogOptions(cursor: 'c1'))))->toBe(['p1-0', 'p2-0']);
    expect($server->query(0)['cursor'] ?? null)->toBe('c1');
})->group('pagination011');

test('resuming with the next cursor of a page continues with the following page', function (): void {
    $server = catalogServer(3, 1);
    $api = pagedApi($server);
    $resume = null;
    foreach ($api->listPetCatalogPages()->pages() as $page) {
        $resume = $page->nextCursor;
        break;
    }

    expect($resume)->toBe('c1');
    expect(petNames($api->listPetCatalogPages(new ListPetCatalogOptions(cursor: $resume))))->toBe(['p1-0', 'p2-0']);
})->group('pagination012');

test('every other parameter including the page size is repeated unchanged on each page request', function (): void {
    $server = catalogServer(3, 1);

    petNames(pagedApi($server)->listPetCatalogPages(new ListPetCatalogOptions(limit: 1, headers: ['X-Keep' => 'yes'])));

    expect($server->hits())->toBe(3);
    for ($i = 0; $i < 3; $i++) {
        expect($server->query($i)['limit'] ?? null)->toBe('1');
        expect($server->header('x-keep', $i))->toBe('yes');
    }
    expect(cursorsSeen($server))->toBe([null, 'c1', 'c2']);
})->group('pagination013');

test('a repeated cursor or an offset that does not advance raises a pagination error not a loop', function (): void {
    /* phpcs:disable Generic.Files.LineLength.TooLong */
    $server = RawServer::serve(<<<'PHP'
        replyJson($socket, 200, (string) json_encode(['items' => [['id' => 1, 'name' => 'p' . $hit, 'photoUrls' => []]], 'next_cursor' => 'c1']));
        PHP);
    /* phpcs:enable Generic.Files.LineLength.TooLong */
    $items = pagedApi($server)->listPetCatalogPages()->items();

    $first = $items->current();
    expect($first->name)->toBe('p1');
    $items->next();
    $second = $items->current();
    expect($second->name)->toBe('p2');
    try {
        $items->next();
        test()->fail('Expected the repeated cursor to raise');
    } catch (PaginationException $failure) {
        expect($failure->getRequestPath())->toBe('/pet/catalog');
    }

    expect($server->hits())->toBe(2);
    expect($items->valid())->toBeFalse();
})->group('pagination014');

test('an error on a later page is raised after the earlier items are delivered and ends iteration', function (): void {
    /* phpcs:disable Generic.Files.LineLength.TooLong */
    $server = RawServer::serve(<<<'PHP'
        if (!isset(queryOf($head)['cursor'])) {
            replyJson($socket, 200, '{"items":[{"id":1,"name":"p0-0","photoUrls":[]},{"id":1,"name":"p0-1","photoUrls":[]}],"next_cursor":"c1"}');
            return;
        }
        replyJson($socket, 404, '{}');
        PHP);
    /* phpcs:enable Generic.Files.LineLength.TooLong */
    $items = pagedApi($server)->listPetCatalogPages()->items();
    $delivered = [];

    try {
        foreach ($items as $pet) {
            $delivered[] = $pet->name;
        }
        test()->fail('Expected the second page to fail');
    } catch (NotFoundException $failure) {
        expect($failure->getStatusCode())->toBe(404);
    }

    expect($delivered)->toBe(['p0-0', 'p0-1']);
    expect($items->valid())->toBeFalse();
    expect($server->hits())->toBe(2);
})->group('pagination015');

test('a 503 on the second page is retried under the retry rules and iteration continues', function (): void {
    /* phpcs:disable Generic.Files.LineLength.TooLong */
    $server = RawServer::serve(<<<'PHP'
        if ($hit === 2) {
            replyJson($socket, 503, '{}', 'Retry-After: 0');
            return;
        }
        $first = !isset(queryOf($head)['cursor']);
        replyJson($socket, 200, '{"items":[{"id":1,"name":"' . ($first ? 'p0-0' : 'p1-0') . '","photoUrls":[]}]' . ($first ? ',"next_cursor":"c1"' : '') . '}');
        PHP);
    /* phpcs:enable Generic.Files.LineLength.TooLong */

    expect(petNames(pagedApi($server, 2)->listPetCatalogPages()))->toBe(['p0-0', 'p1-0']);
    expect(cursorsSeen($server))->toBe([null, 'c1', 'c1']);
})->group('pagination016');

test('the per call timeout headers and retry count apply to each page request', function (): void {
    /* phpcs:disable Generic.Files.LineLength.TooLong */
    $flaky = RawServer::serve(<<<'PHP'
        if ($hit % 2 === 1) {
            replyJson($socket, 503, '{}', 'Retry-After: 0');
            return;
        }
        $first = !isset(queryOf($head)['cursor']);
        replyJson($socket, 200, '{"items":[{"id":1,"name":"' . ($first ? 'p0-0' : 'p1-0') . '","photoUrls":[]}]' . ($first ? ',"next_cursor":"c1"' : '') . '}');
        PHP);
    /* phpcs:enable Generic.Files.LineLength.TooLong */

    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    petNames(pagedApi($flaky, 0)->listPetCatalogPages(new ListPetCatalogOptions(headers: ['X-Trace' => 't1'], maxRetries: 1)));

    expect($flaky->hits())->toBe(4);
    for ($i = 0; $i < 4; $i++) {
        expect($flaky->header('x-trace', $i))->toBe('t1');
    }

    $slow = RawServer::serve(<<<'PHP'
        if (!isset(queryOf($head)['cursor'])) {
            replyJson($socket, 200, '{"items":[{"id":1,"name":"p0-0","photoUrls":[]}],"next_cursor":"c1"}');
            return;
        }
        usleep(1_500_000);
        replyJson($socket, 200, '{"items":[]}');
        PHP);
    $items = pagedApi($slow, 0)->listPetCatalogPages(new ListPetCatalogOptions(timeout: 300))->items();
    $first = $items->current();
    expect($first->name)->toBe('p0-0');
    expect(fn () => $items->next())->toThrow(NetworkTimeoutException::class);
})->group('pagination017');

test('stopping early sends no further request and leaves nothing to close', function (): void {
    $server = catalogServer(3, 2);
    $paginator = pagedApi($server)->listPetCatalogPages();

    $items = $paginator->items();
    $first = $items->current();
    expect($first->name)->toBe('p0-0');
    unset($items);
    expect($server->hits())->toBe(1);

    $taken = 0;
    foreach ($paginator as $ignored) {
        if (++$taken === 3) {
            break;
        }
    }
    expect($server->hits())->toBe(3);
    expect(in_array('close', methodsOf(Paginator::class), true))->toBeFalse();
})->group('pagination018');

test('cancelling mid iteration aborts the in flight page request and is not a timeout', function (): void {
    $server = RawServer::serve(<<<'PHP'
        if (!isset(queryOf($head)['cursor'])) {
            replyJson($socket, 200, '{"items":[{"id":1,"name":"p0-0","photoUrls":[]}],"next_cursor":"c1"}');
            return;
        }
        holdUntilGone($socket);
        gone();
        PHP);
    $token = new CancellationToken();
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $items = pagedApi($server, 0)->listPetCatalogPages(new ListPetCatalogOptions(timeout: 20000, cancellationToken: $token))->items();
    $first = $items->current();
    expect($first->name)->toBe('p0-0');
    CancellationScope::cancelAfter($token, 300);
    $started = microtime(true);
    $caught = null;

    try {
        $items->next();
    } catch (\Throwable $e) {
        $caught = $e;
    }

    expect($caught)->toBeInstanceOf(CancelledException::class);
    expect($caught)->not->toBeInstanceOf(NetworkTimeoutException::class);
    expect(microtime(true) - $started)->toBeLessThan(10.0);
    expect($server->awaitClientGone())->toBeTrue();
    expect($server->hits())->toBe(2);
})->group('pagination019');

test('iterating a second time starts again from the starting position', function (): void {
    $server = catalogServer(2, 2);
    $paginator = pagedApi($server)->listPetCatalogPages();

    $first = petNames($paginator);
    $second = petNames($paginator);

    expect($second)->toBe($first);
    expect($server->hits())->toBe(4);
    expect(cursorsSeen($server))->toBe([null, 'c1', null, 'c1']);
})->group('pagination020');

test('a page that does not decode fails with a serialization error after the earlier items', function (): void {
    $server = RawServer::serve(<<<'PHP'
        if (!isset(queryOf($head)['cursor'])) {
            replyJson($socket, 200, '{"items":[{"id":1,"name":"p0-0","photoUrls":[]}],"next_cursor":"c1"}');
            return;
        }
        replyJson($socket, 200, '{"items":[{"id":"not a number","name":"x","photoUrls":[]}]}');
        PHP);
    $items = pagedApi($server)->listPetCatalogPages()->items();

    $first = $items->current();
    expect($first->name)->toBe('p0-0');
    expect(fn () => $items->next())->toThrow(SerializationException::class);
    expect($items->valid())->toBeFalse();
})->group('pagination021');

test('a refreshed credential is used for the next page', function (): void {
    $server = catalogServer(3, 1);
    $issued = new \stdClass();
    $issued->count = 0;
    $rotating = new readonly class ($issued) implements Authenticator {
        public function __construct(private \stdClass $issued)
        {
        }

        public function getHost(): string
        {
            return '';
        }

        public function getAuthHeaders(?CancellationToken $cancellationToken = null): array
        {
            $this->issued->count++;

            return ['Authorization' => 'Bearer token-' . $this->issued->count];
        }

        public function getQueryParams(): array
        {
            return [];
        }

        public function getCookieParams(): array
        {
            return [];
        }
    };

    petNames(pagedApi($server, 0, [], $rotating)->listPetCatalogPages());

    expect($server->header('authorization', 0))->toBe('Bearer token-1');
    expect($server->header('authorization', 1))->toBe('Bearer token-2');
    expect($server->header('authorization', 2))->toBe('Bearer token-3');
})->group('pagination022');

test('an error from a Link driven page request carries the path without the query', function (): void {
    /* phpcs:disable Generic.Files.LineLength.TooLong */
    $server = RawServer::serve(<<<'PHP'
        if (isset(queryOf($head)['page'])) {
            replyJson($socket, 500, '{}');
            return;
        }
        replyJson($socket, 200, '[{"id":1,"name":"f0","photoUrls":[]}]', 'Link: </pet/feed?page=1&secret=s3>; rel="next"');
        PHP);
    /* phpcs:enable Generic.Files.LineLength.TooLong */
    $items = pagedApi($server)->listPetFeedPages()->items();

    $first = $items->current();
    expect($first->name)->toBe('f0');
    try {
        $items->next();
        test()->fail('Expected the second page to fail');
    } catch (ApiException $failure) {
        expect($failure->getStatusCode())->toBe(500);
        expect($failure->getRequestPath())->toBe('/pet/feed');
        expect($failure->getMessage())->not->toContain('s3');
    }
})->group('pagination023');

/**
 * The names of the public methods of a class.
 *
 * @param class-string $class
 *
 * @return list<string>
 */
function methodsOf(string $class): array
{
    return array_map(
        static fn (\ReflectionMethod $method): string => $method->getName(),
        (new \ReflectionClass($class))->getMethods(\ReflectionMethod::IS_PUBLIC)
    );
}

/* phpcs:ignore Generic.Files.LineLength.TooLong */
test('an operation with two candidate cursors, two array properties, a non-GET method or several 2xx bodies gets no paged method', function (): void {
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    $paged = array_values(array_filter(methodsOf(PetApi::class), static fn (string $name): bool => str_ends_with($name, 'Pages')));
    sort($paged);

    expect($paged)->toBe([
        'listPetCatalogPages',
        'listPetEventsPages',
        'listPetFeedPages',
        'listPetNextUrlPages',
        'listPetNotesPages',
        'listPetOffsetsPages',
        'listPetPageNumbersPages',
        'listPetsAfterPages',
        'searchPetsByOwnerPages',
    ]);
    expect(methodsOf(PetApi::class))->toContain('listPetMatches');
})->group('pagination024');

test('a paged method has the same parameters in the same order as the base method', function (): void {
    foreach (methodsOf(PetApi::class) as $name) {
        if (!str_ends_with($name, 'Pages')) {
            continue;
        }
        $pages = new \ReflectionMethod(PetApi::class, $name);
        $base = new \ReflectionMethod(PetApi::class, substr($name, 0, -strlen('Pages')));
        $describe = static fn (\ReflectionMethod $method): array => array_map(
            /* phpcs:ignore Generic.Files.LineLength.TooLong */
            static fn (\ReflectionParameter $parameter): string => $parameter->getName() . ':' . $parameter->getType() . ':' . ($parameter->isOptional() ? 'optional' : 'required'),
            $method->getParameters()
        );

        expect($describe($pages))->toBe($describe($base));
        expect((string) $pages->getReturnType())->toBe(Paginator::class);
        expect((string) $base->getReturnType())->not->toBe(Paginator::class);
    }
})->group('pagination025');

test('the generator option overrides inference and can switch an operation or the feature off', function (): void {
    $methods = methodsOf(PetApi::class);

    expect($methods)->toContain('listPetEventsPages');
    expect($methods)->not->toContain('listPetArchivePages');
    expect($methods)->toContain('listPetArchive');
})->group('pagination026');

test('headers and options given to the paged method are sent on every page request', function (): void {
    $server = feedServer(3);

    petNames(pagedApi($server)->listPetFeedPages(new ListPetFeedOptions(limit: 1, headers: ['X-Keep' => 'yes'])));

    expect($server->hits())->toBe(3);
    for ($i = 0; $i < 3; $i++) {
        expect($server->header('x-keep', $i))->toBe('yes');
    }
    expect($server->query(0)['limit'] ?? null)->toBe('1');
})->group('pagination027');

test('the next pages cursor comes from the accepted response never from a retried attempt', function (): void {
    /* phpcs:disable Generic.Files.LineLength.TooLong */
    $server = RawServer::serve(<<<'PHP'
        if ($hit === 1) {
            replyJson($socket, 503, '{"items":[],"next_cursor":"WRONG"}', 'Retry-After: 0');
            return;
        }
        $first = !isset(queryOf($head)['cursor']);
        replyJson($socket, 200, '{"items":[{"id":1,"name":"' . ($first ? 'p0-0' : 'p1-0') . '","photoUrls":[]}]' . ($first ? ',"next_cursor":"c1"' : '') . '}');
        PHP);
    /* phpcs:enable Generic.Files.LineLength.TooLong */

    expect(petNames(pagedApi($server, 2)->listPetCatalogPages()))->toBe(['p0-0', 'p1-0']);
    expect(cursorsSeen($server))->toBe([null, null, 'c1']);
})->group('pagination028');

test('a next URL in the body is followed and a next URL on another origin is refused', function (): void {
    $server = nextUrlServer();

    expect(petNames(pagedApi($server)->listPetNextUrlPages()))->toBe(['f0', 'f1', 'f2']);
    expect(cursorsSeen($server, 'p'))->toBe([null, '1', '2']);

    $elsewhere = RawServer::serve(<<<'PHP'
        replyJson($socket, 200, '{"items":[{"id":1,"name":"stolen","photoUrls":[]}]}');
        PHP);
    $origin = RawServer::serve(str_replace('ELSEWHERE', $elsewhere->url('/pet/next?p=1'), <<<'PHP'
        replyJson($socket, 200, '{"items":[{"id":1,"name":"f0","photoUrls":[]}],"next_url":"ELSEWHERE"}');
        PHP));
    $items = pagedApi($origin, 0, ['Authorization' => 'Bearer secret'])->listPetNextUrlPages()->items();

    $first = $items->current();
    expect($first->name)->toBe('f0');
    try {
        $items->next();
        test()->fail('Expected the next url on another origin to be refused');
    } catch (PaginationException $refused) {
        expect($refused->getMessage())->not->toContain('p=1');
    }

    expect($elsewhere->hits())->toBe(0);
    expect($origin->hits())->toBe(1);
})->group('pagination029');

test('a Link header on several lines is read whole and a rel next on the second line is followed', function (): void {
    $asked = [];
    $pages = \PetstoreClient\Paginator::ofLink(
        'http://localhost/items',
        function (?string $url) use (&$asked): \PetstoreClient\ApiResult {
            $asked[] = $url;
            $links = $url === null ? ['Link' => ['</items?page=0>; rel="prev"', '</items?page=2>; rel="next"']] : [];

            return new \PetstoreClient\ApiResult(
                statusCode: 200,
                data: ['i' . count($asked)],
                rawBody: '',
                headers: new \PetstoreClient\ResponseHeaders($links)
            );
        },
        static fn (array $body): array => $body,
        '/items'
    );

    expect(iterator_to_array($pages, false))->toBe(['i1', 'i2']);
    expect($asked)->toBe([null, 'http://localhost/items?page=2']);
})->group('pagination033');

test('an empty or blank next URL in the body ends the list after one request', function (): void {
    foreach (['', '  '] as $next) {
        $requests = 0;
        $pages = \PetstoreClient\Paginator::ofNextUrl(
            'http://localhost/items',
            function () use (&$requests): \PetstoreClient\ApiResult {
                ++$requests;

                return new \PetstoreClient\ApiResult(
                    statusCode: 200,
                    data: ['i0'],
                    rawBody: '',
                    headers: new \PetstoreClient\ResponseHeaders([])
                );
            },
            static fn (array $body): array => $body,
            static fn (array $body): string => $next,
            '/items'
        );

        expect(iterator_to_array($pages, false))->toBe(['i0']);
        expect($requests)->toBe(1);
    }
})->group('pagination034');

test('white space around a next link is trimmed, line breaks included', function (): void {
    $urls = [];
    $pages = \PetstoreClient\Paginator::ofNextUrl(
        'http://localhost/items',
        function (?string $url) use (&$urls): \PetstoreClient\ApiResult {
            $urls[] = $url;

            return new \PetstoreClient\ApiResult(
                statusCode: 200,
                data: $url === null ? ['i0'] : ['i1'],
                rawBody: '',
                headers: new \PetstoreClient\ResponseHeaders([])
            );
        },
        static fn (array $body): array => $body,
        static fn (array $body): ?string => $body === ['i0'] ? " \r\n/items?page=2\n " : null,
        '/items'
    );

    expect(iterator_to_array($pages, false))->toBe(['i0', 'i1']);
    expect($urls)->toBe([null, 'http://localhost/items?page=2']);
})->group('pagination035');

test('a vendor extension on an operation is read as a hint and the override option wins over it', function (): void {
    expect(methodsOf(PetApi::class))->toContain('listPetNotesPages');
})->group('pagination030');

test('a repeated cursor failure is a pagination error and is not a network error or an API error', function (): void {
    expect(get_parent_class(PaginationException::class))->toBe(OpenAPIException::class);
    $server = RawServer::serve(<<<'PHP'
        replyJson($socket, 200, '{"items":[],"next_cursor":"c1"}');
        PHP);

    try {
        petNames(pagedApi($server)->listPetCatalogPages(new ListPetCatalogOptions(cursor: 'c1')));
        test()->fail('Expected the repeated cursor to raise');
    } catch (OpenAPIException $failure) {
        expect($failure)->toBeInstanceOf(PaginationException::class);
        expect($failure)->not->toBeInstanceOf(ApiException::class);
        expect($failure)->not->toBeInstanceOf(NetworkException::class);
    }
})->group('pagination031');

test('an operation that is streamed is never also given a paged method', function (): void {
    foreach (methodsOf(StoreApi::class) as $name) {
        expect(str_ends_with($name, 'Pages'))->toBeFalse();
    }
    expect(methodsOf(StoreApi::class))->toContain('exportOrdersStream');
})->group('pagination032');

test('only the first rel of a link counts even when it is empty', function (string $line, array $relations): void {
    expect(\PetstoreClient\LinkHeader::parse($line)[0]['relations'])->toBe($relations);
})->group('langphp085')->with([
    'an empty first rel' => ['<https://api.example.com/items?page=2>; rel=""; rel="next"', []],
    'a second rel' => ['<https://api.example.com/items?page=2>; rel="prev"; rel="next"', ['prev']],
    'one rel with two relations' => ['<https://api.example.com/items?page=2>; rel="next last"', ['next', 'last']],
]);

test('a request url is the first page only and the next pages are found as the document says', function (): void {
    $server = catalogServer(3, 1);
    $options = new ListPetCatalogOptions(omitHeaders: ['X-Team'], requestUrl: $server->url('/saved/list?cursor=c1'));
    $pages = pagedApi($server, headers: ['X-Team' => 'core'])->listPetCatalogPages($options);
    /* Every read starts again from the URL. */
    expect(petNames($pages->items()))->toBe(['p1-0', 'p2-0']);
    expect(petNames($pages->items()))->toBe(['p1-0', 'p2-0']);
    expect(cursorsSeen($server))->toBe(['c1', 'c2', 'c1', 'c2']);
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    expect(array_map($server->path(...), range(0, 3)))->toBe(['/saved/list', '/pet/catalog', '/saved/list', '/pet/catalog']);
    foreach (range(0, 3) as $connection) {
        expect($server->header('X-Team', $connection))->toBeNull();
    }

    $links = nextUrlServer();
    $first = new ListPetNextUrlOptions(rawQuery: 'extra=1', requestUrl: $links->url('/saved/feed?p=1'));
    expect(petNames(pagedApi($links)->listPetNextUrlPages($first)))->toBe(['f1', 'f2']);
    expect([$links->path(0), $links->path(1)])->toBe(['/saved/feed', '/pet/next']);
    expect([$links->query(0), $links->query(1)])->toBe([['p' => '1', 'extra' => '1'], ['p' => '2']]);
})->group('pagination960');
