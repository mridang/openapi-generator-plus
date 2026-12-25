# Swagger Petstore - OpenAPI 3.0 SDK - API reference

Every operation of the API, with an example that passes what the operation requires. Each example is a function that takes the client the [README](README.md) builds. A value no example can make up, such as a file, is an argument of that function. The optional parameters and the per-call settings of an operation are described in its documentation comment.

## `client.adoptions`

### `create_adoption`

`POST /adoptions`

Create an adoption request

```elixir file
defmodule Examples.AdoptionsApi.CreateAdoption do
  def call(client) do
    PetstoreClient.Api.AdoptionsApi.create_adoption(client.adoptions, %PetstoreClient.Models.Adoption{id: "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01", pet_id: 1, adopted_at: ~U[2026-01-31 12:30:45.000Z], home_visit: true, status: :pending})
  end
end
```

### `find_pets_by_status`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use list_pet_catalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `get_adoption`

`GET /adoptions/{adoptionId}`

Fetch the decision on an adoption

```elixir file
defmodule Examples.AdoptionsApi.GetAdoption do
  def call(client) do
    PetstoreClient.Api.AdoptionsApi.get_adoption(client.adoptions, "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01")
  end
end
```

### `upload_adoption_contract`

`PUT /adoptions/{adoptionId}/contract`

Upload the signed adoption contract

```elixir file
defmodule Examples.AdoptionsApi.UploadAdoptionContract do
  def call(client, body) do
    PetstoreClient.Api.AdoptionsApi.upload_adoption_contract(client.adoptions, "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01", body)
  end
end
```

## `client.documents`

### `search_documents`

`GET /search/documents`

```elixir file
defmodule Examples.DocumentsApi.SearchDocuments do
  def call(client) do
    PetstoreClient.Api.DocumentsApi.search_documents(client.documents)
  end
end
```

## `client.health`

### `ping_health`

`GET /health/ping`

Reports that the service is up, with a body that names no model

```elixir file
defmodule Examples.HealthApi.PingHealth do
  def call(client) do
    PetstoreClient.Api.HealthApi.ping_health(client.health)
  end
end
```

### `probe_health`

`GET /health/probe/{probe}`

Probes one component, whose path parameter is an inline union with no schema name

```elixir file
defmodule Examples.HealthApi.ProbeHealth do
  def call(client) do
    PetstoreClient.Api.HealthApi.probe_health(client.health, "example")
  end
end
```

## `client.notices`

### `acknowledge_notice`

`POST /notices/acknowledgement`

Acknowledge a notice

```elixir file
defmodule Examples.NoticesApi.AcknowledgeNotice do
  def call(client) do
    PetstoreClient.Api.NoticesApi.acknowledge_notice(client.notices)
  end
end
```

### `attach_notice_image`

`PUT /notices/attachment`

Attach an image to the notice board

```elixir file
defmodule Examples.NoticesApi.AttachNoticeImage do
  def call(client, body) do
    PetstoreClient.Api.NoticesApi.attach_notice_image(client.notices, body)
  end
end
```

## `client.pet`

### `add_pet`

`POST /pet`

Add a new pet to the store

```elixir file
defmodule Examples.PetApi.AddPet do
  def call(client) do
    PetstoreClient.Api.PetApi.add_pet(client.pet, %PetstoreClient.Models.Pet{name: "doggie", photo_urls: MapSet.new(["example"])})
  end
end
```

### `add_pet_label`

`POST /pet/{petId}/label`

Add a label to a pet

```elixir file
defmodule Examples.PetApi.AddPetLabel do
  def call(client) do
    PetstoreClient.Api.PetApi.add_pet_label(client.pet, 1, %PetstoreClient.Models.PetLabel{label: "vaccinated"})
  end
end
```

### `add_pet_label_form`

`POST /pet/{petId}/label`

Add a label to a pet

```elixir file
defmodule Examples.PetApi.AddPetLabelForm do
  def call(client) do
    PetstoreClient.Api.PetApi.add_pet_label_form(client.pet, 1, %PetstoreClient.Api.Options.AddPetLabelFormOptions{label: "vaccinated"})
  end
end
```

### `add_pet_photos`

`POST /pet/{petId}/photos`

Add photos to the pet's gallery

```elixir file
defmodule Examples.PetApi.AddPetPhotos do
  def call(client, files) do
    PetstoreClient.Api.PetApi.add_pet_photos(client.pet, 1, %PetstoreClient.Api.Options.AddPetPhotosOptions{files: files, metadata: %PetstoreClient.Models.PhotoMetadata{}})
  end
end
```

### `add_pet_treatment`

`POST /pet/{petId}/treatment`

Record a treatment for a pet

```elixir file
defmodule Examples.PetApi.AddPetTreatment do
  def call(client, pet_treatment) do
    PetstoreClient.Api.PetApi.add_pet_treatment(client.pet, 1, pet_treatment)
  end
end
```

