import { useEffect, useRef } from "react"
import { useNavigate } from "react-router"
import { useAuth as useOidcAuth } from "react-oidc-context"
import { useQueryClient } from "@tanstack/react-query"
import { useTranslation } from "react-i18next"
import { toast } from "sonner"
import { Loader2 } from "lucide-react"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { linkSignInMethod } from "@/api/currentUser"
import { useErrorHandler } from "@/hooks/use-error-handler"
import { completeLinkingSignIn, refreshSessionAfterLinking } from "@/lib/sign-in-linking"

/**
 * Where the identity provider returns after the user signed in with another
 * method to link it (Settings): sends that sign-in's token to the API, which
 * links it and moves its data into this account, then renews the app's own
 * session and goes back to Settings.
 */
export function LinkCallback() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const auth = useOidcAuth()
  const queryClient = useQueryClient()
  const handleError = useErrorHandler()
  // The response's state can be redeemed once; StrictMode runs effects twice.
  const started = useRef(false)

  useEffect(() => {
    if (auth.isLoading || started.current) return
    started.current = true

    const subject = auth.user?.profile.sub
    void (async () => {
      try {
        if (!subject) {
          throw new Error("Not signed in: sign in, then link the other method from Settings")
        }
        const otherToken = await completeLinkingSignIn()
        await linkSignInMethod(otherToken)
        // Ledgers and rates may have moved in: nothing cached is current.
        await queryClient.invalidateQueries()
        toast.success(t("settings.linkSucceeded"))
        if (await refreshSessionAfterLinking(subject)) {
          return
        }
      } catch (error) {
        handleError(error, "linkFailed")
      }
      navigate("/settings", { replace: true })
    })()
  }, [auth.isLoading, auth.user, handleError, navigate, queryClient, t])

  return (
    <div className="flex min-h-screen flex-col items-center justify-center p-4">
      <Card className="w-full max-w-md">
        <CardHeader className="text-center">
          <CardTitle>{t("settings.linking")}</CardTitle>
          <CardDescription>{t("settings.linkingDescription")}</CardDescription>
        </CardHeader>
        <CardContent className="flex justify-center py-6">
          <Loader2 className="h-8 w-8 animate-spin text-primary" />
        </CardContent>
      </Card>
    </div>
  )
}
