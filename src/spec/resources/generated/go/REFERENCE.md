# Swagger Petstore - OpenAPI 3.0 SDK - API reference

Every operation of the API, with an example that passes what the operation requires. Each example is a function that takes the client the [README](README.md) builds. A value no example can make up, such as a file, is an argument of that function. The optional parameters and the per-call settings of an operation are described in its documentation comment.

## `client.Adoptions`

### `CreateAdoption`

`POST /adoptions`

Create an adoption request

```go file
import (
	"context"

	"github.com/google/uuid"
	"petstore/pkg"
	"petstore/pkg/models"
	"time"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Adoptions.CreateAdoption(ctx, models.Adoption{}.WithId(uuid.MustParse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01")).WithPetId(1).WithAdoptedAt(models.DateTime(time.Date(2026, 1, 31, 12, 30, 45, 0, time.UTC))).WithHomeVisit(true).WithStatus(models.AdoptionStatusEnumPending), nil)
	return err
}
```

### `FindPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use ListPetCatalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `GetAdoption`

`GET /adoptions/{adoptionId}`

Fetch the decision on an adoption

```go file
import (
	"context"

	"github.com/google/uuid"
	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Adoptions.GetAdoption(ctx, uuid.MustParse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), nil)
	return err
}
```

### `UploadAdoptionContract`

`PUT /adoptions/{adoptionId}/contract`

Upload the signed adoption contract

```go file
import (
	"context"

	"github.com/google/uuid"
	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client, body *petstore.BodySource) error {
	err := client.Adoptions.UploadAdoptionContract(ctx, uuid.MustParse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), body)
	return err
}
```

## `client.Documents`

### `SearchDocuments`

`GET /search/documents`

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Documents.SearchDocuments(ctx, nil)
	return err
}
```

## `client.Health`

### `PingHealth`

`GET /health/ping`

Reports that the service is up, with a body that names no model

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Health.PingHealth(ctx)
	return err
}
```

### `ProbeHealth`

`GET /health/probe/{probe}`

Probes one component, whose path parameter is an inline union with no schema name

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Health.ProbeHealth(ctx, models.NewProbeHealthProbeParameterFromString("example"))
	return err
}
```

## `client.Notices`

### `AcknowledgeNotice`

`POST /notices/acknowledgement`

Acknowledge a notice

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Notices.AcknowledgeNotice(ctx, nil)
	return err
}
```

### `AttachNoticeImage`

`PUT /notices/attachment`

Attach an image to the notice board

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client, body *petstore.BodySource) error {
	err := client.Notices.AttachNoticeImage(ctx, body)
	return err
}
```

## `client.Pet`

### `AddPet`

`POST /pet`

Add a new pet to the store

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.AddPet(ctx, models.Pet{}.WithName("doggie").WithPhotoUrls([]string{"example"}), nil)
	return err
}
```

### `AddPetLabel`

`POST /pet/{petId}/label`

Add a label to a pet

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Pet.AddPetLabel(ctx, 1, models.PetLabel{}.WithLabel("vaccinated"))
	return err
}
```

### `AddPetLabelForm`

`POST /pet/{petId}/label`

Add a label to a pet

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/options"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Pet.AddPetLabelForm(ctx, 1, &options.AddPetLabelFormOptions{Label: "vaccinated"})
	return err
}
```

### `AddPetPhotos`

`POST /pet/{petId}/photos`

Add photos to the pet's gallery

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
	"petstore/pkg/options"
)

func call(ctx context.Context, client *petstore.Client, files []*petstore.BodySource) error {
	_, err := client.Pet.AddPetPhotos(ctx, 1, &options.AddPetPhotosOptions{Files: files, Metadata: models.PhotoMetadata{}})
	return err
}
```

### `AddPetTreatment`

`POST /pet/{petId}/treatment`

Record a treatment for a pet

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client, petTreatment models.PetTreatment) error {
	_, err := client.Pet.AddPetTreatment(ctx, 1, petTreatment, nil)
	return err
}
```

### `AppendPetNote`

`POST /pet/{petId}/notes/append`

