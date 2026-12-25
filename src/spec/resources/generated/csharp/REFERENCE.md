# Swagger Petstore - OpenAPI 3.0 SDK - API reference

Every operation of the API, with an example that passes what the operation requires. Each example is a function that takes the client the [README](README.md) builds. A value no example can make up, such as a file, is an argument of that function. The optional parameters and the per-call settings of an operation are described in its documentation comment.

## `client.Adoptions`

### `CreateAdoption`

`POST /adoptions`

Create an adoption request

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class CreateAdoptionExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Adoptions.CreateAdoptionAsync(new Adoption { Id = Guid.Parse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), PetId = 1L, AdoptedAt = DateTimeOffset.Parse("2026-01-31T12:30:45Z", System.Globalization.CultureInfo.InvariantCulture), HomeVisit = true, Status = Adoption.StatusEnum.Pending });
    }
}
```

### `FindPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use ListPetCatalogAsync instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `GetAdoption`

`GET /adoptions/{adoptionId}`

Fetch the decision on an adoption

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetAdoptionExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Adoptions.GetAdoptionAsync(Guid.Parse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"));
    }
}
```

### `UploadAdoptionContract`

`PUT /adoptions/{adoptionId}/contract`

Upload the signed adoption contract

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class UploadAdoptionContractExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client, BodySource body)
    {
        await client.Adoptions.UploadAdoptionContractAsync(Guid.Parse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), body);
    }
}
```

## `client.Documents`

### `SearchDocuments`

`GET /search/documents`

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class SearchDocumentsExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Documents.SearchDocumentsAsync();
    }
}
```

## `client.Health`

### `PingHealth`

`GET /health/ping`

Reports that the service is up, with a body that names no model

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class PingHealthExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Health.PingHealthAsync();
    }
}
```

### `ProbeHealth`

`GET /health/probe/{probe}`

Probes one component, whose path parameter is an inline union with no schema name

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ProbeHealthExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Health.ProbeHealthAsync(new ProbeHealthProbeParameter((object)"example"));
    }
}
```

## `client.Notices`

### `AcknowledgeNotice`

`POST /notices/acknowledgement`

Acknowledge a notice

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class AcknowledgeNoticeExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Notices.AcknowledgeNoticeAsync();
    }
}
```

### `AttachNoticeImage`

`PUT /notices/attachment`

Attach an image to the notice board

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class AttachNoticeImageExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client, BodySource body)
    {
        await client.Notices.AttachNoticeImageAsync(body);
    }
}
```

## `client.Pet`

### `AddPet`

`POST /pet`

Add a new pet to the store

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class AddPetExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.AddPetAsync(new Pet { Name = "doggie", PhotoUrls = ["example"] });
    }
}
```

### `AddPetLabel`

`POST /pet/{petId}/label`

Add a label to a pet

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class AddPetLabelExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.AddPetLabelAsync(1L, new PetLabel { Label = "vaccinated" });
    }
}
```

### `AddPetLabelForm`

`POST /pet/{petId}/label`

Add a label to a pet

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class AddPetLabelFormExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.AddPetLabelFormAsync(1L, options: new AddPetLabelFormOptions { Label = "vaccinated" });
    }
}
```

### `AddPetPhotos`

`POST /pet/{petId}/photos`

Add photos to the pet's gallery

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class AddPetPhotosExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client, List<BodySource> files)
    {
        await client.Pet.AddPetPhotosAsync(1L, options: new AddPetPhotosOptions { Files = files, Metadata = new PhotoMetadata() });
    }
}
```

### `AddPetTreatment`

`POST /pet/{petId}/treatment`

Record a treatment for a pet

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class AddPetTreatmentExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client, PetTreatment petTreatment)
    {
        await client.Pet.AddPetTreatmentAsync(1L, petTreatment);
    }
}
```

### `AppendPetNote`

`POST /pet/{petId}/notes/append`

