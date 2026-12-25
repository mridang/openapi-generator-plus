# Swagger Petstore - OpenAPI 3.0 SDK - API reference

Every operation of the API, with an example that passes what the operation requires. Each example is a function that takes the client the [README](README.md) builds. A value no example can make up, such as a file, is an argument of that function. The optional parameters and the per-call settings of an operation are described in its documentation comment.

## `client.adoptions`

### `createAdoption`

`POST /adoptions`

Create an adoption request

```java file
import com.example.petstore.Client;
import com.example.petstore.models.Adoption;
import java.time.OffsetDateTime;
import java.util.UUID;

class CreateAdoptionExample {
    static void call(Client client) {
        client.adoptions.createAdoption(Adoption.builder().id(UUID.fromString("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01")).petId(1L).adoptedAt(OffsetDateTime.parse("2026-01-31T12:30:45Z")).homeVisit(true).status(Adoption.StatusEnum.PENDING).build());
    }
}
```

### `findPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use listPetCatalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `getAdoption`

`GET /adoptions/{adoptionId}`

Fetch the decision on an adoption

```java file
import com.example.petstore.Client;
import java.util.UUID;

class GetAdoptionExample {
    static void call(Client client) {
        client.adoptions.getAdoption(UUID.fromString("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"));
    }
}
```

### `uploadAdoptionContract`

`PUT /adoptions/{adoptionId}/contract`

Upload the signed adoption contract

```java file
import com.example.petstore.Client;
import com.example.petstore.BodySource;
import java.util.UUID;

class UploadAdoptionContractExample {
    static void call(Client client, BodySource body) {
        client.adoptions.uploadAdoptionContract(UUID.fromString("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), body);
    }
}
```

## `client.documents`

### `searchDocuments`

`GET /search/documents`

```java file
import com.example.petstore.Client;

class SearchDocumentsExample {
    static void call(Client client) {
        client.documents.searchDocuments();
    }
}
```

## `client.health`

### `pingHealth`

`GET /health/ping`

Reports that the service is up, with a body that names no model

```java file
import com.example.petstore.Client;

class PingHealthExample {
    static void call(Client client) {
        client.health.pingHealth();
    }
}
```

### `probeHealth`

`GET /health/probe/{probe}`

Probes one component, whose path parameter is an inline union with no schema name

```java file
import com.example.petstore.Client;
import com.example.petstore.models.ProbeHealthProbeParameter;

class ProbeHealthExample {
    static void call(Client client) {
        client.health.probeHealth(ProbeHealthProbeParameter.ofString("example"));
    }
}
```

## `client.notices`

### `acknowledgeNotice`

`POST /notices/acknowledgement`

Acknowledge a notice

```java file
import com.example.petstore.Client;

class AcknowledgeNoticeExample {
    static void call(Client client) {
        client.notices.acknowledgeNotice();
    }
}
```

### `attachNoticeImage`

`PUT /notices/attachment`

Attach an image to the notice board

```java file
import com.example.petstore.Client;
import com.example.petstore.BodySource;

class AttachNoticeImageExample {
    static void call(Client client, BodySource body) {
        client.notices.attachNoticeImage(body);
    }
}
```

## `client.pet`

### `addPet`

`POST /pet`

Add a new pet to the store

```java file
import com.example.petstore.Client;
import com.example.petstore.models.Pet;
import java.util.Set;

class AddPetExample {
    static void call(Client client) {
        client.pet.addPet(Pet.builder().name("doggie").photoUrls(Set.of("example")).build());
    }
}
```

### `addPetLabel`

`POST /pet/{petId}/label`

Add a label to a pet

```java file
import com.example.petstore.Client;
import com.example.petstore.models.PetLabel;

class AddPetLabelExample {
    static void call(Client client) {
        client.pet.addPetLabel(1L, PetLabel.builder().label("vaccinated").build());
    }
}
```

### `addPetLabelForm`

`POST /pet/{petId}/label`

Add a label to a pet

```java file
import com.example.petstore.Client;
import com.example.petstore.api.options.AddPetLabelFormOptions;

class AddPetLabelFormExample {
    static void call(Client client) {
        client.pet.addPetLabelForm(1L, new AddPetLabelFormOptions("vaccinated"));
    }
}
```

### `addPetPhotos`

`POST /pet/{petId}/photos`

Add photos to the pet's gallery

```java file
import com.example.petstore.Client;
import com.example.petstore.BodySource;
import com.example.petstore.api.options.AddPetPhotosOptions;
import com.example.petstore.models.PhotoMetadata;
import java.util.List;

class AddPetPhotosExample {
    static void call(Client client, List<BodySource> files) {
        client.pet.addPetPhotos(1L, new AddPetPhotosOptions(files, PhotoMetadata.builder().build()));
    }
}
```