Appends a note to a pet, where every option is optional and the body is a form

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Pet.AppendPetNote(ctx, 1, nil)
	return err
}
```

### `AttachPetFiles`

`POST /pet/{petId}/attachments`

Attach files in a multipart/mixed request

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/options"
)

func call(ctx context.Context, client *petstore.Client, file *petstore.BodySource) error {
	_, err := client.Pet.AttachPetFiles(ctx, 1, &options.AttachPetFilesOptions{File: file})
	return err
}
```

### `AttachPetImage`

`POST /pet/{petId}/images`

Upload an image whose content type the caller chooses

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/options"
)

func call(ctx context.Context, client *petstore.Client, image *petstore.BodySource) error {
	_, err := client.Pet.AttachPetImage(ctx, 1, &options.AttachPetImageOptions{Image: image})
	return err
}
```

### `CreateAdoption`

`POST /adoptions`

Create an adoption request

```go file
import (
	"context"

	"github.com/google/uuid"
	"petstore/pkg"
	"petstore/pkg/models"
	"time"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.CreateAdoption(ctx, models.Adoption{}.WithId(uuid.MustParse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01")).WithPetId(1).WithAdoptedAt(models.DateTime(time.Date(2026, 1, 31, 12, 30, 45, 0, time.UTC))).WithHomeVisit(true).WithStatus(models.AdoptionStatusEnumPending), nil)
	return err
}
```

### `DeletePet`

`DELETE /pet/{petId}`

Deletes a pet

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Pet.DeletePet(ctx, 1, nil)
	return err
}
```

### `DownloadPetDocument`

`GET /pet/{petId}/documents/{documentId}`

Download a vet document

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	stream, err := client.Pet.DownloadPetDocument(ctx, 1, 1)
	if err != nil {
		return err
	}
	defer func() { _ = stream.Close() }()
	fmt.Println(stream.StatusCode())
	return nil
}
```

### `FindPetsBornOn`

`GET /pet/born-on/{bornOn}`

List pets born on a given date

```go file
import (
	"context"

	"cloud.google.com/go/civil"
	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.FindPetsBornOn(ctx, civil.Date{Year: 2026, Month: 1, Day: 31})
	return err
}
```

### `FindPetsByStatus`

`GET /pet/findByStatus`

Finds Pets by status

Deprecated: This operation is deprecated. Listing by status moved to the paged catalog. Use ListPetCatalog instead. Deprecated since version 2.1 (2026-01-15). It will be removed on 2027-01-31.

### `GetExternalPetInfo`

`GET /pet/{petId}/external`

Get external pet info

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.GetExternalPetInfo(ctx, 1, nil)
	return err
}
```

### `GetMultiServerPetInfo`

`GET /pet/{petId}/multi`

Get multi-server pet info

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.GetMultiServerPetInfo(ctx, 1, nil)
	return err
}
```

### `GetPetAvatar`

`GET /pet/{petId}/avatar`

Get the pet's profile photo

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	stream, err := client.Pet.GetPetAvatar(ctx, 1)
	if err != nil {
		return err
	}
	defer func() { _ = stream.Close() }()
	fmt.Println(stream.StatusCode())
	return nil
}
```

### `GetPetAvatarThumbnail`

`GET /pet/{petId}/avatar/thumbnail`

Get the pet's avatar thumbnail as base64

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.GetPetAvatarThumbnail(ctx, 1)
	return err
}
```

### `GetPetById`

`GET /pet/{petId}`

Find pet by ID

Deprecated: This operation is deprecated.

### `GetPetByName`

`GET /pet/byName/{name}`

Look up a pet by name (simple string path param + required query)

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/options"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.GetPetByName(ctx, "example", &options.GetPetByNameOptions{Category: "example", XCorrelationId: "example"})
	return err
}
```

### `GetPetByNote`

`GET /pet/byNote`

Look up a pet by note (required query parameters whose value may be null)

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/options"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.GetPetByNote(ctx, &options.GetPetByNoteOptions{Note: new(string("example")), Rank: new(int64(1))})
	return err
}
```

### `GetPetPassport`

`GET /pet/{petId}/passport`

Get the pet's passport

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.GetPetPassport(ctx, 1)
	return err
}
```

