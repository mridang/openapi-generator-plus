<?php

declare(strict_types=1);

namespace PetstoreClient\Test;

use PetstoreClient\Api\BaseApi;
use PetstoreClient\ApiResult;
use PetstoreClient\OperationMetadata;
use PetstoreClient\ByteStream;
use PetstoreClient\CancellationToken;
use PetstoreClient\SseStream;
use PetstoreClient\StreamOptions;
use PetstoreClient\Auth\Authenticator;

class TestableApi extends BaseApi
{
    /**
     * @param array<string, mixed> $queryParams
     * @param array<string, string> $headerParams
     * @param array<string> $accepts
     * @param array<string, string>|null $callHeaders
     */
    public function call(
        string $method,
        string $path,
        array $queryParams,
        array $headerParams,
        mixed $body,
        array $accepts,
        ?string $contentType,
        ?string $returnType = null,
        ?Authenticator $auth = null,
        ?int $maxRetries = null,
        ?CancellationToken $cancellationToken = null,
        ?array $callHeaders = null
    ): mixed {
        return $this->invokeApiForResult(
            $method,
            $path,
            $queryParams,
            $headerParams,
            $body,
            $accepts,
            $contentType,
            $returnType,
            $auth,
            headers: $callHeaders,
            maxRetries: $maxRetries,
            cancellationToken: $cancellationToken
        )->data;
    }

    /**
     * Sends a GET with headers of the caller for this one call.
     *
     * @param array<string, string> $callHeaders
     */
    public function callWithHeaders(array $callHeaders): mixed
    {
        return $this->invokeApiForResult(
            'GET',
            '/items',
            [],
            [],
            null,
            ['application/json'],
            null,
            'object',
            headers: $callHeaders
        )->data;
    }

    /**
     * Sends a POST with headers of the caller for this one call.
     *
     * @param array<string, string> $callHeaders
     */
    public function postWithHeaders(array $callHeaders): mixed
    {
        return $this->invokeApiForResult(
            'POST',
            '/items',
            [],
            [],
            null,
            ['application/json'],
            null,
            'object',
            headers: $callHeaders
        )->data;
    }

    /**
     * Sends a request the way a generated operation does, naming the operation, so a test can
     * see what the call hook is told.
     *
     * @param array<string, mixed>  $queryParams
     * @param array<string, string> $headerParams
     * @param array<string>         $accepts
     * @return ApiResult<mixed>
     */
    public function callOperation(
        string $operationId,
        string $urlTemplate,
        string $method,
        string $path,
        array $queryParams = [],
        array $headerParams = [],
        mixed $body = null,
        array $accepts = ['application/json'],
        ?string $contentType = null,
        ?string $returnType = null,
        ?Authenticator $auth = null,
    ): ApiResult {
        return $this->invokeApiForResult(
            $method,
            $path,
            $queryParams,
            $headerParams,
            $body,
            $accepts,
            $contentType,
            $returnType,
            $auth,
            metadata: new OperationMetadata($operationId, $method, $urlTemplate)
        );
    }

    /**
     * Sends a request the way a generated operation does, with the security requirement of
     * the operation, so a test can see which scheme credential is applied.
     *
     * @param array<string> $accepts
     * @param list<list<string>> $securityRequirements
     */
    public function callWithRequirements(array $accepts, array $securityRequirements): mixed
    {
        return $this->invokeApiForResult(
            'GET',
            '/test/echo',
            [],
            [],
            null,
            $accepts,
            'application/json',
            null,
            securityRequirements: $securityRequirements
        )->data;
    }

    /**
     * Sends a request the way a generated operation with a binary response does and returns the
     * result that holds the open stream.
     *
     * @param array<string, mixed>  $queryParams
     * @param array<string, string> $headerParams
     * @param array<string>         $accepts
     * @return ApiResult<ByteStream>
     */
    public function stream(
        string $method,
        string $path,
        array $queryParams = [],
        array $headerParams = [],
        mixed $body = null,
        array $accepts = ['application/octet-stream'],
        ?string $contentType = null,
        ?Authenticator $auth = null,
        ?CancellationToken $cancellationToken = null,
    ): ApiResult {
        return $this->invokeApiForStream(
            $method,
            $path,
            $queryParams,
            $headerParams,
            $body,
            $accepts,
            $contentType,
            $auth,
            cancellationToken: $cancellationToken
        );
    }

    /**
     * Sends a request the way a generated server-sent events operation does and returns the stream.
     *
     * @param array<string, string> $headerParams
     *
     * @return SseStream<mixed>
     */
    public function events(array $headerParams = [], ?StreamOptions $streamOptions = null): SseStream
    {
        return $this->invokeApiForSse(
            'GET',
            '/items/events',
            [],
            $headerParams,
            null,
            ['text/event-stream'],
            'application/json',
            metadata: new OperationMetadata('watchEvents', 'GET', '/items/events'),
            streamOptions: $streamOptions
        );
    }
}
