<?php

declare(strict_types=1);

// Smoke test: call the generated PHP SDK against a mock server and check the typed results.

use PetstoreClient\Client;
use PetstoreClient\Models\Booking;
use Symfony\Component\Uid\Uuid;

require __DIR__ . '/vendor/autoload.php';

function report(string $label, bool $ok): bool
{
    echo ($ok ? 'PASS' : 'FAIL') . " {$label}\n";

    return $ok;
}

function check(string $label, callable $probe): bool
{
    try {
        return report($label, $probe());
    } catch (\Throwable $error) {
        return report("{$label} (" . $error->getMessage() . ')', false);
    }
}

$client = Client::withToken((string) getenv('SMOKE_BASE_URL'), (string) getenv('SMOKE_TOKEN'));
try {
    $results = [
        check('list bookings', function () use ($client): bool {
            $listing = $client->bookings->getBookings();

            return $listing->data !== null && $listing->data->count() > 0
                && $listing->data->get(0)->passengerName !== '';
        }),
        check('get booking by id', function () use ($client): bool {
            $booking = $client->bookings->getBooking(Uuid::fromString('1725ff48-ab45-4bb5-9d02-88745177dedb'));

            return $booking->tripId !== null && $booking->passengerName !== '';
        }),
        check('create booking with a typed body', function () use ($client): bool {
            $created = $client->bookings->createBooking(new Booking(
                Uuid::fromString('4f4e4e10-c824-4d63-b37a-d8d698862f1d'),
                'John Doe',
                null,
                true,
                true,
            ));

            return $created->tripId !== null && $created->passengerName !== '';
        }),
    ];
} finally {
    $client->close();
}

exit(in_array(false, $results, true) ? 1 : 0);
