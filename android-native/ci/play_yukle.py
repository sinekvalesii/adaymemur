"""İmzalı AAB'yi Google Play dahili test kanalına yükler. Herkese açık sürüm buradan yapılmaz."""
import json
import os
import sys

from google.auth.transport.requests import AuthorizedSession
from google.oauth2 import service_account

PAKET = "com.selcukyus.adaymemur"
API = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PAKET}"
YUKLE = f"https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/{PAKET}"


def kontrol(r, ne):
    if not r.ok:
        sys.exit(f"::error::{ne}: {r.status_code} {r.text[:400]}")
    return r.json()


def main(aab):
    s = AuthorizedSession(service_account.Credentials.from_service_account_info(
        json.loads(os.environ["PLAY_SA"]), scopes=["https://www.googleapis.com/auth/androidpublisher"]))
    edit = kontrol(s.post(f"{API}/edits", json={}), "Play oturumu açılamadı")["id"]
    with open(aab, "rb") as f:
        kod = kontrol(s.post(f"{YUKLE}/edits/{edit}/bundles?uploadType=media", data=f, timeout=600,
                             headers={"Content-Type": "application/octet-stream"}), "AAB yüklenemedi")["versionCode"]
    surum = {"versionCodes": [str(kod)], "status": "completed"}
    if os.environ.get("NOTLAR", "").strip():
        surum["releaseNotes"] = [{"language": "tr-TR", "text": os.environ["NOTLAR"].strip()[:500]}]
    kontrol(s.put(f"{API}/edits/{edit}/tracks/internal", json={"track": "internal", "releases": [surum]}), "Dahili test güncellenemedi")
    kontrol(s.post(f"{API}/edits/{edit}:commit"), "Değişiklik kaydedilemedi")
    print(f"Dahili teste yüklendi: versionCode {kod}")


if __name__ == "__main__":
    main(sys.argv[1])
