# Swagger Petstore - OpenAPI 3.0 SDK - API reference

Every operation of the API, with an example that passes what the operation requires. Each example is a function that takes the client the [README](README.md) builds. A value no example can make up, such as a file, is an argument of that function. The optional parameters and the per-call settings of an operation are described in its documentation comment.

## `client.adoptions`

### `create_adoption`

`POST /adoptions`

Create an adoption request

```python file
from petstore_client.client import Client
from petstore_client.models import Adoption
from petstore_client.models.adoption import AdoptionStatusEnum
import datetime
import uuid

async def call(client: Client) -> None:
    await client.adoptions.create_adoption(Adoption(id=uuid.UUID('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), petId=1, adoptedAt=datetime.datetime.fromisoformat("2026-01-31T12:30:45.000+00:00"), homeVisit=True, status=AdoptionStatusEnum.PENDING))
```

### `find_pets_by_status`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use list_pet_catalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `get_adoption`

`GET /adoptions/{adoptionId}`

Fetch the decision on an adoption

```python file
from petstore_client.client import Client
import uuid

async def call(client: Client) -> None:
    await client.adoptions.get_adoption(uuid.UUID('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'))
```

### `upload_adoption_contract`

`PUT /adoptions/{adoptionId}/contract`

Upload the signed adoption contract

```python file
from petstore_client.client import Client
from petstore_client import BodySource
import uuid

async def call(client: Client, body: BodySource) -> None:
    await client.adoptions.upload_adoption_contract(uuid.UUID('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), body)
```

## `client.documents`

### `search_documents`

`GET /search/documents`

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.documents.search_documents()
```

## `client.health`

### `ping_health`

`GET /health/ping`

Reports that the service is up, with a body that names no model

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.health.ping_health()
```

### `probe_health`

`GET /health/probe/{probe}`

Probes one component, whose path parameter is an inline union with no schema name

```python file
from petstore_client.client import Client
from petstore_client.models import ProbeHealthProbeParameter

async def call(client: Client) -> None:
    await client.health.probe_health(ProbeHealthProbeParameter('example'))
```

## `client.notices`

### `acknowledge_notice`

`POST /notices/acknowledgement`

Acknowledge a notice

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.notices.acknowledge_notice()
```

### `attach_notice_image`

`PUT /notices/attachment`

Attach an image to the notice board

```python file
from petstore_client.client import Client
from petstore_client import BodySource

async def call(client: Client, body: BodySource) -> None:
    await client.notices.attach_notice_image(body)
```

## `client.pet`

### `add_pet`

`POST /pet`

Add a new pet to the store

```python file
from petstore_client.client import Client
from petstore_client.models import Pet

async def call(client: Client) -> None:
    await client.pet.add_pet(Pet(name='doggie', photoUrls={'example'}))
```

### `add_pet_label`

`POST /pet/{petId}/label`

Add a label to a pet

```python file
from petstore_client.client import Client
from petstore_client.models import PetLabel

async def call(client: Client) -> None:
    await client.pet.add_pet_label(1, PetLabel(label='vaccinated'))
```

### `add_pet_label_form`

`POST /pet/{petId}/label`

Add a label to a pet

```python file
from petstore_client.client import Client
from petstore_client.api.options import AddPetLabelFormOptions

async def call(client: Client) -> None:
    await client.pet.add_pet_label_form(1, options=AddPetLabelFormOptions(label='vaccinated'))
```

### `add_pet_photos`

`POST /pet/{petId}/photos`

Add photos to the pet's gallery

```python file
from petstore_client.client import Client
from petstore_client import BodySource
from petstore_client.api.options import AddPetPhotosOptions
from petstore_client.models import PhotoMetadata
from typing import List

async def call(client: Client, files: List[BodySource]) -> None:
    await client.pet.add_pet_photos(1, options=AddPetPhotosOptions(files=files, metadata=PhotoMetadata()))
```

### `add_pet_treatment`

`POST /pet/{petId}/treatment`

Record a treatment for a pet

```python file
from petstore_client.client import Client
from petstore_client.models import PetTreatment
from typing import Union

async def call(client: Client, pet_treatment: Union[PetTreatment, PetTreatmentDict]) -> None:
    await client.pet.add_pet_treatment(1, pet_treatment)
```

### `append_pet_note`

`POST /pet/{petId}/notes/append`

Appends a note to a pet, where every option is optional and the body is a form

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.append_pet_note(1)
```

