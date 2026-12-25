# Swagger Petstore - OpenAPI 3.0 SDK - API reference

Every operation of the API, with an example that passes what the operation requires. Each example is a function that takes the client the [README](README.md) builds. A value no example can make up, such as a file, is an argument of that function. The optional parameters and the per-call settings of an operation are described in its documentation comment.

## `client.adoptions`

### `createAdoption`

`POST /adoptions`

Create an adoption request

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.adoptions.createAdoption(Adoption(id: UuidValue.fromString('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), petId: 1, adoptedAt: DateTime.parse('2026-01-31T12:30:45Z'), homeVisit: true, status: AdoptionStatusEnum.pending), null);
}
```

### `findPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use listPetCatalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `getAdoption`

`GET /adoptions/{adoptionId}`

Fetch the decision on an adoption

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.adoptions.getAdoption(UuidValue.fromString('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), null);
}
```

### `uploadAdoptionContract`

`PUT /adoptions/{adoptionId}/contract`

Upload the signed adoption contract

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client, BodySource body) async {
  await client.adoptions.uploadAdoptionContract(UuidValue.fromString('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), body, null);
}
```

## `client.documents`

### `searchDocuments`

`GET /search/documents`

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.documents.searchDocuments(null);
}
```

## `client.health`

### `pingHealth`

`GET /health/ping`

Reports that the service is up, with a body that names no model

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.health.pingHealth(null);
}
```

### `probeHealth`

`GET /health/probe/{probe}`

Probes one component, whose path parameter is an inline union with no schema name

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.health.probeHealth(ProbeHealthProbeParameter.string('example'), null);
}
```

## `client.notices`

### `acknowledgeNotice`

`POST /notices/acknowledgement`

Acknowledge a notice

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.notices.acknowledgeNotice(null);
}
```

### `attachNoticeImage`

`PUT /notices/attachment`

Attach an image to the notice board

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client, BodySource body) async {
  await client.notices.attachNoticeImage(body, null);
}
```

## `client.pet`

### `addPet`

`POST /pet`

Add a new pet to the store

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.addPet(Pet(name: 'doggie', photoUrls: <String>{'example'}), null);
}
```

### `addPetLabel`

`POST /pet/{petId}/label`

Add a label to a pet

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.addPetLabel(1, PetLabel(label: 'vaccinated'), null);
}
```

### `addPetLabelForm`

`POST /pet/{petId}/label`

Add a label to a pet

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.addPetLabelForm(1, AddPetLabelFormOptions(label: 'vaccinated'));
}
```

### `addPetPhotos`

`POST /pet/{petId}/photos`

Add photos to the pet's gallery

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client, List<BodySource> files) async {
  await client.pet.addPetPhotos(1, AddPetPhotosOptions(files: files, metadata: PhotoMetadata()));
}
```

### `addPetTreatment`

`POST /pet/{petId}/treatment`

Record a treatment for a pet

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client, PetTreatment petTreatment) async {
  await client.pet.addPetTreatment(1, petTreatment, null);
}
```

### `appendPetNote`

`POST /pet/{petId}/notes/append`

Appends a note to a pet, where every option is optional and the body is a form

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.appendPetNote(1, null);
}
```

### `attachPetFiles`

`POST /pet/{petId}/attachments`

Attach files in a multipart/mixed request

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client, BodySource file) async {
  await client.pet.attachPetFiles(1, AttachPetFilesOptions(file: file));
}
```

### `attachPetImage`

`POST /pet/{petId}/images`

Upload an image whose content type the caller chooses

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client, BodySource image) async {
  await client.pet.attachPetImage(1, AttachPetImageOptions(image: image));
}
```

### `createAdoption`

`POST /adoptions`

Create an adoption request

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.createAdoption(Adoption(id: UuidValue.fromString('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), petId: 1, adoptedAt: DateTime.parse('2026-01-31T12:30:45Z'), homeVisit: true, status: AdoptionStatusEnum.pending), null);
}
```

### `deletePet`

`DELETE /pet/{petId}`

Deletes a pet

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.deletePet(1, null);
}
```

### `downloadPetDocument`

`GET /pet/{petId}/documents/{documentId}`

Download a vet document

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  final stream = await client.pet.downloadPetDocument(1, 1, null);
  print(stream.statusCode);
  await stream.close();
}
```

### `findPetsBornOn`

`GET /pet/born-on/{bornOn}`

