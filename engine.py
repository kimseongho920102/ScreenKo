import atexit
import base64
import ctypes
import http.client
import io
import json
import os
import re
import secrets
import socket
import subprocess
import sys
import time
from functools import lru_cache
from pathlib import Path

root = Path(__file__).resolve().parent / "engine"
profile = os.getenv("SCREENKO_PROFILE", "normal")
eco = os.getenv("SCREENKO_ECO") == "1"
if eco:
    os.environ.update(OMP_NUM_THREADS="2", OPENBLAS_NUM_THREADS="1", OPENCV_FOR_THREADS_NUM="2")
sys.path.insert(0, str(root / "python/ocr5"))
from PIL import Image, ImageOps, ImageDraw, ImageFont
from rapidocr import RapidOCR

languages = {"eng": "English (en)", "jpn": "Japanese (ja)",
             "chi_sim": "Chinese (zh)", "chi_tra": "Chinese (zh)"}


@lru_cache(maxsize=1)
def recognizer(compact=False):
    models = root / "python/ocr5/rapidocr/models"
    params = {"Global.log_level": "error", "Global.use_cls": False,
                            "Det.model_path": str(models / "PP-OCRv6_det_small.onnx"),
                            "Rec.model_path": str(models / "PP-OCRv6_rec_small.onnx"),
                            "Cls.model_path": str(models / "ch_ppocr_mobile_v2.0_cls_mobile.onnx"),
                            "EngineConfig.onnxruntime.intra_op_num_threads": 2 if eco else 4,
                            "EngineConfig.onnxruntime.inter_op_num_threads": 1}
    if compact:
        params.update({"Det.limit_type": "max", "Det.limit_side_len": 960 if profile == "low" else 1600})
    return RapidOCR(params=params)


def paragraphs(rows, lang, breaks=None):
    if not rows:
        return ""
    widest = max(r - x for (x, y, r, bottom), text in rows)
    output = []
    previous = None
    for box, text in rows:
        x, y, right, bottom = box
        if (lang == "jpn" and len(rows) > 4 and x > widest * .8 and right - x < widest * .2
                and not re.search(r"[ぁ-ヿ一-鿿a-zA-Z]", text)):
            previous = None
            continue
        if previous:
            left, top, end, base = previous
            height = max(1, base - top)
            if (abs(y - top) < height * .45 and x >= end - height):
                output[-1] += " " + text
                previous = left, top, right, max(bottom, base)
                continue
            if (abs(x - left) < height and -.3 * height <= y - base < .75 * height
                    and end - left >= widest * .82 and not output[-1].endswith(tuple("。！？!?」』."))
                    and not text.startswith(tuple("「『*・•"))):
                output[-1] += (" " if lang == "eng" else "") + text
                previous = box
                continue
        if breaks is not None and previous:
            # Keep adjacent lines in the same translation context. A visual blank
            # line or a new bullet is a boundary, not every OCR line break.
            gap = y - base
            if gap >= .9 * max(bottom - y, height) or text.startswith(("•", "・", "●", "▪")):
                breaks.append(len(output))
        output.append(text)
        previous = box
    return "\n".join(output)


def recognize(image, lang, layout=None):
    image = image.convert("RGB")
    if image.convert("L").resize((1, 1)).getpixel((0, 0)) < 120:
        image = ImageOps.invert(image)
    compact = profile == "low" or image.height <= 280 or image.width >= 3 * image.height
    ocr = recognizer(compact)
    result = ocr(image)
    sx = sy = 1
    if profile == "high":
        scale = min(2.0, 2400 / max(image.size))
        alternate = (image.resize(tuple(max(1, round(d * scale)) for d in image.size),
                                  Image.Resampling.LANCZOS) if scale > 1 else ImageOps.invert(image))
        other = ocr(alternate)
        # Prefer confidence, but penalize a pass that missed a substantial part of the text.
        def quality(candidate):
            if not candidate.txts:
                return 0
            count = sum(map(len, candidate.txts))
            confidence = sum(len(t) * p for t, p in zip(candidate.txts, candidate.scores))
            return confidence / max(1, count) ** .9
        result = max((result, other), key=quality)
        if result is other:
            sx, sy = image.width / alternate.width, image.height / alternate.height
    if not result.txts:
        return ""
    rows = []
    for box, text in zip(result.boxes, result.txts):
        text = text.strip()
        # Standalone marker detections are not translation units. Keep actual
        # one-character dialogue, numbers and bullet-prefixed text intact.
        if text and text not in {"●", "•", "▪", "○", "■"}:
            rows.append((tuple(map(float, (*box.min(axis=0), *box.max(axis=0)))), text))
    if layout is None:
        return paragraphs(rows, lang)
    breaks = []
    source = paragraphs(rows, lang, breaks)
    layout.append(",".join(map(str, breaks)))
    for (x, y, r, b), _ in rows:
        layout.append(f"{int(x*sx)},{int(y*sy)},{round(r*sx)},{round(b*sy)}")
    return source