### `GetPetPhoto`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	stream, err := client.Pet.GetPetPhoto(ctx, 1, 1)
	if err != nil {
		return err
	}
	defer func() { _ = stream.Close() }()
	fmt.Println(stream.StatusCode())
	return nil
}
```

### `GetPetPhotoJpeg`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	stream, err := client.Pet.GetPetPhotoJpeg(ctx, 1, 1)
	if err != nil {
		return err
	}
	defer func() { _ = stream.Close() }()
	fmt.Println(stream.StatusCode())
	return nil
}
```

### `GetPetPhotoPng`

`GET /pet/{petId}/photos/{photoId}`

Get a photo or its metadata

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	stream, err := client.Pet.GetPetPhotoPng(ctx, 1, 1)
	if err != nil {
		return err
	}
	defer func() { _ = stream.Close() }()
	fmt.Println(stream.StatusCode())
	return nil
}
```

### `GetPetSummary`

`GET /pet/{petId}/summary/{asOf}`

Get a <plain> "text" summary & it's short

```go file
import (
	"context"

	"cloud.google.com/go/civil"
	"petstore/pkg"
	"petstore/pkg/options"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.GetPetSummary(ctx, 1, civil.Date{Year: 2026, Month: 1, Day: 31}, &options.GetPetSummaryOptions{Session: "example"})
	return err
}
```

### `GetPetTag`

`GET /pet/{petId}/tag/{tagName}`

Get a tag for a pet

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.GetPetTag(ctx, 1, "example", nil)
	return err
}
```

### `GetStagingPetInfo`

`GET /pet/{petId}/staging`

Get staging pet info

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.GetStagingPetInfo(ctx, 1, nil)
	return err
}
```

### `ListPetArchive`

`GET /pet/archive`

Lists archived pets; it looks paged, and the generator option says it is not

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.ListPetArchive(ctx, nil)
	return err
}
```

### `ListPetCatalog`

`GET /pet/catalog`

Lists the pet catalog one page at a time with a next-cursor token

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.ListPetCatalog(ctx, nil)
	return err
}
```

### `ListPetEvents`

`GET /pet/events`

Lists pet events; only the generator option says it is paged

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.ListPetEvents(ctx, nil)
	return err
}
```

### `ListPetFeed`

`GET /pet/feed`

Lists the pet feed one page at a time with a Link header

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.ListPetFeed(ctx, nil)
	return err
}
```

### `ListPetMatches`

`GET /pet/matches`

Finds pets and their owners; two lists make it ambiguous, so it is not paged

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.ListPetMatches(ctx, nil)
	return err
}
```

### `ListPetNextUrl`

`GET /pet/next`

Lists pets with the URL of the next page in the body

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.ListPetNextUrl(ctx, nil)
	return err
}
```

### `ListPetNotes`

`GET /pet/notes`

Lists pet notes; the names are not a known cursor, a vendor hint says it is paged

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.ListPetNotes(ctx, nil)
	return err
}
```

### `ListPetOffsets`

`GET /pet/offsets`

Lists pets by offset and limit; the list ends on an empty page

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.ListPetOffsets(ctx, nil)
	return err
}
```

### `ListPetPageNumbers`

`GET /pet/pages`

Lists pets one numbered page at a time; the list ends on an empty page

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.ListPetPageNumbers(ctx, nil)
	return err
}
```

### `ListPetsAfter`

`GET /pet/after`

Lists pets after the id of the last one; the has_more flag says when the list ends

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.ListPetsAfter(ctx, nil)
	return err
}
```

### `PostNote`

`POST /notes`

Post a note in either JSON or XML

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Pet.PostNote(ctx, models.PostNoteRequest{}.WithText("example"))
	return err
}
```

### `PostNoteXml`

`POST /notes`

Post a note in either JSON or XML

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Pet.PostNoteXml(ctx, models.PostNoteRequest{}.WithText("example"))
	return err
}
```

### `ReadPetAsMachine`

`GET /pet/{petId}/machine-read`

Reads a pet as a machine client

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.ReadPetAsMachine(ctx, 1, nil)
	return err
}
```

### `RecordPetCatalogEntry`

`POST /pet/{petId}/catalog-entries`