### `attach_pet_files`

`POST /pet/{petId}/attachments`

Attach files in a multipart/mixed request

```python file
from petstore_client.client import Client
from petstore_client import BodySource
from petstore_client.api.options import AttachPetFilesOptions

async def call(client: Client, file: BodySource) -> None:
    await client.pet.attach_pet_files(1, options=AttachPetFilesOptions(file=file))
```

### `attach_pet_image`

`POST /pet/{petId}/images`

Upload an image whose content type the caller chooses

```python file
from petstore_client.client import Client
from petstore_client import BodySource
from petstore_client.api.options import AttachPetImageOptions

async def call(client: Client, image: BodySource) -> None:
    await client.pet.attach_pet_image(1, options=AttachPetImageOptions(image=image))
```

### `create_adoption`

`POST /adoptions`

Create an adoption request

```python file
from petstore_client.client import Client
from petstore_client.models import Adoption
from petstore_client.models.adoption import AdoptionStatusEnum
import datetime
import uuid

async def call(client: Client) -> None:
    await client.pet.create_adoption(Adoption(id=uuid.UUID('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), petId=1, adoptedAt=datetime.datetime.fromisoformat("2026-01-31T12:30:45.000+00:00"), homeVisit=True, status=AdoptionStatusEnum.PENDING))
```

### `delete_pet`

`DELETE /pet/{petId}`

Deletes a pet

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.delete_pet(1)
```

### `download_pet_document`

`GET /pet/{petId}/documents/{documentId}`

Download a vet document

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    stream = await client.pet.download_pet_document(1, 1)
    async with stream:
        print(stream.status_code)
```

### `find_pets_born_on`

`GET /pet/born-on/{bornOn}`

List pets born on a given date

```python file
from petstore_client.client import Client
import datetime

async def call(client: Client) -> None:
    await client.pet.find_pets_born_on(datetime.date.fromisoformat("2026-01-31"))
```

### `find_pets_by_status`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use list_pet_catalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `get_external_pet_info`

`GET /pet/{petId}/external`

Get external pet info

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.get_external_pet_info(1)
```

### `get_multi_server_pet_info`

`GET /pet/{petId}/multi`

Get multi-server pet info

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.get_multi_server_pet_info(1)
```

### `get_pet_avatar`

`GET /pet/{petId}/avatar`

Get the pet's profile photo

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    stream = await client.pet.get_pet_avatar(1)
    async with stream:
        print(stream.status_code)
```

### `get_pet_avatar_thumbnail`

`GET /pet/{petId}/avatar/thumbnail`

Get the pet's avatar thumbnail as base64

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.get_pet_avatar_thumbnail(1)
```

### `get_pet_by_id`

`GET /pet/{petId}`

Find pet by ID

Deprecated: This operation is deprecated.

### `get_pet_by_name`

`GET /pet/byName/{name}`

Look up a pet by name (simple string path param + required query)

```python file
from petstore_client.client import Client
from petstore_client.api.options import GetPetByNameOptions

async def call(client: Client) -> None:
    await client.pet.get_pet_by_name('example', options=GetPetByNameOptions(category='example', x_correlation_id='example'))
```

### `get_pet_by_note`

`GET /pet/byNote`

Look up a pet by note (required query parameters whose value may be null)

```python file
from petstore_client.client import Client
from petstore_client.api.options import GetPetByNoteOptions

async def call(client: Client) -> None:
    await client.pet.get_pet_by_note(options=GetPetByNoteOptions(note='example', rank=1))
```

### `get_pet_passport`

`GET /pet/{petId}/passport`

Get the pet's passport

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.get_pet_passport(1)
```

### `get_pet_photo`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    stream = await client.pet.get_pet_photo(1, 1)
    async with stream:
        print(stream.status_code)
```

### `get_pet_photo_jpeg`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    stream = await client.pet.get_pet_photo_jpeg(1, 1)
    async with stream:
        print(stream.status_code)
```

### `get_pet_photo_png`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    stream = await client.pet.get_pet_photo_png(1, 1)
    async with stream:
        print(stream.status_code)
```

### `get_pet_summary`

`GET /pet/{petId}/summary/{asOf}`

Get a <plain> "text" summary & it's short

```python file
from petstore_client.client import Client
from petstore_client.api.options import GetPetSummaryOptions
import datetime

async def call(client: Client) -> None:
    await client.pet.get_pet_summary(1, datetime.date.fromisoformat("2026-01-31"), options=GetPetSummaryOptions(session='example'))
```

