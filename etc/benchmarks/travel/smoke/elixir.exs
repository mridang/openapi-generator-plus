# Smoke test: call the generated Elixir SDK against a mock server and check the typed results.
alias PetstoreClient.Api.BookingsApi
alias PetstoreClient.Client
alias PetstoreClient.Models.Booking

defmodule Smoke do
  def report(label, ok) do
    IO.puts("#{if ok, do: "PASS", else: "FAIL"} #{label}")
    ok
  end

  def check(label, call, verify) do
    case call.() do
      {:ok, value} -> report(label, verify.(value))
      {:error, error} -> report("#{label} (#{inspect(error)})", false)
    end
  end
end

client = Client.with_token(System.fetch_env!("SMOKE_BASE_URL"), System.fetch_env!("SMOKE_TOKEN"))

results = [
  Smoke.check(
    "list bookings",
    fn -> BookingsApi.get_bookings(client.bookings) end,
    fn listing -> is_list(listing.data) and listing.data != [] and hd(listing.data).passenger_name != nil end
  ),
  Smoke.check(
    "get booking by id",
    fn -> BookingsApi.get_booking(client.bookings, "1725ff48-ab45-4bb5-9d02-88745177dedb") end,
    fn booking -> booking.trip_id != nil and booking.passenger_name != nil end
  ),
  Smoke.check(
    "create booking with a typed body",
    fn ->
      BookingsApi.create_booking(client.bookings, %Booking{
        trip_id: "4f4e4e10-c824-4d63-b37a-d8d698862f1d",
        passenger_name: "John Doe",
        has_bicycle: true,
        has_dog: true
      })
    end,
    fn created -> created.trip_id != nil and created.passenger_name != nil end
  )
]

:ok = Client.close(client)
System.halt(if Enum.all?(results), do: 0, else: 1)
