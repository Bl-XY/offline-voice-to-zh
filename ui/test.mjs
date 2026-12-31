import { chromium } from 'playwright-core'
import {mkdir} from 'node:fs/promises'
import {resolve} from 'node:path'
import assert from 'node:assert/strict'

const profile=process.argv.includes('--profile')
const browser=await chromium.launch({channel:'chrome', headless:true})
const dir=resolve('../build/ui-tests')
await mkdir(dir,{recursive:true})
try {
  const page=await browser.newPage({viewport:{width:390,height:844},deviceScaleFactor:profile?2:1,hasTouch:true,isMobile:true,colorScheme:'light'})
  page.setDefaultTimeout(4000)
  const errors=[]
  page.on('pageerror',e=>{errors.push(e);console.log(e.message)})
  page.on('console',msg=>{if(msg.type()==='error')console.log(msg.text().slice(0,240))})
  await page.route('**/*',r=>{
    const u=new URL(r.request().url())
    if(u.hostname!=='appassets.androidplatform.net'||!['/voice-ui.html','/voice-ui.js'].includes(u.pathname))return r.abort()
    return r.fulfill({path:resolve('../app/src/main/assets'+u.pathname)})
  })
  await page.goto('https://appassets.androidplatform.net/voice-ui.html')
  await page.evaluate(()=>{
    const channel=new MessageChannel()
    window.actions=[]
    const state={version:'0.4.1',theme:'auto',systemDark:false,labels:['英语（美国）','日语','韩语','西班牙语（西班牙）','法语（法国）','德语','俄语','意大利语','葡萄牙语（巴西）','印尼语','泰语','越南语'], index:0,
      result:'',draft:'',revision:0,source:'',canSelect:true,canSpeak:true,speak:'开始说话',ready:true,keep:true,translation:'双向翻译 · 已就绪',speech:'语音识别 · 内置离线模型可用',phase:'IDLE'}
    window.update = data=>{Object.assign(state,data);channel.port1.postMessage(JSON.stringify(state))}
    channel.port1.onmessage=event=>{
      const {action,value}=JSON.parse(event.data)
      window.actions.push(action)
      if(action==='init')update({})
      if(action==='theme')update({theme:value})
      if(action==='swap')update({text:!state.text,source:'',result:'',audio:null})
      if(action==='input')update({...value,clear:!!value.draft,inputCopy:!!value.draft})
      if(action==='language')update({index:value})
      if(action==='translate')update({result:'こんにちは。'})
      if(action==='keep')update({keep:value})
    }
    window.postMessage('voice',location.origin,[channel.port2])
  })
  const snap=async name=>{
    await page.waitForTimeout(480)
    await page.screenshot({path:resolve(dir,name+'.png')})
    assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth>innerWidth),false)
  }
  const button=name=>page.getByRole('button',{name,exact:true})
  await page.waitForFunction(()=>window.actions.includes('ready'))
  await snap('light')
  const back=async()=>assert.equal(await page.evaluate(()=>window.voiceBack()),true)
  const more=button('更多操作')
  const item=name=>page.getByRole('menuitem',{name,exact:true})
  const help=page.getByRole('dialog',{name:'使用帮助'})
  const closed=()=>page.locator('dialog[open]').waitFor({state:'detached'})
  if(profile){
    const session=await page.context().newCDPSession(page)
    await session.send('Emulation.setCPUThrottlingRate',{rate:4})
    await page.waitForTimeout(1800)
    for(const [trigger,selector] of [[more,'.moreMenu button:nth-child(2)'],[button('选择语言'),'.picker .row:first-child']]){
      const samples=[]
      for(let i=0;i<5;i++){
        await page.evaluate(selector=>{
          // Time from click to a frame with a visible, hit-testable item. Wall time varies by machine.
          window.sample=new Promise(resolve=>addEventListener('click',()=>{
            const start=performance.now()
            requestAnimationFrame(function check(){
              const elapsed=performance.now()-start
              if(elapsed>2500)return resolve(null)
              const el=document.querySelector(selector)
              if(el && Number(getComputedStyle(el.closest('.moreMenu,.panel')).opacity)>.8){
                const box=el.getBoundingClientRect()
                const hit=document.elementFromPoint(box.x+box.width/2,box.y+box.height/2)
                if(box.y>=0 && box.bottom<=innerHeight && el.contains(hit))return resolve(Math.round(elapsed))
              }
              requestAnimationFrame(check)
            })
          },{capture:true,once:true}))
        },selector)
        await trigger.tap()
        const time=await page.evaluate(()=>window.sample)
        assert.notEqual(time,null,selector)
        samples.push(time)
        await back();await closed()
      }
      console.log(selector,'click to first usable frame (ms)',samples,'median',[...samples].sort((a,b)=>a-b)[2])
    }
    await session.send('Emulation.setCPUThrottlingRate',{rate:1})
    await session.detach()
  }
  // A touch used to deliver a second click to the newly opened help backdrop.
  for(let i=0;i<3;i++){
    await more.tap()
    if(!i)await snap('menu')
    assert.ok(await item('清空当前内容').isDisabled())
    await item('使用帮助').tap()
    await help.waitFor()
    if(!i)await snap('help')
    await page.waitForTimeout(350)
    assert.ok(await help.isVisible())
    assert.equal(await help.locator('h3').count(),6)
    const content=help.locator('.help')
    assert.equal(await content.evaluate(e=>e.scrollTop),0)
    await content.evaluate(e=>e.scrollTop=e.scrollHeight)
    assert.ok(await content.evaluate(e=>e.scrollTop>0))
    if(!i)await button('关闭').tap()
    else if(i===1)await back()
    else await page.keyboard.press('Escape')
    await closed()
  }
  await more.tap();await back();await closed()
  await more.tap();await page.touchscreen.tap(20,280);await closed()
  await more.click();await page.keyboard.press('ArrowDown');await page.keyboard.press('Enter')
  await help.waitFor();await back();await closed()
  await button('选择语言').tap()
  assert.equal(await page.evaluate(()=>document.activeElement.getAttribute('aria-label')),'关闭')
  await page.getByPlaceholder('搜索语言').fill('zzz')
  await page.getByText('没有匹配的语言').waitFor()
  await back();await closed()
  await button('选择识别语言').tap()
  assert.equal(await page.locator('.picker .row').count(),12)
  await snap('languages')
  const bar=await page.locator('.panelBar').boundingBox()
  const touch=await page.context().newCDPSession(page)
  const drag=(type,y)=>touch.send('Input.dispatchTouchEvent',{type,touchPoints:y?[{x:160,y}]:[]})
  await drag('touchStart',bar.y+20);await drag('touchMove',bar.y+70)
  await drag('touchMove',bar.y+132);await drag('touchEnd');await closed()
  await touch.detach()
  assert.equal(await page.evaluate(()=>actions.filter(a=>a==='language').length),0)
  await more.tap();await item('离线模型').tap()
  const modelPicker=page.locator('main button.row').filter({hasText:'选择语言'})
  await modelPicker.tap();await page.getByPlaceholder('搜索语言').fill('Tiếng')
  await page.locator('.picker .row').tap();await closed()
  await page.waitForFunction(()=>document.querySelector('main .row').textContent.includes('越南语'))
  await modelPicker.tap();await page.locator('.picker .row').first().tap();await closed()
  await back();await button('选择识别语言').waitFor()
  assert.equal(await page.evaluate(()=>window.voiceBack()),false)
  await button('切换为深色').click(); await snap('dark')
  await more.tap();await snap('menu-dark');await item('使用帮助').tap();await snap('help-dark');await back();await closed()
  await page.evaluate(()=>update({source:'Where is the nearest train station?',result:'最近的火车站在哪里？',resultLabel:'英语（美国）',audio:{position:1200,duration:6400,playing:false},inputCopy:true,clear:true}))
  await snap('results')
  await more.tap();await item('使用帮助').tap();await help.waitFor()
  await page.evaluate(()=>update({audio:{position:2100,duration:6400,playing:true}}))
  await page.waitForFunction(()=>document.querySelector('.mini span').textContent.startsWith('0:02'))
  assert.ok(await help.isVisible());await back();await closed()
  await page.evaluate(()=>update({audio:{position:1200,duration:6400,playing:false}}))
  await button('展开录音播放器').click(); await snap('player')
  await page.locator('.player .play').click()
  const track=await page.locator('.player .lg-slider').boundingBox()
  await page.mouse.move(track.x+track.width*.19,track.y+track.height/2)
  await page.mouse.down();await page.mouse.move(track.x+track.width*.75,track.y+track.height/2,{steps:12});await page.mouse.up()
  await page.keyboard.press('Escape'); await page.waitForTimeout(450)
  await button('切换为外语译中').or(button('切换为中译外语')).click()
  await button('选择目标语言').click();await snap('picker')
  await page.getByPlaceholder('搜索语言').fill('日语');await page.locator('.picker .row').first().click()
  await page.waitForTimeout(500)
  await page.getByPlaceholder('输入或粘贴中文').fill('你好。')
  await snap('edited')
  await page.locator('.primary').click();await snap('text')
  assert.equal(await page.locator('.words').innerText(),'こんにちは。')
  await page.locator('footer .lg-tab').nth(1).click();await snap('models')
  await page.locator('footer .lg-tab').nth(2).click();await snap('settings')
  await page.getByRole('switch').click();await page.locator('footer .lg-tab').first().click()
  await page.setViewportSize({width:320,height:568});await snap('small')
  await page.emulateMedia({reducedMotion:'reduce',contrast:'more'}); await snap('contrast')
  await more.tap();await item('使用帮助').tap();await snap('help-small')
  assert.equal(await help.locator('.panel').evaluate(e=>getComputedStyle(e).animationName),'none')
  await button('关闭').tap();await closed()
  await button('选择语言').tap();await page.setViewportSize({width:320,height:285})
  await page.getByPlaceholder('搜索语言').fill('法语');await snap('picker-short')
  await page.locator('.picker .row').tap();await closed()
  await more.tap();await item('清空当前内容').tap();await closed()
  assert.equal(await page.evaluate(()=>actions.filter(a=>a==='clear').length),1)
  const actions=await page.evaluate(()=>window.actions)
  console.log(actions)
  for(const key of ['theme','swap','language','translate','input','keep','play','seek'])assert.ok(actions.includes(key),key)
  assert.ok(!actions.includes('fallback'));assert.equal(errors.length,0)
}finally{await browser.close()}