### `addPetTreatment`

`POST /pet/{petId}/treatment`

Record a treatment for a pet

```java file
import com.example.petstore.Client;
import com.example.petstore.models.PetTreatment;

class AddPetTreatmentExample {
    static void call(Client client, PetTreatment petTreatment) {
        client.pet.addPetTreatment(1L, petTreatment);
    }
}
```

### `appendPetNote`

`POST /pet/{petId}/notes/append`

Appends a note to a pet, where every option is optional and the body is a form

```java file
import com.example.petstore.Client;

class AppendPetNoteExample {
    static void call(Client client) {
        client.pet.appendPetNote(1L);
    }
}
```

### `attachPetFiles`

`POST /pet/{petId}/attachments`

Attach files in a multipart/mixed request

```java file
import com.example.petstore.Client;
import com.example.petstore.BodySource;
import com.example.petstore.api.options.AttachPetFilesOptions;

class AttachPetFilesExample {
    static void call(Client client, BodySource file) {
        client.pet.attachPetFiles(1L, new AttachPetFilesOptions(file));
    }
}
```

### `attachPetImage`

`POST /pet/{petId}/images`

Upload an image whose content type the caller chooses

```java file
import com.example.petstore.Client;
import com.example.petstore.BodySource;
import com.example.petstore.api.options.AttachPetImageOptions;

class AttachPetImageExample {
    static void call(Client client, BodySource image) {
        client.pet.attachPetImage(1L, new AttachPetImageOptions(image));
    }
}
```

### `createAdoption`

`POST /adoptions`

Create an adoption request

```java file
import com.example.petstore.Client;
import com.example.petstore.models.Adoption;
import java.time.OffsetDateTime;
import java.util.UUID;

class CreateAdoptionExample {
    static void call(Client client) {
        client.pet.createAdoption(Adoption.builder().id(UUID.fromString("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01")).petId(1L).adoptedAt(OffsetDateTime.parse("2026-01-31T12:30:45Z")).homeVisit(true).status(Adoption.StatusEnum.PENDING).build());
    }
}
```

### `deletePet`

`DELETE /pet/{petId}`

Deletes a pet

```java file
import com.example.petstore.Client;

class DeletePetExample {
    static void call(Client client) {
        client.pet.deletePet(1L);
    }
}
```

### `downloadPetDocument`

`GET /pet/{petId}/documents/{documentId}`

Download a vet document

```java file
import com.example.petstore.Client;

class DownloadPetDocumentExample {
    static void call(Client client) {
        try (var stream = client.pet.downloadPetDocument(1L, 1L)) {
            System.out.println(stream.getStatusCode());
        }
    }
}
```

### `findPetsBornOn`

`GET /pet/born-on/{bornOn}`

List pets born on a given date

```java file
import com.example.petstore.Client;
import java.time.LocalDate;

class FindPetsBornOnExample {
    static void call(Client client) {
        client.pet.findPetsBornOn(LocalDate.parse("2026-01-31"));
    }
}
```

### `findPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use listPetCatalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `getExternalPetInfo`

`GET /pet/{petId}/external`

Get external pet info

```java file
import com.example.petstore.Client;

class GetExternalPetInfoExample {
    static void call(Client client) {
        client.pet.getExternalPetInfo(1L);
    }
}
```

### `getMultiServerPetInfo`

`GET /pet/{petId}/multi`

Get multi-server pet info

```java file
import com.example.petstore.Client;

class GetMultiServerPetInfoExample {
    static void call(Client client) {
        client.pet.getMultiServerPetInfo(1L);
    }
}
```

### `getPetAvatar`

`GET /pet/{petId}/avatar`

Get the pet's profile photo

```java file
import com.example.petstore.Client;

class GetPetAvatarExample {
    static void call(Client client) {
        try (var stream = client.pet.getPetAvatar(1L)) {
            System.out.println(stream.getStatusCode());
        }
    }
}
```

### `getPetAvatarThumbnail`

`GET /pet/{petId}/avatar/thumbnail`

Get the pet's avatar thumbnail as base64

```java file
import com.example.petstore.Client;

class GetPetAvatarThumbnailExample {
    static void call(Client client) {
        client.pet.getPetAvatarThumbnail(1L);
    }
}
```

### `getPetById`

`GET /pet/{petId}`

Find pet by ID

Deprecated: This operation is deprecated.

### `getPetByName`

`GET /pet/byName/{name}`

Look up a pet by name (simple string path param + required query)

```java file
import com.example.petstore.Client;
import com.example.petstore.api.options.GetPetByNameOptions;

class GetPetByNameExample {
    static void call(Client client) {
        client.pet.getPetByName("example", new GetPetByNameOptions("example", "example"));
    }
}
```