Records a catalog entry whose model name is long enough to exceed 140 columns when fully qualified

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Pet.RecordPetCatalogEntry(ctx, 1, models.PetStoreCatalogEntryRevisionHistorySnapshotAuditTrailRecordItemDescriptorWithExtendedMetadataFields{})
	return err
}
```

### `RegisterPetWebhook`

`POST /pet/{petId}/webhooks`

Registers a callback for a pet, with a uri query parameter and a required uri form field

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/options"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Pet.RegisterPetWebhook(ctx, 1, &options.RegisterPetWebhookOptions{CallbackUri: "https://example.com", Url: "https://example.com"})
	return err
}
```

### `SchedulePetReminder`

`POST /pet/{petId}/reminder`

Schedule a reminder for a pet

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/options"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Pet.SchedulePetReminder(ctx, 1, &options.SchedulePetReminderOptions{Channel: "example"}, nil)
	return err
}
```

### `SearchPetsByOwner`

`GET /pet/search`

Searches pets by owner; a required query sits beside optional array filters, and the list is paged

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/options"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.SearchPetsByOwner(ctx, &options.SearchPetsByOwnerOptions{Owner: "Ada"})
	return err
}
```

### `SetPetAvatar`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Pet.SetPetAvatar(ctx, 1, models.SetPetAvatarRequest{}.WithData([]byte{101, 120, 97, 109, 112, 108, 101}).WithMimeType("image/jpeg"))
	return err
}
```

### `SetPetAvatarJpeg`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client, body *petstore.BodySource) error {
	err := client.Pet.SetPetAvatarJpeg(ctx, 1, body)
	return err
}
```

### `SetPetAvatarPng`

`PUT /pet/{petId}/avatar`

Set the pet's profile photo

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client, body *petstore.BodySource) error {
	err := client.Pet.SetPetAvatarPng(ctx, 1, body)
	return err
}
```

### `SetPetAvatarThumbnail`

`PUT /pet/{petId}/avatar/thumbnail`

Set the pet's avatar thumbnail as base64

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client, setPetAvatarThumbnailRequest models.SetPetAvatarThumbnailRequest) error {
	err := client.Pet.SetPetAvatarThumbnail(ctx, 1, setPetAvatarThumbnailRequest)
	return err
}
```

### `SetPetPreferences`

`POST /pet/{petId}/preferences`

Update a pet's notification preferences

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/options"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.SetPetPreferences(ctx, 1, &options.SetPetPreferencesOptions{Nickname: "example"})
	return err
}
```

### `UpdatePet`

`PUT /pet/{petId}`

Update an existing pet

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Pet.UpdatePet(ctx, 1, models.Pet{}.WithName("doggie").WithPhotoUrls([]string{"example"}))
	return err
}
```

### `UpdatePetProfile`

`PATCH /pet/{petId}/profile`

Update a part of a pet's profile

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Pet.UpdatePetProfile(ctx, 1, models.PetProfileUpdate{})
	return err
}
```

### `UploadPetCertificate`

`POST /pet/{petId}/certificate`

Upload the pet's adoption certificate

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/options"
)

func call(ctx context.Context, client *petstore.Client, file *petstore.BodySource) error {
	_, err := client.Pet.UploadPetCertificate(ctx, 1, &options.UploadPetCertificateOptions{File: file})
	return err
}
```

### `UploadPetDocument`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/options"
)

func call(ctx context.Context, client *petstore.Client, file *petstore.BodySource) error {
	_, err := client.Pet.UploadPetDocument(ctx, 1, &options.UploadPetDocumentOptions{File: file})
	return err
}
```

### `UploadPetDocumentOctet`

`POST /pet/{petId}/documents`

Attach a vet document or health record

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client, body *petstore.BodySource) error {
	_, err := client.Pet.UploadPetDocumentOctet(ctx, 1, body)
	return err
}
```

### `UploadPetScan`

`PUT /pet/{petId}/scan`

Upload a scan of the pet's paperwork

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client, body *petstore.BodySource) error {
	stream, err := client.Pet.UploadPetScan(ctx, 1, body)
	if err != nil {
		return err
	}
	defer func() { _ = stream.Close() }()
	fmt.Println(stream.StatusCode())
	return nil
}
```

## `client.Problems`

### `GetFallback`

`GET /fallbacks/{fallbackId}`

Read a fallback, declaring a default response

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Problems.GetFallback(ctx, "example")
	return err
}
```

