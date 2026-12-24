import { flushPromises } from '@vue/test-utils'
import { expect, it } from 'vitest'
import { useSubmit } from '../submit'

it('请求结束后，焦点回到因请求而不可用的按钮上；已移到别处的焦点不变', async () => {
  document.body.innerHTML = '<button>提交</button><input>'
  const button = document.querySelector('button')!
  const input = document.querySelector('input')!
  const { submit } = useSubmit()

  button.focus()
  // What a browser does when the button is disabled
  await expect(
    submit(async () => (button.blur(), Promise.reject(new Error('refused')))),
  ).rejects.toThrow('refused')
  expect(document.activeElement).toBe(button)

  await submit(async () => input.focus())
  await flushPromises()
  expect(document.activeElement).toBe(input)
})