def attach_job(process):
    # Windows x64 JOB_OBJECT_LIMIT_KILL_ON_JOB_CLOSE, including forced Java shutdown.
    kernel = ctypes.WinDLL("kernel32", use_last_error=True)
    kernel.CreateJobObjectW.restype = ctypes.c_void_p
    job = ctypes.c_void_p(kernel.CreateJobObjectW(None, None))
    limits = (ctypes.c_uint32 * 36)()
    limits[4] = 0x2000
    if not (job and kernel.SetInformationJobObject(job, 9, ctypes.byref(limits), ctypes.sizeof(limits))
            and kernel.AssignProcessToJobObject(job, ctypes.c_void_p(int(process._handle)))):
        error = ctypes.get_last_error()
        process.kill()
        kernel.CloseHandle(job)
        raise ctypes.WinError(error)
    return job


class Translator:
    def __init__(self):
        self.process = None
        self.job = None
        self.layers = os.getenv("SCREENKO_LAYERS", "99")
        atexit.register(self.close)

    def close(self):
        if self.process is not None:
            if self.process.poll() is None:
                self.process.kill()
            self.process.wait()
            self.process = None
        if self.job:
            ctypes.windll.kernel32.CloseHandle(self.job)
            self.job = None

    def request(self, path, payload=None):
        conn = http.client.HTTPConnection("127.0.0.1", self.port, timeout=240 if payload else 2)
        try:
            conn.request("POST" if payload else "GET", path, json.dumps(payload) if payload else None,
                         {"Authorization": "Bearer " + self.key, "Content-Type": "application/json"})
            response = conn.getresponse()
            if response.status == 200 and payload and payload.get("stream"):
                chunks = []
                for raw in response:
                    if not raw.startswith(b"data:") or raw[5:].strip() == b"[DONE]":
                        continue
                    event = json.loads(raw[5:])
                    token = event.get("content", "")
                    if token:
                        chunks.append(token)
                        print("ADD", encode(token), flush=True)
                    if event.get("stop"):
                        return dict(event, content="".join(chunks))
                raise RuntimeError("번역 연결이 중단되었습니다")
            data = json.loads(response.read())
            if response.status != 200:
                raise RuntimeError(str(data.get("error", response.status))[:200])
            return data
        finally:
            conn.close()

    def start(self):
        self.close()
        with socket.socket() as sock:
            sock.bind(("127.0.0.1", 0))
            self.port = sock.getsockname()[1]
        self.key = secrets.token_hex(24)
        args = [str(root / "llama/llama-server.exe"), "-m", "translate.gguf",
                "--offline", "--host", "127.0.0.1", "--port", str(self.port), "--no-webui",
                "-c", "4096", "-np", "1", "-t", "2" if eco else "6", "-ngl", self.layers, "--no-warmup"]
        if eco:
            args.extend(["-b", "128", "-ub", "64", "--cache-ram", "0",
                         "--poll", "0", "--poll-batch", "0", "--prio", "-1",
                         "--sleep-idle-seconds", "45"])
        self.process = subprocess.Popen(args, cwd=root, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                                        stderr=sys.stderr, creationflags=subprocess.CREATE_NO_WINDOW,
                                        env=dict(os.environ, LLAMA_API_KEY=self.key))
        self.job = attach_job(self.process)
        deadline = time.monotonic() + 120
        while self.process.poll() is None and time.monotonic() < deadline:
            try:
                if self.request("/health").get("status") == "ok":
                    return
            except (OSError, RuntimeError, http.client.HTTPException):
                pass
            time.sleep(.15)
        raise RuntimeError("TranslateGemma 시작 실패")

    def generate(self, text, lang, reference=""):
        src = languages[lang]
        name = src.split()[0]
        context = ""
        if reference:
            safe = reference.replace("<start_of_turn>", "").replace("<end_of_turn>", "")
            context = ("Use the previous dialogue only for context, tone and names. Translate ONLY the current line. "
                       "Do not repeat the context.\nPrevious dialogue:\n" + safe + "\nCurrent line: ")
        prompt = (f"<start_of_turn>user\nYou are a professional {src} to Korean (ko) translator. "
                  f"Your goal is to accurately convey the meaning and nuances of the original {name} "
                  "text while adhering to Korean grammar, vocabulary, and cultural sensitivities.\n"
                  "Produce only the Korean translation, without any additional explanations or commentary. "
                  f"{context}Please translate the following {name} text into Korean:\n\n\n"
                  + text.replace("<start_of_turn>", "").replace("<end_of_turn>", "")
                  + "<end_of_turn>\n<start_of_turn>model\n")
        for attempt in range(2):
            try:
                if self.process is None or self.process.poll() is not None:
                    self.start()
                out = self.request("/completion", dict(prompt=prompt, temperature=0, n_predict=1600,
                                   stream=streaming, cache_prompt=True, stop=["<end_of_turn>"], repeat_penalty=1.03))
                if out.get("stopped_limit") or out.get("stop_type") == "limit":
                    raise RuntimeError("번역 길이 초과 · 선택 영역을 줄여주세요")
                result = out["content"].strip()
                if not result:
                    raise RuntimeError("빈 번역 결과")
                return result
            except (OSError, RuntimeError, http.client.HTTPException):
                self.close()
                if self.layers == "0" or attempt:
                    raise
                self.layers = "0"


