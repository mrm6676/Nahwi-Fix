#!/usr/bin/env python3
"""
NahwiFix - Arabic Grammar & Punctuation Checker
Vercel Deployment Entrypoint & Standalone Web Server
Compatible with:
  - Vercel Serverless Python Runtime (@vercel/python: WSGI `app` & `handler`)
  - Standalone execution (`python3 main.py`)
  - Standard WSGI servers (Gunicorn, uWSGI, wsgiref)
"""

import os
import sys
import json
import mimetypes
from urllib.parse import parse_qs, urlparse, quote
from urllib.request import Request, urlopen
from urllib.error import HTTPError
from http.server import HTTPServer, BaseHTTPRequestHandler
from wsgiref.simple_server import make_server

BASE_DIR = os.path.dirname(os.path.abspath(__file__))


def _get_gemini_api_key():
    key = (os.environ.get("GEMINI_API_KEY") or "").strip()
    if not key:
        env_path = os.path.join(BASE_DIR, ".env")
        if os.path.isfile(env_path):
            try:
                with open(env_path, "r", encoding="utf-8") as f:
                    for line in f:
                        line = line.strip()
                        if line.startswith("GEMINI_API_KEY="):
                            key = line.split("=", 1)[1].strip().strip('"').strip("'")
                            break
            except Exception:
                pass
    return key


def handle_transcribe_post(raw_body):
    try:
        payload = json.loads(raw_body.decode("utf-8") or "{}")
    except Exception as exc:
        return 400, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": str(exc)}).encode("utf-8")

    audio_b64 = (payload.get("audioBase64") or "").strip()
    mime_type = (payload.get("mimeType") or "audio/webm").split(";")[0].strip()
    lang = payload.get("lang") or "ar"

    if not audio_b64:
        return 400, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": "Missing audio data"}).encode("utf-8")

    api_key = _get_gemini_api_key()
    if not api_key or api_key == "YOUR_GEMINI_API_KEY" or api_key.startswith("YOUR_"):
        msg = "مفتاح GEMINI_API_KEY غير مضبوط في متغيرات البيئة." if lang == "ar" else "GEMINI_API_KEY is not configured on the server."
        return 503, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": msg}).encode("utf-8")

    prompt_text = (
        "فرّغ الكلام المسموع في هذا التسجيل الصوتي إلى نص مكتوب بدقة، مع علامات الترقيم المناسبة. أرجع النص المفرّغ فقط."
        if lang == "ar"
        else "Transcribe all spoken words in this audio recording accurately with proper punctuation. Return only the transcription."
    )

    body = json.dumps({
        "systemInstruction": {
            "parts": [{"text": "You are an accurate speech-to-text transcription engine. Return ONLY the transcribed text."}]
        },
        "contents": [{
            "parts": [
                {"inlineData": {"mimeType": mime_type, "data": audio_b64}},
                {"text": prompt_text}
            ]
        }],
        "generationConfig": {"temperature": 0.0}
    }).encode("utf-8")

    url = f"https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-transcribe:generateContent?key={quote(api_key)}"
    try:
        req = Request(url, data=body, headers={"Content-Type": "application/json"}, method="POST")
        with urlopen(req, timeout=60) as resp:
            resp_data = json.loads(resp.read().decode("utf-8"))
        parts = resp_data.get("candidates", [{}])[0].get("content", {}).get("parts", [])
        transcript = "".join(p.get("text", "") for p in parts).strip()
        if not transcript:
            msg = "لم يتم اكتشاف كلام واضح في التسجيل." if lang == "ar" else "No clear speech detected."
            return 422, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": msg}).encode("utf-8")
        return 200, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"transcript": transcript, "model": "gemini-3.5-transcribe"}).encode("utf-8")
    except HTTPError as he:
        err_body = he.read().decode("utf-8", errors="ignore")
        return he.code, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": err_body or f"Gemini HTTP {he.code}"}).encode("utf-8")
    except Exception as exc:
        return 502, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": str(exc)}).encode("utf-8")


