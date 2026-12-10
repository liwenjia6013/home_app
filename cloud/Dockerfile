FROM python:3.12-slim

WORKDIR /app

# 依赖（全部为预编译 wheel，无需 gcc）
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

# 后端代码
COPY app ./app
# 前端静态产物（由 FastAPI StaticFiles 托管）
COPY frontend/dist ./frontend/dist

# 数据目录（持久卷挂载点；config.py 默认 HOME_CLOUD_DATA=/app/data）
RUN mkdir -p /app/data
ENV HOME_CLOUD_DATA=/app/data \
    TZ=Asia/Shanghai

EXPOSE 8080

CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8080"]
