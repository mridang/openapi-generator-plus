import type { Bucket } from "../../models/index.js";

/**
 * Options for the listPetCatalog operation.
 */
export interface ListPetCatalogOptions {
  /** Bucket to filter the catalog by, an integer enum with non-contiguous values */
  readonly bucket?: Bucket;
  /** The number of pets on a page */
  readonly limit?: number;
  /** Where to continue, as returned in next_cursor of the previous page */
  readonly cursor?: string;
}
