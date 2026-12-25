# Swagger Petstore - OpenAPI 3.0 SDK - API reference

Every operation of the API, with an example that passes what the operation requires. Each example is a function that takes the client the [README](README.md) builds. A value no example can make up, such as a file, is an argument of that function. The optional parameters and the per-call settings of an operation are described in its documentation comment.

## `client.adoptions`

### `createAdoption`

`POST /adoptions`

Create an adoption request

```swift file
import Foundation
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.adoptions.createAdoption(adoption: Adoption(id: UUID(uuidString: "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01")!, petId: 1, adoptedAt: Date(timeIntervalSince1970: 1769862645), homeVisit: true, status: AdoptionStatusEnum.pending))
}
```

### `findPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use listPetCatalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `getAdoption`

`GET /adoptions/{adoptionId}`

Fetch the decision on an adoption

```swift file
import Foundation
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.adoptions.getAdoption(adoptionId: UUID(uuidString: "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01")!)
}
```

### `uploadAdoptionContract`

`PUT /adoptions/{adoptionId}/contract`

Upload the signed adoption contract

```swift file
import Foundation
import PetstoreClient

func call(client: Client, body: BodySource) async throws {
    try await client.adoptions.uploadAdoptionContract(adoptionId: UUID(uuidString: "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01")!, body: body)
}
```

## `client.documents`

### `searchDocuments`

`GET /search/documents`

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.documents.searchDocuments()
}
```

## `client.health`

### `pingHealth`

`GET /health/ping`

Reports that the service is up, with a body that names no model

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.health.pingHealth()
}
```

### `probeHealth`

`GET /health/probe/{probe}`

Probes one component, whose path parameter is an inline union with no schema name

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.health.probeHealth(probe: ProbeHealthProbeParameter.fromString("example"))
}
```

## `client.notices`

### `acknowledgeNotice`

`POST /notices/acknowledgement`

Acknowledge a notice

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.notices.acknowledgeNotice()
}
```

### `attachNoticeImage`

`PUT /notices/attachment`

Attach an image to the notice board

```swift file
import PetstoreClient

func call(client: Client, body: BodySource) async throws {
    try await client.notices.attachNoticeImage(body: body)
}
```

## `client.pet`

### `addPet`

`POST /pet`

Add a new pet to the store

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.addPet(pet: Pet(name: "doggie", photoUrls: ["example"]))
}
```

### `addPetLabel`

`POST /pet/{petId}/label`

Add a label to a pet

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.pet.addPetLabel(petId: 1, petLabel: PetLabel(label: "vaccinated"))
}
```

### `addPetLabelForm`

`POST /pet/{petId}/label`

Add a label to a pet

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.pet.addPetLabelForm(petId: 1, options: AddPetLabelFormOptions(label: "vaccinated"))
}
```

### `addPetPhotos`

`POST /pet/{petId}/photos`

Add photos to the pet's gallery

```swift file
import PetstoreClient

func call(client: Client, files: [BodySource]) async throws {
    _ = try await client.pet.addPetPhotos(petId: 1, options: AddPetPhotosOptions(files: files, metadata: PhotoMetadata()))
}
```

### `addPetTreatment`

`POST /pet/{petId}/treatment`

Record a treatment for a pet

```swift file
import PetstoreClient

func call(client: Client, petTreatment: PetTreatment) async throws {
    _ = try await client.pet.addPetTreatment(petId: 1, petTreatment: petTreatment)
}
```

### `appendPetNote`

`POST /pet/{petId}/notes/append`

Appends a note to a pet, where every option is optional and the body is a form

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.pet.appendPetNote(petId: 1)
}
```

### `attachPetFiles`

`POST /pet/{petId}/attachments`

Attach files in a multipart/mixed request

```swift file
import PetstoreClient

func call(client: Client, file: BodySource) async throws {
    _ = try await client.pet.attachPetFiles(petId: 1, options: AttachPetFilesOptions(file: file))
}
```

### `attachPetImage`

`POST /pet/{petId}/images`

Upload an image whose content type the caller chooses

