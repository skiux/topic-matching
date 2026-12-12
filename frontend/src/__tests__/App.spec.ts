import { describe, it, expect } from 'vitest'

import { mount } from '@vue/test-utils'
import App from '../App.vue'

describe('App', () => {
  it('renders the application title', () => {
    const wrapper = mount(App, { global: { stubs: ['RouterView'] } })
    expect(wrapper.text()).toContain('选题双选与调剂系统')
  })
})
