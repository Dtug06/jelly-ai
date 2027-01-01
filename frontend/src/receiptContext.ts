import { createContext } from 'react'

export type PrivacyReceipt = {status:string, purgeStatus:string, requestId:string}
export function unresolved(value?: PrivacyReceipt) {
  return !!value && (value.status !== 'EFFECTIVE' || value.purgeStatus === 'PENDING')
}

export const ReceiptContext = createContext<{
  restored?: PrivacyReceipt
  remember?: (id?: string) => void
}>({})
