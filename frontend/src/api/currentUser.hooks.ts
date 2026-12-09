import { useQuery } from "@tanstack/react-query"
import { currentUserKeys } from "./queryKeys"
import { getCurrentUser } from "./currentUser"

export function useCurrentUser(enabled = true) {
  return useQuery({
    queryKey: currentUserKeys.all,
    queryFn: () => getCurrentUser(),
    enabled,
  })
}

/**
 * Whether the signed-in user holds the admin role. False while loading or on
 * error, so admin-only controls stay hidden until the API says otherwise (the
 * API enforces the role either way).
 */
export function useIsAdmin(enabled = true): boolean {
  return useCurrentUser(enabled).data?.data.attributes.admin === true
}
