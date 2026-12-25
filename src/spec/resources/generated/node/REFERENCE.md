# Swagger Petstore - OpenAPI 3.0 SDK - API reference

Every operation of the API, with an example that passes what the operation requires. Each example is a function that takes the client the [README](README.md) builds. A value no example can make up, such as a file, is an argument of that function. The optional parameters and the per-call settings of an operation are described in its documentation comment.

## `client.adoptions`

### `createAdoption`

`POST /adoptions`

Create an adoption request

```typescript file
import { Client, Adoption, AdoptionStatusEnum, UUID } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.adoptions.createAdoption(
    new Adoption({
      id: "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01" as UUID,
      petId: 1n,
      adoptedAt: new Date("2026-01-31T12:30:45.000+00:00"),
      homeVisit: true,
      status: AdoptionStatusEnum.Pending,
    }),
  );
}
```

### `findPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use listPetCatalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `getAdoption`

`GET /adoptions/{adoptionId}`

Fetch the decision on an adoption

```typescript file
import { Client, UUID } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.adoptions.getAdoption(
    "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01" as UUID,
  );
}
```

### `uploadAdoptionContract`

`PUT /adoptions/{adoptionId}/contract`

Upload the signed adoption contract

```typescript file
import { Client, BodySource, UUID } from "petstore-client";

async function call(client: Client, body: BodySource): Promise<void> {
  await client.adoptions.uploadAdoptionContract(
    "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01" as UUID,
    body,
  );
}
```

## `client.documents`

### `searchDocuments`

`GET /search/documents`

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.documents.searchDocuments();
}
```

## `client.health`

### `pingHealth`

`GET /health/ping`

Reports that the service is up, with a body that names no model

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.health.pingHealth();
}
```

### `probeHealth`

`GET /health/probe/{probe}`

Probes one component, whose path parameter is an inline union with no schema name

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.health.probeHealth("example");
}
```

## `client.notices`

### `acknowledgeNotice`

`POST /notices/acknowledgement`

Acknowledge a notice

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.notices.acknowledgeNotice();
}
```

### `attachNoticeImage`

`PUT /notices/attachment`

Attach an image to the notice board

```typescript file
import { Client, BodySource } from "petstore-client";

async function call(client: Client, body: BodySource): Promise<void> {
  await client.notices.attachNoticeImage(body);
}
```

## `client.pet`

### `addPet`

`POST /pet`

Add a new pet to the store

```typescript file
import { Client, Pet } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.addPet(
    new Pet({ name: "doggie", photoUrls: new Set(["example"]) }),
  );
}
```

### `addPetLabel`

`POST /pet/{petId}/label`

Add a label to a pet

```typescript file
import { Client, PetLabel } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.addPetLabel(1n, new PetLabel({ label: "vaccinated" }));
}
```

### `addPetLabelForm`

`POST /pet/{petId}/label`

Add a label to a pet

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.addPetLabelForm(1n, { label: "vaccinated" });
}
```

### `addPetPhotos`

`POST /pet/{petId}/photos`

Add photos to the pet's gallery

```typescript file
import { Client, BodySource, PhotoMetadata } from "petstore-client";

async function call(client: Client, files: Array<BodySource>): Promise<void> {
  await client.pet.addPetPhotos(1n, {
    files: files,
    metadata: new PhotoMetadata(),
  });
}
```

### `addPetTreatment`

`POST /pet/{petId}/treatment`

Record a treatment for a pet

```typescript file
import { Client, PetTreatment } from "petstore-client";

async function call(client: Client, petTreatment: PetTreatment): Promise<void> {
  await client.pet.addPetTreatment(1n, petTreatment);
}
```

### `appendPetNote`

`POST /pet/{petId}/notes/append`

Appends a note to a pet, where every option is optional and the body is a form

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.appendPetNote(1n);
}
```

### `attachPetFiles`

`POST /pet/{petId}/attachments`

Attach files in a multipart/mixed request