### `getPetByNote`

`GET /pet/byNote`

Look up a pet by note (required query parameters whose value may be null)

```java file
import com.example.petstore.Client;
import com.example.petstore.api.options.GetPetByNoteOptions;

class GetPetByNoteExample {
    static void call(Client client) {
        client.pet.getPetByNote(new GetPetByNoteOptions("example", 1L));
    }
}
```

### `getPetPassport`

`GET /pet/{petId}/passport`

Get the pet's passport

```java file
import com.example.petstore.Client;

class GetPetPassportExample {
    static void call(Client client) {
        client.pet.getPetPassport(1L);
    }
}
```

### `getPetPhoto`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```java file
import com.example.petstore.Client;

class GetPetPhotoExample {
    static void call(Client client) {
        try (var stream = client.pet.getPetPhoto(1L, 1L)) {
            System.out.println(stream.getStatusCode());
        }
    }
}
```

### `getPetPhotoJpeg`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```java file
import com.example.petstore.Client;

class GetPetPhotoJpegExample {
    static void call(Client client) {
        try (var stream = client.pet.getPetPhotoJpeg(1L, 1L)) {
            System.out.println(stream.getStatusCode());
        }
    }
}
```

### `getPetPhotoPng`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```java file
import com.example.petstore.Client;

class GetPetPhotoPngExample {
    static void call(Client client) {
        try (var stream = client.pet.getPetPhotoPng(1L, 1L)) {
            System.out.println(stream.getStatusCode());
        }
    }
}
```

### `getPetSummary`

`GET /pet/{petId}/summary/{asOf}`

Get a <plain> "text" summary & it's short

```java file
import com.example.petstore.Client;
import com.example.petstore.api.options.GetPetSummaryOptions;
import java.time.LocalDate;

class GetPetSummaryExample {
    static void call(Client client) {
        client.pet.getPetSummary(1L, LocalDate.parse("2026-01-31"), new GetPetSummaryOptions("example"));
    }
}
```

### `getPetTag`

`GET /pet/{petId}/tag/{tagName}`

Get a tag for a pet

```java file
import com.example.petstore.Client;

class GetPetTagExample {
    static void call(Client client) {
        client.pet.getPetTag(1L, "example");
    }
}
```

### `getStagingPetInfo`

`GET /pet/{petId}/staging`

Get staging pet info

```java file
import com.example.petstore.Client;

class GetStagingPetInfoExample {
    static void call(Client client) {
        client.pet.getStagingPetInfo(1L);
    }
}
```

### `listPetArchive`

`GET /pet/archive`

Lists archived pets; it looks paged, and the generator option says it is not

```java file
import com.example.petstore.Client;

class ListPetArchiveExample {
    static void call(Client client) {
        client.pet.listPetArchive();
    }
}
```

### `listPetCatalog`

`GET /pet/catalog`

Lists the pet catalog one page at a time with a next-cursor token

```java file
import com.example.petstore.Client;

class ListPetCatalogExample {
    static void call(Client client) {
        client.pet.listPetCatalog();
    }
}
```

### `listPetEvents`

`GET /pet/events`

Lists pet events; only the generator option says it is paged

```java file
import com.example.petstore.Client;

class ListPetEventsExample {
    static void call(Client client) {
        client.pet.listPetEvents();
    }
}
```

### `listPetFeed`

`GET /pet/feed`

Lists the pet feed one page at a time with a Link header

```java file
import com.example.petstore.Client;

class ListPetFeedExample {
    static void call(Client client) {
        client.pet.listPetFeed();
    }
}
```

### `listPetMatches`

`GET /pet/matches`

Finds pets and their owners; two lists make it ambiguous, so it is not paged

```java file
import com.example.petstore.Client;

class ListPetMatchesExample {
    static void call(Client client) {
        client.pet.listPetMatches();
    }
}
```

### `listPetNextUrl`

`GET /pet/next`

Lists pets with the URL of the next page in the body

```java file
import com.example.petstore.Client;

class ListPetNextUrlExample {
    static void call(Client client) {
        client.pet.listPetNextUrl();
    }
}
```

### `listPetNotes`

`GET /pet/notes`

Lists pet notes; the names are not a known cursor, a vendor hint says it is paged

```java file
import com.example.petstore.Client;

class ListPetNotesExample {
    static void call(Client client) {
        client.pet.listPetNotes();
    }
}
```

### `listPetOffsets`

`GET /pet/offsets`

Lists pets by offset and limit; the list ends on an empty page

```java file
import com.example.petstore.Client;

class ListPetOffsetsExample {
    static void call(Client client) {
        client.pet.listPetOffsets();
    }
}
```

### `listPetPageNumbers`

`GET /pet/pages`

Lists pets one numbered page at a time; the list ends on an empty page

```java file
import com.example.petstore.Client;

