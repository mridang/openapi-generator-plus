# Swagger Petstore - OpenAPI 3.0 SDK - API reference

Every operation of the API, with an example that passes what the operation requires. Each example is a function that takes the client the [README](README.md) builds. A value no example can make up, such as a file, is an argument of that function. The optional parameters and the per-call settings of an operation are described in its documentation comment.

## `client.adoptions`

### `createAdoption`

`POST /adoptions`

Create an adoption request

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\Adoption;
use PetstoreClient\Models\AdoptionStatusEnum;

function call(Client $client): void
{
    $client->adoptions->createAdoption(new Adoption(id: \Symfony\Component\Uid\Uuid::fromString('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), petId: 1, adoptedAt: new \DateTime('2026-01-31T12:30:45Z'), homeVisit: true, status: AdoptionStatusEnum::PENDING));
}
```

### `findPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use listPetCatalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `getAdoption`

`GET /adoptions/{adoptionId}`

Fetch the decision on an adoption

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->adoptions->getAdoption(\Symfony\Component\Uid\Uuid::fromString('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'));
}
```

### `uploadAdoptionContract`

`PUT /adoptions/{adoptionId}/contract`

Upload the signed adoption contract

```php file
use PetstoreClient\Client;
use PetstoreClient\BodySource;

function call(Client $client, BodySource $body): void
{
    $client->adoptions->uploadAdoptionContract(\Symfony\Component\Uid\Uuid::fromString('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), $body);
}
```

## `client.documents`

### `searchDocuments`

`GET /search/documents`

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->documents->searchDocuments();
}
```

## `client.health`

### `pingHealth`

`GET /health/ping`

Reports that the service is up, with a body that names no model

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->health->pingHealth();
}
```

### `probeHealth`

`GET /health/probe/{probe}`

Probes one component, whose path parameter is an inline union with no schema name

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\ProbeHealthProbeParameter;

function call(Client $client): void
{
    $client->health->probeHealth(new ProbeHealthProbeParameter(['example']));
}
```

## `client.notices`

### `acknowledgeNotice`

`POST /notices/acknowledgement`

Acknowledge a notice

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->notices->acknowledgeNotice();
}
```

### `attachNoticeImage`

`PUT /notices/attachment`

Attach an image to the notice board

```php file
use PetstoreClient\Client;
use PetstoreClient\BodySource;

function call(Client $client, BodySource $body): void
{
    $client->notices->attachNoticeImage($body);
}
```

## `client.pet`

### `addPet`

`POST /pet`

Add a new pet to the store

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\Pet;

function call(Client $client): void
{
    $client->pet->addPet(new Pet(name: 'doggie', photoUrls: new \Ds\Set(['example'])));
}
```

### `addPetLabel`

`POST /pet/{petId}/label`

Add a label to a pet

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\PetLabel;

function call(Client $client): void
{
    $client->pet->addPetLabel(1, new PetLabel(label: 'vaccinated'));
}
```

### `addPetLabelForm`

`POST /pet/{petId}/label`

Add a label to a pet

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\AddPetLabelFormOptions;

function call(Client $client): void
{
    $client->pet->addPetLabelForm(1, options: new AddPetLabelFormOptions(label: 'vaccinated'));
}
```

### `addPetPhotos`

`POST /pet/{petId}/photos`

Add photos to the pet's gallery

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\AddPetPhotosOptions;
use PetstoreClient\BodySource;
use PetstoreClient\Models\PhotoMetadata;

function call(Client $client, BodySource $files): void
{
    $client->pet->addPetPhotos(1, options: new AddPetPhotosOptions(files: [$files], metadata: new PhotoMetadata()));
}
```

### `addPetTreatment`

`POST /pet/{petId}/treatment`

Record a treatment for a pet

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\PetTreatment;

function call(Client $client, PetTreatment $petTreatment): void
{
    $client->pet->addPetTreatment(1, $petTreatment);
}
```

### `appendPetNote`

`POST /pet/{petId}/notes/append`

Appends a note to a pet, where every option is optional and the body is a form

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->appendPetNote(1);
}
```

### `attachPetFiles`

`POST /pet/{petId}/attachments`

Attach files in a multipart/mixed request

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\AttachPetFilesOptions;
use PetstoreClient\BodySource;

function call(Client $client, BodySource $file): void
{
    $client->pet->attachPetFiles(1, options: new AttachPetFilesOptions(file: $file));
}
```

### `attachPetImage`

`POST /pet/{petId}/images`

Upload an image whose content type the caller chooses

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\AttachPetImageOptions;
use PetstoreClient\BodySource;

function call(Client $client, BodySource $image): void
{
    $client->pet->attachPetImage(1, options: new AttachPetImageOptions(image: $image));
}
```

### `createAdoption`

`POST /adoptions`

Create an adoption request

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\Adoption;
use PetstoreClient\Models\AdoptionStatusEnum;

function call(Client $client): void
{
    $client->pet->createAdoption(new Adoption(id: \Symfony\Component\Uid\Uuid::fromString('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), petId: 1, adoptedAt: new \DateTime('2026-01-31T12:30:45Z'), homeVisit: true, status: AdoptionStatusEnum::PENDING));
}
```

### `deletePet`

`DELETE /pet/{petId}`

Deletes a pet

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->deletePet(1);
}
```

### `downloadPetDocument`

`GET /pet/{petId}/documents/{documentId}`

Download a vet document

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $stream = $client->pet->downloadPetDocument(1, 1);
    echo $stream->statusCode . "\n";
    $stream->close();
}
```

