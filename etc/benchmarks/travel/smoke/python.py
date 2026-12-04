"""Smoke test: call the generated Python SDK against a mock server and check the typed results."""

import asyncio
import os
import uuid

from train_travel_api.client import Client
from train_travel_api.models.booking import Booking

BOOKING_ID = uuid.UUID("1725ff48-ab45-4bb5-9d02-88745177dedb")
TRIP_ID = uuid.UUID("4f4e4e10-c824-4d63-b37a-d8d698862f1d")


def report(label: str, ok: bool) -> bool:
    print(f"{'PASS' if ok else 'FAIL'} {label}", flush=True)
    return ok


async def main(client: Client) -> bool:
    results = []

    try:
        listing = await client.bookings.get_bookings()
        results.append(
            report(
                "list bookings",
                bool(listing.data) and listing.data[0].passenger_name is not None,
            )
        )
    except Exception as error:
        results.append(report(f"list bookings ({error})", False))

    try:
        booking = await client.bookings.get_booking(BOOKING_ID)
        results.append(
            report(
                "get booking by id",
                booking.trip_id is not None and booking.passenger_name is not None,
            )
        )
    except Exception as error:
        results.append(report(f"get booking by id ({error})", False))

    try:
        created = await client.bookings.create_booking(
            Booking(trip_id=TRIP_ID, passenger_name="John Doe", has_bicycle=True, has_dog=True)
        )
        results.append(
            report(
                "create booking with a typed body",
                created.passenger_name is not None and created.trip_id is not None,
            )
        )
    except Exception as error:
        results.append(report(f"create booking with a typed body ({error})", False))

    return all(results)


if __name__ == "__main__":
    with Client.with_token(os.environ["SMOKE_BASE_URL"], os.environ["SMOKE_TOKEN"]) as sdk:
        raise SystemExit(0 if asyncio.run(main(sdk)) else 1)
