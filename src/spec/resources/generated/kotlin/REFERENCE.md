# Swagger Petstore - OpenAPI 3.0 SDK - API reference

Every operation of the API, with an example that passes what the operation requires. Each example is a function that takes the client the [README](README.md) builds. A value no example can make up, such as a file, is an argument of that function. The optional parameters and the per-call settings of an operation are described in its documentation comment.

## `client.adoptions`

### `createAdoption`

`POST /adoptions`

Create an adoption request

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.Adoption
import java.time.OffsetDateTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
suspend fun call(client: Client) {
    client.adoptions.createAdoption(Adoption(id = Uuid.parse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), petId = 1L, adoptedAt = OffsetDateTime.parse("2026-01-31T12:30:45Z"), homeVisit = true, status = Adoption.StatusEnum.PENDING))
}
```

### `findPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use listPetCatalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `getAdoption`

`GET /adoptions/{adoptionId}`

Fetch the decision on an adoption

```kotlin file
import com.example.petstore.Client
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
suspend fun call(client: Client) {
    client.adoptions.getAdoption(Uuid.parse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"))
}
```

### `uploadAdoptionContract`

`PUT /adoptions/{adoptionId}/contract`

Upload the signed adoption contract

```kotlin file
import com.example.petstore.Client
import com.example.petstore.BodySource
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
suspend fun call(client: Client, body: BodySource) {
    client.adoptions.uploadAdoptionContract(Uuid.parse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), body)
}
```

## `client.documents`

### `searchDocuments`

`GET /search/documents`

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.documents.searchDocuments()
}
```

## `client.health`

### `pingHealth`

`GET /health/ping`

Reports that the service is up, with a body that names no model

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.health.pingHealth()
}
```

### `probeHealth`

`GET /health/probe/{probe}`

Probes one component, whose path parameter is an inline union with no schema name

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.ProbeHealthProbeParameter

suspend fun call(client: Client) {
    client.health.probeHealth(ProbeHealthProbeParameter.fromString("example"))
}
```

## `client.notices`

### `acknowledgeNotice`

`POST /notices/acknowledgement`

Acknowledge a notice

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.notices.acknowledgeNotice()
}
```

### `attachNoticeImage`

`PUT /notices/attachment`

Attach an image to the notice board

```kotlin file
import com.example.petstore.Client
import com.example.petstore.BodySource

suspend fun call(client: Client, body: BodySource) {
    client.notices.attachNoticeImage(body)
}
```

## `client.pet`

### `addPet`

`POST /pet`

Add a new pet to the store

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.Pet

suspend fun call(client: Client) {
    client.pet.addPet(Pet(name = "doggie", photoUrls = setOf("example")))
}
```

### `addPetLabel`

`POST /pet/{petId}/label`

Add a label to a pet

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.PetLabel

suspend fun call(client: Client) {
    client.pet.addPetLabel(1L, PetLabel(label = "vaccinated"))
}
```

### `addPetLabelForm`

`POST /pet/{petId}/label`

Add a label to a pet

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.AddPetLabelFormOptions

suspend fun call(client: Client) {
    client.pet.addPetLabelForm(1L, options = AddPetLabelFormOptions(label = "vaccinated"))
}
```

### `addPetPhotos`

`POST /pet/{petId}/photos`

Add photos to the pet's gallery

```kotlin file
import com.example.petstore.Client
import com.example.petstore.BodySource
import com.example.petstore.api.options.AddPetPhotosOptions
import com.example.petstore.models.PhotoMetadata
import kotlin.collections.List

suspend fun call(client: Client, files: List<BodySource>) {
    client.pet.addPetPhotos(1L, options = AddPetPhotosOptions(files = files, metadata = PhotoMetadata()))
}
```

### `addPetTreatment`

`POST /pet/{petId}/treatment`

Record a treatment for a pet

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.PetTreatment

suspend fun call(client: Client, petTreatment: PetTreatment) {
    client.pet.addPetTreatment(1L, petTreatment)
}
```

### `appendPetNote`

`POST /pet/{petId}/notes/append`

Appends a note to a pet, where every option is optional and the body is a form

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.appendPetNote(1L)
}
```

### `attachPetFiles`

`POST /pet/{petId}/attachments`

Attach files in a multipart/mixed request

```kotlin file
import com.example.petstore.Client
import com.example.petstore.BodySource
import com.example.petstore.api.options.AttachPetFilesOptions

