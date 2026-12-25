# Swagger Petstore - OpenAPI 3.0 SDK - API reference

Every operation of the API, with an example that passes what the operation requires. Each example is a function that takes the client the [README](README.md) builds. A value no example can make up, such as a file, is an argument of that function. The optional parameters and the per-call settings of an operation are described in its documentation comment.

## `client.adoptions`

### `create_adoption`

`POST /adoptions`

Create an adoption request

```ruby file
require 'petstore_client'

def call(client)
  client.adoptions.create_adoption(Petstore::Client::Models::Adoption.new(id: '6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01', pet_id: 1, adopted_at: Time.iso8601('2026-01-31T12:30:45Z'), home_visit: true, status: Petstore::Client::Models::Adoption::StatusEnum::PENDING))
end
```

### `find_pets_by_status`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use list_pet_catalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `get_adoption`

`GET /adoptions/{adoptionId}`

Fetch the decision on an adoption

```ruby file
require 'petstore_client'

def call(client)
  client.adoptions.get_adoption('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01')
end
```

### `upload_adoption_contract`

`PUT /adoptions/{adoptionId}/contract`

Upload the signed adoption contract

```ruby file
require 'petstore_client'

def call(client, body)
  client.adoptions.upload_adoption_contract('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01', body)
end
```

## `client.documents`

### `search_documents`

`GET /search/documents`

```ruby file
require 'petstore_client'

def call(client)
  client.documents.search_documents
end
```

## `client.health`

### `ping_health`

`GET /health/ping`

Reports that the service is up, with a body that names no model

```ruby file
require 'petstore_client'

def call(client)
  client.health.ping_health
end
```

### `probe_health`

`GET /health/probe/{probe}`

Probes one component, whose path parameter is an inline union with no schema name

```ruby file
require 'petstore_client'

def call(client)
  client.health.probe_health('example')
end
```

## `client.notices`

### `acknowledge_notice`

`POST /notices/acknowledgement`

Acknowledge a notice

```ruby file
require 'petstore_client'

def call(client)
  client.notices.acknowledge_notice
end
```

### `attach_notice_image`

`PUT /notices/attachment`

Attach an image to the notice board

```ruby file
require 'petstore_client'

def call(client, body)
  client.notices.attach_notice_image(body)
end
```

## `client.pet`

### `add_pet`

`POST /pet`

Add a new pet to the store

```ruby file
require 'petstore_client'

def call(client)
  client.pet.add_pet(Petstore::Client::Models::Pet.new(name: 'doggie', photo_urls: Set['example']))
end
```

### `add_pet_label`

`POST /pet/{petId}/label`

Add a label to a pet

```ruby file
require 'petstore_client'

def call(client)
  client.pet.add_pet_label(1, Petstore::Client::Models::PetLabel.new(label: 'vaccinated'))
end
```

### `add_pet_label_form`

`POST /pet/{petId}/label`

Add a label to a pet

```ruby file
require 'petstore_client'

def call(client)
  client.pet.add_pet_label_form(1, Petstore::Client::Api::Options::AddPetLabelFormOptions.new(label: 'vaccinated'))
end
```

### `add_pet_photos`

`POST /pet/{petId}/photos`

Add photos to the pet's gallery

```ruby file
require 'petstore_client'

def call(client, files)
  client.pet.add_pet_photos(1, Petstore::Client::Api::Options::AddPetPhotosOptions.new(files: files, metadata: Petstore::Client::Models::PhotoMetadata.new))
end
```

### `add_pet_treatment`

`POST /pet/{petId}/treatment`

Record a treatment for a pet

```ruby file
require 'petstore_client'

def call(client, pet_treatment)
  client.pet.add_pet_treatment(1, pet_treatment)
end
```

### `append_pet_note`

`POST /pet/{petId}/notes/append`

Appends a note to a pet, where every option is optional and the body is a form

```ruby file
require 'petstore_client'

def call(client)
  client.pet.append_pet_note(1)
end
```

