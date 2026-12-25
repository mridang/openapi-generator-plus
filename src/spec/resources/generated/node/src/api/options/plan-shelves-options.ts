import type { ShelfSlot } from "../../models/index.js";
import type { ShelfLabel } from "../../models/index.js";

/**
 * Options for the planShelves operation.
 */
export interface PlanShelvesOptions {
  readonly slots: { [key: string]: ShelfSlot };
  readonly labels?: { [key: string]: Array<ShelfLabel> };
}