### `append_pet_note`

`POST /pet/{petId}/notes/append`

Appends a note to a pet, where every option is optional and the body is a form

```elixir file
defmodule Examples.PetApi.AppendPetNote do
  def call(client) do
    PetstoreClient.Api.PetApi.append_pet_note(client.pet, 1)
  end
end
```

### `attach_pet_files`

`POST /pet/{petId}/attachments`

Attach files in a multipart/mixed request

```elixir file
defmodule Examples.PetApi.AttachPetFiles do
  def call(client, file) do
    PetstoreClient.Api.PetApi.attach_pet_files(client.pet, 1, %PetstoreClient.Api.Options.AttachPetFilesOptions{file: file})
  end
end
```

### `attach_pet_image`

`POST /pet/{petId}/images`

Upload an image whose content type the caller chooses

```elixir file
defmodule Examples.PetApi.AttachPetImage do
  def call(client, image) do
    PetstoreClient.Api.PetApi.attach_pet_image(client.pet, 1, %PetstoreClient.Api.Options.AttachPetImageOptions{image: image})
  end
end
```

### `create_adoption`

`POST /adoptions`

Create an adoption request

```elixir file
defmodule Examples.PetApi.CreateAdoption do
  def call(client) do
    PetstoreClient.Api.PetApi.create_adoption(client.pet, %PetstoreClient.Models.Adoption{id: "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01", pet_id: 1, adopted_at: ~U[2026-01-31 12:30:45.000Z], home_visit: true, status: :pending})
  end
end
```

### `delete_pet`

`DELETE /pet/{petId}`

Deletes a pet

```elixir file
defmodule Examples.PetApi.DeletePet do
  def call(client) do
    PetstoreClient.Api.PetApi.delete_pet(client.pet, 1)
  end
end
```

### `download_pet_document`

`GET /pet/{petId}/documents/{documentId}`

Download a vet document

```elixir file
defmodule Examples.PetApi.DownloadPetDocument do
  def call(client) do
    {:ok, stream} = PetstoreClient.Api.PetApi.download_pet_document(client.pet, 1, 1)
    IO.puts(stream.status_code)
    PetstoreClient.ByteStream.close(stream)
  end
end
```

### `find_pets_born_on`

`GET /pet/born-on/{bornOn}`

List pets born on a given date

```elixir file
defmodule Examples.PetApi.FindPetsBornOn do
  def call(client) do
    PetstoreClient.Api.PetApi.find_pets_born_on(client.pet, ~D[2026-01-31])
  end
end
```

### `find_pets_by_status`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use list_pet_catalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `get_external_pet_info`

`GET /pet/{petId}/external`

Get external pet info

```elixir file
defmodule Examples.PetApi.GetExternalPetInfo do
  def call(client) do
    PetstoreClient.Api.PetApi.get_external_pet_info(client.pet, 1)
  end
end
```

### `get_multi_server_pet_info`

`GET /pet/{petId}/multi`

Get multi-server pet info

```elixir file
defmodule Examples.PetApi.GetMultiServerPetInfo do
  def call(client) do
    PetstoreClient.Api.PetApi.get_multi_server_pet_info(client.pet, 1)
  end
end
```

### `get_pet_avatar`

`GET /pet/{petId}/avatar`

Get the pet's profile photo

```elixir file
defmodule Examples.PetApi.GetPetAvatar do
  def call(client) do
    {:ok, stream} = PetstoreClient.Api.PetApi.get_pet_avatar(client.pet, 1)
    IO.puts(stream.status_code)
    PetstoreClient.ByteStream.close(stream)
  end
end
```

### `get_pet_avatar_thumbnail`

`GET /pet/{petId}/avatar/thumbnail`

Get the pet's avatar thumbnail as base64

```elixir file
defmodule Examples.PetApi.GetPetAvatarThumbnail do
  def call(client) do
    PetstoreClient.Api.PetApi.get_pet_avatar_thumbnail(client.pet, 1)
  end
end
```

### `get_pet_by_id`

`GET /pet/{petId}`

Find pet by ID

Deprecated: This operation is deprecated.

### `get_pet_by_name`

`GET /pet/byName/{name}`

Look up a pet by name (simple string path param + required query)

```elixir file
defmodule Examples.PetApi.GetPetByName do
  def call(client) do
    PetstoreClient.Api.PetApi.get_pet_by_name(client.pet, "example", %PetstoreClient.Api.Options.GetPetByNameOptions{category: "example", x_correlation_id: "example"})
  end
end
```

### `get_pet_by_note`

`GET /pet/byNote`

Look up a pet by note (required query parameters whose value may be null)

```elixir file
defmodule Examples.PetApi.GetPetByNote do
  def call(client) do
    PetstoreClient.Api.PetApi.get_pet_by_note(client.pet, %PetstoreClient.Api.Options.GetPetByNoteOptions{note: "example", rank: 1})
  end
end
```