### `attach_pet_files`

`POST /pet/{petId}/attachments`

Attach files in a multipart/mixed request

```ruby file
require 'petstore_client'

def call(client, file)
  client.pet.attach_pet_files(1, Petstore::Client::Api::Options::AttachPetFilesOptions.new(file: file))
end
```

### `attach_pet_image`

`POST /pet/{petId}/images`

Upload an image whose content type the caller chooses

```ruby file
require 'petstore_client'

def call(client, image)
  client.pet.attach_pet_image(1, Petstore::Client::Api::Options::AttachPetImageOptions.new(image: image))
end
```

### `create_adoption`

`POST /adoptions`

Create an adoption request

```ruby file
require 'petstore_client'

def call(client)
  client.pet.create_adoption(Petstore::Client::Models::Adoption.new(id: '6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01', pet_id: 1, adopted_at: Time.iso8601('2026-01-31T12:30:45Z'), home_visit: true, status: Petstore::Client::Models::Adoption::StatusEnum::PENDING))
end
```

### `delete_pet`

`DELETE /pet/{petId}`

Deletes a pet

```ruby file
require 'petstore_client'

def call(client)
  client.pet.delete_pet(1)
end
```

### `download_pet_document`

`GET /pet/{petId}/documents/{documentId}`

Download a vet document

```ruby file
require 'petstore_client'

def call(client)
  stream = client.pet.download_pet_document(1, 1)
  puts stream.status_code
ensure
  stream&.close
end
```

### `find_pets_born_on`

`GET /pet/born-on/{bornOn}`

List pets born on a given date

```ruby file
require 'petstore_client'

def call(client)
  client.pet.find_pets_born_on(Date.iso8601('2026-01-31'))
end
```

### `find_pets_by_status`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use list_pet_catalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `get_external_pet_info`

`GET /pet/{petId}/external`

Get external pet info

```ruby file
require 'petstore_client'

def call(client)
  client.pet.get_external_pet_info(1)
end
```

### `get_multi_server_pet_info`

`GET /pet/{petId}/multi`

Get multi-server pet info

```ruby file
require 'petstore_client'

def call(client)
  client.pet.get_multi_server_pet_info(1)
end
```

### `get_pet_avatar`

`GET /pet/{petId}/avatar`

Get the pet's profile photo

```ruby file
require 'petstore_client'

def call(client)
  stream = client.pet.get_pet_avatar(1)
  puts stream.status_code
ensure
  stream&.close
end
```

### `get_pet_avatar_thumbnail`

`GET /pet/{petId}/avatar/thumbnail`

Get the pet's avatar thumbnail as base64

```ruby file
require 'petstore_client'

def call(client)
  client.pet.get_pet_avatar_thumbnail(1)
end
```

### `get_pet_by_id`

`GET /pet/{petId}`

Find pet by ID

Deprecated: This operation is deprecated.

### `get_pet_by_name`

`GET /pet/byName/{name}`

Look up a pet by name (simple string path param + required query)

```ruby file
require 'petstore_client'

def call(client)
  client.pet.get_pet_by_name('example', Petstore::Client::Api::Options::GetPetByNameOptions.new(category: 'example', x_correlation_id: 'example'))
end
```

### `get_pet_by_note`

`GET /pet/byNote`

Look up a pet by note (required query parameters whose value may be null)

```ruby file
require 'petstore_client'

def call(client)
  client.pet.get_pet_by_note(Petstore::Client::Api::Options::GetPetByNoteOptions.new(note: 'example', rank: 1))
end
```

### `get_pet_passport`

`GET /pet/{petId}/passport`

Get the pet's passport

```ruby file
require 'petstore_client'

def call(client)
  client.pet.get_pet_passport(1)
end
```

### `get_pet_photo`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```ruby file
require 'petstore_client'

def call(client)
  stream = client.pet.get_pet_photo(1, 1)
  puts stream.status_code
ensure
  stream&.close
