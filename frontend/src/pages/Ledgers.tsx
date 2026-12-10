import { useState } from "react"
import { Link } from "react-router"
import { useTranslation } from "react-i18next"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Button } from "@/components/ui/button"
import { Badge } from "@/components/ui/badge"
import { TableSkeleton } from "@/components/ui/table-skeleton"
import { Input } from "@/components/ui/input"
import { CurrencyInput } from "@/components/CurrencyInput"
import { ConfirmDeleteDialog } from "@/components/ConfirmDeleteDialog"
import { Label } from "@/components/ui/label"
import { Checkbox } from "@/components/ui/checkbox"
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"
import { useAuth } from "@/contexts/AuthContext"
import { useLedgers, useCreateLedger, useUpdateLedger, useDeleteLedger } from "@/api/ledgers.hooks"
import type { LedgerResource } from "@/api/types"
import { formatDate } from "@/lib/utils"
import { useIsMobile } from "@/hooks/use-mobile"
import { useErrorHandler } from "@/hooks/use-error-handler"
import { useQueryErrorToast } from "@/hooks/use-query-error-toast"
import { SignInRequired } from "@/components/SignInRequired"
import { EmptyState } from "@/components/EmptyState"
import { Plus, Trash2, BookOpen, MoreHorizontal, Pencil } from "lucide-react"
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"

// copyFromLedgerId is an id, not a slug, so the "none" option cannot collide with a ledger.
const EMPTY_CREATE_FORM = { name: "", description: "", currency: "BRL", copyFromLedgerId: "" }

type CopyPart = "accounts" | "envelopes" | "instruments"
const COPY_PARTS: CopyPart[] = ["accounts", "envelopes", "instruments"]