### `get_pet_passport`

`GET /pet/{petId}/passport`

Get the pet's passport

```elixir file
defmodule Examples.PetApi.GetPetPassport do
  def call(client) do
    PetstoreClient.Api.PetApi.get_pet_passport(client.pet, 1)
  end
end
```

### `get_pet_photo`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```elixir file
defmodule Examples.PetApi.GetPetPhoto do
  def call(client) do
    {:ok, stream} = PetstoreClient.Api.PetApi.get_pet_photo(client.pet, 1, 1)
    IO.puts(stream.status_code)
    PetstoreClient.ByteStream.close(stream)
  end
end
```

### `get_pet_photo_jpeg`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```elixir file
defmodule Examples.PetApi.GetPetPhotoJpeg do
  def call(client) do
    {:ok, stream} = PetstoreClient.Api.PetApi.get_pet_photo_jpeg(client.pet, 1, 1)
    IO.puts(stream.status_code)
    PetstoreClient.ByteStream.close(stream)
  end
end
```

### `get_pet_photo_png`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```elixir file
defmodule Examples.PetApi.GetPetPhotoPng do
  def call(client) do
    {:ok, stream} = PetstoreClient.Api.PetApi.get_pet_photo_png(client.pet, 1, 1)
    IO.puts(stream.status_code)
    PetstoreClient.ByteStream.close(stream)
  end
end
```

### `get_pet_summary`

`GET /pet/{petId}/summary/{asOf}`

Get a <plain> "text" summary & it's short

```elixir file
defmodule Examples.PetApi.GetPetSummary do
  def call(client) do
    PetstoreClient.Api.PetApi.get_pet_summary(client.pet, 1, ~D[2026-01-31], %PetstoreClient.Api.Options.GetPetSummaryOptions{session: "example"})
  end
end
```

### `get_pet_tag`

`GET /pet/{petId}/tag/{tagName}`

Get a tag for a pet

```elixir file
defmodule Examples.PetApi.GetPetTag do
  def call(client) do
    PetstoreClient.Api.PetApi.get_pet_tag(client.pet, 1, "example")
  end
end
```

### `get_staging_pet_info`

`GET /pet/{petId}/staging`

Get staging pet info

```elixir file
defmodule Examples.PetApi.GetStagingPetInfo do
  def call(client) do
    PetstoreClient.Api.PetApi.get_staging_pet_info(client.pet, 1)
  end
end
```

### `list_pet_archive`

`GET /pet/archive`

Lists archived pets; it looks paged, and the generator option says it is not

```elixir file
defmodule Examples.PetApi.ListPetArchive do
  def call(client) do
    PetstoreClient.Api.PetApi.list_pet_archive(client.pet)
  end
end
```

### `list_pet_catalog`

`GET /pet/catalog`

Lists the pet catalog one page at a time with a next-cursor token

```elixir file
defmodule Examples.PetApi.ListPetCatalog do
  def call(client) do
    PetstoreClient.Api.PetApi.list_pet_catalog(client.pet)
  end
end
```

### `list_pet_events`

`GET /pet/events`

Lists pet events; only the generator option says it is paged

```elixir file
defmodule Examples.PetApi.ListPetEvents do
  def call(client) do
    PetstoreClient.Api.PetApi.list_pet_events(client.pet)
  end
end
```

### `list_pet_feed`

`GET /pet/feed`

Lists the pet feed one page at a time with a Link header

```elixir file
defmodule Examples.PetApi.ListPetFeed do
  def call(client) do
    PetstoreClient.Api.PetApi.list_pet_feed(client.pet)
  end
end
```

### `list_pet_matches`

`GET /pet/matches`

Finds pets and their owners; two lists make it ambiguous, so it is not paged

```elixir file
defmodule Examples.PetApi.ListPetMatches do
  def call(client) do
    PetstoreClient.Api.PetApi.list_pet_matches(client.pet)
  end
end
```

### `list_pet_next_url`

`GET /pet/next`

Lists pets with the URL of the next page in the body

```elixir file
defmodule Examples.PetApi.ListPetNextUrl do
  def call(client) do
    PetstoreClient.Api.PetApi.list_pet_next_url(client.pet)
  end
end
```

### `list_pet_notes`

`GET /pet/notes`

Lists pet notes; the names are not a known cursor, a vendor hint says it is paged

```elixir file
defmodule Examples.PetApi.ListPetNotes do
  def call(client) do
    PetstoreClient.Api.PetApi.list_pet_notes(client.pet)
  end
end
```

### `list_pet_offsets`

`GET /pet/offsets`

Lists pets by offset and limit; the list ends on an empty page

```elixir file
defmodule Examples.PetApi.ListPetOffsets do
  def call(client) do
    PetstoreClient.Api.PetApi.list_pet_offsets(client.pet)
  end