end
```

### `get_pet_photo_jpeg`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```ruby file
require 'petstore_client'

def call(client)
  stream = client.pet.get_pet_photo_jpeg(1, 1)
  puts stream.status_code
ensure
  stream&.close
end
```

### `get_pet_photo_png`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```ruby file
require 'petstore_client'

def call(client)
  stream = client.pet.get_pet_photo_png(1, 1)
  puts stream.status_code
ensure
  stream&.close
end
```

### `get_pet_summary`

`GET /pet/{petId}/summary/{asOf}`

Get a <plain> "text" summary & it's short

```ruby file
require 'petstore_client'

def call(client)
  client.pet.get_pet_summary(1, Date.iso8601('2026-01-31'), Petstore::Client::Api::Options::GetPetSummaryOptions.new(session: 'example'))
end
```

### `get_pet_tag`

`GET /pet/{petId}/tag/{tagName}`

Get a tag for a pet

```ruby file
require 'petstore_client'

def call(client)
  client.pet.get_pet_tag(1, 'example')
end
```

### `get_staging_pet_info`

`GET /pet/{petId}/staging`

Get staging pet info

```ruby file
require 'petstore_client'

def call(client)
  client.pet.get_staging_pet_info(1)
end
```

### `list_pet_archive`

`GET /pet/archive`

Lists archived pets; it looks paged, and the generator option says it is not

```ruby file
require 'petstore_client'

def call(client)
  client.pet.list_pet_archive
end
```

### `list_pet_catalog`

`GET /pet/catalog`

Lists the pet catalog one page at a time with a next-cursor token

```ruby file
require 'petstore_client'

def call(client)
  client.pet.list_pet_catalog
end
```

### `list_pet_events`

`GET /pet/events`

Lists pet events; only the generator option says it is paged

```ruby file
require 'petstore_client'

def call(client)
  client.pet.list_pet_events
end
```

### `list_pet_feed`

`GET /pet/feed`

Lists the pet feed one page at a time with a Link header

```ruby file
require 'petstore_client'

def call(client)
  client.pet.list_pet_feed
end
```

### `list_pet_matches`

`GET /pet/matches`

Finds pets and their owners; two lists make it ambiguous, so it is not paged

```ruby file
require 'petstore_client'

def call(client)
  client.pet.list_pet_matches
end
```

### `list_pet_next_url`

`GET /pet/next`

Lists pets with the URL of the next page in the body

```ruby file
require 'petstore_client'

def call(client)
  client.pet.list_pet_next_url
end
```

### `list_pet_notes`

`GET /pet/notes`

Lists pet notes; the names are not a known cursor, a vendor hint says it is paged

```ruby file
require 'petstore_client'

def call(client)
  client.pet.list_pet_notes
end
```

### `list_pet_offsets`

`GET /pet/offsets`

Lists pets by offset and limit; the list ends on an empty page

```ruby file
require 'petstore_client'

def call(client)
  client.pet.list_pet_offsets
end
```

### `list_pet_page_numbers`

`GET /pet/pages`

Lists pets one numbered page at a time; the list ends on an empty page

```ruby file
require 'petstore_client'

def call(client)
  client.pet.list_pet_page_numbers
end
```

### `list_pets_after`

`GET /pet/after`

Lists pets after the id of the last one; the has_more flag says when the list ends

```ruby file
require 'petstore_client'

def call(client)
  client.pet.list_pets_after
end
```

### `post_note`

`POST /notes`

Post a note in either JSON or XML

```ruby file
require 'petstore_client'

def call(client)
  client.pet.post_note(Petstore::Client::Models::PostNoteRequest.new(text: 'example'))
end
```

### `post_note_xml`

`POST /notes`

Post a note in either JSON or XML

```ruby file
require 'petstore_client'

def call(client)
  client.pet.post_note_xml(Petstore::Client::Models::PostNoteRequest.new(text: 'example'))