### `get_pet_tag`

`GET /pet/{petId}/tag/{tagName}`

Get a tag for a pet

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.get_pet_tag(1, 'example')
```

### `get_staging_pet_info`

`GET /pet/{petId}/staging`

Get staging pet info

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.get_staging_pet_info(1)
```

### `list_pet_archive`

`GET /pet/archive`

Lists archived pets; it looks paged, and the generator option says it is not

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.list_pet_archive()
```

### `list_pet_catalog`

`GET /pet/catalog`

Lists the pet catalog one page at a time with a next-cursor token

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.list_pet_catalog()
```

### `list_pet_events`

`GET /pet/events`

Lists pet events; only the generator option says it is paged

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.list_pet_events()
```

### `list_pet_feed`

`GET /pet/feed`

Lists the pet feed one page at a time with a Link header

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.list_pet_feed()
```

### `list_pet_matches`

`GET /pet/matches`

Finds pets and their owners; two lists make it ambiguous, so it is not paged

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.list_pet_matches()
```

### `list_pet_next_url`

`GET /pet/next`

Lists pets with the URL of the next page in the body

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.list_pet_next_url()
```

### `list_pet_notes`

`GET /pet/notes`

Lists pet notes; the names are not a known cursor, a vendor hint says it is paged

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.list_pet_notes()
```

### `list_pet_offsets`

`GET /pet/offsets`

Lists pets by offset and limit; the list ends on an empty page

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.list_pet_offsets()
```

### `list_pet_page_numbers`

`GET /pet/pages`

Lists pets one numbered page at a time; the list ends on an empty page

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.list_pet_page_numbers()
```

### `list_pets_after`

`GET /pet/after`

Lists pets after the id of the last one; the has_more flag says when the list ends

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.list_pets_after()
```

### `post_note`

`POST /notes`

Post a note in either JSON or XML

```python file
from petstore_client.client import Client
from petstore_client.models import PostNoteRequest

async def call(client: Client) -> None:
    await client.pet.post_note(PostNoteRequest(text='example'))
```

### `post_note_xml`

`POST /notes`

Post a note in either JSON or XML

```python file
from petstore_client.client import Client
from petstore_client.models import PostNoteRequest

async def call(client: Client) -> None:
    await client.pet.post_note_xml(PostNoteRequest(text='example'))
```

### `read_pet_as_machine`

`GET /pet/{petId}/machine-read`

Reads a pet as a machine client

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.pet.read_pet_as_machine(1)
```

### `record_pet_catalog_entry`

`POST /pet/{petId}/catalog-entries`

Records a catalog entry whose model name is long enough to exceed 140 columns when fully qualified

```python file
from petstore_client.client import Client
from petstore_client.models import PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields

async def call(client: Client) -> None:
    await client.pet.record_pet_catalog_entry(1, PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields())
```

### `register_pet_webhook`

`POST /pet/{petId}/webhooks`

Registers a callback for a pet, with a uri query parameter and a required uri form field

```python file
from petstore_client.client import Client
from petstore_client.api.options import RegisterPetWebhookOptions

async def call(client: Client) -> None:
    await client.pet.register_pet_webhook(1, options=RegisterPetWebhookOptions(callback_uri='https://example.com', url='https://example.com'))
```

### `schedule_pet_reminder`

`POST /pet/{petId}/reminder`

Schedule a reminder for a pet

```python file
from petstore_client.client import Client
from petstore_client.api.options import SchedulePetReminderOptions

async def call(client: Client) -> None:
    await client.pet.schedule_pet_reminder(1, options=SchedulePetReminderOptions(channel='example'))
```

### `search_pets_by_owner`

`GET /pet/search`

Searches pets by owner; a required query sits beside optional array filters, and the list is paged

```python file
from petstore_client.client import Client
from petstore_client.api.options import SearchPetsByOwnerOptions

async def call(client: Client) -> None:
    await client.pet.search_pets_by_owner(options=SearchPetsByOwnerOptions(owner='Ada'))
```

### `set_pet_avatar`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```python file
from petstore_client.client import Client
from petstore_client.models import SetPetAvatarRequest

async def call(client: Client) -> None:
    await client.pet.set_pet_avatar(1, SetPetAvatarRequest(data=b'\x65\x78\x61\x6d\x70\x6c\x65', mimeType='image/jpeg'))