end
```

### `list_pet_page_numbers`

`GET /pet/pages`

Lists pets one numbered page at a time; the list ends on an empty page

```elixir file
defmodule Examples.PetApi.ListPetPageNumbers do
  def call(client) do
    PetstoreClient.Api.PetApi.list_pet_page_numbers(client.pet)
  end
end
```

### `list_pets_after`

`GET /pet/after`

Lists pets after the id of the last one; the has_more flag says when the list ends

```elixir file
defmodule Examples.PetApi.ListPetsAfter do
  def call(client) do
    PetstoreClient.Api.PetApi.list_pets_after(client.pet)
  end
end
```

### `post_note`

`POST /notes`

Post a note in either JSON or XML

```elixir file
defmodule Examples.PetApi.PostNote do
  def call(client) do
    PetstoreClient.Api.PetApi.post_note(client.pet, %PetstoreClient.Models.PostNoteRequest{text: "example"})
  end
end
```

### `post_note_xml`

`POST /notes`

Post a note in either JSON or XML

```elixir file
defmodule Examples.PetApi.PostNoteXml do
  def call(client) do
    PetstoreClient.Api.PetApi.post_note_xml(client.pet, %PetstoreClient.Models.PostNoteRequest{text: "example"})
  end
end
```

### `read_pet_as_machine`

`GET /pet/{petId}/machine-read`

Reads a pet as a machine client

```elixir file
defmodule Examples.PetApi.ReadPetAsMachine do
  def call(client) do
    PetstoreClient.Api.PetApi.read_pet_as_machine(client.pet, 1)
  end
end
```

### `record_pet_catalog_entry`

`POST /pet/{petId}/catalog-entries`

Records a catalog entry whose model name is long enough to exceed 140 columns when fully qualified

```elixir file
defmodule Examples.PetApi.RecordPetCatalogEntry do
  def call(client) do
    PetstoreClient.Api.PetApi.record_pet_catalog_entry(client.pet, 1, %PetstoreClient.Models.PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields{})
  end
end
```

### `register_pet_webhook`

`POST /pet/{petId}/webhooks`

Registers a callback for a pet, with a uri query parameter and a required uri form field

```elixir file
defmodule Examples.PetApi.RegisterPetWebhook do
  def call(client) do
    PetstoreClient.Api.PetApi.register_pet_webhook(client.pet, 1, %PetstoreClient.Api.Options.RegisterPetWebhookOptions{callback_uri: "https://example.com", url: "https://example.com"})
  end
end
```

### `schedule_pet_reminder`

`POST /pet/{petId}/reminder`

Schedule a reminder for a pet

```elixir file
defmodule Examples.PetApi.SchedulePetReminder do
  def call(client) do
    PetstoreClient.Api.PetApi.schedule_pet_reminder(client.pet, 1, %PetstoreClient.Api.Options.SchedulePetReminderOptions{channel: "example"})
  end
end
```

### `search_pets_by_owner`

`GET /pet/search`

Searches pets by owner; a required query sits beside optional array filters, and the list is paged

```elixir file
defmodule Examples.PetApi.SearchPetsByOwner do
  def call(client) do
    PetstoreClient.Api.PetApi.search_pets_by_owner(client.pet, %PetstoreClient.Api.Options.SearchPetsByOwnerOptions{owner: "Ada"})
  end
end
```

### `set_pet_avatar`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```elixir file
defmodule Examples.PetApi.SetPetAvatar do
  def call(client) do
    PetstoreClient.Api.PetApi.set_pet_avatar(client.pet, 1, %PetstoreClient.Models.SetPetAvatarRequest{data: <<101, 120, 97, 109, 112, 108, 101>>, mime_type: "image/jpeg"})
  end
end
```

### `set_pet_avatar_jpeg`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```elixir file
defmodule Examples.PetApi.SetPetAvatarJpeg do
  def call(client, body) do
    PetstoreClient.Api.PetApi.set_pet_avatar_jpeg(client.pet, 1, body)
  end
end
```

### `set_pet_avatar_png`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```elixir file
defmodule Examples.PetApi.SetPetAvatarPng do
  def call(client, body) do
    PetstoreClient.Api.PetApi.set_pet_avatar_png(client.pet, 1, body)
  end
end
```

### `set_pet_avatar_thumbnail`

`PUT /pet/{petId}/avatar/thumbnail`

Set the pet's avatar thumbnail as base64

```elixir file
defmodule Examples.PetApi.SetPetAvatarThumbnail do
  def call(client) do
    PetstoreClient.Api.PetApi.set_pet_avatar_thumbnail(client.pet, 1, <<101, 120, 97, 109, 112, 108, 101>>)
  end