end
```

### `read_pet_as_machine`

`GET /pet/{petId}/machine-read`

Reads a pet as a machine client

```ruby file
require 'petstore_client'

def call(client)
  client.pet.read_pet_as_machine(1)
end
```

### `record_pet_catalog_entry`

`POST /pet/{petId}/catalog-entries`

Records a catalog entry whose model name is long enough to exceed 140 columns when fully qualified

```ruby file
require 'petstore_client'

def call(client)
  client.pet.record_pet_catalog_entry(1, Petstore::Client::Models::PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields.new)
end
```

### `register_pet_webhook`

`POST /pet/{petId}/webhooks`

Registers a callback for a pet, with a uri query parameter and a required uri form field

```ruby file
require 'petstore_client'

def call(client)
  client.pet.register_pet_webhook(1, Petstore::Client::Api::Options::RegisterPetWebhookOptions.new(callback_uri: 'https://example.com', url: 'https://example.com'))
end
```

### `schedule_pet_reminder`

`POST /pet/{petId}/reminder`

Schedule a reminder for a pet

```ruby file
require 'petstore_client'

def call(client)
  client.pet.schedule_pet_reminder(1, Petstore::Client::Api::Options::SchedulePetReminderOptions.new(channel: 'example'))
end
```

### `search_pets_by_owner`

`GET /pet/search`

Searches pets by owner; a required query sits beside optional array filters, and the list is paged

```ruby file
require 'petstore_client'

def call(client)
  client.pet.search_pets_by_owner(Petstore::Client::Api::Options::SearchPetsByOwnerOptions.new(owner: 'Ada'))
end
```

### `set_pet_avatar`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```ruby file
require 'petstore_client'

def call(client)
  client.pet.set_pet_avatar(1, Petstore::Client::Models::SetPetAvatarRequest.new(data: "\x65\x78\x61\x6d\x70\x6c\x65".b, mime_type: 'image/jpeg'))
end
```

### `set_pet_avatar_jpeg`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```ruby file
require 'petstore_client'

def call(client, body)
  client.pet.set_pet_avatar_jpeg(1, body)
end
```

### `set_pet_avatar_png`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```ruby file
require 'petstore_client'

def call(client, body)
  client.pet.set_pet_avatar_png(1, body)
end
```

### `set_pet_avatar_thumbnail`

`PUT /pet/{petId}/avatar/thumbnail`

Set the pet's avatar thumbnail as base64

```ruby file
require 'petstore_client'

def call(client)
  client.pet.set_pet_avatar_thumbnail(1, "\x65\x78\x61\x6d\x70\x6c\x65".b)
end
```

### `set_pet_preferences`

`POST /pet/{petId}/preferences`

Update a pet's notification preferences

```ruby file
require 'petstore_client'

def call(client)
  client.pet.set_pet_preferences(1, Petstore::Client::Api::Options::SetPetPreferencesOptions.new(nickname: 'example'))
end
```

### `update_pet`

`PUT /pet/{petId}`

Update an existing pet

```ruby file
require 'petstore_client'

def call(client)
  client.pet.update_pet(1, Petstore::Client::Models::Pet.new(name: 'doggie', photo_urls: Set['example']))
end
```

### `update_pet_profile`

`PATCH /pet/{petId}/profile`

Update a part of a pet's profile

```ruby file
require 'petstore_client'

def call(client)
  client.pet.update_pet_profile(1, Petstore::Client::Models::PetProfileUpdate.new)
end
```

### `upload_pet_certificate`

`POST /pet/{petId}/certificate`

Upload the pet's adoption certificate

```ruby file
require 'petstore_client'

def call(client, file)
  client.pet.upload_pet_certificate(1, Petstore::Client::Api::Options::UploadPetCertificateOptions.new(file: file))
end
```

### `upload_pet_document`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```ruby file
require 'petstore_client'

def call(client, file)
  client.pet.upload_pet_document(1, Petstore::Client::Api::Options::UploadPetDocumentOptions.new(file: file))
