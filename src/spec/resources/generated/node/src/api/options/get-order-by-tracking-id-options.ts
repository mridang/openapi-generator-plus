import type { UUID } from "../../brand.js";

/**
 * Options for the getOrderByTrackingId operation.
 */
export interface GetOrderByTrackingIdOptions {
  readonly sessionId: UUID;
  readonly since: Date;
}
