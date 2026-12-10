import { useEffect, useState } from "react"
import { todayISO } from "@/lib/dates"
import { useTranslation } from "react-i18next"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { CurrencyInput } from "@/components/CurrencyInput"
import { Label } from "@/components/ui/label"
import { Skeleton } from "@/components/ui/skeleton"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table"
import { useAuth } from "@/contexts/AuthContext"
import {
  useExchangeRates,
  useCreateExchangeRate,
  useDeleteExchangeRate,
  useFetchExchangeRate,
  useRefetchExchangeRates,
} from "@/api/exchangeRates.hooks"
import { useIsAdmin } from "@/api/currentUser.hooks"
import { formatDate } from "@/lib/utils"
import { TrendingUp, Plus, Trash2, Download, RefreshCw } from "lucide-react"
import { toast } from "sonner"
import { useErrorHandler } from "@/hooks/use-error-handler"
import { useClampedPage, usePagination } from "@/hooks/use-pagination"
import { TablePagination } from "@/components/TablePagination"
import { ExchangeRateHistoryChart } from "@/components/charts/ExchangeRateHistoryChart"

export function ExchangeRates() {
  const { t } = useTranslation()
  const handleError = useErrorHandler()
  const { isAuthenticated } = useAuth()
  const [isCreateDialogOpen, setIsCreateDialogOpen] = useState(false)
  const [isFetchDialogOpen, setIsFetchDialogOpen] = useState(false)

  // Create form state
  const [fromCurrency, setFromCurrency] = useState("")
  const [toCurrency, setToCurrency] = useState("")
  const [rate, setRate] = useState("")
  const [effectiveDate, setEffectiveDate] = useState(todayISO())

  // Fetch-from-external form state
  const [fetchFrom, setFetchFrom] = useState("")
  const [fetchTo, setFetchTo] = useState("")
  const [fetchDate, setFetchDate] = useState(todayISO())

  // Server state: TanStack Query owns fetching, caching, and loading flags.
  const { currentPage, setCurrentPage, pageSize, setPageSize } = usePagination(50)
  const ratesQuery = useExchangeRates({ "page[number]": currentPage, "page[size]": pageSize }, isAuthenticated)
  const { data: resp, isLoading, isError, error } = ratesQuery
  const totalPages = resp?.meta?.page?.totalPages ?? 0
  const totalElements = resp?.meta?.page?.totalElements ?? 0
  useClampedPage(currentPage, ratesQuery.isSuccess ? totalPages : undefined, setCurrentPage)
  const exchangeRates = resp?.data ?? []
  const createExchangeRateMutation = useCreateExchangeRate()
  const deleteExchangeRateMutation = useDeleteExchangeRate()
  const fetchExchangeRateMutation = useFetchExchangeRate()
  const refetchExchangeRatesMutation = useRefetchExchangeRates()
  const [isRefetchDialogOpen, setIsRefetchDialogOpen] = useState(false)
  // Provider fetches, and deleting a shared provider rate, are admin-only
  // (the API answers 403 otherwise). Manual rates belong to the user.
  const isAdmin = useIsAdmin(isAuthenticated)

  // Surface fetch failures as a toast (mutations report their own errors inline).
  useEffect(() => {
    if (isError) handleError(error, "fetchFailed")
  }, [isError, error, handleError])

  const resetForm = () => {
    setFromCurrency("")
    setToCurrency("")
    setRate("")
    setEffectiveDate(todayISO())
  }

  const isFormValid = () => {
    return (
      fromCurrency.length === 3 &&
      toCurrency.length === 3 &&
      parseFloat(rate) > 0 &&
      effectiveDate
    )
  }

  const handleSubmit = () => {
    if (!isFormValid()) return

    createExchangeRateMutation.mutate(
      {
        fromCurrency,
        toCurrency,
        rate: parseFloat(rate),
        effectiveDate
      },
      {
        onSuccess: () => {
          setIsCreateDialogOpen(false)
          resetForm()
        },
        onError: (err) => handleError(err, "createFailed"),
      }
    )
  }

  const handleDelete = (id: string) => {
    if (!confirm(t("exchangeRates.confirmDelete"))) return

    deleteExchangeRateMutation.mutate(id, {
      onError: (err) => handleError(err, "deleteFailed"),
    })
  }

  const resetFetchForm = () => {
    setFetchFrom("")
    setFetchTo("")
    setFetchDate(todayISO())
  }

  const isFetchFormValid = () => {
    return (
      fetchFrom.length === 3 &&
      fetchTo.length === 3 &&
      fetchFrom !== fetchTo &&
      !!fetchDate
    )
  }

  const handleFetch = () => {
    if (!isFetchFormValid()) return

    fetchExchangeRateMutation.mutate(
      {
        fromCurrency: fetchFrom,
        toCurrency: fetchTo,
        date: fetchDate,
      },
      {
        onSuccess: () => {
          setIsFetchDialogOpen(false)
          resetFetchForm()
        },
        onError: (err) => handleError(err, "fetchRateFailed"),
      }
    )
  }

  const handleRefetch = () => {
    refetchExchangeRatesMutation.mutate(undefined, {
      onSuccess: (response) => {
        setIsRefetchDialogOpen(false)
        const { changed, unchanged, unavailable } = response.data.attributes
        toast.success(t("exchangeRates.refetch.done", { changed, unchanged, unavailable }))
      },
      onError: (err) => handleError(err, "refetchRatesFailed"),
    })
  }

  const getSourceBadgeVariant = (source: string): "default" | "secondary" | "outline" => {
    switch (source) {
      case "MANUAL":
        return "default"
      case "EXTERNAL_API":
        return "secondary"
      default:
        return "outline"
    }
  }

  if (!isAuthenticated) {
    return (
      <div className="flex flex-col items-center justify-center h-full">
        <Card className="w-full max-w-md">
          <CardHeader className="text-center">
            <CardTitle>{t("auth.signInRequired")}</CardTitle>
            <CardDescription>
              {t("auth.pleaseSignIn", { resource: t("nav.exchangeRates").toLowerCase() })}
            </CardDescription>
          </CardHeader>
        </Card>
      </div>
    )
  }

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-3xl font-bold tracking-tight">{t("exchangeRates.title")}</h1>
          <p className="text-muted-foreground">{t("exchangeRates.description")}</p>
        </div>
        <div className="flex items-center gap-2">
          {isAdmin && (
            <>
              <Button variant="outline" onClick={() => setIsRefetchDialogOpen(true)}>
                <RefreshCw className="mr-2 h-4 w-4" />
                {t("exchangeRates.refetch.button")}
              </Button>
              <Button variant="outline" onClick={() => setIsFetchDialogOpen(true)}>
                <Download className="mr-2 h-4 w-4" />
                {t("exchangeRates.fetchRate")}
              </Button>
            </>
          )}
          <Button onClick={() => setIsCreateDialogOpen(true)}>
            <Plus className="mr-2 h-4 w-4" />
            {t("exchangeRates.newRate")}
          </Button>
        </div>
      </div>

      {/* Create Dialog */}
      <Dialog open={isCreateDialogOpen} onOpenChange={(open) => {
        setIsCreateDialogOpen(open)
        if (!open) resetForm()
      }}>
        <DialogContent className="sm:max-w-[425px]">
          <DialogHeader>
            <DialogTitle>{t("exchangeRates.createRate")}</DialogTitle>
            <DialogDescription>
              {t("exchangeRates.createRateDescription")}
            </DialogDescription>
          </DialogHeader>
          <div className="grid gap-4 py-4">
            <div className="grid grid-cols-4 items-center gap-4">
              <Label htmlFor="fromCurrency" className="text-right">
                {t("exchangeRates.from")}
              </Label>
              <CurrencyInput
                id="fromCurrency"
                value={fromCurrency}
                onValueChange={setFromCurrency}
                placeholder="USD"
                className="col-span-3"
              />
            </div>
            <div className="grid grid-cols-4 items-center gap-4">
              <Label htmlFor="toCurrency" className="text-right">
                {t("exchangeRates.to")}
              </Label>
              <CurrencyInput
                id="toCurrency"
                value={toCurrency}
                onValueChange={setToCurrency}
                placeholder="BRL"
                className="col-span-3"
              />
            </div>
            <div className="grid grid-cols-4 items-center gap-4">
              <Label htmlFor="rate" className="text-right">
                {t("exchangeRates.rate")}
              </Label>
              <Input
                id="rate"
                type="number"
                step="0.000001"
                min="0"
                value={rate}
                onChange={(e) => setRate(e.target.value)}
                placeholder="5.50"
                className="col-span-3"
              />
            </div>
            <div className="grid grid-cols-4 items-center gap-4">
              <Label htmlFor="effectiveDate" className="text-right">
                {t("exchangeRates.effectiveDate")}
              </Label>
              <Input
                id="effectiveDate"
                type="date"
                value={effectiveDate}
                onChange={(e) => setEffectiveDate(e.target.value)}
                className="col-span-3"
              />
            </div>
            {fromCurrency && toCurrency && rate && (
              <p className="text-sm text-muted-foreground text-center">
                1 {fromCurrency} = {rate} {toCurrency}
              </p>
            )}
          </div>
          <DialogFooter>
            <Button
              type="submit"
              onClick={handleSubmit}
              disabled={!isFormValid() || createExchangeRateMutation.isPending}
            >
              {createExchangeRateMutation.isPending ? t("exchangeRates.creating") : t("common.create")}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* Re-fetch stored provider rates Dialog */}
      <Dialog open={isRefetchDialogOpen} onOpenChange={setIsRefetchDialogOpen}>
        <DialogContent className="sm:max-w-[425px]">
          <DialogHeader>
            <DialogTitle>{t("exchangeRates.refetch.title")}</DialogTitle>
            <DialogDescription>{t("exchangeRates.refetch.description")}</DialogDescription>
          </DialogHeader>
          <DialogFooter>
            <Button onClick={handleRefetch} disabled={refetchExchangeRatesMutation.isPending}>
              {refetchExchangeRatesMutation.isPending
                ? t("exchangeRates.refetch.running")
                : t("exchangeRates.refetch.confirm")}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* Fetch-from-external Dialog */}
      <Dialog open={isFetchDialogOpen} onOpenChange={(open) => {
        setIsFetchDialogOpen(open)
        if (!open) resetFetchForm()
      }}>
        <DialogContent className="sm:max-w-[425px]">
          <DialogHeader>
            <DialogTitle>{t("exchangeRates.fetchRateTitle")}</DialogTitle>
            <DialogDescription>
              {t("exchangeRates.fetchRateDescription")}
            </DialogDescription>
          </DialogHeader>
          <div className="grid gap-4 py-4">
            <div className="grid grid-cols-4 items-center gap-4">
              <Label htmlFor="fetchFrom" className="text-right">
                {t("exchangeRates.from")}
              </Label>
              <CurrencyInput
                id="fetchFrom"
                value={fetchFrom}
                onValueChange={setFetchFrom}
                placeholder="USD"
                className="col-span-3"
              />
            </div>
            <div className="grid grid-cols-4 items-center gap-4">
              <Label htmlFor="fetchTo" className="text-right">
                {t("exchangeRates.to")}
              </Label>
              <CurrencyInput
                id="fetchTo"
                value={fetchTo}
                onValueChange={setFetchTo}
                placeholder="BRL"
                className="col-span-3"
              />
            </div>
            <div className="grid grid-cols-4 items-center gap-4">
              <Label htmlFor="fetchDate" className="text-right">
                {t("exchangeRates.effectiveDate")}
              </Label>
              <Input
                id="fetchDate"
                type="date"
                value={fetchDate}
                onChange={(e) => setFetchDate(e.target.value)}
                className="col-span-3"
              />
            </div>
          </div>
          <DialogFooter>
            <Button
              type="submit"
              onClick={handleFetch}
              disabled={!isFetchFormValid() || fetchExchangeRateMutation.isPending}
            >
              {fetchExchangeRateMutation.isPending ? t("exchangeRates.fetching") : t("exchangeRates.fetchRate")}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <ExchangeRateHistoryChart />

      <Card>
        <CardHeader>
          <div className="flex items-center justify-between">
            <div className="flex items-center space-x-2">
              <TrendingUp className="h-5 w-5 text-muted-foreground" />
              <CardTitle>{t("exchangeRates.rates")}</CardTitle>
            </div>
          </div>
          <CardDescription>
            {t("exchangeRates.ratesDescription")}
          </CardDescription>
        </CardHeader>
        <CardContent>
          {isLoading ? (
            <div className="space-y-2">
              {[1, 2, 3].map((i) => (
                <Skeleton key={i} className="h-12 w-full" />
              ))}
            </div>
          ) : exchangeRates.length === 0 ? (
            <div className="flex flex-col items-center justify-center py-8 text-center">
              <TrendingUp className="h-12 w-12 text-muted-foreground mb-4" />
              <h3 className="text-lg font-semibold">{t("exchangeRates.noRates")}</h3>
              <p className="text-muted-foreground">
                {t("exchangeRates.noRatesDescription")}
              </p>
            </div>
          ) : (
            <>
            <div className="rounded-md border">
              <Table>
                <TableHeader>
                  <TableRow>
                    <TableHead>{t("exchangeRates.from")}</TableHead>
                    <TableHead>{t("exchangeRates.to")}</TableHead>
                    <TableHead className="text-right">{t("exchangeRates.rate")}</TableHead>
                    <TableHead>{t("exchangeRates.effectiveDate")}</TableHead>
                    <TableHead>{t("exchangeRates.source")}</TableHead>
                    <TableHead>{t("exchangeRates.createdAt")}</TableHead>
                    <TableHead className="w-[70px]"></TableHead>
                  </TableRow>
                </TableHeader>
                <TableBody>
                  {exchangeRates.map((rate) => (
                    <TableRow key={rate.id}>
                      <TableCell className="font-medium">
                        <Badge variant="outline">{rate.attributes.fromCurrency}</Badge>
                      </TableCell>
                      <TableCell>
                        <Badge variant="outline">{rate.attributes.toCurrency}</Badge>
                      </TableCell>
                      <TableCell className="text-right font-mono">
                        {rate.attributes.rate.toFixed(6)}
                      </TableCell>
                      <TableCell>{formatDate(rate.attributes.effectiveDate)}</TableCell>
                      <TableCell>
                        <Badge variant={getSourceBadgeVariant(rate.attributes.source)}>
                          {rate.attributes.source}
                        </Badge>
                      </TableCell>
                      <TableCell className="text-muted-foreground">
                        {formatDate(rate.attributes.createdAt)}
                      </TableCell>
                      <TableCell>
                        {(rate.attributes.source === "MANUAL" || isAdmin) && (
                          <Button
                            variant="ghost"
                            size="icon"
                            aria-label={t("common.delete")}
                            onClick={() => handleDelete(rate.id)}
                            className="text-destructive hover:text-destructive"
                          >
                            <Trash2 className="h-4 w-4" />
                          </Button>
                        )}
                      </TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            </div>
            <TablePagination
              currentPage={currentPage}
              totalPages={totalPages}
              totalElements={totalElements}
              totalLabel={t("exchangeRates.totalRates", { count: totalElements })}
              pageSize={pageSize}
              pageSizeOptions={[20, 50, 100]}
              onPageChange={setCurrentPage}
              onPageSizeChange={setPageSize}
            />
            </>
          )}
        </CardContent>
      </Card>
    </div>
  )
}