end
```

### `upload_pet_document_octet`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```ruby file
require 'petstore_client'

def call(client, body)
  client.pet.upload_pet_document_octet(1, body)
end
```

### `upload_pet_scan`

`PUT /pet/{petId}/scan`

Upload a scan of the pet's paperwork

```ruby file
require 'petstore_client'

def call(client, body)
  stream = client.pet.upload_pet_scan(1, body)
  puts stream.status_code
ensure
  stream&.close
end
```

## `client.problems`

### `get_fallback`

`GET /fallbacks/{fallbackId}`

Read a fallback, declaring a default response

```ruby file
require 'petstore_client'

def call(client)
  client.problems.get_fallback('example')
end
```

### `get_member`

`GET /members/{memberId}`

Read a member, declaring a 404 with a different schema

```ruby file
require 'petstore_client'

def call(client)
  client.problems.get_member('example')
end
```

### `get_project`

`GET /projects/{projectId}`

Read a project, declaring a 404 with its own schema

```ruby file
require 'petstore_client'

def call(client)
  client.problems.get_project('example')
end
```

### `get_range`

`GET /ranges/{rangeId}`

Read a range, declaring one schema for every 4XX status

```ruby file
require 'petstore_client'

def call(client)
  client.problems.get_range('example')
end
```

### `get_upstream`

`GET /upstreams/{upstreamId}`

Read an upstream, declaring one schema for every 5XX status

```ruby file
require 'petstore_client'

def call(client)
  client.problems.get_upstream('example')
end
```

### `take_lock`

`PUT /locks/{lockId}`

Take a lock, declaring one schema under two statuses

```ruby file
require 'petstore_client'

def call(client)
  client.problems.take_lock('example')
end
```

## `client.store`

### `audit_shelves`

`GET /store/shelf-audit`

Audit the shelves, answering with the slots or with a task that was accepted

```ruby file
require 'petstore_client'

def call(client)
  client.store.audit_shelves
end
```

### `auditr153`

`GET /store/tickets/audits`

Checks the ticket audit log

```ruby file
require 'petstore_client'

def call(client)
  client.store.auditr153
end
```

### `count_shelves`

`GET /store/shelf-count`

Count the shelves, answering with the counts or with a task that was accepted

```ruby file
require 'petstore_client'

def call(client)
  client.store.count_shelves
end
```

### `create_account`

`POST /store/account`

Create an account

```ruby file
require 'petstore_client'

def call(client)
  client.store.create_account(Petstore::Client::Models::Account.new(username: 'example'))
end
```

### `delete_order`

`DELETE /store/order/{orderId}`

Delete purchase order by ID

```ruby file
require 'petstore_client'

def call(client)
  client.store.delete_order(1)
end
```

### `export_order_lines_stream`

`GET /store/orders/lines`

Exports every order as JSON Lines, with an item schema beside the array schema

```ruby file
require 'petstore_client'

def call(client)
  feed = client.store.export_order_lines_stream
  feed.each { |item| puts item }
ensure
  feed&.close
end
```

### `export_order_parts_stream`

`GET /store/orders/parts`

Exports every order as a multipart/mixed body, one order per part

```ruby file
require 'petstore_client'

def call(client)
  feed = client.store.export_order_parts_stream
  feed.each { |item| puts item }
ensure
  feed&.close
end
```

### `export_orders_stream`

`GET /store/orders/export`

Exports every order as JSON Lines

```ruby file
require 'petstore_client'

def call(client)
  feed = client.store.export_orders_stream
  feed.each { |item| puts item }
ensure
  feed&.close
end
```

### `export_orders_sequence_stream`

`GET /store/orders/sequence`

Exports every order as a JSON text sequence

```ruby file
require 'petstore_client'

def call(client)
  feed = client.store.export_orders_sequence_stream
  feed.each { |item| puts item }
ensure
  feed&.close