Appends a note to a pet, where every option is optional and the body is a form

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class AppendPetNoteExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.AppendPetNoteAsync(1L);
    }
}
```

### `AttachPetFiles`

`POST /pet/{petId}/attachments`

Attach files in a multipart/mixed request

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class AttachPetFilesExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client, BodySource file)
    {
        await client.Pet.AttachPetFilesAsync(1L, options: new AttachPetFilesOptions { File = file });
    }
}
```

### `AttachPetImage`

`POST /pet/{petId}/images`

Upload an image whose content type the caller chooses

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class AttachPetImageExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client, BodySource image)
    {
        await client.Pet.AttachPetImageAsync(1L, options: new AttachPetImageOptions { Image = image });
    }
}
```

### `CreateAdoption`

`POST /adoptions`

Create an adoption request

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class CreateAdoptionExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.CreateAdoptionAsync(new Adoption { Id = Guid.Parse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), PetId = 1L, AdoptedAt = DateTimeOffset.Parse("2026-01-31T12:30:45Z", System.Globalization.CultureInfo.InvariantCulture), HomeVisit = true, Status = Adoption.StatusEnum.Pending });
    }
}
```

### `DeletePet`

`DELETE /pet/{petId}`

Deletes a pet

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class DeletePetExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.DeletePetAsync(1L);
    }
}
```

### `DownloadPetDocument`

`GET /pet/{petId}/documents/{documentId}`

Download a vet document

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class DownloadPetDocumentExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await using var stream = await client.Pet.DownloadPetDocumentAsync(1L, 1L);
        Console.WriteLine(stream.StatusCode);
    }
}
```

### `FindPetsBornOn`

`GET /pet/born-on/{bornOn}`

List pets born on a given date

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class FindPetsBornOnExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.FindPetsBornOnAsync(DateOnly.Parse("2026-01-31", System.Globalization.CultureInfo.InvariantCulture));
    }
}
```

### `FindPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use ListPetCatalogAsync instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `GetExternalPetInfo`

`GET /pet/{petId}/external`

Get external pet info

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetExternalPetInfoExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.GetExternalPetInfoAsync(1L);
    }
}
```

### `GetMultiServerPetInfo`

`GET /pet/{petId}/multi`

Get multi-server pet info

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetMultiServerPetInfoExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.GetMultiServerPetInfoAsync(1L);
    }
}
```

### `GetPetAvatar`

`GET /pet/{petId}/avatar`

Get the pet's profile photo

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetPetAvatarExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await using var stream = await client.Pet.GetPetAvatarAsync(1L);
        Console.WriteLine(stream.StatusCode);
    }
}
```

### `GetPetAvatarThumbnail`

`GET /pet/{petId}/avatar/thumbnail`

Get the pet's avatar thumbnail as base64

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetPetAvatarThumbnailExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.GetPetAvatarThumbnailAsync(1L);
    }
}
```

### `GetPetById`

`GET /pet/{petId}`

Find pet by ID

Deprecated: This operation is deprecated.

### `GetPetByName`

`GET /pet/byName/{name}`

Look up a pet by name (simple string path param + required query)

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetPetByNameExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.GetPetByNameAsync("example", options: new GetPetByNameOptions { Category = "example", XCorrelationId = "example" });
    }
}
```

### `GetPetByNote`

`GET /pet/byNote`

Look up a pet by note (required query parameters whose value may be null)

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetPetByNoteExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.GetPetByNoteAsync(options: new GetPetByNoteOptions { Note = "example", Rank = 1L });
    }
}
```

### `GetPetPassport`

`GET /pet/{petId}/passport`

Get the pet's passport

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetPetPassportExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.GetPetPassportAsync(1L);
    }
}
```

### `GetPetPhoto`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetPetPhotoExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await using var stream = await client.Pet.GetPetPhotoAsync(1L, 1L);
        Console.WriteLine(stream.StatusCode);
    }
}
```

