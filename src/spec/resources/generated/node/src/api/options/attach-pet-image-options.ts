import type { BodySource } from "../../body-source.js";
/**
 * Options for the attachPetImage operation.
 */
export interface AttachPetImageOptions {
  readonly image: BodySource;
  readonly note?: string;
  /** The content type of the image part, one of those its encoding declares. */
  readonly imageContentType?: string;
  /** The value of the X-Note-Id header of the note part. */
  readonly noteXNoteId?: string;
}
