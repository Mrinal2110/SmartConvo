# SmartConvo cloud helper: CPU only. Runs on Cloud Run (scale to zero) or any small Linux VM.
FROM python:3.13-slim

# OpenCV (used by RapidOCR) needs libgl1 + libglib. Tesseract reads Indian scripts:
# Telugu, Tamil, Kannada, Bengali, Hindi (Devanagari), plus English and script detection (osd).
# A headless Java runtime runs OpenDataLoader PDF (hidden-text check and heading levels in /v1/recover).
RUN apt-get update && apt-get install -y --no-install-recommends libgl1 libglib2.0-0 curl default-jre-headless \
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

# Answer reader: deepset/tinyroberta-squad2 (CC BY 4.0), int8 ONNX from onnx-community, pinned by
# revision and hash. Extractive only: it points at words in the passage and can say "no answer".
ENV SC_READER_DIR=/srv/models/tinyroberta-squad2
ARG READER_REV=7c9f69b7e6228375169a4553bcfa6639152e3a69
RUN mkdir -p $SC_READER_DIR && cd $SC_READER_DIR \
    && curl -fsSL -o model_int8.onnx https://huggingface.co/onnx-community/tinyroberta-squad2-ONNX/resolve/$READER_REV/onnx/model_int8.onnx \
    && curl -fsSL -o tokenizer.json https://huggingface.co/onnx-community/tinyroberta-squad2-ONNX/resolve/$READER_REV/tokenizer.json \
    && echo "4db70e7a019e32bf652fb9d30a5c24d18b6949fae2f1dd00d9fe6d43052b77cd  model_int8.onnx" | sha256sum -c - \
    && echo "7b62d797c95d1563d3467f48daad0eca3e150f2d587e7e687b557c9ef1b25473  tokenizer.json" | sha256sum -c -

COPY smartcloud ./smartcloud
COPY packs ./packs
COPY tools ./tools

# Load the OCR models once at build time so the first request after a cold start is not slower.
RUN python -c "from rapidocr_onnxruntime import RapidOCR; RapidOCR()"

RUN useradd --create-home --uid 10001 app
USER app
ENV PORT=8080 PYTHONUNBUFFERED=1
CMD exec uvicorn ${SC_APP:-smartcloud.app:app} --host 0.0.0.0 --port ${PORT} --workers 1 --no-server-header