```

### `set_pet_avatar_jpeg`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```python file
from petstore_client.client import Client
from petstore_client import BodySource

async def call(client: Client, body: BodySource) -> None:
    await client.pet.set_pet_avatar_jpeg(1, body)
```

### `set_pet_avatar_png`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```python file
from petstore_client.client import Client
from petstore_client import BodySource

async def call(client: Client, body: BodySource) -> None:
    await client.pet.set_pet_avatar_png(1, body)
```

### `set_pet_avatar_thumbnail`

`PUT /pet/{petId}/avatar/thumbnail`

Set the pet's avatar thumbnail as base64

```python file
from petstore_client.client import Client
from petstore_client.models import SetPetAvatarThumbnailRequest

async def call(client: Client, set_pet_avatar_thumbnail_request: SetPetAvatarThumbnailRequest) -> None:
    await client.pet.set_pet_avatar_thumbnail(1, set_pet_avatar_thumbnail_request)
```

### `set_pet_preferences`

`POST /pet/{petId}/preferences`

Update a pet's notification preferences

```python file
from petstore_client.client import Client
from petstore_client.api.options import SetPetPreferencesOptions

async def call(client: Client) -> None:
    await client.pet.set_pet_preferences(1, options=SetPetPreferencesOptions(nickname='example'))
```

### `update_pet`

`PUT /pet/{petId}`

Update an existing pet

```python file
from petstore_client.client import Client
from petstore_client.models import Pet

async def call(client: Client) -> None:
    await client.pet.update_pet(1, Pet(name='doggie', photoUrls={'example'}))
```

### `update_pet_profile`

`PATCH /pet/{petId}/profile`

Update a part of a pet's profile

```python file
from petstore_client.client import Client
from petstore_client.models import PetProfileUpdate

async def call(client: Client) -> None:
    await client.pet.update_pet_profile(1, PetProfileUpdate())
```

### `upload_pet_certificate`

`POST /pet/{petId}/certificate`

Upload the pet's adoption certificate

```python file
from petstore_client.client import Client
from petstore_client import BodySource
from petstore_client.api.options import UploadPetCertificateOptions

async def call(client: Client, file: BodySource) -> None:
    await client.pet.upload_pet_certificate(1, options=UploadPetCertificateOptions(file=file))
```

### `upload_pet_document`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```python file
from petstore_client.client import Client
from petstore_client import BodySource
from petstore_client.api.options import UploadPetDocumentOptions

async def call(client: Client, file: BodySource) -> None:
    await client.pet.upload_pet_document(1, options=UploadPetDocumentOptions(file=file))
```

### `upload_pet_document_octet`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```python file
from petstore_client.client import Client
from petstore_client import BodySource

async def call(client: Client, body: BodySource) -> None:
    await client.pet.upload_pet_document_octet(1, body)
```

### `upload_pet_scan`

`PUT /pet/{petId}/scan`

Upload a scan of the pet's paperwork

```python file
from petstore_client.client import Client
from petstore_client import BodySource

async def call(client: Client, body: BodySource) -> None:
    stream = await client.pet.upload_pet_scan(1, body)
    async with stream:
        print(stream.status_code)
```

## `client.problems`

### `get_fallback`

`GET /fallbacks/{fallbackId}`

Read a fallback, declaring a default response

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.problems.get_fallback('example')
```

### `get_member`

`GET /members/{memberId}`

Read a member, declaring a 404 with a different schema

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.problems.get_member('example')
```

### `get_project`

`GET /projects/{projectId}`

Read a project, declaring a 404 with its own schema

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.problems.get_project('example')
```

### `get_range`

`GET /ranges/{rangeId}`

Read a range, declaring one schema for every 4XX status

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.problems.get_range('example')
```

### `get_upstream`

`GET /upstreams/{upstreamId}`

Read an upstream, declaring one schema for every 5XX status

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.problems.get_upstream('example')
```

### `take_lock`

`PUT /locks/{lockId}`

Take a lock, declaring one schema under two statuses

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.problems.take_lock('example')
```

## `client.store`

### `audit_shelves`

`GET /store/shelf-audit`

Audit the shelves, answering with the slots or with a task that was accepted

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.audit_shelves()
```

### `auditr153`

`GET /store/tickets/audits`

Checks the ticket audit log

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.auditr153()
```

### `count_shelves`

`GET /store/shelf-count`

Count the shelves, answering with the counts or with a task that was accepted

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.count_shelves()
```

