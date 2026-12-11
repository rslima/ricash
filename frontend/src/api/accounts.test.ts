import { describe, it, expect, vi } from "vitest"
import {
  getAccounts,
  getAccount,
  createAccount,
  updateAccount,
  deleteAccount,
  copyAccounts,
  getBalanceSummary,
} from "./accounts"
import { apiClient } from "./client"
import type { JsonApiListResponse, JsonApiResponse, AccountResource } from "./types"
import { makeAccount } from "@/test/fixtures"

vi.mock("./client", () => ({
  apiClient: {
    get: vi.fn(),
    post: vi.fn(),
    put: vi.fn(),
    patch: vi.fn(),
    delete: vi.fn(),
  },
}))

const mockAccount = makeAccount()

describe("getAccounts", () => {
  it("fetches accounts for a ledger", async () => {
    const mockResponse: JsonApiListResponse<AccountResource> = {
      data: [mockAccount],
    }
    vi.mocked(apiClient.get).mockResolvedValueOnce(mockResponse)

    const result = await getAccounts("ledger-1")

    expect(apiClient.get).toHaveBeenCalledWith("/ledgers/ledger-1/accounts", undefined)
    expect(result.data).toHaveLength(1)
    expect(result.data[0]?.attributes.name).toBe("Checking Account")
  })

  it("fetches accounts with pagination params", async () => {
    const mockResponse: JsonApiListResponse<AccountResource> = {
      data: [mockAccount],
    }
    vi.mocked(apiClient.get).mockResolvedValueOnce(mockResponse)

    await getAccounts("ledger-1", { "page[number]": 0, "page[size]": 10 })

    expect(apiClient.get).toHaveBeenCalledWith("/ledgers/ledger-1/accounts", {
      "page[number]": 0,
      "page[size]": 10,
    })
  })
})

describe("getBalanceSummary", () => {
  it("flattens the balance-summary document", async () => {
    vi.mocked(apiClient.get).mockResolvedValueOnce({
      data: { type: "balance-summaries", id: "ledger-1", attributes: { balanceByCurrency: { BRL: 1250.5 } } },
    })

    const result = await getBalanceSummary("ledger-1")

    expect(apiClient.get).toHaveBeenCalledWith("/ledgers/ledger-1/accounts/balance-summary")
    expect(result).toEqual({ id: "ledger-1", balanceByCurrency: { BRL: 1250.5 } })
  })
})

describe("getAccount", () => {
  it("fetches a single account by id", async () => {
    const mockResponse: JsonApiResponse<AccountResource> = {
      data: mockAccount,
    }
    vi.mocked(apiClient.get).mockResolvedValueOnce(mockResponse)

    const result = await getAccount("ledger-1", "account-1")

    expect(apiClient.get).toHaveBeenCalledWith("/ledgers/ledger-1/accounts/account-1")
    expect(result.data.id).toBe("account-1")
  })
})

describe("createAccount", () => {
  it("creates an account with required fields", async () => {
    const mockResponse: JsonApiResponse<AccountResource> = {
      data: mockAccount,
    }
    vi.mocked(apiClient.post).mockResolvedValueOnce(mockResponse)

    const result = await createAccount("ledger-1", {
      name: "Checking Account",
      type: "ASSET",
      currency: "USD",
    })

    expect(apiClient.post).toHaveBeenCalledWith("/ledgers/ledger-1/accounts", {
      name: "Checking Account",
      type: "ASSET",
      currency: "USD",
    })
    expect(result.data.attributes.name).toBe("Checking Account")
  })

  it("creates an account with description", async () => {
    const mockResponse: JsonApiResponse<AccountResource> = {
      data: mockAccount,
    }
    vi.mocked(apiClient.post).mockResolvedValueOnce(mockResponse)

    await createAccount("ledger-1", {
      name: "Checking Account",
      type: "ASSET",
      currency: "USD",
      description: "Main checking account",
    })

    expect(apiClient.post).toHaveBeenCalledWith("/ledgers/ledger-1/accounts", {
      name: "Checking Account",
      type: "ASSET",
      currency: "USD",
      description: "Main checking account",
    })
  })

  it("creates an account with parent account", async () => {
    const mockResponse: JsonApiResponse<AccountResource> = {
      data: mockAccount,
    }
    vi.mocked(apiClient.post).mockResolvedValueOnce(mockResponse)

    await createAccount("ledger-1", {
      name: "Sub Account",
      type: "ASSET",
      currency: "USD",
      parentAccountId: "parent-1",
    })

    expect(apiClient.post).toHaveBeenCalledWith("/ledgers/ledger-1/accounts", {
      name: "Sub Account",
      type: "ASSET",
      currency: "USD",
      parentAccountId: "parent-1",
    })
  })

  it("creates accounts of different types", async () => {
    const types = ["ASSET", "LIABILITY", "EQUITY", "INCOME", "EXPENSE"] as const

    for (const type of types) {
      vi.mocked(apiClient.post).mockResolvedValueOnce({
        data: { ...mockAccount, attributes: { ...mockAccount.attributes, type } },
      })

      await createAccount("ledger-1", {
        name: `${type} Account`,
        type,
        currency: "USD",
      })

      expect(apiClient.post).toHaveBeenLastCalledWith("/ledgers/ledger-1/accounts", {
        name: `${type} Account`,
        type,
        currency: "USD",
      })
    }
  })
})

describe("updateAccount", () => {
  it("updates an account", async () => {
    const mockResponse: JsonApiResponse<AccountResource> = {
      data: mockAccount,
    }
    vi.mocked(apiClient.put).mockResolvedValueOnce(mockResponse)

    const updateData = {
      name: "Updated Name",
      description: "Updated description",
      type: "ASSET" as const,
      currency: "USD",
      parentAccountId: null,
    }

    await updateAccount("ledger-1", "account-1", updateData)

    expect(apiClient.put).toHaveBeenCalledWith(
      "/ledgers/ledger-1/accounts/account-1",
      updateData
    )
  })
})

describe("deleteAccount", () => {
  it("deletes an account", async () => {
    vi.mocked(apiClient.delete).mockResolvedValueOnce(undefined)

    await deleteAccount("ledger-1", "account-1")

    expect(apiClient.delete).toHaveBeenCalledWith("/ledgers/ledger-1/accounts/account-1")
  })
})

describe("copyAccounts", () => {
  it("posts the source ledger to the target ledger's copy endpoint", async () => {
    vi.mocked(apiClient.post).mockResolvedValueOnce({ data: [mockAccount] })

    const result = await copyAccounts("next-year", "household")

    expect(apiClient.post).toHaveBeenCalledWith("/ledgers/next-year/accounts/copy", {
      sourceLedgerSlug: "household",
    })
    expect(result.data).toHaveLength(1)
  })
})
