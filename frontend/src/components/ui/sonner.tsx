import { Toaster as Sonner } from "sonner"

function Toaster() {
  return (
    <Sonner
      position="bottom-right"
      toastOptions={{
        classNames: {
          error: "bg-destructive text-destructive-foreground",
          // Error descriptions put each validation detail, and the error
          // id, on a line of their own.
          description: "whitespace-pre-line",
        },
      }}
    />
  )
}

export { Toaster }