suspend fun call(client: Client, _file: BodySource) {
    client.pet.attachPetFiles(1L, options = AttachPetFilesOptions(_file = _file))
}
```

### `attachPetImage`

`POST /pet/{petId}/images`

Upload an image whose content type the caller chooses

```kotlin file
import com.example.petstore.Client
import com.example.petstore.BodySource
import com.example.petstore.api.options.AttachPetImageOptions

suspend fun call(client: Client, image: BodySource) {
    client.pet.attachPetImage(1L, options = AttachPetImageOptions(image = image))
}
```

### `createAdoption`

`POST /adoptions`

Create an adoption request

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.Adoption
import java.time.OffsetDateTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
suspend fun call(client: Client) {
    client.pet.createAdoption(Adoption(id = Uuid.parse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), petId = 1L, adoptedAt = OffsetDateTime.parse("2026-01-31T12:30:45Z"), homeVisit = true, status = Adoption.StatusEnum.PENDING))
}
```

### `deletePet`

`DELETE /pet/{petId}`

Deletes a pet

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.deletePet(1L)
}
```

### `downloadPetDocument`

`GET /pet/{petId}/documents/{documentId}`

Download a vet document

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.downloadPetDocument(1L, 1L).use { stream ->
        println(stream.statusCode)
    }
}
```

### `findPetsBornOn`

`GET /pet/born-on/{bornOn}`

List pets born on a given date

```kotlin file
import com.example.petstore.Client
import java.time.LocalDate

suspend fun call(client: Client) {
    client.pet.findPetsBornOn(LocalDate.parse("2026-01-31"))
}
```

### `findPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use listPetCatalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `getExternalPetInfo`

`GET /pet/{petId}/external`

Get external pet info

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.getExternalPetInfo(1L)
}
```

### `getMultiServerPetInfo`

`GET /pet/{petId}/multi`

Get multi-server pet info

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.getMultiServerPetInfo(1L)
}
```

### `getPetAvatar`

`GET /pet/{petId}/avatar`

Get the pet's profile photo

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.getPetAvatar(1L).use { stream ->
        println(stream.statusCode)
    }
}
```

### `getPetAvatarThumbnail`

`GET /pet/{petId}/avatar/thumbnail`

Get the pet's avatar thumbnail as base64

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.getPetAvatarThumbnail(1L)
}
```

### `getPetById`

`GET /pet/{petId}`

Find pet by ID

Deprecated: This operation is deprecated.

### `getPetByName`

`GET /pet/byName/{name}`

Look up a pet by name (simple string path param + required query)

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.GetPetByNameOptions

suspend fun call(client: Client) {
    client.pet.getPetByName("example", options = GetPetByNameOptions(category = "example", xCorrelationId = "example"))
}
```

### `getPetByNote`

`GET /pet/byNote`

Look up a pet by note (required query parameters whose value may be null)

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.GetPetByNoteOptions

suspend fun call(client: Client) {
    client.pet.getPetByNote(options = GetPetByNoteOptions(note = "example", rank = 1L))
}
```

### `getPetPassport`

`GET /pet/{petId}/passport`

Get the pet's passport

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.getPetPassport(1L)
}
```

### `getPetPhoto`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.getPetPhoto(1L, 1L).use { stream ->
        println(stream.statusCode)
    }
}
```

### `getPetPhotoJpeg`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.getPetPhotoJpeg(1L, 1L).use { stream ->
        println(stream.statusCode)
    }
}
```

### `getPetPhotoPng`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.getPetPhotoPng(1L, 1L).use { stream ->
        println(stream.statusCode)
    }
}
```

### `getPetSummary`

`GET /pet/{petId}/summary/{asOf}`

Get a <plain> "text" summary & it's short

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.GetPetSummaryOptions
import java.time.LocalDate

suspend fun call(client: Client) {
    client.pet.getPetSummary(1L, LocalDate.parse("2026-01-31"), options = GetPetSummaryOptions(session = "example"))
}
```

### `getPetTag`

`GET /pet/{petId}/tag/{tagName}`

Get a tag for a pet

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.getPetTag(1L, "example")
}
```

