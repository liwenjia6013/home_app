# 家庭小管家 · 云端服务后端

内网 Web 项目的后端（FastAPI + SQLite），对应架构设计 v1.1
（`/Users/liaobuqi/DesignExports/home_app-cloud/架构设计-v1.0.md`）。

## 目录结构

```
home_cloud/
├── app/
│   ├── main.py        # FastAPI 入口、建表、admin 初始化、静态托管
│   ├── config.py      # 配置（数据目录、JWT、限流、墓碑、上传上限）
│   ├── database.py    # SQLAlchemy 引擎/会话
│   ├── models.py      # ORM 模型（§2 表结构）
│   ├── catalog.py     # family.json 字段 <-> 模型列名映射 + 序列化
│   ├── security.py    # Argon2id、JWT、登录限流
│   ├── deps.py        # Bearer token 鉴权依赖
│   ├── auth.py        # 认证路由
│   ├── crud.py        # 各类别 CRUD + property/me/settings/updates
│   ├── sync.py        # push/pull/status 同步端点
│   └── files.py       # 文件上传/下载（sha256 内容寻址）
├── tests/             # pytest（conftest + 模型/认证/CRUD/同步/文件）
├── requirements.txt
└── pytest.ini
```

## 运行

```bash
# 依赖
.venv/bin/python -m pip install -r requirements.txt

# 环境变量（部署时注入）
#   HOME_CLOUD_DATA   数据目录（默认 ./data，含 SQLite + files/）
#   SECRET_KEY        JWT 密钥（生产必填，>=32 字节）
#   INITIAL_PASSWORD  首次初始化 admin 的密码
#   ADMIN_USERNAME    默认 admin

.venv/bin/python -m uvicorn app.main:app --host 0.0.0.0 --port 8080
```

## Docker 部署

```bash
# 1. 配置环境（复制 .env.example 改 SECRET_KEY / INITIAL_PASSWORD）
cp .env.example .env

# 2. 构建并启动（端口 8080，卷 ./data:/app/data，restart unless-stopped）
docker compose up -d --build

# 3. 验证
curl http://127.0.0.1:8080/api/health   # {"status":"ok"}
```

NAS 部署步骤详见 `NAS部署步骤-v1.0.md`（同仓库）。

## 测试

```bash
.venv/bin/python -m pytest -q
# 30 passed
```

## 接口

- 鉴权：`POST /api/v1/auth/login`、`/auth/change-password`、`/auth/me`
- 类别 CRUD：`GET/POST /api/v1/{cat}`、`GET/PUT/DELETE /api/v1/{cat}/{id}`
  （members/notes/bills/reminders/contracts/certs/welfare_cards）
- 单对象：`GET/PUT /api/v1/property`、`/api/v1/me`
- 设置：`GET/PUT /api/v1/settings`、`GET /api/v1/settings/{key}`
- 日志（只读）：`GET /api/v1/updates`
- 同步：`POST /api/v1/sync/push`、`/sync/pull`、`GET /sync/status`
- 文件：`PUT /api/v1/files`（multipart 返回 sha256）、`GET /api/v1/files/{sha256}`

## 前端（Vue 3 + Vite）

目录 `frontend/`，hash 路由，构建产物 `frontend/dist/` 由 FastAPI 托管根路径（`app/main.py` 检测到 dist 目录即挂载）。

```bash
cd frontend
npm install
npm run build        # 产物 dist/
```

> 本机无 npm 时：依赖安装用 hermes runtime 的 node/npm；**构建须用 DS Bot 自带 node**，
> 因为 hermes node 带 hardened runtime，会拒绝加载 rollup 原生模块（`ERR_DLOPEN_FAILED`、
> Team ID 不一致）。命令：
> `"/Users/liaobuqi/Documents/OPPO 互联/DS Bot.app/Contents/Resources/primary-runtime/dependencies/node/bin/node" node_modules/vite/bin/vite.js build`

联调（阶段 3）：起后端 `uvicorn app.main:app --port 8080`，浏览器开 `http://<NAS_IP>:8080`，
默认账号 `admin` + 环境变量 `INITIAL_PASSWORD` 指定的密码。页面清单与端点对照见
`/Users/liaobuqi/DesignExports/home_app-cloud/前端页面清单-端点对照表.md`。

## 字段语义约定（Chief 拍板）

- **提醒 `repeat`**：展示文案，由 `repeatIndex/repeatN/repeatUnit` 派生（与 App `Data.repeatText` 同规则：
  0 不重复 / 1 每天 / 2 每周 / 3 每 N 天·周·月·年）。后端 `catalog.serialize` 统一派生，Web 不产出也不丢。
- **`note` 字段**：以 App 语义为准，就是「备注」字段（members/reminders/contracts/certs 通用）。Web 端编辑 note
  即编辑备注，不做合成串（合成串是 App 端生日提醒内部生成，Web 不涉及）。
- **备忘 `body` vs `blocks`**：富文本笔记的正文由 `blocks` 为准（App 端渲染）。Web 端 v1 仅编辑标题与附件；
  笔记含 `blocks` 时 Web 编辑页禁用正文并提示「正文请在 App 内编辑」，保存不提交 body，避免正文被纯文本覆盖。
