# Swagger Petstore - OpenAPI 3.0 SDK - API reference

Every operation of the API, with an example that passes what the operation requires. Each example is a function that takes the client the [README](README.md) builds. A value no example can make up, such as a file, is an argument of that function. The optional parameters and the per-call settings of an operation are described in its documentation comment.

## `client.adoptions`

### `create_adoption`

`POST /adoptions`

Create an adoption request

```rust file
use petstore::Client;
use petstore::models::Adoption;
use petstore::models::AdoptionStatusEnum;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.adoptions.create_adoption(Adoption::new(uuid::Uuid::parse_str("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01").expect("the value is a uuid"), 1, "2026-01-31T12:30:45Z".parse::<petstore::date_time::DateTime>().expect("the value is a date-time"), true, AdoptionStatusEnum::Pending), None).await?;
    Ok(())
}
```

### `find_pets_by_status`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use list_pet_catalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `get_adoption`

`GET /adoptions/{adoptionId}`

Fetch the decision on an adoption

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.adoptions.get_adoption(uuid::Uuid::parse_str("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01").expect("the value is a uuid"), None).await?;
    Ok(())
}
```

### `upload_adoption_contract`

`PUT /adoptions/{adoptionId}/contract`

Upload the signed adoption contract

```rust file
use petstore::Client;
use petstore::BodySource;

async fn call(client: &Client, body: BodySource) -> Result<(), petstore::Error> {
    client.adoptions.upload_adoption_contract(uuid::Uuid::parse_str("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01").expect("the value is a uuid"), body, None).await?;
    Ok(())
}
```

## `client.documents`

### `search_documents`

`GET /search/documents`

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.documents.search_documents(None).await?;
    Ok(())
}
```

## `client.health`

### `ping_health`

`GET /health/ping`

Reports that the service is up, with a body that names no model

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.health.ping_health(None).await?;
    Ok(())
}
```

### `probe_health`

`GET /health/probe/{probe}`

Probes one component, whose path parameter is an inline union with no schema name

```rust file
use petstore::Client;
use petstore::models::ProbeHealthProbeParameter;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.health.probe_health(ProbeHealthProbeParameter::String(String::from("example")), None).await?;
    Ok(())
}
```

## `client.notices`

### `acknowledge_notice`

`POST /notices/acknowledgement`

Acknowledge a notice

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.notices.acknowledge_notice(None).await?;
    Ok(())
}
```

### `attach_notice_image`

`PUT /notices/attachment`

Attach an image to the notice board

```rust file
use petstore::Client;
use petstore::BodySource;

async fn call(client: &Client, body: BodySource) -> Result<(), petstore::Error> {
    client.notices.attach_notice_image(body, None, None).await?;
    Ok(())
}
```

## `client.pet`

### `add_pet`

`POST /pet`

Add a new pet to the store

```rust file
use petstore::Client;
use petstore::models::Pet;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.add_pet(Pet::new(String::from("doggie"), std::collections::HashSet::from([String::from("example")])), None).await?;
    Ok(())
}
```

### `add_pet_label`

`POST /pet/{petId}/label`

Add a label to a pet

```rust file
use petstore::Client;
use petstore::models::PetLabel;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.add_pet_label(1, PetLabel::new(String::from("vaccinated")), None).await?;
    Ok(())
}
```

### `add_pet_label_form`

`POST /pet/{petId}/label`

Add a label to a pet

```rust file
use petstore::Client;
use petstore::api::options::AddPetLabelFormOptions;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.add_pet_label_form(1, Some(&AddPetLabelFormOptions::new(String::from("vaccinated")))).await?;
    Ok(())
}
```

### `add_pet_photos`

`POST /pet/{petId}/photos`

Add photos to the pet's gallery

```rust file
use petstore::Client;
use petstore::BodySource;
use petstore::api::options::AddPetPhotosOptions;
use petstore::models::PhotoMetadata;

async fn call(client: &Client, files: Vec<BodySource>) -> Result<(), petstore::Error> {
    client.pet.add_pet_photos(1, Some(&AddPetPhotosOptions::new(files, PhotoMetadata::new()))).await?;
    Ok(())
}
```

