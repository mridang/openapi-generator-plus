// Smoke test: call the generated Dart SDK against a mock server and check the typed results.
import 'dart:io';

import 'package:train_travel_api/train_travel_api.dart';

void report(String label, bool ok) {
  stdout.writeln('${ok ? 'PASS' : 'FAIL'} $label');
}

Future<bool> check(String label, Future<bool> Function() probe) async {
  try {
    final ok = await probe();
    report(label, ok);
    return ok;
  } catch (error) {
    report('$label ($error)', false);
    return false;
  }
}

Future<void> main() async {
  final client = Client.withToken(
    host: Platform.environment['SMOKE_BASE_URL']!,
    accessToken: Platform.environment['SMOKE_TOKEN'],
  );
  try {
    final results = [
      await check('list bookings', () async {
        final listing = await client.bookings.getBookings(null);
        final data = listing.data;
        return data != null && data.isNotEmpty && data.first.passengerName.isNotEmpty;
      }),
      await check('get booking by id', () async {
        final booking = await client.bookings.getBooking(
          UuidValue.fromString('1725ff48-ab45-4bb5-9d02-88745177dedb'),
          null,
        );
        return booking.passengerName.isNotEmpty;
      }),
      await check('create booking with a typed body', () async {
        final created = await client.bookings.createBooking(
          Booking(
            tripId: UuidValue.fromString('4f4e4e10-c824-4d63-b37a-d8d698862f1d'),
            passengerName: 'John Doe',
            hasBicycle: true,
            hasDog: true,
          ),
          null,
        );
        return created.passengerName.isNotEmpty;
      }),
    ];
    exitCode = results.every((ok) => ok) ? 0 : 1;
  } finally {
    client.close();
  }
}
