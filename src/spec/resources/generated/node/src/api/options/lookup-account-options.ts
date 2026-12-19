import type { SecretString } from "../../secret-string.js";
/**
 * Options for the lookupAccount operation.
 */
export interface LookupAccountOptions {
  readonly passphrase: SecretString;
  readonly xAccountPin?: SecretString;
}