def handle_tashkeel_post(raw_body):
    try:
        payload = json.loads(raw_body.decode("utf-8") or "{}")
    except Exception as exc:
        return 400, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": str(exc)}).encode("utf-8")

    text = (payload.get("text") or "").strip()
    lang = payload.get("lang") or "ar"
    if not text:
        return 400, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": "Missing text"}).encode("utf-8")
    if len(text) > 12000:
        text = text[:12000]

    api_key = _get_gemini_api_key()
    if not api_key or api_key == "YOUR_GEMINI_API_KEY" or api_key.startswith("YOUR_"):
        msg = "مفتاح GEMINI_API_KEY غير مضبوط في متغيرات البيئة." if lang == "ar" else "GEMINI_API_KEY is not configured on the server."
        return 503, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": msg}).encode("utf-8")

    system_prompt = (
        "أنت خبير ضبط وتشكيل النصوص العربية الكامل (Full Arabic Diacritization / Tashkeel). "
        "مهمتك ضبط النص العربي بالتشكيل الكامل الصحيح نحوياً وصرفياً (الفتحة، الضمة، الكسرة، السكون، التنوين، والشدّة ّ على كل حرف مشدّد) وفق الإعراب السليم في السياق. "
        "لا تغيّر معنى الكلمات ولا تحذف شيئاً ولا تضف أي شرح أو علامات تنصيص. أرجع النص المشكول فقط."
    )
    body = json.dumps({
        "systemInstruction": {"parts": [{"text": system_prompt}]},
        "contents": [{"parts": [{"text": f"شكّل النص العربي التالي تشكيلاً كاملاً دقيقاً:\n\n{text}"}]}],
        "generationConfig": {"temperature": 0.05}
    }).encode("utf-8")

    url = f"https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent?key={quote(api_key)}"
    try:
        req = Request(url, data=body, headers={"Content-Type": "application/json"}, method="POST")
        with urlopen(req, timeout=45) as resp:
            resp_data = json.loads(resp.read().decode("utf-8"))
        parts = resp_data.get("candidates", [{}])[0].get("content", {}).get("parts", [])
        output = "".join(p.get("text", "") for p in parts).strip()
        if not output:
            return 422, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": "Empty diacritization output"}).encode("utf-8")
        return 200, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"text": output, "model": "gemini-3.5-flash"}).encode("utf-8")
    except HTTPError as he:
        err_body = he.read().decode("utf-8", errors="ignore")
        return he.code, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": err_body or f"Gemini HTTP {he.code}"}).encode("utf-8")
    except Exception as exc:
        return 502, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": str(exc)}).encode("utf-8")