export function Ledgers() {
  const { t } = useTranslation()
  const { isAuthenticated } = useAuth()
  const handleError = useErrorHandler()
  const isMobile = useIsMobile()
  const [isCreateDialogOpen, setIsCreateDialogOpen] = useState(false)
  const [isEditDialogOpen, setIsEditDialogOpen] = useState(false)
  const [editingLedger, setEditingLedger] = useState<LedgerResource | null>(null)
  const [deletingLedger, setDeletingLedger] = useState<LedgerResource | null>(null)
  const [formData, setFormData] = useState(EMPTY_CREATE_FORM)
  // What to copy from copyFromLedgerId; everything unless unticked.
  const [copyParts, setCopyParts] = useState<Set<CopyPart>>(() => new Set(COPY_PARTS))
  const [editFormData, setEditFormData] = useState({
    name: "",
    description: "",
  })

  // Server state: TanStack Query owns fetching, caching, and loading flags.
  const { data: ledgersResponse, isLoading, isError, error } = useLedgers(isAuthenticated)
  const ledgers = ledgersResponse?.data ?? []
  const createLedgerMutation = useCreateLedger()
  const updateLedgerMutation = useUpdateLedger()
  const deleteLedgerMutation = useDeleteLedger()

  // Surface fetch failures as a toast (mutations report their own errors inline).
  useQueryErrorToast({ isLoading, isError, error })

  const handleDelete = () => {
    if (!deletingLedger) return
    deleteLedgerMutation.mutate(deletingLedger.attributes.slug, {
      onSuccess: () => setDeletingLedger(null),
      onError: (err) => handleError(err, "deleteFailed"),
    })
  }

  const copySourceFor = (part: CopyPart) =>
    copyParts.has(part) ? ledgers.find((l) => l.id === formData.copyFromLedgerId)?.attributes.slug : undefined

  const toggleCopyPart = (part: CopyPart) => {
    const next = new Set(copyParts)
    if (!next.delete(part)) next.add(part)
    setCopyParts(next)
  }

  const handleCreate = (e: React.FormEvent) => {
    e.preventDefault()

    createLedgerMutation.mutate(
      {
        name: formData.name,
        description: formData.description || undefined,
        currency: formData.currency,
        copyAccountsFrom: copySourceFor("accounts"),
        copyEnvelopesFrom: copySourceFor("envelopes"),
        copyInstrumentsFrom: copySourceFor("instruments"),
      },
      {
        onSuccess: () => {
          setIsCreateDialogOpen(false)
          setFormData(EMPTY_CREATE_FORM)
          setCopyParts(new Set(COPY_PARTS))
        },
        onError: (err) => handleError(err, "createFailed"),
      }
    )
  }

  const handleEdit = (ledger: LedgerResource) => {
    setEditingLedger(ledger)
    setEditFormData({
      name: ledger.attributes.name,
      description: ledger.attributes.description || "",
    })
    setIsEditDialogOpen(true)
  }

  const handleUpdate = (e: React.FormEvent) => {
    e.preventDefault()
    if (!editingLedger) return

    updateLedgerMutation.mutate(
      {
        slug: editingLedger.attributes.slug,
        data: {
          name: editFormData.name,
          description: editFormData.description || undefined,
        },
      },
      {
        onSuccess: () => {
          setIsEditDialogOpen(false)
          setEditingLedger(null)
        },
        onError: (err) => handleError(err, "updateFailed"),
      }
    )
  }

  if (!isAuthenticated) {
    return <SignInRequired resourceKey="nav.ledgers" />
  }

  return (
    <div className="space-y-4 md:space-y-6">
      <div className="flex items-start justify-between gap-2">
        <div className="min-w-0">
          <h2 className="text-xl md:text-2xl font-bold tracking-tight">{t("ledgers.title")}</h2>
          <p className="text-sm text-muted-foreground">
            {t("ledgers.subtitle")}
          </p>
        </div>
        <Button size={isMobile ? "sm" : "default"} onClick={() => setIsCreateDialogOpen(true)}>
          <Plus className="mr-1 md:mr-2 h-4 w-4" />
          {isMobile ? t("common.create") : t("ledgers.newLedger")}
        </Button>
      </div>

      <Dialog open={isCreateDialogOpen} onOpenChange={setIsCreateDialogOpen}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>{t("ledgers.createLedger")}</DialogTitle>
            <DialogDescription>
              {t("ledgers.createDescription")}
            </DialogDescription>
          </DialogHeader>
          <form onSubmit={handleCreate}>
            <div className="grid gap-4 py-4">
              <div className="grid gap-2">
                <Label htmlFor="name">{t("common.name")}</Label>
                <Input
                  id="name"
                  value={formData.name}
                  onChange={(e) =>
                    setFormData({ ...formData, name: e.target.value })
                  }
                  placeholder="Personal Finance"
                  required
                />
              </div>
              <div className="grid gap-2">
                <Label htmlFor="currency">{t("common.currency")}</Label>
                <CurrencyInput
                  id="currency"
                  value={formData.currency}
                  onValueChange={(currency) => setFormData({ ...formData, currency })}
                  placeholder="USD"
                  required
                />
              </div>
              <div className="grid gap-2">
                <Label htmlFor="description">{t("common.description")} ({t("common.optional")})</Label>
                <Input
                  id="description"
                  value={formData.description}
                  onChange={(e) =>
                    setFormData({ ...formData, description: e.target.value })
                  }
                  placeholder="Track personal income and expenses"
                />
              </div>
              {ledgers.length > 0 && (
                <div className="grid gap-2">
                  <Label htmlFor="copyFromLedger">
                    {t("ledgers.copyFrom")} ({t("common.optional")})
                  </Label>
                  <Select
                    value={formData.copyFromLedgerId || "none"}
                    onValueChange={(id) =>
                      setFormData({ ...formData, copyFromLedgerId: id === "none" ? "" : id })
                    }
                  >
                    <SelectTrigger id="copyFromLedger">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectItem value="none">{t("common.none")}</SelectItem>
                      {ledgers.map((ledger) => (
                        <SelectItem key={ledger.id} value={ledger.id}>
                          {ledger.attributes.name}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                  {formData.copyFromLedgerId && (
                    <>
                      <div className="flex flex-wrap gap-4 pt-1">
                        {COPY_PARTS.map((part) => (
                          <div key={part} className="flex items-center gap-2">
                            <Checkbox
                              id={`copy-${part}`}
                              checked={copyParts.has(part)}
                              onCheckedChange={() => toggleCopyPart(part)}
                            />
                            <Label htmlFor={`copy-${part}`} className="font-normal">
                              {t(`nav.${part}`)}
                            </Label>
                          </div>
                        ))}
                      </div>
                      <p className="text-xs text-muted-foreground">{t("ledgers.copyHint")}</p>
                    </>
                  )}
                </div>
              )}
            </div>
            <DialogFooter>
              <Button
                type="button"
                variant="outline"
                onClick={() => setIsCreateDialogOpen(false)}
              >
                {t("common.cancel")}
              </Button>
              <Button type="submit" disabled={createLedgerMutation.isPending}>
                {createLedgerMutation.isPending ? t("ledgers.creating") : t("ledgers.createLedger")}
              </Button>
            </DialogFooter>
          </form>
        </DialogContent>
      </Dialog>

      <Dialog open={isEditDialogOpen} onOpenChange={setIsEditDialogOpen}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>{t("ledgers.editLedger")}</DialogTitle>
            <DialogDescription>
              {t("ledgers.editDescription")}
            </DialogDescription>
          </DialogHeader>
          <form onSubmit={handleUpdate}>
            <div className="grid gap-4 py-4">
              <div className="grid gap-2">
                <Label htmlFor="edit-name">{t("common.name")}</Label>
                <Input
                  id="edit-name"
                  value={editFormData.name}
                  onChange={(e) =>
                    setEditFormData({ ...editFormData, name: e.target.value })
                  }
                  placeholder="Personal Finance"
                  required
                />
              </div>
              <div className="grid gap-2">
                <Label htmlFor="edit-description">{t("common.description")} ({t("common.optional")})</Label>
                <Input
                  id="edit-description"
                  value={editFormData.description}
                  onChange={(e) =>
                    setEditFormData({ ...editFormData, description: e.target.value })
                  }
                  placeholder="Track personal income and expenses"
                />
              </div>
            </div>
            <DialogFooter>
              <Button
                type="button"
                variant="outline"
                onClick={() => setIsEditDialogOpen(false)}
              >
                {t("common.cancel")}
              </Button>
              <Button type="submit" disabled={updateLedgerMutation.isPending}>
                {updateLedgerMutation.isPending ? t("ledgers.saving") : t("common.save")}
              </Button>
            </DialogFooter>
          </form>
        </DialogContent>
      </Dialog>

      <Card>
        <CardHeader>
          <CardTitle>{t("ledgers.title")}</CardTitle>
          <CardDescription>
            {t("ledgers.createNew")}
          </CardDescription>
        </CardHeader>
        <CardContent>
          {isLoading ? (
            <TableSkeleton />
          ) : ledgers.length > 0 ? (
            isMobile ? (
            <div className="space-y-2">
              {ledgers.map((ledger) => (
                <div key={ledger.id} className="rounded-lg border bg-card p-3">
                  <div className="flex items-start justify-between">
                    <Link
                      to={`/ledgers/${ledger.attributes.slug}/accounts`}
                      className="min-w-0 flex-1"
                    >
                      <div className="flex items-center gap-2">
                        <BookOpen className="h-4 w-4 text-muted-foreground shrink-0" />
                        <span className="font-medium truncate">{ledger.attributes.name}</span>
                        <Badge variant="secondary" className="shrink-0">{ledger.attributes.currency}</Badge>
                      </div>
                      {ledger.attributes.description && (
                        <p className="text-xs text-muted-foreground mt-1 truncate pl-6">
                          {ledger.attributes.description}
                        </p>
                      )}
                    </Link>
                    <DropdownMenu>
                      <DropdownMenuTrigger asChild>
                        <Button variant="ghost" size="icon" className="h-8 w-8 shrink-0" aria-label={t("common.actions")}>
                          <MoreHorizontal className="h-4 w-4" />
                        </Button>
                      </DropdownMenuTrigger>
                      <DropdownMenuContent align="end">
                        <DropdownMenuItem onClick={() => handleEdit(ledger)}>
                          <Pencil className="mr-2 h-4 w-4" />
                          {t("common.edit")}
                        </DropdownMenuItem>
                        <DropdownMenuItem
                          onClick={() => setDeletingLedger(ledger)}
                          className="text-destructive"
                        >
                          <Trash2 className="mr-2 h-4 w-4" />
                          {t("common.delete")}
                        </DropdownMenuItem>
                      </DropdownMenuContent>
                    </DropdownMenu>
                  </div>
                </div>
              ))}
            </div>
            ) : (
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead>{t("common.name")}</TableHead>
                  <TableHead>{t("common.currency")}</TableHead>
                  <TableHead>{t("common.description")}</TableHead>
                  <TableHead>{t("common.date")}</TableHead>
                  <TableHead className="w-[70px]"></TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {ledgers.map((ledger) => (
                  <TableRow key={ledger.id}>
                    <TableCell>
                      <Link
                        to={`/ledgers/${ledger.attributes.slug}/accounts`}
                        className="font-medium hover:underline flex items-center gap-2"
                      >
                        <BookOpen className="h-4 w-4 text-muted-foreground" />
                        {ledger.attributes.name}
                      </Link>
                    </TableCell>
                    <TableCell>
                      <Badge variant="secondary">
                        {ledger.attributes.currency}
                      </Badge>
                    </TableCell>
                    <TableCell className="text-muted-foreground">
                      {ledger.attributes.description || "—"}
                    </TableCell>
                    <TableCell className="text-muted-foreground">
                      {formatDate(ledger.attributes.createdAt)}
                    </TableCell>
                    <TableCell>
                      <DropdownMenu>
                        <DropdownMenuTrigger asChild>
                          <Button variant="ghost" size="icon" aria-label={t("common.actions")}>
                            <MoreHorizontal className="h-4 w-4" />
                          </Button>
                        </DropdownMenuTrigger>
                        <DropdownMenuContent align="end">
                          <DropdownMenuItem onClick={() => handleEdit(ledger)}>
                            <Pencil className="mr-2 h-4 w-4" />
                            {t("common.edit")}
                          </DropdownMenuItem>
                          <DropdownMenuItem
                            onClick={() => setDeletingLedger(ledger)}
                            className="text-destructive"
                          >
                            <Trash2 className="mr-2 h-4 w-4" />
                            {t("common.delete")}
                          </DropdownMenuItem>
                        </DropdownMenuContent>
                      </DropdownMenu>
                    </TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
            )
          ) : (
            <EmptyState
              icon={BookOpen}
              title={t("ledgers.noLedgers")}
              description={t("ledgers.noLedgersDescription")}
              action={
                <Button onClick={() => setIsCreateDialogOpen(true)}>
                  <Plus className="mr-2 h-4 w-4" />
                  {t("ledgers.createLedger")}
                </Button>
              }
            />
          )}
        </CardContent>
      </Card>

      <ConfirmDeleteDialog
        open={deletingLedger !== null}
        onOpenChange={(open) => {
          if (!open) setDeletingLedger(null)
        }}
        title={t("ledgers.deleteLedger")}
        description={t("ledgers.deleteDescription", { name: deletingLedger?.attributes.name ?? "" })}
        phrase={deletingLedger?.attributes.name ?? ""}
        onConfirm={handleDelete}
        pending={deleteLedgerMutation.isPending}
      />
    </div>
  )
}
