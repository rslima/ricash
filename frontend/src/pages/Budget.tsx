import { Fragment, useState, useMemo, useRef } from "react"
import { Link } from "react-router"
import { useTranslation } from "react-i18next"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import { useAuth } from "@/contexts/AuthContext"
import { useEnvelopes, useBudgetSummary, useAllocateEnvelope } from "@/api/envelopes.hooks"
import type { EnvelopeBalance } from "@/api/envelopes"
import type { EnvelopeResource, EnvelopeType } from "@/api/types"
import { formatCurrency, parseMoneyInput } from "@/lib/utils"
import { ChevronDown, ChevronLeft, ChevronRight, FolderOpen, TrendingUp, TrendingDown, PiggyBank } from "lucide-react"
import { cn } from "@/lib/utils"
import { useErrorHandler } from "@/hooks/use-error-handler"
import { SignInRequired } from "@/components/SignInRequired"
import { EmptyState } from "@/components/EmptyState"
import { TableSkeleton } from "@/components/ui/table-skeleton"
import { LedgerSelector } from "@/components/LedgerSelector"
import { useLedgerSelection } from "@/hooks/use-ledger-selection"
import { combineQueries, useQueryErrorToast } from "@/hooks/use-query-error-toast"
import { MONTH_KEYS } from "@/lib/dates"
import { buildTree, type TreeNode } from "@/lib/tree"
import { useExpandableTree } from "@/hooks/use-expandable-tree"

interface BudgetProgressBarProps {
  type: EnvelopeType
  spent: number
  allocated: number
  available: number
  currency: string
}

/**
 * Spent (or, for an income envelope, received) against the allocation. Going
 * past it is a warning for an expense envelope and good news for an income one.
 */
function BudgetProgressBar({ type, spent, allocated, available, currency }: BudgetProgressBarProps) {
  const { t } = useTranslation()
  const isIncome = type === "INCOME"
  const percent = allocated > 0 ? Math.min((spent / allocated) * 100, 100) : 0
  const isOverBudget = !isIncome && spent > allocated
  const isNearLimit = !isIncome && percent >= 80 && percent < 100
  const amount = formatCurrency(Math.abs(available), currency)
  const remaining = available >= 0
    ? t(isIncome ? "budget.toReceive" : "budget.left", { amount })
    : t(isIncome ? "budget.aboveTarget" : "budget.over", { amount })

  return (
    <div className="w-full">
      <div className="h-2 bg-muted rounded-full overflow-hidden">
        <div
          className={cn(
            "h-full transition-all duration-300",
            isOverBudget
              ? "bg-destructive"
              : isNearLimit
              ? "bg-yellow-500"
              : "bg-primary"
          )}
          style={{ width: `${Math.min(percent, 100)}%` }}
        />
      </div>
      <div className="flex justify-between text-xs text-muted-foreground mt-1">
        <span>{formatCurrency(spent, currency)} / {formatCurrency(allocated, currency)}</span>
        <span
          className={cn(
            "font-medium",
            isOverBudget ? "text-destructive" : "text-primary"
          )}
        >
          {remaining}
        </span>
      </div>
    </div>
  )
}

interface EnvelopeBudgetRowProps {
  envelope: EnvelopeResource
  balance: EnvelopeBalance | undefined
  onAllocate: (envelopeId: string, amount: number) => void
  depth: number
  hasChildren: boolean
  isExpanded: boolean
  onToggleExpand: (envelopeId: string) => void
}

