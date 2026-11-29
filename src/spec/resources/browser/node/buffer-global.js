/*
 * The SDK's binary values are Node Buffers, a global that browsers do not have, so a browser
 * page provides it from the `buffer` package before the SDK loads; the language page documents
 * this requirement.
 */
import { Buffer } from "buffer";

globalThis.Buffer = Buffer;
