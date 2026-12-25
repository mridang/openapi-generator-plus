// Smoke test: call the generated C# SDK against a mock server and check the typed results.
#nullable enable

using TrainTravelApi;
using TrainTravelApi.Models;

static bool Report(string label, bool ok)
{
    Console.WriteLine($"{(ok ? "PASS" : "FAIL")} {label}");
    return ok;
}

var host = Environment.GetEnvironmentVariable("SMOKE_BASE_URL")
    ?? throw new InvalidOperationException("SMOKE_BASE_URL is not set");
var token = Environment.GetEnvironmentVariable("SMOKE_TOKEN")
    ?? throw new InvalidOperationException("SMOKE_TOKEN is not set");

using var client = Client.WithToken(host, token);

var listing = await client.Bookings.GetBookingsAsync();
var listed = Report(
    "list bookings",
    listing.Data is { Count: > 0 } data && data[0].PassengerName.Length > 0);

var booking = await client.Bookings.GetBookingAsync(Guid.Parse("1725ff48-ab45-4bb5-9d02-88745177dedb"));
var fetched = Report("get booking by id", booking.TripId != Guid.Empty && booking.PassengerName.Length > 0);

var created = await client.Bookings.CreateBookingAsync(new Booking
{
    TripId = Guid.Parse("4f4e4e10-c824-4d63-b37a-d8d698862f1d"),
    PassengerName = "John Doe",
    HasBicycle = true,
    HasDog = true,
});
var posted = Report("create booking with a typed body", created.TripId != Guid.Empty && created.PassengerName.Length > 0);

return listed && fetched && posted ? 0 : 1;