end
```

### `set_pet_preferences`

`POST /pet/{petId}/preferences`

Update a pet's notification preferences

```elixir file
defmodule Examples.PetApi.SetPetPreferences do
  def call(client) do
    PetstoreClient.Api.PetApi.set_pet_preferences(client.pet, 1, %PetstoreClient.Api.Options.SetPetPreferencesOptions{nickname: "example"})
  end
end
```

### `update_pet`

`PUT /pet/{petId}`

Update an existing pet

```elixir file
defmodule Examples.PetApi.UpdatePet do
  def call(client) do
    PetstoreClient.Api.PetApi.update_pet(client.pet, 1, %PetstoreClient.Models.Pet{name: "doggie", photo_urls: MapSet.new(["example"])})
  end
end
```

### `update_pet_profile`

`PATCH /pet/{petId}/profile`

Update a part of a pet's profile

```elixir file
defmodule Examples.PetApi.UpdatePetProfile do
  def call(client) do
    PetstoreClient.Api.PetApi.update_pet_profile(client.pet, 1, %PetstoreClient.Models.PetProfileUpdate{})
  end
end
```

### `upload_pet_certificate`

`POST /pet/{petId}/certificate`

Upload the pet's adoption certificate

```elixir file
defmodule Examples.PetApi.UploadPetCertificate do
  def call(client, file) do
    PetstoreClient.Api.PetApi.upload_pet_certificate(client.pet, 1, %PetstoreClient.Api.Options.UploadPetCertificateOptions{file: file})
  end
end
```

### `upload_pet_document`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```elixir file
defmodule Examples.PetApi.UploadPetDocument do
  def call(client, file) do
    PetstoreClient.Api.PetApi.upload_pet_document(client.pet, 1, %PetstoreClient.Api.Options.UploadPetDocumentOptions{file: file})
  end
end
```

### `upload_pet_document_octet`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```elixir file
defmodule Examples.PetApi.UploadPetDocumentOctet do
  def call(client, body) do
    PetstoreClient.Api.PetApi.upload_pet_document_octet(client.pet, 1, body)
  end
end
```

### `upload_pet_scan`

`PUT /pet/{petId}/scan`

Upload a scan of the pet's paperwork

```elixir file
defmodule Examples.PetApi.UploadPetScan do
  def call(client, body) do
    {:ok, stream} = PetstoreClient.Api.PetApi.upload_pet_scan(client.pet, 1, body)
    IO.puts(stream.status_code)
    PetstoreClient.ByteStream.close(stream)
  end
end
```

## `client.problems`

### `get_fallback`

`GET /fallbacks/{fallbackId}`

Read a fallback, declaring a default response

```elixir file
defmodule Examples.ProblemsApi.GetFallback do
  def call(client) do
    PetstoreClient.Api.ProblemsApi.get_fallback(client.problems, "example")
  end
end
```

### `get_member`

`GET /members/{memberId}`

Read a member, declaring a 404 with a different schema

```elixir file
defmodule Examples.ProblemsApi.GetMember do
  def call(client) do
    PetstoreClient.Api.ProblemsApi.get_member(client.problems, "example")
  end
end
```

### `get_project`

`GET /projects/{projectId}`

Read a project, declaring a 404 with its own schema

```elixir file
defmodule Examples.ProblemsApi.GetProject do
  def call(client) do
    PetstoreClient.Api.ProblemsApi.get_project(client.problems, "example")
  end
end
```

### `get_range`

`GET /ranges/{rangeId}`

Read a range, declaring one schema for every 4XX status

```elixir file
defmodule Examples.ProblemsApi.GetRange do
  def call(client) do
    PetstoreClient.Api.ProblemsApi.get_range(client.problems, "example")
  end
end
```

### `get_upstream`

`GET /upstreams/{upstreamId}`

Read an upstream, declaring one schema for every 5XX status

```elixir file
defmodule Examples.ProblemsApi.GetUpstream do
  def call(client) do
    PetstoreClient.Api.ProblemsApi.get_upstream(client.problems, "example")
  end
end
```

### `take_lock`

`PUT /locks/{lockId}`

Take a lock, declaring one schema under two statuses

```elixir file
defmodule Examples.ProblemsApi.TakeLock do
  def call(client) do
    PetstoreClient.Api.ProblemsApi.take_lock(client.problems, "example")
  end
end
```

## `client.store`

### `audit_shelves`

`GET /store/shelf-audit`

Audit the shelves, answering with the slots or with a task that was accepted

```elixir file
defmodule Examples.StoreApi.AuditShelves do
  def call(client) do
    PetstoreClient.Api.StoreApi.audit_shelves(client.store)
  end
end
```

### `auditr153`

`GET /store/tickets/audits`

Checks the ticket audit log

```elixir file
defmodule Examples.StoreApi.Auditr153 do
  def call(client) do
    PetstoreClient.Api.StoreApi.auditr153(client.store)
  end
