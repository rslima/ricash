import { Suspense } from "react"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { render, screen } from "@testing-library/react"
import { lazyPage } from "./lazy-page"
import { installChunkReloadHandler } from "./chunk-reload"
import { RouteErrorBoundary } from "@/components/RouteErrorBoundary"
import { reportClientError } from "@/lib/error-reporting"

vi.mock("@/lib/error-reporting", () => ({ reportClientError: vi.fn() }))

function Page() {
  return <p>The page</p>
}

function fakeWindow() {
  return Object.assign(new EventTarget(), { sessionStorage: window.sessionStorage }) as unknown as Window
}

/** What Vite wraps every dynamic import in (its preload helper's error path). */
function vitePreload<M>(target: Window, baseModule: () => Promise<M>): Promise<M | undefined> {
  return baseModule().catch((err: unknown) => {
    const event = Object.assign(new Event("vite:preloadError", { cancelable: true }), { payload: err })
    target.dispatchEvent(event)
    if (!event.defaultPrevented) throw err
    return undefined
  })
}

function renderRoute(load: () => Promise<{ Page: typeof Page } | undefined>) {
  const LazyPage = lazyPage(load as () => Promise<{ Page: typeof Page }>, "Page")
  render(
    <RouteErrorBoundary>
      <Suspense fallback={<p>Loading</p>}>
        <LazyPage />
      </Suspense>
    </RouteErrorBoundary>,
  )
}

beforeEach(() => {
  window.sessionStorage.clear()
  vi.spyOn(console, "error").mockImplementation(() => {})
})

afterEach(() => {
  vi.restoreAllMocks()
})

describe("lazyPage", () => {
  it("renders the module's named export", async () => {
    renderRoute(() => Promise.resolve({ Page }))

    expect(await screen.findByText("The page")).toBeInTheDocument()
  })

  it("stays on the fallback while a stale tab reloads onto the new deploy", async () => {
    const target = fakeWindow()
    const reload = vi.fn()
    installChunkReloadHandler(target, reload)

    renderRoute(() => vitePreload(target, () => Promise.reject(new Error("Failed to fetch dynamically imported module"))))

    await vi.waitFor(() => expect(reload).toHaveBeenCalledOnce())
    // Longer than React's Suspense reveal throttle (300 ms), which would
    // otherwise hide a page that renders or throws late.
    await new Promise((resolve) => setTimeout(resolve, 600))
    expect(screen.getByText("Loading")).toBeInTheDocument()
    expect(screen.queryByText("Something went wrong")).not.toBeInTheDocument()
    expect(reportClientError).not.toHaveBeenCalled()
  })

  it("still lets a chunk that fails again after the reload reach the error boundary", async () => {
    const target = fakeWindow()
    installChunkReloadHandler(target, vi.fn())
    // Reloaded moments ago: the handler no longer prevents the error.
    window.sessionStorage.setItem("ricash:chunk-reload-at", String(Date.now()))

    renderRoute(() => vitePreload(target, () => Promise.reject(new Error("Failed to fetch dynamically imported module"))))

    expect(await screen.findByText("Something went wrong")).toBeInTheDocument()
    expect(reportClientError).toHaveBeenCalledWith("CHUNK_LOAD", expect.any(Error))
  })
})
