import type { JsonApiResource, JsonApiResponse } from "./types"

/**
 * The resource of a single-resource JSON:API document, flattened: its
 * attributes plus its id. The report endpoints (balance summary, monthly
 * report and breakdowns, budget) answer with one such resource each.
 */
export function attributesWithId<A>(document: JsonApiResponse<JsonApiResource<string, A>>): A & { id: string } {
  return { ...document.data.attributes, id: document.data.id }
}
