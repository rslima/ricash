import { Suspense } from "react"
import { BrowserRouter, Routes, Route } from "react-router"
import { QueryClientProvider } from "@tanstack/react-query"
import { ReactQueryDevtools } from "@tanstack/react-query-devtools"
import { queryClient } from "@/lib/queryClient"
import { lazyPage } from "@/lib/lazy-page"
import { AuthProvider } from "@/contexts/AuthProvider"
import { ThemeProvider } from "@/contexts/ThemeProvider"
import { Toaster } from "@/components/ui/sonner"
import { Layout } from "@/components/layout/Layout"
import { NativeAuthReturn } from "@/components/NativeAuthReturn"
import { TableSkeleton } from "@/components/ui/table-skeleton"
// The OIDC callback stays eager: it must not depend on a lazy chunk mid-login.
import { Callback } from "@/pages/Callback"
import { LinkCallback } from "@/pages/LinkCallback"
import { NotFound } from "@/pages/NotFound"

// Pages are code-split per route; they use named exports, which lazyPage picks
// (and it rides out the reload onto a new deploy, see lib/lazy-page).
const Dashboard = lazyPage(() => import("@/pages/Dashboard"), "Dashboard")
const Ledgers = lazyPage(() => import("@/pages/Ledgers"), "Ledgers")
const Accounts = lazyPage(() => import("@/pages/Accounts"), "Accounts")
const AccountTransactions = lazyPage(() => import("@/pages/AccountTransactions"), "AccountTransactions")
const Transactions = lazyPage(() => import("@/pages/Transactions"), "Transactions")
const ExchangeRates = lazyPage(() => import("@/pages/ExchangeRates"), "ExchangeRates")
const Instruments = lazyPage(() => import("@/pages/Instruments"), "Instruments")
const InstrumentPrices = lazyPage(() => import("@/pages/InstrumentPrices"), "InstrumentPrices")
const Portfolio = lazyPage(() => import("@/pages/Portfolio"), "Portfolio")
const Settings = lazyPage(() => import("@/pages/Settings"), "Settings")
const Budget = lazyPage(() => import("@/pages/Budget"), "Budget")
const Envelopes = lazyPage(() => import("@/pages/Envelopes"), "Envelopes")
const Reports = lazyPage(() => import("@/pages/Reports"), "Reports")
const CategoryTransactions = lazyPage(() => import("@/pages/CategoryTransactions"), "CategoryTransactions")

// Pages reachable both unscoped (/x) and ledger-scoped (/ledgers/:ledgerSlug/x).
const scopedRoutes = [
  { path: "accounts", element: <Accounts /> },
  { path: "transactions", element: <Transactions /> },
  { path: "budget", element: <Budget /> },
  { path: "envelopes", element: <Envelopes /> },
  { path: "instruments", element: <Instruments /> },
  { path: "instrument-prices", element: <InstrumentPrices /> },
  { path: "portfolio", element: <Portfolio /> },
]

function App() {
  return (
    <QueryClientProvider client={queryClient}>
    <ThemeProvider>
    <AuthProvider>
      <BrowserRouter>
        {/* Native-only: navigates after a deep-link sign-in. Inert on web. */}
        <NativeAuthReturn />
        <Suspense fallback={<TableSkeleton />}>
          <Routes>
            <Route path="/callback" element={<Callback />} />
            <Route path="/link-callback" element={<LinkCallback />} />
            <Route path="/" element={<Layout />}>
              <Route index element={<Dashboard />} />
              <Route path="ledgers" element={<Ledgers />} />
              <Route path="ledgers/:ledgerSlug/accounts/:accountId/transactions" element={<AccountTransactions />} />
              <Route path="ledgers/:ledgerSlug/reports/categories/:accountId" element={<CategoryTransactions />} />
              {scopedRoutes.map(({ path, element }) => (
                <Route key={path} path={path} element={element} />
              ))}
              {scopedRoutes.map(({ path, element }) => (
                <Route key={`scoped-${path}`} path={`ledgers/:ledgerSlug/${path}`} element={element} />
              ))}
              <Route path="exchange-rates" element={<ExchangeRates />} />
              <Route path="reports" element={<Reports />} />
              <Route path="settings" element={<Settings />} />
              <Route path="*" element={<NotFound />} />
            </Route>
          </Routes>
        </Suspense>
      </BrowserRouter>
      <Toaster />
    </AuthProvider>
    </ThemeProvider>
    {import.meta.env.DEV && <ReactQueryDevtools initialIsOpen={false} />}
    </QueryClientProvider>
  )
}

export default App
