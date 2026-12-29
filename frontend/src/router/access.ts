export function loginDestination(value: unknown): string {
  return typeof value === 'string' && ['/admin/users', '/workspace'].includes(value)
    ? value : '/workspace'
}
