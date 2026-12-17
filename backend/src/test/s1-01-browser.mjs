import assert from 'node:assert/strict'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { mkdtempSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { setTimeout as delay } from 'node:timers/promises'

export async function browserSmoke(executable, frontend, password, conversation = false) {
  const profile = mkdtempSync(join(tmpdir(), 'jelly-browser-'))
  const browser = spawn(executable, ['--headless=new', '--disable-gpu', '--no-first-run',
    '--remote-debugging-port=19223', '--user-data-dir=' + profile, 'about:blank'], { stdio: 'ignore', windowsHide: true })
  let socket
  try {
    let target
    for (let i = 0; i < 80 && !target; i++) {
      try {
        target = (await (await fetch('http://127.0.0.1:19223/json/list')).json())
          .find(page => page.type === 'page')
      } catch { /* waiting for DevTools */ }
      if (!target) await delay(100)
    }
    assert.ok(target, 'Browser DevTools did not start')
    socket = new WebSocket(target.webSocketDebuggerUrl)
    await once(socket, 'open')
    let id = 0
    const call = (method, params = {}) => {
      const request = ++id
      return new Promise((resolve, reject) => {
        const timer = setTimeout(() => {
          socket.removeEventListener('message', receive)
          reject(Error('Browser command timed out: ' + method))
        }, 5000)
        function receive(event) {
          const result = JSON.parse(event.data)
          if (result.id !== request) return
          clearTimeout(timer)
          socket.removeEventListener('message', receive)
          if (result.error) reject(Error('Browser command failed: ' + method))
          else resolve(result.result)
        }
        socket.addEventListener('message', receive)
        socket.send(JSON.stringify({ id: request, method, params }))
      })
    }
    const evaluate = async expression => {
      const result = await call('Runtime.evaluate', { expression, returnByValue: true })
      return result.result?.value
    }
    async function waitFor(expression) {
      for (let i = 0; i < 60; i++) {
        if (await evaluate(expression)) return
        await delay(150)
      }
      throw Error('Browser did not reach the expected view: ' + expression)
    }
    await call('Page.navigate', { url: frontend })
    await waitFor('Boolean(document.querySelector("form"))')
    await evaluate(`
      document.querySelector('[name=username]').value = 'synthetic-owner';
      document.querySelector('[name=password]').value = 'incorrect-synthetic';
      document.querySelector('form').requestSubmit();
    `)
    await waitFor('document.querySelector("[role=alert]")?.textContent.includes("không đúng")')
    assert.equal(await evaluate('document.querySelector("[name=password]").value'), '')
    await evaluate(`
      document.querySelector('[name=username]').value = 'synthetic-owner';
      document.querySelector('[name=password]').value = ${JSON.stringify(password)};
      document.querySelector('form').requestSubmit();
    `)
    await waitFor('document.querySelector("h2")?.textContent === "Dòng thời gian"')
    assert.equal(await evaluate('document.querySelector("main").textContent.includes("Synthetic owner")'), true)
    await call('Page.reload')
    await waitFor('document.querySelector("h2")?.textContent === "Dòng thời gian"')
    if (conversation) {
      await waitFor('document.querySelector("textarea")?.form.querySelector("button").disabled === false')
      await evaluate('document.querySelector("textarea").value="   "; document.querySelector("textarea").form.requestSubmit()')
      await waitFor('document.querySelector("[role=alert]")?.textContent.includes("không hợp lệ")')
      assert.equal(await evaluate('document.querySelector("textarea").disabled'), false)
      assert.equal(await evaluate('document.querySelector("textarea").value.length'), 3)
      assert.equal(await evaluate('document.querySelectorAll("ol li").length'), 0)
      console.log('S1-02 Edge PASS: whitespace denial preserves editable draft without an accepted turn')
      await evaluate('document.querySelector("textarea").value="synthetic-browser-s102"; document.querySelector("textarea").form.requestSubmit()')
      const action = label => '[...document.querySelectorAll("button")].find(b=>b.textContent===' + JSON.stringify(label) + ' && !b.disabled)'
      const cancel = action("Hủy phản hồi")
      await waitFor('Boolean(' + cancel + ')')
      await evaluate(cancel + '.click()')
      const retry = action("Thử lại lượt")
      await waitFor('Boolean(' + retry + ')')
      await evaluate(retry + '.click()')
      await waitFor('Boolean(' + cancel + ')')
      await call('Page.reload')
      const complete = 'document.querySelectorAll("ol li").length===2 && document.querySelectorAll("ol li p")[1]?.textContent==="Phản hồi mock."'
      await waitFor(complete)
      await call('Page.reload')
      await waitFor(complete)
      console.log('S1-02 Edge PASS: send, cancel, manual retry, active reload, polling and committed history')
    }
    await evaluate('[...document.querySelectorAll("button")].find(b => b.textContent === "Đăng xuất").click()')
    await waitFor('Boolean(document.querySelector("form"))')
    await call('Page.reload')
    await waitFor('Boolean(document.querySelector("form"))')
    console.log('S1-01 browser PASS: invalid credentials, cleared password, login, reload, logout and anonymous reload')
  } finally {
    socket?.close()
    if (browser.exitCode === null) browser.kill()
  }
}
