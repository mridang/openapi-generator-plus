import type { BodySource } from "../../body-source.js";
/**
 * Options for the attachPetFiles operation.
 */
export interface AttachPetFilesOptions {
  readonly file: BodySource;
  readonly caption?: string;
}