end
```

### `count_shelves`

`GET /store/shelf-count`

Count the shelves, answering with the counts or with a task that was accepted

```elixir file
defmodule Examples.StoreApi.CountShelves do
  def call(client) do
    PetstoreClient.Api.StoreApi.count_shelves(client.store)
  end
end
```

### `create_account`

`POST /store/account`

Create an account

```elixir file
defmodule Examples.StoreApi.CreateAccount do
  def call(client) do
    PetstoreClient.Api.StoreApi.create_account(client.store, %PetstoreClient.Models.Account{username: "example"})
  end
end
```

### `delete_order`

`DELETE /store/order/{orderId}`

Delete purchase order by ID

```elixir file
defmodule Examples.StoreApi.DeleteOrder do
  def call(client) do
    PetstoreClient.Api.StoreApi.delete_order(client.store, 1)
  end
end
```

### `export_order_lines_stream`

`GET /store/orders/lines`

Exports every order as JSON Lines, with an item schema beside the array schema

```elixir file
defmodule Examples.StoreApi.ExportOrderLinesStream do
  def call(client) do
    {:ok, stream} = PetstoreClient.Api.StoreApi.export_order_lines_stream(client.store)

    try do
      Enum.each(stream, fn item -> IO.inspect(item) end)
    after
      PetstoreClient.JsonLinesStream.close(stream)
    end
  end
end
```

### `export_order_parts_stream`

`GET /store/orders/parts`

Exports every order as a multipart/mixed body, one order per part

```elixir file
defmodule Examples.StoreApi.ExportOrderPartsStream do
  def call(client) do
    {:ok, stream} = PetstoreClient.Api.StoreApi.export_order_parts_stream(client.store)

    try do
      Enum.each(stream, fn item -> IO.inspect(item) end)
    after
      PetstoreClient.JsonLinesStream.close(stream)
    end
  end
end
```

### `export_orders_stream`

`GET /store/orders/export`

Exports every order as JSON Lines

```elixir file
defmodule Examples.StoreApi.ExportOrdersStream do
  def call(client) do
    {:ok, stream} = PetstoreClient.Api.StoreApi.export_orders_stream(client.store)

    try do
      Enum.each(stream, fn item -> IO.inspect(item) end)
    after
      PetstoreClient.JsonLinesStream.close(stream)
    end
  end
end
```

### `export_orders_sequence_stream`

`GET /store/orders/sequence`

Exports every order as a JSON text sequence

```elixir file
defmodule Examples.StoreApi.ExportOrdersSequenceStream do
  def call(client) do
    {:ok, stream} = PetstoreClient.Api.StoreApi.export_orders_sequence_stream(client.store)

    try do
      Enum.each(stream, fn item -> IO.inspect(item) end)
    after
      PetstoreClient.JsonLinesStream.close(stream)
    end
  end
end
```

### `export_shelves`

`GET /store/shelf-export`

Export the shelves, answering with the file or with the receipt of an export that was accepted

```elixir file
defmodule Examples.StoreApi.ExportShelves do
  def call(client) do
    PetstoreClient.Api.StoreApi.export_shelves(client.store)
  end
end
```

### `follow_orders`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```elixir file
defmodule Examples.StoreApi.FollowOrders do
  def call(client) do
    PetstoreClient.Api.StoreApi.follow_orders(client.store)
  end
end
```

### `follow_orders_stream`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```elixir file
defmodule Examples.StoreApi.FollowOrdersStream do
  def call(client) do
    {:ok, stream} = PetstoreClient.Api.StoreApi.follow_orders_stream(client.store)

    try do
      Enum.each(stream, fn item -> IO.inspect(item) end)
    after
      PetstoreClient.SseStream.close(stream)
    end
  end
end
```

### `get_audit_trail`

`GET /store/audit`

Read the audit trail, which needs a bearer token and an API key together

```elixir file
defmodule Examples.StoreApi.GetAuditTrail do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_audit_trail(client.store)
  end
end
```

### `get_by_swatch`

`GET /store/by-swatch/{pathSwatch}`

Echoes a swatch supplied via path, query and header parameters.

```elixir file
defmodule Examples.StoreApi.GetBySwatch do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_by_swatch(client.store, :red)
  end
end
```

### `get_defaults`

`GET /store/defaults`

Returns a model exercising schema defaults on deserialize.

```elixir file
defmodule Examples.StoreApi.GetDefaults do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_defaults(client.store)
  end
end
```

### `get_department`

`GET /store/department`

Returns a department (mutual-recursion codegen fixture).

```elixir file
defmodule Examples.StoreApi.GetDepartment do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_department(client.store)
  end
end
```

### `get_grouped_categories`

`GET /store/grouped-categories`

Returns categories grouped into an array of string-keyed maps.

```elixir file
defmodule Examples.StoreApi.GetGroupedCategories do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_grouped_categories(client.store)
  end
end
```

### `get_inventory`

`GET /store/inventory`

Returns pet inventories by status

```elixir file
defmodule Examples.StoreApi.GetInventory do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_inventory(client.store)
  end
