# 可选的数字人讲解服务

网站和渲染服务使用两份独立配置。网站不需要保存头像、参考音频或渲染设备信息。只使用文字助理时，保留 `COMMUNITY_AVATAR_HOST` 为空即可。

## 网站端

1. 按[部署说明](../../docs/deployment.md)启用 AI 助理和站内工具。
2. 在运行 Java 的用户下设置 SSH 别名，核实并保存远端主机公钥，确认可以使用密钥登录。主机名、登录名和私钥只放在部署机。网站端使用非交互 SSH，并强制校验主机公钥。
3. 在仓库根目录的本地 `.env` 中将 `COMMUNITY_AVATAR_HOST` 设为该 SSH 别名。渲染端就绪后，重新启动网站。

## 渲染端

目标环境为支持 GPU 的 Linux 主机，使用 Python 3.10、CUDA 12.8 对应的驱动、FFmpeg、curl 和用户级 systemd。准备独立的渲染目录，把本目录的文件复制到该用户的 `~/community-avatar/`，勿在属于网站的 Git 工作区中存放媒体、权重或私有配置。

首次安装可按以下步骤准备依赖。示例固定了上游代码与权重版本，需具备相应的访问权限、Git 和 Hugging Face CLI。

```bash
set -eu
umask 077
cd "$HOME/community-avatar"
chmod 700 .
git clone https://github.com/Soul-AILab/SoulX-FlashHead.git src
git -C src checkout --detach 8ca0f753181ec972eb6eff8455638f0878a74317
git -C src apply ../single-gpu.patch
python3.10 -m venv env
env/bin/python -m pip install --extra-index-url https://download.pytorch.org/whl/cu128 -r requirements.txt
env/bin/python -m pip check
hf download Soul-AILab/SoulX-FlashHead-1_3B --revision 74d81686a7bd750b276ec1ade295bc4077c5868a \
  --include 'Model_Lite/*' 'VAE_LTX/*' config.json model_index.json --local-dir models/SoulX-FlashHead-1_3B
hf download facebook/wav2vec2-base-960h --revision 22aad52d435eb6dbaf354bdad9b0da84ce7d6156 \
  --include config.json feature_extractor_config.json preprocessor_config.json model.safetensors --local-dir models/wav2vec2-base-960h
sha256sum -c models.sha256
chmod 700 indextts.sh
cp -n renderer.example avatar.env
chmod 600 avatar.env
```

在 `avatar.env` 内逐行填写下表中的值。路径用绝对路径，含空格时加引号。只使用已获授权的头像和参考音频。

| 变量 | 内容 |
| --- | --- |
| `CUDA_VISIBLE_DEVICES` | 单个 CUDA 设备编号或完整设备 UUID |
| `AVATAR_PORTRAIT` | 渲染机上的正面头像文件路径，建议使用方形图片 |
| `AVATAR_REFERENCE_AUDIO` | 渲染机上的参考 WAV 文件路径 |
| `AVATAR_TTS_URL` | 接收 IndexTTS 兼容表单、返回 WAV 的完整接口地址 |

语音接口会收到回答文本和参考音频内容。请使用本机回环服务或可信的 HTTPS 服务。上传时固定使用通用文件名 `reference.wav`。本仓库不提供语音服务、权重和个人素材。

```bash
cd "$HOME/community-avatar"
install -Dm600 community-avatar.service ~/.config/systemd/user/community-avatar.service
systemctl --user daemon-reload
systemctl --user enable --now community-avatar
curl -fsS --unix-socket "$HOME/community-avatar/avatar.sock" http://localhost/health
```

修改 `avatar.env` 后执行 `systemctl --user restart community-avatar`。健康检查只报告服务状态。模型按需加载，空闲约 15 分钟后释放缓存。

## 验证和停用

- 在网站项目根目录运行 `./scripts/avatar/demo.sh`，用固定的虚构文本检查 SSH、语音、渲染及音视频解码。结果保存在本地 `.run/avatar-demo.mp4`。网站端需要 FFmpeg。
- 登录前台，在「AI助理 → 最大化」打开「数字人」，发送“怎么修改个人资料？”。核对文字、操作指南来源及音视频。若服务不可用，可关闭数字人继续阅读文字。
- 站内播报请求只携带播放编号。后端校验当前登录用户和会话，仅允许播报五分钟内最近一条符合条件的回答。渲染端通过用户私有 Unix 套接字提供服务，支持单路播放。
- 关闭时清空网站的 `COMMUNITY_AVATAR_HOST` 并重启网站。渲染机上可执行 `systemctl --user disable --now community-avatar`。
- 本地单元测试使用 `python3 -B -m unittest discover -s scripts/avatar`，需要 Bash、Python 和 curl，无需连接真实渲染机。