### `GetPetPhotoJpeg`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetPetPhotoJpegExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await using var stream = await client.Pet.GetPetPhotoJpegAsync(1L, 1L);
        Console.WriteLine(stream.StatusCode);
    }
}
```

### `GetPetPhotoPng`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetPetPhotoPngExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await using var stream = await client.Pet.GetPetPhotoPngAsync(1L, 1L);
        Console.WriteLine(stream.StatusCode);
    }
}
```

### `GetPetSummary`

`GET /pet/{petId}/summary/{asOf}`

Get a <plain> "text" summary & it's short

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetPetSummaryExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.GetPetSummaryAsync(1L, DateOnly.Parse("2026-01-31", System.Globalization.CultureInfo.InvariantCulture), options: new GetPetSummaryOptions { Session = "example" });
    }
}
```

### `GetPetTag`

`GET /pet/{petId}/tag/{tagName}`

Get a tag for a pet

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetPetTagExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.GetPetTagAsync(1L, "example");
    }
}
```

### `GetStagingPetInfo`

`GET /pet/{petId}/staging`

Get staging pet info

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetStagingPetInfoExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.GetStagingPetInfoAsync(1L);
    }
}
```

### `ListPetArchive`

`GET /pet/archive`

Lists archived pets; it looks paged, and the generator option says it is not

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ListPetArchiveExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.ListPetArchiveAsync();
    }
}
```

### `ListPetCatalog`

`GET /pet/catalog`

Lists the pet catalog one page at a time with a next-cursor token

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ListPetCatalogExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.ListPetCatalogAsync();
    }
}
```

### `ListPetEvents`

`GET /pet/events`

Lists pet events; only the generator option says it is paged

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ListPetEventsExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.ListPetEventsAsync();
    }
}
```

### `ListPetFeed`

`GET /pet/feed`

Lists the pet feed one page at a time with a Link header

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ListPetFeedExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.ListPetFeedAsync();
    }
}
```

### `ListPetMatches`

`GET /pet/matches`

Finds pets and their owners; two lists make it ambiguous, so it is not paged

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ListPetMatchesExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.ListPetMatchesAsync();
    }
}
```

### `ListPetNextUrl`

`GET /pet/next`

Lists pets with the URL of the next page in the body

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ListPetNextUrlExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.ListPetNextUrlAsync();
    }
}
```

### `ListPetNotes`

`GET /pet/notes`

Lists pet notes; the names are not a known cursor, a vendor hint says it is paged

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ListPetNotesExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.ListPetNotesAsync();
    }
}
```

### `ListPetOffsets`

`GET /pet/offsets`

Lists pets by offset and limit; the list ends on an empty page

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ListPetOffsetsExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.ListPetOffsetsAsync();
    }
}
```

### `ListPetPageNumbers`

`GET /pet/pages`

Lists pets one numbered page at a time; the list ends on an empty page

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ListPetPageNumbersExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.ListPetPageNumbersAsync();
    }
}
```

### `ListPetsAfter`

`GET /pet/after`

Lists pets after the id of the last one; the has_more flag says when the list ends

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ListPetsAfterExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.ListPetsAfterAsync();
    }
}
```

### `PostNote`

`POST /notes`

Post a note in either JSON or XML

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class PostNoteExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.PostNoteAsync(new PostNoteRequest { Text = "example" });
    }
}
```

### `PostNoteXml`

`POST /notes`

Post a note in either JSON or XML

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class PostNoteXmlExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.PostNoteXmlAsync(new PostNoteRequest { Text = "example" });
    }
}
```

### `ReadPetAsMachine`

`GET /pet/{petId}/machine-read`

Reads a pet as a machine client

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ReadPetAsMachineExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.ReadPetAsMachineAsync(1L);
    }
}
```

### `RecordPetCatalogEntry`

`POST /pet/{petId}/catalog-entries`