end
```

### `export_shelves`

`GET /store/shelf-export`

Export the shelves, answering with the file or with the receipt of an export that was accepted

```ruby file
require 'petstore_client'

def call(client)
  client.store.export_shelves
end
```

### `follow_orders`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```ruby file
require 'petstore_client'

def call(client)
  client.store.follow_orders
end
```

### `follow_orders_stream`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```ruby file
require 'petstore_client'

def call(client)
  feed = client.store.follow_orders_stream
  feed.each { |item| puts item }
ensure
  feed&.close
end
```

### `get_audit_trail`

`GET /store/audit`

Read the audit trail, which needs a bearer token and an API key together

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_audit_trail
end
```

### `get_by_swatch`

`GET /store/by-swatch/{pathSwatch}`

Echoes a swatch supplied via path, query and header parameters.

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_by_swatch(Petstore::Client::Models::Swatch::RED)
end
```

### `get_defaults`

`GET /store/defaults`

Returns a model exercising schema defaults on deserialize.

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_defaults
end
```

### `get_department`

`GET /store/department`

Returns a department (mutual-recursion codegen fixture).

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_department
end
```

### `get_grouped_categories`

`GET /store/grouped-categories`

Returns categories grouped into an array of string-keyed maps.

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_grouped_categories
end
```

### `get_inventory`

`GET /store/inventory`

Returns pet inventories by status

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_inventory
end
```

### `get_ledger_entry`

`GET /store/ledgers/{accountId}/{path}`

Read a ledger entry, whose path parameter is named like a local of the generated method

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_ledger_entry('example', 'example')
end
```

### `get_matrix`

`GET /store/matrix`

Returns a matrix as an array of integer arrays.

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_matrix
end
```

### `get_memo`

`GET /store/memos/{memoId}`

Reads a memo from the server its path declares

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_memo('m1')
end
```

### `get_native_amount`

`GET /store/native-values/amount`

Reads one exact decimal as the whole response body.

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_native_amount
end
```

### `get_native_values`

`GET /store/native-values`

Reads values of the formats the SDKs type natively.

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_native_values
end
```

### `get_order_by_id`

`GET /store/order/{orderId}`

Find purchase order by ID

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_order_by_id(1)
end
```

### `get_order_by_tracking_id`

`GET /store/order/by-tracking/{trackingId}`

Find purchase order by tracking id

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_order_by_tracking_id('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01', Petstore::Client::Api::Options::GetOrderByTrackingIdOptions.new(session_id: '6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01', since: Time.iso8601('2026-01-31T12:30:45Z')))
end
```

### `get_stock_item`

`GET /store/stock-item`

Returns a stock item exercising int-enum, non-lowercase enum and nested-container fields.

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_stock_item
end
```

### `get_swatch`

`GET /store/swatch`

Returns a bare enum (value-type response codegen fixture).

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_swatch
end
```

### `get_swatch_groups`

`GET /store/swatch-groups`

Returns swatches grouped as an array of string-keyed enum maps.

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_swatch_groups
end
```

### `get_timestamp_groups`

`GET /store/timestamp-groups`

Returns timestamps grouped as an array of string-keyed maps.

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_timestamp_groups
end
```

### `get_tree`

`GET /store/tree`

Returns a self-referential tree (recursive-type codegen fixture)

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_tree
end
```

### `get_workspace`

`GET /store/workspaces/{quote}`

Reads a workspace

```ruby file
require 'petstore_client'

def call(client)
  client.store.get_workspace('example', Petstore::Client::Api::Options::GetWorkspaceOptions.new(window: Petstore::Client::Models::GetWorkspaceWindowParameter.new(from: 'example')))
end
```

### `head_memo`

`HEAD /store/memos/{memoId}/revisions`

Checks that a memo exists with a HEAD request

```ruby file
require 'petstore_client'

def call(client)
  client.store.head_memo('m1')
end
```

### `list_native_amounts`

`GET /store/native-values/amounts`

Reads a list of exact decimals as the whole response body.

```ruby file
require 'petstore_client'