```typescript file
import { Client, BodySource } from "petstore-client";

async function call(client: Client, file: BodySource): Promise<void> {
  await client.pet.attachPetFiles(1n, { file: file });
}
```

### `attachPetImage`

`POST /pet/{petId}/images`

Upload an image whose content type the caller chooses

```typescript file
import { Client, BodySource } from "petstore-client";

async function call(client: Client, image: BodySource): Promise<void> {
  await client.pet.attachPetImage(1n, { image: image });
}
```

### `createAdoption`

`POST /adoptions`

Create an adoption request

```typescript file
import { Client, Adoption, AdoptionStatusEnum, UUID } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.createAdoption(
    new Adoption({
      id: "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01" as UUID,
      petId: 1n,
      adoptedAt: new Date("2026-01-31T12:30:45.000+00:00"),
      homeVisit: true,
      status: AdoptionStatusEnum.Pending,
    }),
  );
}
```

### `deletePet`

`DELETE /pet/{petId}`

Deletes a pet

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.deletePet(1n);
}
```

### `downloadPetDocument`

`GET /pet/{petId}/documents/{documentId}`

Download a vet document

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  const stream = await client.pet.downloadPetDocument(1n, 1n);
  console.log(stream.statusCode);
  await stream.close();
}
```

### `findPetsBornOn`

`GET /pet/born-on/{bornOn}`

List pets born on a given date

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.findPetsBornOn("2026-01-31");
}
```

### `findPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use listPetCatalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `getExternalPetInfo`

`GET /pet/{petId}/external`

Get external pet info

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.getExternalPetInfo(1n);
}
```

### `getMultiServerPetInfo`

`GET /pet/{petId}/multi`

Get multi-server pet info

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.getMultiServerPetInfo(1n);
}
```

### `getPetAvatar`

`GET /pet/{petId}/avatar`

Get the pet's profile photo

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  const stream = await client.pet.getPetAvatar(1n);
  console.log(stream.statusCode);
  await stream.close();
}
```

### `getPetAvatarThumbnail`

`GET /pet/{petId}/avatar/thumbnail`

Get the pet's avatar thumbnail as base64

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.getPetAvatarThumbnail(1n);
}
```

### `getPetById`

`GET /pet/{petId}`

Find pet by ID

Deprecated: This operation is deprecated.

### `getPetByName`

`GET /pet/byName/{name}`

Look up a pet by name (simple string path param + required query)

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.getPetByName("example", {
    category: "example",
    xCorrelationId: "example",
  });
}
```

### `getPetByNote`

`GET /pet/byNote`

Look up a pet by note (required query parameters whose value may be null)

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.getPetByNote({ note: "example", rank: 1 });
}
```

### `getPetPassport`

`GET /pet/{petId}/passport`

Get the pet's passport

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.getPetPassport(1n);
}
```

### `getPetPhoto`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  const stream = await client.pet.getPetPhoto(1n, 1n);
  console.log(stream.statusCode);
  await stream.close();
}
```

### `getPetPhotoJpeg`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  const stream = await client.pet.getPetPhotoJpeg(1n, 1n);
  console.log(stream.statusCode);
  await stream.close();
}
```

### `getPetPhotoPng`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  const stream = await client.pet.getPetPhotoPng(1n, 1n);
  console.log(stream.statusCode);
  await stream.close();
}
```

### `getPetSummary`

`GET /pet/{petId}/summary/{asOf}`

Get a <plain> "text" summary & it's short

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.getPetSummary(1n, "2026-01-31", { session: "example" });
}
```

### `getPetTag`

`GET /pet/{petId}/tag/{tagName}`

Get a tag for a pet

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.getPetTag(1n, "example");
}
```

### `getStagingPetInfo`

`GET /pet/{petId}/staging`

Get staging pet info

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.getStagingPetInfo(1n);
}
```

### `listPetArchive`

`GET /pet/archive`

Lists archived pets; it looks paged, and the generator option says it is not

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.listPetArchive();
}
```

