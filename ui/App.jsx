import React, {memo, useCallback, useEffect, useLayoutEffect, useRef, useState} from 'react'
import {createRoot} from 'react-dom/client'
import {Glass, Toolbar, Sheet, Switch, Slider, ScrollArea, Button} from 'glisse'
import {Mic, Languages, ChevronDown, ChevronRight, ArrowDownUp, Copy, Trash2, Sun, Moon, Check, Ellipsis, CloudDownload, Settings2, Play, Pause, X, Square, ArrowRight, RotateCcw, RefreshCw, ShieldCheck, Globe2, Palette, Smartphone, Keyboard, Volume2, Download, Headphones, CircleHelp, CheckCircle2, Search} from 'lucide-react'
import inter from './node_modules/@fontsource-variable/inter/files/inter-latin-wght-normal.woff2'
import attribution from '../app/src/main/res/drawable-xxhdpi/google_translate_attribution.png'
import styles from './app.css'
import Wallpaper from './Wallpaper'

const css = document.createElement('style')
css.textContent = '@font-face{font-family:Inter;src:url(' + inter + ') format("woff2");font-weight:100 900;font-display:swap}' + styles
document.head.append(css)
const system = matchMedia('(prefers-color-scheme: dark)')
const tabs = [
  {value:'translate', label:'翻译', icon:<Languages/>},
  {value:'models', label:'离线模型', icon:<CloudDownload/>},
  {value:'settings', label:'设置', icon:<Settings2/>}
]
const themes = [{value:'auto',label:'跟随系统'},{value:'light',label:'浅色'},{value:'dark',label:'深色'}]
const names = ['English', '日本語', '한국어', 'Español', 'Français', 'Deutsch', 'Русский', 'Italiano', 'Português', 'Bahasa Indonesia', 'ไทย', 'Tiếng Việt']
const short = label => label.split('（')[0]
const time = value => '0:' + String(Math.floor(value / 1000)).padStart(2,'0')
let port, receive, last, revision = 0
const send = (action, value) => port?.postMessage(JSON.stringify({action, value}))
const icon = (Icon, size=20) => <Icon size={size} strokeWidth={2} aria-hidden="true"/>
const wave = [3,6,11,5,10,17,10,24,32,16,9,18,29,42,24,13,7,14,25,36,21,11,17,23,10,6,12,7,3]
function Wave({active,progress}) {
  return <div aria-hidden="true" className={'wave' + (active?' live':'')}>
    {wave.map((h,i)=><i key={i} style={{height:h,animationDelay:-i*.087+'s',opacity:progress==null||i/wave.length<=progress?1:.32}}/>)}
  </div>
}
function Small({label, glyph, onClick, disabled=false}) {
  return <Button className="round" aria-label={label} icon={icon(glyph,18)} disabled={disabled} onClick={onClick}/>
}
function LangPicker({s, close}) {
  const [query,filter] = useState('')
  const search = query.trim().toLowerCase()
  const list = s.labels.map((name,i)=>({name,i})).filter(({name,i})=>!search || (name + names[i]).toLowerCase().includes(search))
  return <section className="picker">
    <label className="searchBox">{icon(Search,18)}
      <input type="search" aria-label="搜索语言" placeholder="搜索语言" autoComplete="off" value={query} onChange={event=>filter(event.target.value)}/>
    </label>
    <div className="list" key={query}>{list.map(({name,i})=><button className="row" key={i} aria-pressed={i===s.index} disabled={!s.canSelect} onClick={()=>{send('language',i); close()}}>
      <span>{name}<small>{names[i]}</small></span>{i===s.index && icon(Check)}
    </button>)}{!list.length && <p>没有匹配的语言</p>}</div>
  </section>
}
const guide = [
  [CloudDownload,'出发前准备离线模型','联网打开「离线模型」，点「选择语言」，选好外语后点「下载翻译模型」。看到「双向翻译 · 已就绪」后，两个方向都能在飞行模式下翻译。需要多种语言时，请逐一准备。'],
  [Mic,'外语语音译中文','选好要听的语言，点「开始说话」并允许使用麦克风。手机没有端侧语音服务时会自动使用内置识别。内置录音每段最多 25 秒，说完点「结束并识别」，先看原文，再看中文译文。'],
  [Keyboard,'中文文本译外语','点两个文本框之间的上下箭头，选择目标语言，输入或粘贴中文，再点「翻译」。此模式无需麦克风。再点箭头可返回语音模式，两个方向各自保留内容。'],
  [Volume2,'朗读外语译文','点外语译文旁的扬声器朗读，再点一次停止。朗读使用手机的离线语音。如缺少语音包，请在系统的「文字转语音」设置中安装对应语言。'],
  [Headphones,'回放与清除录音','在「设置」开启「保留本次原声」。使用内置识别成功转写后，点底部的「原声回放」可暂停、拖动进度或从头播放。录音只留在内存中，清空语音内容、关闭开关或退到后台都会释放录音。系统识别不支持回放。'],
  [CircleHelp,'只有原文，没有译文？','在「离线模型」选中原文对应的外语，点「刷新状态」。如显示待下载，请联网下载。返回翻译页后，如果译文仍为空，点「重新翻译」补译语音原文，或点「翻译」重试中文文本。'],
  [ShieldCheck,'无法录音或没有听清？','到手机的应用设置中允许「离线语译」使用麦克风，检查系统麦克风开关。确认所选语言与说话语言一致，靠近麦克风，分成短句重试。']
]
function Help() {
  return <section className="help list" tabIndex={0} aria-label="使用说明">
    {guide.map(([glyph,title,body])=><div key={title}><h3>{icon(glyph,19)}{title}</h3><p>{body}</p></div>)}
  </section>
}

