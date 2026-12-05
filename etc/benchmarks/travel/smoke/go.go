// Smoke test: call the generated Go SDK against a mock server and check the typed results.
package main

import (
	"context"
	"fmt"
	"os"

	"github.com/google/uuid"

	traintravelapi "traintravelapi/pkg"
	"traintravelapi/pkg/models"
)

var (
	bookingID  = uuid.MustParse("1725ff48-ab45-4bb5-9d02-88745177dedb")
	tripID     = uuid.MustParse("4f4e4e10-c824-4d63-b37a-d8d698862f1d")
	hasBicycle = true
	hasDog     = true
)

func report(label string, ok bool, err error) bool {
	switch {
	case err != nil:
		fmt.Printf("FAIL %s (%v)\n", label, err)
	case !ok:
		fmt.Printf("FAIL %s\n", label)
	default:
		fmt.Printf("PASS %s\n", label)
	}
	return err == nil && ok
}

func main() {
	client, err := traintravelapi.NewClientWithToken(os.Getenv("SMOKE_BASE_URL"), os.Getenv("SMOKE_TOKEN"), nil)
	if err != nil {
		fmt.Println("FAIL create client:", err)
		os.Exit(1)
	}
	defer func() { _ = client.Close() }()

	ctx := context.Background()
	results := []bool{}

	listing, err := client.Bookings.GetBookings(ctx, nil)
	results = append(results, report("list bookings", err == nil && listing != nil && listing.Data != nil &&
		len(*listing.Data) > 0 && (*listing.Data)[0].PassengerName != "", err))

	booking, err := client.Bookings.GetBooking(ctx, bookingID)
	results = append(results, report("get booking by id", err == nil && booking != nil &&
		booking.TripId != uuid.Nil && booking.PassengerName != "", err))

	created, err := client.Bookings.CreateBooking(ctx, models.Booking{
		TripId:        tripID,
		PassengerName: "John Doe",
		HasBicycle:    &hasBicycle,
		HasDog:        &hasDog,
	}, nil)
	results = append(results, report("create booking with a typed body", err == nil && created != nil &&
		created.TripId != uuid.Nil && created.PassengerName != "", err))

	for _, ok := range results {
		if !ok {
			os.Exit(1)
		}
	}
}