### `findPetsBornOn`

`GET /pet/born-on/{bornOn}`

List pets born on a given date

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->findPetsBornOn(new \DateTime('2026-01-31T00:00:00+00:00'));
}
```

### `findPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use listPetCatalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `getExternalPetInfo`

`GET /pet/{petId}/external`

Get external pet info

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->getExternalPetInfo(1);
}
```

### `getMultiServerPetInfo`

`GET /pet/{petId}/multi`

Get multi-server pet info

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->getMultiServerPetInfo(1);
}
```

### `getPetAvatar`

`GET /pet/{petId}/avatar`

Get the pet's profile photo

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $stream = $client->pet->getPetAvatar(1);
    echo $stream->statusCode . "\n";
    $stream->close();
}
```

### `getPetAvatarThumbnail`

`GET /pet/{petId}/avatar/thumbnail`

Get the pet's avatar thumbnail as base64

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->getPetAvatarThumbnail(1);
}
```

### `getPetById`

`GET /pet/{petId}`

Find pet by ID

Deprecated: This operation is deprecated.

### `getPetByName`

`GET /pet/byName/{name}`

Look up a pet by name (simple string path param + required query)

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\GetPetByNameOptions;

function call(Client $client): void
{
    $client->pet->getPetByName('example', options: new GetPetByNameOptions(category: 'example', xCorrelationId: 'example'));
}
```

### `getPetByNote`

`GET /pet/byNote`

Look up a pet by note (required query parameters whose value may be null)

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\GetPetByNoteOptions;

function call(Client $client): void
{
    $client->pet->getPetByNote(options: new GetPetByNoteOptions(note: 'example', rank: 1));
}
```

### `getPetPassport`

`GET /pet/{petId}/passport`

Get the pet's passport

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->getPetPassport(1);
}
```

### `getPetPhoto`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $stream = $client->pet->getPetPhoto(1, 1);
    echo $stream->statusCode . "\n";
    $stream->close();
}
```

### `getPetPhotoJpeg`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $stream = $client->pet->getPetPhotoJpeg(1, 1);
    echo $stream->statusCode . "\n";
    $stream->close();
}
```

### `getPetPhotoPng`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $stream = $client->pet->getPetPhotoPng(1, 1);
    echo $stream->statusCode . "\n";
    $stream->close();
}
```

### `getPetSummary`

`GET /pet/{petId}/summary/{asOf}`

Get a <plain> "text" summary & it's short

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\GetPetSummaryOptions;

function call(Client $client): void
{
    $client->pet->getPetSummary(1, new \DateTime('2026-01-31T00:00:00+00:00'), options: new GetPetSummaryOptions(session: 'example'));
}
```

### `getPetTag`

`GET /pet/{petId}/tag/{tagName}`

Get a tag for a pet

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->getPetTag(1, 'example');
}
```