end
```

### `get_ledger_entry`

`GET /store/ledgers/{accountId}/{path}`

Read a ledger entry, whose path parameter is named like a local of the generated method

```elixir file
defmodule Examples.StoreApi.GetLedgerEntry do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_ledger_entry(client.store, "example", "example")
  end
end
```

### `get_matrix`

`GET /store/matrix`

Returns a matrix as an array of integer arrays.

```elixir file
defmodule Examples.StoreApi.GetMatrix do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_matrix(client.store)
  end
end
```

### `get_memo`

`GET /store/memos/{memoId}`

Reads a memo from the server its path declares

```elixir file
defmodule Examples.StoreApi.GetMemo do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_memo(client.store, "m1")
  end
end
```

### `get_native_amount`

`GET /store/native-values/amount`

Reads one exact decimal as the whole response body.

```elixir file
defmodule Examples.StoreApi.GetNativeAmount do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_native_amount(client.store)
  end
end
```

### `get_native_values`

`GET /store/native-values`

Reads values of the formats the SDKs type natively.

```elixir file
defmodule Examples.StoreApi.GetNativeValues do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_native_values(client.store)
  end
end
```

### `get_order_by_id`

`GET /store/order/{orderId}`

Find purchase order by ID

```elixir file
defmodule Examples.StoreApi.GetOrderById do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_order_by_id(client.store, 1)
  end
end
```

### `get_order_by_tracking_id`

`GET /store/order/by-tracking/{trackingId}`

Find purchase order by tracking id

```elixir file
defmodule Examples.StoreApi.GetOrderByTrackingId do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_order_by_tracking_id(client.store, "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01", %PetstoreClient.Api.Options.GetOrderByTrackingIdOptions{session_id: "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01", since: ~U[2026-01-31 12:30:45.000Z]})
  end
end
```

### `get_stock_item`

`GET /store/stock-item`

Returns a stock item exercising int-enum, non-lowercase enum and nested-container fields.

```elixir file
defmodule Examples.StoreApi.GetStockItem do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_stock_item(client.store)
  end
end
```

### `get_swatch`

`GET /store/swatch`

Returns a bare enum (value-type response codegen fixture).

```elixir file
defmodule Examples.StoreApi.GetSwatch do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_swatch(client.store)
  end
end
```

### `get_swatch_groups`

`GET /store/swatch-groups`

Returns swatches grouped as an array of string-keyed enum maps.

```elixir file
defmodule Examples.StoreApi.GetSwatchGroups do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_swatch_groups(client.store)
  end
end
```

### `get_timestamp_groups`

`GET /store/timestamp-groups`

Returns timestamps grouped as an array of string-keyed maps.

```elixir file
defmodule Examples.StoreApi.GetTimestampGroups do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_timestamp_groups(client.store)
  end
end
```

### `get_tree`

`GET /store/tree`

Returns a self-referential tree (recursive-type codegen fixture)

```elixir file
defmodule Examples.StoreApi.GetTree do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_tree(client.store)
  end
end
```

### `get_workspace`

`GET /store/workspaces/{quote}`

Reads a workspace

```elixir file
defmodule Examples.StoreApi.GetWorkspace do
  def call(client) do
    PetstoreClient.Api.StoreApi.get_workspace(client.store, "example", %PetstoreClient.Api.Options.GetWorkspaceOptions{window: %PetstoreClient.Models.GetWorkspaceWindowParameter{from: "example"}})
  end
end
```

### `head_memo`

`HEAD /store/memos/{memoId}/revisions`

Checks that a memo exists with a HEAD request

```elixir file
defmodule Examples.StoreApi.HeadMemo do
  def call(client) do
    PetstoreClient.Api.StoreApi.head_memo(client.store, "m1")
  end
end
```

### `list_native_amounts`

`GET /store/native-values/amounts`

Reads a list of exact decimals as the whole response body.

```elixir file
defmodule Examples.StoreApi.ListNativeAmounts do
  def call(client) do
    PetstoreClient.Api.StoreApi.list_native_amounts(client.store)
  end
end
```

### `lookup_account`

`GET /store/account/lookup`

Looks an account up by a password-formatted query and header value

```elixir file
defmodule Examples.StoreApi.LookupAccount do
  def call(client, passphrase) do
    PetstoreClient.Api.StoreApi.lookup_account(client.store, %PetstoreClient.Api.Options.LookupAccountOptions{passphrase: passphrase})
  end
end
```

### `options_memo`

`OPTIONS /store/memos/{memoId}/revisions`

Lists the methods a memo accepts with an OPTIONS request

```elixir file
defmodule Examples.StoreApi.OptionsMemo do
  def call(client) do
    PetstoreClient.Api.StoreApi.options_memo(client.store, "m1")
  end
