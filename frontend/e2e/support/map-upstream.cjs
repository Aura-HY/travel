// 隔离 E2E 专用地图上游：只监听本机，不使用真实服务或凭据。
const http = require('node:http')
const port = Number(process.env.AITRAVEL_E2E_MAP_PORT || 19741)
http.createServer((req, res) => {
  const url = new URL(req.url, 'http://127.0.0.1')
  let result
  if (url.pathname === '/geocode/geo') {
    result = { status: '1', geocodes: [{ location: url.searchParams.get('address') === '西湖' ? '120.1,30.2' : '120.2,30.3' }] }
  } else if (url.pathname.startsWith('/direction/')) {
    const duration = url.pathname.endsWith('/driving') ? '480' : '900'
    result = { status: '1', route: { paths: [{ duration, distance: '2500', steps: [{ polyline: '120.1,30.2;120.2,30.3' }] }], transits: [{ duration, distance: '2500', segments: [{ walking: { steps: [{ polyline: '120.1,30.2;120.2,30.3' }] } }] }] } }
  } else if (url.pathname === '/staticmap') {
    const image = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Wl2nGQAAAAASUVORK5CYII=', 'base64')
    res.writeHead(200, { 'content-type': 'image/png' }); res.end(image); return
  } else { res.writeHead(404); res.end(); return }
  res.writeHead(200, { 'content-type': 'application/json' })
  res.end(JSON.stringify(result))
}).listen(port, '127.0.0.1')
