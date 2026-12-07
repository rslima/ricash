import { useCallback } from "react"
import { useTranslation } from "react-i18next"
import type { TFunction } from "i18next"
import { toast, type ExternalToast } from "sonner"
import { ApiError } from "@/api/client"

/**
 * Options for an API error toast. The description is the server's detail
 * (when the toast shows it) followed by the request id, the key to the
 * backend's log lines; a button copies the request id for a bug report.
 * Undefined when there is nothing to add.
 */
function apiErrorToastOptions(t: TFunction, error: ApiError, detail?: string): ExternalToast | undefined {
  const { requestId } = error
  if (!requestId) {
    return detail ? { description: detail } : undefined
  }
  const reference = t("errors.requestId", { id: requestId })
  return {
    description: detail ? `${detail}\n${reference}` : reference,
    // navigator.clipboard is missing outside secure contexts (e.g. the dev
    // server opened over the LAN); the id is still there to read.
    ...(navigator.clipboard && {
      action: {
        label: t("errors.copyRequestId"),
        onClick: () => {
          // The click dismisses this toast; a failed copy re-shows the id.
          navigator.clipboard.writeText(requestId).then(
            () => toast.success(t("errors.requestIdCopied")),
            () => toast.error(t("errors.copyFailed"), { description: reference })
          )
        },
      },
    }),
  }
}

export function useErrorHandler() {
  const { t } = useTranslation()

  return useCallback((error: unknown, operationKey?: string) => {
    console.error(operationKey ? `Failed to ${operationKey}:` : "Operation failed:", error)

    const operationMessage = operationKey
      ? t(`errors.${operationKey}`, { defaultValue: t("errors.generic") })
      : t("errors.generic")

    if (error instanceof ApiError) {
      if (error.status === 401) {
        // lib/session-recovery owns 401s (silent renew, else back to sign-in)
        // and shows the one session-expired toast; don't stack another here.
        return
      }
      if (error.status === 403) {
        toast.error(t("errors.forbidden"), apiErrorToastOptions(t, error))
        return
      }
      if (error.status === 404) {
        toast.error(t("errors.notFound"), apiErrorToastOptions(t, error))
        return
      }
      // The server's detail says what to fix ("Transaction is not balanced
      // for currency USD: ..."). It is English-only, so the localized message
      // stays as the title.
      if (error.status === 409) {
        toast.error(t("errors.conflict"), apiErrorToastOptions(t, error, error.detail))
        return
      }
      if (error.status === 400) {
        toast.error(operationMessage, apiErrorToastOptions(t, error, error.detail))
        return
      }
      if (error.status >= 500) {
        toast.error(t("errors.serverError"), apiErrorToastOptions(t, error))
        return
      }
      toast.error(operationMessage, apiErrorToastOptions(t, error))
      return
    }

    toast.error(operationMessage)
  }, [t])
}
