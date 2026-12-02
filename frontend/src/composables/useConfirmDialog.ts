import { onBeforeUnmount, shallowRef } from 'vue'

export interface Confirmation {
  title: string
  message?: string
  confirmText?: string
  cancelText?: string
  danger?: boolean
}

export function useConfirmDialog() {
  const confirmation = shallowRef<Confirmation | null>(null)
  let resolvePending: ((confirmed: boolean) => void) | undefined

  function requestConfirmation(options: Confirmation): Promise<boolean> {
    if (resolvePending) return Promise.resolve(false)
    return new Promise((resolve) => {
      resolvePending = resolve
      confirmation.value = options
    })
  }

  function settleConfirmation(confirmed: boolean): void {
    const resolve = resolvePending
    resolvePending = undefined
    confirmation.value = null
    resolve?.(confirmed)
  }

  onBeforeUnmount(() => settleConfirmation(false))

  return { confirmation, requestConfirmation, settleConfirmation }
}