```swift file
import PetstoreClient

func call(client: Client, image: BodySource) async throws {
    _ = try await client.pet.attachPetImage(petId: 1, options: AttachPetImageOptions(image: image))
}
```

### `createAdoption`

`POST /adoptions`

Create an adoption request

```swift file
import Foundation
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.createAdoption(adoption: Adoption(id: UUID(uuidString: "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01")!, petId: 1, adoptedAt: Date(timeIntervalSince1970: 1769862645), homeVisit: true, status: AdoptionStatusEnum.pending))
}
```

### `deletePet`

`DELETE /pet/{petId}`

Deletes a pet

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.pet.deletePet(petId: 1)
}
```

### `downloadPetDocument`

`GET /pet/{petId}/documents/{documentId}`

Download a vet document

```swift file
import PetstoreClient

func call(client: Client) async throws {
    let stream = try await client.pet.downloadPetDocument(petId: 1, documentId: 1)
    defer { stream.close() }
    print(stream.statusCode)
}
```

### `findPetsBornOn`

`GET /pet/born-on/{bornOn}`

List pets born on a given date

```swift file
import Foundation
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.findPetsBornOn(bornOn: DateComponents(year: 2026, month: 1, day: 31))
}
```

### `findPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use listPetCatalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `getExternalPetInfo`

`GET /pet/{petId}/external`

Get external pet info

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.getExternalPetInfo(petId: 1)
}
```

### `getMultiServerPetInfo`

`GET /pet/{petId}/multi`

Get multi-server pet info

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.getMultiServerPetInfo(petId: 1)
}
```

### `getPetAvatar`

`GET /pet/{petId}/avatar`

Get the pet's profile photo

```swift file
import PetstoreClient

func call(client: Client) async throws {
    let stream = try await client.pet.getPetAvatar(petId: 1)
    defer { stream.close() }
    print(stream.statusCode)
}
```

### `getPetAvatarThumbnail`

`GET /pet/{petId}/avatar/thumbnail`

Get the pet's avatar thumbnail as base64

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.getPetAvatarThumbnail(petId: 1)
}
```

### `getPetById`

`GET /pet/{petId}`

Find pet by ID

Deprecated: This operation is deprecated.

### `getPetByName`

`GET /pet/byName/{name}`

Look up a pet by name (simple string path param + required query)

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.getPetByName(name: "example", options: GetPetByNameOptions(category: "example", xCorrelationId: "example"))
}
```

### `getPetByNote`

`GET /pet/byNote`

Look up a pet by note (required query parameters whose value may be null)

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.getPetByNote(options: GetPetByNoteOptions(note: "example", rank: 1))
}
```

### `getPetPassport`

`GET /pet/{petId}/passport`

Get the pet's passport

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.getPetPassport(petId: 1)
}
```

### `getPetPhoto`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```swift file
import PetstoreClient

func call(client: Client) async throws {
    let stream = try await client.pet.getPetPhoto(petId: 1, photoId: 1)
    defer { stream.close() }
    print(stream.statusCode)
}
```

### `getPetPhotoJpeg`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```swift file
import PetstoreClient

func call(client: Client) async throws {
    let stream = try await client.pet.getPetPhotoJpeg(petId: 1, photoId: 1)
    defer { stream.close() }
    print(stream.statusCode)
}
```

### `getPetPhotoPng`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```swift file
import PetstoreClient

func call(client: Client) async throws {
    let stream = try await client.pet.getPetPhotoPng(petId: 1, photoId: 1)
    defer { stream.close() }
    print(stream.statusCode)
}
```

### `getPetSummary`

`GET /pet/{petId}/summary/{asOf}`

Get a <plain> "text" summary & it's short

```swift file
import Foundation
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.getPetSummary(petId: 1, asOf: DateComponents(year: 2026, month: 1, day: 31), options: GetPetSummaryOptions(session: "example"))
}
```

### `getPetTag`

`GET /pet/{petId}/tag/{tagName}`

Get a tag for a pet

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.getPetTag(petId: 1, tagName: "example")
}
```

### `getStagingPetInfo`

`GET /pet/{petId}/staging`

