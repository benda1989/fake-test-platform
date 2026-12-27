# 产品共创社区

一套面向产品团队和体验用户的社区应用。成员可以在圈子里讨论写作方法，报名测试，并在同一条反馈中追踪处理进度。产品团队负责招募、跟进和答复，管理员维护站点与人员权限。

[网站介绍与操作指南](docs/guide.md) · [部署说明](docs/deployment.md) · [AI 助理与交互示例](docs/assistant.md)

![社区首页的发布讨论、参与测试入口和四个讨论板块](docs/images/community-home.png)

[查看活动对比与反馈流程](docs/guide.md#测试活动全流程) · [查看 AI 助理报名回执](docs/assistant.md#从活动对比到报名回执)

可选功能包括[成员操作指南](docs/assistant-guide.md)和[数字人讲解](scripts/avatar/README.md)。默认不连接渲染服务。

## 第一次运行

需要 JDK 17、Maven、Node.js 22.12+、pnpm、npm、MySQL 8 和 Redis。先按[部署说明](docs/deployment.md)准备本地服务和专用数据库账号。在项目根目录执行以下命令。

```bash
cp -n env.example .env
chmod 600 .env
# 编辑 .env，填入连接信息，并指定一个尚不存在的数据库名
./scripts/services.sh
./scripts/init.sh --demo
./start.sh --check
./start.sh build
```

默认入口为[社区前台](http://127.0.0.1:3106/)和[管理后台](http://127.0.0.1:3106/admin)。初始化脚本为四个演示账号分别生成随机密码，终端会显示本机凭据文件的路径。AI 助理默认关闭。

## 试用路线

1. 以 `user_a` 访问「交流讨论」，搜索“笔记”，进入帖子并回复。换用 `user_b` 回复指定楼层。
2. 以 `company_01` 在管理后台新建一场写作助手测试，设置报名期、测试期和反馈期。以普通成员身份报名并在测试期提交反馈。
3. 回到「反馈管理」答复问题，再从成员的「我的 → 问题与建议」查看处理记录。以 `admin_01` 检查角色授权和站点预览。

<details>
<summary>查看管理后台截图</summary>

![运营总览展示测试活动数、报名人次、待处理反馈和最近反馈](docs/images/admin-overview.png)

点击「待处理反馈」可以进入反馈管理，按状态筛选待办。

</details>

## 项目结构

| 目录 | 内容 |
| --- | --- |
| `platform/` | Vue 前台和管理后台 |
| `jeecg-boot/` | JeecgBoot 单体后端及社区业务模块 |
| `community-mcp/` | 公开内容只读工具与站内助理工具目录 |
| `database/` | MySQL 结构与脱敏演示数据 |
| `scripts/` | 配置读取、建库、迁移、构建与启动 |
| `docs/` | 用户指南、部署步骤和助理交互示例 |

演示库包含 4 个板块、7 个圈子、49 篇帖子、23 场活动、99 条报名和 40 条反馈，统计含草稿等非公开记录。示例使用通用产品名和编号化成员，不含原站图片、账号密码、操作日志、邮件或聊天记录。界面中的附件、头像和横幅可在部署后自行上传。

本仓库面向本机或可信内网演示。请勿将 `.env`、`.run/`、数据库备份或带凭据的截图提交到版本库。