### `create_account`

`POST /store/account`

Create an account

```python file
from petstore_client.client import Client
from petstore_client.models import Account

async def call(client: Client) -> None:
    await client.store.create_account(Account(username='example'))
```

### `delete_order`

`DELETE /store/order/{orderId}`

Delete purchase order by ID

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.delete_order(1)
```

### `export_order_lines_stream`

`GET /store/orders/lines`

Exports every order as JSON Lines, with an item schema beside the array schema

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    feed = await client.store.export_order_lines_stream()
    async with feed:
        async for item in feed:
            print(item)
```

### `export_order_parts_stream`

`GET /store/orders/parts`

Exports every order as a multipart/mixed body, one order per part

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    feed = await client.store.export_order_parts_stream()
    async with feed:
        async for item in feed:
            print(item)
```

### `export_orders_stream`

`GET /store/orders/export`

Exports every order as JSON Lines

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    feed = await client.store.export_orders_stream()
    async with feed:
        async for item in feed:
            print(item)
```

### `export_orders_sequence_stream`

`GET /store/orders/sequence`

Exports every order as a JSON text sequence

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    feed = await client.store.export_orders_sequence_stream()
    async with feed:
        async for item in feed:
            print(item)
```

### `export_shelves`

`GET /store/shelf-export`

Export the shelves, answering with the file or with the receipt of an export that was accepted

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.export_shelves()
```

### `follow_orders`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.follow_orders()
```

### `follow_orders_stream`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    feed = await client.store.follow_orders_stream()
    async with feed:
        async for item in feed:
            print(item)
```

### `get_audit_trail`

`GET /store/audit`

Read the audit trail, which needs a bearer token and an API key together

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_audit_trail()
```

### `get_by_swatch`

`GET /store/by-swatch/{pathSwatch}`

Echoes a swatch supplied via path, query and header parameters.

```python file
from petstore_client.client import Client
from petstore_client.models import Swatch

async def call(client: Client) -> None:
    await client.store.get_by_swatch(Swatch.RED)
```

### `get_defaults`

`GET /store/defaults`

Returns a model exercising schema defaults on deserialize.

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_defaults()
```

### `get_department`

`GET /store/department`

Returns a department (mutual-recursion codegen fixture).

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_department()
```

### `get_grouped_categories`

`GET /store/grouped-categories`

Returns categories grouped into an array of string-keyed maps.

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_grouped_categories()
```

### `get_inventory`

`GET /store/inventory`

Returns pet inventories by status

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_inventory()
```

### `get_ledger_entry`

`GET /store/ledgers/{accountId}/{path}`

Read a ledger entry, whose path parameter is named like a local of the generated method

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_ledger_entry('example', 'example')
```

### `get_matrix`

`GET /store/matrix`

Returns a matrix as an array of integer arrays.

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_matrix()
```

### `get_memo`

`GET /store/memos/{memoId}`

Reads a memo from the server its path declares

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_memo('m1')
```

### `get_native_amount`

`GET /store/native-values/amount`

Reads one exact decimal as the whole response body.

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_native_amount()
```

### `get_native_values`

`GET /store/native-values`

Reads values of the formats the SDKs type natively.

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_native_values()
```

### `get_order_by_id`

`GET /store/order/{orderId}`

Find purchase order by ID

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_order_by_id(1)
```

### `get_order_by_tracking_id`

`GET /store/order/by-tracking/{trackingId}`

Find purchase order by tracking id

```python file
from petstore_client.client import Client
from petstore_client.api.options import GetOrderByTrackingIdOptions
import datetime
import uuid

async def call(client: Client) -> None:
    await client.store.get_order_by_tracking_id(uuid.UUID('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), options=GetOrderByTrackingIdOptions(session_id=uuid.UUID('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), since=datetime.datetime.fromisoformat("2026-01-31T12:30:45.000+00:00")))
```

### `get_stock_item`

`GET /store/stock-item`

Returns a stock item exercising int-enum, non-lowercase enum and nested-container fields.

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_stock_item()
```

### `get_swatch`

`GET /store/swatch`

Returns a bare enum (value-type response codegen fixture).

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_swatch()
```

### `get_swatch_groups`

`GET /store/swatch-groups`

Returns swatches grouped as an array of string-keyed enum maps.

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_swatch_groups()
```

### `get_timestamp_groups`

`GET /store/timestamp-groups`

