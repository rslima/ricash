import { useState, type ReactNode } from "react"
import { useTranslation } from "react-i18next"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"

type ConfirmDeleteDialogProps = {
  open: boolean
  onOpenChange: (open: boolean) => void
  title: string
  /** What will be lost. */
  description: ReactNode
  /** What the user must type before the delete button enables (a name, an email). */
  phrase: string
  onConfirm: () => void
  pending?: boolean
}

/**
 * Confirmation for deletions that take a lot with them and cannot be undone:
 * the destructive button stays disabled until the user types the phrase.
 */
export function ConfirmDeleteDialog({
  open,
  onOpenChange,
  title,
  description,
  phrase,
  onConfirm,
  pending = false,
}: ConfirmDeleteDialogProps) {
  const { t } = useTranslation()
  const [typed, setTyped] = useState("")
  const matches = typed.trim() === phrase.trim()

  const handleOpenChange = (next: boolean) => {
    if (!next) setTyped("")
    onOpenChange(next)
  }

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent>
        <form
          onSubmit={(e) => {
            e.preventDefault()
            if (matches && !pending) onConfirm()
          }}
        >
          <DialogHeader>
            <DialogTitle>{title}</DialogTitle>
            <DialogDescription>{description}</DialogDescription>
          </DialogHeader>
          <div className="space-y-2 py-4">
            <Label htmlFor="confirm-delete-phrase">
              {t("common.typeToConfirm", { phrase })}
            </Label>
            <Input
              id="confirm-delete-phrase"
              value={typed}
              onChange={(e) => setTyped(e.target.value)}
              autoComplete="off"
              autoCorrect="off"
              autoCapitalize="off"
              spellCheck={false}
            />
          </div>
          <DialogFooter>
            <Button type="button" variant="outline" onClick={() => handleOpenChange(false)}>
              {t("common.cancel")}
            </Button>
            <Button type="submit" variant="destructive" disabled={!matches || pending}>
              {pending ? t("common.deleting") : t("common.delete")}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