### `add_pet_treatment`

`POST /pet/{petId}/treatment`

Record a treatment for a pet

```rust file
use petstore::Client;
use petstore::models::PetTreatment;

async fn call(client: &Client, pet_treatment: PetTreatment) -> Result<(), petstore::Error> {
    client.pet.add_pet_treatment(1, pet_treatment, None).await?;
    Ok(())
}
```

### `append_pet_note`

`POST /pet/{petId}/notes/append`

Appends a note to a pet, where every option is optional and the body is a form

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.append_pet_note(1, None).await?;
    Ok(())
}
```

### `attach_pet_files`

`POST /pet/{petId}/attachments`

Attach files in a multipart/mixed request

```rust file
use petstore::Client;
use petstore::BodySource;
use petstore::api::options::AttachPetFilesOptions;

async fn call(client: &Client, file: BodySource) -> Result<(), petstore::Error> {
    client.pet.attach_pet_files(1, Some(&AttachPetFilesOptions::new(file))).await?;
    Ok(())
}
```

### `attach_pet_image`

`POST /pet/{petId}/images`

Upload an image whose content type the caller chooses

```rust file
use petstore::Client;
use petstore::BodySource;
use petstore::api::options::AttachPetImageOptions;

async fn call(client: &Client, image: BodySource) -> Result<(), petstore::Error> {
    client.pet.attach_pet_image(1, Some(&AttachPetImageOptions::new(image))).await?;
    Ok(())
}
```

### `create_adoption`

`POST /adoptions`

Create an adoption request

```rust file
use petstore::Client;
use petstore::models::Adoption;
use petstore::models::AdoptionStatusEnum;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.create_adoption(Adoption::new(uuid::Uuid::parse_str("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01").expect("the value is a uuid"), 1, "2026-01-31T12:30:45Z".parse::<petstore::date_time::DateTime>().expect("the value is a date-time"), true, AdoptionStatusEnum::Pending), None).await?;
    Ok(())
}
```

### `delete_pet`

`DELETE /pet/{petId}`

Deletes a pet

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.delete_pet(1, None).await?;
    Ok(())
}
```

### `download_pet_document`

`GET /pet/{petId}/documents/{documentId}`

Download a vet document

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.download_pet_document(1, 1, None).await?;
    Ok(())
}
```

### `find_pets_born_on`

`GET /pet/born-on/{bornOn}`

List pets born on a given date

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.find_pets_born_on("2026-01-31".parse::<chrono::NaiveDate>().expect("the value is a date"), None).await?;
    Ok(())
}
```

### `find_pets_by_status`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use list_pet_catalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `get_external_pet_info`

`GET /pet/{petId}/external`

Get external pet info

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.get_external_pet_info(1, None, None).await?;
    Ok(())
}
```

### `get_multi_server_pet_info`

`GET /pet/{petId}/multi`

Get multi-server pet info

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.get_multi_server_pet_info(1, None, None).await?;
    Ok(())
}
```

### `get_pet_avatar`

`GET /pet/{petId}/avatar`

Get the pet's profile photo

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.get_pet_avatar(1, None).await?;
    Ok(())
}
```

### `get_pet_avatar_thumbnail`

`GET /pet/{petId}/avatar/thumbnail`

Get the pet's avatar thumbnail as base64

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.get_pet_avatar_thumbnail(1, None).await?;
    Ok(())
}
```

### `get_pet_by_id`

`GET /pet/{petId}`

Find pet by ID

Deprecated: This operation is deprecated.

### `get_pet_by_name`

`GET /pet/byName/{name}`

Look up a pet by name (simple string path param + required query)

```rust file
use petstore::Client;
use petstore::api::options::GetPetByNameOptions;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.get_pet_by_name(String::from("example"), Some(&GetPetByNameOptions::new(String::from("example"), String::from("example")))).await?;
    Ok(())
}
```

### `get_pet_by_note`

`GET /pet/byNote`

Look up a pet by note (required query parameters whose value may be null)

```rust file
use petstore::Client;
use petstore::api::options::GetPetByNoteOptions;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.get_pet_by_note(Some(&GetPetByNoteOptions::new(Some(String::from("example")), Some(1)))).await?;
    Ok(())
}
```