### `GetMember`

`GET /members/{memberId}`

Read a member, declaring a 404 with a different schema

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Problems.GetMember(ctx, "example")
	return err
}
```

### `GetProject`

`GET /projects/{projectId}`

Read a project, declaring a 404 with its own schema

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Problems.GetProject(ctx, "example")
	return err
}
```

### `GetRange`

`GET /ranges/{rangeId}`

Read a range, declaring one schema for every 4XX status

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Problems.GetRange(ctx, "example")
	return err
}
```

### `GetUpstream`

`GET /upstreams/{upstreamId}`

Read an upstream, declaring one schema for every 5XX status

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Problems.GetUpstream(ctx, "example")
	return err
}
```

### `TakeLock`

`PUT /locks/{lockId}`

Take a lock, declaring one schema under two statuses

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Problems.TakeLock(ctx, "example")
	return err
}
```

## `client.Store`

### `AUDITR153`

`GET /store/tickets/audits`

Checks the ticket audit log

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Store.AUDITR153(ctx)
	return err
}
```

### `AuditShelves`

`GET /store/shelf-audit`

Audit the shelves, answering with the slots or with a task that was accepted

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.AuditShelves(ctx)
	return err
}
```

### `CountShelves`

`GET /store/shelf-count`

Count the shelves, answering with the counts or with a task that was accepted

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.CountShelves(ctx)
	return err
}
```

### `CreateAccount`

`POST /store/account`

Create an account

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.CreateAccount(ctx, models.Account{}.WithUsername("example"))
	return err
}
```

### `DeleteOrder`

`DELETE /store/order/{orderId}`

Delete purchase order by ID

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Store.DeleteOrder(ctx, 1)
	return err
}
```

### `ExportOrderLinesStream`

`GET /store/orders/lines`

Exports every order as JSON Lines, with an item schema beside the array schema

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	feed, err := client.Store.ExportOrderLinesStream(ctx)
	if err != nil {
		return err
	}
	defer func() { _ = feed.Close() }()
	for item, err := range feed.All() {
		if err != nil {
			return err
		}
		fmt.Println(item)
	}
	return nil
}
```

### `ExportOrderPartsStream`

`GET /store/orders/parts`

Exports every order as a multipart/mixed body, one order per part

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	feed, err := client.Store.ExportOrderPartsStream(ctx)
	if err != nil {
		return err
	}
	defer func() { _ = feed.Close() }()
	for item, err := range feed.All() {
		if err != nil {
			return err
		}
		fmt.Println(item)
	}
	return nil
}
```

### `ExportOrdersStream`

`GET /store/orders/export`

Exports every order as JSON Lines

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	feed, err := client.Store.ExportOrdersStream(ctx)
	if err != nil {
		return err
	}
	defer func() { _ = feed.Close() }()
	for item, err := range feed.All() {
		if err != nil {
			return err
		}
		fmt.Println(item)
	}
	return nil
}
```

### `ExportOrdersSequenceStream`

`GET /store/orders/sequence`

Exports every order as a JSON text sequence

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	feed, err := client.Store.ExportOrdersSequenceStream(ctx)
	if err != nil {
		return err
	}
	defer func() { _ = feed.Close() }()
	for item, err := range feed.All() {
		if err != nil {
			return err
		}
		fmt.Println(item)
	}
	return nil
}
```

### `ExportShelves`

`GET /store/shelf-export`

Export the shelves, answering with the file or with the receipt of an export that was accepted

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.ExportShelves(ctx)
	return err
}
```

### `FollowOrders`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.FollowOrders(ctx)
	return err
}
```

### `FollowOrdersStream`

`GET /store/orders/feed`

Returns the latest order change, or streams the changes as server-sent events

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	feed, err := client.Store.FollowOrdersStream(ctx)
	if err != nil {
		return err
	}
	defer func() { _ = feed.Close() }()
	for item, err := range feed.All() {
		if err != nil {
			return err
		}
		fmt.Println(item)
	}
	return nil
}
```

### `GetAuditTrail`

`GET /store/audit`

Read the audit trail, which needs a bearer token and an API key together

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetAuditTrail(ctx, nil)
	return err
}
```

