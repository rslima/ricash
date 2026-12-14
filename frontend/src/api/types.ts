// JSON:API standard types

export interface JsonApiResource<T extends string, A> {
  type: T
  id: string
  attributes: A
  links?: {
    self?: string
  }
}

export interface JsonApiResponse<T> {
  data: T
  links?: {
    self?: string
    first?: string
    last?: string
    prev?: string | null
    next?: string | null
  }
  meta?: {
    page?: {
      number: number
      size: number
      totalElements: number
      totalPages: number
    }
  }
}

export type JsonApiListResponse<T> = JsonApiResponse<T[]>

// Domain types

/** GET /me: the caller as the API sees them, read from their access token. */
export interface CurrentUserAttributes {
  /** Holds the identity provider's admin role (unlocks admin-only actions). */
  admin: boolean
}

export type CurrentUserResource = JsonApiResource<"users", CurrentUserAttributes>

/** One way to sign in to the account (an identity at the identity provider). */
export interface SignInMethodAttributes {
  /** e.g. "google-oauth2", or "auth0" for email and password */
  provider: string
  connection: string
  social: boolean
}

export type SignInMethodResource = JsonApiResource<"sign-in-methods", SignInMethodAttributes>

export interface LedgerAttributes {
  slug: string
  name: string
  description: string | null
  currency: string
  createdAt: string
  updatedAt: string
}

export type LedgerResource = JsonApiResource<"ledgers", LedgerAttributes>

/** INACTIVE: a closed account. It keeps its history and balance, and leaves the pickers for new entries. */
export type AccountStatus = "ACTIVE" | "INACTIVE"

export interface AccountAttributes {
  slug: string
  name: string
  type: "ASSET" | "LIABILITY" | "EQUITY" | "INCOME" | "EXPENSE"
  currency: string
  status: AccountStatus
  balance: number
  description: string | null
  parentAccountId: string | null
  createdAt: string
  updatedAt: string
}

export type AccountResource = JsonApiResource<"accounts", AccountAttributes>

export interface TransactionAttributes {
  date: string
  description: string
  amount: number
  currency: string
  entries: TransactionEntry[]
  createdAt: string
  updatedAt: string
}

export interface TransactionEntry {
  accountId: string
  accountName: string
  amount: number
  currency: string
  toAmount?: number
  toCurrency?: string
  type: "DEBIT" | "CREDIT"
  instrumentId?: string
  quantity?: number
  instrumentSymbol?: string
  envelopeId?: string
}

export type TransactionResource = JsonApiResource<"transactions", TransactionAttributes>

export interface CategoryTransactionAttributes {
  date: string
  description: string
  amount: number
  currency: string
}

export type CategoryTransactionResource = JsonApiResource<"category-transactions", CategoryTransactionAttributes>

export interface ExchangeRateAttributes {
  fromCurrency: string
  toCurrency: string
  rate: number
  effectiveDate: string
  source: string
  createdAt: string
}

export type ExchangeRateResource = JsonApiResource<"exchange-rates", ExchangeRateAttributes>

/** A directed currency pair with stored rates; the id is "FROM-TO". */
export interface CurrencyPairAttributes {
  fromCurrency: string
  toCurrency: string
}

export type CurrencyPairResource = JsonApiResource<"currency-pairs", CurrencyPairAttributes>

/** Outcome of POST /exchange-rates/refetch: counts of stored provider rates. */
export interface ExchangeRateRefetchAttributes {
  pairs: number
  changed: number
  unchanged: number
  unavailable: number
}

export type ExchangeRateRefetchResource = JsonApiResource<"exchange-rate-refetches", ExchangeRateRefetchAttributes>

// Instrument types

export type InstrumentType = "STOCK" | "ETF" | "TREASURY_BOND" | "FIXED_INCOME" | "FUND"
export type InstrumentStatus = "ACTIVE" | "INACTIVE"

export interface InstrumentAttributes {
  ledgerId: string
  symbol: string
  name: string
  type: InstrumentType
  currency: string
  market?: string
  isin?: string
  status: InstrumentStatus
  createdAt: string
}

export type InstrumentResource = JsonApiResource<"instruments", InstrumentAttributes>

export interface InstrumentPriceAttributes {
  instrumentId: string
  instrumentSymbol?: string
  price: number
  effectiveDate: string
  source: string
  createdAt: string
}

export type InstrumentPriceResource = JsonApiResource<"instrument-prices", InstrumentPriceAttributes>

export interface InstrumentPositionAttributes {
  instrumentId: string
  instrumentSymbol: string
  instrumentName: string
  instrumentType: InstrumentType
  currency: string
  quantity: number
  totalCost: number
  averageCost: number
  currentPrice?: number
  currentValue?: number
  unrealizedGain?: number
  unrealizedGainPercent?: number
}

export type InstrumentPositionResource = JsonApiResource<"positions", InstrumentPositionAttributes>

// Envelope types

export type EnvelopeType = "EXPENSE" | "INCOME"
export type EnvelopeStatus = "ACTIVE" | "ARCHIVED"

export interface EnvelopeAttributes {
  name: string
  description: string | null
  currency: string
  type: EnvelopeType
  status: EnvelopeStatus
  parentEnvelopeId: string | null
  createdAt: string
}

export type EnvelopeResource = JsonApiResource<"envelopes", EnvelopeAttributes>

export interface EnvelopeAllocationAttributes {
  envelopeId: string
  periodYear: number
  periodMonth: number
  allocatedAmount: number
  notes: string | null
  createdAt: string
  updatedAt: string
}

export type EnvelopeAllocationResource = JsonApiResource<"envelope-allocations", EnvelopeAllocationAttributes>

// Pagination params (type alias, not interface: aliases are assignable to
// the client's QueryParams index signature without casts)
export type PaginationParams = {
  "page[number]"?: number
  "page[size]"?: number
}