### `get_pet_passport`

`GET /pet/{petId}/passport`

Get the pet's passport

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.get_pet_passport(1, None).await?;
    Ok(())
}
```

### `get_pet_photo`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.get_pet_photo(1, 1, None).await?;
    Ok(())
}
```

### `get_pet_photo_jpeg`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.get_pet_photo_jpeg(1, 1, None).await?;
    Ok(())
}
```

### `get_pet_photo_png`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.get_pet_photo_png(1, 1, None).await?;
    Ok(())
}
```

### `get_pet_summary`

`GET /pet/{petId}/summary/{asOf}`

Get a <plain> "text" summary & it's short

```rust file
use petstore::Client;
use petstore::api::options::GetPetSummaryOptions;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.get_pet_summary(1, "2026-01-31".parse::<chrono::NaiveDate>().expect("the value is a date"), Some(&GetPetSummaryOptions::new(String::from("example")))).await?;
    Ok(())
}
```

### `get_pet_tag`

`GET /pet/{petId}/tag/{tagName}`

Get a tag for a pet

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.get_pet_tag(1, String::from("example"), None).await?;
    Ok(())
}
```

### `get_staging_pet_info`

`GET /pet/{petId}/staging`

Get staging pet info

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.get_staging_pet_info(1, None, None).await?;
    Ok(())
}
```

### `list_pet_archive`

`GET /pet/archive`

Lists archived pets; it looks paged, and the generator option says it is not

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.list_pet_archive(None).await?;
    Ok(())
}
```

### `list_pet_catalog`

`GET /pet/catalog`

Lists the pet catalog one page at a time with a next-cursor token

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.list_pet_catalog(None).await?;
    Ok(())
}
```

### `list_pet_events`

`GET /pet/events`

Lists pet events; only the generator option says it is paged

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.list_pet_events(None).await?;
    Ok(())
}
```

### `list_pet_feed`

`GET /pet/feed`

Lists the pet feed one page at a time with a Link header

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.list_pet_feed(None).await?;
    Ok(())
}
```

### `list_pet_matches`

`GET /pet/matches`

Finds pets and their owners; two lists make it ambiguous, so it is not paged

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.list_pet_matches(None).await?;
    Ok(())
}
```

### `list_pet_next_url`

`GET /pet/next`

Lists pets with the URL of the next page in the body

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.list_pet_next_url(None).await?;
    Ok(())
}
```

### `list_pet_notes`

`GET /pet/notes`

Lists pet notes; the names are not a known cursor, a vendor hint says it is paged

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.list_pet_notes(None).await?;
    Ok(())
}
```

### `list_pet_offsets`

`GET /pet/offsets`

Lists pets by offset and limit; the list ends on an empty page

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.list_pet_offsets(None).await?;
    Ok(())
}
```

### `list_pet_page_numbers`

`GET /pet/pages`

Lists pets one numbered page at a time; the list ends on an empty page

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.list_pet_page_numbers(None).await?;
    Ok(())
}
```

### `list_pets_after`

`GET /pet/after`

Lists pets after the id of the last one; the has_more flag says when the list ends

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.list_pets_after(None).await?;
    Ok(())
}
```

### `post_note`

`POST /notes`

Post a note in either JSON or XML

```rust file
use petstore::Client;
use petstore::models::PostNoteRequest;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.post_note(PostNoteRequest::new(String::from("example")), None).await?;
    Ok(())
}
```

### `post_note_xml`

`POST /notes`

Post a note in either JSON or XML

```rust file
use petstore::Client;
use petstore::models::PostNoteRequest;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.post_note_xml(PostNoteRequest::new(String::from("example")), None).await?;
    Ok(())
}
```

### `read_pet_as_machine`

`GET /pet/{petId}/machine-read`