### `getStagingPetInfo`

`GET /pet/{petId}/staging`

Get staging pet info

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->getStagingPetInfo(1);
}
```

### `listPetArchive`

`GET /pet/archive`

Lists archived pets; it looks paged, and the generator option says it is not

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->listPetArchive();
}
```

### `listPetCatalog`

`GET /pet/catalog`

Lists the pet catalog one page at a time with a next-cursor token

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->listPetCatalog();
}
```

### `listPetEvents`

`GET /pet/events`

Lists pet events; only the generator option says it is paged

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->listPetEvents();
}
```

### `listPetFeed`

`GET /pet/feed`

Lists the pet feed one page at a time with a Link header

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->listPetFeed();
}
```

### `listPetMatches`

`GET /pet/matches`

Finds pets and their owners; two lists make it ambiguous, so it is not paged

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->listPetMatches();
}
```

### `listPetNextUrl`

`GET /pet/next`

Lists pets with the URL of the next page in the body

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->listPetNextUrl();
}
```

### `listPetNotes`

`GET /pet/notes`

Lists pet notes; the names are not a known cursor, a vendor hint says it is paged

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->listPetNotes();
}
```

### `listPetOffsets`

`GET /pet/offsets`

Lists pets by offset and limit; the list ends on an empty page

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->listPetOffsets();
}
```

### `listPetPageNumbers`

`GET /pet/pages`

Lists pets one numbered page at a time; the list ends on an empty page

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->listPetPageNumbers();
}
```

### `listPetsAfter`

`GET /pet/after`

Lists pets after the id of the last one; the has_more flag says when the list ends

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->listPetsAfter();
}
```

### `postNote`

`POST /notes`

Post a note in either JSON or XML

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\PostNoteRequest;

function call(Client $client): void
{
    $client->pet->postNote(new PostNoteRequest(text: 'example'));
}
```

### `postNoteXml`

`POST /notes`

Post a note in either JSON or XML

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\PostNoteRequest;

function call(Client $client): void
{
    $client->pet->postNoteXml(new PostNoteRequest(text: 'example'));
}
```

### `readPetAsMachine`

`GET /pet/{petId}/machine-read`

Reads a pet as a machine client

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->pet->readPetAsMachine(1);
}
```

### `recordPetCatalogEntry`

`POST /pet/{petId}/catalog-entries`

Records a catalog entry whose model name is long enough to exceed 140 columns when fully qualified

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields;

function call(Client $client): void
{
    $client->pet->recordPetCatalogEntry(1, new PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields());
}
```

### `registerPetWebhook`

`POST /pet/{petId}/webhooks`

Registers a callback for a pet, with a uri query parameter and a required uri form field

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\RegisterPetWebhookOptions;

function call(Client $client): void
{
    $client->pet->registerPetWebhook(1, options: new RegisterPetWebhookOptions(callbackUri: 'https://example.com', url: 'https://example.com'));
}
```

### `schedulePetReminder`

`POST /pet/{petId}/reminder`

Schedule a reminder for a pet

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\SchedulePetReminderOptions;

function call(Client $client): void
{
    $client->pet->schedulePetReminder(1, options: new SchedulePetReminderOptions(channel: 'example'));
}
```

### `searchPetsByOwner`

`GET /pet/search`

Searches pets by owner; a required query sits beside optional array filters, and the list is paged

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\SearchPetsByOwnerOptions;

function call(Client $client): void
{
    $client->pet->searchPetsByOwner(options: new SearchPetsByOwnerOptions(owner: 'Ada'));
}
```

### `setPetAvatar`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\SetPetAvatarRequest;

function call(Client $client): void
{
    $client->pet->setPetAvatar(1, new SetPetAvatarRequest(data: "\x65\x78\x61\x6d\x70\x6c\x65", mimeType: 'image/jpeg'));
}
```

### `setPetAvatarJpeg`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```php file
use PetstoreClient\Client;
use PetstoreClient\BodySource;

function call(Client $client, BodySource $body): void
{
    $client->pet->setPetAvatarJpeg(1, $body);
}
```

### `setPetAvatarPng`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```php file
use PetstoreClient\Client;
use PetstoreClient\BodySource;