### `listPetCatalog`

`GET /pet/catalog`

Lists the pet catalog one page at a time with a next-cursor token

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.listPetCatalog();
}
```

### `listPetEvents`

`GET /pet/events`

Lists pet events; only the generator option says it is paged

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.listPetEvents();
}
```

### `listPetFeed`

`GET /pet/feed`

Lists the pet feed one page at a time with a Link header

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.listPetFeed();
}
```

### `listPetMatches`

`GET /pet/matches`

Finds pets and their owners; two lists make it ambiguous, so it is not paged

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.listPetMatches();
}
```

### `listPetNextUrl`

`GET /pet/next`

Lists pets with the URL of the next page in the body

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.listPetNextUrl();
}
```

### `listPetNotes`

`GET /pet/notes`

Lists pet notes; the names are not a known cursor, a vendor hint says it is paged

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.listPetNotes();
}
```

### `listPetOffsets`

`GET /pet/offsets`

Lists pets by offset and limit; the list ends on an empty page

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.listPetOffsets();
}
```

### `listPetPageNumbers`

`GET /pet/pages`

Lists pets one numbered page at a time; the list ends on an empty page

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.listPetPageNumbers();
}
```

### `listPetsAfter`

`GET /pet/after`

Lists pets after the id of the last one; the has_more flag says when the list ends

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.listPetsAfter();
}
```

### `postNote`

`POST /notes`

Post a note in either JSON or XML

```typescript file
import { Client, PostNoteRequest } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.postNote(new PostNoteRequest({ text: "example" }));
}
```

### `postNoteXml`

`POST /notes`

Post a note in either JSON or XML

```typescript file
import { Client, PostNoteRequest } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.postNoteXml(new PostNoteRequest({ text: "example" }));
}
```

### `readPetAsMachine`

`GET /pet/{petId}/machine-read`

Reads a pet as a machine client

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.readPetAsMachine(1n);
}
```

### `recordPetCatalogEntry`

`POST /pet/{petId}/catalog-entries`

Records a catalog entry whose model name is long enough to exceed 140 columns when fully qualified

```typescript file
import {
  Client,
  PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields,
} from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.recordPetCatalogEntry(
    1n,
    new PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields(),
  );
}
```

### `registerPetWebhook`

`POST /pet/{petId}/webhooks`

Registers a callback for a pet, with a uri query parameter and a required uri form field

```typescript file
import { Client, URI } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.registerPetWebhook(1n, {
    callbackUri: "https://example.com" as URI,
    url: "https://example.com" as URI,
  });
}
```

### `schedulePetReminder`

`POST /pet/{petId}/reminder`

Schedule a reminder for a pet

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.schedulePetReminder(1n, { channel: "example" });
}
```

### `searchPetsByOwner`

`GET /pet/search`

Searches pets by owner; a required query sits beside optional array filters, and the list is paged

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.searchPetsByOwner({ owner: "Ada" });
}
```

### `setPetAvatar`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```typescript file
import { Client, SetPetAvatarRequest } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.setPetAvatar(
    1n,
    new SetPetAvatarRequest({
      data: new Uint8Array(Buffer.from("ZXhhbXBsZQ==", "base64")),
      mimeType: "image/jpeg",
    }),
  );
}
```

### `setPetAvatarJpeg`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```typescript file
import { Client, BodySource } from "petstore-client";

async function call(client: Client, body: BodySource): Promise<void> {
  await client.pet.setPetAvatarJpeg(1n, body);
}
```

### `setPetAvatarPng`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```typescript file
import { Client, BodySource } from "petstore-client";

async function call(client: Client, body: BodySource): Promise<void> {
  await client.pet.setPetAvatarPng(1n, body);
}
```

### `setPetAvatarThumbnail`

`PUT /pet/{petId}/avatar/thumbnail`

Set the pet's avatar thumbnail as base64

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.setPetAvatarThumbnail(
    1n,
    new Uint8Array(Buffer.from("ZXhhbXBsZQ==", "base64")),
  );
}
```