Reads a pet as a machine client

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.read_pet_as_machine(1, None).await?;
    Ok(())
}
```

### `record_pet_catalog_entry`

`POST /pet/{petId}/catalog-entries`

Records a catalog entry whose model name is long enough to exceed 140 columns when fully qualified

```rust file
use petstore::Client;
use petstore::models::PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.record_pet_catalog_entry(1, PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields::new(), None).await?;
    Ok(())
}
```

### `register_pet_webhook`

`POST /pet/{petId}/webhooks`

Registers a callback for a pet, with a uri query parameter and a required uri form field

```rust file
use petstore::Client;
use petstore::api::options::RegisterPetWebhookOptions;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.register_pet_webhook(1, Some(&RegisterPetWebhookOptions::new(String::from("https://example.com"), String::from("https://example.com")))).await?;
    Ok(())
}
```

### `schedule_pet_reminder`

`POST /pet/{petId}/reminder`

Schedule a reminder for a pet

```rust file
use petstore::Client;
use petstore::api::options::SchedulePetReminderOptions;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.schedule_pet_reminder(1, None, Some(&SchedulePetReminderOptions::new(String::from("example")))).await?;
    Ok(())
}
```

### `search_pets_by_owner`

`GET /pet/search`

Searches pets by owner; a required query sits beside optional array filters, and the list is paged

```rust file
use petstore::Client;
use petstore::api::options::SearchPetsByOwnerOptions;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.search_pets_by_owner(Some(&SearchPetsByOwnerOptions::new(String::from("Ada")))).await?;
    Ok(())
}
```

### `set_pet_avatar`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```rust file
use petstore::Client;
use petstore::models::SetPetAvatarRequest;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.set_pet_avatar(1, SetPetAvatarRequest::new(vec![101, 120, 97, 109, 112, 108, 101], String::from("image/jpeg")), None).await?;
    Ok(())
}
```

### `set_pet_avatar_jpeg`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```rust file
use petstore::Client;
use petstore::BodySource;

async fn call(client: &Client, body: BodySource) -> Result<(), petstore::Error> {
    client.pet.set_pet_avatar_jpeg(1, body, None).await?;
    Ok(())
}
```

### `set_pet_avatar_png`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```rust file
use petstore::Client;
use petstore::BodySource;

async fn call(client: &Client, body: BodySource) -> Result<(), petstore::Error> {
    client.pet.set_pet_avatar_png(1, body, None).await?;
    Ok(())
}
```

### `set_pet_avatar_thumbnail`

`PUT /pet/{petId}/avatar/thumbnail`

Set the pet's avatar thumbnail as base64

```rust file
use petstore::Client;
use petstore::models::SetPetAvatarThumbnailRequest;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.set_pet_avatar_thumbnail(1, SetPetAvatarThumbnailRequest::VecU8(vec![101, 120, 97, 109, 112, 108, 101]), None).await?;
    Ok(())
}
```

### `set_pet_preferences`

`POST /pet/{petId}/preferences`

Update a pet's notification preferences

```rust file
use petstore::Client;
use petstore::api::options::SetPetPreferencesOptions;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.set_pet_preferences(1, Some(&SetPetPreferencesOptions::new(String::from("example")))).await?;
    Ok(())
}
```

### `update_pet`

`PUT /pet/{petId}`

Update an existing pet

```rust file
use petstore::Client;
use petstore::models::Pet;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.update_pet(1, Pet::new(String::from("doggie"), std::collections::HashSet::from([String::from("example")])), None).await?;
    Ok(())
}
```

### `update_pet_profile`

`PATCH /pet/{petId}/profile`

Update a part of a pet's profile

```rust file
use petstore::Client;
use petstore::models::PetProfileUpdate;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.pet.update_pet_profile(1, PetProfileUpdate::new(), None).await?;
    Ok(())
}
```

### `upload_pet_certificate`

`POST /pet/{petId}/certificate`

Upload the pet's adoption certificate

```rust file
use petstore::Client;
use petstore::BodySource;
use petstore::api::options::UploadPetCertificateOptions;

async fn call(client: &Client, file: BodySource) -> Result<(), petstore::Error> {
    client.pet.upload_pet_certificate(1, Some(&UploadPetCertificateOptions::new(file))).await?;
    Ok(())
}
```

### `upload_pet_document`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```rust file
use petstore::Client;
use petstore::BodySource;
use petstore::api::options::UploadPetDocumentOptions;