class ListPetPageNumbersExample {
    static void call(Client client) {
        client.pet.listPetPageNumbers();
    }
}
```

### `listPetsAfter`

`GET /pet/after`

Lists pets after the id of the last one; the has_more flag says when the list ends

```java file
import com.example.petstore.Client;

class ListPetsAfterExample {
    static void call(Client client) {
        client.pet.listPetsAfter();
    }
}
```

### `postNote`

`POST /notes`

Post a note in either JSON or XML

```java file
import com.example.petstore.Client;
import com.example.petstore.models.PostNoteRequest;

class PostNoteExample {
    static void call(Client client) {
        client.pet.postNote(PostNoteRequest.builder().text("example").build());
    }
}
```

### `postNoteXml`

`POST /notes`

Post a note in either JSON or XML

```java file
import com.example.petstore.Client;
import com.example.petstore.models.PostNoteRequest;

class PostNoteXmlExample {
    static void call(Client client) {
        client.pet.postNoteXml(PostNoteRequest.builder().text("example").build());
    }
}
```

### `readPetAsMachine`

`GET /pet/{petId}/machine-read`

Reads a pet as a machine client

```java file
import com.example.petstore.Client;

class ReadPetAsMachineExample {
    static void call(Client client) {
        client.pet.readPetAsMachine(1L);
    }
}
```

### `recordPetCatalogEntry`

`POST /pet/{petId}/catalog-entries`

Records a catalog entry whose model name is long enough to exceed 140 columns when fully qualified

```java file
import com.example.petstore.Client;
import com.example.petstore.models.PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields;

class RecordPetCatalogEntryExample {
    static void call(Client client) {
        client.pet.recordPetCatalogEntry(1L, PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields.builder().build());
    }
}
```

### `registerPetWebhook`

`POST /pet/{petId}/webhooks`

Registers a callback for a pet, with a uri query parameter and a required uri form field

```java file
import com.example.petstore.Client;
import com.example.petstore.api.options.RegisterPetWebhookOptions;
import java.net.URI;

class RegisterPetWebhookExample {
    static void call(Client client) {
        client.pet.registerPetWebhook(1L, new RegisterPetWebhookOptions(URI.create("https://example.com"), URI.create("https://example.com")));
    }
}
```

### `schedulePetReminder`

`POST /pet/{petId}/reminder`

Schedule a reminder for a pet

```java file
import com.example.petstore.Client;
import com.example.petstore.api.options.SchedulePetReminderOptions;

class SchedulePetReminderExample {
    static void call(Client client) {
        client.pet.schedulePetReminder(1L, new SchedulePetReminderOptions("example"), null);
    }
}
```

### `searchPetsByOwner`

`GET /pet/search`

Searches pets by owner; a required query sits beside optional array filters, and the list is paged

```java file
import com.example.petstore.Client;
import com.example.petstore.api.options.SearchPetsByOwnerOptions;

class SearchPetsByOwnerExample {
    static void call(Client client) {
        client.pet.searchPetsByOwner(new SearchPetsByOwnerOptions("Ada"));
    }
}
```

### `setPetAvatar`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```java file
import com.example.petstore.Client;
import com.example.petstore.models.SetPetAvatarRequest;
import java.util.Base64;

class SetPetAvatarExample {
    static void call(Client client) {
        client.pet.setPetAvatar(1L, SetPetAvatarRequest.builder().data(Base64.getDecoder().decode("ZXhhbXBsZQ==")).mimeType("image/jpeg").build());
    }
}
```

### `setPetAvatarJpeg`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```java file
import com.example.petstore.Client;
import com.example.petstore.BodySource;

class SetPetAvatarJpegExample {
    static void call(Client client, BodySource body) {
        client.pet.setPetAvatarJpeg(1L, body);
    }
}
```

### `setPetAvatarPng`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```java file
import com.example.petstore.Client;
import com.example.petstore.BodySource;

class SetPetAvatarPngExample {
    static void call(Client client, BodySource body) {
        client.pet.setPetAvatarPng(1L, body);
    }
}
```

### `setPetAvatarThumbnail`

`PUT /pet/{petId}/avatar/thumbnail`

Set the pet's avatar thumbnail as base64

```java file
import com.example.petstore.Client;
import com.example.petstore.models.SetPetAvatarThumbnailRequest;

class SetPetAvatarThumbnailExample {
    static void call(Client client, SetPetAvatarThumbnailRequest setPetAvatarThumbnailRequest) {
        client.pet.setPetAvatarThumbnail(1L, setPetAvatarThumbnailRequest);
    }
}
```

### `setPetPreferences`

`POST /pet/{petId}/preferences`

Update a pet's notification preferences

```java file
import com.example.petstore.Client;
import com.example.petstore.api.options.SetPetPreferencesOptions;

