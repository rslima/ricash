import { useState } from "react"
import { useTranslation } from "react-i18next"
import type { TFunction } from "i18next"
import { Button } from "@/components/ui/button"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"
import { useSignInMethods } from "@/api/currentUser.hooks"
import type { SignInMethodAttributes } from "@/api/types"
import { useErrorHandler } from "@/hooks/use-error-handler"
import { isNativePlatform } from "@/lib/capacitor"
import { startLinkingSignIn } from "@/lib/sign-in-linking"

const PROVIDER_NAMES: Record<string, string> = {
  "google-oauth2": "Google",
  apple: "Apple",
  windowslive: "Microsoft",
  github: "GitHub",
  facebook: "Facebook",
}

function methodName(method: SignInMethodAttributes, t: TFunction): string {
  if (method.provider === "auth0") return t("settings.signInMethodEmailPassword")
  return PROVIDER_NAMES[method.provider] ?? method.connection
}

/**
 * Settings: the account's sign-in methods, and linking another one. Linking
 * leaves for the identity provider to sign in with the other method (web
 * only: the native apps would need a second round trip through their URL
 * scheme, and a link made on the web holds everywhere).
 */
export function SignInMethodsCard() {
  const { t } = useTranslation()
  const handleError = useErrorHandler()
  const signInMethods = useSignInMethods()
  const [isConfirmOpen, setIsConfirmOpen] = useState(false)
  const [isLeaving, setIsLeaving] = useState(false)

  const handleContinue = async () => {
    setIsLeaving(true)
    try {
      await startLinkingSignIn()
    } catch (error) {
      setIsLeaving(false)
      handleError(error, "linkFailed")
    }
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle>{t("settings.signInMethods")}</CardTitle>
        <CardDescription>{t("settings.signInMethodsDescription")}</CardDescription>
      </CardHeader>
      <CardContent className="space-y-4">
        {signInMethods.isError ? (
          <p className="text-sm text-muted-foreground">{t("settings.signInMethodsUnavailable")}</p>
        ) : (
          signInMethods.data &&
          signInMethods.data.length > 0 && (
            <ul className="space-y-1" aria-label={t("settings.signInMethods")}>
              {signInMethods.data.map((method) => (
                <li key={method.id} className="text-sm font-medium">
                  {methodName(method.attributes, t)}
                </li>
              ))}
            </ul>
          )
        )}
        {isNativePlatform() ? (
          <p className="text-sm text-muted-foreground">{t("settings.linkOnWeb")}</p>
        ) : (
          <div className="flex items-center justify-between gap-4">
            <p className="text-sm text-muted-foreground">{t("settings.linkSignInMethodDescription")}</p>
            <Button variant="outline" onClick={() => setIsConfirmOpen(true)}>
              {t("settings.linkSignInMethod")}
            </Button>
          </div>
        )}
      </CardContent>

      <Dialog open={isConfirmOpen} onOpenChange={setIsConfirmOpen}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>{t("settings.linkConfirmTitle")}</DialogTitle>
            <DialogDescription>{t("settings.linkConfirmDescription")}</DialogDescription>
          </DialogHeader>
          <DialogFooter>
            <Button variant="outline" onClick={() => setIsConfirmOpen(false)}>
              {t("common.cancel")}
            </Button>
            <Button onClick={handleContinue} disabled={isLeaving}>
              {t("settings.linkContinue")}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </Card>
  )
}