function menuKeys(event) {
  const key = event.key
  if(!['ArrowDown','ArrowUp','Home','End'].includes(key)) return
  event.preventDefault()
  const items = [...event.currentTarget.querySelectorAll('button:enabled')]
  const next = items.indexOf(document.activeElement) + (key==='ArrowDown'?1:-1)
  items[key==='Home'?0:key==='End'?items.length-1:(next+items.length)%items.length].focus()
}

// Keep the large sheet on one composited layer. Only a deliberate drag moves it in JS.
function PanelBar({title,close}) {
  const handle = useRef(null)
  const start = useRef(0)
  useLayoutEffect(()=>{
    // Chromium can treat a fast drag as a fling and consume the next tap to stop it.
    // Limit cancellation to the handle so the list keeps native momentum scrolling.
    const bar = handle.current
    const preventFling = event=>{if(event.cancelable) event.preventDefault()}
    bar.addEventListener('touchmove',preventFling,{passive:false})
    return ()=>bar.removeEventListener('touchmove',preventFling)
  },[])
  const drag = event=>{
    const bar = event.currentTarget
    if(!bar.hasPointerCapture(event.pointerId)) return
    const distance = Math.max(0,event.clientY-start.current)
    const panel = bar.parentElement
    if(event.type==='pointermove') panel.style.transform = 'translateY('+distance+'px)'
    else if(event.type==='pointerup' && distance>70) close()
    else panel.style.transform = ''
  }
  return <div className="panelBar" ref={handle} onPointerDown={event=>{
    if(!event.isPrimary || event.button!==0 || event.target.closest('button')) return
    start.current=event.clientY
    event.currentTarget.setPointerCapture(event.pointerId)
  }} onPointerMove={drag} onPointerCancel={drag} onPointerUp={drag}>
    <h2>{title}</h2><button className="dismiss" aria-label="关闭" onClick={close}>{icon(X)}</button>
  </div>
}