class SetPetPreferencesExample {
    static void call(Client client) {
        client.pet.setPetPreferences(1L, new SetPetPreferencesOptions("example"));
    }
}
```

### `updatePet`

`PUT /pet/{petId}`

Update an existing pet

```java file
import com.example.petstore.Client;
import com.example.petstore.models.Pet;
import java.util.Set;

class UpdatePetExample {
    static void call(Client client) {
        client.pet.updatePet(1L, Pet.builder().name("doggie").photoUrls(Set.of("example")).build());
    }
}
```

### `updatePetProfile`

`PATCH /pet/{petId}/profile`

Update a part of a pet's profile

```java file
import com.example.petstore.Client;
import com.example.petstore.models.PetProfileUpdate;

class UpdatePetProfileExample {
    static void call(Client client) {
        client.pet.updatePetProfile(1L, PetProfileUpdate.builder().build());
    }
}
```

### `uploadPetCertificate`

`POST /pet/{petId}/certificate`

Upload the pet's adoption certificate

```java file
import com.example.petstore.Client;
import com.example.petstore.BodySource;
import com.example.petstore.api.options.UploadPetCertificateOptions;

class UploadPetCertificateExample {
    static void call(Client client, BodySource file) {
        client.pet.uploadPetCertificate(1L, new UploadPetCertificateOptions(file));
    }
}
```

### `uploadPetDocument`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```java file
import com.example.petstore.Client;
import com.example.petstore.BodySource;
import com.example.petstore.api.options.UploadPetDocumentOptions;

class UploadPetDocumentExample {
    static void call(Client client, BodySource file) {
        client.pet.uploadPetDocument(1L, new UploadPetDocumentOptions(file));
    }
}
```

### `uploadPetDocumentOctet`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```java file
import com.example.petstore.Client;
import com.example.petstore.BodySource;

class UploadPetDocumentOctetExample {
    static void call(Client client, BodySource body) {
        client.pet.uploadPetDocumentOctet(1L, body);
    }
}
```

### `uploadPetScan`

`PUT /pet/{petId}/scan`

Upload a scan of the pet's paperwork

```java file
import com.example.petstore.Client;
import com.example.petstore.BodySource;

class UploadPetScanExample {
    static void call(Client client, BodySource body) {
        try (var stream = client.pet.uploadPetScan(1L, body)) {
            System.out.println(stream.getStatusCode());
        }
    }
}
```

## `client.problems`

### `getFallback`

`GET /fallbacks/{fallbackId}`

Read a fallback, declaring a default response

```java file
import com.example.petstore.Client;

class GetFallbackExample {
    static void call(Client client) {
        client.problems.getFallback("example");
    }
}
```

### `getMember`

`GET /members/{memberId}`

Read a member, declaring a 404 with a different schema

```java file
import com.example.petstore.Client;

class GetMemberExample {
    static void call(Client client) {
        client.problems.getMember("example");
    }
}
```

### `getProject`

`GET /projects/{projectId}`

Read a project, declaring a 404 with its own schema

```java file
import com.example.petstore.Client;

class GetProjectExample {
    static void call(Client client) {
        client.problems.getProject("example");
    }
}
```

### `getRange`

`GET /ranges/{rangeId}`

Read a range, declaring one schema for every 4XX status

```java file
import com.example.petstore.Client;

class GetRangeExample {
    static void call(Client client) {
        client.problems.getRange("example");
    }
}
```

### `getUpstream`

`GET /upstreams/{upstreamId}`

Read an upstream, declaring one schema for every 5XX status

```java file
import com.example.petstore.Client;

class GetUpstreamExample {
    static void call(Client client) {
        client.problems.getUpstream("example");
    }
}
```

### `takeLock`

`PUT /locks/{lockId}`

Take a lock, declaring one schema under two statuses

```java file
import com.example.petstore.Client;

class TakeLockExample {
    static void call(Client client) {
        client.problems.takeLock("example");
    }
}
```

## `client.store`

### `auditShelves`

`GET /store/shelf-audit`

Audit the shelves, answering with the slots or with a task that was accepted

```java file
import com.example.petstore.Client;

class AuditShelvesExample {
    static void call(Client client) {
        client.store.auditShelves();
    }
}
```

### `auditr153`

`GET /store/tickets/audits`

Checks the ticket audit log

```java file
import com.example.petstore.Client;

class AUDITR153Example {
    static void call(Client client) {
        client.store.auditr153();
    }
}
```

### `countShelves`

`GET /store/shelf-count`

Count the shelves, answering with the counts or with a task that was accepted

```java file
import com.example.petstore.Client;

