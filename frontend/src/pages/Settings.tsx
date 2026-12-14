import { useTranslation } from "react-i18next"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import { Button } from "@/components/ui/button"
import { Label } from "@/components/ui/label"
import { Input } from "@/components/ui/input"
import { Separator } from "@/components/ui/separator"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import { useState } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { SignInRequired } from "@/components/SignInRequired"
import { ConfirmDeleteDialog } from "@/components/ConfirmDeleteDialog"
import { SignInMethodsCard } from "@/components/SignInMethodsCard"
import { useDeleteCurrentUser } from "@/api/currentUser.hooks"
import { useErrorHandler } from "@/hooks/use-error-handler"
import { useAuth } from "@/contexts/AuthContext"
import { useTheme } from "@/contexts/ThemeContext"
import { languages, changeLanguage } from "@/i18n"

export function Settings() {
  const { t, i18n } = useTranslation()
  const { user, isAuthenticated, logout } = useAuth()
  const { theme, setTheme } = useTheme()
  const queryClient = useQueryClient()
  const handleError = useErrorHandler()
  const deleteAccountMutation = useDeleteCurrentUser()
  const [isDeleteAccountOpen, setIsDeleteAccountOpen] = useState(false)

  const handleDeleteAccount = () => {
    deleteAccountMutation.mutate(undefined, {
      onSuccess: () => {
        // The account is gone: drop everything cached for it, then end the session.
        queryClient.clear()
        logout()
      },
      onError: (err) => handleError(err, "deleteFailed"),
    })
  }

  if (!isAuthenticated) {
    return <SignInRequired description={t("settings.signInToView")} />
  }

  return (
    <div className="space-y-6 max-w-2xl">
      <div>
        <h2 className="text-2xl font-bold tracking-tight">{t("settings.title")}</h2>
        <p className="text-muted-foreground">
          {t("settings.subtitle")}
        </p>
      </div>

      <Card>
        <CardHeader>
          <CardTitle>{t("settings.profile")}</CardTitle>
          <CardDescription>
            {t("settings.profileDescription")}
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="grid gap-2">
            <Label htmlFor="name">{t("settings.fullName")}</Label>
            <Input id="name" value={user?.name || ""} disabled />
          </div>
          <div className="grid gap-2">
            <Label htmlFor="email">{t("settings.email")}</Label>
            <Input id="email" value={user?.email || ""} disabled />
          </div>
          <div className="grid gap-2">
            <Label htmlFor="username">{t("settings.username")}</Label>
            <Input id="username" value={user?.username || ""} disabled />
          </div>
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>{t("settings.preferences")}</CardTitle>
          <CardDescription>
            {t("settings.preferencesDescription")}
          </CardDescription>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="grid gap-2">
            <Label>{t("settings.language")}</Label>
            <Select value={i18n.language} onValueChange={changeLanguage}>
              <SelectTrigger>
                <SelectValue placeholder={t("settings.language")} />
              </SelectTrigger>
              <SelectContent>
                {languages.map((lang) => (
                  <SelectItem key={lang.code} value={lang.code}>
                    {lang.name}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            <p className="text-sm text-muted-foreground">
              {t("settings.languageDescription")}
            </p>
          </div>
          <div className="grid gap-2">
            <Label>{t("settings.theme")}</Label>
            <Select value={theme} onValueChange={(value) => setTheme(value as "light" | "dark" | "system")}>
              <SelectTrigger>
                <SelectValue placeholder={t("settings.theme")} />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="light">{t("settings.themeLight")}</SelectItem>
                <SelectItem value="dark">{t("settings.themeDark")}</SelectItem>
                <SelectItem value="system">{t("settings.themeSystem")}</SelectItem>
              </SelectContent>
            </Select>
            <p className="text-sm text-muted-foreground">
              {t("settings.themeDescription")}
            </p>
          </div>
        </CardContent>
      </Card>

      <SignInMethodsCard />

      <Card>
        <CardHeader>
          <CardTitle>{t("auth.signOut")}</CardTitle>
        </CardHeader>
        <CardContent className="space-y-4">
          <Separator />
          <div className="flex items-center justify-between">
            <div>
              <p className="font-medium">{t("auth.signOut")}</p>
            </div>
            <Button variant="outline" onClick={logout}>
              {t("auth.signOut")}
            </Button>
          </div>
        </CardContent>
      </Card>

      <Card className="border-destructive/50">
        <CardHeader>
          <CardTitle>{t("settings.deleteAccount")}</CardTitle>
          <CardDescription>{t("settings.deleteAccountDescription")}</CardDescription>
        </CardHeader>
        <CardContent>
          <Button variant="destructive" onClick={() => setIsDeleteAccountOpen(true)}>
            {t("settings.deleteAccount")}
          </Button>
        </CardContent>
      </Card>

      <ConfirmDeleteDialog
        open={isDeleteAccountOpen}
        onOpenChange={setIsDeleteAccountOpen}
        title={t("settings.deleteAccount")}
        description={t("settings.deleteAccountConfirmDescription")}
        phrase={user?.email ?? user?.username ?? t("settings.deleteAccountPhrase")}
        onConfirm={handleDeleteAccount}
        pending={deleteAccountMutation.isPending}
      />
    </div>
  )
}
