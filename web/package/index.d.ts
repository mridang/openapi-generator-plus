/** How far a run is. */
export interface Progress {
  /** How many files were written so far. */
  count: number;
  /** The path of the last one. */
  path: string;
}

export interface LoadOptions {
  /** Where the files of this package are served, when it is not next to `index.js`, for example after bundling. */
  baseUrl?: string;
  /** Told how many bytes of the module have arrived, and how many there are, or 0 when the server does not say. */
  onDownload?: (loaded: number, total: number) => void;
}

export interface Generator {
  /** The languages an SDK can be generated in. */
  readonly languages: readonly string[];
  /**
   * Generates an SDK. Nothing is formatted or linted.
   *
   * @param document the OpenAPI document, in JSON or YAML
   * @param language one of `languages`
   * @param options the generator options, such as `packageName`; `validateSpec: "false"` accepts a document that
   *     breaks the specification, and `openapiNormalizer` takes `RULE=value` pairs separated by commas
   * @returns the text of each file by its path
   * @throws Error when the document cannot be read or generated; the message says why
   */
  generate(
    document: string,
    language: string,
    options?: Record<string, string>,
    hooks?: { onProgress?: (progress: Progress) => void },
  ): Promise<Record<string, string>>;
  /** Stops the generator and every run that has not ended. */
  close(): void;
}

/** Loads the generator: in a Web Worker in a browser, in the calling thread in Node.js. */
export function loadGenerator(options?: LoadOptions): Promise<Generator>;