function call(Client $client, BodySource $body): void
{
    $client->pet->setPetAvatarPng(1, $body);
}
```

### `setPetAvatarThumbnail`

`PUT /pet/{petId}/avatar/thumbnail`

Set the pet's avatar thumbnail as base64

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\SetPetAvatarThumbnailRequest;

function call(Client $client): void
{
    $client->pet->setPetAvatarThumbnail(1, new SetPetAvatarThumbnailRequest(["\x65\x78\x61\x6d\x70\x6c\x65"]));
}
```

### `setPetPreferences`

`POST /pet/{petId}/preferences`

Update a pet's notification preferences

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\SetPetPreferencesOptions;

function call(Client $client): void
{
    $client->pet->setPetPreferences(1, options: new SetPetPreferencesOptions(nickname: 'example'));
}
```

### `updatePet`

`PUT /pet/{petId}`

Update an existing pet

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\Pet;

function call(Client $client): void
{
    $client->pet->updatePet(1, new Pet(name: 'doggie', photoUrls: new \Ds\Set(['example'])));
}
```

### `updatePetProfile`

`PATCH /pet/{petId}/profile`

Update a part of a pet's profile

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\PetProfileUpdate;

function call(Client $client): void
{
    $client->pet->updatePetProfile(1, new PetProfileUpdate());
}
```

### `uploadPetCertificate`

`POST /pet/{petId}/certificate`

Upload the pet's adoption certificate

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\UploadPetCertificateOptions;
use PetstoreClient\BodySource;

function call(Client $client, BodySource $file): void
{
    $client->pet->uploadPetCertificate(1, options: new UploadPetCertificateOptions(file: $file));
}
```

### `uploadPetDocument`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\UploadPetDocumentOptions;
use PetstoreClient\BodySource;

function call(Client $client, BodySource $file): void
{
    $client->pet->uploadPetDocument(1, options: new UploadPetDocumentOptions(file: $file));
}
```

### `uploadPetDocumentOctet`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```php file
use PetstoreClient\Client;
use PetstoreClient\BodySource;

function call(Client $client, BodySource $body): void
{
    $client->pet->uploadPetDocumentOctet(1, $body);
}
```

### `uploadPetScan`

`PUT /pet/{petId}/scan`

Upload a scan of the pet's paperwork

```php file
use PetstoreClient\Client;
use PetstoreClient\BodySource;

function call(Client $client, BodySource $body): void
{
    $stream = $client->pet->uploadPetScan(1, $body);
    echo $stream->statusCode . "\n";
    $stream->close();
}
```

## `client.problems`

### `getFallback`

`GET /fallbacks/{fallbackId}`

Read a fallback, declaring a default response

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->problems->getFallback('example');
}
```

### `getMember`

`GET /members/{memberId}`

Read a member, declaring a 404 with a different schema

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->problems->getMember('example');
}
```

### `getProject`

`GET /projects/{projectId}`

Read a project, declaring a 404 with its own schema

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->problems->getProject('example');
}
```

### `getRange`

`GET /ranges/{rangeId}`

Read a range, declaring one schema for every 4XX status

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->problems->getRange('example');
}
```

### `getUpstream`

`GET /upstreams/{upstreamId}`

Read an upstream, declaring one schema for every 5XX status

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->problems->getUpstream('example');
}
```

### `takeLock`

`PUT /locks/{lockId}`

Take a lock, declaring one schema under two statuses

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->problems->takeLock('example');
}
```

## `client.store`

### `auditShelves`

`GET /store/shelf-audit`

Audit the shelves, answering with the slots or with a task that was accepted

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->auditShelves();
}
```

### `auditr153`

`GET /store/tickets/audits`

Checks the ticket audit log

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->auditr153();
}
```

### `countShelves`

`GET /store/shelf-count`

Count the shelves, answering with the counts or with a task that was accepted

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->countShelves();
}
```

### `createAccount`

`POST /store/account`

Create an account

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\Account;

function call(Client $client): void
{
    $client->store->createAccount(new Account(username: 'example'));
}
```

### `deleteOrder`

`DELETE /store/order/{orderId}`

Delete purchase order by ID

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->deleteOrder(1);
}
```

