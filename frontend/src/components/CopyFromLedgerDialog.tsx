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
import { useErrorHandler } from "@/hooks/use-error-handler"
import type { LedgerResource } from "@/api/types"

interface CopyFromLedgerDialogProps {
  open: boolean
  onOpenChange: (open: boolean) => void
  /** The ledger the resources are copied into. */
  ledger: LedgerResource
  /** All of the user's ledgers; the target itself is left out of the choices. */
  ledgers: LedgerResource[]
  /** Where the resource-specific texts live: title, description, submit, copied, nothingToCopy. */
  textKey: "accounts.copy" | "envelopes.copy" | "instruments.copy"
  /** Runs the copy (the page's copy mutation); resolves to the resources created. */
  onCopy: (sourceLedgerSlug: string) => Promise<{ data: unknown[] }>
  isPending: boolean
}

/** Copies another ledger's accounts, envelopes or instruments into `ledger`. */
export function CopyFromLedgerDialog({
  open,
  onOpenChange,
  ledger,
  ledgers,
  textKey,
  onCopy,
  isPending,
}: CopyFromLedgerDialogProps) {
  const { t } = useTranslation()
  const handleError = useErrorHandler()
  const [sourceSlug, setSourceSlug] = useState("")
  const sources = ledgers.filter((l) => l.id !== ledger.id)

  const handleOpenChange = (next: boolean) => {
    if (!next) setSourceSlug("")
    onOpenChange(next)
  }

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    if (!sourceSlug) return

    try {
      const { data } = await onCopy(sourceSlug)
      toast.success(data.length > 0 ? t(`${textKey}.copied`, { count: data.length }) : t(`${textKey}.nothingToCopy`))
      handleOpenChange(false)
    } catch (error) {
      handleError(error, "copyFromLedgerFailed")
    }
  }

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{t(`${textKey}.title`)}</DialogTitle>
          <DialogDescription>
            {t(`${textKey}.description`, { ledger: ledger.attributes.name })}
          </DialogDescription>
        </DialogHeader>
        <form onSubmit={handleSubmit}>
          <div className="grid gap-2 py-4">
            <Label htmlFor="copy-from-ledger-source">{t("copyFromLedger.source")}</Label>
            <Select value={sourceSlug} onValueChange={setSourceSlug}>
              <SelectTrigger id="copy-from-ledger-source">
                <SelectValue placeholder={t("copyFromLedger.selectSource")} />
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
            <Button type="submit" disabled={!sourceSlug || isPending}>
              {isPending ? t("copyFromLedger.copying") : t(`${textKey}.submit`)}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