Records a catalog entry whose model name is long enough to exceed 140 columns when fully qualified

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class RecordPetCatalogEntryExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.RecordPetCatalogEntryAsync(1L, new PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields());
    }
}
```

### `RegisterPetWebhook`

`POST /pet/{petId}/webhooks`

Registers a callback for a pet, with a uri query parameter and a required uri form field

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class RegisterPetWebhookExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.RegisterPetWebhookAsync(1L, options: new RegisterPetWebhookOptions { CallbackUri = new Uri("https://example.com"), Url = new Uri("https://example.com") });
    }
}
```

### `SchedulePetReminder`

`POST /pet/{petId}/reminder`

Schedule a reminder for a pet

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class SchedulePetReminderExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.SchedulePetReminderAsync(1L, options: new SchedulePetReminderOptions { Channel = "example" }, petLabel: null);
    }
}
```

### `SearchPetsByOwner`

`GET /pet/search`

Searches pets by owner; a required query sits beside optional array filters, and the list is paged

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class SearchPetsByOwnerExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.SearchPetsByOwnerAsync(options: new SearchPetsByOwnerOptions { Owner = "Ada" });
    }
}
```

### `SetPetAvatar`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class SetPetAvatarExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.SetPetAvatarAsync(1L, new SetPetAvatarRequest { Data = Convert.FromBase64String("ZXhhbXBsZQ=="), MimeType = "image/jpeg" });
    }
}
```

### `SetPetAvatarJpeg`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class SetPetAvatarJpegExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client, BodySource body)
    {
        await client.Pet.SetPetAvatarJpegAsync(1L, body);
    }
}
```

### `SetPetAvatarPng`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class SetPetAvatarPngExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client, BodySource body)
    {
        await client.Pet.SetPetAvatarPngAsync(1L, body);
    }
}
```

### `SetPetAvatarThumbnail`

`PUT /pet/{petId}/avatar/thumbnail`

Set the pet's avatar thumbnail as base64

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class SetPetAvatarThumbnailExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client, SetPetAvatarThumbnailRequest setPetAvatarThumbnailRequest)
    {
        await client.Pet.SetPetAvatarThumbnailAsync(1L, setPetAvatarThumbnailRequest);
    }
}
```

### `SetPetPreferences`

`POST /pet/{petId}/preferences`

Update a pet's notification preferences

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class SetPetPreferencesExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.SetPetPreferencesAsync(1L, options: new SetPetPreferencesOptions { Nickname = "example" });
    }
}
```

### `UpdatePet`

`PUT /pet/{petId}`

Update an existing pet

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class UpdatePetExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.UpdatePetAsync(1L, new Pet { Name = "doggie", PhotoUrls = ["example"] });
    }
}
```

### `UpdatePetProfile`

`PATCH /pet/{petId}/profile`

Update a part of a pet's profile

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class UpdatePetProfileExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Pet.UpdatePetProfileAsync(1L, new PetProfileUpdate());
    }
}
```

### `UploadPetCertificate`

`POST /pet/{petId}/certificate`

Upload the pet's adoption certificate

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class UploadPetCertificateExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client, BodySource file)
    {
        await client.Pet.UploadPetCertificateAsync(1L, options: new UploadPetCertificateOptions { File = file });
    }
}
```

### `UploadPetDocument`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class UploadPetDocumentExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client, BodySource file)
    {
        await client.Pet.UploadPetDocumentAsync(1L, options: new UploadPetDocumentOptions { File = file });
    }
}
```

### `UploadPetDocumentOctet`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class UploadPetDocumentOctetExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client, BodySource body)
    {
        await client.Pet.UploadPetDocumentOctetAsync(1L, body);
    }
}
```

### `UploadPetScan`

`PUT /pet/{petId}/scan`

Upload a scan of the pet's paperwork

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class UploadPetScanExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client, BodySource body)
    {
        await using var stream = await client.Pet.UploadPetScanAsync(1L, body);
        Console.WriteLine(stream.StatusCode);
    }
}
```

## `client.Problems`

### `GetFallback`

`GET /fallbacks/{fallbackId}`

Read a fallback, declaring a default response

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetFallbackExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Problems.GetFallbackAsync("example");
    }
}
```

### `GetMember`

