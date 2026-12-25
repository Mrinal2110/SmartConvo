# folenzo's server: CPU only, no AI model. Runs on Cloud Run (scale to zero) or any small Linux VM.
FROM python:3.13-slim

WORKDIR /srv
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY smartcloud ./smartcloud
COPY tools ./tools

RUN useradd --create-home --uid 10001 app
USER app
ENV PORT=8080 PYTHONUNBUFFERED=1
CMD exec uvicorn ${SC_APP:-smartcloud.app:app} --host 0.0.0.0 --port ${PORT} --workers 1 --no-server-header
