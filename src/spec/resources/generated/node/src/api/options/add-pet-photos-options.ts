import type { PhotoMetadata } from "../../models/index.js";

/**
 * Options for the addPetPhotos operation.
 */
export interface AddPetPhotosOptions {
  readonly files: Array<Uint8Array | Blob>;
  readonly metadata: PhotoMetadata;
}
