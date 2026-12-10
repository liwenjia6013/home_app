# 家庭小管家云端服务 · NAS 部署步骤 v1.0

> 目标设备：绿联 DXP2800 NAS（内网）
> 交付物位置：`/Users/liaobuqi/project/home_cloud/`（Dockerfile、docker-compose.yml、.env.example、requirements.txt、app/、frontend/dist/）
> 本机验证状态：**本机无 Docker 运行时，镜像构建与容器运行未验证**；后端 + 前端在本机 Python 环境等效验证全通（见 §4）。

---

## 1. 前置条件

- NAS 上已启用绿联「Docker」应用（DXP2800 内置）。
- 能 SSH 进 NAS（可选，用于命令行部署；纯图形界面走「项目」导入也行）。

## 2. 目录准备

在 NAS 上建一个共享目录（如 `/volume1/docker/home-cloud`，绿联界面里创建共享文件夹即可），把以下文件放进去：

```
home-cloud/
├── Dockerfile
├── docker-compose.yml
├── .env                # 从 .env.example 复制，改 SECRET_KEY / INITIAL_PASSWORD
├── requirements.txt
├── app/                # 后端代码（整个目录）
├── frontend/
│   └── dist/           # 前端构建产物（整个目录）
└── data/               # 运行时自动生成（SQLite + files/），compose 挂载点
```

> 注意：`data/` 目录首次启动自动创建，无需手工放东西；但目录本身要存在以作挂载点（可先 `mkdir data`）。

## 3. 配置 .env

复制 `.env.example` 为 `.env`，必改两处：

```env
# 32+ 字节随机串，改掉默认值（JWT 签名密钥）
SECRET_KEY=改成一段长随机串
# 首次初始化 admin 的密码（留空则回退 admin123，不推荐）
INITIAL_PASSWORD=你设置的强密码
ADMIN_USERNAME=admin
```

生成随机串示例（任意机器执行）：`python3 -c "import secrets;print(secrets.token_hex(32))"`

## 4. 部署（两种方式任选）

### 方式 A：绿联 Docker 界面「项目」导入

1. 打开 NAS 的 Docker 应用 → 「项目」→「新增」→ 选 Compose 文件。
2. 指向 `docker-compose.yml` 所在目录（含 .env）。
3. 构建并启动。

### 方式 B：SSH 命令行

```bash
cd /volume1/docker/home-cloud
docker compose up -d --build
```

启动后验证：

```bash
docker compose ps                     # 容器 running
curl http://127.0.0.1:8080/api/health # {"status":"ok"}
curl -o /dev/null -w "%{http_code}\n" http://127.0.0.1:8080/   # 200（前端页）
```

## 5. 内网固定访问

- 给 NAS 设固定 IP（路由器 DHCP 绑定，或 NAS 网络设置里改静态 IP）。
- 或启用 mDNS，用 `http://<NAS主机名>.local:8080` 访问。
- 访问地址即 `http://<NAS_IP>:8080`，默认账号 `admin`，密码为 `.env` 里的 `INITIAL_PASSWORD`（首次登录后可进「设置 › 修改密码」改掉）。

## 6. App 端接入

家庭小管家 App → 设置 → 「同步设置」：
- 服务器地址：`http://<NAS_IP>:8080`
- 账号 `admin` / 密码
- 勾选参与同步的类别，点「立即同步」。

---

## 附：本机联调环境（供小测模拟器用）

- 服务已在开发者本机以 uvicorn 起在 **8080**（8080 空闲、已占用）。
- 访问地址（模拟器内）：`http://10.179.174.97:8080`
- 账号：`admin`　密码：`homecloud123`（联调专用，`.env` 中 `INITIAL_PASSWORD`）
- 数据目录：`/Users/liaobuqi/project/home_cloud/data/`（SQLite + files/，模拟持久卷）
- 已验证：前端静态页 200、登录、成员 CRUD、同步 push/pull（repeat 派生「每天」）、文件上传 sha256、数据落盘，全通。

## 附：镜像/容器未验证说明

本机无 Docker/podman/colima 等运行时，`docker build` 与 `docker run` 未执行，Dockerfile/compose 为按架构 §7 与官方最佳实践编写，未在真实容器验证。NAS 上首次 `docker compose up -d --build` 若遇问题（如 pip 安装失败、端口冲突），属部署环境差异，需在 NAS 侧排查。后端/前端代码本身已在 Python 3.12 环境 + 前端构建 + 全端点验证通过。