Get staging pet info

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.getStagingPetInfo(petId: 1)
}
```

### `listPetArchive`

`GET /pet/archive`

Lists archived pets; it looks paged, and the generator option says it is not

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.listPetArchive()
}
```

### `listPetCatalog`

`GET /pet/catalog`

Lists the pet catalog one page at a time with a next-cursor token

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.listPetCatalog()
}
```

### `listPetEvents`

`GET /pet/events`

Lists pet events; only the generator option says it is paged

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.listPetEvents()
}
```

### `listPetFeed`

`GET /pet/feed`

Lists the pet feed one page at a time with a Link header

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.listPetFeed()
}
```

### `listPetMatches`

`GET /pet/matches`

Finds pets and their owners; two lists make it ambiguous, so it is not paged

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.listPetMatches()
}
```

### `listPetNextUrl`

`GET /pet/next`

Lists pets with the URL of the next page in the body

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.listPetNextUrl()
}
```

### `listPetNotes`

`GET /pet/notes`

Lists pet notes; the names are not a known cursor, a vendor hint says it is paged

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.listPetNotes()
}
```

### `listPetOffsets`

`GET /pet/offsets`

Lists pets by offset and limit; the list ends on an empty page

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.listPetOffsets()
}
```

### `listPetPageNumbers`

`GET /pet/pages`

Lists pets one numbered page at a time; the list ends on an empty page

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.listPetPageNumbers()
}
```

### `listPetsAfter`

`GET /pet/after`

Lists pets after the id of the last one; the has_more flag says when the list ends

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.listPetsAfter()
}
```

### `postNote`

`POST /notes`

Post a note in either JSON or XML

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.pet.postNote(postNoteRequest: PostNoteRequest(text: "example"))
}
```

### `postNoteXml`

`POST /notes`

Post a note in either JSON or XML

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.pet.postNoteXml(postNoteRequest: PostNoteRequest(text: "example"))
}
```

### `readPetAsMachine`

`GET /pet/{petId}/machine-read`

Reads a pet as a machine client

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.readPetAsMachine(petId: 1)
}
```

### `recordPetCatalogEntry`

`POST /pet/{petId}/catalog-entries`

Records a catalog entry whose model name is long enough to exceed 140 columns when fully qualified

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.pet.recordPetCatalogEntry(petId: 1, petStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields: PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields())
}
```

### `registerPetWebhook`

`POST /pet/{petId}/webhooks`

Registers a callback for a pet, with a uri query parameter and a required uri form field

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.pet.registerPetWebhook(petId: 1, options: RegisterPetWebhookOptions(callbackUri: "https://example.com", url: "https://example.com"))
}
```

### `schedulePetReminder`

`POST /pet/{petId}/reminder`

Schedule a reminder for a pet

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.pet.schedulePetReminder(petId: 1, options: SchedulePetReminderOptions(channel: "example"))
}
```

### `searchPetsByOwner`

`GET /pet/search`

Searches pets by owner; a required query sits beside optional array filters, and the list is paged

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.searchPetsByOwner(options: SearchPetsByOwnerOptions(owner: "Ada"))
}
```

### `setPetAvatar`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```swift file
import Foundation
import PetstoreClient

func call(client: Client) async throws {
    try await client.pet.setPetAvatar(petId: 1, setPetAvatarRequest: SetPetAvatarRequest(data: Data([101, 120, 97, 109, 112, 108, 101]), mimeType: "image/jpeg"))
}
```

### `setPetAvatarJpeg`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```swift file
import PetstoreClient

func call(client: Client, body: BodySource) async throws {
    try await client.pet.setPetAvatarJpeg(petId: 1, body: body)
}
```

### `setPetAvatarPng`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```swift file
import PetstoreClient

func call(client: Client, body: BodySource) async throws {
    try await client.pet.setPetAvatarPng(petId: 1, body: body)
}
```

### `setPetAvatarThumbnail`

`PUT /pet/{petId}/avatar/thumbnail`

Set the pet's avatar thumbnail as base64

```swift file
import PetstoreClient

