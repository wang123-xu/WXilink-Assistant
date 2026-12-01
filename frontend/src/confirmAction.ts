import { shallowRef } from 'vue'

interface Decision {
  title: string
  message: string
  action: string
  resolve: (confirmed: boolean) => void
}

export const pendingDecision = shallowRef<Decision>()

export function confirmAction(title: string, message: string, action: string) {
  if (pendingDecision.value) return Promise.resolve(false)
  return new Promise<boolean>((resolve) => {
    pendingDecision.value = { title, message, action, resolve }
  })
}

export function settleDecision(confirmed: boolean) {
  const current = pendingDecision.value
  pendingDecision.value = undefined
  current?.resolve(confirmed)
}
