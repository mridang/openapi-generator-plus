// Smoke test: call the generated Node SDK against a mock server and check the typed results.
import { Client, type Booking, type UUID } from "train-travel-api";

const BOOKING_ID = "1725ff48-ab45-4bb5-9d02-88745177dedb" as UUID;
const TRIP_ID = "4f4e4e10-c824-4d63-b37a-d8d698862f1d" as UUID;

function report(label: string, ok: boolean): boolean {
  console.log(`${ok ? "PASS" : "FAIL"} ${label}`);
  return ok;
}

async function check(label: string, run: () => Promise<boolean>): Promise<boolean> {
  try {
    return report(label, await run());
  } catch (error) {
    return report(`${label} (${(error as Error).message})`, false);
  }
}

async function main(): Promise<boolean> {
  const client = Client.withToken(process.env.SMOKE_BASE_URL!, process.env.SMOKE_TOKEN!);
  try {
    const results = [
      await check("list bookings", async () => {
        const listing = await client.bookings.getBookings();
        return (listing.data?.length ?? 0) > 0 && listing.data![0].passenger_name !== undefined;
      }),
      await check("get booking by id", async () => {
        const booking = await client.bookings.getBooking(BOOKING_ID);
        return booking.trip_id !== undefined && booking.passenger_name !== undefined;
      }),
      await check("create booking with a typed body", async () => {
        const body: Booking = { trip_id: TRIP_ID, passenger_name: "John Doe", has_bicycle: true, has_dog: true };
        const created = await client.bookings.createBooking(body);
        return created.trip_id !== undefined && created.passenger_name !== undefined;
      }),
    ];
    return results.every(Boolean);
  } finally {
    await client.close();
  }
}

main().then(
  (ok) => process.exit(ok ? 0 : 1),
  (error) => {
    console.log(`FAIL ${(error as Error).message}`);
    process.exit(1);
  },
);
