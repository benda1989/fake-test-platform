// Keep secrets out of browser code. Parse dotenv as data, never as shell commands.
import {parseEnv} from 'node:util'
import {existsSync,readFileSync} from 'node:fs'
import {fileURLToPath} from 'node:url'
import {isIPv4} from 'node:net'

const root = new URL('../', import.meta.url)
const read = file => parseEnv(readFileSync(file, 'utf8').replace(/^\uFEFF/, ''))
const defaults = read(new URL('env.example',root))
const local = new URL('.env',root)

export function config(env=process.env) {
  const file = env.COMMUNITY_ENV_FILE || local
  const values = env.COMMUNITY_ENV_FILE || existsSync(local) ? read(file) : {}
  for(const k of Object.keys(values)) {
    if(!Object.hasOwn(defaults,k))
      throw Error('未知配置项 '+k+'，请核对 env.example')
  }
  const conf = {...defaults,...values}
  for(const k of Object.keys(conf)) {
    conf[k] = env[k] ?? conf[k]
    if(/[\r\n\0]/.test(conf[k]))throw Error(k+' 不支持换行')
  }
  const check = (k,valid) => {if(!valid)throw Error('配置错误，请检查 '+k)}
  check('WEB_MODE', ['auto','static'].includes(conf.WEB_MODE))
  for(const k of ['WEB_HOST','API_HOST'])check(k,isIPv4(conf[k]) || conf[k]==='localhost')
  for(const k of ['MYSQL_HOST','REDIS_HOST'])check(k,/^[a-zA-Z0-9._-]+$/.test(conf[k]))
  for(const k of ['WEB_PORT','API_PORT','MYSQL_PORT','REDIS_PORT','SPRING_MAIL_PORT','START_TIMEOUT'])
    check(k,/^[1-9]\d{0,4}$/.test(conf[k]) && +conf[k]<=65535)
  check('WEB_PORT / API_PORT',conf.WEB_PORT!==conf.API_PORT)
  check('MYSQL_DATABASE',/^[a-zA-Z0-9_]{1,64}$/.test(conf.MYSQL_DATABASE))
  check('COMMUNITY_AVATAR_HOST', !conf.COMMUNITY_AVATAR_HOST || /^[a-zA-Z0-9_][a-zA-Z0-9_.@-]{0,127}$/.test(conf.COMMUNITY_AVATAR_HOST))
  check('MYSQL_USER',conf.MYSQL_USER.length>0)
  check('MYSQL_TIMEZONE',/^[a-zA-Z0-9_+/-]+$/.test(conf.MYSQL_TIMEZONE))
  check('REDIS_DB',/^(0|[1-9]\d{0,4})$/.test(conf.REDIS_DB))
  check('COMMUNITY_BOOTSTRAP_ADMIN',/^[a-zA-Z][a-zA-Z0-9_.-]{2,47}$/.test(conf.COMMUNITY_BOOTSTRAP_ADMIN))
  for(const k of Object.keys(conf).filter(k=>k.endsWith('_ENABLED')||k.endsWith('_WRITES')))check(k,/^(true|false)$/.test(conf[k]))
  if(conf.COMMUNITY_ASSISTANT_ENABLED==='true') {
    check('MODEL_NAME',conf.MODEL_NAME.trim())
    check('MODEL_URL',URL.canParse(conf.MODEL_URL))
    const url = new URL(conf.MODEL_URL)
    check('MODEL_URL',['http:','https:'].includes(url.protocol)&&!url.username&&!url.password&&!url.hash)
  }
  for (const k of ['WEB','API']) {
    if(conf[k+'_HOST']==='localhost')conf[k+'_HOST']='127.0.0.1'
    conf[k+'_CONNECT']=conf[k+'_HOST']==='0.0.0.0'?'127.0.0.1':conf[k+'_HOST']
  }
  return conf
}

if(process.argv[1] === fileURLToPath(import.meta.url) && process.argv[2] === "--export" && !process.stdout.isTTY) {
  try {
    for(const [k,v] of Object.entries(config())) {
      if(v!==''||['MYSQL_PWD','REDIS_PASSWORD','MODEL_KEY'].includes(k))console.log(k+'='+v)
    }
    console.log('CONFIG_READY=1')
  } catch(e) {
    console.error(e.code ? '无法打开部署配置，请检查文件路径与权限' : e.message)
    process.exitCode=1
  }
}