async fn call(client: &Client, file: BodySource) -> Result<(), petstore::Error> {
    client.pet.upload_pet_document(1, Some(&UploadPetDocumentOptions::new(file))).await?;
    Ok(())
}
```

### `upload_pet_document_octet`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```rust file
use petstore::Client;
use petstore::BodySource;

async fn call(client: &Client, body: BodySource) -> Result<(), petstore::Error> {
    client.pet.upload_pet_document_octet(1, body, None).await?;
    Ok(())
}
```

### `upload_pet_scan`

`PUT /pet/{petId}/scan`

Upload a scan of the pet's paperwork

```rust file
use petstore::Client;
use petstore::BodySource;

async fn call(client: &Client, body: BodySource) -> Result<(), petstore::Error> {
    client.pet.upload_pet_scan(1, body, None, None).await?;
    Ok(())
}
```

## `client.problems`

### `get_fallback`

`GET /fallbacks/{fallbackId}`

Read a fallback, declaring a default response

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.problems.get_fallback(String::from("example"), None).await?;
    Ok(())
}
```

### `get_member`

`GET /members/{memberId}`

Read a member, declaring a 404 with a different schema

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.problems.get_member(String::from("example"), None).await?;
    Ok(())
}
```

### `get_project`

`GET /projects/{projectId}`

Read a project, declaring a 404 with its own schema

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.problems.get_project(String::from("example"), None).await?;
    Ok(())
}
```

### `get_range`

`GET /ranges/{rangeId}`

Read a range, declaring one schema for every 4XX status

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.problems.get_range(String::from("example"), None).await?;
    Ok(())
}
```

### `get_upstream`

`GET /upstreams/{upstreamId}`

Read an upstream, declaring one schema for every 5XX status

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.problems.get_upstream(String::from("example"), None).await?;
    Ok(())
}
```

### `take_lock`

`PUT /locks/{lockId}`

Take a lock, declaring one schema under two statuses

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.problems.take_lock(String::from("example"), None).await?;
    Ok(())
}
```

## `client.store`

### `audit_shelves`

`GET /store/shelf-audit`

Audit the shelves, answering with the slots or with a task that was accepted

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.audit_shelves(None).await?;
    Ok(())
}
```

### `auditr153`

`GET /store/tickets/audits`

Checks the ticket audit log

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.auditr153(None).await?;
    Ok(())
}
```

### `count_shelves`

`GET /store/shelf-count`

Count the shelves, answering with the counts or with a task that was accepted

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.count_shelves(None).await?;
    Ok(())
}
```

### `create_account`

`POST /store/account`

Create an account

```rust file
use petstore::Client;
use petstore::models::Account;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.create_account(Account::new(String::from("example")), None).await?;
    Ok(())
}
```

### `delete_order`

`DELETE /store/order/{orderId}`

Delete purchase order by ID

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.delete_order(1, None).await?;
    Ok(())
}
```

### `export_order_lines_stream`

`GET /store/orders/lines`

Exports every order as JSON Lines, with an item schema beside the array schema

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.export_order_lines_stream(None, None).await?;
    Ok(())
}
```

### `export_order_parts_stream`

`GET /store/orders/parts`

Exports every order as a multipart/mixed body, one order per part

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.export_order_parts_stream(None, None).await?;
    Ok(())
}
```

### `export_orders_stream`

`GET /store/orders/export`

Exports every order as JSON Lines

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.export_orders_stream(None, None).await?;
    Ok(())
}
```

### `export_orders_sequence_stream`

`GET /store/orders/sequence`

Exports every order as a JSON text sequence

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.export_orders_sequence_stream(None, None).await?;
    Ok(())
}
```

### `export_shelves`

`GET /store/shelf-export`

Export the shelves, answering with the file or with the receipt of an export that was accepted

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.export_shelves(None).await?;
    Ok(())
}
```

### `follow_orders`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.follow_orders(None).await?;
    Ok(())
}
```

### `follow_orders_stream`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.follow_orders_stream(None, None).await?;
    Ok(())
}
```

### `get_audit_trail`