class CountShelvesExample {
    static void call(Client client) {
        client.store.countShelves();
    }
}
```

### `createAccount`

`POST /store/account`

Create an account

```java file
import com.example.petstore.Client;
import com.example.petstore.models.Account;

class CreateAccountExample {
    static void call(Client client) {
        client.store.createAccount(Account.builder().username("example").build());
    }
}
```

### `deleteOrder`

`DELETE /store/order/{orderId}`

Delete purchase order by ID

```java file
import com.example.petstore.Client;

class DeleteOrderExample {
    static void call(Client client) {
        client.store.deleteOrder(1L);
    }
}
```

### `exportOrderLinesStream`

`GET /store/orders/lines`

Exports every order as JSON Lines, with an item schema beside the array schema

```java file
import com.example.petstore.Client;

class ExportOrderLinesStreamExample {
    static void call(Client client) {
        try (var feed = client.store.exportOrderLinesStream(null)) {
            while (feed.hasNext()) {
                System.out.println(feed.next());
            }
        }
    }
}
```

### `exportOrderPartsStream`

`GET /store/orders/parts`

Exports every order as a multipart/mixed body, one order per part

```java file
import com.example.petstore.Client;

class ExportOrderPartsStreamExample {
    static void call(Client client) {
        try (var feed = client.store.exportOrderPartsStream(null)) {
            while (feed.hasNext()) {
                System.out.println(feed.next());
            }
        }
    }
}
```

### `exportOrdersStream`

`GET /store/orders/export`

Exports every order as JSON Lines

```java file
import com.example.petstore.Client;

class ExportOrdersStreamExample {
    static void call(Client client) {
        try (var feed = client.store.exportOrdersStream(null)) {
            while (feed.hasNext()) {
                System.out.println(feed.next());
            }
        }
    }
}
```

### `exportOrdersSequenceStream`

`GET /store/orders/sequence`

Exports every order as a JSON text sequence

```java file
import com.example.petstore.Client;

class ExportOrdersSequenceStreamExample {
    static void call(Client client) {
        try (var feed = client.store.exportOrdersSequenceStream(null)) {
            while (feed.hasNext()) {
                System.out.println(feed.next());
            }
        }
    }
}
```

### `exportShelves`

`GET /store/shelf-export`

Export the shelves, answering with the file or with the receipt of an export that was accepted

```java file
import com.example.petstore.Client;

class ExportShelvesExample {
    static void call(Client client) {
        client.store.exportShelves();
    }
}
```

### `followOrders`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```java file
import com.example.petstore.Client;

class FollowOrdersExample {
    static void call(Client client) {
        client.store.followOrders();
    }
}
```

### `followOrdersStream`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```java file
import com.example.petstore.Client;

class FollowOrdersStreamExample {
    static void call(Client client) {
        try (var feed = client.store.followOrdersStream(null)) {
            while (feed.hasNext()) {
                System.out.println(feed.next());
            }
        }
    }
}
```

### `getAuditTrail`

`GET /store/audit`

Read the audit trail, which needs a bearer token and an API key together

```java file
import com.example.petstore.Client;

class GetAuditTrailExample {
    static void call(Client client) {
        client.store.getAuditTrail();
    }
}
```

### `getBySwatch`

`GET /store/by-swatch/{pathSwatch}`

Echoes a swatch supplied via path, query and header parameters.

```java file
import com.example.petstore.Client;
import com.example.petstore.models.Swatch;

class GetBySwatchExample {
    static void call(Client client) {
        client.store.getBySwatch(Swatch.RED);
    }
}
```

### `getDefaults`

`GET /store/defaults`

Returns a model exercising schema defaults on deserialize.

```java file
import com.example.petstore.Client;

class GetDefaultsExample {
    static void call(Client client) {
        client.store.getDefaults();
    }
}
```

### `getDepartment`

`GET /store/department`

Returns a department (mutual-recursion codegen fixture).

```java file
import com.example.petstore.Client;

class GetDepartmentExample {
    static void call(Client client) {
        client.store.getDepartment();
    }
}
```

### `getGroupedCategories`

`GET /store/grouped-categories`

Returns categories grouped into an array of string-keyed maps.

```java file
import com.example.petstore.Client;

class GetGroupedCategoriesExample {
    static void call(Client client) {
        client.store.getGroupedCategories();
    }
}
```

### `getInventory`

`GET /store/inventory`

Returns pet inventories by status

```java file
import com.example.petstore.Client;

class GetInventoryExample {
    static void call(Client client) {
        client.store.getInventory();
    }
}
```

### `getLedgerEntry`

`GET /store/ledgers/{accountId}/{path}`

Read a ledger entry, whose path parameter is named like a local of the generated method

```java file
import com.example.petstore.Client;

