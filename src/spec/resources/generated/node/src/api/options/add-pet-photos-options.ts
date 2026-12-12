import type { PhotoMetadata } from "../../models/index.js";
import type { BodySource } from "../../body-source.js";

/**
 * Options for the addPetPhotos operation.
 */
export interface AddPetPhotosOptions {
  readonly files: Array<BodySource>;
  readonly metadata: PhotoMetadata;
}