`GET /store/audit`

Read the audit trail, which needs a bearer token and an API key together

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_audit_trail(None).await?;
    Ok(())
}
```

### `get_by_swatch`

`GET /store/by-swatch/{pathSwatch}`

Echoes a swatch supplied via path, query and header parameters.

```rust file
use petstore::Client;
use petstore::models::Swatch;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_by_swatch(Swatch::Red, None).await?;
    Ok(())
}
```

### `get_defaults`

`GET /store/defaults`

Returns a model exercising schema defaults on deserialize.

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_defaults(None).await?;
    Ok(())
}
```

### `get_department`

`GET /store/department`

Returns a department (mutual-recursion codegen fixture).

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_department(None).await?;
    Ok(())
}
```

### `get_grouped_categories`

`GET /store/grouped-categories`

Returns categories grouped into an array of string-keyed maps.

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_grouped_categories(None).await?;
    Ok(())
}
```

### `get_inventory`

`GET /store/inventory`

Returns pet inventories by status

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_inventory(None).await?;
    Ok(())
}
```

### `get_ledger_entry`

`GET /store/ledgers/{accountId}/{path}`

Read a ledger entry, whose path parameter is named like a local of the generated method

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_ledger_entry(String::from("example"), String::from("example"), None).await?;
    Ok(())
}
```

### `get_matrix`

`GET /store/matrix`

Returns a matrix as an array of integer arrays.

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_matrix(None).await?;
    Ok(())
}
```

### `get_memo`

`GET /store/memos/{memoId}`

Reads a memo from the server its path declares

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_memo(String::from("m1"), None, None).await?;
    Ok(())
}
```

### `get_native_amount`

`GET /store/native-values/amount`

Reads one exact decimal as the whole response body.

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_native_amount(None).await?;
    Ok(())
}
```

### `get_native_values`

`GET /store/native-values`

Reads values of the formats the SDKs type natively.

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_native_values(None).await?;
    Ok(())
}
```

### `get_order_by_id`

`GET /store/order/{orderId}`

Find purchase order by ID

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_order_by_id(1, None).await?;
    Ok(())
}
```

### `get_order_by_tracking_id`

`GET /store/order/by-tracking/{trackingId}`

Find purchase order by tracking id

```rust file
use petstore::Client;
use petstore::api::options::GetOrderByTrackingIdOptions;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_order_by_tracking_id(uuid::Uuid::parse_str("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01").expect("the value is a uuid"), Some(&GetOrderByTrackingIdOptions::new(uuid::Uuid::parse_str("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01").expect("the value is a uuid"), "2026-01-31T12:30:45Z".parse::<petstore::date_time::DateTime>().expect("the value is a date-time")))).await?;
    Ok(())
}
```

### `get_stock_item`

`GET /store/stock-item`

Returns a stock item exercising int-enum, non-lowercase enum and nested-container fields.

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_stock_item(None).await?;
    Ok(())
}
```

### `get_swatch`

`GET /store/swatch`

Returns a bare enum (value-type response codegen fixture).

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_swatch(None).await?;
    Ok(())
}
```

### `get_swatch_groups`

`GET /store/swatch-groups`

Returns swatches grouped as an array of string-keyed enum maps.

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_swatch_groups(None).await?;
    Ok(())
}
```

### `get_timestamp_groups`

`GET /store/timestamp-groups`

Returns timestamps grouped as an array of string-keyed maps.

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_timestamp_groups(None).await?;
    Ok(())
}
```

### `get_tree`

`GET /store/tree`

Returns a self-referential tree (recursive-type codegen fixture)

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_tree(None).await?;
    Ok(())
}
```

### `get_workspace`

`GET /store/workspaces/{quote}`

Reads a workspace

```rust file
use petstore::Client;
use petstore::api::options::GetWorkspaceOptions;
use petstore::models::GetWorkspaceWindowParameter;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.get_workspace(String::from("example"), Some(&GetWorkspaceOptions::new(GetWorkspaceWindowParameter::new(String::from("example"))))).await?;
    Ok(())
}
```

### `head_memo`

`HEAD /store/memos/{memoId}/revisions`

