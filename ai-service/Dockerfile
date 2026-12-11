FROM python:3.14-slim
WORKDIR /app
# Bản CPU của torch (nhẹ, chạy được trên cả Mac Apple Silicon lẫn Windows/WSL2).
RUN pip install --no-cache-dir torch==2.14.1 torchvision==0.29.1 --index-url https://download.pytorch.org/whl/cpu
COPY ai-service/requirements.txt ./requirements.txt
RUN pip install --no-cache-dir -r requirements.txt
COPY ai-service/app ./app
COPY data/all_outfits/items /catalog/img
EXPOSE 8000
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
