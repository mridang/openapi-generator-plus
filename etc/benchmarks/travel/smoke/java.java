// Smoke test: call the generated Java SDK against a mock server and check the typed results.
import com.example.traintravelapi.Client;
import com.example.traintravelapi.models.Booking;
import java.util.UUID;

public final class Smoke {

  @FunctionalInterface
  private interface Probe {
    boolean run() throws Exception;
  }

  private static boolean check(String label, Probe probe) {
    boolean ok;
    try {
      ok = probe.run();
    } catch (Exception error) {
      System.out.println("FAIL " + label + " (" + error + ")");
      return false;
    }
    System.out.println((ok ? "PASS " : "FAIL ") + label);
    return ok;
  }

  public static void main(String[] args) {
    Client client = Client.withToken(System.getenv("SMOKE_BASE_URL"), System.getenv("SMOKE_TOKEN"));
    try {
      boolean listed =
          check(
              "list bookings",
              () -> {
                var listing = client.getBookings().getBookings();
                return listing.data != null
                    && !listing.data.isEmpty()
                    && listing.data.get(0).passengerName != null;
              });
      boolean fetched =
          check(
              "get booking by id",
              () -> {
                var booking =
                    client.getBookings().getBooking(UUID.fromString("1725ff48-ab45-4bb5-9d02-88745177dedb"));
                return booking.tripId != null && booking.passengerName != null;
              });
      boolean created =
          check(
              "create booking with a typed body",
              () -> {
                var body =
                    Booking.builder()
                        .tripId(UUID.fromString("4f4e4e10-c824-4d63-b37a-d8d698862f1d"))
                        .passengerName("John Doe")
                        .hasBicycle(true)
                        .hasDog(true)
                        .build();
                var response = client.getBookings().createBooking(body);
                return response.tripId != null && response.passengerName != null;
              });
      System.exit(listed && fetched && created ? 0 : 1);
    } finally {
      client.close();
    }
  }
}