### `getStagingPetInfo`

`GET /pet/{petId}/staging`

Get staging pet info

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.getStagingPetInfo(1L)
}
```

### `listPetArchive`

`GET /pet/archive`

Lists archived pets; it looks paged, and the generator option says it is not

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.listPetArchive()
}
```

### `listPetCatalog`

`GET /pet/catalog`

Lists the pet catalog one page at a time with a next-cursor token

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.listPetCatalog()
}
```

### `listPetEvents`

`GET /pet/events`

Lists pet events; only the generator option says it is paged

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.listPetEvents()
}
```

### `listPetFeed`

`GET /pet/feed`

Lists the pet feed one page at a time with a Link header

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.listPetFeed()
}
```

### `listPetMatches`

`GET /pet/matches`

Finds pets and their owners; two lists make it ambiguous, so it is not paged

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.listPetMatches()
}
```

### `listPetNextUrl`

`GET /pet/next`

Lists pets with the URL of the next page in the body

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.listPetNextUrl()
}
```

### `listPetNotes`

`GET /pet/notes`

Lists pet notes; the names are not a known cursor, a vendor hint says it is paged

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.listPetNotes()
}
```

### `listPetOffsets`

`GET /pet/offsets`

Lists pets by offset and limit; the list ends on an empty page

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.listPetOffsets()
}
```

### `listPetPageNumbers`

`GET /pet/pages`

Lists pets one numbered page at a time; the list ends on an empty page

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.listPetPageNumbers()
}
```

### `listPetsAfter`

`GET /pet/after`

Lists pets after the id of the last one; the has_more flag says when the list ends

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.listPetsAfter()
}
```

### `postNote`

`POST /notes`

Post a note in either JSON or XML

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.PostNoteRequest

suspend fun call(client: Client) {
    client.pet.postNote(PostNoteRequest(text = "example"))
}
```

### `postNoteXml`

`POST /notes`

Post a note in either JSON or XML

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.PostNoteRequest

suspend fun call(client: Client) {
    client.pet.postNoteXml(PostNoteRequest(text = "example"))
}
```

### `readPetAsMachine`

`GET /pet/{petId}/machine-read`

Reads a pet as a machine client

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.pet.readPetAsMachine(1L)
}
```

### `recordPetCatalogEntry`

`POST /pet/{petId}/catalog-entries`

Records a catalog entry whose model name is long enough to exceed 140 columns when fully qualified

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields

suspend fun call(client: Client) {
    client.pet.recordPetCatalogEntry(1L, PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields())
}
```

### `registerPetWebhook`

`POST /pet/{petId}/webhooks`

Registers a callback for a pet, with a uri query parameter and a required uri form field

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.RegisterPetWebhookOptions
import java.net.URI

suspend fun call(client: Client) {
    client.pet.registerPetWebhook(1L, options = RegisterPetWebhookOptions(callbackUri = URI.create("https://example.com"), url = URI.create("https://example.com")))
}
```

### `schedulePetReminder`

`POST /pet/{petId}/reminder`

Schedule a reminder for a pet

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.SchedulePetReminderOptions

suspend fun call(client: Client) {
    client.pet.schedulePetReminder(1L, options = SchedulePetReminderOptions(channel = "example"))
}
```

### `searchPetsByOwner`

`GET /pet/search`

Searches pets by owner; a required query sits beside optional array filters, and the list is paged

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.SearchPetsByOwnerOptions

suspend fun call(client: Client) {
    client.pet.searchPetsByOwner(options = SearchPetsByOwnerOptions(owner = "Ada"))
}
```

### `setPetAvatar`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.SetPetAvatarRequest
import java.util.Base64

suspend fun call(client: Client) {
    client.pet.setPetAvatar(1L, SetPetAvatarRequest(data = Base64.getDecoder().decode("ZXhhbXBsZQ=="), mimeType = "image/jpeg"))
}
```

### `setPetAvatarJpeg`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```kotlin file
import com.example.petstore.Client
import com.example.petstore.BodySource

suspend fun call(client: Client, body: BodySource) {
    client.pet.setPetAvatarJpeg(1L, body)
}
```

### `setPetAvatarPng`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```kotlin file
import com.example.petstore.Client
import com.example.petstore.BodySource