def handle_ocr_post(raw_body):
    try:
        payload = json.loads(raw_body.decode("utf-8") or "{}")
    except Exception as exc:
        return 400, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": str(exc)}).encode("utf-8")

    image_b64 = (payload.get("imageBase64") or "").strip()
    mime_type = (payload.get("mimeType") or "image/jpeg").split(";")[0].strip()
    lang = payload.get("lang") or "ar"

    if not image_b64:
        return 400, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": "Missing image data"}).encode("utf-8")
    if not mime_type.startswith("image/"):
        return 400, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": "Invalid image MIME type"}).encode("utf-8")

    api_key = _get_gemini_api_key()
    if not api_key or api_key == "YOUR_GEMINI_API_KEY" or api_key.startswith("YOUR_"):
        msg = "مفتاح GEMINI_API_KEY غير مضبوط في متغيرات البيئة لتفعيل استخراج النص من الصور." if lang == "ar" else "GEMINI_API_KEY is not configured on the server for OCR."
        return 503, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": msg}).encode("utf-8")

    prompt_text = (
        "استخرج النص العربي (وأي نص مرئي) من هذه الصورة بدقة كاملة مع علامات الترقيم وتقسيم الفقرات. أرجع النص المستخرج فقط."
        if lang == "ar"
        else "Extract all visible Arabic (and other) text from this image accurately, preserving paragraphs and punctuation. Return only the text."
    )
    body = json.dumps({
        "systemInstruction": {
            "parts": [{"text": "You are a high-accuracy Arabic and multilingual OCR engine. Extract all visible text faithfully and return ONLY the extracted text without markdown fences or commentary."}]
        },
        "contents": [{
            "parts": [
                {"inlineData": {"mimeType": mime_type, "data": image_b64}},
                {"text": prompt_text}
            ]
        }],
        "generationConfig": {"temperature": 0.0}
    }).encode("utf-8")

    url = f"https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent?key={quote(api_key)}"
    try:
        req = Request(url, data=body, headers={"Content-Type": "application/json"}, method="POST")
        with urlopen(req, timeout=45) as resp:
            resp_data = json.loads(resp.read().decode("utf-8"))
        parts = resp_data.get("candidates", [{}])[0].get("content", {}).get("parts", [])
        extracted = "".join(p.get("text", "") for p in parts).strip()
        if not extracted:
            msg = "لم يُعثر على نص واضح في الصورة." if lang == "ar" else "No clear text detected in image."
            return 422, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": msg}).encode("utf-8")
        return 200, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"text": extracted, "model": "gemini-3.5-flash"}).encode("utf-8")
    except HTTPError as he:
        err_body = he.read().decode("utf-8", errors="ignore")
        return he.code, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": err_body or f"Gemini HTTP {he.code}"}).encode("utf-8")
    except Exception as exc:
        return 502, [("Content-Type", "application/json; charset=utf-8")], json.dumps({"error": str(exc)}).encode("utf-8")


# MIME types configuration
mimetypes.add_type("text/html; charset=utf-8", ".html")
mimetypes.add_type("application/json", ".json")
mimetypes.add_type("application/pdf", ".pdf")
mimetypes.add_type("image/jpeg", ".jpg")
mimetypes.add_type("image/jpeg", ".jpeg")
mimetypes.add_type("image/png", ".png")
mimetypes.add_type("text/plain; charset=utf-8", ".txt")
mimetypes.add_type("application/xml", ".xml")

def get_file_response(file_path, content_type=None):
    """Safely read and return file bytes and content type."""
    if not os.path.isfile(file_path):
        return None, None
    if not content_type:
        content_type, _ = mimetypes.guess_type(file_path)
    if not content_type:
        content_type = "application/octet-stream"
    try:
        with open(file_path, "rb") as f:
            data = f.read()
        return data, content_type
    except Exception:
        return None, None

