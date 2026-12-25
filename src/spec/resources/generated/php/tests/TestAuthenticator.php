<?php

declare(strict_types=1);

namespace PetstoreClient\Test;

use PetstoreClient\Auth\Authenticator;
use PetstoreClient\CancellationToken;

class TestAuthenticator implements Authenticator
{
    /**
     * @param array<string, string> $headers
     * @param array<string, string> $queryParams
     * @param array<string, string> $cookies
     */
    public function __construct(
        private readonly array $headers = [],
        private readonly array $queryParams = [],
        private readonly array $cookies = [],
        private readonly string $host = ''
    ) {
    }

    public function getHost(): string
    {
        return $this->host;
    }

    public function getAuthHeaders(?CancellationToken $cancellationToken = null): array
    {
        return $this->headers;
    }

    public function getQueryParams(): array
    {
        return $this->queryParams;
    }

    public function getCookieParams(): array
    {
        return $this->cookies;
    }
}