func call(client: Client, setPetAvatarThumbnailRequest: SetPetAvatarThumbnailRequest) async throws {
    try await client.pet.setPetAvatarThumbnail(petId: 1, setPetAvatarThumbnailRequest: setPetAvatarThumbnailRequest)
}
```

### `setPetPreferences`

`POST /pet/{petId}/preferences`

Update a pet's notification preferences

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.setPetPreferences(petId: 1, options: SetPetPreferencesOptions(nickname: "example"))
}
```

### `updatePet`

`PUT /pet/{petId}`

Update an existing pet

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.pet.updatePet(petId: 1, pet: Pet(name: "doggie", photoUrls: ["example"]))
}
```

### `updatePetProfile`

`PATCH /pet/{petId}/profile`

Update a part of a pet's profile

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.pet.updatePetProfile(petId: 1, petProfileUpdate: PetProfileUpdate())
}
```

### `uploadPetCertificate`

`POST /pet/{petId}/certificate`

Upload the pet's adoption certificate

```swift file
import PetstoreClient

func call(client: Client, file: BodySource) async throws {
    _ = try await client.pet.uploadPetCertificate(petId: 1, options: UploadPetCertificateOptions(file: file))
}
```

### `uploadPetDocument`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```swift file
import PetstoreClient

func call(client: Client, file: BodySource) async throws {
    _ = try await client.pet.uploadPetDocument(petId: 1, options: UploadPetDocumentOptions(file: file))
}
```

### `uploadPetDocumentOctet`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```swift file
import PetstoreClient

func call(client: Client, body: BodySource) async throws {
    _ = try await client.pet.uploadPetDocumentOctet(petId: 1, body: body)
}
```

### `uploadPetScan`

`PUT /pet/{petId}/scan`

Upload a scan of the pet's paperwork

```swift file
import PetstoreClient

func call(client: Client, body: BodySource) async throws {
    let stream = try await client.pet.uploadPetScan(petId: 1, body: body)
    defer { stream.close() }
    print(stream.statusCode)
}
```

## `client.problems`

### `getFallback`

`GET /fallbacks/{fallbackId}`

Read a fallback, declaring a default response

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.problems.getFallback(fallbackId: "example")
}
```

### `getMember`

`GET /members/{memberId}`

Read a member, declaring a 404 with a different schema

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.problems.getMember(memberId: "example")
}
```

### `getProject`

`GET /projects/{projectId}`

Read a project, declaring a 404 with its own schema

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.problems.getProject(projectId: "example")
}
```

### `getRange`

`GET /ranges/{rangeId}`

Read a range, declaring one schema for every 4XX status

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.problems.getRange(rangeId: "example")
}
```

### `getUpstream`

`GET /upstreams/{upstreamId}`

Read an upstream, declaring one schema for every 5XX status

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.problems.getUpstream(upstreamId: "example")
}
```

### `takeLock`

`PUT /locks/{lockId}`

Take a lock, declaring one schema under two statuses

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.problems.takeLock(lockId: "example")
}
```

## `client.store`

### `auditShelves`

`GET /store/shelf-audit`

Audit the shelves, answering with the slots or with a task that was accepted

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.auditShelves()
}
```

### `auditr153`

`GET /store/tickets/audits`

Checks the ticket audit log

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.store.auditr153()
}
```

### `countShelves`

`GET /store/shelf-count`

Count the shelves, answering with the counts or with a task that was accepted

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.countShelves()
}
```

### `createAccount`

`POST /store/account`

Create an account

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.createAccount(account: Account(username: "example"))
}
```

### `deleteOrder`

`DELETE /store/order/{orderId}`

Delete purchase order by ID

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.store.deleteOrder(orderId: 1)
}
```

### `exportOrderLinesStream`

`GET /store/orders/lines`

Exports every order as JSON Lines, with an item schema beside the array schema

```swift file
import PetstoreClient

func call(client: Client) async throws {
    let feed = try await client.store.exportOrderLinesStream()
    defer { feed.close() }
    for try await item in feed {
        print(item)
    }
}
```

### `exportOrderPartsStream`

`GET /store/orders/parts`

Exports every order as a multipart/mixed body, one order per part

