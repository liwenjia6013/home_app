# 阶段 1：构建前端（容器内 build，摆脱宿主机预构建 dist）
FROM node:20-slim AS frontend
WORKDIR /fe
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

# 阶段 2：运行
FROM python:3.12-slim
WORKDIR /app

# 依赖（全部为预编译 wheel，无需 gcc）
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

# 后端代码
COPY app ./app
# 前端静态产物（由阶段 1 构建，FastAPI StaticFiles 托管）
COPY --from=frontend /fe/dist ./frontend/dist

# 数据目录（持久卷挂载点；config.py 默认 HOME_CLOUD_DATA=/app/data）
RUN mkdir -p /app/data
ENV HOME_CLOUD_DATA=/app/data \
    TZ=Asia/Shanghai

EXPOSE 8080

CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8080"]
