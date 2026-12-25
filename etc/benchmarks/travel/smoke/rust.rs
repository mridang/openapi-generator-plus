// Smoke test: call the generated Rust SDK against a mock server and check the typed results.
use train_travel_api::models::Booking;
use train_travel_api::Client;
use uuid::Uuid;

fn report(label: &str, ok: bool) -> bool {
    println!("{} {label}", if ok { "PASS" } else { "FAIL" });
    ok
}

fn report_error(label: &str, error: impl std::fmt::Display) -> bool {
    report(&format!("{label} ({error})"), false)
}

#[tokio::main]
async fn main() -> Result<(), Box<dyn std::error::Error + Send + Sync>> {
    let host = std::env::var("SMOKE_BASE_URL")?;
    let token = std::env::var("SMOKE_TOKEN")?;
    let client = Client::with_token(Some(&host), Some(&token), None)?;

    let mut results = Vec::new();

    match client.bookings.get_bookings(None).await {
        Ok(listing) => results.push(report(
            "list bookings",
            listing
                .data
                .as_ref()
                .is_some_and(|data| !data.is_empty() && !data[0].passenger_name.is_empty()),
        )),
        Err(error) => results.push(report_error("list bookings", error)),
    }

    let booking_id = Uuid::parse_str("1725ff48-ab45-4bb5-9d02-88745177dedb")?;
    match client.bookings.get_booking(booking_id, None).await {
        Ok(booking) => results.push(report(
            "get booking by id",
            !booking.passenger_name.is_empty(),
        )),
        Err(error) => results.push(report_error("get booking by id", error)),
    }

    let body = Booking {
        id: None,
        trip_id: Uuid::parse_str("4f4e4e10-c824-4d63-b37a-d8d698862f1d")?,
        passenger_name: "John Doe".to_string(),
        has_bicycle: Some(true),
        has_dog: Some(true),
    };
    match client.bookings.create_booking(body, None, None).await {
        Ok(created) => results.push(report(
            "create booking with a typed body",
            !created.passenger_name.is_empty(),
        )),
        Err(error) => results.push(report_error("create booking with a typed body", error)),
    }

    client.close();
    if results.iter().all(|ok| *ok) {
        Ok(())
    } else {
        Err("smoke checks failed".into())
    }
}