### `exportOrderLinesStream`

`GET /store/orders/lines`

Exports every order as JSON Lines, with an item schema beside the array schema

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    foreach ($client->store->exportOrderLinesStream() as $item) {
        print_r($item);
    }
}
```

### `exportOrderPartsStream`

`GET /store/orders/parts`

Exports every order as a multipart/mixed body, one order per part

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    foreach ($client->store->exportOrderPartsStream() as $item) {
        print_r($item);
    }
}
```

### `exportOrdersStream`

`GET /store/orders/export`

Exports every order as JSON Lines

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    foreach ($client->store->exportOrdersStream() as $item) {
        print_r($item);
    }
}
```

### `exportOrdersSequenceStream`

`GET /store/orders/sequence`

Exports every order as a JSON text sequence

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    foreach ($client->store->exportOrdersSequenceStream() as $item) {
        print_r($item);
    }
}
```

### `exportShelves`

`GET /store/shelf-export`

Export the shelves, answering with the file or with the receipt of an export that was accepted

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->exportShelves();
}
```

### `followOrders`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->followOrders();
}
```

### `followOrdersStream`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    foreach ($client->store->followOrdersStream() as $item) {
        print_r($item);
    }
}
```

### `getAuditTrail`

`GET /store/audit`

Read the audit trail, which needs a bearer token and an API key together

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getAuditTrail();
}
```

### `getBySwatch`

`GET /store/by-swatch/{pathSwatch}`

Echoes a swatch supplied via path, query and header parameters.

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\Swatch;

function call(Client $client): void
{
    $client->store->getBySwatch(Swatch::RED);
}
```

### `getDefaults`

`GET /store/defaults`

Returns a model exercising schema defaults on deserialize.

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getDefaults();
}
```

### `getDepartment`

`GET /store/department`

Returns a department (mutual-recursion codegen fixture).

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getDepartment();
}
```

### `getGroupedCategories`

`GET /store/grouped-categories`

Returns categories grouped into an array of string-keyed maps.

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getGroupedCategories();
}
```

### `getInventory`

`GET /store/inventory`

Returns pet inventories by status

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getInventory();
}
```

### `getLedgerEntry`

`GET /store/ledgers/{accountId}/{path}`

Read a ledger entry, whose path parameter is named like a local of the generated method

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getLedgerEntry('example', 'example');
}
```

### `getMatrix`

`GET /store/matrix`

Returns a matrix as an array of integer arrays.

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getMatrix();
}
```

### `getMemo`

`GET /store/memos/{memoId}`

Reads a memo from the server its path declares

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getMemo('m1');
}
```

### `getNativeAmount`

`GET /store/native-values/amount`

Reads one exact decimal as the whole response body.

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getNativeAmount();
}
```

### `getNativeValues`

`GET /store/native-values`

Reads values of the formats the SDKs type natively.

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getNativeValues();
}
```

### `getOrderById`

`GET /store/order/{orderId}`

Find purchase order by ID

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getOrderById(1);
}
```

### `getOrderByTrackingId`

`GET /store/order/by-tracking/{trackingId}`

Find purchase order by tracking id

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\GetOrderByTrackingIdOptions;

function call(Client $client): void
{
    $client->store->getOrderByTrackingId(\Symfony\Component\Uid\Uuid::fromString('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), options: new GetOrderByTrackingIdOptions(sessionId: \Symfony\Component\Uid\Uuid::fromString('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), since: new \DateTime('2026-01-31T12:30:45Z')));
}
```

### `getStockItem`

`GET /store/stock-item`

Returns a stock item exercising int-enum, non-lowercase enum and nested-container fields.

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getStockItem();
}
```

### `getSwatch`

`GET /store/swatch`

Returns a bare enum (value-type response codegen fixture).

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getSwatch();
}
```

### `getSwatchGroups`

`GET /store/swatch-groups`

Returns swatches grouped as an array of string-keyed enum maps.

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getSwatchGroups();
}
```

### `getTimestampGroups`

`GET /store/timestamp-groups`

Returns timestamps grouped as an array of string-keyed maps.

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getTimestampGroups();
}
```

### `getTree`

`GET /store/tree`