### `GetBySwatch`

`GET /store/by-swatch/{pathSwatch}`

Echoes a swatch supplied via path, query and header parameters.

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetBySwatch(ctx, models.SwatchRed, nil)
	return err
}
```

### `GetDefaults`

`GET /store/defaults`

Returns a model exercising schema defaults on deserialize.

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetDefaults(ctx)
	return err
}
```

### `GetDepartment`

`GET /store/department`

Returns a department (mutual-recursion codegen fixture).

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetDepartment(ctx)
	return err
}
```

### `GetGroupedCategories`

`GET /store/grouped-categories`

Returns categories grouped into an array of string-keyed maps.

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetGroupedCategories(ctx)
	return err
}
```

### `GetInventory`

`GET /store/inventory`

Returns pet inventories by status

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetInventory(ctx)
	return err
}
```

### `GetLedgerEntry`

`GET /store/ledgers/{accountId}/{path}`

Read a ledger entry, whose path parameter is named like a local of the generated method

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetLedgerEntry(ctx, "example", "example", nil)
	return err
}
```

### `GetMatrix`

`GET /store/matrix`

Returns a matrix as an array of integer arrays.

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetMatrix(ctx)
	return err
}
```

### `GetMemo`

`GET /store/memos/{memoId}`

Reads a memo from the server its path declares

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetMemo(ctx, "m1", nil)
	return err
}
```

### `GetNativeAmount`

`GET /store/native-values/amount`

Reads one exact decimal as the whole response body.

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetNativeAmount(ctx)
	return err
}
```

### `GetNativeValues`

`GET /store/native-values`

Reads values of the formats the SDKs type natively.

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetNativeValues(ctx, nil)
	return err
}
```

### `GetOrderById`

`GET /store/order/{orderId}`

Find purchase order by ID

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetOrderById(ctx, 1)
	return err
}
```

### `GetOrderByTrackingId`

`GET /store/order/by-tracking/{trackingId}`

Find purchase order by tracking id

```go file
import (
	"context"

	"github.com/google/uuid"
	"petstore/pkg"
	"petstore/pkg/models"
	"petstore/pkg/options"
	"time"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetOrderByTrackingId(ctx, uuid.MustParse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), &options.GetOrderByTrackingIdOptions{SessionId: uuid.MustParse("6f2c1a34-9b7d-4c55-8a10-2f6e8d3b7c01"), Since: models.DateTime(time.Date(2026, 1, 31, 12, 30, 45, 0, time.UTC))})
	return err
}
```

### `GetStockItem`

`GET /store/stock-item`

Returns a stock item exercising int-enum, non-lowercase enum and nested-container fields.

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetStockItem(ctx, nil)
	return err
}
```

### `GetSwatch`

`GET /store/swatch`

Returns a bare enum (value-type response codegen fixture).

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetSwatch(ctx)
	return err
}
```

### `GetSwatchGroups`

`GET /store/swatch-groups`

Returns swatches grouped as an array of string-keyed enum maps.

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetSwatchGroups(ctx)
	return err
}
```

### `GetTimestampGroups`

`GET /store/timestamp-groups`

Returns timestamps grouped as an array of string-keyed maps.

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetTimestampGroups(ctx)
	return err
}
```

### `GetTree`

`GET /store/tree`

Returns a self-referential tree (recursive-type codegen fixture)

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetTree(ctx)
	return err
}
```

### `GetWorkspace`

`GET /store/workspaces/{quote}`

Reads a workspace

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
	"petstore/pkg/options"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.GetWorkspace(ctx, "example", &options.GetWorkspaceOptions{Window: models.GetWorkspaceWindowParameter{}.WithFrom("example")})
	return err
}
```

### `HeadMemo`

`HEAD /store/memos/{memoId}/revisions`

Checks that a memo exists with a HEAD request

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Store.HeadMemo(ctx, "m1")
	return err
}
```

### `ListNativeAmounts`

`GET /store/native-values/amounts`