List pets born on a given date

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.findPetsBornOn(DateTime.parse('2026-01-31'), null);
}
```

### `findPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use listPetCatalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `getExternalPetInfo`

`GET /pet/{petId}/external`

Get external pet info

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.getExternalPetInfo(1, null, null);
}
```

### `getMultiServerPetInfo`

`GET /pet/{petId}/multi`

Get multi-server pet info

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.getMultiServerPetInfo(1, null, null);
}
```

### `getPetAvatar`

`GET /pet/{petId}/avatar`

Get the pet's profile photo

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  final stream = await client.pet.getPetAvatar(1, null);
  print(stream.statusCode);
  await stream.close();
}
```

### `getPetAvatarThumbnail`

`GET /pet/{petId}/avatar/thumbnail`

Get the pet's avatar thumbnail as base64

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.getPetAvatarThumbnail(1, null);
}
```

### `getPetById`

`GET /pet/{petId}`

Find pet by ID

Deprecated: This operation is deprecated.

### `getPetByName`

`GET /pet/byName/{name}`

Look up a pet by name (simple string path param + required query)

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.getPetByName('example', GetPetByNameOptions(category: 'example', xCorrelationId: 'example'));
}
```

### `getPetByNote`

`GET /pet/byNote`

Look up a pet by note (required query parameters whose value may be null)

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.getPetByNote(GetPetByNoteOptions(note: 'example', rank: 1));
}
```

### `getPetPassport`

`GET /pet/{petId}/passport`

Get the pet's passport

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.getPetPassport(1, null);
}
```

### `getPetPhoto`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  final stream = await client.pet.getPetPhoto(1, 1, null);
  print(stream.statusCode);
  await stream.close();
}
```

### `getPetPhotoJpeg`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  final stream = await client.pet.getPetPhotoJpeg(1, 1, null);
  print(stream.statusCode);
  await stream.close();
}
```

### `getPetPhotoPng`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  final stream = await client.pet.getPetPhotoPng(1, 1, null);
  print(stream.statusCode);
  await stream.close();
}
```

### `getPetSummary`

`GET /pet/{petId}/summary/{asOf}`

Get a <plain> "text" summary & it's short

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.getPetSummary(1, DateTime.parse('2026-01-31'), GetPetSummaryOptions(session: 'example'));
}
```

### `getPetTag`

`GET /pet/{petId}/tag/{tagName}`

Get a tag for a pet

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.getPetTag(1, 'example', null);
}
```

### `getStagingPetInfo`

`GET /pet/{petId}/staging`

Get staging pet info

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.getStagingPetInfo(1, null, null);
}
```

### `listPetArchive`

`GET /pet/archive`

Lists archived pets; it looks paged, and the generator option says it is not

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.listPetArchive(null);
}
```

### `listPetCatalog`

`GET /pet/catalog`

Lists the pet catalog one page at a time with a next-cursor token

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.listPetCatalog(null);
}
```

### `listPetEvents`

`GET /pet/events`

Lists pet events; only the generator option says it is paged

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.listPetEvents(null);
}
```

### `listPetFeed`

`GET /pet/feed`

Lists the pet feed one page at a time with a Link header

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.listPetFeed(null);
}
```

### `listPetMatches`

`GET /pet/matches`

Finds pets and their owners; two lists make it ambiguous, so it is not paged

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.listPetMatches(null);
}
```

### `listPetNextUrl`

`GET /pet/next`

Lists pets with the URL of the next page in the body

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.listPetNextUrl(null);
}
```

### `listPetNotes`

`GET /pet/notes`

Lists pet notes; the names are not a known cursor, a vendor hint says it is paged

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.listPetNotes(null);
}
```

### `listPetOffsets`

`GET /pet/offsets`

Lists pets by offset and limit; the list ends on an empty page

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.listPetOffsets(null);
}
```

### `listPetPageNumbers`

`GET /pet/pages`

Lists pets one numbered page at a time; the list ends on an empty page

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.listPetPageNumbers(null);
}
```

### `listPetsAfter`

`GET /pet/after`

Lists pets after the id of the last one; the has_more flag says when the list ends

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.listPetsAfter(null);
}
```

### `postNote`

`POST /notes`

Post a note in either JSON or XML

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.postNote(PostNoteRequest(text: 'example'), null);
}
```

### `postNoteXml`

`POST /notes`

