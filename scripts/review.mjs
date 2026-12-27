// 从 fake-test-platform 根目录运行。仅在受信内网用于短期评审。
import { createServer, request } from 'node:http'
import { isIPv4 } from 'node:net'
import { readFileSync, readdirSync } from 'node:fs'
import { extname } from 'node:path'
const host=process.env.WEB_HOST, port=Number(process.env.WEB_PORT)
const apiHost=process.env.API_CONNECT, apiPort=Number(process.env.API_PORT)
if (!isIPv4(host) || !apiHost || !apiPort || !port) throw Error('请用 ./start.sh 载入 .env 并启动')
const dist='platform/dist/'
const types={'.js':'text/javascript','.css':'text/css','.svg':'image/svg+xml','.png':'image/png','.woff2':'font/woff2'}
const files=new Map()
for(const file of readdirSync(dist,{recursive:true})) {
 const mime=types[extname(file)]
 if(mime)files.set('/'+file,[mime,readFileSync(dist+file)])
}
// 在内网 HTTP 上补足浏览器可能未提供的 randomUUID，仍由 Web Crypto 产生随机字节。
const shim=`<script>if(!crypto.randomUUID)crypto.randomUUID=()=>{const b=crypto.getRandomValues(new Uint8Array(16));b[6]=64|(b[6]&15);b[8]=128|(b[8]&63);return Array.from(b,(x,i)=>([4,6,8,10].includes(i)?'-':'')+x.toString(16).padStart(2,'0')).join('')}</script>`
const index=readFileSync(dist+'index.html','utf8').replace('</head>',shim+'</head>')
for(const route of ['/','/admin','/admin/','/index.html'])files.set(route,['text/html',index])
createServer((req,res)=>{
 const fail=n=>{if(!res.headersSent)res.writeHead(n);res.end()}
 const h=req.headers, path=req.url.split('?')[0]
 const local = host==='0.0.0.0' ? req.socket.localAddress : host
 const authority = local+(port===80?'':':'+port)
 if(h.host!==authority || (h.origin&&h.origin!=='http://'+authority))return fail(403)
 if(files.has(path)){
  const [type,data]=files.get(path)
  res.writeHead(200,{'content-type':type,'cache-control':'no-store'});return res.end(data)
 }
 if(!/^\/jeecg-boot\/(community\/[\w/-]+|sys\/(login|logout|randomImage\/\d+))$/.test(path))return fail(404)
 const headers={host:apiHost+':'+apiPort}
 for(const key of ['content-type','content-length','x-access-token','x-community-session','accept','range'])if(h[key])headers[key]=h[key]
 const upstream=request({hostname:apiHost,port:apiPort,path:req.url,method:req.method,headers},answer=>{
  answer.on('error',()=>res.destroy())
  res.writeHead(answer.statusCode,answer.headers);answer.pipe(res)
 })
 res.on("close",()=>{if(!res.writableEnded)upstream.destroy()})
 upstream.on("error",()=>fail(502));req.pipe(upstream)
}).listen(port,host,()=>console.log('评审入口已启动，监听 '+host+':'+port))
