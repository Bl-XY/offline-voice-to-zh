import React, {useLayoutEffect, useRef} from 'react'

// Draw the folds at device resolution. Glisse samples this one stationary layer.
export default function Wallpaper({dark}) {
  const canvas = useRef(null)
  useLayoutEffect(() => {
    const c = canvas.current, g = c.getContext('2d')
    function draw(resize) {
      const scale = Math.min(2, devicePixelRatio)
      const width = Math.round(c.clientWidth * scale), height = Math.round(c.clientHeight * scale)
      // ResizeObserver also fires on subscribe, immediately after each theme draw.
      if(resize && width===c.width && height===c.height) return
      c.width = width
      c.height = height
      g.setTransform(c.width / 420, 0, 0, c.height / 900, 0, 0)
      function fold(path, coords, colors, night) {
        const fill = g.createLinearGradient(...coords)
        const stops = dark ? night : colors
        stops.forEach((color, i) => fill.addColorStop(i / (stops.length - 1), color))
        g.fillStyle = fill
        g.fill(new Path2D(path))
      }
      fold('M0 0H420V900H0Z',[70,0,365,880],
        ['#e5f7ff','#97dfff','#7b90ff','#ddcaff','#fff0d7'],['#0b142e','#062477','#244283','#241752','#100f1c'])
      fold('M-5 555 C80 299 317 346 450 69 L450 910 H-5Z',[132,280,385,666],
        ['#8ff6ff','#20c0ff','#4473fc','#7874ed','#ebbafc'],['#23c3f8','#007ac5','#1637ac','#432bb4','#9c5acb'])
      fold('M153 -10 C458 149 254 305 -10 467 L-10 620 C40 435 452 416 444 125 L444 -10Z',[243,270,387,38],
        ['#51b7ff','#627efa','#8e87ff','#ffb3dc','#ffded8'],['#085499','#1721ba','#4822a8','#a34a88','#411741'])
      fold('M-10 892 C42 592 262 630 444 349 V920 H-10Z',[118,497,334,900],
        ['#e1fffd','#83effd','#62caff','#7997ff','#7981ff'],['#16baf4','#0465ac','#093d95','#111562','#251651'])
      fold('M-10 648 C94 908 309 776 448 474 V920 H-10Z',[50,765,442,634],
        ['#a0eeff','#70bdff','#8086ff','#c7aeff','#ffdeec'],['#114c95','#112486','#4222b9','#8540b3','#b93582'])
      fold('M-15 760 C138 934 297 865 446 681 V920 H-15Z',[0,822,430,890],
        ['#caecff','#7ec8ff','#918bff','#f5baff'],['#006197','#151f71','#341476','#663caa'])
      g.globalCompositeOperation = 'screen'
      g.lineWidth = 1.5
      g.strokeStyle = dark ? '#aeedff38' : '#ffffff87'
      for (const p of ['M-10 648 C94 908 309 776 448 474','M-10 892 C42 592 262 630 444 349','M153 -10 C458 149 254 305 -10 467']) g.stroke(new Path2D(p))
    }
    draw()
    const observer = new ResizeObserver(draw)
    observer.observe(c)
    return () => observer.disconnect()
  }, [dark])
  return <canvas ref={canvas} className="wall" data-glisse-backdrop="" aria-hidden="true"/>
}