def route_request(path_str, query_str="", headers=None):
    """
    Central router that maps requested URL path to response content,
    status code, and headers. Handles Vercel rewritten destination paths,
    headers, and query parameters.
    """
    # 1. Resolve effective path considering Vercel rewrites
    effective_path = path_str
    if query_str:
        parsed_qs = parse_qs(query_str)
        if "__path" in parsed_qs and parsed_qs["__path"]:
            raw_target = parsed_qs["__path"][0]
            effective_path = "/" + raw_target.lstrip("/")

    if headers and (not effective_path or effective_path in ("/", "/api/index.py", "/api/index", "/api")):
        orig_header = (
            headers.get("x-matched-path")
            or headers.get("x-forwarded-uri")
            or headers.get("x-original-uri")
        )
        if orig_header:
            effective_path = orig_header

    clean_path = effective_path.split("?")[0].rstrip("/")
    if not clean_path or clean_path in ("/api/index.py", "/api/index", "/api", "/index.py"):
        clean_path = "/"

    # 1. Health check endpoint
    if clean_path in ("/health", "/api/health"):
        return 200, [("Content-Type", "text/plain; charset=utf-8")], b"OK"

    # 1.5. Text-to-Speech audio streaming proxy
    if clean_path in ("/api/tts", "/tts"):
        from urllib.request import Request, urlopen
        from urllib.parse import quote
        parsed_qs = parse_qs(query_str)
        text = parsed_qs.get("text", parsed_qs.get("q", ["مرحبا"]))[0]
        lang = parsed_qs.get("lang", ["ar"])[0]
        clean_text = text[:500]
        tts_url = f"https://translate.google.com/translate_tts?ie=UTF-8&tl={quote(lang)}&client=tw-ob&q={quote(clean_text)}"
        try:
            req = Request(tts_url, headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64)"})
            with urlopen(req, timeout=8) as resp:
                data = resp.read()
            return 200, [
                ("Content-Type", "audio/mpeg"),
                ("Cache-Control", "public, max-age=86400"),
                ("Access-Control-Allow-Origin", "*")
            ], data
        except Exception:
            return 500, [("Content-Type", "application/json")], b'{"error":"TTS stream unavailable"}'

    # 2. English Slides presentation
    if (clean_path in ("/slides_en", "/slides-en", "/slides_en.html", "/presentation/en")
            or (clean_path in ("/slides", "/presentation") and "lang=en" in query_str)):
        target = os.path.join(BASE_DIR, "slides_en.html")
        data, ctype = get_file_response(target, "text/html; charset=utf-8")
        if data:
            return 200, [("Content-Type", ctype)], data

    # 3. Arabic / Default Slides presentation
    if clean_path in ("/slides", "/slides.html", "/presentation"):
        target = os.path.join(BASE_DIR, "slides.html")
        data, ctype = get_file_response(target, "text/html; charset=utf-8")
        if data:
            return 200, [("Content-Type", ctype)], data

    # 4. Evaluation dataset PDF
    if clean_path in ("/evaluation_dataset.pdf", "/dataset.pdf", "/download/evaluation_dataset.pdf", "/evaluation_dataset_en.pdf"):
        target = os.path.join(BASE_DIR, "evaluation_dataset.pdf")
        data, ctype = get_file_response(target, "application/pdf")
        if data:
            headers_list = [
                ("Content-Type", ctype),
                ("Content-Disposition", 'inline; filename="NahwiFix_Evaluation_Dataset.pdf"'),
                ("Content-Length", str(len(data))),
            ]
            return 200, headers_list, data

    # 4.5. Pitch Deck PDF & PPTX
    if clean_path in ("/NahwiFix_Pitch_Deck.pdf", "/pitch_deck.pdf", "/pitch-deck.pdf", "/download/NahwiFix_Pitch_Deck.pdf"):
        target = os.path.join(BASE_DIR, "NahwiFix_Pitch_Deck.pdf")
        data, ctype = get_file_response(target, "application/pdf")
        if data:
            return 200, [
                ("Content-Type", ctype),
                ("Content-Disposition", 'inline; filename="NahwiFix_Pitch_Deck.pdf"'),
                ("Content-Length", str(len(data))),
            ], data

    if clean_path in ("/NahwiFix_Pitch_Deck.pptx", "/pitch_deck.pptx", "/pitch-deck.pptx", "/download/NahwiFix_Pitch_Deck.pptx"):
        target = os.path.join(BASE_DIR, "NahwiFix_Pitch_Deck.pptx")
        data, ctype = get_file_response(target, "application/vnd.openxmlformats-officedocument.presentationml.presentation")
        if data:
            return 200, [
                ("Content-Type", ctype),
                ("Content-Disposition", 'attachment; filename="NahwiFix_Pitch_Deck.pptx"'),
                ("Content-Length", str(len(data))),
            ], data

    # 5. Promo banner image
    if clean_path in ("/promo_banner.jpg", "/promo.jpg", "/ad.jpg"):
        target = os.path.join(BASE_DIR, "promo_banner.jpg")
        data, ctype = get_file_response(target, "image/jpeg")
        if data:
            headers_list = [
                ("Content-Type", ctype),
                ("Cache-Control", "public, max-age=86400"),
                ("Content-Length", str(len(data))),
            ]
            return 200, headers_list, data

    # 6. Static files by explicit filename at root
    static_files = {
        "/favicon-1500w.png": ("favicon-1500w.png", "image/png"),
        "/favicon.png": ("favicon.png", "image/png"),
        "/favicon.ico": ("favicon.ico", "image/x-icon"),
        "/favicon.svg": ("favicon.svg", "image/svg+xml"),
        "/favicon-192.png": ("favicon-192.png", "image/png"),
        "/favicon-512.png": ("favicon-512.png", "image/png"),
        "/logo.png": ("logo.png", "image/png"),
        "/logo.svg": ("logo.svg", "image/svg+xml"),
        "/robots.txt": ("robots.txt", "text/plain; charset=utf-8"),
        "/sitemap.xml": ("sitemap.xml", "application/xml; charset=utf-8"),
        "/llms.txt": ("llms.txt", "text/plain; charset=utf-8"),
        "/en.json": ("en.json", "application/json; charset=utf-8"),
    }
    if clean_path in static_files:
        filename, ctype = static_files[clean_path]
        target = os.path.join(BASE_DIR, filename)
        data, _ = get_file_response(target, ctype)
        if data:
            return 200, [("Content-Type", ctype), ("Content-Length", str(len(data)))], data

    # 7. Main Web Application (`index.html`)
    if clean_path in ("/", "/index.html", "/index.htm", "/en", "/app"):
        index_path = os.path.join(BASE_DIR, "index.html")
        if os.path.isfile(index_path):
            data, ctype = get_file_response(index_path, "text/html; charset=utf-8")
            if data:
                headers = [
                    ("Content-Type", ctype),
                    ("Content-Length", str(len(data))),
                    ("Cache-Control", "no-cache, no-store, must-revalidate"),
                    ("Pragma", "no-cache"),
                    ("Expires", "0")
                ]
                return 200, headers, data

    # 8. Fallback to server.js extraction if index.html is missing
    server_js_path = os.path.join(BASE_DIR, "server.js")
    if os.path.isfile(server_js_path):
        try:
            with open(server_js_path, "r", encoding="utf-8") as f:
                content = f.read()
            start_tag = "<!DOCTYPE html>"
            end_tag = "</html>"
            s_idx = content.find(start_tag)
            e_idx = content.find(end_tag, s_idx)
            if s_idx != -1 and e_idx != -1:
                html_bytes = content[s_idx:e_idx + len(end_tag)].encode("utf-8")
                return 200, [("Content-Type", "text/html; charset=utf-8"), ("Content-Length", str(len(html_bytes)))], html_bytes
        except Exception:
            pass

    return 404, [("Content-Type", "text/plain; charset=utf-8")], b"404 Not Found"


