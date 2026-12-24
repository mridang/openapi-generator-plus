import type { Decimal } from "../../brand.js";

/**
 * Options for the getAdoption operation.
 */
export interface GetAdoptionOptions {
  /** Highest fee in USD the caller will pay */
  readonly maxFee?: Decimal;
  readonly minFee?: Decimal;
}