Post a note in either JSON or XML

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.postNoteXml(PostNoteRequest(text: 'example'), null);
}
```

### `readPetAsMachine`

`GET /pet/{petId}/machine-read`

Reads a pet as a machine client

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.readPetAsMachine(1, null);
}
```

### `recordPetCatalogEntry`

`POST /pet/{petId}/catalog-entries`

Records a catalog entry whose model name is long enough to exceed 140 columns when fully qualified

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.recordPetCatalogEntry(1, PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields(), null);
}
```

### `registerPetWebhook`

`POST /pet/{petId}/webhooks`

Registers a callback for a pet, with a uri query parameter and a required uri form field

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.registerPetWebhook(1, RegisterPetWebhookOptions(callbackUri: 'https://example.com', url: 'https://example.com'));
}
```

### `schedulePetReminder`

`POST /pet/{petId}/reminder`

Schedule a reminder for a pet

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.schedulePetReminder(1, null, SchedulePetReminderOptions(channel: 'example'));
}
```

### `searchPetsByOwner`

`GET /pet/search`

Searches pets by owner; a required query sits beside optional array filters, and the list is paged

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.searchPetsByOwner(SearchPetsByOwnerOptions(owner: 'Ada'));
}
```

### `setPetAvatar`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```dart file
import 'dart:typed_data';

import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.setPetAvatar(1, SetPetAvatarRequest(data: Uint8List.fromList([101, 120, 97, 109, 112, 108, 101]), mimeType: 'image/jpeg'), null);
}
```

### `setPetAvatarJpeg`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client, BodySource body) async {
  await client.pet.setPetAvatarJpeg(1, body, null);
}
```

### `setPetAvatarPng`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client, BodySource body) async {
  await client.pet.setPetAvatarPng(1, body, null);
}
```

### `setPetAvatarThumbnail`

`PUT /pet/{petId}/avatar/thumbnail`

Set the pet's avatar thumbnail as base64

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client, SetPetAvatarThumbnailRequest setPetAvatarThumbnailRequest) async {
  await client.pet.setPetAvatarThumbnail(1, setPetAvatarThumbnailRequest, null);
}
```

### `setPetPreferences`

`POST /pet/{petId}/preferences`

Update a pet's notification preferences

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.setPetPreferences(1, SetPetPreferencesOptions(nickname: 'example'));
}
```

### `updatePet`

`PUT /pet/{petId}`

Update an existing pet

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.updatePet(1, Pet(name: 'doggie', photoUrls: <String>{'example'}), null);
}
```

### `updatePetProfile`

`PATCH /pet/{petId}/profile`

Update a part of a pet's profile

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.pet.updatePetProfile(1, PetProfileUpdate(), null);
}
```

### `uploadPetCertificate`

`POST /pet/{petId}/certificate`

Upload the pet's adoption certificate

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client, BodySource file) async {
  await client.pet.uploadPetCertificate(1, UploadPetCertificateOptions(file: file));
}
```

### `uploadPetDocument`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client, BodySource file) async {
  await client.pet.uploadPetDocument(1, UploadPetDocumentOptions(file: file));
}
```

### `uploadPetDocumentOctet`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client, BodySource body) async {
  await client.pet.uploadPetDocumentOctet(1, body, null);
}
```

### `uploadPetScan`

`PUT /pet/{petId}/scan`

Upload a scan of the pet's paperwork

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client, BodySource body) async {
  final stream = await client.pet.uploadPetScan(1, body, null);
  print(stream.statusCode);
  await stream.close();
}
```

## `client.problems`

### `getFallback`

`GET /fallbacks/{fallbackId}`

Read a fallback, declaring a default response

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.problems.getFallback('example', null);
}
```

### `getMember`

`GET /members/{memberId}`

Read a member, declaring a 404 with a different schema

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.problems.getMember('example', null);
}
```

### `getProject`

`GET /projects/{projectId}`

Read a project, declaring a 404 with its own schema

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.problems.getProject('example', null);
}
```

### `getRange`

`GET /ranges/{rangeId}`

Read a range, declaring one schema for every 4XX status

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.problems.getRange('example', null);
}
```

### `getUpstream`

`GET /upstreams/{upstreamId}`

Read an upstream, declaring one schema for every 5XX status

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.problems.getUpstream('example', null);
}
```

### `takeLock`

`PUT /locks/{lockId}`

