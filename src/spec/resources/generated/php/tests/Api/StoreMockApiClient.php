<?php

declare(strict_types=1);

namespace PetstoreClient\Test\Api;

use PetstoreClient\ResponseHeaders;
use PetstoreClient\ApiClient;
use PetstoreClient\ApiHttpResponse;

/**
 * A mock API client that returns a canned response for testing error handling.
 */
class StoreMockApiClient implements ApiClient
{
    public function __construct(
        private readonly int $statusCode,
        private readonly string $body,
        private readonly string $contentType = 'application/json'
    ) {
    }

    public function close(): void
    {
    }

    /** @param array<string, string> $headers */
    public function sendRequest(
        string $method,
        string $url,
        array $headers,
        mixed $body,
        bool $noRedirect = false,
        bool $noDefaultHeaders = false,
        array $omitDefaultHeaders = [],
    ): ApiHttpResponse {
        /* phpcs:ignore Generic.Files.LineLength.TooLong */
        return new ApiHttpResponse($this->statusCode, $this->body, new ResponseHeaders(['Content-Type' => $this->contentType]));
    }
}
