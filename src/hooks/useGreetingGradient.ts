import { useEffect, useState } from 'react'
import { readProfileFile } from '../lib/profile'
import { normalizeGreeting, type GreetingGradient } from '../lib/greetingGradient'

export const PROFILE_UPDATED_EVENT = 'playly-profile-updated'

/** Градиент ника из profile.json; null — стандартный вид. Обновляется после сохранения в профиле */
export function useGreetingGradient(): GreetingGradient | null {
  const [gradient, setGradient] = useState<GreetingGradient | null>(null)

  useEffect(() => {
    let alive = true
    const load = () => {
      readProfileFile()
        .then((data) => alive && setGradient(normalizeGreeting(data.greeting)))
        .catch(() => {})
    }
    load()
    window.addEventListener(PROFILE_UPDATED_EVENT, load)
    return () => {
      alive = false
      window.removeEventListener(PROFILE_UPDATED_EVENT, load)
    }
  }, [])

  return gradient
}