Take a lock, declaring one schema under two statuses

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.problems.takeLock('example', null);
}
```

## `client.store`

### `auditShelves`

`GET /store/shelf-audit`

Audit the shelves, answering with the slots or with a task that was accepted

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.auditShelves(null);
}
```

### `auditr153`

`GET /store/tickets/audits`

Checks the ticket audit log

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.auditr153(null);
}
```

### `countShelves`

`GET /store/shelf-count`

Count the shelves, answering with the counts or with a task that was accepted

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.countShelves(null);
}
```

### `createAccount`

`POST /store/account`

Create an account

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.createAccount(Account(username: 'example'), null);
}
```

### `deleteOrder`

`DELETE /store/order/{orderId}`

Delete purchase order by ID

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.deleteOrder(1, null);
}
```

### `exportOrderLinesStream`

`GET /store/orders/lines`

Exports every order as JSON Lines, with an item schema beside the array schema

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  final feed = await client.store.exportOrderLinesStream(null);
  try {
    await for (final item in feed) {
      print(item);
    }
  } finally {
    await feed.close();
  }
}
```

### `exportOrderPartsStream`

`GET /store/orders/parts`

Exports every order as a multipart/mixed body, one order per part

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  final feed = await client.store.exportOrderPartsStream(null);
  try {
    await for (final item in feed) {
      print(item);
    }
  } finally {
    await feed.close();
  }
}
```

### `exportOrdersStream`

`GET /store/orders/export`

Exports every order as JSON Lines

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  final feed = await client.store.exportOrdersStream(null);
  try {
    await for (final item in feed) {
      print(item);
    }
  } finally {
    await feed.close();
  }
}
```

### `exportOrdersSequenceStream`

`GET /store/orders/sequence`

Exports every order as a JSON text sequence

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  final feed = await client.store.exportOrdersSequenceStream(null);
  try {
    await for (final item in feed) {
      print(item);
    }
  } finally {
    await feed.close();
  }
}
```

### `exportShelves`

`GET /store/shelf-export`

Export the shelves, answering with the file or with the receipt of an export that was accepted

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.exportShelves(null);
}
```

### `followOrders`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.followOrders(null);
}
```

### `followOrdersStream`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  final feed = await client.store.followOrdersStream(null);
  try {
    await for (final item in feed) {
      print(item);
    }
  } finally {
    await feed.close();
  }
}
```

### `getAuditTrail`

`GET /store/audit`

Read the audit trail, which needs a bearer token and an API key together

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getAuditTrail(null);
}
```

### `getBySwatch`

`GET /store/by-swatch/{pathSwatch}`

Echoes a swatch supplied via path, query and header parameters.

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getBySwatch(Swatch.red, null);
}
```

### `getDefaults`

`GET /store/defaults`

Returns a model exercising schema defaults on deserialize.

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getDefaults(null);
}
```

### `getDepartment`

`GET /store/department`

Returns a department (mutual-recursion codegen fixture).

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getDepartment(null);
}
```

### `getGroupedCategories`

`GET /store/grouped-categories`

Returns categories grouped into an array of string-keyed maps.

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getGroupedCategories(null);
}
```

### `getInventory`

`GET /store/inventory`

Returns pet inventories by status

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getInventory(null);
}
```

### `getLedgerEntry`

`GET /store/ledgers/{accountId}/{path}`

Read a ledger entry, whose path parameter is named like a local of the generated method

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getLedgerEntry('example', 'example', null);
}
```

### `getMatrix`

`GET /store/matrix`

Returns a matrix as an array of integer arrays.

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getMatrix(null);
}
```

### `getMemo`

`GET /store/memos/{memoId}`

Reads a memo from the server its path declares

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getMemo('m1', null, null);
}
```

### `getNativeAmount`

`GET /store/native-values/amount`

Reads one exact decimal as the whole response body.

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getNativeAmount(null);
}
```

### `getNativeValues`

`GET /store/native-values`

Reads values of the formats the SDKs type natively.

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getNativeValues(null);
}
```

### `getOrderById`

`GET /store/order/{orderId}`

Find purchase order by ID

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getOrderById(1, null);
}
```

### `getOrderByTrackingId`

`GET /store/order/by-tracking/{trackingId}`

Find purchase order by tracking id

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getOrderByTrackingId(UuidValue.fromString('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), GetOrderByTrackingIdOptions(sessionId: UuidValue.fromString('6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01'), since: DateTime.parse('2026-01-31T12:30:45Z')));
}
```

### `getStockItem`

`GET /store/stock-item`