Returns a self-referential tree (recursive-type codegen fixture)

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->getTree();
}
```

### `getWorkspace`

`GET /store/workspaces/{quote}`

Reads a workspace

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\GetWorkspaceOptions;
use PetstoreClient\Models\GetWorkspaceWindowParameter;

function call(Client $client): void
{
    $client->store->getWorkspace('example', options: new GetWorkspaceOptions(window: new GetWorkspaceWindowParameter(from: 'example')));
}
```

### `headMemo`

`HEAD /store/memos/{memoId}/revisions`

Checks that a memo exists with a HEAD request

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->headMemo('m1');
}
```

### `listNativeAmounts`

`GET /store/native-values/amounts`

Reads a list of exact decimals as the whole response body.

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->listNativeAmounts();
}
```

### `lookupAccount`

`GET /store/account/lookup`

Looks an account up by a password-formatted query and header value

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\LookupAccountOptions;
use PetstoreClient\SecretString;

function call(Client $client, SecretString $passphrase): void
{
    $client->store->lookupAccount(options: new LookupAccountOptions(passphrase: $passphrase));
}
```

### `optionsMemo`

`OPTIONS /store/memos/{memoId}/revisions`

Lists the methods a memo accepts with an OPTIONS request

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->optionsMemo('m1');
}
```

### `patchMemo`

`PATCH /store/memos/{memoId}/revisions`

Changes a memo with a PATCH request

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\Memo;

function call(Client $client): void
{
    $client->store->patchMemo('m1', new Memo(memoId: 'example'));
}
```

### `placeOrder`

`POST /store/order`

Place an order for a pet

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->placeOrder();
}
```

### `planShelves`

`POST /store/shelf-plan`

Plan the shelves

```php file
use PetstoreClient\Client;
use PetstoreClient\Api\Options\PlanShelvesOptions;
use PetstoreClient\Models\ShelfSlot;

function call(Client $client): void
{
    $client->store->planShelves(options: new PlanShelvesOptions(slots: ['key' => new ShelfSlot()]));
}
```

### `reserveStock`

`POST /store/reservation`

Reserve stock, answering with the existing or a new reservation

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->reserveStock();
}
```

### `searchStore`

`GET /store/search`

Searches the store; exercises content-encoded, Set and time-of-day parameters.

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->searchStore();
}
```

### `submitAllowance`

`POST /store/allowance`

Submit an allowance whose schema uses every validation keyword

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\Allowance;

function call(Client $client): void
{
    $client->store->submitAllowance(new Allowance());
}
```

### `submitTicket`

`POST /store/tickets`

Submits a support ticket

```php file
use PetstoreClient\Client;
use PetstoreClient\Models\SubmitTicket;

function call(Client $client): void
{
    $client->store->submitTicket(new SubmitTicket(subject: 'Broken latch'));
}
```

### `submitTicket_0`

`POST /store/tickets/resubmissions`

Submits the last ticket again

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->submitTicket_0();
}
```

### `ticketsSettings`

`GET /store/tickets/settings/{ticketCode}`

Reads the settings of a ticket

```php file
use PetstoreClient\Client;

function call(Client $client, string $ticketCode): void
{
    $client->store->ticketsSettings($ticketCode);
}
```

### `traceMemo`

`TRACE /store/memos/{memoId}/revisions`

Echoes a memo request with a TRACE request

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->store->traceMemo('m1');
}
```

### `watchNoticesStream`

`GET /store/notices`

Streams plain text notices as server-sent events

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    foreach ($client->store->watchNoticesStream() as $item) {
        print_r($item);
    }
}
```

### `watchOrderEnvelopesStream`

`GET /store/orders/envelopes`

Streams order changes as server-sent events whose data is JSON

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    foreach ($client->store->watchOrderEnvelopesStream() as $item) {
        print_r($item);
    }
}
```

### `watchOrdersStream`

`GET /store/orders/events`

Streams order changes as server-sent events

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    foreach ($client->store->watchOrdersStream() as $item) {
        print_r($item);
    }
}
```

## `client.tasks`

### `getCurrentTask`

`GET /tasks/current`

```php file
use PetstoreClient\Client;

function call(Client $client): void
{
    $client->tasks->getCurrentTask();
}
```