suspend fun call(client: Client, body: BodySource) {
    client.pet.setPetAvatarPng(1L, body)
}
```

### `setPetAvatarThumbnail`

`PUT /pet/{petId}/avatar/thumbnail`

Set the pet's avatar thumbnail as base64

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.SetPetAvatarThumbnailRequest
import java.util.Base64

suspend fun call(client: Client) {
    client.pet.setPetAvatarThumbnail(1L, SetPetAvatarThumbnailRequest.fromByteArray(Base64.getDecoder().decode("ZXhhbXBsZQ==")))
}
```

### `setPetPreferences`

`POST /pet/{petId}/preferences`

Update a pet's notification preferences

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.SetPetPreferencesOptions

suspend fun call(client: Client) {
    client.pet.setPetPreferences(1L, options = SetPetPreferencesOptions(nickname = "example"))
}
```

### `updatePet`

`PUT /pet/{petId}`

Update an existing pet

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.Pet

suspend fun call(client: Client) {
    client.pet.updatePet(1L, Pet(name = "doggie", photoUrls = setOf("example")))
}
```

### `updatePetProfile`

`PATCH /pet/{petId}/profile`

Update a part of a pet's profile

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.PetProfileUpdate
import kotlin.uuid.ExperimentalUuidApi

@OptIn(ExperimentalUuidApi::class)
suspend fun call(client: Client) {
    client.pet.updatePetProfile(1L, PetProfileUpdate())
}
```

### `uploadPetCertificate`

`POST /pet/{petId}/certificate`

Upload the pet's adoption certificate

```kotlin file
import com.example.petstore.Client
import com.example.petstore.BodySource
import com.example.petstore.api.options.UploadPetCertificateOptions

suspend fun call(client: Client, _file: BodySource) {
    client.pet.uploadPetCertificate(1L, options = UploadPetCertificateOptions(_file = _file))
}
```

### `uploadPetDocument`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```kotlin file
import com.example.petstore.Client
import com.example.petstore.BodySource
import com.example.petstore.api.options.UploadPetDocumentOptions

suspend fun call(client: Client, _file: BodySource) {
    client.pet.uploadPetDocument(1L, options = UploadPetDocumentOptions(_file = _file))
}
```

### `uploadPetDocumentOctet`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```kotlin file
import com.example.petstore.Client
import com.example.petstore.BodySource

suspend fun call(client: Client, body: BodySource) {
    client.pet.uploadPetDocumentOctet(1L, body)
}
```

### `uploadPetScan`

`PUT /pet/{petId}/scan`

Upload a scan of the pet's paperwork

```kotlin file
import com.example.petstore.Client
import com.example.petstore.BodySource

suspend fun call(client: Client, body: BodySource) {
    client.pet.uploadPetScan(1L, body).use { stream ->
        println(stream.statusCode)
    }
}
```

## `client.problems`

### `getFallback`

`GET /fallbacks/{fallbackId}`

Read a fallback, declaring a default response

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.problems.getFallback("example")
}
```

### `getMember`

`GET /members/{memberId}`

Read a member, declaring a 404 with a different schema

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.problems.getMember("example")
}
```

### `getProject`

`GET /projects/{projectId}`

Read a project, declaring a 404 with its own schema

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.problems.getProject("example")
}
```

### `getRange`

`GET /ranges/{rangeId}`

Read a range, declaring one schema for every 4XX status

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.problems.getRange("example")
}
```

### `getUpstream`

`GET /upstreams/{upstreamId}`

Read an upstream, declaring one schema for every 5XX status

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.problems.getUpstream("example")
}
```

### `takeLock`

`PUT /locks/{lockId}`

Take a lock, declaring one schema under two statuses

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.problems.takeLock("example")
}
```

## `client.store`

### `auditShelves`

`GET /store/shelf-audit`

Audit the shelves, answering with the slots or with a task that was accepted

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.auditShelves()
}
```

### `auditr153`

`GET /store/tickets/audits`

Checks the ticket audit log

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.auditr153()
}
```

### `countShelves`

`GET /store/shelf-count`

Count the shelves, answering with the counts or with a task that was accepted

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.countShelves()
}
```

### `createAccount`

`POST /store/account`

Create an account

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.Account

