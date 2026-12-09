"""
Gera o modelo de detecção de balões usado pelo app (app/src/main/assets/balloon_detector.tflite).

Modelo: ogkalu/comic-speech-bubble-detector-yolov8m (Apache-2.0)
  YOLOv8 medium treinado em ~8 mil imagens de mangá, webtoon, manhua e HQ ocidental,
  resolução de treino 1024 — o mais preciso disponível publicamente para balões.

Uso (Python 3.10+):
    pip install ultralytics huggingface_hub tensorflow
    python tools/export_balloon_model.py            # 1024 px, máxima precisão (padrão)
    python tools/export_balloon_model.py --imgsz 640 # mais rápido em aparelhos fracos

O arquivo final é copiado para app/src/main/assets/balloon_detector.tflite.
"""
import argparse
import shutil
from pathlib import Path

from huggingface_hub import hf_hub_download
from ultralytics import YOLO

REPO = "ogkalu/comic-speech-bubble-detector-yolov8m"
WEIGHTS = "comic-speech-bubble-detector.pt"
ROOT = Path(__file__).resolve().parents[1]
DEST = ROOT / "app" / "src" / "main" / "assets" / "balloon_detector.tflite"


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--imgsz", type=int, default=1024, help="resolução de entrada (múltiplo de 32)")
    ap.add_argument("--int8", action="store_true", help="quantização int8 (menor/mais rápido, perde precisão)")
    args = ap.parse_args()

    pt = hf_hub_download(REPO, WEIGHTS)
    model = YOLO(pt)

    # half=True -> pesos em float16 (metade do tamanho, mesma precisão prática; I/O continua float32).
    out = model.export(format="tflite", imgsz=args.imgsz, half=not args.int8, int8=args.int8, nms=False)

    out = Path(out)
    if out.is_dir():  # algumas versões devolvem a pasta *_saved_model
        candidates = sorted(out.glob("*float16.tflite")) or sorted(out.glob("*.tflite"))
        out = candidates[0]

    DEST.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy(out, DEST)
    print(f"OK -> {DEST} ({DEST.stat().st_size / 1e6:.1f} MB, entrada {args.imgsz}px)")


if __name__ == "__main__":
    main()