Returns timestamps grouped as an array of string-keyed maps.

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_timestamp_groups()
```

### `get_tree`

`GET /store/tree`

Returns a self-referential tree (recursive-type codegen fixture)

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.get_tree()
```

### `get_workspace`

`GET /store/workspaces/{quote}`

Reads a workspace

```python file
from petstore_client.client import Client
from petstore_client.api.options import GetWorkspaceOptions
from petstore_client.models import GetWorkspaceWindowParameter

async def call(client: Client, window: GetWorkspaceWindowParameter) -> None:
    await client.store.get_workspace('example', options=GetWorkspaceOptions(window=window))
```

### `head_memo`

`HEAD /store/memos/{memoId}/revisions`

Checks that a memo exists with a HEAD request

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.head_memo('m1')
```

### `list_native_amounts`

`GET /store/native-values/amounts`

Reads a list of exact decimals as the whole response body.

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.list_native_amounts()
```

### `lookup_account`

`GET /store/account/lookup`

Looks an account up by a password-formatted query and header value

```python file
from petstore_client.client import Client
from petstore_client.api.options import LookupAccountOptions
from petstore_client.secret_string import SecretString

async def call(client: Client, passphrase: SecretString) -> None:
    await client.store.lookup_account(options=LookupAccountOptions(passphrase=passphrase))
```

### `options_memo`

`OPTIONS /store/memos/{memoId}/revisions`

Lists the methods a memo accepts with an OPTIONS request

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.options_memo('m1')
```

### `patch_memo`

`PATCH /store/memos/{memoId}/revisions`

Changes a memo with a PATCH request

```python file
from petstore_client.client import Client
from petstore_client.models import Memo

async def call(client: Client) -> None:
    await client.store.patch_memo('m1', Memo(memoId='example'))
```

### `place_order`

`POST /store/order`

Place an order for a pet

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.place_order()
```

### `plan_shelves`

`POST /store/shelf-plan`

Plan the shelves

```python file
from petstore_client.client import Client
from petstore_client.api.options import PlanShelvesOptions
from petstore_client.models import ShelfSlot

async def call(client: Client) -> None:
    await client.store.plan_shelves(options=PlanShelvesOptions(slots={'key': ShelfSlot()}))
```

### `reserve_stock`

`POST /store/reservation`

Reserve stock, answering with the existing or a new reservation

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.reserve_stock()
```

### `search_store`

`GET /store/search`

Searches the store; exercises content-encoded, Set and time-of-day parameters.

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.search_store()
```

### `submit_allowance`

`POST /store/allowance`

Submit an allowance whose schema uses every validation keyword

```python file
from petstore_client.client import Client
from petstore_client.models import Allowance

async def call(client: Client) -> None:
    await client.store.submit_allowance(Allowance())
```

### `submit_ticket`

`POST /store/tickets`

Submits a support ticket

```python file
from petstore_client.client import Client
from petstore_client.models import SubmitTicket

async def call(client: Client) -> None:
    await client.store.submit_ticket(SubmitTicket(subject='Broken latch'))
```

### `submit_ticket_0`

`POST /store/tickets/resubmissions`

Submits the last ticket again

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.submit_ticket_0()
```

### `tickets_settings`

`GET /store/tickets/settings/{ticketCode}`

Reads the settings of a ticket

```python file
from petstore_client.client import Client

async def call(client: Client, ticket_code: str) -> None:
    await client.store.tickets_settings(ticket_code)
```

### `trace_memo`

`TRACE /store/memos/{memoId}/revisions`

Echoes a memo request with a TRACE request

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.store.trace_memo('m1')
```

### `watch_notices_stream`

`GET /store/notices`

Streams plain text notices as server-sent events

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    feed = await client.store.watch_notices_stream()
    async with feed:
        async for item in feed:
            print(item)
```

### `watch_order_envelopes_stream`

`GET /store/orders/envelopes`

Streams order changes as server-sent events whose data is JSON

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    feed = await client.store.watch_order_envelopes_stream()
    async with feed:
        async for item in feed:
            print(item)
```

### `watch_orders_stream`

`GET /store/orders/events`

Streams order changes as server-sent events

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    feed = await client.store.watch_orders_stream()
    async with feed:
        async for item in feed:
            print(item)
```

## `client.tasks`

### `get_current_task`

`GET /tasks/current`

```python file
from petstore_client.client import Client

async def call(client: Client) -> None:
    await client.tasks.get_current_task()
```