class GetLedgerEntryExample {
    static void call(Client client) {
        client.store.getLedgerEntry("example", "example");
    }
}
```

### `getMatrix`

`GET /store/matrix`

Returns a matrix as an array of integer arrays.

```java file
import com.example.petstore.Client;

class GetMatrixExample {
    static void call(Client client) {
        client.store.getMatrix();
    }
}
```

### `getMemo`

`GET /store/memos/{memoId}`

Reads a memo from the server its path declares

```java file
import com.example.petstore.Client;

class GetMemoExample {
    static void call(Client client) {
        client.store.getMemo("m1");
    }
}
```

### `getNativeAmount`

`GET /store/native-values/amount`

Reads one exact decimal as the whole response body.

```java file
import com.example.petstore.Client;

class GetNativeAmountExample {
    static void call(Client client) {
        client.store.getNativeAmount();
    }
}
```

### `getNativeValues`

`GET /store/native-values`

Reads values of the formats the SDKs type natively.

```java file
import com.example.petstore.Client;

class GetNativeValuesExample {
    static void call(Client client) {
        client.store.getNativeValues();
    }
}
```

### `getOrderById`

`GET /store/order/{orderId}`

Find purchase order by ID

```java file
import com.example.petstore.Client;

class GetOrderByIdExample {
    static void call(Client client) {
        client.store.getOrderById(1L);
    }
}
```

### `getOrderByTrackingId`

`GET /store/order/by-tracking/{trackingId}`

Find purchase order by tracking id

```java file
import com.example.petstore.Client;
import com.example.petstore.api.options.GetOrderByTrackingIdOptions;
import java.time.OffsetDateTime;
import java.util.UUID;

class GetOrderByTrackingIdExample {
    static void call(Client client) {
        client.store.getOrderByTrackingId(UUID.fromString("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), new GetOrderByTrackingIdOptions(UUID.fromString("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), OffsetDateTime.parse("2026-01-31T12:30:45Z")));
    }
}
```

### `getStockItem`

`GET /store/stock-item`

Returns a stock item exercising int-enum, non-lowercase enum and nested-container fields.

```java file
import com.example.petstore.Client;

class GetStockItemExample {
    static void call(Client client) {
        client.store.getStockItem();
    }
}
```

### `getSwatch`

`GET /store/swatch`

Returns a bare enum (value-type response codegen fixture).

```java file
import com.example.petstore.Client;

class GetSwatchExample {
    static void call(Client client) {
        client.store.getSwatch();
    }
}
```

### `getSwatchGroups`

`GET /store/swatch-groups`

Returns swatches grouped as an array of string-keyed enum maps.

```java file
import com.example.petstore.Client;

class GetSwatchGroupsExample {
    static void call(Client client) {
        client.store.getSwatchGroups();
    }
}
```

### `getTimestampGroups`

`GET /store/timestamp-groups`

Returns timestamps grouped as an array of string-keyed maps.

```java file
import com.example.petstore.Client;

class GetTimestampGroupsExample {
    static void call(Client client) {
        client.store.getTimestampGroups();
    }
}
```

### `getTree`

`GET /store/tree`

Returns a self-referential tree (recursive-type codegen fixture)

```java file
import com.example.petstore.Client;

class GetTreeExample {
    static void call(Client client) {
        client.store.getTree();
    }
}
```

### `getWorkspace`

`GET /store/workspaces/{quote}`

Reads a workspace

```java file
import com.example.petstore.Client;
import com.example.petstore.api.options.GetWorkspaceOptions;
import com.example.petstore.models.GetWorkspaceWindowParameter;

class GetWorkspaceExample {
    static void call(Client client) {
        client.store.getWorkspace("example", new GetWorkspaceOptions(GetWorkspaceWindowParameter.builder().from("example").build()));
    }
}
```

### `headMemo`

`HEAD /store/memos/{memoId}/revisions`

Checks that a memo exists with a HEAD request

```java file
import com.example.petstore.Client;

class HeadMemoExample {
    static void call(Client client) {
        client.store.headMemo("m1");
    }
}
```

### `listNativeAmounts`

`GET /store/native-values/amounts`

Reads a list of exact decimals as the whole response body.

```java file
import com.example.petstore.Client;

class ListNativeAmountsExample {
    static void call(Client client) {
        client.store.listNativeAmounts();
    }
}
```

### `lookupAccount`

`GET /store/account/lookup`

Looks an account up by a password-formatted query and header value

```java file
import com.example.petstore.Client;
import com.example.petstore.SecretString;
import com.example.petstore.api.options.LookupAccountOptions;