/** One envelope's own numbers; a parent's row does not include its children's. */
function EnvelopeBudgetRow({
  envelope,
  balance,
  onAllocate,
  depth,
  hasChildren,
  isExpanded,
  onToggleExpand,
}: EnvelopeBudgetRowProps) {
  const { t } = useTranslation()
  const [isEditing, setIsEditing] = useState(false)
  const [editValue, setEditValue] = useState("")
  // Enter, Escape and blur can each end an edit, and unmounting the focused
  // input can fire a late blur, so only the first of them takes effect.
  const editEndedRef = useRef(false)

  const currency = balance?.currency ?? envelope.attributes.currency
  const allocated = balance?.allocated ?? 0
  const spent = balance?.spent ?? 0
  const available = balance?.available ?? 0
  const rollover = balance?.rollover ?? 0

  const handleEditStart = () => {
    setEditValue(allocated.toString())
    editEndedRef.current = false
    setIsEditing(true)
  }

  const endEdit = (save: boolean) => {
    if (editEndedRef.current) return
    editEndedRef.current = true
    setIsEditing(false)
    if (!save) return
    // Empty or non-numeric cancels instead of allocating 0.
    const amount = parseMoneyInput(editValue)
    if (amount !== null && amount !== allocated) {
      onAllocate(envelope.id, amount)
    }
  }

  const handleKeyDown = (e: React.KeyboardEvent) => {
    if (e.key === "Enter") {
      endEdit(true)
    } else if (e.key === "Escape") {
      endEdit(false)
    }
  }

  return (
    <TableRow>
      <TableCell className="font-medium">
        <div className="flex items-center gap-2" style={{ paddingLeft: `${depth * 24}px` }}>
          {hasChildren ? (
            <Button
              variant="ghost"
              size="icon"
              className="h-6 w-6 p-0"
              aria-label={isExpanded ? t("common.collapse") : t("common.expand")}
              onClick={() => onToggleExpand(envelope.id)}
            >
              {isExpanded ? <ChevronDown className="h-4 w-4" /> : <ChevronRight className="h-4 w-4" />}
            </Button>
          ) : (
            <span className="w-6" />
          )}
          <FolderOpen className="h-4 w-4 text-muted-foreground" />
          {envelope.attributes.name}
        </div>
      </TableCell>
      <TableCell className="text-right font-mono text-muted-foreground">
        {rollover > 0 ? formatCurrency(rollover, currency) : "-"}
      </TableCell>
      <TableCell className="text-right">
        {isEditing ? (
          <Input
            type="number"
            step="0.01"
            inputMode="decimal"
            aria-label={t("budget.allocated")}
            value={editValue}
            onChange={(e) => setEditValue(e.target.value)}
            onBlur={() => endEdit(true)}
            onKeyDown={handleKeyDown}
            className="w-24 h-8 text-right"
            autoFocus
          />
        ) : (
          <Button
            variant="ghost"
            size="sm"
            className="font-mono h-8 px-2"
            onClick={handleEditStart}
          >
            {formatCurrency(allocated, currency)}
          </Button>
        )}
      </TableCell>
      <TableCell className="text-right font-mono">
        {formatCurrency(spent, currency)}
      </TableCell>
      <TableCell className="text-right font-mono">
        <span className={cn(available < 0 && envelope.attributes.type === "EXPENSE" ? "text-destructive" : "text-primary")}>
          {formatCurrency(available, currency)}
        </span>
      </TableCell>
      <TableCell className="w-48">
        <BudgetProgressBar
          type={envelope.attributes.type}
          spent={spent}
          allocated={allocated}
          available={available}
          currency={currency}
        />
      </TableCell>
    </TableRow>
  )
}

interface EnvelopeBudgetRowsProps {
  nodes: TreeNode<EnvelopeResource>[]
  depth: number
  balanceMap: Map<string, EnvelopeBalance>
  expandedIds: Set<string>
  onToggleExpand: (envelopeId: string) => void
  onAllocate: (envelopeId: string, amount: number) => void
}

/** An envelope tree, children indented under their (expanded) parent. */
function EnvelopeBudgetRows({ nodes, depth, balanceMap, expandedIds, onToggleExpand, onAllocate }: EnvelopeBudgetRowsProps) {
  return nodes.map(({ item: envelope, children }) => (
    <Fragment key={envelope.id}>
      <EnvelopeBudgetRow
        envelope={envelope}
        balance={balanceMap.get(envelope.id)}
        onAllocate={onAllocate}
        depth={depth}
        hasChildren={children.length > 0}
        isExpanded={expandedIds.has(envelope.id)}
        onToggleExpand={onToggleExpand}
      />
      {children.length > 0 && expandedIds.has(envelope.id) && (
        <EnvelopeBudgetRows
          nodes={children}
          depth={depth + 1}
          balanceMap={balanceMap}
          expandedIds={expandedIds}
          onToggleExpand={onToggleExpand}
          onAllocate={onAllocate}
        />
      )}
    </Fragment>
  ))
}

