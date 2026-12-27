# 部署说明

[返回首页](../README.md) · [前后台操作](guide.md) · [AI 助理](assistant.md)

## 1. 准备环境

以下命令在 macOS、Homebrew、Bash 环境中验证。需要 Git、curl、nc、grep，以及可访问 Maven 和 npm 仓库的网络或已缓存的依赖。

| 组件 | 要求与验证环境 |
| --- | --- |
| JDK / Maven | JDK 17，Maven 3.10.3 |
| Node.js / pnpm | Node.js 22.12 以上，验证版本 25.8.0，pnpm 10.32.1，保留 npm |
| MySQL | 8.0.46，使用 utf8mb4，安装 mysql 客户端 |
| Redis | 验证版本 8.12.2，使用独立逻辑库，并安装 redis-cli |

```bash
brew install openjdk@17 maven node pnpm mysql@8.0 redis
export JAVA_HOME="$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$(brew --prefix mysql@8.0)/bin:$PATH"
git clone https://github.com/benda1989/fake-test-platform.git
cd fake-test-platform
pnpm --dir platform install --frozen-lockfile
npm --prefix community-mcp ci --ignore-scripts --no-audit --no-fund
```

已安装的组件可跳过。运行 `javac -version`、`mvn -v`、`node -v`、`pnpm -v`、`mysql --version` 和 `redis-cli --version` 核对环境。新终端也需要可用的 PATH 与 JAVA_HOME。

## 2. 填写配置

```bash
cp -n env.example .env
chmod 600 .env
nano .env
```

保留根目录的 `env.example`。进程环境变量优先，其次是 `.env`，最后使用模板默认值。每行一个变量，包含空格或 # 的值用单引号包住。修改后重启。也可通过 `COMMUNITY_ENV_FILE` 指定独立配置文件的绝对路径。

| 配置 | 填写方式 |
| --- | --- |
| `WEB_HOST`、`WEB_PORT` | 默认 `127.0.0.1`、`3106`。内网访问时只把 WEB_HOST 改成本机实际内网 IPv4 |
| `WEB_MODE` | `auto` 在回环地址运行 Vite，其他地址使用静态构建。`static` 强制使用静态站 |
| `API_HOST`、`API_PORT` | 默认 `127.0.0.1`、`8086`。由前端代理请求，保留回环监听 |
| `START_TIMEOUT`、`JAVA_HOME` | 默认等待 180 秒。首次下载依赖较慢时可调大。JAVA_HOME 指向 JDK 17 |
| `MYSQL_HOST`、`MYSQL_PORT`、`MYSQL_DATABASE` | 默认本机 3306。新建库名默认 `community_demo`，需尚不存在 |
| `MYSQL_USER`、`MYSQL_PWD`、`MYSQL_TIMEZONE` | 填写部署账号和口令，时区默认 `Asia/Shanghai` |
| `REDIS_HOST`、`REDIS_PORT`、`REDIS_DB`、`REDIS_PASSWORD` | 默认本机 6379、8 号库。使用默认用户，未设密码时留空 |
| `COMMUNITY_BOOTSTRAP_ADMIN` | 使用随包数据时保留 `admin_01` |
| `COMMUNITY_DASHBOARD_ENABLED`、`COMMUNITY_BANNER_HOSTS` | 个人首页开关、横幅允许的外部域名 |
| `SPRING_MAIL_*`、`COMMUNITY_MAIL_FROM`、`COMMUNITY_SITE` | 邮箱绑定和密码找回所需的 SMTP、发件地址和 HTTPS 站点地址 |

### 可选的 AI 助理

```dotenv
COMMUNITY_ASSISTANT_ENABLED=true
COMMUNITY_ASSISTANT_WRITES=false
COMMUNITY_MCP_ENABLED=true
MODEL_URL=https://api.example.com/v1/chat/completions
MODEL_KEY=''
MODEL_NAME=
```

将 URL 换成完整接口地址，填入密钥与模型标识。需要用户确认后执行变更时，将 `COMMUNITY_ASSISTANT_WRITES` 设为 `true`。无接口时保留模板默认设置。

### 可选的数字人讲解

在本机 `.env` 配置 `COMMUNITY_AVATAR_HOST`，填写部署机的 SSH 别名。留空时隐藏讲解开关，不影响文字助理。渲染设备、头像、音色参考和语音接口只在渲染机配置。详见[数字人部署与验证](../scripts/avatar/README.md)。

## 3. 初始化 MySQL 和 Redis

启动 MySQL 和 Redis，并确认部署账号有目标库的建库、建表、索引、建临时表、结构升级及读写权限。可由数据库管理员为专用账号授予仅限新库的权限。使用独立的演示环境，避免连接现有业务库。

```bash
./scripts/services.sh
./scripts/init.sh --demo
```

`services.sh` 只会尝试自动拉起默认端口的本机服务。非默认端口、远程数据库或设置了密码的 Redis 请先自行启动。

`init.sh` 创建新库，依次导入 [schema.sql](../database/schema.sql) 和 [data.sql](../database/data.sql)，随后为 `user_a`、`user_b`、`company_01`、`admin_01` 分别设置随机密码。只导入 SQL 不会生成登录凭据。成功后可核对帖子、活动、报名、反馈的数量，分别是 49、23、99、40。

终端会输出 `.run/accounts-库名-init.随机串.tsv` 的实际路径。用本机文本编辑器打开，第一列为账号，第二列为密码。请将凭据转存到安全位置并删除该明文文件。首次启动会创建本机数据源密钥 `.run/datasource.key`，如使用框架的数据源管理功能请单独安全备份该文件。

同名库会触发停止，原库不会被覆盖。若中途失败，先排除错误，再换一个新库名重试。日常启动不要再次执行初始化。

## 4. 启动和验收

```bash
./start.sh --check
./start.sh build
```

脚本会检查端口和服务，执行社区增量迁移，构建并启动 Java 后端，再启动前端。保留终端运行。日常启动执行 `./start.sh`，停止应用按 Ctrl+C，MySQL 和 Redis 继续运行。

- 前台默认访问 [http://127.0.0.1:3106/](http://127.0.0.1:3106/)，后台为 [http://127.0.0.1:3106/admin](http://127.0.0.1:3106/admin)。登录时填写图形验证码。
- 内网使用 `http://本机内网IP:WEB_PORT/` 和同地址的 `/admin`。在另一台电脑上验证。防火墙仅对可信网段放行前端端口。
- 用两个成员账号交叉回复，再用产品团队账号查看「测试活动」，用管理员账号查看「人员管理」。避开真实个人信息和未公开材料。

| 现象 | 检查方法 |
| --- | --- |
| 找不到 Java、MySQL 或 pnpm | 核对当前终端 PATH、JAVA_HOME 与工具版本 |
| 建库失败 | 核对连接、权限及同名库，检查是否有环境变量覆盖配置 |
| 启动超时或 502 | 查看 `.run/jeecg.log`，非默认后端端口查看 `.run/jeecg-端口.log`。检查依赖下载和端口占用 |
| 登录失败 | 核对入口、当前库对应的凭据文件，并刷新验证码 |
| 助理无响应 | 检查开关、URL、密钥、模型标识及后端到接口的连通性 |