class LookupAccountExample {
    static void call(Client client, SecretString passphrase) {
        client.store.lookupAccount(new LookupAccountOptions(passphrase));
    }
}
```

### `optionsMemo`

`OPTIONS /store/memos/{memoId}/revisions`

Lists the methods a memo accepts with an OPTIONS request

```java file
import com.example.petstore.Client;

class OptionsMemoExample {
    static void call(Client client) {
        client.store.optionsMemo("m1");
    }
}
```

### `patchMemo`

`PATCH /store/memos/{memoId}/revisions`

Changes a memo with a PATCH request

```java file
import com.example.petstore.Client;
import com.example.petstore.models.Memo;

class PatchMemoExample {
    static void call(Client client) {
        client.store.patchMemo("m1", Memo.builder().memoId("example").build());
    }
}
```

### `placeOrder`

`POST /store/order`

Place an order for a pet

```java file
import com.example.petstore.Client;

class PlaceOrderExample {
    static void call(Client client) {
        client.store.placeOrder();
    }
}
```

### `planShelves`

`POST /store/shelf-plan`

Plan the shelves

```java file
import com.example.petstore.Client;
import com.example.petstore.api.options.PlanShelvesOptions;
import com.example.petstore.models.ShelfSlot;
import java.util.Map;

class PlanShelvesExample {
    static void call(Client client) {
        client.store.planShelves(new PlanShelvesOptions(Map.ofEntries(Map.entry("key", ShelfSlot.builder().build()))));
    }
}
```

### `reserveStock`

`POST /store/reservation`

Reserve stock, answering with the existing or a new reservation

```java file
import com.example.petstore.Client;

class ReserveStockExample {
    static void call(Client client) {
        client.store.reserveStock();
    }
}
```

### `searchStore`

`GET /store/search`

Searches the store; exercises content-encoded, Set and time-of-day parameters.

```java file
import com.example.petstore.Client;

class SearchStoreExample {
    static void call(Client client) {
        client.store.searchStore();
    }
}
```

### `submitAllowance`

`POST /store/allowance`

Submit an allowance whose schema uses every validation keyword

```java file
import com.example.petstore.Client;
import com.example.petstore.models.Allowance;

class SubmitAllowanceExample {
    static void call(Client client) {
        client.store.submitAllowance(Allowance.builder().build());
    }
}
```

### `submitTicket`

`POST /store/tickets`

Submits a support ticket

```java file
import com.example.petstore.Client;
import com.example.petstore.models.SubmitTicket;

class SubmitTicketExample {
    static void call(Client client) {
        client.store.submitTicket(SubmitTicket.builder().subject("Broken latch").build());
    }
}
```

### `submitTicket_0`

`POST /store/tickets/resubmissions`

Submits the last ticket again

```java file
import com.example.petstore.Client;

class SubmitTicket0Example {
    static void call(Client client) {
        client.store.submitTicket_0();
    }
}
```

### `ticketsSettings`

`GET /store/tickets/settings/{ticketCode}`

Reads the settings of a ticket

```java file
import com.example.petstore.Client;

class TicketsSettingsExample {
    static void call(Client client, String ticketCode) {
        client.store.ticketsSettings(ticketCode);
    }
}
```

### `traceMemo`

`TRACE /store/memos/{memoId}/revisions`

Echoes a memo request with a TRACE request

```java file
import com.example.petstore.Client;

class TraceMemoExample {
    static void call(Client client) {
        client.store.traceMemo("m1");
    }
}
```

### `watchNoticesStream`

`GET /store/notices`

Streams plain text notices as server-sent events

```java file
import com.example.petstore.Client;

class WatchNoticesStreamExample {
    static void call(Client client) {
        try (var feed = client.store.watchNoticesStream(null)) {
            while (feed.hasNext()) {
                System.out.println(feed.next());
            }
        }
    }
}
```

### `watchOrderEnvelopesStream`

`GET /store/orders/envelopes`

Streams order changes as server-sent events whose data is JSON

```java file
import com.example.petstore.Client;

class WatchOrderEnvelopesStreamExample {
    static void call(Client client) {
        try (var feed = client.store.watchOrderEnvelopesStream(null)) {
            while (feed.hasNext()) {
                System.out.println(feed.next());
            }
        }
    }
}
```

### `watchOrdersStream`

`GET /store/orders/events`

Streams order changes as server-sent events

```java file
import com.example.petstore.Client;

class WatchOrdersStreamExample {
    static void call(Client client) {
        try (var feed = client.store.watchOrdersStream(null)) {
            while (feed.hasNext()) {
                System.out.println(feed.next());
            }
        }
    }
}
```

## `client.tasks`

### `getCurrentTask`

`GET /tasks/current`

```java file
import com.example.petstore.Client;

class GetCurrentTaskExample {
    static void call(Client client) {
        client.tasks.getCurrentTask();
    }
}
```