`GET /members/{memberId}`

Read a member, declaring a 404 with a different schema

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetMemberExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Problems.GetMemberAsync("example");
    }
}
```

### `GetProject`

`GET /projects/{projectId}`

Read a project, declaring a 404 with its own schema

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetProjectExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Problems.GetProjectAsync("example");
    }
}
```

### `GetRange`

`GET /ranges/{rangeId}`

Read a range, declaring one schema for every 4XX status

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetRangeExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Problems.GetRangeAsync("example");
    }
}
```

### `GetUpstream`

`GET /upstreams/{upstreamId}`

Read an upstream, declaring one schema for every 5XX status

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetUpstreamExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Problems.GetUpstreamAsync("example");
    }
}
```

### `TakeLock`

`PUT /locks/{lockId}`

Take a lock, declaring one schema under two statuses

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class TakeLockExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Problems.TakeLockAsync("example");
    }
}
```

## `client.Store`

### `AUDITR153`

`GET /store/tickets/audits`

Checks the ticket audit log

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class AUDITR153Example
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.AUDITR153Async();
    }
}
```

### `AuditShelves`

`GET /store/shelf-audit`

Audit the shelves, answering with the slots or with a task that was accepted

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class AuditShelvesExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.AuditShelvesAsync();
    }
}
```

### `CountShelves`

`GET /store/shelf-count`

Count the shelves, answering with the counts or with a task that was accepted

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class CountShelvesExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.CountShelvesAsync();
    }
}
```

### `CreateAccount`

`POST /store/account`

Create an account

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class CreateAccountExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.CreateAccountAsync(new Account { Username = "example" });
    }
}
```

### `DeleteOrder`

`DELETE /store/order/{orderId}`

Delete purchase order by ID

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class DeleteOrderExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.DeleteOrderAsync(1L);
    }
}
```

### `ExportOrderLinesStream`

`GET /store/orders/lines`

Exports every order as JSON Lines, with an item schema beside the array schema

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ExportOrderLinesStreamExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await using var feed = await client.Store.ExportOrderLinesStreamAsync();
        await foreach (var item in feed)
        {
            Console.WriteLine(item);
        }
    }
}
```

### `ExportOrderPartsStream`

`GET /store/orders/parts`

Exports every order as a multipart/mixed body, one order per part

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ExportOrderPartsStreamExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await using var feed = await client.Store.ExportOrderPartsStreamAsync();
        await foreach (var item in feed)
        {
            Console.WriteLine(item);
        }
    }
}
```

### `ExportOrdersStream`

`GET /store/orders/export`

Exports every order as JSON Lines

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ExportOrdersStreamExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await using var feed = await client.Store.ExportOrdersStreamAsync();
        await foreach (var item in feed)
        {
            Console.WriteLine(item);
        }
    }
}
```

### `ExportOrdersSequenceStream`

`GET /store/orders/sequence`

Exports every order as a JSON text sequence

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ExportOrdersSequenceStreamExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await using var feed = await client.Store.ExportOrdersSequenceStreamAsync();
        await foreach (var item in feed)
        {
            Console.WriteLine(item);
        }
    }
}
```

### `ExportShelves`

`GET /store/shelf-export`

Export the shelves, answering with the file or with the receipt of an export that was accepted

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ExportShelvesExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.ExportShelvesAsync();
    }
}
```

### `FollowOrders`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class FollowOrdersExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.FollowOrdersAsync();
    }
}
```

### `FollowOrdersStream`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class FollowOrdersStreamExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await using var feed = await client.Store.FollowOrdersStreamAsync();
        await foreach (var item in feed)
        {
            Console.WriteLine(item);
        }
    }
}
```

### `GetAuditTrail`

`GET /store/audit`

Read the audit trail, which needs a bearer token and an API key together

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetAuditTrailExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetAuditTrailAsync();
    }
}
```

### `GetBySwatch`

`GET /store/by-swatch/{pathSwatch}`

