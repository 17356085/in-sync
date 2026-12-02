import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import ChatFriendPicker from './ChatFriendPicker.vue'
import * as api from '@/api/chat'

vi.mock('@/api/chat', () => ({ friends: vi.fn() }))

const first = { id: 1, username: 'one', nickname: '小一' }
const second = { id: 2, username: 'two', nickname: '小二' }

function page(items: typeof first[], total = items.length) {
  return { page: 1, size: 50, total, items }
}

describe('ChatFriendPicker', () => {
  beforeEach(() => vi.clearAllMocks())

  it('loads accepted friends, filters existing members, and searches by nickname', async () => {
    vi.mocked(api.friends).mockResolvedValue(page([first, second]))
    const wrapper = mount(ChatFriendPicker, { props: { modelValue: [], limit: 1, exclude: [second.id] } })
    try {
      await flushPromises()
      expect(wrapper.text()).toContain(first.nickname)
      expect(wrapper.text()).not.toContain(second.nickname)

      await wrapper.get('input[type="search"]').setValue('不存在')
      expect(wrapper.text()).toContain('未找到好友')
    } finally { wrapper.unmount() }
  })

  it('replaces a single selection and offers retry after loading fails', async () => {
    vi.mocked(api.friends).mockRejectedValueOnce(new Error('offline')).mockResolvedValueOnce(page([first, second]))
    const wrapper = mount(ChatFriendPicker, { props: { modelValue: [first.id], limit: 1 } })
    try {
      await flushPromises()
      expect(wrapper.get('[role="alert"] .ui-error').text()).toBe('好友加载失败')
      const retry = wrapper.get('[role="alert"] button')
      expect(retry.text()).toBe('重试')
      await retry.trigger('click')
      await flushPromises()
      const option = wrapper.findAll('.messages__friend-picker-option').find(button => button.text().includes(second.nickname))
      expect(option).toBeDefined()
      await option!.trigger('click')
      const updates = wrapper.emitted('update:modelValue') ?? []
      expect(updates[updates.length - 1]).toEqual([[second.id]])
    } finally { wrapper.unmount() }
  })
})
