"""Docling (MIT) reference reading of every PDF in a folder, written as DoclingDocument JSON.

PC/CI only: Docling needs PyTorch and its layout models, far too big for a phone. OCR is off: the
look-alikes are typed PDFs, and this measures layout reading, not OCR.
Usage: python run_docling.py <pdf folder> <out folder>
"""
import sys, json, pathlib, time
from docling.document_converter import DocumentConverter, PdfFormatOption
from docling.datamodel.base_models import InputFormat
from docling.datamodel.pipeline_options import PdfPipelineOptions
src, out = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]); out.mkdir(parents=True, exist_ok=True)
opts = PdfPipelineOptions(); opts.do_ocr = False
conv = DocumentConverter(format_options={InputFormat.PDF: PdfFormatOption(pipeline_options=opts)})
for pdf in sorted(src.glob("*.pdf")):
    t = time.time()
    doc = conv.convert(pdf).document
    (out / (pdf.stem + ".json")).write_text(json.dumps(doc.export_to_dict()))
    print(pdf.name, round(time.time() - t, 1), flush=True)
