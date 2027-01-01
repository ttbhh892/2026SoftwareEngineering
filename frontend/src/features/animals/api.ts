import { apiClient } from '@/api/client'
import type { ApiId } from '@/api/auth'

export interface Page<T> { items: T[]; page: number; size: number; total: number }
export const animalStatuses = { NORMAL: '正常生活', RESCUING: '救助中', RECOVERING: '康复中', ADOPTABLE: '待领养', TRIAL: '试养中', ADOPTED: '已领养', MISSING: '暂时失联' }
export type AnimalStatus = keyof typeof animalStatuses
export const speciesLabels = { CAT: '猫咪', DOG: '狗狗', OTHER: '其他动物' }
export type Species = keyof typeof speciesLabels
export interface Animal { id: ApiId; displayName: string | null; species: Species; appearance: string; areaName: string; status: AnimalStatus }
export interface Area { id: ApiId; publicName: string }
export const animalApi = {
  list: async (page = 0, status = '', sort = 'createdAt,desc', size = 12) =>
    (await apiClient.get<Page<Animal>>('/animals', { params: { page, size, sort, status: status || undefined } })).data,
  detail: async (id: ApiId) => (await apiClient.get<Animal>(`/animals/${id}`)).data,
  areas: async () => (await apiClient.get<Area[]>('/activity-areas')).data,
}
export function animalName(animal: Animal) { return animal.displayName || `${speciesLabels[animal.species]}朋友` }
