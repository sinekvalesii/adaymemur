"""GitHub gizlilerinden keystore.properties üretir. Değerleri asla ekrana yazmaz."""
import base64
import os
import pathlib
import sys


def kacis(s: str) -> str:
    """Java .properties değeri: ters bölü, boşluk ve ASCII dışı karakterler bozulmadan okunur."""
    return "".join(f"\\u{ord(c):04x}" if ord(c) < 33 or ord(c) > 126 or c in "\\:=#!" else c for c in s)


def main() -> None:
    b64, sifre = os.environ.get("KS", ""), os.environ.get("SIFRE", "").strip("\r\n")
    if not b64.strip() or not sifre:
        sys.exit("::error::UPLOAD_KEYSTORE_BASE64 ve UPLOAD_KEYSTORE_PASSWORD gizlileri tanımlı olmalı")
    try:
        veri = base64.b64decode("".join(b64.split()), validate=True)
    except ValueError:
        sys.exit("::error::UPLOAD_KEYSTORE_BASE64 eksik ya da bozuk kopyalanmış")
    yol = pathlib.Path(os.environ["RUNNER_TEMP"]) / "yukleme.jks"
    yol.write_bytes(veri)
    yol.chmod(0o600)
    p = pathlib.Path(__file__).parent.parent / "keystore.properties"
    p.write_text("".join(f"{k}={kacis(v)}\n" for k, v in {
        "storeFile": str(yol), "storePassword": sifre, "keyAlias": "adaymemur", "keyPassword": sifre}.items()), encoding="ascii")
    p.chmod(0o600)


if __name__ == "__main__":
    main()
