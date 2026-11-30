<?php

declare(strict_types=1);

namespace PetstoreClient\Test;

use DateTimeImmutable;
use Psr\Clock\ClockInterface;

/**
 * A hand-written clock for tests. It stands still until the test moves it, so no test waits for
 * real time and no test replaces a global function.
 */
final class FakeClock implements ClockInterface
{
    public function __construct(private float $seconds = 1_000_000.0)
    {
    }

    public function now(): DateTimeImmutable
    {
        return new DateTimeImmutable('@' . (int) floor($this->seconds));
    }

    /** Move the clock to the given epoch second. */
    public function set(float $seconds): void
    {
        $this->seconds = $seconds;
    }

    /** Move the clock on by the given number of seconds. */
    public function advance(float $seconds): void
    {
        $this->seconds += $seconds;
    }
}