def call(client)
  client.store.list_native_amounts
end
```

### `lookup_account`

`GET /store/account/lookup`

Looks an account up by a password-formatted query and header value

```ruby file
require 'petstore_client'

def call(client, passphrase)
  client.store.lookup_account(Petstore::Client::Api::Options::LookupAccountOptions.new(passphrase: passphrase))
end
```

### `options_memo`

`OPTIONS /store/memos/{memoId}/revisions`

Lists the methods a memo accepts with an OPTIONS request

```ruby file
require 'petstore_client'

def call(client)
  client.store.options_memo('m1')
end
```

### `patch_memo`

`PATCH /store/memos/{memoId}/revisions`

Changes a memo with a PATCH request

```ruby file
require 'petstore_client'

def call(client)
  client.store.patch_memo('m1', Petstore::Client::Models::Memo.new(memo_id: 'example'))
end
```

### `place_order`

`POST /store/order`

Place an order for a pet

```ruby file
require 'petstore_client'

def call(client)
  client.store.place_order
end
```

### `plan_shelves`

`POST /store/shelf-plan`

Plan the shelves

```ruby file
require 'petstore_client'

def call(client)
  client.store.plan_shelves(Petstore::Client::Api::Options::PlanShelvesOptions.new(slots: { 'key' => Petstore::Client::Models::ShelfSlot.new }))
end
```

### `reserve_stock`

`POST /store/reservation`

Reserve stock, answering with the existing or a new reservation

```ruby file
require 'petstore_client'

def call(client)
  client.store.reserve_stock
end
```

### `search_store`

`GET /store/search`

Searches the store; exercises content-encoded, Set and time-of-day parameters.

```ruby file
require 'petstore_client'

def call(client)
  client.store.search_store
end
```

### `submit_allowance`

`POST /store/allowance`

Submit an allowance whose schema uses every validation keyword

```ruby file
require 'petstore_client'

def call(client)
  client.store.submit_allowance(Petstore::Client::Models::Allowance.new)
end
```

### `submit_ticket`

`POST /store/tickets`

Submits a support ticket

```ruby file
require 'petstore_client'

def call(client)
  client.store.submit_ticket(Petstore::Client::Models::SubmitTicket.new(subject: 'Broken latch'))
end
```

### `submit_ticket_0`

`POST /store/tickets/resubmissions`

Submits the last ticket again

```ruby file
require 'petstore_client'

def call(client)
  client.store.submit_ticket_0
end
```

### `tickets_settings`

`GET /store/tickets/settings/{ticketCode}`

Reads the settings of a ticket

```ruby file
require 'petstore_client'

def call(client, ticket_code)
  client.store.tickets_settings(ticket_code)
end
```

### `trace_memo`

`TRACE /store/memos/{memoId}/revisions`

Echoes a memo request with a TRACE request

```ruby file
require 'petstore_client'

def call(client)
  client.store.trace_memo('m1')
end
```

### `watch_notices_stream`

`GET /store/notices`

Streams plain text notices as server-sent events

```ruby file
require 'petstore_client'

def call(client)
  feed = client.store.watch_notices_stream
  feed.each { |item| puts item }
ensure
  feed&.close
end
```

### `watch_order_envelopes_stream`

`GET /store/orders/envelopes`

Streams order changes as server-sent events whose data is JSON

```ruby file
require 'petstore_client'

def call(client)
  feed = client.store.watch_order_envelopes_stream
  feed.each { |item| puts item }
ensure
  feed&.close
end
```

### `watch_orders_stream`

`GET /store/orders/events`

Streams order changes as server-sent events

```ruby file
require 'petstore_client'

def call(client)
  feed = client.store.watch_orders_stream
  feed.each { |item| puts item }
ensure
  feed&.close
end
```

## `client.tasks`

### `get_current_task`

`GET /tasks/current`

```ruby file
require 'petstore_client'

def call(client)
  client.tasks.get_current_task
end
```