export function Budget() {
  const { t } = useTranslation()
  const { isAuthenticated } = useAuth()
  const handleError = useErrorHandler()

  const now = new Date()
  const [selectedYear, setSelectedYear] = useState(now.getFullYear())
  const [selectedMonth, setSelectedMonth] = useState(now.getMonth() + 1)

  // Server state: TanStack Query owns fetching, caching, and loading flags.
  const ledgerSelection = useLedgerSelection()
  const { ledgers, selectedLedgerSlug, setSelectedLedgerSlug, ledgerCurrency } = ledgerSelection

  const envelopesQuery = useEnvelopes(
    selectedLedgerSlug ?? "",
    { "page[size]": 200 },
    isAuthenticated && !!selectedLedgerSlug
  )
  const envelopes = useMemo(() => envelopesQuery.data?.data ?? [], [envelopesQuery.data])

  const budgetQuery = useBudgetSummary(
    selectedLedgerSlug ?? "",
    selectedYear,
    selectedMonth,
    isAuthenticated && !!selectedLedgerSlug
  )
  const balances = useMemo(() => budgetQuery.data?.envelopeBalances ?? [], [budgetQuery.data])
  // One figure per currency, the ledger's first. The fallback covers an API
  // from before toBeBudgetedByCurrency, which only sent the ledger's figure.
  const toBeBudgeted = useMemo(
    () => Object.entries(
      budgetQuery.data?.toBeBudgetedByCurrency ?? { [ledgerCurrency]: budgetQuery.data?.toBeBudgeted ?? 0 }
    ),
    [budgetQuery.data, ledgerCurrency]
  )
  const overbudgeted = toBeBudgeted.some(([, amount]) => amount < 0)
  const moneyToAssign = !overbudgeted && toBeBudgeted.some(([, amount]) => amount > 0)

  const { isLoading } = combineQueries(envelopesQuery, budgetQuery)

  const allocateEnvelopeMutation = useAllocateEnvelope(selectedLedgerSlug ?? "")

  // One tree per section. A child of another type than its parent is a root
  // in its own section, so every envelope appears somewhere.
  const envelopeTrees = useMemo(() => {
    const tree = (type: EnvelopeType) => buildTree(
      envelopes.filter((envelope) => envelope.attributes.type === type),
      (envelope) => envelope.id,
      (envelope) => envelope.attributes.parentEnvelopeId
    )
    return { INCOME: tree("INCOME"), EXPENSE: tree("EXPENSE") }
  }, [envelopes])
  const { expandedIds, toggle } = useExpandableTree(envelopes)

  const balanceMap = useMemo(() => {
    const map = new Map<string, EnvelopeBalance>()
    balances.forEach((balance) => {
      map.set(balance.envelopeId, balance)
    })
    return map
  }, [balances])

  // Surface fetch failures as a toast (mutations report their own errors inline).
  useQueryErrorToast([ledgerSelection, envelopesQuery, budgetQuery])

  const handlePreviousMonth = () => {
    if (selectedMonth === 1) {
      setSelectedMonth(12)
      setSelectedYear(selectedYear - 1)
    } else {
      setSelectedMonth(selectedMonth - 1)
    }
  }

  const handleNextMonth = () => {
    if (selectedMonth === 12) {
      setSelectedMonth(1)
      setSelectedYear(selectedYear + 1)
    } else {
      setSelectedMonth(selectedMonth + 1)
    }
  }

  const handleAllocate = (envelopeId: string, amount: number) => {
    if (!selectedLedgerSlug) return

    // The hook invalidates the budget/envelope keys on success, so no manual refetch.
    allocateEnvelopeMutation.mutate(
      {
        envelopeId,
        data: {
          year: selectedYear,
          month: selectedMonth,
          allocatedAmount: amount,
        },
      },
      {
        onError: (err) => handleError(err, "updateFailed"),
      }
    )
  }

  if (!isAuthenticated) {
    return <SignInRequired resourceKey="nav.budget" />
  }

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-2xl font-bold tracking-tight">{t("budget.title")}</h2>
          <p className="text-muted-foreground">
            {t("budget.subtitle")}
          </p>
        </div>
      </div>

      <LedgerSelector
        ledgers={ledgers}
        selectedSlug={selectedLedgerSlug}
        onSelect={setSelectedLedgerSlug}
      />

      {/* Month Selector */}
      <div className="flex items-center justify-center gap-4">
        <Button variant="outline" size="icon" aria-label={t("budget.previousMonth")} onClick={handlePreviousMonth}>
          <ChevronLeft className="h-4 w-4" />
        </Button>
        <div className="flex items-center gap-2">
          <Select
            value={selectedMonth.toString()}
            onValueChange={(value) => setSelectedMonth(parseInt(value))}
          >
            <SelectTrigger className="w-32">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {MONTH_KEYS.map((month, index) => (
                <SelectItem key={month} value={(index + 1).toString()}>
                  {t(`budget.months.${month}`)}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <Select
            value={selectedYear.toString()}
            onValueChange={(value) => setSelectedYear(parseInt(value))}
          >
            <SelectTrigger className="w-24">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {[selectedYear - 1, selectedYear, selectedYear + 1].map((year) => (
                <SelectItem key={year} value={year.toString()}>
                  {year}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <Button variant="outline" size="icon" aria-label={t("budget.nextMonth")} onClick={handleNextMonth}>
          <ChevronRight className="h-4 w-4" />
        </Button>
      </div>

      {/* To Be Budgeted Card */}
      <Card className={cn(
        "border-2",
        overbudgeted ? "border-destructive bg-destructive/5" : moneyToAssign ? "border-primary bg-primary/5" : ""
      )}>
        <CardHeader className="pb-2">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2">
              <PiggyBank className="h-5 w-5" />
              <CardTitle className="text-lg">{t("budget.toBeBudgeted")}</CardTitle>
            </div>
            <div className="flex flex-col items-end">
              {toBeBudgeted.map(([currency, amount], index) => (
                <span
                  key={currency}
                  className={cn(
                    index === 0 ? "text-2xl font-bold" : "text-lg font-semibold",
                    amount > 0 ? "text-primary" : amount < 0 ? "text-destructive" : ""
                  )}
                >
                  {formatCurrency(amount, currency)}
                </span>
              ))}
            </div>
          </div>
        </CardHeader>
        <CardContent>
          <p className="text-sm text-muted-foreground">
            {overbudgeted
              ? t("budget.overbudgeted")
              : moneyToAssign
              ? t("budget.moneyToAssign")
              : t("budget.fullyAllocated")}
          </p>
        </CardContent>
      </Card>

      {/* Envelopes by Type */}
      {isLoading ? (
        <TableSkeleton />
      ) : !selectedLedgerSlug ? (
        <Card>
          <CardContent>
            <EmptyState
              icon={FolderOpen}
              title={t("budget.noLedgerSelected")}
              description={t("budget.selectLedgerDescription")}
            />
          </CardContent>
        </Card>
      ) : envelopes.length === 0 ? (
        <Card>
          <CardContent>
            <EmptyState
              icon={FolderOpen}
              title={t("budget.noEnvelopes")}
              description={t("budget.noEnvelopesDescription")}
              action={
                <Link to={`/ledgers/${selectedLedgerSlug}/envelopes`}>
                  <Button variant="outline">{t("budget.goToEnvelopes")}</Button>
                </Link>
              }
            />
          </CardContent>
        </Card>
      ) : (
        <div className="space-y-6">
          {/* Income Targets */}
          {envelopeTrees.INCOME.length > 0 && (
            <Card>
              <CardHeader>
                <div className="flex items-center gap-2">
                  <TrendingUp className="h-5 w-5 text-primary" />
                  <CardTitle>{t("budget.incomeTargets")}</CardTitle>
                </div>
                <CardDescription>{t("budget.incomeTargetsDescription")}</CardDescription>
              </CardHeader>
              <CardContent>
                <Table>
                  <TableHeader>
                    <TableRow>
                      <TableHead>{t("common.name")}</TableHead>
                      <TableHead className="text-right">{t("budget.rollover")}</TableHead>
                      <TableHead className="text-right">{t("budget.allocated")}</TableHead>
                      <TableHead className="text-right">{t("budget.received")}</TableHead>
                      <TableHead className="text-right">{t("budget.available")}</TableHead>
                      <TableHead>{t("budget.progress")}</TableHead>
                    </TableRow>
                  </TableHeader>
                  <TableBody>
                    <EnvelopeBudgetRows
                      nodes={envelopeTrees.INCOME}
                      depth={0}
                      balanceMap={balanceMap}
                      expandedIds={expandedIds}
                      onToggleExpand={toggle}
                      onAllocate={handleAllocate}
                    />
                  </TableBody>
                </Table>
              </CardContent>
            </Card>
          )}

          {/* Expense Limits */}
          {envelopeTrees.EXPENSE.length > 0 && (
            <Card>
              <CardHeader>
                <div className="flex items-center gap-2">
                  <TrendingDown className="h-5 w-5 text-destructive" />
                  <CardTitle>{t("budget.expenseLimits")}</CardTitle>
                </div>
                <CardDescription>{t("budget.expenseLimitsDescription")}</CardDescription>
              </CardHeader>
              <CardContent>
                <Table>
                  <TableHeader>
                    <TableRow>
                      <TableHead>{t("common.name")}</TableHead>
                      <TableHead className="text-right">{t("budget.rollover")}</TableHead>
                      <TableHead className="text-right">{t("budget.allocated")}</TableHead>
                      <TableHead className="text-right">{t("budget.spent")}</TableHead>
                      <TableHead className="text-right">{t("budget.available")}</TableHead>
                      <TableHead>{t("budget.progress")}</TableHead>
                    </TableRow>
                  </TableHeader>
                  <TableBody>
                    <EnvelopeBudgetRows
                      nodes={envelopeTrees.EXPENSE}
                      depth={0}
                      balanceMap={balanceMap}
                      expandedIds={expandedIds}
                      onToggleExpand={toggle}
                      onAllocate={handleAllocate}
                    />
                  </TableBody>
                </Table>
              </CardContent>
            </Card>
          )}
        </div>
      )}
    </div>
  )
}
