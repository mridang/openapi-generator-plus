import type { URI } from "../../brand.js";

/**
 * Options for the registerPetWebhook operation.
 */
export interface RegisterPetWebhookOptions {
  readonly callbackUri: URI;
  readonly url: URI;
  readonly filter?: unknown;
}
