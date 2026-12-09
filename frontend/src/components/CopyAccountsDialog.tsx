import { useState } from "react"
import { useTranslation } from "react-i18next"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Label } from "@/components/ui/label"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import { useCopyAccounts } from "@/api/accounts.hooks"
import { useErrorHandler } from "@/hooks/use-error-handler"
import type { LedgerResource } from "@/api/types"

interface CopyAccountsDialogProps {
  open: boolean
  onOpenChange: (open: boolean) => void
  /** The ledger the accounts are copied into. */
  ledger: LedgerResource
  /** All of the user's ledgers; the target itself is left out of the choices. */
  ledgers: LedgerResource[]
}

/** Copies another ledger's account tree (no transactions) into `ledger`. */
export function CopyAccountsDialog({ open, onOpenChange, ledger, ledgers }: CopyAccountsDialogProps) {
  const { t } = useTranslation()
  const handleError = useErrorHandler()
  const [sourceSlug, setSourceSlug] = useState("")
  const copyAccountsMutation = useCopyAccounts(ledger.attributes.slug)
  const sources = ledgers.filter((l) => l.id !== ledger.id)

  const handleOpenChange = (next: boolean) => {
    if (!next) setSourceSlug("")
    onOpenChange(next)
  }

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault()
    if (!sourceSlug) return

    copyAccountsMutation.mutate(sourceSlug, {
      onSuccess: (response) => {
        const count = response.data.length
        toast.success(count > 0 ? t("accounts.copy.copied", { count }) : t("accounts.copy.nothingToCopy"))
        handleOpenChange(false)
      },
      onError: (error) => handleError(error, "copyAccountsFailed"),
    })
  }

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{t("accounts.copy.title")}</DialogTitle>
          <DialogDescription>
            {t("accounts.copy.description", { ledger: ledger.attributes.name })}
          </DialogDescription>
        </DialogHeader>
        <form onSubmit={handleSubmit}>
          <div className="grid gap-2 py-4">
            <Label htmlFor="copy-accounts-source">{t("accounts.copy.source")}</Label>
            <Select value={sourceSlug} onValueChange={setSourceSlug}>
              <SelectTrigger id="copy-accounts-source">
                <SelectValue placeholder={t("accounts.copy.selectSource")} />
              </SelectTrigger>
              <SelectContent>
                {sources.map((source) => (
                  <SelectItem key={source.id} value={source.attributes.slug}>
                    {source.attributes.name}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <DialogFooter>
            <Button type="button" variant="outline" onClick={() => handleOpenChange(false)}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" disabled={!sourceSlug || copyAccountsMutation.isPending}>
              {copyAccountsMutation.isPending ? t("accounts.copy.copying") : t("accounts.copy.submit")}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