# ==============================================================================
# 1. WSGI Entrypoint for Vercel (@vercel/python) and WSGI Servers (Gunicorn)
# ==============================================================================
def app(environ, start_response):
    """Standard WSGI entrypoint with header and rewrite forwarding."""
    headers_map = {}
    for k, v in environ.items():
        if k.startswith("HTTP_"):
            hdr_name = k[5:].replace("_", "-").lower()
            headers_map[hdr_name] = v

    path = environ.get("PATH_INFO", "/")
    query = environ.get("QUERY_STRING", "")
    method = environ.get("REQUEST_METHOD", "GET").upper()
    resolved_post_path = path.rstrip("/")
    if query:
        pqs = parse_qs(query)
        if "__path" in pqs and pqs["__path"]:
            resolved_post_path = ("/" + pqs["__path"][0].lstrip("/")).rstrip("/")
    if method == "POST" and resolved_post_path in ("/api/transcribe", "/api/tashkeel", "/api/ocr"):
        try:
            length = int(environ.get("CONTENT_LENGTH") or 0)
        except ValueError:
            length = 0
        raw_body = environ["wsgi.input"].read(length) if length > 0 else b""
        if resolved_post_path == "/api/transcribe":
            status_code, headers_list, body = handle_transcribe_post(raw_body)
        elif resolved_post_path == "/api/tashkeel":
            status_code, headers_list, body = handle_tashkeel_post(raw_body)
        else:
            status_code, headers_list, body = handle_ocr_post(raw_body)
    else:
        status_code, headers_list, body = route_request(path, query, headers_map)

    status_messages = {
        200: "200 OK",
        400: "400 Bad Request",
        404: "404 Not Found",
        422: "422 Unprocessable Entity",
        500: "500 Internal Server Error",
        502: "502 Bad Gateway",
        503: "503 Service Unavailable",
    }
    status_str = status_messages.get(status_code, f"{status_code} Status")
    start_response(status_str, headers_list)
    return [body]


