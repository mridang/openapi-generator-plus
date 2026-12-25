<?php

declare(strict_types=1);

namespace PetstoreClient\Test;

use PetstoreClient\ResponseHeaders;
use PetstoreClient\ApiClient;
use PetstoreClient\ApiHttpResponse;

class CapturingApiClient implements ApiClient
{
    public string $capturedUrl = '';
    /** @var array<string, string> */
    public array $capturedHeaders = [];
    public mixed $capturedBody = null;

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
        $this->capturedUrl = $url;
        $this->capturedHeaders = $headers;
        $this->capturedBody = $body;
        return new ApiHttpResponse(200, '{}', new ResponseHeaders(['Content-Type' => 'application/json']));
    }
}
