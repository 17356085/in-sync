import { mount } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'
import AuthThirdPartyLogin from '../AuthThirdPartyLogin.vue'

describe('AuthThirdPartyLogin', () => {
  afterEach(() => {
    vi.unstubAllEnvs()
  })

  it('shows every supported provider as disabled when the server confirms none are ready', () => {
    const wrapper = mount(AuthThirdPartyLogin, {
      props: { availableProviders: [], serverConfirmed: true },
    })

    const buttons = wrapper.findAll('button')
    expect(buttons).toHaveLength(4)
    expect(buttons.every(button => (button.element as HTMLButtonElement).disabled)).toBe(true)
    expect(buttons.map(button => button.attributes('aria-label'))).toEqual([
      'GitHub 登录',
      'Google 登录',
      'Apple 登录',
      '微信 登录',
    ])
    expect(wrapper.text()).toContain('第三方登录尚未配置')
    expect(wrapper.emitted('select')).toBeUndefined()
  })

  it('enables only providers confirmed by the server and emits their selection', async () => {
    const wrapper = mount(AuthThirdPartyLogin, {
      props: { availableProviders: ['google', 'wechat'], serverConfirmed: true },
    })

    const buttons = wrapper.findAll('button')
    expect(buttons.filter(button => !(button.element as HTMLButtonElement).disabled)).toHaveLength(2)
    expect(buttons[1]?.attributes('title')).toBe('Google 登录')
    expect(buttons[0]?.attributes('title')).toBe('GitHub 登录暂未配置')

    await buttons[1]?.trigger('click')
    expect(wrapper.emitted('select')).toEqual([['google']])
  })

  it('waits for a confirmed server response before rendering provider entries', () => {
    const wrapper = mount(AuthThirdPartyLogin, {
      props: { availableProviders: ['google'], serverConfirmed: false },
    })

    expect(wrapper.findAll('button')).toHaveLength(0)
    expect(wrapper.text()).toBe('')
  })
})
