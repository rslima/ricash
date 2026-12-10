import { reportClientError } from "@/lib/error-reporting"

const RELOADED_AT_KEY = "ricash:chunk-reload-at"

/** A second failure within this window shows the error boundary instead of reloading again. */
export const CHUNK_RELOAD_WINDOW_MS = 60_000

/**
 * After a deploy, an open tab still references the previous build's chunk
 * hashes, so the next lazy route import fails. Vite reports that as
 * `vite:preloadError`; reloading fetches the new index.html and chunks.
 * The sessionStorage timestamp stops a reload loop when the chunk is missing
 * for another reason: the error is then reported as CHUNK_LOAD and propagates
 * to RouteErrorBoundary (which does not report the same message again). The
 * first failure, the usual stale-tab case, is not reported.
 */
export function installChunkReloadHandler(
  target: Window = window,
  reload: () => void = () => target.location.reload(),
): void {
  target.addEventListener("vite:preloadError", (event) => {
    const last = Number(target.sessionStorage.getItem(RELOADED_AT_KEY) ?? 0)
    if (Date.now() - last < CHUNK_RELOAD_WINDOW_MS) {
      reportClientError("CHUNK_LOAD", (event as Event & { payload?: unknown }).payload)
      return
    }
    target.sessionStorage.setItem(RELOADED_AT_KEY, String(Date.now()))
    // Vite then resolves the import with undefined instead of rejecting it;
    // lib/lazy-page keeps such a route suspended until the reload lands.
    event.preventDefault()
    reload()
  })
}
