// Smoke test: call the generated Kotlin SDK against a mock server and check the typed results.
package com.example.traintravelapi.examples

import com.example.traintravelapi.Client
import com.example.traintravelapi.models.Booking
import kotlin.system.exitProcess
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.runBlocking

private suspend fun check(label: String, probe: suspend () -> Boolean): Boolean {
    val ok =
        try {
            probe()
        } catch (error: Exception) {
            println("FAIL $label ($error)")
            return false
        }
    println("${if (ok) "PASS" else "FAIL"} $label")
    return ok
}

@OptIn(ExperimentalUuidApi::class)
fun main() {
    val client = Client.withToken(System.getenv("SMOKE_BASE_URL"), System.getenv("SMOKE_TOKEN"))
    val results =
        try {
            runBlocking {
                listOf(
                    check("list bookings") {
                        val listing = client.bookings.getBookings()
                        listing.data?.firstOrNull()?.passengerName?.isNotEmpty() == true
                    },
                    check("get booking by id") {
                        val booking = client.bookings.getBooking(Uuid.parse("1725ff48-ab45-4bb5-9d02-88745177dedb"))
                        booking.passengerName.isNotEmpty()
                    },
                    check("create booking with a typed body") {
                        val created =
                            client.bookings.createBooking(
                                Booking(
                                    tripId = Uuid.parse("4f4e4e10-c824-4d63-b37a-d8d698862f1d"),
                                    passengerName = "John Doe",
                                    hasBicycle = true,
                                    hasDog = true,
                                )
                            )
                        created.passengerName.isNotEmpty()
                    },
                )
            }
        } finally {
            client.close()
        }
    exitProcess(if (results.all { it }) 0 else 1)
}