```swift file
import PetstoreClient

func call(client: Client) async throws {
    let feed = try await client.store.exportOrderPartsStream()
    defer { feed.close() }
    for try await item in feed {
        print(item)
    }
}
```

### `exportOrdersStream`

`GET /store/orders/export`

Exports every order as JSON Lines

```swift file
import PetstoreClient

func call(client: Client) async throws {
    let feed = try await client.store.exportOrdersStream()
    defer { feed.close() }
    for try await item in feed {
        print(item)
    }
}
```

### `exportOrdersSequenceStream`

`GET /store/orders/sequence`

Exports every order as a JSON text sequence

```swift file
import PetstoreClient

func call(client: Client) async throws {
    let feed = try await client.store.exportOrdersSequenceStream()
    defer { feed.close() }
    for try await item in feed {
        print(item)
    }
}
```

### `exportShelves`

`GET /store/shelf-export`

Export the shelves, answering with the file or with the receipt of an export that was accepted

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.exportShelves()
}
```

### `followOrders`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.followOrders()
}
```

### `followOrdersStream`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```swift file
import PetstoreClient

func call(client: Client) async throws {
    let feed = try await client.store.followOrdersStream()
    defer { feed.close() }
    for try await item in feed {
        print(item)
    }
}
```

### `getAuditTrail`

`GET /store/audit`

Read the audit trail, which needs a bearer token and an API key together

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getAuditTrail()
}
```

### `getBySwatch`

`GET /store/by-swatch/{pathSwatch}`

Echoes a swatch supplied via path, query and header parameters.

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getBySwatch(pathSwatch: Swatch.red)
}
```

### `getDefaults`

`GET /store/defaults`

Returns a model exercising schema defaults on deserialize.

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getDefaults()
}
```

### `getDepartment`

`GET /store/department`

Returns a department (mutual-recursion codegen fixture).

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getDepartment()
}
```

### `getGroupedCategories`

`GET /store/grouped-categories`

Returns categories grouped into an array of string-keyed maps.

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getGroupedCategories()
}
```

### `getInventory`

`GET /store/inventory`

Returns pet inventories by status

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getInventory()
}
```

### `getLedgerEntry`

`GET /store/ledgers/{accountId}/{path}`

Read a ledger entry, whose path parameter is named like a local of the generated method

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getLedgerEntry(accountId: "example", pathParam: "example")
}
```

### `getMatrix`

`GET /store/matrix`

Returns a matrix as an array of integer arrays.

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getMatrix()
}
```

### `getMemo`

`GET /store/memos/{memoId}`

Reads a memo from the server its path declares

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getMemo(memoId: "m1")
}
```

### `getNativeAmount`

`GET /store/native-values/amount`

Reads one exact decimal as the whole response body.

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getNativeAmount()
}
```

### `getNativeValues`

`GET /store/native-values`

Reads values of the formats the SDKs type natively.

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getNativeValues()
}
```

### `getOrderById`

`GET /store/order/{orderId}`

Find purchase order by ID

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getOrderById(orderId: 1)
}
```

### `getOrderByTrackingId`

`GET /store/order/by-tracking/{trackingId}`

Find purchase order by tracking id

```swift file
import Foundation
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getOrderByTrackingId(trackingId: UUID(uuidString: "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01")!, options: GetOrderByTrackingIdOptions(sessionId: UUID(uuidString: "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01")!, since: Date(timeIntervalSince1970: 1769862645)))
}
```

### `getStockItem`

`GET /store/stock-item`

Returns a stock item exercising int-enum, non-lowercase enum and nested-container fields.

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getStockItem()
}
```

### `getSwatch`

`GET /store/swatch`

Returns a bare enum (value-type response codegen fixture).

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getSwatch()
}
```

### `getSwatchGroups`

`GET /store/swatch-groups`

Returns swatches grouped as an array of string-keyed enum maps.

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getSwatchGroups()
}
```

### `getTimestampGroups`

`GET /store/timestamp-groups`

Returns timestamps grouped as an array of string-keyed maps.

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getTimestampGroups()
}
```

### `getTree`

`GET /store/tree`

Returns a self-referential tree (recursive-type codegen fixture)

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getTree()
}
```

