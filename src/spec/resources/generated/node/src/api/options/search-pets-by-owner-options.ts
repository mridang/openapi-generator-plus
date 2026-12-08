import type { Tag } from "../../models/index.js";

/**
 * Options for the searchPetsByOwner operation.
 */
export interface SearchPetsByOwnerOptions {
  /**
   * The owner of the pets to search for; a manager is written `"the boss"` in the records.
   * @example owner: Example - Ada
   */
  readonly owner: string;
  /**
   * Tags the pets must carry.
   * @example tags: Example - ["red","blue"]
   */
  readonly tags?: Array<string>;
  /**
   * Pet ids to match.
   * @example ids: Example - [1,2,3]
   */
  readonly ids?: Array<bigint>;
  /** Tag objects the pets must match. */
  readonly owners?: Array<Tag>;
  readonly cursor?: string;
}
