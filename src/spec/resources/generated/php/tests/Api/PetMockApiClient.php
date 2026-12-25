<?php

declare(strict_types=1);

namespace PetstoreClient\Test\Api;

use PetstoreClient\ResponseHeaders;
use PetstoreClient\ApiClient;
use PetstoreClient\ApiHttpResponse;
use PetstoreClient\ByteStream;
use PetstoreClient\StreamingApiClient;

/**
 * A mock API client that returns a canned response for testing error and binary handling.
 */
class PetMockApiClient implements ApiClient, StreamingApiClient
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

    /**
     * Returns the canned body as a stream that delivers it in one chunk.
     *
     * @param array<string, string> $headers
     */
    public function sendStreaming(
        string $method,
        string $url,
        array $headers,
        mixed $body,
        ?int $timeoutMs = null,
        ?int $maxRetries = null,
        ?int $idleTimeoutMs = null,
        array $omitDefaultHeaders = [],
    ): ByteStream {
        $pending = [$this->body];

        return new ByteStream(
            $this->statusCode,
            new ResponseHeaders(['content-type' => $this->contentType]),
            static function () use (&$pending): ?string {
                return array_shift($pending);
            },
            static function (): void {
            }
        );
    }
}
