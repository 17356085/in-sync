import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import MyReports from '@/pages/MyReports.vue'
import { useAuthStore } from '@/stores/auth'
import type { MyReport, MyReportsPage } from '@/api/reports'

const mocks = vi.hoisted(() => ({ listMyReports: vi.fn() }))
vi.mock('@/api/reports', () => ({ listMyReports: mocks.listMyReports }))

const page = { template: '<div />' }
const wrappers: Array<ReturnType<typeof mount>> = []

function result(items: MyReport[], pageNumber = 1, size = 20, total = items.length): MyReportsPage {
  return { items, page: pageNumber, size, total }
}

function report(id: number, status: MyReport['status']): MyReport {
  return {
    id,
    targetType: id % 2 ? 'THREAD' : 'POST',
    targetId: id + 100,
    reason: id % 2 ? 'SPAM' : 'HARASSMENT',
    status,
    createdAt: '2026-10-25T00:00:00Z',
    resolvedAt: status === 'PENDING' ? null : '2026-10-25T01:00:00Z',
  }
}

async function createWrapper() {
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.clearAuthState()
  auth.applyAuthState({ accessToken: 'reports-token', user: { id: 7, username: 'reporter' } })
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/my/reports', name: 'my-reports', component: page },
    ],
  })
  await router.push('/my/reports')
  await router.isReady()
  const wrapper = mount(MyReports, { global: { plugins: [pinia, router] } })
  wrappers.push(wrapper)
  return wrapper
}

describe('MyReports', () => {
  beforeEach(() => {
    localStorage.clear()
    mocks.listMyReports.mockReset()
  })

  afterEach(() => {
    for (const wrapper of wrappers.splice(0)) wrapper.unmount()
    localStorage.clear()
  })

  it('renders friendly statuses in server order without private moderation fields', async () => {
    const privateFields = {
      ...report(1, 'PENDING'),
      detail: '用户补充正文',
      reviewerId: 99,
      resolutionReason: '内部审核理由',
    }
    mocks.listMyReports.mockResolvedValueOnce(result([
      privateFields as MyReport,
      report(2, 'DISMISSED'),
      report(3, 'HIDDEN'),
      report(4, 'RESTORED'),
    ]))

    const wrapper = await createWrapper()
    await flushPromises()

    expect(mocks.listMyReports).toHaveBeenCalledWith({ page: 1, size: 20 })
    expect(wrapper.text()).toContain('待处理')
    expect(wrapper.text()).toContain('已驳回')
    expect(wrapper.text()).toContain('已隐藏')
    expect(wrapper.text()).toContain('已恢复')
    expect(wrapper.text()).not.toContain('用户补充正文')
    expect(wrapper.text()).not.toContain('内部审核理由')
    expect(wrapper.text()).not.toContain('审核人')
  })

  it('shows an actionable error and retries the private read', async () => {
    mocks.listMyReports
      .mockRejectedValueOnce(new Error('offline'))
      .mockResolvedValueOnce(result([report(5, 'PENDING')]))

    const wrapper = await createWrapper()
    await flushPromises()
    expect(wrapper.get('[role="alert"]').text()).toContain('举报记录加载失败')

    await wrapper.get('[role="alert"] button').trigger('click')
    await flushPromises()

    expect(mocks.listMyReports).toHaveBeenCalledTimes(2)
    expect(wrapper.text()).toContain('待处理')
    expect(wrapper.find('[role="alert"]').exists()).toBe(false)
  })

  it('shows pagination controls for multiple pages', async () => {
    mocks.listMyReports
      .mockResolvedValueOnce(result([report(6, 'PENDING')], 1, 20, 21))
      .mockResolvedValueOnce(result([report(7, 'HIDDEN')], 2, 20, 21))

    const wrapper = await createWrapper()
    await flushPromises()

    expect(wrapper.get('[aria-label="我的举报分页"]').text()).toContain('第 1 / 2 页')
    await wrapper.get('[aria-label="我的举报分页"] button:last-of-type').trigger('click')
    await flushPromises()
    expect(mocks.listMyReports).toHaveBeenLastCalledWith({ page: 2, size: 20 })
  })
})