suspend fun call(client: Client) {
    client.store.createAccount(Account(username = "example"))
}
```

### `deleteOrder`

`DELETE /store/order/{orderId}`

Delete purchase order by ID

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.deleteOrder(1L)
}
```

### `exportOrderLinesStream`

`GET /store/orders/lines`

Exports every order as JSON Lines, with an item schema beside the array schema

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.exportOrderLinesStream().use { feed ->
        feed.items().collect { println(it) }
    }
}
```

### `exportOrderPartsStream`

`GET /store/orders/parts`

Exports every order as a multipart/mixed body, one order per part

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.exportOrderPartsStream().use { feed ->
        feed.items().collect { println(it) }
    }
}
```

### `exportOrdersStream`

`GET /store/orders/export`

Exports every order as JSON Lines

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.exportOrdersStream().use { feed ->
        feed.items().collect { println(it) }
    }
}
```

### `exportOrdersSequenceStream`

`GET /store/orders/sequence`

Exports every order as a JSON text sequence

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.exportOrdersSequenceStream().use { feed ->
        feed.items().collect { println(it) }
    }
}
```

### `exportShelves`

`GET /store/shelf-export`

Export the shelves, answering with the file or with the receipt of an export that was accepted

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.exportShelves()
}
```

### `followOrders`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.followOrders()
}
```

### `followOrdersStream`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.followOrdersStream().use { feed ->
        feed.events().collect { println(it) }
    }
}
```

### `getAuditTrail`

`GET /store/audit`

Read the audit trail, which needs a bearer token and an API key together

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getAuditTrail()
}
```

### `getBySwatch`

`GET /store/by-swatch/{pathSwatch}`

Echoes a swatch supplied via path, query and header parameters.

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.Swatch

suspend fun call(client: Client) {
    client.store.getBySwatch(Swatch.RED)
}
```

### `getDefaults`

`GET /store/defaults`

Returns a model exercising schema defaults on deserialize.

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getDefaults()
}
```

### `getDepartment`

`GET /store/department`

Returns a department (mutual-recursion codegen fixture).

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getDepartment()
}
```

### `getGroupedCategories`

`GET /store/grouped-categories`

Returns categories grouped into an array of string-keyed maps.

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getGroupedCategories()
}
```

### `getInventory`

`GET /store/inventory`

Returns pet inventories by status

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getInventory()
}
```

### `getLedgerEntry`

`GET /store/ledgers/{accountId}/{path}`

Read a ledger entry, whose path parameter is named like a local of the generated method

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getLedgerEntry("example", "example")
}
```

### `getMatrix`

`GET /store/matrix`

Returns a matrix as an array of integer arrays.

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getMatrix()
}
```

### `getMemo`

`GET /store/memos/{memoId}`

Reads a memo from the server its path declares

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getMemo("m1")
}
```

### `getNativeAmount`

`GET /store/native-values/amount`

Reads one exact decimal as the whole response body.

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getNativeAmount()
}
```

### `getNativeValues`

`GET /store/native-values`

Reads values of the formats the SDKs type natively.

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getNativeValues()
}
```

### `getOrderById`

`GET /store/order/{orderId}`

Find purchase order by ID

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getOrderById(1L)
}
```

### `getOrderByTrackingId`

`GET /store/order/by-tracking/{trackingId}`

Find purchase order by tracking id

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.GetOrderByTrackingIdOptions
import java.time.OffsetDateTime
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
suspend fun call(client: Client) {
    client.store.getOrderByTrackingId(Uuid.parse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), options = GetOrderByTrackingIdOptions(sessionId = Uuid.parse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), since = OffsetDateTime.parse("2026-01-31T12:30:45Z")))
}
```

### `getStockItem`

`GET /store/stock-item`

Returns a stock item exercising int-enum, non-lowercase enum and nested-container fields.

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getStockItem()
}
```

### `getSwatch`

`GET /store/swatch`

Returns a bare enum (value-type response codegen fixture).

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getSwatch()
}
```

### `getSwatchGroups`

`GET /store/swatch-groups`

Returns swatches grouped as an array of string-keyed enum maps.

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getSwatchGroups()
}
```

### `getTimestampGroups`

`GET /store/timestamp-groups`

Returns timestamps grouped as an array of string-keyed maps.

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getTimestampGroups()
}
```

