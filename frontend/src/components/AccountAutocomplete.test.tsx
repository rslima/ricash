import { describe, it, expect } from "vitest"
import { screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { renderWithProviders } from "@/test/test-utils"
import { makeAccount } from "@/test/fixtures"
import { AccountAutocomplete } from "./AccountAutocomplete"

const accounts = [
  makeAccount({ id: "checking", attributes: { name: "Checking", parentAccountId: null } }),
  makeAccount({ id: "cards", attributes: { name: "Cards", parentAccountId: null, status: "INACTIVE" } }),
  makeAccount({ id: "old-card", attributes: { name: "Old Card", parentAccountId: "cards" } }),
]

async function openOptions(value: string, hideInactive: boolean) {
  const user = userEvent.setup()
  renderWithProviders(
    <AccountAutocomplete accounts={accounts} value={value} onValueChange={() => {}} hideInactive={hideInactive} />
  )
  await user.click(screen.getByRole("combobox"))
  return screen.getAllByRole("option").map((option) => option.textContent)
}

describe("AccountAutocomplete", () => {
  it("offers every account by default", async () => {
    expect(await openOptions("", false)).toHaveLength(3)
  })

  it("leaves out inactive accounts and those under an inactive parent when asked", async () => {
    expect(await openOptions("", true)).toEqual(["Checking"])
  })

  it("keeps the current value even when it is inactive", async () => {
    const options = await openOptions("old-card", true)

    // Old Card still shows under its path (Cards > Old Card).
    expect(options).toHaveLength(2)
    expect(options).toContain("Checking")
    expect(options.some((option) => option?.includes("Old Card"))).toBe(true)
  })
})
