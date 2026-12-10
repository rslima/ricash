import { ApiError, apiClient } from "@/api/client"
import { getPlatform } from "@/lib/capacitor"

/** Matches the backend's ClientErrorKind. */
export type ClientErrorKind = "RENDER" | "UNHANDLED" | "CHUNK_LOAD" | "AUTH"

// The backend's limits (ClientErrorReport): longer text is cut here, so a
// report never fails validation.
const MAX_MESSAGE = 500
const MAX_STACK = 4000
const MAX_ROUTE = 200

/** Reports per page load, so an error repeating in a loop cannot flood the API. */
export const MAX_REPORTS_PER_PAGE = 10

/** Browser noise that says nothing about the app. */
const IGNORED_MESSAGES = [
  // Cross-origin script (e.g. a browser extension) without details.
  /^Script error\.?$/,
  // Benign: layout settled a frame late.
  /^ResizeObserver loop/,
]

const reported = new Set<string>()

/**
 * Sends a frontend failure to `POST /v1/client-errors`, where the backend
 * logs it with the user's request id and counts it. Fire and forget: it never
 * throws, never reports its own failure, and sends nothing without a signed-in
 * user (the endpoint needs one). The same message is reported once per page
 * load, whatever kind it arrives as, and at most MAX_REPORTS_PER_PAGE overall.
 *
 * Only what cannot reach the backend any other way is reported: an ApiError
 * is skipped, since the backend already logged that request. The route is the
 * path alone, URLs in the message and stack lose their query strings (the
 * sign-in callback's carries the authorization code), and a thrown non-Error
 * value is described by its type, never serialized.
 */
export function reportClientError(kind: ClientErrorKind, error: unknown): void {
  try {
    if (!apiClient.hasAccessToken() || reported.size >= MAX_REPORTS_PER_PAGE) return
    if (error instanceof ApiError) return

    const message = truncate(withoutQueries(messageOf(error)), MAX_MESSAGE)
    if (IGNORED_MESSAGES.some((pattern) => pattern.test(message)) || reported.has(message)) return
    reported.add(message)

    // Token renewal errors come from the OIDC library: their stack is its own.
    const stack = kind !== "AUTH" && error instanceof Error && error.stack
      ? truncate(withoutQueries(error.stack), MAX_STACK)
      : undefined

    // keepalive: an error often comes as the page goes away (the service
    // worker reloads it onto a new deploy), and the browser would otherwise
    // abort the upload, leaving the backend a truncated body it rejects.
    apiClient
      .post(
        "/client-errors",
        {
          kind,
          message,
          stack,
          route: truncate(window.location.pathname || "/", MAX_ROUTE),
          release: __APP_RELEASE__,
          platform: getPlatform(),
        },
        { keepalive: true },
      )
      .catch(() => {
        // A failed report is dropped: reporting it would only fail again.
      })
  } catch {
    // Reporting must never break the page it reports on.
  }
}

/**
 * Reports uncaught exceptions and unhandled promise rejections as UNHANDLED.
 * Returns a function that removes the listeners.
 */
export function installGlobalErrorReporting(target: Window = window): () => void {
  const onError = (event: Event) => {
    const { error, message } = event as ErrorEvent
    reportClientError("UNHANDLED", error ?? message)
  }
  const onRejection = (event: Event) => {
    reportClientError("UNHANDLED", (event as PromiseRejectionEvent).reason)
  }
  target.addEventListener("error", onError)
  target.addEventListener("unhandledrejection", onRejection)
  return () => {
    target.removeEventListener("error", onError)
    target.removeEventListener("unhandledrejection", onRejection)
  }
}

/** Test hook: forget what this page load has reported. */
export function resetErrorReportingForTests(): void {
  reported.clear()
}

function messageOf(error: unknown): string {
  if (error instanceof Error) return `${error.name}: ${error.message}`
  if (typeof error === "string") return error || "(empty message)"
  return `Non-Error value thrown (${error === null ? "null" : typeof error})`
}

function withoutQueries(text: string): string {
  return text.replace(/(\bhttps?:\/\/[^\s?#"'()]+)[?#][^\s"'()]*/g, "$1")
}

function truncate(text: string, max: number): string {
  return text.length > max ? text.slice(0, max) : text
}