Echoes a swatch supplied via path, query and header parameters.

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetBySwatchExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetBySwatchAsync(Swatch.Red);
    }
}
```

### `GetDefaults`

`GET /store/defaults`

Returns a model exercising schema defaults on deserialize.

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetDefaultsExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetDefaultsAsync();
    }
}
```

### `GetDepartment`

`GET /store/department`

Returns a department (mutual-recursion codegen fixture).

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetDepartmentExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetDepartmentAsync();
    }
}
```

### `GetGroupedCategories`

`GET /store/grouped-categories`

Returns categories grouped into an array of string-keyed maps.

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetGroupedCategoriesExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetGroupedCategoriesAsync();
    }
}
```

### `GetInventory`

`GET /store/inventory`

Returns pet inventories by status

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetInventoryExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetInventoryAsync();
    }
}
```

### `GetLedgerEntry`

`GET /store/ledgers/{accountId}/{path}`

Read a ledger entry, whose path parameter is named like a local of the generated method

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetLedgerEntryExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetLedgerEntryAsync("example", "example");
    }
}
```

### `GetMatrix`

`GET /store/matrix`

Returns a matrix as an array of integer arrays.

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetMatrixExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetMatrixAsync();
    }
}
```

### `GetMemo`

`GET /store/memos/{memoId}`

Reads a memo from the server its path declares

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetMemoExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetMemoAsync("m1");
    }
}
```

### `GetNativeAmount`

`GET /store/native-values/amount`

Reads one exact decimal as the whole response body.

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetNativeAmountExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetNativeAmountAsync();
    }
}
```

### `GetNativeValues`

`GET /store/native-values`

Reads values of the formats the SDKs type natively.

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetNativeValuesExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetNativeValuesAsync();
    }
}
```

### `GetOrderById`

`GET /store/order/{orderId}`

Find purchase order by ID

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetOrderByIdExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetOrderByIdAsync(1L);
    }
}
```

### `GetOrderByTrackingId`

`GET /store/order/by-tracking/{trackingId}`

Find purchase order by tracking id

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetOrderByTrackingIdExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetOrderByTrackingIdAsync(Guid.Parse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), options: new GetOrderByTrackingIdOptions { SessionId = Guid.Parse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), Since = DateTimeOffset.Parse("2026-01-31T12:30:45Z", System.Globalization.CultureInfo.InvariantCulture) });
    }
}
```

### `GetStockItem`

`GET /store/stock-item`

Returns a stock item exercising int-enum, non-lowercase enum and nested-container fields.

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetStockItemExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetStockItemAsync();
    }
}
```

### `GetSwatch`

`GET /store/swatch`

Returns a bare enum (value-type response codegen fixture).

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetSwatchExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetSwatchAsync();
    }
}
```

### `GetSwatchGroups`

`GET /store/swatch-groups`

Returns swatches grouped as an array of string-keyed enum maps.

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetSwatchGroupsExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetSwatchGroupsAsync();
    }
}
```

### `GetTimestampGroups`

`GET /store/timestamp-groups`

Returns timestamps grouped as an array of string-keyed maps.

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetTimestampGroupsExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetTimestampGroupsAsync();
    }
}
```

### `GetTree`

`GET /store/tree`

Returns a self-referential tree (recursive-type codegen fixture)

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetTreeExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetTreeAsync();
    }
}
```

### `GetWorkspace`

`GET /store/workspaces/{quote}`

Reads a workspace

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetWorkspaceExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.GetWorkspaceAsync("example", options: new GetWorkspaceOptions { Window = new GetWorkspaceWindowParameter { From = "example" } });
    }
}
```

### `HeadMemo`

`HEAD /store/memos/{memoId}/revisions`

Checks that a memo exists with a HEAD request

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class HeadMemoExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.HeadMemoAsync("m1");
    }
}
```

### `ListNativeAmounts`

`GET /store/native-values/amounts`

Reads a list of exact decimals as the whole response body.

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ListNativeAmountsExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.ListNativeAmountsAsync();
    }
}
```