Checks that a memo exists with a HEAD request

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.head_memo(String::from("m1"), None).await?;
    Ok(())
}
```

### `list_native_amounts`

`GET /store/native-values/amounts`

Reads a list of exact decimals as the whole response body.

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.list_native_amounts(None).await?;
    Ok(())
}
```

### `lookup_account`

`GET /store/account/lookup`

Looks an account up by a password-formatted query and header value

```rust file
use petstore::Client;
use petstore::SecretString;
use petstore::api::options::LookupAccountOptions;

async fn call(client: &Client, passphrase: SecretString) -> Result<(), petstore::Error> {
    client.store.lookup_account(Some(&LookupAccountOptions::new(passphrase))).await?;
    Ok(())
}
```

### `options_memo`

`OPTIONS /store/memos/{memoId}/revisions`

Lists the methods a memo accepts with an OPTIONS request

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.options_memo(String::from("m1"), None).await?;
    Ok(())
}
```

### `patch_memo`

`PATCH /store/memos/{memoId}/revisions`

Changes a memo with a PATCH request

```rust file
use petstore::Client;
use petstore::models::Memo;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.patch_memo(String::from("m1"), Memo::new(String::from("example")), None).await?;
    Ok(())
}
```

### `place_order`

`POST /store/order`

Place an order for a pet

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.place_order(None, None).await?;
    Ok(())
}
```

### `plan_shelves`

`POST /store/shelf-plan`

Plan the shelves

```rust file
use petstore::Client;
use petstore::api::options::PlanShelvesOptions;
use petstore::models::ShelfSlot;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.plan_shelves(Some(&PlanShelvesOptions::new(std::collections::HashMap::from([(String::from("key"), ShelfSlot::new())])))).await?;
    Ok(())
}
```

### `reserve_stock`

`POST /store/reservation`

Reserve stock, answering with the existing or a new reservation

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.reserve_stock(None).await?;
    Ok(())
}
```

### `search_store`

`GET /store/search`

Searches the store; exercises content-encoded, Set and time-of-day parameters.

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.search_store(None).await?;
    Ok(())
}
```

### `submit_allowance`

`POST /store/allowance`

Submit an allowance whose schema uses every validation keyword

```rust file
use petstore::Client;
use petstore::models::Allowance;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.submit_allowance(Allowance::new(), None).await?;
    Ok(())
}
```

### `submit_ticket`

`POST /store/tickets`

Submits a support ticket

```rust file
use petstore::Client;
use petstore::models::SubmitTicket;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.submit_ticket(SubmitTicket::new(String::from("Broken latch")), None).await?;
    Ok(())
}
```

### `submit_ticket_0`

`POST /store/tickets/resubmissions`

Submits the last ticket again

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.submit_ticket_0(None).await?;
    Ok(())
}
```

### `tickets_settings`

`GET /store/tickets/settings/{ticketCode}`

Reads the settings of a ticket

```rust file
use petstore::Client;

async fn call(client: &Client, ticket_code: String) -> Result<(), petstore::Error> {
    client.store.tickets_settings(ticket_code, None).await?;
    Ok(())
}
```

### `trace_memo`

`TRACE /store/memos/{memoId}/revisions`

Echoes a memo request with a TRACE request

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.trace_memo(String::from("m1"), None).await?;
    Ok(())
}
```

### `watch_notices_stream`

`GET /store/notices`

Streams plain text notices as server-sent events

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.watch_notices_stream(None, None).await?;
    Ok(())
}
```

### `watch_order_envelopes_stream`

`GET /store/orders/envelopes`

Streams order changes as server-sent events whose data is JSON

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.watch_order_envelopes_stream(None, None).await?;
    Ok(())
}
```

### `watch_orders_stream`

`GET /store/orders/events`

Streams order changes as server-sent events

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.store.watch_orders_stream(None, None).await?;
    Ok(())
}
```

## `client.tasks`

### `get_current_task`

`GET /tasks/current`

```rust file
use petstore::Client;

async fn call(client: &Client) -> Result<(), petstore::Error> {
    client.tasks.get_current_task(None).await?;
    Ok(())
}
```