### `setPetPreferences`

`POST /pet/{petId}/preferences`

Update a pet's notification preferences

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.setPetPreferences(1n, { nickname: "example" });
}
```

### `updatePet`

`PUT /pet/{petId}`

Update an existing pet

```typescript file
import { Client, Pet } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.updatePet(
    1n,
    new Pet({ name: "doggie", photoUrls: new Set(["example"]) }),
  );
}
```

### `updatePetProfile`

`PATCH /pet/{petId}/profile`

Update a part of a pet's profile

```typescript file
import { Client, PetProfileUpdate } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.pet.updatePetProfile(1n, new PetProfileUpdate());
}
```

### `uploadPetCertificate`

`POST /pet/{petId}/certificate`

Upload the pet's adoption certificate

```typescript file
import { Client, BodySource } from "petstore-client";

async function call(client: Client, file: BodySource): Promise<void> {
  await client.pet.uploadPetCertificate(1n, { file: file });
}
```

### `uploadPetDocument`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```typescript file
import { Client, BodySource } from "petstore-client";

async function call(client: Client, file: BodySource): Promise<void> {
  await client.pet.uploadPetDocument(1n, { file: file });
}
```

### `uploadPetDocumentOctet`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```typescript file
import { Client, BodySource } from "petstore-client";

async function call(client: Client, body: BodySource): Promise<void> {
  await client.pet.uploadPetDocumentOctet(1n, body);
}
```

### `uploadPetScan`

`PUT /pet/{petId}/scan`

Upload a scan of the pet's paperwork

```typescript file
import { Client, BodySource } from "petstore-client";

async function call(client: Client, body: BodySource): Promise<void> {
  const stream = await client.pet.uploadPetScan(1n, body);
  console.log(stream.statusCode);
  await stream.close();
}
```

## `client.problems`

### `getFallback`

`GET /fallbacks/{fallbackId}`

Read a fallback, declaring a default response

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.problems.getFallback("example");
}
```

### `getMember`

`GET /members/{memberId}`

Read a member, declaring a 404 with a different schema

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.problems.getMember("example");
}
```

### `getProject`

`GET /projects/{projectId}`

Read a project, declaring a 404 with its own schema

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.problems.getProject("example");
}
```

### `getRange`

`GET /ranges/{rangeId}`

Read a range, declaring one schema for every 4XX status

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.problems.getRange("example");
}
```

### `getUpstream`

`GET /upstreams/{upstreamId}`

Read an upstream, declaring one schema for every 5XX status

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.problems.getUpstream("example");
}
```

### `takeLock`

`PUT /locks/{lockId}`

Take a lock, declaring one schema under two statuses

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.problems.takeLock("example");
}
```

## `client.store`

### `auditShelves`

`GET /store/shelf-audit`

Audit the shelves, answering with the slots or with a task that was accepted

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.auditShelves();
}
```

### `auditr153`

`GET /store/tickets/audits`

Checks the ticket audit log

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.auditr153();
}
```

### `countShelves`

`GET /store/shelf-count`

Count the shelves, answering with the counts or with a task that was accepted

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.countShelves();
}
```

### `createAccount`

`POST /store/account`

Create an account

```typescript file
import { Client, Account } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.createAccount(new Account({ username: "example" }));
}
```

### `deleteOrder`

`DELETE /store/order/{orderId}`

Delete purchase order by ID

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.deleteOrder(1n);
}
```

### `exportOrderLinesStream`

`GET /store/orders/lines`

Exports every order as JSON Lines, with an item schema beside the array schema

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  const feed = await client.store.exportOrderLinesStream();
  try {
    for await (const item of feed) {
      console.log(item);
    }
  } finally {
    await feed.close();
  }
}
```

### `exportOrderPartsStream`

`GET /store/orders/parts`