### `getTree`

`GET /store/tree`

Returns a self-referential tree (recursive-type codegen fixture)

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.getTree()
}
```

### `getWorkspace`

`GET /store/workspaces/{quote}`

Reads a workspace

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.GetWorkspaceOptions
import com.example.petstore.models.GetWorkspaceWindowParameter

suspend fun call(client: Client) {
    client.store.getWorkspace("example", options = GetWorkspaceOptions(window = GetWorkspaceWindowParameter(from = "example")))
}
```

### `headMemo`

`HEAD /store/memos/{memoId}/revisions`

Checks that a memo exists with a HEAD request

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.headMemo("m1")
}
```

### `listNativeAmounts`

`GET /store/native-values/amounts`

Reads a list of exact decimals as the whole response body.

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.listNativeAmounts()
}
```

### `lookupAccount`

`GET /store/account/lookup`

Looks an account up by a password-formatted query and header value

```kotlin file
import com.example.petstore.Client
import com.example.petstore.SecretString
import com.example.petstore.api.options.LookupAccountOptions

suspend fun call(client: Client, passphrase: SecretString) {
    client.store.lookupAccount(options = LookupAccountOptions(passphrase = passphrase))
}
```

### `optionsMemo`

`OPTIONS /store/memos/{memoId}/revisions`

Lists the methods a memo accepts with an OPTIONS request

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.optionsMemo("m1")
}
```

### `patchMemo`

`PATCH /store/memos/{memoId}/revisions`

Changes a memo with a PATCH request

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.Memo

suspend fun call(client: Client) {
    client.store.patchMemo("m1", Memo(memoId = "example"))
}
```

### `placeOrder`

`POST /store/order`

Place an order for a pet

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.placeOrder()
}
```

### `planShelves`

`POST /store/shelf-plan`

Plan the shelves

```kotlin file
import com.example.petstore.Client
import com.example.petstore.api.options.PlanShelvesOptions
import com.example.petstore.models.ShelfSlot

suspend fun call(client: Client) {
    client.store.planShelves(options = PlanShelvesOptions(slots = mapOf("key" to ShelfSlot())))
}
```

### `reserveStock`

`POST /store/reservation`

Reserve stock, answering with the existing or a new reservation

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.reserveStock()
}
```

### `searchStore`

`GET /store/search`

Searches the store; exercises content-encoded, Set and time-of-day parameters.

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.searchStore()
}
```

### `submitAllowance`

`POST /store/allowance`

Submit an allowance whose schema uses every validation keyword

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.Allowance

suspend fun call(client: Client) {
    client.store.submitAllowance(Allowance())
}
```

### `submitTicket`

`POST /store/tickets`

Submits a support ticket

```kotlin file
import com.example.petstore.Client
import com.example.petstore.models.SubmitTicket

suspend fun call(client: Client) {
    client.store.submitTicket(SubmitTicket(subject = "Broken latch"))
}
```

### `submitTicket_0`

`POST /store/tickets/resubmissions`

Submits the last ticket again

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.submitTicket_0()
}
```

### `ticketsSettings`

`GET /store/tickets/settings/{ticketCode}`

Reads the settings of a ticket

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client, ticketCode: String) {
    client.store.ticketsSettings(ticketCode)
}
```

### `traceMemo`

`TRACE /store/memos/{memoId}/revisions`

Echoes a memo request with a TRACE request

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.traceMemo("m1")
}
```

### `watchNoticesStream`

`GET /store/notices`

Streams plain text notices as server-sent events

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.watchNoticesStream().use { feed ->
        feed.events().collect { println(it) }
    }
}
```

### `watchOrderEnvelopesStream`

`GET /store/orders/envelopes`

Streams order changes as server-sent events whose data is JSON

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.watchOrderEnvelopesStream().use { feed ->
        feed.events().collect { println(it) }
    }
}
```

### `watchOrdersStream`

`GET /store/orders/events`

Streams order changes as server-sent events

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.store.watchOrdersStream().use { feed ->
        feed.events().collect { println(it) }
    }
}
```

## `client.tasks`

### `getCurrentTask`

`GET /tasks/current`

```kotlin file
import com.example.petstore.Client

suspend fun call(client: Client) {
    client.tasks.getCurrentTask()
}
```
