import type { GetWorkspaceWindowParameter } from "../../models/index.js";

/**
 * Options for the getWorkspace operation.
 */
export interface GetWorkspaceOptions {
  readonly window: GetWorkspaceWindowParameter;
  readonly expand?: Array<string>;
}