function QuickPanel({mode,s,open,go}) {
  const dialog = useRef(null)
  const menu = mode==='more'
  const title = menu?'更多操作':mode==='languages'?'选择语言':'使用帮助'
  const close = ()=>open('')
  useLayoutEffect(()=>{
    const node = dialog.current
    node.showModal()
    return ()=>node.close()
  },[])
  useLayoutEffect(()=>{
    // Moving directly from the menu to help keeps focus inside the same dialog.
    dialog.current.querySelector('button:enabled')?.focus({preventScroll:true})
  },[mode])
  // A single click path prevents the touch's compatibility click dismissing help.
  return <dialog className={'quick'+(menu?' popup':'')} ref={dialog} aria-label={title}
    onCancel={event=>{event.preventDefault(); close()}}
    onClick={event=>{if(event.target===event.currentTarget) close()}}>
    {menu ? <div role="menu" aria-label={title} className="moreMenu" onKeyDown={menuKeys}>
      <button role="menuitem" disabled={s.recording} onClick={()=>{close();go('models')}}>离线模型{icon(CloudDownload)}</button>
      <button role="menuitem" onClick={()=>open('help')}>使用帮助{icon(CircleHelp)}</button>
      <button role="menuitem" className="destructive" disabled={!s.clear} onClick={()=>{close();send('clear')}}>清空当前内容{icon(Trash2)}</button>
    </div> : <div className="panel">
      <PanelBar title={title} close={close}/>
      {mode==='languages'?<LangPicker s={s} close={close}/>:<Help/>}
    </div>}
  </dialog>
}
function Player({audio:a, expanded, open}) {
  const [at, seek] = useState(null)
  const pending = useRef(null)
  const ratio = (at ?? a.position) / a.duration
  const control = <Button aria-label={a.playing?'暂停':'播放'} className="play" variant="filled" icon={icon(a.playing?Pause:Play,22)} onClick={()=>send('play')}/>
  if(!expanded) return <Glass className="mini">
    <button onClick={open} aria-label="展开录音播放器">{icon(Headphones,21)}<strong>原声回放</strong><span>{time(a.position)} / {time(a.duration)}</span></button>{control}
  </Glass>
  const commit = ()=>{
    if(pending.current!==null) send('seek',pending.current)
    pending.current=null
    seek(null)
  }
  return <section className="player">
    <Wave progress={ratio}/>
    <div onPointerUp={commit} onPointerCancel={commit} onKeyUp={commit} onBlur={commit}>
      <Slider aria-label="播放进度" min={0} max={a.duration} step={1} value={at ?? a.position} onValueChange={value=>{pending.current=value;seek(value)}}/>
    </div>
    <div className="times"><span>{time(at ?? a.position)}</span><span>{time(a.duration)}</span></div>
    <div className="transport"><Small label="从头播放" glyph={RotateCcw} onClick={()=>send('replay')}/>{control}<Small label="停止播放" glyph={Square} onClick={()=>send('stop')}/></div>
    <p>录音仅在内存中保留，退到后台即释放。</p>
  </section>
}
function Translator({s,open,tab}) {
  const [draft,edit] = useState(s.draft)
  const target = useRef(null)
  useEffect(()=>{ if(s.revision>=revision) edit(s.draft) },[s.draft,s.revision])
  useEffect(()=>{if(s.result && !s.recording) target.current?.scrollIntoView({block:'nearest'})},[s.result])
  const foreign = short(s.labels[s.index])
  const from = s.text?'中文':foreign, to = s.text?foreign:'中文'
  const speaking = s.phase==='LISTENING', busy = s.phase==='PROCESSING' || s.phase==='TRANSLATING'
  const canAct = s.text?draft.trim() && !busy:s.canSpeak
  const fromName = !s.text && s.source && s.resultLabel ? short(s.resultLabel) : from
  const showStatus = s.alert || s.recording || busy
  return <>
    <Glass className="languages">
      <button disabled={!s.canSelect} aria-label={s.text?'选择目标语言':'选择识别语言'} onClick={()=>open('languages')}>
        <span>{from}{!s.text && icon(ChevronDown,16)}</span>{icon(ArrowRight,18)}<span>{to}{s.text && icon(ChevronDown,16)}</span>
      </button>
    </Glass>
    <section className="cards">
      <article>
        <div className="rowtitle">{icon(s.text?Keyboard:Mic,18)}{fromName}原文
          <div className="tools">{s.inputCopy && <Small label="复制原文" glyph={Copy} onClick={()=>send('copyInput')}/>}
            {s.clear && <Small label="清空" glyph={Trash2} onClick={()=>send('clear')}/>}</div>
        </div>
        {s.text ? <textarea aria-label="中文原文" placeholder="输入或粘贴中文" value={draft} onChange={e=>{
          const value = e.target.value; edit(value); send('input',{draft:value,revision:++revision})
        }}/> : s.source ? <div className="words" dir="auto">{s.source}</div> : <div className="empty"><Wave active={speaking}/><span>{s.recording?s.status:'点击麦克风，开始说话'}</span></div>}
      </article>
      <div className="swap"><Button className="swapButton" disabled={s.recording} onClick={()=>send('swap')} aria-label={s.text?'切换为外语译中':'切换为中译外语'} icon={icon(ArrowDownUp,23)}/></div>
      <article ref={target} className="target">
        <div className="rowtitle">{icon(Languages,19)}{to}译文
          <div className="tools">
            {s.text && s.result && !busy && <Small label={s.reading?'停止朗读':'朗读译文'} glyph={s.reading?Square:Volume2} onClick={()=>send(s.reading?'stopReading':'readTranslation')}/>}
            {s.result && <Small label="复制译文" glyph={Copy} onClick={()=>send('copyOutput')}/>}
          </div>
        </div>
        {s.readerNotice && <div role="status" className="readerNotice">{s.readerNotice}</div>}
        {s.result ? <><div className="words" dir="auto">{s.result}</div><img className="attribution" alt="由 Google 翻译提供的自动翻译" src={attribution}/></> :
          <div className="placeholder">{busy || s.alert || s.retry ? s.placeholder : '译文将显示在这里'}</div>}
        {(s.retry || (s.text && !s.ready && s.alert)) && <button className="retry" onClick={()=>s.ready?send('retry'):tab('models')}>{s.ready?'重新翻译':'准备翻译模型'}{icon(ChevronRight,16)}</button>}
      </article>
    </section>
    <div className="mainAction">
      <Button className={'primary'+(speaking?' stop':'')} variant="filled" size="lg" disabled={!canAct} loading={busy} icon={busy?undefined:icon(s.text?Languages:speaking?Square:Mic,23)} onClick={()=>{document.activeElement?.blur();send(s.text?'translate':'speak')}}>
        {s.text?(busy?'正在翻译…':'翻译'):s.speak}
      </Button>
      {s.recording && <Small label="取消识别" glyph={X} onClick={()=>send('cancel')}/>}
    </div>
    <div className="notice" role="status">{showStatus ? <span>{s.status}</span> :
      <button onClick={()=>tab('models')}>{icon(s.ready?ShieldCheck:Download,16)}{s.ready?'离线模型已就绪':s.modelLink}{icon(ChevronRight,14)}</button>}
    </div>
  </>
}
function Models({s,open}) {
  return <>
    <h2>离线模型</h2>
    <div className="list"><button className="row" disabled={!s.canSelect} onClick={()=>open('languages')}>{icon(Globe2)}<b>选择语言</b>{s.labels[s.index]}{icon(ChevronRight,16)}</button></div>
    <h3>本机处理</h3>
    <div className="list">
      {!s.text && <div className="row">{icon(Mic)}<b>{s.speech}</b></div>}
      {s.switchSpeech && <button className="row link" disabled={s.busy} onClick={()=>send('switchSpeech')}>{s.switchSpeech}</button>}
      {s.prepareSpeech && <button className="row link" disabled={!s.speechEnabled} onClick={()=>send('prepareSpeech')}>{s.prepareSpeech}</button>}
      <div className="row">{icon(Languages)}<b>{s.translation}</b>{s.ready && icon(CheckCircle2)}</div>
      {s.prepare && <button className="row link" disabled={!s.prepareEnabled} onClick={()=>send('prepare')}>{icon(CloudDownload)}下载翻译模型</button>}
    </div>
    <p role="status">{s.notice || '首次下载翻译模型需要联网。两个方向共用已下载的模型，在飞行模式下也能使用。'}</p>
    <Button icon={icon(RefreshCw,17)} disabled={s.busy} onClick={()=>send('refresh')}>刷新状态</Button>
  </>
}
// One sliding highlight per control. Only a deliberate drag needs JS to move it.
function Choices({label,items,value,change,disabled=false}) {
  const selected = items.findIndex(item=>item.value===value)
  const navigation = items===tabs
  const drag = useRef(null)
  const highlight = useRef(null)
  useLayoutEffect(()=>{
    // A horizontal fling can swallow the next tap. Leave vertical scrolling alone.
    const bar = highlight.current.parentElement
    const preventFling = event=>{if(drag.current?.width && event.cancelable) event.preventDefault()}
    bar.addEventListener('touchmove',preventFling,{passive:false})
    return ()=>bar.removeEventListener('touchmove',preventFling)
  },[])
  const choose = index=>{if(!disabled && index!==selected) change(items[index].value)}
  const keys = event=>{
    const n = items.length
    const index = {Home:0,End:n-1,ArrowLeft:(selected+n-1)%n,ArrowRight:(selected+1)%n}[event.key]
    if(index===undefined) return
    event.preventDefault()
    choose(index)
    event.currentTarget.querySelectorAll('button')[index].focus({preventScroll:true})
  }
  const start = event=>{
    const button = event.target.closest('button')
    if(!button || disabled || !event.isPrimary || event.button!==0) return
    drag.current = {id:event.pointerId,x:event.clientX,from:Number(button.dataset.index)}
  }
  const move = event=>{
    const d = drag.current, bar = event.currentTarget
    if(!d || event.pointerId!==d.id) return
    const delta = event.clientX-d.x
    if(!d.width) {
      if(Math.abs(delta)<6) return
      d.width = bar.clientWidth/items.length
      bar.setPointerCapture(d.id)
      bar.dataset.dragging = ''
    }
    d.at = Math.max(0,Math.min(items.length-1,d.from+delta/d.width))
    highlight.current.style.transform = 'translate3d('+d.at*100+'%,0,0)'
  }
  const end = event=>{
    const d = drag.current
    if(!d || event.pointerId!==d.id) return
    drag.current = null
    if(!d.width) return
    delete event.currentTarget.dataset.dragging
    highlight.current.style.transform = ''
    if(event.type==='pointerup') choose(Math.round(d.at))
  }
  return <div role={navigation?'tablist':'radiogroup'} aria-label={label} className="choices"
    onKeyDown={keys} onPointerDown={start} onPointerMove={move} onPointerUp={end} onPointerCancel={end}
    onLostPointerCapture={event=>{if(event.target===event.currentTarget) end(event)}}>
    <span ref={highlight} aria-hidden="true" className="highlight" style={{'--offset':selected*100+'%'}}/>
    {items.map((item,i)=><button type="button" key={item.value} data-index={i} disabled={disabled} role={navigation?'tab':'radio'}
      aria-selected={navigation?selected===i:undefined} aria-checked={navigation?undefined:selected===i}
      tabIndex={selected===i?0:-1} onClick={()=>choose(i)}>{item.icon}{item.label}</button>)}
  </div>
}
function Settings({s,theme,changeTheme}) {
  return <>
    <h2>设置</h2><h3>外观</h3>
    <div className="list"><div className="row">{icon(Palette)}<b>主题</b></div>
      <div className="segments"><Choices label="主题" value={theme} items={themes} change={changeTheme}/></div>
    </div>
    <h3>录音</h3>
    <div className="list"><div className="row">{icon(Volume2)}<b>保留本次原声</b><Switch aria-label="保留本次原声" checked={s.keep} disabled={s.recording} onCheckedChange={v=>send('keep',v)}/></div></div>
    <p>开启后可回放内置识别最近一次成功转写的录音。音频只留在内存中，清空、关闭开关或退到后台即释放。</p>
    <h3>关于</h3>
    <div className="list"><div className="row">{icon(Smartphone)}<b>离线语译</b>v{s.version}</div>
      <div className="row">{icon(ShieldCheck)}<b>识别与翻译</b>在本机完成</div></div>
  </>
}
// Opening a panel should leave the text editor, audio controls and glass lenses untouched.
const Content = memo(function Content({s,tab,open,go,theme,changeTheme,mini}) {
  const scroll = useRef(null)
  useLayoutEffect(()=>{scroll.current?.scrollTo(0,0)},[tab])
  return <>
    <ScrollArea className="scroll" ref={scroll} bar={78} foot={mini?158:92}>
      <main data-glisse-refraction="off">{tab==='translate'?<Translator s={s} open={open} tab={go}/>:tab==='models'?<Models s={s} open={open}/>:<Settings s={s} theme={theme} changeTheme={changeTheme}/>}</main>
    </ScrollArea>
    <footer inert={s.recording?'':undefined}>{mini && <Player audio={s.audio} open={()=>open('player')}/>}
      <Choices label="主导航" items={tabs} value={tab} change={go} disabled={s.recording}/>
    </footer>
  </>
})
function App({initial}) {
  const [s,set] = useState(initial), [tab,navigate] = useState('translate'), [modal,open] = useState('')
  const [theme,setTheme] = useState(initial.theme), [night,nightMode] = useState(system.matches)
  const dark = theme==='auto' ? night || s.systemDark : theme==='dark'
  const changeTheme = useCallback(v=>{setTheme(v); send('theme',v)},[])
  const go = useCallback(v=>{
    if(s.recording) return
    if(tab==='translate' && v!==tab && s.text && s.result) send('stopReading')
    navigate(v)
  },[tab,s.recording,s.text,s.result])
  const mini = Boolean(s.audio && !s.text && !s.recording)
  useLayoutEffect(()=>{document.documentElement.dataset.theme=dark?'dark':'light'},[dark])
  useLayoutEffect(()=>{
    receive=set
    const update=()=>nightMode(system.matches)
    system.addEventListener('change',update)
    send('ready')
    return ()=>system.removeEventListener('change',update)
  },[])
  useEffect(()=>{if(!mini && modal==='player') open('')},[mini,modal])
  useEffect(()=>{if(s.recording) navigate('translate')},[s.recording])
  useLayoutEffect(()=>{window.voiceBack=()=>{
    if(modal) open('')
    else if(tab!=='translate') navigate('translate')
    else return false
    return true
  }},[modal,tab])
  return <>
    <Wallpaper dark={dark}/>
    <Content s={s} tab={tab} open={open} go={go} theme={tab==='settings'?theme:null} changeTheme={changeTheme} mini={mini}/>
    <header data-glisse-refraction="off">
      <Toolbar aria-label="工具栏" items={[[{label:dark?'切换为浅色':'切换为深色',icon:<span className="themeIcon">{icon(Sun)}{icon(Moon)}</span>, onSelect:()=>changeTheme(dark?'light':'dark')},
        {label:'选择语言',icon:icon(Globe2),disabled:!s.canSelect,onSelect:()=>open('languages')}],
        <Button key="more" className="more" aria-label="更多操作" aria-haspopup="menu" aria-expanded={modal==='more'} icon={icon(Ellipsis)} onClick={()=>open('more')}/>]}/>
    </header>
    {modal && modal!=='player' && <QuickPanel mode={modal} s={s} open={open} go={go}/>}
    {mini && <Sheet open={modal==='player'} onOpenChange={v=>{if(!v)open('')}} handle closeButton title="原声回放">
      <Player audio={s.audio} expanded/>
    </Sheet>}
  </>
}
const fail = ()=>send('fallback')
addEventListener('error',fail)
addEventListener('message',event=>{
  if(port || event.data!=='voice' || !event.ports[0]) return
  port=event.ports[0]
  port.onmessage = event=>{
    const state=JSON.parse(event.data)
    if(state.audioOnly) { receive?.(prev=>({...prev,audio:state.audio}));return }
    if(!last) createRoot(document.getElementById('app')).render(<App initial={state}/>)
    else receive?.(state)
    last=state
  }
  send('init')
})
