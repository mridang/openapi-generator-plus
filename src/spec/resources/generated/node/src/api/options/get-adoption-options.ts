/**
 * Options for the getAdoption operation.
 */
export interface GetAdoptionOptions {
  /** Highest fee in USD the caller will pay */
  readonly maxFee?: number;
  readonly minFee?: number;
}