streaming = False
translator = Translator()


@lru_cache(maxsize=1)
def light_model():
    import ctranslate2
    import sentencepiece
    model = root / "model"
    # Some native Windows loaders cannot open a UTF-8 username via a narrow path.
    tokenizer = sentencepiece.SentencePieceProcessor(model_proto=(model / "sentencepiece.bpe.model").read_bytes())
    path = "engine/model" if root.parent == Path.cwd() else str(model)
    return tokenizer, ctranslate2.Translator(path, device="cpu", compute_type="int8", intra_threads=2 if eco else 4)


def translate_light(text, lang):
    sp, model = light_model()
    code = {"eng": "en", "jpn": "ja", "chi_sim": "zh", "chi_tra": "zh"}[lang]
    inputs = []
    for line in re.split(r"\n|(?<=[。！？])", text):
        tokens = sp.encode(line.strip(), out_type=str)
        for i in range(0, len(tokens), 96):
            inputs.append([f"__{code}__", *tokens[i:i+96], "</s>"])
    if not inputs:
        return ""
    outputs = model.translate_batch(inputs, target_prefix=[["__ko__"] for _ in inputs],
                                    beam_size=2, max_batch_size=8, max_decoding_length=192,
                                    no_repeat_ngram_size=4)
    return "\n".join(sp.decode(out.hypotheses[0][1:]) for out in outputs)


@lru_cache(maxsize=32)
def translate(text, lang, reference=""):
    if not text.strip():
        return ""
    if profile == "low":
        return translate_light(text, lang)
    if len(text) <= 900:
        return translator.generate(text, lang, reference)
    split = max(text.rfind(p, 400, 900) for p in ("\n", "。", ". ", "？", "！"))
    split = split + 1 if split >= 0 else 900
    return translate(text[:split], lang, reference) + "\n" + translate(text[split:], lang, reference)


def encode(value):
    return base64.b64encode(value.encode()).decode()


def test():
    sys.stdout.reconfigure(encoding="utf-8")
    for lang, sample, font in [
        ("eng", "Where is the train station?", "arial.ttf"),
        ("jpn", "今日はいい天気です。", "msgothic.ttc"),
        ("chi_sim", "今天天气很好。", "msyh.ttc"),
        ("chi_tra", "今天天氣很好。", "msjh.ttc"),
    ]:
        path = Path("C:/Windows/Fonts") / font
        if path.exists():
            image = Image.new("L", (720, 85), 255)
            ImageDraw.Draw(image).text((15, 8), sample, font=ImageFont.truetype(str(path), 44), fill=0)
            sample = recognize(image, lang)
        else:
            recognizer()
            print("No sample font, testing translation only", lang)
        result = translate(sample, lang)
        print(lang, sample, result)
        if not any("가" <= c <= "힣" for c in result):
            raise RuntimeError("No Korean output: " + lang)


if __name__ == "__main__":
    if "--check-install" in sys.argv:
        # Verify native libraries, OCR weights and the CPU fallback without needing a GPU.
        import faulthandler
        faulthandler.enable()
        print("Checking OCR", flush=True)
        recognizer(True)
        print("Checking CTranslate2", flush=True)
        if not translate_light("Hello", "eng").strip():
            raise RuntimeError("Lightweight translator returned no text")
        print("Checking llama-server", flush=True)
        subprocess.run([str(root / "llama/llama-server.exe"), "--version"], check=True,
                       timeout=30, creationflags=subprocess.CREATE_NO_WINDOW)
    elif "--test" in sys.argv:
        test()
    else:
        streaming = True
        for request in sys.stdin.buffer:
            try:
                parts = request.split()
                if parts[0] == b"CTX":
                    _, code, context, data = parts
                    source = base64.b64decode(data).decode()
                    result = translate(source, code.decode(), base64.b64decode(context).decode())
                    print("OK", encode(source), encode(result), flush=True)
                    continue
                action, code, data = (b"FULL", *parts) if len(parts) == 2 else parts
                lang = code.decode()
                if action == b"TR":
                    source = base64.b64decode(data).decode()
                    print("OK", encode(source), encode(translate(source, lang)), flush=True)
                    continue
                layout = [] if action == b"LAYOUT" else None
                with Image.open(io.BytesIO(base64.b64decode(data))) as frame:
                    source = recognize(frame, lang, layout)
                if layout is not None:
                    print("OK", encode(source), encode(";".join(layout)), flush=True)
                    continue
                if action == b"OCR":
                    print("OK", encode(source), "", flush=True)
                    continue
                print("SRC", encode(source), flush=True)
                print("OK", encode(source), encode(translate(source, lang)), flush=True)
            except Exception as error:
                print("ERR", encode(str(error)), flush=True)