# ==============================================================================
# 2. Vercel BaseHTTPRequestHandler Entrypoint
# ==============================================================================
class handler(BaseHTTPRequestHandler):
    """Vercel BaseHTTPRequestHandler entrypoint with rewrite support."""
    def do_GET(self):
        parsed = urlparse(self.path)
        headers_map = {k.lower(): v for k, v in self.headers.items()}
        status_code, headers_list, body = route_request(parsed.path, parsed.query, headers_map)
        self.send_response(status_code)
        for key, value in headers_list:
            self.send_header(key, value)
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        parsed = urlparse(self.path)
        resolved_post_path = parsed.path.rstrip("/")
        if parsed.query:
            pqs = parse_qs(parsed.query)
            if "__path" in pqs and pqs["__path"]:
                resolved_post_path = ("/" + pqs["__path"][0].lstrip("/")).rstrip("/")
        if resolved_post_path in ("/api/transcribe", "/api/tashkeel", "/api/ocr"):
            length = int(self.headers.get("Content-Length") or 0)
            raw_body = self.rfile.read(length) if length > 0 else b""
            if resolved_post_path == "/api/transcribe":
                status_code, headers_list, body = handle_transcribe_post(raw_body)
            elif resolved_post_path == "/api/tashkeel":
                status_code, headers_list, body = handle_tashkeel_post(raw_body)
            else:
                status_code, headers_list, body = handle_ocr_post(raw_body)
        else:
            status_code, headers_list, body = 404, [("Content-Type", "text/plain; charset=utf-8")], b"404 Not Found"
        self.send_response(status_code)
        for key, value in headers_list:
            self.send_header(key, value)
        self.end_headers()
        self.wfile.write(body)

    def do_HEAD(self):
        parsed = urlparse(self.path)
        headers_map = {k.lower(): v for k, v in self.headers.items()}
        status_code, headers_list, body = route_request(parsed.path, parsed.query, headers_map)
        self.send_response(status_code)
        for key, value in headers_list:
            self.send_header(key, value)
        self.end_headers()

    def log_message(self, format, *args):
        # Quiet logger for production
        pass


# ==============================================================================
# 3. Standalone Execution (`python3 main.py`)
# ==============================================================================
if __name__ == "__main__":
    env_port = os.environ.get("PORT")
    port = int(os.environ.get("DEFAULT_APP_PORT", 3000 if env_port == "8080" else (env_port or 3000)))
    print(f"🚀 NahwiFix server starting on http://0.0.0.0:{port}")
    try:
        with make_server("0.0.0.0", port, app) as httpd:
            print(f"✅ Serving on port {port} (WSGI)...")
            httpd.serve_forever()
    except Exception as e:
        print(f"WSGI server encountered exception: {e}. Falling back to HTTPServer...")
        server = HTTPServer(("0.0.0.0", port), handler)
        server.serve_forever()
