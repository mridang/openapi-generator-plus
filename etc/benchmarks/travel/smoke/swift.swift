// Smoke test: call the generated Swift SDK against a mock server and check the typed results.
import Foundation
import TrainTravelApi

func check(_ label: String, _ probe: () async throws -> Bool) async -> Bool {
  do {
    let ok = try await probe()
    print("\(ok ? "PASS" : "FAIL") \(label)")
    return ok
  } catch {
    print("FAIL \(label) (\(error))")
    return false
  }
}

@main
struct Quickstart {
  static func main() async {
    let environment = ProcessInfo.processInfo.environment
    let client: Client
    do {
      client = try Client.withToken(
        host: environment["SMOKE_BASE_URL"] ?? "", accessToken: environment["SMOKE_TOKEN"] ?? "")
    } catch {
      print("FAIL create client (\(error))")
      exit(1)
    }

    var results: [Bool] = []
    results.append(
      await check("list bookings") {
        let listing = try await client.bookings.getBookings()
        return listing.data?.first?.passengerName.isEmpty == false
      })
    results.append(
      await check("get booking by id") {
        let booking = try await client.bookings.getBooking(
          bookingId: UUID(uuidString: "1725ff48-ab45-4bb5-9d02-88745177dedb")!)
        return !booking.passengerName.isEmpty
      })
    results.append(
      await check("create booking with a typed body") {
        let created = try await client.bookings.createBooking(
          booking: Booking(
            tripId: UUID(uuidString: "4f4e4e10-c824-4d63-b37a-d8d698862f1d")!,
            passengerName: "John Doe", hasBicycle: true, hasDog: true))
        return !created.passengerName.isEmpty
      })

    client.close()
    exit(results.allSatisfy { $0 } ? 0 : 1)
  }
}
