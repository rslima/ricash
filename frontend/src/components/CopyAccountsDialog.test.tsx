import { describe, it, expect, vi, beforeEach } from "vitest"
import { screen, waitFor } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { toast } from "sonner"
import { CopyAccountsDialog } from "./CopyAccountsDialog"
import * as accountsApi from "@/api/accounts"
import { renderWithProviders } from "@/test/test-utils"
import { makeAccount, makeLedger } from "@/test/fixtures"

vi.mock("@/api/accounts", () => ({
  copyAccounts: vi.fn(),
}))

vi.mock("sonner", () => ({
  toast: { error: vi.fn(), success: vi.fn() },
}))

const target = makeLedger({ id: "ledger-target", attributes: { slug: "next-year", name: "Next Year" } })
const household = makeLedger({ id: "ledger-household", attributes: { slug: "household", name: "Household" } })
const business = makeLedger({ id: "ledger-business", attributes: { slug: "business", name: "Business" } })

function renderDialog(onOpenChange = vi.fn()) {
  renderWithProviders(
    <CopyAccountsDialog open onOpenChange={onOpenChange} ledger={target} ledgers={[target, household, business]} />
  )
  return onOpenChange
}

async function chooseSource(user: ReturnType<typeof userEvent.setup>, name: string) {
  await user.click(screen.getByRole("combobox"))
  await user.click(screen.getByRole("option", { name }))
}

describe("CopyAccountsDialog", () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it("offers every other ledger as the source, not the target itself", async () => {
    const user = userEvent.setup()
    renderDialog()

    expect(screen.getByText(/Adds the other ledger's accounts to Next Year/)).toBeInTheDocument()
    await user.click(screen.getByRole("combobox"))

    expect(screen.getByRole("option", { name: "Household" })).toBeInTheDocument()
    expect(screen.getByRole("option", { name: "Business" })).toBeInTheDocument()
    expect(screen.queryByRole("option", { name: "Next Year" })).not.toBeInTheDocument()
  })

  it("cannot submit until a source is chosen", () => {
    renderDialog()

    expect(screen.getByRole("button", { name: "Copy Accounts" })).toBeDisabled()
  })

  it("copies from the chosen ledger, reports the count and closes", async () => {
    const user = userEvent.setup()
    vi.mocked(accountsApi.copyAccounts).mockResolvedValue({
      data: [makeAccount({ id: "a-1" }), makeAccount({ id: "a-2" })],
    })
    const onOpenChange = renderDialog()

    await chooseSource(user, "Household")
    await user.click(screen.getByRole("button", { name: "Copy Accounts" }))

    await waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false))
    expect(accountsApi.copyAccounts).toHaveBeenCalledWith("next-year", "household")
    expect(toast.success).toHaveBeenCalledWith("Copied 2 accounts")
  })

  it("says so when every account already exists", async () => {
    const user = userEvent.setup()
    vi.mocked(accountsApi.copyAccounts).mockResolvedValue({ data: [] })
    renderDialog()

    await chooseSource(user, "Business")
    await user.click(screen.getByRole("button", { name: "Copy Accounts" }))

    await waitFor(() =>
      expect(toast.success).toHaveBeenCalledWith("Nothing to copy: every account already exists in this ledger")
    )
  })
})
