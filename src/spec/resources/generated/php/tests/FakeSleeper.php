<?php

declare(strict_types=1);

namespace PetstoreClient\Test;

use PetstoreClient\Sleeper;

/**
 * A hand-written sleeper for tests. It records each wait and moves the fake clock on by it, so a
 * retry or a poll loop runs without waiting for real time.
 */
final class FakeSleeper implements Sleeper
{
    /** @param \ArrayObject<int, int> $slept the waits, in seconds, in the order they were asked for */
    public function __construct(private readonly FakeClock $clock, private readonly \ArrayObject $slept)
    {
    }

    public function sleep(float $seconds): void
    {
        $this->slept->append((int) $seconds);
        $this->clock->advance($seconds);
    }
}
