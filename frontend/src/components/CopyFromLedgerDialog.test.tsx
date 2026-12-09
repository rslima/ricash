import { describe, it, expect, vi, beforeEach } from "vitest"
import { screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { toast } from "sonner"
import { CopyFromLedgerDialog } from "./CopyFromLedgerDialog"
import { ApiError } from "@/api/client"
import { renderWithProviders } from "@/test/test-utils"
import { makeLedger } from "@/test/fixtures"

vi.mock("sonner", () => ({
  toast: { error: vi.fn(), success: vi.fn() },
}))

const target = makeLedger({ id: "ledger-target", attributes: { slug: "next-year", name: "Next Year" } })
const household = makeLedger({ id: "ledger-household", attributes: { slug: "household", name: "Household" } })
const business = makeLedger({ id: "ledger-business", attributes: { slug: "business", name: "Business" } })

function renderDialog(
  onCopy: (slug: string) => Promise<{ data: unknown[] }>,
  textKey: "accounts.copy" | "envelopes.copy" | "instruments.copy" = "accounts.copy"
) {
  const onOpenChange = vi.fn()
  renderWithProviders(
    <CopyFromLedgerDialog
      open
      onOpenChange={onOpenChange}
      ledger={target}
      ledgers={[target, household, business]}
      textKey={textKey}
      onCopy={onCopy}
      isPending={false}
    />
  )
  return onOpenChange
}

async function chooseSource(user: ReturnType<typeof userEvent.setup>, name: string) {
  await user.click(screen.getByRole("combobox"))
  await user.click(screen.getByRole("option", { name }))
}

describe("CopyFromLedgerDialog", () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it("offers every other ledger as the source, not the target itself", async () => {
    const user = userEvent.setup()
    renderDialog(vi.fn())

    expect(screen.getByText(/Adds the other ledger's accounts to Next Year/)).toBeInTheDocument()
    await user.click(screen.getByRole("combobox"))

    expect(screen.getByRole("option", { name: "Household" })).toBeInTheDocument()
    expect(screen.getByRole("option", { name: "Business" })).toBeInTheDocument()
    expect(screen.queryByRole("option", { name: "Next Year" })).not.toBeInTheDocument()
  })

  it("cannot submit until a source is chosen", () => {
    renderDialog(vi.fn())

    expect(screen.getByRole("button", { name: "Copy Accounts" })).toBeDisabled()
  })

  it("copies from the chosen ledger, reports the count and closes", async () => {
    const user = userEvent.setup()
    const onCopy = vi.fn().mockResolvedValue({ data: [{}, {}] })
    const onOpenChange = renderDialog(onCopy)

    await chooseSource(user, "Household")
    await user.click(screen.getByRole("button", { name: "Copy Accounts" }))

    await waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false))
    expect(onCopy).toHaveBeenCalledWith("household")
    expect(toast.success).toHaveBeenCalledWith("Copied 2 accounts")
  })

  it("uses the resource's own texts", async () => {
    const user = userEvent.setup()
    const onCopy = vi.fn().mockResolvedValue({ data: [{}] })
    renderDialog(onCopy, "instruments.copy")

    expect(screen.getByRole("heading", { name: "Copy Instruments from Another Ledger" })).toBeInTheDocument()
    expect(screen.getByText(/with their price history/)).toBeInTheDocument()
    await chooseSource(user, "Business")
    await user.click(screen.getByRole("button", { name: "Copy Instruments" }))

    await waitFor(() => expect(toast.success).toHaveBeenCalledWith("Copied 1 instrument"))
  })

  it("says so when everything already exists", async () => {
    const user = userEvent.setup()
    renderDialog(vi.fn().mockResolvedValue({ data: [] }), "envelopes.copy")

    await chooseSource(user, "Business")
    await user.click(screen.getByRole("button", { name: "Copy Envelopes" }))

    await waitFor(() =>
      expect(toast.success).toHaveBeenCalledWith("Nothing to copy: every envelope already exists in this ledger")
    )
  })

  it("stays open and reports a failed copy", async () => {
    const user = userEvent.setup()
    const onCopy = vi.fn().mockRejectedValue(new ApiError(400, "Bad Request", "Source ledger not found: household"))
    const onOpenChange = renderDialog(onCopy)

    await chooseSource(user, "Household")
    await user.click(screen.getByRole("button", { name: "Copy Accounts" }))

    await waitFor(() => expect(toast.error).toHaveBeenCalled())
    expect(vi.mocked(toast.error).mock.calls[0]?.[0]).toBe("Failed to copy. Please try again.")
    expect(onOpenChange).not.toHaveBeenCalledWith(false)
  })
})