Reads a list of exact decimals as the whole response body.

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.ListNativeAmounts(ctx)
	return err
}
```

### `LookupAccount`

`GET /store/account/lookup`

Looks an account up by a password-formatted query and header value

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/options"
	"petstore/pkg/secret"
)

func call(ctx context.Context, client *petstore.Client, passphrase secret.SecretString) error {
	_, err := client.Store.LookupAccount(ctx, &options.LookupAccountOptions{Passphrase: passphrase})
	return err
}
```

### `OptionsMemo`

`OPTIONS /store/memos/{memoId}/revisions`

Lists the methods a memo accepts with an OPTIONS request

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Store.OptionsMemo(ctx, "m1")
	return err
}
```

### `PatchMemo`

`PATCH /store/memos/{memoId}/revisions`

Changes a memo with a PATCH request

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.PatchMemo(ctx, "m1", models.Memo{}.WithMemoId("example"))
	return err
}
```

### `PlaceOrder`

`POST /store/order`

Place an order for a pet

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.PlaceOrder(ctx, nil)
	return err
}
```

### `PlanShelves`

`POST /store/shelf-plan`

Plan the shelves

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
	"petstore/pkg/options"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.PlanShelves(ctx, &options.PlanShelvesOptions{Slots: map[string]models.ShelfSlot{"key": models.ShelfSlot{}}})
	return err
}
```

### `ReserveStock`

`POST /store/reservation`

Reserve stock, answering with the existing or a new reservation

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.ReserveStock(ctx)
	return err
}
```

### `SearchStore`

`GET /store/search`

Searches the store; exercises content-encoded, Set and time-of-day parameters.

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.SearchStore(ctx, nil)
	return err
}
```

### `SubmitAllowance`

`POST /store/allowance`

Submit an allowance whose schema uses every validation keyword

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Store.SubmitAllowance(ctx, models.Allowance{})
	return err
}
```

### `SubmitTicket`

`POST /store/tickets`

Submits a support ticket

```go file
import (
	"context"

	"petstore/pkg"
	"petstore/pkg/models"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Store.SubmitTicket(ctx, models.SubmitTicket{}.WithSubject("Broken latch"), nil)
	return err
}
```

### `SubmitTicket_0`

`POST /store/tickets/resubmissions`

Submits the last ticket again

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Store.SubmitTicket_0(ctx)
	return err
}
```

### `TicketsSettings`

`GET /store/tickets/settings/{ticketCode}`

Reads the settings of a ticket

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client, ticketCode string) error {
	_, err := client.Store.TicketsSettings(ctx, ticketCode)
	return err
}
```

### `TraceMemo`

`TRACE /store/memos/{memoId}/revisions`

Echoes a memo request with a TRACE request

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	err := client.Store.TraceMemo(ctx, "m1")
	return err
}
```

### `WatchNoticesStream`

`GET /store/notices`

Streams plain text notices as server-sent events

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	feed, err := client.Store.WatchNoticesStream(ctx)
	if err != nil {
		return err
	}
	defer func() { _ = feed.Close() }()
	for item, err := range feed.All() {
		if err != nil {
			return err
		}
		fmt.Println(item)
	}
	return nil
}
```

### `WatchOrderEnvelopesStream`

`GET /store/orders/envelopes`

Streams order changes as server-sent events whose data is JSON

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	feed, err := client.Store.WatchOrderEnvelopesStream(ctx)
	if err != nil {
		return err
	}
	defer func() { _ = feed.Close() }()
	for item, err := range feed.All() {
		if err != nil {
			return err
		}
		fmt.Println(item)
	}
	return nil
}
```

### `WatchOrdersStream`

`GET /store/orders/events`

Streams order changes as server-sent events

```go file
import (
	"context"
	"fmt"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	feed, err := client.Store.WatchOrdersStream(ctx, nil)
	if err != nil {
		return err
	}
	defer func() { _ = feed.Close() }()
	for item, err := range feed.All() {
		if err != nil {
			return err
		}
		fmt.Println(item)
	}
	return nil
}
```

## `client.Tasks`

### `GetCurrentTask`

`GET /tasks/current`

```go file
import (
	"context"

	"petstore/pkg"
)

func call(ctx context.Context, client *petstore.Client) error {
	_, err := client.Tasks.GetCurrentTask(ctx)
	return err
}
```
