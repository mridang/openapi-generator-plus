import type { Swatch } from "../../models/index.js";
import type { BodySource } from "../../body-source.js";

/**
 * Options for the uploadPetDocument operation.
 */
export interface UploadPetDocumentOptions {
  readonly file: BodySource;
  readonly documentType?: string;
  readonly notes?: string;
  readonly isPrimary?: boolean;
  readonly pageCount?: bigint;
  readonly takenAt?: Date;
  readonly swatch?: Swatch;
}
