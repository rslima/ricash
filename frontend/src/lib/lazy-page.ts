import { lazy, type ComponentType } from "react"

/**
 * `React.lazy` for a route page, which is a named export of its module.
 *
 * When a deploy has replaced the page's chunk, `lib/chunk-reload` prevents
 * Vite's `vite:preloadError` and reloads the page. Vite then resolves the
 * import with `undefined` instead of rejecting it, and reading the page off
 * that threw in render: the route error boundary flashed and reported a
 * RENDER error from a tab that was already reloading. An undefined module
 * now never resolves, so the Suspense fallback stays until the reload
 * replaces the page. A rejected import (a chunk that fails again after the
 * reload) still reaches the error boundary.
 */
export function lazyPage<M extends Record<K, ComponentType>, K extends keyof M & string>(
  load: () => Promise<M>,
  name: K,
) {
  return lazy(async () => {
    const module: M | undefined = await load()
    if (module === undefined) return new Promise<never>(() => {})
    return { default: module[name] }
  })
}