### `LookupAccount`

`GET /store/account/lookup`

Looks an account up by a password-formatted query and header value

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class LookupAccountExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client, SecretString passphrase)
    {
        await client.Store.LookupAccountAsync(options: new LookupAccountOptions { Passphrase = passphrase });
    }
}
```

### `OptionsMemo`

`OPTIONS /store/memos/{memoId}/revisions`

Lists the methods a memo accepts with an OPTIONS request

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class OptionsMemoExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.OptionsMemoAsync("m1");
    }
}
```

### `PatchMemo`

`PATCH /store/memos/{memoId}/revisions`

Changes a memo with a PATCH request

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class PatchMemoExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.PatchMemoAsync("m1", new Memo { MemoId = "example" });
    }
}
```

### `PlaceOrder`

`POST /store/order`

Place an order for a pet

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class PlaceOrderExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.PlaceOrderAsync();
    }
}
```

### `PlanShelves`

`POST /store/shelf-plan`

Plan the shelves

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class PlanShelvesExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.PlanShelvesAsync(options: new PlanShelvesOptions { Slots = new() { ["key"] = new ShelfSlot() } });
    }
}
```

### `ReserveStock`

`POST /store/reservation`

Reserve stock, answering with the existing or a new reservation

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class ReserveStockExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.ReserveStockAsync();
    }
}
```

### `SearchStore`

`GET /store/search`

Searches the store; exercises content-encoded, Set and time-of-day parameters.

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class SearchStoreExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.SearchStoreAsync();
    }
}
```

### `SubmitAllowance`

`POST /store/allowance`

Submit an allowance whose schema uses every validation keyword

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class SubmitAllowanceExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.SubmitAllowanceAsync(new Allowance());
    }
}
```

### `SubmitTicket`

`POST /store/tickets`

Submits a support ticket

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class SubmitTicketExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.SubmitTicketAsync(new SubmitTicket { Subject = "Broken latch" });
    }
}
```

### `SubmitTicket_0`

`POST /store/tickets/resubmissions`

Submits the last ticket again

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class SubmitTicket0Example
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.SubmitTicket_0Async();
    }
}
```

### `TicketsSettings`

`GET /store/tickets/settings/{ticketCode}`

Reads the settings of a ticket

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class TicketsSettingsExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client, string ticketCode)
    {
        await client.Store.TicketsSettingsAsync(ticketCode);
    }
}
```

### `TraceMemo`

`TRACE /store/memos/{memoId}/revisions`

Echoes a memo request with a TRACE request

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class TraceMemoExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Store.TraceMemoAsync("m1");
    }
}
```

### `WatchNoticesStream`

`GET /store/notices`

Streams plain text notices as server-sent events

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class WatchNoticesStreamExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await using var feed = await client.Store.WatchNoticesStreamAsync();
        await foreach (var item in feed)
        {
            Console.WriteLine(item);
        }
    }
}
```

### `WatchOrderEnvelopesStream`

`GET /store/orders/envelopes`

Streams order changes as server-sent events whose data is JSON

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class WatchOrderEnvelopesStreamExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await using var feed = await client.Store.WatchOrderEnvelopesStreamAsync();
        await foreach (var item in feed)
        {
            Console.WriteLine(item);
        }
    }
}
```

### `WatchOrdersStream`

`GET /store/orders/events`

Streams order changes as server-sent events

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class WatchOrdersStreamExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await using var feed = await client.Store.WatchOrdersStreamAsync();
        await foreach (var item in feed)
        {
            Console.WriteLine(item);
        }
    }
}
```

## `client.Tasks`

### `GetCurrentTask`

`GET /tasks/current`

```csharp file
using PetstoreClient;
using PetstoreClient.Api.Options;
using PetstoreClient.Models;

public static class GetCurrentTaskExample
{
    public static async global::System.Threading.Tasks.Task CallAsync(Client client)
    {
        await client.Tasks.GetCurrentTaskAsync();
    }
}
```
