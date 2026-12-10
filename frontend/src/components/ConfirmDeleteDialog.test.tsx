import { describe, it, expect, vi } from "vitest"
import { screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { ConfirmDeleteDialog } from "./ConfirmDeleteDialog"
import { renderWithProviders } from "@/test/test-utils"

function renderDialog(overrides: Partial<Parameters<typeof ConfirmDeleteDialog>[0]> = {}) {
  const props = {
    open: true,
    onOpenChange: vi.fn(),
    title: "Delete Ledger",
    description: "Everything in it goes.",
    phrase: "Home budget",
    onConfirm: vi.fn(),
    ...overrides,
  }
  renderWithProviders(<ConfirmDeleteDialog {...props} />)
  return props
}

describe("ConfirmDeleteDialog", () => {
  it("enables deletion only once the phrase is typed", async () => {
    const user = userEvent.setup()
    const props = renderDialog()
    const deleteButton = screen.getByRole("button", { name: "Delete" })

    expect(deleteButton).toBeDisabled()
    await user.type(screen.getByLabelText("Type Home budget to confirm"), "Home budge")
    expect(deleteButton).toBeDisabled()

    await user.type(screen.getByLabelText("Type Home budget to confirm"), "t")
    expect(deleteButton).toBeEnabled()
    await user.click(deleteButton)

    expect(props.onConfirm).toHaveBeenCalledOnce()
  })

  it("does not confirm on a near match", async () => {
    const user = userEvent.setup()
    const props = renderDialog()

    await user.type(screen.getByLabelText("Type Home budget to confirm"), "home budget{Enter}")

    expect(screen.getByRole("button", { name: "Delete" })).toBeDisabled()
    expect(props.onConfirm).not.toHaveBeenCalled()
  })

  it("cancels without confirming", async () => {
    const user = userEvent.setup()
    const props = renderDialog()

    await user.click(screen.getByRole("button", { name: "Cancel" }))

    expect(props.onOpenChange).toHaveBeenCalledWith(false)
    expect(props.onConfirm).not.toHaveBeenCalled()
  })

  it("stays disabled while the deletion runs", async () => {
    const user = userEvent.setup()
    renderDialog({ pending: true })

    await user.type(screen.getByLabelText("Type Home budget to confirm"), "Home budget")

    expect(screen.getByRole("button", { name: "Deleting..." })).toBeDisabled()
  })
})