Exports every order as a multipart/mixed body, one order per part

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  const feed = await client.store.exportOrderPartsStream();
  try {
    for await (const item of feed) {
      console.log(item);
    }
  } finally {
    await feed.close();
  }
}
```

### `exportOrdersStream`

`GET /store/orders/export`

Exports every order as JSON Lines

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  const feed = await client.store.exportOrdersStream();
  try {
    for await (const item of feed) {
      console.log(item);
    }
  } finally {
    await feed.close();
  }
}
```

### `exportOrdersSequenceStream`

`GET /store/orders/sequence`

Exports every order as a JSON text sequence

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  const feed = await client.store.exportOrdersSequenceStream();
  try {
    for await (const item of feed) {
      console.log(item);
    }
  } finally {
    await feed.close();
  }
}
```

### `exportShelves`

`GET /store/shelf-export`

Export the shelves, answering with the file or with the receipt of an export that was accepted

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.exportShelves();
}
```

### `followOrders`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.followOrders();
}
```

### `followOrdersStream`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  const feed = await client.store.followOrdersStream();
  try {
    for await (const item of feed) {
      console.log(item);
    }
  } finally {
    await feed.close();
  }
}
```

### `getAuditTrail`

`GET /store/audit`

Read the audit trail, which needs a bearer token and an API key together

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getAuditTrail();
}
```

### `getBySwatch`

`GET /store/by-swatch/{pathSwatch}`

Echoes a swatch supplied via path, query and header parameters.

```typescript file
import { Client, Swatch } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getBySwatch(Swatch.Red);
}
```

### `getDefaults`

`GET /store/defaults`

Returns a model exercising schema defaults on deserialize.

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getDefaults();
}
```

### `getDepartment`

`GET /store/department`

Returns a department (mutual-recursion codegen fixture).

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getDepartment();
}
```

### `getGroupedCategories`

`GET /store/grouped-categories`

Returns categories grouped into an array of string-keyed maps.

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getGroupedCategories();
}
```

### `getInventory`

`GET /store/inventory`

Returns pet inventories by status

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getInventory();
}
```

### `getLedgerEntry`

`GET /store/ledgers/{accountId}/{path}`

Read a ledger entry, whose path parameter is named like a local of the generated method

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getLedgerEntry("example", "example");
}
```

### `getMatrix`

`GET /store/matrix`

Returns a matrix as an array of integer arrays.

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getMatrix();
}
```

### `getMemo`

`GET /store/memos/{memoId}`

Reads a memo from the server its path declares

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getMemo("m1");
}
```

### `getNativeAmount`

`GET /store/native-values/amount`

Reads one exact decimal as the whole response body.

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getNativeAmount();
}
```

### `getNativeValues`

`GET /store/native-values`

Reads values of the formats the SDKs type natively.

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getNativeValues();
}
```

### `getOrderById`

`GET /store/order/{orderId}`

Find purchase order by ID

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getOrderById(1n);
}
```

### `getOrderByTrackingId`

`GET /store/order/by-tracking/{trackingId}`

Find purchase order by tracking id

```typescript file
import { Client, UUID } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getOrderByTrackingId(
    "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01" as UUID,
    {
      sessionId: "6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01" as UUID,
      since: new Date("2026-01-31T12:30:45.000+00:00"),
    },
  );
}
```

### `getStockItem`

`GET /store/stock-item`

Returns a stock item exercising int-enum, non-lowercase enum and nested-container fields.

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getStockItem();
}
```

### `getSwatch`

`GET /store/swatch`

Returns a bare enum (value-type response codegen fixture).

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getSwatch();
}
```

### `getSwatchGroups`

`GET /store/swatch-groups`

Returns swatches grouped as an array of string-keyed enum maps.

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getSwatchGroups();
}
```

### `getTimestampGroups`

`GET /store/timestamp-groups`

Returns timestamps grouped as an array of string-keyed maps.

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getTimestampGroups();
}
```

### `getTree`

`GET /store/tree`

Returns a self-referential tree (recursive-type codegen fixture)

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getTree();
}
```

