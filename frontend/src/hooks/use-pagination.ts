import { useCallback, useEffect, useState } from "react"

/**
 * Page/page-size state for `page[number]`/`page[size]` paginated lists.
 * Changing the page size restarts from the first page; `resetPage` is for
 * filter/ledger changes that must do the same. The callbacks are stable so
 * they can appear in effect dependency lists.
 */
export function usePagination(initialPageSize = 20) {
  const [currentPage, setCurrentPage] = useState(0)
  const [pageSize, setPageSizeState] = useState(initialPageSize)

  const setPageSize = useCallback((size: number) => {
    setPageSizeState(size)
    setCurrentPage(0)
  }, [])
  const resetPage = useCallback(() => setCurrentPage(0), [])

  return { currentPage, setCurrentPage, pageSize, setPageSize, resetPage }
}

/**
 * Steps back to the last page when the current one no longer exists, e.g.
 * after deleting the only row on the last page; without it the list would
 * render empty although earlier pages still have rows. Pass `totalPages`
 * only once the query for the current page has succeeded (undefined while it
 * loads), or a page change would bounce straight back.
 */
export function useClampedPage(
  currentPage: number,
  totalPages: number | undefined,
  setCurrentPage: (page: number) => void
) {
  useEffect(() => {
    if (totalPages === undefined) return
    const lastPage = Math.max(totalPages - 1, 0)
    if (currentPage > lastPage) setCurrentPage(lastPage)
  }, [currentPage, totalPages, setCurrentPage])
}
