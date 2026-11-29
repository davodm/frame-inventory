const storageKey = 'frame-inventory.actingUser'
const defaultName = 'Guest'

export function actingNameError(name: string): string | undefined {
  if (!name) return 'Enter a name.'
  if (name.length > 100) return 'Use 100 characters or fewer.'
  // Fetch header values use ByteString. Exclude control characters as well.
  if (!/^[\u0020-\u007e\u00a0-\u00ff]+$/.test(name)) {
    return 'Use an alias with Latin letters, numbers, or standard punctuation.'
  }
}

export function readActingUser(): string {
  try {
    const saved = window.localStorage.getItem(storageKey)?.trim()
    if (saved && !actingNameError(saved)) return saved
  } catch {
    // The browser can disable storage. Attribution still works in memory.
  }
  return defaultName
}

export function saveActingUser(name: string): void {
  try {
    window.localStorage.setItem(storageKey, name)
  } catch {
    // Keep the active name in memory if storage is unavailable.
  }
}
