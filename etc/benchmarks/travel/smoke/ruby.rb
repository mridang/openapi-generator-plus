# frozen_string_literal: true

# Smoke test: call the generated Ruby SDK against a mock server and check the typed results.
require 'train_travel_api'

BOOKING_ID = '1725ff48-ab45-4bb5-9d02-88745177dedb'
TRIP_ID = '4f4e4e10-c824-4d63-b37a-d8d698862f1d'

def report(label, ok)
  puts "#{ok ? 'PASS' : 'FAIL'} #{label}"
  ok
end

def check(label)
  report(label, yield)
rescue StandardError => e
  report("#{label} (#{e.message})", false)
end

client = TrainTravelApi::Client::TrainTravelApi.with_token(ENV.fetch('SMOKE_BASE_URL'), ENV.fetch('SMOKE_TOKEN'))
begin
  results = [
    check('list bookings') do
      listing = client.bookings.get_bookings
      !listing.data.nil? && !listing.data.empty? && !listing.data.first.passenger_name.nil?
    end,
    check('get booking by id') do
      booking = client.bookings.get_booking(BOOKING_ID)
      !booking.trip_id.nil? && !booking.passenger_name.nil?
    end,
    check('create booking with a typed body') do
      body = TrainTravelApi::Client::Models::Booking.new(
        trip_id: TRIP_ID, passenger_name: 'John Doe', has_bicycle: true, has_dog: true
      )
      created = client.bookings.create_booking(body)
      !created.trip_id.nil? && !created.passenger_name.nil?
    end
  ]
  exit(results.all? ? 0 : 1)
ensure
  client.close
end
