<?php

declare(strict_types=1);

use PetstoreClient\ResponseHeaders;
use PetstoreClient\CallHookChain;
use PetstoreClient\CallInfo;
use PetstoreClient\CallOutcome;
use PetstoreClient\PreciseDuration;
use PetstoreClient\SystemClock;
use PetstoreClient\Test\RecordingCallHook;

function chainTestInfo(): CallInfo
{
    /* phpcs:ignore Generic.Files.LineLength.TooLong */
    return new CallInfo('listThings', 'GET', '/things', 'https://api.example.com/things', 'api.example.com', new SystemClock());
}

test('chained hooks start in order finish their observers in reverse and skip a no op hook', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $first = new RecordingCallHook(name: 'a', log: $log);
    $second = new RecordingCallHook(name: 'b', log: $log);
    $third = new RecordingCallHook(name: 'c', log: $log);
    $headers = [];

    $observer = CallHookChain::chain($first, $second, $third)->start(chainTestInfo(), $headers);
    expect($observer)->not->toBeNull();
    $observer?->finish(new CallOutcome(200, new ResponseHeaders([]), null, new PreciseDuration()));

    expect($log->getArrayCopy())->toBe(['start:a', 'start:b', 'start:c', 'finish:c', 'finish:b', 'finish:a']);
})->group('hooks020');

test('a hook that returns no observer is skipped while the other hooks still finish', function (): void {
    /** @var \ArrayObject<int, string> $log */
    $log = new \ArrayObject();
    $first = new RecordingCallHook(name: 'a', log: $log);
    $silent = new RecordingCallHook(observe: false, name: 'silent', log: $log);
    $last = new RecordingCallHook(name: 'z', log: $log);
    $headers = [];

    $observer = (new CallHookChain($first, $silent, $last))->start(chainTestInfo(), $headers);
    $observer?->finish(new CallOutcome(200, new ResponseHeaders([]), null, new PreciseDuration()));

    expect($log->getArrayCopy())->toBe(['start:a', 'start:silent', 'start:z', 'finish:z', 'finish:a']);
})->group('langphp068');

test('the chain returns no observer when no hook returns one', function (): void {
    $headers = [];

    $observer = CallHookChain::chain(new RecordingCallHook(observe: false))->start(chainTestInfo(), $headers);

    expect($observer)->toBeNull();
})->group('langphp069');

test('headers edited by one hook are handed on to the next hook', function (): void {
    $addOne = new RecordingCallHook(edit: static fn (array $headers): array => $headers + ['X-One' => '1']);
    $addTwo = new RecordingCallHook(edit: static fn (array $headers): array => $headers + ['X-Two' => '2']);
    $headers = ['X-Base' => 'b'];

    CallHookChain::chain($addOne, $addTwo)->start(chainTestInfo(), $headers);

    expect($headers)->toBe(['X-Base' => 'b', 'X-One' => '1', 'X-Two' => '2']);
    expect($addTwo->headersSeen[0])->toBe(['X-Base' => 'b', 'X-One' => '1']);
})->group('langrust084');