### `getWorkspace`

`GET /store/workspaces/{quote}`

Reads a workspace

```typescript file
import { Client, GetWorkspaceWindowParameter } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.getWorkspace("example", {
    window: new GetWorkspaceWindowParameter({ from: "example" }),
  });
}
```

### `headMemo`

`HEAD /store/memos/{memoId}/revisions`

Checks that a memo exists with a HEAD request

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.headMemo("m1");
}
```

### `listNativeAmounts`

`GET /store/native-values/amounts`

Reads a list of exact decimals as the whole response body.

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.listNativeAmounts();
}
```

### `lookupAccount`

`GET /store/account/lookup`

Looks an account up by a password-formatted query and header value

```typescript file
import { Client, SecretString } from "petstore-client";

async function call(client: Client, passphrase: SecretString): Promise<void> {
  await client.store.lookupAccount({ passphrase: passphrase });
}
```

### `optionsMemo`

`OPTIONS /store/memos/{memoId}/revisions`

Lists the methods a memo accepts with an OPTIONS request

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.optionsMemo("m1");
}
```

### `patchMemo`

`PATCH /store/memos/{memoId}/revisions`

Changes a memo with a PATCH request

```typescript file
import { Client, Memo } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.patchMemo("m1", new Memo({ memoId: "example" }));
}
```

### `placeOrder`

`POST /store/order`

Place an order for a pet

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.placeOrder();
}
```

### `planShelves`

`POST /store/shelf-plan`

Plan the shelves

```typescript file
import { Client, ShelfSlot } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.planShelves({ slots: { key: new ShelfSlot() } });
}
```

### `reserveStock`

`POST /store/reservation`

Reserve stock, answering with the existing or a new reservation

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.reserveStock();
}
```

### `searchStore`

`GET /store/search`

Searches the store; exercises content-encoded, Set and time-of-day parameters.

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.searchStore();
}
```

### `submitAllowance`

`POST /store/allowance`

Submit an allowance whose schema uses every validation keyword

```typescript file
import { Client, Allowance } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.submitAllowance(new Allowance());
}
```

### `submitTicket`

`POST /store/tickets`

Submits a support ticket

```typescript file
import { Client, SubmitTicket } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.submitTicket(
    new SubmitTicket({ subject: "Broken latch" }),
  );
}
```

### `submitTicket_0`

`POST /store/tickets/resubmissions`

Submits the last ticket again

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.submitTicket_0();
}
```

### `ticketsSettings`

`GET /store/tickets/settings/{ticketCode}`

Reads the settings of a ticket

```typescript file
import { Client } from "petstore-client";

async function call(client: Client, ticketCode: string): Promise<void> {
  await client.store.ticketsSettings(ticketCode);
}
```

### `traceMemo`

`TRACE /store/memos/{memoId}/revisions`

Echoes a memo request with a TRACE request

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.store.traceMemo("m1");
}
```

### `watchNoticesStream`

`GET /store/notices`

Streams plain text notices as server-sent events

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  const feed = await client.store.watchNoticesStream();
  try {
    for await (const item of feed) {
      console.log(item);
    }
  } finally {
    await feed.close();
  }
}
```

### `watchOrderEnvelopesStream`

`GET /store/orders/envelopes`

Streams order changes as server-sent events whose data is JSON

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  const feed = await client.store.watchOrderEnvelopesStream();
  try {
    for await (const item of feed) {
      console.log(item);
    }
  } finally {
    await feed.close();
  }
}
```

### `watchOrdersStream`

`GET /store/orders/events`

Streams order changes as server-sent events

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  const feed = await client.store.watchOrdersStream();
  try {
    for await (const item of feed) {
      console.log(item);
    }
  } finally {
    await feed.close();
  }
}
```

## `client.tasks`

### `getCurrentTask`

`GET /tasks/current`

```typescript file
import { Client } from "petstore-client";

async function call(client: Client): Promise<void> {
  await client.tasks.getCurrentTask();
}
```
