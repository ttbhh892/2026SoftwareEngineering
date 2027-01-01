export function loginDestination(value: unknown): string {
  // Explicit internal routes only: never redirect to a user-provided external URL.
  return typeof value === 'string' && ['/admin/users', '/workspace', '/volunteer/apply', '/admin/volunteer-applications', '/clues', '/clues/new', '/reviews/clues', '/admin/clues', '/community/new', '/community/mine', '/community/follows'].includes(value)
    ? value : '/workspace'
}
