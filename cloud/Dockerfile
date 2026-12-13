# SmartConvo cloud helper: CPU only. Runs on Cloud Run (scale to zero) or any small Linux VM.
FROM python:3.13-slim

# OpenCV (used by RapidOCR) needs libgl1 + libglib. Tesseract reads Indian scripts:
# Telugu, Tamil, Kannada, Bengali, Hindi (Devanagari), plus English and script detection (osd).
RUN apt-get update && apt-get install -y --no-install-recommends libgl1 libglib2.0-0 curl \
       tesseract-ocr tesseract-ocr-osd tesseract-ocr-eng tesseract-ocr-hin tesseract-ocr-tel \
       tesseract-ocr-tam tesseract-ocr-kan tesseract-ocr-ben \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /srv
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

# WordNet data for synonyms (WordNet licence: free use with notice), pinned by hash.
ENV NLTK_DATA=/srv/nltk_data
RUN mkdir -p $NLTK_DATA/corpora \
    && curl -fsSL -o $NLTK_DATA/corpora/wordnet.zip \
       https://raw.githubusercontent.com/nltk/nltk_data/gh-pages/packages/corpora/wordnet.zip \
    && echo "cbda5ea6eef7f36a97a43d4a75f85e07fccbb4f23657d27b4ccbc93e2646ab59  $NLTK_DATA/corpora/wordnet.zip" | sha256sum -c -

COPY smartcloud ./smartcloud
COPY packs ./packs
COPY tools ./tools

# Load the OCR models once at build time so the first request after a cold start is not slower.
RUN python -c "from rapidocr_onnxruntime import RapidOCR; RapidOCR()"

RUN useradd --create-home --uid 10001 app
USER app
ENV PORT=8080 PYTHONUNBUFFERED=1
CMD exec uvicorn smartcloud.app:app --host 0.0.0.0 --port ${PORT} --workers 1 --no-server-header