### `getWorkspace`

`GET /store/workspaces/{quote}`

Reads a workspace

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.getWorkspace(quote: "example", options: GetWorkspaceOptions(window: GetWorkspaceWindowParameter(from: "example")))
}
```

### `headMemo`

`HEAD /store/memos/{memoId}/revisions`

Checks that a memo exists with a HEAD request

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.store.headMemo(memoId: "m1")
}
```

### `listNativeAmounts`

`GET /store/native-values/amounts`

Reads a list of exact decimals as the whole response body.

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.listNativeAmounts()
}
```

### `lookupAccount`

`GET /store/account/lookup`

Looks an account up by a password-formatted query and header value

```swift file
import PetstoreClient

func call(client: Client, passphrase: SecretString) async throws {
    _ = try await client.store.lookupAccount(options: LookupAccountOptions(passphrase: passphrase))
}
```

### `optionsMemo`

`OPTIONS /store/memos/{memoId}/revisions`

Lists the methods a memo accepts with an OPTIONS request

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.store.optionsMemo(memoId: "m1")
}
```

### `patchMemo`

`PATCH /store/memos/{memoId}/revisions`

Changes a memo with a PATCH request

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.patchMemo(memoId: "m1", memo: Memo(memoId: "example"))
}
```

### `placeOrder`

`POST /store/order`

Place an order for a pet

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.placeOrder()
}
```

### `planShelves`

`POST /store/shelf-plan`

Plan the shelves

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.planShelves(options: PlanShelvesOptions(slots: ["key": ShelfSlot()]))
}
```

### `reserveStock`

`POST /store/reservation`

Reserve stock, answering with the existing or a new reservation

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.reserveStock()
}
```

### `searchStore`

`GET /store/search`

Searches the store; exercises content-encoded, Set and time-of-day parameters.

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.searchStore()
}
```

### `submitAllowance`

`POST /store/allowance`

Submit an allowance whose schema uses every validation keyword

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.store.submitAllowance(allowance: Allowance())
}
```

### `submitTicket`

`POST /store/tickets`

Submits a support ticket

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.store.submitTicket(submitTicket: SubmitTicket(subject: "Broken latch"))
}
```

### `submitTicket_0`

`POST /store/tickets/resubmissions`

Submits the last ticket again

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.store.submitTicket_0()
}
```

### `ticketsSettings`

`GET /store/tickets/settings/{ticketCode}`

Reads the settings of a ticket

```swift file
import PetstoreClient

func call(client: Client, ticketCode: String) async throws {
    _ = try await client.store.ticketsSettings(ticketCode: ticketCode)
}
```

### `traceMemo`

`TRACE /store/memos/{memoId}/revisions`

Echoes a memo request with a TRACE request

```swift file
import PetstoreClient

func call(client: Client) async throws {
    try await client.store.traceMemo(memoId: "m1")
}
```

### `watchNoticesStream`

`GET /store/notices`

Streams plain text notices as server-sent events

```swift file
import PetstoreClient

func call(client: Client) async throws {
    let feed = try await client.store.watchNoticesStream()
    defer { feed.close() }
    for try await item in feed {
        print(item)
    }
}
```

### `watchOrderEnvelopesStream`

`GET /store/orders/envelopes`

Streams order changes as server-sent events whose data is JSON

```swift file
import PetstoreClient

func call(client: Client) async throws {
    let feed = try await client.store.watchOrderEnvelopesStream()
    defer { feed.close() }
    for try await item in feed {
        print(item)
    }
}
```

### `watchOrdersStream`

`GET /store/orders/events`

Streams order changes as server-sent events

```swift file
import PetstoreClient

func call(client: Client) async throws {
    let feed = try await client.store.watchOrdersStream()
    defer { feed.close() }
    for try await item in feed {
        print(item)
    }
}
```

## `client.tasks`

### `getCurrentTask`

`GET /tasks/current`

```swift file
import PetstoreClient

func call(client: Client) async throws {
    _ = try await client.tasks.getCurrentTask()
}
```
