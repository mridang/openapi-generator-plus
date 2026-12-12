<?php

declare(strict_types=1);

namespace PetstoreClient\Test;

use Psr\Http\Client\ClientExceptionInterface;
use Psr\Http\Client\ClientInterface;
use Psr\Http\Message\RequestInterface;
use Psr\Http\Message\ResponseInterface;

/**
 * A minimal PSR-18 client that replays a queue of canned responses and records
 * every {@see RequestInterface} it is handed, so tests can assert what the
 * Psr18ApiClient put on the wire. Mirrors the role of the Symfony MockHttpClient
 * in the DefaultApiClient unit tests, exercising the SAME shared orchestration
 * ({@see PetstoreClient\AbstractApiClient}) through the PSR-18 transport.
 */
final class StubPsr18Client implements ClientInterface
{
    /** @var list<ResponseInterface> */
    private array $responses;

    /** @var list<RequestInterface> */
    public array $requests = [];

    public function __construct(ResponseInterface ...$responses)
    {
        $this->responses = array_values($responses);
    }

    public function sendRequest(RequestInterface $request): ResponseInterface
    {
        /* A real client reads the body as it sends it, so a streamed body is read
         * here, during the send, and the request is recorded with what was sent. */
        $body = $request->getBody();
        if ($body->isSeekable()) {
            $body->rewind();
        }
        $sent = '';
        while (!$body->eof()) {
            $sent .= $body->read(65536);
        }
        $this->requests[] = $request->withBody(\Nyholm\Psr7\Stream::create($sent));
        if ($this->responses === []) {
            throw new class ('no stubbed response remaining') extends \RuntimeException implements
                ClientExceptionInterface
            {
            };
        }

        return array_shift($this->responses);
    }
}