Returns a stock item exercising int-enum, non-lowercase enum and nested-container fields.

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getStockItem(null);
}
```

### `getSwatch`

`GET /store/swatch`

Returns a bare enum (value-type response codegen fixture).

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getSwatch(null);
}
```

### `getSwatchGroups`

`GET /store/swatch-groups`

Returns swatches grouped as an array of string-keyed enum maps.

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getSwatchGroups(null);
}
```

### `getTimestampGroups`

`GET /store/timestamp-groups`

Returns timestamps grouped as an array of string-keyed maps.

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getTimestampGroups(null);
}
```

### `getTree`

`GET /store/tree`

Returns a self-referential tree (recursive-type codegen fixture)

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getTree(null);
}
```

### `getWorkspace`

`GET /store/workspaces/{quote}`

Reads a workspace

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.getWorkspace('example', GetWorkspaceOptions(window: GetWorkspaceWindowParameter(from: 'example')));
}
```

### `headMemo`

`HEAD /store/memos/{memoId}/revisions`

Checks that a memo exists with a HEAD request

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.headMemo('m1', null);
}
```

### `listNativeAmounts`

`GET /store/native-values/amounts`

Reads a list of exact decimals as the whole response body.

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.listNativeAmounts(null);
}
```

### `lookupAccount`

`GET /store/account/lookup`

Looks an account up by a password-formatted query and header value

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client, SecretString passphrase) async {
  await client.store.lookupAccount(LookupAccountOptions(passphrase: passphrase));
}
```

### `optionsMemo`

`OPTIONS /store/memos/{memoId}/revisions`

Lists the methods a memo accepts with an OPTIONS request

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.optionsMemo('m1', null);
}
```

### `patchMemo`

`PATCH /store/memos/{memoId}/revisions`

Changes a memo with a PATCH request

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.patchMemo('m1', Memo(memoId: 'example'), null);
}
```

### `placeOrder`

`POST /store/order`

Place an order for a pet

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.placeOrder(null, null);
}
```

### `planShelves`

`POST /store/shelf-plan`

Plan the shelves

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.planShelves(PlanShelvesOptions(slots: <String, ShelfSlot>{'key': ShelfSlot()}));
}
```

### `reserveStock`

`POST /store/reservation`

Reserve stock, answering with the existing or a new reservation

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.reserveStock(null);
}
```

### `searchStore`

`GET /store/search`

Searches the store; exercises content-encoded, Set and time-of-day parameters.

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.searchStore(null);
}
```

### `submitAllowance`

`POST /store/allowance`

Submit an allowance whose schema uses every validation keyword

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.submitAllowance(Allowance(), null);
}
```

### `submitTicket`

`POST /store/tickets`

Submits a support ticket

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.submitTicket(SubmitTicket(subject: 'Broken latch'), null);
}
```

### `submitTicket_0`

`POST /store/tickets/resubmissions`

Submits the last ticket again

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.submitTicket_0(null);
}
```

### `ticketsSettings`

`GET /store/tickets/settings/{ticketCode}`

Reads the settings of a ticket

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client, String ticketCode) async {
  await client.store.ticketsSettings(ticketCode, null);
}
```

### `traceMemo`

`TRACE /store/memos/{memoId}/revisions`

Echoes a memo request with a TRACE request

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.store.traceMemo('m1', null);
}
```

### `watchNoticesStream`

`GET /store/notices`

Streams plain text notices as server-sent events

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  final feed = await client.store.watchNoticesStream(null);
  try {
    await for (final item in feed) {
      print(item);
    }
  } finally {
    await feed.close();
  }
}
```

### `watchOrderEnvelopesStream`

`GET /store/orders/envelopes`

Streams order changes as server-sent events whose data is JSON

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  final feed = await client.store.watchOrderEnvelopesStream(null);
  try {
    await for (final item in feed) {
      print(item);
    }
  } finally {
    await feed.close();
  }
}
```

### `watchOrdersStream`

`GET /store/orders/events`

Streams order changes as server-sent events

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  final feed = await client.store.watchOrdersStream(null);
  try {
    await for (final item in feed) {
      print(item);
    }
  } finally {
    await feed.close();
  }
}
```

## `client.tasks`

### `getCurrentTask`

`GET /tasks/current`

```dart file
import 'package:petstore_client/petstore_client.dart';

Future<void> call(Client client) async {
  await client.tasks.getCurrentTask(null);
}
```
