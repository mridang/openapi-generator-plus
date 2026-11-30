/**
 * Options for the attachPetFiles operation.
 */
export interface AttachPetFilesOptions {
  readonly file: Uint8Array | Blob;
  readonly caption?: string;
}
