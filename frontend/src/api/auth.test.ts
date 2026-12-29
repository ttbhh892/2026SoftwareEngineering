import { describe, it, expect } from 'vitest'
import axios from 'axios'
import { registrationErrors } from './auth'
import { parseResponse } from './transport'
import { createMockAdapter } from '@/mocks/adapter'
import { describeError } from './errors'
import { loginDestination } from '@/router/access'

describe('注册与契约边界', () => {
  const input = { username: 'student01', nickname: '同学', password: 'campus-123' }
  it('校验用户名、昵称、确认密码和 UTF-8 密码字节长度', () => {
    expect(registrationErrors(input, input.password)).toEqual({})
    expect(registrationErrors({ ...input, username: ' abc', nickname: ' ', password: '中'.repeat(25) }, 'different'))
      .toMatchObject({ username: expect.any(String), nickname: expect.any(String), password: expect.any(String), confirmation: expect.any(String) })
  })
  it('拒绝后端不接受的纯空白密码', () => {
    expect(registrationErrors({ ...input, password: ' '.repeat(8) }, ' '.repeat(8)))
      .toHaveProperty('password')
  })
  it('保留服务器 int64 原始值，不读取已舍入的 ID', () => {
    expect(parseResponse('{"id":9007199254740993,"version":1}')).toEqual({ id: '9007199254740993', version: 1 })
  })
  it('跳转只允许内部已知路由', () => {
    expect(loginDestination('/admin/users')).toBe('/admin/users')
    for (const path of ['https://example.com', '//example.com', '/unknown', ['a']])
      expect(loginDestination(path)).toBe('/workspace')
  })
})

describe('同入口 Mock API', () => {
  it('注册、重复冲突、错误密码、当前身份与注销失效', async () => {
    const client = axios.create({ adapter: createMockAdapter() })
    const data = { username: 'new_user', nickname: '新用户', password: 'campus-123' }
    const registered = await client.post('/auth/register', data)
    expect(registered.status).toBe(201)
    expect(registered.data).not.toHaveProperty('hash')
    try { await client.post('/auth/register', data); throw Error('expected conflict') }
    catch (e) { expect(describeError(e)).toContain('用户名已存在'); expect(describeError(e)).toContain('请求编号') }
    await expect(client.post('/auth/login', { ...data, password: 'wrong' })).rejects.toMatchObject({ response: { status: 401 } })
    const pair = (await client.post('/auth/login', data)).data
    client.defaults.headers.common.Authorization = 'Bearer ' + pair.accessToken
    expect((await client.get('/auth/me')).data).toMatchObject({ userId: expect.any(String), roles: ['USER'] })
    await expect(client.get('/admin/users')).rejects.toMatchObject({ response: { status: 403 } })
    await client.post('/auth/logout')
    await expect(client.get('/auth/me')).rejects.toMatchObject({ response: { status: 401 } })
  })
  it('注册校验与真实接口一致返回400和字段详情', async () => {
    const client = axios.create({ adapter: createMockAdapter() })
    for (const data of [
      { username: 'abc', nickname: '测试', password: 'campus-123' },
      { username: 'valid_user', nickname: '测试', password: ' '.repeat(8) },
      { username: 'valid_user', nickname: '测试', password: '中'.repeat(25) },
    ]) {
      await expect(client.post('/auth/register', data)).rejects.toMatchObject({ response: {
        status: 400, data: { code: 'INVALID_REQUEST', details: expect.arrayContaining([
          expect.objectContaining({ field: expect.any(String), reason: expect.any(String) })
        ]) }
      } })
    }
    await expect(client.post('/auth/register', {})).rejects.toMatchObject({ response: { status: 400 } })
  })
  it('模拟身份有独立角色，未知接口不会穿透到真实后端', async () => {
    const client = axios.create({ adapter: createMockAdapter() })
    const pair = (await client.post('/auth/login', { username: 'demo_volunteer', password: 'MockPass123' })).data
    client.defaults.headers.common.Authorization = 'Bearer ' + pair.accessToken
    expect((await client.get('/auth/me')).data.roles).toContain('VOLUNTEER')
    await expect(client.get('/unknown')).rejects.toMatchObject({ response: { status: 501 } })
  })
})