end
```

### `patch_memo`

`PATCH /store/memos/{memoId}/revisions`

Changes a memo with a PATCH request

```elixir file
defmodule Examples.StoreApi.PatchMemo do
  def call(client) do
    PetstoreClient.Api.StoreApi.patch_memo(client.store, "m1", %PetstoreClient.Models.Memo{memo_id: "example"})
  end
end
```

### `place_order`

`POST /store/order`

Place an order for a pet

```elixir file
defmodule Examples.StoreApi.PlaceOrder do
  def call(client) do
    PetstoreClient.Api.StoreApi.place_order(client.store)
  end
end
```

### `plan_shelves`

`POST /store/shelf-plan`

Plan the shelves

```elixir file
defmodule Examples.StoreApi.PlanShelves do
  def call(client) do
    PetstoreClient.Api.StoreApi.plan_shelves(client.store, %PetstoreClient.Api.Options.PlanShelvesOptions{slots: %{"key" => %PetstoreClient.Models.ShelfSlot{}}})
  end
end
```

### `reserve_stock`

`POST /store/reservation`

Reserve stock, answering with the existing or a new reservation

```elixir file
defmodule Examples.StoreApi.ReserveStock do
  def call(client) do
    PetstoreClient.Api.StoreApi.reserve_stock(client.store)
  end
end
```

### `search_store`

`GET /store/search`

Searches the store; exercises content-encoded, Set and time-of-day parameters.

```elixir file
defmodule Examples.StoreApi.SearchStore do
  def call(client) do
    PetstoreClient.Api.StoreApi.search_store(client.store)
  end
end
```

### `submit_allowance`

`POST /store/allowance`

Submit an allowance whose schema uses every validation keyword

```elixir file
defmodule Examples.StoreApi.SubmitAllowance do
  def call(client) do
    PetstoreClient.Api.StoreApi.submit_allowance(client.store, %PetstoreClient.Models.Allowance{})
  end
end
```

### `submit_ticket`

`POST /store/tickets`

Submits a support ticket

```elixir file
defmodule Examples.StoreApi.SubmitTicket do
  def call(client) do
    PetstoreClient.Api.StoreApi.submit_ticket(client.store, %PetstoreClient.Models.SubmitTicket{subject: "Broken latch"})
  end
end
```

### `submit_ticket_0`

`POST /store/tickets/resubmissions`

Submits the last ticket again

```elixir file
defmodule Examples.StoreApi.SubmitTicket0 do
  def call(client) do
    PetstoreClient.Api.StoreApi.submit_ticket_0(client.store)
  end
end
```

### `tickets_settings`

`GET /store/tickets/settings/{ticketCode}`

Reads the settings of a ticket

```elixir file
defmodule Examples.StoreApi.TicketsSettings do
  def call(client, ticket_code) do
    PetstoreClient.Api.StoreApi.tickets_settings(client.store, ticket_code)
  end
end
```

### `trace_memo`

`TRACE /store/memos/{memoId}/revisions`

Echoes a memo request with a TRACE request

```elixir file
defmodule Examples.StoreApi.TraceMemo do
  def call(client) do
    PetstoreClient.Api.StoreApi.trace_memo(client.store, "m1")
  end
end
```

### `watch_notices_stream`

`GET /store/notices`

Streams plain text notices as server-sent events

```elixir file
defmodule Examples.StoreApi.WatchNoticesStream do
  def call(client) do
    {:ok, stream} = PetstoreClient.Api.StoreApi.watch_notices_stream(client.store)

    try do
      Enum.each(stream, fn item -> IO.inspect(item) end)
    after
      PetstoreClient.SseStream.close(stream)
    end
  end
end
```

### `watch_order_envelopes_stream`

`GET /store/orders/envelopes`

Streams order changes as server-sent events whose data is JSON

```elixir file
defmodule Examples.StoreApi.WatchOrderEnvelopesStream do
  def call(client) do
    {:ok, stream} = PetstoreClient.Api.StoreApi.watch_order_envelopes_stream(client.store)

    try do
      Enum.each(stream, fn item -> IO.inspect(item) end)
    after
      PetstoreClient.SseStream.close(stream)
    end
  end
end
```

### `watch_orders_stream`

`GET /store/orders/events`

Streams order changes as server-sent events

```elixir file
defmodule Examples.StoreApi.WatchOrdersStream do
  def call(client) do
    {:ok, stream} = PetstoreClient.Api.StoreApi.watch_orders_stream(client.store)

    try do
      Enum.each(stream, fn item -> IO.inspect(item) end)
    after
      PetstoreClient.SseStream.close(stream)
    end
  end
end
```

## `client.tasks`

### `get_current_task`

`GET /tasks/current`

```elixir file
defmodule Examples.TasksApi.GetCurrentTask do
  def call(client) do
    PetstoreClient.Api.TasksApi.get_current_task(client.tasks)
  end
end
```
