# ScreenKo 배포 구성

이 저장소의 MIT 라이선스는 ScreenKo 자체 코드에 적용됩니다. 외부 구성 요소, 모델, 약관 및 고지문은 각 권리자의 조건을 따릅니다. 설치된 폴더를 복사해서 재배포하지 마세요. 공개용 설치 파일은 ScreenKo 코드와 문서, 고지문, 다운로드 목록만 포함합니다.

## 모델

- [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) PP-OCRv6 small 검출·인식 및 방향 분류 모델은 Apache-2.0 조건을 따릅니다. RapidOCR 배포본의 MODEL_LICENSES.md 및 licenses/PaddleOCR.txt를 참고하세요.
- [M2M-100 418M int8](https://huggingface.co/mydubber-org/m2m100-418M-ct2-int8)은 MIT 조건을 따릅니다. 설치 시 engine/model/LICENSE를 받습니다.
- [TranslateGemma 4B IT](https://huggingface.co/google/translategemma-4b-it)의 [GGUF 변환본](https://huggingface.co/mradermacher/translategemma-4b-it-GGUF)은 [Gemma 약관](https://gemma.ai/resources/terms/)과 [사용 제한 정책](https://gemma.ai/resources/prohibited-use/)이 적용됩니다. 사용자는 제3.2조의 제한을 준수해야 합니다. 모델 또는 파생물 재배포 시 제3.1조에 따라 약관 사본과 지정 고지를 제공하고 사용 제한을 구속력 있게 적용하며 수정한 파일을 표시해야 합니다. 설치 폴더의 licenses/Notice.txt, Gemma-terms.txt, Gemma-policy.txt를 참고하세요.

## 실행 환경

설치 프로그램은 공급자 서버에서 직접 파일을 받습니다. 버전별 URL, 바이트 수, SHA-256은 installer/downloads.lock 및 installer/Setup.cs에 있습니다. 설치된 패키지의 고지문과 라이선스가 우선합니다.

- [Eclipse Temurin 21 JRE](https://adoptium.net/temurin/) 및 [소스](https://github.com/adoptium/temurin21-binaries/releases/tag/jdk-21.0.13.1%2B2) — GPLv2 + Classpath Exception 등. runtime/legal 참조.
- [Python](https://www.python.org/downloads/windows/) 및 [PyPI](https://pypi.org/) 패키지 — engine/python/LICENSE.txt 및 ocr5 아래 각 패키지의 dist-info 참조. [CTranslate2](https://github.com/OpenNMT/CTranslate2/blob/master/LICENSE)는 MIT, [SentencePiece](https://github.com/google/sentencepiece)는 Apache-2.0입니다. OpenCV의 영상용 FFmpeg DLL은 설치하지 않습니다. Shapely가 포함하는 [GEOS](https://libgeos.org/)는 LGPL입니다.
- [llama.cpp](https://github.com/ggml-org/llama.cpp/releases/tag/b13559)는 MIT입니다. LLVM OpenMP 고지문은 engine/llama에 있습니다.
- [Microsoft Visual C++ x64](https://learn.microsoft.com/cpp/windows/latest-supported-vc-redist)는 필요할 때 Microsoft 설치 프로그램에서 별도 약관에 따라 설치합니다. 공유 런타임은 ScreenKo 제거 시 삭제하지 않습니다.

외부 바이너리나 모델을 따로 묶어 배포하면 해당 라이선스에 따라 소스 제공, 고지, 재배포 허가 등을 별도로 검토해야 합니다.
